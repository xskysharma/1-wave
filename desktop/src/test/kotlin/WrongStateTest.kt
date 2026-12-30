package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.*
import kotlin.math.*

/** What the buttons and the bar say when things happen at the wrong moment. */
class WrongStateTest {
    private class Fake : Engine { override var listener: Engine.Listener? = null; var at = 0L; var on = false; var loud = 1f; val got = ArrayList<Pair<String, Long>>()
        override val playing get() = on; override var waiting = false; override val positionMs get() = at; override val durationMs = 200_000L; override val bufferedMs = 0L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { if (p != null) got += p.track.id to startMs; at = startMs; on = play && p != null }
        override fun next(p: Playable?) {}; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { at = ms }; override fun volume(v: Float) { loud = v }; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {} }
    private fun song(id: String) = Track(id, id.uppercase(), seconds = 200, source = Source.File); private val a = song("a"); private val b = song("b"); private val c = song("c"); private val d = song("d"); private val ya = a.copy(source = Source.YouTube)
    private class Room(val p: Player, val e: Fake, val l: Library, val s: CoroutineScope) { var gate: CompletableDeferred<Unit>? = null; var bad: (String) -> Boolean = { false }; var gone: (String) -> Boolean = { false }; var asked = 0 }
    private fun with(before: (File) -> Unit = {}, f: suspend Room.() -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val dir = File(System.getProperty("java.io.tmpdir"), "wrong${System.nanoTime()}"); val e = Fake(); before(dir); val l = Library(dir, CoroutineScope(Dispatchers.IO)); lateinit var r: Room
        val p = Player(e, s, l, { t, _ -> r.asked++; r.gate?.await(); if (r.gone(t.id)) throw Unplayable("This song is private"); if (r.bad(t.id)) throw IOException("No connection"); Stream("/x/${t.id}", "FLAC") }); r = Room(p, e, l, s); r.f(); s.cancel(); dir.deleteRecursively(); Unit }
    private suspend fun settle() = delay(60)

    @Test fun previousTwiceDoesNotWakeTheOldSong() = with { p.play(listOf(a, b), 1); settle(); gate = CompletableDeferred(); p.previous(); settle(); p.previous(); settle(); assertFalse("the old song sounds", e.on); assertTrue(p.state.value.playing && p.state.value.waiting); p.resume(); assertFalse(e.on); gate!!.complete(Unit); settle(); assertEquals("a" to 0L, e.got.last()); assertTrue(e.on) }
    @Test fun aTapAtTheSeamSkipsOneSongOnly() = with { p.play(listOf(a, b, c, d)); settle(); p.ended(); p.next(); settle(); assertEquals("ended", 1, p.queue.value.index); p.advanced(); p.next(); settle(); assertEquals("advanced", 2, p.queue.value.index); assertEquals("c", e.got.last().first) }
    @Test fun withoutNetworkTheQueueKeepsItsPlace() = with { p.play(listOf(ya, b, c, d)); settle(); p.seek(70_000); bad = { true }; e.listener!!.failed(a, "The connection broke off"); delay(1500); assertEquals("No connection", p.state.value.error); assertTrue("gave up", p.state.value.playing && p.state.value.waiting); assertFalse(e.on); assertEquals(0, p.queue.value.index); assertEquals(70_000L, p.positionMs)
        p.seek(50_000); assertEquals(50_000L, p.positionMs); bad = { false }; p.resume(); settle(); assertEquals("a" to 50_000L, e.got.last()); assertNull(p.state.value.error) }
    @Test fun aSongThatFailsWhilePausedStaysPaused() = with { p.play(listOf(a, b)); settle(); e.at = 60_000; p.pause(); p.failed(a, "The connection broke off"); settle(); assertFalse("plays by itself", e.on || p.state.value.playing); assertEquals(60_000L, p.positionMs); p.resume(); settle(); assertEquals("a" to 60_000L, e.got.last()); assertTrue(e.on) }
    /** Cleared by mistake, the songs come back in their order; cleared for good, shuffling back does not bring them either. */
    @Test fun whatWasClearedComesBackOnlyWhenAsked() = with { p.play(listOf(a, b, c, d), 1); settle(); val gone = p.clearUpNext(); assertEquals(listOf(c, d), gone); assertEquals(listOf(a, b), p.queue.value.tracks); assertEquals(b, p.queue.value.current); assertTrue(e.on); p.bring(gone); assertEquals(listOf(a, b, c, d), p.queue.value.tracks); assertEquals(b, p.queue.value.current)
        p.jump(0); settle(); p.toggleShuffle(); val mixed = p.clearUpNext(); assertEquals(3, mixed.size); p.toggleShuffle(); assertEquals(listOf(a), p.queue.value.tracks); assertTrue(p.clearUpNext().isEmpty())
        p.toggleShuffle(); p.bring(mixed); assertEquals(listOf(a) + mixed, p.queue.value.tracks); p.toggleShuffle(); assertEquals(setOf(a, b, c, d), p.queue.value.tracks.toSet()); assertEquals(a, p.queue.value.current) }
    /** Since "Retry interrupted playback without skipping songs" only the listener skips: a song that can't be had waits, with its reason, and nothing is tried behind his back. */
    @Test fun aSongThatIsGoneWaitsForTheListener() = with { gone = { it == "a" }; p.play(listOf(a, b)); delay(2500); assertEquals(0, p.queue.value.index); assertFalse(p.state.value.playing); assertEquals("This song is private", p.state.value.error); assertEquals("asked too often", 2, asked); p.next(); settle(); assertEquals("b" to 0L, e.got.last()); assertNull(p.state.value.error) }
    @Test fun itGoesOnByItselfWhenTheLineIsBack() = with { p.play(listOf(ya, b)); settle(); e.at = 60_000; bad = { true }; e.listener!!.broke(ya, "The connection broke off"); settle(); assertTrue(p.state.value.waiting); assertFalse(e.on); bad = { false }; delay(2300); assertEquals("a" to 60_000L, e.got.last()); assertTrue(e.on); assertNull(p.state.value.error) }
    @Test fun pauseEndsTheWaitForTheLine() = with { bad = { true }; p.play(listOf(ya, b)); settle(); assertTrue(p.state.value.playing); p.pause(); assertFalse(p.state.value.playing); bad = { false }; delay(2300); assertTrue(e.got.isEmpty()); p.resume(); settle(); assertTrue(e.on) }
    @Test fun unpluggedWhileLoadingItStaysSilent() = with { gate = CompletableDeferred(); p.play(listOf(ya)); settle(); e.listener!!.silenced(); settle(); gate!!.complete(Unit); settle(); assertFalse(e.on || p.state.value.playing); assertTrue(e.got.isEmpty()) }
    /** The listing says 200 seconds, the sound has 188: after one new try the queue goes on. */
    @Test fun aSongShorterThanItsListingIsOver() = with { p.play(listOf(ya, b)); settle(); e.at = 188_000; p.ended(); settle(); assertEquals("a" to 188_000L, e.got.last()); p.ended(); settle(); assertEquals("b" to 0L, e.got.last()); assertNull(p.state.value.error) }
    @Test fun stopEndsTheSleepTimer() = with { p.play(listOf(a)); settle(); p.sleep(0); settle(); p.stop(); p.play(listOf(b)); settle(); val loud = l.data.value.settings.volume; delay(1500); assertEquals(loud, e.loud, 0f); assertNull(p.state.value.sleepAt) }
    @Test fun pauseHoldsWhileABadSongIsSteppedOver() = with { bad = { it == "a" }; p.play(listOf(a, b)); settle(); assertNotNull(p.state.value.error); p.pause(); delay(1500); assertEquals(0, p.queue.value.index); assertFalse(p.state.value.playing); assertFalse(e.on) }
    private val r1 = Track("http://r/1", "One", source = Source.Radio); private val r2 = Track("http://r/2", "Two", source = Source.Radio)
    @Test fun previousGoesToTheStationBefore() = with { p.play(listOf(r1, r2), 1); settle(); e.at = 60_000; p.previous(); settle(); assertEquals(0, p.queue.value.index) }
    @Test fun theRadioGoesOnLive() = with({ Library(it, CoroutineScope(Dispatchers.IO)).run { keepQueue(QueueState(listOf(r1), 0), 3_600_000); save() } }) { p.resume(); settle(); assertEquals(r1.id to 0L, e.got.last()) }
    @Test fun waitingIsNotListening() = with { l.settings { it.copy(learns = true) }; p.play(listOf(a, b)); settle(); e.waiting = true; delay(3100); p.next(); settle(); assertEquals(emptyList<Passed>(), l.data.value.passed) }
    @Test fun theVolumeStaysMineWhileItFades() = with { p.play(listOf(a)); settle(); p.volume(1f); p.sleep(0); settle(); p.volume(0.2f); delay(1100); assertTrue("${e.loud}", e.loud <= 0.2f) }
    @Test fun aSecondBreakIsMendedToo() = with { p.play(listOf(a, b)); settle(); e.at = 60_000; p.failed(a, "x"); settle(); assertEquals(2, e.got.size); repeat(56) { delay(200); e.at += 200 }; e.at = 90_000; p.failed(a, "x"); settle(); assertEquals("a" to 90_000L, e.got.last()); assertNull(p.state.value.error) }

    // ---- the real engine
    private open class Tape : FfmpegEngine.Output { @Volatile var n = 0; @Volatile var loud = 0; override val bits = 32; override val delayFrames = 0
        override fun write(b: FloatArray, frames: Int) { n += frames; if ((0 until frames * 2).any { abs(b[it]) > 1e-3f }) loud += frames; Thread.sleep(5) }; override fun hold(on: Boolean) {}; override fun flush() {}; override fun close() {} }
    private val dir = File(System.getProperty("java.io.tmpdir"), "wrong-engine").apply { mkdirs() }
    private fun wave(sec: Int): ByteArray { val n = sec * 48_000; val b = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(48000).putInt(192000).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
        for (i in 0 until n) { val x = (16000 * sin(2 * PI * 440 * i / 48000)).roundToInt().toShort(); b.putShort(x).putShort(x) }; return b.array() }
    private class Ear : Engine.Listener { val said = LinkedBlockingQueue<String>(); override fun advanced() { said += "advanced" }; override fun ended() { said += "ended" }; override fun failed(track: Track, message: String) { said += "failed $message" }; override fun changed() {}; override fun measured(track: Track, lufs: Double) {}; fun next(s: Long = 15) = said.poll(s, TimeUnit.SECONDS) ?: "nothing" }
    private fun engine(e: Ear, open: (Int, Int) -> FfmpegEngine.Output) = FfmpegEngine("ffmpeg", SongCache(File(dir, "c${System.nanoTime()}"), CoroutineScope(Dispatchers.IO), { 1L shl 30 }), { it.id }, open).apply { listener = e }
    private fun file(sec: Int) = File(dir, "w$sec.wav").apply { writeBytes(wave(sec)) }.let { Playable(Track(it.path, it.name, seconds = sec, source = Source.File), Stream(it.path, "WAV")) }
    private fun serve(f: (com.sun.net.httpserver.HttpExchange) -> Unit) = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply { executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }; createContext("/") { x -> runCatching { f(x) }; x.close() }; start() }

    @Test fun pulledToTheVeryEndItIsOver() { val ear = Ear(); val e = engine(ear) { _, _ -> Tape() }; e.load(file(8), 0, true); Thread.sleep(400); e.seek(8000); assertEquals("ended", ear.next()); e.release() }
    @Test fun withoutADeviceThePlaceStays() { val ear = Ear(); val e = engine(ear) { _, _ -> throw IOException("none found") }; e.load(file(8), 3000, true); assertTrue(ear.next().startsWith("failed")); assertTrue("${e.positionMs}", e.positionMs in 3000L..3100L); e.release() }
    @Test fun aDeviceThatGoesAwayIsOpenedAnew() { val ear = Ear(); var opened = 0; val e = engine(ear) { _, _ -> opened++; val first = opened == 1; object : Tape() { override fun write(b: FloatArray, frames: Int) { if (first && n > 20_000) throw IOException("gone"); super.write(b, frames) } } }; e.load(file(4), 0, true); assertEquals("ended", ear.next()); assertEquals(2, opened); e.release() }
    @Test fun aStationThatDropsIsNotOver() { val w = wave(3); val s = serve { x -> x.sendResponseHeaders(200, 0); x.responseBody.use { it.write(w) } }; val u = "http://127.0.0.1:${s.address.port}/live"; val ear = Ear(); val e = engine(ear) { _, _ -> Tape() }; e.load(Playable(Track(u, "R", source = Source.Radio), Stream(u, "Radio")), 0, true); val x = ear.next(); assertTrue(x, x.startsWith("failed")); e.release(); s.stop(0) }
    @Test fun pausedWhileDryItStaysSilent() { val all = wave(20); val gate = CountDownLatch(1); val s = serve { x -> val from = Regex("bytes=(\\d+)").find(x.requestHeaders.getFirst("Range"))!!.groupValues[1].toInt(); if (from > 0) gate.await(); val k = min(all.size, from + 524_288); x.responseHeaders.add("Content-Range", "bytes $from-${k - 1}/${all.size}"); x.sendResponseHeaders(206, (k - from).toLong()); x.responseBody.use { it.write(all, from, k - from) } }
        val u = "http://127.0.0.1:${s.address.port}/g.wav"; val t = Tape(); val e = engine(Ear()) { _, _ -> t }; e.load(Playable(Track(u, "g", seconds = 20, source = Source.Archive), Stream(u, "WAV")), 0, true); val until = System.nanoTime() + 10e9.toLong(); while ((t.n == 0 || !e.waiting) && System.nanoTime() < until) Thread.sleep(10); Thread.sleep(200); assertTrue(e.waiting)
        e.pause(); val was = t.n; gate.countDown(); Thread.sleep(1500); val more = t.n - was; e.release(); s.stop(0); assertEquals("frames after the pause", 0, more) }
}
