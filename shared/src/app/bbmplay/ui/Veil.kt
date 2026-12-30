package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import kotlin.math.*

/** A picture in so few points that nothing printed on it is left, only its colours. */
private fun melted(b: ImageBitmap, n: Int = 7): ImageBitmap { val m = b.toPixelMap(); val out = ImageBitmap(n, n); val c = Canvas(out); val p = androidx.compose.ui.graphics.Paint()
    for (y in 0 until n) for (x in 0 until n) { var r = 0f; var g = 0f; var l = 0f; var k = 0
        for (j in y * m.height / n until (y + 1) * m.height / n) for (i in x * m.width / n until (x + 1) * m.width / n) { val q = m[i, j]; r += q.red; g += q.green; l += q.blue; k++ }
        p.color = Color(r / k, g / k, l / k); c.drawRect(Rect(x.toFloat(), y.toFloat(), x + 1f, y + 1f), p) }
    return out }

/**
 * Laid over a cover that carries words: from [from] downwards the cover melts into its own colours, darkened, so that what is printed on it never stands behind the words.
 * The melted picture is a handful of points stretched by the graphics chip, no blur, so that an old television draws it as well.
 */
@Composable internal fun CoverVeil(art: String?, shape: Shape, from: Float) { val app = LocalApp.current; val tiny = rememberTones(art)?.tiny; val soft = remember(tiny) { tiny?.let { melted(it) } }
    Spacer(Modifier.fillMaxSize().clip(shape).drawWithCache { val h = size.height; val side = max(size.width, h).roundToInt(); val at = IntOffset(((size.width - side) / 2).roundToInt(), ((h - side) / 2).roundToInt())
        val mask = Brush.verticalGradient(0f to Color.Transparent, (from - 0.10f) to Color.Transparent, (from + 0.10f) to Color.Black, 1f to Color.Black); val shade = Brush.verticalGradient(0f to Color.Transparent, (from - 0.18f) to Color.Transparent, (from + 0.14f) to Color.Black.copy(if (soft == null) .66f else .56f), 1f to Color.Black.copy(if (soft == null) .92f else .74f))
        if (soft == null) onDrawBehind { drawRect(shade) } else {
            // All of it goes into one small picture that is drawn out over the cover: nothing in it is finer than its points, and the chip lays one pane over the cover, not three.
            val w = 48; val n = 96; val scope = this; val pane = ImageBitmap(w, n).also { b -> CanvasDrawScope().draw(scope, scope.layoutDirection, Canvas(b), Size(w.toFloat(), n.toFloat())) {
                val kx = w / scope.size.width.coerceAtLeast(1f); val ky = n / scope.size.height.coerceAtLeast(1f); drawImage(soft, dstOffset = IntOffset((at.x * kx).roundToInt(), (at.y * ky).roundToInt()), dstSize = IntSize((side * kx).roundToInt(), (side * ky).roundToInt()), filterQuality = FilterQuality.High); drawRect(mask, blendMode = BlendMode.DstIn); drawRect(shade) } }.let(app.platform::settled)
            val whole = IntSize(size.width.roundToInt(), size.height.roundToInt()); onDrawBehind { drawImage(pane, dstSize = whole, filterQuality = FilterQuality.Low) } } }) }
