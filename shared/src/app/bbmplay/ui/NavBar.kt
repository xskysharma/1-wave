package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.bbmplay.audio.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import java.time.*
import androidx.compose.ui.input.nestedscroll.*

internal class Tab(val page: Page, private val named: String, val icon: ImageVector) { val name get() = tr(named) }
internal val tabs = listOf(Tab(Page.Home, word("Home"), Icons.Rounded.Home), Tab(Page.Explore, word("Explore"), Icons.Rounded.Explore), Tab(Page.Mine, word("Library"), Icons.Rounded.LibraryMusic))

/** The measures of the bar at the foot. They are the same on every page. */
internal object Bar { val Tall = 50.dp; val Wide = 54.dp; /** A sign in it. */ val Sign = 25.dp; /** From the rim to the lit capsule. */ val Inset = 4.dp; val Song = 66.dp; val Gap = 8.dp; val Below = 8.dp; /** One sign, when song and signs share a line. */ val Close = 45.dp }

/** How far the floating bar is drawn together: it follows the hand while a page is scrolled and settles on one side when it rests. */
internal class Fold(private val reach: Float, private val fixed: Boolean = false) : NestedScrollConnection { var goal by mutableFloatStateOf(0f); var down = false
    /** Counts up while a page moves behind the bar. */
    var stirs by mutableIntStateOf(0); private set
    /** The first and the last bit of the way move nothing: a resting finger never makes the bar tremble. */
    val drawn get() = ((goal - EDGE) / (1 - 2 * EDGE)).coerceIn(0f, 1f)
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (consumed != Offset.Zero) stirs++; if (fixed) return Offset.Zero; if (consumed.y != 0f) { down = consumed.y < 0; goal = (goal - consumed.y / reach).coerceIn(0f, 1f) }; if (available.y > 0) goal = 0f; return Offset.Zero } }
private const val EDGE = 0.15f
@Composable internal fun rememberFold(app: Bbm): Fold { val den = LocalDensity.current; val desk = LocalForm.current == Form.Desk
    // In a window there is room for everything, and a wheel goes to and fro in small steps: there the bar stands still, and with it the glass.
    val f = remember(den, desk) { Fold(with(den) { 84.dp.toPx() }, desk) }; LaunchedEffect(app.nav.current.key, app.nav.rise) { f.goal = 0f }
    LaunchedEffect(f) { snapshotFlow { f.goal }.collectLatest { if (it > 0f && it < 1f) { delay(150); if (f.down && it > EDGE) f.goal = 1f else if (!f.down && it < 1 - EDGE) f.goal = 0f } } }; return f }

/**
 * The bar at the foot of every page: a pane of clear glass with all destinations and the search, and the song on a pane of its own.
 * The song floats above; while a page is read, the signs move together and the song comes down beside them. No sign ever leaves the bar.
 * [flat]: all in one line from the start, where the screen is wide. [held]: together all the time, where it is low.
 */
@Composable
internal fun FootBar(app: Bbm, fold: Fold, l: List<Tab>, modifier: Modifier, tall: Dp = Bar.Tall, song: Dp = Bar.Tall, each: Dp = 1000.dp, flat: Boolean = false, held: Boolean = false, player: @Composable (State<Float>, Dp) -> Unit) = OnSmoke({ fold.stirs }) {
    val q by app.player.queue.collectAsState(); val plays = q.current != null; val still = LocalStill.current; val n = l.size + 1
    val up = animateFloatAsState(if (plays) 1f else 0f, if (still) snap() else Springs.soft, label = "song")
    val drawn = animateFloatAsState(if (held) 1f else if (flat) 0f else fold.drawn, if (still) snap() else spring(0.88f, 420f), label = "bars")
    // Without a song there is nothing to make room for.
    val k = remember { derivedStateOf { (drawn.value * up.value).coerceIn(0f, 1f) } }
    val one by remember { derivedStateOf { k.value > 0.5f } }
    BoxWithConstraints(modifier) { val room = maxWidth; val close = Bar.Close * n; val full = minOf(room, each * n)
        Layout({ TabBar(app, l); Box(Modifier.graphicsLayer { alpha = up.value.coerceIn(0f, 1f) }) { if (plays) player(k, if (flat) room - full - Bar.Gap else if (one) room - close - Bar.Gap else room) } }) { parts, c ->
            val w = c.maxWidth; val g = Bar.Gap.roundToPx(); val u = up.value.coerceIn(0f, 1f); val b = tall.roundToPx(); val s = song.roundToPx()
            fun mix(a: Int, z: Int, x: Float) = (a + (z - a) * x).roundToInt()
            if (flat) { val wide = full.roundToPx(); val bar = parts[0].measure(Constraints.fixed(wide, b)); val sound = parts[1].measure(Constraints.fixed((w - wide - g).coerceAtLeast(b), s)); val h = if (plays) maxOf(b, s) else b
                layout(w, h) { bar.place(mix((w - wide) / 2, 0, u), (h - b) / 2); sound.place(wide + g, (h - s) / 2) } }
            else { // First they make room for each other sideways, then the song comes down: the panes never cross.
                val aside = (k.value / 0.6f).coerceIn(0f, 1f); val down = ((k.value - 0.45f) / 0.55f).coerceIn(0f, 1f); val z = close.roundToPx(); val a = full.roundToPx()
                val bar = parts[0].measure(Constraints.fixed(mix(a, z, aside), b)); val sh = mix(s, b, down); val sound = parts[1].measure(Constraints.fixed(mix(w, w - z - g, aside).coerceAtLeast(b), sh)); val rise = ((sh + g) * (1 - down) * u).roundToInt()
                layout(w, b + rise) { bar.place(mix((w - a) / 2, 0, aside), rise); sound.place(mix(0, z + g, aside), 0) } } } }
}
/** The signs, and the lit capsule that glides between them. The search is the last of them. */
@Composable
private fun TabBar(app: Bbm, l: List<Tab>) { val menu = LocalMenu.current; val nav = app.nav
    val at = if (nav.spot) l.size else l.indexOfFirst { it.page == nav.current.page }.let { if (it >= 0) it else l.indexOfFirst { t -> t.page == nav.tab } }
    Box(Modifier.fillMaxSize()) { SmokePane()
        Glider(l.size + 1, at, Modifier.fillMaxSize().padding(horizontal = Bar.Inset), glass = true, inset = Bar.Inset, name = { l.getOrNull(it)?.name ?: tr("Search") },
            onPick = { i -> l.getOrNull(i)?.let { nav.go(it.page) } ?: run { nav.spot = true } },
            onHold = { i -> if (i == l.size) menu(searches(app)) else if (i < 3) menu(more(app, i, menu)) },
            lit = { i -> val t = l.getOrNull(i); val c = paint.text; if (t?.page == Page.SettingsPage) Sign(true, true, Bar.Sign, c) { Ic(t.icon, Bar.Sign, c) } else if (t == null) WaveRing(Bar.Sign + 1.dp) else Ic(BarIcons.lit(t.page), Bar.Sign, c) }) { i, c -> val t = l.getOrNull(i); if (t == null) WaveRing(Bar.Sign + 1.dp) else Sign(t.page == Page.SettingsPage, false, Bar.Sign, c) { Ic(t.icon, Bar.Sign, c) } } } }

/** The signs of the bar as they stand in the lit capsule: filled, or in a stronger line where there is nothing to fill. */
private object BarIcons {
    private fun make(name: String, d: String, full: Boolean, line: Float) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(androidx.compose.ui.graphics.vector.addPathNodes(d), PathFillType.EvenOdd, fill = if (full) SolidColor(Color.Black) else null, stroke = if (line > 0f) SolidColor(Color.Black) else null, strokeLineWidth = line, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    private val home by lazy { make("HomeLit", "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H15.2v-6.4a.9 .9 0 0 0-.9-.9h-4.6a.9 .9 0 0 0-.9 .9V21H5a2 2 0 0 1-2-2z", true, 1.2f) }
    private val explore by lazy { make("ExploreLit", "M1 12a11 11 0 1 0 22 0a11 11 0 1 0 -22 0zM16.9 7.1l-2.3 6.1a2.4 2.4 0 0 1-1.4 1.4L7.1 16.9l2.3-6.1a2.4 2.4 0 0 1 1.4-1.4z", true, 0f) }
    private val library by lazy { make("LibraryLit", "M4 2.6h1.6v18.8h-1.6a1.4 1.4 0 0 1-1.4-1.4v-16a1.4 1.4 0 0 1 1.4-1.4zM7.4 2.6h2.6a1.4 1.4 0 0 1 1.4 1.4v16a1.4 1.4 0 0 1-1.4 1.4h-2.6zM20.4 18.9c.2.5-.1 1.1-.6 1.3l-1.9.7c-.5.2-1.1-.1-1.3-.6L12.6 7.6L13.4 3.8l.8-.3c.5-.2 1.1.1 1.3.6Z", true, 0.8f) }
    private val radio by lazy { make("RadioLit", "M16.247 7.761a6 6 0 0 1 0 8.478M19.075 4.933a10 10 0 0 1 0 14.134M4.925 19.067a10 10 0 0 1 0-14.134M7.753 16.239a6 6 0 0 1 0-8.478M10.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", false, 2.7f) }
    private val studio by lazy { make("StudioLit", "M10 5H3M12 19H3M14 3v4M16 17v4M21 12h-9M21 19h-5M21 5h-7M8 10v4M8 12H3", false, 2.8f) }
    fun lit(p: Page): ImageVector = when (p) { Page.Home -> home; Page.Explore -> explore; Page.Mine -> library; Page.RadioPage -> radio; Page.Studio -> studio; else -> tabs.firstOrNull { it.page == p }?.icon ?: explore }
}
private fun searches(app: Bbm) = Menu.Quick(tr("Search"), acts = listOfNotNull(if (app.platform.hasVoice) QuickAct(Icons.Rounded.Mic, tr("Speak")) { app.platform.listen { w -> app.nav.ask = w; app.nav.spot = true } } else null) + app.library.data.value.searches.take(4).map { w -> QuickAct(Icons.Rounded.History, w) { app.nav.ask = w; app.nav.spot = true } } + QuickAct(Icons.Rounded.Download, tr("Downloads")) { app.nav.go(Page.Mine2("downloads")) })
/** What a longer press on a tab offers. */
internal fun more(app: Bbm, i: Int, menu: (Menu?) -> Unit): Menu { val d = app.library.data.value; fun go(p: Page): () -> Unit = { app.nav.go(p) }
    return when (i) { 0 -> Menu.Quick(tr("Start something"), acts = listOfNotNull(if (d.recent.isEmpty() && app.player.queue.value.current == null) null else QuickAct(Icons.Rounded.PlayArrow, tr("Resume playback")) { app.continueListening() }, if (d.liked.isEmpty()) null else QuickAct(Icons.Rounded.Shuffle, tr("Shuffle liked songs"), songCount(d.liked.size)) { app.player.play(d.liked, 0, word("Liked songs"), shuffle = true) }, if (d.downloads.isEmpty()) null else QuickAct(Icons.Rounded.Download, tr("Shuffle downloads"), tr("Plays without a network")) { app.player.play(d.downloads.values.map { it.track }, 0, word("Downloads"), shuffle = true) }, QuickAct(Icons.Rounded.Insights, tr("In numbers"), null, go = go(Page.Rotation)), QuickAct(Icons.Rounded.Tune, tr("Studio"), go = go(Page.Studio)), QuickAct(Icons.Rounded.Settings, tr("Settings"), go = go(Page.SettingsPage))))
        1 -> Menu.Quick(tr("Explore"), acts = listOf(QuickAct(Icons.Rounded.Radio, tr("Radio"), tr("Live from everywhere"), go = go(Page.RadioPage)), QuickAct(Icons.Rounded.Stadium, tr("Free FLAC music"), tr("Concerts and albums"), go = go(Page.ConcertsPage)), QuickAct(Icons.Rounded.Search, tr("Search")) { app.nav.spot = true }))
        else -> Menu.Quick(tr("Library"), acts = listOf(QuickAct(Icons.Rounded.Favorite, tr("Liked songs"), go = go(Page.Mine2("liked"))), QuickAct(Icons.Rounded.Download, tr("Downloads"), go = go(Page.Mine2("downloads"))), QuickAct(Icons.Rounded.Folder, tr("On this device"), go = go(Page.Mine2("own"))), QuickAct(Icons.Rounded.Add, tr("New playlist"), stays = true) { menu(Menu.Name(null)) }, QuickAct(Icons.Rounded.FileDownload, tr("Bring playlists"), tr("From Spotify, Apple Music, Deezer and others"), go = go(Page.ImportPage())))) } }
/** Gives its room away while the bar draws together. It gets smaller and fades as a whole: a layer as wide as the room that is left would cut the sign in two. */
private fun Modifier.yields(k: State<Float>) = layout { m, c -> val p = m.measure(c); val w = (p.width * (1f - (k.value / 0.6f).coerceIn(0f, 1f))).roundToInt(); layout(w, p.height) { p.placeWithLayer((w - p.width) / 2, 0) { val x = (1f - k.value * 1.8f).coerceIn(0f, 1f); alpha = x; scaleX = 0.6f + 0.4f * x; scaleY = scaleX } } }
/** Letters on a pane of fixed height grow with the system's only as far as two lines fit; the full player shows them as large as asked for. */
@Composable private fun Fitting(content: @Composable () -> Unit) { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f)), content) }

/** The song at the foot of the page. Sweep sideways for the next one, upwards for the player. [k]: how far it has come down beside the signs. */
@Composable
internal fun MiniPlayer(app: Bbm, k: State<Float>) {
    val q by app.player.queue.collectAsState(); val s by app.player.state.collectAsState(); val t = q.current ?: return; val p = paint; val menu = LocalMenu.current; val pos = rememberPosition(500)
    val small by remember(k) { derivedStateOf { k.value > 0.62f } }
    Box(Modifier.fillMaxSize().origin().seekSurface(t, tr("Open the player"), hold = { menu(Menu.ForSong(t, playing = true)) }) { app.nav.show() }
        .pointerInput(t.id) {
            var rise = 0f
            detectVerticalDragGestures(onDragStart = { rise = 0f },
                onDragEnd = { if (rise >= 30.dp.toPx()) app.nav.show() }) { c, dy ->
                c.consume()
                rise -= dy
            }
        }
        .sweep { step ->
            if (step > 0) app.player.next() else app.player.previous()
            true
        }) { SmokePane(words = true)
        Row(Modifier.fillMaxSize().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                // The song's way round its own picture.
                Box(Modifier.size(40.dp).drawBehind { val w = 2.dp.toPx(); val dur = app.player.durationMs; val v = if (dur > 0) (pos.value.toFloat() / dur).coerceIn(0f, 1f) else 0f; val o = Offset(w / 2, w / 2); val z = Size(size.width - w, size.height - w); drawArc(p.text.copy(0.18f), 0f, 360f, false, o, z, style = Stroke(w)); drawArc(p.accent, -90f, 360f * v, false, o, z, style = Stroke(w, cap = StrokeCap.Round)) }, contentAlignment = Alignment.Center) { Art(t.art, Modifier.size(34.dp).origin(true), CircleShape, 320, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote) }
                Spacer(Modifier.width(9.dp)); Fitting { Column { T(t.title, Type.item.copy(fontSize = 14.5.sp, lineHeight = 18.sp)); val e = s.error; T(e ?: t.artist, Type.small.copy(fontSize = 12.sp, lineHeight = 15.sp), color = if (e != null) p.text else p.soft) } } }
            if (!small) Box(Modifier.yields(k)) { Heart(t, 44.dp) }; PlayPause(44.dp, Color.Transparent, p.text); if (!small) Box(Modifier.yields(k)) { RoundB(Icons.Rounded.SkipNext, tr("Next"), 44.dp, 24.dp) { app.player.next() } }
        }
    }
}
