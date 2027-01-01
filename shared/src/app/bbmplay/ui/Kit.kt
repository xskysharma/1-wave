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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.audio.After
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*

/** 3D touch: the surface tilts away under the finger or the mouse like a pane of glass, and the light runs after it. It lies flat again as soon as the list moves. */
/* A mouse that only rests on something turns nothing: while a page runs past below it, one thing after another would tip over. */
fun Modifier.deep(shape: Shape, scale: () -> Float = { 1f }): Modifier = composed { val at = remember { mutableStateOf(Offset(0.5f, 0.5f)) }; val scope = rememberCoroutineScope(); val k = remember { Way(0f, scope) }; val dark = paint.dark
    pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Final); val c = e.changes.firstOrNull() ?: continue; k.to(if (c.pressed) { if (e.type == PointerEventType.Move && c.isConsumed) 0f else if (e.type == PointerEventType.Press || k.goal > 0f) 1f else 0f } else 0f, spring(0.58f, 380f))
        if (k.goal > 0f && size.width > 0 && size.height > 0) at.value = Offset((c.position.x / size.width).coerceIn(0f, 1f), (c.position.y / size.height).coerceIn(0f, 1f)) } } }
        .graphicsLayer { scaleX = scale(); scaleY = scaleX; val v = k.value; if (abs(v) > 0.002f) { val far = 9.dp.toPx(); val most = { side: Float -> Math.toDegrees(atan(far / (side / 2).coerceAtLeast(1f)).toDouble()).toFloat().coerceAtMost(12f) }; rotationY = (at.value.x - 0.5f) * 2 * most(size.width) * v; rotationX = (0.5f - at.value.y) * 2 * most(size.height) * v; cameraDistance = 11f } }
        .drawWithContent { drawContent(); val v = k.value.coerceIn(0f, 1f); if (v > 0.01f) { val o = shape.createOutline(size, layoutDirection, this); val c = Offset(at.value.x * size.width, at.value.y * size.height); drawOutline(o, Brush.radialGradient(listOf(Color.White.copy((if (dark) 0.20f else 0.42f) * v), Color.Transparent), c, size.maxDimension.coerceAtMost(260.dp.toPx()) * 0.75f)); drawOutline(o, Brush.linearGradient(listOf(Color.White.copy(0.55f * v), Color.Transparent, Color.White.copy(0.16f * v)), c, Offset(size.width - c.x, size.height - c.y)), style = Stroke(1.2.dp.toPx())) } } }

/** A number on its way to another. It takes a coroutine only while it moves. */
private class Way(at: Float, val scope: CoroutineScope) { private val a = Animatable(at); var goal = at; private set; val value get() = a.value
    fun to(x: Float, how: AnimationSpec<Float>) { if (x == goal) return; goal = x; scope.launch { a.animateTo(x, how) } } }
/** What a hand does with a thing. It is noted where it happens: nobody has to listen all the time, and a row has five of these. */
private class Hand : MutableInteractionSource { override val interactions = MutableSharedFlow<Interaction>(extraBufferCapacity = 16, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    val down = mutableIntStateOf(0); val focused = mutableIntStateOf(0); var over = false; var hover: () -> Unit = {}
    override suspend fun emit(interaction: Interaction) { tryEmit(interaction) }
    override fun tryEmit(interaction: Interaction): Boolean { when (interaction) { is PressInteraction.Press -> down.intValue++; is PressInteraction.Release, is PressInteraction.Cancel -> down.intValue = (down.intValue - 1).coerceAtLeast(0); is FocusInteraction.Focus -> focused.intValue++; is FocusInteraction.Unfocus -> focused.intValue = (focused.intValue - 1).coerceAtLeast(0); is HoverInteraction.Enter -> { over = true; hover() }; is HoverInteraction.Exit -> { over = false; hover() } }; return interactions.tryEmit(interaction) } }

/** Something that can be pressed: by finger, mouse, keyboard or a TV's remote. It gives way, and shows where the remote is; [out] stands the ring off a light button, where it would not be seen. */
fun Modifier.tap(shape: Shape = RoundedCornerShape(14.dp), sink: Float = 0.96f, grow: Float = 1f, ring: Boolean = true, out: Boolean = false, hold: (() -> Unit)? = null, label: String? = null, role: Role? = Role.Button, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val i = remember { Hand() }; val down = i.down.intValue > 0; val focused = i.focused.intValue > 0; val scope = rememberCoroutineScope()
    val keys = LocalKeys.current.value || LocalForm.current == Form.Tv
    val lit = focused && keys; val p = paint
    val tv = LocalForm.current == Form.Tv; /* A television draws flat: what the remote is on grows and wears a ring, nothing more. */ val deep = LocalDeep.current && !tv; val tick = if (deep) LocalApp.current.platform else null
    // Held down, it sinks further until its options open.
    var further by remember { mutableStateOf(false) }; if (hold != null && deep && down) LaunchedEffect(Unit) { try { delay(130); further = true; awaitCancellation() } finally { further = false } }
    val size1 = if (down) sink - (if (further) 0.035f else 0f) else if (lit) grow else 1f; val z = remember { Way(size1, scope) }; if (z.goal != size1) SideEffect { z.to(size1, spring(dampingRatio = 0.7f, stiffness = 700f)) }
    // The mouse is watched beside the composition: rows that run past below it are not built anew.
    val glow = remember { Way(if (lit) 1f else 0f, scope) }; SideEffect { i.hover = { glow.to(if (lit) 1f else if (i.over) 0.35f else 0f, tween(140)) }; i.hover() }
    val spot = LocalSpot.current; val me = if (spot != null) remember { FocusRequester() } else null; val kept = LocalKept.current; val here = if (kept != null && me != null) kept.here(me) else null
    this.then(if (spot != null) Modifier.focusRequester(me!!).onFocusChanged { if (it.isFocused) spot.value = me }.then(if (here != null) Modifier.listed(kept!!, here) else Modifier) else Modifier).then(if (deep) Modifier.deep(shape) { z.value } else Modifier.graphicsLayer { scaleX = z.value; scaleY = z.value })
        .drawWithContent { drawContent(); val g = glow.value; if (g > 0f) { val o = shape.createOutline(size, layoutDirection, this)
            if (!lit || !ring) drawOutline(o, p.text.copy(alpha = 0.10f * g)); if (lit && ring) { if (out) { val e = 4.5.dp.toPx(); translate(-e, -e) { drawOutline(shape.createOutline(Size(size.width + 2 * e, size.height + 2 * e), layoutDirection, this), p.text.copy(alpha = g), style = Stroke(2.5.dp.toPx())) } } else { if (tv) drawOutline(o, p.ground.copy(alpha = 0.6f * g), style = Stroke(7.dp.toPx())); drawOutline(o, p.text.copy(alpha = g), style = Stroke((if (tv) 3.5f else 2.5f).dp.toPx())) } } } }
        // The Menu key of a remote is the short way to what a long OK opens.
        .then(if (tv && hold != null) Modifier.onKeyEvent { e -> if (e.key == Key.Menu && e.type == KeyEventType.KeyDown) { hold(); true } else false } else Modifier)
        .combinedClickable(i, null, enabled, label, role, onLongClick = hold, onClick = if (tick != null) ({ tick.tick(); onClick() }) else onClick)
        .let { m -> if (hold != null) m.pointerInput(hold) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; hold() } } } } else m }
}

/** In the player and the search: where the remote is, and where it was as a sheet opened. As the sheet closes, the system hands the remote to the first thing there is; the sheet gives it back to its own key. */
internal class Grip { val spot = mutableStateOf<FocusRequester?>(null, neverEqualPolicy()); val kept = Kept(); private var held: FocusRequester? = null; /** What the page showed then. */ var of = ""
    fun hold() { if (held == null) held = spot.value }
    /** Back to the key a sheet was opened from. */ fun back() = held.land().also { if (it) held = null }
    fun take() = (back() || spot.value.land() || kept.nearest().land()).also { if (it) held = null }
    fun forget() { held = null; spot.value = null; kept.forget() } }
@Composable internal fun Gripped(grip: Grip, content: @Composable () -> Unit) = CompositionLocalProvider(LocalSpot provides grip.spot, LocalKept provides grip.kept, content = content)
internal fun Modifier.gripped(grip: Grip) = onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) grip.kept.mark(); false }
/** On a television: a row that ends before the edge of the page. At its end Right goes nowhere, instead of on to whatever lies further that way in another row. */
internal fun Modifier.lane(): Modifier = focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }

/** On a television: something that is only looked at, but tall enough for the remote to stop there, so that the page moves on to it. */
internal fun Modifier.stop(shape: Shape): Modifier = composed { if (LocalForm.current != Form.Tv) return@composed this; val p = paint; var on by remember { mutableStateOf(false) }
    spotted().onFocusChanged { on = it.isFocused }.focusable().drawWithContent { drawContent(); if (on) drawOutline(shape.createOutline(size, layoutDirection, this), p.text, style = Stroke(3.dp.toPx())) } }

/** On a television: a place where the page notes what the remote was on last. */
val LocalSpot = staticCompositionLocalOf<MutableState<FocusRequester?>?> { null }
/** For what takes the remote without being a button: the page notes it as the last place, too. */
internal fun Modifier.spotted(): Modifier = composed { val spot = LocalSpot.current ?: return@composed this; val me = remember { FocusRequester() }; val kept = LocalKept.current; val here = kept?.here(me); focusRequester(me).onFocusChanged { if (it.hasFocus) spot.value = me }.then(if (here != null) Modifier.listed(kept, here) else Modifier) }
/** Something on the page that the remote can be on, and where it lies. */
internal class Here(val way: FocusRequester, val id: Int) { var at: LayoutCoordinates? = null; fun box() = at?.takeIf { it.isAttached }?.boundsInRoot() }
/** What the remote was on, kept with the page while others lie over it. Back returns to the very tile one opened, and when that has gone away, as a song does that is taken out of a list, the remote goes on with what lies in its place. */
@Stable internal class Kept(var id: Int = 0, private var x: Float = -1f, private var y: Float = -1f, private var w: Float = 0f) { val all = LinkedHashSet<Here>(); var on: Here? = null
    /** Whether the remote was on this page before. */ val known get() = x >= 0
    /** Whether what it was on is there again; a page may still be filling. */ fun back() = all.any { it.id == id && it.box()?.isEmpty == false }
    fun forget() { on = null; x = -1f }
    /** Notes where the remote is, before a key changes anything. */
    fun mark() { val h = on ?: return; val b = h.box() ?: return; if (b.isEmpty) return; id = h.id; x = b.left; y = b.center.y; w = b.width }
    /** What is nearest to where the remote was, first among its like. */
    fun nearest(): FocusRequester? { if (x < 0) return null; val l = all.mapNotNull { h -> h.box()?.takeIf { !it.isEmpty }?.let { h to it } }; val like = l.filter { it.first.id == id }
        // What lies in the same row comes before what lies above or below it, and a song before a small key.
        return like.ifEmpty { l }.minByOrNull { (_, b) -> abs(b.left - x) + 4 * abs(b.center.y - y) + abs(b.width - w) }?.first?.way }
    companion object { val Saver = androidx.compose.runtime.saveable.listSaver<Kept, Any>({ it.mark(); listOf(it.id, it.x, it.y, it.w) }, { Kept(it[0] as Int, it[1] as Float, it[2] as Float, it[3] as Float) }) } }
@Composable internal fun Kept.here(me: FocusRequester): Here { val id = currentCompositeKeyHashCode.hashCode(); val h = remember { Here(me, id) }; DisposableEffect(this) { all += h; onDispose { all -= h } }; return h }
internal fun Modifier.listed(kept: Kept, h: Here) = onFocusChanged { if (it.hasFocus) kept.on = h }.onPlaced { h.at = it }
/** To exactly this thing. A row that is entered may lead to its first tile instead; asked again from within the row, it goes where it was sent. */
internal fun FocusRequester?.land(): Boolean = this != null && runCatching { requestFocus() && requestFocus() }.getOrDefault(false)
internal val LocalKept = staticCompositionLocalOf<Kept?> { null }
/** Whether the window can be seen at all. */
val LocalAwake = compositionLocalOf { true }
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }
/** Haze on skiko does not shrink the blur along with the picture: what is asked for there comes out wider by one over the scale. */
internal val skiko = System.getProperty("java.vm.name") != "Dalvik"
/** Frosted glass in two weights: bars, and [strong] for sheets. What lies behind melts, its colours grow a little richer, and its brightness is held where words stay readable. [lift] is the height it floats at. On a TV, and when glass is off, it is a plain pane. */
// A cached edge reflection can also be used inside the backdrop source without sampling itself.
fun Modifier.reflectiveRim(shape: Shape, dark: Boolean): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val edge = Brush.linearGradient(0f to Color.White.copy(if (dark) .65f else .98f),
        .30f to Color.White.copy(.22f), .62f to Color.White.copy(.09f), 1f to Color.White.copy(.52f))
    val sheen = Brush.verticalGradient(0f to Color.White.copy(if (dark) .19f else .52f),
        .16f to Color.White.copy(.035f), .62f to Color.Transparent, 1f to Color.White.copy(.08f))
    val stroke = Stroke(2.4.dp.toPx())
    onDrawWithContent {
        drawOutline(outline, sheen)
        drawContent()
        drawOutline(outline, edge, style = stroke)
    }
}

fun Modifier.glass(shape: Shape, strong: Boolean = false, lift: Dp = 0.dp, navigation: Boolean = false): Modifier = composed {
    val p = paint; val h = LocalHaze.current; val on = h != null && !LocalApp.current.light && LocalApp.current.platform.blurs && LocalForm.current != Form.Tv && LocalApp.current.library.data.collectAsState().value.settings.let { if (navigation) it.navigationGlass else it.glass }
    val clear = navigation && LocalApp.current.library.data.collectAsState().value.settings.navigationGlass
    val tint = if (navigation) p.ground else if (p.dark) Color(0xFF18181A) else p.card
    val a = if (navigation) (if (p.dark) .44f else .53f) else if (p.pure) (if (strong) 0.62f else 0.46f) else if (p.dark) (if (strong) 0.70f else 0.49f) else if (strong) 0.68f else 0.48f
    // Richer first, then a ceiling (dark) or a floor (light) for the brightness, then the tint. Greys stay grey, and it is one pass on the chip.
    val tints = remember(tint, a, p.dark) { listOf(if (p.dark) HazeTint(Color(0xFF333333), BlendMode.ColorDodge) else HazeTint(Color(0xFFCCCCCC), BlendMode.ColorBurn), if (p.dark) HazeTint(Color(0xFF757575), BlendMode.Darken) else HazeTint(Color(0xFFB3B3B3), BlendMode.Lighten), HazeTint(tint.copy(alpha = a))) }
    // The shadow lies below the pane and the pane is opaque to it. On true black nobody would see one. A light pane gets a hair of shade outside its rim.
    val base = (if (lift > 0.dp && !p.pure) Modifier.shadow(lift, shape, clip = false) else Modifier).then(if (p.dark) Modifier else Modifier.drawWithCache { val o = shape.createOutline(size, layoutDirection, this); val w = Stroke(1.dp.toPx()); onDrawBehind { drawOutline(o, Color.Black.copy(0.10f), style = w) } }).clip(shape)
    val m = if (on) base.hazeEffect(h) { blurRadius = (if (navigation) 28.dp else if (strong) 60.dp else 48.dp) * (if (skiko) 0.4f else 1f); noiseFactor = if (navigation) .009f else .025f; inputScale = if (skiko) HazeInputScale.Fixed(0.4f) else HazeInputScale.Auto; backgroundColor = p.ground; this.tints = tints } else if (navigation) base.background(if (clear) tint.copy(if (p.dark) 0.62f else 0.66f) else tint) else base.background(tint)
    // Only the bars keep the bright rim of real glass; a sheet has the same hairline as a card.
    if (navigation) m.reflectiveRim(shape, p.dark) else m.border(1.dp, p.edge, shape)
}

@Composable fun T(text: String, style: TextStyle = Type.body, modifier: Modifier = Modifier, color: Color = paint.text, lines: Int = 1, weight: FontWeight? = null, align: androidx.compose.ui.text.style.TextAlign? = null) =
    Text(text, modifier, color = color, fontFamily = style.fontFamily ?: LocalAppFont.current, style = LocalTextStyle.current.merge(style), maxLines = lines, overflow = TextOverflow.Ellipsis, fontWeight = weight ?: style.fontWeight, textAlign = align)
@Composable fun Ic(i: ImageVector, size: Dp = 24.dp, color: Color = paint.text, modifier: Modifier = Modifier, label: String? = null) = Icon(i, label, modifier.size(size), tint = color)

@Composable
fun RoundB(i: ImageVector, label: String, size: Dp = 44.dp, icon: Dp = size * 0.52f, color: Color = paint.text, fill: Color = Color.Transparent, modifier: Modifier = Modifier, hold: (() -> Unit)? = null, onClick: () -> Unit) =
    Box(modifier.size(size).named(label).tap(CircleShape, sink = 0.86f, hold = hold, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { val soft = softKeys(); val stands = soft && LocalStands.current
        // In a row of keys at the head of a page they stand side by side, so each leaves a little air around itself.
        // A raised key has a ground of its own. A caller's strong fill means "this one": it glows. On all others the sign is measured against the key, whatever colour it was asked in.
        val p = paint; val up = soft && fill.alpha > 0f || stands; val strong = up && fill.alpha > 0.6f && contrast(fill.compositeOver(p.card.copy(alpha = 1f)), p.card.copy(alpha = 1f)) >= 2f; val glow = if (strong) rememberGlow() else null
        Box(Modifier.size(if (stands && fill.alpha == 0f) size * 0.88f else size).then(if (glow != null) Modifier.glowing(glow) else if (up) Modifier.raised() else Modifier.clip(CircleShape).background(fill)), contentAlignment = Alignment.Center) { Ic(i, if (stands && fill.alpha == 0f) icon * 0.92f else icon, if (glow != null) glow.ink else if (up) keyInk(color, p) else color) } }

/** A key of the remote and where it leads. */
@Composable fun Hint(key: String, leads: String, modifier: Modifier = Modifier) { val p = paint; Row(modifier.clip(RoundedCornerShape(8.dp)).background(p.text.copy(0.13f)).padding(start = 4.dp, end = 8.dp, top = 3.dp, bottom = 3.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.clip(RoundedCornerShape(5.dp)).background(p.text.copy(0.85f)).padding(horizontal = 5.dp, vertical = 1.dp)) { T(key, Type.tag.copy(fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.sp), color = p.ground) }; Spacer(Modifier.width(6.dp)); T(leads, Type.small.copy(fontSize = 14.5.sp, lineHeight = 18.sp), color = p.text) } }

@Composable
fun Pill(text: String, icon: ImageVector? = null, filled: Boolean = false, big: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = paint; val sh = CircleShape; val glow = if (filled && softKeys()) rememberGlow(true) else null
    Row(modifier.height(if (big) 48.dp else 40.dp).tap(sh, out = filled, onClick = onClick).then(if (glow != null) Modifier.glowing(glow, true) else if (filled) Modifier.background(p.fill, sh) else if (softKeys()) Modifier.raised() else Modifier.raisedCard(sh)).padding(horizontal = if (big) 22.dp else 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val c = glow?.ink ?: if (filled) p.onFill else p.text
        if (icon != null) { Ic(icon, if (big) 22.dp else 18.dp, c); if (text.isNotEmpty()) Spacer(Modifier.width(8.dp)) }
        if (text.isNotEmpty()) T(text, Type.item.copy(fontSize = if (big) 15.sp else 13.5.sp), color = c)
    }
}
/** A choice among several, side by side; the chosen one is lit. */
@Composable
fun Chips(items: List<String>, chosen: Int, modifier: Modifier = Modifier, pad: Dp = side(), onPick: (Int) -> Unit) { val st = androidx.compose.foundation.lazy.rememberLazyListState()
    // The chosen one is always seen whole.
    LaunchedEffect(chosen) { if (chosen < 0) return@LaunchedEffect; val l = st.layoutInfo; val v = l.visibleItemsInfo.firstOrNull { it.index == chosen }; val over = v?.let { it.offset + it.size - (l.viewportEndOffset - l.afterContentPadding) }; if (v == null) st.scrollToItem(chosen) else if (v.offset < 0) st.animateScrollBy(v.offset.toFloat()) else if (over!! > 0) st.animateScrollBy(over.toFloat()) }
    LazyRow(modifier.then(if (LocalForm.current == Form.Tv) Modifier.lane().focusRestorer() else Modifier.focusGroup()).grab(st, true), st, contentPadding = PaddingValues(horizontal = pad), /* The shade of one pill ends before the next begins. */ horizontalArrangement = Arrangement.spacedBy(if (LocalForm.current == Form.Phone) 14.dp else 8.dp)) {
    items(items.size) { i -> Chip(items[i], i == chosen) { onPick(i) } }
} }
@Composable internal fun Chip(text: String, on: Boolean, onClick: () -> Unit) { val p = paint; val soft = softKeys(); val g = if (soft && on) rememberGlow(true) else null; val c by animateColorAsState(if (on) p.fill else p.card, label = "chip")
    Box(Modifier.height(40.dp).tap(CircleShape, role = Role.Tab, onClick = onClick).semantics { selected = on }.then(if (g != null) Modifier.glowing(g, true) else if (soft) Modifier.raised() else Modifier.clip(CircleShape).background(c).border(1.dp, if (on) Color.Transparent else p.edge, CircleShape)).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) { T(text, Type.item.copy(fontSize = 13.5.sp), color = g?.ink ?: if (on) p.onFill else p.text) } }
/** The distances of the app: one set for every page. [part] between two sections, [head] from a heading to what it names, [seam] between cards and rows, [inner] from the rim of a card to its picture, [text] from the picture to the words. */
internal object Air { val part = 30.dp; val head = 8.dp; val seam = 10.dp; val inner = 10.dp; val text = 14.dp
    /** The air above and below a song, which has no card of its own. */ val line = 9.dp
    /** The picture of a song, and the corners of a row and of that picture, which run side by side. */ val cover = 52.dp; val row = RoundedCornerShape(22.dp); val pic = RoundedCornerShape(12.dp) }
/** The number in front of a song. */
@Composable internal fun RowScope.Rank(n: Int, on: Boolean) { T("$n", Type.item, Modifier.widthIn(min = 24.dp), if (on) paint.accent else paint.soft, align = TextAlign.Center); Spacer(Modifier.width(Air.seam)) }
/** The name of a song and the line below it, as large as a phone or a wider screen wants them. */
@Composable internal fun rowName() = if (LocalForm.current == Form.Phone) Type.item.copy(fontSize = 17.sp, lineHeight = 23.sp) else Type.item
@Composable internal fun rowSmall() = if (LocalForm.current == Form.Phone) Type.small.copy(fontSize = 14.5.sp, lineHeight = 20.sp) else Type.small
@Composable fun side(): Dp = if (LocalForm.current == Form.Tv) 51.dp else if (LocalWide.current) 32.dp else 20.dp

@Composable
fun Art(url: String?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), px: Int = 544, icon: ImageVector = Icons.Rounded.MusicNote, at: Alignment = Alignment.Center, soft: Boolean = false, letters: String? = null) {
    val p = paint; val app = LocalApp.current; val ctx = LocalPlatformContext.current
    // A dark cover on a dark page keeps its edge.
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(lerp(p.high, p.glow, 0.22f), p.high))).then(if (p.dark && shape != RectangleShape) Modifier.border(1.dp, Color.White.copy(if (p.pure) 0.20f else 0.12f), shape) else Modifier), contentAlignment = Alignment.Center) {
        // The sign for "no picture" only comes when a picture really stays away, so that nothing blinks on the way to a page.
        var there by remember(url) { mutableStateOf(false) }; var late by remember(url) { mutableStateOf(url == null) }; if (!late) LaunchedEffect(url) { kotlinx.coroutines.delay(700); late = true }
        if (late && !there) BoxWithConstraints(contentAlignment = Alignment.Center) { if (letters.isNullOrEmpty()) Ic(icon, (maxWidth * 0.34f).coerceAtMost(64.dp), p.text.copy(alpha = 0.48f)) else { val s = with(LocalDensity.current) { (maxWidth * 0.36f).coerceAtMost(72.dp).toSp() }; T(letters, TextStyle(fontSize = s, lineHeight = s, fontWeight = FontWeight.Bold), Modifier.clearAndSetSemantics { }, p.text.copy(alpha = 0.78f)) } }
        // It is fetched as large as it is shown, and once more when the place grows. Without a line it is asked for again, less and less often.
        if (url != null) { val link = remember(app, url, px) { resolveArt(app, url, px) }; var n by remember(url) { mutableIntStateOf(0) }; var lost by remember(url) { mutableIntStateOf(0) }; var bars by remember(url) { mutableStateOf(false) }; val step = remember(url) { intArrayOf(0) }
            if (lost > 0) LaunchedEffect(lost) { kotlinx.coroutines.delay(minOf(3000L shl minOf(lost, 5), 60_000L)); n++ }
            key(link, n) { val ask = remember(link, soft, px, ctx) { ImageRequest.Builder(ctx).data(link).placeholderMemoryCacheKey(Covers.held(link)).apply { if (soft) size(px) }.build() }
                AsyncImage(ask, null, Modifier.fillMaxSize().onSizeChanged { if (!soft) { val s = Covers.step(maxOf(it.width, it.height)); if (step[0] == 0) step[0] = s else if (s > step[0]) { step[0] = s; n++ } } }.then(if (bars) Modifier.graphicsLayer { scaleX = 1.34f; scaleY = 1.34f } else Modifier), alignment = at, contentScale = ContentScale.Crop, onSuccess = { there = true; lost = 0; bars = Covers.barred(link) }, onError = { there = false; lost++ }) } }
    }
}

/** Three bars that dance on the song that plays. */
@Composable fun Dancing(size: Dp = 18.dp, color: Color = Color.White) { val still = LocalStill.current; val st by LocalApp.current.player.state.collectAsState()
    val t = if (still || !st.playing || !LocalAwake.current) remember { mutableFloatStateOf(0.6f) } else rememberInfiniteTransition(label = "dance").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "dance")
    Canvas(Modifier.size(size)) { val w = this.size.width / 5; for (i in 0..2) { val h = this.size.height * (0.3f + 0.65f * abs(sin(t.value * (1.6f + i * 0.45f) + i * 1.7f))); drawRoundRect(color, Offset(i * 2 * w, this.size.height - h), Size(w, h), CornerRadius(w / 2)) } } }

@Composable fun Tag(text: String, color: Color = paint.accent) = Box(Modifier.clip(RoundedCornerShape(5.dp)).background(color.copy(0.16f)).padding(horizontal = 5.dp, vertical = 1.5.dp)) { T(text, Type.tag, color = color) }
@Composable fun Marks(t: Track) { if (t.explicit) { Box(Modifier.size(15.dp).clip(RoundedCornerShape(3.5.dp)).background(paint.faint.copy(0.55f)), contentAlignment = Alignment.Center) { T("E", Type.tag.copy(fontSize = 9.sp, letterSpacing = 0.sp), color = paint.ground) }; Spacer(Modifier.width(6.dp)) }
    if (t.lossless) { Tag(if (t.highResolution) "HI-RES" else "LOSSLESS"); Spacer(Modifier.width(6.dp)) } }

@Composable
fun SongRow(t: Track, modifier: Modifier = Modifier, number: Int? = null, art: Boolean = true, sub: String? = null, pad: Dp = side(), /** The playlist of the user's own that it stands in. */ list: String? = null, /** Whether it is a full row of a page, and not one of a stack. */ card: Boolean = pad > 8.dp, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val app = LocalApp.current; val p = paint; val menu = LocalMenu.current
    // A row listens only to what concerns it, so that a list stays light while songs change.
    val now by remember(t.id) { app.player.queue.map { it.current?.id == t.id }.distinctUntilChanged() }.collectAsState(app.player.queue.value.current?.id == t.id); val here by remember(t.id) { app.library.data.map { t.id in it.downloads }.distinctUntilChanged() }.collectAsState(t.id in app.library.data.value.downloads)
    val phone = LocalForm.current == Form.Phone
    val pic = if (phone) Air.cover else 50.dp; val tv = LocalForm.current == Form.Tv
    // On a phone the length stands beside the singer, and leaves the end of the row to the key. The album is one touch away, under More.
    val brief = phone && !LocalWide.current && t.seconds > 0 && trailing == null && card
    // In the columns of a window a song is its name and its singer, no more.
    val bare = !card && trailing == null && LocalLibraryRail.current; val quiet = if (tv) Color.Unspecified else p.soft
    val shape = Air.row
    val surface = if (!tv) Modifier.songField(now) else if (card) Modifier.padding(vertical = Air.seam / 2).softCard(shape, now, cut = false) else Modifier
    // With a remote, Right goes into the row to its buttons and Left comes back out to the song.
    val inner = trailing != null && LocalForm.current == Form.Tv; val row = remember { FocusRequester() }; val keys = remember { FocusRequester() }; val ways = LocalFocusManager.current; var mine by remember { mutableStateOf(false) }
    val reach = if (inner) Modifier.onKeyEvent { e -> mine && e.key == Key.DirectionRight && e.type == KeyEventType.KeyDown && runCatching { keys.requestFocus() }.getOrDefault(false) }.focusRequester(row).onFocusChanged { mine = it.isFocused } else Modifier
    // Nothing in a row reaches its corners, so it is not cut to its shape: for a graphics chip that is the dearest part of a list.
    Row(modifier.fillMaxWidth().padding(horizontal = (pad - if (tv) 4.dp else Air.inner).coerceAtLeast(0.dp)).then(surface).then(reach).tap(shape, sink = 0.985f, hold = { menu(Menu.ForSong(t, list = list)) }, onClick = onClick).then(if (now && tv) Modifier.background(p.text.copy(0.12f), shape) else Modifier).padding(start = Air.inner, end = if (tv) 0.dp else 4.dp, top = if (tv) 7.dp else Air.line, bottom = if (tv) 7.dp else Air.line), verticalAlignment = Alignment.CenterVertically) {
        if (number != null) { if (now && !art) { Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { Dancing(16.dp, p.accent) }; Spacer(Modifier.width(Air.seam)) } else Rank(number, now) }
        if (art) Box { Art(t.art, Modifier.size(pic), Air.pic, 200, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); if (now) Box(Modifier.matchParentSize().clip(Air.pic).background(Color.Black.copy(0.5f)), contentAlignment = Alignment.Center) { Dancing() } }
        if (art || number == null) Spacer(Modifier.width(Air.text))
        // In a wide window the singer and the album stand in columns of their own.
        if (card && trailing == null && wideRow()) { Row(Modifier.weight(1.25f).padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) { T(t.title, Type.item, Modifier.weight(1f, false), if (now) p.accent else p.text); Spacer(Modifier.width(8.dp)); Marks(t); val on by remember(t.id) { derivedStateOf { app.downloads.jobs.firstOrNull { it.track.id == t.id && it.open } } }; on?.let { Ring(it.progress, 14.dp, p.accent, thick = 2.dp) }; if (here) Ic(Icons.Rounded.DownloadForOffline, 15.dp, p.accent) }
            Box(Modifier.weight(1f).padding(end = 20.dp)) { if (sub == null || sub == t.artist) Names(t, Type.small, color = quiet) else T(sub, Type.small, color = p.soft) }; if (number == null) AlbumCell(t, Modifier.weight(1f).padding(end = 12.dp)) }
        else Column(Modifier.weight(1f).padding(end = if (tv) 0.dp else 8.dp)) { T(t.title, rowName(), color = if (now) p.accent else p.text)
            val small = rowSmall()
            Row(verticalAlignment = Alignment.CenterVertically) { Marks(t); val on by remember(t.id) { derivedStateOf { app.downloads.jobs.firstOrNull { it.track.id == t.id && it.open } } }; on?.let { Ring(it.progress, 14.dp, p.accent, thick = 2.dp); Spacer(Modifier.width(6.dp)) }; if (here) { Ic(Icons.Rounded.DownloadForOffline, 15.dp, p.accent); Spacer(Modifier.width(5.dp)) }; Box(Modifier.weight(1f, false)) { if (sub == null || sub == t.artist) Names(t, small, color = quiet, after = if (sub == null && !brief && !bare) t.album?.name.orEmpty() else "") else T(sub, small, color = p.soft) }; if (brief) T(" • " + time(t.seconds * 1000L), small, color = p.soft) } }
        if (t.seconds > 0 && trailing == null && LocalWide.current && !bare) T(time(t.seconds * 1000L), Type.small, color = p.faint, modifier = Modifier.padding(horizontal = 10.dp))
        if (inner) Row(Modifier.focusRequester(keys).focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Left) row.requestFocus() } }
            .onKeyEvent { e -> if (e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown) { if (!ways.moveFocus(FocusDirection.Left)) row.requestFocus(); true } else false }.focusGroup(), verticalAlignment = Alignment.CenterVertically) { trailing?.invoke() }
        else if (trailing != null) trailing() else if (LocalForm.current != Form.Tv) { if (!t.live && pad > 0.dp) RowPlay(t, now); RoundB(Icons.Rounded.MoreHoriz, "More for ${t.title}", 44.dp, 25.dp, p.soft) { menu(Menu.ForSong(t, list = list)) } }
    }
}
fun time(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** The light a cover throws on the page below it, in its own colours. Painted in small once and never again, so that it costs a scrolling page nothing. */
@Composable internal fun BoxScope.Halo(art: String?) { val t = rememberTones(art)?.tiny ?: return; val p = paint; val much = if (p.pure) 0.38f else if (p.dark) 0.52f else 0.60f
    val light: DrawScope.() -> Unit = { val e = size.width * 0.16f; val full = Rect(Offset.Zero, size); drawContext.canvas.saveLayer(full, androidx.compose.ui.graphics.Paint())
        drawImage(t, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = much, filterQuality = FilterQuality.Low)
        // All four edges run out softly.
        val ways = arrayOf(0f to Color.Transparent, e / size.width to Color.Black, 1f - e / size.width to Color.Black, 1f to Color.Transparent)
        drawRect(Brush.horizontalGradient(*ways), blendMode = BlendMode.DstIn); drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.2f to Color.Black, 0.72f to Color.Black, 0.88f to Color.Black.copy(0.34f), 1f to Color.Transparent), blendMode = BlendMode.DstIn); drawContext.canvas.restore() }
    Box(Modifier.matchParentSize().layout { m, c -> val x = m.measure(Constraints.fixed((c.maxWidth * 1.10f).roundToInt(), (c.maxHeight * 1.17f).roundToInt())); layout(c.maxWidth, c.maxHeight) { x.place((c.maxWidth - x.width) / 2, 0) } }.once(4, light)) }

@Composable
fun TileView(c: Card, w: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) { if (c.kind == Kind.Artist) return FaceTile(c, w, modifier, onClick); /* The cover stands by itself, without a card around it. */ val app = LocalApp.current; val menu = LocalMenu.current; val round = c.kind == Kind.Artist; val sh: Shape = if (round) CircleShape else RoundedCornerShape(20.dp)
    // In a window the key to play comes up under the mouse; a cover at rest carries nothing.
    val rail = LocalLibraryRail.current; val hand = remember { MutableInteractionSource() }; val over by hand.collectIsHoveredAsState()
    Column(modifier.width(w).padding(vertical = 7.dp), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(if (rail) Modifier.hoverable(hand) else Modifier) {
        Box(Modifier.then(if (round) Modifier.raisedCard(CircleShape).padding(5.dp) else Modifier).tap(sh, grow = 1.05f, hold = { menu(Menu.ForCard(c)) }) { onClick?.invoke() ?: app.open(c) }.semantics { contentDescription = c.title }) { if (LocalLibraryRail.current && !app.light) Halo(c.art); Art(c.art, Modifier.fillMaxWidth().aspectRatio(1f), sh, 544, icon(c.kind)); if (c.kind == Kind.Concert) Box(Modifier.padding(10.dp)) { Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(0.6f)).padding(horizontal = 6.dp, vertical = 3.dp)) { T("FLAC", Type.tag, color = Color.White) } } }
        if (rail && over && onClick == null && c.kind != Kind.Podcast) PlayDisc(c, 46.dp, Modifier.align(Alignment.BottomEnd).padding(10.dp), dark = true) }
        Spacer(Modifier.height(9.dp)); val ph = LocalForm.current == Form.Phone; T(c.title, Type.item.copy(fontSize = if (ph) 16.5.sp else 14.sp), lines = if (round) 1 else 2); if (c.subtitle.isNotEmpty()) T(c.subtitle.removePrefix("Album • ").removePrefix("Playlist • "), Type.small.copy(fontSize = if (ph) 14.sp else 12.5.sp), color = paint.soft)
    } }
fun icon(k: Kind) = when (k) { Kind.Album -> Icons.Rounded.Album; Kind.Artist -> Icons.Rounded.Person; Kind.Playlist -> Icons.AutoMirrored.Rounded.QueueMusic; Kind.Concert -> Icons.Rounded.Stadium; Kind.Podcast -> Icons.Rounded.Podcasts }

@Composable
fun Heading(text: String, strap: String? = null, modifier: Modifier = Modifier, pad: Dp = side(), more: (() -> Unit)? = null) { val p = paint; val sh = RoundedCornerShape(if (strap != null) 26.dp else 24.dp)
    Row(modifier.fillMaxWidth().padding(horizontal = pad).then(if (more != null) Modifier.tap(sh, sink = 0.985f, grow = 1.01f, onClick = more) else Modifier).heightIn(min = 48.dp).padding(horizontal = if (LocalForm.current == Form.Tv) 4.dp else 0.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(text, Type.head.copy(fontSize = 22.sp, lineHeight = 28.sp), modifier = Modifier.semantics { heading() }); if (strap != null) T(strap.lowercase().replaceFirstChar { it.uppercase() }, Type.small, color = p.soft) }
        if (more != null) { if (softKeys()) Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 26.dp, p.text) else Lens(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 32.dp) } }
}

/** A shelf: songs stand in stacks of four, everything else in one row. */
@Composable
fun ShelfView(s: Shelf, tile: Dp = tile(), poster: Boolean = false, more: (() -> Unit)? = null) { val app = LocalApp.current; val form = LocalForm.current
    val songs = remember(s.entries) { s.entries.filterIsInstance<Song>().map { it.track } }
    val st = shelfState()
    Column(Modifier.fillMaxWidth()) {
        Steps(st, form == Form.Desk && LocalWide.current, more != null || s.more != null) { Heading(s.title, s.strap, more = more ?: s.more?.let { m -> { app.nav.go(if (m.browse.startsWith("UC")) Page.ArtistPage(m.browse, s.title) else if (m.browse.startsWith("VL")) Page.Opened(Card(Kind.Playlist, m.browse, s.title, params = m.params)) else Page.Listing(s.title, m)) } }.takeIf { form != Form.Tv || s.more != null }) }
        val stacks = songs.size > s.entries.size / 2 && songs.size > 5 && (songs.size >= 24 || songs.none { it.video && it.art.orEmpty().contains("ytimg") })
        // A tile brings a little air of its own.
        Spacer(Modifier.height(if (form == Form.Tv) 12.dp else if (stacks) Air.head else 2.dp))
        if (stacks) {
            val rows = 4
            Room { room -> val cw = if (room > 700.dp) { /* As many columns as fit, and together they are as wide as the page. */ val has = (songs.size + rows - 1) / rows; val n = ((room - side() * 2 + 12.dp) / (if (LocalLibraryRail.current) 300.dp else 352.dp)).toInt().coerceIn(1, has.coerceAtLeast(1)); ((room - side() * 2 + 12.dp) / n - 12.dp).coerceAtMost(560.dp) } else room * 0.88f
                val snap = rememberSnapFlingBehavior(st); LazyRow((if (form == Form.Tv) Modifier.lane() else Modifier).focusGroup().grab(st, true, fling = snap), st, PaddingValues(start = side() - if (form == Form.Tv) 0.dp else Air.inner, end = side()), horizontalArrangement = Arrangement.spacedBy(12.dp), flingBehavior = snap) { items((songs.size + rows - 1) / rows) { c -> Stack(Modifier.width(cw)) { for (i in c * rows until minOf((c + 1) * rows, songs.size)) { val t = songs[i]; SongRow(t, pad = 8.dp, number = (s.entries.getOrNull(i) as? Song)?.rank) { app.player.play(songs, i, s.title, after = After.Similar) } } } } } }
        } else { val row: @Composable (Dp) -> Unit = { room -> val lead = remember { FocusRequester() }; /* In a window the covers fill the row from edge to edge, and none is cut in half. */ val apart = if (form == Form.Tv) 20.dp else if (LocalLibraryRail.current) 22.dp else 15.dp; val tile = if (!LocalLibraryRail.current || poster || songs.size == s.entries.size) tile else { val n = ((room - side() * 2 + apart) / (tile + apart)).roundToInt().coerceAtLeast(2); (room - side() * 2 + apart) / n - apart }; LazyRow((if (form == Form.Tv) Modifier.lane().focusRestorer(lead) else Modifier.focusGroup()).grab(st, true), st, contentPadding = PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(apart)) {
            /* From above, the remote lands on the first tile, and later on the one it was on last. */ items(s.entries.size) { i -> val m = if (i == 0) Modifier.focusRequester(lead) else Modifier; when (val e = s.entries[i]) { is Tile -> if (poster) PosterTile(e.card, tile, m) else TileView(e.card, tile, m); is Song -> VideoTile(e.track, tile * 1.35f, m) { app.player.playSong(e.track, s.title) } } } } }
            if (LocalLibraryRail.current) Room(row) else row(0.dp) }
    }
}
/** With a mouse a row is leafed through by two keys beside its heading. They are there only when there is more than fits. */
@Composable internal fun Steps(st: LazyListState, on: Boolean, more: Boolean, heading: @Composable () -> Unit) { if (!on) return heading()
    val scope = rememberCoroutineScope(); val back by remember(st) { derivedStateOf { st.canScrollBackward } }; val next by remember(st) { derivedStateOf { st.canScrollForward } }
    fun leaf(way: Int) { scope.launch { st.animateScrollBy(way * st.layoutInfo.viewportSize.width * 0.8f) } }
    Box(contentAlignment = Alignment.CenterEnd) { heading(); if (back || next) Row(Modifier.padding(end = side() + if (more) 44.dp else 0.dp), Arrangement.spacedBy(6.dp)) {
        RoundB(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Back along the row", 34.dp, 18.dp, if (back) paint.text else paint.faint, paint.text.copy(if (back) .08f else .04f), Modifier.rotate(180f)) { leaf(-1) }
        RoundB(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "On along the row", 34.dp, 18.dp, if (next) paint.text else paint.faint, paint.text.copy(if (next) .08f else .04f)) { leaf(1) } } } }
@Composable fun tile(): Dp = when { LocalForm.current == Form.Tv -> 158.dp; LocalWide.current -> 176.dp; else -> 168.dp }
@Composable fun VideoTile(t: Track, w: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) { val menu = LocalMenu.current; val sq = !t.video; Column(modifier.width(if (sq) w / 1.35f else w)) { Art(t.art, Modifier.tap(RoundedCornerShape(18.dp), grow = 1.05f, hold = { menu(Menu.ForSong(t)) }, onClick = onClick).fillMaxWidth().aspectRatio(if (sq) 1f else 16 / 9f), RoundedCornerShape(18.dp)); Spacer(Modifier.height(9.dp)); val ph = LocalForm.current == Form.Phone; T(t.title, Type.item.copy(fontSize = if (ph) 16.5.sp else 14.sp), lines = 2); Names(t, Type.small.copy(fontSize = if (ph) 14.sp else 12.5.sp), most = 2, color = if (LocalForm.current == Form.Tv) Color.Unspecified else paint.soft) } }

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = Icons.Rounded.Search, lines: Int = 1, secret: Boolean = false, focus: FocusRequester? = null, action: ImeAction = ImeAction.Search, end: (@Composable () -> Unit)? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) { val app = LocalApp.current; val p = paint; var on by remember { mutableStateOf(false) }; val tv = LocalForm.current == Form.Tv; val LocalFormDesk = LocalForm.current == Form.Desk; val ways = LocalFocusManager.current
    val fieldShape = RoundedCornerShape(if (lines == 1) 28.dp else 18.dp)
    Row(modifier.heightIn(min = 52.dp).raisedCard(fieldShape).then(if (on) Modifier.border(1.5.dp, p.accent, fieldShape) else Modifier).padding(start = 17.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, 22.dp, p.soft); Spacer(Modifier.width(12.dp)) }
        BasicTextField(value, onChange, Modifier.weight(1f).padding(vertical = 14.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).spotted().writes().onFocusChanged { on = it.isFocused }.semantics { contentDescription = hint }.onPreviewKeyEvent { e -> if ((e.key == Key.Enter || e.key == Key.NumPadEnter) && lines == 1) { if (e.type == KeyEventType.KeyDown) onDone(); true }
            // A remote has no other keys to leave the field with: up and down always lead out of it, left and right while it is empty. The page itself knows where to go when nothing lies there.
            else if (LocalFormDesk && lines == 1 && e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown) ways.moveFocus(FocusDirection.Down)
            else if (tv && lines == 1 && e.type == KeyEventType.KeyDown) when (e.key) { Key.DirectionUp -> { ways.moveFocus(FocusDirection.Up); true }; Key.DirectionDown -> { if (!ways.moveFocus(FocusDirection.Down)) app.nav.controls?.invoke(); true }; Key.DirectionLeft -> value.isEmpty().also { if (it && !ways.moveFocus(FocusDirection.Left)) app.nav.rail?.invoke() }; Key.DirectionRight -> value.isEmpty().also { if (it) ways.moveFocus(FocusDirection.Right) }; else -> false } else false }, singleLine = lines == 1, maxLines = lines, textStyle = LocalTextStyle.current.merge(Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium)).copy(color = p.text), cursorBrush = SolidColor(p.accent),
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, keyboardOptions = KeyboardOptions(imeAction = if (lines == 1) action else ImeAction.Default), keyboardActions = KeyboardActions { onDone() }, decorationBox = { f -> Box { if (value.isEmpty()) T(hint, Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = p.faint); f() } })
        if (value.isNotEmpty() && lines == 1) RoundB(Icons.Rounded.Close, "Clear", 40.dp, 20.dp, p.soft) { onChange("") }
        end?.invoke()
    } }

/** A slider that answers fingers, the mouse and the arrow keys. */
@Composable
fun Slide(value: Float, range: ClosedFloatingPointRange<Float>, label: String, modifier: Modifier = Modifier, step: Float = (range.endInclusive - range.start) / 20, middle: Float? = null, thick: Dp = 6.dp, onDone: () -> Unit = {}, onCancel: () -> Unit = {}, onChange: (Float) -> Unit) { val p = paint; val now by rememberUpdatedState(value); val change by rememberUpdatedState(onChange); val done by rememberUpdatedState(onDone); var focus by remember { mutableStateOf(false) }; var hold by remember { mutableStateOf(false) }
    val glow = if (softKeys()) rememberGlow() else null; val flat = LocalApp.current.light
    val tv = LocalForm.current == Form.Tv; val fat = animateFloatAsState(if (hold || focus) 1.7f else 1f, spring(stiffness = 600f), label = "fat")
    Canvas(modifier.fillMaxWidth().height(36.dp).spotted().onFocusChanged { focus = it.isFocused }.onPreviewKeyEvent { e -> val d = when (e.key) { Key.DirectionLeft -> -step; Key.DirectionRight -> step; else -> 0f }; if (d != 0f) { if (e.type == KeyEventType.KeyDown) change((now + d).coerceIn(range)) else done(); true } else false }.focusable()
        .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(value, range); setProgress { change(it.coerceIn(range)); done(); true } }
        .pointerInput(range) { detectTapGestures { o -> change((range.start + (o.x / size.width) * (range.endInclusive - range.start)).coerceIn(range)); done() } }
        .pointerInput(range) { detectHorizontalDragGestures({ hold = true }, { hold = false; done() }, { hold = false; onCancel() }) { c, _ -> c.consume(); change((range.start + (c.position.x / size.width).coerceIn(0f, 1f) * (range.endInclusive - range.start))) } }) {
        if (focus && tv) { val e = 8.dp.toPx(); drawRoundRect(p.text, Offset(-e, 0f), Size(size.width + 2 * e, size.height), CornerRadius(size.height), style = Stroke(3.dp.toPx())) }; val h = thick.toPx() * fat.value; val y = size.height / 2; fun x(v: Float) = size.width * ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        drawRoundRect(p.text.copy(0.16f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h)); val a = x(middle ?: range.start); val b = x(value)
        if (glow != null) drawRoundRect(Brush.horizontalGradient(listOf(glow.from, glow.to), min(a, b), max(a, b) + 1f), Offset(min(a, b), y - h / 2), Size(abs(b - a), h), CornerRadius(h)) else drawRoundRect(p.accent, Offset(min(a, b), y - h / 2), Size(abs(b - a), h), CornerRadius(h)); val k = h * 0.95f + 2.dp.toPx(); val at = Offset(b.coerceIn(k, (size.width - k).coerceAtLeast(k)), y); if (glow != null) knob(p, at, k + 1.dp.toPx(), flat) else { drawCircle(Color.Black.copy(0.14f), k + 1.dp.toPx(), at + Offset(0f, 1.dp.toPx())); drawCircle(Color.White, k, at) }
    } }
@Composable fun Switch(on: Boolean) {
    val p = paint; val glow = if (softKeys()) rememberGlow() else null
    val x by animateFloatAsState(if (on) 1f else 0f, if (LocalStill.current) snap() else tween(170), label = "switch")
    Canvas(Modifier.size(50.dp, 30.dp)) {
        val track = lerp(if (p.dark) Color(0xFF41444B) else lerp(p.card, p.text, .24f), (glow?.to ?: p.accent).copy(alpha = 1f), x)
        // Pick whichever thumb has higher contrast against the actual, animated track.
        val light = if (glow != null && x > .5f) glow.ink != Color.White else track.luminance() > .179f
        val thumb = if (light) Color.Black else Color.White
        val ink = if (light) Color.White else Color.Black
        val half = size.height / 2
        val center = Offset(half + (size.width - size.height) * x, half)
        val radius = half - 3.dp.toPx()
        drawRoundRect(track, cornerRadius = CornerRadius(half)); if (glow != null && x > 0f) drawRoundRect(Brush.horizontalGradient(listOf(glow.from, glow.to)), cornerRadius = CornerRadius(half), alpha = x)
        drawRoundRect(p.text.copy(.38f), cornerRadius = CornerRadius(half), style = Stroke(1.dp.toPx()))
        drawCircle(thumb, radius, center)
        val pen = 2.dp.toPx()
        if (on) {
            val mid = center + Offset(-.12f, .28f) * radius
            drawLine(ink, center + Offset(-.42f, -.02f) * radius, mid, pen, StrokeCap.Round)
            drawLine(ink, mid, center + Offset(.43f, -.30f) * radius, pen, StrokeCap.Round)
        } else drawCircle(ink, radius * .32f, center, style = Stroke(pen))
    }
}
@Composable fun Busy(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { val p = paint; val still = LocalStill.current; val t = if (still) remember { mutableFloatStateOf(1f) } else rememberInfiniteTransition(label = "busy").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "busy")
    Canvas(Modifier.size(46.dp, 30.dp).semantics { contentDescription = "Loading" }) { val w = size.width / 9; for (i in 0..4) { val h = size.height * (0.28f + 0.72f * ((sin(t.value + i * 0.8f) + 1) / 2)); drawRoundRect(p.accent, Offset(i * 2 * w, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2)) } } }
/** Grey shapes where the shelves will be. */
@Composable fun Ghosts(rows: Int = 3) { val p = paint; val still = LocalStill.current; val a = if (still) remember { mutableFloatStateOf(0.7f) } else rememberInfiniteTransition(label = "ghost").animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "ghost"); val w = tile(); val s = side()
    Column(Modifier.graphicsLayer { alpha = a.value }.semantics { contentDescription = "Loading" }) { repeat(rows) { Box(Modifier.padding(start = s, top = 26.dp, bottom = 14.dp).size(170.dp, 20.dp).clip(CircleShape).background(p.high)); Row(Modifier.wrapContentWidth(Alignment.Start, true).padding(start = s), horizontalArrangement = Arrangement.spacedBy(15.dp)) { repeat(10) { Box(Modifier.size(w).clip(RoundedCornerShape(20.dp)).background(p.high)) } } } } }
@Composable fun Sorry(why: String, icon: ImageVector = Icons.Rounded.CloudOff, action: String? = AGAIN, modifier: Modifier = Modifier, again: () -> Unit = {}) = if (why == OFFLINE && action == AGAIN) Offline(modifier, again) else Column(modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(84.dp).clip(CircleShape).background(paint.high), contentAlignment = Alignment.Center) { Ic(icon, 38.dp, paint.accent) }; Spacer(Modifier.height(18.dp)); T(why, Type.item, lines = 4, align = androidx.compose.ui.text.style.TextAlign.Center, color = paint.soft, modifier = Modifier.widthIn(max = 420.dp)); if (action != null) { Spacer(Modifier.height(18.dp)); Pill(action, onClick = again) } }

/** The colours of the song behind the page, drifting slowly. */
/** A slow clock for backgrounds. It stands still with the music, and a few steps a second are enough for what moves this slowly. */
@Composable fun drift(ms: Int, to: Float, steps: Int): State<Float> { val s by LocalApp.current.player.state.collectAsState(); val v = remember { mutableFloatStateOf(0f) }
    if (s.playing && LocalAwake.current) LaunchedEffect(Unit) { var last = withFrameMillis { it }; while (true) { kotlinx.coroutines.delay(1000L / steps); withFrameMillis { now -> v.floatValue = (v.floatValue + to * (now - last).coerceAtMost(200) / ms) % to; last = now } } }
    return v }

/** Soft light has no edges: a sixteenth of the points is painted and laid over the whole place by the graphics chip, and what moves above it leaves it alone. */
@Composable fun Modifier.thrift(by: Int = 4): Modifier = if (LocalForm.current == Form.Desk) this else this.layout { m, c -> if (!c.hasBoundedWidth || !c.hasBoundedHeight) { val x = m.measure(c); return@layout layout(x.width, x.height) { x.place(0, 0) } }
    val x = m.measure(androidx.compose.ui.unit.Constraints.fixed((c.maxWidth + by - 1) / by, (c.maxHeight + by - 1) / by)); layout(c.maxWidth, c.maxHeight) { x.placeWithLayer(0, 0) { scaleX = by.toFloat(); scaleY = by.toFloat(); transformOrigin = TransformOrigin(0f, 0f) } } }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** The same for a window: the light is painted once, in small, and kept on the graphics chip. Until one of its colours changes, a frame only lays it down, however large the window is. */
fun Modifier.once(by: Int, light: DrawScope.() -> Unit): Modifier = composed { val home = LocalApp.current.platform; drawWithCache { val w = (size.width / by).toInt().coerceAtLeast(1); val h = (size.height / by).toInt().coerceAtLeast(1); val b = ImageBitmap(w, h)
    CanvasDrawScope().draw(Density(density / by, fontScale), layoutDirection, androidx.compose.ui.graphics.Canvas(b), Size(w.toFloat(), h.toFloat())) { light() }; val pic = home.settled(b); val to = IntSize(size.width.roundToInt(), size.height.roundToInt()); onDrawBehind { drawImage(pic, dstSize = to, filterQuality = FilterQuality.Low) } } }

/** A calm ground with one large soft disc of the song's colour. It stands still: what never moves costs nothing, and the glass above stays quick. */
@Composable fun Aurora(modifier: Modifier = Modifier, strength: Float = 1f, disc: Offset? = null) { val p = paint; if (p.pure) { Box(modifier.fillMaxSize().background(Color.Black)); return }; val at = disc ?: if (LocalWide.current) Offset(0.16f, 0.30f) else Offset(1.0f, 0.04f)
    val light: DrawScope.() -> Unit = { drawRect(p.ground); drawRect(Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) 0.025f else 0.35f), Color.Transparent, Color.Black.copy(if (p.dark) 0.12f else 0.045f))))
        val r = (if (size.width > size.height) size.height * 0.62f else size.width * 0.80f); val a = (if (p.dark) 0.34f else 0.42f) * strength; val c = Offset(at.x * size.width, at.y * size.height)
        drawCircle(Brush.radialGradient(0f to p.glow.copy(a), 0.45f to p.glow.copy(a * 0.72f), 0.75f to lerp(p.glow, p.second, 0.5f).copy(a * 0.25f), 1f to p.second.copy(0f), center = c, radius = r), r, c)
        // Two softer lights further back give the glass something to work with.
        val e = Offset(size.width - c.x * 0.82f, size.height * 0.80f); drawCircle(Brush.radialGradient(0f to p.second.copy(a * 0.62f), 0.5f to p.second.copy(a * 0.30f), 1f to p.second.copy(0f), center = e, radius = r * 1.05f), r * 1.05f, e); val f = Offset(size.width * 0.52f, size.height * 0.44f); drawCircle(Brush.radialGradient(0f to p.glow.copy(a * 0.24f), 1f to p.glow.copy(0f), center = f, radius = r * 0.9f), r * 0.9f, f) }
    if (LocalForm.current == Form.Desk) Box(modifier.fillMaxSize().once(3, light)) else Canvas(modifier.fillMaxSize().thrift()) { light() } }
