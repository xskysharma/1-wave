package app.bbmplay

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Test
import java.io.File
import org.junit.Assert.assertEquals

/** What a hand does to a thing that can be pressed: under the mouse, held down, let go, and moved off. */
class TapTest {
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun aHandIsFelt() = runBlocking<Unit>(Dispatchers.Main) {
        val d = File("build/tap-${ProcessHandle.current().pid()}").apply { deleteRecursively(); mkdirs() }; val app = Bbm(Shots.Fake(Form.Desk, d)); app.library.settings { it.copy(welcomed = true, look = Look.Dark) }; var clicks = 0; var holds = 0
        val sc = ImageComposeScene(300, 120, Density(1f), coroutineContext = Dispatchers.Main) { CompositionLocalProvider(LocalApp provides app) { BbmTheme(app, Form.Desk, true, null) { Box(Modifier.fillMaxSize().background(Color.Black)) { Box(Modifier.padding(20.dp).size(240.dp, 70.dp).tap(RoundedCornerShape(16.dp), hold = { holds++ }) { clicks++ }.background(Color(0xFF4060A0), RoundedCornerShape(16.dp))) } } } }; var t = 0L
        fun hash(x: org.jetbrains.skia.Image) = org.jetbrains.skia.Bitmap.makeFromImage(x).readPixels()!!.contentHashCode()
        suspend fun look(name: String, n: Int, ms: Long = 16): Int { var h = 0; repeat(n) { t += 16_000_000; val i = sc.render(t); h = hash(i); System.getenv("PIC")?.let { p -> if (it == n - 1) File(p, "tap-$name.png").writeBytes(i.encodeToData()!!.bytes) }; i.close(); delay(ms) }; println("TAP $name $h"); return h }
        fun hand(k: PointerEventType, x: Float, y: Float, down: Boolean = false) = sc.sendPointerEvent(k, Offset(x, y), timeMillis = t / 1_000_000, buttons = PointerButtons(isPrimaryPressed = down), button = if (k == PointerEventType.Press || k == PointerEventType.Release) PointerButton.Primary else null)
        val rest = look("rest", 5); hand(PointerEventType.Enter, 200f, 40f); hand(PointerEventType.Move, 200f, 40f); val over = look("over", 40)
        hand(PointerEventType.Press, 200f, 40f, true); val down = look("down", 6); hand(PointerEventType.Release, 200f, 40f); assertEquals(over, look("after", 80)); assertEquals(1, clicks)
        hand(PointerEventType.Press, 200f, 40f, true); val held = look("held", 90); hand(PointerEventType.Release, 200f, 40f); assertEquals(1, holds); assertEquals(1, clicks); assertEquals(over, look("after", 80))
        hand(PointerEventType.Move, 290f, 115f); assertEquals(rest, look("off", 40)); assertEquals(4, setOf(rest, over, down, held).size); sc.close(); app.scope.cancel(); d.deleteRecursively() }
}
