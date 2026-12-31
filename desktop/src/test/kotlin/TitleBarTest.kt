package app.bbmplay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The keys of the window: where they are, what they do, and how they look in every state. SHOTS=folder keeps the pictures. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class TitleBarTest {
    @Test fun threeLightsInTheCorner() = runBlocking(Dispatchers.Main) {
        val done = ArrayList<String>(); var active by mutableStateOf(true); var large by mutableStateOf(false); Chrome.paint = null; val den = 2f; val wide = 400f
        val sc = ImageComposeScene((wide * den).toInt(), 160, Density(den), coroutineContext = Dispatchers.Main) { TitleRow("Neon Rivers", true, active, large, { done += "small" }, { large = !large; done += "size" }, { done += "close" }) { it() } }
        try { var t = 0L; suspend fun run(n: Int = 12) { repeat(n) { t += 32_000_000; sc.render(t); delay(4) } }; fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
            fun key(n: String) = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(n) == true }.boundsInRoot
            fun colour(at: Offset): Int { val b = org.jetbrains.skia.Bitmap.makeFromImage(sc.render(t)); return b.getColor(at.x.toInt(), at.y.toInt()) }
            suspend fun click(at: Offset) { sc.sendPointerEvent(PointerEventType.Move, at); sc.sendPointerEvent(PointerEventType.Press, at, button = androidx.compose.ui.input.pointer.PointerButton.Primary); run(3); sc.sendPointerEvent(PointerEventType.Release, at, button = androidx.compose.ui.input.pointer.PointerButton.Primary); run() }
            run(); val l = listOf("Minimise", "Maximise", "Close").map(::key); assertEquals("in this order", l, l.sortedBy { it.left }); assertEquals("up to the corner", wide * den, l[2].right, 1f); for (b in l) { assertTrue("$b", b.width >= 28 * den && b.height >= 40 * den) }
            // The corner of the screen itself closes a large window.
            click(Offset(wide * den - 1, 0f)); assertEquals(listOf("close"), done); click(l[0].center); click(l[1].center); assertEquals(listOf("close", "small", "size"), done); assertTrue(large); key("Restore"); click(l[1].center); assertFalse(large)
            // Away from it, a window that is not in use shows three grey lights; a hand close to them brings the colours back.
            val spot = l[1].center + Offset(-10f, 0f); sc.sendPointerEvent(PointerEventType.Move, Offset(20f, 20f)); run(); val lit = colour(spot); active = false; run(); val grey = colour(spot); assertNotEquals(lit, grey); assertTrue("no colour left", (grey shr 8 and 255) - (grey shr 16 and 255) in -12..12); sc.sendPointerEvent(PointerEventType.Move, l[0].center); run(); assertEquals(lit, colour(spot)); active = true
            // By keyboard: Tab reaches each, Enter presses it.
            sc.sendPointerEvent(PointerEventType.Move, Offset(20f, 20f)); done.clear(); suspend fun press(k: Key) { sc.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown)); run(3); sc.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp)); run() }
            press(Key.Tab); press(Key.Enter); press(Key.Tab); press(Key.Tab); press(Key.Enter); assertEquals(listOf("small", "close"), done)
        } finally { sc.close() } }

    /** Every state on every ground, the light ones of the coming themes as well. */
    @Test fun looks() = runBlocking(Dispatchers.Main) { val to = System.getenv("SHOTS") ?: return@runBlocking; File(to).mkdirs(); Chrome.paint = null
        val grounds = listOf(Color(0xFF0D0E11) to Color(0xFFF5F5F7), Color.Black to Color(0xFFF5F5F7), Color(0xFFEBEFF1) to Color(0xFF14161A), Color(0xFFF4ECDC) to Color(0xFF221B11), Color(0xFFE4ECF7) to Color(0xFF111927))
        for ((n, at) in listOf("rest" to null, "hover" to 87f, "away" to null, "large" to 52f)) { val sc = ImageComposeScene(118 * 4, 40 * 4 * grounds.size, Density(4f), coroutineContext = Dispatchers.Main) { Column { for ((g, i) in grounds) Box(Modifier.height(40.dp).background(g)) { WindowKeys(g, i, n != "away", n == "large", {}, {}, {}) } } }
            try { var t = 0L; for (y in grounds.indices) { if (at != null) sc.sendPointerEvent(PointerEventType.Move, Offset(at * 4, (y * 40 + 20) * 4f)); repeat(12) { t += 32_000_000; sc.render(t); delay(4) }; val img = sc.render(t); val cut = org.jetbrains.skia.Surface.makeRasterN32Premul(118 * 4, 160).apply { canvas.drawImage(img, 0f, -160f * y) }.makeImageSnapshot(); File(to, "keys-$n-$y.png").writeBytes(cut.encodeToData()!!.bytes) } } finally { sc.close() } } }
}
