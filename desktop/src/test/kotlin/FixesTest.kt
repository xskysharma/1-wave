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
    @Test fun aSongInTheQuickSearchHasItsOptions() { for ((form, w, h) in listOf(Triple(Form.Desk, 1320, 860), Triple(Form.Phone, 412, 915))) open(form, w, h) { a.nav.spot = true; pass(600)
        if (form == Form.Phone) { val f = named("Search").first { it.config.getOrNull(SemanticsActions.SetText) != null }; f.config[SemanticsActions.SetText].action!!(androidx.compose.ui.text.AnnotatedString("Qvarn")); pass(900) }
        val more = named("More for Qvarn 3"); assertEquals("$form", 1, more.size); tap(more[0]); File(Shots.out, "quick-options-$form.png").writeBytes(sc.render(t).encodeToData()!!.bytes)
        assertNull("$form: the song itself was not touched", a.player.queue.value.current); assertTrue("$form", says("Play next")) } }
    /** AltGr comes as Ctrl and Alt together. With S it writes the Polish letter and must not shuffle. */
    @Test fun lettersWrittenWithAltGrAreNotShortcuts() = library { a ->
        fun press(alt: Boolean) = shortcut(a, Form.Desk, KeyEvent(Key.S, KeyEventType.KeyDown, isCtrlPressed = true, isAltPressed = alt))
        assertFalse(press(true)); assertTrue("Ctrl and S still does", press(false)) }
}
