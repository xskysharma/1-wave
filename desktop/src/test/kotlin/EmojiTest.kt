package app.bbmplay

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The glossy faces: pictures of each in build/shots, and that a like, a like taken back and a dislike each show one that then goes away. */
@OptIn(ExperimentalComposeUiApi::class)
class EmojiTest {
    private fun picture(name: String, w: Int, h: Int, den: Float = 2f, body: @Composable () -> Unit) = runBlocking(Dispatchers.Main) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(Form.Phone, dir)); val sc = ImageComposeScene(w, h, Density(den), coroutineContext = Dispatchers.Main) { CompositionLocalProvider(LocalApp provides a) { BbmTheme(a, Form.Phone, false, null, true) { body() } } }
        try { repeat(6) { sc.render(it * 100_000_000L); delay(20) }; File(Shots.out, "$name.png").writeBytes(sc.render(1_000_000_000L).encodeToData()!!.bytes) } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } }

    @Test fun greetings() = picture("emoji-greetings", 1640, 1240) { Column(Modifier.fillMaxSize()) { for (g in listOf(Color(0xFF121216), Color(0xFFF6F1E7))) Row(Modifier.fillMaxWidth().weight(1f).background(g).padding(10.dp)) { for (d in Daytime.entries) Column { Smiley(190.dp, day = d, pose = 0f); Row { Smiley(58.dp, day = d, pose = 0f); Smiley(58.dp, day = d, pose = 1f); Smiley(58.dp, day = d, pose = 2f) } } } } }
    @Test fun moments() = picture("emoji-reactions", 2400, 1200) { Column(Modifier.fillMaxSize()) { for (happy in listOf(true, false)) Row(Modifier.fillMaxWidth().weight(1f).background(if (happy) Color(0xFF121216) else Color(0xFFF6F1E7))) { for (t in listOf(0.12f, 0.45f, 0.62f, 0.9f, 1.3f)) Canvas(Modifier.weight(1f).fillMaxHeight()) { company(happy, t, Mug(), 60.dp.toPx(), 2) } } } }

    @Test fun aSongIsLikedOrDislikedNeverBoth() = runBlocking(Dispatchers.Main) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(Form.Desk, dir)); val s = Track("one", "One"); fun now() = a.library.isLiked("one") to ("one" in a.library.data.value.hidden)
        try { a.like(s); assertEquals(true to false, now()); a.library.hide("one"); assertEquals(false to true, now()); a.like(s); assertEquals(true to false, now()); a.library.hide("one"); a.library.hide("one"); assertEquals(false to false, now()) } finally { a.scope.cancel(); dir.deleteRecursively() } }

    /** Counts the points that differ from the page at rest. */
    @Test fun aFaceForEachAndThenGone() = runBlocking(Dispatchers.Main) { for (light in listOf(false, true)) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(Form.Phone, dir)); a.light = light; val song = Track("one", "One")
        val sc = ImageComposeScene(412, 600, Density(1f), coroutineContext = Dispatchers.Main) { CompositionLocalProvider(LocalApp provides a) { BbmTheme(a, Form.Phone, false, null, false) { ReactionOverlay(a) } } }; var now = 0L
        suspend fun run(ms: Int): Int { repeat(ms / 16) { now += 16_000_000L; sc.render(now); if (it % 8 == 0) delay(1) }; val p = sc.render(now).toComposeImageBitmap().toPixelMap(); var n = 0; for (x in 0 until p.width step 4) for (y in 0 until p.height step 4) if (p[x, y].alpha > 0.5f) n++; return n }
        try { assertEquals(0, run(200))
            for (act in listOf<() -> Unit>({ a.like(song) }, { a.like(song) }, { a.library.hide(song.id) })) { act(); delay(5); val n = run(720); assertTrue("light=$light: $n", n > 300); assertEquals("light=$light", 0, run(1500)) }
            a.library.hide(song.id); delay(5); assertEquals("allowed again: nothing to cry about", 0, run(720))
            a.library.settings { it.copy(motion = false) }; a.library.hide(song.id); delay(5); assertTrue("a still background does not take the faces away", run(720) > 300); assertEquals(0, run(1500)); a.library.settings { it.copy(kiss = false) }; a.like(song); delay(5); assertEquals("switched off", 0, run(720))
        } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } } }
}
