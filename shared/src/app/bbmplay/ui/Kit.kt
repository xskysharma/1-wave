package app.bbmplay.ui

import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*

/** 3D touch: the surface tilts away under the finger or the mouse like a pane of glass, and the light runs after it. It lies flat again as soon as the list moves. */
/* A mouse that only rests on something turns nothing: while a page runs past below it, one thing after another would tip over. */
fun Modifier.deep(shape: Shape): Modifier = composed { val press = remember { mutableFloatStateOf(0f) }; val at = remember { mutableStateOf(Offset(0.5f, 0.5f)) }; val k = animateFloatAsState(press.floatValue, spring(0.58f, 380f), label = "deep"); val dark = paint.dark
    pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Final); val c = e.changes.firstOrNull() ?: continue; press.floatValue = if (c.pressed) { if (e.type == PointerEventType.Move && c.isConsumed) 0f else if (e.type == PointerEventType.Press || press.floatValue > 0f) 1f else 0f } else 0f
        if (press.floatValue > 0f && size.width > 0 && size.height > 0) at.value = Offset((c.position.x / size.width).coerceIn(0f, 1f), (c.position.y / size.height).coerceIn(0f, 1f)) } } }
        .graphicsLayer { val v = k.value; if (abs(v) > 0.002f) { val far = 9.dp.toPx(); val most = { side: Float -> Math.toDegrees(atan(far / (side / 2).coerceAtLeast(1f)).toDouble()).toFloat().coerceAtMost(12f) }; rotationY = (at.value.x - 0.5f) * 2 * most(size.width) * v; rotationX = (0.5f - at.value.y) * 2 * most(size.height) * v; cameraDistance = 11f } }
        .drawWithContent { drawContent(); val v = k.value.coerceIn(0f, 1f); if (v > 0.01f) { val o = shape.createOutline(size, layoutDirection, this); val c = Offset(at.value.x * size.width, at.value.y * size.height); drawOutline(o, Brush.radialGradient(listOf(Color.White.copy((if (dark) 0.20f else 0.42f) * v), Color.Transparent), c, size.maxDimension.coerceAtMost(260.dp.toPx()) * 0.75f)); drawOutline(o, Brush.linearGradient(listOf(Color.White.copy(0.55f * v), Color.Transparent, Color.White.copy(0.16f * v)), c, Offset(size.width - c.x, size.height - c.y)), style = Stroke(1.2.dp.toPx())) } } }

/** Something that can be pressed: by finger, mouse, keyboard or a TV's remote. It gives way, and shows where the remote is; [out] stands the ring off a light button, where it would not be seen. */
fun Modifier.tap(shape: Shape = RoundedCornerShape(14.dp), sink: Float = 0.96f, grow: Float = 1f, ring: Boolean = true, out: Boolean = false, hold: (() -> Unit)? = null, label: String? = null, role: Role? = Role.Button, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val i = remember { MutableInteractionSource() }; val down by i.collectIsPressedAsState(); val focused by i.collectIsFocusedAsState(); val over by i.collectIsHoveredAsState()
    val keys = LocalKeys.current.value || LocalForm.current == Form.Tv
    val lit = focused && keys; val p = paint
    val deep = LocalDeep.current; val tv = LocalForm.current == Form.Tv; val tick = if (deep && !tv) LocalApp.current.platform else null
    // Held down, it sinks further until its options open.
    var further by remember { mutableStateOf(false) }; if (hold != null && deep) LaunchedEffect(down) { further = false; if (down) { delay(130); further = true } }
    val z = animateFloatAsState(if (down) sink - (if (further) 0.035f else 0f) else if (lit) grow.coerceAtMost(1.045f) else 1f, spring(dampingRatio = 0.72f, stiffness = 680f), label = "tap")
    val glow = animateFloatAsState(if (lit) 1f else if (over) 0.35f else 0f, tween(if (tv && deep) 240 else 120), label = "over")
    val spot = LocalSpot.current; val me = if (spot != null) remember { FocusRequester() } else null
    this.then(if (lit) Modifier.zIndex(1f) else Modifier)
        .then(if (spot != null) Modifier.focusRequester(me!!).onFocusChanged { if (it.isFocused) spot.value = me } else Modifier)
        .graphicsLayer { val lift = if (tv && deep) 1f + glow.value * (6.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.035f) else 1f; scaleX = z.value * lift; scaleY = z.value * lift }
        .then(if (deep && !tv) Modifier.deep(shape) else Modifier)
        .drawWithContent { drawContent(); val g = glow.value; if (g > 0.005f) { val o = shape.createOutline(size, layoutDirection, this)
            if (!lit || !ring) drawOutline(o, p.text.copy(alpha = (if (p.dark) 0.09f else 0.065f) * g))
            if (lit && ring) {
                if (tv) {
                    val halo = 4.dp.toPx()
                    translate(-halo, -halo) { drawOutline(shape.createOutline(Size(size.width + 2 * halo, size.height + 2 * halo), layoutDirection, this), p.accent.copy(alpha = 0.38f * g), style = Stroke(5.dp.toPx())) }
                }
                if (out) { val e = 4.5.dp.toPx(); translate(-e, -e) { drawOutline(shape.createOutline(Size(size.width + 2 * e, size.height + 2 * e), layoutDirection, this), Color.White.copy(alpha = g), style = Stroke(2.8.dp.toPx())) } }
                else drawOutline(o, (if (tv) Color.White else p.text).copy(alpha = g), style = Stroke((if (tv) 2.8f else 2.5f).dp.toPx()))
            }
            // On a television the light runs once across what the remote has reached.
            if (tv && deep && lit && g < 1f) { val x = size.width * (g * 1.6f - 0.3f); val w = size.height.coerceAtLeast(size.width * 0.3f); drawOutline(o, Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(0.28f), Color.Transparent), Offset(x - w / 2, 0f), Offset(x + w / 2, size.height))) } } }
        .combinedClickable(i, null, enabled, label, role, onLongClick = hold, onClick = if (tick != null) ({ tick.tick(); onClick() }) else onClick)
        .let { m -> if (hold != null) m.pointerInput(hold) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; hold() } } } } else m }
}

/** On a television: a place where the page notes what the remote was on last. */
val LocalSpot = staticCompositionLocalOf<MutableState<FocusRequester?>?> { null }
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }
/** Optical iOS/macOS frosted glass: crisp backdrop blur, vibrancy tint, specular meniscus sheen, and dual-hairline refraction rim drawn strictly along the clipped outline. */
fun Modifier.glass(shape: Shape, strong: Boolean = false): Modifier = composed {
    val p = paint; val h = LocalHaze.current; val on = h != null && LocalApp.current.platform.blurs && LocalForm.current != Form.Tv && LocalGlass.current
    val desk = LocalForm.current == Form.Desk
    val tint = if (p.pure) Color(0xFF0E0F13) else if (p.dark) lerp(lerp(p.ground, Color.White, 0.12f), p.glow, 0.06f) else lerp(Color.White, p.glow, 0.025f)
    val a = if (strong) (if (p.pure) 0.62f else if (p.dark) 0.50f else 0.68f) else if (p.pure) 0.52f else if (p.dark) 0.40f else 0.56f
    val m = if (on) clip(shape).hazeEffect(h) {
        blurRadius = if (strong) 44.dp else 32.dp
        noiseFactor = if (desk) 0.028f else 0.036f
        inputScale = if (desk) HazeInputScale.Fixed(0.28f) else HazeInputScale.Auto
        backgroundColor = p.ground
        tints = listOf(HazeTint(p.glow.copy(if (p.dark) 0.085f else 0.045f)), HazeTint(tint.copy(alpha = a)))
    } else clip(shape).background(Brush.verticalGradient(listOf(tint.copy(alpha = if (strong) 0.96f else 0.93f), lerp(tint, p.ground, if (p.dark) 0.16f else 0.04f).copy(alpha = if (strong) 0.98f else 0.95f))))
    m.drawWithCache {
        val d = density
        val o = shape.createOutline(size, layoutDirection, this)
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(if (p.dark) 0.14f else 0.68f),
            0.22f to Color.White.copy(if (p.dark) 0.04f else 0.22f),
            0.65f to Color.Transparent,
            1f to (if (p.dark) Color.Black.copy(0.14f) else p.glow.copy(0.06f))
        )
        val bloom = Brush.radialGradient(
            listOf(Color.White.copy(if (p.dark) 0.11f else 0.45f), Color.Transparent),
            Offset(size.width * 0.16f, 0f),
            maxOf(size.width * 0.72f, 110f * d)
        )
        val rim = Brush.linearGradient(
            0f to Color.White.copy(if (p.dark) 0.52f else 1f),
            0.28f to Color.White.copy(if (p.dark) 0.16f else 0.65f),
            0.66f to Color.White.copy(if (p.dark) 0.06f else 0.34f),
            1f to lerp(Color.White, p.glow, 0.22f).copy(if (p.dark) 0.34f else 0.92f)
        )
        val outerSep = if (p.dark) Color.Black.copy(0.26f) else Color(0xFF14161A).copy(0.085f)
        val rimStroke = Stroke(1.05.dp.toPx())
        val sepStroke = Stroke(0.75.dp.toPx())
        onDrawWithContent {
            drawOutline(o, sheen)
            drawOutline(o, bloom)
            drawContent()
            drawOutline(o, rim, style = rimStroke)
            drawOutline(o, outerSep, style = sepStroke)
        }
    }
}

@Composable fun T(text: String, style: TextStyle = Type.body, modifier: Modifier = Modifier, color: Color = paint.text, lines: Int = 1, weight: FontWeight? = null, align: androidx.compose.ui.text.style.TextAlign? = null) =
    Text(text, modifier, color = color, style = LocalTextStyle.current.merge(style), maxLines = lines, overflow = TextOverflow.Ellipsis, fontWeight = weight ?: style.fontWeight, textAlign = align)
@Composable fun Ic(i: ImageVector, size: Dp = 24.dp, color: Color = paint.text, modifier: Modifier = Modifier, label: String? = null) = Icon(i, label, modifier.size(size), tint = color)

@Composable
fun RoundB(i: ImageVector, label: String, size: Dp = 44.dp, icon: Dp = size * 0.52f, color: Color = paint.text, fill: Color = Color.Transparent, modifier: Modifier = Modifier, hold: (() -> Unit)? = null, onClick: () -> Unit) =
    Box(modifier.size(size).tap(CircleShape, sink = 0.86f, hold = hold, onClick = onClick).semantics { contentDescription = label }.clip(CircleShape).background(fill), contentAlignment = Alignment.Center) { Ic(i, icon, color) }

/** A key of the remote and where it leads. */
@Composable fun Hint(key: String, leads: String, modifier: Modifier = Modifier) { val p = paint; Row(modifier.clip(RoundedCornerShape(8.dp)).background(p.text.copy(0.13f)).padding(start = 4.dp, end = 8.dp, top = 3.dp, bottom = 3.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.clip(RoundedCornerShape(5.dp)).background(p.text.copy(0.85f)).padding(horizontal = 5.dp, vertical = 1.dp)) { T(key, Type.tag.copy(fontSize = 10.sp, letterSpacing = 0.sp), color = p.ground) }; Spacer(Modifier.width(6.dp)); T(leads, Type.small.copy(fontSize = 11.5.sp, lineHeight = 14.sp), color = p.text) } }

@Composable
fun Pill(text: String, icon: ImageVector? = null, filled: Boolean = false, big: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = paint; val sh = CircleShape
    Row(modifier.height(if (big) 48.dp else 38.dp).tap(sh, out = filled, onClick = onClick).clip(sh).then(if (filled) Modifier.background(p.text) else Modifier.background(p.high.part(0.9f)).border(1.dp, p.line, sh)).padding(horizontal = if (big) 22.dp else 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val c = if (filled) p.ground else p.text
        if (icon != null) { Ic(icon, if (big) 22.dp else 18.dp, c); if (text.isNotEmpty()) Spacer(Modifier.width(8.dp)) }
        if (text.isNotEmpty()) T(text, Type.item.copy(fontSize = if (big) 15.sp else 13.5.sp), color = c, modifier = Modifier.weight(1f, false))
    }
}
/** A choice among several, side by side; the chosen one is lit. */
@Composable
fun Chips(items: List<String>, chosen: Int, modifier: Modifier = Modifier, pad: Dp = side(), onPick: (Int) -> Unit) { val st = androidx.compose.foundation.lazy.rememberLazyListState()
    // The chosen one is always seen whole.
    LaunchedEffect(chosen) { if (chosen < 0) return@LaunchedEffect; val l = st.layoutInfo; val v = l.visibleItemsInfo.firstOrNull { it.index == chosen }; val over = v?.let { it.offset + it.size - (l.viewportEndOffset - l.afterContentPadding) }; if (v == null) st.scrollToItem(chosen) else if (v.offset < 0) st.animateScrollBy(v.offset.toFloat()) else if (over!! > 0) st.animateScrollBy(over.toFloat()) }
    LazyRow(modifier.focusRestorer().focusGroup().grab(st, true), st, contentPadding = PaddingValues(horizontal = pad, vertical = if (LocalForm.current == Form.Tv) 4.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    items(items.size) { i -> val on = i == chosen; val p = paint; val c by animateColorAsState(if (on) p.text else p.high.part(0.8f), label = "chip")
        Box(Modifier.height(36.dp).tap(CircleShape, role = Role.Tab) { onPick(i) }.semantics { selected = on }.clip(CircleShape).background(c).border(1.dp, if (on) Color.Transparent else p.line, CircleShape).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) { T(items[i], Type.item.copy(fontSize = 13.5.sp), color = if (on) p.ground else p.text) } }
} }
@Composable fun side(): Dp = if (LocalForm.current == Form.Tv) 40.dp else if (LocalWide.current) 32.dp else 20.dp

@Composable
fun Art(url: String?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), px: Int = 544, icon: ImageVector = Icons.Rounded.MusicNote, at: Alignment = Alignment.Center) {
    val p = paint; val app = LocalApp.current
    // A dark cover on a dark page keeps its edge.
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(lerp(p.high, p.glow, 0.22f), p.high))).then(if (p.dark && shape != RectangleShape) Modifier.border(1.dp, Color.White.copy(if (p.pure) 0.20f else 0.12f), shape) else Modifier), contentAlignment = Alignment.Center) {
        // The sign for "no picture" only comes when a picture really stays away, so that nothing blinks on the way to a page.
        var there by remember(url) { mutableStateOf(false) }; var late by remember(url) { mutableStateOf(url == null) }; if (!late) LaunchedEffect(url) { kotlinx.coroutines.delay(700); late = true }
        if (late && !there) BoxWithConstraints(contentAlignment = Alignment.Center) { Ic(icon, (maxWidth * 0.34f).coerceAtMost(64.dp), p.text.copy(alpha = 0.32f)) }
        if (url != null) AsyncImage(resolveArt(app, url, sharp(px, LocalDensity.current.density)), null, Modifier.fillMaxSize(), alignment = at, contentScale = ContentScale.Crop, onSuccess = { there = true })
    }
}

/** The size a cover is asked for: larger on dense and very large screens, so that it is as sharp there as on any other. A few steps only, or every window would fetch its own. */
fun sharp(px: Int, density: Float): Int = (px * (if (density <= 2.4f) 1f else if (density <= 3.4f) 1.5f else if (density <= 4.6f) 2f else 3f)).toInt().coerceAtMost(2880)

/** Three bars that dance on the song that plays. Paced cleanly so it never forces 60fps backdrop re-blurs on Windows. */
@Composable fun Dancing(size: Dp = 18.dp, color: Color = Color.White) { val still = LocalStill.current; val st by LocalApp.current.player.state.collectAsState()
    val t = remember { mutableFloatStateOf(0.6f) }
    if (!still && st.playing) LaunchedEffect(Unit) { var last = withFrameMillis { it }; while (true) { delay(60); withFrameMillis { now -> t.floatValue = (t.floatValue + (now - last).coerceAtMost(120) * (2f * PI.toFloat() / 1400f)) % (2f * PI.toFloat()); last = now } } }
    Canvas(Modifier.size(size)) { val w = this.size.width / 5; for (i in 0..2) { val h = this.size.height * (0.3f + 0.65f * abs(sin(t.floatValue * (1.6f + i * 0.45f) + i * 1.7f))); drawRoundRect(color, Offset(i * 2 * w, this.size.height - h), Size(w, h), CornerRadius(w / 2)) } } }

@Composable fun Tag(text: String, color: Color = paint.accent) = Box(Modifier.clip(RoundedCornerShape(5.dp)).background(color.copy(0.16f)).padding(horizontal = 5.dp, vertical = 1.5.dp)) { T(text, Type.tag, color = color) }
@Composable fun Marks(t: Track) { if (t.explicit) { Box(Modifier.size(15.dp).clip(RoundedCornerShape(3.5.dp)).background(paint.faint.copy(0.55f)), contentAlignment = Alignment.Center) { T("E", Type.tag.copy(fontSize = 9.sp, letterSpacing = 0.sp), color = paint.ground) }; Spacer(Modifier.width(6.dp)) }
    if (t.lossless) { Tag(if ("24" in t.quality.orEmpty()) "HI-RES" else "LOSSLESS"); Spacer(Modifier.width(6.dp)) } }

@Composable
fun SongRow(t: Track, modifier: Modifier = Modifier, number: Int? = null, art: Boolean = true, sub: String? = null, pad: Dp = side(), trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val app = LocalApp.current; val p = paint; val menu = LocalMenu.current
    // A row listens only to what concerns it, so that a list stays light while songs change.
    val now by remember(t.id) { app.player.queue.map { it.current?.id == t.id }.distinctUntilChanged() }.collectAsState(app.player.queue.value.current?.id == t.id); val here by remember(t.id) { app.library.data.map { t.id in it.downloads }.distinctUntilChanged() }.collectAsState(t.id in app.library.data.value.downloads)
    // On an open page a fine line parts the songs; inside a pane the pane draws its own.
    val phone = LocalForm.current == Form.Phone; val pic = if (phone) 60.dp else 54.dp
    val line = p.line; val from = (if (art) pic + 13.dp else 13.dp) + if (number != null) 34.dp else 0.dp
    Row(modifier.fillMaxWidth().padding(horizontal = (pad - 8.dp).coerceAtLeast(0.dp)).then(if (pad > 8.dp) Modifier.drawBehind { drawRect(line, Offset((from + 8.dp).toPx(), size.height - 0.5f), Size(size.width - (from + 16.dp).toPx(), 1.dp.toPx())) } else Modifier).tap(RoundedCornerShape(16.dp), sink = 0.985f, hold = { menu(Menu.ForSong(t)) }, onClick = onClick).clip(RoundedCornerShape(16.dp)).background(if (now) p.text.copy(0.07f) else Color.Transparent).padding(start = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (number != null) Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) { if (now && !art) Dancing(16.dp, p.accent) else T("$number", Type.item, color = p.faint) }
        if (art) Box { Art(t.art, Modifier.size(pic), RoundedCornerShape(13.dp), 200, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); if (now) Box(Modifier.matchParentSize().clip(RoundedCornerShape(13.dp)).background(Color.Black.copy(0.5f)), contentAlignment = Alignment.Center) { Dancing() } }
        Spacer(Modifier.width(if (art || number == null) 13.dp else 6.dp))
        Column(Modifier.weight(1f)) { T(t.title, if (phone) Type.item.copy(fontSize = 16.5.sp, lineHeight = 22.sp) else Type.item, color = if (now) p.accent else p.text)
            val small = if (phone) Type.small.copy(fontSize = 14.sp, lineHeight = 19.sp) else Type.small
            Row(verticalAlignment = Alignment.CenterVertically) { Marks(t); val on by remember(t.id) { derivedStateOf { app.downloads.jobs.firstOrNull { it.track.id == t.id && it.open } } }; on?.let { Ring(it.progress, 14.dp, p.accent, thick = 2.dp); Spacer(Modifier.width(6.dp)) }; if (here) { Ic(Icons.Rounded.DownloadForOffline, 15.dp, p.accent); Spacer(Modifier.width(5.dp)) }; if (sub == null || sub == t.artist) Names(t, small, after = if (sub == null) t.album?.name.orEmpty() else "") else T(sub, small, color = p.soft) } }
        if (t.seconds > 0 && trailing == null && LocalWide.current) T(time(t.seconds * 1000L), Type.small, color = p.faint, modifier = Modifier.padding(horizontal = 10.dp))
        if (trailing != null) trailing() else if (LocalForm.current != Form.Tv) RoundB(Icons.Rounded.MoreHoriz, "More for ${t.title}", 44.dp, 25.dp, p.soft) { menu(Menu.ForSong(t)) }
    }
}
fun time(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

@Composable
fun TileView(c: Card, w: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val round = c.kind == Kind.Artist; val sh: Shape = if (round) CircleShape else RoundedCornerShape(20.dp)
    Column(modifier.width(w), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(Modifier.tap(sh, grow = 1.05f, hold = { menu(Menu.ForCard(c)) }) { onClick?.invoke() ?: app.open(c) }.semantics { contentDescription = c.title }) { Art(c.art, Modifier.size(w), sh, 544, icon(c.kind)); if (c.kind == Kind.Concert) Box(Modifier.padding(10.dp)) { Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(0.6f)).padding(horizontal = 6.dp, vertical = 3.dp)) { T("FLAC", Type.tag, color = Color.White) } } }
        Spacer(Modifier.height(9.dp)); val ph = LocalForm.current == Form.Phone; T(c.title, Type.item.copy(fontSize = if (ph) 15.5.sp else 14.sp), lines = if (round) 1 else 2); if (c.subtitle.isNotEmpty()) T(c.subtitle.removePrefix("Album • ").removePrefix("Playlist • "), Type.small.copy(fontSize = if (ph) 13.5.sp else 12.5.sp), color = paint.soft)
    } }
fun icon(k: Kind) = when (k) { Kind.Album -> Icons.Rounded.Album; Kind.Artist -> Icons.Rounded.Person; Kind.Playlist -> Icons.AutoMirrored.Rounded.QueueMusic; Kind.Concert -> Icons.Rounded.Stadium; Kind.Podcast -> Icons.Rounded.Podcasts }

@Composable
fun Heading(text: String, strap: String? = null, modifier: Modifier = Modifier, pad: Dp = side(), more: (() -> Unit)? = null) { val p = paint; val sh = RoundedCornerShape(if (strap != null) 26.dp else 24.dp)
    // Every part of a page begins with a bar of glass, shaped like the one at the foot of the app: it says what comes, and where one part ends.
    Row(modifier.fillMaxWidth().padding(horizontal = pad).then(if (more != null) Modifier.tap(sh, sink = 0.985f, grow = 1.01f, onClick = more) else Modifier).pane(sh).heightIn(min = 48.dp).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { if (strap != null) T(strap.uppercase(), Type.tag, color = p.accent, modifier = Modifier.padding(bottom = 1.dp)); T(text, Type.head.copy(fontSize = 19.sp, lineHeight = 24.sp), modifier = Modifier.semantics { heading() }) }
        if (more != null) Lens(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 32.dp) }
}

/** A shelf: songs stand in stacks of four, everything else in one row. */
@Composable
fun ShelfView(s: Shelf, tile: Dp = tile(), more: (() -> Unit)? = null) { val app = LocalApp.current; val form = LocalForm.current
    val songs = s.entries.filterIsInstance<Song>().map { it.track }
    Column(Modifier.fillMaxWidth()) {
        Heading(s.title, s.strap, more = more ?: s.more?.let { m -> { app.nav.go(if (m.browse.startsWith("UC")) Page.ArtistPage(m.browse, s.title) else if (m.browse.startsWith("VL")) Page.Opened(Card(Kind.Playlist, m.browse, s.title, params = m.params)) else Page.Listing(s.title, m)) } }.takeIf { form != Form.Tv || s.more != null })
        Spacer(Modifier.height(12.dp))
        if (songs.size > s.entries.size / 2 && songs.size > 5 && songs.none { it.video && it.art.orEmpty().contains("ytimg") && songs.size < 24 }) {
            val st = rememberLazyListState(); val rows = 4; val chunks = remember(songs) { songs.chunked(rows) }
            BoxWithConstraints { val cw = if (maxWidth > 700.dp) 380.dp else maxWidth * 0.88f
                val snap = rememberSnapFlingBehavior(st); LazyRow(Modifier.focusRestorer().focusGroup().grab(st, true, fling = snap), st, PaddingValues(horizontal = side(), vertical = if (form == Form.Tv) 4.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), flingBehavior = snap) { items(chunks.size) { c -> val col = chunks[c]; Grouped(Modifier.width(cw), inset = 14.dp, radius = 24.dp) { col.forEachIndexed { r, t -> val i = c * rows + r; SongRow(t, pad = 8.dp, number = (s.entries.getOrNull(i) as? Song)?.rank) { app.player.play(songs, i, s.title) } } } } } }
        } else { val st = rememberLazyListState(); LazyRow(Modifier.focusRestorer().focusGroup().grab(st, true), st, contentPadding = PaddingValues(horizontal = side(), vertical = if (form == Form.Tv) 6.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(if (form == Form.Tv) 20.dp else 15.dp)) {
            items(s.entries.size) { i -> when (val e = s.entries[i]) { is Tile -> TileView(e.card, tile); is Song -> VideoTile(e.track, tile * 1.35f) { app.player.playRadio(e.track, s.title) } } } } }
    }
}
@Composable fun tile(): Dp = when { LocalForm.current == Form.Tv -> 158.dp; LocalWide.current -> 176.dp; else -> 168.dp }
@Composable fun VideoTile(t: Track, w: Dp, onClick: () -> Unit) { val menu = LocalMenu.current; val sq = !t.video; Column(Modifier.width(if (sq) w / 1.35f else w)) { Art(t.art, Modifier.tap(RoundedCornerShape(18.dp), grow = 1.05f, hold = { menu(Menu.ForSong(t)) }, onClick = onClick).fillMaxWidth().aspectRatio(if (sq) 1f else 16 / 9f), RoundedCornerShape(18.dp)); Spacer(Modifier.height(9.dp)); val ph = LocalForm.current == Form.Phone; T(t.title, Type.item.copy(fontSize = if (ph) 15.5.sp else 14.sp), lines = 2); Names(t, Type.small.copy(fontSize = if (ph) 13.5.sp else 12.5.sp), most = 2) } }

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = Icons.Rounded.Search, lines: Int = 1, secret: Boolean = false, focus: FocusRequester? = null, action: ImeAction = ImeAction.Search, end: (@Composable () -> Unit)? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) { val p = paint; var on by remember { mutableStateOf(false) }
    Row(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp)).background(p.high.part(0.9f)).border(1.5.dp, if (on) p.accent else p.line, RoundedCornerShape(18.dp)).padding(start = 17.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, 22.dp, p.soft); Spacer(Modifier.width(12.dp)) }
        BasicTextField(value, onChange, Modifier.weight(1f).padding(vertical = 14.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).onFocusChanged { on = it.isFocused }.semantics { contentDescription = hint }.onPreviewKeyEvent { if (it.key == Key.Enter && lines == 1) { if (it.type == KeyEventType.KeyDown) onDone(); true } else false }, singleLine = lines == 1, maxLines = lines, textStyle = LocalTextStyle.current.merge(Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium)).copy(color = p.text), cursorBrush = SolidColor(p.accent),
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, keyboardOptions = KeyboardOptions(imeAction = if (lines == 1) action else ImeAction.Default), keyboardActions = KeyboardActions { onDone() }, decorationBox = { f -> Box { if (value.isEmpty()) T(hint, Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = p.faint); f() } })
        if (value.isNotEmpty() && lines == 1) RoundB(Icons.Rounded.Close, "Clear", 40.dp, 20.dp, p.soft) { onChange("") }
        end?.invoke()
    } }

/** A slider that answers fingers, the mouse and the arrow keys. */
@Composable
fun Slide(value: Float, range: ClosedFloatingPointRange<Float>, label: String, modifier: Modifier = Modifier, step: Float = (range.endInclusive - range.start) / 20, middle: Float? = null, thick: Dp = 6.dp, onDone: () -> Unit = {}, onChange: (Float) -> Unit) { val p = paint; val now by rememberUpdatedState(value); val change by rememberUpdatedState(onChange); val done by rememberUpdatedState(onDone); var focus by remember { mutableStateOf(false) }; var hold by remember { mutableStateOf(false) }
    val fat = animateFloatAsState(if (hold || focus) 1.7f else 1f, spring(stiffness = 600f), label = "fat")
    Canvas(modifier.fillMaxWidth().height(36.dp).onFocusChanged { focus = it.isFocused }.onPreviewKeyEvent { e -> val d = when (e.key) { Key.DirectionLeft -> -step; Key.DirectionRight -> step; else -> 0f }; if (d != 0f) { if (d < 0f && now <= range.start + 1e-4f) return@onPreviewKeyEvent false; if (e.type == KeyEventType.KeyDown) change((now + d).coerceIn(range)) else done(); true } else false }.focusable()
        .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(value, range); setProgress { change(it.coerceIn(range)); true } }
        .pointerInput(range) { detectTapGestures { o -> change((range.start + (o.x / size.width) * (range.endInclusive - range.start)).coerceIn(range)); done() } }
        .pointerInput(range) { detectHorizontalDragGestures({ hold = true }, { hold = false; done() }, { hold = false }) { c, _ -> c.consume(); change((range.start + (c.position.x / size.width).coerceIn(0f, 1f) * (range.endInclusive - range.start))) } }) {
        val h = thick.toPx() * fat.value; val y = size.height / 2; fun x(v: Float) = size.width * ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        if (focus) drawRoundRect(p.accent.copy(0.22f), Offset(0f, y - h - 4.dp.toPx()), Size(size.width, h * 2 + 8.dp.toPx()), CornerRadius(h + 4.dp.toPx()))
        drawRoundRect(p.text.copy(0.16f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h)); val a = x(middle ?: range.start); val b = x(value)
        drawRoundRect(p.accent, Offset(min(a, b), y - h / 2), Size(abs(b - a), h), CornerRadius(h)); val k = h * 0.95f + 2.dp.toPx(); val at = Offset(b.coerceIn(k, size.width - k), y); drawCircle(Color.Black.copy(0.14f), k + 1.dp.toPx(), at + Offset(0f, 1.dp.toPx())); drawCircle(Color.White, k, at); if (focus) drawCircle(p.accent, k + 2.dp.toPx(), at, style = Stroke(2.dp.toPx()))
    } }
@Composable fun Switch(on: Boolean) { val p = paint; val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 700f), label = "switch"); Canvas(Modifier.size(48.dp, 28.dp)) { drawRoundRect(lerp(p.text.copy(0.2f), p.accent, x.coerceIn(0f, 1f)), cornerRadius = CornerRadius(size.height)); val r = size.height / 2 - 3.dp.toPx(); val c = Offset(size.height / 2 + (size.width - size.height) * x, size.height / 2); drawCircle(Color.Black.copy(0.16f), r + 0.5f.dp.toPx(), c + Offset(0f, 1.dp.toPx())); drawCircle(Color.White, r, c) } }

@Composable fun Busy(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { val p = paint; val still = LocalStill.current; val t = if (still) remember { mutableFloatStateOf(1f) } else rememberInfiniteTransition(label = "busy").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "busy")
    Canvas(Modifier.size(46.dp, 30.dp).semantics { contentDescription = "Loading" }) { val w = size.width / 9; for (i in 0..4) { val h = size.height * (0.28f + 0.72f * ((sin(t.value + i * 0.8f) + 1) / 2)); drawRoundRect(p.warm, Offset(i * 2 * w, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2)) } } }
/** Grey shapes where the shelves will be. */
@Composable fun Ghosts() { val p = paint; val still = LocalStill.current; val a = if (still) remember { mutableFloatStateOf(0.7f) } else rememberInfiniteTransition(label = "ghost").animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "ghost"); val w = tile(); val s = side()
    Column(Modifier.graphicsLayer { alpha = a.value }.semantics { contentDescription = "Loading" }) { repeat(3) { Box(Modifier.padding(start = s, top = 26.dp, bottom = 14.dp).size(170.dp, 20.dp).clip(CircleShape).background(p.high)); Row(Modifier.wrapContentWidth(Alignment.Start, true).padding(start = s), horizontalArrangement = Arrangement.spacedBy(15.dp)) { repeat(10) { Box(Modifier.size(w).clip(RoundedCornerShape(20.dp)).background(p.high)) } } } } }
@Composable fun Sorry(why: String, icon: ImageVector = Icons.Rounded.CloudOff, action: String? = "Try again", modifier: Modifier = Modifier, again: () -> Unit = {}) = Column(modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(84.dp).clip(CircleShape).background(paint.high), contentAlignment = Alignment.Center) { Ic(icon, 38.dp, paint.accent) }; Spacer(Modifier.height(18.dp)); T(why, Type.item, lines = 4, align = androidx.compose.ui.text.style.TextAlign.Center, color = paint.soft, modifier = Modifier.widthIn(max = 420.dp)); if (action != null) { Spacer(Modifier.height(18.dp)); Pill(action, onClick = again) } }

/** The colours of the song behind the page, drifting slowly. */
/** A slow clock for backgrounds. It stands still with the music, and a few steps a second are enough for what moves this slowly. */
@Composable fun drift(ms: Int, to: Float, steps: Int): State<Float> { val s by LocalApp.current.player.state.collectAsState(); val v = remember { mutableFloatStateOf(0f) }
    if (s.playing) LaunchedEffect(Unit) { var last = withFrameMillis { it }; while (true) { kotlinx.coroutines.delay(1000L / steps); withFrameMillis { now -> v.floatValue = (v.floatValue + to * (now - last).coerceAtMost(200) / ms) % to; last = now } } }
    return v }

/** Soft light has no edges: a sixteenth of the points is painted and laid over the whole place by the graphics chip, and what moves above it leaves it alone. */
@Composable fun Modifier.thrift(by: Int = 4): Modifier = this.layout { m, c -> if (!c.hasBoundedWidth || !c.hasBoundedHeight) { val x = m.measure(c); return@layout layout(x.width, x.height) { x.place(0, 0) } }
    val x = m.measure(androidx.compose.ui.unit.Constraints.fixed((c.maxWidth + by - 1) / by, (c.maxHeight + by - 1) / by)); layout(c.maxWidth, c.maxHeight) { x.placeWithLayer(0, 0) { scaleX = by.toFloat(); scaleY = by.toFloat(); transformOrigin = TransformOrigin(0f, 0f) } } }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** A calm ground with one large soft disc of the song's colour. Cached cleanly by size and colours so recompositions never stall Windows. */
@Composable fun Aurora(modifier: Modifier = Modifier, strength: Float = 1f, disc: Offset? = null) { val p = paint; if (p.pure) { Box(modifier.fillMaxSize().background(Color.Black)); return }; val at = disc ?: if (LocalWide.current) Offset(0.16f, 0.30f) else Offset(1.0f, 0.04f)
    val light: DrawScope.() -> Unit = { drawRect(p.ground); drawRect(Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) 0.025f else 0.35f), Color.Transparent, Color.Black.copy(if (p.dark) 0.12f else 0.045f))))
        val r = (if (size.width > size.height) size.height * 0.62f else size.width * 0.80f); val a = (if (p.dark) 0.34f else 0.42f) * strength; val c = Offset(at.x * size.width, at.y * size.height)
        drawCircle(Brush.radialGradient(0f to p.glow.copy(a), 0.45f to p.glow.copy(a * 0.72f), 0.75f to lerp(p.glow, p.second, 0.5f).copy(a * 0.25f), 1f to p.second.copy(0f), center = c, radius = r), r, c)
        // Two softer lights further back give the glass something to work with.
        val e = Offset(size.width - c.x * 0.82f, size.height * 0.80f); drawCircle(Brush.radialGradient(0f to p.second.copy(a * 0.62f), 0.5f to p.second.copy(a * 0.30f), 1f to p.second.copy(0f), center = e, radius = r * 1.05f), r * 1.05f, e); val f = Offset(size.width * 0.52f, size.height * 0.44f); drawCircle(Brush.radialGradient(0f to p.glow.copy(a * 0.24f), 1f to p.glow.copy(0f), center = f, radius = r * 0.9f), r * 0.9f, f) }
    if (LocalForm.current == Form.Desk) {
        val cache = remember { arrayOfNulls<Pair<List<Any>, ImageBitmap>>(1) }
        Box(modifier.fillMaxSize().drawWithCache {
            val w = (size.width / 4).toInt().coerceAtLeast(1); val h = (size.height / 4).toInt().coerceAtLeast(1)
            val key = listOf(w, h, p.ground, p.glow, p.second, p.dark, at, strength)
            val b = cache[0]?.takeIf { it.first == key }?.second ?: ImageBitmap(w, h).also { img ->
                CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(img), Size(w.toFloat(), h.toFloat())) { light() }
                cache[0] = key to img
            }
            val to = IntSize(size.width.roundToInt(), size.height.roundToInt())
            onDrawBehind { drawImage(b, dstSize = to, filterQuality = FilterQuality.Low) }
        })
    } else Canvas(modifier.fillMaxSize().thrift()) { light() } }
