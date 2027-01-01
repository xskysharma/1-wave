package app.bbmplay.data

import app.bbmplay.audio.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Whether two songs are one and the same recording. Silence is better than a cover version, so everything has to agree: title, singer, version and length. */
object Same {
    private val parts = Regex("""\(([^)]*)\)|\[([^]]*)]|\s[-–—]\s(.*)$""")
    /** What is added to a title and changes nothing about the sound. */
    private val harmless = Regex("""(?i)^\s*(?:(?:feat|ft|featuring|with|from|aus|de)\b.*|(?:the\s+)?(?:original|official|full|lyrics?|lyrical|audio|video|song|hd|hq|4k|visuali[sz]er|explicit|album version|original mix|\s)+)\s*$""")
    private val people = Regex("""\s*(?:[,;/&•]|\s(?:feat|ft|featuring|and|with|x)\b\.?)\s*""")
    /** "Taylor's Version", "2011 Remaster", "Live in Paris": another recording, or another master. */
    private fun version(title: String) = parts.findAll(title).map { m -> m.groupValues.drop(1).first { it.isNotEmpty() || m.groupValues.drop(1).all(String::isEmpty) } }.filterNot { harmless.matches(it) }.map(Match::plain).filter { it.isNotEmpty() }.toSet()
    private fun names(t: Track) = t.artists.flatMap { a -> val n = a.name.removeSuffix(" - Topic"); people.split(n.lowercase()) + n }.map(Match::plain).filter { it.isNotEmpty() }.toSet()
    /** "Diplo & Wax Motif - Love To The World", as musicians name their own uploads: without the names in front, if [by] is one of them. Anyone else's name stays, as it tells of a remix. */
    fun bare(title: String, by: String): String {
        val front = title.substringBefore(" - ", ""); val rest = title.substringAfter(" - ").trim(); val me = Match.plain(by)
        return if (rest.isNotEmpty() && me.isNotEmpty() && (people.split(front.lowercase()) + front).any { Match.plain(it) == me }) rest else title
    }

    fun recording(a: Track, b: Track): Boolean {
        if (a.live || b.live || a.seconds < 20 || b.seconds < 20 || abs(a.seconds - b.seconds) > 3) return false
        val x = Match.core(a.title); if (x.isEmpty() || x != Match.core(b.title) || version(a.title) != version(b.title)) return false
        if (names(a).none { it in names(b) }) return false
        // A concert often says so only in the name of its album. Where one side names no album, the other must not be one.
        if (Match.versions(a.title + " " + a.album?.name.orEmpty()) != Match.versions(b.title + " " + b.album?.name.orEmpty())) return false
        return a.source != Source.YouTube || b.source != Source.YouTube || a.explicit == b.explicit
    }
}

/** Songs that musicians have put on Audius themselves, under its Open Music License: every player may stream them. Only confirmed artists count, so that nobody's upload of a stranger's song is played. */
object Audius {
    private const val HOST = "https://api.audius.co/v1"
    suspend fun find(t: Track): List<Track> = read(Net.json("$HOST/tracks/search?query=${Net.enc((t.title + " " + t.artists.firstOrNull()?.name.orEmpty()).trim())}&app_name=${Net.APP}", tries = 1, seconds = 6))
    internal fun read(d: JsonElement?): List<Track> = d["data"].list.mapNotNull { x ->
        val id = x["id"].str ?: return@mapNotNull null; val u = x["user"]
        if (u["is_verified"].str != "true" || x["is_streamable"].str == "false" || x["is_delete"].str == "true" || x["access"]["stream"].str == "false") return@mapNotNull null
        val by = u["name"].str?.trim() ?: return@mapNotNull null
        Track("$HOST/tracks/${Net.enc(id)}/stream?app_name=${Net.APP}", Same.bare(x["title"].str ?: return@mapNotNull null, by), listOf(Ref(by)), seconds = x["duration"].long?.toInt() ?: 0, source = Source.Archive, quality = "MP3")
    }
}

/**
 * Where a song can be had when its own source is silent or has lost it. The nearest place comes first: what lies on this device,
 * the user's own music server, another release of the recording on YouTube, and the open collections.
 */
class Spares(
    private val here: (Track) -> List<Pair<Track, Stream>>,
    private val server: () -> Server?,
    private val tube: suspend (Track) -> List<Track>,
    private val sound: suspend (Track) -> Stream,
    private val open: List<Pair<String, suspend (Track) -> List<Track>>> = listOf("Internet Archive" to FreeAlbums::holding, "Audius" to Audius::find),
) {
    private val none = ConcurrentHashMap<String, Long>()
    /** [why] is what went wrong with the song's own source, as far as it is known. */
    suspend fun of(t: Track, why: Throwable?): Stream? {
        here(t).firstOrNull { (x, _) -> x.id != t.id && Same.recording(t, x) }?.let { return it.second.copy(from = "Your music") }
        // While the line is down the app asks again every few seconds: not every time in the whole world.
        none[t.id]?.let { if (System.nanoTime() - it < 60_000_000_000L) return null }
        fun first(l: List<Track>) = l.firstOrNull { it.id != t.id && Same.recording(t, it) }
        // When YouTube itself is out of reach, or asks for patience, its other releases are too.
        val tubes = t.source != Source.YouTube || why == null || why is Unplayable && "robots" !in why.message.orEmpty()
        val s = attempt(5_000L) { server()?.takeIf { t.source != Source.Server }?.let { s -> first(s.search("${t.title} ${t.artists.firstOrNull()?.name.orEmpty()}".trim()))?.let { Stream(s.stream(it.id), it.quality.orEmpty(), key = "server:${it.id}", from = "Your server") } } }
            ?: (if (tubes) attempt(14_000L) { first(tube(t))?.let { sound(it).copy(from = "Another release") } } else null)
            ?: attempt(9_000L) { race(1_500L, open.map { (name, ask) -> suspend { first(ask(t))?.let { Stream(it.id, it.quality.orEmpty(), key = it.id, from = name) } } }) }
        if (s == null) { if (none.size > 200) none.clear(); none[t.id] = System.nanoTime() } else none.remove(t.id)
        return s
    }
    private suspend fun attempt(ms: Long, f: suspend () -> Stream?): Stream? = try { withTimeoutOrNull(ms) { f() } } catch (e: CancellationException) { throw e } catch (_: Exception) { currentCoroutineContext().ensureActive(); null }
}

/** Pages of the catalogue as they last were. When it doesn't answer, they are shown instead of an empty page. */
internal object Shelved {
    private const val MANY = 90
    /** How often something old or from elsewhere has stood in: such a page is not taken for a fresh one. */
    val stoodIn = AtomicInteger()
    private fun place(key: String) = Net.cacheDir?.let { File(File(it, "pages"), java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { b -> "%02x".format(b) } + ".gz") }
    suspend fun page(key: String, read: suspend () -> JsonElement): JsonElement {
        // A silent service isn't waited for: after a few seconds the page stands there as it last was.
        // A clear no is about this page alone: what it once was is of no use then.
        var no = false
        val (page, old) = race(6_000L, listOf<suspend () -> Pair<JsonElement, Boolean>?>(
            { try { read() to false } catch (e: HttpError) { no = e.code in 400..499 && e.code !in listOf(403, 429); throw e } },
            { if (no) null else withContext(Dispatchers.IO) { kept(key) }?.let { it to true } }))!!
        if (old) stoodIn.incrementAndGet() else keep(key, page); return page
    }
    private fun kept(key: String): JsonElement? = runCatching { place(key)?.takeIf { it.isFile }?.let { f -> java.util.zip.GZIPInputStream(f.inputStream()).bufferedReader().use { json.parseToJsonElement(it.readText()) }.also { f.setLastModified(System.currentTimeMillis()) } } }.getOrNull()
    private fun keep(key: String, d: JsonElement) { runCatching {
        val f = place(key) ?: return; f.parentFile.mkdirs(); val n = File.createTempFile("page", ".new", f.parentFile)
        // The mark of this visit is stored nowhere.
        val page = (d as? JsonObject)?.let { JsonObject(it - "responseContext" - "trackingParams") } ?: d
        java.util.zip.GZIPOutputStream(n.outputStream()).bufferedWriter().use { it.write(page.toString()) }
        if (!n.renameTo(f)) { f.delete(); if (!n.renameTo(f)) n.delete() }
        val all = f.parentFile.listFiles().orEmpty(); if (all.size > MANY + 10) all.sortedBy { it.lastModified() }.take(all.size - MANY).forEach { it.delete() }
    } }
}
