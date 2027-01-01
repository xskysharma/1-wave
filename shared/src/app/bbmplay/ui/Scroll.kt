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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.*

/** What a scroller can hold on to: a list or a column. */
internal abstract class Reel { /** The share of everything that is in sight. */ abstract val view: Float; abstract val at: Float; abstract val moving: Boolean; abstract suspend fun to(f: Float) }

/** A list knows only the rows in sight. The heights of those it has shown are remembered, the others are taken as their mean. */
private class Rowed(val st: LazyListState, val turned: Boolean) : Reel() { private val known = HashMap<Int, Int>(); private var sum = 0L; private var count = -1
    private var previous: LazyListLayoutInfo? = null
    private fun learn(): LazyListLayoutInfo { val i = st.layoutInfo
        if (i === previous) return i
        previous = i; if (i.totalItemsCount != count) { known.clear(); sum = 0; count = i.totalItemsCount }; i.visibleItemsInfo.forEach { v -> val h = v.size + i.mainAxisItemSpacing; val old = known.put(v.index, h); sum += h - (old ?: 0) }; return i }
    private fun mean() = if (known.isEmpty()) 1f else (sum.toFloat() / known.size).coerceAtLeast(1f)
    private fun all(i: LazyListLayoutInfo) = sum + (i.totalItemsCount - known.size) * mean() + i.beforeContentPadding + i.afterContentPadding
    private fun room(i: LazyListLayoutInfo) = (i.viewportEndOffset - i.viewportStartOffset).toFloat()
    override val view get() = learn().let { i -> if (i.visibleItemsInfo.isEmpty() || !st.canScrollForward && !st.canScrollBackward) 1f else (room(i) / all(i)).coerceIn(0.02f, 1f) }
    override val at: Float get() { val i = learn(); val v = i.visibleItemsInfo.firstOrNull() ?: return 0f; val f = if (!st.canScrollForward) 1f else if (!st.canScrollBackward) 0f else { var above = 0f; val m = mean(); if (v.index <= 600) for (k in 0 until v.index) above += known[k] ?: m.toInt() else above = v.index * m; ((above - v.offset) / (all(i) - room(i)).coerceAtLeast(1f)).coerceIn(0f, 1f) }; return if (turned) 1 - f else f }
    override val moving get() = st.isScrollInProgress
    override suspend fun to(f: Float) { val i = learn(); val m = mean(); var px = (if (turned) 1 - f else f) * (all(i) - room(i)); val n = i.totalItemsCount; if (n == 0) return; var k = 0; if (n <= 600) while (k < n - 1) { val h = known[k]?.toFloat() ?: m; if (px < h) break; px -= h; k++ } else { k = (px / m).toInt().coerceIn(0, n - 1); px -= k * m }; st.scrollToItem(k, px.toInt().coerceAtLeast(0)) } }
private class Poured(val st: ScrollState) : Reel() { override val view get() = if (st.maxValue in 1 until Int.MAX_VALUE) st.viewportSize / (st.maxValue + st.viewportSize).toFloat() else 1f; override val at get() = if (st.maxValue > 0) st.value.toFloat() / st.maxValue else 0f; override val moving get() = st.isScrollInProgress; override suspend fun to(f: Float) { st.scrollTo((f * st.maxValue).roundToInt()) } }

/** The app's own scroller: a thin line of glass at the edge that comes with the movement and goes with the rest. Taken by finger or mouse it grows, and the page follows the hand. */
internal fun Modifier.scroller(reel: Reel, top: Dp = 0.dp, bottom: Dp = 0.dp): Modifier = composed { val p = paint; val app = LocalApp.current; val tv = LocalForm.current == Form.Tv; val still = LocalStill.current; val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }; var finger by remember { mutableFloatStateOf(0f) }; val show = remember { Animatable(if (still) 1f else 0f) }; val fat = animateFloatAsState(if (held) 1f else if (over) 0.7f else 0f, spring(0.7f, 500f), label = "fat")
    if (!still) LaunchedEffect(reel) { snapshotFlow { reel.moving || held || over }.collectLatest { if (it) show.animateTo(1f, tween(110)) else { delay(900); show.animateTo(0f, tween(420)) } } }
    fun Density.thumb(h: Float): Pair<Float, Float> { val a = top.toPx() + 6.dp.toPx(); val track = (h - a - bottom.toPx() - 6.dp.toPx()).coerceAtLeast(1f); val t = (reel.view * track).coerceIn(minOf(46.dp.toPx(), track), track); return a to t }
    this.then(if (tv) Modifier else Modifier.pointerInput(reel) { awaitPointerEventScope { var grab = 0f; var job: Job? = null
        while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.firstOrNull() ?: continue; val mouse = c.type == PointerType.Mouse
            if (!held && c.position.x < size.width - (if (mouse) 15 else 26).dp.toPx()) {
                if (over) over = false
                continue
            }
            val h = size.height.toFloat(); val (a, t) = thumb(h); val rest = (h - a - bottom.toPx() - 6.dp.toPx() - t).coerceAtLeast(1f); val y = c.position.y; val near = c.position.x > size.width - (if (mouse) 15 else 26).dp.toPx() && c.position.x <= size.width && y in a..(h - bottom.toPx())
            fun go() { finger = ((y - grab - a) / rest).coerceIn(0f, 1f); val f = finger; job?.cancel(); job = scope.launch { reel.to(f) } }
            if (held) { c.consume(); if (c.pressed) go() else held = false }
            else if (e.type == PointerEventType.Exit) over = false
            else if (e.type == PointerEventType.Press) { val at = a + reel.at * rest; val on = y in (at - 14.dp.toPx())..(at + t + 14.dp.toPx()); if (near && reel.view < 0.985f && (mouse || show.value > 0.3f && on)) { c.consume(); grab = if (on) y - at else t / 2; held = true; finger = reel.at; if (!mouse) app.platform.tick(); if (!on) go() } }
            else if (mouse && !c.pressed) over = near && reel.view < 0.985f } } })
        .drawWithContent { drawContent(); val s = show.value; if (s > 0.01f) { val v = reel.view; if (v < 0.985f) { val (a, t) = thumb(size.height); val rest = size.height - a - bottom.toPx() - 6.dp.toPx() - t; val f = fat.value; val w = (3.6f + 4.2f * f).dp.toPx(); val x = size.width - w - 4.dp.toPx(); val y = a + (if (held) finger else reel.at) * rest; val r = CornerRadius(w)
            if (f > 0.02f) drawRoundRect(p.text.copy(0.07f * s * f), Offset(x, a), Size(w, rest + t), r)
            drawRoundRect(if (p.dark) Color.Black.copy(0.30f * s) else Color.White.copy(0.55f * s), Offset(x - 0.8f * density, y - 0.8f * density), Size(w + 1.6f * density, t + 1.6f * density), r)
            drawRoundRect(androidx.compose.ui.graphics.lerp(p.text, p.accent, f).copy((0.42f + 0.40f * f) * s), Offset(x, y), Size(w, t), r); drawRoundRect(Brush.horizontalGradient(listOf(Color.White.copy(0.45f * s), Color.Transparent), x, x + w), Offset(x, y), Size(w * 0.6f, t), r) } } } }

/** In a window a page can be taken with the mouse and carried, as with a finger: one movement as long as the hand likes, and it glides on when let go. What a slider, a knob or the lit pane of a row of buttons takes for itself stays theirs. */
@Composable fun Modifier.grab(st: ScrollableState, sideways: Boolean = false, turned: Boolean = false, fling: FlingBehavior = ScrollableDefaults.flingBehavior()): Modifier { if (LocalForm.current != Form.Desk) return this; val w = if (turned) 1f else -1f
    return draggable(rememberDraggableState { st.dispatchRawDelta(it * w) }, if (sideways) Orientation.Horizontal else Orientation.Vertical, onDragStarted = { st.stopScroll(MutatePriority.UserInput) }, onDragStopped = { v -> st.scroll { with(fling) { performFling(v * w) } } }) }

/** How many lines one notch of the wheel is worth on Windows; elsewhere nobody sets it, and the wheel stays as it is there. */
var lines: ((PointerEvent) -> Float)? = null
/** What a page still has to go, and how fast it goes. */
private class Glide(val st: ScrollableState) { private var left = 0f; private var speed = 0f; private var quick = false; private var job: Job? = null
    fun add(px: Float, fine: Boolean, scope: CoroutineScope, limit: Float) { if (left * px < 0f) { left = 0f; speed = 0f }; left = (left + px).coerceIn(-limit, limit); quick = fine
        if (job?.isActive != true) job = scope.launch { try { st.scroll(MutatePriority.UserInput) { var last = 0L; var on = true
            // A pull that never overshoots, worked out exactly for the time that has passed: a late picture is a longer step and not a slower one.
            while (on) withFrameNanos { t -> val dt = if (last == 0L) 1 / 60f else ((t - last) / 1e9f).coerceIn(0f, 0.05f); last = t; val w = if (quick) 68f else 32f; val c = speed - w * left; val e = exp(-w * dt); val x = (c * dt - left) * e; val step = x + left; speed = (speed - w * c * dt) * e; left = -x
                if (abs(left) < 0.5f && abs(speed) < 30f) { scrollBy(step + left); on = false } else {
                    // Layout rounds to physical pixels. A fractional remainder
                    // does not mean the list has reached its boundary.
                    scrollBy(step)
                    if (step > 0f && !st.canScrollForward || step < 0f && !st.canScrollBackward) on = false
                } } } } finally { left = 0f; speed = 0f } } } }
/** The wheel in a window. Compose runs each notch at one fixed speed and then stands still until the next, so that a page jerks along under a calm hand. Here every notch only moves the goal, and the page follows it without a stop. [first]: before anything on the page is asked. */
@Composable fun Modifier.wheel(st: ScrollableState, turned: Boolean = false, first: Boolean = false, view: () -> Int = { 0 }): Modifier { val much = lines; if (much == null || LocalForm.current != Form.Desk) return this; val scope = rememberCoroutineScope(); val g = remember(st) { Glide(st) }
    return pointerInput(st, turned) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(if (first) PointerEventPass.Initial else PointerEventPass.Main); if (e.type != PointerEventType.Scroll || e.keyboardModifiers.isCtrlPressed || e.changes.any { it.isConsumed }) continue
        val y = e.changes.fold(0f) { a, c -> a + c.scrollDelta.y } * if (turned) -1 else 1; if (y == 0f || !(if (y > 0) st.canScrollForward else st.canScrollBackward)) continue
        val viewport = view().takeIf { it > 0 } ?: size.height
        if (viewport <= 0 || !y.isFinite()) continue
        val lineCount = much(e)
        if (!lineCount.isFinite() || lineCount <= 0f) continue
        val travel = if (lineCount >= 20f) viewport * 0.9f else lineCount * min(32.dp.toPx(), viewport / 20f)
        e.changes.forEach { it.consume() }
        g.add(y * travel, abs(y - y.roundToInt()) > 0.001f, scope, viewport * 1.25f) } } } }

/** A column that scrolls, with the scroller. */
@Composable fun Modifier.roll(top: Dp = 0.dp, bottom: Dp = 0.dp, s: ScrollState = rememberScrollState()): Modifier { val r = remember(s) { Poured(s) }; Under(top) { s.canScrollBackward }; Turns(s, r) { s.viewportSize }; return scroller(r, top, bottom).grab(s).verticalScroll(s).wheel(s) { s.viewportSize } }

/** Whether this is drawn inside a page, and not in a window above it. */
val LocalPage = staticCompositionLocalOf { false }
/** Tells the shell when a page has gone up under the clock, which then gets a ground of its own. At rest the page's colours reach the edge of the glass. */
@Composable private fun Under(top: Dp, away: () -> Boolean) { if (!LocalPage.current || top <= 0.dp) return; val nav = LocalApp.current.nav; LaunchedEffect(Unit) { snapshotFlow(away).collect { nav.under = it } } }

/** How wide the list is that this stands in. */
private val LocalRoom = compositionLocalOf<State<Dp>?> { null }
/** Hands the width to what is inside. In a list it is known before a row is built: asked for with BoxWithConstraints it would only come while the row is measured, and a whole shelf would then be built in one go within one picture. */
/** For what stands in a card or a sheet of its own: [Room] means the width there, not that of the page. */
@Composable internal fun OwnRoom(content: @Composable () -> Unit) = BoxWithConstraints { val w = maxWidth; val s = remember { mutableStateOf(w) }; if (s.value != w) SideEffect { s.value = w }; CompositionLocalProvider(LocalRoom provides s, content) }
@Composable fun Room(content: @Composable (Dp) -> Unit) { val r = LocalRoom.current; if (r != null) content(r.value) else BoxWithConstraints { content(maxWidth) } }
/** Whether a song in this list has room for columns. It is known once for the whole list, and a row hears of it only when it changes. */
@Composable internal fun wideRow(): Boolean { if (LocalForm.current != Form.Desk || !LocalWide.current) return false; val r = LocalRoom.current ?: return false; return remember(r) { derivedStateOf { r.value >= 860.dp } }.value }
/** The keys that turn pages reach the scroller of the page that is open. */
@Composable private fun Turns(st: ScrollableState, reel: Reel, view: () -> Int) { if (!LocalPage.current || LocalForm.current != Form.Desk) return; val nav = LocalApp.current.nav; val scope = rememberCoroutineScope(); val still = LocalStill.current; val den = LocalDensity.current
    DisposableEffect(st) { val f = { t: Turn -> val by = when (t) { Turn.On, Turn.PageOn -> 1; Turn.Back, Turn.PageBack -> -1; else -> 0 } * (if (t == Turn.On || t == Turn.Back) with(den) { 120.dp.toPx() } else view() * 0.72f)
            if (by > 0 && !st.canScrollForward || by < 0 && !st.canScrollBackward) false else { scope.launch { if (by != 0f) { if (still) st.scrollBy(by) else st.animateScrollBy(by) } else reel.to(if (t == Turn.First) 0f else 1f) }; true } }
        nav.turn = f; onDispose { if (nav.turn === f) nav.turn = null } } }
/** What the arrow keys reach comes clear of the bars that float over the page. The mouse never moves the page by a click. */
@OptIn(ExperimentalFoundationApi::class)
private class Clear(val tall: () -> Int, val top: Float, val foot: Float, val keys: () -> Boolean) : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float { if (abs(containerSize - tall()) > 2f) return super.calculateScrollDistance(offset, size, containerSize); if (!keys()) return 0f
    val above = offset - top; val below = offset + size - (containerSize - foot); return if (above < 0f) above else if (below > 0f) min(below, above) else 0f } }
/** Where a page stands. On a television the rows around those in sight are built ahead, piece by piece while nothing moves, and are kept for a while: a step of the remote then only has to push the page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun pageState(): LazyListState = if (LocalForm.current == Form.Tv) rememberLazyListState(remember { androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(440.dp, 300.dp) }) else rememberLazyListState()
/** Where a shelf stands. On a television as many of its tiles are built ahead as will be seen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun shelfState(): LazyListState = if (LocalForm.current == Form.Tv) rememberLazyListState(prefetchStrategy = remember { LazyListPrefetchStrategy(6) }) else rememberLazyListState()
/** The heading of a page stays whole as long as what the remote is on can be seen beneath it; further down it stands at one height. [gone]: how far the page has been pushed, or nothing when its beginning is out of reach. Shelves within go by their own rule. */
@OptIn(ExperimentalFoundationApi::class)
private class Perch(val tall: () -> Int, val gone: () -> Int?) : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float { val g = if (abs(containerSize - tall()) < 2f) gone() else null
    return if (g != null && offset + g + size <= containerSize * 0.72f) -g.toFloat() else Pivot.calculateScrollDistance(offset, size, containerSize) } }
/** A column that scrolls by [s], whose heading stays whole in the same way. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Perched(s: ScrollState, content: @Composable () -> Unit) = if (LocalForm.current != Form.Tv) content() else CompositionLocalProvider(LocalBringIntoViewSpec provides remember(s) { Perch({ s.viewportSize }) { s.value } }, content)
/** A list, with the scroller. */
@Composable fun Rows(modifier: Modifier = Modifier, state: LazyListState = pageState(), contentPadding: PaddingValues = PaddingValues(), reverseLayout: Boolean = false, verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom, horizontalAlignment: Alignment.Horizontal = Alignment.Start, content: LazyListScope.() -> Unit) { val r = remember(state, reverseLayout) { Rowed(state, reverseLayout) }
    Under(contentPadding.calculateTopPadding()) { state.canScrollBackward }
    val rise = LocalApp.current.nav.rise; val was = remember { rise }; LaunchedEffect(rise) { if (rise != was && !reverseLayout) { if (state.firstVisibleItemIndex > 6) state.scrollToItem(6); state.animateScrollToItem(0) } }
    Turns(state, r) { state.layoutInfo.viewportSize.height }; val lead = LocalKeys.current; val den = LocalDensity.current; val dt = contentPadding.calculateTopPadding(); val df = contentPadding.calculateBottomPadding()
    val room = remember { mutableStateOf(0.dp) }; val spec = if (LocalForm.current == Form.Desk && !reverseLayout && dt > 0.dp) remember(state, dt, df, den) { with(den) { Clear({ state.layoutInfo.viewportSize.height }, dt.toPx(), df.toPx(), { lead.value }) } } else if (LocalForm.current == Form.Tv && !reverseLayout) remember(state) { Perch({ state.layoutInfo.viewportSize.height }) { if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset else null } } else LocalBringIntoViewSpec.current; CompositionLocalProvider(LocalRoom provides room, LocalBringIntoViewSpec provides spec) { LazyColumn(modifier.layout { m, c -> room.value = c.maxWidth.toDp(); val x = m.measure(c); layout(x.width, x.height) { x.place(0, 0) } }.scroller(r, contentPadding.calculateTopPadding(), contentPadding.calculateBottomPadding()).grab(state, turned = reverseLayout).wheel(state, reverseLayout, true), state, contentPadding, reverseLayout, verticalArrangement, horizontalAlignment, content = content) } }
