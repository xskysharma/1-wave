package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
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
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.bbmplay.audio.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.foundation.lazy.grid.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign

// How things move here: one small set of springs, so that everything feels cut from the same cloth.
object Springs {
    /** A highlight on its way: the edge in front arrives first, the one behind catches up, and in between it stretches. */
    val lead = spring<Float>(0.80f, 720f); val trail = spring<Float>(0.82f, 260f)
    /** Letting go: one small overshoot. */
    val settle = spring<Float>(0.72f, 300f)
    /** Large panes. */
    val soft = spring<Float>(0.86f, 260f)
    val pop = spring<Float>(0.42f, 520f)
}

/** The player on its way out of the song at the foot, and back into it: [k] is 0 in the bar and 1 when it fills the screen. */
class Rise(val k: State<Float>, private val nav: Nav) { var top by mutableStateOf<LayoutCoordinates?>(null)
    /** Back in the bar and no longer to be seen: a press belongs to the bar again. */ val gone get() = !nav.open && k.value < 0.03f
    val on get() = k.value < 0.999f; val q get() = k.value.coerceIn(0f, 1f); fun bar(s: Size) = nav.bar?.takeIf { it.height > 0f && it.bottom <= s.height * 1.1f } ?: Rect(0f, s.height, s.width, s.height * 1.2f); val thumb get() = nav.thumb.takeIf { nav.bar != null } }
val LocalRise = staticCompositionLocalOf<Rise?> { null }
/** The pane of the player: as large as the bar at first, it opens in one movement to the rims of the screen. Nothing in it is laid out anew on the way. */
fun Modifier.rising(r: Rise) = graphicsLayer { if (r.on) { val q = r.q; val b = r.bar(size);
        fun mix(a: Float, z: Float) = a + (z - a) * q
        translationY = if (r.gone) size.height * 3 else mix(b.top, 0f); alpha = (q * 7f).coerceAtMost(1f); clip = true
        val pane = RoundRect(mix(b.left, 0f), 0f, mix(b.right, size.width), mix(b.height.coerceAtMost(size.height), size.height), CornerRadius(mix(b.height / 2, 0f).coerceAtLeast(0f))); shape = object : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(pane) } } }.onGloballyPositioned { r.top = it }
/** The cover flies from its small place in the bar to its large one. */
@Composable fun Modifier.flying(): Modifier { val r = LocalRise.current ?: return this; var at by remember { mutableStateOf<Rect?>(null) }
    return onGloballyPositioned { c -> r.top?.takeIf { it.isAttached && c.isAttached }?.let { at = it.localBoundingBoxOf(c, false) } }.graphicsLayer { val a = at; val t = r.thumb; if (r.on && a != null && t != null && a.width > 0f) { val q = r.q; val up = r.bar(r.top?.size?.let { Size(it.width.toFloat(), it.height.toFloat()) } ?: return@graphicsLayer).top * (1 - q); val z = t.width / a.width; scaleX = z + (1 - z) * q; scaleY = scaleX; translationX = (t.center.x - a.center.x) * (1 - q); translationY = t.center.y + (a.center.y - t.center.y) * q - up - a.center.y } } }
/** What would stand in the way of the flying cover comes once it has passed, and goes before it returns. */
@Composable fun Modifier.arriving(): Modifier { val r = LocalRise.current ?: return this; return graphicsLayer { if (r.on) alpha = ((r.q - 0.6f) / 0.35f).coerceIn(0f, 1f) } }
/** Notes where the bar lies, and where its picture. */
@Composable fun Modifier.origin(picture: Boolean = false): Modifier { val nav = LocalApp.current.nav; return onGloballyPositioned { val b = it.boundsInRoot(); if (picture) nav.thumb = b else nav.bar = b } }

/** The two edges of a highlight that slides from place to place. */
class Stretch(private val a: State<Float>, private val b: State<Float>) { val from get() = min(a.value, b.value); val to get() = max(a.value, b.value) }
/** [tight]: a finger carries it. The springs run on from picture to picture while the goal moves; one started anew for every touch point would stand still until the finger rests. */
@Composable fun rememberStretch(at: Float, tight: Boolean = false): Stretch {
    val a = remember { mutableFloatStateOf(at) }; val b = remember { mutableFloatStateOf(at) }; val goal by rememberUpdatedState(at); val held by rememberUpdatedState(tight); val still = LocalStill.current
    LaunchedEffect(still) { val speed = FloatArray(2); val calm = still || coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        snapshotFlow { goal }.collect { if (calm) { a.floatValue = goal; b.floatValue = goal } else { var last = withFrameNanos { it }; val edges = arrayOf(a, b)
            while (edges.withIndex().any { (i, e) -> abs(e.floatValue - goal) > 0.0008f || abs(speed[i]) > 0.01f }) withFrameNanos { now -> var left = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; val x = floatArrayOf(a.floatValue, b.floatValue); val up = goal > x[1]
                while (left > 0f) { val dt = min(left, 0.002f); left -= dt; for (i in 0..1) { val s = if ((i == 1) == up) Springs.lead else Springs.trail; val k = s.stiffness * if (held) 2.6f else 1f; speed[i] += ((goal - x[i]) * k - 2 * s.dampingRatio * sqrt(k) * speed[i]) * dt; x[i] += speed[i] * dt } }
                a.floatValue = x[0]; b.floatValue = x[1] }
            a.floatValue = goal; b.floatValue = goal; speed.fill(0f) } } }
    return remember { Stretch(a, b) }
}

/** One of a few, side by side in a tray; a knob slides to the chosen one. */
/** The parts of a page as plain words: the one that is open is bright, with a short line of light under it. A television keeps its panes. */
@Composable fun PageTabs(items: List<String>, chosen: Int, modifier: Modifier = Modifier, height: Dp = 44.dp, onPick: (Int) -> Unit) { if (LocalForm.current == Form.Tv) return Segments(items, chosen, modifier, height, onPick); val app = LocalApp.current
    // Long words in other languages take a second line; nothing here scrolls sideways, which would hold back a sweep to the next section.
    FlowRow(modifier.focusGroup(), Arrangement.spacedBy(26.dp)) { items.forEachIndexed { i, name -> PageTab(name, i == chosen, height) { app.platform.tick(); onPick(i) } } } }
@Composable internal fun PageTab(name: String, on: Boolean, height: Dp = 44.dp, pick: () -> Unit) { val p = paint; val g = rememberGlow()
    Box(Modifier.height(height).tap(RoundedCornerShape(12.dp), role = Role.Tab, onClick = pick).semantics { selected = on; contentDescription = name }.drawBehind { if (on) { val w = 22.dp.toPx().coerceAtMost(size.width); val h = 3.dp.toPx(); val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f; drawRoundRect(Brush.horizontalGradient(listOf(g.from, g.to), x, x + w), Offset(x, size.height - h - 3.dp.toPx()), Size(w, h), CornerRadius(h)) } }, contentAlignment = Alignment.CenterStart) {
        T(name, Type.item.copy(fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), color = if (on) p.text else p.soft) } }

@Composable fun Segments(items: List<String>, chosen: Int, modifier: Modifier = Modifier, height: Dp = 40.dp, onPick: (Int) -> Unit) { val p = paint
    Glider(items.size, chosen, modifier.height(height).clip(CircleShape).background(p.text.copy(if (p.dark) 0.08f else 0.07f)).padding(3.dp), radius = height * 0.5f - 3.dp, name = { items[it] }, onPick = onPick) { i, c -> T(items[i], Type.item.copy(fontSize = 13.5.sp), Modifier.padding(horizontal = 6.dp), c) } }

/** A sweep of the hand across a page: [go] gets 1 for the next one and -1 for the one before, and says whether there is one. What scrolls sideways by itself keeps its own movement, until it stands at its end: a sweep that begins there is the page's. The page gives way a little under the finger. */
fun Modifier.sweep(steps: Boolean = true, go: (Int) -> Boolean): Modifier = composed {
    if (LocalForm.current != Form.Phone) return@composed this
    val now by rememberUpdatedState(go)
    val app = LocalApp.current
    val still = LocalStill.current
    val sc = rememberCoroutineScope()
    val offset = remember(still) { mutableFloatStateOf(0f) }
    val den = LocalDensity.current
    val beyond = remember(still, steps, den) { object : NestedScrollConnection {
        /** Whether the row under the finger moves by itself; unknown until it has had its first chance. */
        private var own: Boolean? = null
        private var sum = 0f
        private var settling: Job? = null
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || consumed.x == 0f && available.x == 0f) return Offset.Zero
            if (own == null) { own = abs(consumed.x) > 0.5f; sum = 0f; if (own == false) settling?.cancel() }
            if (own != false) return Offset.Zero
            sum += available.x
            if (!still) with(den) { offset.floatValue = (sum * 0.24f).coerceIn(-40.dp.toPx(), 40.dp.toPx()) }
            return Offset(available.x, 0f)
        }
        override suspend fun onPreFling(available: Velocity): Velocity {
            val mine = own == false; own = null; if (!mine) return Velocity.Zero
            val far = abs(sum) / den.density; val fast = abs(available.x) / den.density; val way = if (sum < 0) 1 else -1
            // A little more is asked for than on free ground: the hand may only have wanted the row.
            val hit = (far >= 72f || far >= 32f && fast > 500f) && available.x * sum >= 0f && now(way)
            if (hit) app.platform.tick()
            val from = if (hit && steps) way * with(den) { 22.dp.toPx() } else offset.floatValue
            settling = sc.launch { if (still) offset.floatValue = 0f else animate(from, 0f, animationSpec = Springs.settle) { v, _ -> offset.floatValue = v } }
            return Velocity(available.x, 0f)
        }
    } }
    nestedScroll(beyond).pointerInput(steps, still) {
        var sum = 0f
        var start = 0L
        var settling: Job? = null
        fun settle(from: Float) {
            settling?.cancel()
            if (still) return
            settling = sc.launch {
                animate(from, 0f, animationSpec = Springs.settle) { v, _ -> offset.floatValue = v }
            }
        }
        detectHorizontalDragGestures(
            onDragStart = {
                settling?.cancel()
                sum = 0f
                start = System.nanoTime()
            },
            onDragCancel = { settle(offset.floatValue) },
            onDragEnd = {
                val distance = abs(sum) / density
                val speed = distance / ((System.nanoTime() - start) / 1e9f).coerceAtLeast(0.02f)
                val direction = if (sum < 0) 1 else -1
                val threshold = (size.width / density * 0.16f).coerceIn(36f, 64f)
                val hit = (distance >= threshold || distance >= 22f && speed > 380f) && now(direction)
                if (hit) app.platform.tick()
                settle(if (hit && steps) direction * 22.dp.toPx() else offset.floatValue)
            }
        ) { c, delta ->
            c.consume()
            sum += delta
            if (!still) offset.floatValue = (sum * 0.24f).coerceIn(-40.dp.toPx(), 40.dp.toPx())
        }
    }.graphicsLayer { translationX = offset.floatValue }
}

/** Text whose digits roll over, like those of a counter. Nothing else in it moves. */
@Composable fun Rolling(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) { val still = LocalStill.current; val st = style.copy(fontFeatureSettings = "tnum")
    Row(modifier.clearAndSetSemantics { contentDescription = text }) { text.forEachIndexed { i, c -> key(text.length - i) { if (still || !c.isDigit()) T(c.toString(), st, color = color) else AnimatedContent(c, Modifier.clipToBounds(), transitionSpec = { (slideInVertically(spring(0.9f, 420f)) { it * 2 / 3 } + fadeIn(tween(150))) togetherWith (slideOutVertically(tween(150)) { -it * 2 / 3 } + fadeOut(tween(110))) using null }, label = "digit") { T(it.toString(), st, color = color) } } } } }

/** Songs of one column, one below the other. On a television they share a card, which says where the remote is going. */
@Composable internal fun Stack(modifier: Modifier = Modifier, content: @Composable () -> Unit) = if (LocalForm.current == Form.Tv) Grouped(modifier, inset = 14.dp, radius = 26.dp, content = content) else Column(modifier.fillMaxWidth()) { content() }
/** Rows that belong together on one card, with a hairline between each two. */
@Composable fun Grouped(modifier: Modifier = Modifier, inset: Dp = 20.dp, radius: Dp = 28.dp, content: @Composable () -> Unit) { val p = paint; val seams = remember { mutableStateOf(emptyList<Int>()) }; val sh = RoundedCornerShape(radius)
    Layout({ CompositionLocalProvider(LocalInset provides inset, content) }, modifier.fillMaxWidth().raisedCard(sh).drawBehind { seams.value.forEach { y -> drawRect(p.line, Offset(inset.toPx(), y - 0.5f), Size(size.width - inset.toPx() * 2, 1f)) } }) { rows, room ->
        val l = rows.map { it.measure(room.copy(minHeight = 0, maxHeight = Constraints.Infinity)) }; val ends = l.runningFold(0) { y, x -> y + x.height }; val s = ends.drop(1).dropLast(1); if (s != seams.value) seams.value = s
        layout(room.maxWidth, ends.last()) { l.forEachIndexed { i, x -> x.place(0, ends[i]) } } } }

/** A line of water at the foot of a pane. [level] is its height, 0 to 1. It rests with the music. */
@Composable fun Tide(level: Float, modifier: Modifier = Modifier, color: Color = paint.glow, strength: Float = 1f) { val h = animateFloatAsState(level.coerceIn(0f, 1f), spring(0.6f, 60f), label = "tide"); val t = if (LocalStill.current) remember { mutableFloatStateOf(0.9f) } else drift(7000, 2 * PI.toFloat(), 30); val path = remember { Path() }
    Canvas(modifier.fillMaxSize()) { for (k in 0..1) { val y0 = size.height * (1 - h.value) + k * 5.dp.toPx(); val a = 4.dp.toPx(); path.reset(); path.moveTo(0f, size.height); var x = 0f; while (x <= size.width + 8) { val u = x / size.width * 2 * PI.toFloat(); path.lineTo(x, y0 + a * sin(u * 0.9f + t.value + k * 2f) + a * 0.5f * sin(u * 1.7f - t.value * 2 + k)); x += 8 }; path.lineTo(size.width, size.height); path.close()
        drawPath(path, Brush.verticalGradient(listOf(color.copy((if (k == 0) 0.22f else 0.30f) * strength), color.copy((if (k == 0) 0.40f else 0.55f) * strength)), y0 - a, size.height)) } } }

/** A button that turns into its own progress: a circle, then a capsule that fills with the share written on it, then a tick. */
@Composable fun Filling(share: Float, label: String, modifier: Modifier = Modifier, height: Dp = 48.dp) { val p = paint; val f = animateFloatAsState(share.coerceIn(0f, 1f), spring(1f, 90f), label = "filling"); val sweep = if (LocalStill.current) remember { mutableFloatStateOf(0.4f) } else rememberInfiniteTransition(label = "sweep").animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "sweep")
    val words = @Composable { c: Color -> Row(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterVertically) { if (label.isNotEmpty()) { T(label, Type.item, color = c); Spacer(Modifier.width(8.dp)) }; Rolling("${(share * 100).toInt().coerceIn(0, 100)}%", Type.item, c.copy(if (label.isEmpty()) 1f else 0.85f)) } }
    Box(modifier.height(height).clip(CircleShape).background(p.text.copy(0.12f)).semantics(true) { contentDescription = "$label ${(share * 100).toInt()} percent"; progressBarRangeInfo = ProgressBarRangeInfo(share.coerceIn(0f, 1f), 0f..1f) }) {
        words(p.text)
        // The words change colour exactly where the colour has reached them.
        Box(Modifier.fillMaxSize().drawWithContent { val x = size.width * f.value; clipRect(right = x) { drawRect(p.accent); val w = size.width * 0.3f; val s = sweep.value * size.width; drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(0.28f), Color.Transparent), s - w, s + w)); this@drawWithContent.drawContent() } }) { words(p.onAccent) } } }

/** A ring that closes as far as something has come. */
@Composable fun Ring(share: Float, size: Dp, color: Color, modifier: Modifier = Modifier, thick: Dp = 3.dp, inside: @Composable () -> Unit = {}) { val f = animateFloatAsState(share.coerceIn(0f, 1f), spring(1f, 120f), label = "ring")
    Box(modifier.size(size).drawBehind { val w = thick.toPx(); val o = Offset(w / 2, w / 2); val s = Size(this.size.width - w, this.size.height - w); drawArc(color.copy(color.alpha * 0.22f), 0f, 360f, false, o, s, style = Stroke(w)); drawArc(color, -90f, 360f * f.value, false, o, s, style = Stroke(w, cap = StrokeCap.Round)) }, contentAlignment = Alignment.Center) { inside() } }
@Composable fun Tick(size: Dp, color: Color) { val a = remember { Animatable(0f) }; val still = LocalStill.current; LaunchedEffect(Unit) { if (still) a.snapTo(1f) else a.animateTo(1f, tween(380, 90, FastOutSlowInEasing)) }
    Canvas(Modifier.size(size)) { val s = this.size.width; val p1 = Offset(s * 0.2f, s * 0.53f); val p2 = Offset(s * 0.42f, s * 0.74f); val p3 = Offset(s * 0.81f, s * 0.29f); val v = a.value; val w = s * 0.13f; val one = (v / 0.35f).coerceAtMost(1f); drawLine(color, p1, p1 + (p2 - p1) * one, w, StrokeCap.Round); if (v > 0.35f) drawLine(color, p2, p2 + (p3 - p2) * ((v - 0.35f) / 0.65f), w, StrokeCap.Round) } }

/** Keeps songs on this device: a round button that shows how far it is, and that they are there. */
@Composable fun SaveButton(tracks: List<Track>) { val menu = LocalMenu.current; val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val jobs = app.downloads.jobs
    val ids = remember(tracks) { tracks.mapTo(HashSet()) { it.id } }; val have = remember(d.downloads, ids) { ids.count { it in d.downloads } }; val coming = jobs.filter { it.track.id in ids && it.failed == null }; val busy = coming.isNotEmpty(); val all = have == ids.size
    val share = if (ids.isEmpty()) 0f else { val n = have + coming.size; if (n == 0) 0f else (have + coming.sumOf { it.progress.toDouble() }.toFloat()) / n }
    val w by animateDpAsState(if (busy) 116.dp else 48.dp, spring(0.72f, 320f), label = "save")
    Box(Modifier.size(w, 48.dp).tap(CircleShape, sink = 0.92f, label = if (all) "On this device" else if (busy) "Downloading" else "Download") { if (busy) menu(Menu.Loads) else app.downloads.add(tracks) }, contentAlignment = Alignment.Center) {
        AnimatedContent(if (busy) 1 else if (all) 2 else 0, transitionSpec = { (fadeIn(tween(200)) + scaleIn(Springs.settle, 0.7f)) togetherWith fadeOut(tween(120)) using null }, label = "save") { s -> when (s) { 1 -> Filling(share, "", Modifier.fillMaxWidth()); 2 -> Box(Modifier.size(48.dp).then(if (softKeys()) Modifier.raised() else Modifier.clip(CircleShape).background(p.accent.copy(0.18f))), contentAlignment = Alignment.Center) { Tick(26.dp, p.accent) }; else -> Box(Modifier.size(48.dp).then(if (softKeys()) Modifier.raised() else Modifier.clip(CircleShape).background(p.high)), contentAlignment = Alignment.Center) { LoadMark(22.dp, p.text) } } } } }

/** News from the app in one small pill at the top. It changes its shape to fit what it says: a message, a song on its way, a tick. */
@Composable fun BoxScope.Island(app: Bbm) { val words = app.toasts.lastOrNull(); val job = app.downloads.jobs.firstOrNull { it.failed == null }; val count = app.downloads.jobs.count { it.failed == null }; val done = app.downloads.done
    val kind = when { words != null -> "say:${words.id}"; done != null -> "done:${done.id}"; else -> "" }; val menu = LocalMenu.current
    val dark = Color(if (paint.dark) 0xFF2A2B31 else 0xFF15161A); val g = paint.glow.let { readable(it, dark, 4f) }
    AnimatedVisibility(kind.isNotEmpty(), Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(top = 10.dp, start = 20.dp, end = 20.dp), enter = fadeIn(tween(120)) + scaleIn(spring(0.7f, 420f), 0.6f, TransformOrigin(0.5f, 0f)) + slideInVertically(spring(0.75f, 420f)) { -it }, exit = fadeOut(tween(180)) + scaleOut(tween(200), 0.7f, TransformOrigin(0.5f, 0f)) + slideOutVertically(tween(220)) { -it }) {
        var last by remember { mutableStateOf(kind) }; if (kind.isNotEmpty()) last = kind; val said = remember { mutableStateOf<Bbm.Said?>(null) }; words?.let { said.value = it }; val tv = LocalForm.current == Form.Tv
        Box(Modifier.shadow(18.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)).background(dark).border(1.dp, Color.White.copy(0.10f), RoundedCornerShape(26.dp)).then(if (last.startsWith("done")) Modifier.tap(RoundedCornerShape(26.dp), label = "Downloads") { menu(Menu.Loads) } else Modifier)) {
            AnimatedContent(last, contentAlignment = Alignment.Center, transitionSpec = { (fadeIn(tween(260, 70)) + scaleIn(spring(0.8f, 380f), 0.9f)) togetherWith fadeOut(tween(110)) using SizeTransform(false) { _, _ -> spring(0.74f, 330f) } }, label = "island") { k -> when {
                k.startsWith("say") -> { val s = remember { said.value }; val back = s?.undo != null && !tv
                    Row(Modifier.widthIn(max = 420.dp).semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 20.dp, end = if (back) 6.dp else 20.dp), verticalAlignment = Alignment.CenterVertically) { T(s?.text.orEmpty(), Type.item.copy(fontSize = 14.sp), Modifier.weight(1f, false).padding(vertical = 13.dp), Color.White, 3)
                        if (back) { Spacer(Modifier.width(12.dp)); Box(Modifier.height(44.dp).tap(CircleShape, label = "Undo") { app.undo(s) }.padding(vertical = 4.dp).clip(CircleShape).background(Color.White.copy(0.14f)).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { T("Undo", Type.item.copy(fontSize = 14.sp), color = Color.White) } } } }
                else -> { val fin = k.startsWith("done"); val t = remember { if (fin) done else job?.track }; Row(Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) { Art(t?.art, Modifier.size(44.dp), RoundedCornerShape(16.dp), 160); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { T(t?.title.orEmpty(), Type.item, color = Color.White); T(if (fin) "On this device" else if (count > 1) "Downloading • ${count - 1} more" else "Downloading", Type.small, color = Color.White.copy(0.7f)) }; Spacer(Modifier.width(12.dp))
                    if (fin) Box(Modifier.size(34.dp).clip(CircleShape).background(g), contentAlignment = Alignment.Center) { Tick(22.dp, dark) } else { Rolling("${((job?.progress ?: 1f) * 100).toInt()}%", Type.item, g); Spacer(Modifier.width(10.dp)); Ring(job?.progress ?: 1f, 30.dp, g) }; Spacer(Modifier.width(4.dp)) } } } } } } }

/** The sound as four sheets of frosted glass, one behind the other, from the bass far behind to the bright tones in front. They rise with the music itself and lie down when it stops. */
@Composable fun Swell(tones: Tones?, modifier: Modifier = Modifier) { val app = LocalApp.current; val p = paint; val s by app.player.state.collectAsState(); val still = LocalStill.current || app.light; val tv = LocalForm.current == Form.Tv; val layers = if (tv) 3 else 4
    val bars = remember { FloatArray(64) }; val soft = remember(still) { FloatArray(64) { if (still) 0.45f + 0.25f * sin(it * 0.5f) else 0f } }; val energy = remember(still) { FloatArray(4) { if (still) 0.6f - it * 0.08f else 0f } }; val phase = remember { FloatArray(4) { it * 1.7f } }; val tick = remember { mutableIntStateOf(0) }; val paths = remember { List(4) { Path() } }; val edges = remember { List(4) { Path() } }
    val glow by animateColorAsState(tones?.glow ?: p.glow, tween(1200), label = "swell"); val second by animateColorAsState(tones?.second ?: p.glow, tween(1200), label = "swell2")
    if (!still && LocalAwake.current) { DisposableEffect(Unit) { Meter.watchers.incrementAndGet(); onDispose { Meter.watchers.decrementAndGet() } }
        LaunchedEffect(s.playing) { var last = withFrameMillis { it }; while (true) { if (tv) kotlinx.coroutines.delay(24); withFrameMillis { now -> val dt = (now - last).coerceIn(1, 60) / 1000f; last = now; if (s.playing) Meter.bars(bars) else bars.fill(0f)
            // Up at once, down like breath: independent of how many pictures a second the screen shows.
            for (i in soft.indices) soft[i] += (bars[i] - soft[i]) * (1 - exp(-dt * if (bars[i] > soft[i]) 16f else 4.2f))
            for (k in 0..3) { var e = 0f; for (i in k * 14 until k * 14 + 18) e += soft[i]; e /= 18; energy[k] += (e - energy[k]) * (1 - exp(-dt * 9f)); phase[k] = (phase[k] + dt * (0.55f + 0.28f * k + energy[k] * 1.5f) * if (k % 2 == 0) 1 else -1) % (2 * PI.toFloat() * 20) }; tick.intValue++ }
            if (!s.playing && energy.max() < 0.004f) break } } }
    val grain = remember { grain() }; val soften = !tv && app.platform.blurs
    /** One pane of frosted glass, cut along the music: a shadow on what lies behind it, a milky body, a bevel that is lit from above, and gleams that wander along its edge. */
    fun DrawScope.sheet(k: Int) { val w = size.width; val h = size.height; val n = if (w > 2400) 72 else 48; val path = paths[k]; val edge = edges[k]; edge.reset(); val e = energy[k]; val f = 0.8f + 0.42f * k; val base = h * (0.96f - 0.035f * k); var px = 0f; var py = 0f; val v = (e * 5f).coerceAtMost(1f); if (v < 0.01f) return
        for (i in 0..n) { val u = i.toFloat() / n; val arch = 0.35f + 0.65f * sin(u * PI.toFloat()); val a = 0.5f + 0.5f * sin(u * f * 2 * PI.toFloat() + phase[k]); val b = 0.5f + 0.5f * sin(u * f * 3.7f * PI.toFloat() - phase[k] * 0.7f + k); val band = (abs(u - 0.5f) * 2 * 15 + k * 14).coerceAtMost(62f); val j = band.toInt(); val own = soft[j] + (soft[j + 1] - soft[j]) * (band - j)
            val y = base - h * (0.04f + (0.52f * e * (0.55f * a + 0.45f * b) + 0.32f * own * own) * arch * (1.12f - 0.13f * k)); val x = -w * 0.02f + u * w * 1.04f
            if (i == 0) edge.moveTo(x, y) else edge.quadraticTo(px, py, (px + x) / 2, (py + y) / 2); px = x; py = y }
        edge.lineTo(px, py); path.reset(); path.addPath(edge); path.lineTo(w * 1.02f, h); path.lineTo(-w * 0.02f, h); path.close(); val c = lerp(glow, second, k / (layers - 1f)); val d = density; val top = h * (0.72f - 0.55f * e)
        for ((o, z) in listOf(5f to 20f, 3f to 11f, 1.5f to 5f)) translate(0f, -o * d) { drawPath(edge, Color.Black.copy(0.055f * v), style = Stroke(z * d)) }
        drawPath(path, Brush.verticalGradient(0f to lerp(c, Color.White, 0.30f).copy(0.40f * v), 0.45f to c.copy(0.24f * v), 1f to c.copy(0.05f * v), startY = top, endY = h)); drawPath(path, Brush.verticalGradient(0f to Color.White.copy(0.17f * v), 0.6f to Color.White.copy(0.03f * v), 1f to Color.Transparent, startY = top, endY = h)); if (!tv) drawPath(path, grain, alpha = 0.55f * v)
        clipPath(path) { if (!tv) drawPath(edge, lerp(c, Color.White, 0.35f).copy(0.11f * v), style = Stroke(44f * d)); drawPath(edge, Color.White.copy(0.15f * v), style = Stroke(15f * d)); translate(0f, 6.5f * d) { drawPath(edge, Color.Black.copy(0.10f * v), style = Stroke(3.2f * d)) } }
        val g = 0.5f + 0.5f * sin(phase[k] * 0.35f + k); drawPath(edge, Brush.horizontalGradient(0f to Color.White.copy(0.10f * v), (g - 0.17f).coerceIn(0.01f, 0.97f) to Color.White.copy(0.30f * v), g.coerceIn(0.02f, 0.98f) to Color.White.copy(0.98f * v), (g + 0.13f).coerceIn(0.03f, 0.99f) to Color.White.copy(0.36f * v), 1f to Color.White.copy(0.10f * v)), style = Stroke(1.7f * d, cap = StrokeCap.Round)) }
    // The two at the back melt behind the two in front, as things do behind real frosted glass.
    Box(modifier.graphicsLayer { }) { if (soften) { Canvas(Modifier.matchParentSize().blur(13.dp, BlurredEdgeTreatment.Unbounded)) { tick.intValue; for (k in 0 until layers - 2) sheet(k) }; Canvas(Modifier.matchParentSize()) { tick.intValue; for (k in layers - 2 until layers) sheet(k) } } else Canvas(Modifier.matchParentSize()) { tick.intValue; for (k in 0 until layers) sheet(k) } } }
