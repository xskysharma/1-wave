package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import app.bbmplay.audio.Repeat
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Wherever one presses on the song at the foot, the player opens; only the keys keep their own work. */
class BarTest {
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    private fun on(w: Int, h: Int, density: Float, form: Form, f: suspend (Bbm, suspend (Offset) -> Unit) -> Unit) = runBlocking(Dispatchers.Main) { val d = File("build/bar${System.nanoTime()}").apply { mkdirs() }
        val app = Bbm(Shots.Fake(form, d)); val l = List(5) { Track("s$it", "Song $it", listOf(Ref("Singer")), seconds = 200) }; app.library.settings { it.copy(welcomed = true, updates = false) }; app.player.play(l, 0, "Try")
        val sc = ImageComposeScene(w, h, Density(density), coroutineContext = Dispatchers.Main) { BbmApp(app, form) }; var t = 0L
        suspend fun run(n: Int) = repeat(n) { t += 16_666_667; sc.render(t).close(); delay(4) }
        /* On a phone's Home the player card says it all, and the song at the foot steps aside. */ if (form == Form.Phone) { run(20); app.nav.go(Page.Mine) }
        run(40); f(app) { at -> run(22); sc.sendPointerEvent(PointerEventType.Move, at); run(2); sc.sendPointerEvent(PointerEventType.Press, at); run(2); sc.sendPointerEvent(PointerEventType.Release, at); run(2); /* A second tap would skip: the first is only believed after that wait. */ delay(320); run(6) }; sc.close(); app.scope.cancel(); d.deleteRecursively(); Unit }
    /** Every place along the bar, one after another. What opens nothing has to be a key. */
    private suspend fun walk(app: Bbm, press: suspend (Offset) -> Unit, step: Float): Pair<Int, Int> { var opened = 0; var all = 0; val b = app.nav.bar!!; var x = b.left + b.height / 2; while (x < b.right - b.height / 3) { app.nav.close(); app.nav.menu = false; press(Offset(x, b.center.y)); all++; if (app.nav.open) opened++; x += step }; return opened to all }
    @Test fun wide() = on(1320, 860, 1f, Form.Desk) { app, press -> val b = app.nav.bar!!; val c = app.nav.thumb!!; press(c.center); assertTrue("the picture", app.nav.open); app.nav.close(); press(Offset(c.right + 60, b.center.y)); assertTrue("the title", app.nav.open); app.nav.close(); press(Offset(b.center.x, b.top + 3)); assertTrue("the rim", app.nav.open); val (o, n) = walk(app, press, b.width / 10); println("wide: $o of $n"); assertTrue("$o of $n", o >= n / 3) }
    /** Ctrl with a number opens a page, with S and R it mixes and repeats; without Ctrl the same keys do nothing. What nobody on the page takes, the window hands on, as in the app. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun keysOfAKeyboard() = runBlocking(Dispatchers.Main) { val d = File("build/keys${System.nanoTime()}").apply { mkdirs() }; val app = Bbm(Shots.Fake(Form.Desk, d)); app.library.settings { it.copy(welcomed = true, updates = false) }; app.player.play(List(5) { Track("s$it", "Song $it", listOf(Ref("Singer")), seconds = 200) }, 0, "Try")
        val sc = ImageComposeScene(1200, 800, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(app, Form.Desk) }; var t = 0L
        suspend fun run(n: Int) = repeat(n) { t += 16_666_667; sc.render(t).close(); delay(3) }
        run(30)
        suspend fun hit(k: androidx.compose.ui.input.key.Key, ctrl: Boolean = true) { for (y in listOf(androidx.compose.ui.input.key.KeyEventType.KeyDown, androidx.compose.ui.input.key.KeyEventType.KeyUp)) androidx.compose.ui.input.key.KeyEvent(k, y, isCtrlPressed = ctrl).let { e -> if (!sc.sendKeyEvent(e)) app.nav.keys?.invoke(e) }; run(4) }
        val K = androidx.compose.ui.input.key.Key; for ((k, p) in listOf(K.Two to Page.Explore, K.Three to Page.Mine, K.Four to Page.RadioPage, K.Five to Page.Studio, K.Six to Page.SettingsPage, K.One to Page.Home)) { hit(k); assertEquals("$k", p, app.nav.current.page) }
        hit(K.Two, false); assertEquals(Page.Home, app.nav.current.page); hit(K.S); assertTrue(app.player.queue.value.shuffled); hit(K.S); hit(K.S, false); assertFalse(app.player.queue.value.shuffled); hit(K.R); assertEquals(Repeat.All, app.player.queue.value.repeat); hit(K.R, false); assertEquals(Repeat.All, app.player.queue.value.repeat)
        sc.close(); app.scope.cancel(); d.deleteRecursively(); Unit }
    @Test fun phone() = on(734, 1600, 2f, Form.Phone) { app, press -> press(app.nav.thumb!!.center); assertTrue("the picture", app.nav.open); app.nav.close(); press(Offset(app.nav.thumb!!.right + 90, app.nav.bar!!.center.y)); assertTrue("the title", app.nav.open) }
}
