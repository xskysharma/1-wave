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
fun Glider(count: Int, chosen: Int, modifier: Modifier = Modifier, vertical: Boolean = false, radius: Dp = 100.dp, row: Dp = 44.dp, seam: Dp = 0.dp, seamAt: Int = 0, name: (Int) -> String, onPick: (Int) -> Unit, onHold: ((Int) -> Unit)? = null, item: @Composable (Int, Color) -> Unit) {
    val p = paint; val app = LocalApp.current; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val scope = rememberCoroutineScope(); val pick by rememberUpdatedState(onPick); val present by rememberUpdatedState(chosen)
    var over by remember { mutableIntStateOf(-1) }; var drag by remember { mutableStateOf<Float?>(null) }; var touch by remember { mutableStateOf(false) }; var spot by remember { mutableStateOf(Offset.Zero) }; var last by remember { mutableIntStateOf(chosen.coerceAtLeast(0)) }; if (chosen >= 0) last = chosen
    val s = rememberStretch(drag ?: last.toFloat()); val lit = animateFloatAsState(if (chosen >= 0 || drag != null) 1f else 0f, if (still) snap() else tween(160), label = "lit"); val lift = animateFloatAsState(if (drag != null) 1f else 0f, spring(0.6f, 500f), label = "lift")
    val a = remember { Animatable(0f) }; val b = remember { Animatable(0f) }; val glow = remember { Animatable(0f) }
    LaunchedEffect(over, drag != null) { if (over >= 0 && drag == null) { val to = over.toFloat(); if (glow.value < 0.05f) { a.snapTo(to); b.snapTo(to) } else { val up = to > b.value; launch { a.animateTo(to, if (up) Springs.trail else Springs.lead) }; launch { b.animateTo(to, if (up) Springs.lead else Springs.trail) } }; launch { glow.animateTo(1f, tween(140)) } } else glow.animateTo(0f, tween(220)) }
    fun DrawScopeLike.place(v: Float): Float = if (vertical) v * row.toPx() + seam.toPx() * (v - (seamAt - 1)).coerceIn(0f, 1f) else v * size.width / count
    fun DrawScopeLike.pane(from: Float, to: Float): Rect { val u = if (vertical) row.toPx() else size.width / count; val x = place(from); val y = place(to) + u; return if (vertical) Rect(0f, x, size.width, y) else Rect(x, 0f, y, size.height) }
    val dark = Color(0xFF131418); val path = remember { Path() }
    val cells = @Composable { c: Color, live: Boolean -> val one = @Composable { i: Int, m: Modifier -> val spotted = LocalSpot.current; val me = remember { FocusRequester() }
            Box(if (!live) m else m.focusRequester(me).onFocusChanged { if (it.isFocused) { over = i; if (spotted != null) spotted.value = me } else if (over == i && !touch) over = -1 }.combinedClickable(remember { MutableInteractionSource() }, null, role = Role.Tab, onLongClick = onHold?.let { h -> { h(i) } }) { if (!tv) app.platform.tick(); pick(i) }.semantics { selected = i == chosen; contentDescription = name(i) }, contentAlignment = Alignment.Center) { item(i, c) } }
        if (vertical) Column(Modifier.fillMaxWidth()) { for (i in 0 until count) { if (i == seamAt && seam > 0.dp) Spacer(Modifier.height(seam)); one(i, Modifier.fillMaxWidth().height(row)) } } else Row(Modifier.fillMaxSize()) { for (i in 0 until count) one(i, Modifier.weight(1f).fillMaxHeight()) } }
    Box(modifier.focusGroup().pointerInput(count, vertical) { awaitPointerEventScope { var start = Offset.Zero; val slop = viewConfiguration.touchSlop
        fun main(o: Offset) = if (vertical) o.y else o.x
        fun at(o: Offset): Float { val u = if (vertical) row.toPx() else size.width.toFloat() / count; val m = main(o) - if (vertical && main(o) > seamAt * u + seam.toPx() / 2) seam.toPx() else 0f; return (m / u - 0.5f).coerceIn(0f, count - 1f) }
        while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.first(); val q = c.position; val mouse = c.type == PointerType.Mouse
            when { e.type == PointerEventType.Press -> { start = q; touch = true; spot = q; over = at(q).roundToInt() }
                c.pressed -> { spot = q; val d = q - start; if (drag == null && (!vertical || mouse) && abs(main(d)) > slop && abs(main(d)) > d.getDistance() * 0.7f) app.platform.tick().also { drag = at(q) }; if (drag != null) { c.consume(); drag = at(q); val i = at(q).roundToInt(); if (i != over) { over = i; app.platform.tick() } } }
                e.type == PointerEventType.Release -> { if (drag != null) { c.consume(); val i = at(q).roundToInt(); drag = null; if (i != present) pick(i) }; touch = false; if (!mouse) over = -1 }
                e.type == PointerEventType.Exit || !mouse -> { if (!touch) over = -1 }
                else -> { spot = q; over = at(q).roundToInt() } } } } }) {
        Canvas(Modifier.matchParentSize()) { val d = DrawScopeLike(size, this); val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2)); val g = glow.value
            if (g > 0.01f) { val q = d.pane(min(a.value, b.value), max(a.value, b.value)); path.reset(); path.addRoundRect(RoundRect(q, r)); drawPath(path, p.text.copy((if (tv) 0.20f else 0.085f) * g))
                if (!tv && (spot != Offset.Zero)) clipPath(path) { val z = 84.dp.toPx(); drawCircle(Brush.radialGradient(listOf(Color.White.copy((if (p.dark) 0.26f else 0.75f) * g), Color.Transparent), spot, z), z, spot) }
                drawPath(path, Brush.verticalGradient(listOf(Color.White.copy((if (tv) 0.9f else 0.30f) * g), Color.White.copy((if (tv) 0.7f else 0.06f) * g)), q.top, q.bottom), style = Stroke((if (tv) 2 else 1).dp.toPx())) }
            if (lit.value > 0.01f) { val e = 2.5.dp.toPx() * lift.value; val q = d.pane(s.from, s.to).inflate(e); val k = CornerRadius(r.x + e); val x = lit.value; for (i in 3 downTo 1) drawRoundRect(Color.Black.copy((if (p.dark) 0.11f else 0.055f) * x), Offset(q.left, q.top + i * 1.25.dp.toPx()), q.size, k)
                drawRoundRect(Brush.verticalGradient(listOf(Color.White, if (p.dark) Color(0xFFE6E8F0) else Color(0xFFF7F8FB)), q.top, q.bottom), q.topLeft, q.size, k, alpha = x)
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(0.95f * x), Color.Transparent), q.top, q.top + q.height * 0.45f), q.topLeft, q.size, k)
                drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(0.95f * x), Color.White.copy(0.25f * x), Color.White.copy(0.75f * x)), q.topLeft, q.bottomRight), q.topLeft, q.size, k, style = Stroke(1.dp.toPx())) } }
        cells(p.text.copy(if (p.dark) 0.82f else 0.74f), true)
        // The same words once more, dark, and only where the bright pane is. While it is carried it also magnifies a little.
        Box(Modifier.matchParentSize().clearAndSetSemantics { }.focusProperties { canFocus = false }.drawWithContent { if (lit.value < 0.02f) return@drawWithContent; val e = 2.5.dp.toPx() * lift.value; val q = DrawScopeLike(size, this).pane(s.from, s.to).inflate(e); path.reset(); path.addRoundRect(RoundRect(q, CornerRadius((radius.toPx().coerceAtMost(size.minDimension / 2)) + e)))
            clipPath(path) { drawRoundRect(Color.White, q.topLeft, q.size, alpha = lit.value); scale(1f + 0.10f * lift.value, q.center) { this@drawWithContent.drawContent() } } }) { cells(dark, false) }
    }
}
private class DrawScopeLike(val size: Size, d: Density) : Density by d
