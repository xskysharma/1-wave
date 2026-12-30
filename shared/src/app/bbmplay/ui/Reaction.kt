package app.bbmplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.bbmplay.Bbm
import app.bbmplay.Form
import app.bbmplay.data.SongReaction as Reaction
import kotlinx.coroutines.flow.collectLatest

import kotlin.math.*

/** One short reaction at a time, drawn in a small layer above the player: a kiss for a like, a smile through tears when a like is taken back or a song is disliked.
 *  No touch target or focus node, so a second press goes straight through. */
@Composable
fun ReactionOverlay(app: Bbm, modifier: Modifier = Modifier, compact: Boolean = false) {
    if (LocalStill.current || !LocalAwake.current) return
    // A weak device gets the same face, only smaller and shorter.
    val brief = app.light || LocalForm.current == Form.Tv || compact
    var shown by remember(app) { mutableStateOf<Reaction?>(null) }
    val time = remember(app) { Animatable(0f) }
    LaunchedEffect(app, brief) {
        app.library.reactions.collectLatest { reaction ->
            time.snapTo(0f)
            shown = reaction
            try { time.animateTo(REACTION_SECONDS, tween(if (brief) 1450 else 1800, easing = LinearEasing)) } finally { shown = null }
        }
    }
    val mood = shown ?: return
    val mug = remember { Mug() }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // As large as the screen has room for, and never so large that it covers the page.
        val face = if (compact) 62.dp else (minOf(maxWidth, maxHeight) * 0.44f).coerceIn(110.dp, if (brief) 140.dp else if (LocalForm.current == Form.Desk) 260.dp else 220.dp)
        // Room around the face for what flies off it, as a layer that fades cuts off what lies outside.
        Canvas(Modifier.requiredSize(face * 2.8f).graphicsLayer { alpha = 1f - ramp(time.value, 1.62f, 1.8f) }) { company(mood == Reaction.Like, time.value, mug, face.toPx() / 2f, if (compact) 0 else if (brief) 1 else 2) }
    }
}

/** How long a reaction lasts, in its own time. */
internal const val REACTION_SECONDS = 1.8f
private fun ramp(t: Float, a: Float, b: Float): Float { val k = ((t - a) / (b - a)).coerceIn(0f, 1f); return k * k * (3f - 2f * k) }
/** From 0 to 1 past the mark and back, as a spring does. */
private fun leap(t: Float) = if (t <= 0f) 0f else 1f - exp(-8.5f * t) * cos(13f * t)

/** The large face with up to two [small] ones, which come a beat later from behind it, turn towards it and do as it does. */
internal fun DrawScope.company(happy: Boolean, t: Float, m: Mug, r: Float, small: Int) {
    for (i in 0 until small) { val late = 0.15f + 0.13f * i; if (t <= late) continue
        val side = if (i == 0) 1f else -1f; val k = leap(t - late); val away = ramp(t, 1.5f, 1.75f)
        withTransform({ translate(side * r * (0.6f + (if (i == 0) 0.86f else 0.80f) * k - 0.5f * away), r * (if (i == 0) 0.62f else 0.30f)); scale(-side, 1f, center) }) { reaction(happy, t - late, m, r * if (i == 0) 0.44f else 0.33f, 3) } }
    reaction(happy, t, m, r, if (small == 2) 9 else 5)
}

/** The moment [t] of a reaction. */
internal fun DrawScope.reaction(happy: Boolean, t: Float, m: Mug, r: Float, many: Int = 9) {
    val out = ramp(t, 1.55f, 1.8f); val come = leap(t); val swing = exp(-5f * t) * cos(11f * t)
    if (happy) {
        // It leaps in laughing, winks and draws back, then throws the kiss forward and laughs again.
        val pucker = ramp(t, 0.40f, 0.54f) * (1f - ramp(t, 1.04f, 1.18f)); val lunge = ramp(t, 0.36f, 0.50f) * (1f - ramp(t, 0.50f, 0.60f)); val smack = if (t < 0.52f) 0f else exp(-5.5f * (t - 0.52f)) * sin(13f * (t - 0.52f))
        m.kiss = pucker * (1f + 0.35f * smack); m.wink = ramp(t, 0.36f, 0.48f) * (1f - ramp(t, 1.06f, 1.16f)); m.merry = 1f - ramp(t, 0.34f, 0.42f) + ramp(t, 1.06f, 1.16f); m.open = 0.62f * (1f - ramp(t, 0.34f, 0.44f)) + 0.62f * ramp(t, 1.10f, 1.24f); m.beam = m.open; m.blush = 1f
        m.roll = -26f * swing - 9f * pucker + 5f * ramp(t, 1.1f, 1.3f); m.yaw = 0.16f * pucker; m.pitch = 0f; m.sad = 0f; m.tears = 0f; m.hop = 0.5f * sin(PI.toFloat() * ramp(t, 1.10f, 1.45f)); m.wide = 1f - 0.07f * lunge + 0.05f * smack
        val z = come * (1f - 0.09f * lunge + 0.24f * smack) * (1f - 0.75f * out)
        emoji(m, Offset(center.x, center.y + r * (0.55f - 0.30f * come + 0.35f * out)), r * z.coerceAtLeast(0.001f))
        val from = Offset(center.x + r * 0.12f, center.y + r * 0.62f)
        for (i in 0 until many) { val late = 0.52f + (if (i == 0) 0f else 0.03f + 0.045f * i); val k = ((t - late) / (1.72f - late - 0.1f * (i % 3))).coerceIn(0f, 1f); if (k <= 0f || k >= 1f) continue
            val soft = 1f - (1f - k) * (1f - k) * (1f - k); val side = if (i == 0) 0.62f else ((i * 5) % 9 - 4) / 4f; val rise = if (i == 0) 1.7f else 1.0f + 1.0f * ((i * 37) % 10) / 10f
            val size = r / 50f * (if (i == 0) 1.45f else 0.50f + 0.45f * ((i * 53) % 7) / 7f) * leap(k * 1.1f) * (0.75f + 0.35f * k)
            withTransform({ translate(from.x + side * r * 1.62f * soft + sin(k * 6f + i) * r * 0.07f, from.y - rise * r * soft); rotate(side * 24f + sin(k * 7f + i) * 9f, Offset.Zero); scale(size, size, Offset.Zero) }) { glassHeart(1f - ramp(k, 0.68f, 1f)) } }
    } else {
        // A brave smile while the eyes fill and run over, two sobs, and the smile wins.
        val sob = sin(PI.toFloat() * ramp(t, 0.50f, 0.78f)) + 0.7f * sin(PI.toFloat() * ramp(t, 0.86f, 1.12f)); val brave = ramp(t, 1.10f, 1.32f)
        m.kiss = 0f; m.wink = 0f; m.merry = brave; m.open = 0.52f * brave; m.beam = 0.35f + 0.65f * brave; m.blush = 0.75f; m.sad = ramp(t, 0.10f, 0.34f); m.tears = ramp(t, 0.30f, 0.85f); m.flow = t
        m.roll = 20f * swing + 3.5f * sin(t * 9f) * (1f - brave); m.yaw = 0f; m.pitch = 0.10f * sob; m.hop = -0.35f * sob; m.wide = 1f - 0.05f * sob
        val c = Offset(center.x, center.y + r * (0.45f - 0.40f * come + 0.35f * out)); val z = come * (1f - 0.75f * out)
        emoji(m, c, r * z.coerceAtLeast(0.001f))
        for (i in 0 until (many - 3).coerceAtLeast(0)) { val s = if (i % 2 == 0) -1f else 1f; val late = 0.62f + i * 0.13f; val k = ((t - late) / 0.62f).coerceIn(0f, 1f); if (k <= 0f || k >= 1f) continue
            val size = r / 50f * (0.85f + 0.3f * ((i * 3) % 4) / 4f) * leap(k) * z
            withTransform({ translate(c.x + s * r * (0.66f + 0.62f * k), c.y + r * (0.55f - 0.75f * k + 1.55f * k * k)); rotate(-s * (52f - 44f * k), Offset.Zero); scale(size, size, Offset.Zero) }) { glassDrop(1f - ramp(k, 0.75f, 1f)) } }
    }
}
