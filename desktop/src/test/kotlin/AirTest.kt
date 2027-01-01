package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.cast.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.*
import java.math.BigInteger
import java.net.*
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

/** AirPlay, against a made-up speaker that does what a HomePod mini did when it was listened to: it knows the code, asks for the time before it says yes, and opens every packet. */
class AirTest {
    companion object { val dir = File("build/air-${ProcessHandle.current().pid()}").absoluteFile.apply { mkdirs() }; @AfterClass @JvmStatic fun away() { dir.deleteRecursively() }
        fun sound(n: String, hz: Int, secs: Int): File = File(dir, n).also { if (!it.exists()) assertEquals(0, ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "aevalsrc=0.4*sin($hz*2*PI*t)|0.3*sin(${hz * 2}*PI*t):s=44100:d=$secs", "-sample_fmt", "s16", it.path).inheritIO().start().waitFor()) }
        fun plain(f: File): ByteArray = ProcessBuilder("ffmpeg", "-v", "error", "-i", f.path, "-f", "s16le", "-").start().inputStream.readBytes() }

    class Box(/** Nothing reaches the other side by itself: a firewall. */ val walled: Boolean = false, val code: String = "3939") : Closeable {
        private val here = InetAddress.getByName("127.0.0.1"); val door = ServerSocket(0, 5, here); val device = CastDevice("air:1", "Desk", "HomePod mini", "127.0.0.1", door.localPort, false, true)
        private val udp = DatagramSocket(0, here); val control = DatagramSocket(0, here); private val clock = DatagramSocket(0, here)
        val told = CopyOnWriteArrayList<String>(); /** Held, or they would be closed when memory is tidied up. */ private val events = CopyOnWriteArrayList<Socket>(); var volume = -18.0; @Volatile var line: Socket? = null; @Volatile private var key: ByteArray? = null; private var theirs = 0
        class Piece(val number: Int, val frame: Long, val marked: Boolean, val sound: ByteArray); val got = ArrayList<Piece>(); val again = CopyOnWriteArrayList<Int>(); @Volatile var beat: Pair<Long, Long>? = null; @Volatile var time = 0L; var visits = 0
        fun all() = synchronized(got) { ByteArrayOutputStream().also { o -> got.forEach { o.write(it.sound) } }.toByteArray() }
        private fun thread(f: () -> Unit) = Thread { runCatching(f).onFailure { if (it !is IOException) it.printStackTrace() } }.apply { isDaemon = true; start() }
        init { thread { while (true) { val s = door.accept(); line = s; visits++; thread { talk(s) } } }
            thread { val p = DatagramPacket(ByteArray(2000), 2000); while (true) { p.length = 2000; udp.receive(p); val b = p.data.copyOf(p.length); val h = ByteBuffer.wrap(b); val x = Seal.nonce(0).also { System.arraycopy(b, b.size - 8, it, 4, 8) }
                val c = javax.crypto.Cipher.getInstance("ChaCha20-Poly1305"); c.init(2, javax.crypto.spec.SecretKeySpec(key, "ChaCha20"), javax.crypto.spec.IvParameterSpec(x)); c.updateAAD(b, 4, 8); val s = c.doFinal(b, 12, b.size - 20); for (i in s.indices step 2) { val y = s[i]; s[i] = s[i + 1]; s[i + 1] = y }
                synchronized(got) { got += Piece(h.getShort(2).toInt() and 0xFFFF, h.getInt(4).toLong() and 0xFFFFFFFFL, b[1].toInt() and 128 != 0, s) } } }
            thread { val p = DatagramPacket(ByteArray(2000), 2000); while (true) { p.length = 2000; control.receive(p); val h = ByteBuffer.wrap(p.data); when (p.data[1].toInt() and 127) { 0x54 -> beat = (h.getInt(4).toLong() and 0xFFFFFFFFL) to h.getLong(8); 0x56 -> again += h.getShort(6).toInt() and 0xFFFF } } } }
        @Volatile private var speaks: SealedLine? = null; val offers = CopyOnWriteArrayList<Map<*, *>>()
        fun touch(what: String, vararg more: Pair<String, Any>) { val b = Plist.write(mapOf("type" to "sendMediaRemoteCommand", "value" to what, *more)); val l = speaks!!; l.write("POST /command RTSP/1.0\r\nCSeq: 5\r\nContent-Length: ${b.size}\r\n\r\n".toByteArray() + b); val a = l.read()!!; assertEquals("RTSP/1.0 200 OK", a.first); assertEquals("5", a.heads["cseq"]) }
        fun state() = (offers.lastOrNull { it["type"] == "updateMRPlaybackState" }?.get("params") as Map<*, *>?)?.get("mrPlaybackState")
        fun miss(n: Int) = control.send(DatagramPacket(ByteBuffer.allocate(8).put(0x80.toByte()).put(0xD5.toByte()).putShort(1).putShort(n.toShort()).putShort(1).array(), 8, here, theirs))
        private fun num(vararg b: ByteArray) = BigInteger(1, Handshake.hash(*b))
        private fun talk(s: Socket) { val l = SealedLine(s); val salt = ByteArray(16) { it.toByte() }; val n = Handshake.N; val g = Handshake.G; val v = g.modPow(num(salt, Handshake.hash("Pair-Setup:$code".toByteArray())), n); val b = BigInteger(256, java.util.Random(7)); val pub = (num(Handshake.wide(n), Handshake.wide(g)) * v + g.modPow(b, n)).mod(n); var shared = ByteArray(0)
            while (true) { val q = l.read() ?: return; val (how, _, proto) = q.first.split(' '); var body = ByteArray(0); var then = {}; told += "$how ${q.heads["rtp-info"].orEmpty()} ${if (q.heads["content-type"] == "text/parameters") q.body.decodeToString().trim() else ""}"
                fun map(k: String) = (Plist.read(q.body) as Map<*, *>)[k]
                when { "/pair-setup" in q.first -> { val m = Handshake.unpack(q.body); if (m.getValue(6)[0].toInt() == 1) { assertEquals(16, m.getValue(19)[0].toInt()); body = Handshake.pack(6 to byteArrayOf(2), 2 to salt, 3 to Handshake.wide(pub)) } else { val a = BigInteger(1, m.getValue(3)); shared = Handshake.hash(Handshake.plain((a * v.modPow(num(Handshake.wide(a), Handshake.wide(pub)), n)).modPow(b, n)))
                        val hn = Handshake.hash(Handshake.plain(n)); val hg = Handshake.hash(Handshake.plain(g)); val want = Handshake.hash(ByteArray(64) { (hn[it].toInt() xor hg[it].toInt()).toByte() }, Handshake.hash("Pair-Setup".toByteArray()), salt, m.getValue(3), Handshake.plain(pub), shared)
                        if (want.contentEquals(m[4])) { body = Handshake.pack(6 to byteArrayOf(4), 4 to Handshake.hash(m.getValue(3), want, shared)); then = { l.seal(Seal.key(shared, "Control-Salt", "Control-Read-Encryption-Key"), Seal.key(shared, "Control-Salt", "Control-Write-Encryption-Key")) } } else body = Handshake.pack(6 to byteArrayOf(4), 7 to byteArrayOf(2)) } }
                    "/info" in q.first -> body = Plist.write(mapOf("name" to "Desk", "initialVolume" to volume))
                    how == "SETUP" && map("streams") == null -> { val e = ServerSocket(0, 1, here); val at = (map("timingPort") as Long).toInt(); thread { val x = SealedLine(e.accept().also { events += it }); x.seal(Seal.key(shared, "Events-Salt", "Events-Write-Encryption-Key"), Seal.key(shared, "Events-Salt", "Events-Read-Encryption-Key")); speaks = x }; if (!walled) thread { time = ask(at) }; body = Plist.write(mapOf("eventPort" to e.localPort, "skipRecord" to true)) }
                    how == "SETUP" -> { val m = (map("streams") as List<*>)[0] as Map<*, *>; key = m["shk"] as ByteArray; theirs = (m["controlPort"] as Long).toInt(); while (time == 0L) Thread.sleep(20); body = Plist.write(mapOf("streams" to listOf(mapOf("type" to 96, "dataPort" to udp.localPort, "controlPort" to control.localPort)))) }
                    how == "GET_PARAMETER" -> body = "volume: $volume\r\n".toByteArray()
                    how == "SET_PARAMETER" -> q.body.decodeToString().takeIf { it.startsWith("volume:") }?.let { volume = it.substringAfter(':').trim().toDouble() }
                    "/command" in q.first -> offers += Plist.read(q.body) as Map<*, *>
                    how == "FLUSH" -> synchronized(got) { got.clear() } }
                l.write("$proto 200 OK\r\nCSeq: ${q.heads["cseq"]}\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray() + body); then(); if (how == "TEARDOWN") { s.close(); return } } }
        private fun ask(port: Int): Long { clock.soTimeout = 2000; clock.send(DatagramPacket(ByteBuffer.allocate(32).put(0x80.toByte()).put(0xD2.toByte()).putShort(7).putInt(0).putLong(0).putLong(0).putLong(77).array(), 32, here, port)); val p = DatagramPacket(ByteArray(64), 64); do { clock.receive(p) } while (p.length < 32); val b = ByteBuffer.wrap(p.data); assertEquals(77L, b.getLong(8)); return b.getLong(16) }
        override fun close() { door.close(); line?.close(); udp.close(); control.close(); clock.close() }
    }
    private class Room(val box: Box, val cast: Cast, val player: Player, val said: List<String>)
    private suspend fun till(what: String, secs: Int = 12, ok: () -> Boolean) { val t = System.nanoTime(); while (!ok()) { if (System.nanoTime() - t > secs * 1e9) fail("never: $what"); delay(20) } }
    private fun with(box: Box = Box(), stream: (Track) -> Stream = { Stream(it.id, it.quality.orEmpty()) }, f: suspend Room.() -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + SupervisorJob()); val home = File(dir, "app${System.nanoTime()}"); val said = ArrayList<String>()
        val pf = object : Shots.Base(Form.Desk, home) { override fun decoded(address: String, most: Int) = Decoded({ a, _ -> ProcessBuilder(listOf("ffmpeg") + a).start() }, { null }, address, most) }
        val cast = Cast(Shots.Mute(), pf, SongCache(File(home, "songs"), s) { 1L shl 30 }, { it.id }, s) { it.art }; cast.say = { said += it }; val p = Player(cast, s, Library(home, s), { t, _ -> stream(t) }); cast.mover = p::move; cast.touched = { t -> when (t) { Touch.Play -> if (!p.state.value.playing) p.resume(); Touch.Pause -> p.pause(); Touch.Toggle -> p.toggle(); Touch.Next -> p.next(); Touch.Previous -> p.previous() } }
        try { Room(box, cast, p, said).f() } finally { cast.release(); s.cancel(); box.close() } }
    private fun track(f: File, n: String, secs: Int) = Track(f.path, n, listOf(Ref("Asha Rao")), Ref("First Light"), null, secs, source = Source.File, quality = "FLAC 16-bit 44.1 kHz")
    private val a by lazy { track(sound("a.flac", 440, 3), "Paper Boats", 3) }; private val b by lazy { track(sound("b.flac", 660, 3), "Neon Rivers", 3) }; private val long by lazy { track(sound("long.flac", 330, 30), "Long", 30) }
    private suspend fun Room.go(vararg t: Track) { cast.connect(box.device); till("connected") { cast.on != null || said.isNotEmpty() }; assertEquals(emptyList<String>(), said); player.play(t.toList()); till("heard") { cast.playing && !cast.waiting } }

    @Test fun oneSongAfterTheOther() = with { go(a, b); assertTrue("so soon: ${player.positionMs}", player.positionMs < 400); till("second song") { player.queue.value.index == 1 }; assertTrue("at ${player.positionMs}", player.positionMs < 400); till("the end") { !player.state.value.playing }; assertEquals(emptyList<String>(), said); assertNull(player.state.value.error) }
    @Test fun bitForBit() = with { val w = plain(File(a.id)) + plain(File(b.id)); go(a, b); till("all sent") { box.all().size >= w.size }; assertArrayEquals(w, box.all().copyOf(w.size)); val l = synchronized(box.got) { box.got.toList() }
        assertTrue(l.first().marked); assertEquals(1, l.count { it.marked }); assertTrue(l.zipWithNext().all { (x, y) -> y.frame - x.frame == 352L && y.number == (x.number + 1 and 0xFFFF) }) }
    @Test fun pausesAndJumps() = with { go(long); delay(700); player.pause(); val at = player.positionMs; till("silent") { box.told.last { "feedback" !in it }.startsWith("FLUSH") || box.got.isEmpty() }; delay(600); assertEquals(0, box.got.size); assertEquals(at, player.positionMs)
        player.resume(); till("on again") { !cast.waiting }; val first = box.all().copyOf(40_000); val w = plain(File(long.id)); val spot = (at * 44.1).toInt() * 4; assertTrue("from the same place", (spot - 400 * 4..spot + 400 * 4 step 4).any { it >= 0 && w.copyOfRange(it, it + 40_000).contentEquals(first) })
        player.seek(20_000); till("jumped") { !cast.waiting }; assertEquals(20_000.0, player.positionMs.toDouble(), 300.0)
        // What is heard by the speaker's own reckoning is what the player says.
        val (frame, _) = box.beat!!; val heard = (frame - box.got.first().frame) / 44.1 + 20_000; assertEquals(heard, player.positionMs.toDouble(), 1300.0) }
    @Test fun songsOfTheInternetAndRadio() { val song = File(dir, "web.webm").also { assertEquals(0, ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", a.id, "-c:a", "libopus", it.path).inheritIO().start().waitFor()) }.readBytes(); val air = File(dir, "air.mp3").also { assertEquals(0, ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", long.id, it.path).inheritIO().start().waitFor()) }.readBytes()
        val http = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
            createContext("/song") { x -> val r = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!; val from = r.groupValues[1].toInt(); val to = minOf(r.groupValues[2].toInt(), song.size - 1); x.responseHeaders["Content-Range"] = "bytes $from-$to/${song.size}"; x.sendResponseHeaders(206, to - from + 1L); x.responseBody.use { it.write(song, from, to - from + 1) } }
            createContext("/radio") { x -> x.responseHeaders["Content-Type"] = "audio/mpeg"; x.sendResponseHeaders(200, 0); x.responseBody.use { it.write(air); it.flush(); Thread.sleep(20_000) } }; start() }
        val at = "http://127.0.0.1:${http.address.port}"
        with(stream = { t -> Stream("$at/${t.id}", if (t.live) "" else "Opus", 160) }) { go(Track("song", "Tube", seconds = 3)); assertTrue("it sounds", box.all().any { it > 50 }); player.play(listOf(Track("radio", "FM", source = Source.Radio))); till("the station") { player.queue.value.current?.id == "radio" && cast.playing && !cast.waiting && cast.positionMs in 200..3000 }; assertTrue("it sounds", box.all().any { it > 50 }); player.pause(); delay(300); player.resume(); till("on again") { cast.playing && !cast.waiting }; assertNull(player.state.value.error); assertEquals(emptyList<String>(), said) }
        http.stop(0) }
    @Test fun touchesOnTheSpeaker() = with { go(long, a, b); till("offered") { box.offers.any { it["type"] == "updateMRNowPlayingClient" } }; val c = ((box.offers.first { it["type"] == "updateMRSupportedCommands" }["params"] as Map<*, *>).values.first() as List<*>).map { (Plist.read(it as ByteArray) as Map<*, *>)["kCommandInfoCommandKey"] }; assertEquals(listOf(5L, 4L, 2L, 1L, 0L), c); assertEquals(1L, box.state())
        box.touch("paus"); till("paused") { !player.state.value.playing }; till("it knows") { box.state() == 2L }; box.touch("play"); till("on") { cast.playing && !cast.waiting }; till("it knows that too") { box.state() == 1L }; box.touch("plps"); till("one key for both") { !player.state.value.playing }; box.touch("plps"); till("on again") { player.state.value.playing }
        box.touch("nitm"); till("next") { player.queue.value.index == 1 }; box.touch("pitm"); till("back") { player.queue.value.index == 0 }; box.touch("dvlc", "params" to mapOf("volume" to 0.5)); till("turned over there") { player.volume == 0.5f }; assertEquals("and left alone", -18.0, box.volume, 0.0); box.touch("what"); assertNotNull(cast.on) }
    @Test fun loudness() = with { go(long); assertEquals(0.4f, player.volume, 0.01f); assertTrue("nobody is startled", box.told.none { "volume: " in it && it.startsWith("SET") }); player.volume(0.7f); till("louder") { box.volume == -9.0 }; player.mute(); till("mute") { box.volume == -144.0 }; player.mute(); till("as before") { box.volume == -9.0 } }
    @Test fun whatTheWifiLostIsSentAgain() = with { go(long); val n = synchronized(box.got) { box.got[box.got.size / 2].number }; box.miss(n); till("again") { n in box.again } }
    @Test fun aBrokenLineIsMended() = with { go(long); delay(500); val at = player.positionMs; box.line!!.apply { setSoLinger(true, 0); close() }; till("noticed") { cast.lost }; till("mended") { !cast.lost && !cast.waiting }; assertEquals(2, box.visits); assertTrue(player.state.value.playing); assertTrue("at ${player.positionMs} after $at", player.positionMs in at - 100..at + 4000) }
    @Test fun somebodyElseTakesIt() = with { go(long); box.line!!.shutdownOutput(); till("left alone") { cast.on == null }; delay(700); assertEquals("not driven out again", 1, box.visits); assertFalse(player.state.value.playing) }
    @Test fun aFirewallIsNamed() = with(Box(walled = true)) { cast.connect(box.device); till("told", 14) { said.isNotEmpty() }; assertTrue(said[0], "firewall" in said[0] && "UDP port" in said[0]); assertNull(cast.on) }
    @Test fun aStrangerIsTurnedAway() = with(Box(code = "1234")) { cast.connect(box.device); till("told") { said.isNotEmpty() }; assertTrue(said[0], "didn't let 1-wave in" in said[0]) }
    @Test fun lists() { val m = mapOf("a" to 1L, "ü" to "Küche ♥", "long" to "x".repeat(300), "b" to true, "n" to false, "d" to -18.5, "l" to (0L..40L).toList(), "m" to mapOf("z" to (1L shl 40))); assertEquals(m, Plist.read(Plist.write(m))); val b = ByteArray(700) { it.toByte() }; assertArrayEquals(b, (Plist.read(Plist.write(mapOf("b" to b))) as Map<*, *>)["b"] as ByteArray); assertNull(Plist.read(ByteArray(60))); assertArrayEquals(b, Handshake.unpack(Handshake.pack(3 to b))[3]) }
    @Test fun whoCanBePlayedTo() { val f = "0x4A7FCA00,0x3C354BD0"; val d = CastDevice.air("Bureau", mapOf("features" to f, "model" to "AudioAccessory5,1", "deviceid" to "0A"), "h", 7000)!!; assertEquals("HomePod mini", d.model); assertFalse(d.screen); assertTrue(d.air); assertEquals("air:0A", d.id); assertNull("an old one", CastDevice.air("x", mapOf("features" to "0x445F8A00,0x340"), "h", 7000)); assertNull(CastDevice.air("x", emptyMap(), "h", 7000)) }
}
