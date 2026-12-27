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

/** The whole app, in the shape that fits the screen: a closed flip phone, a passport-shaped one, an open fold, a tablet, a window, a television. */
@Composable
fun BbmApp(app: Bbm, form: Form = app.platform.form, still: Boolean = false, start: Menu? = null) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val low = maxHeight < 560.dp && form != Form.Tv; val wide = form == Form.Tv || maxWidth >= 600.dp && maxHeight >= 330.dp
    CompositionLocalProvider(LocalApp provides app) {
        val q by app.player.queue.collectAsState(); val playing = rememberTones(q.current?.art); val page = app.nav.current.page
        // An album's page takes the album's colours, everything else those of the song that plays.
        val here = when (page) { is Page.Opened -> rememberTones(page.card.art); is Page.ArtistPage -> rememberTones(page.art); else -> null }
        BbmTheme(app, form, wide, here ?: playing, still, low, if (form == Form.Desk) magnify(maxWidth.value, maxHeight.value) else if (form == Form.Phone) fit(minOf(maxWidth, maxHeight).value) else 1f) {
            // The app comes in softly when it opens, and leaves the same way.
            val door = remember { Animatable(if (still || app.opened) 1f else 0f) }; LaunchedEffect(app.leaving) { app.opened = true; if (app.leaving) door.animateTo(0f, tween(130, easing = FastOutLinearInEasing)) else door.animateTo(1f, spring(0.9f, 300f, 0.001f)) }
            val sheets = remember { mutableStateListOf<Menu>().apply { start?.let(::add) } }; val menu = sheets.lastOrNull(); val haze = remember { HazeState() }; val tv = form == Form.Tv; val root = remember { FocusRequester() }
            LaunchedEffect(app.updates.shown) { if (app.updates.shown) { if (Menu.Update !in sheets) sheets += Menu.Update; app.updates.shown = false; app.updates.card = false } }
            LaunchedEffect(app.askLock) { if (app.askLock) { app.askLock = false; app.library.settings { it.copy(lockAsked = true) }; sheets += Menu.Ask("A full-screen player on the lock screen?", "The cover can fill your locked screen while music plays. Android asks for one permission: turn on Display over other apps for 1-wave. On OPPO, OnePlus and vivo, also allow Show on lock screen if you find it there.", "Allow") { app.platform.allowLock() } } }
            // When a pane closes, the remote is back where it was before.
            SideEffect { if (app.nav.menu != (menu != null)) app.nav.menu = menu != null; app.nav.shut = { sheets.removeLastOrNull() } }
            val covered = menu != null || app.nav.open && q.current != null || app.nav.spot; var was by remember { mutableStateOf(false) }; if (tv) LaunchedEffect(covered, app.updates.card) { if (app.updates.card && !covered) { delay(700); app.updates.card = false; sheets += Menu.Update } }; if (tv) LaunchedEffect(covered) { if (!covered && was) repeat(30) { delay(60); if (app.nav.barred && app.nav.controls?.invoke() == true) { app.nav.barred = false; was = false; return@LaunchedEffect }; if (app.nav.page?.invoke() == true || app.nav.page == null && runCatching { root.requestFocus() }.getOrDefault(false)) { was = false; return@LaunchedEffect } }; was = covered }
            CompositionLocalProvider(LocalMenu provides { x -> if (x == null) sheets.clear() else if (sheets.lastOrNull() != x) sheets += x }, LocalHaze provides haze) { val top = remember { HazeState() }; var veil by remember { mutableStateOf(false) }; LaunchedEffect(menu != null) { if (menu != null) veil = true else { delay(320); veil = false } }; SideEffect { app.nav.roomy = wide }
                val lead = LocalKeys.current; Box(Modifier.fillMaxSize().background(paint.ground).graphicsLayer { val k = door.value; if (k < 0.999f || k > 1.001f) { alpha = k.coerceIn(0f, 1f); val z = 0.94f + 0.06f * k; scaleX = z; scaleY = z } }.onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && (e.key == Key.Tab || e.key == Key.DirectionUp || e.key == Key.DirectionDown || e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) lead.value = true; if (menu != null) false else shortcut(app, form, e) }.onKeyEvent { e -> if (form == Form.Desk && e.type == KeyEventType.KeyDown && e.key == Key.Spacebar && menu == null && !app.nav.spot) { app.player.toggle(); true } else false }.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) lead.value = false; if (e.type == PointerEventType.Press && e.buttons.isBackPressed) { e.changes.forEach { it.consume() }; app.nav.back() } } } }) {
                    // The page steps back a little while the player lies over it.
                    // Sheets are glass over all that lies below them, the player included.
                    Box(Modifier.fillMaxSize().then(if (veil && !tv && app.platform.blurs) Modifier.hazeSource(top) else Modifier)) {
                    val away by animateFloatAsState(if (app.nav.open && q.current != null) 1f else 0f, if (still) snap() else Springs.soft, label = "away")
                    Box(Modifier.fillMaxSize().then(if (tv) Modifier.focusRequester(root).focusRestorer().focusGroup() else Modifier.graphicsLayer { val pull = if (app.nav.peels == "page") app.nav.peel else 0f; if (away > 0.001f || pull > 0.001f) { val z = 1f - 0.05f * away - 0.06f * pull; scaleX = z; scaleY = z; alpha = 1f - 0.3f * away; translationX = 26.dp.toPx() * pull; if (pull > 0.001f) { shape = RoundedCornerShape(30.dp); clip = true } } })) { when { tv -> TvShell(app); wide -> WideShell(app); else -> PhoneShell(app) } }
                    AnimatedVisibility(app.nav.open && q.current != null, enter = slideInVertically(spring(0.88f, 260f)) { it } + fadeIn(tween(120)), exit = slideOutVertically(spring(1f, 420f)) { it } + fadeOut(tween(300))) { NowPlaying(playing, (if (app.nav.open) Modifier.stay() else Modifier).graphicsLayer { val pull = if (app.nav.peels == "player") app.nav.peel else 0f; if (pull > 0.001f) { val z = 1f - 0.10f * pull; scaleX = z; scaleY = z; translationY = size.height * 0.10f * pull; shape = RoundedCornerShape(36.dp * pull.coerceAtMost(1f)); clip = true } }.pointerInput(Unit) { detectTapGestures { } }) { app.nav.close() } }
                    }
                    LoadBubble(app, if (tv) 96.dp else if (wide) if (this@BoxWithConstraints.maxWidth >= 1180.dp || low) 100.dp else 180.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (q.current != null) 150.dp else 82.dp)
                    if (!tv) UpdateCard(app, if (wide) if (this@BoxWithConstraints.maxWidth >= 1180.dp || low) 100.dp else 180.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (q.current != null && !low) 150.dp else 82.dp, !covered)
                    Spotlight(app)
                    CompositionLocalProvider(LocalHaze provides top, LocalPaint provides if (app.nav.open && q.current != null) staged(paint) else paint) { ProvideTextStyle(LocalTextStyle.current.copy(color = paint.text)) { MenuHost(menu, { sheets.removeLastOrNull() }) { sheets.clear() } } }
                    Kiss(app, app.kissHeld)
                    Island(app)
                }
            }
        }
    }
}
/** On a 4K or 8K screen without scaling of its own everything would be tiny: from there on it grows with the window. */
fun magnify(w: Float, h: Float): Float = Math.pow(minOf(w / 2560.0, h / 1440.0).coerceAtLeast(1.0), 1.3).toFloat().coerceAtMost(4.2f)
/** Every phone shows as much as a large one: on a slim screen, or one set to large display, everything draws together a little, by itself. */
fun fit(short: Float): Float = if (short < 410f) (short / 410f).coerceAtLeast(0.94f) else 1f
/** Arrow keys don't leave this pane. */
fun Modifier.stay(): Modifier = focusProperties { onExit = { cancelFocusChange() } }.focusGroup()

private fun shortcut(app: Bbm, form: Form, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    val cmd = e.isCtrlPressed || e.isMetaPressed
    when (e.key) {
        Key.MediaPlayPause -> app.player.toggle(); Key.MediaPlay -> app.player.resume(); Key.MediaPause, Key.MediaStop -> app.player.pause(); Key.MediaNext -> app.player.next(); Key.MediaPrevious -> app.player.previous()
        Key.MediaFastForward -> app.player.seek(app.player.positionMs + 10_000); Key.MediaRewind -> app.player.seek((app.player.positionMs - 10_000).coerceAtLeast(0))
        Key.ChannelUp -> if (form == Form.Tv && app.nav.current.page != Page.Studio) app.player.next() else return false
        Key.ChannelDown -> if (form == Form.Tv && app.nav.current.page != Page.Studio) app.player.previous() else return false
        Key.Captions -> if (app.player.queue.value.current != null) { if (app.nav.open && app.nav.side == "lyrics") app.nav.side = "cover" else app.nav.show("lyrics") } else return false
        Key.Escape, Key.Back -> return app.nav.back()
        Key.DirectionRight -> if (cmd) app.player.next() else return false
        Key.DirectionLeft -> if (cmd) app.player.previous() else if (e.isAltPressed) app.nav.back() else return false
        Key.DirectionUp -> if (cmd) app.player.volume((app.library.data.value.settings.volume + 0.05f).coerceAtMost(1f)) else return false
        Key.DirectionDown -> if (cmd) app.player.volume((app.library.data.value.settings.volume - 0.05f).coerceAtLeast(0f)) else return false
        Key.F, Key.K -> if (cmd) { app.nav.open = false; app.nav.spot = !app.nav.spot } else return false
        Key.L -> if (cmd) { if (app.nav.side == "lyrics") app.nav.side = if (app.nav.open) "cover" else null else { app.nav.side = "lyrics"; if (!app.nav.roomy) app.nav.open = true } } else return false
        Key.Q -> if (cmd) { if (app.nav.side == "queue") app.nav.side = if (app.nav.open) "cover" else null else { app.nav.side = "queue"; if (!app.nav.roomy) app.nav.open = true } } else return false
        Key.D -> if (cmd) { app.player.queue.value.current?.let { app.like(it) } } else return false
        Key.S -> if (cmd) app.player.toggleShuffle() else return false
        Key.R -> if (cmd) app.player.cycleRepeat() else return false
        Key.M -> if (cmd && form == Form.Desk) { val v = app.library.data.value.settings.volume; app.player.volume(if (v > 0.001f) 0f else 0.8f) } else return false
        Key.P -> if (cmd && e.isShiftPressed && app.platform.floats) app.platform.float() else if (cmd) app.player.toggle() else return false
        Key.One -> if (cmd) app.nav.go(Page.Home) else return false
        Key.Two -> if (cmd) app.nav.go(Page.Explore) else return false
        Key.Three -> if (cmd) app.nav.go(Page.Mine) else return false
        Key.Four -> if (cmd) app.nav.go(Page.RadioPage) else return false
        Key.Five -> if (cmd) app.nav.go(Page.Studio) else return false
        Key.Six -> if (cmd) app.nav.go(Page.SettingsPage) else return false
        Key.Menu, Key.Info -> if (form == Form.Tv) { app.player.queue.value.current?.let { app.nav.open = true } ?: return false } else return false
        else -> return false
    }
    return true
}

/** The pages, each remembering where it was scrolled to and what the remote was on. */
@Composable
private fun Pages(app: Bbm, modifier: Modifier = Modifier) {
    val keep = rememberSaveableStateHolder(); val now = app.nav.current; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val den = LocalDensity.current
    LaunchedEffect(now.key) { app.nav.under = false }
    AnimatedContent(now, modifier, transitionSpec = { if (still) EnterTransition.None togetherWith ExitTransition.None else { val d = if (app.nav.forward) 1 else -1; // The new page is there from the first picture on and only settles: the screen is never empty in between.
        val x = with(den) { (if (tv) 26.dp else 34.dp).roundToPx() }; (fadeIn(tween(130, easing = LinearOutSlowInEasing), 0.45f) + slideInHorizontally(spring(1f, 700f)) { x * d }) togetherWith fadeOut(tween(70, easing = LinearEasing)) using null } }, contentKey = { it.key }, label = "page") { e ->
        keep.SaveableStateProvider(e.key) {
            val f = remember { FocusRequester() }
            val spot = remember { mutableStateOf<FocusRequester?>(null, neverEqualPolicy()) }
            if (tv) { val enter = remember { { val s = spot.value; s != null && runCatching { s.requestFocus() }.getOrDefault(false) || runCatching { f.requestFocus() }.getOrDefault(false) } }; DisposableEffect(e.key) { app.nav.page = enter; onDispose { if (app.nav.page === enter) app.nav.page = null } }; LaunchedEffect(Unit) { app.nav.waits = true; repeat(330) { delay(90); if (!app.nav.waits) return@LaunchedEffect; if (runCatching { f.requestFocus() }.getOrDefault(false)) { app.nav.waits = false; return@LaunchedEffect } } } }
            Box(if (tv) Modifier.focusRequester(f).focusRestorer().focusGroup() else Modifier) { CompositionLocalProvider(LocalSpot provides if (tv) spot else null, LocalPage provides true) { PageView(e.page) } }
        }
    }
}

private class Tab(val page: Page, val name: String, val icon: ImageVector)
private val tabs = listOf(Tab(Page.Home, "Home", Icons.Rounded.Home), Tab(Page.Explore, "Explore", Icons.Rounded.Explore), Tab(Page.Mine, "Library", Icons.Rounded.LibraryMusic))

/** How far the floating bar is drawn together: it follows the hand while a page is scrolled and settles on one side when it rests. */
private class Fold(private val reach: Float, private val fixed: Boolean = false) : NestedScrollConnection { var goal by mutableFloatStateOf(0f); var down = false
    /** The first and the last bit of the way move nothing: a resting finger never makes the bar tremble. */
    val drawn get() = ((goal - EDGE) / (1 - 2 * EDGE)).coerceIn(0f, 1f)
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (fixed) return Offset.Zero; if (consumed.y != 0f) { down = consumed.y < 0; goal = (goal - consumed.y / reach).coerceIn(0f, 1f) }; if (available.y > 0) goal = 0f; return Offset.Zero } }
private const val EDGE = 0.15f
@Composable private fun rememberFold(app: Bbm): Fold { val den = LocalDensity.current; val desk = LocalForm.current == Form.Desk
    // In a window there is room for everything, and a wheel goes to and fro in small steps: there the bar stands still, and with it the glass.
    val f = remember(den) { Fold(with(den) { 84.dp.toPx() }, desk) }; LaunchedEffect(app.nav.current.key, app.nav.rise) { f.goal = 0f }
    LaunchedEffect(f) { snapshotFlow { f.goal }.collectLatest { if (it > 0f && it < 1f) { delay(150); if (f.down && it > EDGE) f.goal = 1f else if (!f.down && it < 1 - EDGE) f.goal = 0f } } }; return f }

/** One hand, one pane of glass. While the page is read the bars draw together into a single line; on small screens they always are. */
@Composable
private fun PhoneShell(app: Bbm) {
    val haze = LocalHaze.current!!; val q by app.player.queue.collectAsState(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val head = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val p = paint; val low = LocalLow.current
    val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 100.dp; val song = q.current != null; val fold = rememberFold(app)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().hazeSource(haze)) { Aurora(); CompositionLocalProvider(LocalHead provides head, LocalFoot provides foot + 74.dp + if (song && !low) 72.dp else 0.dp) { Pages(app, Modifier.nestedScroll(fold).sweep { w -> val nav = app.nav; if (nav.stack.size > 1) { if (w < 0) nav.back() else false } else { val i = tabs.indexOfFirst { it.page == nav.tab } + w; if (i in tabs.indices) { nav.go(tabs[i].page); true } else false } }) }
            // Whatever runs under the clock melts away before it gets there.
            val bare by animateFloatAsState(if (app.nav.bare || !app.nav.under) 0f else 1f, tween(180), label = "bare"); Box(Modifier.fillMaxWidth().height(head + 16.dp).graphicsLayer { alpha = bare }.background(Brush.verticalGradient(0f to p.ground.copy(0.97f), 0.62f to p.ground.copy(0.90f), 1f to p.ground.copy(0f)))) }
        AnimatedVisibility(!typing, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            Shade(Modifier.padding(horizontal = 14.dp).padding(bottom = foot + 8.dp, top = 26.dp)) { FootBar(app, fold, tabs, 60.dp, 60.dp, 620.dp, flat = false, held = low && song) { _, one -> MiniPlayer(app, one) } }
        }
    }
}
/** The page grows a little dimmer towards the bar that floats over it, and stays in sight. */
@Composable private fun Shade(modifier: Modifier, content: @Composable () -> Unit) { val p = paint; Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to p.ground.copy(0f), 0.5f to p.ground.copy(0.34f), 1f to p.ground.copy(0.80f))).then(modifier), contentAlignment = Alignment.BottomCenter) { content() } }

/** The bar at the foot of every app: a pill of pages, the song, and the search as a button of its own beside them. While a page is scrolled the pages draw together into one button and the song takes the room.
 *  [flat]: all in one line from the start, where the screen is wide. Otherwise the song lies above and comes down between the two. */
@Composable
private fun FootBar(app: Bbm, fold: Fold, l: List<Tab>, tall: Dp, less: Dp, most: Dp, flat: Boolean, held: Boolean = false, each: Dp = 74.dp, names: Boolean = true, player: @Composable (Dp, Boolean) -> Unit) {
    val menu = LocalMenu.current; val q by app.player.queue.collectAsState(); val song = q.current != null; val still = LocalStill.current; val p = paint; val m = animateFloatAsState(if (held) 1f else fold.drawn, if (still) snap() else spring(0.80f, 420f), label = "bars")
    val up = animateFloatAsState(if (song) 1f else 0f, if (still) snap() else Springs.soft, label = "song"); val one by remember(held) { derivedStateOf { held || fold.goal > 0.5f } }
    BoxWithConstraints(Modifier.widthIn(max = most).fillMaxWidth()) { val gap = 9.dp; val room = maxWidth; val wide = if (flat) if (one) room - (less + gap) * 2 else room - each * l.size - tall - gap * 2 else if (one) room - (less + gap) * 2 else room
        Layout({ TabBar(app, m, l, names) { fold.goal = 0f }
            val elev = if (p.dark) 22.dp else 14.dp
            Box(Modifier.fillMaxSize().shadow(elev, CircleShape, ambientColor = Color.Black.copy(0.26f), spotColor = Color.Black.copy(0.36f)).tap(CircleShape, sink = 0.9f, hold = { menu(Menu.Quick("Search", acts = listOfNotNull(if (app.platform.hasVoice) QuickAct(Icons.Rounded.Mic, "Speak") { app.platform.listen { w -> app.nav.ask = w; app.nav.spot = true } } else null) + app.library.data.value.searches.take(4).map { w -> QuickAct(Icons.Rounded.History, w) { app.nav.ask = w; app.nav.spot = true } } + QuickAct(Icons.Rounded.Download, "Downloads") { app.nav.go(Page.Mine2("downloads")) })) }) { app.nav.spot = true }.semantics { contentDescription = "Search" }.glass(CircleShape), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Search, 26.dp, p.text) }
            Box(Modifier.graphicsLayer { alpha = up.value.coerceIn(0f, 1f) }) { if (song) player(wide, one) } }) { parts, c ->
            val w = c.maxWidth; val k = m.value.coerceIn(-0.05f, 1.05f); val g = gap.roundToPx()
            fun mix(a: Int, z: Int) = (a + (z - a) * k).roundToInt()
            val b = mix(tall.roundToPx(), less.roundToPx()); val u = up.value.coerceIn(0f, 1f)
            val full = if (flat) (each.roundToPx() * l.size).coerceAtMost(w - b - g) else w - b - g; val pages = mix(full, b).coerceAtLeast(b); val bar = parts[0].measure(Constraints.fixed(pages, b)); val find = parts[1].measure(Constraints.fixed(b, b))
            if (flat) { val rest = (w - pages - b - 2 * g).coerceAtLeast(b); val s = parts[2].measure(Constraints.fixed(rest, b)); val left = ((w - pages - b - g) / 2f * (1 - u)).roundToInt()
                layout(w, b) { bar.place(left, 0); s.place(left + pages + g, 0); find.place(left + pages + g + ((rest + g) * u).roundToInt(), 0) } }
            // With nothing playing the pages stay in the middle, however small they are.
            else { val rise = ((b + g) * (1 - k) * u).roundToInt().coerceAtLeast(0); val s = parts[2].measure(Constraints.fixed(mix(w, w - 2 * (b + g)).coerceAtLeast(b), b)); layout(w, b + rise) { bar.place(0, rise); find.place(w - b, rise); s.place(mix(0, b + g), 0) } } } }
}
/** The tabs; the lit field slides between them. Drawn together, only the present one is left, and a touch opens them again. */
@Composable
private fun TabBar(app: Bbm, m: State<Float>, l: List<Tab>, names: Boolean, open: () -> Unit) { val p = paint; val menu = LocalMenu.current; val at = l.indexOfFirst { it.page == app.nav.current.page }.let { if (it >= 0) it else l.indexOfFirst { t -> t.page == app.nav.tab } }; val closed by remember { derivedStateOf { m.value > 0.5f } }; val low = LocalLow.current
    Box(Modifier.fillMaxSize().shadow(if (p.dark) 22.dp else 14.dp, CircleShape, ambientColor = Color.Black.copy(0.26f), spotColor = Color.Black.copy(0.36f))) {
        Box(Modifier.matchParentSize().glass(CircleShape))
        if (!closed) Glider(l.size, at, Modifier.fillMaxSize().graphicsLayer { alpha = (1 - m.value * 2f).coerceIn(0f, 1f) }.padding(5.dp), name = { l[it].name }, onPick = { app.nav.go(l[it].page) }, onHold = { i -> if (i < 3) menu(more(app, i, menu)) }) { i, c -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Sign(l[i].page == Page.SettingsPage, i == at, 22.dp, c) { Ic(l[i].icon, 22.dp, c) }; if (names) Spacer(Modifier.height(2.dp)); if (names) T(l[i].name, Type.tag.copy(letterSpacing = 0.sp), color = c) } }
        else Box(Modifier.fillMaxSize().graphicsLayer { alpha = (m.value * 2f - 1f).coerceIn(0f, 1f) }.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Enter && e.changes.first().type == PointerType.Mouse) open() } } }.tap(CircleShape, sink = 0.9f, label = "Pages") { val i = l.indexOfFirst { it.page == app.nav.tab }; app.platform.tick(); if (i < 0) app.nav.go(l[0].page) else if (low) app.nav.go(l[(i + 1) % l.size].page); open() }, contentAlignment = Alignment.Center) { Sign(l.getOrNull(at)?.page == Page.SettingsPage, true, 26.dp, p.accent) { Ic((l.getOrNull(at) ?: l[0]).icon, 26.dp, p.accent) } } } }
/** What a longer press on a tab offers. */
private fun more(app: Bbm, i: Int, menu: (Menu?) -> Unit): Menu { val d = app.library.data.value; fun go(p: Page): () -> Unit = { app.nav.go(p) }
    return when (i) { 0 -> Menu.Quick("Start something", acts = listOfNotNull(QuickAct(Icons.Rounded.Sensors, "My station", "Endless, from what you love") { app.scope.launch { myStation(app) } }, if (d.liked.isEmpty()) null else QuickAct(Icons.Rounded.Shuffle, "Shuffle liked songs", "${d.liked.size} songs") { app.player.play(d.liked, 0, "Liked songs", shuffle = true) }, if (d.downloads.isEmpty()) null else QuickAct(Icons.Rounded.Download, "Shuffle downloads", "Plays without a network") { app.player.play(d.downloads.values.map { it.track }, 0, "Downloads", shuffle = true) }, QuickAct(Icons.Rounded.Insights, "In numbers", null, go = go(Page.Rotation))))
        1 -> Menu.Quick("Explore", acts = listOf(QuickAct(Icons.Rounded.Radio, "Radio", "Live from everywhere", go = go(Page.RadioPage)), QuickAct(Icons.Rounded.Stadium, "Lossless concerts", "Whole shows in FLAC", go = go(Page.ConcertsPage)), QuickAct(Icons.Rounded.Search, "Search") { app.nav.spot = true }))
        else -> Menu.Quick("Library", acts = listOf(QuickAct(Icons.Rounded.Favorite, "Liked songs", go = go(Page.Mine2("liked"))), QuickAct(Icons.Rounded.Download, "Downloads", go = go(Page.Mine2("downloads"))), QuickAct(Icons.Rounded.Folder, "On this device", go = go(Page.Mine2("own"))), QuickAct(Icons.Rounded.Add, "New playlist", stays = true) { menu(Menu.Name(null)) }, QuickAct(Icons.Rounded.FileDownload, "Bring playlists", "From Spotify, Apple Music, Deezer and others", go = go(Page.ImportPage())))) } }
/** The song at the foot of the page. Sweep sideways for the next one, upwards for the player. */
@Composable
private fun MiniPlayer(app: Bbm, small: Boolean) {
    val q by app.player.queue.collectAsState(); val s by app.player.state.collectAsState(); val t = q.current ?: return; val p = paint; val menu = LocalMenu.current; val sc = rememberCoroutineScope(); val x = remember { Animatable(0f) }; val sh = CircleShape; val pos = rememberPosition(500)
    Box(Modifier.fillMaxSize().shadow(if (p.dark) 22.dp else 14.dp, sh, ambientColor = Color.Black.copy(0.26f), spotColor = Color.Black.copy(0.36f)).tap(sh, sink = 0.98f, hold = { menu(Menu.ForSong(t, playing = true)) }, label = "Open the player") { app.nav.show() }
        .pointerInput(Unit) { detectVerticalDragGestures { _, d -> if (d < -14) app.nav.show() } }
        .pointerInput(Unit) { detectHorizontalDragGestures(onDragEnd = { sc.launch { val v = x.value; if (abs(v) > 70.dp.toPx()) { app.platform.tick(); x.animateTo(if (v < 0) -size.width.toFloat() else size.width.toFloat(), tween(120)); if (v < 0) app.player.next() else app.player.previous(); x.snapTo(if (v < 0) size.width * 0.5f else -size.width * 0.5f) }; x.animateTo(0f, Springs.settle) } }, onDragCancel = { sc.launch { x.animateTo(0f) } }) { c, d -> c.consume(); sc.launch { x.snapTo(x.value + d * 0.8f) } } }) {
        Box(Modifier.matchParentSize().glass(sh))
        val dur = app.player.durationMs
        Row(Modifier.fillMaxSize().padding(start = 7.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).graphicsLayer { translationX = x.value; alpha = 1f - (abs(x.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f) }, verticalAlignment = Alignment.CenterVertically) {
                // The song's way round its own picture.
                Box(Modifier.size(50.dp).drawBehind { val w = 2.5.dp.toPx(); val v = if (dur > 0) (pos.value.toFloat() / dur).coerceIn(0f, 1f) else 0f; val o = Offset(w / 2, w / 2); val z = Size(size.width - w, size.height - w); drawArc(p.text.copy(0.14f), 0f, 360f, false, o, z, style = Stroke(w)); drawArc(p.accent, -90f, 360f * v, false, o, z, style = Stroke(w, cap = StrokeCap.Round)) }, contentAlignment = Alignment.Center) { Art(t.art, Modifier.size(42.dp), CircleShape, 240, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote) }
                Spacer(Modifier.width(11.dp)); Column { T(t.title, Type.item.copy(fontSize = if (small) 15.sp else 16.sp)); val e = s.error; if (e != null) T(e, Type.small, color = p.accent) else Names(t, most = 2) } }
            if (!small) Heart(t, 42.dp); PlayPause(42.dp, Color.Transparent, p.text); if (!small) RoundB(Icons.Rounded.SkipNext, "Next", 42.dp, 27.dp) { app.player.next() }
        }
    }
}

/** A tablet, an open fold, a window: the page from edge to edge, and the same floating bar at its foot. */
@Composable
private fun WideShell(app: Bbm) {
    val haze = LocalHaze.current!!; val q by app.player.queue.collectAsState(); val p = paint; val low = LocalLow.current; val fold = rememberFold(app)
    val head = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 100.dp
    val dir = LocalLayoutDirection.current; val cut = WindowInsets.displayCutout.union(WindowInsets.navigationBars).asPaddingValues(); val l = cut.calculateLeftPadding(dir); val r = cut.calculateRightPadding(dir)
    BoxWithConstraints(Modifier.fillMaxSize()) { val side = app.nav.side.takeIf { it != "cover" }; val room = maxWidth > 1180.dp && side != null && q.current != null; val flat = low || maxWidth >= 1180.dp; val m = if (low) 8.dp else 14.dp; val tall = if (low) 56.dp else 72.dp
        val list = if (low) tabs else tabs + listOf(Tab(Page.RadioPage, "Radio", Icons.Rounded.Radio), Tab(Page.Studio, "Studio", Icons.Rounded.Tune), Tab(Page.SettingsPage, "Settings", Icons.Rounded.Settings)); val lift = foot + m + if (flat || q.current == null) tall else tall * 2 + 9.dp
        Box(Modifier.fillMaxSize().hazeSource(haze)) { Aurora()
            Row(Modifier.fillMaxSize().padding(start = l, end = r)) {
                CompositionLocalProvider(LocalHead provides head + if (low) 0.dp else 8.dp, LocalFoot provides lift) { Pages(app, Modifier.weight(1f).fillMaxHeight().nestedScroll(fold)) }
                AnimatedVisibility(room, enter = expandHorizontally(spring(0.9f, 320f)) + fadeIn(), exit = shrinkHorizontally(spring(1f, 420f)) + fadeOut()) { val t = q.current; val sh = RoundedCornerShape(28.dp); Box(Modifier.width(380.dp).fillMaxHeight().padding(top = head + m, bottom = lift + m, end = m).shadow(if (p.dark) 26.dp else 14.dp, sh).then(if (side == "lyrics") Modifier.clip(sh).border(1.dp, Color.White.copy(0.22f), sh) else Modifier.pane(sh))) { if (t != null) { if (side == "queue") QueueView(Modifier.padding(top = 10.dp)) else { Fluid(rememberTones(t.art)); OnStage { LyricsView(t, size = 24f) } } }; RoundB(Icons.Rounded.Close, "Close panel", 34.dp, 18.dp, if (side == "lyrics") Color.White.copy(0.85f) else p.soft, if (side == "lyrics") Color.Black.copy(0.32f) else p.text.copy(0.08f), Modifier.align(Alignment.TopEnd).padding(12.dp)) { app.nav.side = null } } }
            } }
        val whole = maxWidth; AnimatedVisibility(!typing, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            Shade(Modifier.padding(start = l + m, end = r + m, bottom = foot + m, top = 30.dp)) { FootBar(app, fold, list, tall, if (low) 52.dp else 66.dp, if (flat) 1560.dp else 820.dp, flat, each = if (low) 56.dp else 64.dp, names = !low) { w, _ -> PlayerBar(app, w, whole > 1180.dp) } } } }
}
@Composable
private fun PlayerBar(app: Bbm, w: Dp, panel: Boolean) {
    val q by app.player.queue.collectAsState(); val t = q.current ?: return; val p = paint; val d by app.library.data.collectAsState(); val s by app.player.state.collectAsState(); val menu = LocalMenu.current; val nav = app.nav; val pos = rememberPosition(500); val low = LocalLow.current; val slim = w < 600.dp || low; val tight = w < 780.dp; val bit = if (tight) 34.dp else 38.dp; val desk = app.platform.form == Form.Desk
    fun side(x: String) { if (panel) nav.side = if (nav.side == x) null else x else { nav.side = x; nav.open = true } }
    val dur = app.player.durationMs
    Box(Modifier.fillMaxSize().shadow(if (p.dark) 22.dp else 14.dp, CircleShape, ambientColor = Color.Black.copy(0.26f), spotColor = Color.Black.copy(0.36f))) {
    Box(Modifier.matchParentSize().glass(CircleShape))
    Row(Modifier.fillMaxSize().padding(start = if (low) 7.dp else 9.dp, end = if (low) 7.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        // Wide enough: the keys on the left, the song in a pane of its own in the middle, everything else on the right.
        if (!slim) { val far = 38.dp; val roomy = w >= 900.dp
            Row(Modifier.padding(start = 3.dp), verticalAlignment = Alignment.CenterVertically) { if (w >= 800.dp) Way(Icons.Rounded.Shuffle, if (q.shuffled) "Shuffle is on" else "Shuffle", q.shuffled, far, false, false) { app.player.toggleShuffle() }; RoundB(Icons.Rounded.SkipPrevious, "Previous", 42.dp, 28.dp) { app.player.previous() }; PlayPause(50.dp); RoundB(Icons.Rounded.SkipNext, "Next", 42.dp, 28.dp) { app.player.next() }; if (w >= 800.dp) Way(if (q.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat: ${q.repeat.name.lowercase()}", q.repeat != Repeat.Off, far, false, true) { app.player.cycleRepeat() } }
            Spacer(Modifier.width(10.dp)); val sh = RoundedCornerShape(20.dp)
            Row(Modifier.weight(1f).fillMaxHeight().padding(vertical = 6.dp).pane(sh).padding(start = 5.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Art(t.art, Modifier.fillMaxHeight().padding(vertical = 5.dp).aspectRatio(1f).tap(RoundedCornerShape(15.dp), grow = 1.04f, label = "Open the player") { nav.show() }, RoundedCornerShape(15.dp), 240, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f).tap(RoundedCornerShape(8.dp), sink = 0.99f, label = "Open the player") { nav.show() }) { T(t.title, Type.item.copy(fontSize = 14.5.sp, lineHeight = 18.sp)) }; if (!t.live) { Spacer(Modifier.width(8.dp)); TimeText(pos, dur, left = !roomy, style = Type.tag.copy(letterSpacing = 0.sp)); if (roomy) T(" / " + time(dur), Type.tag.copy(letterSpacing = 0.sp), color = p.faint) } }
                    val e = s.error; if (e != null) T(e, Type.small, color = p.accent) else Names(t, Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp)); WaveBar(slim = true, tall = 16.dp) }
                Heart(t, 38.dp) }
            Spacer(Modifier.width(8.dp)) }
        else Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { val z = if (low) 40.dp else 50.dp; Art(t.art, Modifier.size(z).tap(CircleShape, grow = 1.04f, label = "Open the player") { nav.show() }, CircleShape, 240, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); Spacer(Modifier.width(13.dp)); Column(Modifier.weight(1f, false).tap(RoundedCornerShape(10.dp), sink = 0.99f, label = "Open the player") { nav.show() }) { T(t.title, Type.item); val e = s.error; if (e != null) T(e, Type.small, color = p.accent) else Names(t) }; if (w > 380.dp) Heart(t, 40.dp) }
        if (slim) Row(verticalAlignment = Alignment.CenterVertically) { RoundB(Icons.Rounded.SkipPrevious, "Previous", 42.dp, 27.dp) { app.player.previous() }; PlayPause(if (low) 42.dp else 48.dp, p.text, p.ground); RoundB(Icons.Rounded.SkipNext, "Next", 42.dp, 27.dp) { app.player.next() }; if (w > 520.dp) RoundB(Icons.AutoMirrored.Rounded.QueueMusic, "Up next", 40.dp, 22.dp, p.soft) { side("queue") } }
        else {
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (t.lossless && w > 940.dp) { Tag(if ("24" in t.quality.orEmpty()) "HI-RES" else "LOSSLESS"); Spacer(Modifier.width(6.dp)) }
            RoundB(Icons.Rounded.Lyrics, "Lyrics", bit, 20.dp, if (nav.side == "lyrics" && panel) p.accent else p.soft) { side("lyrics") }; RoundB(Icons.AutoMirrored.Rounded.QueueMusic, "Up next", bit, 21.dp, if (nav.side == "queue" && panel) p.accent else p.soft) { side("queue") }; RoundB(Icons.Rounded.Tune, "Controls", bit, 20.dp, if (d.sound.flat) p.soft else p.accent) { menu(Menu.Controls) }
            if (app.platform.floats) RoundB(Icons.Rounded.PictureInPictureAlt, "Small player", bit, 19.dp, p.soft) { app.platform.float() }
            if (desk) { val v = d.settings.volume; var was by remember { mutableFloatStateOf(1f) }; RoundB(if (v == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, "Mute", bit, 20.dp, p.soft) { if (v > 0) { was = v; app.player.volume(0f) } else app.player.volume(was) }
                if (!tight) Slide(v, 0f..1f, "Volume", Modifier.width(if (w >= 900.dp) 96.dp else 70.dp).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll) { val y = e.changes.first().scrollDelta.y; app.player.volume((app.library.data.value.settings.volume - y * 0.04f).coerceIn(0f, 1f)) } } } }, step = 0.05f, thick = 5.dp) { app.player.volume(it) } }
        } }
    }
    // Where there is no room for the song's shape, a fine line says how far it is.
    if (slim && dur > 0) Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 30.dp).height(3.dp)) { drawRoundRect(p.text.copy(0.12f), cornerRadius = CornerRadius(size.height)); drawRoundRect(p.accent, size = Size(size.width * (pos.value.toFloat() / dur).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height)) } }
}

/** For the sofa: a rail on the left, large pages, and the song along the bottom. Left always leads to the rail and lands on the page one is on; Right leads back to the very thing one came from. */
@Composable
private fun TvShell(app: Bbm) {
    val q by app.player.queue.collectAsState(); val p = paint; var open by remember { mutableStateOf(false) }; val still = LocalStill.current; val w by animateDpAsState(if (open) 214.dp else 78.dp, if (still) snap() else spring(0.9f, 480f), label = "rail"); val nav = app.nav
    val list = tabs + listOf(Tab(Page.RadioPage, "Radio", Icons.Rounded.Radio), Tab(Page.Mine2("downloads"), "Downloads", Icons.Rounded.Download), Tab(Page.Studio, "Studio", Icons.Rounded.Tune), Tab(Page.SettingsPage, "Settings", Icons.Rounded.Settings)); val keys = remember { List(list.size + 1) { FocusRequester() } }
    val at = list.indexOfFirst { it.page == nav.current.page }.let { if (it >= 0) it else list.indexOfFirst { t -> t.page == nav.tab } }; val now by rememberUpdatedState(at); var foc by remember { mutableIntStateOf(at.coerceAtLeast(0)) }; val s = rememberStretch((if (open) foc else at.coerceAtLeast(0)).toFloat()); val row = 50.dp; var chosen by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { nav.rail = { runCatching { keys[now].requestFocus() }.getOrDefault(false) }; onDispose { nav.rail = null; nav.inPage = false } }
    // The remote is never nowhere: when what it was on goes away, the page takes it again.
    var any by remember { mutableStateOf(true) }; LaunchedEffect(any, nav.open, nav.spot, nav.menu) { if (!any && !nav.open && !nav.spot && !nav.menu) { delay(900); nav.page?.invoke() } }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key in listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter)) { nav.waits = false; nav.leaving = false }; false }.onFocusChanged { any = it.hasFocus }) { Aurora(strength = 0.9f, disc = Offset(0.10f, 0.20f))
        Box(Modifier.fillMaxSize().padding(start = 78.dp).focusGroup()) { Column(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalHead provides 14.dp, LocalFoot provides 10.dp, androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides Pivot) { Pages(app, Modifier.weight(1f).fillMaxWidth().onFocusChanged { nav.inPage = it.hasFocus }) }
                val t = q.current; if (t != null) { val pos = rememberPosition(1000); val dur = app.player.durationMs; val play = remember { FocusRequester() }
                    DisposableEffect(Unit) { nav.controls = { runCatching { play.requestFocus() }.getOrDefault(false) }; onDispose { nav.controls = null; nav.inBar = false } }
                    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 40.dp, bottom = 18.dp, top = 8.dp).height(76.dp).onFocusChanged { nav.inBar = it.hasFocus; if (it.hasFocus) nav.inPage = true }.onPreviewKeyEvent { e -> if (e.key == Key.DirectionUp) { if (e.type == KeyEventType.KeyDown) nav.page?.invoke(); true } else if (e.key == Key.DirectionDown) true else false }.focusRestorer().focusGroup().shadow(if (nav.inBar) 24.dp else 16.dp, CircleShape).pane(CircleShape, if (nav.inBar) 0.32f else 0f).border(if (nav.inBar) 2.dp else 1.dp, Brush.verticalGradient(listOf(Color.White.copy(if (nav.inBar) 0.92f else 0.34f), Color.White.copy(if (nav.inBar) 0.48f else 0.08f))), CircleShape).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).tap(CircleShape, sink = 0.99f, label = "Open the player") { nav.show() }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) { Art(t.art, Modifier.size(52.dp), CircleShape, 240); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1.25f)) { T(t.title, Type.item.copy(fontSize = 17.sp, lineHeight = 22.sp)); Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f, false)) { Names(t) }; if (!nav.leaving && !nav.railed) { Spacer(Modifier.width(9.dp)); Hint("Back", if (!nav.inBar) "controls" else if (nav.stack.size > 1) "last page" else "menu") } } }
                        // How far the song is, in the middle of the bar where the eye looks for it.
                        Row(Modifier.weight(1f).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { TimeText(pos, dur, live = t.live, color = p.soft); if (!t.live && dur > 0) { Canvas(Modifier.weight(1f).padding(horizontal = 12.dp).height(5.dp)) { val r = CornerRadius(size.height); drawRoundRect(p.text.copy(0.18f), cornerRadius = r); drawRoundRect(p.accent, size = Size((size.width * (pos.value.toFloat() / dur).coerceIn(0f, 1f)).coerceAtLeast(size.height), size.height), cornerRadius = r) }; T(time(dur), Type.small, color = p.faint) } } }
                    if (!t.live) Heart(t, 48.dp)
                    RoundB(Icons.Rounded.SkipPrevious, "Previous", 48.dp, 28.dp) { app.player.previous() }; PlayPause(50.dp, Color.Transparent, p.text, focus = play); RoundB(Icons.Rounded.SkipNext, "Next", 48.dp, 28.dp) { app.player.next() }
                    if (!t.live) RoundB(Icons.Rounded.Lyrics, "Lyrics", 48.dp, 24.dp) { nav.show("lyrics") }; RoundB(Icons.AutoMirrored.Rounded.QueueMusic, "Up next", 48.dp, 25.dp) { nav.show("queue") } } } } }
        // The rail lies over the page, so that nothing behind it moves when it opens.
        if (open) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to p.ground, 0.17f to p.ground.copy(0.985f), 0.27f to p.ground.copy(0.86f), 0.66f to p.ground.copy(0.25f), 1f to Color.Transparent)))
        Column(Modifier.width(w).fillMaxHeight().onPreviewKeyEvent { if (it.key == Key.DirectionRight) { if (it.type == KeyEventType.KeyDown) nav.page?.invoke(); true } else false }.onFocusChanged { open = it.hasFocus; nav.railed = it.hasFocus; if (!it.hasFocus) chosen = false }.focusProperties { onEnter = { runCatching { keys[now].requestFocus() } } }.focusGroup().padding(horizontal = 11.dp, vertical = 24.dp), Arrangement.Center) { val pill = RoundedCornerShape(28.dp); Crest(if (open) Modifier.fillMaxWidth() else Modifier, 52.dp, words = open); Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(row).focusRequester(keys[list.size]).onPreviewKeyEvent { it.key == Key.DirectionUp }.tap(CircleShape, role = Role.Button) { nav.spot = true }.glass(CircleShape).semantics { contentDescription = "Search" }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Search, 23.dp, p.text); if (open) { Spacer(Modifier.width(15.dp)); T("Search", Type.item, color = p.text) } }; Spacer(Modifier.height(12.dp))
            Column(Modifier.glass(pill).padding(5.dp).drawBehind { val h = 46.dp.toPx(); drawRoundRect(if (open) Color.White else p.text.copy(0.14f), Offset(0f, s.from * h), Size(size.width, (s.to - s.from + 1) * h), CornerRadius(23.dp.toPx())) }) {
                list.forEachIndexed { i, t -> val lit = open && foc == i; Row(Modifier.fillMaxWidth().height(46.dp).focusRequester(keys[i]).onPreviewKeyEvent { i == list.lastIndex && it.key == Key.DirectionDown }.onFocusChanged { if (it.hasFocus) foc = i }.tap(CircleShape, ring = false, role = Role.Tab) { nav.waits = true; if (i == at && nav.stack.size == 1) { nav.page?.invoke() } else nav.place(t.page) }.semantics { selected = i == at; contentDescription = t.name }.padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) { Sign(t.page == Page.SettingsPage, i == at, 23.dp, if (lit) Color(0xFF131418) else if (i == at) p.accent else p.soft) { Ic(t.icon, 23.dp, if (lit) Color(0xFF131418) else if (i == at) p.accent else p.soft) }; if (open) { Spacer(Modifier.width(15.dp)); T(t.name, Type.item, color = if (lit) Color(0xFF131418) else if (i == at) p.text else p.soft) } } } }; Spacer(Modifier.weight(1f)) }
    }
}
/** What the remote is on stands at the same height, with its heading above and the next row in sight below. */
private val Pivot = object : androidx.compose.foundation.gestures.BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float { val want = (containerSize * 0.32f).coerceAtMost((containerSize - size).coerceAtLeast(0f) * 0.6f); return offset - want } }

/** The player in a window of its own, above all others and as large as one likes: a strip, a card, a cover, or a tall sheet with the words of the song. What is shown follows from the room there is. */
@Composable
fun SmallPlayer(app: Bbm, pinned: Boolean = true, pin: () -> Unit = {}, shape: () -> Unit = {}, close: () -> Unit = {}, large: () -> Unit) = CompositionLocalProvider(LocalApp provides app) { val q by app.player.queue.collectAsState(); val t = q.current; val tones = rememberTones(t?.art)
    BbmTheme(app, Form.Phone, false, tones) { FloatView(t, tones, pinned, pin, shape, close, large) } }
@Composable
private fun FloatView(t: Track?, tones: Tones?, pinned: Boolean, pin: () -> Unit, shape: () -> Unit, close: () -> Unit, large: () -> Unit) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val q by app.player.queue.collectAsState(); var over by remember { mutableStateOf(false) }; val pos = rememberPosition(250); val dur = app.player.durationMs; val name = t?.title ?: "1-wave"; val a by animateFloatAsState(if (over || t == null) 1f else 0f, tween(180), label = "over")
    var volHud by remember { mutableStateOf<Int?>(null) }; var volTick by remember { mutableIntStateOf(0) }; var mutedFrom by remember { mutableFloatStateOf(0.8f) }
    LaunchedEffect(volTick) { if (volHud != null) { delay(1100); volHud = null } }
    fun setVol(v: Float) { val clamped = v.coerceIn(0f, 1f); app.player.volume(clamped); volHud = (clamped * 100).roundToInt(); volTick++ }
    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) { val w = maxWidth; val h = maxHeight; val sh = RoundedCornerShape(minOf(h * 0.42f, 30.dp)); val strip = h < 118.dp; val tall = h > w * 1.25f && h > 330.dp; val card = !strip && !tall && w > h * 1.35f
        Box(Modifier.fillMaxSize().shadow(14.dp, sh, ambientColor = Color.Black.copy(0.4f), spotColor = Color.Black.copy(0.55f)).clip(sh).onPointerMove { over = it }
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Final); if (e.type == PointerEventType.Scroll) { val c = e.changes.firstOrNull() ?: continue; if (!c.isConsumed) { setVol(app.library.data.value.settings.volume - c.scrollDelta.y * 0.05f) } } } } }) { Fluid(tones); OnStage {
            val keys = @Composable { s: Dp, more: Boolean -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(s * 0.10f)) {
                if (more && w > 420.dp) Way(Icons.Rounded.Shuffle, if (q.shuffled) "Shuffle is on" else "Shuffle", q.shuffled, s * 0.78f, false, false) { app.player.toggleShuffle() }
                if (more && t != null) Heart(t, s * 0.88f)
                RoundB(Icons.Rounded.SkipPrevious, "Previous", s, s * 0.52f) { app.player.previous() }
                PlayPause(s * 1.18f, glass = s >= 34.dp)
                RoundB(Icons.Rounded.SkipNext, "Next", s, s * 0.52f) { app.player.next() }
                if (more && w > 420.dp) Way(if (q.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat: ${q.repeat.name.lowercase()}", q.repeat != Repeat.Off, s * 0.78f, false, true) { app.player.cycleRepeat() }
                if (more) { val v = d.settings.volume; RoundB(if (v <= 0.001f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, if (v <= 0.001f) "Unmute" else "Mute", s * 0.86f, s * 0.44f, Color.White.copy(0.88f)) { if (v > 0.001f) { mutedFrom = v; setVol(0f) } else setVol(mutedFrom) } }
                if (more) RoundB(Icons.Rounded.OpenInFull, "Large window", s * 0.86f, s * 0.42f, Color.White.copy(0.88f), onClick = large) } }
            val words = @Composable { m: Modifier, big: Boolean, mid: Boolean -> AnimatedContent(t?.id to name, m, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "pwords") { (_, n) -> Column(horizontalAlignment = if (mid) Alignment.CenterHorizontally else Alignment.Start) { T(n, if (big) Type.head else Type.item, Modifier.basicMarquee(iterations = if (LocalStill.current) 0 else 1)); if (t != null) Raised(t.artist, if (big) Type.item else Type.small, Color.White.copy(0.86f)) } } }
            when {
                strip -> { val z = h * 0.72f; Row(Modifier.fillMaxSize().padding(horizontal = h * 0.12f), verticalAlignment = Alignment.CenterVertically) { Ring(if (dur > 0) pos.value.toFloat() / dur else 0f, z, Color.White, Modifier.tap(CircleShape, label = "Open the large window", onClick = large), thick = 2.5.dp) { Art(t?.art, Modifier.size(z - 9.dp), CircleShape, 200) }; Spacer(Modifier.width(11.dp)); if (w > 220.dp) words(Modifier.weight(1f), h > 88.dp, false) else Spacer(Modifier.weight(1f)); if (w > 560.dp) { WaveBar(Modifier.width(w * 0.28f).padding(horizontal = 12.dp), slim = true, tall = h * 0.34f) }; if (w > 340.dp && t != null) Heart(t, minOf(h * 0.42f, 38.dp)); keys(minOf(h * 0.45f, 44.dp), false) } }
                card -> Row(Modifier.fillMaxSize().padding(h * 0.085f), verticalAlignment = Alignment.CenterVertically) { val r = RoundedCornerShape(minOf(h * 0.12f, 22.dp)); Art(t?.art, Modifier.fillMaxHeight().aspectRatio(1f).shadow(12.dp, r).tap(r, label = "Open the large window", onClick = large), r, 900); Spacer(Modifier.width(h * 0.10f)); Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceBetween) { words(Modifier.padding(end = 112.dp, top = 2.dp), h > 190.dp, false); if (h > 280.dp && t != null) Box(Modifier.weight(1f).padding(vertical = 6.dp)) { LyricsView(t, Modifier.fillMaxSize(), size = (h.value * 0.066f).coerceIn(16f, 30f), pad = 10.dp) }; WaveBar(slim = h < 230.dp, tall = (h * 0.17f).coerceIn(22.dp, 44.dp)); Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { keys((h * 0.22f).coerceIn(30.dp, 50.dp), w > 400.dp) } } }
                tall -> Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 48.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { val room = h > 560.dp; val side = if (room) minOf(w - 36.dp, h * 0.35f) else minOf(w - 36.dp, h - 236.dp); val r = RoundedCornerShape(24.dp); Art(t?.art, Modifier.size(side.coerceAtLeast(60.dp)).shadow(16.dp, r).tap(r, label = "Open the large window", onClick = large), r, 1000); Spacer(Modifier.height(14.dp)); words(Modifier, true, true)
                    if (room && t != null) Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) { LyricsView(t, Modifier.fillMaxSize(), size = (w.value * 0.062f).coerceIn(17f, 34f), pad = 10.dp) } else Spacer(Modifier.weight(1f)); WaveBar(slim = !room, tall = if (room) 36.dp else 26.dp); Spacer(Modifier.height(6.dp)); keys((w * 0.125f).coerceIn(36.dp, 54.dp), w > 280.dp) }
                else -> { Art(t?.art, Modifier.fillMaxSize(), RectangleShape, 1200); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(0.46f * a), 0.42f to Color.Black.copy(0.10f * a), 1f to Color.Black.copy(0.56f + 0.30f * a))))
                    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (h > 175.dp) words(Modifier, h > 240.dp, true); if (a > 0.01f || h <= 175.dp) Box(Modifier.graphicsLayer { alpha = if (h <= 175.dp) 1f else a }.padding(vertical = 6.dp)) { keys((h * 0.155f).coerceIn(30.dp, 52.dp), w > 260.dp) }; if (h > 145.dp) WaveBar(slim = true, tall = 22.dp) } } }
            // Frosted-glass PiP toolbar on hover: always reachable at EVERY window size, including narrow strip mode.
            AnimatedVisibility(over || t == null, Modifier.align(Alignment.TopEnd).padding(if (strip) 4.dp else 8.dp), enter = fadeIn(tween(130)), exit = fadeOut(tween(150))) {
                Row(Modifier.clip(CircleShape).background(Color.Black.copy(0.56f)).border(1.dp, Color.White.copy(0.28f), CircleShape).padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    val c = if (strip || w <= 240.dp) 24.dp else 28.dp
                    RoundB(if (pinned) Icons.Rounded.PushPin else Icons.Rounded.Unpin, if (pinned) "Let other windows cover it" else "Keep above other windows", c, c * 0.52f, if (pinned) Color.White else Color.White.copy(0.65f), onClick = pin)
                    if (w > 195.dp) RoundB(Icons.Rounded.AspectRatio, "Another shape", c, c * 0.52f, Color.White, onClick = shape)
                    if (strip) RoundB(Icons.Rounded.OpenInFull, "Large window", c, c * 0.48f, Color.White, onClick = large)
                    RoundB(Icons.Rounded.Close, "Close", c, c * 0.56f, Color.White, onClick = close)
                }
            }
            // Transient frosted-glass volume HUD when adjusting volume via scroll wheel or mute.
            AnimatedVisibility(volHud != null, Modifier.align(Alignment.TopStart).padding(if (strip) 6.dp else 10.dp), enter = fadeIn(tween(100)) + scaleIn(tween(120), 0.9f), exit = fadeOut(tween(220))) {
                val pct = volHud ?: 0
                Row(Modifier.clip(CircleShape).background(Color.Black.copy(0.68f)).border(1.dp, Color.White.copy(0.26f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ic(if (pct == 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, 14.dp, Color.White)
                    Spacer(Modifier.width(5.dp)); T(if (pct == 0) "Muted" else "$pct%", Type.tag.copy(fontSize = 11.sp, letterSpacing = 0.sp), color = Color.White)
                }
            }
            Canvas(Modifier.align(Alignment.BottomEnd).padding(7.dp).size(13.dp).graphicsLayer { alpha = a * 0.8f }) { for (k in 1..2) drawLine(Color.White, Offset(size.width, size.height * (1f - k * 0.45f)), Offset(size.width * (1f - k * 0.45f), size.height), 1.6.dp.toPx(), StrokeCap.Round) } }
            Box(Modifier.fillMaxSize().border(1.dp, Brush.linearGradient(listOf(Color.White.copy(0.50f), Color.White.copy(0.10f), Color.White.copy(0.30f))), sh)) } } }
private fun Modifier.onPointerMove(f: (Boolean) -> Unit) = pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Enter || e.type == PointerEventType.Move) f(true) else if (e.type == PointerEventType.Exit) f(false) } } }
/** In Android's floating window, in three shapes: the cover, wide with the line being sung, tall with the lyrics. The buttons are Android's own. All sizes follow the window, which can be drawn larger with two fingers. */
@Composable
fun FloatingPicture(app: Bbm) = CompositionLocalProvider(LocalApp provides app) { val q by app.player.queue.collectAsState(); val s by app.player.state.collectAsState(); val t = q.current; val tones = rememberTones(t?.art); BbmTheme(app, Form.Phone, false, tones) { val pos = rememberPosition(250); val dur = app.player.durationMs; val ly = rememberLyrics(t); val d by app.library.data.collectAsState()
    val now by remember(ly) { derivedStateOf { val l = (ly as? Load.Done)?.v; if (l?.synced != true) "" else l.lines.lastOrNull { it.start <= pos.value + d.settings.lyricsOffset + 150 }?.text.orEmpty().let { if (d.settings.letters == Letters.Own) it else Latin.of(it) } } }
    BoxWithConstraints(Modifier.fillMaxSize()) { val w = maxWidth; val h = maxHeight; val u = minOf(w, h); fun type(k: Float, base: TextStyle) = base.copy(fontSize = (u.value * k).coerceAtLeast(8f).sp, lineHeight = (u.value * k * 1.24f).coerceAtLeast(10f).sp)
        val names = @Composable { k: Float, m: Modifier -> AnimatedContent(t?.id, m, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "pipname") { Column { Row(verticalAlignment = Alignment.CenterVertically) { if (s.playing) { Box(Modifier.padding(end = (u * 0.025f).coerceAtLeast(3.dp)).size((u * 0.032f).coerceAtLeast(4.dp)).clip(CircleShape).background(paint.glow)) }; T(t?.title ?: "1-wave", type(k, Type.item)) }; T(t?.artist.orEmpty(), type(k * 0.8f, Type.small), color = Color.White.copy(0.84f)) } } }
        val way = @Composable { m: Modifier -> Canvas(m.fillMaxWidth().height((u * 0.026f).coerceAtLeast(3.dp))) { val r = CornerRadius(size.height); drawRoundRect(Color.White.copy(0.28f), cornerRadius = r); if (dur > 0) drawRoundRect(Color.White, size = Size((size.width * (pos.value.toFloat() / dur).coerceIn(0f, 1f)).coerceAtLeast(size.height), size.height), cornerRadius = r) } }
        Fluid(tones); OnStage { when {
            w > h * 1.3f -> Row(Modifier.fillMaxSize().padding(u * 0.08f), verticalAlignment = Alignment.CenterVertically) { val r = RoundedCornerShape(u * 0.11f); Art(t?.art, Modifier.fillMaxHeight().aspectRatio(1f).shadow(10.dp, r).border(0.8.dp, Color.White.copy(0.26f), r), r, 600); Spacer(Modifier.width(u * 0.08f)); Column(Modifier.weight(1f).fillMaxHeight()) { names(0.105f, Modifier); Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) { AnimatedContent(now, transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "line") { T(it, type(0.092f, Type.item), color = Color.White, lines = 3) } }; way(Modifier) } }
            h > w * 1.2f -> Column(Modifier.fillMaxSize().padding(u * 0.07f)) { val words = (ly as? Load.Done)?.v != null; if (words && t != null) { Row(verticalAlignment = Alignment.CenterVertically) { val r = RoundedCornerShape(u * 0.055f); Art(t.art, Modifier.size(u * 0.21f).border(0.7.dp, Color.White.copy(0.22f), r), r, 300); Spacer(Modifier.width(u * 0.05f)); names(0.070f, Modifier.weight(1f)) }; LyricsView(t, Modifier.weight(1f).fillMaxWidth().padding(vertical = u * 0.03f), size = (u.value * 0.088f).coerceAtLeast(10f), pad = 2.dp, plain = true) }
                else { val r = RoundedCornerShape(u * 0.09f); Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Art(t?.art, Modifier.aspectRatio(1f).shadow(10.dp, r).border(0.8.dp, Color.White.copy(0.24f), r), r, 800) }; names(0.080f, Modifier.padding(vertical = u * 0.04f)) }; way(Modifier) }
            else -> { AnimatedContent(t?.art, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) }, label = "pipart") { art -> Art(art, Modifier.fillMaxSize(), RectangleShape, 1000) }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.55f), Color.Black.copy(0.86f)))).padding(start = u * 0.06f, end = u * 0.06f, top = u * 0.16f, bottom = u * 0.06f)) {
                    val pill = RoundedCornerShape(u * 0.09f)
                    Column(Modifier.fillMaxWidth().clip(pill).background(Color.Black.copy(0.36f)).border(0.75.dp, Color.White.copy(0.22f), pill).padding(horizontal = u * 0.055f, vertical = u * 0.045f)) { names(0.074f, Modifier); Spacer(Modifier.height(u * 0.04f)); way(Modifier) }
                } } } } } } }

/** A step of the page itself that Back takes back first. */
@Composable fun OnBack(on: Boolean, go: () -> Unit) { val nav = LocalApp.current.nav; val now by rememberUpdatedState(go); if (on) DisposableEffect(Unit) { val f = { now() }; nav.inner += f; onDispose { nav.inner -= f } } }
