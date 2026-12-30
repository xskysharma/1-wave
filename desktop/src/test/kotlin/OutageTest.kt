package app.bbmplay

import app.bbmplay.data.*
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** What happens while a source is slow, silent or gone. Every server here is on this computer. */
class OutageTest {
    private fun serve(f: (HttpExchange) -> Unit) = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }; createContext("/") { x -> runCatching { f(x) }; x.close() }; start() }
    private val HttpServer.at get() = "http://127.0.0.1:${address.port}"
    private suspend fun ms(f: suspend () -> Unit): Long { val a = System.nanoTime(); f(); return (System.nanoTime() - a) / 1_000_000 }

    /** A time limit has to hold even when a server accepts the question and then says nothing. */
    @Test fun aTimeLimitHoldsAgainstASilentServer() = runBlocking {
        val s = serve { Thread.sleep(8000) }
        try { val t = ms { assertNull(withTimeoutOrNull(700) { Net.text(s.at, tries = 1) }) }; println("MEASURE limit of 700 ms held after $t ms"); assertTrue("$t ms", t < 2000) } finally { s.stop(0) }
    }

    /** The first bytes of a song are handed on as they come, not once a whole piece is here. */
    @Test fun aSlowLineStartsSoon() = runBlocking {
        val all = ByteArray(900_000) { (it * 31).toByte() }
        // 100 kB in a second: a weak mobile network.
        val s = serve { x -> val from = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!.groupValues; val a = from[1].toInt(); val b = minOf(from[2].toInt(), all.size - 1)
            x.responseHeaders.add("Content-Range", "bytes $a-$b/${all.size}"); x.sendResponseHeaders(206, (b - a + 1).toLong()); var i = a; while (i <= b) { val k = minOf(10_000, b - i + 1); x.responseBody.write(all, i, k); x.responseBody.flush(); i += k; Thread.sleep(100) } }
        val dir = File(System.getProperty("java.io.tmpdir"), "slow${System.nanoTime()}"); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { val e = SongCache(dir, sc) { 1L shl 30 }.get("k", s.at); val b = ByteArray(32_768); var n = 0
            val t = ms { withContext(Dispatchers.IO) { while (n < b.size) n += e.read(n.toLong(), b, n, b.size - n) } }
            println("MEASURE first 32 kB on a slow line after $t ms"); assertArrayEquals(all.copyOf(b.size), b); assertTrue("$t ms", t < 1500); e.close()
        } finally { sc.cancel(); s.stop(0); dir.deleteRecursively() }
    }

    /** The link runs out half way: the same file goes on under a new one, from where it was. */
    @Test fun aLinkThatRunsOutIsRenewed() = runBlocking {
        val all = ByteArray(1_500_000) { (it * 7).toByte() }; val old = AtomicInteger(); val from = java.util.Collections.synchronizedList(ArrayList<Int>())
        val s = serve { x -> val r = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!.groupValues; val a = r[1].toInt(); val b = minOf(r[2].toInt(), all.size - 1)
            if (x.requestURI.path == "/old" && old.incrementAndGet() > 1) x.sendResponseHeaders(403, -1)
            else { if (x.requestURI.path == "/new") from += a; x.responseHeaders.add("Content-Range", "bytes $a-$b/${all.size}"); x.sendResponseHeaders(206, (b - a + 1).toLong()); x.responseBody.write(all, a, b - a + 1) } }
        val dir = File(System.getProperty("java.io.tmpdir"), "renew${System.nanoTime()}"); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { val c = SongCache(dir, sc) { 1L shl 30 }; c.renew = { k -> assertEquals("k", k); app.bbmplay.audio.Stream("${s.at}/new", "Opus") }
            val f = withTimeout(8000) { c.get("k", "${s.at}/old").whole {} }; assertArrayEquals(all, f.readBytes()); assertEquals("what was here is not fetched again", 524_288, from.first())
        } finally { sc.cancel(); s.stop(0); dir.deleteRecursively() }
    }
    /** The server is away for longer than the four quick tries used to last. */
    @Test fun aSongSurvivesALineThatIsGoneForAWhile() = runBlocking {
        val all = ByteArray(1_500_000) { (it * 7).toByte() }
        fun up(port: Int) = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0).apply { executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
            createContext("/") { x -> val r = Regex("bytes=(\\d+)-(\\d+)").find(x.requestHeaders.getFirst("Range"))!!.groupValues; val a = r[1].toInt(); val b = minOf(r[2].toInt(), all.size - 1); x.responseHeaders.add("Content-Range", "bytes $a-$b/${all.size}"); x.sendResponseHeaders(206, (b - a + 1).toLong()); x.responseBody.write(all, a, b - a + 1); x.close(); if (port == 0) Thread { stop(0) }.start() }; start() }
        val first = up(0); val port = first.address.port; val dir = File(System.getProperty("java.io.tmpdir"), "gone${System.nanoTime()}"); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { val e = SongCache(dir, sc) { 1L shl 30 }.get("k", "http://127.0.0.1:$port"); delay(9000); assertNull(e.error); val second = up(port); val f = withTimeout(8000) { e.whole {} }; assertArrayEquals(all, f.readBytes()); second.stop(0)
        } finally { sc.cancel(); dir.deleteRecursively() }
    }

    // ---- finding the sound
    private val good = listOf(app.bbmplay.audio.Stream("https://x/a", "Opus", 136), app.bbmplay.audio.Stream("https://x/b", "AAC", 128))
    private fun finder(first: suspend (String) -> List<app.bbmplay.audio.Stream>, second: suspend (String) -> List<app.bbmplay.audio.Stream>, f: suspend (Streams) -> Unit) = runBlocking { val dir = File(System.getProperty("java.io.tmpdir"), "find${System.nanoTime()}"); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { f(Streams(Library(dir, sc), SongCache(File(dir, "c"), sc) { 1L shl 30 }, { false }, second, { null }, sc, 500L, first)) } finally { sc.cancel(); dir.deleteRecursively() } }
    @Test fun theSecondReaderOvertakesASilentFirst() = finder({ Thread.sleep(6000); good }, { delay(200); good.take(1) }) { s -> val t = ms { assertEquals(1, s.options("a").size) }; println("MEASURE sound found with a silent first reader after $t ms"); assertTrue("$t", t < 1500) }
    @Test fun aTapWaitsForTheSearchThatRunsAlready() { val asked = AtomicInteger(); finder({ asked.incrementAndGet(); delay(400); good }, { emptyList() }) { s -> coroutineScope { val made = launch { s.options("a") }; delay(200); made.cancel(); val t = ms { assertEquals(2, s.options("a").size) }; assertTrue("$t", t < 350) }; assertEquals(1, asked.get()) } }
    @Test fun skippingLeavesNoTrailOfSearches() { val done = AtomicInteger(); finder({ delay(500); done.incrementAndGet(); good }, { delay(5000); emptyList() }) { s -> coroutineScope { for (i in 1..6) { val j = launch { s.options("s$i") }; delay(40); j.cancel() } }; delay(900); assertEquals(1, done.get()) } }
    @Test fun aDeadLineIsToldFromADeadSong() { val asked = AtomicInteger()
        finder({ throw java.net.UnknownHostException("x") }, { asked.incrementAndGet(); emptyList() }) { s -> try { s.options("a"); fail() } catch (e: IOException) { assertFalse("$e", e is Unplayable); assertTrue(e.message!!.startsWith("No connection")) }; assertEquals("no program is started without a line", 0, asked.get()) }
        finder({ throw IllegalStateException("This video is private") }, { emptyList() }) { s -> try { s.options("a"); fail() } catch (e: Unplayable) { assertEquals("This song is private", e.message) } } }
    @Test fun aRenewedLinkIsOfTheSameKind() = finder({ good }, { emptyList() }) { s -> assertEquals("Opus", s.renewed("a:Best")?.codec); assertEquals("AAC", s.renewed("dl:a:AAC:128")?.codec); assertNull(s.renewed("dl:a:AAC:64")); assertNull(s.renewed("server:7")); assertNull(s.renewed("https://x/y")) }

    // ---- countries and languages
    private fun shop(sold: (String, String) -> Boolean) = object { val asked = ArrayList<String>(); var kept: Pair<String, String>? = null
        suspend fun ask(land: String, tongue: String, visited: Boolean = false) = YtMusic.understood(land to tongue, visited, { kept = it }) { (l, t), known -> asked += "$l-$t-$known"; if (!sold(l, t) || known && asked.size == 1 && visited) throw HttpError(400, "https://x/"); "$l-$t" } }
    @Test fun aCountryThatIsRefusedIsServedFromElsewhere() = runBlocking {
        shop { l, _ -> l == "US" }.run { assertEquals("US-pt", ask("MZ", "pt")); assertEquals("US" to "pt", kept) }
        shop { _, t -> t == "en" }.run { assertEquals("NG-en", ask("NG", "ha")); assertEquals("NG" to "en", kept) }
        shop { l, t -> l == "US" && t == "en" }.run { assertEquals("US-en", ask("AO", "yo")) }
        // Nobody who is served is moved, and an old token isn't taken for a refused country.
        shop { _, _ -> true }.run { assertEquals("CO-es", ask("CO", "es")); assertEquals(1, asked.size); assertNull(kept) }
        shop { _, _ -> true }.run { assertEquals("AR-es", ask("AR", "es", true)); assertNull(kept) }
    }
    @Test fun aRealMistakeIsStillReported() = runBlocking { val x = shop { _, _ -> false }; try { x.ask("DE", "de"); fail() } catch (e: HttpError) { assertEquals(400, e.code) }; assertNull(x.kept) }
    /** Asks YouTube itself, at the address that every network here lets through. */
    @Test fun countriesLive() = runBlocking { suspend fun code(l: String, t: String) = try { Net.text("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false", mapOf("Origin" to "https://music.youtube.com"), """{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20261215.01.00","hl":"$t","gl":"$l"}},"browseId":"FEmusic_home"}""", tries = 1); 200 } catch (e: HttpError) { e.code }
        assertEquals(listOf(400, 200, 200, 400), listOf(code("MZ", "en"), code("US", "pt"), code("CO", "es"), code("US", "ha"))) }

    // ---- the library
    @Test fun thePlaceInASongDoesNotRewriteTheLibrary() = runBlocking { val dir = File(System.getProperty("java.io.tmpdir"), "lib${System.nanoTime()}"); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { val l = Library(dir, sc); val t = Track("a", "A", seconds = 200); val q = app.bbmplay.audio.QueueState(listOf(t), 0); l.keepQueue(q, 1000); assertTrue(l.save()); val f = File(dir, "library.json"); f.setLastModified(1_000_000)
            l.keepQueue(q, 77_000); assertTrue(l.save()); assertEquals(1_000_000, f.lastModified()); assertEquals(77_000L, Library(dir, sc).data.value.queuePosition) } finally { sc.cancel(); dir.deleteRecursively() } }
    @Test fun aLibraryThatCannotBeSavedSaysSo() = runBlocking { val dir = File(System.getProperty("java.io.tmpdir"), "lib${System.nanoTime()}"); val sc = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try { val l = Library(dir, sc); l.like(Track("a", "A")); assertTrue(l.save()); File(dir, "library.new").mkdirs(); l.like(Track("b", "B")); assertFalse(l.save()); assertTrue(l.unsaved.value); assertEquals(1, Library(dir, sc).data.value.liked.size)
            File(dir, "library.new").delete(); assertTrue(l.save()); assertFalse(l.unsaved.value); assertEquals(2, Library(dir, sc).data.value.liked.size) } finally { sc.cancel(); dir.deleteRecursively() } }

    // ---- words
    private val song = Track("id", "Example", listOf(Ref("Artist")), seconds = 120)
    private val spare = Lyrics(listOf(Line(0, 0, "spare")), false, false, "test")
    private fun timed() = json.parseToJsonElement("""{"trackName":"Example","artistName":"Artist","duration":120,"syncedLyrics":"[00:01]timed"}""")
    @Test fun aSilentLibraryIsNotWaitedFor() = runBlocking { var l: Lyrics? = null; val t = ms { l = LyricsFinder.resolve(song, null, { awaitCancellation() }) { delay(300); spare } }; println("MEASURE words with a silent library after $t ms"); assertSame(spare, l); assertTrue("$t", t < 3500) }
    @Test fun timedWordsFollowPlainOnes() = runBlocking { val late = CompletableDeferred<Lyrics>(); val l = LyricsFinder.resolve(song, null, { delay(4000); if ("/get?" in it) timed() else null }, late = { late.complete(it) }) { spare }; assertSame(spare, l); assertEquals("timed", withTimeout(4000) { late.await() }.lines.single().text) }
    @Test fun aSlowExactAnswerIsOvertakenByTheSearch() = runBlocking { var l: Lyrics? = null; val t = ms { l = LyricsFinder.resolve(song, null, { u -> if ("/get?" in u) { delay(5000); null } else kotlinx.serialization.json.JsonArray(listOf(timed())) }) { spare } }; println("MEASURE words with a slow exact answer after $t ms"); assertTrue(l!!.synced); assertTrue("$t", t < 2000) }
    @Test fun nothingAnywhereIsAnErrorOnlyWhenTheLineFailed() = runBlocking { assertNull(LyricsFinder.resolve(song, null, { null }) { null }); try { LyricsFinder.resolve(song, null, { throw IOException("down") }) { null }; fail() } catch (e: IOException) { assertEquals("down", e.message) } }

    /** A program that never answers is ended with the wait for it. */
    @Test fun aSilentReaderIsEnded() = runBlocking { if (Desk.windows) return@runBlocking; val p = ProcessBuilder("sleep", "20").start(); val t = ms { assertNull(withTimeoutOrNull(400) { Desk(File("build/x"), File("build/x")).said(p) }) }; assertTrue("$t", t < 1500); assertFalse(p.isAlive) }
}
