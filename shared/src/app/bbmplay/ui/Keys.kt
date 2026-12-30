package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.launch

/** A round key of frosted glass with a body: a soft shadow below, light along the upper rim, a gleam that has gone through it at the foot. [lit] is the same key in bright glass. */
@Composable fun Modifier.gem(lit: Float = 0f): Modifier = if (paint.dark) glassKey(lit) else background(paint.key(lit), CircleShape)
/** The same key on a light page: flat, in the colour of that page. Clear glass turns grey there. */
private fun Paint.key(lit: Float) = lerp(card, text, 0.07f + 0.11f * lit)
private fun Modifier.glassKey(lit: Float): Modifier = drawBehind { val r = size.minDimension / 2; val c = center; val px = 1.dp.toPx()
    for (i in 4 downTo 1) drawCircle(Color.Black.copy(0.065f), r + i * 1.1f * px, Offset(c.x, c.y + (1.4f + i * 1.3f) * px))
    drawCircle(Brush.verticalGradient(listOf(lerp(Color.White.copy(0.26f), Color.White, lit), lerp(Color.White.copy(0.09f), Color(0xFFDCDDE6), lit)), c.y - r, c.y + r), r, c)
    drawCircle(Brush.radialGradient(0f to Color.White.copy(0.30f + 0.5f * lit), 1f to Color.Transparent, center = Offset(c.x - r * 0.25f, c.y - r * 0.75f), radius = r * 1.15f), r, c)
    drawCircle(Brush.radialGradient(0.62f to Color.Transparent, 1f to Color.Black.copy(0.16f - 0.06f * lit), center = Offset(c.x, c.y - r * 0.16f), radius = r * 1.16f), r, c)
    drawArc(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(0.34f)), c.y, c.y + r), 35f, 110f, false, Offset(c.x - r + 1.6f * px, c.y - r + 1.6f * px), Size((r - 1.6f * px) * 2, (r - 1.6f * px) * 2), style = Stroke(1.5f * px, cap = StrokeCap.Round))
    drawCircle(Brush.linearGradient(listOf(Color.White.copy(0.75f), Color.White.copy(0.10f), Color.White.copy(0.32f)), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r - 0.5f * px, c, style = Stroke(px)) }

/** Play and pause are one shape: the two bars lean together into the arrow. */
@Composable fun Morph(playing: Boolean, size: Dp, color: Color) { val k = animateFloatAsState(if (playing) 1f else 0f, if (LocalStill.current) snap() else spring(0.72f, 520f), label = "morph"); val a = remember { Path() }
    Canvas(Modifier.size(size)) { val v = k.value.coerceIn(-0.1f, 1.1f); val w = this.size.width; val soft = w * 0.09f
        fun x(play: Float, pause: Float) = (play + (pause - play) * v) * w
        // Each half: its left edge above and below, its right edge above and below.
        a.reset(); a.moveTo(x(0.25f, 0.24f), x(0.17f, 0.18f)); a.lineTo(x(0.54f, 0.37f), x(0.335f, 0.18f)); a.lineTo(x(0.54f, 0.37f), x(0.665f, 0.82f)); a.lineTo(x(0.25f, 0.24f), x(0.83f, 0.82f)); a.close()
        a.moveTo(x(0.54f, 0.63f), x(0.335f, 0.18f)); a.lineTo(x(0.83f, 0.76f), x(0.50f, 0.18f)); a.lineTo(x(0.83f, 0.76f), x(0.50f, 0.82f)); a.lineTo(x(0.54f, 0.63f), x(0.665f, 0.82f)); a.close()
        drawPath(a, color); drawPath(a, color, style = Stroke(soft, join = StrokeJoin.Round)) } }

/** Two arrows. With a press the first one takes the place of the second, and a new one follows. */
@Composable private fun Twin(next: Boolean, size: Dp, color: Color, step: State<Float>) { val p = remember { Path() }
    Canvas(Modifier.size(size).graphicsLayer { scaleX = if (next) 1f else -1f }) { val w = this.size.width; val v = step.value; val z = w * 0.40f; val y = this.size.height / 2
        fun arrow(x: Float, k: Float) { if (k < 0.03f) return; val l = z * k; val h = z * 0.62f * k; p.reset(); p.moveTo(x - l / 2, y - h); p.lineTo(x + l / 2, y); p.lineTo(x - l / 2, y + h); p.close(); val a = color.alpha * k.coerceAtMost(1f); drawPath(p, color.copy(a)); drawPath(p, color.copy(a), style = Stroke(w * 0.075f * k, join = StrokeJoin.Round)) }
        val l = w * 0.275f; val r = w * 0.715f; arrow(l - (1 - v) * w * 0.12f, v); arrow(l + (r - l) * v, 1f); arrow(r + v * w * 0.12f, 1f - v) } }

@Composable private fun Step(next: Boolean, size: Dp, glass: Boolean, go: () -> Unit) { val s = remember { Animatable(0f) }; val sc = rememberCoroutineScope(); val still = LocalStill.current
    Box(Modifier.size(size).tap(CircleShape, sink = 0.86f) { go(); if (!still) sc.launch { s.snapTo(0f); s.animateTo(1f, spring(0.78f, 380f)); s.snapTo(0f) } }.semantics { contentDescription = if (next) "Next" else "Previous" }.then(if (glass) Modifier.gem() else Modifier), contentAlignment = Alignment.Center) { Twin(next, size * if (glass) 0.50f else 0.62f, paint.text, s.asState()) } }

/** Shuffle and repeat: quiet glass, and bright when on. */
@Composable internal fun Way(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, size: Dp, glass: Boolean, spins: Boolean, go: () -> Unit) { val lit = animateFloatAsState(if (on) 1f else 0f, tween(220), label = "lit"); val turn = remember { Animatable(0f) }; val sc = rememberCoroutineScope(); val p = paint
    Box(Modifier.size(size).tap(CircleShape, sink = 0.86f) { go(); sc.launch { if (spins) { turn.snapTo(-180f); turn.animateTo(0f, spring(0.55f, 260f)) } else { turn.snapTo(-16f); turn.animateTo(0f, spring(0.3f, 420f)) } } }.semantics { contentDescription = label; selected = on }.then(if (glass) Modifier.gem(lit.value * 0.92f) else Modifier.clip(CircleShape).background(p.text.copy(0.16f * lit.value))), contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { rotationZ = turn.value }) { Ic(icon, size * if (glass) 0.44f else 0.52f, if (glass) lerp(p.text.copy(0.86f), Color(0xFF14151A), lit.value) else if (on) p.text else p.faint) } } }

@Composable fun PlayPause(size: Dp, fill: Color = paint.text, color: Color = paint.ground, focus: FocusRequester? = null, glass: Boolean = false, outlined: Boolean = false) { val app = LocalApp.current; val menu = LocalMenu.current; val s by app.player.state.collectAsState()
    Box((if (focus != null) Modifier.focusRequester(focus) else Modifier).size(size).tap(CircleShape, sink = 0.88f, grow = 1.08f, out = fill == paint.text, hold = { menu(Menu.Controls) }) { app.platform.tick(); app.player.toggle() }.semantics { contentDescription = if (s.playing) "Pause" else "Play" }.then(if (outlined) Modifier.background(paint.text.copy(.06f), CircleShape).border(1.5.dp, paint.text.copy(.75f), CircleShape) else if (glass) Modifier.gem(1f) else Modifier.clip(CircleShape).background(fill)), contentAlignment = Alignment.Center) { val c = if (outlined) paint.text else if (glass) Color(0xFF14151A) else color
        if (s.waiting && s.playing) CircularProgressIndicator(Modifier.size(size * 0.5f), c, strokeWidth = 3.dp) else Morph(s.playing, size * if (glass) 0.46f else 0.52f, c) } }

/** The keys under a song. Large, they are glass with a body of their own; small, in a bar that is glass itself, plain signs. */
@Composable fun Transport(big: Dp = 76.dp, focus: FocusRequester? = null, spread: Boolean = true) { val app = LocalApp.current; val q by app.player.queue.collectAsState(); val glass = big >= 44.dp; val gap = if (spread) 0.dp else 8.dp
    Row(Modifier.fillMaxWidth().focusGroup(), if (spread) Arrangement.SpaceBetween else Arrangement.Center, Alignment.CenterVertically) { val side = big * if (glass) 0.62f else 0.8f; val near = big * if (glass) 0.80f else 0.94f
        Way(Icons.Rounded.Shuffle, if (q.shuffled) "Shuffle is on" else "Shuffle", q.shuffled, side, glass, false) { app.player.toggleShuffle() }; Spacer(Modifier.width(gap))
        Step(false, near, glass) { app.player.previous() }; Spacer(Modifier.width(gap)); PlayPause(big, focus = focus, glass = glass, outlined = true); Spacer(Modifier.width(gap)); Step(true, near, glass) { app.player.next() }; Spacer(Modifier.width(gap))
        Way(if (q.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat: ${q.repeat.name.lowercase()}", q.repeat != Repeat.Off, side, glass, true) { app.player.cycleRepeat() } } }

/** The three faces of the player, always in sight at the top: the picture, the words, and what comes next. */
@Composable fun Faces(modifier: Modifier = Modifier) { val nav = LocalApp.current.nav; val l = listOf("cover" to "Player", "lyrics" to "Lyrics", "queue" to "Up next"); val at = when (nav.side) { "lyrics" -> 1; "queue" -> 2; else -> 0 }
    Box(modifier.widthIn(max = 390.dp).fillMaxWidth().height(48.dp)) { OnSmoke { SmokePane(words = true); Glider(3, at, Modifier.fillMaxSize().padding(3.5.dp), glass = true, name = { l[it].second }, onPick = { nav.side = l[it].first }) { i, c -> T(l[i].second, Type.small.copy(fontSize = 13.sp, fontWeight = if (i == at) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium), color = c) } } } }

@Composable internal fun Modifier.playerGlass(): Modifier = if (!paint.dark) this else shadow(9.dp, CircleShape, clip = false)
    .clip(CircleShape)
    .background(Color.Black.copy(.24f))
    .background(Brush.verticalGradient(listOf(Color.White.copy(.21f), Color.White.copy(.075f), Color.White.copy(.12f))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.46f), Color.White.copy(.08f), Color.White.copy(.19f))), CircleShape)
