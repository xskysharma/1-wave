package app.bbmplay.cast

import app.bbmplay.audio.Decoded
import app.bbmplay.data.*
import java.io.*
import java.net.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Something the other device may fetch from this one: bytes of a known number, from any place on. */
internal interface Goods { val type: String; val size: Long; fun open(from: Long): InputStream }

/**
 * Hands songs and covers to the Cast device over the network at home. Only while something is being cast, only on the address the
 * device already talks to, and only to whoever knows the long random name in front of every address.
 */
internal class Larder(val here: InetAddress) : Closeable {
    private val secret = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val door = ServerSocket(0, 16, here)
    private val hands = java.util.concurrent.ThreadPoolExecutor(0, 24, 20, TimeUnit.SECONDS, java.util.concurrent.SynchronousQueue()) { Thread(it, "cast-feed").apply { isDaemon = true } }
    private val base = "http://${if (here is Inet6Address) "[${here.hostAddress.orEmpty().substringBefore('%')}]" else here.hostAddress}:${door.localPort}/$secret/"
    private fun <V> few(n: Int) = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, V>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, V>?) = size > n })
    private val goods = few<() -> Goods>(40); private val links = few<Pair<String, Map<String, String>>>(600)
    /** Why something could not be handed over the last time, by its address. */
    val faults = few<IOException>(40)
    private val lines = java.util.Collections.synchronizedSet(HashSet<Socket>()); @Volatile private var shut = false
    init { Thread({ while (!shut) { val s = try { door.accept() } catch (_: IOException) { break }; try { lines += s; hands.execute { try { serve(s) } catch (_: Exception) { /* It has gone, or asked for nonsense. */ } finally { lines -= s; runCatching { s.close() } } } } catch (_: java.util.concurrent.RejectedExecutionException) { lines -= s; runCatching { s.close() } } } }, "cast-door").apply { isDaemon = true; start() } }

    private var count = 0
    @Synchronized fun put(g: () -> Goods): String { val id = "${++count}"; goods[id] = g; return base + id }
    /** A stream of the internet that goes through here: a radio station, or a list of its pieces. */
    fun pass(url: String, headers: Map<String, String> = emptyMap()): String { val id = "r" + java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(20); links[id] = url to headers; return base + id }
    fun open(address: String): Goods? = goods[address.substringAfterLast('/')]?.invoke()

    private fun serve(s: Socket) { s.soTimeout = 10_000; s.tcpNoDelay = true; val i = s.getInputStream().buffered(); val o = s.getOutputStream()
        fun row(): String { val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0 || c == 10) break; if (c != 13) b.append(c.toChar()); if (b.length > 8000) throw IOException("Too long") }; return b.toString() }
        val ask = row().split(' '); val method = ask[0]; val path = ask.getOrNull(1).orEmpty().substringBefore('?'); var range = ""; var n = 0
        while (true) { val l = row(); if (l.isEmpty()) break; if (++n > 100) return; if (l.startsWith("range:", true)) range = l.substringAfter(':').trim() }
        fun head(code: String, vararg more: Pair<String, Any?>) { o.write(buildString { append("HTTP/1.1 $code\r\nConnection: close\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Range, Content-Type, Accept-Encoding\r\nAccess-Control-Expose-Headers: Content-Range, Content-Length, Accept-Ranges\r\n"); for ((k, v) in more) if (v != null) append("$k: $v\r\n"); append("\r\n") }.toByteArray()); o.flush() }
        val parts = path.trim('/').split('/')
        if (parts.size != 2 || !java.security.MessageDigest.isEqual(parts[0].toByteArray(), secret.toByteArray())) return head("404 Not Found", "Content-Length" to 0)
        if (method == "OPTIONS") return head("204 No Content", "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS")
        if (method != "GET" && method != "HEAD") return head("405 Method Not Allowed", "Content-Length" to 0)
        val id = parts[1]; val body = method == "GET"
        links[id]?.let { (url, h) -> return through(url, h, range, body, o, ::head) }
        try { val g = goods[id]?.invoke() ?: return head("404 Not Found", "Content-Length" to 0); val size = g.size
            val m = Regex("bytes=(\\d*)-(\\d*)").matchEntire(range)?.takeIf { it.groupValues[1].isNotEmpty() || it.groupValues[2].isNotEmpty() }
            val from = m?.let { it.groupValues[1].toLongOrNull() ?: (size - (it.groupValues[2].toLongOrNull() ?: 0)).coerceAtLeast(0) } ?: 0L
            val to = (m?.takeIf { it.groupValues[1].isNotEmpty() }?.groupValues?.get(2)?.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
            if (from >= size || to < from) return head("416 Range Not Satisfiable", "Content-Range" to "bytes */$size", "Content-Length" to 0)
            // Opened before anything is promised.
            val src = if (body) g.open(from) else null
            src.use { head(if (m != null) "206 Partial Content" else "200 OK", "Content-Type" to g.type, "Accept-Ranges" to "bytes", "Content-Length" to to - from + 1, "Content-Range" to if (m != null) "bytes $from-$to/$size" else null)
                if (src == null) return; val b = ByteArray(64 * 1024); var left = to - from + 1
                while (left > 0) { val k = try { src.read(b, 0, min(b.size.toLong(), left).toInt()) } catch (e: IOException) { faults[id] = e; throw e }; if (k < 0) break; o.write(b, 0, k); left -= k }
                // A decoded song may end a breath sooner than was said: silence fills it up.
                if (left in 1..g.spare) { b.fill(0); while (left > 0) { val k = min(b.size.toLong(), left).toInt(); o.write(b, 0, k); left -= k } } }
            o.flush(); faults.remove(id) } catch (e: IOException) { if (e !is SocketException) faults[id] = e; throw e } }
    private val Goods.spare get() = if (type == "audio/wav") 1_200_000L else 0L

    private fun through(url: String, headers: Map<String, String>, range: String, body: Boolean, o: OutputStream, head: (String, Array<out Pair<String, Any?>>) -> Unit) {
        val q = okhttp3.Request.Builder().url(url).header("User-Agent", Net.APP).apply { headers.forEach { (k, v) -> header(k, v) }; if (range.isNotEmpty()) header("Range", range) }.build()
        Net.media.newCall(q).execute().use { r -> if (!r.isSuccessful) return head("${r.code} No", arrayOf("Content-Length" to 0)); val kind = r.header("Content-Type")
            if (kind.orEmpty().contains("mpegurl", true) || ".m3u8" in r.request.url.encodedPath) { val t = list(r.body.string(), r.request.url.toString(), headers).toByteArray(); head("200 OK", arrayOf("Content-Type" to HLS, "Content-Length" to t.size, "Cache-Control" to "no-cache")); if (body) { o.write(t); o.flush() }; return }
            head(if (r.code == 206) "206 Partial Content" else "200 OK", arrayOf("Content-Type" to kind, "Content-Length" to r.body.contentLength().takeIf { it >= 0 }, "Content-Range" to r.header("Content-Range"), "Accept-Ranges" to r.header("Accept-Ranges")))
            if (body) { val i = r.body.byteStream(); val b = ByteArray(16 * 1024); while (!shut) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k) }; o.flush() } } }
    /** A list of pieces in which every address leads through here. */
    internal fun list(text: String, from: String, headers: Map<String, String> = emptyMap()): String { val home = URI(from); fun way(u: String) = runCatching { pass(home.resolve(u.trim()).toString(), headers) }.getOrDefault(u)
        return text.lineSequence().joinToString("\n") { l -> if (l.isBlank()) l else if (l.startsWith("#")) l.replace(Regex("URI=\"([^\"]+)\"")) { "URI=\"${way(it.groupValues[1])}\"" } else way(l) } }
    override fun close() { shut = true; runCatching { door.close() }; synchronized(lines) { lines.toList() }.forEach { runCatching { it.close() } }; hands.shutdownNow() }

    companion object { const val HLS = "application/x-mpegURL"
        /** What the first bytes of a song say it is. Null: no Cast device plays this as it is. [head] should hold the first few hundred bytes. */
        fun kind(head: ByteArray, known: String = ""): String? { fun at(i: Int) = head.getOrElse(i) { 0 }.toInt() and 255
            fun word(i: Int, n: Int = 4) = (i until i + n).map { at(it).toChar() }.joinToString("")
            fun small(i: Int) = at(i) or (at(i + 1) shl 8)
            fun number(i: Int) = small(i).toLong() or (small(i + 2).toLong() shl 16)
            return when {
                word(0) == "fLaC" -> { val hz = at(18) shl 12 or (at(19) shl 4) or (at(20) shr 4); val ch = (at(20) shr 1 and 7) + 1; val bits = ((at(20) and 1) shl 4 or (at(21) shr 4)) + 1; if (hz in 1..96_000 && ch <= 2 && bits <= 24) "audio/flac" else null }
                word(0) == "RIFF" && word(8) == "WAVE" -> { val i = (12..head.size - 24).firstOrNull { word(it) == "fmt " }; if (i != null && small(i + 8) == 1 && small(i + 10) <= 2 && number(i + 12) <= 96_000 && small(i + 22) <= 24) "audio/wav" else null }
                word(0) == "OggS" -> "audio/ogg"
                word(0) == "\u001a\u0045\u00df\u00a3" -> "audio/webm"
                word(4) == "ftyp" -> if ("ALAC" in known.uppercase()) null else "audio/mp4"
                word(0, 3) == "ID3" -> if ("FLAC" in known.uppercase()) null else "audio/mpeg"
                at(0) == 0xFF && at(1) and 0xF6 == 0xF0 -> "audio/aac"
                // Layer three only: the older two are decoded here.
                at(0) == 0xFF && at(1) and 0xE0 == 0xE0 && at(1) and 6 == 2 -> "audio/mpeg"
                else -> null } }
        fun of(e: SongCache.Entry, kind: String) = object : Goods { override val type = kind; override val size get() = e.size()
            override fun open(from: Long): InputStream { e.hold(); return object : InputStream() { var at = from; var shut = false; private val one = ByteArray(1); override fun read() = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
                override fun read(b: ByteArray, o: Int, n: Int): Int { if (n == 0) return 0; val k = try { e.read(at, b, o, n) } catch (_: InterruptedException) { throw InterruptedIOException() }; if (k > 0) at += k; return k }; override fun close() { if (!shut) { shut = true; e.drop() } } } } }
        fun of(file: () -> java.nio.channels.FileChannel, kind: String) = object : Goods { override val type = kind; override val size by lazy { file().use { it.size() } }
            override fun open(from: Long): InputStream { val c = file(); return try { java.nio.channels.Channels.newInputStream(c.position(from)) } catch (e: Exception) { c.close(); throw e } } }
        fun of(d: Decoded) = object : Goods { override val type = "audio/wav"; override val size get() = d.length; override fun open(from: Long) = d.open(from) }
        fun of(b: ByteArray, kind: String) = object : Goods { override val type = kind; override val size = b.size.toLong(); override fun open(from: Long) = ByteArrayInputStream(b).apply { skip(from) } }
    }
}
