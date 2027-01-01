package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import kotlinx.coroutines.launch
import kotlin.math.*

/**
 * Buttons in a row or a column, with two panes of glass between them. The bright one lies on the chosen button; words and icons change their colour exactly at its edge.
 * The clear one glides to whatever the mouse, the finger or the remote is on, with a light that follows the hand.
 * A finger can also take the bright pane and carry it: where it is let go, that button is pressed.
 */
@Composable
fun Glider(count: Int, chosen: Int, modifier: Modifier = Modifier, vertical: Boolean = false, radius: Dp = 100.dp, row: Dp = 44.dp, seam: Dp = 0.dp, seamAt: Int = 0, name: (Int) -> String, onPick: (Int) -> Unit, onHold: ((Int) -> Unit)? = null, /** The chosen pane is clear glass itself, for bars of clear glass. */ glass: Boolean = false, /** How far a pane keeps from the long edges of a row, while its buttons can be touched over the whole height. */ inset: Dp = 0.dp, /** Whether a finger can carry the chosen pane. On a page that turns with a sweep it cannot, so that the sweep works here too. */ carry: Boolean = true, /** What a button shows inside the chosen pane, where it differs. */ lit: (@Composable (Int) -> Unit)? = null, item: @Composable (Int, Color) -> Unit) {
    val p = paint; val app = LocalApp.current; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val scope = rememberCoroutineScope(); val pick by rememberUpdatedState(onPick); val present by rememberUpdatedState(chosen)
    var over by remember { mutableIntStateOf(-1) }; var drag by remember { mutableStateOf<Float?>(null) }; var touch by remember { mutableStateOf(false) }; var spot by remember { mutableStateOf(Offset.Zero) }; var last by remember { mutableIntStateOf(chosen.coerceAtLeast(0)) }; if (chosen >= 0) last = chosen
    val s = rememberStretch(drag ?: last.toFloat(), drag != null); val shown = animateFloatAsState(if (chosen >= 0 || drag != null) 1f else 0f, if (still) snap() else tween(160), label = "lit"); val lift = animateFloatAsState(if (drag != null) 1f else 0f, spring(0.6f, 500f), label = "lift")
    val a = remember { Animatable(0f) }; val b = remember { Animatable(0f) }; val glow = remember { Animatable(0f) }
    LaunchedEffect(over, drag != null) { if (over >= 0 && drag == null) { val to = over.toFloat(); if (glow.value < 0.05f) { a.snapTo(to); b.snapTo(to) } else { val up = to > b.value; launch { a.animateTo(to, if (up) Springs.trail else Springs.lead) }; launch { b.animateTo(to, if (up) Springs.lead else Springs.trail) } }; launch { glow.animateTo(1f, tween(140)) } } else glow.animateTo(0f, tween(220)) }
    fun DrawScopeLike.place(v: Float): Float = if (vertical) v * row.toPx() + seam.toPx() * (v - (seamAt - 1)).coerceIn(0f, 1f) else v * size.width / count
    fun DrawScopeLike.pane(from: Float, to: Float): Rect { val u = if (vertical) row.toPx() else size.width / count; val x = place(from); val y = place(to) + u; return if (vertical) Rect(0f, x, size.width, y) else Rect(x, inset.toPx(), y, size.height - inset.toPx()) }
    val selection = if (p.dark) Color(0xFF727277).copy(.55f) else p.card.copy(.92f)
    val ink = if (glass) p.text else if (p.dark) Color.White else Color(0xFF171719); val shade = LocalInk.current?.shade
    val path = remember { Path() }; val first = remember { arrayOfNulls<FocusRequester>(1) }; val place = LocalSpot.current
    val cells = @Composable { c: Color, live: Boolean -> val one = @Composable { i: Int, m: Modifier -> val spotted = LocalSpot.current; val me = remember { FocusRequester() }; val kept = if (live && spotted != null) LocalKept.current else null; val here = kept?.here(me)
            if (live && i == chosen) SideEffect { first[0] = me }
            Box(if (!live) m else m.focusRequester(me).onFocusChanged { if (it.isFocused) { over = i; if (spotted != null) spotted.value = me } else if (over == i && !touch) over = -1 }.then(if (here != null) Modifier.listed(kept, here) else Modifier).combinedClickable(remember { MutableInteractionSource() }, null, role = Role.Tab, onLongClick = onHold?.let { h -> { h(i) } }) { if (!tv) app.platform.tick(); pick(i) }.semantics { selected = i == chosen; contentDescription = name(i) }, contentAlignment = Alignment.Center) { if (!live && lit != null) lit(i) else item(i, c) } }
        if (vertical) Column(Modifier.fillMaxWidth()) { for (i in 0 until count) { if (i == seamAt && seam > 0.dp) Spacer(Modifier.height(seam)); one(i, Modifier.fillMaxWidth().height(row)) } } else Row(Modifier.fillMaxSize()) { for (i in 0 until count) one(i, Modifier.weight(1f).fillMaxHeight()) } }
    // A remote that comes from outside lands on the chosen button, whichever lies nearer.
    Box(modifier.then(if (tv) Modifier.focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter || place != null && place.value == null) first[0]?.let { f -> runCatching { f.requestFocus() } } } }.then(if (vertical) Modifier else Modifier.lane()) else Modifier).focusGroup().pointerInput(count, vertical) { awaitPointerEventScope { var start = Offset.Zero; val slop = viewConfiguration.touchSlop
        fun main(o: Offset) = if (vertical) o.y else o.x
        fun at(o: Offset): Float { val u = if (vertical) row.toPx() else size.width.toFloat() / count; val m = main(o) - if (vertical && main(o) > seamAt * u + seam.toPx() / 2) seam.toPx() else 0f; return (m / u - 0.5f).coerceIn(0f, count - 1f) }
        while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.first(); val q = c.position; val mouse = c.type == PointerType.Mouse
            when { e.type == PointerEventType.Press -> { start = q; touch = true; spot = q; over = at(q).roundToInt() }
                c.pressed -> { spot = q; val d = q - start; if (drag == null && carry && (!vertical || mouse) && abs(main(d)) > slop && abs(main(d)) > d.getDistance() * 0.7f) app.platform.tick().also { drag = at(q) }; if (drag != null) { c.consume(); drag = at(q); val i = at(q).roundToInt(); if (i != over) { over = i; app.platform.tick() } } }
                e.type == PointerEventType.Release -> { if (drag != null) { c.consume(); val i = at(q).roundToInt(); drag = null; if (i != present) pick(i) }; touch = false; if (!mouse) over = -1 }
                e.type == PointerEventType.Exit || !mouse -> { if (!touch) over = -1 }
                else -> { spot = q; over = at(q).roundToInt() } } } } }) {
        Canvas(Modifier.matchParentSize()) { val d = DrawScopeLike(size, this); val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2)); val g = glow.value
            if (g > 0.01f) { val q = d.pane(min(a.value, b.value), max(a.value, b.value)); path.reset(); path.addRoundRect(RoundRect(q, r)); drawPath(path, p.text.copy((if (tv) 0.20f else 0.085f) * g))
                if (!tv && (spot != Offset.Zero)) clipPath(path) { val z = 84.dp.toPx(); drawCircle(Brush.radialGradient(listOf(Color.White.copy((if (p.dark) 0.26f else 0.75f) * g), Color.Transparent), spot, z), z, spot) }
                if (!tv) drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(0.30f * g), Color.White.copy(0.06f * g)), q.top, q.bottom), style = Stroke(1.dp.toPx())) }
            if (glass && shown.value > 0.01f) { val e = 2.dp.toPx() * lift.value; val q = d.pane(s.from, s.to).inflate(e); val k = CornerRadius(r.x + e); val x = shown.value; val w = 0.8.dp.toPx(); val rim = Rect(q.left + w / 2, q.top + w / 2, q.right - w / 2, q.bottom - w / 2)
                val b = shade?.value ?: if (p.dark) 0f else 1f
                drawRoundRect(lerp(Color.White.copy(0.175f), Color.Black.copy(0.105f), b), q.topLeft, q.size, k, alpha = x)
                drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(0.03f + 0.06f * lift.value), Color.Transparent), q.center, q.width * 0.6f), q.topLeft, q.size, k, alpha = x)
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(0.24f + 0.40f * b), Color.White.copy(0.08f + 0.12f * b), Color.White.copy(0.16f + 0.54f * b)), q.top, q.bottom), rim.topLeft, rim.size, k, alpha = x, style = Stroke(w)) }
            else if (shown.value > 0.01f) { val e = 2.5.dp.toPx() * lift.value; val q = d.pane(s.from, s.to).inflate(e); val k = CornerRadius(r.x + e); val x = shown.value; for (i in 3 downTo 1) { val o = i * 0.6.dp.toPx(); drawRoundRect(Color.Black.copy(0.035f * x), Offset(q.left - o, q.top - o + 1.4.dp.toPx()), Size(q.width + 2 * o, q.height + 2 * o), CornerRadius(k.x + o)) }
                drawRoundRect(selection, q.topLeft, q.size, k, alpha = x)
            drawRoundRect(p.line, q.topLeft, q.size, k, alpha = x, style = Stroke(1.dp.toPx())) } }
        // On glass the plain signs end where the pane begins, so that a filled one never lies on its own outline.
        val under = remember { Path() }
        Box(if (!glass) Modifier.matchParentSize() else Modifier.matchParentSize().drawWithContent { if (shown.value < 0.5f) return@drawWithContent drawContent(); val e = 2.dp.toPx() * lift.value; val q = DrawScopeLike(size, this).pane(s.from, s.to).inflate(e); under.reset(); under.addRoundRect(RoundRect(q, CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2) + e))); clipPath(under, ClipOp.Difference) { this@drawWithContent.drawContent() } }) { cells(p.text.copy(if (glass) 0.96f else if (p.dark) 0.82f else 0.74f), true) }
        // Repeat the labels in contrasting ink, and only where the bright pane is. While it is carried it also magnifies a little.
        Box(Modifier.matchParentSize().clearAndSetSemantics { }.focusProperties { canFocus = false }.drawWithContent { if (shown.value < 0.02f) return@drawWithContent; val e = 2.5.dp.toPx() * lift.value; val q = DrawScopeLike(size, this).pane(s.from, s.to).inflate(e); path.reset(); path.addRoundRect(RoundRect(q, CornerRadius((radius.toPx().coerceAtMost(size.minDimension / 2)) + e)))
            clipPath(path) { if (!glass) drawRoundRect(selection, q.topLeft, q.size, alpha = shown.value * 0.20f); scale(1f + 0.10f * lift.value, q.center) { this@drawWithContent.drawContent() } } }) { cells(ink, false) }
        // The remote's ring lies over all of it, in the colour of the words: on the chosen button and in a light theme it is as plain as anywhere else.
        if (tv) Canvas(Modifier.matchParentSize()) { val g = glow.value; if (g > 0.01f) { val w = 3.dp.toPx(); val q = DrawScopeLike(size, this).pane(min(a.value, b.value), max(a.value, b.value)).deflate(w / 2); drawRoundRect(p.text.copy(alpha = g), q.topLeft, q.size, CornerRadius((radius.toPx().coerceAtMost(size.minDimension / 2) - w / 2).coerceAtLeast(0f)), style = Stroke(w)) } }
    }
}
private class DrawScopeLike(val size: Size, d: Density) : Density by d
