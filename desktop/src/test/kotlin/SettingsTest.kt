package app.bbmplay

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The settings: every one is in a category, the search leads to it, and keys are enough. SHOTS=folder keeps pictures. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SettingsTest {
    private class Look(val app: Bbm, val sc: ImageComposeScene, val name: String) { var t = 0L
        suspend fun run(n: Int) = repeat(n) { t += 33_333_333; sc.render(t).close(); delay(2) }
        private fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        fun nodes() = sc.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        fun words(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        fun find(s: String): List<Rect> = nodes().filter { s in words(it) }.map { it.boundsInRoot }.filter { !it.isEmpty }
        /** What the keys are on, by the first words inside it. */
        fun on() = nodes().lastOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }?.let { n -> walk(n).firstNotNullOfOrNull { words(it).firstOrNull() } }.orEmpty()
        suspend fun press(at: Offset) { sc.sendPointerEvent(PointerEventType.Move, at); run(1); sc.sendPointerEvent(PointerEventType.Press, at); run(2); sc.sendPointerEvent(PointerEventType.Release, at); run(30) }
        suspend fun hit(k: Key, n: Int = 1) = repeat(n) { for (y in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) KeyEvent(k, y).let { e -> if (!sc.sendKeyEvent(e)) app.nav.keys?.invoke(e) }; run(12) }
        fun type(s: String) = nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null && "Search settings" in words(it) }.config[SemanticsActions.SetText].action!!(androidx.compose.ui.text.AnnotatedString(s))
        fun shot(k: String) { val to = System.getenv("SHOTS") ?: return; File(to).mkdirs(); File(to, "$name-$k.png").writeBytes(sc.render(t).encodeToData()!!.bytes) }
    }
    private fun on(form: Form, w: Int, h: Int, den: Float = 1f, name: String = form.name, set: (Settings) -> Settings = { it }, f: suspend Look.() -> Unit) = runBlocking(Dispatchers.Main) {
        val d = File("build/settings-${System.nanoTime()}").apply { mkdirs() }; val app = Bbm(Shots.Fake(form, d)); app.library.settings { set(it.copy(welcomed = true, updates = false)) }; app.nav.go(Page.SettingsPage)
        val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form) }
        try { Look(app, sc, name).run { run(40); f() } } finally { sc.close(); app.scope.cancel(); d.deleteRecursively() }; Unit }

    @Test fun desk() = on(Form.Desk, 1320, 860) { shot("list")
        for (x in Subject.entries) if (x.here(Form.Desk)) assertTrue(x.title, find(x.title).isNotEmpty())
        press(find("Search settings").first().center); type("crossfade"); run(10); shot("crossfade"); assertTrue(find("Crossfade").isNotEmpty())
        type("cache size"); run(10); shot("search"); hit(Key.Enter); run(60); shot("sought"); assertEquals("Downloads", app.nav.part); assertTrue(find("Playback cache size").any { it.left > 340f && it.top in 0f..800f })
        type(""); run(10)
        // The arrow keys go down the list, Right into the category, Left back to it.
        press(find("Appearance").minBy { it.left }.center); hit(Key.DirectionDown); println("begins: ${on()}"); assertEquals("Appearance", on()); hit(Key.DirectionDown, 3); run(20); println("list: ${on()}"); assertEquals("Sound", app.nav.part); shot("keys")
        hit(Key.DirectionRight); println("in: ${on()}"); val inside = on(); assertNotEquals("Sound", inside); hit(Key.DirectionLeft); println("out: ${on()}"); assertEquals("Sound", on()); hit(Key.DirectionRight); hit(Key.DirectionDown, 3); shot("inside"); assertNotEquals("Sound", on()); hit(Key.DirectionLeft); assertEquals("Sound", on()) }

    /** The keys of a remote are tried on Android, in WalkTest. */
    @Test fun tv() = on(Form.Tv, 960, 540, 2f) { run(60); shot("list"); assertEquals("Appearance", on()); app.nav.part = "Sound"; run(30); shot("sound"); type("history"); run(20); shot("search"); assertTrue(find("Clear listening history").isNotEmpty()) }

    @Test fun phone() = on(Form.Phone, 412, 915, 2f) { shot("list")
        press(find("Search settings").first().center); type("dark"); run(10); shot("search"); press(find("Theme").first().center); run(60); assertEquals("Look", app.nav.part); shot("look")
        app.nav.back(); run(40); assertEquals("", app.nav.part); assertTrue("what was found is still there", find("Theme").isNotEmpty()); app.nav.back(); run(20); assertTrue(find("Downloads").isNotEmpty()); assertEquals(Page.SettingsPage, app.nav.current.page)
        for (x in listOf("Player", "Music", "Downloads", "Backup")) { app.nav.part = x; run(40); shot(x) } }
    @Test fun phoneDark() = on(Form.Phone, 412, 915, 2f, "PhoneDark", { it.copy(look = app.bbmplay.data.Look.Dark) }) { shot("list") }

    /** A row that the search doesn't know, or a name that leads nowhere, is told by its name. */
    @Test fun everySettingCanBeFound() { for (form in Form.entries) on(form, 1320, 860) {
        for (x in Subject.entries.filter { it.here(form) }) { app.nav.part = x.id
            val seek = Seek(); val sc2 = ImageComposeScene(900, 6000, Density(1f), coroutineContext = Dispatchers.Main) { BbmTheme(app, form, false, null, true) { CompositionLocalProvider(LocalSeek provides seek) { SettingsView() } } }; for (i in 1..4) { sc2.render(i * 33_000_000L).close(); delay(2) }; sc2.close()
            val rows = allSettings(app, form).filter { it.subject == x && it.go == null && !it.group }.map { it.name }.toSet()
            assertEquals("$form, ${x.title}: add new rows to allSettings() in SettingsMap.kt", seek.seen.toSortedSet(), rows.toSortedSet()) } } }

    @Test fun theSearchKnowsOtherWords() = on(Form.Phone, 412, 915) { val all = allSettings(app, Form.Phone); fun best(q: String) = seekSettings(q, Subject.entries, all).firstOrNull()?.name
        for ((q, a) in listOf("dark" to "Theme", "font" to "Font", "spotify" to "Bring your music", "Hinglish" to "Songs in other scripts", "downloads" to "Downloads", "equalizer" to "Studio", "navidrome" to "Your music server", "cloudflare" to "DNS", "forget" to "Clear listening history")) assertEquals(q, a, best(q))
        assertNull(best("zzz")); assertNull(best("  ")); assertTrue(seekSettings("sound", Subject.entries, all).first().place == null) }

    /** A library saved by 2.0.17 keeps every chosen value. */
    @Test fun savedValuesStay() { val d = File("build/kept-${System.nanoTime()}").apply { mkdirs() }; val s = Settings(look = app.bbmplay.data.Look.Black, accent = 0xFF00FF00, quality = Quality.Saver, downloads = Quality.Balanced, downloadMany = 4, cacheMb = 5120, hideExplicit = true, region = "FR", serverHost = "https://a.b", lyricsSize = 1.2f, lyricsOffset = 150, learns = false, dns = DnsMode.Google, welcomed = true)
        File(d, "library.json").writeText(json.encodeToString(LibraryData.serializer(), LibraryData(settings = s))); val app = Bbm(Shots.Fake(Form.Desk, d)); assertEquals(s, app.library.data.value.settings)
        runBlocking(Dispatchers.Main) { app.nav.go(Page.SettingsPage); val sc = ImageComposeScene(1320, 860, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(app, Form.Desk) }; val l = Look(app, sc, "kept"); l.run(30); for (x in Subject.entries) { app.nav.part = x.id; l.run(5) }; sc.close() }
        assertEquals("looking changes nothing", s, app.library.data.value.settings); app.scope.cancel(); d.deleteRecursively() }
}
