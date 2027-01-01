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

/** Runs [f] on each frame while the song plays, and now and then while it doesn't. */
@Composable fun rememberPosition(every: Long = 0): State<Long> { val app = LocalApp.current; val s by app.player.state.collectAsState(); val q by app.player.queue.collectAsState(); val pos = remember { mutableLongStateOf(app.player.positionMs) }
    val awake = LocalAwake.current; val still = LocalStill.current; LaunchedEffect(s.playing, q.current?.id, every, awake, still) { while (true) { pos.longValue = app.player.positionMs; if (!s.playing || !awake || still) delay(300) else if (every > 0) delay(every) else withFrameMillis { } } }; return pos }

@Composable fun rememberLyrics(t: Track?): Load<Lyrics?> = lyricsOf(t).first
/** The words, and the way to ask for them once more. */
@Composable private fun lyricsOf(t: Track?): Pair<Load<Lyrics?>, () -> Unit> { if (t == null || t.live) return Load.Done(null) to {}; val app = LocalApp.current; val l = load("lyrics:${t.id}", 10) { java.util.Optional.ofNullable(app.words(t)) }
    // Timed words that came after the plain ones take their place.
    LaunchedEffect(t.id) { LyricsFinder.better.collect { if (it == t.id) l.again() } }
    // A connection that was gone for a moment is no reason to stay without words.
    val result = l.state.value
    val missing = result is Load.Failed || (result is Load.Done && !result.v.isPresent)
    var retries by remember(t.id) { mutableIntStateOf(0) }
    if (missing && LocalAwake.current && !LocalStill.current && retries < 2) {
        LaunchedEffect(t.id, retries) {
            delay(if (retries == 0) 8_000L else 24_000L)
            retries++
            l.again()
        }
    }
    return l.state.value.let<Load<java.util.Optional<Lyrics>>, Load<Lyrics?>> { when (it) { is Load.Done -> Load.Done(it.v.orElse(null)); is Load.Failed -> it; Load.Busy -> Load.Busy } } to l.again }

/** Soft light that moves: painted in small, laid down in large. */
@Composable private fun Light(modifier: Modifier = Modifier, light: DrawScope.() -> Unit) { if (LocalForm.current == Form.Desk) Box(modifier.fillMaxSize().once(8, light)) else Canvas(modifier.fillMaxSize().thrift(), light) }
/** The cover as living colour: a tiny copy, spread wide and turning slowly, so that no edge remains. */
@Composable fun Fluid(tones: Tones?, modifier: Modifier = Modifier) { val p = paint; val still = LocalStill.current || LocalForm.current == Form.Tv || !LocalApp.current.library.data.collectAsState().value.settings.motion
    // Light of the song's own colours, painted anew at the full sharpness of every screen. No small picture is stretched here, and a fine grain keeps the soft runs free of bands.
    val t = if (still) remember { mutableFloatStateOf(1.1f) } else drift(46_000, 2 * PI.toFloat(), if (LocalForm.current == Form.Desk) 15 else 30); val f = tones ?: Violet; val way: AnimationSpec<Color> = if (LocalApp.current.light) snap() else tween(900); val a by animateColorAsState(calm(f.glow), way, label = "f1"); val b by animateColorAsState(calm(f.second), way, label = "f2"); val c by animateColorAsState(calm(f.accent), way, label = "f3"); val d by animateColorAsState(f.deep, way, label = "f4"); val grain = remember { grain() }
    // True black: only a glow behind the picture, everything else is switched off.
    if (p.pure) { Light(modifier) { val u = t.value; drawRect(Color.Black); val m = max(size.width, size.height); fun glow(k: Color, x: Float, y: Float, r: Float, v: Float) { val o = Offset(x * size.width, y * size.height); drawCircle(Brush.radialGradient(0f to k.copy(v), 0.4f to k.copy(v * 0.5f), 0.75f to k.copy(v * 0.10f), 1f to Color.Transparent, center = o, radius = r * m), r * m, o) }; glow(a, 0.34f + 0.10f * sin(u), 0.24f, 0.42f, 0.34f); glow(b, 0.72f + 0.08f * cos(u), 0.32f, 0.36f, 0.24f) }; return }
    Box(modifier.fillMaxSize()) { Light { val u = t.value; val w = size.width; val h = size.height; val m = max(w, h); drawRect(Brush.linearGradient(listOf(lerp(d, a, 0.34f), lerp(d, b, 0.16f), Color(0xFF07070A)), Offset.Zero, Offset(w * 0.35f, h)))
        fun light(k: Color, x: Float, y: Float, r: Float, flat: Float, turn: Float, v: Float) { val o = Offset(x * w, y * h); withTransform({ rotate(turn, o); scale(1f, flat, o) }) { drawCircle(Brush.radialGradient(0f to k.copy(v), 0.22f to k.copy(v * 0.82f), 0.45f to k.copy(v * 0.48f), 0.68f to k.copy(v * 0.18f), 0.86f to k.copy(v * 0.04f), 1f to k.copy(0f), center = o, radius = r * m), r * m, o) } }
        light(a, 0.12f + 0.16f * sin(u), 0.10f + 0.08f * cos(u * 2), 0.62f, 0.72f, 18f + 14f * sin(u), 0.92f); light(b, 0.96f + 0.12f * cos(u), 0.40f + 0.14f * sin(u), 0.58f, 0.62f, -34f + 16f * cos(u), 0.86f)
        light(lerp(a, b, 0.5f), 0.20f + 0.18f * cos(u * 2), 0.78f + 0.08f * sin(u), 0.52f, 0.55f, 28f, 0.62f); light(c, 0.62f + 0.20f * sin(u * 2 + 1), 0.20f + 0.10f * cos(u + 2), 0.30f, 0.34f, -24f + 20f * sin(u), 0.34f); light(Color.Black, 0.46f + 0.10f * cos(u + 1), 0.52f, 0.34f, 0.40f, -30f + 12f * sin(u), 0.46f)
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(0.16f), 0.45f to Color.Black.copy(0.24f), 1f to Color.Black.copy(0.62f))) }; if (!LocalApp.current.light) Canvas(Modifier.fillMaxSize().graphicsLayer { }) { drawRect(grain, alpha = 0.55f) } } }
/** The finest noise, one screen point large. */
internal fun grain(): Brush = Grain
private val Grain: Brush by lazy { val n = 160; val b = ImageBitmap(n, n); val c = androidx.compose.ui.graphics.Canvas(b); val p = androidx.compose.ui.graphics.Paint(); val r = java.util.Random(7); for (y in 0 until n) for (x in 0 until n) { p.color = (if (r.nextBoolean()) Color.White else Color.Black).copy(r.nextFloat() * 0.055f); c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, p) }; ShaderBrush(ImageShader(b, TileMode.Repeated, TileMode.Repeated)) }

/** On the player everything is white on the song's own colours, in every look. Whatever a card or a light is made of has to be dark here too: a colour left from a light page would hide the white words. */
fun staged(p: app.bbmplay.ui.Paint) = p.copy(dark = true, ground = if (p.pure) Color.Black else Color(0xFF111013), text = Color.White, soft = Color.White.copy(0.90f), faint = Color.White.copy(0.72f), name = Color.White, line = Color.White.copy(0.14f), high = Color.White.copy(0.14f), panel = Color(0xFF1A191D), card = Color(0xFF1A191D), glow = if (p.dark) p.glow else Color(0xFF49494D), second = if (p.dark) p.second else Color(0xFF232326), accent = Color.White, onAccent = Color.Black, fill = Color.White, onFill = Color.Black)
@Composable fun OnStage(content: @Composable () -> Unit) { val w = staged(paint)
    CompositionLocalProvider(LocalPaint provides w) { ProvideTextStyle(LocalTextStyle.current.copy(color = Color.White), content) } }

/** Shared timeline with a buffered track, drag preview and keyboard seeking. */
@Composable fun WaveBar(modifier: Modifier = Modifier, slim: Boolean = false, tall: Dp = if (slim) 28.dp else 44.dp) { val app = LocalApp.current; val p = paint; val tv = LocalForm.current == Form.Tv; val pos = rememberPosition(if (tv) 500 else if (slim) 160 else 100); val s by app.player.state.collectAsState(); val q by app.player.queue.collectAsState(); val drag = remember(q.current?.id) { mutableStateOf<Float?>(null) }; var focus by remember { mutableStateOf(false) }; val id = q.current?.id.orEmpty(); val live = q.current?.live == true
    val dur by remember(id) { derivedStateOf { pos.value; app.player.durationMs } }; val fat = animateFloatAsState(if (drag.value != null || focus) 1f else 0f, Springs.settle, label = "fat")

    val glow = if (softKeys()) rememberGlow() else null
    val skips = remember { Skips() }; val sec = remember { derivedStateOf { pos.value / 1000 * 1000 } }; val wound = remember { longArrayOf(0) }
    Column(modifier) {
        if (!slim) Row(Modifier.fillMaxWidth()) { TimeText(pos, dur, drag, live); Spacer(Modifier.weight(1f)); if (!live && dur > 0) TimeText(pos, dur, drag, live, true) }
        Canvas(Modifier.fillMaxWidth().height(tall).onFocusChanged { focus = it.isFocused }.onPreviewKeyEvent { e -> val d = when (e.key) { Key.DirectionLeft -> -10_000L; Key.DirectionRight -> 10_000L; else -> 0L }; if (d != 0L && !live && dur > 0L) { if (e.type == KeyEventType.KeyDown) { val n = System.nanoTime() / 1_000_000; if (n - wound[0] > 170) { wound[0] = n; app.player.seek((app.player.positionMs + d).coerceIn(0, dur)) } }; true } else false }.focusable()
            .semantics { contentDescription = tr("Position"); val at = sec.value; stateDescription = tr("{0} of {1}", time(at), time(dur)); progressBarRangeInfo = ProgressBarRangeInfo(if (dur > 0) (at.toFloat() / dur).coerceIn(0f, 1f) else 0f, 0f..1f); if (!live && dur > 0L) setProgress { app.player.seek((it.coerceIn(0f, 1f) * dur).toLong()); true } }
            .pointerInput(id, dur, live) {
                if (dur > 0 && !live) detectTapGestures(
                    onDoubleTap = { app.skipByTap(skips, System.nanoTime() / 1_000_000, id, it.x >= size.width / 2f, true) },
                    onTap = { if (app.player.queue.value.current?.id == id) app.player.seek((it.x / size.width * dur).toLong()) }
                )
            }.pointerInput(id, dur, live) { if (dur > 0 && !live) detectHorizontalDragGestures({ drag.value = (it.x / size.width).coerceIn(0f, 1f) }, { drag.value?.let { d -> app.player.seek((d * dur).toLong()) }; drag.value = null }, { drag.value = null }) { c, _ -> c.consume(); drag.value = (c.position.x / size.width).coerceIn(0f, 1f) } }) {
            if (focus && tv) { val e = 10.dp.toPx(); val o = Offset(-e, -e / 2); val z = Size(size.width + 2 * e, size.height + e); val r = CornerRadius(16.dp.toPx()); drawRoundRect(p.text.copy(0.12f), o, z, r); drawRoundRect(p.text, o, z, r, style = Stroke(3.dp.toPx())) }
            val x = if (live) 1f else drag.value ?: if (dur > 0) (pos.value.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val y = size.height / 2
            val w = (if (slim) 3.dp else 4.dp).toPx()
            fun line(f: Float, color: Color) {
                drawLine(color, Offset(0f, y), Offset(size.width * f, y), w, StrokeCap.Round)
            }
            line(1f, p.text.copy(if (glow != null) .22f else .13f))
            if (dur > 0) line((app.player.bufferedMs.toFloat() / dur).coerceIn(0f, 1f), p.text.copy(.16f))
            if (glow != null && x > 0f) drawLine(Brush.horizontalGradient(listOf(glow.from, glow.to), 0f, max(1f, size.width * x)), Offset(0f, y), Offset(size.width * x, y), w, StrokeCap.Round) else line(x, p.text)
            if (!live && dur > 0) {
                val thumb = Offset(size.width * x, y)
                val radius = ((if (glow != null && !slim) 8.5f else 6f) + 3f * fat.value).dp.toPx()
                if (glow != null) return@Canvas knob(p, thumb, radius, app.light)
                drawCircle(p.text.copy(.1f), radius * 1.6f, thumb)
                drawCircle(p.text, radius, thumb)
            }
        }
    }
}
/** Asks for new words once a second, and not with every picture. */
@Composable fun TimeText(pos: State<Long>, dur: Long, drag: State<Float?>? = null, live: Boolean = false, left: Boolean = false, style: TextStyle = Type.small, color: Color = paint.faint) { val words by remember(dur, live, left) { derivedStateOf { val at = drag?.value?.let { (it * dur).toLong() } ?: pos.value; if (live) tr("LIVE") else if (left) "-" + time((dur - at).coerceAtLeast(0)) else time(at) } }; if (live) T(words, style, color = color) else Rolling(words, style, color) }

@Composable fun Heart(t: Track, size: Dp = 44.dp, color: Color = paint.text) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val on = remember(d.liked, t.id) { d.liked.any { it.id == t.id } }; val z = remember { Animatable(1f) }; val sc = rememberCoroutineScope(); val menu = LocalMenu.current; var spot by remember { mutableStateOf<Offset?>(null) }
    RoundB(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (on) tr("Remove from liked songs") else tr("Like"), size, size * 0.56f, if (on) Color(0xFFFF4D6D) else color, modifier = Modifier.onGloballyPositioned { if (it.isAttached) spot = it.boundsInRoot().center }.graphicsLayer { scaleX = z.value; scaleY = z.value }, hold = if (t.live) null else ({ menu(Menu.Add(listOf(t))) })) { app.like(t, spot); app.platform.tick(); if (!on) sc.launch { z.animateTo(1.35f, tween(110)); z.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f)) } } }

/** The song's picture, in the way the listener likes it. */
@Composable fun StageView(t: Track, side: Dp, modifier: Modifier = Modifier) { val app = LocalApp.current; val s by app.player.state.collectAsState(); val d by app.library.data.collectAsState(); val still = LocalStill.current
    val z = animateFloatAsState(if (s.playing) 1f else 0.9f, spring(dampingRatio = 0.75f, stiffness = 260f), label = "stage")
    val turn = remember { mutableFloatStateOf(0f) }; val spins = d.settings.stage != Stage.Cover; if (spins && !still && s.playing && LocalAwake.current) LaunchedEffect(Unit) { var last = withFrameMillis { it }; while (true) withFrameMillis { turn.floatValue = (turn.floatValue + (it - last) * 0.036f) % 360; last = it } }
    val film = app.cinema.show?.takeIf { it.song == t.id }; val skips = remember { Skips() }; val rise = LocalRise.current; Box(modifier.size(side).seekSurface(t, if (film != null) tr("Full screen") else tr("Show lyrics"), skips = skips) { if (film != null) app.cinema.full = true else app.nav.side = "lyrics" }.onGloballyPositioned { val b = rise?.top?.takeIf { x -> x.isAttached }?.localBoundingBoxOf(it, false) ?: it.boundsInWindow(); app.coverAt = if (film == null && d.settings.stage == Stage.Cover) intArrayOf(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt()) else null }.flying(), contentAlignment = Alignment.Center) { if (film != null) FilmStage(t, film, side) else when (d.settings.stage) {
        Stage.Cover -> Box(Modifier.fillMaxSize().then(if (LocalDeep.current && LocalForm.current != Form.Tv) Modifier.deep(RoundedCornerShape(28.dp)) else Modifier).graphicsLayer { scaleX = z.value; scaleY = z.value }.shadow(34.dp, RoundedCornerShape(28.dp), spotColor = Color.Black, ambientColor = Color.Black)) { AnimatedContent(t, contentKey = { it.id }, transitionSpec = { (fadeIn(tween(420)) + scaleIn(tween(420), 0.94f)) togetherWith fadeOut(tween(300)) }, label = "cover") { Art(it.art, Modifier.fillMaxSize().border(1.dp, Color.White.copy(0.12f), RoundedCornerShape(28.dp)), RoundedCornerShape(28.dp), 1200) } }
        Stage.Vinyl -> RecordView(t, side, turn, s.playing)
        Stage.Orbit -> { val bars = remember { FloatArray(64) }; val smooth = remember { FloatArray(64) }; val tick = remember { mutableIntStateOf(0) }; val p = paint
            if (!still && LocalAwake.current) { DisposableEffect(Unit) { Meter.watchers.incrementAndGet(); onDispose { Meter.watchers.decrementAndGet() } }; LaunchedEffect(Unit) { var last = withFrameNanos { it }; while (true) withFrameNanos { now -> val dt = ((now - last) / 1e9f).coerceIn(0f, 0.06f); last = now; Meter.bars(bars); for (i in bars.indices) smooth[i] += (bars[i] - smooth[i]) * (1 - exp(-dt * if (bars[i] > smooth[i]) 42f else 7.7f)); tick.intValue++ } } } else for (i in smooth.indices) smooth[i] = 0.35f + 0.3f * sin(i * 0.7f)
            Canvas(Modifier.fillMaxSize()) { tick.intValue; val r = size.minDimension * 0.355f; val n = 128; for (i in 0 until n) { val v = smooth[if (i < 64) i else 127 - i]; val a = (i * 360f / n - 90) * PI.toFloat() / 180; val l = r * (0.03f + 0.34f * v); drawLine(lerp(p.glow, Color.White, 0.25f + v * 0.6f), Offset(center.x + (r + 6) * cos(a), center.y + (r + 6) * sin(a)), Offset(center.x + (r + 6 + l) * cos(a), center.y + (r + 6 + l) * sin(a)), 3.dp.toPx(), StrokeCap.Round) } }
            Art(t.art, Modifier.fillMaxSize(0.68f).graphicsLayer { rotationZ = turn.floatValue }, CircleShape, 900) } }; SkipGlow(skips, RoundedCornerShape(28.dp)) { if (film == null && d.settings.stage == Stage.Cover) z.value else 1f }; FilmSwitch(t, side) } }

/** How dark the head of a full cover is: enough for white words on a white picture down to [words], then gone without an edge. */
private fun shade(words: Float): Array<Pair<Float, Color>> = arrayOf(0f to 0.60f, words to 0.53f, words + (1 - words) * 0.22f to 0.38f, words + (1 - words) * 0.45f to 0.21f, words + (1 - words) * 0.72f to 0.07f, 1f to 0f).map { (at, v) -> at to Color.Black.copy(v) }.toTypedArray()
/** How the picture ends: slowly at first. */
private val Melt = arrayOf(0f to Color.Black, 0.18f to Color.Black.copy(0.95f), 0.36f to Color.Black.copy(0.80f), 0.54f to Color.Black.copy(0.55f), 0.70f to Color.Black.copy(0.30f), 0.84f to Color.Black.copy(0.10f), 1f to Color.Transparent)
/** The cover from rim to rim, behind the clock and the words at the head, melting into the light of the song below. It takes the room of its place, and draws beyond it (so it is faded by [fade] in its own size, never with that place, which would cut it off): [above] to the upper rim of the screen, [below] under the name of the song. */
@Composable private fun FullCover(t: Track, wide: Dp, above: () -> Int, below: Dp, pull: () -> Float, fade: Modifier, modifier: Modifier) { val app = LocalApp.current; val s by app.player.state.collectAsState(); val still = LocalStill.current; val rise = LocalRise.current; val skips = remember { Skips() }
    val z = animateFloatAsState(if (s.playing) 1.05f else 1f, if (still) snap() else spring(0.9f, 60f), label = "breath")
    Box(modifier.seekSurface(t, tr("Show lyrics"), skips = skips) { app.nav.side = "lyrics" }) {
        Box(Modifier.matchParentSize().layout { m, c -> val w = wide.roundToPx(); val up = above(); val x = m.measure(Constraints.fixed(w, min(c.maxHeight + up + below.roundToPx(), (w * 1.34f).roundToInt()))); layout(c.maxWidth, c.maxHeight) { x.place((c.maxWidth - w) / 2, -up) } }
            .onGloballyPositioned { val b = rise?.top?.takeIf { x -> x.isAttached }?.localBoundingBoxOf(it, false) ?: it.boundsInWindow(); app.coverAt = intArrayOf(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), min(b.bottom, b.top + b.width).roundToInt()) }.then(fade)
            // Pulled down, it stays at the rim and grows with the hand.
            .graphicsLayer { val y = pull().coerceAtLeast(0f); transformOrigin = TransformOrigin(0.5f, 0f); translationY = -y; scaleX = 1f + y / size.height; scaleY = scaleX; compositingStrategy = CompositingStrategy.Offscreen; clip = true }
            .drawWithCache { val words = above().toFloat(); val foot = words + 150.dp.toPx(); val dark = Brush.verticalGradient(*shade(words / foot), endY = foot); val end = Brush.verticalGradient(*Melt, startY = size.height * 0.52f, endY = size.height); onDrawWithContent { drawContent(); drawRect(dark); drawRect(end, blendMode = BlendMode.DstIn) } }) {
            // One size for every height of the place, so that nothing is fetched again when a line below comes or goes.
            AnimatedContent(t, contentKey = { it.id }, transitionSpec = { fadeIn(tween(520)) togetherWith ExitTransition.KeepUntilTransitionsFinished using null }, label = "cover") { Art(it.art, Modifier.fillMaxSize().graphicsLayer { scaleX = z.value; scaleY = z.value }, RectangleShape, if (app.light) 800 else 1200, at = BiasAlignment(0f, -0.3f), soft = true) }
            SkipGlow(skips, RectangleShape) { 1f } }
        Box(Modifier.matchParentSize().then(fade)) { FilmSwitch(t, wide) } } }

/** A record and its sleeve. While music plays the sleeve steps aside and the arm comes down; at rest the record waits, half out of its sleeve. Turning the record by hand moves the song. */
@Composable private fun RecordView(t: Track, side: Dp, turn: MutableFloatState, playing: Boolean) { val app = LocalApp.current; val still = LocalStill.current; val out = animateFloatAsState(if (playing) 1f else 0f, if (still) snap() else spring(0.78f, 90f), label = "out"); /* Painted once as a whole, and then only turned. */ val whole = LocalForm.current != Form.Desk; val hand = remember { mutableStateOf<Float?>(null) }; val pos = rememberPosition(500); val dur = app.player.durationMs
    AnimatedContent(t, contentKey = { it.id }, transitionSpec = { (fadeIn(tween(380)) + scaleIn(spring(0.8f, 200f), 0.86f) + slideInHorizontally(spring(0.85f, 200f)) { it / 5 }) togetherWith (fadeOut(tween(240)) + scaleOut(tween(280), 0.92f) + slideOutHorizontally(tween(280)) { -it / 5 }) using null }, label = "record") { tr -> Box(Modifier.fillMaxSize()) {
        // The record: from behind the sleeve to the middle.
        Box(Modifier.size(side * 0.90f).align(Alignment.Center).graphicsLayer { val o = out.value; val z = 0.84f + 0.16f * o; scaleX = z; scaleY = z; translationX = size.width * 0.17f * (1 - o) }
            .pointerInput(dur, t.live) { if (dur <= 0 || t.live) return@pointerInput; var from = 0f; var sum = 0f; var was = 0f; fun angle(o: Offset) = atan2(o.y - size.height / 2f, o.x - size.width / 2f) * 180 / PI.toFloat()
                // One turn is twenty seconds of music.
                detectDragGestures({ from = app.player.positionMs.toFloat(); sum = 0f; was = angle(it); hand.value = from; app.platform.tick() }, { hand.value?.let { app.player.seek(it.toLong()) }; hand.value = null }, { hand.value = null }) { c, _ -> c.consume(); val a = angle(c.position); var d = a - was; if (d > 180) d -= 360; if (d < -180) d += 360; was = a; sum += d; turn.floatValue = (turn.floatValue + d).mod(360f); hand.value = (from + sum / 360 * 20_000).coerceIn(0f, (dur.toFloat() - 500).coerceAtLeast(0f)) } }) {
            Box(Modifier.fillMaxSize().shadow(26.dp, CircleShape, spotColor = Color.Black, ambientColor = Color.Black).graphicsLayer { rotationZ = turn.floatValue; if (whole) compositingStrategy = CompositingStrategy.Offscreen }.clip(CircleShape).drawBehind { drawCircle(Color(0xFF0B0B0D)); val r = size.minDimension / 2; for (i in 0..34) drawCircle(Color.White.copy(if (i % 6 == 0) 0.085f else 0.032f), r * (0.45f + i * 0.0155f), style = Stroke(1.2f)); drawCircle(Color.Black, r * 0.985f, style = Stroke(r * 0.02f)) }, contentAlignment = Alignment.Center) {
                Art(tr.art, Modifier.fillMaxSize(0.43f).border(2.dp, Color.Black.copy(0.35f), CircleShape), CircleShape, 700); Box(Modifier.size(side * 0.022f).clip(CircleShape).background(Color(0xFFECECEF))) }
            // The light in the room doesn't turn with the record.
            Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2; val ring = Path().apply { fillType = PathFillType.EvenOdd; addOval(Rect(center, r * 0.98f)); addOval(Rect(center, r * 0.44f)) }; clipPath(ring) { drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.08f to Color.White.copy(0.17f), 0.17f to Color.Transparent, 0.50f to Color.Transparent, 0.58f to Color.White.copy(0.13f), 0.67f to Color.Transparent, 1f to Color.Transparent, center = center)) } } }
        // The sleeve: large at rest, a small picture in the corner while the record turns.
        Art(tr.art, Modifier.size(side * 0.80f).align(Alignment.CenterStart).graphicsLayer { val o = out.value; val z = 1f - 0.70f * o; transformOrigin = TransformOrigin(0f, 0.5f); scaleX = z; scaleY = z; translationY = side.toPx() * 0.375f * o; shadowElevation = 24.dp.toPx(); shape = RoundedCornerShape((18 + 30 * o).dp); clip = true }, RectangleShape, 1000)
        // The arm follows the song towards the middle.
        Canvas(Modifier.fillMaxSize()) { val o = out.value; val far = if (dur > 0) ((hand.value ?: pos.value.toFloat()) / dur).coerceIn(0f, 1f) else 0f; val pivot = Offset(size.width * 0.93f + size.width * 0.12f * (1 - o), size.height * 0.10f); val u = size.width; val a = o.coerceIn(0f, 1f)
            rotate(-14f + (24f + 15f * far) * o, pivot) { val knee = pivot + Offset(-u * 0.005f, u * 0.36f); val end = pivot + Offset(-u * 0.055f, u * 0.50f); val metal = Color(0xFFDFE0E5).copy(a); drawLine(Color.Black.copy(0.28f * a), pivot + Offset(4f, 6f), knee + Offset(4f, 6f), u * 0.017f, StrokeCap.Round); drawLine(metal, pivot, knee, u * 0.015f, StrokeCap.Round); drawLine(metal, knee, end, u * 0.015f, StrokeCap.Round)
                rotate(16f, end) { drawRoundRect(Color.Black.copy(0.3f * a), Offset(end.x - u * 0.016f + 4, end.y - u * 0.010f + 6), Size(u * 0.038f, u * 0.080f), CornerRadius(u * 0.009f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF1F2F5), Color(0xFFB9BCC4)), end.y - u * 0.012f, end.y + u * 0.068f), Offset(end.x - u * 0.019f, end.y - u * 0.012f), Size(u * 0.038f, u * 0.080f), CornerRadius(u * 0.009f), alpha = a); drawRoundRect(Color(0xFFFF6A4D).copy(a), Offset(end.x - u * 0.011f, end.y + u * 0.046f), Size(u * 0.022f, u * 0.013f), CornerRadius(u * 0.005f)) } }
            drawCircle(Color(0xFF26272C).copy(a), u * 0.046f, pivot); drawCircle(Color(0xFFC9CBD2).copy(a), u * 0.030f, pivot); drawCircle(Color(0xFF8B8E97).copy(a), u * 0.012f, pivot) }
        // While a hand is on the record it says where the song would be.
        val h = hand.value; AnimatedVisibility(h != null, Modifier.align(Alignment.TopCenter).padding(top = side * 0.12f), enter = fadeIn() + scaleIn(Springs.settle, 0.8f), exit = fadeOut()) { var last by remember { mutableFloatStateOf(0f) }; if (h != null) last = h; Box(Modifier.clip(CircleShape).background(Color.Black.copy(0.72f)).padding(horizontal = 16.dp, vertical = 8.dp)) { Rolling(time(last.toLong()), Type.head, Color.White) } } } } }

private val fromFilm = Regex("""(?i)\s*(?:[\[(]\s*|[-–—]\s+)from\s+(?:(?:the\s+)?(?:film|movie)\s+)?["“'‘]?(.+?)["”'’]?\s*(?:[\])]|$)""")
private val soundtrack = Regex("""(?i)\s*[-–—:(\[]\s*(?:original\s+)?(?:(?:motion\s+picture|film|movie)\s+)?(?:soundtrack|ost)\s*[\])]?\s*(?:[-–—]\s*(?:ep|single))?\s*$""")

internal fun playerCredits(t: Track): Pair<String, String?> {
    if (t.live || t.source == Source.Archive) return t.title to null
    val album = t.album?.name.orEmpty().trim()
    val match = fromFilm.find(t.title)
    val movie = (match ?: fromFilm.find(album))?.groupValues?.get(1)?.trim()
        ?: album.takeIf { soundtrack.containsMatchIn(it) }?.replace(soundtrack, "")?.trim()
    val title = match?.let { t.title.removeRange(it.range).trim() }.orEmpty()
    return title.ifBlank { t.title } to movie?.takeIf { it.isNotBlank() }
}

/** Search rows often carry richer credits than the same song on a Home shelf. */
internal fun creditMatch(song: Track, rows: List<Track>): Track? {
    fun key(s: String) = s.trim().lowercase().replace(Regex("""\s+"""), " ")
    val title = key(playerCredits(song).first)
    val artists = song.artists.map { key(it.name) }.filter { it.isNotEmpty() }
    val candidates = rows.filter { row ->
        playerCredits(row).second != null || row.album?.name?.let { it.isNotBlank() && !it.equals(row.title, true) } == true
    }
    return candidates.firstOrNull { it.id == song.id } ?: candidates.firstOrNull { other ->
        title.isNotEmpty() && key(playerCredits(other).first) == title &&
            other.artists.any { key(it.name) in artists } &&
            (song.seconds <= 0 || other.seconds <= 0 || abs(song.seconds - other.seconds) <= 4)
    }
}

@Composable
private fun resolvedCredit(song: Track): Track? {
    val name = song.album?.name
    if (song.source != Source.YouTube || (!name.isNullOrBlank() && !name.equals(song.title, true)) || LocalStill.current) return null
    val lookup = load("credits:${song.id}", 240) {
        delay(450)
        val rows = withTimeoutOrNull(5000) {
            val r = YtMusic.search((song.title + " " + song.artists.firstOrNull()?.name.orEmpty()).trim(), SearchKind.Songs)
            (listOfNotNull(r.top) + r.entries).filterIsInstance<Song>().map { it.track }
        }.orEmpty()
        java.util.Optional.ofNullable(creditMatch(song, rows))
    }
    return (lookup.state.value as? Load.Done)?.v?.orElse(null)
}

internal fun soundtrackCard(film: String, results: Results): Card? =
    (listOfNotNull(results.top) + results.entries).filterIsInstance<Tile>().map { it.card }
        .filter { it.kind == Kind.Album && it.id.isNotBlank() && it.title.replace(soundtrack, "").trim().equals(film, true) }
        .maxByOrNull { if (soundtrack.containsMatchIn(it.title)) 1 else 0 }

@Composable
private fun Credit(kind: String, name: String, big: Boolean, action: () -> Unit) {
    val shape = CircleShape
    val movie = kind == "Movie"
    val glass = Brush.verticalGradient(listOf(Color.White.copy(if (movie) .25f else .14f), Color.White.copy(if (movie) .13f else .06f)))
    Row(Modifier.widthIn(max = if (big) 226.dp else 176.dp)
        .tap(shape, label = tr("Open {0}, {1}", kind, name), onClick = action)
        .heightIn(min = 48.dp).padding(vertical = 5.dp).background(glass, shape)
        .border(1.dp, Color.White.copy(if (movie) .32f else .15f), shape).padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (movie) T(tr("Movie"), Type.small.copy(fontSize = 12.sp), Modifier.padding(end = 6.dp), Color.White.copy(.78f))
        else if (kind == "Album") { Ic(Icons.Rounded.Album, 16.dp, Color.White.copy(.78f)); Spacer(Modifier.width(6.dp)) }
        T(name, Type.item.copy(fontWeight = if (movie) FontWeight.SemiBold else FontWeight.Medium, fontSize = if (big) 17.sp else 15.sp),
            Modifier.weight(1f, false), Color.White.copy(if (movie) 1f else .90f))
        Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 16.dp, Color.White.copy(.56f))
    }
}

@Composable
fun TitleBlock(t: Track, big: Boolean, modifier: Modifier = Modifier) {
    val nav = LocalApp.current.nav
    AnimatedContent(t, modifier, contentKey = { it.id }, transitionSpec = {
        (fadeIn(tween(260, 80)) + slideInVertically(spring(0.85f, 300f)) { it / 4 }) togetherWith
            (fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 5 }) using null
    }, label = "title") { x ->
        val detail = resolvedCredit(x)
        val (title, originalFilm) = remember(x) { playerCredits(x) }
        val film = originalFilm ?: detail?.let { playerCredits(it).second }
        val album = detail?.album ?: x.album?.takeIf { it.name.isNotBlank() }
        val artists = remember(x) { x.artists.filter { it.name.isNotBlank() } }
        val scope = rememberCoroutineScope()
        var finding by remember(x.id) { mutableStateOf(false) }
        fun search(query: String) {
            nav.close()
            nav.side = null
            nav.ask = query
            nav.spot = true
        }
        fun collection(movie: Boolean) {
            val id = album?.id
            if (album != null && !id.isNullOrBlank() && (!movie || album.name.replace(soundtrack, "").trim().equals(film, true))) {
                val kind = if (x.source == Source.Archive) Kind.Concert else Kind.Album
                nav.go(Page.Opened(Card(kind, if (x.source == Source.Server) "server:$id" else id, album.name, art = x.art)))
            } else if (movie && film != null) {
                if (finding) return
                finding = true
                scope.launch {
                    try {
                        val card = try {
                            withTimeoutOrNull(5000) {
                                withContext(Dispatchers.IO) {
                                    soundtrackCard(film, YtMusic.search("$film soundtrack", SearchKind.Albums))
                                }
                            }
                        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                        if (nav.open && x.id == t.id) {
                            if (card != null) nav.go(Page.Opened(card)) else search("$film movie songs")
                        }
                    } finally { finding = false }
                }
            } else search((album?.name ?: title) + " album " + artists.firstOrNull()?.name.orEmpty())
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
            T(title, if (big) Type.title.copy(fontSize = 30.sp, lineHeight = 34.sp) else Type.title.copy(fontSize = 24.sp, lineHeight = 29.sp),
                modifier = Modifier.weight(1f).basicMarquee(iterations = if (LocalStill.current) 0 else 2))
                
            }
            if (x.live) Names(x)
            else if (artists.isNotEmpty() || film != null || album != null || x.source == Source.YouTube) key(x.id) {
                LazyRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(horizontal = 3.dp, vertical = 3.dp)) {
                    if (film != null) item { Credit(tr("Movie"), if (finding) tr("Opening…") else film, big) { collection(true) } }
                    artists.firstOrNull()?.let { a -> item { Credit(tr("Artist"), a.name, big) { nav.artist(a) } } }
                    if (album != null && !album.name.replace(soundtrack, "").trim().equals(film, true) && !album.name.equals(x.title, true) && (film == null || !fromFilm.containsMatchIn(album.name))) item {
                        Credit(if (x.source == Source.Archive && album.id?.startsWith(FreeAlbums.MARK) != true) tr("Concert") else tr("Album"), album.name, big) { collection(false) }
                    }
                    if (film == null && x.source == Source.YouTube && (album == null || album.name.equals(x.title, true))) item {
                        Credit(tr("Album"), tr("Find album"), big) { collection(false) }
                    }
                    artists.drop(1).forEach { a -> item { Credit(tr("Artist"), a.name, big) { nav.artist(a) } } }
                }
            }
        }
    }
}

/** "OPUS 48 kHz", or a badge when the sound is lossless. Touch it for the studio. */
@Composable fun SoundLine(t: Track) { val app = LocalApp.current; val s by app.player.state.collectAsState(); val d by app.library.data.collectAsState(); val menu = LocalMenu.current; val why = s.error
    val saved = d.downloads[t.id]
    val path = saved?.file ?: t.id.takeIf { t.source == Source.File }
    val detail by produceState<String?>(null, path, t.flac) {
        value = null
        if (path != null && t.flac) value = withContext(Dispatchers.IO) {
            runCatching { app.platform.localFlac(path) }.getOrNull()
        }
    }
    if (why != null) Row(Modifier.tap(RoundedCornerShape(12.dp)) { app.player.resume() }.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(0.4f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Refresh, 18.dp, Color.White); Spacer(Modifier.width(8.dp)); T(why, Type.small, color = Color.White, lines = 3) }
    else { val st = s.stream; val text = listOfNotNull(st?.let { x -> if (t.lossless) (detail ?: t.quality.orEmpty()).removeSuffix(" lossless") + " · " + tr("Lossless") else if (x.codec == Streams.KEPT) tr("Plays offline") else listOf(x.codec, if (x.kbps > 0) tr("{0} kbps", x.kbps) else "").filter { it.isNotEmpty() }.joinToString(" ") }, if (d.sound.flat) null else tr("Studio on")).joinToString(" • ")
        Row(Modifier.height(32.dp).tap(CircleShape) { menu(Menu.StudioMenu) }.clip(CircleShape).background(Color.Black.copy(0.34f)).background(Color.White.copy(0.10f)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Ic(if (t.lossless) Icons.Rounded.HighQuality else Icons.Rounded.GraphicEq, 16.dp, Color.White.copy(0.85f)); Spacer(Modifier.width(7.dp)); T(text.ifEmpty { tr("Sound") }, Type.small.copy(fontSize = 12.sp), color = Color.White.copy(0.85f)) } } }

/** While the sleep timer runs, it says how long the music still plays. Touch it to change that. */
@Composable private fun SleepLine() { val s by LocalApp.current.player.state.collectAsState(); val menu = LocalMenu.current; val at = s.sleepAt; val left by produceState("", at, s.sleepAfterSong) { if (at == null) value = if (s.sleepAfterSong) tr("After this song") else "" else while (true) { val ms = at - System.currentTimeMillis(); value = tr("{0} min", (ms / 60_000 + 1).coerceAtLeast(1)); delay((ms % 60_000).coerceAtLeast(500) + 20) } }
    if (left.isNotEmpty()) { Spacer(Modifier.width(8.dp)); Row(Modifier.height(32.dp).tap(CircleShape, label = tr("Sleep timer, {0}", left)) { menu(Menu.Sleep) }.clip(CircleShape).background(Color.Black.copy(0.34f)).background(Color.White.copy(0.10f)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Bedtime, 15.dp, Color.White.copy(0.85f)); Spacer(Modifier.width(6.dp)); T(left, Type.small.copy(fontSize = 12.sp), color = Color.White.copy(0.85f)) } } }

/** Lyrics that move with the singer. Touch a line to hear it. */
@Composable fun LyricsView(t: Track, modifier: Modifier = Modifier, size: Float = 30f, pad: Dp = 24.dp, plain: Boolean = false) { val app = LocalApp.current; val (l, again) = lyricsOf(t); val tv = LocalForm.current == Form.Tv; val d by app.library.data.collectAsState(); val p = paint
    when (l) { Load.Busy -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Busy() }; is Load.Failed -> LyricsNotice(modifier, if (l.why == OFFLINE) tr("Connect to check for lyrics") else tr("Lyrics could not load right now"), again); is Load.Done -> { val raw = l.v; val foreign = remember(raw) { raw != null && Latin.reads(raw) }; val letters = if (foreign) d.settings.letters else Letters.Own; val ly = remember(raw, letters) { if (raw != null && letters == Letters.Hinglish) Latin.of(raw) else raw }; val under = remember(raw, letters) { if (raw != null && letters == Letters.Both) Latin.of(raw) else null }; val meaning = rememberMeaning(raw.takeIf { !plain }); if (!plain) Awake()
        if (ly == null || ly.lines.isEmpty()) LyricsNotice(modifier, if (t.live) tr("Live audio has no lyrics") else tr("Lyrics are unavailable for this track"), if (t.live) null else again) else {
            val pos = rememberPosition(if (tv || LocalForm.current == Form.Desk) 80L else 40L); val off = d.settings.lyricsOffset; val st = key(t.id, ly.synced) { rememberLazyListState() }; val at by remember(ly, off, pos) { derivedStateOf { if (!ly.synced) -1 else ly.lines.indexOfLast { it.start <= pos.value + off + 120 } } }; var hands by remember(t.id) { mutableLongStateOf(0L) }
            
            BoxWithConstraints(modifier.nestedScroll(remember(t.id) { object : NestedScrollConnection { override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset { if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) hands = System.currentTimeMillis(); return Offset.Zero } } })) {
                val top = (maxHeight * 0.27f).coerceAtLeast(if (foreign && !plain) 60.dp else 18.dp)
                LaunchedEffect(at, ly, hands, st) { if (at in ly.lines.indices) { delay(((if (tv) 8000L else 3500L) - (System.currentTimeMillis() - hands)).coerceIn(0L, 8000L)); val v = st.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at }; if (v != null) st.animateScrollBy(v.offset.toFloat(), spring(dampingRatio = 0.92f, stiffness = 90f)) else st.scrollToItem(at) } }
                val zoom = size * d.settings.lyricsSize.coerceIn(0.6f, 2f)
                LazyColumn(Modifier.fillMaxSize().padding(top = if (foreign && !plain && maxHeight > 170.dp) 48.dp else 0.dp).clipToBounds().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.10f to Color.Black, 0.80f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }.grab(st), st, PaddingValues(top = if (ly.synced) top else if (foreign) 84.dp else 40.dp, bottom = if (ly.synced) maxHeight * 0.70f else 44.dp)) {
                    items(ly.lines.size) { i -> val line = ly.lines[i]; val far = if (at < 0) 0 else abs(i - at); val on = i == at || !ly.synced
                        val a = animateFloatAsState(if (!ly.synced) 0.95f else if (on) 1f else (0.73f - far * 0.055f).coerceAtLeast(0.48f), tween(380), label = "a"); val z = animateFloatAsState(if (on) 1f else 0.95f, spring(dampingRatio = 0.75f, stiffness = 200f), label = "z")
                        Box(Modifier.fillMaxWidth().padding(horizontal = (pad - 10.dp).coerceAtLeast(0.dp)).then(if (tv) Modifier.onFocusChanged { if (it.isFocused) hands = System.currentTimeMillis() } else Modifier).then(if (ly.synced) Modifier.tap(RoundedCornerShape(16.dp), sink = 0.97f) { hands = 0; app.player.seek((line.start - off).coerceAtLeast(0)); app.player.resume() } else if (tv && line.text.isNotEmpty()) Modifier.tap(RoundedCornerShape(16.dp), sink = 1f, role = null) { } else Modifier).padding(horizontal = 10.dp, vertical = if (ly.synced) (zoom * 0.23f).dp else 3.dp).graphicsLayer { alpha = a.value; scaleX = z.value; scaleY = z.value; transformOrigin = TransformOrigin(0f, 0.5f) }) {
                            if (line.text.isEmpty()) { if (ly.synced) T(if (on) "•  •  •" else "", Type.title.copy(fontSize = (zoom * 0.7f).sp)) } else Column { val alone = if (d.settings.translateOnly) meaning?.getOrNull(i)?.takeIf { it.isNotBlank() } else null; LineView(if (alone != null) line.copy(text = alone, words = emptyList()) else line, on && ly.synced, pos, off, if (ly.synced) zoom else zoom * 0.74f); if (alone != null) return@Column; val translation = under?.lines?.getOrNull(i)?.text; if (!translation.isNullOrBlank() && translation != line.text) T(translation, Type.item.copy(fontSize = (zoom * if (ly.synced) 0.58f else 0.5f).sp, lineHeight = (zoom * 0.76f).sp), Modifier.padding(top = 3.dp), Color.White.copy(0.86f), lines = 3); Meaning(meaning, i, line.text, if (ly.synced) zoom else zoom * 0.86f) } } }
                    item { T(tr("Lyrics from {0}", ly.source), Type.small, color = p.faint, modifier = Modifier.padding(start = pad, top = 30.dp)) } }
                if (!plain && raw != null && maxHeight > 260.dp) LyricsCorner(t, raw) { at }
                // Punjabi and Hindi in their own letters, in Latin ones, or in both.
                if (foreign && raw != null && !plain) { val names = remember(raw) { listOf(Latin.own(raw), Latin.said(raw), tr("Both")) }; if (maxHeight > 260.dp) Segments(names, d.settings.letters.ordinal, Modifier.align(Alignment.TopCenter).padding(top = 6.dp).widthIn(max = 300.dp).fillMaxWidth(0.86f), 38.dp) { k -> app.library.settings { it.copy(letters = Letters.entries[k]) } }
                    else if (maxHeight > 170.dp) Box(Modifier.align(Alignment.TopEnd).padding(end = pad)) { Pill(names[d.settings.letters.ordinal], Icons.Rounded.Lyrics) { app.library.settings { it.copy(letters = Letters.entries[(it.letters.ordinal + 1) % 3]) } } } } } } } } }

/** One line; the light runs through it at the pace of the voice. */
@Composable private fun LineView(line: Line, on: Boolean, pos: State<Long>, off: Int, size: Float) { val style = LocalTextStyle.current.merge(Type.title.copy(fontSize = size.sp, lineHeight = (size * if (line.text.any { it.code in 0x0590..0x1FFF }) 1.55f else 1.22f).sp, letterSpacing = (-size * 0.018f).sp)); var lay by remember(line, size) { mutableStateOf<TextLayoutResult?>(null) }
    val ends = remember(line) { if (line.words.isEmpty()) null else { var n = 0; val s = line.words.joinToString("") { it.text }; val lead = s.length - s.trimStart().length; line.words.map { n += it.text.length; (n - lead).coerceIn(0, line.text.length) } } }
    Text(line.text, style = style, color = if (on && ends != null) Color.White.copy(0.64f) else Color.White, onTextLayout = { lay = it }, modifier = if (!on || ends == null) Modifier else Modifier.drawWithContent { drawContent(); val l = lay ?: return@drawWithContent; if (l.layoutInput.text.text != line.text) return@drawWithContent; val t = pos.value + off
        // How many letters have been sung, with parts of one.
        val c: Float = if (ends == null) { val d = (line.end - line.start).coerceIn(600, 7000) * 0.88f; ((t - line.start) / d).coerceIn(0f, 1f) * line.text.length } else { val i = line.words.indexOfLast { it.start <= t }; if (i < 0) 0f else { val w = line.words[i]; val from = if (i == 0) 0 else ends[i - 1]; from + (ends[i] - from) * ((t - w.start).toFloat() / (w.end - w.start).coerceAtLeast(60)).coerceIn(0f, 1f) } }
        for (r in 0 until l.lineCount) { val a = l.getLineStart(r); val b = l.getLineEnd(r, true); if (c <= a) break; val left = l.getLineLeft(r); val x = if (c >= b) l.getLineRight(r) + 20 else { val k = c.toInt().coerceIn(a, b); val x0 = l.getHorizontalPosition(k, true); val x1 = if (k + 1 >= b) l.getLineRight(r) else l.getHorizontalPosition(k + 1, true); x0 + (x1 - x0) * (c - k) }
            val up = if (r == 0) -size * density else l.getLineTop(r); val low = if (r == l.lineCount - 1) l.size.height + size * density else l.getLineBottom(r)
            clipRect(left - 4, up, x + 0.01f, low) { drawText(l, Color.White) }
            if (c < b) { val soft = size * 0.5f * density; clipRect(x, up, x + soft, low) { drawText(l, Brush.horizontalGradient(listOf(Color.White, Color.White.copy(0f)), x, x + soft)) } } } }) }

/** What plays next. Drag the handle to change the order. */
@Composable fun QueueView(modifier: Modifier = Modifier, pad: Dp = 20.dp, focus: FocusRequester? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val q by app.player.queue.collectAsState(); val st = rememberLazyListState(); val p = paint; val d by app.library.data.collectAsState()
    var held by remember(q.tracks) { mutableIntStateOf(-1) }
    var shift by remember(q.tracks) { mutableFloatStateOf(0f) }
    var step by remember { mutableFloatStateOf(1f) }
    // A song moved with the remote takes the remote along, so that the next press moves it on.
    var along by remember { mutableIntStateOf(-1) }; var upwards by remember { mutableStateOf(false) }; val keyUp = remember { FocusRequester() }; val keyDown = remember { FocusRequester() }
    LaunchedEffect(along, q.tracks) { if (along >= 0) { repeat(8) { delay(24); if ((if (upwards) listOf(keyUp, keyDown) else listOf(keyDown, keyUp)).any { runCatching { it.requestFocus() }.getOrDefault(false) }) { along = -1; return@LaunchedEffect } }; along = -1 } }
    fun carry(from: Int, to: Int) { upwards = to < from; along = to; app.player.move(from, to) }
    val target = if (held < 0) -1 else (held + (shift / step).roundToInt()).coerceIn(q.tracks.indices)
     LaunchedEffect(q.current?.id) { if (held < 0 && q.index in q.tracks.indices) { if (focus != null) st.scrollToItem(q.index) else st.animateScrollToItem(q.index) } }
    Column(modifier) { Row(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(tr("Up next"), Type.head); T((q.tracks.size - q.index - 1).coerceAtLeast(0).let { left -> if (q.repeat != Repeat.Off) tr("{0} left", left) else if (q.open) tr("{0} left, then similar songs", left) else tr("{0} left, then it stops", left) }, Type.small, color = p.soft, lines = 2) }
            val ends = !q.open && q.repeat == Repeat.Off; Pill(if (ends) tr("Endless") else tr("Stop at end"), if (ends) Icons.Rounded.AllInclusive else Icons.AutoMirrored.Rounded.LastPage) { if (ends) { app.player.goOn(true); app.say(tr("Similar songs follow this time")) } else { app.player.stopAtEnd(); app.say(tr("Only these songs, then it stops")) } }
        if (LocalForm.current != Form.Tv) { Spacer(Modifier.width(4.dp))
                // A press by mistake can be taken back for a while.
                var gone by remember { mutableStateOf<List<Track>>(emptyList()) }; LaunchedEffect(gone) { if (gone.isNotEmpty()) { delay(9000); gone = emptyList() } }
                Stands { if (gone.isNotEmpty()) RoundB(Icons.AutoMirrored.Rounded.Undo, tr("Bring the songs back"), 40.dp) { app.player.bring(gone); gone = emptyList() } else if (q.upNext.isNotEmpty()) RoundB(Icons.Rounded.DeleteSweep, tr("Clear up next"), 40.dp) { gone = app.player.clearUpNext(); app.say(tr("Up next is empty. The arrow brings it back")) }
                RoundB(Icons.AutoMirrored.Rounded.PlaylistAdd, tr("Save as playlist"), 40.dp) { val name = if (q.from.isBlank() || q.from.equals("Search", true)) (q.current?.title?.let { tr("{0} mix", it) } ?: tr("Saved mix")) else queueName(q.from)
                    saveQueue(app, name, q.tracks, menu) } } } }
        Rows(Modifier.fillMaxSize().focusGroup(), st, PaddingValues(top = if (LocalForm.current == Form.Tv) 8.dp else 0.dp, bottom = 40.dp)) { items(q.tracks.size, key = { "$it-${q.tracks[it].id}" }) { i -> val t = q.tracks[i]; val lift = held == i
            val gap by animateFloatAsState(when {
                held < 0 || LocalStill.current -> 0f
                i > held && i <= target -> -step
                i < held && i >= target -> step
                else -> 0f
            }, tween(135), label = "Queue gap")
            Box(Modifier.zIndex(if (lift) 1f else 0f).graphicsLayer { translationY = if (lift) shift else gap; scaleX = if (lift) .98f else 1f; scaleY = scaleX; alpha = if (i < q.index) 0.5f else 1f }) { SongRow(t, if (lift) Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(0.5f)) else if (focus != null && i == q.index) Modifier.focusRequester(focus) else Modifier, pad = pad, trailing = if (LocalForm.current == Form.Tv) ({
                if (i > q.index + 1) RoundB(Icons.Rounded.KeyboardArrowUp, tr("Move up"), 44.dp, modifier = if (i == along) Modifier.focusRequester(keyUp) else Modifier) { carry(i, i - 1) }
                if (i > q.index && i < q.tracks.lastIndex) RoundB(Icons.Rounded.KeyboardArrowDown, tr("Move down"), 44.dp, modifier = if (i == along) Modifier.focusRequester(keyDown) else Modifier) { carry(i, i + 1) }
            }) else ({ if (i != q.index) RoundB(Icons.Rounded.Close, tr("Remove from the queue"), 38.dp, 18.dp, p.faint) { app.player.remove(i) }
                Box(Modifier.size(44.dp).semantics { contentDescription = tr("Drag to move") }.pointerInput(i, q.tracks) { detectDragGestures({ step = (st.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }?.size ?: 1).coerceAtLeast(1).toFloat(); held = i; shift = 0f }, { val to = (i + (shift / step).roundToInt()).coerceIn(q.tracks.indices); held = -1; shift = 0f; if (to != i) app.player.move(i, to) }, { held = -1; shift = 0f }) { c, a -> c.consume(); shift = (shift + a.y).coerceIn(-i * step, (q.tracks.lastIndex - i) * step) } }, contentAlignment = Alignment.Center) { Ic(Icons.Rounded.DragHandle, 22.dp, p.faint) } })) { app.player.jump(i) } } } } } }

/** The player over the whole screen. It has a shape for every screen: tall, square, lying down, half folded, and the wide ones. */
@Composable internal fun Player(tones: Tones?, modifier: Modifier = Modifier, close: () -> Unit) { val app = LocalApp.current; val q by app.player.queue.collectAsState(); val t = q.current ?: return; if (t.live) { Receiver(t, modifier, close); return }; val nav = app.nav; val form = LocalForm.current; val menu = LocalMenu.current; val s by app.player.state.collectAsState(); val tv = form == Form.Tv
    val showInlineLyrics = app.library.data.collectAsState().value.settings.playerLyrics && nav.side != "lyrics" && nav.side != "queue"
    val ly = rememberLyrics(if (showInlineLyrics) t else null); val has = (ly as? Load.Done)?.v?.synced == true; val bend = app.fold; val den = LocalDensity.current
    val backdrop = remember { HazeState() }
    val frost = !tv && app.platform.blurs && !app.light && app.library.data.collectAsState().value.settings.navigationGlass
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (frost) Modifier.hazeSource(backdrop) else Modifier)) {
            Fluid(tones); /* Words and lists are read in peace where they reach down to the wave. */ AnimatedVisibility(app.library.data.collectAsState().value.settings.motion && nav.side !in listOf("lyrics", "queue") && !app.light, Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.20f).graphicsLayer { alpha = 0.44f }, enter = fadeIn(tween(300)), exit = fadeOut(tween(200))) { Swell(tones, Modifier.fillMaxSize()) } }; OnStage { BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { val w = maxWidth; val h = maxHeight; val f = remember { FocusRequester() };
        val top = @Composable { m: Modifier -> Row(m.fillMaxWidth().arriving().height(if (h < 520.dp) 48.dp else 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { RoundB(Icons.Rounded.KeyboardArrowDown, tr("Close the player"), 46.dp, 30.dp, onClick = close); Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { CompositionLocalProvider(LocalHaze provides backdrop) { Faces() } }; RoundB(Icons.Rounded.MoreHoriz, tr("More"), 46.dp, 26.dp) { menu(Menu.ForSong(t, playing = true)) } } }
        val tools = @Composable { Tools(t) }
        val low = h < 640.dp; val touch = form == Form.Phone; val beside = w > (if (touch) 560.dp else 420.dp) && (w > h * 0.92f || bend != null && !bend.level && h > 480.dp)
        // As tall as the bar of the pages, but for the outer screen of a flip phone, where every line counts.
        val pill = if (h < 340.dp) 44.dp else Bar.Tall
        val foot = @Composable { CompositionLocalProvider(LocalHaze provides backdrop) { HomeAndFaces(tall = pill) } }
        val acts = @Composable { CompositionLocalProvider(LocalHaze provides backdrop) { PlayerActs(t, pill) } }
        // The words of the moment, under the title.
        val line = @Composable { if (has) { val pos = rememberPosition(200); val l = (ly as Load.Done).v!!; val libraryData by app.library.data.collectAsState(); val foreign = remember(l) { Latin.reads(l) }; val now by remember(l, pos) { derivedStateOf { l.lines.lastOrNull { it.start <= pos.value + libraryData.settings.lyricsOffset + 150 }?.text.orEmpty().let { if (!foreign || libraryData.settings.letters == Letters.Own) it else Latin.of(it) } } }; Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(10.dp), sink = 0.98f, label = tr("Show lyrics")) { nav.side = "lyrics" }, verticalAlignment = Alignment.CenterVertically) { AnimatedContent(now, Modifier.weight(1f, false), transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "line") { T(it.ifEmpty { "♪" }, Type.item.copy(fontSize = 16.sp)) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 20.dp, paint.faint) } } }
        if (bend != null && bend.level && !tv) { // Standing like a small laptop: the picture on the upper half, the hands on the lower one.
            val a = with(den) { bend.from.toDp() }.coerceIn(h * 0.3f, h * 0.7f); val gap = with(den) { (bend.to - bend.from).toDp() }
            Column { Box(Modifier.fillMaxWidth().height(a), contentAlignment = Alignment.Center) { when (nav.side) { "lyrics" -> LyricsView(t); "queue" -> QueueView(); else -> StageView(t, min((w - 40.dp).value, (a - 24.dp).value).dp) } }; Spacer(Modifier.height(gap)); Column(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) { val room = h - a - gap; val tight = room < 330.dp
                    TitleBlock(t, false, Modifier.fillMaxWidth()); acts(); WaveBar(tall = if (tight) 28.dp else 40.dp); PlayerTransport(f, tight); foot() } } }
        else if (tv) { // The hands stay where they are; words and queue take the place of the record, and the remote always has something under it.
            val grip = remember { Grip() }; val first = remember { FocusRequester() }; val panel = nav.side.takeIf { it == "lyrics" || it == "queue" }; var held by remember { mutableStateOf(false) }
            fun hands() = grip.take() || runCatching { f.requestFocus() }.getOrDefault(false)
            var previousPanel by remember { mutableStateOf(panel) }
            LaunchedEffect(nav.menu, panel) {
                if (nav.menu) { grip.hold(); return@LaunchedEffect }
                // The old queue row survives briefly during its exit animation.
                // Put focus back on a transport control before the row disappears.
                val returningToCover = previousPanel != null && panel == null
                previousPanel = panel
                if (returningToCover && nav.open) {
                    withFrameMillis { }
                    if (nav.open && runCatching { f.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                }
                repeat(10) { delay(70); /* Closed meanwhile, the remote belongs to the bar. */ if (!nav.open) return@LaunchedEffect; if (grip.back()) return@LaunchedEffect; if (if (panel == "queue") runCatching { first.requestFocus() }.getOrDefault(false) else hands()) return@LaunchedEffect }; hands() }
            LaunchedEffect(held, nav.menu) { if (!held && !nav.menu) { delay(240); if (nav.open) hands() } }
            Gripped(grip) { Row(Modifier.fillMaxSize().gripped(grip).padding(horizontal = 51.dp).onFocusChanged { held = it.hasFocus }, verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(panel, Modifier.weight(1.08f).fillMaxHeight().focusGroup(), transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(130)) }, label = "side") { v -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { when (v) { "queue" -> QueueView(Modifier.padding(top = 30.dp), pad = 12.dp, focus = first); "lyrics" -> LyricsView(t, size = 34f, pad = 12.dp); else -> StageView(t, min(h.value - 48, w.value * 0.44f).dp) } } }
                Spacer(Modifier.width(44.dp))
                Column(Modifier.weight(1f).focusGroup(), horizontalAlignment = Alignment.CenterHorizontally) { Row(verticalAlignment = Alignment.CenterVertically) { if (panel != null) { Art(t.art, Modifier.size(78.dp), RoundedCornerShape(16.dp), 300); Spacer(Modifier.width(16.dp)) }; TitleBlock(t, panel == null, Modifier.weight(1f)) }
                    Spacer(Modifier.height(10.dp)); line(); Spacer(Modifier.height(10.dp)); WaveBar(); Spacer(Modifier.height(10.dp)); Transport(66.dp, f); Spacer(Modifier.height(18.dp)); Tools(t); Spacer(Modifier.height(12.dp)); Row(verticalAlignment = Alignment.CenterVertically) { SoundLine(t); CastLine(); SleepLine(); SpeedLine(); Spacer(Modifier.width(12.dp)); Hint(tr("Back"), if (panel == null || nav.leads) tr("mini player") else tr("player")) } } } } }
        else if (beside) { val tiny = h < 330.dp; val pad = if (tv) 48.dp else if (w > 900.dp) 40.dp else 20.dp; val wantSide = nav.side; val panel = if (wantSide == "cover") null else wantSide; val gapW = if (bend != null && !bend.level) with(den) { (bend.to - bend.from).toDp() } + 24.dp else if (w > 900.dp) 52.dp else 24.dp
            Column { if (!tiny && !tv && !touch) top(Modifier) else if (tv) Spacer(Modifier.height(26.dp)) else Spacer(Modifier.height(14.dp)); Row(Modifier.weight(1f).padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) { val room = h - (if (tiny || tv || touch) 24.dp else 64.dp)
                val hands = @Composable { big: Boolean -> if (touch) Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().then(if (big) Modifier.fillMaxHeight() else Modifier).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        // The name in the room that is left, everything one touches below it.
                        val short = h < 440.dp
                        if (big) Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center) { TitleBlock(t, !low, Modifier.fillMaxWidth()); if (!low) { Spacer(Modifier.height(12.dp)); line() } } else TitleBlock(t, false, Modifier.fillMaxWidth())
                        acts(); Spacer(Modifier.height(if (short) 2.dp else 10.dp)); WaveBar(tall = if (short) 28.dp else 40.dp); Spacer(Modifier.height(if (short) 0.dp else 8.dp)); PlayerTransport(f, short)
                        if (h > 520.dp) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { SoundLine(t); CastLine(); SleepLine(); SpeedLine() }
                        Spacer(Modifier.height(if (short) 2.dp else 10.dp)); foot() }
                    else Column(Modifier.fillMaxWidth().widthIn(max = 560.dp), horizontalAlignment = Alignment.CenterHorizontally) { Row(verticalAlignment = Alignment.CenterVertically) { TitleBlock(t, big, Modifier.weight(1f)); if (tiny) Heart(t, 48.dp); if (tiny && panel != null) RoundB(Icons.Rounded.Close, tr("Back to the player"), 42.dp, 21.dp, fill = Color.White.copy(0.13f)) { nav.side = "cover" } }; if (big && !tiny) { Spacer(Modifier.height(10.dp)); line() }; Spacer(Modifier.height(if (low) 6.dp else 12.dp)); WaveBar(tall = if (low) 34.dp else 44.dp); Spacer(Modifier.height(if (low) 4.dp else 10.dp)); Transport(if (tiny) 50.dp else if (low && !tv) 58.dp else 68.dp, f); if (!tiny) { Spacer(Modifier.height(if (tv) 20.dp else if (low) 8.dp else 14.dp)); tools() }; if (h > 460.dp) { Spacer(Modifier.height(10.dp)); Row(verticalAlignment = Alignment.CenterVertically) { SoundLine(t); CastLine(); SleepLine(); SpeedLine() } } } }
                if (low || w < 860.dp) { // Little height: the picture as large as it goes, everything else next to it.
                    val side = min(room.value - 8, (w - pad * 2).value * 0.46f).coerceAtLeast(110f).dp
                    AnimatedContent(panel, Modifier.fillMaxHeight(), transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) }, label = "side") { v -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        if (v == null) { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { StageView(t, side) }; Spacer(Modifier.width(gapW)); Box(Modifier.weight(if (touch && bend != null) 1f else 1.1f), contentAlignment = Alignment.Center) { hands(true) } }
                        else { Column(Modifier.weight(1f).fillMaxHeight(), if (touch) Arrangement.Bottom else Arrangement.Center, Alignment.CenterHorizontally) { if (touch) { if (room > 470.dp) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { StageView(t, (room - 402.dp).coerceIn(80.dp, 300.dp)) } } else if (room > 380.dp) { StageView(t, (room - 300.dp).coerceIn(80.dp, 260.dp)); Spacer(Modifier.height(10.dp)) }; hands(false) }; Spacer(Modifier.width(gapW)); Box(Modifier.weight(if (touch && bend != null) 1f else 1.1f).fillMaxHeight()) { if (v == "queue") QueueView() else LyricsView(t, size = if (tv) 32f else 25f) } } } } }
                else { val side = min((h - if (touch) 452.dp else 446.dp).value, (w * 0.40f).value).coerceIn(170f, 900f).dp; val share by animateFloatAsState(if (panel != null) 1.1f else 0.001f, spring(0.9f, 220f), label = "share")
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) { StageView(t, side); Spacer(Modifier.height(26.dp)); Box(Modifier.width(max(side.value, 420f).dp)) { hands(false) } }
                    if (panel != null || share > 0.02f) { Spacer(Modifier.width(gapW * (share / 1.1f).coerceIn(0f, 1f))); Box(Modifier.weight(share.coerceAtLeast(0.001f)).fillMaxHeight().clipToBounds()) { if (panel == "queue") QueueView(Modifier.padding(top = 10.dp)) else if (panel != null) LyricsView(t, size = if (h > 900.dp) 40f else 34f) } } } } } }
        else if (h < 480.dp) { // The small outer screen of a flip phone: everything within reach of a thumb, nothing cut off.
            val v = nav.side; val open = v == "lyrics" || v == "queue"; Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 6.dp), Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) { val z = if (open) 48.dp else (h * 0.29f).coerceIn(56.dp, 128.dp); if (open) Art(t.art, Modifier.size(z), RoundedCornerShape(z * 0.24f), 500) else StageView(t, z); Spacer(Modifier.width(14.dp)); if (open) Column(Modifier.weight(1f)) { T(t.title, Type.item); T(t.artist, Type.small, color = paint.soft) } else TitleBlock(t, false, Modifier.weight(1f))
                    // No height for a row of their own beside a list: the three keys stand next to the name.
                    if (open && h <= 320.dp) { SoftB(Icons.Rounded.SkipPrevious, tr("Previous"), 44.dp) { app.player.previous() }; Spacer(Modifier.width(8.dp)); GlowPlay(48.dp, f); Spacer(Modifier.width(8.dp)); SoftB(Icons.Rounded.SkipNext, tr("Next"), 44.dp) { app.player.next() } } }
                if (open) Box(Modifier.weight(1f).padding(vertical = 4.dp)) { if (v == "queue") QueueView(pad = 0.dp) else LyricsView(t, size = 23f, pad = 4.dp) } else { if (h > 400.dp) line(); acts(); WaveBar(tall = if (h < 340.dp) 26.dp else 34.dp) }
                if (!open || h > 320.dp) PlayerTransport(f, true); foot() } }
        else { val cfg = app.library.data.collectAsState().value.settings; val rim = WindowInsets.safeDrawing.getTop(den); var head by remember { mutableIntStateOf(with(den) { 54.dp.roundToPx() }) }; val whole = w + with(den) { (WindowInsets.safeDrawing.getLeft(this, LayoutDirection.Ltr) + WindowInsets.safeDrawing.getRight(this, LayoutDirection.Ltr)).toDp() }
            // A cover fills the head of the screen; the record, the orbit and a film keep their own shape, and so does a cover with too little height for its width.
            val full = cfg.stage == Stage.Cover && app.cinema.show?.song != t.id && nav.side != "lyrics" && nav.side != "queue" && h - 300.dp > whole * 0.58f
            val view = if (full) "full" else nav.side; val y = remember { Animatable(0f) }; val sc = rememberCoroutineScope(); Column(Modifier.graphicsLayer { translationY = y.value; val z = if (full) 1f else 1f - (y.value / 6000f).coerceIn(0f, 0.08f); scaleX = z; scaleY = z }.pointerInput(view) { if (view == "lyrics" || view == "queue") return@pointerInput; detectVerticalDragGestures(onDragEnd = { if (y.value > 90.dp.toPx()) close() else if (y.value < -50.dp.toPx()) nav.side = "queue"; sc.launch { y.animateTo(0f, Springs.settle) } }, onDragCancel = { sc.launch { y.animateTo(0f, Springs.settle) } }) { _, d -> sc.launch { y.snapTo((y.value + d * if (y.value + d < 0) 0.35f else 1f)) } } }) { if (h > 580.dp) PlayerHeader(full, Modifier.onSizeChanged { head = it.height }) else if (head != 0) SideEffect { head = 0 }; val small = h < 640.dp; val quick = app.library.data.collectAsState().value.sound.speed != 1f && !t.live; val told = s.sleepAt != null || s.sleepAfterSong || quick || app.cast.on != null || app.cast.joining != null; val notes = told || s.error != null
            AnimatedContent(view, Modifier.zIndex(-1f).weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 572.dp).pointerInput(Unit) { // Sideways from one face to the next and back.
                var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (abs(x) > 56.dp.toPx()) { val l = listOf("cover", "lyrics", "queue"); val at = l.indexOf(nav.side).coerceAtLeast(0); val to = at + if (x < 0) 1 else -1; if (to in l.indices) { nav.side = l[to]; app.platform.tick() } } }) { c, d -> c.consume(); x += d } }, transitionSpec = { (if (targetState == "full") EnterTransition.None else fadeIn(tween(260)) + scaleIn(spring(0.9f, 300f), 0.97f)) togetherWith (if (initialState == "full") ExitTransition.None else fadeOut(tween(160))) using null }, label = "view") { v -> when (v) {
                "full" -> Column(Modifier.fillMaxSize()) { val fade = Modifier.animateEnterExit(fadeIn(tween(320)), fadeOut(tween(220))); FullCover(t, whole, { rim + head }, 64.dp, { y.value }, fade, Modifier.weight(1f).fillMaxWidth()); Column(fade.padding(horizontal = 26.dp).padding(bottom = if (small) 6.dp else 14.dp)) { TitleBlock(t, w > 500.dp, Modifier.fillMaxWidth()); if (!small) { if (has) Spacer(Modifier.height(12.dp)); line() } } }
                "queue" -> Column { Small(t); QueueView(Modifier.weight(1f)) }; "lyrics" -> Column { Small(t); LyricsView(t, Modifier.weight(1f), size = if (small) 23f else 27f) }
                else -> Column(Modifier.fillMaxSize().padding(horizontal = 26.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) { val side = min((w - 52.dp).value, (h - (if (small) 384.dp else if (w > 500.dp) 450.dp else 430.dp) - (if (s.error != null) 38.dp else 0.dp) - (if (told) 36.dp else 0.dp)).value).coerceIn(92f, 460f).dp; StageView(t, side)
                    Column { TitleBlock(t, w > 500.dp, Modifier.fillMaxWidth()); if (!small) { if (has) Spacer(Modifier.height(12.dp)); line() } } } } }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // What there is to tell stands above, so that no key moves under a finger when it comes or goes.
                if (notes) {
                    if (s.error != null) SoundLine(t)
                    if (told) Row(Modifier.padding(top = if (s.error != null) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) { CastLine(); SleepLine(); SpeedLine() }
                    Spacer(Modifier.height(6.dp))
                }
                acts(); Spacer(Modifier.height(if (small) 4.dp else 12.dp))
                WaveBar(Modifier.widthIn(max = 520.dp), tall = if (small) 28.dp else 36.dp)
                Spacer(Modifier.height(if (small) 2.dp else 8.dp))
                PlayerTransport(f, small)
                Spacer(Modifier.height(if (small) 0.dp else 8.dp))
                foot()
            }
        } } } }; if (form == Form.Phone) Grip(close = close) } }

/** The other side of the heart, on a computer: one press dislikes the song, the next takes that back. */
@Composable fun Dislike(t: Track, size: Dp = 38.dp, color: Color = paint.text) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val on = t.id in d.hidden
    RoundB(if (on) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownBorder, if (on) tr("Take back the dislike") else tr("Dislike"), size, size * 0.52f, if (on) tearBlue(paint.dark) else color) { app.library.hide(t.id) } }
private fun tearBlue(dark: Boolean) = if (dark) Color(0xFF5BB4FF) else Color(0xFF1766CC)

/** Lyrics, the song's whereabouts, the controls and the queue, on one quiet pane. */
@Composable private fun Tools(t: Track) { val app = LocalApp.current; val nav = app.nav; val menu = LocalMenu.current; val d by app.library.data.collectAsState(); val job = app.downloads.jobs.firstOrNull { it.track.id == t.id && it.failed == null }; val form = LocalForm.current
    val loved = remember(d.liked, t.id) { d.liked.any { it.id == t.id } }; var spot by remember { mutableStateOf<Offset?>(null) }; val beat = remember { Animatable(1f) }; val first = remember(t.id) { booleanArrayOf(true) }; LaunchedEffect(loved, t.id) { if (first[0]) first[0] = false else if (loved) { beat.animateTo(1.4f, tween(110)); beat.animateTo(1f, spring(0.38f, 380f)) } }
    // Words and queue open and close with the same button; the glass can be carried from one to the next.
    class B(val icon: ImageVector, val name: String, val on: Boolean = false, val go: () -> Unit); fun side(x: String) { nav.side = if (nav.side == x) "cover" else x }; val named = form == Form.Tv || LocalWide.current && !LocalLow.current
    val l = listOfNotNull(B(if (loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (loved) tr("Remove from liked songs") else tr("Like")) { app.like(t, spot) }, if (form == Form.Desk && !t.live) (t.id in d.hidden).let { no -> B(if (no) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownBorder, if (no) tr("Take back the dislike") else tr("Dislike")) { app.library.hide(t.id) } } else null, B(Icons.Rounded.Lyrics, if (nav.side == "lyrics") tr("Hide the lyrics") else tr("Lyrics"), nav.side == "lyrics") { side("lyrics") }, if (form == Form.Tv && app.cinema.offers(t)) app.cinema.on.let { on -> B(if (on) Icons.Rounded.Album else Icons.Rounded.Videocam, if (on) tr("Back to the song") else tr("Video")) { app.cinema.toggle(); app.cinema.full = !on } } else null, B(if (form == Form.Desk) Icons.Rounded.Tune else Icons.AutoMirrored.Rounded.VolumeUp, tr("Controls")) { menu(Menu.Controls) },
        if (form != Form.Tv && !t.live && t.source != Source.File) B(if (d.downloads.containsKey(t.id)) Icons.Rounded.DownloadDone else Icons.Rounded.Download, tr("Download")) { if (job != null || d.downloads.containsKey(t.id)) menu(Menu.Loads) else app.downloads.add(listOf(t)) } else null,
        if (app.casts) B(Icons.Rounded.Cast, tr("Play on another device"), app.cast.on != null) { menu(CastSheet) } else null,
        if (app.platform.floats) B(Icons.Rounded.PictureInPictureAlt, tr("Small player")) { app.platform.float() } else null, B(Icons.AutoMirrored.Rounded.QueueMusic, if (nav.side == "queue") tr("Hide the queue") else tr("Up next"), nav.side == "queue") { side("queue") })
    Glider(l.size, l.indexOfFirst { it.on && it.icon != Icons.Rounded.Cast }, Modifier.widthIn(max = 420.dp).fillMaxWidth().height(if (named) 66.dp else 56.dp).playerGlass().padding(5.dp), name = { l[it].name }, onPick = { l[it].go() }, onHold = { if (l[it].icon == Icons.Rounded.Favorite || l[it].icon == Icons.Rounded.FavoriteBorder) menu(Menu.Add(listOf(t))) }) { i, c -> Column(horizontalAlignment = Alignment.CenterHorizontally) { if (l[i].icon == Icons.Rounded.Favorite || l[i].icon == Icons.Rounded.FavoriteBorder) Box(Modifier.onGloballyPositioned { if (it.isAttached) spot = it.boundsInRoot().center }.graphicsLayer { scaleX = beat.value; scaleY = beat.value }) { Ic(l[i].icon, 24.dp, if (loved) Color(0xFFFF4D6D) else c) } else if (l[i].name == tr("Download") && job != null) Ring(job.progress, 28.dp, c) { LoadMark(13.dp, c, moving = true) } else if (l[i].name == tr("Download") && !d.downloads.containsKey(t.id)) LoadMark(22.dp, c) else Ic(l[i].icon, if (form == Form.Phone || form == Form.Tv) 25.dp else 22.dp, if (l[i].icon == Icons.Rounded.ThumbDown) tearBlue(true) else if (l[i].icon == Icons.Rounded.Cast && l[i].on) paint.accent else c)
        if (named) T(when (l[i].name) { tr("Hide the lyrics") -> tr("Lyrics"); tr("Back to the song") -> tr("Song"); tr("Controls") -> tr("Sound"); tr("Remove from liked songs") -> tr("Liked"); tr("Take back the dislike") -> tr("Disliked"); tr("Small player") -> tr("Small"); tr("Play on another device") -> tr("Play on"); tr("Hide the queue") -> tr("Up next"); else -> l[i].name }, Type.tag.copy(letterSpacing = 0.sp, fontSize = 11.sp), Modifier.padding(top = 3.dp), c) } } }
@Composable private fun Small(t: Track, app: Bbm = LocalApp.current) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(t.art, Modifier.size(48.dp).tap(RoundedCornerShape(12.dp), label = tr("Back to the player")) { app.nav.side = "cover" }, RoundedCornerShape(12.dp), 240)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(t.title, Type.head.copy(fontSize = 18.sp, lineHeight = 23.sp))
            Names(t, Type.small, most = 2)
        }
    }
}

@Composable private fun LyricsNotice(modifier: Modifier, message: String, again: (() -> Unit)?) {
    Box(modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Ic(Icons.Rounded.Lyrics, 30.dp, paint.soft)
            T(message, Type.item, lines = 3, align = TextAlign.Center)
            if (again != null) Pill(tr("Try again"), Icons.Rounded.Refresh, onClick = again)
        }
    }
}

/** Where the music comes from. Nothing to press: the keys are all at the foot. */
@Composable private fun PlayerHeader(over: Boolean = false, modifier: Modifier = Modifier) { val q by LocalApp.current.player.queue.collectAsState()
    Column(modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 24.dp).padding(top = 14.dp, bottom = 4.dp).arriving(), Arrangement.Center, Alignment.CenterHorizontally) {
        if (q.from.isNotBlank()) { T(tr("Playing from"), Type.small.copy(fontSize = 11.5.sp, lineHeight = 14.sp), color = if (over) Color.White else paint.faint); T(queueName(q.from), Type.item.copy(fontSize = 14.sp, lineHeight = 18.sp)) }
        else T(tr("Now playing"), Type.item.copy(fontSize = 14.sp)) } }

/** The way out of the player: a grip that is pulled down or touched. It lies over every layout, in the middle of the upper edge. */
@Composable internal fun BoxScope.Grip(color: Color = Color.White.copy(0.55f), close: () -> Unit) {
    val shut by rememberUpdatedState(close)
    Box(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).size(96.dp, 28.dp).pointerInput(Unit) { var y = 0f; detectVerticalDragGestures(onDragStart = { y = 0f }, onDragEnd = { if (y > 24.dp.toPx()) shut() }) { c, d -> c.consume(); y += d } }.tap(CircleShape, onClick = close).semantics { contentDescription = tr("Close the player") }) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(40.dp, 4.5.dp).background(color, CircleShape)) } }

/** The faces of the player on the glass of the app's own bar, with its Home in front. The music plays on when one goes there. */
/** A station has no words, so there the bar has one face less. */
@Composable internal fun HomeAndFaces(live: Boolean = false, tall: Dp = Bar.Tall) { val nav = LocalApp.current.nav
    val l = listOf(Triple("home", tr("Home"), Icons.Rounded.Home), Triple("cover", tr("Player"), Icons.Rounded.MusicNote), Triple("lyrics", tr("Lyrics"), Icons.Rounded.Lyrics), Triple("queue", tr("Up next"), Icons.AutoMirrored.Rounded.QueueMusic)).let { l -> if (live) listOf(l[0], Triple("cover", tr("Receiver"), Icons.Rounded.Radio), Triple("queue", tr("Stations"), l[3].third)) else l }
    val at = when (nav.side) { "lyrics" -> if (live) 1 else 2; "queue" -> l.lastIndex; else -> 1 }
    Box(Modifier.widthIn(max = 500.dp).fillMaxWidth().height(tall)) { SmokePane()
        Glider(l.size, at, Modifier.fillMaxSize().padding(horizontal = Bar.Inset), glass = true, inset = Bar.Inset, name = { l[it].second }, onPick = { i -> if (i == 0) nav.go(Page.Home) else nav.side = l[i].first }) { i, c -> Ic(l[i].third, Bar.Sign, c) } } }

/** What one does with a playing song, on one raised pill right above the timeline. */
@Composable private fun PlayerActs(t: Track, tall: Dp) {
    val app = LocalApp.current; val menu = LocalMenu.current; val data by app.library.data.collectAsState(); val p = paint; val speed = data.sound.speed
    val floats = app.platform.floats; val glow = rememberGlow()
    @Composable fun RowScope.Tool(icon: ImageVector, label: String, on: Boolean = false, hold: (() -> Unit)? = null, go: () -> Unit) {
        Box(Modifier.weight(1f).fillMaxHeight().tap(CircleShape, sink = 0.93f, hold = hold, onClick = go).semantics { contentDescription = label }.then(if (icon == Icons.Rounded.Favorite) Modifier.padding(vertical = Bar.Inset + 1.dp).glowing(glow, true) else if (on) Modifier.padding(vertical = Bar.Inset + 1.dp).background(Color.Black.copy(0.34f), CircleShape).border(1.dp, Color.White.copy(0.16f), CircleShape) else Modifier), contentAlignment = Alignment.Center) {
            Ic(icon, Bar.Sign, if (icon == Icons.Rounded.Favorite) glow.ink else p.text) } }
    val loved = remember(data.liked, t.id) { data.liked.any { it.id == t.id } }; var spot by remember { mutableStateOf<Offset?>(null) }
    BoxWithConstraints(Modifier.widthIn(max = 500.dp).fillMaxWidth().height(tall).raised()) { val narrow = maxWidth < 310.dp; Row(Modifier.fillMaxSize().padding(horizontal = Bar.Inset)) {
        Box(Modifier.weight(1f).onGloballyPositioned { if (it.isAttached) spot = it.boundsInRoot().center }) { Row { Tool(if (loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (loved) tr("Remove from liked songs") else tr("Like"), hold = if (t.live) null else ({ menu(Menu.Add(listOf(t))) })) { app.like(t, spot); app.platform.tick() } } }
        if (!t.live && t.source != Source.File) { val saved = t.id in data.downloads; val job = app.downloads.jobs.any { it.track.id == t.id && it.failed == null }
            Tool(if (saved) Icons.Rounded.DownloadDone else Icons.Rounded.Download, if (saved || job) tr("View downloads") else tr("Download"), job) { if (saved || job) menu(Menu.Loads) else app.downloads.add(listOf(t)) } }
        Tool(if ((app.cast.level ?: data.settings.volume) == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, tr("Volume and controls"), hold = { menu(Menu.StudioMenu) }) { menu(Menu.Controls) }
        if (!t.live) Tool(Icons.Rounded.Speed, tr("Playback speed, {0}", speedText(speed)), speed != 1f, hold = { app.normalSpeed() }) { menu(Menu.Pick(tr("Playback speed"), Speeds.map { if (it == 1f) tr("Normal") else speedText(it) }, Speeds.indexOf(speed)) { i -> app.library.sound { it.copy(speed = Speeds[i]) } }) }
        if (app.casts) Tool(Icons.Rounded.Cast, app.cast.on?.let { tr("Playing on {0}", it.name) } ?: tr("Play on another device"), app.cast.on != null || app.cast.joining != null) { menu(CastSheet) }
        // The narrowest screens have no room for it here; it is among the controls as well.
        if (floats && !narrow) Tool(Icons.Rounded.PictureInPictureAlt, tr("Small player")) { app.platform.float() }
        Tool(Icons.Rounded.MoreHoriz, tr("More")) { menu(Menu.ForSong(t, playing = true)) }
    } }
}

/** Shown only while a song plays faster or slower: one touch leads back to normal. */
@Composable private fun SpeedLine() { val app = LocalApp.current; val v = app.library.data.collectAsState().value.sound.speed; val live = app.player.queue.collectAsState().value.current?.live == true
    if (v != 1f && !live) { Spacer(Modifier.width(8.dp)); Row(Modifier.height(32.dp).tap(CircleShape, label = tr("Playing at {0}. Reset to normal speed", speedText(v))) { app.normalSpeed() }.clip(CircleShape).background(Color.Black.copy(0.34f)).background(Color.White.copy(0.10f)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.RestartAlt, 15.dp, Color.White.copy(0.85f)); Spacer(Modifier.width(6.dp)); T(tr("{0}, reset", speedText(v)), Type.small.copy(fontSize = 12.sp), color = Color.White.copy(0.85f)) } } }

@Composable internal fun PlayerTransport(focus: FocusRequester?, small: Boolean) {
    val player = LocalApp.current.player
    val q by player.queue.collectAsState(); val near = if (small) 50.dp else 58.dp; val soft = softKeys()
    Row(Modifier.widthIn(max = 420.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Way(Icons.Rounded.Shuffle, if (q.shuffled) tr("Shuffle is on") else tr("Shuffle"), q.shuffled, if (soft) 44.dp else 48.dp, soft, false) { player.toggleShuffle() }
        val big = if (small) 58.dp else 74.dp
        if (soft) { SoftB(Icons.Rounded.SkipPrevious, tr("Previous"), near) { player.previous() }; GlowPlay(big, focus); SoftB(Icons.Rounded.SkipNext, tr("Next"), near) { player.next() } }
        else { RoundB(Icons.Rounded.SkipPrevious, tr("Previous"), near, near * 0.58f) { player.previous() }; PlayPause(big, focus = focus); RoundB(Icons.Rounded.SkipNext, tr("Next"), near, near * 0.58f) { player.next() } }
        Way(if (q.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            when (q.repeat) { Repeat.Off -> tr("Repeat: off"); Repeat.All -> tr("Repeat: all"); Repeat.One -> tr("Repeat: this song") }, q.repeat != Repeat.Off, if (soft) 44.dp else 48.dp, soft, true) { player.cycleRepeat() }
    }
}

internal fun jumpTarget(position: Long, duration: Long, forward: Boolean): Long? {
    if (duration <= 0) return null
    val start = position.coerceIn(0, duration)
    return if (forward) start + minOf(10_000L, duration - start) else (start - 10_000L).coerceAtLeast(0)
}

/** Taps that follow each other on one side add up. [seconds] is what they came to, and [beat] counts them for the picture that answers. */
@Stable internal class Skips {
    var forward by mutableStateOf(true); private set
    var seconds by mutableIntStateOf(0); private set
    var beat by mutableIntStateOf(0); private set
    private var until = 0L; private var song = ""; private var target = 0L
    /** Whether a touch at [time] still belongs to the taps before it, on whichever side it is. */
    fun follows(time: Long) = time < until
    fun owns(id: String) = song == id
    private fun continues(time: Long, id: String, ahead: Boolean) = follows(time) && song == id && forward == ahead
    /** Where the song goes with one more tap. The place asked for last counts, not where the player has got to on its way there. */
    fun step(time: Long, id: String, ahead: Boolean, position: Long, duration: Long): Long? {
        val more = continues(time, id, ahead)
        val next = jumpTarget(if (more) target else position, duration, ahead) ?: return null
        song = id; forward = ahead; target = next; until = time + 750
        seconds = if (more) seconds + 10 else 10; beat++
        return next
    }
}

private fun Bbm.skipByTap(skips: Skips, time: Long, id: String, ahead: Boolean, words: Boolean) {
    val t = player.queue.value.current ?: return
    if (t.id != id || t.live) return
    player.seek(skips.step(time, id, ahead, player.positionMs, player.durationMs) ?: return)
    platform.tick()
    if (words) say(if (ahead) tr("Forward {0} seconds", skips.seconds) else tr("Back {0} seconds", skips.seconds))
}

/** The answer to a double tap: that half of the picture lights up, with the arrows and the seconds so far. */
@Composable internal fun BoxScope.SkipGlow(skips: Skips, shape: Shape, scale: () -> Float) {
    if (skips.beat == 0) return
    val show = remember { Animatable(0f) }; val run = remember { Animatable(0f) }; val still = LocalStill.current
    LaunchedEffect(skips.beat) { if (still) { show.snapTo(1f); return@LaunchedEffect }
        launch { run.snapTo(0f); run.animateTo(1f, tween(520, easing = LinearEasing)) }
        show.animateTo(1f, tween(90)); delay(560); show.animateTo(0f, tween(260)) }
    val ahead = skips.forward
    Box(Modifier.matchParentSize().graphicsLayer { alpha = show.value; scaleX = scale(); scaleY = scaleX }.clip(shape).drawBehind {
        val r = size.height * 0.86f; val x = if (ahead) size.width * 0.56f + r else size.width * 0.44f - r
        drawCircle(Color.Black.copy(0.42f), r, Offset(x, size.height / 2)); drawCircle(Color.White.copy(0.16f), r, Offset(x, size.height / 2))
    }) {
        Column(Modifier.align(if (ahead) Alignment.CenterEnd else Alignment.CenterStart).fillMaxWidth(0.42f), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(54.dp, 20.dp)) { for (k in 0..2) { val u = (run.value * 3 - (if (ahead) k else 2 - k)).coerceIn(0f, 1f); val x = size.width * (k + 0.5f) / 3; val h = size.height * 0.40f; val w = h * 0.62f * if (ahead) 1 else -1
                drawPath(Path().apply { moveTo(x - w, center.y - h); lineTo(x + w, center.y); lineTo(x - w, center.y + h); close() }, Color.White.copy(0.35f + 0.65f * u)) } }
            Spacer(Modifier.height(8.dp))
            T(tr("{0} seconds", skips.seconds), Type.item.copy(fontSize = 14.sp), color = Color.White)
        }
    }
}

/** One touch does what [single] says; two on the left or right half skip ten seconds, and each further one ten more. */
@Composable internal fun Modifier.seekSurface(t: Track, label: String, hold: (() -> Unit)? = null, skips: Skips? = null, single: () -> Unit): Modifier {
    val app = LocalApp.current
    val open by rememberUpdatedState(single); val held by rememberUpdatedState(hold)
    if (t.live || LocalForm.current == Form.Tv) return tap(label = label, hold = hold, onClick = single)
    val own = remember { Skips() }; val s = skips ?: own
    fun skip(ahead: Boolean) = app.skipByTap(s, System.nanoTime() / 1_000_000, t.id, ahead, true)
    return semantics {
        contentDescription = label
        role = Role.Button
        onClick(label) { open(); true }
        customActions = listOf(
            CustomAccessibilityAction(tr("Back 10 seconds")) { skip(false); true },
            CustomAccessibilityAction(tr("Forward 10 seconds")) { skip(true); true }
        )
    }.onKeyEvent { event ->
        if (event.key != Key.Enter && event.key != Key.Spacebar) false
        else { if (event.type == KeyEventType.KeyUp) open(); true }
    }.focusable().pointerInput(t.id, s) {
        fun ahead(o: Offset) = o.x >= size.width / 2f
        fun skip(c: PointerInputChange) = app.skipByTap(s, c.uptimeMillis, t.id, ahead(c.position), skips == null)
        awaitEachGesture {
            val down = awaitFirstDown().also { it.consume() }
            // More taps after a double one. If the song has ended under them they are swallowed, and never open anything.
            if (s.follows(down.uptimeMillis)) { waitForUpOrCancellation()?.let { it.consume(); if (s.owns(t.id)) skip(it) }; return@awaitEachGesture }
            var long = false
            val up = try { if (held == null) waitForUpOrCancellation() else withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() } } catch (_: PointerEventTimeoutCancellationException) { long = true; null }
            if (long) { held?.invoke(); do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }); return@awaitEachGesture }
            if (up == null) return@awaitEachGesture
            up.consume()
            val again = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { var c = awaitFirstDown(); while (c.uptimeMillis - up.uptimeMillis < viewConfiguration.doubleTapMinTimeMillis) c = awaitFirstDown(); c }
            if (again == null) { if (app.player.queue.value.current?.id == t.id) open() }
            else { again.consume(); waitForUpOrCancellation()?.let { it.consume(); skip(it) } }
        }
    }
}
