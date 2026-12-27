package app.bbmplay.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.delay
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

val LocalApp = staticCompositionLocalOf<Bbm> { error("no app") }
val LocalForm = staticCompositionLocalOf { Form.Phone }
/** Room for wide layouts: a tablet, a TV or a desktop window. */
val LocalWide = staticCompositionLocalOf { false }
/** Little height: a phone on its side, the cover of a flip phone, a passport-shaped one. */
val LocalLow = staticCompositionLocalOf { false }
/** What the bars at the foot of the page cover. */
val LocalFoot = compositionLocalOf { 0.dp }
val LocalHead = compositionLocalOf { 0.dp }
/** Pictures for tests stand still. */
val LocalStill = staticCompositionLocalOf { false }
/** Whether the keys lead right now: only then does a ring show where one is. */
val LocalKeys = staticCompositionLocalOf { mutableStateOf(false) }
/** 3D touch: what is pressed tilts and catches the light. */
val LocalDeep = staticCompositionLocalOf { true }
/** Whether frosted glass blur is enabled in settings: provided once at the root so individual glass panes never subscribe to LibraryData. */
val LocalGlass = compositionLocalOf { true }
/** Whether living backgrounds and wave motion are enabled in settings. */
val LocalMotion = compositionLocalOf { true }

/** The colours of a picture: a deep one for the ground, two that glow, and one that can carry text. */
@Immutable data class Tones(val deep: Color, val glow: Color, val second: Color, val accent: Color, val tiny: ImageBitmap? = null)
/** The colours of the logo, until a song brings its own. */
val Violet = Tones(Color(0xFF1A0E2B), Color(0xFFB145FB), Color(0xFF5A4BE8), Color(0xFFC98BFC))

@Immutable
data class Paint(
    val dark: Boolean, val ground: Color, val panel: Color, val high: Color, val text: Color, val soft: Color, val faint: Color, val line: Color, val accent: Color, val onAccent: Color, val glow: Color, val second: Color, /** True black: nothing behind the page is lit. */ val pure: Boolean = false, /** The names of singers. */ val name: Color = text,
) { val warm get() = Brush.linearGradient(listOf(glow, second)) }
val LocalPaint = compositionLocalOf<Paint> { error("no paint") }
val paint: Paint @Composable @ReadOnlyComposable get() = LocalPaint.current

/** A share of the colour, however clear it already is. */
fun Color.part(a: Float) = copy(alpha = alpha * a)

object Type {
    val hero = TextStyle(fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.4).sp)
    val title = TextStyle(fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
    val head = TextStyle(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp)
    val item = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val body = TextStyle(fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 17.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    val tag = TextStyle(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
}

private fun hsl(c: Color): FloatArray { val mx = max(c.red, max(c.green, c.blue)); val mn = min(c.red, min(c.green, c.blue)); val l = (mx + mn) / 2; val d = mx - mn
    if (d < 1e-4f) return floatArrayOf(0f, 0f, l); val s = d / (1 - abs(2 * l - 1)).coerceAtLeast(1e-4f)
    val h = when (mx) { c.red -> ((c.green - c.blue) / d).mod(6f); c.green -> (c.blue - c.red) / d + 2; else -> (c.red - c.green) / d + 4 } * 60; return floatArrayOf(h, s.coerceIn(0f, 1f), l) }
private fun tone(h: Float, s: Float, l: Float) = Color.hsl(h.mod(360f), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
/** Moves [c] towards white or black until text in it can be read on [on]. */
fun readable(c: Color, on: Color, ratio: Float = 4.5f): Color { var x = c; val to = if (on.luminance() < 0.2f) Color.White else Color.Black; repeat(14) { if (contrast(x, on) >= ratio) return x; x = lerp(x, to, 0.12f) }; return x }
fun contrast(a: Color, b: Color): Float { val x = a.luminance() + 0.05f; val y = b.luminance() + 0.05f; return max(x, y) / min(x, y) }

/** Sorts a picture's points by hue; strong colours weigh more than many grey ones. */
fun tones(tiny: ImageBitmap): Tones {
    val m = tiny.toPixelMap(); val weight = FloatArray(24); val sum = Array(24) { FloatArray(3) }; var grey = 0f; var n = 0
    for (y in 0 until m.height) for (x in 0 until m.width) { val c = m[x, y]; val (h, s, l) = hsl(c); n++; val w = s * s * (1 - abs(l - 0.52f) * 1.7f).coerceAtLeast(0.02f); if (s < 0.12f) { grey++; continue }
        val i = (h / 15).toInt().coerceIn(0, 23); weight[i] += w; sum[i][0] += c.red * w; sum[i][1] += c.green * w; sum[i][2] += c.blue * w }
    val first = weight.indices.maxBy { weight[it] }
    if (weight[first] < 0.6f || grey > n * 0.97f) return Tones(Color(0xFF1B1B20), Color(0xFF9AA3B5), Color(0xFF5C6377), Color(0xFFD5DAE6), tiny)
    fun of(i: Int) = hsl(Color((sum[i][0] / weight[i]).coerceIn(0f, 1f), (sum[i][1] / weight[i]).coerceIn(0f, 1f), (sum[i][2] / weight[i]).coerceIn(0f, 1f)))
    val a = of(first); val other = weight.indices.filter { val d = abs(it - first); min(d, 24 - d) >= 3 }.maxByOrNull { weight[it] }?.takeIf { weight[it] > weight[first] * 0.14f }
    val b = other?.let(::of) ?: floatArrayOf(a[0] + 34, a[1], a[2] * 0.8f)
    return Tones(tone(a[0], a[1].coerceAtMost(0.6f), 0.10f), tone(a[0], (a[1] * 1.15f).coerceIn(0.45f, 0.95f), a[2].coerceIn(0.50f, 0.64f)), tone(b[0], b[1].coerceIn(0.4f, 0.9f), b[2].coerceIn(0.40f, 0.58f)), tone(a[0], a[1].coerceIn(0.5f, 0.95f), 0.70f), tiny)
}

private val known = object : LinkedHashMap<String, Tones>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Tones>?) = size > 120 }
@Composable
fun rememberTones(art: String?): Tones? {
    val ctx = LocalPlatformContext.current; val app = LocalApp.current
    var t by remember(art) { mutableStateOf(art?.let { synchronized(known) { known[it] } }) }
    LaunchedEffect(art) { if (art != null && t == null) {
        val r = SingletonImageLoader.get(ctx).execute(app.platform.soft(ImageRequest.Builder(ctx).data(resolveArt(app, art, 120)).size(96)).build())
        val img = (r as? SuccessResult)?.image ?: return@LaunchedEffect
        val p = img.asPainter(ctx)
        val found = withContext(Dispatchers.Default) { runCatching { val b = ImageBitmap(40, 40); CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(b), Size(40f, 40f)) { with(p) { draw(size) } }; tones(b) }.getOrNull() } ?: return@LaunchedEffect
        synchronized(known) { known[art] = found }; t = found
    } }
    // Until the new picture is here the last colours stay: no jump to violet and back between two songs.
    val last = remember { arrayOfNulls<Tones>(1) }; val now = t; if (now != null) last[0] = now
    return now ?: if (art != null) last[0] else null
}
fun resolveArt(app: Bbm, art: String?, size: Int): String? = when { art == null -> null; art.startsWith("server:") -> app.server()?.art(art.removePrefix("server:")); else -> YtMusic.sized(art, size) }

/** What a page looks like in these colours. Calm grounds with a breath of the song's colour; the colour itself lives in one place at a time.
 *  Everything that is read is measured against the least favourable ground it can lie on: the light behind the page, a pane, a row under the hand. */
fun paintOf(dark: Boolean, black: Boolean, tv: Boolean, light: Color, other: Color, deep: Color, acc: Color): Paint {
    // On a light page a nearly black colour would be a stain and not a light.
    val glow = if (dark) light else lift(light); val second = if (dark) other else lift(other)
    val ground = if (!dark) lerp(Color(0xFFEBEFF1), glow, 0.05f) else if (black) Color.Black else if (tv) lerp(Color(0xFF07080A), deep, 0.12f) else lerp(Color(0xFF0D0E11), deep, 0.20f)
    val text = if (dark) Color(0xFFF5F5F7) else Color(0xFF14161A); val high = if (dark) lerp(lerp(ground, Color.White, if (black) 0.20f else if (tv) 0.14f else 0.115f), glow, 0.02f) else lerp(Color.White, glow, 0.03f)
    val hard = hardest(grounds(dark, black, ground, high, text, glow, second), dark); val accent = readable(if (dark) acc else glow, hard)
    return Paint(dark, ground, if (dark) lerp(lerp(ground, Color.White, if (black) 0.165f else 0.065f), glow, 0.012f) else Color(0xFFFDFEFE), high, text, readable(if (black) Color(0xFFCDD0D6) else if (dark) Color(0xFFB4B7BE) else Color(0xFF555B64), hard), readable(if (black) Color(0xFFA9ADB5) else if (dark) Color(0xFF8D9199) else Color(0xFF636973), hard, 3.4f),
        if (dark) Color.White.copy(if (black) 0.17f else 0.10f) else Color(0xFF14161A).copy(0.09f), accent, if (accent.luminance() > 0.36f) Color(0xFF14110F) else Color.White, glow, second, black, readable(lerp(text, accent, if (dark) 0.30f else 0.45f), hard, 5f)) }
/** Every ground that words can lie on: the page, its lights at their brightest, panes, and the row that is pointed at. */
fun grounds(dark: Boolean, black: Boolean, ground: Color, high: Color, text: Color, glow: Color, second: Color): List<Color> { val a = if (black) 0f else if (dark) 0.34f else 0.42f; val l = listOf(ground, high, lerp(ground, glow, a), lerp(ground, second, a * 0.62f)); return l + l.map { lerp(it, text, 0.085f) } }
private fun hardest(l: List<Color>, dark: Boolean) = if (dark) l.maxBy { it.luminance() } else l.minBy { it.luminance() }
private fun lift(c: Color): Color { var x = c; repeat(24) { if (x.luminance() >= 0.10f) return x; x = lerp(x, Color.White, 0.05f) }; return x }
/** A colour that white words can lie on: as strong as it was, only darker where it has to be. */
fun calm(c: Color, most: Float = 0.20f): Color { var x = c; repeat(24) { if (x.luminance() <= most) return x; x = lerp(x, Color.Black, 0.06f) }; return x }

@Composable
fun BbmTheme(app: Bbm, form: Form, wide: Boolean, tones: Tones?, still: Boolean = false, low: Boolean = false, large: Float = 1f, content: @Composable () -> Unit) {
    // Subscribe ONLY to appearance-relevant settings so likes, downloads, history, or queue changes never recompose the root theme.
    val appearance by remember(app) {
        app.library.data.let { flow ->
            kotlinx.coroutines.flow.flow {
                var last: List<Any?>? = null
                flow.collect { d ->
                    val s = d.settings
                    val key = listOf(s.look, s.accent, s.touch3d, s.glass, s.motion)
                    if (key != last) { last = key; emit(s) }
                }
            }
        }
    }.collectAsState(app.library.data.value.settings)
    val s = appearance
    val dark = when (s.look) { Look.System -> form == Form.Tv || isSystemInDarkTheme(); Look.Light -> false; else -> true }
    val own = s.accent?.let { Color(it) }
    val t = own?.let { val (h, sa, _) = hsl(it); Tones(tone(h, sa * 0.6f, 0.1f), it, tone(h + 40, sa * 0.9f, 0.5f), tone(h, sa, 0.7f), tones?.tiny) } ?: tones ?: Violet
    // Smooth stepped color transition: few enough steps to avoid frame storms on Windows while keeping song transitions calm.
    var c by remember { mutableStateOf(listOf(t.glow, t.second, t.deep, t.accent)) }; val to = listOf(t.glow, t.second, t.deep, t.accent); val steps = if (still) 1 else if (form == Form.Tv) 4 else if (form == Form.Desk) 6 else 10
    LaunchedEffect(to) { if (c != to) { val from = c; if (steps > 1) delay(220); for (i in 1..steps) { val k = i / steps.toFloat(); c = List(4) { lerp(from[it], to[it], k) }; if (i < steps) delay(if (form == Form.Desk) 65 else 55) } } }; val (glow, second, deep, acc) = c
    val black = s.look == Look.Black
    val p = remember(dark, black, form, glow, second, deep, acc) { paintOf(dark, black, form == Form.Tv, glow, second, deep, acc) }
    val fonts = remember { FontFamily(listOf(400, 500, 600, 700, 800).map { app.platform.font(FontWeight(it)) }) }
    val scheme = remember(p) { (if (p.dark) darkColorScheme() else lightColorScheme()).copy(primary = p.accent, onPrimary = p.onAccent, background = p.ground, onBackground = p.text, surface = p.panel, onSurface = p.text, onSurfaceVariant = p.soft, surfaceContainer = p.panel, surfaceContainerHigh = p.high) }
    val base = LocalDensity.current
    val zoom = large * when (form) { Form.Tv -> 0.94f; else -> 1f }
    val density = remember(base.density, base.fontScale, zoom) { Density(base.density * zoom, base.fontScale) }
    CompositionLocalProvider(LocalApp provides app, LocalForm provides form, LocalWide provides wide, LocalLow provides low, LocalPaint provides p, LocalStill provides still, LocalDeep provides s.touch3d, LocalGlass provides s.glass, LocalMotion provides s.motion, LocalDensity provides density) {
        MaterialTheme(scheme) { ProvideTextStyle(TextStyle(fontFamily = fonts, color = p.text)) { content() } }
    }
}

/** What is said while a page loads, and what it brought. */
sealed interface Load<out T> { data object Busy : Load<Nothing>; data class Failed(val why: String) : Load<Nothing>; data class Done<T>(val v: T) : Load<T> }
private val kept = object : LinkedHashMap<String, Pair<Long, Any>>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, Any>>?) = size > 80 }
fun forgetPages(keep: Int = 0) = synchronized(kept) { val i = kept.entries.iterator(); var n = kept.size - keep; while (n-- > 0 && i.hasNext()) { i.next(); i.remove() } }
/** Puts something in the place of what would be loaded. */
fun hold(key: String, v: Any) = synchronized(kept) { kept[key] = System.currentTimeMillis() to v }
class Loader<T>(val state: State<Load<T>>, val again: () -> Unit)
/** Reads a page once; coming back to it within the hour shows it at once. */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T : Any> load(key: String, minutes: Int = 60, read: suspend () -> T): Loader<T> {
    val had = synchronized(kept) { kept[key] }?.takeIf { System.currentTimeMillis() - it.first < minutes * 60_000L }?.second as T?
    val s = remember(key) { mutableStateOf<Load<T>>(had?.let { Load.Done(it) } ?: Load.Busy) }; var n by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, n) { if (s.value !is Load.Done || n > 0) { if (s.value is Load.Failed) s.value = Load.Busy
        s.value = try { Load.Done(read().also { synchronized(kept) { kept[key] = System.currentTimeMillis() to it } }) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (s.value is Load.Done) s.value else Load.Failed(plain(e)) } } }
    return Loader(s) { n++ }
}
fun plain(e: Exception): String = when { e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException -> "No connection"; e is HttpError && e.code in listOf(403, 429) -> "The service is busy. Try again in a moment"; e is HttpError -> "The service answered with an error (${e.code})"; else -> e.message ?: "That didn't work" }
