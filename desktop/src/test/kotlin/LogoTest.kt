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
    private fun ImageComposeScene.said(what: String) = semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.count { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(what) == true }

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
}
