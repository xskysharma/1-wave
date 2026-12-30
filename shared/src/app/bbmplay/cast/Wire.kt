package app.bbmplay.cast

import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.*
import java.net.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** One message of the Cast protocol. It is a small protocol buffer, written and read here by hand: six fields need no library. */
internal class Said(val space: String, val from: String, val to: String, val text: String) {
    fun bytes(): ByteArray { val o = ByteArrayOutputStream()
        fun number(n: Int) { var x = n; while (x > 127) { o.write(x and 127 or 128); x = x ushr 7 }; o.write(x) }
        fun words(field: Int, s: String) { val b = s.toByteArray(); number(field shl 3 or 2); number(b.size); o.write(b) }
        number(1 shl 3); number(0); words(2, from); words(3, to); words(4, space); number(5 shl 3); number(0); words(6, text); return o.toByteArray() }
    companion object {
        fun read(b: ByteArray): Said { var at = 0; val s = arrayOfNulls<String>(7)
            fun number(): Long { var x = 0L; var by = 0; while (true) { if (at >= b.size || by > 63) throw IOException("Broken message"); val k = b[at++].toInt(); x = x or ((k and 127).toLong() shl by); if (k >= 0) return x; by += 7 } }
            while (at < b.size) { val tag = number(); val field = (tag ushr 3).toInt(); when ((tag and 7).toInt()) {
                0 -> number(); 1 -> at += 8; 5 -> at += 4
                2 -> { val n = number(); if (n < 0 || n > b.size - at) throw IOException("Broken message"); if (field in 2..6) s[field] = String(b, at, n.toInt()); at += n.toInt() }
                else -> throw IOException("Broken message") } }
            return Said(s[4].orEmpty(), s[2].orEmpty(), s[3].orEmpty(), s[6].orEmpty()) }
    }
}

/** The line to a Cast device. What it says arrives on a thread of its own. */
internal class Wire(host: String, port: Int, private val heard: (Said, JsonElement) -> Unit, private val gone: () -> Unit) : Closeable {
    companion object {
        const val LINK = "urn:x-cast:com.google.cast.tp.connection"; const val BEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        const val HOST = "urn:x-cast:com.google.cast.receiver"; const val MEDIA = "urn:x-cast:com.google.cast.media"
        const val ROOT = "receiver-0"; private const val ME = "sender-1wave"; private const val LARGEST = 1 shl 20
        /** Every Cast device signs its own certificate, so there is no authority to ask. The line is used for play, pause and the like; nothing secret goes over it. */
        private val ssl by lazy { SSLContext.getInstance("TLS").apply { init(null, arrayOf(object : X509TrustManager { override fun checkClientTrusted(c: Array<java.security.cert.X509Certificate>?, a: String?) {}; override fun checkServerTrusted(c: Array<java.security.cert.X509Certificate>?, a: String?) {}; override fun getAcceptedIssuers() = emptyArray<java.security.cert.X509Certificate>() }), null) } }
    }
    private val socket: Socket
    private val pen = Executors.newSingleThreadExecutor { Thread(it, "cast-out").apply { isDaemon = true } }
    private val asked = ConcurrentHashMap<Int, CompletableDeferred<JsonElement?>>(); private val count = AtomicInteger(1); private val linked = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var shut = false
    /** This device as the other one sees it. */
    val here: InetAddress

    init {
        // Never through a proxy: the device is in the same house.
        val raw = Socket(Proxy.NO_PROXY)
        try { raw.connect(InetSocketAddress(host, port), 5000); raw.tcpNoDelay = true; raw.soTimeout = 16_000; here = raw.localAddress
            socket = ssl.socketFactory.createSocket(raw, host, port, true).also { it.soTimeout = 16_000; (it as javax.net.ssl.SSLSocket).startHandshake() } } catch (e: Exception) { raw.close(); pen.shutdownNow(); throw e }
        Thread({ try { val i = DataInputStream(BufferedInputStream(socket.getInputStream())); while (!shut) { val n = i.readInt(); if (n !in 1..LARGEST) throw IOException("Broken message"); take(Said.read(ByteArray(n).also { i.readFully(it) })) } } catch (_: IOException) {} finally { end() } }, "cast-in").apply { isDaemon = true; start() }
        link(ROOT)
    }
    private fun take(s: Said) { val x = runCatching { json.parseToJsonElement(s.text) }.getOrNull() ?: return
        if (s.space == BEAT) { if (x["type"].str == "PING") tell(BEAT, s.from) { put("type", "PONG") }; return }
        val id = x["requestId"].long?.toInt() ?: 0
        heard(s, x); if (id != 0) asked.remove(id)?.complete(x) }
    fun link(to: String) { if (linked.add(to)) tell(LINK, to) { put("type", "CONNECT"); putJsonObject("origin") {} } }
    fun tell(space: String, to: String, what: JsonObjectBuilder.() -> Unit) = send(Said(space, ME, to, buildJsonObject(what).toString()))
    private fun send(s: Said) { if (shut) return; try { pen.execute { try { val b = s.bytes(); val o = socket.getOutputStream(); o.write(java.nio.ByteBuffer.allocate(4 + b.size).putInt(b.size).put(b).array()); o.flush() } catch (_: IOException) { end() } } } catch (_: java.util.concurrent.RejectedExecutionException) {} }
    /** Asks and waits for the answer; null when there is none in time. */
    suspend fun ask(space: String, to: String, wait: Long = 10_000, what: JsonObjectBuilder.() -> Unit): JsonElement? { val id = count.getAndIncrement(); val d = CompletableDeferred<JsonElement?>(); asked[id] = d
        tell(space, to) { put("requestId", id); what() }
        return try { withTimeoutOrNull(wait) { d.await() } } finally { asked.remove(id) } }
    fun order(space: String, to: String, what: JsonObjectBuilder.() -> Unit) = tell(space, to) { put("requestId", count.getAndIncrement()); what() }
    private fun end() { val first = synchronized(this) { !shut.also { shut = true } }; pen.shutdown(); runCatching { socket.close() }; asked.values.forEach { it.complete(null) }; if (first) gone() }
    /** Says goodbye first. The one who closes hears nothing of it. */
    override fun close() { if (shut) return; linked.forEach { tell(LINK, it) { put("type", "CLOSE") } }; synchronized(this) { shut = true }; asked.values.forEach { it.complete(null) }; pen.shutdown()
        Thread({ runCatching { pen.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS); socket.close() } }, "cast-end").apply { isDaemon = true; start() } }
}
