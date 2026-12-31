package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.cast.*
import app.bbmplay.data.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.*
import java.net.*
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.*

/** Casting, against a made-up device that speaks the same protocol. It fetches what it is told to play, as a real one does. A real one was never at hand. */
class CastTest {
    companion object {
        val dir = File("build/cast-${ProcessHandle.current().pid()}").absoluteFile.apply { mkdirs() }
        fun sound(name: String, vararg how: String, secs: Int = 5): File = File(dir, name).also { f -> if (!f.exists()) { val p = ProcessBuilder(listOf("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=440:duration=$secs") + how + f.path).inheritIO().start(); assertEquals(0, p.waitFor()) } }
        val tls: SSLContext by lazy { val f = File(dir, "keys.p12"); f.delete(); assertEquals(0, ProcessBuilder(File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "a", "-keyalg", "RSA", "-dname", "CN=cast", "-storetype", "PKCS12", "-keystore", f.path, "-storepass", "secret").redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() })
            val k = java.security.KeyStore.getInstance("PKCS12").apply { f.inputStream().use { load(it, "secret".toCharArray()) } }; SSLContext.getInstance("TLS").apply { init(KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(k, "secret".toCharArray()) }.keyManagers, null, null) } }
        @AfterClass @JvmStatic fun away() { dir.deleteRecursively() }
    }

    /** The device: one song and what follows it, in real time. */
    class Box(val keepsQueue: Boolean = true, /** Whether an app may be started there. */ val lets: Boolean = true) : Closeable {
        val door = tls.serverSocketFactory.createServerSocket(0, 5, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
        val device = CastDevice("box", "Living Room", "Chromecast", "127.0.0.1", door.localPort)
        val told = CopyOnWriteArrayList<JsonObject>(); val got = java.util.concurrent.ConcurrentHashMap<String, ByteArray>(); val types = java.util.concurrent.ConcurrentHashMap<String, String>()
        /** The kinds it can't play. */ val refuses = HashSet<String>()
        var running = false; var volume = 0.4; var line: Socket? = null; private var out: OutputStream? = null; private var peer = ""
        class It(val id: Int, val media: JsonElement)
        var items = ArrayList<It>(); var now = 0; var state = "IDLE"; var at = 0.0; var since = 0L; var session = 0; private var ids = 0; private var count = 0
        val place get() = at + if (state == "PLAYING") (System.nanoTime() - since) / 1e9 else 0.0
        private val length get() = items.getOrNull(now)?.media["duration"].str?.toDouble() ?: 1e9
        init { Thread { while (true) { val s = try { door.accept() } catch (_: IOException) { break }; line = s; Thread { runCatching { talk(s) } }.apply { isDaemon = true; start() } } }.apply { isDaemon = true; start() }
            Thread { while (!door.isClosed) { Thread.sleep(50); synchronized(this) { if (state == "PLAYING" && place >= length) { if (now < items.lastIndex) { now++; at = 0.0; since = System.nanoTime(); fetch(); status() } else { state = "IDLE"; status(why = "FINISHED") } } } } }.apply { isDaemon = true; start() } }
        private fun fetch() { val m = items[now].media; val u = m["contentId"].str!!; if (got.containsKey(u)) return; val c = URL(u).openConnection() as HttpURLConnection; c.setRequestProperty("Range", "bytes=0-"); assertEquals(206, c.responseCode); got[u] = c.inputStream.readBytes(); types[u] = c.contentType }
        private fun say(space: String, from: String, o: JsonObject) { val b = Said(space, from, peer, o.toString()).bytes(); runCatching { synchronized(door) { DataOutputStream(out!!).apply { writeInt(b.size); write(b); flush() } } } }
        private fun host(id: Int = 0) = say(Wire.HOST, Wire.ROOT, buildJsonObject { put("type", "RECEIVER_STATUS"); put("requestId", id); putJsonObject("status") { if (running) putJsonArray("applications") { addJsonObject { put("appId", Cast.APP); put("sessionId", "s1"); put("transportId", "t1") } }; putJsonObject("volume") { put("level", volume); put("muted", false); put("controlType", "attenuation") } } })
        fun status(id: Int = 0, why: String? = null) = say(Wire.MEDIA, "t1", buildJsonObject { put("type", "MEDIA_STATUS"); put("requestId", id); putJsonArray("status") { if (session > 0) addJsonObject { put("mediaSessionId", session); put("playerState", state); put("currentTime", place); put("playbackRate", 1); why?.let { put("idleReason", it) }; items.getOrNull(now)?.let { put("currentItemId", it.id); put("media", it.media) } } } })
        @Synchronized fun quit() { running = false; items.clear(); state = "IDLE"; session = 0; host() }
        @Synchronized fun press(on: Boolean) { if (on) since = System.nanoTime() else at = place; state = if (on) "PLAYING" else "PAUSED"; status() }
        private fun talk(s: Socket) { val i = DataInputStream(s.getInputStream()); synchronized(door) { out = s.getOutputStream() }
            while (true) { val m = Said.read(ByteArray(i.readInt()).also { i.readFully(it) }); peer = m.from; val x = json.parseToJsonElement(m.text).jsonObject; if (m.space != Wire.BEAT) told += x; val id = x["requestId"].long?.toInt() ?: 0
                synchronized(this) { when (x["type"].str) { "PING" -> say(Wire.BEAT, m.to, buildJsonObject { put("type", "PONG") }); "LAUNCH" -> { host(id); if (lets) { running = true; host(id) } else { Thread.sleep(400); say(Wire.HOST, Wire.ROOT, buildJsonObject { put("type", "LAUNCH_ERROR"); put("requestId", id) }) } }
                    "GET_STATUS" -> if (m.space == Wire.HOST) host(id) else status(id)
                    "SET_VOLUME" -> { volume = x["volume"]["level"].str?.toDouble() ?: volume; host(id) }
                    "STOP" -> if (m.space == Wire.HOST) quit() else { state = "IDLE"; status(id, "CANCELLED") }
                    "LOAD" -> { val media = x["media"]!!; if (media["contentType"].str in refuses) say(Wire.MEDIA, "t1", buildJsonObject { put("type", "LOAD_FAILED"); put("requestId", id) }) else { items = arrayListOf(It(++ids, media)); now = 0; session = ++count; at = x["currentTime"].str?.toDouble() ?: 0.0; since = System.nanoTime(); state = if (x["autoplay"].str == "true") "PLAYING" else "PAUSED"; fetch(); status(id) } }
                    "PLAY" -> { since = System.nanoTime(); state = "PLAYING"; status(id) }; "PAUSE" -> { at = place; state = "PAUSED"; status(id) }; "SEEK" -> { at = x["currentTime"].str!!.toDouble(); since = System.nanoTime(); status(id) }
                    "QUEUE_INSERT" -> if (!keepsQueue) say(Wire.MEDIA, "t1", buildJsonObject { put("type", "INVALID_REQUEST"); put("requestId", id) }) else { x["items"].list.forEach { items += It(++ids, it["media"]!!) }; status(id) }
                    "QUEUE_GET_ITEM_IDS" -> say(Wire.MEDIA, "t1", buildJsonObject { put("type", "QUEUE_ITEM_IDS"); put("requestId", id); putJsonArray("itemIds") { items.forEach { add(it.id) } } })
                    "QUEUE_REMOVE" -> { val gone = x["itemIds"].list.map { it.long!!.toInt() }; items.removeAll { it.id in gone }; status(id) } } } } }
        override fun close() { door.close(); line?.close() }
        fun last(type: String) = told.last { it["type"].str == type }
    }
    private class Mine : Engine { override var listener: Engine.Listener? = null; var at = 0L; var on = false; var song: String? = null; var loud = 1f
        override val playing get() = on; override val waiting = false; override val positionMs get() = at; override val durationMs = 5000L; override val bufferedMs = 0L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { song = p?.track?.id; at = startMs; on = play && p != null; listener?.changed() }
        override fun next(p: Playable?) {}; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { at = ms }; override fun volume(v: Float) { loud = v }; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {}; override fun whole(p: Playable) = Decoded({ _, _ -> throw IOException() }, { null }, p.stream.url) }
    private class Room(val box: Box, val cast: Cast, val player: Player, val mine: Mine, val said: List<String>)
    private suspend fun till(what: String, secs: Int = 12, ok: () -> Boolean) { val t = System.nanoTime(); while (!ok()) { if (System.nanoTime() - t > secs * 1e9) fail("never: $what"); delay(20) } }
    private fun with(box: Box = Box(), stream: (Track) -> Stream = { Stream(it.id, it.quality.orEmpty()) }, f: suspend Room.() -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + SupervisorJob()); val home = File(dir, "app${System.nanoTime()}"); val mine = Mine(); val said = ArrayList<String>()
        val pf = object : Shots.Base(Form.Phone, home) { override fun decoded(address: String, most: Int) = Decoded({ a, _ -> ProcessBuilder(listOf("ffmpeg") + a).start() }, { null }, address, most) }
        val cast = Cast(mine, pf, SongCache(File(home, "songs"), s) { 1L shl 30 }, { it.id }, s) { it.art }; cast.say = { said += it }
        val p = Player(cast, s, Library(home, s), { t, _ -> stream(t) }); cast.mover = p::move
        try { Room(box, cast, p, mine, said).f() } finally { cast.release(); s.cancel(); box.close() } }
    private fun track(f: File, n: String, q: String = "FLAC 16-bit 44.1 kHz") = Track(f.path, n, listOf(Ref("Asha Rao")), Ref("First Light"), "https://example.org/$n.jpg", 5, source = Source.File, quality = q)
    private val a by lazy { track(sound("a.flac"), "Paper Boats") }; private val b by lazy { track(sound("b.flac"), "Neon Rivers") }; private val c by lazy { track(sound("c.mp3"), "Slow Garden", "MP3") }

    @Test fun goesOnAtTheSamePlaceAndComesBack() = with { player.play(listOf(a, b)); till("plays here") { mine.on }; mine.at = 1500; cast.connect(box.device); till("plays there") { box.state == "PLAYING" && !player.state.value.waiting }
        assertEquals(box.device, cast.on); assertNull("silent here", mine.song); assertTrue(player.state.value.playing); val l = box.last("LOAD"); assertEquals(1.5, l["currentTime"].str!!.toDouble(), 0.3); assertEquals("audio/flac", l["media"]["contentType"].str); val m = l["media"]["metadata"]
        assertEquals("Paper Boats", m["title"].str); assertEquals("Asha Rao", m["artist"].str); assertEquals("First Light", m["albumName"].str); assertEquals("https://example.org/Paper Boats.jpg", m["images"].at(0, "url").str)
        assertArrayEquals("bit for bit", File(a.id).readBytes(), box.got.values.first())
        player.pause(); till("paused there") { box.state == "PAUSED" }; player.seek(3000); till("jumped") { box.at == 3.0 }; player.resume(); till("on again") { box.state == "PLAYING" }; delay(500); assertEquals(box.place * 1000, player.positionMs.toDouble(), 250.0)
        cast.back(); till("back here") { mine.on && mine.song == a.id }; assertTrue("at ${mine.at}", mine.at in 3300..4200); assertNull(cast.on); till("quiet there") { !box.running }; assertEquals("nothing to complain of: $said", 0, said.size) }
    @Test fun theQueueGoesOn() = with { player.play(listOf(a, b, c)); till("here") { mine.on }; cast.connect(box.device); till("there") { box.state == "PLAYING" }; till("the next is waiting there") { box.items.size == 2 }
        // Another song is put in between: it takes the place of the one that waited.
        player.playNext(listOf(c)); till("changed", 6) { box.items.size == 2 && box.items[1].media["contentType"].str == "audio/mpeg" }
        till("second song") { player.queue.value.index == 1 }; assertEquals(1, box.now); assertEquals(1, box.told.count { it["type"].str == "LOAD" }); assertTrue(player.positionMs < 1500); till("third, by itself") { player.queue.value.index == 2 }; assertNull(player.state.value.error)
        player.next(); till("by hand") { player.queue.value.index == 3 && box.state == "PLAYING" && box.items.size == 1 }; till("the end", 10) { !player.state.value.playing }; assertNull(player.state.value.error); assertEquals(3, player.queue.value.index) }
    @Test fun withoutAQueueOverThere() = with(Box(keepsQueue = false)) { player.play(listOf(a, b)); till("here") { mine.on }; cast.connect(box.device); till("second") { player.queue.value.index == 1 && box.state == "PLAYING" }; assertEquals(2, box.told.count { it["type"].str == "LOAD" }) }
    @Test fun handsOverThere() = with { player.play(listOf(a, b)); till("here") { mine.on }; cast.connect(box.device); till("there") { box.state == "PLAYING" && cast.level != null }; assertEquals("nobody is startled", 0.4f, player.volume, 0.01f); assertTrue(box.told.none { it["type"].str == "SET_VOLUME" })
        player.volume(0.7f); till("louder") { box.volume > 0.69 }; assertEquals(1f, mine.loud); player.mute(); till("mute") { box.volume == 0.0 }; player.mute(); till("as before") { box.volume > 0.69 }
        delay(1600); box.press(false); till("paused with the remote") { !player.state.value.playing }; box.press(true); till("and on") { player.state.value.playing }
        box.quit(); till("closed over there") { cast.on == null }; delay(200); assertFalse("not suddenly loud here", mine.on); assertFalse(player.state.value.playing); player.resume(); till("here") { mine.on } }
    @Test fun aDeviceThatRefusesLeavesTheVolumeAlone() = with(Box(lets = false)) { player.play(listOf(a, b)); player.volume(0.8f); till("here") { mine.on }; cast.connect(box.device); till("asked") { box.told.any { it["type"].str == "LAUNCH" } }; delay(200)
        assertNotNull(cast.joining); assertEquals("the sound is still here", 0.8f, player.volume, 0.01f); till("refused") { cast.joining == null && said.isNotEmpty() }
        assertNull(cast.level); player.volume(0.6f); assertEquals(0.6f, mine.loud); assertEquals("and is kept", 0.6f, player.volume, 0.01f); assertTrue(mine.on); assertTrue(box.told.none { it["type"].str == "SET_VOLUME" }) }
    @Test fun aSongCanBeReadWhileItSoundsElsewhere() = with { player.play(listOf(a, b)); till("here") { mine.on }; cast.connect(box.device); till("there") { box.state == "PLAYING" }; val x = Playable(a, Stream(a.id, "FLAC")); assertNull("no crossfade over there", cast.whole(x)); assertNotNull("a video is still found by its sound", cast.read(x)) }
    @Test fun aBrokenLineIsMended() = with { val long = track(sound("long.flac", secs = 20), "Long").copy(seconds = 20); player.play(listOf(long)); till("here") { mine.on }; cast.connect(box.device); till("there") { box.state == "PLAYING" && !player.state.value.waiting }; val n = box.told.count { it["type"].str == "LOAD" }
        box.line!!.close(); till("noticed") { cast.lost }; till("mended") { !cast.lost }; delay(400); assertTrue(player.state.value.playing); assertEquals("the music never stopped", n, box.told.count { it["type"].str == "LOAD" }); assertEquals(box.place * 1000, player.positionMs.toDouble(), 400.0); player.pause(); till("still obeys") { box.state == "PAUSED" } }
    @Test fun whatItCantPlayIsDecoded() = with { val high = track(sound("high.flac", "-ar", "192000", "-sample_fmt", "s32"), "High", "FLAC 24-bit 192 kHz"); player.play(listOf(high)); till("here") { mine.on }; cast.connect(box.device); till("there") { box.state == "PLAYING" && box.got.isNotEmpty() }; assertEquals("audio/wav", box.last("LOAD")["media"]["contentType"].str)
        val w = File(dir, "got.wav").apply { writeBytes(box.got.values.first()) }; val said = ProcessBuilder("ffmpeg", "-i", w.path).redirectErrorStream(true).start().inputStream.reader().readText(); assertTrue(said, "96000 Hz, 2 channels" in said && "s24" in said || "96000 Hz, stereo" in said)
        // One it should know, and doesn't.
        box.refuses += "audio/flac"; player.play(listOf(a)); till("as WAV") { box.last("LOAD")["media"]["metadata"]["title"].str == "Paper Boats" && box.last("LOAD")["media"]["contentType"].str == "audio/wav" && player.state.value.playing && !player.state.value.waiting }; assertNull(player.state.value.error) }
    @Test fun songsOfTheInternetAndRadio() { val web = sound("web.webm", "-c:a", "libopus"); val data = web.readBytes(); val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
            createContext("/song") { x -> val r = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!; val from = r.groupValues[1].toInt(); val to = minOf(r.groupValues[2].toInt(), data.size - 1); x.responseHeaders["Content-Range"] = "bytes $from-$to/${data.size}"; x.sendResponseHeaders(206, to - from + 1L); x.responseBody.use { it.write(data, from, to - from + 1) } }
            createContext("/radio") { x -> x.responseHeaders["Content-Type"] = "audio/aacp"; x.sendResponseHeaders(200, 0); x.responseBody.use { it.write(ByteArray(5000) { 7 }) } }
            createContext("/list.m3u8") { x -> val t = "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\n#EXTINF:5,\nparts/1.aac?x=1\n".toByteArray(); x.sendResponseHeaders(200, t.size.toLong()); x.responseBody.use { it.write(t) } }; createContext("/parts/1.aac") { x -> x.sendResponseHeaders(200, 3); x.responseBody.use { it.write("abc".toByteArray()) } }; start() }
        val at = "http://127.0.0.1:${http.address.port}"
        with(stream = { t -> if (t.live) Stream("$at/${t.id}", "", hls = "m3u8" in t.id) else Stream("$at/song", "Opus", 160) }) { player.play(listOf(Track("yt", "Tube", seconds = 5), Track("radio", "FM", source = Source.Radio))); till("here") { mine.on }; cast.connect(box.device); till("there") { box.state == "PLAYING" && box.got.isNotEmpty() }; assertEquals("audio/webm", box.last("LOAD")["media"]["contentType"].str); assertArrayEquals(data, box.got.values.first())
            assertFalse("the phone hands it out itself", ":${http.address.port}/" in box.last("LOAD")["media"]["contentId"].str!!)
            player.play(listOf(Track("list.m3u8", "Waves", source = Source.Radio))); till("station") { box.last("LOAD")["media"]["streamType"].str == "LIVE" }; val u = box.last("LOAD")["media"]; assertEquals("aac", u["hlsSegmentFormat"].str); val l = URL(u["contentId"].str).readText().lines(); assertTrue("$l", l[1].contains("URI=\"http") && !l[1].contains("\"key\"")); assertEquals("abc", URL(l[3]).readText()) }
        http.stop(0) }
    @Test fun nobodyElseGetsIn() { val f = Larder(InetAddress.getByName("127.0.0.1")); val u = f.put { Larder.of("0123456789".toByteArray(), "audio/mpeg") }
        fun ask(u: String, range: String? = null, how: String = "GET"): Triple<Int, String, String?> { val c = URL(u).openConnection() as HttpURLConnection; c.requestMethod = how; range?.let { c.setRequestProperty("Range", it) }; val n = c.responseCode; return Triple(n, if (n < 400 && how == "GET") c.inputStream.readBytes().decodeToString() else "", c.getHeaderField("Content-Range") ?: c.getHeaderField("Content-Length")) }
        assertEquals(Triple(200, "0123456789", "10"), ask(u)); assertEquals(Triple(206, "234", "bytes 2-4/10"), ask(u, "bytes=2-4")); assertEquals(Triple(206, "89", "bytes 8-9/10"), ask(u, "bytes=-2")); assertEquals(416, ask(u, "bytes=10-").first); assertEquals(Triple(200, "", "10"), ask(u, how = "HEAD"))
        val p = URI(u).path.split('/'); assertEquals(404, ask(u.replace(p[1], "0".repeat(32))).first); assertEquals(404, ask(u.dropLast(1) + "99").first); f.close(); assertTrue(runCatching { ask(u) }.isFailure) }
    @Test fun readsWhatDevicesSay() { val o = ByteArrayOutputStream(); val d = DataOutputStream(o); fun name(s: String) { s.split('.').forEach { d.writeByte(it.length); d.writeBytes(it) }; d.writeByte(0) }
        d.writeShort(0); d.writeShort(0x8400); d.writeShort(0); d.writeShort(1); d.writeShort(0); d.writeShort(3); val at = o.size(); name("_googlecast._tcp.local"); d.writeShort(12); d.writeShort(1); d.writeInt(120); d.writeShort(8); val inst = o.size(); d.writeByte(5); d.writeBytes("Nest1"); d.writeShort(0xC000 or at)
        d.writeShort(0xC000 or inst); d.writeShort(16); d.writeShort(1); d.writeInt(120); val t = listOf("id=abc", "fn=Küche", "md=Nest Mini", "ca=4").map { it.toByteArray() }; d.writeShort(t.sumOf { it.size + 1 }); t.forEach { d.writeByte(it.size); d.write(it) }
        d.writeShort(0xC000 or inst); d.writeShort(33); d.writeShort(1); d.writeInt(120); d.writeShort(6 + 11); d.writeInt(0); d.writeShort(8009); val h = o.size(); d.writeByte(3); d.writeBytes("box"); d.writeByte(5); d.writeBytes("local"); d.writeByte(0); d.writeShort(0xC000 or h); d.writeShort(1); d.writeShort(1); d.writeInt(120); d.writeShort(4); d.write(byteArrayOf(192.toByte(), 168.toByte(), 1, 9))
        assertEquals(listOf(CastDevice("abc", "Küche", "Nest Mini", "192.168.1.9", 8009, false)), Finder.read(o.toByteArray(), "1.1.1.1")); assertEquals(emptyList<CastDevice>(), Finder.read(Finder.question(), "x")) }
}
