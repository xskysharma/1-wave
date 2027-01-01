package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.jetbrains.skia.*
import org.junit.Test
import java.io.File
import kotlin.math.*

/** Walks through the pages with everything in motion, sixty pictures a second, and looks for a flash: a moment when the page is emptier than both what was there and what comes. */
class FlashTest {
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun nothingFlashes() = runBlocking(Dispatchers.Main) {
        val out = File(System.getenv("SHOTS") ?: "build/shots").apply { mkdirs() }; val d = File("build/flash-${ProcessHandle.current().pid()}").apply { deleteRecursively(); mkdirs() }; val bad = ArrayList<String>()
        for (look in listOf(Look.Light, Look.Dark).filter { System.getenv("LOOK") in listOf(null, it.name) }) {
            val app = Bbm(Shots.Fake(Form.Desk, File(d, look.name))); val l = Shots.songs("coldplay"); val l2 = Shots.songs("ap-dhillon")
            l.take(12).forEach { app.library.like(it) }; app.library.create("Road trip", l.take(9)); app.library.settings { it.copy(welcomed = true, look = look) }; app.player.play(l, 0, "Road trip")
            val sc = ImageComposeScene(1320, 860, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(app, Form.Desk) }
            var t = 0L; val small = Bitmap().apply { allocPixels(ImageInfo.makeN32Premul(66, 43)) }; val can = Canvas(small)
            suspend fun frame(): Pair<FloatArray, Image> { t += 16_666_667; val i = sc.render(t); can.drawImageRect(i, Rect.makeWH(1320f, 860f), Rect.makeWH(66f, 43f), SamplingMode.LINEAR, null, true); val a = FloatArray(66 * 43); for (y in 0 until 43) for (x in 0 until 66) { val c = small.getColor(x, y); a[y * 66 + x] = (Color.getR(c) * 0.3f + Color.getG(c) * 0.59f + Color.getB(c) * 0.11f) }; delay(4); return a to i }
            // How much there is to see on the page itself: the spread of its light, without the panes around it.
            fun much(a: FloatArray): Float { val v = ArrayList<Float>(); for (y in 1 until 36) for (x in 15 until 65) v += a[y * 66 + x]; val m = v.average(); return sqrt(v.sumOf { (it - m).pow(2) } / v.size).toFloat() }
            fun mean(a: FloatArray): Float { var s = 0f; for (y in 1 until 36) for (x in 15 until 65) s += a[y * 66 + x]; return s / (35 * 50) }
            repeat(200) { frame(); delay(12) }
            // Once there and back, so that what is measured is the way between pages and not the first answer of the network.
            app.nav.go(Page.Explore); repeat(220) { frame(); delay(12) }; app.nav.go(Page.Home); repeat(60) { frame() }
            val steps = listOf<Pair<String, () -> Unit>>("explore" to { app.nav.go(Page.Explore) }, "wait" to {}, "mine" to { app.nav.go(Page.Mine) }, "home" to { app.nav.go(Page.Home) }, "explore2" to { app.nav.go(Page.Explore) }, "liked" to { app.nav.go(Page.Mine2("liked")) }, "studio" to { app.nav.go(Page.Studio) }, "settings" to { app.nav.go(Page.SettingsPage) }, "home2" to { app.nav.go(Page.Home) }, "song" to { app.player.play(l2, 0, "Other") }, "player" to { app.nav.open = true }, "close" to { app.nav.back(); Unit })
            for ((n, go) in steps) { val a = frame(); val m0 = much(a.first); go(); val r = ArrayList<FloatArray>(); val pics = ArrayList<Image>(); repeat(if (n == "wait") 5 else 40) { val f = frame(); r += f.first; if (it < 24) pics += f.second }
                val m = r.map(::much); val low = m.min(); val end = m.last(); val jump = (listOf(a.first) + r).map(::mean).zipWithNext { x, y -> abs(x - y) }.max(); val line = "${look.name} $n: from %.1f lowest %.1f to %.1f, jump %.1f".format(m0, low, end, jump); println(line)
                if (n != "wait" && low < min(m0, end) * 0.72f) bad += line
                val w = 330; val s = Surface.makeRasterN32Premul(w * 6, 215 * 4); pics.forEachIndexed { i, p -> s.canvas.drawImageRect(p, Rect.makeWH(1320f, 860f), Rect.makeXYWH(w * (i % 6f), 215f * (i / 6), w.toFloat(), 215f), SamplingMode.LINEAR, null, true) }; File(out, "flash-${look.name}-$n.png").writeBytes(s.makeImageSnapshot().encodeToData()!!.bytes) }
            sc.close(); app.scope.cancel() }
        d.deleteRecursively(); check(bad.isEmpty()) { "Flashes:\n" + bad.joinToString("\n") }
    }
}
