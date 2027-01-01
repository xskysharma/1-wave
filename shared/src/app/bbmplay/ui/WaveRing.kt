package app.bbmplay.ui

import app.bbmplay.data.tr
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.bbmplay.*
import kotlinx.coroutines.*
import kotlin.math.*

/** What the search says when it opens. The name stands here and nowhere else. */
object Hello { const val NAME = "Wave"; val WORDS get() = tr("Hi, I'm {0}", NAME); val ASKS get() = tr("What would you like to hear?"); val SAYS get() = tr("Tap me and say what you would like to hear") }

/** How the ring moves: [swell] is how far its edge leaves the circle, [turn] how far the waves have run round it, [grow] its size. It comes to rest by itself and then costs nothing. */
@Stable class Stir { val swell = Animatable(0f); val turn = Animatable(0f); val grow = Animatable(1f)
    /** [plain]: it only springs up, without waves, so that nothing has to be drawn anew. For televisions and weak devices. */
    suspend fun hello(plain: Boolean) = coroutineScope {
        launch { grow.snapTo(if (plain) 0.86f else 0.72f); grow.animateTo(1f, spring(0.40f, 230f)) }
        if (!plain) { launch { turn.snapTo(0f); turn.animateTo(1f, tween(2300, easing = LinearOutSlowInEasing)) }
            launch { swell.animateTo(1f, tween(200)); swell.animateTo(0f, tween(2000, easing = FastOutSlowInEasing)) } } } }

/** Greets once when the search opens, if the settings and the device allow it. */
@Composable internal fun rememberStir(greets: Boolean): Stir { val s = remember { Stir() }; val still = LocalStill.current; val plain = LocalForm.current == Form.Tv || LocalApp.current.light
    LaunchedEffect(greets) { if (greets && !still) { delay(90); s.hello(plain) } }; return s }

/** The sign of the search: a bright blue ring in a softer one. This blue is found nowhere else in the app. The bright ring lies on the soft one, so that it is plain to see on any ground. */
@Composable fun WaveRing(size: Dp, modifier: Modifier = Modifier, stir: Stir? = null) { val dark = paint.dark; val path = remember { Path() }
    val soft = if (dark) Color(0xFF0D5C90) else Color(0xFF9CD9F7); val from = if (dark) Color(0xFF6AD2FF) else Color(0xFF1B94EA); val to = if (dark) Color(0xFF1E9FF0) else Color(0xFF006CBF)
    Canvas(modifier.size(size).graphicsLayer { val z = stir?.grow?.value ?: 1f; scaleX = z; scaleY = z }) { val r = this.size.minDimension / 2; val c = center; val a = stir?.swell?.value ?: 0f; val t = (stir?.turn?.value ?: 0f) * 2 * PI.toFloat()
        val ring = Brush.linearGradient(listOf(from, to), Offset(c.x - r * 0.6f, c.y - r * 0.6f), Offset(c.x + r * 0.6f, c.y + r * 0.6f))
        // At rest both are circles that fill the whole sign; as they swell they draw in a little, so that no wave leaves it.
        val w = r * (1f - 0.12f * a)
        if (a < 0.004f) { drawCircle(soft, w * 0.85f, c, style = Stroke(w * 0.30f)); drawCircle(ring, w * 0.70f, c, style = Stroke(w * 0.19f)) }
        else { path.wave(c, w * 0.85f, 0.125f * a, 3, t * 1.5f); drawPath(path, soft, style = Stroke(w * 0.30f)); path.wave(c, w * 0.70f, 0.115f * a, 2, -t * 2f); drawPath(path, ring, style = Stroke(w * (0.19f + 0.04f * a))) } } }

/** A circle whose edge rises and falls [n] times, with a smaller wave on top that runs the other way. */
private fun Path.wave(c: Offset, r: Float, high: Float, n: Int, turn: Float) { rewind(); val k = 40; fun at(i: Int): Offset { val x = i * 2 * PI.toFloat() / k; val z = r * (1f + high * (0.7f * sin(n * x + turn) + 0.3f * sin((n + 1) * x - turn * 1.4f))); return Offset(c.x + cos(x) * z, c.y + sin(x) * z) }
    var p = at(0); var q = at(1); moveTo((p.x + q.x) / 2, (p.y + q.y) / 2); for (i in 2..k + 1) { p = q; q = at(i % k); quadraticTo(p.x, p.y, (p.x + q.x) / 2, (p.y + q.y) / 2) }; close() }

/** The welcome above everything else in the search, for as long as nothing is typed. It never takes the keys: one can type from the first moment. */
@Composable internal fun Welcome(stir: Stir, modifier: Modifier = Modifier, ring: Dp = 54.dp, tap: (() -> Unit)? = null) { val p = paint; val still = LocalStill.current; val plain = LocalForm.current == Form.Tv || LocalApp.current.light; val sc = rememberCoroutineScope(); val come = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (!still) { delay(150); come.animateTo(1f, tween(420, easing = LinearOutSlowInEasing)) } }
    Row(if (tap != null) modifier.tap(androidx.compose.foundation.shape.RoundedCornerShape(27.dp), sink = 0.985f, label = tr("Voice search"), onClick = tap) else modifier.pointerInput(plain) { var job: Job? = null; detectTapGestures { job?.cancel(); job = sc.launch { stir.hello(plain) } } }, verticalAlignment = Alignment.CenterVertically) {
        // A breath of its light on the glass.
        WaveRing(ring, Modifier.drawBehind { drawCircle(Brush.radialGradient(listOf(Color(0xFF2AA9F5).copy(if (p.dark) 0.30f else 0.20f), Color.Transparent), center, size.width * 1.05f), size.width * 1.05f) }, stir)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.graphicsLayer { alpha = come.value; translationX = (1f - come.value) * -14.dp.toPx() }) { T(Hello.WORDS, Type.head.copy(fontSize = 25.sp, lineHeight = 31.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.5).sp)); T(if (tap != null) Hello.SAYS else Hello.ASKS, Type.small, color = p.soft) } } }
