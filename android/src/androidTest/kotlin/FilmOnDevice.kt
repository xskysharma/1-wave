package app.bbmplay

import android.graphics.Bitmap
import android.view.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.LocalApp
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.URL
import kotlin.math.*

class FilmOnDevice {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private fun get(n: String) = File(c.filesDir, n).also { f -> URL("http://127.0.0.1:8765/$n").openStream().use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun <T : View> find(v: View, k: Class<T>): T? = if (k.isInstance(v)) k.cast(v) else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), k) } }
    private fun <T> main(f: () -> T): T { var r: Result<T>? = null; InstrumentationRegistry.getInstrumentation().runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }

    @Test fun followsTheSong() { for ((file, codec) in listOf("ruler.webm" to "VP9", "ruler.mp4" to "H264")) { val app = (c.applicationContext as BbmApplication).bbm; val song = get("song.wav")
        ActivityScenario.launch(MainActivity::class.java).use { sc -> lateinit var a: MainActivity; sc.onActivity { a = it }; var ready = 0; var failed = false
            main { app.player.play(listOf(Track(song.path, "Test", listOf(Ref("T")), seconds = 60, source = Source.File)), 0, "t") }
            val laps = listOf(Lap(0, 2_000), Lap(20_000, 12_000)); val show = Cinema.Show(song.path, "clip-$codec", Stream("http://127.0.0.1:8765/$file", codec, 300, width = 320, height = 180, fps = 30), laps, app)
            main { a.setContent { CompositionLocalProvider(LocalApp provides app) { FilmScreen(show, Modifier.size(320.dp, 180.dp)) { ready++ } } } }
            fun off(): Long? = main { val v = find(a.window.decorView, TextureView::class.java) ?: return@main null; val b = v.getBitmap(32, 18) ?: return@main null; val s = ((b.getPixel(16, 9) and 255) * 219 / 255f / 5).roundToInt(); val want = Lips.place(laps, app.player.positionMs); val low = s * 1000L; if (want < low) want - low else if (want >= low + 1000) want - low - 999 else 0L }
            fun watch(name: String, ms: Long): List<Long> { val l = ArrayList<Long>(); val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { off()?.let { l += it }; Thread.sleep(60) }; println("FILM $codec $name n=${l.size} worst=${l.maxOfOrNull { abs(it) }} wrong=${l.count { abs(it) > 150 }} at=${main { app.player.positionMs }} playing=${app.player.state.value.playing} ready=$ready"); return l }
            val t0 = System.currentTimeMillis(); while (ready == 0 && System.currentTimeMillis() - t0 < 30_000) Thread.sleep(20); println("FILM $codec first picture after ${System.currentTimeMillis() - t0} ms"); assertTrue(ready > 0)
            watch("settling", 3_000); val calm = watch("steady", 6_000); main { app.player.seek(23_500) }; watch("after a jump", 2_500); val jumped = watch("after the jump", 5_000)
            main { app.player.seek(16_500) }; watch("back", 2_500); val before = watch("to the cut", 800); watch("the cut", 2_500); val after = watch("past the cut", 4_000); main { app.player.pause() }; Thread.sleep(1200); val held = watch("paused", 1_000); main { app.player.pause(); app.player.seek(8_000) }; Thread.sleep(2000); val moved = watch("moved while paused", 1_000)
            for ((n, l) in listOf("steady" to calm, "jumped" to jumped, "before" to before, "after" to after, "paused" to held, "moved" to moved)) { assertTrue(n, l.isNotEmpty()); assertTrue("$codec $n: $l", l.count { abs(it) > 150 } <= l.size / 20) } } } }

    @Test fun pictures() { val gif = get("move.gif").readBytes(); assertTrue(OwnCovers.moves(gif)); val s = stillOf(gif, 300)!!; val o = android.graphics.BitmapFactory.decodeByteArray(s, 0, s.size); assertEquals(300, o.width); assertNull(stillOf("no".toByteArray(), 300)); if (android.os.Build.VERSION.SDK_INT < 28) return
        ActivityScenario.launch(MainActivity::class.java).use { sc -> lateinit var a: MainActivity; sc.onActivity { a = it }; main { a.setContent { MovingPicture(File(c.filesDir, "move.gif"), Modifier.size(200.dp)) } }; Thread.sleep(2500); val seen = HashSet<Int>()
            repeat(20) { main { find(a.window.decorView, android.widget.ImageView::class.java)?.let { v -> val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); seen += p.contentHashCode() } }; Thread.sleep(90) }; println("FILM gif pictures seen: ${seen.size}"); assertTrue("${seen.size}", seen.size > 4) } }
}
