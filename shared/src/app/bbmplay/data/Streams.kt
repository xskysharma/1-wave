package app.bbmplay.data

import app.bbmplay.audio.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File

/** This song will not play however often it is asked for: it is private, gone, or not for this country. Waiting for a better line is no use. */
class Unplayable(message: String) : java.io.IOException(message)

/** Finds the sound behind a song: what is on the device first, then YouTube, then the second reader. */
class Streams(private val library: Library, private val cache: SongCache, private val metered: () -> Boolean, private val second: (suspend (String) -> List<Stream>)?, private val server: () -> Server?, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO), private val patience: Long = 7000L, private val reader: (suspend (String) -> List<Stream>)? = null) {
    private object Bridge : Downloader() {
        private val net by lazy { Net.client.newBuilder().callTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build() }
        override fun execute(q: org.schabi.newpipe.extractor.downloader.Request): Response {
            val data = q.dataToSend(); val m = q.httpMethod()
            val b = okhttp3.Request.Builder().url(q.url()).method(m, data?.toRequestBody() ?: if (m == "POST") ByteArray(0).toRequestBody() else null).header("User-Agent", Net.BROWSER)
            for ((k, v) in q.headers()) { b.removeHeader(k); v.forEach { b.addHeader(k, it) } }
            net.newCall(b.build()).execute().use { r -> if (r.code == 429) throw ReCaptchaException("Too many requests", q.url()); return Response(r.code, r.message, r.headers.toMultimap(), r.body.string(), r.request.url.toString()) }
        }
    }
    private val found = object : LinkedHashMap<String, Pair<Long, List<Stream>>>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, List<Stream>>>?) = size > 60 }
    @Volatile private var ready: Pair<String, String>? = null

    /** Looks at the disk, so never on the screen's thread. */
    suspend fun of(t: Track, again: Boolean = false): Stream = withContext(Dispatchers.IO) { find(t, again) }
    private suspend fun find(t: Track, again: Boolean): Stream {
        // A file that would not play may have been deleted by another app: then the song comes from its source again.
        library.data.value.downloads[t.id]?.takeIf { !again || t.source == Source.File }?.let { d -> if (File(d.file).exists() || d.file.startsWith("content:")) return Stream(d.file, d.codec, d.kbps, size = d.size) }
        when (t.source) {
            Source.File -> return Stream(t.id, t.quality ?: "File")
            Source.Radio -> { val url = if (again) Radio.another(t) else t.id; return Stream(url, t.quality ?: "Radio", hls = ".m3u8" in url || t.quality == "HLS") }
            Source.Archive -> return cache.finished(t.id)?.let { Stream(it.path, t.quality.orEmpty()) } ?: Stream(t.id, t.quality.orEmpty())
            Source.Server -> return Stream((server() ?: throw Unplayable(tr("Your music server isn't set up"))).stream(t.id), t.quality.orEmpty())
            Source.YouTube -> Unit
        }
        val s = library.data.value.settings; val q = if (metered()) s.mobile else s.quality
        if (!again) Quality.entries.filter { it <= q }.forEach { k -> cache.finished("${t.id}:$k")?.let { return Stream(it.path, KEPT, size = it.length()) } }
        return choose(options(t.id, again), q)
    }

    /** Every version of the sound that YouTube has. */
    internal fun forgetOptions(id: String) { synchronized(found) { found.remove(id) } }

    /** A search under way. Whoever wants the same song waits for the same search. */
    private class Search(val fresh: Boolean) { lateinit var job: Deferred<List<Stream>>; var waiting = 0 }
    private val searches = HashMap<String, Search>()
    /** Left by everybody, but nearly there: a song that was only just skipped, or one made ready that is now tapped. */
    private var left: Search? = null

    /** Every version of the sound. */
    suspend fun options(id: String, again: Boolean = false): List<Stream> = every(id, again).filter { it.height == 0 }
    /** Every version of the moving picture, without sound. It comes with the same question as the sound. */
    suspend fun films(id: String, again: Boolean = false): List<Stream> = every(id, again).filter { it.height > 0 }
    private suspend fun every(id: String, again: Boolean): List<Stream> {
        if (!again) synchronized(found) { found[id] }?.let { (at, l) -> if (System.currentTimeMillis() - at < 3 * 3600_000L) return l }
        val s = synchronized(searches) {
            (searches[id]?.takeIf { it.job.isActive && (it.fresh || !again) } ?: Search(again).also { n ->
                searches[id] = n
                n.job = scope.async { look(id).also { l -> synchronized(found) { found[id] = System.currentTimeMillis() to l } } }
                n.job.invokeOnCompletion { synchronized(searches) { if (searches[id] === n) searches.remove(id); if (left === n) left = null } }
            }).also { it.waiting++; if (left === it) left = null }
        }
        try { return s.job.await() } finally { synchronized(searches) {
            // Skipping through a queue must not leave a trail of searches: one may finish by itself, the one before it stops.
            if (--s.waiting == 0 && s.job.isActive) { left?.job?.cancel(); left = s }
        } }
    }
    /** The second reader sets out when the first has failed, or has said nothing for a while. */
    private suspend fun look(id: String): List<Stream> {
        var dead: Exception? = null
        // It holds a thread while it reads and can't be called back: on its own feet nobody has to wait for it.
        val first = scope.async { reader?.invoke(id) ?: newPipe(id) }
        val l = try { race(patience, listOf(
            suspend { try { first.await().takeIf(::sounds) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (offline(e)) dead = e; throw e } },
            suspend { if (dead != null) null else second?.invoke(id)?.takeIf(::sounds) })) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { throw if (offline(e)) java.io.IOException(plain(e)) else Unplayable(plain(e)) }
        finally { first.cancel() }
        return l ?: throw Unplayable(plain(null))
    }
    private fun sounds(l: List<Stream>) = l.any { it.height == 0 }
    /** A link for a song that is being fetched, when its old one has run out half way. It has to lead to the very same file. */
    suspend fun renewed(key: String): Stream? {
        val p = key.split(':'); val own = p[0] == "dl"; if (p.size != (if (own) 4 else 2) || p.any { it.isEmpty() }) return null
        val q = if (own) null else Quality.entries.firstOrNull { it.name == p[1] } ?: return null
        val l = options(if (own) p[1] else p[0], again = true)
        return if (q != null) choose(l, q) else l.firstOrNull { it.codec == p[2] && "${it.kbps}" == p[3] }
    }
    /** The same for a moving picture ("film:id:lines:kind:pictures a second") and for the sound it is laid under its song by ("voice:id"). */
    suspend fun renewedFilm(key: String): Stream? { val p = key.split(':'); return when (p[0]) { "voice" -> options(p[1], again = true).let(::voice)
        "film" -> films(p[1], again = true).firstOrNull { filmKey(p[1], it) == key }; else -> null } }
    private suspend fun newPipe(id: String): List<Stream> = withContext(Dispatchers.IO) {
        val here = YtMusic.language to YtMusic.region
        // The country can be changed in the settings while the app runs.
        if (ready != here) { NewPipe.init(Bridge, org.schabi.newpipe.extractor.localization.Localization(here.first), org.schabi.newpipe.extractor.localization.ContentCountry(here.second)); ready = here }
        val info = runInterruptible { StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id") }
        val best = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.audioTrackType != org.schabi.newpipe.extractor.stream.AudioTrackType.DUBBED }
        val films = info.videoOnlyStreams.orEmpty().filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.mapNotNull { v -> film(v.content, v.codec, v.width, v.height, v.fps, v.bitrate / 1000) }
        best.map { a -> Stream(a.content, if (a.codec.orEmpty().contains("opus")) "Opus" else "AAC", (a.bitrate.takeIf { it > 0 }?.div(1000)) ?: a.averageBitrate.coerceAtLeast(0)) }
            .ifEmpty { info.hlsUrl?.takeIf { it.isNotEmpty() }?.let { listOf(Stream(it, "AAC", hls = true)) }.orEmpty() } + films
    }
    companion object {
        /** Nothing is wrong with the song: the line is. */
        fun offline(e: Throwable?) = generateSequence(e) { it.cause }.take(8).any { it is java.net.UnknownHostException || it is java.net.SocketException || it is java.io.InterruptedIOException || it is javax.net.ssl.SSLException }
        const val KEPT = "Kept on this device"
        /** The smallest sound that still shows every detail that is compared. */
        fun voice(l: List<Stream>): Stream? = l.filter { !it.hls }.let { a -> a.filter { it.kbps >= 44 }.ifEmpty { a } }.minByOrNull { it.kbps }
        fun filmKey(id: String, s: Stream) = "film:$id:${s.height}:${s.codec}:${s.fps}"
        private val filmCodecs = mapOf("vp9" to "VP9", "vp09" to "VP9", "avc1" to "H264", "h264" to "H264", "av01" to "AV1")
        /** A moving picture in one of the kinds that are known here, or null. */
        internal fun film(url: String, codec: String?, width: Int, height: Int, fps: Int, kbps: Int, headers: Map<String, String> = emptyMap()): Stream? { val k = filmCodecs[codec.orEmpty().substringBefore('.').lowercase()] ?: return null
            // The brighter kind with ten bits comes out grey on an ordinary screen.
            if (height < 100 || codec.orEmpty().let { it.startsWith("vp09.02") || it.startsWith("vp9.2") || it.startsWith("av01") && ".10" in it.drop(6) }) return null; return Stream(url, k, kbps.coerceAtLeast(0), headers, width = width.takeIf { it > 0 } ?: (height * 16 / 9), height = height, fps = fps.takeIf { it > 0 } ?: 30) }
        /** The picture for a place [lines] high: the smallest that fills it, or else the largest there is. Of equals the one in the kind that stands first in [kinds], and 30 pictures a second rather than 60. */
        fun chooseFilm(l: List<Stream>, lines: Int, kinds: List<String>): Stream? { val can = l.filter { it.codec in kinds }; val h = can.map { it.height }.distinct().sorted().let { a -> a.firstOrNull { it >= lines * 0.9 } ?: a.lastOrNull() } ?: return null
            return can.filter { it.height == h }.minWith(compareBy({ it.fps > 31 }, { kinds.indexOf(it.codec) }, { it.kbps })) }
        fun choose(l: List<Stream>, q: Quality): Stream = when (q) {
            // Opus holds more of the music than AAC at the same rate.
            Quality.Best -> l.maxWith(compareBy<Stream> {
                it.codec.substringBefore(' ').lowercase() in setOf("flac", "alac", "pcm", "aiff")
            }.thenBy { it.kbps * if (it.codec == "Opus") 1.25 else 1.0 })
            Quality.Balanced -> l.filter { it.kbps in 90..140 }.maxByOrNull { it.kbps } ?: l.minBy { kotlin.math.abs(it.kbps - 128) }
            Quality.Saver -> l.minBy { it.kbps.takeIf { k -> k > 0 } ?: 999 }
        }
        fun plain(e: Throwable?): String { val m = generateSequence(e) { it.cause }.mapNotNull { it.message }.joinToString(" ")
            return when {
                "not a bot" in m || "LOGIN_REQUIRED" in m -> "YouTube wants to check this network for robots. Wait a little, or switch between Wi-Fi and mobile data"
                "country" in m || "region" in m -> "This song isn't released in your country"
                "age" in m.lowercase() && "restrict" in m.lowercase() -> "YouTube asks for an account for this one"
                "private" in m.lowercase() -> "This song is private"
                offline(e) || "Unable to resolve" in m || "timeout" in m.lowercase() -> "No connection. Downloads still play"
                "unavailable" in m.lowercase() -> "This song is no longer on YouTube"
                else -> "This song can't be played right now"
            } }
    }
    fun key(t: Track): String = when (t.source) { Source.YouTube -> "${t.id}:${library.data.value.settings.let { if (metered()) it.mobile else it.quality }}"; Source.Server -> "server:${t.id}"; else -> t.id }
}

/** What yt-dlp says about a song's sound, and about the picture that goes with it. */
fun parseReader(out: String): List<Stream> { val d = runCatching { json.parseToJsonElement(out.lineSequence().last { it.startsWith("{") }) }.getOrNull() ?: return emptyList()
    val l = d["formats"].list.filter { it["protocol"].str in listOf("https", "http") }
    fun has(s: String?) = s != null && s != "none"
    fun headers(f: kotlinx.serialization.json.JsonElement) = (f["http_headers"] as? kotlinx.serialization.json.JsonObject)?.mapNotNull { (k, v) -> v.str?.let { k to it } }?.toMap().orEmpty()
    return l.filter { it["vcodec"].str == "none" && has(it["acodec"].str) }.mapNotNull { f -> Stream(f["url"].str ?: return@mapNotNull null, if (f["acodec"].str!!.contains("opus")) "Opus" else "AAC", f["abr"].str?.toDoubleOrNull()?.toInt() ?: 0, headers = headers(f)) } +
        l.filter { it["acodec"].str == "none" && has(it["vcodec"].str) && it["dynamic_range"].str in listOf(null, "SDR") }.mapNotNull { f -> Streams.film(f["url"].str ?: return@mapNotNull null, f["vcodec"].str, f["width"].long?.toInt() ?: 0, f["height"].long?.toInt() ?: 0, f["fps"].str?.toDoubleOrNull()?.toInt() ?: 30, f["vbr"].str?.toDoubleOrNull()?.toInt() ?: 0, headers(f)) } }
