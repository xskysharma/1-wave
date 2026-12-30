package app.bbmplay.ui

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

/** What stands with the face: each part of the day has its own. */
internal enum class Prop { None, Sun, Shades, Headphones, Moon }

/** Everything about one moment of the glossy face, all of it plain numbers, so that a greeting, a kiss and a tear are the same face and any moment can be put in a picture. */
internal class Mug {
    var yaw = 0f; var pitch = 0f; var roll = 0f; var wide = 1f; var hop = 0f
    /** 0 awake, 1 eyes closed downwards. */ var lid = 0f
    /** 1: both eyes laugh as arches. */ var merry = 0f
    /** 1: the eye on the right winks. */ var wink = 0f
    var open = 0f; var beam = 0f; var tongue = 0f; var wag = 0f; var kiss = 0f; var blush = 0f
    /** The brows go up on the inside, and the eyes fill. */ var sad = 0f
    /** How far the tears have run, 0 to 1, and the time that makes them flow. */ var tears = 0f; var flow = 0f
    var prop = Prop.None; /** 0: not there yet, 1: in its place. */ var gear = 0f; /** 1: the sunglasses are pushed up. */ var lift = 0f; /** Light passing over the lenses. */ var glint = 0f
    var turn = 0f
}

private fun rgb(c: Long, a: Float = 1f) = Color(c).copy(alpha = a)
// The face is drawn on a ball of radius 50 around the origin. Paints and fixed shapes are made once.
private val skin = Brush.radialGradient(0f to rgb(0xFFFFF29A), 0.26f to rgb(0xFFFFE14D), 0.56f to rgb(0xFFFFBE2E), 0.80f to rgb(0xFFFF9A3C), 1f to rgb(0xFFFF7468), center = Offset(15f, -27f), radius = 101f)
private val rosyFoot = Brush.radialGradient(0.80f to rgb(0xFFFF4FA3, 0f), 0.93f to rgb(0xFFFF5AA6, 0.50f), 1f to rgb(0xFFFF9BD0, 0.95f), center = Offset(-3f, -17f), radius = 67.5f)
private val crown = Brush.radialGradient(0.86f to rgb(0xFFFFFFFF, 0f), 1f to rgb(0xFFFFFFFF, 0.70f), center = Offset(5f, 14f), radius = 65f)
private val gloss = Brush.verticalGradient(0f to rgb(0xFFFFFFFF, 0.92f), 1f to rgb(0xFFFFFFFF, 0.04f), startY = -8f, endY = 9f)
private val dark = Brush.verticalGradient(listOf(rgb(0xFF5A3350), rgb(0xFF2C1430)), -30f, 34f)
private val cheek = Brush.radialGradient(listOf(rgb(0xFFFF4F6E, 0.75f), rgb(0xFFFF5A6E, 0f)), Offset.Zero, 13f)
private val white = Brush.verticalGradient(listOf(rgb(0xFFE7DCEB), rgb(0xFFFFFFFF), rgb(0xFFFFFFFF)), -13f, 13f)
private val pupil = Brush.verticalGradient(listOf(rgb(0xFF24101F), rgb(0xFF3A1C2C), rgb(0xFF8A4A3A)), -9f, 11f)
private val mouth = Brush.verticalGradient(listOf(rgb(0xFF5B0E63), rgb(0xFFB0127A), rgb(0xFFE0218A)), 6f, 40f)
private val pink = Brush.verticalGradient(listOf(rgb(0xFFE23A78), rgb(0xFFFF7FA8), rgb(0xFFFFA9C2)), 0f, 26f)
private val ruby = Brush.radialGradient(0f to rgb(0xFFFF9CB8), 0.35f to rgb(0xFFFF4679), 0.75f to rgb(0xFFEE1560), 1f to rgb(0xFFB00A5E), center = Offset(-4f, -5f), radius = 18f)
private val water = Brush.verticalGradient(listOf(rgb(0xFF9BE4FF), rgb(0xFF3FA8FF), rgb(0xFF2A6BFF)), -7f, 9f)
private val violet = Brush.verticalGradient(listOf(rgb(0xFFB69BFF), rgb(0xFF7C4DFF), rgb(0xFF4A22C9)), -16f, 16f)
private val lens = Brush.verticalGradient(listOf(rgb(0xFF1B0F3F), rgb(0xFF4A1F8F), rgb(0xFFB03AA8)), -12f, 15f)
private val sun = Brush.radialGradient(0f to rgb(0xFFFFF6B0), 0.45f to rgb(0xFFFFC93A), 1f to rgb(0xFFFF7A2F), center = Offset(-4f, -6f), radius = 21f)
private val moon = Brush.linearGradient(listOf(rgb(0xFFFFE680), rgb(0xFFFFBC3A), rgb(0xFFFF8330)), Offset(-12f, -14f), Offset(10f, 16f))
private val sleepBlue = Brush.verticalGradient(listOf(rgb(0xFF8FE0FF), rgb(0xFF3D7BFF)), -6f, 6f)
private val shade = Brush.radialGradient(listOf(rgb(0xFF000000, 0.32f), rgb(0xFF000000, 0f)), Offset.Zero, 44f)

private val heart = Path().apply { moveTo(0f, 10f); cubicTo(-4f, 7f, -13f, 1.5f, -13f, -4.5f); cubicTo(-13f, -9.5f, -9.5f, -12f, -6.3f, -12f); cubicTo(-3.4f, -12f, -1.2f, -10.4f, 0f, -8.2f); cubicTo(1.2f, -10.4f, 3.4f, -12f, 6.3f, -12f); cubicTo(9.5f, -12f, 13f, -9.5f, 13f, -4.5f); cubicTo(13f, 1.5f, 4f, 7f, 0f, 10f); close() }
private val drop = Path().apply { moveTo(0f, -9f); cubicTo(-1.6f, -4.5f, -6f, -1f, -6f, 3.4f); cubicTo(-6f, 11.2f, 6f, 11.2f, 6f, 3.4f); cubicTo(6f, -1f, 1.6f, -4.5f, 0f, -9f); close() }
private val crescent = Path().apply { moveTo(3f, -16f); cubicTo(-9f, -16f, -16f, -8f, -16f, 1f); cubicTo(-16f, 10f, -8f, 17f, 1f, 17f); cubicTo(8f, 17f, 13f, 13.5f, 15.4f, 8.5f); cubicTo(16f, 7f, 14.8f, 6.2f, 13.4f, 6.8f); cubicTo(3.5f, 10f, -5f, 1f, -1.2f, -8.6f); cubicTo(0.4f, -11.6f, 2.6f, -12.8f, 4.4f, -13.6f); cubicTo(5.8f, -14.4f, 5.2f, -16f, 3f, -16f); close() }
private val zed = Path().apply { moveTo(-4.4f, -5f); lineTo(4.2f, -5f); lineTo(-4.2f, 5f); lineTo(4.6f, 5f) }
private val lips = Path().apply { moveTo(-3.5f, -11f); cubicTo(7.5f, -12f, 8.5f, -1f, -1f, 0f); cubicTo(8.5f, 1f, 7.5f, 12f, -3.5f, 11f) }
private fun line(w: Float) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val thick = line(6.6f); private val brow = line(4.6f); private val shine = line(1.7f); private val zLine = line(3.6f); private val lipLine = line(6.8f)

private val LENSES = floatArrayOf(-43f, 5f)
private inline fun DrawScope.on(x: Float, y: Float, turn: Float = 0f, sx: Float = 1f, sy: Float = sx, f: DrawScope.() -> Unit) = withTransform({ translate(x, y); if (turn != 0f) rotate(turn, Offset.Zero); if (sx != 1f || sy != 1f) scale(sx, sy, Offset.Zero) }) { f() }

/** A soft round bar, as the features of the face are: it throws a little warm shade on the skin and catches light along the top. */
private fun DrawScope.bar(p: Path, s: Stroke, a: Float = 1f) {
    translate(0f, 1.9f) { drawPath(p, rgb(0xFFB8430F, 0.34f), alpha = a, style = s) }
    drawPath(p, dark, alpha = a, style = s)
    translate(-0.2f, -s.width * 0.20f) { drawPath(p, rgb(0xFFFFFFFF, 0.24f), alpha = a, style = shine) }
}

/** A heart like blown glass, about 26 wide. */
internal fun DrawScope.glassHeart(a: Float = 1f) {
    translate(0f, 1.6f) { drawPath(heart, rgb(0xFF7A0A3A, 0.22f), alpha = a) }
    drawPath(heart, ruby, alpha = a)
    on(-6.6f, -7f, -34f) { drawOval(Color.White, Offset(-3f, -1.7f), Size(6f, 3.4f), alpha = 0.85f * a) }
    drawCircle(Color.White, 1f, Offset(-10f, -2.2f), alpha = 0.6f * a)
}

internal fun DrawScope.glassDrop(a: Float = 1f) { drawPath(drop, water, alpha = a); drawOval(Color.White, Offset(-3.6f, 1f), Size(2.6f, 4.6f), alpha = 0.85f * a); drawCircle(Color.White, 0.9f, Offset(2.6f, 5.4f), alpha = 0.55f * a) }

/** The glossy face at [c], its ball [r] in radius. */
internal fun DrawScope.emoji(m: Mug, c: Offset, r: Float) = on(c.x, c.y, 0f, r / 50f) {
    on(0f, 51f + 1f, 0f, 1f - 0.25f * m.hop.coerceIn(0f, 1f), 0.20f) { drawCircle(shade, 44f, Offset.Zero) }
    withTransform({ scale(2f - m.wide, m.wide, Offset(0f, 50f)); rotate(m.roll, Offset(0f, 25f)); translate(0f, -7f * m.hop) }) {
        behind(m)
        drawCircle(skin, 50f, Offset.Zero); drawCircle(rosyFoot, 50f, Offset.Zero); drawCircle(crown, 50f, Offset.Zero)
        on(-23f - 5f * m.yaw, -35f - 3f * m.pitch, -33f) { drawOval(gloss, Offset(-14f, -7f), Size(28f, 14f)) }
        on(-39.5f - 3f * m.yaw, -18f, -62f) { drawOval(Color.White, Offset(-3.2f, -1.9f), Size(6.4f, 3.8f), alpha = 0.6f) }
        // A place on the ball, turned with the head.
        fun x(u: Float, v: Float) = 50f * sin(u + m.yaw) * cos(v + m.pitch)
        fun y(v: Float) = 50f * sin(v + m.pitch)
        if (m.blush > 0f) for (s in -1..1 step 2) on(x(s * 0.68f, 0.18f), y(0.18f), 0f, 1f, 0.82f) { drawCircle(cheek, 13f, Offset.Zero, alpha = m.blush.coerceIn(0f, 1f)) }
        for (s in -1..1 step 2) eye(m, s, x(s * 0.39f, -0.16f), y(-0.16f - 0.03f * m.merry), cos(s * 0.39f + m.yaw).coerceIn(0.5f, 1f) / 0.925f)
        // The smile draws together into the kiss.
        if (m.kiss < 0.75f) { val k = (m.kiss / 0.75f).coerceIn(0f, 1f); withTransform({ scale(1f - 0.75f * k, 1f - 0.2f * k, Offset(x(0f, 0.4f), y(0.4f))) }) { smile(m, { u, v -> Offset(x(u, v), y(v)) }, 1f - k * k * k) } }
        if (m.kiss > 0f) on(x(0.06f, 0.44f), y(0.44f), 0f, 0.55f + 0.45f * m.kiss) { bar(lips, lipLine, ((m.kiss - 0.35f) * 3f).coerceIn(0f, 1f)) }
        if (m.tears > 0f) for (s in -1..1 step 2) stream(m, s, x(s * 0.50f, 0.02f), y(0.04f))
        before(m, ::x, ::y)
    }
}

private fun DrawScope.eye(m: Mug, s: Int, ox: Float, oy: Float, thin: Float) {
    if (m.prop == Prop.Shades && m.gear > 0.95f && m.lift < 0.05f) return
    val merry = max(m.merry, if (s > 0) m.wink else 0f).coerceIn(0f, 1f); val shut = max(m.lid, merry).coerceIn(0f, 1f)
    on(ox, oy, 0f, thin, 1f) {
        if (shut < 0.82f) { val k = 1f - shut * 0.9f; val g = 1f + 0.10f * m.sad
            on(0f, 0f, 0f, g, g * k) {
                translate(0f, 1.6f) { drawOval(rgb(0xFFB8430F, 0.30f), Offset(-11f, -13f), Size(22f, 26f)) }
                drawOval(white, Offset(-11f, -13f), Size(22f, 26f))
                val px = (m.yaw * 7f).coerceIn(-2.6f, 2.6f) - s * 0.8f; val py = (m.pitch * 7f).coerceIn(-3f, 3f) + 0.6f
                translate(px, py) { drawOval(pupil, Offset(-8.4f, -10f), Size(16.8f, 20f)); drawCircle(Color.White, 3.3f, Offset(-2.9f, -4.4f)); drawCircle(Color.White, 1.5f, Offset(3.3f, 3.6f), alpha = 0.75f)
                    if (m.sad > 0.1f) { drawCircle(Color.White, 1.9f, Offset(3.4f, -3.2f + sin(m.flow * 9f) * 0.7f), alpha = 0.9f * m.sad.coerceAtMost(1f)) } }
                // The water standing in the eye.
                if (m.sad > 0f) clipRect(-12f, 6.5f + sin(m.flow * 8f + s) * 0.6f, 12f, 14f) { drawOval(rgb(0xFF6CCBFF, 0.85f), Offset(-11f, -13f), Size(22f, 26f), alpha = m.sad.coerceAtMost(1f)) } } }
        else { val up = if (merry >= m.lid) -1f else 1f; val base = if (up < 0) 3.5f else -1.5f
            bar(Path().apply { moveTo(-10f, base); cubicTo(-7.5f, base + up * 11.5f, 7.5f, base + up * 11.5f, 10f, base) }, thick) }
        if (m.sad > 0.02f) { val z = m.sad.coerceAtMost(1f); bar(Path().apply { moveTo(-s * 6.5f, -21f - 3.6f * z); quadraticTo(s * 1.5f, -21.5f - 1.4f * z, s * 8f, -18f + 1.4f * z) }, brow, z) }
        else if (s < 0 && m.wink > 0.3f) bar(Path().apply { moveTo(-8f, -18f); quadraticTo(-3f, -25f, 6f, -23.5f) }, brow, ((m.wink - 0.3f) / 0.5f).coerceIn(0f, 1f)) } }

private inline fun DrawScope.smile(m: Mug, at: (Float, Float) -> Offset, a: Float) { val open = m.open.coerceIn(0f, 1.15f); val beam = m.beam
    val l = at(-0.42f - 0.08f * open - 0.12f * beam, 0.25f - 0.10f * open - 0.03f * beam); val e = at(0.42f + 0.08f * open + 0.12f * beam, 0.25f - 0.10f * open - 0.03f * beam)
    val mid = at(0f, 0.25f - 0.10f * open).y; val cx = at(0f, 0.4f).x
    if (open < 0.06f) { val deep = 11.5f + 4f * beam - 3.5f * m.sad + sin(m.flow * 26f) * 0.9f * m.sad; bar(Path().apply { moveTo(l.x, l.y); cubicTo(l.x + (cx - l.x) * 0.42f, mid + deep, e.x + (cx - e.x) * 0.42f, mid + deep, e.x, e.y) }, thick, a); return }
    val top = mid + 2.5f; val foot = mid + 6f + 27f * open
    val hole = Path().apply { moveTo(l.x, l.y); cubicTo(l.x + (cx - l.x) * 0.5f, top + 1.5f, e.x + (cx - e.x) * 0.5f, top + 1.5f, e.x, e.y); cubicTo(e.x + 1f, foot * 0.72f + e.y * 0.28f, cx + 13f, foot, cx, foot); cubicTo(cx - 13f, foot, l.x - 1f, foot * 0.72f + l.y * 0.28f, l.x, l.y); close() }
    val rim = Stroke(4.2f, join = StrokeJoin.Round)
    translate(0f, 1.8f) { drawPath(hole, rgb(0xFFB8430F, 0.30f), alpha = a, style = rim) }
    drawPath(hole, mouth, alpha = a, style = rim); drawPath(hole, mouth, alpha = a)
    clipPath(hole) { drawOval(pink, Offset(cx - 15f, foot - 11f), Size(30f, 22f), alpha = a)
        drawPath(Path().apply { moveTo(l.x, l.y - 6f); lineTo(e.x, e.y - 6f); lineTo(e.x, e.y + 5.5f); cubicTo(e.x + (cx - e.x) * 0.5f, top + 7.5f, l.x + (cx - l.x) * 0.5f, top + 7.5f, l.x, l.y + 5.5f); close() }, Color.White, alpha = a) }
    // The tongue rolls out over the lower lip.
    val t = m.tongue.coerceIn(0f, 1.2f); if (t > 0.03f && open > 0.3f) { val w = 12f; val start = foot - 9f; val end = foot + 19f * t; val z = cx + (2.5f + 8.5f * m.wag) * t
        val p = Path().apply { moveTo(cx - w * 0.92f, start + 3f); quadraticTo(cx, start - 4f, cx + w * 0.92f, start + 3f); cubicTo(z + w * 1.12f, (start + end) / 2, z + w * 1.15f, end, z, end); cubicTo(z - w * 1.15f, end, z - w * 1.12f, (start + end) / 2, cx - w * 0.92f, start + 3f); close() }
        translate(0f, 2f) { drawPath(p, rgb(0xFFB8430F, 0.35f)) }; drawPath(p, Brush.verticalGradient(listOf(rgb(0xFFE23A78), rgb(0xFFFF7FA8), rgb(0xFFFFB0C8)), start, end)); drawLine(rgb(0xFFC41F62, 0.6f), Offset(cx, start + 3f), Offset(z, end - 8f * t), 1.8f, StrokeCap.Round); on(z - w * 0.45f, end - 7f, -20f) { drawOval(Color.White, Offset(-2.4f, -3.2f), Size(4.8f, 6.4f), alpha = 0.6f) } } }

/** A tear that wells up, runs down the cheek and stays full of light. */
private fun DrawScope.stream(m: Mug, s: Int, ox: Float, oy: Float) { val t = m.tears.coerceIn(0f, 1f); val len = 34f * t; val w = 5.6f * (0.5f + 0.5f * t); val lean = s * 5f * t
    val p = Path().apply { moveTo(ox - w * 0.55f, oy); quadraticTo(ox, oy - w * 0.9f, ox + w * 0.55f, oy); cubicTo(ox + w * 0.8f + lean * 0.4f, oy + len * 0.4f, ox + w * 1.35f + lean, oy + len * 0.6f, ox + w * 1.25f + lean, oy + len); cubicTo(ox + w * 1.1f + lean, oy + len + w * 1.5f, ox - w * 1.1f + lean, oy + len + w * 1.5f, ox - w * 1.25f + lean, oy + len); cubicTo(ox - w * 1.35f + lean, oy + len * 0.6f, ox - w * 0.8f + lean * 0.4f, oy + len * 0.4f, ox - w * 0.55f, oy); close() }
    translate(0f, 1.6f) { drawPath(p, rgb(0xFFA8380F, 0.30f)) }
    drawPath(p, Brush.verticalGradient(listOf(rgb(0xFFB4ECFF, 0.95f), rgb(0xFF4DB2FF), rgb(0xFF2F74FF)), oy - 4f, oy + len + w))
    // Light running down inside it.
    clipPath(p) { for (i in 0..1) { val k = ((m.flow * 1.6f + i * 0.5f + s * 0.12f) % 1f + 1f) % 1f; val y = oy + (len + w) * k; drawOval(Color.White, Offset(ox + lean * k - w * 0.75f, y - 4f), Size(w * 0.7f, 8f), alpha = 0.75f * sin(k * PI.toFloat())) } }
    on(ox + lean - w * 0.5f, oy + len + w * 0.1f, 0f, t) { drawOval(Color.White, Offset(-1.6f, -2.6f), Size(3.2f, 5.2f), alpha = 0.85f) } }

private fun DrawScope.behind(m: Mug) { val g = m.gear; if (g <= 0.01f) return
    when (m.prop) {
        // The sun comes up over the shoulder.
        Prop.Sun -> on(37f * g + 8f * (1f - g), -39f * g + 14f * (1f - g), m.turn, 0.6f + 0.4f * g) { for (i in 0 until 8) rotate(i * 45f, Offset.Zero) { drawRoundRect(sun, Offset(-3f, -29f), Size(6f, 10.5f), CornerRadius(3f)) }; drawCircle(sun, 15.5f, Offset.Zero); rotate(-m.turn, Offset.Zero) { on(-5f, -8f, -30f) { drawOval(Color.White, Offset(-4f, -2.2f), Size(8f, 4.4f), alpha = 0.8f) } } }
        Prop.Headphones -> translate(0f, -14f * (1f - g)) { drawArc(violet, 188f, 164f, false, Offset(-53f, -58f), Size(106f, 106f), alpha = g.coerceIn(0f, 1f), style = line(9f)); drawArc(Color.White, 222f, 46f, false, Offset(-54.5f, -59.5f), Size(109f, 109f), alpha = 0.55f * g.coerceIn(0f, 1f), style = line(2f)) }
        else -> {} } }

private inline fun DrawScope.before(m: Mug, x: (Float, Float) -> Float, y: (Float) -> Float) { val g = m.gear; if (g <= 0.01f) return; val a = (g * 1.6f).coerceIn(0f, 1f)
    when (m.prop) {
        Prop.Shades -> { val px = x(0f, -0.14f); val py = y(-0.14f) - 27f * m.lift - 30f * (1f - g); val th = cos(m.yaw).coerceAtLeast(0.7f)
            on(px, py, -4f * m.lift, th * (1f - 0.06f * m.lift), 1f - 0.18f * m.lift) {
                for (left in LENSES) drawRoundRect(rgb(0xFFA8380F, 0.30f * a), Offset(left, -11.6f), Size(38f, 30f), CornerRadius(14f))
                drawLine(violet, Offset(-48f, -8f), Offset(48f, -8f), 6.5f, StrokeCap.Round, alpha = a)
                for (left in LENSES) {
                    drawRoundRect(violet, Offset(left, -14f), Size(38f, 30f), CornerRadius(14f), alpha = a); drawRoundRect(lens, Offset(left + 3.2f, -10.8f), Size(31.6f, 23.6f), CornerRadius(11.4f), alpha = a)
                    on(left + 11f, -4.5f, -28f) { drawOval(Color.White, Offset(-5f, -2.6f), Size(10f, 5.2f), alpha = 0.80f * a) }
                    if (m.glint > 0f && m.glint < 1f) clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset(left + 3.2f, -10.8f), Size(31.6f, 23.6f)), CornerRadius(11.4f))) }) { val at = -60f + 125f * m.glint; rotate(20f, Offset(at, 0f)) { drawRect(Color.White, Offset(at, -30f), Size(9f, 60f), alpha = 0.50f * a); drawRect(Color.White, Offset(at + 12f, -30f), Size(3f, 60f), alpha = 0.35f * a) } } }
                drawLine(Color.White, Offset(-38f, -12.4f), Offset(-16f, -12.4f), 1.6f, StrokeCap.Round, alpha = 0.55f * a) } }
        Prop.Headphones -> for (s in -1..1 step 2) on(s * 49f + 5f * m.yaw, 1f - 14f * (1f - g), s * 4f) {
            drawRoundRect(rgb(0xFFA8380F, 0.28f * a), Offset(-9f, -14f), Size(18f, 33f), CornerRadius(9f))
            drawRoundRect(violet, Offset(-8.5f, -17f), Size(17f, 34f), CornerRadius(8.5f), alpha = a); drawRoundRect(rgb(0xFF2C1470, 0.55f * a), Offset(if (s < 0) 3.5f else -8.5f, -13f), Size(5f, 26f), CornerRadius(2.5f)); drawRoundRect(Color.White, Offset(if (s < 0) -5.6f else 0.6f, -12f), Size(3f, 13f), CornerRadius(1.5f), alpha = 0.65f * a) }
        Prop.Moon -> { on(37f, -37f - 16f * (1f - g), -8f + 10f * (1f - g), g.coerceAtLeast(0.01f) * 1.05f) { translate(0f, 2f) { drawPath(crescent, rgb(0xFF7A2A00, 0.28f)) }; drawPath(crescent, moon); on(-10f, -4f, -62f) { drawOval(Color.White, Offset(-4.5f, -1.6f), Size(9f, 3.2f), alpha = 0.85f) } }
            for (i in 0..1) { val k = if (m.turn == 0f) 0.22f + 0.5f * i else ((m.turn / 360f + i * 0.5f) % 1f); val z = 0.55f + 0.55f * k; on(13f - 17f * k, -20f - 38f * k, 8f - 16f * k, z) { drawPath(zed, sleepBlue, alpha = a * sin(k * PI.toFloat()).coerceIn(0f, 1f) * (1f - m.lift), style = zLine) } } }
        else -> {} } }
