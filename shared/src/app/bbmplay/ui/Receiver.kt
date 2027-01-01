package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*

/** The one loud colour of the receiver: its needle and the lamp that says "on air". It is never written with. */
private val Needle = Color(0xFFFF4A26)
private fun shortName(t: Track): String = Radio.frequency(t.title)?.first ?: t.title.split(' ').let { w -> var s = ""; for (x in w) { if (s.isNotEmpty() && s.length + x.length > 11) break; s = "$s $x".trim() }; s }.let { if (it.length > 13) it.take(12) + "…" else it }

/** The stations on the dial, and the way from one to the next. What is turned to is shown at once and played when the hand rests. */
@Stable private class Dial(val scope: CoroutineScope, first: Int) { val at = Animatable(first.toFloat()); var held by mutableStateOf(false); var size by mutableIntStateOf(0); private var job: Job? = null; private var jobAt: Job? = null
    var goal by mutableIntStateOf(first)
    fun go(i: Int, wait: Long, still: Boolean, tune: (Int) -> Unit) { val to = i.coerceIn(0, (size - 1).coerceAtLeast(0)); goal = to; job?.cancel(); jobAt?.cancel(); jobAt = scope.launch { if (still) at.snapTo(to.toFloat()) else at.animateTo(to.toFloat(), spring(0.82f, 320f)) }; job = scope.launch { delay(wait); tune(to) } } }

/** The player for radio: a receiver in the app's own colours, with the bars of every other player below it. */
@Composable fun Receiver(t: Track, modifier: Modifier = Modifier, close: () -> Unit) {
    val app = LocalApp.current; val nav = app.nav; val menu = LocalMenu.current; val form = LocalForm.current; val p = paint; val still = LocalStill.current; val tv = form == Form.Tv; val sc = rememberCoroutineScope()
    val q by app.player.queue.collectAsState(); val s by app.player.state.collectAsState(); val den = LocalDensity.current
    val saved by remember { app.library.data.map { it.stations }.distinctUntilChanged() }.collectAsState(app.library.data.value.stations); val region = app.library.data.value.settings.region
    // A station that was started by itself gets the most played ones of the country for neighbours.
    val alone = q.tracks.size < 2; val near = Radio.popularIn((region ?: app.platform.country).uppercase()); val more = if (alone) (load("radio:$near", 30) { Radio.stations(near) }.state.value as? Load.Done)?.v?.list.orEmpty() else emptyList()
    val list = if (alone) remember(t, more) { listOf(t) + more.map { it.track }.filter { it.id != t.id } } else q.tracks; val index = if (alone) 0 else q.index
    val dial = remember { Dial(sc, index) }; dial.size = list.size
    LaunchedEffect(index, list) { if (!dial.held && dial.goal != index || dial.at.targetValue.roundToInt() != index && !dial.held) { dial.goal = index; if (still) dial.at.snapTo(index.toFloat()) else dial.at.animateTo(index.toFloat(), spring(0.82f, 320f)) } }
    val tune: (Int) -> Unit = { i -> if (i in list.indices && list[i].id != app.player.queue.value.current?.id) { if (alone) app.player.play(list, i, word("Popular near you")) else app.player.jump(i) } }
    val shown = list.getOrNull(if (dial.held) dial.at.value.roundToInt() else dial.goal) ?: t; val turning = shown.id != t.id
    val backdrop = remember { HazeState() }; val frost = !tv && app.platform.blurs && !app.light && app.library.data.collectAsState().value.settings.navigationGlass
    val side = nav.side == "queue"; val play = remember { FocusRequester() }; val chosen = remember { FocusRequester() }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (frost) Modifier.hazeSource(backdrop) else Modifier).background(p.ground))
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { val w = maxWidth; val h = maxHeight
            val top = @Composable { m: Modifier -> Row(m.fillMaxWidth().arriving().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                if (form == Form.Desk) { RoundB(Icons.Rounded.KeyboardArrowDown, tr("Close the player"), 46.dp, 28.dp, fill = p.high, onClick = close); Spacer(Modifier.width(14.dp)) }
                Column(Modifier.weight(1f)) { T(if (side && w < 640.dp) tr("Stations") else tr("Receiver"), Type.head); T(queueName(q.from).ifBlank { tr("Live radio") } + if (list.size > 1) " · " + tr("{0} stations", list.size) else "", Type.small, color = p.soft) }
                if (app.casts) RoundB(Icons.Rounded.Cast, app.cast.on?.let { tr("Playing on {0}", it.name) } ?: tr("Play on another device"), 46.dp, 23.dp, if (app.cast.on != null || app.cast.joining != null) p.accent else p.text, p.high) { menu(CastSheet) } } }
            val screen = @Composable { m: Modifier, big: Float -> Screen(shown, turning, s, m, big) { app.player.resume() } }
            val scale = @Composable { m: Modifier -> Scale(list, dial, m, tune) }
            val hands = @Composable { small: Boolean -> Row(Modifier.widthIn(max = 420.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { val kept = saved.any { it.id == t.id }; val by = if (small) 48.dp else 56.dp
                RoundB(if (kept) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (kept) tr("Remove from your stations") else tr("Keep this station"), 48.dp, 25.dp, if (kept) starred(p) else p.text) { keepStation(app, t, menu); app.platform.tick() }
                RoundB(Icons.Rounded.SkipPrevious, tr("Previous"), by, by * .56f) { dial.go(dial.goal - 1, 0, still, tune) }
                PlayPause(if (small) 58.dp else 72.dp, p.fill, p.onFill, play)
                RoundB(Icons.Rounded.SkipNext, tr("Next"), by, by * .56f) { dial.go(dial.goal + 1, 0, still, tune) }
                RoundB(Icons.AutoMirrored.Rounded.VolumeUp, tr("Volume and controls"), 48.dp, 24.dp) { menu(Menu.Controls) } } }
            val keys = @Composable { m: Modifier -> Presets(saved, t, m) { x -> val i = list.indexOfFirst { it.id == x.id }; if (i >= 0) dial.go(i, 0, still, tune) else { val l = saved.asReversed(); app.player.play(l, l.indexOfFirst { it.id == x.id }.coerceAtLeast(0), word("Your stations")) } } }
            val stations = @Composable { m: Modifier -> StationList(list, t, saved, m, chosen) { x -> val i = list.indexOfFirst { it.id == x.id }; if (i >= 0) dial.go(i, 0, true, tune) else { val l = saved.asReversed(); app.player.play(l, l.indexOfFirst { it.id == x.id }.coerceAtLeast(0), word("Your stations")) } } }
            val foot = @Composable { CompositionLocalProvider(LocalHaze provides backdrop) { OnSmoke {
                // The search and the menu lie at the thumb, one on each side of the bar.
                Row(Modifier.widthIn(max = 500.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { FootKey(Icons.Rounded.Search, tr("Find a station")) { stationSought = true; nav.close(); nav.go(Page.RadioPage) }; Box(Modifier.weight(1f)) { HomeAndFaces(true) }; FootKey(Icons.Rounded.MoreHoriz, tr("More")) { menu(Menu.ForSong(t, playing = true)) } } } } }
            val bend = app.fold?.takeIf { it.level && !tv }
            if (tv) { val grip = remember { Grip() }; var held by remember { mutableStateOf(false) }
                fun hands() = grip.take() || runCatching { play.requestFocus() }.getOrDefault(false)
                LaunchedEffect(nav.menu, side) { if (nav.menu) { grip.hold(); return@LaunchedEffect }; repeat(10) { delay(70); if (!nav.open) return@LaunchedEffect; if (grip.back()) return@LaunchedEffect; if (if (side) runCatching { chosen.requestFocus() }.getOrDefault(false) else hands()) return@LaunchedEffect } }
                LaunchedEffect(held, nav.menu) { if (!held && !nav.menu) { delay(240); if (nav.open) hands() } }
                Gripped(grip) { Row(Modifier.fillMaxSize().gripped(grip).padding(horizontal = 51.dp, vertical = 27.dp).onFocusChanged { held = it.hasFocus }, Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).fillMaxHeight().focusGroup()) { if (side) stations(Modifier.fillMaxSize()) else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) { screen(Modifier.fillMaxWidth(), 64f); Sound(s.playing && !s.waiting, Modifier.weight(1f).fillMaxWidth()) } }
                    Column(Modifier.weight(1f).fillMaxHeight().focusGroup(), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                        if (side) screen(Modifier.fillMaxWidth(), 40f)
                        scale(Modifier.fillMaxWidth()); hands(false); if (!side) keys(Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) { Pill(if (side) tr("Receiver") else tr("Stations"), if (side) Icons.Rounded.Radio else Icons.AutoMirrored.Rounded.QueueMusic) { nav.side = if (side) "cover" else "queue" }; Spacer(Modifier.width(12.dp)); Hint(tr("Back"), if (!side || nav.leads) tr("mini player") else tr("receiver")) } } } } }
            else if (bend == null && w > 600.dp && w > h * .92f) { val low = h < 520.dp; val touch = form == Form.Phone; val pad = if (w > 900.dp) 44.dp else 22.dp
                Column(Modifier.padding(horizontal = pad).padding(top = if (touch) 14.dp else 8.dp, bottom = 10.dp)) { if (!low) top(Modifier)
                    Row(Modifier.weight(1f).padding(vertical = 8.dp), Arrangement.spacedBy(if (w > 900.dp) 48.dp else 24.dp), Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { if (side) stations(Modifier.fillMaxSize()) else Column(Modifier.widthIn(max = 620.dp).heightIn(max = if (w > 1100.dp) 560.dp else 620.dp), Arrangement.spacedBy(if (low) 8.dp else 20.dp)) { screen(Modifier.fillMaxWidth(), if (low) 52f else if (w > 1100.dp) 104f else 76f); Sound(s.playing && !s.waiting, Modifier.weight(1f).fillMaxWidth()) } }
                        Column(Modifier.weight(1f).widthIn(max = 560.dp).fillMaxHeight(), Arrangement.spacedBy(if (low) 10.dp else 28.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { if (side && !low) screen(Modifier.fillMaxWidth(), 44f); scale(Modifier.fillMaxWidth()); if (h > 360.dp) keys(Modifier.fillMaxWidth()); hands(low); Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { foot() } } } } }
            else { val y = remember { Animatable(0f) }; val small = h < 660.dp; val tiny = h < 480.dp
                Column(Modifier.graphicsLayer { translationY = y.value }.pointerInput(side) { if (side) return@pointerInput; detectVerticalDragGestures(onDragEnd = { if (y.value > 90.dp.toPx()) close() else if (y.value < -50.dp.toPx()) nav.side = "queue"; sc.launch { y.animateTo(0f, Springs.settle) } }, onDragCancel = { sc.launch { y.animateTo(0f, Springs.settle) } }) { _, d -> sc.launch { y.snapTo(y.value + d * if (y.value + d < 0) .35f else 1f) } } }
                    .align(Alignment.TopCenter).widthIn(max = 620.dp).fillMaxSize().padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 6.dp), Arrangement.spacedBy(if (small) 6.dp else 12.dp), Alignment.CenterHorizontally) {
                    if (!tiny) top(Modifier)
                    if (side) stations(Modifier.weight(1f).fillMaxWidth())
                    else { val upper = bend?.let { with(den) { it.from.toDp() } - 90.dp }
                        Column((if (upper != null && upper > 160.dp) Modifier.height(upper) else Modifier.weight(1f)).fillMaxWidth(), Arrangement.spacedBy(if (small) 6.dp else 16.dp)) { screen(Modifier.fillMaxWidth().then(if (small) Modifier.weight(1.6f, false) else Modifier), if (tiny) 48f else if (small) 60f else 92f); if (h > 390.dp) Sound(s.playing && !s.waiting, Modifier.weight(1f).fillMaxWidth()) }
                        if (upper != null && upper > 160.dp) Spacer(Modifier.weight(1f))
                        scale(Modifier.fillMaxWidth()); if (!small) keys(Modifier.fillMaxWidth()) }
                    hands(small); Spacer(Modifier.height(if (small) 0.dp else 2.dp)); foot() } } }
        if (form == Form.Phone) Grip(p.text.copy(.4f), close)
    }
}

/** One round key on the bar's own glass. */
@Composable private fun FootKey(icon: ImageVector, label: String, go: () -> Unit) = Box(Modifier.size(Bar.Tall)) { SmokePane(); Box(Modifier.fillMaxSize().tap(CircleShape, sink = .93f, label = label, onClick = go).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Ic(icon, Bar.Sign) } }

/** What an old radio would show in its window: the number if the station has one, or else its name. */
@Composable private fun Screen(t: Track, turning: Boolean, s: PlayState, modifier: Modifier, big: Float, again: () -> Unit) {
    val p = paint; val f = remember(t.title) { Radio.frequency(t.title) }; val bad = s.error != null && !turning; val sh = RoundedCornerShape(28.dp); val tight = big < 50f
    val say = when { turning -> tr("TUNING"); bad -> tr("OFF AIR"); s.waiting -> tr("CONNECTING"); s.playing -> tr("ON AIR"); else -> tr("PAUSED") }
    Column(modifier.raisedCard(sh).padding(horizontal = if (tight) 16.dp else 22.dp, vertical = if (tight) 10.dp else 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(if (say == "ON AIR") Needle else p.faint)); Spacer(Modifier.width(8.dp)); T(say, Type.tag.copy(fontSize = 12.sp), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }); T((t.quality?.removeSuffix(" lossless")?.let { if (t.lossless) tr("{0} · LOSSLESS", it) else it } ?: tr("LIVE")).uppercase(), Type.tag.copy(fontSize = 12.sp), color = p.soft) }
        val name = t.title
        if (f != null) { val (n, band) = f; val lead = if (band == "FM" && n.length < 5) "0" else ""
            Row(verticalAlignment = Alignment.Bottom) { T(n, TextStyle(fontSize = big.sp, lineHeight = (big * 1.08f).sp, fontWeight = FontWeight.Medium, letterSpacing = (-big * .055f).sp), Modifier.semantics { contentDescription = "$n $band" }.drawFront(lead, big)); T(band, Type.item, Modifier.padding(start = 8.dp, bottom = (big * .16f).dp), p.soft) }
            T(name, Type.head, align = TextAlign.Center) }
        else { val z = max(if (name.length > 24) big * .36f else if (name.length > 13) big * .44f else big * .52f, 24f)
            T(name, TextStyle(fontSize = z.sp, lineHeight = (z * 1.1f).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-z * .035f).sp), Modifier.padding(vertical = if (tight) 4.dp else (big * .14f).dp), lines = 2, align = TextAlign.Center) }
        if (bad) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) { T(s.error.orEmpty(), Type.small, Modifier.weight(1f, false), p.soft, 2); Spacer(Modifier.width(10.dp)); Pill(tr("Try again"), Icons.Rounded.Refresh, onClick = again) }
        else T(t.artist, Type.small, color = p.soft, align = TextAlign.Center)
    }
}
/** The pale nought in front of a number below a hundred. It is only an ornament, and nobody reads it out. */
@Composable private fun Modifier.drawFront(lead: String, big: Float): Modifier { if (lead.isEmpty()) return this; val m = rememberTextMeasurer(); val c = paint.text.copy(.20f); val l = m.measure(lead, LocalTextStyle.current.copy(fontFamily = LocalAppFont.current, fontSize = big.sp, lineHeight = (big * 1.08f).sp, fontWeight = FontWeight.Medium, letterSpacing = (-big * .055f).sp, color = c))
    return layout { x, k -> val b = x.measure(k); layout(b.width + l.size.width, b.height) { b.place(l.size.width, 0) } }.drawBehind { drawText(l, c, Offset(-l.size.width.toFloat(), 0f)) } }

/** The sound as dots, low tones in the middle. It follows what is really heard; on a slow device and on a television it is drawn less often. */
@Composable private fun Sound(on: Boolean, modifier: Modifier) {
    val p = paint; val app = LocalApp.current; val still = LocalStill.current; val motion = app.library.data.collectAsState().value.settings.motion; val calm = LocalForm.current == Form.Tv || app.light
    val half = 13; val v = remember { FloatArray(half) }; val tick = remember { mutableIntStateOf(0) }
    if (still || !motion) for (i in v.indices) v[i] = if (on) (.34f + .30f * sin(i * 1.15f + .7f) + .28f * exp(-i * .35f)).coerceIn(0f, 1f) else 0f
    else if (LocalAwake.current) LaunchedEffect(on) { if (on) Meter.watchers.incrementAndGet(); val bars = FloatArray(64); var last = 0L; var rest = 0
        try { while (rest < 24) { withFrameMillis { now -> if (now - last >= if (calm) 90 else 33) { val k = if (last == 0L) .3f else ((now - last) / 1000f).coerceAtMost(.12f); last = now; if (on) Meter.bars(bars) else { bars.fill(0f); rest++ }
            for (i in v.indices) { var m = 0f; for (b in i * 4 until i * 4 + 4) m = max(m, bars[b]); v[i] += (m - v[i]) * (1 - exp(-k * if (m > v[i]) 26f else 7f)) }; tick.intValue++ } } } } finally { if (on) Meter.watchers.decrementAndGet() } }
    Canvas(modifier.clearAndSetSemantics { }) { tick.intValue; val n = half * 2 - 1; val step = min(size.width / n, 17.dp.toPx()); val rows = ((size.height / step).toInt()).coerceIn(1, 13).let { if (it % 2 == 0) it - 1 else it }; val r = step * .27f; val mid = rows / 2
        val dim = p.text.copy(.17f); val x0 = center.x - (n - 1) * step / 2; val y0 = center.y - mid * step
        for (c in 0 until n) { val i = abs(c - half + 1); val h = v[i] * (mid + .6f); val red = c == half - 1
            for (y in 0 until rows) { val lit = red || abs(y - mid) <= h - .3f && (on || h > .4f); drawCircle(if (red) Needle else if (lit) p.text else dim, if (lit) r else r * .52f, Offset(x0 + c * step, y0 + y * step)) } } }
}

/** The scale. Every long stroke is a station, and the red needle stands still while the scale runs below it. */
@Composable private fun Scale(list: List<Track>, dial: Dial, modifier: Modifier, tune: (Int) -> Unit) {
    val p = paint; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val app = LocalApp.current; val now by rememberUpdatedState(tune); val m = rememberTextMeasurer(); var focus by remember { mutableStateOf(false) }; val gap = 92.dp; val dialGap = with(LocalDensity.current) { gap.toPx() }
    val style = LocalTextStyle.current.copy(fontFamily = LocalAppFont.current, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold); val names = remember(list) { list.map(::shortName) }; val ground = p.ground
    val drag = rememberDraggableState { d -> dial.scope.launch { val was = dial.at.value.roundToInt(); dial.at.snapTo((dial.at.value - d / dialGap).coerceIn(-.35f, dial.size - .65f)); if (dial.at.value.roundToInt() != was) app.platform.tick() } }
    Canvas(modifier.height(78.dp).spotted().onFocusChanged { focus = it.isFocused }.onPreviewKeyEvent { e -> val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }; if (d == 0 || dial.goal + d !in list.indices) false else { if (e.type == KeyEventType.KeyDown) dial.go(dial.goal + d, 650, still, now); true } }.focusable()
        .semantics { contentDescription = tr("Tuner"); stateDescription = list.getOrNull(dial.goal)?.title.orEmpty(); progressBarRangeInfo = ProgressBarRangeInfo(dial.goal.toFloat(), 0f..(list.size - 1).coerceAtLeast(1).toFloat(), (list.size - 2).coerceAtLeast(0)); setProgress { dial.go(it.roundToInt(), 0, still, now); true } }
        .draggable(drag, Orientation.Horizontal, onDragStarted = { dial.held = true }, onDragStopped = { v -> val to = (dial.at.value - v / dialGap * .16f).roundToInt(); dial.go(to, 260, still, now); dial.held = false })
        .pointerInput(list) { detectTapGestures { o -> dial.go((dial.at.value + (o.x - size.width / 2f) / dialGap).roundToInt(), 120, still, now) } }) {
        if (focus && tv) { val e = 9.dp.toPx(); drawRoundRect(p.text, Offset(-e, -e / 2), Size(size.width + 2 * e, size.height + e), CornerRadius(16.dp.toPx()), style = Stroke(3.dp.toPx())) }
        val at = dial.at.value; val g = gap.toPx(); val y0 = 14.dp.toPx(); val long = 26.dp.toPx(); val short = 14.dp.toPx(); val reach = (size.width / 2 / g).toInt() + 2; val base = at.roundToInt(); val fine = 1.6.dp.toPx()
        clipRect { for (i in base - reach..base + reach) { val x = center.x + (i - at) * g
            for (k in 0..7) if (i + k / 8f in 0f..(list.size - 1f)) { val u = x + k * g / 8; drawLine(p.text.copy(if (k == 0) .95f else .30f), Offset(u, y0 + if (k == 0) 0f else (long - short)), Offset(u, y0 + long), if (k == 0) fine * 1.25f else fine, StrokeCap.Round) }
            if (i in list.indices) { val l = m.measure(names[i], style, maxLines = 1); drawText(l, if (i == base) p.text else p.soft, Offset(x - l.size.width / 2f, y0 + long + 9.dp.toPx())) } }
            // The far ends fade into the page.
            drawRect(Brush.horizontalGradient(0f to ground, .14f to ground.copy(0f), .86f to ground.copy(0f), 1f to ground)) }
        val n = 6.dp.toPx(); drawPath(Path().apply { moveTo(center.x - n, 0f); lineTo(center.x + n, 0f); lineTo(center.x, n * 1.3f); close() }, Needle); drawLine(Needle, Offset(center.x, 4.dp.toPx()), Offset(center.x, y0 + long + 3.dp.toPx()), 2.6.dp.toPx(), StrokeCap.Round) }
}
/** The keys of an old car radio: the kept stations in the order they were kept, and a free one for what plays now. */
@Composable private fun Presets(saved: List<Track>, now: Track, modifier: Modifier, go: (Track) -> Unit) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val l = remember(saved) { saved.asReversed() }; val st = rememberLazyListState(); val sh = RoundedCornerShape(16.dp); val on = l.indexOfFirst { it.id == now.id }
    @Composable fun Key(tag: String, name: String, lit: Boolean, label: String, wide: Modifier, hold: (() -> Unit)? = null, press: () -> Unit) = Column(wide.tap(sh, label = label, hold = hold, onClick = press).clip(sh).background(if (lit) p.text else p.card).border(1.dp, if (lit) Color.Transparent else p.edge, sh).padding(horizontal = 6.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        T(tag, Type.tag, color = if (lit) p.ground else p.soft); T(name, Type.item.copy(fontSize = 13.sp, letterSpacing = (-.2).sp), color = if (lit) p.ground else p.text) }
    LaunchedEffect(on) { if (on >= 0) st.scrollToItem((on - 1).coerceAtLeast(0)) }
    LazyRow(Modifier.widthIn(max = 430.dp).then(modifier).focusGroup().grab(st, true), st, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        items(l.size, { l[it].id }) { i -> Key("P${i + 1}", shortName(l[i]), i == on, tr("Preset {0}, {1}", i + 1, l[i].title), Modifier.fillParentMaxWidth(.234f), { menu(Menu.ForSong(l[i])) }) { go(l[i]) } }
        // Up to four places stand open, as on the radio in a new car.
        val free = max(if (on < 0) 1 else 0, 4 - l.size); items(free) { k -> val next = k == 0 && on < 0; Key("P${l.size + k + 1}", if (next) tr("Keep") else tr("Free"), false, if (next) tr("Keep this station on preset {0}", l.size + 1) else tr("Preset {0} is free", l.size + k + 1), Modifier.fillParentMaxWidth(.234f)) { if (on < 0) { app.library.station(now); app.platform.tick() } else app.say(tr("Tune to a station first, then keep it here")) } } } }

private val Spoken = listOf("news", "talk", "politic", "sport", "information", "comedy", "culture", "education", "religio", "christian", "catholic", "islam", "quran", "speech"); private val Tuneful = listOf("music", "pop", "rock", "jazz", "classic", "hits", "bollywood", "dance", "electro", "house", "techno", "trance", "lofi", "lo-fi", "chill", "ambient", "metal", "country", "blues", "reggae", "hip", "rap", "soul", "folk", "indie", "oldies", "80", "90", "70", "60", "latin", "disco", "funk", "love", "romantic", "top", "adult", "lounge", "punk", "r&b", "rnb")
/** What a station says of itself: 1 music, 2 talk, 3 news, 0 nothing that would settle it. */
internal fun soundOf(t: Track): Int { val x = (t.artist.split(" • ").drop(1).lastOrNull().orEmpty() + " " + t.title).lowercase(); return when { "news" in x -> 3; Spoken.any { it in x } -> 2; Tuneful.any { it in x } -> 1; else -> 0 } }

/** The stations of the dial below one another; the one that plays is filled in. */
@Composable private fun StationList(list: List<Track>, now: Track, saved: List<Track>, modifier: Modifier, focus: FocusRequester, play: (Track) -> Unit) {
    val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; var pick by remember { mutableIntStateOf(0) }; val st = rememberLazyListState(); val sh = RoundedCornerShape(24.dp)
    // A station can stand in the queue twice, but two rows of one name would close the app.
    val l = remember(list, saved, pick) { when (pick) { 0 -> list; 4 -> saved.asReversed(); else -> list.filter { soundOf(it) == pick } }.distinctBy { it.id } }
    LaunchedEffect(pick) { val i = l.indexOfFirst { it.id == now.id }; st.scrollToItem((i - 1).coerceAtLeast(0)) }
    Column(modifier) { Chips(listOf(tr("All"), tr("Music"), tr("Talk"), tr("News"), tr("Saved")), pick, Modifier.padding(vertical = 8.dp), pad = 2.dp) { pick = it }
        if (l.isEmpty()) Sorry(if (pick == 4) tr("Stations you keep appear here") else tr("None on this list"), if (pick == 4) Icons.Rounded.StarBorder else Icons.Rounded.Radio, if (pick == 4) tr("Keep {0}", now.title) else null) { app.library.station(now) }
        else LazyColumn(Modifier.weight(1f).focusGroup().grab(st), st, PaddingValues(top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(l.size, { l[it].id }) { i -> val t = l[i]; val on = t.id == now.id; val ink = if (on) p.ground else p.text; val f = remember(t.title) { Radio.frequency(t.title) }
            Row((if (on || i == 0 && l.none { it.id == now.id }) Modifier.focusRequester(focus) else Modifier).fillMaxWidth().tap(sh, sink = .985f, label = tr("Play {0}", t.title), hold = { menu(Menu.ForSong(t)) }) { if (on) app.player.toggle() else play(t) }.clip(sh).background(if (on) p.text else p.card).border(1.dp, if (on) Color.Transparent else p.edge, sh).padding(start = 14.dp, end = 16.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(76.dp)) { if (f != null) T(f.first, TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp), color = ink) else StationLogo(t, 44.dp, RoundedCornerShape(12.dp)) }
                Column(Modifier.weight(1f).padding(end = 10.dp)) { T(t.title, Type.item, color = ink); T(listOfNotNull(if (on) tr("On air") else null, t.artist.ifEmpty { null }).joinToString(" • "), Type.small, color = if (on) p.ground.copy(.86f) else p.soft) }
                if (on) Dancing(18.dp, ink) else if (saved.any { it.id == t.id }) Ic(Icons.Rounded.Star, 18.dp, starred(p)) } } } }
}
