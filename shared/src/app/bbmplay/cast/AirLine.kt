package app.bbmplay.cast

import java.io.*
import java.math.BigInteger
import java.net.*
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Apple's binary property lists, as far as AirPlay uses them: maps, lists, words, numbers, dates, yes and no, and bytes. */
internal object Plist {
    fun write(root: Any): ByteArray {
        val all = ArrayList<ByteArray>()
        fun head(kind: Int, n: Int, o: ByteArrayOutputStream) { if (n < 15) o.write(kind or n) else { o.write(kind or 15); o.write(0x12); o.write(ByteBuffer.allocate(4).putInt(n).array()) } }
        fun add(x: Any): Int {
            val at = all.size; all += ByteArray(0); val o = ByteArrayOutputStream()
            fun refs(l: List<Int>) = l.forEach { o.write(it shr 8); o.write(it) }
            when (x) {
                is Boolean -> o.write(if (x) 9 else 8)
                is Int, is Long -> { o.write(0x13); o.write(ByteBuffer.allocate(8).putLong((x as Number).toLong()).array()) }
                is Double -> { o.write(0x23); o.write(ByteBuffer.allocate(8).putDouble(x).array()) }
                // Counted from the first moment of 2001.
                is java.util.Date -> { o.write(0x33); o.write(ByteBuffer.allocate(8).putDouble(x.time / 1000.0 - 978_307_200).array()) }
                is ByteArray -> { head(0x40, x.size, o); o.write(x) }
                is String -> if (x.all { it.code < 128 }) { head(0x50, x.length, o); o.write(x.toByteArray()) } else { head(0x60, x.length, o); o.write(x.toByteArray(Charsets.UTF_16BE)) }
                is List<*> -> { val r = x.map { add(it!!) }; head(0xA0, r.size, o); refs(r) }
                is Map<*, *> -> { val k = x.keys.map { add(it!!) }; val v = x.values.map { add(it!!) }; head(0xD0, k.size, o); refs(k); refs(v) }
                else -> throw IllegalArgumentException("No place for ${x.javaClass}") }
            all[at] = o.toByteArray(); return at }
        add(root)
        val o = ByteArrayOutputStream(); o.write("bplist00".toByteArray()); val where = all.map { b -> o.size().also { o.write(b) } }; val table = o.size()
        where.forEach { o.write(ByteBuffer.allocate(4).putInt(it).array()) }
        o.write(ByteBuffer.allocate(32).putInt(0).putShort(0).put(4).put(2).putLong(all.size.toLong()).putLong(0).putLong(table.toLong()).array()); return o.toByteArray() }

    /** Null when it is none, or broken. */
    fun read(b: ByteArray): Any? = runCatching {
        if (b.size < 40 || String(b, 0, 6) != "bplist") return null
        fun number(at: Int, n: Int): Long { var x = 0L; for (i in 0 until n) x = x shl 8 or (b[at + i].toLong() and 255); return x }
        val t = b.size - 32; val wide = b[t + 6].toInt(); val ref = b[t + 7].toInt(); val table = number(t + 24, 8).toInt()
        fun one(i: Int, deep: Int): Any? { if (deep > 32) throw IOException("In circles"); var at = number(table + i * wide, wide).toInt(); val tag = b[at++].toInt() and 255; var n = tag and 15
            if (tag shr 4 in 4..13 && n == 15) { val k = 1 shl (b[at++].toInt() and 15); n = number(at, k).toInt(); at += k }
            fun refs(from: Int, n: Int) = (0 until n).map { one(number(from + it * ref, ref).toInt(), deep + 1) }
            return when (tag shr 4) { 0 -> if (n == 9) true else if (n == 8) false else null; 1 -> (1 shl n).let { k -> number(at + maxOf(0, k - 8), minOf(k, 8)) }
                2, 3 -> if (n == 2) Float.fromBits(number(at, 4).toInt()).toDouble() else Double.fromBits(number(at, 8))
                4 -> b.copyOfRange(at, at + n); 5 -> String(b, at, n); 6 -> String(b, at, n * 2, Charsets.UTF_16BE); 8 -> number(at, n + 1)
                10, 12 -> refs(at, n); 13 -> refs(at, n).map { "$it" }.zip(refs(at + n * ref, n)).toMap(); else -> null } }
        one(number(t + 16, 8).toInt(), 0) }.getOrNull()
}

/** ChaCha20-Poly1305 with a counter in place of a random number, as HomeKit wants it. Java and Android call it by different names. */
internal class Seal(key: ByteArray) {
    private val key = SecretKeySpec(key, "ChaCha20"); private val c = make(); private var count = 0L
    private fun run(mode: Int, n: Long, b: ByteArray, at: Int, size: Int, beside: ByteArray): ByteArray { c.init(mode, key, IvParameterSpec(nonce(n))); c.updateAAD(beside); return c.doFinal(b, at, size) }
    fun close(b: ByteArray, at: Int, size: Int, beside: ByteArray): ByteArray = run(Cipher.ENCRYPT_MODE, count++, b, at, size, beside)
    fun open(b: ByteArray, beside: ByteArray): ByteArray = try { run(Cipher.DECRYPT_MODE, count++, b, 0, b.size, beside) } catch (e: java.security.GeneralSecurityException) { throw IOException("Broken message", e) }
    /** The number that the next [close] uses. */
    val next get() = count
    companion object {
        private fun make(): Cipher = try { Cipher.getInstance("ChaCha20-Poly1305") } catch (_: java.security.GeneralSecurityException) { Cipher.getInstance("ChaCha20/Poly1305/NoPadding") }
        /** Android has it only since version 9. */
        val there by lazy { runCatching { make() }.isSuccess }
        fun nonce(n: Long): ByteArray = ByteBuffer.allocate(12).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(0).putLong(n).array()
        /** A key of its own for every use, from the one both sides share (HKDF, RFC 5869). */
        fun key(shared: ByteArray, salt: String, use: String): ByteArray { fun mac(k: ByteArray, vararg b: ByteArray) = Mac.getInstance("HmacSHA512").run { init(SecretKeySpec(k, "HmacSHA512")); b.forEach { update(it) }; doFinal() }
            return mac(mac(salt.toByteArray(), shared), use.toByteArray(), byteArrayOf(1)).copyOf(32) }
    }
}

/** How both sides prove that they know the same code without saying it (SRP 6a, RFC 5054, as HomeKit does it). Speakers that let in everybody on the same Wi-Fi all have the same code. */
internal class Handshake(salt: ByteArray, theirs: ByteArray, code: String = CODE, secret: BigInteger? = null) {
    val mine: ByteArray; val proof: ByteArray; val shared: ByteArray; private val answer: ByteArray
    init {
        // One that fills all its bytes: how a shorter one is counted isn't agreed upon.
        var a: BigInteger; var pub: BigInteger; do { a = secret ?: BigInteger(256, SecureRandom()); pub = G.modPow(a, N) } while (secret == null && plain(pub).size < SIZE)
        val b = BigInteger(1, theirs); if (b.mod(N).signum() == 0) throw IOException("A false key")
        val x = BigInteger(1, hash(salt, hash("$NAME:$code".toByteArray()))); val u = BigInteger(1, hash(wide(pub), wide(b))); val k = BigInteger(1, hash(wide(N), wide(G)))
        shared = hash(plain((b - k * G.modPow(x, N)).mod(N).modPow(a + u * x, N))); mine = plain(pub)
        val n = hash(plain(N)); val g = hash(plain(G)); proof = hash(ByteArray(n.size) { (n[it].toInt() xor g[it].toInt()).toByte() }, hash(NAME.toByteArray()), salt, mine, plain(b), shared)
        answer = hash(mine, proof, shared) }
    fun knows(their: ByteArray?) = their != null && MessageDigest.isEqual(their, answer)
    companion object { const val CODE = "3939"; private const val NAME = "Pair-Setup"; private const val SIZE = 384; val G: BigInteger = BigInteger.valueOf(5)
        /** The 3072 bit prime of RFC 3526. */
        val N = BigInteger("FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74020BBEA63B139B22514A08798E3404DDEF9519B3CD3A431B302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7EDEE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3DC2007CB8A163BF0598DA48361C55D39A69163FA8FD24CF5F83655D23DCA3AD961C62F356208552BB9ED529077096966D670C354E4ABC9804F1746C08CA18217C32905E462E36CE3BE39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF6955817183995497CEA956AE515D2261898FA051015728E5A8AAAC42DAD33170D04507A33A85521ABDF1CBA64ECFB850458DBEF0A8AEA71575D060C7DB3970F85A6E1E4C7ABF5AE8CDB0933D71E8C94E04A25619DCEE3D2261AD2EE6BF12FFA06D98A0864D87602733EC86A64521F2B18177B200CBBE117577A615D6C770988C0BAD946E208E24FA074E5AB3143DB5BFCE0FD108E4B82D120A93AD2CAFFFFFFFFFFFFFFFF", 16)
        fun hash(vararg b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-512").run { b.forEach { update(it) }; digest() }
        fun plain(x: BigInteger): ByteArray = x.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        fun wide(x: BigInteger): ByteArray = plain(x).let { ByteArray(SIZE - it.size) + it }
        /** HomeKit's small lists: a kind, a length, a value; long values come in pieces. */
        fun pack(vararg l: Pair<Int, ByteArray>): ByteArray { val o = ByteArrayOutputStream(); for ((k, v) in l) { var at = 0; do { val n = minOf(255, v.size - at); o.write(k); o.write(n); o.write(v, at, n); at += n } while (at < v.size) }; return o.toByteArray() }
        fun unpack(b: ByteArray): Map<Int, ByteArray> { val m = HashMap<Int, ByteArray>(); var at = 0; while (at + 2 <= b.size) { val k = b[at].toInt(); val n = b[at + 1].toInt() and 255; if (at + 2 + n > b.size) break; m[k] = (m[k] ?: ByteArray(0)) + b.copyOfRange(at + 2, at + 2 + n); at += 2 + n }; return m }
    }
}

/** The device answered, and the answer was no: in words for the listener. */
internal class Refused(m: String) : IOException(m)

/** A line on which everything is sealed once both sides know each other. */
internal class SealedLine(private val s: Socket) {
    private val i = DataInputStream(s.getInputStream().buffered()); private val o = s.getOutputStream(); private var hear: Seal? = null; private var say: Seal? = null; private var rest = ByteArray(0); private var at = 0
    fun seal(out: ByteArray, back: ByteArray) { say = Seal(out); hear = Seal(back) }
    fun write(b: ByteArray) { val c = say; if (c == null) o.write(b) else { val all = ByteArrayOutputStream(); var from = 0; while (from < b.size) { val n = minOf(1024, b.size - from); val size = byteArrayOf(n.toByte(), (n shr 8).toByte()); all.write(size); all.write(c.close(b, from, n, size)); from += n }; o.write(all.toByteArray()) }; o.flush() }
    private fun byte(): Int { val c = hear ?: return i.read(); while (at >= rest.size) { val a = i.read(); if (a < 0) return -1; val size = byteArrayOf(a.toByte(), i.readByte()); rest = c.open(ByteArray((a or ((size[1].toInt() and 255) shl 8)) + 16).also { i.readFully(it) }, size); at = 0 }; return rest[at++].toInt() and 255 }
    class Said(val first: String, val heads: Map<String, String>, val body: ByteArray)
    /** One message, a question or an answer; null when the other side has hung up. */
    fun read(): Said? {
        fun row(): String? { val b = StringBuilder(); while (true) { val c = byte(); if (c < 0) return null; if (c == 10) return b.toString().trimEnd('\r'); b.append(c.toChar()); if (b.length > 8000) throw IOException("Broken message") } }
        val first = row() ?: return null; val h = HashMap<String, String>(); while (true) { val l = row() ?: return null; if (l.isEmpty()) break; h[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim() }
        val n = h["content-length"]?.toIntOrNull() ?: 0; if (n !in 0..(4 shl 20)) throw IOException("Broken message")
        return Said(first, h, ByteArray(n) { val c = byte(); if (c < 0) throw EOFException(); c.toByte() }) }
}

/**
 * The line to an AirPlay 2 speaker: getting to know it, and everything that is said beside the sound itself. All of it waits for
 * the answer, so it belongs on a thread that may wait.
 *
 * Nobody publishes this protocol; what is known comes from those who listened to it: pyatv, OwnTone and Shairport Sync.
 */
internal class AirLine(private val device: CastDevice, /** A touch on the speaker, or its volume: what it says by itself. */ private val told: (Map<*, *>) -> Unit, /** It is over: true when the speaker ended it properly. */ private val gone: (Boolean) -> Unit) : Closeable {
    private val socket = Socket(Proxy.NO_PROXY); private val line: SealedLine; private var events: Socket? = null
    val here: InetAddress; val there: InetAddress; private var count = 0; @Volatile private var shut = false
    private val random = SecureRandom(); private val me = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02X".format(it) }
    val session = random.nextInt().toLong() and 0xFFFFFFFFL; private val address: String; private val shared: ByteArray
    val key = ByteArray(32).also { random.nextBytes(it) }
    /** Where the sound, the clock's beat and the questions for the time go. */
    var sound = 0; private set; var control = 0; private set; var clock = 0; private set
    /** How loud it is, if it said so. */
    var volume: Float? = null; private set

    init {
        try { socket.connect(InetSocketAddress(device.host, device.port), 5000); socket.tcpNoDelay = true; socket.soTimeout = 8000; here = socket.localAddress; there = socket.inetAddress; line = SealedLine(socket); address = "rtsp://${here.hostAddress}/$session"; shared = meet() } catch (e: Exception) { runCatching { socket.close() }; throw e }
        line.seal(Seal.key(shared, "Control-Salt", "Control-Write-Encryption-Key"), Seal.key(shared, "Control-Salt", "Control-Read-Encryption-Key")) }

    private fun meet(): ByteArray {
        fun step(vararg l: Pair<Int, ByteArray>): Map<Int, ByteArray> { val a = ask("POST", "/pair-setup", "application/octet-stream", Handshake.pack(*l), "X-Apple-HKP" to "4", how = "HTTP/1.1", bad = true)
            if (a.code != 200) throw Refused(NO.format(device.name)); return Handshake.unpack(a.body).also { if (7 in it) throw Refused(NO.format(device.name)) } }
        // 0x10: only for this once, nothing is kept on either side.
        val a = step(0 to byteArrayOf(0), 6 to byteArrayOf(1), 19 to byteArrayOf(0x10)); val h = Handshake(a[2] ?: throw IOException("No salt"), a[3] ?: throw IOException("No key"))
        val b = step(6 to byteArrayOf(3), 3 to h.mine, 4 to h.proof); if (!h.knows(b[4])) throw IOException("It isn't who it says"); return h.shared }

    /** Agrees on how the sound comes: [clock] and [control] are this device's own doors for the time and the beat. */
    fun begin(clock: Int, control: Int) {
        ((Plist.read(ask("GET", "/info").body) as? Map<*, *>)?.get("initialVolume") as? Number)?.let { volume = loud(it.toDouble()) }
        val id = "02" + me.take(10).chunked(2).joinToString("") { ":$it" }
        val a = setup(mapOf("deviceID" to id, "macAddress" to id, "sessionUUID" to visit, "timingPort" to clock, "timingProtocol" to "NTP", "isMultiSelectAirPlay" to true, "groupContainsGroupLeader" to false,
            "model" to "iPhone14,3", "name" to "1-wave", "osName" to "iPhone OS", "osVersion" to "16.5", "osBuildVersion" to "20F66", "sourceVersion" to "690.7.1", /* The touches on the speaker come back here. */ "senderSupportsRelay" to true, "statsCollectionEnabled" to false))
        this.clock = (a["timingPort"] as? Number)?.toInt() ?: 0; (a["eventPort"] as? Number)?.toInt()?.takeIf { it > 0 }?.let(::listen)
        val s = ((setup(mapOf("streams" to listOf(mapOf("type" to 96, "ct" to 1, "audioFormat" to 0x800, "audioMode" to "default", "sr" to AirSound.RATE, "spf" to AirSound.FRAMES, "shk" to key, "controlPort" to control, "isMedia" to true, "latencyMin" to 11_025, "latencyMax" to 88_200,
            "supportsDynamicStreamID" to false, "streamConnectionID" to session))))["streams"] as? List<*>)?.firstOrNull() as? Map<*, *>) ?: throw IOException("It takes no sound")
        sound = (s["dataPort"] as? Number)?.toInt() ?: throw IOException("It takes no sound"); this.control = (s["controlPort"] as? Number)?.toInt() ?: 0
        ask("RECORD")
        runCatching { ask("GET_PARAMETER", type = "text/parameters", body = "volume\r\n".toByteArray(), bad = true).body.decodeToString().substringAfter("volume:", "").trim().toDoubleOrNull()?.let { volume = loud(it) } } }
    private val visit = java.util.UUID.randomUUID().toString().uppercase()
    private fun setup(what: Map<String, Any>) = Plist.read(ask("SETUP", type = PLIST, body = Plist.write(what)).body) as? Map<*, *> ?: throw IOException("It didn't answer")

    /** A second line, on which the speaker is the one who asks. */
    private fun listen(port: Int) { val s = Socket(Proxy.NO_PROXY); events = s; var n = 0
        while (true) try { s.connect(InetSocketAddress(there, port), 4000); break } catch (e: ConnectException) { if (++n > 4) throw e; Thread.sleep(300) }
        // The names are the speaker's: what it reads is written here.
        val l = SealedLine(s); l.seal(Seal.key(shared, "Events-Salt", "Events-Read-Encryption-Key"), Seal.key(shared, "Events-Salt", "Events-Write-Encryption-Key"))
        Thread({ var well = false
            try { while (true) { val q = l.read(); if (q == null) { well = true; break }; (Plist.read(q.body) as? Map<*, *>)?.let(told)
                l.write("${q.first.substringAfterLast(' ')} 200 OK\r\nContent-Length: 0\r\nAudio-Latency: 0\r\n${q.heads["cseq"]?.let { "CSeq: $it\r\n" }.orEmpty()}${q.heads["server"]?.let { "Server: $it\r\n" }.orEmpty()}\r\n".toByteArray()) } }
            catch (_: IOException) {} finally { end(well) } }, "air-hear").apply { isDaemon = true; start() } }

    class Answer(val code: Int, val body: ByteArray)
    /** Asks and waits. [bad]: an answer other than yes is an answer too. */
    @Synchronized fun ask(method: String, where: String = address, type: String? = null, body: ByteArray? = null, vararg more: Pair<String, String>, how: String = "RTSP/1.0", bad: Boolean = false): Answer {
        if (shut) throw IOException("Closed")
        val h = buildString { append("$method $where $how\r\nCSeq: ${count++}\r\nUser-Agent: AirPlay/690.7.1\r\nDACP-ID: $me\r\nClient-Instance: $me\r\nActive-Remote: $session\r\n"); type?.let { append("Content-Type: $it\r\n") }; more.forEach { (k, v) -> append("$k: $v\r\n") }; append("Content-Length: ${body?.size ?: 0}\r\n\r\n") }
        val a = try { line.write(h.toByteArray() + (body ?: ByteArray(0))); line.read() } catch (e: IOException) { end(false); throw e }; if (a == null) { end(true); throw IOException("It hung up") }
        val code = a.first.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Broken message"); if (code !in 200..299 && !bad) throw IOException("$method: $code"); return Answer(code, a.body) }

    fun alive() { ask("POST", "/feedback", bad = true) }
    /** Forgets every sound before this one. */
    fun flush(number: Int, frame: Long) { ask("FLUSH", more = arrayOf("Range" to "npt=0-", "Session" to "$session", "RTP-Info" to "seq=$number;rtptime=${frame and 0xFFFFFFFFL}"), bad = true) }
    fun turnTo(x: Float) { ask("SET_PARAMETER", type = "text/parameters", body = "volume: ${"%.4f".format(java.util.Locale.ROOT, if (x <= 0f) -144.0 else x * 30.0 - 30)}\r\n".toByteArray(), bad = true); volume = x }
    /** What plays, for the phones at home that show it. */
    fun about(title: String, artist: String, album: String, number: Int, frame: Long) {
        fun tag(n: String, b: ByteArray) = n.toByteArray() + ByteBuffer.allocate(4).putInt(b.size).array() + b
        ask("SET_PARAMETER", type = "application/x-dmap-tagged", body = tag("mlit", tag("minm", title.toByteArray()) + tag("asar", artist.toByteArray()) + tag("asal", album.toByteArray())), more = spot(number, frame), bad = true) }
    fun picture(b: ByteArray, png: Boolean, number: Int, frame: Long) { ask("SET_PARAMETER", type = if (png) "image/png" else "image/jpeg", body = b, more = spot(number, frame), bad = true) }
    fun progress(from: Long, now: Long, to: Long) { ask("SET_PARAMETER", type = "text/parameters", body = "progress: ${listOf(from, now, to).joinToString("/") { "${it and 0xFFFFFFFFL}" }}\r\n".toByteArray(), bad = true) }

    // ---- the same once more, the way an iPhone says it. Only who does gets told of a touch on the speaker, and only of what was offered.
    private fun command(what: Map<String, Any>) = ask("POST", "/command", PLIST, Plist.write(what), bad = true).code in 200..299
    private fun told(type: String, vararg about: Pair<String, Any>) = command(mapOf("type" to type, "params" to mapOf(*about)))
    private var known = false
    fun offer(title: String, artist: String, album: String, ms: Long, length: Long, playing: Boolean) {
        if (!known) { known = true; command(mapOf("params" to mapOf("data" to myself()))) }
        val name = "kMRMediaRemoteNowPlayingInfo"; val now = System.currentTimeMillis()
        val info = HashMap<String, Any>(); info[name + "Title"] = title; info[name + "Artist"] = artist; info[name + "Album"] = album; if (length > 0) info[name + "Duration"] = length / 1000.0
        info[name + "ElapsedTime"] = (ms - now % 1000).coerceAtLeast(0) / 1000.0; info[name + "Timestamp"] = java.util.Date(now / 1000 * 1000); info[name + "PlaybackRate"] = if (playing) 1.0 else 0.0; info[name + "DefaultPlaybackRate"] = 1.0
        info[name + "MediaType"] = "MRMediaRemoteMediaTypeMusic"; info[name + "UniqueIdentifier"] = (title + artist + album).hashCode().toLong() and 0x7FFFFFFF
        if (!told("updateMRNowPlayingInfo", "type" to "npi-text", "mergePolicy" to "replace", "params" to info)) return
        // Back, on, one key for both, pause and play.
        told("updateMRSupportedCommands", "mrSupportedCommandsFromSender" to listOf(5, 4, 2, 1, 0).map { Plist.write(mapOf("kCommandInfoCommandKey" to it, "kCommandInfoEnabledKey" to true)) })
        state(playing)
        told("updateMRNowPlayingClient", "mrNowPlayingClient" to Proto().number(1, 1).words(2, "com.apple.Music").words(7, "1-wave").bytes()) }
    fun state(playing: Boolean) { told("updateMRPlaybackState", "mrPlaybackState" to if (playing) 1 else 2) }
    /** Who sends the music, as a message with its length in front. */
    private fun myself(): ByteArray { val i = Proto().words(1, java.util.UUID.nameUUIDFromBytes(me.toByteArray()).toString().uppercase()).words(2, "1-wave").words(3, "1-wave").words(4, "1").words(5, "com.apple.Music").number(7, 1).number(8, 139).number(9, 1).number(10, 1)
            .words(12, "com.apple.Music").number(13, 1).number(14, 1).number(17, 2).words(19, me).number(22, 1).words(41, visit).words(42, visit)
        val m = Proto().number(1, 15).part(20, i.bytes()).words(85, java.util.UUID.randomUUID().toString().uppercase()).bytes(); return Proto().plain(m.size).bytes() + m }
    /** A protocol buffer, written by hand. */
    private class Proto { private val o = ByteArrayOutputStream(); fun bytes(): ByteArray = o.toByteArray()
        fun plain(n: Int): Proto { var x = n; while (x > 127) { o.write(x and 127 or 128); x = x ushr 7 }; o.write(x); return this }
        fun number(field: Int, n: Int) = plain(field shl 3).plain(n); fun part(field: Int, b: ByteArray): Proto { plain(field shl 3 or 2).plain(b.size); o.write(b); return this }; fun words(field: Int, s: String) = part(field, s.toByteArray()) }
    private fun spot(number: Int, frame: Long) = arrayOf("Session" to "$session", "RTP-Info" to "seq=$number;rtptime=${frame and 0xFFFFFFFFL}")

    val dead get() = shut; val name get() = device.name
    private fun end(well: Boolean) { val first = synchronized(random) { val was = shut; shut = true; !was }; runCatching { socket.close() }; runCatching { events?.close() }; if (first) gone(well) }
    /** Says goodbye first. The one who closes hears nothing of it. */
    override fun close() { if (!shut) runCatching { socket.soTimeout = 1500; ask("TEARDOWN", bad = true) }; synchronized(random) { shut = true }; runCatching { socket.close() }; runCatching { events?.close() } }

    companion object { private const val PLIST = "application/x-apple-binary-plist"
        private const val NO = "%s didn't let 1-wave in. In the Home app on an iPhone, allow speaker access for everyone on the same network"
        /** From its decibels, -30 to 0, and -144 for silence. */
        fun loud(db: Double) = if (db < -30) 0f else ((db + 30) / 30).toFloat().coerceIn(0f, 1f)
    }
}
