package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.data.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger

/** The music goes on when a source fails: with the same recording or not at all. Every server here is on this computer. */
class SparesTest {
    private fun t(title: String, by: String = "Adele", s: Int = 200, id: String = title + by + s, album: String? = null, source: Source = Source.YouTube, explicit: Boolean = false) = Track(id, title, listOf(Ref(by)), album?.let { Ref(it) }, seconds = s, source = source, explicit = explicit)
    private fun dir() = File(System.getProperty("java.io.tmpdir"), "spare${System.nanoTime()}")
    private suspend fun ms(f: suspend () -> Unit): Long { val a = System.nanoTime(); f(); return (System.nanoTime() - a) / 1_000_000 }

    @Test fun onlyTheSameRecordingCounts() {
        val a = t("Hello")
        for (b in listOf(t("Hello", s = 202), t("Hello (Official Video)", id = "v"), t("hello [Official Audio]"), t("Hello (feat. X)"), t("Hello", "Adele - Topic"), t("Hello", "Adele, X"), t("Hello", album = "25", source = Source.File))) assertTrue("$b", Same.recording(a, b))
        for (b in listOf(t("Hello", "Boyce"), t("Hello", "Adele Karaoke"), t("Hello (Live)"), t("Hello - Live at the NRJ Awards"), t("Hello", album = "Live in Paris"), t("Hello (Adele's Version)"), t("Hello - 2011 Remaster"), t("Hello (Remix)"), t("Hello", s = 210), t("Hello", s = 0), t("Hello Again"), t("Hello", explicit = true), t("Hello (Sped Up)"), t("Hello (Cover)"), t("Hello", ""))) assertFalse("$b", Same.recording(a, b))
        assertTrue(Same.recording(t("Tum Hi Ho (From \"Aashiqui 2\")"), t("Tum Hi Ho")))
    }

    // ---- which source is asked, and when
    private val good = listOf(Stream("https://x/a", "Opus", 136)); private val other = Stream("https://y/b", "MP3", key = "b", from = "Internet Archive")
    private fun finder(first: suspend (String) -> List<Stream>, spare: suspend (Track, Throwable?) -> Stream?, f: suspend (Streams) -> Unit) = runBlocking { val d = dir(); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { f(Streams(Library(d, sc), SongCache(File(d, "c"), sc) { 1L shl 30 }, { false }, { emptyList() }, { null }, sc, 300L, first, spare, 700L)) } finally { sc.cancel(); d.deleteRecursively() } }
    @Test fun aSongThatIsGonePlaysFromElsewhere() { val asked = AtomicInteger(); finder({ asked.incrementAndGet(); throw IllegalStateException("This video is private") }, { _, _ -> other }) { s -> assertEquals(other, s.of(t("A"))); assertEquals(other, s.of(t("A"))); assertEquals("a source that said no is not asked again at once", 1, asked.get()) } }
    @Test fun aSilentSourceIsOvertaken() = finder({ Thread.sleep(5000); good }, { _, why -> assertNull(why); other }) { s -> val t = ms { assertEquals(other, s.of(t("A"))) }; println("MEASURE other source after $t ms of silence"); assertTrue("$t", t < 1800) }
    @Test fun aSourceThatWorksIsKept() = finder({ delay(200); good }, { _, _ -> fail("asked elsewhere"); null }) { s -> assertEquals(good[0], s.of(t("A"))); assertEquals(good[0], s.of(t("A"), true)) }
    @Test fun aFreshLinkThatBreaksAgainMeansAnotherSource() = finder({ good }, { _, _ -> other }) { s -> assertEquals(good[0], s.of(t("A"))); assertEquals(good[0], s.of(t("A"), true)); assertEquals(other, s.of(t("A"), true)) }
    @Test fun withNothingElsewhereTheReasonStays() = finder({ throw IllegalStateException("This video is private") }, { _, _ -> null }) { s -> repeat(2) { try { s.of(t("A")); fail() } catch (e: Unplayable) { assertEquals("This song is private", e.message) } } }

    @Test fun theNearestPlaceComesFirstAndNothingElseIsTaken() = runBlocking {
        val asked = ArrayList<String>(); val song = t("Hello")
        fun spares(here: List<Track>, tube: List<Track>, open: List<Track>) = Spares({ here.map { it to Stream("/m/${it.id}", "FLAC") } }, { null }, { asked += "tube"; tube }, { Stream("https://t/${it.id}", "Opus", key = "${it.id}:Best") }, listOf("Internet Archive" to { asked += "open"; open }))
        assertEquals("Your music", spares(listOf(t("Hello", id = "f", source = Source.File)), listOf(t("Hello", id = "u")), emptyList()).of(song, null)!!.from); assertTrue(asked.isEmpty())
        val s = spares(listOf(t("Hello (Live)")), listOf(song, t("Hello", "Someone", id = "x"), t("Hello", id = "u")), emptyList()).of(song, null)!!; assertEquals("u:Best", s.key); assertEquals("Another release", s.from)
        asked.clear(); assertEquals("z", spares(emptyList(), listOf(t("Hello", id = "u")), listOf(t("Hello", id = "z", source = Source.Archive))).of(song, IOException("No connection"))!!.url); assertEquals("without YouTube its other releases are no help", listOf("open"), asked)
        asked.clear(); val x = spares(emptyList(), listOf(t("Hello (Cover)")), listOf(t("Hello", "Tribute Band"))); repeat(3) { assertNull(x.of(song, null)) }; assertEquals("asked once, not every few seconds", listOf("tube", "open"), asked)
    }
    private fun j(s: String) = json.parseToJsonElement(s)
    @Test fun onlyConfirmedArtistsOnAudius() { fun x(v: Boolean, more: String = "") = """{"id":"$v${more.length}","title":"Hello","duration":200,"user":{"name":"Adele","is_verified":$v}$more}"""
        val l = Audius.read(j("""{"data":[${x(false)},${x(true)},${x(true, ""","is_streamable":false""")},${x(true, ""","access":{"stream":false}""")}]}""")); assertEquals(1, l.size); assertTrue(Same.recording(t("Hello"), l[0])); assertTrue(Audius.read(j("{}")).isEmpty()) }
    /** As real answers look: the singer stands in front of the title too. Another name in front tells of a remix, and stays. */
    @Test fun namesInFrontOfATitleOnAudius() { assertEquals("Nextra", Same.bare("Deadmau5 - Nextra", "deadmau5")); assertEquals("Love To The World", Same.bare("Diplo & Wax Motif - Love To The World", "Wax Motif"))
        for ((x, by) in listOf("Skrillex - Kliptown Empyrean [Pauline Herr flip]" to "Pauline Herr", "Kliptown Empyrean" to "Skrillex", "Deadmau5 - " to "deadmau5")) assertEquals(x, Same.bare(x, by)) }
    @Test fun theArchiveHasMoreThanOneDoor() = assertEquals(listOf("https://dn1.ca.archive.org/0/items/a", "https://ia1.us.archive.org/5/items/a"), Concerts.places(j("""{"dir":"/5/items/a","d1":"ia1.us.archive.org","d2":"evil.example","alternate_locations":{"workable":[{"server":"dn1.ca.archive.org","dir":"/0/items/a"}]}}""")))

    // ---- pages
    @Test fun aPageStandsInForASilentCatalogue() = runBlocking { val was = Net.cacheDir; val d = dir(); Net.cacheDir = d
        try { val p = j("""{"a":1,"responseContext":{"visitorData":"secret"}}"""); assertEquals(p, Shelved.page("k") { p }); assertFalse(d.walk().filter { it.isFile }.any { f -> "secret" in java.util.zip.GZIPInputStream(f.inputStream()).bufferedReader().readText() })
            val n = Shelved.stoodIn.get(); assertEquals(j("""{"a":1}"""), Shelved.page("k") { throw IOException("down") }); assertEquals(n + 1, Shelved.stoodIn.get())
            for ((k, e) in listOf("k" to HttpError(404, "https://x/"), "other" to IOException("down"))) try { Shelved.page(k) { throw e }; fail() } catch (x: IOException) { assertEquals(e.message, x.message) } } finally { Net.cacheDir = was; d.deleteRecursively() } }

    // ---- the player
    private class Fake : Engine { override var listener: Engine.Listener? = null; var at = 0L; var on = false; val got = ArrayList<Pair<String, Long>>()
        override val playing get() = on; override val waiting = false; override val positionMs get() = at; override val durationMs = 200_000L; override val bufferedMs = 0L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { if (p != null) got += p.stream.url to startMs; at = startMs; on = play && p != null }
        override fun next(p: Playable?) {}; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { at = ms }; override fun volume(v: Float) {}; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {} }
    private fun player(streams: suspend (Track, Boolean) -> Stream, f: suspend (Player, Fake, Library) -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val d = dir(); val e = Fake(); val l = Library(d, CoroutineScope(Dispatchers.IO)); f(Player(e, s, l, streams), e, l); s.cancel(); d.deleteRecursively(); Unit }
    @Test fun aLinkThatIsRefusedTwiceGoesOnElsewhereAtTheSamePlace() { var n = 0; player({ _, again -> n++; if (again && n == 3) other else good[0] }) { p, e, _ -> val a = t("A"); p.play(listOf(a, t("B"))); delay(60); e.at = 70_000
        p.failed(a, "YouTube stopped sending this song"); delay(60); p.failed(a, "YouTube stopped sending this song"); delay(60); assertEquals(other.url to 70_000L, e.got.last()); assertTrue(e.on); assertNull(p.state.value.error); assertEquals("Internet Archive", p.state.value.stream?.from)
        p.failed(a, "No"); delay(60); assertEquals("No", p.state.value.error); assertEquals(0, p.queue.value.index) } }
    @Test fun withoutAnybodyToAskKeptSongsFollow() = player({ _, _ -> good[0] }) { p, _, l -> l.downloaded(Downloaded(t("Kept"), "/x", 1, "Opus", 128, 0)); p.similar = { _, _ -> throw IOException("down") }; p.playRadio(t("A")); delay(900); assertEquals(listOf("A", "Kept"), p.queue.value.tracks.map { it.title }) }

    // ---- pauses
    private fun serve(f: (com.sun.net.httpserver.HttpExchange) -> Unit) = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }; createContext("/") { x -> runCatching { f(x) }; x.close() }; start() }
    /** A line that dies without a word, as between Wi-Fi and mobile data, used to hold the song up for twenty seconds. */
    @Test fun aDeadLineIsLeftSoon() = runBlocking { val all = ByteArray(1_500_000) { (it * 7).toByte() }; val n = AtomicInteger(); val end = CountDownLatch(1)
        val s = serve { x -> val r = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!.groupValues; val a = r[1].toInt(); val b = minOf(r[2].toInt(), all.size - 1); x.responseHeaders.add("Content-Range", "bytes $a-$b/${all.size}"); x.sendResponseHeaders(206, (b - a + 1).toLong())
            if (n.incrementAndGet() == 2) { x.responseBody.write(all, a, 50_000); x.responseBody.flush(); end.await() } else x.responseBody.write(all, a, b - a + 1) }
        val d = dir(); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { val t = ms { assertArrayEquals(all, withTimeout(30_000) { SongCache(d, sc) { 1L shl 30 }.get("k", "http://127.0.0.1:${s.address.port}").whole {} }.readBytes()) }; println("MEASURE a dead line held the song up for $t ms"); assertTrue("$t", t < 9000) } finally { end.countDown(); sc.cancel(); s.stop(0); d.deleteRecursively() } }
    /** Less comes in than is played: one longer wait instead of a stutter. */
    @Test fun aSlowLineDoesNotStutter() { val n = 12 * 48_000; val w = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply { put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(48000).putInt(192000).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4); while (hasRemaining()) putShort(9000) }.array()
        // 120 kB/s for a sound that needs 192.
        val s = serve { x -> val r = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!.groupValues; var a = r[1].toInt(); val b = minOf(r[2].toInt(), w.size - 1); x.responseHeaders.add("Content-Range", "bytes $a-$b/${w.size}"); x.sendResponseHeaders(206, (b - a + 1).toLong()); while (a <= b) { val k = minOf(6000, b - a + 1); x.responseBody.write(w, a, k); x.responseBody.flush(); a += k; Thread.sleep(50) } }
        val d = dir(); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob()); val out = object : FfmpegEngine.Output { override val bits = 32; override val delayFrames = 0; override fun write(b: FloatArray, frames: Int) { Thread.sleep(frames * 1000L / 48_000) }; override fun hold(on: Boolean) {}; override fun flush() {}; override fun close() {} }
        val e = FfmpegEngine("ffmpeg", SongCache(d, sc) { 1L shl 30 }, { it.id }, { _, _ -> out }); val u = "http://127.0.0.1:${s.address.port}/g.wav"
        try { e.load(Playable(Track(u, "g", seconds = 12, source = Source.Archive), Stream(u, "WAV")), 0, true); var stops = 0; var was = true; val until = System.nanoTime() + 12_000_000_000L; while (System.nanoTime() < until) { val x = e.waiting; if (x && !was) stops++; was = x; Thread.sleep(2) }; println("MEASURE stops on a slow line: $stops"); assertTrue("$stops", stops <= 6) } finally { e.release(); sc.cancel(); s.stop(0); d.deleteRecursively() } }
}
