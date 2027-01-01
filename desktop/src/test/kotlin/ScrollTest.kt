package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.jetbrains.skia.*
import org.junit.Test
import java.io.File
import kotlin.math.*

/** Turns the wheel slowly and fast, up and down, on a full page, and looks for two things: a picture that jumps in light although the page only moved, and one that takes far longer than its neighbours. */
class ScrollTest {
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun theWheelRunsCalmly() = runBlocking(Dispatchers.Main) {
        val out = File(System.getenv("SHOTS") ?: "build/shots").apply { mkdirs() }; val d = File("build/scroll-${ProcessHandle.current().pid()}").apply { deleteRecursively(); mkdirs() }; val bad = ArrayList<String>()
        val app = Bbm(Shots.Fake(Form.Desk, d)); val l = Shots.songs("coldplay"); val l2 = Shots.songs("ap-dhillon")
        l.take(12).forEach { app.library.like(it) }; app.library.create("Road trip", l.take(9)); app.library.settings { it.copy(welcomed = true, look = Look.Light, glass = System.getenv("GLASS") != "0", updates = false) }; app.player.play(l + l2, 0, "Road trip")
        val sc = ImageComposeScene(1320, 860, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(app, Form.Desk) }; var t = 0L; val small = Bitmap().apply { allocPixels(ImageInfo.makeN32Premul(66, 43)) }; val can = Canvas(small)
        fun picture(): Pair<Float, Float> { t += 16_666_667; val t0 = System.nanoTime(); val i = sc.render(t); val ms = (System.nanoTime() - t0) / 1e6f; can.drawImageRect(i, Rect.makeWH(1320f, 860f), Rect.makeWH(66f, 43f), SamplingMode.LINEAR, null, true); i.close(); var s = 0f; for (y in 0 until 43) for (x in 0 until 66) { val c = small.getColor(x, y); s += Color.getR(c) * 0.3f + Color.getG(c) * 0.59f + Color.getB(c) * 0.11f }; return s / (66 * 43) to ms }
        repeat(120) { picture(); delay(30) }
        fun wheel(y: Float) = sc.sendPointerEvent(PointerEventType.Scroll, Offset(500f, 400f), Offset(0f, y))
        for ((name, step, every) in listOf(Triple("warm", 1f, 6), Triple("slow", 0.2f, 3), Triple("fast", 3f, 4))) for (dir in listOf(1f, -1f)) { val m = ArrayList<Float>(); val ms = ArrayList<Float>()
            repeat(70) { k -> if (k % every == 0 && k < 60) wheel(step * dir); val (a, b) = picture(); m += a; ms += b; delay(2) }
            val jump = m.zipWithNext { a, b -> abs(a - b) }.max(); val s = ms.sorted(); println("$name ${if (dir > 0) "down" else "up"}: light jumps %.1f, picture %.0f ms, slowest tenth %.0f ms, slowest %.0f ms, over 50 ms: ${ms.count { it > 50 }}".format(jump, s[s.size / 2], s[s.size * 9 / 10], s.last()))
            if (name != "warm" && jump > 14f) bad += "$name: light jumps $jump" }
        sc.close(); app.scope.cancel(); d.deleteRecursively(); check(bad.isEmpty()) { bad.joinToString("\n") }
    }
}
