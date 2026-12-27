package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import app.bbmplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.*

/** What a scroller can hold on to: a list or a column. */
internal abstract class Reel { /** The share of everything that is in sight. */ abstract val view: Float; abstract val at: Float; abstract val moving: Boolean; /** Returns (view, at) in a single pass to avoid double layoutInfo scans per frame. */ open fun metrics(): Pair<Float, Float> = view to at; abstract suspend fun to(f: Float) }

/** A list knows only the rows in sight. The heights of those it has shown are remembered, the others are taken as their mean. */
private class Rowed(val st: LazyListState, val turned: Boolean) : Reel() { private val known = HashMap<Int, Int>(); private var sum = 0L; private var count = -1
    private fun learn(): LazyListLayoutInfo { val i = st.layoutInfo; if (i.totalItemsCount != count) { known.clear(); sum = 0; count = i.totalItemsCount }; i.visibleItemsInfo.forEach { v -> val h = v.size + i.mainAxisItemSpacing; val old = known.put(v.index, h); sum += h - (old ?: 0) }; return i }
    private fun mean() = if (known.isEmpty()) 1f else (sum.toFloat() / known.size).coerceAtLeast(1f)
    private fun all(i: LazyListLayoutInfo) = sum + (i.totalItemsCount - known.size) * mean() + i.beforeContentPadding + i.afterContentPadding
    private fun room(i: LazyListLayoutInfo) = (i.viewportEndOffset - i.viewportStartOffset).toFloat()
    private fun calcView(i: LazyListLayoutInfo) = if (i.visibleItemsInfo.isEmpty() || !st.canScrollForward && !st.canScrollBackward) 1f else (room(i) / all(i)).coerceIn(0.02f, 1f)
    private fun calcAt(i: LazyListLayoutInfo): Float { val v = i.visibleItemsInfo.firstOrNull() ?: return 0f; val f = if (!st.canScrollForward) 1f else if (!st.canScrollBackward) 0f else { var above = 0f; val m = mean(); if (v.index <= 600) for (k in 0 until v.index) above += known[k] ?: m.toInt() else above = v.index * m; ((above - v.offset) / (all(i) - room(i)).coerceAtLeast(1f)).coerceIn(0f, 1f) }; return if (turned) 1 - f else f }
    override val view get() = calcView(learn())
    override val at: Float get() = calcAt(learn())
    override fun metrics(): Pair<Float, Float> { val i = learn(); return calcView(i) to calcAt(i) }
    override val moving get() = st.isScrollInProgress
    override suspend fun to(f: Float) { val i = learn(); val m = mean(); var px = (if (turned) 1 - f else f) * (all(i) - room(i)); val n = i.totalItemsCount; if (n == 0) return; var k = 0; if (n <= 600) while (k < n - 1) { val h = known[k]?.toFloat() ?: m; if (px < h) break; px -= h; k++ } else { k = (px / m).toInt().coerceIn(0, n - 1); px -= k * m }; st.scrollToItem(k, px.toInt().coerceAtLeast(0)) } }
private class Poured(val st: ScrollState) : Reel() { override val view get() = if (st.maxValue in 1 until Int.MAX_VALUE) st.viewportSize / (st.maxValue + st.viewportSize).toFloat() else 1f; override val at get() = if (st.maxValue > 0) st.value.toFloat() / st.maxValue else 0f; override val moving get() = st.isScrollInProgress; override suspend fun to(f: Float) { st.scrollTo((f * st.maxValue).roundToInt()) } }

/** The app's own scroller: a thin line of glass at the edge that comes with the movement and goes with the rest. Taken by finger or mouse it grows, and the page follows the hand. */
internal fun Modifier.scroller(reel: Reel, top: Dp = 0.dp, bottom: Dp = 0.dp): Modifier = composed { val p = paint; val app = LocalApp.current; val tv = LocalForm.current == Form.Tv; val still = LocalStill.current; val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }; var finger by remember { mutableFloatStateOf(0f) }; val show = remember { Animatable(if (still) 1f else 0f) }; val fat = animateFloatAsState(if (held) 1f else if (over) 0.7f else 0f, spring(0.7f, 500f), label = "fat")
    if (!still) LaunchedEffect(reel) { snapshotFlow { reel.moving || held || over }.collectLatest { if (it) show.animateTo(1f, tween(110)) else { delay(900); show.animateTo(0f, tween(420)) } } }
    fun Density.thumb(h: Float): Pair<Float, Float> { val a = top.toPx() + 6.dp.toPx(); val track = (h - a - bottom.toPx() - 6.dp.toPx()).coerceAtLeast(1f); val t = (reel.view * track).coerceIn(minOf(46.dp.toPx(), track), track); return a to t }
    this.then(if (tv) Modifier else Modifier.pointerInput(reel) { awaitPointerEventScope { var grab = 0f; var job: Job? = null
        while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.firstOrNull() ?: continue; val mouse = c.type == PointerType.Mouse; val h = size.height.toFloat(); val (a, t) = thumb(h); val rest = (h - a - bottom.toPx() - 6.dp.toPx() - t).coerceAtLeast(1f); val y = c.position.y; val near = c.position.x > size.width - (if (mouse) 15 else 26).dp.toPx() && c.position.x <= size.width && y in a..(h - bottom.toPx())
            fun go() { finger = ((y - grab - a) / rest).coerceIn(0f, 1f); val f = finger; job?.cancel(); job = scope.launch { reel.to(f) } }
            if (held) { c.consume(); if (c.pressed) go() else held = false }
            else if (e.type == PointerEventType.Exit) over = false
            else if (e.type == PointerEventType.Press) { val at = a + reel.at * rest; val on = y in (at - 14.dp.toPx())..(at + t + 14.dp.toPx()); if (near && reel.view < 0.985f && (mouse || show.value > 0.3f && on)) { c.consume(); grab = if (on) y - at else t / 2; held = true; finger = reel.at; if (!mouse) app.platform.tick(); if (!on) go() } }
            else if (mouse && !c.pressed) over = near && reel.view < 0.985f } } })
        .drawWithContent { drawContent(); val s = show.value; if (s > 0.01f) { val (v, pos) = reel.metrics(); if (v < 0.985f) { val a = top.toPx() + 6.dp.toPx(); val track = (size.height - a - bottom.toPx() - 6.dp.toPx()).coerceAtLeast(1f); val t = (v * track).coerceIn(minOf(46.dp.toPx(), track), track); val rest = size.height - a - bottom.toPx() - 6.dp.toPx() - t; val f = fat.value; val w = (3.6f + 4.2f * f).dp.toPx(); val x = size.width - w - 4.dp.toPx(); val y = a + (if (held) finger else pos) * rest; val r = CornerRadius(w)
            if (f > 0.02f) drawRoundRect(p.text.copy(0.07f * s * f), Offset(x, a), Size(w, rest + t), r)
            drawRoundRect(if (p.dark) Color.Black.copy(0.30f * s) else Color.White.copy(0.55f * s), Offset(x - 0.8f * density, y - 0.8f * density), Size(w + 1.6f * density, t + 1.6f * density), r)
            drawRoundRect(androidx.compose.ui.graphics.lerp(p.text, p.accent, f).copy((0.42f + 0.40f * f) * s), Offset(x, y), Size(w, t), r); drawRoundRect(Brush.horizontalGradient(listOf(Color.White.copy(0.45f * s), Color.Transparent), x, x + w), Offset(x, y), Size(w * 0.6f, t), r) } } } }

/** In a window a page can be taken with the mouse and carried, as with a finger: one movement as long as the hand likes, and it glides on when let go. What a slider, a knob or the lit pane of a row of buttons takes for itself stays theirs. */
@Composable fun Modifier.grab(st: ScrollableState, sideways: Boolean = false, turned: Boolean = false, fling: FlingBehavior = ScrollableDefaults.flingBehavior()): Modifier { if (LocalForm.current != Form.Desk) return this; val w = if (turned) 1f else -1f
    return draggable(rememberDraggableState { st.dispatchRawDelta(it * w) }, if (sideways) Orientation.Horizontal else Orientation.Vertical, onDragStarted = { st.stopScroll() }, onDragStopped = { v -> st.scroll { with(fling) { performFling(v * w) } } }) }

/** A column that scrolls, with the scroller. */
@Composable fun Modifier.roll(top: Dp = 0.dp, bottom: Dp = 0.dp): Modifier { val s = rememberScrollState(); val r = remember(s) { Poured(s) }; Under(top) { s.canScrollBackward }; return scroller(r, top, bottom).grab(s).verticalScroll(s) }

/** Whether this is drawn inside a page, and not in a window above it. */
val LocalPage = staticCompositionLocalOf { false }
/** Tells the shell when a page has gone up under the clock, which then gets a ground of its own. At rest the page's colours reach the edge of the glass. */
@Composable private fun Under(top: Dp, away: () -> Boolean) { if (!LocalPage.current || top <= 0.dp) return; val nav = LocalApp.current.nav; LaunchedEffect(Unit) { snapshotFlow(away).collect { nav.under = it } } }

/** A list, with the scroller. */
@Composable fun Rows(modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), contentPadding: PaddingValues = PaddingValues(), reverseLayout: Boolean = false, verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom, horizontalAlignment: Alignment.Horizontal = Alignment.Start, content: LazyListScope.() -> Unit) { val r = remember(state, reverseLayout) { Rowed(state, reverseLayout) }
    Under(contentPadding.calculateTopPadding()) { state.canScrollBackward }
    val rise = LocalApp.current.nav.rise; val was = remember { rise }; LaunchedEffect(rise) { if (rise != was && !reverseLayout) { if (state.firstVisibleItemIndex > 6) state.scrollToItem(6); state.animateScrollToItem(0) } }
    LazyColumn(modifier.scroller(r, contentPadding.calculateTopPadding(), contentPadding.calculateBottomPadding()).grab(state, turned = reverseLayout), state, contentPadding, reverseLayout, verticalArrangement, horizontalAlignment, content = content) }
