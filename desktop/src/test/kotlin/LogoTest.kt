package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.foundation.layout.Box
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The logo with its name: read in every theme, and gone soon after the start. SHOTS=folder keeps the pictures. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LogoTest {
    private fun app(look: Look) = Bbm(Shots.Fake(Form.Desk, kotlin.io.path.createTempDirectory().toFile())).also { it.library.settings { s -> s.copy(look = look, welcomed = true, updates = false) } }
    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
    private fun ImageComposeScene.said(what: String) = semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.count { it.config.getOrNull(SemanticsProperties.Text)?.any { x -> x.text == what } == true }

    @Test fun theNameIsReadInEveryTheme() = runBlocking(Dispatchers.Main) { for (look in Look.entries) for (night in listOf(false, true)) { val a = app(look); var ground = Color.White; var ink = Color.White
        val sc = ImageComposeScene(400, 420, Density(1f), coroutineContext = Dispatchers.Main) { androidx.compose.runtime.CompositionLocalProvider(LocalApp provides a, LocalPaint provides themePaint(look, look.night(night), false, null)) { ground = paint.ground; ink = paint.text; Box(Modifier) { LogoSign(200.dp) } } }
        try { sc.render(0).close(); assertEquals(1, sc.said("1-wave")); assertEquals(1, sc.said("Premium")); assertTrue("$look: ${contrast(ink, ground)}", contrast(ink, ground) >= 7f) } finally { sc.close(); a.scope.cancel() } } }

    @Test fun theStartPictureLeavesByItself() = runBlocking(Dispatchers.Main) { for (look in Look.entries) { val a = app(look)
        val sc = ImageComposeScene(1100, 760, Density(1f), coroutineContext = Dispatchers.Main) { androidx.compose.runtime.CompositionLocalProvider(LocalPaint provides themePaint(look, look.night(true), false, null)) { Opening(a) } }
        try { sc.render(0).use { p -> System.getenv("SHOTS")?.let { File(it, "opening-${look.name}.png").apply { parentFile.mkdirs() }.writeBytes(p.encodeToData()!!.bytes) } }; assertEquals(1, sc.said("1-wave"))
            var t = 0L; repeat(80) { t += 16_000_000; sc.render(t).close(); delay(16) }; assertEquals("$look", 0, sc.said("1-wave")) } finally { sc.close(); a.scope.cancel() }
        // Once the app has been open, a new window starts without it.
        a.opened = true; val again = ImageComposeScene(400, 420, Density(1f), coroutineContext = Dispatchers.Main) { androidx.compose.runtime.CompositionLocalProvider(LocalPaint provides themePaint(look, true, false, null)) { Opening(a) } }
        try { again.render(0).close(); assertEquals(0, again.said("1-wave")) } finally { again.close() } } }

    /** On a computer the name and "Premium" stand once at the top of Home, however large the window is and whether or not the sidebar is wide. */
    @Test fun premiumIsAtTheTopOfEveryWindow() = runBlocking(Dispatchers.Main) { YtMusic.region = "IN"; YtMusic.language = "en"; val wrong = ArrayList<String>()
        for ((w, h) in listOf(420 to 520, 420 to 860, 560 to 520, 700 to 820, 900 to 700, 1000 to 520, 1000 to 700, 1320 to 820, 1920 to 1040, 2560 to 1400)) for (slim in listOf(false, true)) { val a = app(Look.Dark); a.library.settings { it.copy(slimSidebar = slim) }
            hold("home:IN:en:null", Feed(listOf(Shelf("New albums", (0..5).map { Tile(Card(Kind.Album, "a$it", "Album $it", "Album", null)) }))))
            val sc = ImageComposeScene(w, h, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, Form.Desk, still = true) }
            try { var t = 0L; repeat(40) { t += 40_000_000; sc.render(t).close(); delay(4) }; val seen = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.filter { it.config.getOrNull(SemanticsProperties.Text)?.any { x -> x.text == "Premium" } == true }.map { it.boundsInRoot }
                if (seen.size != 1 || seen[0].bottom > 140f * maxOf(1f, h / 900f) || seen[0].right > w || seen[0].width < 45f) wrong += "$w x $h slim=$slim: $seen"
                System.getenv("SHOTS")?.let { File(it).mkdirs(); File(it, "window-$w-$h-$slim.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } } finally { sc.close(); a.scope.cancel() } }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty()) }
}
