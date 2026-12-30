package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

/**
 * The glass of the bars at the foot. It is one clear material in every theme, and it goes by what lies behind it, not by the theme: over something dark it is smoked and its signs are white,
 * over something light it stays clear and its signs are black. Either way the glass itself keeps the signs readable, so nothing goes wrong in the moment before it changes over.
 */
object Smoke {
    /**
     * How much of the light comes through while the signs are white. What is dark behind the glass loses a sixth and white three fifths, so the page is plain to see, and white signs keep three to one.
     * A pane with words on it holds back a little more: small words need four and a half to one.
     */
    const val SIGNS = 0.84f; const val WORDS = 0.78f;
    /** While the signs are black: white stays white, and black behind the glass is lifted to this. */
    const val FLOOR = 0.47f; const val FLOOR_WORDS = 0.55f
    /** The same where no program of ours can run on the graphics chip: how thick the veil is, black or white. */
    const val KEEPS = 0.60f; const val KEEPS_WORDS = 0.62f; const val VEIL = 0.50f; const val VEIL_WORDS = 0.60f
    /** With the glass switched off, for those who want calm behind the signs. */
    val Solid = Color(0xFF17181B); val SolidLight = Color(0xFFF4F4F6)

    /**
     * What a thick pane does to the picture behind it: near the rim it is bent inwards and gets darker, as in a lens, a trace apart for red and blue, and colours stay rich though the glass is dark.
     * It only reads from inside the pane, so nothing beyond the bar has to be drawn for it. The same text runs as AGSL on Android and as SkSL on a desktop.
     */
    const val LENS = """
uniform shader content;
uniform float2 size;
uniform float edge;
uniform float depth;
uniform float through;
uniform float corner;
uniform float bright;
uniform float base;
half4 main(float2 p) {
    float r = min(corner, min(size.x, size.y) * 0.5);
    float2 c = p - size * 0.5;
    float2 q = abs(c) - (size * 0.5 - float2(r, r));
    float2 o = max(q, float2(0.0, 0.0));
    float inside = r - length(o) - min(max(q.x, q.y), 0.0);
    float t = clamp(1.0 - inside / edge, 0.0, 1.0);
    float bend = (1.0 - sqrt(max(1.0 - t * t, 0.0))) * depth;
    float2 n = length(o) > 0.001 ? o / length(o) * sign(c) : (q.x > q.y ? float2(sign(c.x), 0.0) : float2(0.0, sign(c.y)));
    float2 low = float2(0.5, 0.5);
    float2 high = size - low;
    half4 g = content.eval(clamp(p - n * bend, low, high));
    half red = content.eval(clamp(p - n * bend * 0.94, low, high)).r;
    half blue = content.eval(clamp(p - n * bend * 1.06, low, high)).b;
    half3 x = half3(red, g.g, blue);
    half grey = dot(x, half3(0.2126, 0.7152, 0.0722));
    x = clamp(mix(half3(grey), x, 1.25), 0.0, 1.0);
    half3 dark = x * half(through * (1.0 - 0.42 * t * t * t)) / (1.0 + grey);
    half3 clear = (half3(base) + x * half(1.0 - base)) * half(1.0 - 0.10 * t * t * t);
    x = mix(dark, clear, half(bright));
    return half4(min(x, half3(g.a)), g.a);
}
"""
}

/** Makes the lens for a pane of this size. It is asked again whenever the pane changes its size, so the program behind it is kept. */
fun interface GlassLens { fun of(width: Float, height: Float, edge: Float, depth: Float, through: Float, corner: Float, /** 0 with white signs, 1 with black ones. */ bright: Float, base: Float): RenderEffect }

/** The colours of what stands on the glass while it is dark behind it. */
fun smoked(p: Paint): Paint = staged(p).copy(ground = Color(0xFF101114), panel = Color(0xFF1A1B1E), card = Color(0xFF1A1B1E), soft = Color.White.copy(0.95f), faint = Color.White.copy(0.66f), accent = if (p.accent.luminance() < 0.22f) Color.White else p.accent, onAccent = if (p.accent.luminance() < 0.22f) Color.Black else p.onAccent)
/** And while it is light. An accent made for a dark page gives way to black. */
fun clear(p: Paint): Paint { val ink = Color(0xFF0C0D10); val own = contrast(p.accent, Color(0xFFC4C4C4)) >= 3f
    return p.copy(dark = false, pure = false, ground = Color(0xFFF7F7F9), panel = Color.White, card = Color.White, glow = Color.White, second = Color(0xFFD6D6DB), text = ink, name = ink, soft = ink.copy(0.92f), faint = ink.copy(0.70f), line = ink.copy(0.14f), high = ink.copy(0.10f), accent = if (own) p.accent else ink, onAccent = if (own) p.onAccent else Color.White, fill = if (own) p.fill else ink, onFill = if (own) p.onFill else Color.White) }
private fun between(a: Paint, b: Paint, x: Float) = if (x <= 0f) a else if (x >= 1f) b else (if (x < 0.5f) a else b).copy(ground = lerp(a.ground, b.ground, x), panel = lerp(a.panel, b.panel, x), card = lerp(a.card, b.card, x), text = lerp(a.text, b.text, x), name = lerp(a.name, b.name, x), soft = lerp(a.soft, b.soft, x), faint = lerp(a.faint, b.faint, x), line = lerp(a.line, b.line, x), high = lerp(a.high, b.high, x), accent = lerp(a.accent, b.accent, x), onAccent = lerp(a.onAccent, b.onAccent, x))

/**
 * Whether the signs of a bar are black or white. All panes of one bar decide together, by how light it is behind them on the whole.
 * It takes clearly light to turn them black and clearly dark to turn them white again, never twice within half a second: over mixed covers they stay as they are.
 */
internal class Ink(bright: Boolean) { var bright by mutableStateOf(bright); private set; val shade = Animatable(if (bright) 1f else 0f); val panes = HashMap<Any, Rect>(); var watched by mutableStateOf(false)
    private var seen = -1f; private var turned = Long.MIN_VALUE / 2
    fun see(light: Float, ms: Long, /** Something else altogether lies behind it now. */ fresh: Boolean = false, /** The page has come to rest: this is what counts, not what ran past. */ rest: Boolean = false) { seen = if (fresh || rest || seen < 0f) light else seen + (light - seen) * 0.3f; if (!fresh && ms - turned < 500) return
        val b = if (bright) seen > DARK else seen > LIGHT; if (b != bright) { bright = b; turned = ms } }
    fun rest(theme: Boolean) { seen = -1f; bright = theme }
    companion object { const val DARK = 0.30f; const val LIGHT = 0.53f } }
/** The page's own colour, for where it leaves a gap. */
private val LocalGround = compositionLocalOf { Color.Black }
internal val LocalInk = compositionLocalOf<Ink?> { null }

/**
 * Around everything that stands on one bar: `paint` and the words inside are black or white by what lies behind the panes. [stirs] counts up while the page behind moves.
 * It is looked at when it moves, at most a few times a second, and a while after it changed; a page at rest costs nothing.
 */
@Composable fun OnSmoke(stirs: () -> Int = { 0 }, content: @Composable () -> Unit) { val p = paint; val app = LocalApp.current; val haze = LocalHaze.current; val still = LocalStill.current; val ink = remember { Ink(!p.dark) }; val q by app.player.queue.collectAsState(); val layer = rememberGraphicsLayer(); val moved by rememberUpdatedState(stirs)
    LaunchedEffect(ink.bright) { val to = if (ink.bright) 1f else 0f; if (still) ink.shade.snapTo(to) else ink.shade.animateTo(to, tween(240)) }
    val key = listOf(p.dark, p.ground, q.current?.id, app.nav.current.key, app.nav.open, haze); LaunchedEffect(key, ink.watched) { if (!ink.watched || haze == null) { ink.rest(!p.dark); return@LaunchedEffect }
        var last = 0L; var cost = 0L; var fresh = true
        suspend fun look(rest: Boolean) { val a = System.nanoTime(); behind(haze, ink.panes.values, p.ground, layer)?.let { ink.see(it, a / 1_000_000, fresh, rest) }; last = System.nanoTime(); cost = last - a }
        snapshotFlow { moved() }.collectLatest { // A slow device looks less often, so that this never takes more than a sixtieth of its time.
            val wait = maxOf(220L, cost / 1_000_000 * 60) - (System.nanoTime() - last) / 1_000_000; if (last > 0 && wait > 0) delay(wait); look(false)
            // A page slides in and its pictures come later than it does.
            for (more in listOf(300L, 900L, 2000L)) { delay(more); look(true); if (more == 300L) fresh = false } } }
    CompositionLocalProvider(LocalInk provides ink, LocalGround provides p.ground, LocalPaint provides between(smoked(p), clear(p), ink.shade.value)) { ProvideTextStyle(LocalTextStyle.current.copy(color = paint.text), content) } }

/** How light it is behind these panes, 0 to 1: the page drawn once more, as small as a stamp. */
private suspend fun behind(haze: HazeState, panes: Collection<Rect>, ground: Color, layer: GraphicsLayer): Float? = try { val all = panes.filter { it.width >= 1f && it.height >= 1f }
    if (all.isEmpty()) null else { val r = Rect(all.minOf { it.left }, all.minOf { it.top }, all.maxOf { it.right }, all.maxOf { it.bottom }); val parts = haze.areas.filter { it.contentLayer?.isReleased == false && it.positionOnScreen.isSpecified }.sortedBy { it.zIndex }
        if (parts.isEmpty()) null else { layer.record(Density(1f), LayoutDirection.Ltr, IntSize(32, 10)) { drawRect(ground); for (x in parts) scale(32f / r.width, 10f / r.height, Offset.Zero) { translate(x.positionOnScreen.x - r.left, x.positionOnScreen.y - r.top) { drawLayer(x.contentLayer!!) } } }
            val m = layer.toImageBitmap().toPixelMap(); var sum = 0f; for (y in 0 until m.height) for (x in 0 until m.width) sum += m[x, y].luminance(); sum / (m.width * m.height) } } }
    catch (e: CancellationException) { throw e } catch (e: Exception) { null }

/**
 * A pill, a round button or a card of the bar's own glass, whatever it holds: `Smoked(Modifier.height(48.dp)) { Row { … } }`.
 * Three things to know. What should shine through has to be a `hazeSource` of the state in LocalHaze, and must not hold the pill itself. Inside, `paint` is black or white by what lies behind it.
 * And each one is a live blur of its own: buttons that stand together share one pill. Several pills in one `OnSmoke { }` turn black or white together.
 */
@Composable
fun Smoked(modifier: Modifier = Modifier, words: Boolean = false, corner: Dp = Dp.Unspecified, lift: Dp = 10.dp, align: Alignment = Alignment.Center, content: @Composable BoxScope.() -> Unit) = Box(modifier, align) { val pill = @Composable { SmokePane(words, lift, corner); content() }; if (LocalInk.current != null) pill() else OnSmoke { pill() } }

/**
 * The pane itself, laid under what a bar holds. It steps down with the device: a live blur with a lens, a live blur, clear glass without either, and a solid pane when the glass is switched off.
 * It has a switch of its own and does not ask whether sheets are frosted.
 */
@Composable
fun BoxScope.SmokePane(/** Words stand on it: what lies behind melts further, so that the two are never read together. */ words: Boolean = false, lift: Dp = 10.dp, /** Of a card; left out, the ends are round. */ corner: Dp = Dp.Unspecified) {
    val shape = if (corner.isSpecified) RoundedCornerShape(corner) else CircleShape
    val app = LocalApp.current; val haze = LocalHaze.current; val d by app.library.data.collectAsState(); val glass = d.settings.navigationGlass; val ground = LocalGround.current
    val live = glass && haze != null && app.platform.blurs && !app.light && LocalForm.current != Form.Tv
    val lens = remember(live) { if (live) app.platform.lens() else null }
    val own = remember { Any() }; val ink = LocalInk.current; val theme = paint.dark; val shade = { ink?.shade?.value ?: if (theme) 0f else 1f }
    if (ink != null) DisposableEffect(ink, live) { ink.watched = live; onDispose { ink.panes.remove(own) } }
    if (ink != null) Box(Modifier.matchParentSize().onGloballyPositioned { ink.panes[own] = Rect(it.positionInWindow(), it.size.toSize()) })
    if (live) Box(Modifier.matchParentSize().shadow(lift, shape, clip = false).clip(shape)
        .then(if (lens != null) Modifier.graphicsLayer { if (size.minDimension >= 2f) { val side = minOf(size.minDimension, 52.dp.toPx()); renderEffect = lens.of(size.width, size.height, side * 0.40f, side * 0.46f, if (words) Smoke.WORDS else Smoke.SIGNS, if (corner.isSpecified) corner.toPx() else size.minDimension / 2, shade(), if (words) Smoke.FLOOR_WORDS else Smoke.FLOOR) } } else Modifier)
        .hazeEffect(haze!!) { blurRadius = (if (skiko) 0.65.dp else 1.8.dp) * if (words) 3.8f else 1f; noiseFactor = 0f; inputScale = if (skiko) HazeInputScale.Fixed(0.5f) else HazeInputScale.Auto; backgroundColor = ground; tints = if (lens != null) emptyList() else listOf(HazeTint(veil(words, shade()))) })
    else Box(Modifier.matchParentSize().clip(shape).drawBehind { drawRect(if (glass) veil(words, shade()) else lerp(Smoke.Solid, Smoke.SolidLight, shade())) })
    Box(Modifier.matchParentSize().smokeRim(corner, shade))
}
internal fun veil(words: Boolean, x: Float) = lerp(Color(0xFF060709).copy(if (words) Smoke.KEEPS_WORDS else Smoke.KEEPS), Color.White.copy(if (words) Smoke.VEIL_WORDS else Smoke.VEIL), x)

/** The body of the glass gets darker right before its edge, and the edge catches a hair of light, most of it above. On a light page a hair of shade says where it ends. */
internal fun Modifier.smokeRim(corner: Dp, bright: () -> Float): Modifier = drawWithCache {
    val r = if (corner.isSpecified) minOf(corner.toPx(), size.minDimension / 2) else size.minDimension / 2; val fine = 0.9.dp.toPx(); val band = 4.5.dp.toPx()
    fun rim(a: Float, b: Float, c: Float) = Brush.verticalGradient(0f to Color.White.copy(a), 0.3f to Color.White.copy(b), 0.7f to Color.White.copy(b), 1f to Color.White.copy(c))
    val light = rim(0.30f, 0.10f, 0.36f); val white = rim(1f, 0.62f, 0.95f)
    val sheen = Brush.verticalGradient(0f to Color.White.copy(0.07f), 0.5f to Color.White.copy(0.015f), 1f to Color.Transparent)
    // The light comes from the upper left and leaves at the lower right: there the edge gleams.
    val reach = minOf(size.width * 0.34f, size.height * 2.4f) / size.width; val gleam = Brush.linearGradient(0f to Color.White.copy(0.62f), reach to Color.Transparent, 1f - reach to Color.Transparent, 1f to Color.White.copy(0.52f), start = Offset.Zero, end = Offset(size.width, size.height))
    onDrawBehind { val x = bright()
        fun line(w: Float, at: Float, brush: Brush, a: Float) { if (a > 0.004f) drawRoundRect(brush, Offset(at, at), Size(size.width - 2 * at, size.height - 2 * at), CornerRadius(r - at), alpha = a, style = Stroke(w)) }
        drawRoundRect(sheen, Offset.Zero, size, cornerRadius = CornerRadius(r)); val black = SolidColor(Color.Black)
        for (k in 1..3) { val w = band * k / 3; line(w, w / 2, black, 0.16f + (0.022f - 0.16f) * x) }
        line(fine, fine / 2, light, 1f - x); line(fine * 1.25f, fine * 0.62f, gleam, 1f - x); line(fine, -fine / 2, black, 0.16f * x); line(fine * 1.2f, fine * 0.6f, white, x)
    }
}
