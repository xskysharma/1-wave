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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

val LocalApp = staticCompositionLocalOf<Bbm> { error("no app") }
internal val LocalAppFont = compositionLocalOf<FontFamily?> { null }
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

/** The colours of a picture: a deep one for the ground, two that glow, and one that can carry text. */
@Immutable data class Tones(val deep: Color, val glow: Color, val second: Color, val accent: Color, val tiny: ImageBitmap? = null)
/** The colours of the logo, until a song brings its own. */
val Violet = Tones(Color(0xFF1A0E2B), Color(0xFFB145FB), Color(0xFF5A4BE8), Color(0xFFC98BFC))

@Immutable
data class Paint(
    val dark: Boolean, val ground: Color, val panel: Color, val high: Color, val text: Color, val soft: Color, val faint: Color, val line: Color, val accent: Color, val onAccent: Color, val glow: Color, val second: Color, /** True black: nothing behind the page is lit. */ val pure: Boolean = false, /** The names of singers. */ val name: Color = text,
    /** The accent at full strength, for buttons and what is chosen; [onFill] lies on it. */ val fill: Color = accent, val onFill: Color = onAccent, /** The one colour of cards. */ val card: Color = panel,
) { val warm get() = Brush.linearGradient(listOf(glow, second))
    /** The line round a card or a button. However faint [line] is, this one is seen against the page and against the card, in every set of colours made from this one. */
    val edge: Color = edgeOf(line, card, ground, dark)
    /** The round field behind a sign, plain or in the accent: always a step away from the card it lies on. */
    val disc: Color = tint(text, card, if (dark) 0.10f else 0.06f); val lit: Color = tint(fill, card, if (dark) 0.24f else 0.13f) }
/** How far a surface has to stand from what it lies on: a card from the page, a sign's field from its card, and the line round them from both. The eye loses anything closer than this on a phone at low brightness. */
object Apart { const val CARD = 1.22f; const val DISC = 1.28f; const val EDGE_NIGHT = 2.2f; const val EDGE_DAY = 1.38f }
/** The grey of cards on true black, as Alex chose it. */
private val Night = Color(0xFF1B1C1F)
/** Lifts a surface of a dark page until it stands off what lies beneath. Mixing goes by what the eye sees: a twelfth of white on true black is still black, so a fixed share does not do. */
fun apart(c: Color, from: Color, ratio: Float): Color { var x = c; repeat(50) { if (x.luminance() > from.luminance() && contrast(x, from) >= ratio) return x; x = lerp(x, Color.White, 0.015f) }; return x }
private fun tint(c: Color, on: Color, least: Float): Color { val base = on.copy(alpha = 1f); var a = least; while (a < 0.6f) { val x = c.copy(alpha = a).compositeOver(base); if (contrast(x, base) >= Apart.DISC) return x; a += 0.02f }; return c.copy(alpha = a).compositeOver(base) }
private fun edgeOf(line: Color, card: Color, ground: Color, dark: Boolean): Color { val base = card.copy(alpha = 1f); val least = if (dark) Apart.EDGE_NIGHT else Apart.EDGE_DAY; var a = line.alpha
    while (a < 0.6f) { val x = line.copy(alpha = a).compositeOver(base); if (contrast(x, ground) >= least && contrast(x, base) >= Apart.CARD) break; a += 0.01f }; return line.copy(alpha = a) }
/** The colours the page wears now, for what lies outside of it: the title bar of the window. */
object Chrome { var paint by mutableStateOf<Paint?>(null); var wash by mutableStateOf<Wash?>(null) }
/** While the player fills the window, the title bar is as dark as the player. */
@Composable private fun ChromeOf(app: Bbm, p: Paint) { val q by app.player.queue.collectAsState(); val shown = if (app.nav.open && q.current?.live == false) staged(p) else p; SideEffect { Chrome.paint = shown } }
val LocalPaint = compositionLocalOf<Paint> { error("no paint") }
val paint: Paint @Composable @ReadOnlyComposable get() = LocalPaint.current

/** A share of the colour, however clear it already is. */
fun Color.part(a: Float) = copy(alpha = alpha * a)

object Type {
    val hero = TextStyle(fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.4).sp)
    val title = TextStyle(fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
    val head = TextStyle(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp)
    val item = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val body = TextStyle(fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)
    val small = TextStyle(fontSize = 14.sp, lineHeight = 18.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    val tag = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
}

internal fun hsl(c: Color): FloatArray { val mx = max(c.red, max(c.green, c.blue)); val mn = min(c.red, min(c.green, c.blue)); val l = (mx + mn) / 2; val d = mx - mn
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
fun paintOf(dark: Boolean, black: Boolean, tv: Boolean, light: Color, other: Color, deep: Color, acc: Color, paper: Paper = Paper.Day): Paint {
    // On a light page a nearly black colour would be a stain and not a light.
    val glow = if (dark) light else lift(light); val second = if (dark) other else lift(other)
    val ground = if (!dark) lerp(paper.ground, glow, 0.05f) else if (black) Color.Black else if (tv) lerp(Color(0xFF07080A), deep, 0.12f) else lerp(Color(0xFF0D0E11), deep, 0.20f)
    val text = if (dark) Color(0xFFF5F5F7) else paper.ink; val card = if (dark) apart(if (black) Night else lerp(ground, Color.White, 0.075f), ground, Apart.CARD) else paper.card
    val high = if (dark) apart(lerp(lerp(ground, Color.White, if (black) 0.20f else if (tv) 0.14f else 0.115f), glow, 0.02f), card, 1.16f) else lerp(paper.card, glow, 0.03f)
    val hard = hardest(grounds(dark, black, ground, high, text, glow, second), dark); val accent = readable(if (dark) acc else glow, hard)
    return Paint(dark, ground, if (black) card else if (dark) apart(lerp(lerp(ground, Color.White, 0.065f), glow, 0.012f), ground, Apart.CARD) else paper.card, high, text, readable(if (black) Color(0xFFCDD0D6) else if (dark) Color(0xFFB4B7BE) else paper.soft, hard), readable(if (black) Color(0xFFA9ADB5) else if (dark) Color(0xFF8D9199) else paper.faint, hard, 3.4f),
        if (dark) Color.White.copy(if (black) 0.17f else 0.10f) else paper.ink.copy(0.10f), accent, if (accent.luminance() > 0.36f) Color(0xFF14110F) else Color.White, glow, second, black, readable(lerp(text, accent, if (dark) 0.30f else 0.45f), hard, 5f),
        card = card) }
/** Every ground that words can lie on: the page, its lights at their brightest, panes, and the row that is pointed at. */
fun grounds(dark: Boolean, black: Boolean, ground: Color, high: Color, text: Color, glow: Color, second: Color): List<Color> { val a = if (black) 0f else if (dark) 0.34f else 0.42f; val l = listOf(ground, high, lerp(ground, glow, a), lerp(ground, second, a * 0.62f)); return l + l.map { lerp(it, text, 0.085f) } }
private fun hardest(l: List<Color>, dark: Boolean) = if (dark) l.maxBy { it.luminance() } else l.minBy { it.luminance() }
private fun lift(c: Color): Color { var x = c; repeat(24) { if (x.luminance() >= 0.10f) return x; x = lerp(x, Color.White, 0.05f) }; return x }
/** A colour that white words can lie on: as strong as it was, only darker where it has to be. */
fun calm(c: Color, most: Float = 0.20f): Color { var x = c; repeat(24) { if (x.luminance() <= most) return x; x = lerp(x, Color.Black, 0.06f) }; return x }

@Composable
internal fun appTypeface(app: Bbm, family: AppFont): FontFamily = remember(app, family) {
    // Bundled in five real weights. Android's own names for serif and monospace are redirected to the system font by several makers.
    if (family == AppFont.Sans) FontFamily.SansSerif
    else FontFamily(listOf(400, 500, 600, 700, 800).map { app.platform.face(family, FontWeight(it)) })
}

@Composable
fun BbmTheme(app: Bbm, form: Form, wide: Boolean, tones: Tones?, still: Boolean = false, low: Boolean = false, large: Float = 1f, content: @Composable () -> Unit) {
    // Only the settings: the library itself changes every few seconds.
    val s by remember { app.library.data.map { it.settings }.distinctUntilChanged() }.collectAsState(app.library.data.value.settings)
    val night = s.look.night(form == Form.Tv || isSystemInDarkTheme())
    val p = remember(night, form, s.look, s.accent) { themePaint(s.look, night, form == Form.Tv, s.accent) }
    val fonts = appTypeface(app, s.appFont)
    // The same object while the colours are the same: a new one would paint the whole window anew.
    val scheme = remember(p) { (if (p.dark) darkColorScheme() else lightColorScheme()).copy(primary = p.accent, onPrimary = p.onAccent, background = p.ground, onBackground = p.text, surface = p.panel, onSurface = p.text, onSurfaceVariant = p.soft, surfaceContainer = p.panel, surfaceContainerHigh = p.high) }
    ChromeOf(app, p)
    val base = LocalDensity.current
    val zoom = large * when (form) { Form.Tv -> 0.94f; else -> 1f }
    // Material surfaces may override LocalTextStyle, including inside a sheet or dialog.
    val type = remember(fonts) {
        val baseType = androidx.compose.material3.Typography()
        baseType.copy(
            displayLarge = baseType.displayLarge.copy(fontFamily = fonts),
            displayMedium = baseType.displayMedium.copy(fontFamily = fonts),
            displaySmall = baseType.displaySmall.copy(fontFamily = fonts),
            headlineLarge = baseType.headlineLarge.copy(fontFamily = fonts),
            headlineMedium = baseType.headlineMedium.copy(fontFamily = fonts),
            headlineSmall = baseType.headlineSmall.copy(fontFamily = fonts),
            titleLarge = baseType.titleLarge.copy(fontFamily = fonts),
            titleMedium = baseType.titleMedium.copy(fontFamily = fonts),
            titleSmall = baseType.titleSmall.copy(fontFamily = fonts),
            bodyLarge = baseType.bodyLarge.copy(fontFamily = fonts),
            bodyMedium = baseType.bodyMedium.copy(fontFamily = fonts),
            bodySmall = baseType.bodySmall.copy(fontFamily = fonts),
            labelLarge = baseType.labelLarge.copy(fontFamily = fonts),
            labelMedium = baseType.labelMedium.copy(fontFamily = fonts),
            labelSmall = baseType.labelSmall.copy(fontFamily = fonts)
        )
    }
    CompositionLocalProvider(LocalAppFont provides fonts, LocalApp provides app, LocalForm provides form, LocalWide provides wide, LocalLow provides low, LocalPaint provides p, LocalStill provides still, LocalDeep provides s.touch3d, LocalDensity provides Density(base.density * zoom, base.fontScale)) {
        MaterialTheme(colorScheme = scheme, typography = type) { ProvideTextStyle(TextStyle(fontFamily = fonts, color = p.text)) { content() } }
    }
}

/** What is said while a page loads, and what it brought. */
sealed interface Load<out T> { data object Busy : Load<Nothing>; data class Failed(val why: String) : Load<Nothing>; data class Done<T>(val v: T) : Load<T> }
private val kept = object : LinkedHashMap<String, Pair<Long, Any>>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, Any>>?) = size > 80 }
fun forgetPages(keep: Int = 0) = synchronized(kept) { val i = kept.entries.iterator(); var n = kept.size - keep; while (n-- > 0 && i.hasNext()) { i.next(); i.remove() } }
/** Puts something in the place of what would be loaded. */
fun hold(key: String, v: Any) = synchronized(kept) { kept[key] = System.currentTimeMillis() to v }
/** What was brought before this moment is asked for again. What is there stays in sight until the new has come. */
internal val LocalSince = compositionLocalOf { 0L }
class Loader<T>(val state: State<Load<T>>, /** Asked for right now, also while something older is shown. */ val asks: State<Boolean>, val again: () -> Unit)
/** When something was brought, or 0. */
internal fun brought(key: String) = synchronized(kept) { kept[key]?.first ?: 0L }
/** Reads a page once; coming back to it within the hour shows it at once. */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T : Any> load(key: String, minutes: Int = 60, read: suspend () -> T): Loader<T> {
    val had = synchronized(kept) { kept[key] }?.takeIf { System.currentTimeMillis() - it.first < minutes * 60_000L }?.second as T?
    val s = remember(key) { mutableStateOf<Load<T>>(had?.let { Load.Done(it) } ?: Load.Busy) }; var n by remember(key) { mutableIntStateOf(0) }; val asks = remember(key) { mutableStateOf(false) }; val since = LocalSince.current
    LaunchedEffect(key, n, since) { if (s.value !is Load.Done || n > 0 || since > 0L && brought(key) < since) { asks.value = true; if (s.value is Load.Failed) s.value = Load.Busy
        s.value = try { Load.Done(withContext(Dispatchers.Default) { read() }.also { if (it !is java.util.Optional<*> || it.isPresent) synchronized(kept) { kept[key] = System.currentTimeMillis() to it } }) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (s.value is Load.Done) s.value else Load.Failed(plain(e)) } finally { asks.value = false } } }
    return Loader(s, asks) { n++ }
}
const val OFFLINE = "No connection"
/** What went wrong, in words that say what to do. What the app itself has to say is left as it is; the words of the system and of the libraries are not for reading. */
fun plain(e: Exception, other: String = "That didn't work. Try again in a moment"): String { val all = generateSequence<Throwable>(e) { it.cause }.take(8).toList(); val code = all.filterIsInstance<HttpError>().firstOrNull()?.code; val said = e.message.orEmpty()
    return when { all.any { "ENOSPC" in it.message.orEmpty() || "No space left" in it.message.orEmpty() || "not enough space" in it.message.orEmpty() } -> "This device is full. Free some space, then try again"
        code == 403 || code == 429 -> "The service is busy. Try again in a moment"; code != null && code >= 500 -> "The service has a problem right now ($code). Try again in a few minutes"; code != null -> "The service didn't accept this ($code). Try again in a moment"
        app.bbmplay.data.Streams.offline(e) || "unexpected end of stream" in said || "Unable to resolve" in said -> OFFLINE
        // A network that lets nothing through, at work or at school.
        "for CONNECT" in said -> "This network doesn't let 1-wave through. Try another one"
        (e.javaClass == java.io.IOException::class.java || e.javaClass == IllegalStateException::class.java || e is Unplayable) && said.isNotBlank() && said.first().isUpperCase() -> said
        else -> other } }
