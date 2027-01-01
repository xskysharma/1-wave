package app.bbmplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Test
import java.io.File
import kotlin.math.*

/** How a page moves under the wheel as Windows reports it: the way from picture to picture. An even hand must give an even movement, without stops and starts. */
class WheelTest {
    @Suppress("UNCHECKED_CAST")
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun anEvenHandMovesEvenly() = runBlocking<Unit>(Dispatchers.Main) {
        val d = File("build/wheel-${ProcessHandle.current().pid()}").apply { deleteRecursively(); mkdirs() }; val app = Bbm(Shots.Fake(Form.Desk, d))
        // Compose's own way with the wheel on Windows, also where this runs on another system.
        val k = "androidx.compose.foundation.gestures."; val own = Class.forName(k + "DesktopScrollable_desktopKt").getMethod("getLocalScrollConfig").invoke(null) as ProvidableCompositionLocal<Any>; val win = Class.forName(k + "WindowsWinUIConfig").getField("INSTANCE").get(null)
        val old = System.getenv("OLD") != null; lines = if (old) null else { _ -> 3f }
        for ((name, gap, turn) in listOf(Triple("one notch", 60, 3f), Triple("slow, 4 notches a second", 15, 3f), Triple("steady, 7 a second", 9, 3f), Triple("quick, 15 a second", 4, 3f), Triple("a touchpad", 1, 0.25f))) {
            val st = LazyListState(); var t = 0L; val sc = ImageComposeScene(900, 860, Density(1f), coroutineContext = Dispatchers.Main) { CompositionLocalProvider(LocalApp provides app, own provides win) { BbmTheme(app, Form.Desk, true, null) { Rows(Modifier.fillMaxSize(), st) { items(400) { Spacer(Modifier.fillMaxWidth().height(60.dp)) } } } } }
            fun at() = st.firstVisibleItemIndex * 60 + st.firstVisibleItemScrollOffset
            suspend fun one() { t += 16_666_667; sc.render(t).close(); delay(16) }
            repeat(6) { one() }
            val way = ArrayList<Int>(); val turns = if (name == "one notch") 1 else if (gap == 1) 60 else 8; repeat(turns * gap + 30) { i -> if (i % gap == 0 && i / gap < turns) sc.sendPointerEvent(PointerEventType.Scroll, Offset(400f, 400f), Offset(0f, turn / (if (old) 1f else 3f) * (if (gap == 1) 0.6f + 0.8f * ((i * 7) % 5) / 4 else 1f))); one(); way += at() }
            val step = way.zipWithNext { a, b -> b - a }; val busy = step.subList(if (turns > 1) gap else 0, ((turns - 1) * gap).coerceIn(12, step.size)).let { x -> /* Having arrived is not standing still. */ if (turns == 1) x.dropLastWhile { it == 0 } else x }; val rough = busy.zipWithNext { a, b -> abs(a - b) }.average() / busy.average().coerceAtLeast(0.01)
            println("WHEEL $name: ${way.last()} px, stood still in ${busy.count { it == 0 }} of ${busy.size} pictures, largest change of speed ${step.zipWithNext { a, b -> abs(a - b) }.max()} px, roughness %.2f, half the way after ${way.indexOfFirst { it >= way.last() / 2 } + 1} pictures\n   ${step.take(48).joinToString(" ")}".format(rough)); if (!old) check(busy.none { it == 0 } && rough < 0.3) { "$name: the page jerks" }; sc.close() }
        app.scope.cancel(); d.deleteRecursively(); lines = null }

    /** The mouse stands over a shelf: the page moves and the shelf stays. Sideways the shelf moves. Turned back in the middle of it, the page turns at once; at the end it stops, and comes back from there. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun theShelfStaysAndThePageTurns() = runBlocking<Unit>(Dispatchers.Main) {
        val d = File("build/shelf-${ProcessHandle.current().pid()}").apply { deleteRecursively(); mkdirs() }; val app = Bbm(Shots.Fake(Form.Desk, d)); lines = { 3f }; val st = LazyListState(); val shelf = LazyListState(); var t = 0L
        val sc = ImageComposeScene(900, 860, Density(1f), coroutineContext = Dispatchers.Main) { CompositionLocalProvider(LocalApp provides app) { BbmTheme(app, Form.Desk, true, null) { Rows(Modifier.fillMaxSize(), st) { item { LazyRow(Modifier.fillMaxWidth().height(860.dp).grab(shelf, true), shelf) { items(40) { Spacer(Modifier.size(200.dp, 300.dp)) } } }; items(30) { Spacer(Modifier.fillMaxWidth().height(60.dp)) } } } } }
        fun at() = if (st.firstVisibleItemIndex == 0) st.firstVisibleItemScrollOffset else 860 + (st.firstVisibleItemIndex - 1) * 60 + st.firstVisibleItemScrollOffset
        suspend fun go(n: Int) = repeat(n) { t += 16_666_667; sc.render(t).close(); delay(4) }
        fun turn(x: Float, y: Float) = sc.sendPointerEvent(PointerEventType.Scroll, Offset(400f, 200f), Offset(x, y))
        /* Three lines of 32 each, as in Scroll.kt. */ val notch = 96; go(6); turn(0f, 1f); go(60); check(at() == notch && shelf.firstVisibleItemScrollOffset == 0) { "page ${at()}, shelf ${shelf.firstVisibleItemScrollOffset}" }
        turn(1f, 0f); go(60); check(at() == notch && (shelf.firstVisibleItemIndex > 0 || shelf.firstVisibleItemScrollOffset > 0)) { "the shelf does not move sideways" }
        turn(0f, 1f); go(3); val a = at(); turn(0f, -1f); go(2); check(at() < a) { "it does not turn: $a, ${at()}" }; go(60)
        repeat(30) { turn(0f, 1f); go(2) }; go(60); check(!st.canScrollForward); val end = at(); turn(0f, -1f); go(60); check(end - at() == notch) { "from the end ${end - at()}" }
        sc.close(); app.scope.cancel(); d.deleteRecursively(); lines = null }
}
