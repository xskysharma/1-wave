package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.focus.*
import kotlinx.coroutines.flow.*
import kotlin.math.*
import app.bbmplay.data.Track

/**
 * The raised keys and cards of the app: soft shapes that stand a little out of the page, and one kind that glows.
 * They are drawn from plain fills, once per size, with no blur. Where drawing has to be cheap they cast no shade, and televisions keep their flat ones.
 */
@Composable internal fun softKeys(): Boolean = LocalForm.current != Form.Tv

/** The colours of the glowing key and of the time that has passed: [from] is the cooler end, [to] the brighter one, [ink] what is written on them. */
@Immutable data class Glow(val from: Color, val to: Color, val ink: Color)

private fun hsv(c: Color): FloatArray { val hi = max(c.red, max(c.green, c.blue)); val lo = min(c.red, min(c.green, c.blue)); val d = hi - lo
    val h = if (d < 0.001f) 0f else when (hi) { c.red -> 60 * (c.green - c.blue) / d; c.green -> 60 * ((c.blue - c.red) / d + 2); else -> 60 * ((c.red - c.green) / d + 4) }
    return floatArrayOf((h + 360) % 360, if (hi < 0.001f) 0f else d / hi, hi) }

/** A lively pair made of one colour: the second leans towards purple, as evening light does. A grey one gives pink and purple. Both ends stand out from [ground] and carry their ink. */
internal fun glowOf(base: Color, ground: Color, /** How clearly white has to stand on it: words need more than a sign. */ clear: Float = 3.2f): Glow {
    val c = hsv(base); val grey = c[1] < 0.16f || c[2] < 0.10f; val h = if (grey) 336f else c[0]
    val away = ((285f - h + 540f) % 360f) - 180f; val lean = (h + if (abs(away) < 15f) 45f else sign(away) * min(42f, abs(away)) + 360f + 360f) % 360f
    val s = if (grey) 0.74f else c[1].coerceIn(0.62f, 0.86f); val yellow = h in 36f..75f
    fun tone(hue: Float, bright: Float): Color { var v = bright; var x = Color.hsv(hue, s, v); if (!yellow) while (contrast(Color.White, x) < clear && v > 0.45f) { v -= 0.02f; x = Color.hsv(hue, s, v) }; return readable(x, ground, 3f) }
    val to = tone(h, 0.96f); val from = tone(if (yellow) 24f else lean, 0.80f); val white = min(contrast(Color.White, to), contrast(Color.White, from)); val black = min(contrast(Color.Black, to), contrast(Color.Black, from))
    return Glow(from, to, if (white >= 3f || white >= black) Color.White else Color(0xFF14110F))
}

/** Whether plain round keys stand out here too: at the head of a page they do, in the rows of a list they stay quiet signs. */
internal val LocalStands = compositionLocalOf { false }
@Composable internal fun Stands(content: @Composable () -> Unit) = CompositionLocalProvider(LocalStands provides true, content = content)

/** In the accent the listener chose. Without a choice it is pink and purple, and in black and white it is neither. */
@Composable internal fun rememberGlow(words: Boolean = false): Glow { val p = paint; val saved = LocalApp.current.library.data.collectAsState().value.settings.accent; return remember(saved, p.card, p.text, p.ground, words) { glowFor(saved, p, words) } }
/** The same for what is not drawn with Compose, such as a widget. */
fun glowFor(saved: Long?, p: Paint, words: Boolean = false): Glow { val ground = if (p.dark) lerp(p.card.copy(alpha = 1f), Color.White, 0.04f) else p.card.copy(alpha = 1f)
    return if (saved == MONO) Glow(lerp(p.text, p.ground, 0.28f), p.text, if (p.dark) Color.Black else Color.White) else glowOf(Color(accentOf(saved)?.key ?: 0xFFFF4A98), ground, if (words) 4.5f else 3.2f) }

/** What a raised key is made of, on this page. */
private class Clay(val top: Color, val bottom: Color, val shade: Color, val shine: Color, val rim: Brush)
private fun clay(p: Paint) = if (p.dark) Clay(Color(0xFF3A3C44), Color(0xFF1D1E23), Color.Black.copy(0.62f), Color.White.copy(0.10f), Brush.verticalGradient(listOf(Color.White.copy(0.34f), Color.White.copy(0.10f), Color.White.copy(0.05f))))
    else Clay(lerp(p.card, Color.White, 0.8f), lerp(p.card, p.text, 0.10f), lerp(p.soft, p.text, 0.3f).copy(0.27f), Color.White, Brush.verticalGradient(listOf(p.text.copy(0.10f), p.text.copy(0.26f))))

/** A sign on a raised key: in the colour it was asked for where that can be seen on both ends of the key, and otherwise in the page's own. */
internal fun keyInk(c: Color, p: Paint): Color { val k = clay(p); return if (listOf(k.top, k.bottom).all { val g = it.copy(alpha = 1f); contrast(c.compositeOver(g), g) >= 3f }) c else p.text }

/** A soft edge without blur: thin rings laid over each other, each a little wider and all of them faint. */
private fun DrawScope.halo(color: Color, wide: Float, move: Offset, inset: Float = 0f, round: Float = size.minDimension / 2) { val n = if (size.minDimension < 46.dp.toPx() || inset < 0f) 5 else 9; val a = 1f - (1f - color.alpha).pow(1.6f / n)
    for (i in n downTo 1) { val e = wide * i / n; val z = Size(size.width + 2 * e, size.height + 2 * e); drawRoundRect(color.copy(alpha = a * (1f - 0.75f * i / n)), Offset(move.x - e, move.y - e), z, CornerRadius(round + e)) } }

/** Stands out of the page: light from above left, shade below right. */
@Composable internal fun Modifier.raised(): Modifier { val p = paint; val flat = LocalApp.current.light; val c = remember(p) { clay(p) }
    return drawWithCache { val body = Brush.linearGradient(listOf(c.top, c.bottom), Offset(size.width / 2 - size.height / 2, 0f), Offset(size.width / 2 + size.height / 2, size.height)); val d = min(size.minDimension, 60.dp.toPx()); val w = 1.dp.toPx(); val r = CornerRadius(size.minDimension / 2)
        onDrawBehind { if (!flat) { halo(c.shine, d * 0.10f, Offset(-d * 0.035f, -d * 0.045f)); halo(c.shade, d * 0.24f, Offset(d * 0.05f, d * 0.11f)) }
            drawRoundRect(body, cornerRadius = r); drawRoundRect(c.rim, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r.x - w / 2), style = Stroke(w)) } } }

/** The key that glows, in a raised ring of its own. Long ones hold a word, and have no ring. */
@Composable internal fun Modifier.glowing(g: Glow, bare: Boolean = false): Modifier { val p = paint; val flat = LocalApp.current.light; val c = remember(p) { clay(p) }
    return drawWithCache { val d = size.minDimension; val ring = if (bare) 0f else d * 0.045f; val w = 1.dp.toPx(); val body = Brush.linearGradient(listOf(g.from, g.to), Offset(size.width * 0.15f, d * 0.05f), Offset(size.width * 0.75f, d * 0.95f)); val shine = Brush.verticalGradient(0f to Color.White.copy(if (bare) 0.10f else 0.22f), 0.6f to Color.Transparent); val rim = Brush.verticalGradient(listOf(Color.White.copy(0.50f), Color.White.copy(0.08f)))
        fun DrawScope.pane(b: Brush, e: Float, style: DrawStyle = Fill) = drawRoundRect(b, Offset(e, e), Size(size.width - 2 * e, size.height - 2 * e), CornerRadius(d / 2 - e), style = style)
        onDrawBehind { if (!flat) { halo(g.to.copy(if (p.dark) 0.50f else 0.42f), min(d, 80.dp.toPx()) * 0.22f, Offset(0f, d * 0.05f)); halo(c.shade, d * 0.12f, Offset(d * 0.02f, d * 0.06f)) }
            if (!bare) { pane(Brush.verticalGradient(listOf(c.top, c.bottom)), 0f); pane(c.rim, w / 2, Stroke(w)) }; pane(body, ring); if (!flat) pane(shine, ring); pane(rim, ring + w / 2, Stroke(w)) } } }

/** A card that stands out of the page: light on its upper edge, shade beneath. [on]: it holds what plays, and takes a breath of the glow. */
@Composable internal fun Modifier.softCard(shape: Shape, on: Boolean = false): Modifier { val p = paint; if (LocalForm.current == Form.Tv) return clip(shape).background(p.card).border(1.dp, p.edge, shape)
    val flat = LocalApp.current.light; val g = if (on) rememberGlow() else null; val card = p.card
    val top = (if (p.dark) lerp(card, Color.White, 0.055f) else lerp(card, Color.White, 0.6f)).let { if (g != null) lerp(it, g.to, if (p.dark) 0.20f else 0.13f) else it }; val low = (if (p.dark) card else lerp(card, p.text, 0.025f)).let { if (g != null) lerp(it, g.from, if (p.dark) 0.16f else 0.09f) else it }
    val shade = if (p.dark) Color.Black.copy(0.55f) else p.text.copy(0.16f); val edge = if (g != null) g.to.copy(0.75f) else p.edge
    return drawWithCache { val o = shape.createOutline(size, layoutDirection, this); val round = (o as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f; val reach = 7.dp.toPx(); val down = 3.dp.toPx()
        onDrawBehind { if (!flat) halo(shade, reach, Offset(0f, down), -1f, round) } }.clip(shape).background(Brush.verticalGradient(listOf(top, low))).border(1.dp, if (p.dark && g == null) Brush.verticalGradient(listOf(lerp(edge, Color.White, 0.22f), edge)) else SolidColor(edge), shape) }

/** The knob of the timeline. */
internal fun DrawScope.knob(p: Paint, at: Offset, r: Float, flat: Boolean) { val top = if (p.dark) Color(0xFF6A6D78) else Color.White; val bottom = if (p.dark) Color(0xFF2A2C32) else lerp(p.card, p.text, 0.12f)
    if (!flat) for (i in 4 downTo 1) drawCircle(Color.Black.copy(if (p.dark) 0.14f else 0.055f), r + r * 0.16f * i, at + Offset(r * 0.06f, r * 0.20f))
    drawCircle(Brush.verticalGradient(listOf(top, bottom), at.y - r, at.y + r), r, at); drawCircle(if (p.dark) Color.White.copy(0.55f) else p.text.copy(0.42f), r - 0.5.dp.toPx(), at, style = Stroke(1.dp.toPx())) }

/** A raised round key. */
@Composable internal fun SoftB(i: ImageVector, label: String, size: Dp, icon: Dp = size * 0.46f, onClick: () -> Unit) =
    Box(Modifier.size(size).tap(CircleShape, sink = 0.90f, onClick = onClick).semantics { contentDescription = label }.raised(), contentAlignment = Alignment.Center) { Ic(i, icon) }

/** Play and pause of the song, glowing. */
@Composable internal fun GlowPlay(size: Dp, focus: FocusRequester? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val s by app.player.state.collectAsState(); val g = rememberGlow()
    Box((if (focus != null) Modifier.focusRequester(focus) else Modifier).size(size).tap(CircleShape, sink = 0.90f, hold = { menu(Menu.Controls) }) { app.platform.tick(); app.player.toggle() }.semantics { contentDescription = if (s.playing) "Pause" else "Play" }.glowing(g), contentAlignment = Alignment.Center) {
        if (s.waiting && s.playing) CircularProgressIndicator(Modifier.size(size * 0.46f), g.ink, strokeWidth = 3.dp) else Morph(s.playing, size * 0.46f, g.ink) } }

/** The key at the end of a song's row: raised, and glowing on the song that is on. */
@Composable internal fun RowPlay(t: Track, now: Boolean, play: () -> Unit) { val app = LocalApp.current
    // A touch of the row may open the player as well. This key only plays, and leaves the list in sight.
    if (!now) SoftB(Icons.Rounded.PlayArrow, "Play ${t.title}", 40.dp, 20.dp) { val nav = app.nav; val was = nav.open; val spot = nav.spot; play(); if (!was) nav.open = false; nav.spot = spot }
    else { val on by remember { app.player.state.map { it.playing }.distinctUntilChanged() }.collectAsState(app.player.state.value.playing); val g = rememberGlow()
        Box(Modifier.size(40.dp).tap(CircleShape, sink = 0.90f) { app.platform.tick(); app.player.toggle() }.semantics { contentDescription = if (on) "Pause ${t.title}" else "Play ${t.title}" }.glowing(g), contentAlignment = Alignment.Center) { Morph(on, 18.dp, g.ink) } } }
