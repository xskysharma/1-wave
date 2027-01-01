package app.bbmplay.audio

import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.*

/** Starts FFmpeg with these arguments. The file, where there is one, is its standard input. */
typealias Tool = (List<String>, File?) -> Process

/** Kinds of music files. What a phone can't read by itself, FFmpeg reads for it. */
object Formats {
    /** Everything that is looked for in the user's folders. */
    val all = ("mp3 mp2 mp1 mpga flac fla wav wave w64 rf64 bwf aiff aif aifc m4a m4b m4r mp4 aac adts alac caf ogg oga opus spx ape mac wv wma asf tta tak ofr mpc mp+ mpp shn dsf dff ac3 eac3 ec3 dts dtshd thd mlp mka weba amr awb 3ga 3gp " +
        "au snd voc ra ram rm qcp gsm aa3 oma at3 at9 vqf adx hca brstm bfstm bcstm sf ircam nist sph paf pvf avr svx 8svx iff xwma xma laf osq la bonk").split(' ').toSet()
    /** Those that no phone reads. Others are tried first and handed over when they fail. */
    val foreign = "ape mac wv wma asf tta tak mpc mp+ mpp shn dsf dff aiff aif aifc caf alac spx w64 rf64 au snd voc ra ram rm dts dtshd thd mlp mp2 mp1 oma aa3 at3 at9 vqf adx hca brstm bfstm bcstm sf ircam qcp gsm bonk osq la ofr 8svx iff".split(' ').toSet()
    fun ending(name: String) = name.substringAfterLast('/').substringAfterLast('.', "").lowercase()
}

/** Surround sound for two ears or two speakers. Nothing gets louder than it was, so nothing can crackle. */
object Downmix {
    private const val SIDE = 0.7071f
    /** What each channel gives to the left and to the right, in the order of WAV and FLAC. The bass channel stays out, as everywhere. */
    fun of(channels: Int): Pair<FloatArray, FloatArray> {
        val (l, r) = when (channels) {
            3 -> floatArrayOf(1f, 0f, SIDE) to floatArrayOf(0f, 1f, SIDE)
            4 -> floatArrayOf(1f, 0f, SIDE, 0f) to floatArrayOf(0f, 1f, 0f, SIDE)
            5 -> floatArrayOf(1f, 0f, SIDE, SIDE, 0f) to floatArrayOf(0f, 1f, SIDE, 0f, SIDE)
            6 -> floatArrayOf(1f, 0f, SIDE, 0f, SIDE, 0f) to floatArrayOf(0f, 1f, SIDE, 0f, 0f, SIDE)
            7 -> floatArrayOf(1f, 0f, SIDE, 0f, 0.5f, SIDE, 0f) to floatArrayOf(0f, 1f, SIDE, 0f, 0.5f, 0f, SIDE)
            8 -> floatArrayOf(1f, 0f, SIDE, 0f, SIDE, 0f, SIDE, 0f) to floatArrayOf(0f, 1f, SIDE, 0f, 0f, SIDE, 0f, SIDE)
            else -> throw IllegalArgumentException("$channels channels")
        }
        val sum = l.sum(); return FloatArray(channels) { l[it] / sum } to FloatArray(channels) { r[it] / sum }
    }
}

/** A music file of any kind, read as one long WAV. The place of every sample is known beforehand, so one can jump to it like in a real WAV file. */
class Decoded(private val tool: Tool, private val input: () -> File?, private val address: String, /** The highest rate that whoever listens can take. */ private val most: Int = 192_000) {
    class Facts(val rate: Int, val bits: Int, val ms: Long)
    companion object {
        private const val HEAD = 44
        /** The studio works with these; higher ones, and the bit streams of DSD, come down to them. */
        private fun rate(hz: Int) = when { hz <= 0 -> 48_000; hz >= 352_800 -> if (hz % 44_100 == 0) 176_400 else 192_000; hz > 192_000 -> 192_000; else -> hz }
        fun facts(text: String): Facts? { val line = text.lineSequence().firstOrNull { "Audio:" in it } ?: return null; val hz = Regex("(\\d+) Hz").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return null
            val fine = "dsd_" in line || Regex("\\((2[0-9]|32) bit\\)|s24|\\bs32p?\\b|pcm_[fs](32|64)|truehd|mlp").containsMatchIn(line)
            val ms = Regex("Duration: (\\d+):(\\d+):(\\d+)\\.(\\d\\d)").find(text)?.destructured?.let { (h, m, s, c) -> ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + c.toLong() * 10 } ?: 0
            return Facts(rate(if ("dsd_" in line) hz * 8 else hz), if (fine) 24 else 16, ms) }
    }
    private fun from() = if (address == "fd:") listOf("-i", "fd:") else listOf("-i", address)
    val facts: Facts by lazy {
        val p = tool(listOf("-hide_banner", "-nostdin") + from(), input()); val f = facts(p.inputStream.bufferedReader().use { it.readText() } + p.errorStream.bufferedReader().use { it.readText() }) ?.let { var hz = it.rate; while (hz > most) hz /= 2; Facts(hz, it.bits, it.ms) } ?: throw IOException("No sound in this file")
        // Some old kinds don't say how long they are. Then it is counted once.
        if (f.ms > 0) f else { val q = tool(listOf("-hide_banner", "-nostdin") + from() + listOf("-map", "0:a:0", "-f", "s16le", "-ac", "1", "-ar", "8000", "-"), input()); drain(q); var n = 0L; val b = ByteArray(65536); q.inputStream.use { while (true) { val k = it.read(b); if (k < 0) break; n += k } }; Facts(f.rate, f.bits, n / 16) }
    }
    private val frame get() = facts.bits / 8 * 2
    /** A little more than the file says, because it rounds: nothing of the end is lost, and the sound simply stops where it stops. */
    val length: Long get() = HEAD + (facts.ms * facts.rate / 1000 + facts.rate / 20) * frame
    private fun drain(p: Process) = Thread({ runCatching { p.errorStream.use { s -> val b = ByteArray(4096); while (s.read(b) >= 0) { /* nothing to keep */ } } } }, "ffmpeg-says").apply { isDaemon = true; start() }
    private fun head(): ByteArray { val f = facts; val b = java.nio.ByteBuffer.allocate(HEAD).order(java.nio.ByteOrder.LITTLE_ENDIAN); val n = (length - HEAD).coerceAtMost(0xFFFFFF00L); b.put("RIFF".toByteArray()).putInt((n + 36).toInt()).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(f.rate).putInt(f.rate * frame).putShort(frame.toShort()).putShort(f.bits.toShort()).put("data".toByteArray()).putInt(n.toInt()); return b.array() }
    /** The sound alone from [ms] on, in two channels of 16 bits at [hz], for whoever sends it on as it comes. [speed] leaves the pitch as it is; [before] are FFmpeg's words about the address; [said] hears how long the song is. */
    fun run(ms: Long, hz: Int, speed: Float = 1f, before: List<String> = emptyList(), said: (Long) -> Unit = {}): Process {
        val f = ArrayList<String>(); var t = speed; while (t < 0.5f) { f += "atempo=0.5"; t /= 0.5f }; if (kotlin.math.abs(t - 1f) > 0.002f) f += "atempo=%.4f".format(java.util.Locale.ROOT, t); f += "aresample=$hz:osf=s16:dither_method=triangular"
        val p = tool(listOf("-hide_banner", "-nostdin", "-nostats", "-loglevel", "info") + (if (ms > 0) listOf("-ss", "%d.%03d".format(java.util.Locale.ROOT, ms / 1000, ms % 1000)) else emptyList()) + before + from() + listOf("-map", "0:a:0", "-vn", "-sn", "-af", f.joinToString(","), "-ac", "2", "-ar", "$hz", "-c:a", "pcm_s16le", "-f", "s16le", "-"), input())
        Thread({ runCatching { p.errorStream.bufferedReader().forEachLine { l -> if ("Duration:" in l) Regex("Duration: (\\d+):(\\d+):([\\d.]+)").find(l)?.destructured?.let { (h, m, s) -> said((h.toLong() * 60 + m.toLong()) * 60_000 + (s.toDouble() * 1000).toLong()) } } } }, "ffmpeg-says").apply { isDaemon = true; start() }
        return p }
    /** Everything from byte [at] on. */
    fun open(at: Long): InputStream {
        if (at < HEAD) return SequenceInputStream(ByteArrayInputStream(head(), at.toInt(), HEAD - at.toInt()), open(HEAD.toLong()))
        val f = facts; val n = (at - HEAD) / frame; var skip = (at - HEAD) % frame; val us = n * 1_000_000 / f.rate
        val p = tool(listOf("-hide_banner", "-nostdin", "-loglevel", "error") + (if (us > 0) listOf("-ss", "%d.%06d".format(java.util.Locale.ROOT, us / 1_000_000, us % 1_000_000)) else emptyList()) + from() + listOf("-map", "0:a:0", "-vn", "-ac", "2", "-ar", "${f.rate}", "-c:a", if (f.bits == 24) "pcm_s24le" else "pcm_s16le", "-f", if (f.bits == 24) "s24le" else "s16le", "-"), input()); drain(p)
        val s = BufferedInputStream(p.inputStream, 1 shl 16); while (skip > 0) { if (s.read() < 0) break; skip-- }
        return object : FilterInputStream(s) { override fun close() { p.destroy(); runCatching { super.close() } } }
    }
}

/** Lends files that have no plain path to FFmpeg, at an address that only this device can reach and only this app knows. */
object Door {
    class Room(val name: String, val open: () -> java.nio.channels.FileChannel)
    private val rooms = object : LinkedHashMap<String, Room>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Room>?) = size > 400 }
    private val socket by lazy { java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1")).also { s -> Thread({ while (true) { val c = runCatching { s.accept() }.getOrNull() ?: break; Thread({ runCatching { c.use(::serve) } }, "door").apply { isDaemon = true; start() } } }, "door").apply { isDaemon = true; start() } } }
    fun address(r: Room): String { val b = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }; synchronized(rooms) { rooms[b] = r }; return "http://127.0.0.1:${socket.localPort}/$b/x.${Formats.ending(r.name)}" }
    private fun serve(c: java.net.Socket) { c.soTimeout = 20_000; val i = c.getInputStream().bufferedReader(Charsets.ISO_8859_1); val o = c.getOutputStream(); val key = i.readLine().orEmpty().split(' ').getOrNull(1).orEmpty().trim('/').substringBefore('/'); var from = -1L; while (true) { val l = i.readLine() ?: return; if (l.isEmpty()) break; if (l.startsWith("Range:", true)) from = Regex("bytes=(\\d+)").find(l)?.groupValues?.get(1)?.toLong() ?: -1 }
        val r = synchronized(rooms) { rooms[key] }; if (r == null) { o.write("HTTP/1.1 404 Gone\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
        r.open().use { f -> val n = f.size(); val at = from.coerceAtLeast(0); if (at >= n && n > 0) { o.write("HTTP/1.1 416 Beyond the end\r\nContent-Range: bytes */$n\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
            o.write(((if (from >= 0) "HTTP/1.1 206 Part\r\nContent-Range: bytes $at-${n - 1}/$n" else "HTTP/1.1 200 OK") + "\r\nAccept-Ranges: bytes\r\nContent-Length: ${n - at}\r\nConnection: close\r\n\r\n").toByteArray())
            f.position(at); val b = java.nio.ByteBuffer.allocate(65536); while (f.read(b) >= 0) { o.write(b.array(), 0, b.position()); b.clear() } } }
}

/** Reads the names, covers and qualities of the user's own files, and remembers them. */
class OwnFiles(private val cache: File, private val tool: Tool) {
    /** One file: how the engine calls it, its name and when it changed. */
    class Found(val id: String, val name: String, val at: Long, val address: () -> String, val near: String? = null, val input: () -> File? = { null },
        /** The file itself, where it can be read without FFmpeg. */
        val open: (() -> InputStream)? = null,
        /** What is known about it already, for a file that can't be read. */
        val otherwise: Track? = null)
    @Serializable private data class Seen(val at: Long, val track: Track, /** How it was read: what an older version left out is read again. */ val v: Int = 0)
    private companion object { const val READ = 2; const val PART = 1500; const val LARGE = 900_000 }

    suspend fun read(files: List<Found>, book: String): List<Track> = withContext(Dispatchers.IO) {
        val notes = File(cache, book); val known = runCatching { json.decodeFromString<Map<String, Seen>>(notes.readText()) }.getOrDefault(emptyMap()); val gate = Semaphore(Runtime.getRuntime().availableProcessors().coerceIn(2, 4)); File(cache, "covers").mkdirs()
        val now = LinkedHashMap<String, Seen>(); val lost = HashMap<String, Track>(); val fresh = java.util.concurrent.atomic.AtomicInteger()
        for (batch in files.chunked(32)) {
            ensureActive()
            val out = batch.map { f -> async {
                known[f.id]?.takeIf { it.at == f.at && (it.v >= READ || !it.track.flac) && there(it.track.art) } ?: gate.withPermit {
                    try { Seen(f.at, one(f), READ).also { fresh.incrementAndGet() } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                }
            } }.awaitAll()
            batch.zip(out).forEach { (f, s) -> if (s != null) now[f.id] = s else f.otherwise?.let { lost[f.id] = it } }
            // A large library takes a while the first time. Closed in the middle, the app goes on from here.
            if (fresh.get() >= PART) { fresh.set(0); write(notes, known + now) }
        }
        if (now != known) write(notes, now)
        now.values.sortedByDescending { it.at }.map { it.track } + lost.values
    }
    /** Written beside the old notes and then swapped, so that they are never half there. */
    private fun write(notes: File, all: Map<String, Seen>) { runCatching { cache.mkdirs(); val n = File(notes.path + ".new"); n.writeText(json.encodeToString(all)); if (!n.renameTo(notes)) { notes.delete(); n.renameTo(notes) } } }

    fun one(f: Found): Track = (if (Formats.ending(f.name) in setOf("flac", "fla")) f.open?.let { o -> runCatching { o().use { FlacFile.read(it) { k -> kept(k).length() > 0 } } }.getOrNull() } else null)?.let { flac(f, it) } ?: other(f)

    /** Whether a picture taken out of a file is still here: it may have been cleared away, and is then taken out again. */
    private fun there(art: String?) = art == null || !art.startsWith("file:") || runCatching { File(java.net.URI(art)).length() > 0 }.getOrDefault(false)
    private fun kept(key: String) = File(cache, "covers/$key.jpg")
    private fun guess(f: Found) = f.name.substringBeforeLast('.').replace(Regex("^\\d{1,3}[ .-]+"), "").split(" - ", limit = 2)
    /** FLAC is read here: every artist, the place on the album and the exact format, and hundreds of files in the time FFmpeg needs to start for one. */
    private fun flac(f: Found, x: FlacFile): Track { val guess = guess(f)
        val who = x.all("ARTIST").ifEmpty { x.all("ALBUMARTIST", "ALBUM ARTIST") }.ifEmpty { listOfNotNull(guess.takeIf { it.size == 2 }?.first()) }
        val licence = listOfNotNull(x.tag("LICENSE"), x.tag("COPYRIGHT")).firstNotNullOfOrNull { t -> Licences.name(t)?.let { Rights(it, Licences.link(t), x.tag("CONTACT")?.takeIf { c -> c.startsWith("https://") }) } }
        return Track(f.id, x.tag("TITLE") ?: guess.last(), who.distinct().map { Ref(it) }, x.tag("ALBUM")?.let { Ref(it) }, x.cover?.let(::cover) ?: f.near, x.seconds, source = Source.File, quality = x.quality,
            year = x.tag("DATE", "YEAR", "ORIGINALDATE")?.take(4), number = x.number, rights = licence)
    }
    /** The picture as it is, or a smaller one of a very large one. */
    private fun cover(c: FlacFile.Cover): String? { val to = kept(c.key); val b = c.bytes ?: return to.toURI().toString()
        val raw = File(to.path + "." + System.nanoTime() + Thread.currentThread().id)
        return try { raw.parentFile.mkdirs(); raw.writeBytes(b)
            if (b.size > LARGE) { val small = File(raw.path + ".jpg"); runCatching { val p = tool(listOf("-hide_banner", "-nostdin", "-y", "-loglevel", "error", "-i", raw.path, "-frames:v", "1", "-vf", "scale='min(1200,iw)':-2", "-q:v", "3", "-f", "image2", "-update", "1", small.path), null); p.inputStream.use { it.readBytes() }; p.errorStream.use { it.readBytes() }; p.waitFor() }; if (small.length() > 0) small.renameTo(raw) else small.delete() }
            if (raw.renameTo(to) || to.length() > 0) to.toURI().toString() else null
        } catch (_: IOException) { null } finally { raw.delete() } }

    private fun other(f: Found): Track {
        val pic = File(cache, "covers/${Integer.toHexString(f.id.hashCode())}${f.at.toString(16)}.jpg")
        val p = tool(listOf("-hide_banner", "-nostdin", "-y", "-i", f.address(), "-map", "0:v:0?", "-frames:v", "1", "-vf", "scale='min(700,iw)':-2", "-q:v", "3", "-f", "image2", "-update", "1", pic.path), f.input()); val said = p.inputStream.bufferedReader(); val text = p.errorStream.bufferedReader().readText() + said.readText(); p.waitFor()
        val tags = HashMap<String, String>(); text.lineSequence().takeWhile { !it.startsWith("Output") && !it.startsWith("Stream mapping") }.forEach { l -> Regex("^\\s+([A-Za-z_ ]+?)\\s*: (.+)$").find(l)?.let { tags.putIfAbsent(it.groupValues[1].lowercase(), it.groupValues[2].trim()) } }
        val line = text.lineSequence().firstOrNull { "Audio:" in it } ?: throw IOException("no sound"); val codec = Regex("Audio: ([\\w-]+)").find(line)!!.groupValues[1].lowercase(); val hz = Regex("(\\d+) Hz").find(line)!!.groupValues[1].toInt(); val end = Formats.ending(f.name)
        val d = Regex("Duration: (\\d+):(\\d+):(\\d+)").find(text)?.destructured?.let { (h, m, s) -> h.toInt() * 3600 + m.toInt() * 60 + s.toInt() } ?: 0
        val name = when { codec.startsWith("pcm") -> if (end.startsWith("aif")) "AIFF" else "WAV"; codec == "vorbis" -> "Ogg"; codec.startsWith("dsd") -> "DSD${hz * 8 / 44_100}"; codec.startsWith("wma") -> if ("lossless" in codec) "WMA lossless" else "WMA"; codec.startsWith("mpc") || codec == "musepack7" || codec == "musepack8" -> "Musepack"; codec == "dts" && "DTS-HD MA" in line -> "DTS-HD MA"; else -> codec.uppercase() }
        val exact = name in listOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "WAVPACK", "TTA", "TAK", "SHORTEN", "TRUEHD", "MLP", "WMA lossless", "DTS-HD MA"); val bits = if (!exact) "" else if (Regex("\\(24 bit\\)|pcm_s24|s24").containsMatchIn(line)) " 24-bit" else if (Regex("pcm_[fs]32|\\bs32p?\\b").containsMatchIn(line)) " 32-bit" else " 16-bit"
        val kb = Regex("(\\d+) kb/s").find(line)?.groupValues?.get(1); val guess = guess(f)
        return Track(f.id, tags["title"] ?: guess.last(), listOfNotNull((tags["artist"] ?: tags["album_artist"] ?: guess.takeIf { it.size == 2 }?.first())?.let { Ref(it) }), tags["album"]?.let { Ref(it) }, pic.takeIf { it.length() > 0 }?.toURI()?.toString() ?: f.near, d, source = Source.File,
            quality = "$name$bits " + if (exact) "%s kHz".format((hz / 1000.0).toString().removeSuffix(".0")) else if (name.startsWith("DSD")) "" else kb?.let { "$it kbps" }.orEmpty(), year = tags["date"]?.take(4), number = trackNumber(tags["track"], tags["disc"]))
    }
}
