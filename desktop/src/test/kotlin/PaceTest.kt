package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Test
import java.io.File

/** How much work one picture is: at rest while a song plays, while the page moves, and in the open player. What is painted in software here takes longer than on a graphics chip, but in the same proportions. */
class PaceTest {
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun onePicture() = runBlocking<Unit>(Dispatchers.Main) {
        val out = File(System.getenv("SHOTS") ?: "build/shots"); val d = File("build/pace-${ProcessHandle.current().pid()}").apply { deleteRecursively(); mkdirs() }
        val app = Bbm(Shots.Fake(Form.Desk, d)); val l = Shots.songs("coldplay")
        l.take(12).forEach { app.library.like(it) }; app.library.create("Road trip", l.take(9)); app.library.settings { it.copy(welcomed = true, look = Look.Dark, glass = System.getenv("GLASS") != "0", motion = System.getenv("MOTION") != "0", updates = false) }; app.player.play(l, 0, "Road trip")
        val sc = ImageComposeScene(1320, 860, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(app, Form.Desk) }; var t = 0L
        fun one(): Float { t += 16_666_667; val t0 = System.nanoTime(); sc.render(t).close(); return (System.nanoTime() - t0) / 1e6f }
        suspend fun part(n: String, go: (Int) -> Unit = {}) { val ms = ArrayList<Float>(); repeat(60) { go(it); ms += one(); delay(3) }; val s = ms.sorted(); println("PACE $n: %.1f ms, slowest tenth %.1f".format(s[30], s[54])) }
        repeat(90) { one(); delay(25) }; part("rest"); part("wheel") { if (it % 5 == 0) sc.sendPointerEvent(PointerEventType.Scroll, Offset(500f, 400f), Offset(0f, 1f)) }
        app.nav.show(); repeat(60) { one(); delay(10) }; part("player"); app.nav.side = "lyrics"; repeat(60) { one(); delay(10) }; part("lyrics"); sc.close(); app.scope.cancel(); d.deleteRecursively() }
}
