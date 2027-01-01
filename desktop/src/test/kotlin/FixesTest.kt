package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Faults that were found by reading and from reports: each stays mended. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class FixesTest {
    private fun song(i: Int) = Track("s$i", "Qvarn $i", listOf(Ref("Asha Rao")), seconds = 190, source = Source.File)
    private fun library(f: (Bbm) -> Unit) = runBlocking(Dispatchers.Main) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(Form.Desk, dir)); try { f(a) } finally { a.scope.cancel(); dir.deleteRecursively() }; Unit }

    /** Hindi takes three bytes a letter, and 255 bytes is all that Linux and Android allow. */
    @Test fun longNamesFitEveryFileSystem() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try { for (word in listOf("\u0924\u0941\u092e \u0939\u0940 ", "\ud83c\udfb5", "Long name ")) { val n = Tagger.name(Track("a", word.repeat(60), listOf(Ref(word.repeat(20)))))
            assertTrue("$n: ${n.toByteArray().size}", n.toByteArray().size in 60..200); assertEquals("no letter is cut in half", n, String(n.toByteArray())); assertTrue(File(dir, "$n (2).flac").createNewFile()) } } finally { dir.deleteRecursively() }
        assertTrue(Tagger.name(Track("a", "Song", listOf(Ref("Singer")))).contains("Song"))
    }
    /** Windows deletes no file that is being read. */
    @Test fun aSongThatIsBeingReadGoesLater() = runBlocking { val dir = kotlin.io.path.createTempDirectory().toFile(); try { val a = File(dir, "a.mp3").apply { writeText("x") }; val b = File(dir, "b.mp3").apply { writeText("x") }; val d = Desk(File(dir, "home").apply { mkdirs() }, dir); d.erase = { false }
        d.remove(a.path); d.remove(b.path); assertTrue(a.exists()); val note = File(dir, "home/waste.txt"); withTimeout(5000) { while (note.readLines().size < 2) delay(20) }
        // The app is opened again. The first one still lives here and writes on, so the second gets a copy of its own.
        val again = File(dir, "again").apply { mkdirs() }; File(again, "waste.txt").writeText("${a.path}\n${b.path}"); a.delete(); val next = Desk(again, dir); next.empty(50); withTimeout(5000) { while (b.exists() || File(again, "waste.txt").exists()) delay(20) }; val c = File(dir, "c.mp3").apply { writeText("x") }; next.remove(c.path); assertFalse(c.exists()); assertFalse(File(again, "waste.txt").exists()) } finally { dir.deleteRecursively() } }
    private class SlowEar : VoiceLibrary { val closed = java.util.concurrent.atomic.AtomicInteger(); private val one = com.sun.jna.Memory(8)
        override fun wave_voice_open(asr: ByteArray, asrLen: Long, vad: ByteArray, vadLen: Long, threads: Int): com.sun.jna.Pointer? { Thread.sleep(1200); return one }
        override fun wave_voice_start(v: com.sun.jna.Pointer) = 1; override fun wave_voice_push(v: com.sun.jna.Pointer, sound: FloatArray, n: Int) = 0; override fun wave_voice_draft(v: com.sun.jna.Pointer): com.sun.jna.Pointer? = null; override fun wave_voice_finish(v: com.sun.jna.Pointer): com.sun.jna.Pointer? = null; override fun wave_voice_text_free(s: com.sun.jna.Pointer) {}; override fun wave_voice_close(v: com.sun.jna.Pointer) { closed.incrementAndGet() } }
    /** The search is closed while the voice pack is read in, and the microphone says nothing any more: the window must not wait for either. */
    @Test fun closingTheSearchNeverWaitsForTheVoice() = runBlocking { val dir = kotlin.io.path.createTempDirectory().toFile(); try { for (n in listOf("hi-mr-ur.tzf.gz", "silero_vad.onnx.gz")) java.util.zip.GZIPOutputStream(File(dir, n).outputStream()).use { it.write(1) }
        val gone = java.util.concurrent.CountDownLatch(1); val lib = SlowEar(); val ear = Ear(dir, lib) { object : Mic { override fun read(): FloatArray? { gone.await(); return null }; override fun close() = gone.countDown() } }
        val heard = async(Dispatchers.IO) { ear.hear({}, {}) }; delay(300); val t = System.nanoTime(); ear.enough(); ear.rest(); assertTrue("the window waited", System.nanoTime() - t < 300_000_000)
        withTimeout(6000) { heard.await(); while (lib.closed.get() == 0) delay(20) } } finally { dir.deleteRecursively() } }
    @Test fun lyricsKeepWordsThatOnlyLookLikeGuests() { assertEquals("Left. Right", LyricsFinder.clean("Left. Right")); assertEquals("Song", LyricsFinder.clean("Song ft. Somebody").trim()); assertEquals("Song", LyricsFinder.clean("Song (feat. Somebody)").trim()) }
    @Test fun everyCountryHasItsNameAndAWayBack() {
        assertEquals("Austria", regionName("AT")); assertEquals("AT" to "Austria", regions("AT", "IN").first()); assertEquals(Regions, regions("IN", "IN")); assertEquals(1, regions("IN", "AT").count { it.first == "AT" }); assertTrue(regionName("?").isNotEmpty())
    }
    @Test fun aLikedSongIsNotHidden() = library { a ->
        a.library.hide("s1"); a.library.likeAll(listOf(song(1), song(2))); assertFalse("s1" in a.library.data.value.hidden); assertEquals(2, a.library.data.value.liked.size)
    }
    @Test fun aBackupKeepsLikedAndHiddenApartAndSetsTheCountry() { var backup = ""
        library { a -> a.library.like(song(1)); a.library.hide("s2"); a.library.settings { it.copy(region = "JP") }; backup = a.library.export() }
        library { a -> a.library.like(song(2)); a.library.hide("s1"); a.restore(backup); val d = a.library.data.value
            assertTrue("in both: ${d.liked.map { it.id }} ${d.hidden}", d.liked.none { it.id in d.hidden }); assertEquals(listOf("s2"), d.liked.map { it.id }); assertEquals("JP", YtMusic.region) } }
    @Test fun whatASecondStartSaysIsNeverLost() { val dir = kotlin.io.path.createTempDirectory().toFile()
        try { val h = Handed(dir); assertTrue(h.take().isEmpty()); h.give("https://example.org/a"); Thread.sleep(3); h.give(""); Thread.sleep(3); h.give("https://example.org/b"); File(dir, "open-9.txt.new").writeText("half"); assertEquals(listOf("https://example.org/a", "", "https://example.org/b"), h.take()); assertTrue(h.take().isEmpty()) } finally { dir.deleteRecursively() } }

    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
    private class Room(val a: Bbm, val sc: ImageComposeScene) { var t = 0L; suspend fun pass(ms: Int) = repeat(ms / 40) { t += 40_000_000; sc.render(t).close(); delay(8) } }
    private fun open(form: Form, w: Int, h: Int, test: suspend Room.() -> Unit) = runBlocking(Dispatchers.Main) { YtMusic.region = "IN"; YtMusic.language = "en"; val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(form, dir))
        for (k in listOf("home:IN:en:null", "charts:IN:en", "explore:IN:en")) hold(k, Feed(emptyList())); hold("moods:IN:en", Feed(emptyList())); a.library.settings { it.copy(welcomed = true, updates = false, look = Look.Dark) }; (0..5).forEach { a.library.played(song(it)) }
        val sc = ImageComposeScene(w, h, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, form, still = true) }
        try { Room(a, sc).run { pass(600); test() } } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() }; Unit }
    private fun Room.named(x: String) = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.filter { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(x) == true }
    private fun Room.says(x: String) = sc.semanticsOwners.any { o -> all(o.unmergedRootSemanticsNode).any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == x } == true } }
    private suspend fun Room.tap(n: SemanticsNode) { val at = n.boundsInRoot.center; for (k in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) { sc.sendPointerEvent(k, at, button = if (k == PointerEventType.Move) null else PointerButton.Primary); pass(80) }; pass(600) }
    /** Issue 20: a song in the quick search could be played and nothing else. */
    @Test fun aSongInTheQuickSearchHasItsOptions() { for ((form, w, h) in listOf(Triple(Form.Desk, 1320, 860), Triple(Form.Phone, 412, 915))) open(form, w, h) { /* Home itself lists what was played last, each song with its own key. */ val onHome = named("More for Qvarn 3").size; a.nav.spot = true; pass(600)
        if (form == Form.Phone) { val f = named("Search").first { it.config.getOrNull(SemanticsActions.SetText) != null }; f.config[SemanticsActions.SetText].action!!(androidx.compose.ui.text.AnnotatedString("Qvarn")); pass(900) }
        val more = named("More for Qvarn 3"); assertEquals("$form", onHome + 1, more.size); tap(more.last()); File(Shots.out, "quick-options-$form.png").writeBytes(sc.render(t).encodeToData()!!.bytes)
        assertNull("$form: the song itself was not touched", a.player.queue.value.current); assertTrue("$form", says("Play next")) } }
    /** AltGr comes as Ctrl and Alt together. With S it writes the Polish letter and must not shuffle. */
    @Test fun lettersWrittenWithAltGrAreNotShortcuts() = library { a ->
        fun press(alt: Boolean) = shortcut(a, Form.Desk, KeyEvent(Key.S, KeyEventType.KeyDown, isCtrlPressed = true, isAltPressed = alt))
        assertFalse(press(true)); assertTrue("Ctrl and S still does", press(false)) }

    /** Browsers open a second line and say nothing on it. The page has to come all the same, and the code is in digits everybody has. */
    @Test fun aSilentLineDoesNotHoldUpTheTelevision() { val was = java.util.Locale.getDefault(); val dir = kotlin.io.path.createTempDirectory().toFile(); val links = java.util.Collections.synchronizedList(ArrayList<String>())
        try { java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG-u-nu-arab")); val h = Handoff(dir, java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)) as java.net.Inet4Address, { links += it }, {}); assertTrue(h.code, h.code.matches(Regex("[0-9]{6}"))); assertTrue(h.open())
            try { val at = java.net.URI(h.address!!); java.net.Socket(at.host, at.port).use { Thread.sleep(150)
                fun ask(code: String?) = (java.net.URI(h.address + if (code == null) "/" else "/send").toURL().openConnection(java.net.Proxy.NO_PROXY) as java.net.HttpURLConnection).run { connectTimeout = 3000; readTimeout = 3000; if (code != null) { requestMethod = "POST"; doOutput = true; setRequestProperty("X-Code", code); outputStream.use { it.write("https://example.org/list".toByteArray()) } }; responseCode }
                assertEquals(200, ask(null)); assertEquals(200, ask(h.code)); assertEquals(listOf("https://example.org/list"), links); repeat(8) { runCatching { ask("x") } }; assertTrue("eight wrong codes close it", runCatching { ask(h.code) }.isFailure) } } finally { h.close() } } finally { java.util.Locale.setDefault(was); dir.deleteRecursively() } }
    @Test fun oneAccentedLetterIsReadRight() { assertEquals("Beyonc\u00e9 - Halo", ListFiles.decode("Beyonc\u00e9 - Halo".toByteArray(charset("windows-1252")))); assertEquals("Beyonc\u00e9", ListFiles.decode("Beyonc\u00e9".toByteArray())) }
    /** A station that was added to the queue once more stands in it twice; its list closed the app. */
    @Test fun aStationMayStandInTheQueueTwice() = open(Form.Phone, 412, 915) { val l = (0..3).map { Track("https://example.org/r$it", "Station $it", listOf(Ref("India")), source = Source.Radio) }
        a.player.play(l, 0, "Radio"); a.player.add(listOf(l[0])); a.nav.show(); a.nav.side = "queue"; pass(1200); assertEquals(5, a.player.queue.value.tracks.size); assertTrue(says("Station 3")) }
}
