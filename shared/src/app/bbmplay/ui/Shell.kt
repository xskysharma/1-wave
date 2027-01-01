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
            LaunchedEffect(app.askLock) { if (app.askLock) { app.askLock = false; app.library.settings { it.copy(lockAsked = true) }; sheets += Menu.Ask(tr("A full-screen player on the lock screen?"), tr("The cover can fill your locked screen while music plays. Android asks for one permission: turn on Display over other apps for 1-wave. On OPPO, OnePlus and vivo, also allow Show on lock screen if you find it there."), tr("Allow")) { app.platform.allowLock() } } }
            // When a pane closes, the remote is back where it was before.
            SideEffect { if (app.nav.menu != (menu != null)) { app.nav.menu = menu != null; if (app.nav.menu && !app.nav.open) app.nav.barred = app.nav.inBar }; app.nav.shut = { sheets.removeLastOrNull() } }
            val covered = menu != null || app.nav.open && q.current != null || app.nav.spot; var was by remember { mutableStateOf(false) }; if (tv) LaunchedEffect(covered, app.updates.card) { if (app.updates.card && !covered) { delay(700); app.updates.card = false; sheets += Menu.Update } }; if (tv) LaunchedEffect(covered) { if (!covered && was) repeat(30) { delay(60); if (app.nav.barred && app.nav.controls != null && it < 15) { if (app.nav.controls?.invoke() == true) { app.nav.barred = false; was = false; return@LaunchedEffect } } else if (app.nav.page?.invoke() == true || app.nav.page == null && runCatching { root.requestFocus() }.getOrDefault(false)) { was = false; return@LaunchedEffect } }; was = covered }
            CompositionLocalProvider(LocalMenu provides { x -> if (x == null) sheets.clear() else if (sheets.lastOrNull() != x) sheets += x }, LocalHaze provides haze) { val top = remember { HazeState() }; var veil by remember { mutableStateOf(false) }; LaunchedEffect(menu != null) { if (menu != null) veil = true else { delay(320); veil = false } }; SideEffect { app.nav.roomy = wide }
                val lead = LocalKeys.current; val held = remember { Held() }
                val desk = form == Form.Desk; val ways = LocalFocusManager.current; val walk = remember(ways) { Walk(app.nav, ways) }; val play = { app.player.toggle() }; val open = LocalMenu.current
                val hit = { e: KeyEvent -> if (e.type == KeyEventType.KeyDown && (e.key == Key.Tab || e.key == Key.DirectionUp || e.key == Key.DirectionDown || e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) lead.value = true; if (tv && held.again(e) && (e.key in Once || e.key in Winding && held.fast() || e.key in Channels && (menu == null && (app.nav.open || app.nav.current.page != Page.Studio)))) true else if (desk && menu != null && e.key == Key.Escape) { if (e.type == KeyEventType.KeyDown) app.nav.shut?.invoke(); true } else if (menu != null && e.key !in Songs) false
                    // After a click Space goes on playing and pausing; once the arrows are in use it presses what they are on.
                    else if (desk && e.key == Key.Spacebar && app.nav.writer == null && !lead.value && !e.isCtrlPressed && !e.isAltPressed && !e.isMetaPressed) { walk.space(e, play); true }
                    else if (desk && e.type == KeyEventType.KeyDown && e.isCtrlPressed && e.key == Key.Slash) { open(KeysSheet); true } else if (!walk.any && app.nav.writer == null || !desk || e.key != Key.DirectionUp && e.key != Key.DirectionDown || e.isCtrlPressed || e.isMetaPressed) shortcut(app, form, e) else false }
                // As long as nothing on the page has been reached yet, a window brings its keys here itself.
                SideEffect { app.nav.keys = { e -> hit(e) || desk && menu == null && (walk.arrow(e) || e.key == Key.Spacebar && app.nav.writer == null && run { walk.space(e, play); true }) } }
                val base = paint.ground; Box(Modifier.fillMaxSize().then(/* On a television the colours of the page or the player cover all of it: once they stand there, nothing is painted beneath them. */ if (tv) Modifier.drawBehind { if (door.value < 0.999f || door.value > 1.001f) drawRect(base) } else Modifier.background(base)).graphicsLayer { val k = door.value; if (k < 0.999f || k > 1.001f) { alpha = k.coerceIn(0f, 1f); val z = 0.94f + 0.06f * k; scaleX = z; scaleY = z } }.onFocusChanged { walk.any = it.hasFocus }.onPreviewKeyEvent(hit).then(if (desk) Modifier.onKeyEvent { walk.arrow(it) } else Modifier).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) lead.value = false; if (e.type == PointerEventType.Press && e.buttons.isBackPressed) { e.changes.forEach { it.consume() }; app.nav.back() } else if (e.type == PointerEventType.Press && e.buttons.isForwardPressed) { e.changes.forEach { it.consume() }; app.nav.next() } } } }) {
                    // The page steps back a little while the player lies over it.
                    // Sheets are glass over all that lies below them, the player included.
                    Box(Modifier.fillMaxSize().then(if (veil && !tv && app.platform.blurs) Modifier.hazeSource(top) else Modifier)) {
                    val away by animateFloatAsState(if (app.nav.open && q.current != null) 1f else 0f, if (still) snap() else Springs.soft, label = "away")
                    // Once the player covers it whole, the page below is not painted: nobody sees it, and the player has the graphics chip to itself.
                    val over = remember { androidx.compose.animation.core.MutableTransitionState(false) }; over.targetState = app.nav.open && q.current != null
                    Box(Modifier.fillMaxSize().drawWithContent { if (!(over.isIdle && over.currentState && !(app.nav.peels == "player" && app.nav.peel > 0f))) drawContent() }.then(if (tv) Modifier.focusRequester(root).focusRestorer().focusGroup() else Modifier.graphicsLayer { val pull = if (app.nav.peels == "page") app.nav.peel else 0f; if (away > 0.001f || pull > 0.001f) { val z = 1f - 0.05f * away - 0.06f * pull; scaleX = z; scaleY = z; alpha = 1f - 0.3f * away; translationX = 26.dp.toPx() * pull; if (pull > 0.001f) { shape = RoundedCornerShape(30.dp); clip = true } } })) { when { tv -> TvShell(app); wide -> WideShell(app); else -> PhoneShell(app) } }
                    AnimatedVisibility(over, enter = if (tv) slideInVertically(spring(0.88f, 260f)) { it } + fadeIn(tween(120)) else EnterTransition.None, exit = if (tv) slideOutVertically(spring(1f, 420f)) { it } + fadeOut(tween(300)) else ExitTransition.None) {
                        // It grows out of the song at the foot like a pane that is pulled open, and goes back into it.
                        val k = transition.animateFloat({ if (still) snap() else if (targetState == EnterExitState.Visible) spring(0.90f, 210f, 0.0005f) else spring(1f, 330f, 0.0005f) }, label = "rise") { if (it == EnterExitState.Visible) 1f else 0f }; val rise = remember { if (tv) null else Rise(k, app.nav) }
                        CompositionLocalProvider(LocalRise provides rise) { NowPlaying(playing, (if (app.nav.open && !app.nav.menu) Modifier.stay() else Modifier).then(if (rise != null) Modifier.rising(rise) else Modifier).graphicsLayer { val pull = if (app.nav.peels == "player") app.nav.peel else 0f; if (pull > 0.001f) { val z = 1f - 0.10f * pull; scaleX = z; scaleY = z; translationY = size.height * 0.10f * pull; shape = RoundedCornerShape(36.dp * pull.coerceAtMost(1f)); clip = true } }.pointerInput(Unit) { detectTapGestures { } }) { app.nav.close() } } }
                    }
                    LoadBubble(app, if (tv) 96.dp else if (wide) if (this@BoxWithConstraints.maxWidth >= 1180.dp || low) 100.dp else 180.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (q.current != null) 150.dp else 82.dp)
                    if (!tv) UpdateCard(app, if (wide) if (this@BoxWithConstraints.maxWidth >= 1180.dp || low) 100.dp else 180.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (q.current != null && !low) 150.dp else 82.dp, !covered)
                    Spotlight(app)
                    CompositionLocalProvider(LocalHaze provides top, LocalPaint provides if (app.nav.open && q.current != null) staged(paint) else paint) { ProvideTextStyle(LocalTextStyle.current.copy(color = paint.text)) { MenuHost(menu, { sheets.removeLastOrNull() }) { sheets.clear() } } }
                    ReactionOverlay(app)
                    Island(app)
                    NamedBubble(app)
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

/** A key that stays down says so some twenty times a second. OK, Back and the keys for the songs count once, however long the thumb rests on them; winding goes on at a calm pace. */
private class Held { private val since = HashMap<Key, Long>(); private var acted = 0L; private fun now() = System.nanoTime() / 1_000_000
    fun again(e: KeyEvent): Boolean { if (e.type == KeyEventType.KeyUp) { since.remove(e.key); return false }; if (e.type != KeyEventType.KeyDown) return false; val n = now(); val was = since.put(e.key, n); return was != null && n - was < 700 }
    fun fast(): Boolean { val n = now(); if (n - acted < 170) return true; acted = n; return false } }
private val Winding = setOf(Key.MediaFastForward, Key.MediaRewind)
private val Songs = Winding + setOf(Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.MediaNext, Key.MediaPrevious)
/** The channel keys of a TV remote change the song. In the studio they lift and lower a point. */
private val Channels = setOf(Key.ChannelUp, Key.ChannelDown)
private val Once = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Escape, Key.Search, Key.Menu, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.MediaNext, Key.MediaPrevious)

internal fun shortcut(app: Bbm, form: Form, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    val cmd = (e.isCtrlPressed || e.isMetaPressed) && !e.isAltPressed // AltGr arrives as Ctrl and Alt together, and writes letters such as the Polish ś.
    // Leave cursor and text selection shortcuts to search while it owns the keyboard.
    if (app.nav.spot && cmd && e.key in listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)) return false
    when (e.key) {
        Key.MediaPlayPause -> app.player.toggle(); Key.MediaPlay -> app.player.resume(); Key.MediaPause -> app.player.pause(); Key.MediaNext -> app.player.next(); Key.MediaPrevious -> app.player.previous()
        Key.MediaFastForward -> app.player.seek(app.player.positionMs + 10_000); Key.MediaRewind -> app.player.seek((app.player.positionMs - 10_000).coerceAtLeast(0))
        Key.Escape, Key.Back -> return app.nav.back(); Key.Search -> { app.nav.barred = app.nav.inBar; app.nav.open = false; app.nav.spot = true }; Key.MediaStop -> app.player.pause()
        Key.DirectionRight -> if (cmd) app.player.next() else if (e.isAltPressed) app.nav.next() else return false
        Key.PageUp, Key.PageDown, Key.MoveHome, Key.MoveEnd -> return form == Form.Desk && !cmd && !app.nav.open && !app.nav.spot && app.nav.writer == null && app.nav.turn?.invoke(when (e.key) { Key.PageUp -> Turn.PageBack; Key.PageDown -> Turn.PageOn; Key.MoveHome -> Turn.First; else -> Turn.Last }) == true
        Key.Z -> { if (!cmd || e.isShiftPressed || app.nav.writer != null) return false; app.undo(app.toasts.lastOrNull { it.undo != null } ?: return false) }
        Key.B -> if (cmd && form == Form.Desk) app.library.settings { it.copy(slimSidebar = !it.slimSidebar) } else return false
        Key.DirectionLeft -> if (cmd) app.player.previous() else if (e.isAltPressed) app.nav.back() else return false
        Key.DirectionUp -> if (cmd) app.player.volume((app.player.volume + 0.05f).coerceAtMost(1f)) else return !app.nav.open && !app.nav.spot && app.nav.begin?.invoke() == true
        Key.DirectionDown -> if (cmd) app.player.volume((app.player.volume - 0.05f).coerceAtLeast(0f)) else return !app.nav.open && !app.nav.spot && app.nav.begin?.invoke() == true
        Key.F, Key.K -> if (cmd) { app.nav.open = false; app.nav.spot = !app.nav.spot } else return false
        Key.L, Key.U -> if (cmd && !e.isAltPressed && !e.isShiftPressed && app.player.queue.value.current != null) {
            app.nav.show(if (e.key == Key.L) "lyrics" else "queue")
        } else return false
        Key.P -> if (cmd) app.player.toggle() else return false
        Key.S -> if (cmd) { app.player.toggleShuffle(); app.say(if (app.player.queue.value.shuffled) tr("Shuffle on") else tr("Shuffle off")) } else return false
        Key.R -> if (cmd) { app.player.cycleRepeat(); app.say(when (app.player.queue.value.repeat) { Repeat.Off -> tr("Repeat off"); Repeat.All -> tr("Repeat all"); Repeat.One -> tr("Repeat this song") }) } else return false
        Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six -> if (cmd && !e.isAltPressed) app.nav.go(when (e.key) { Key.One -> Page.Home; Key.Two -> Page.Explore; Key.Three -> Page.Mine; Key.Four -> Page.RadioPage; Key.Five -> Page.Studio; else -> Page.SettingsPage }) else return false
        Key.ChannelUp, Key.ChannelDown -> if (form == Form.Tv && (app.nav.open || app.nav.current.page != Page.Studio)) { if (e.key == Key.ChannelUp) app.player.next() else app.player.previous() } else return false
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
        val x = with(den) { (if (tv) 26.dp else 34.dp).roundToPx() }; /* Two pages that shine through each other are more than the chip of a television can paint in time: there the old one is gone at once. */ if (tv) slideInHorizontally(spring(1f, 700f)) { x * d } togetherWith fadeOut(snap()) using null else (fadeIn(tween(130, easing = LinearOutSlowInEasing), 0.45f) + slideInHorizontally(spring(1f, 700f)) { x * d }) togetherWith fadeOut(tween(70, easing = LinearEasing)) using null } }, contentKey = { it.key }, label = "page") { e ->
        keep.SaveableStateProvider(e.key) {
            val f = remember { FocusRequester() }
            val spot = remember { mutableStateOf<FocusRequester?>(null, neverEqualPolicy()) }; val kept = androidx.compose.runtime.saveable.rememberSaveable(saver = Kept.Saver) { Kept() }
            val going = remember { booleanArrayOf(false) }; val back = remember { arrayOfNulls<() -> Boolean>(1) }
            if (tv) { // As a sheet closes, the system hands the remote to the first thing on the page. What it was on before the sheet came is kept from that.
                val pinned = remember { mutableStateOf<FocusRequester?>(null) }; val over = app.nav.menu || app.nav.open || app.nav.spot; LaunchedEffect(over) { if (over && pinned.value == null) pinned.value = spot.value }
                val hands = rememberCoroutineScope(); val enter = remember { { going[0] = true; try { val s = pinned.value ?: spot.value; (s.land() || kept.nearest().land().also { if (it) { /* A list that just lost a line lays itself out anew: then on to the neighbour, unless the remote has moved by itself. */ val at = kept.on; hands.launch { delay(420); if (kept.on === at && app.nav.page === back[0] && !app.nav.menu && !app.nav.open && !app.nav.spot && !app.nav.inBar && !app.nav.railed) kept.nearest().land() } } } || runCatching { f.requestFocus() }.getOrDefault(false)).also { if (it) pinned.value = null } } finally { going[0] = false } } }; back[0] = enter; DisposableEffect(e.key) { app.nav.page = enter; onDispose { if (app.nav.page === enter) app.nav.page = null } }; LaunchedEffect(Unit) { app.nav.waits = true; repeat(330) { delay(90); if (it < 14 && kept.known && !kept.back()) return@repeat; if (!app.nav.waits || app.nav.current.key != e.key) return@LaunchedEffect; if (enter()) { app.nav.waits = false; return@LaunchedEffect } } } }
            // In a window the first arrow key begins on the page.
            val desk = LocalForm.current == Form.Desk; if (desk) DisposableEffect(e.key) { val b = { runCatching { f.requestFocus() }.getOrDefault(false) }; app.nav.begin = b; onDispose { if (app.nav.begin === b) app.nav.begin = null } }
            Box(if (tv) Modifier.onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) kept.mark(); false }.focusRequester(f)
                // Whoever brings the remote back to the page, the system too, brings it to where it was.
                .focusProperties { onEnter = { if (!going[0]) back[0]?.invoke() } }.focusGroup() else if (desk) Modifier.focusRequester(f).focusGroup() else Modifier) { CompositionLocalProvider(LocalSpot provides if (tv) spot else null, LocalKept provides if (tv) kept else null, LocalPage provides true) { PageView(e.page) } }
        }
    }
}

/** One hand, one pane of glass. While the page is read the bars draw together into a single line; on small screens they always are. */
@Composable
private fun PhoneShell(app: Bbm) {
    val haze = LocalHaze.current!!; val q by app.player.queue.collectAsState(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val head = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val p = paint; val low = LocalLow.current
    val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 100.dp; val song = q.current != null; val fold = rememberFold(app)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().hazeSource(haze)) { Aurora(); CompositionLocalProvider(LocalHead provides head, LocalFoot provides foot + Bar.Below + Bar.Tall + 8.dp + if (song && !low) Bar.Tall + Bar.Gap else 0.dp) { Pages(app, Modifier.nestedScroll(fold).sweep { app.nav.step(it) }) }
            // Whatever runs under the clock melts away before it gets there.
            val bare by animateFloatAsState(if (app.nav.bare || !app.nav.under) 0f else 1f, tween(180), label = "bare"); Box(Modifier.fillMaxWidth().height(head + 16.dp).graphicsLayer { alpha = bare }.background(Brush.verticalGradient(0f to p.ground, 0.66f to p.ground.copy(0.985f), 1f to p.ground.copy(0f)))) }
        AnimatedVisibility(!typing, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            Box(Modifier.fillMaxWidth().padding(bottom = foot + Bar.Below), contentAlignment = Alignment.BottomCenter) { FootBar(app, fold, tabs, Modifier.widthIn(max = 620.dp).fillMaxWidth(0.9f), held = low) { k, _ -> MiniPlayer(app, k) } }
        }
    }
}
internal val LocalLibraryRail = staticCompositionLocalOf { false }

/** A tablet, an open fold, a window: the page from edge to edge, and the same floating bar at its foot. */
@Composable
private fun WideShell(app: Bbm) {
    val haze = LocalHaze.current!!; val q by app.player.queue.collectAsState(); val p = paint; val low = LocalLow.current; val fold = rememberFold(app)
    val head = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 100.dp
    val dir = LocalLayoutDirection.current; val cut = WindowInsets.displayCutout.union(WindowInsets.navigationBars).asPaddingValues(); val l = cut.calculateLeftPadding(dir); val r = cut.calculateRightPadding(dir)
    BoxWithConstraints(Modifier.fillMaxSize()) { val side = app.nav.side.takeIf { it != "cover" }; val room = maxWidth >= 1180.dp && side != null && q.current != null; val rail = LocalForm.current == Form.Desk && maxWidth >= 980.dp && !low; val flat = rail || low || maxWidth >= 1180.dp; val m = if (low) 8.dp else 14.dp; val tall = if (low) Bar.Tall else Bar.Song
        val list = if (low) tabs else tabs + listOf(Tab(Page.RadioPage, tr("Radio"), Icons.Rounded.Radio), Tab(Page.Studio, tr("Studio"), Icons.Rounded.Tune), Tab(Page.SettingsPage, tr("Settings"), Icons.Rounded.Settings)); val lift = foot + m + if (rail && q.current == null) 0.dp else if (q.current == null) Bar.Wide else if (flat) tall else tall + Bar.Gap + Bar.Wide
        val tight = maxHeight < 850.dp; val listeningWidth = (maxWidth * .22f).coerceIn(250.dp, 320.dp)
        val settings = app.library.data.collectAsState().value.settings
        val showListening = rail && maxWidth >= 1180.dp && side == null && q.current != null && settings.songPanel
        // The last column is remembered while it is open. Closed, it leaves a tab at the rim.
        val open = if (room) side else if (showListening) "song" else null; LaunchedEffect(open, app.nav.open) { if (open != null && !app.nav.open && settings.lastPanel != open) app.library.settings { it.copy(lastPanel = open) } }
        Box(Modifier.fillMaxSize().hazeSource(haze)) { WashGround()
            Row(Modifier.fillMaxSize().padding(start = l, end = r)) {
                if (rail) DesktopLibrary(app, Modifier.padding(start = m, top = head + m, bottom = lift + m).fillMaxHeight(), settings.slimSidebar, tight)
                CompositionLocalProvider(LocalLibraryRail provides rail, LocalHead provides head + if (low) 0.dp else 8.dp, LocalFoot provides lift) { Pages(app, Modifier.weight(1f).fillMaxHeight().nestedScroll(fold).sweep { app.nav.step(it) }) }
                AnimatedVisibility(showListening, enter = expandHorizontally(spring(0.9f, 320f)) + fadeIn(), exit = shrinkHorizontally(spring(1f, 420f)) + fadeOut()) {
                    ListeningPane(app, Modifier.padding(top = head + m, bottom = lift + m, end = m).width(listeningWidth).fillMaxHeight())
                }
                AnimatedVisibility(room, enter = expandHorizontally(spring(0.9f, 320f)) + fadeIn(), exit = shrinkHorizontally(spring(1f, 420f)) + fadeOut()) { val t = q.current; Box(Modifier.width(380.dp).fillMaxHeight().padding(top = head + m, bottom = lift + m, end = m).awayRight { app.nav.side = null }.clip(RoundedCornerShape(28.dp)).then(if (side == "lyrics") Modifier else Modifier.background(p.panel.part(0.7f)).border(1.dp, p.edge, RoundedCornerShape(28.dp)))) { if (t != null) { if (side == "queue") QueueView(Modifier.padding(top = 10.dp)) else { Fluid(rememberTones(t.art)); OnStage {
    Column(Modifier.fillMaxSize().border(1.dp, Color.White.copy(.18f), RoundedCornerShape(28.dp))) {
        Row(Modifier.fillMaxWidth().padding(10.dp)
            .background(Color.White.copy(.12f), RoundedCornerShape(21.dp))
            .border(1.dp, Color.White.copy(.16f), RoundedCornerShape(21.dp))
            .padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Art(t.art, Modifier.size(44.dp), RoundedCornerShape(15.dp), 120)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                T(tr("Lyrics"), Type.small, color = Color.White.copy(.78f))
                T(t.title, Type.item, color = Color.White)
            }
            RoundB(Icons.Rounded.Close, tr("Close lyrics"), 44.dp, 22.dp, Color.White, fill = Color.White.copy(.12f)) { app.nav.side = null }
        }
        LyricsView(t, Modifier.weight(1f), size = 23f)
    }
} } } } }
            } }
        AnimatedVisibility(rail && maxWidth >= 1180.dp && q.current != null && open == null, Modifier.align(Alignment.CenterEnd).padding(bottom = lift), enter = fadeIn() + slideInHorizontally { it }, exit = fadeOut() + slideOutHorizontally { it }) {
            val what = settings.lastPanel.takeIf { it == "queue" || it == "lyrics" && q.current?.live != true } ?: "song"
            PanelTab(what) { if (what == "song") { app.nav.side = null; app.library.settings { it.copy(songPanel = true) } } else app.nav.side = what } }
        val whole = maxWidth; AnimatedVisibility(!typing, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            Box(Modifier.fillMaxWidth().padding(start = l + m, end = r + m, bottom = foot + m), contentAlignment = Alignment.BottomCenter) { if (rail) {
                if (q.current != null) Box(Modifier.fillMaxWidth().height(tall)) {
                    OnSmoke({ fold.stirs }) { PlayerBar(app, whole - m * 2, whole >= 1180.dp) }
                }
            } else FootBar(app, fold, list, Modifier.widthIn(max = if (flat) 1560.dp else 820.dp).fillMaxWidth(), tall = if (low) Bar.Tall else Bar.Wide, song = tall, each = if (low) 56.dp else if (flat) 60.dp else 74.dp, flat = flat) { _, w -> PlayerBar(app, w, whole >= 1180.dp) } } } }
}
@Composable
private fun PlayerBar(app: Bbm, w: Dp, panel: Boolean) {
    val q by app.player.queue.collectAsState(); val t = q.current ?: return; val p = paint; val d by app.library.data.collectAsState(); val s by app.player.state.collectAsState(); val menu = LocalMenu.current; val nav = app.nav; val pos = rememberPosition(500); val low = LocalLow.current; val slim = w < 650.dp || low; val tight = w < 780.dp; val bit = if (tight) 34.dp else 38.dp; val desk = app.platform.form == Form.Desk
    fun side(x: String) { if (panel) nav.side = if (nav.side == x) null else x else { nav.show(x) } }
    val dur = app.player.durationMs
    // Anywhere on the bar that is not a key opens the player; so does a pull upwards.
    val over = remember { MutableInteractionSource() }; val near by over.collectIsHoveredAsState(); val peek = animateFloatAsState(if (near) 1f else 0f, tween(160), label = "peek")
    val large = @Composable { z: Dp -> Box(Modifier.fillMaxSize().graphicsLayer { alpha = peek.value; val v = 0.7f + 0.3f * peek.value; scaleX = v; scaleY = v }, contentAlignment = Alignment.Center) { Box(Modifier.size(z).clip(CircleShape).background(Color.Black.copy(0.55f)), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.KeyboardArrowUp, z * 0.84f, Color.White) } } }
    Box(Modifier.fillMaxSize().origin().pointerHoverIcon(PointerIcon.Hand).pointerInput(Unit) { detectTapGestures { nav.show() } }.pointerInput(Unit) { detectVerticalDragGestures { c, y -> if (y < -10) { c.consume(); nav.show() } } }) { SmokePane(words = true)
    Row(Modifier.fillMaxSize().padding(start = if (low) 7.dp else 9.dp, end = if (low) 7.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        // Wide enough: the keys on the left, the song in a pane of its own in the middle, everything else on the right.
        if (!slim) { val far = 38.dp; val roomy = w >= 900.dp
            Row(Modifier.padding(start = 3.dp), verticalAlignment = Alignment.CenterVertically) { if (w >= 800.dp) Way(Icons.Rounded.Shuffle, if (q.shuffled) tr("Shuffle is on") else tr("Shuffle"), q.shuffled, far, false, false) { app.player.toggleShuffle() }; Spacer(Modifier.width(4.dp)); SoftB(Icons.Rounded.SkipPrevious, tr("Previous"), 40.dp, 22.dp) { app.player.previous() }; Spacer(Modifier.width(8.dp)); GlowPlay(50.dp); Spacer(Modifier.width(8.dp)); SoftB(Icons.Rounded.SkipNext, tr("Next"), 40.dp, 22.dp) { app.player.next() }; Spacer(Modifier.width(4.dp)); if (w >= 800.dp) Way(if (q.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, when (q.repeat) { Repeat.Off -> tr("Repeat: off"); Repeat.All -> tr("Repeat: all"); Repeat.One -> tr("Repeat: this song") }, q.repeat != Repeat.Off, far, false, true) { app.player.cycleRepeat() } }
            Spacer(Modifier.width(10.dp)); val sh = RoundedCornerShape(20.dp)
            Row(Modifier.weight(1f).fillMaxHeight().padding(vertical = 6.dp).seekSurface(t, tr("Open the player"), hold = { menu(Menu.ForSong(t, playing = true)) }) { nav.show() }.hoverable(over).clip(sh).background(if (p.dark) Color.White.copy(0.07f) else Color.White.copy(0.55f)).padding(start = 5.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.fillMaxHeight().padding(vertical = 2.dp).aspectRatio(1f).origin(true)) { Art(t.art, Modifier.fillMaxSize(), RoundedCornerShape(15.dp), 240, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); large(26.dp) }; Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { T(t.title, Type.item.copy(fontSize = 15.5.sp, lineHeight = 19.sp)) }; if (!t.live) { Spacer(Modifier.width(8.dp)); TimeText(pos, dur, left = !roomy, style = Type.tag.copy(letterSpacing = 0.sp)); if (roomy) T(" / " + time(dur), Type.tag.copy(letterSpacing = 0.sp), color = p.faint) } }
                    val e = s.error; if (e != null) T(e, Type.small, color = p.accent) else T(t.artist, Type.small.copy(fontSize = 13.5.sp, lineHeight = 17.sp), color = paint.soft); WaveBar(slim = true, tall = 16.dp) }
                if (roomy) RoundB(Icons.Rounded.KeyboardArrowUp, tr("Open full player"), 38.dp, 24.dp, p.text) { nav.show() }; Heart(t, 38.dp); if (desk && !t.live && w >= 720.dp) Dislike(t) }
            Spacer(Modifier.width(8.dp)) }
        else Row(Modifier.weight(1f).seekSurface(t, tr("Open the player"), hold = { menu(Menu.ForSong(t, playing = true)) }) { nav.show() }.hoverable(over), verticalAlignment = Alignment.CenterVertically) { val z = if (low) 40.dp else 50.dp; Art(t.art, Modifier.size(z).origin(true), CircleShape, 240, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); Spacer(Modifier.width(13.dp)); Column(Modifier.weight(1f, false)) { T(t.title, Type.item); val e = s.error; if (e != null) T(e, Type.small, color = p.accent) else T(t.artist, Type.small, color = paint.soft) }; if (w >= 490.dp) Heart(t, 40.dp); if (desk && !t.live && w >= 550.dp) Dislike(t) }
        if (slim) Row(verticalAlignment = Alignment.CenterVertically) { if (w >= 290.dp) SoftB(Icons.Rounded.SkipPrevious, tr("Previous"), 38.dp, 21.dp) { app.player.previous() }; Spacer(Modifier.width(6.dp)); GlowPlay(if (low) 42.dp else 48.dp); RoundB(Icons.Rounded.SkipNext, tr("Next"), 48.dp, 26.dp) { app.player.next() }; if (w >= 460.dp && !t.live) RoundB(Icons.Rounded.Lyrics, tr("Lyrics"), 42.dp, 22.dp, p.soft) { side("lyrics") }; if (w >= 398.dp) RoundB(Icons.AutoMirrored.Rounded.QueueMusic, tr("Up next"), 40.dp, 22.dp, p.soft) { side("queue") } }
        else {
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (t.lossless && w > 940.dp) { Tag(if (t.highResolution) "HI-RES" else tr("LOSSLESS")); Spacer(Modifier.width(6.dp)) }
            RoundB(Icons.Rounded.Lyrics, tr("Lyrics"), bit, 20.dp, if (nav.side == "lyrics" && panel) p.accent else p.soft) { side("lyrics") }; RoundB(Icons.AutoMirrored.Rounded.QueueMusic, tr("Up next"), bit, 21.dp, if (nav.side == "queue" && panel) p.accent else p.soft) { side("queue") }; RoundB(Icons.Rounded.Tune, tr("Controls"), bit, 20.dp, if (d.sound.flat) p.soft else p.accent) { menu(Menu.Controls) }
            if (app.casts && (w >= 900.dp || app.cast.on != null)) RoundB(Icons.Rounded.Cast, app.cast.on?.let { tr("Playing on {0}", it.name) } ?: tr("Play on another device"), bit, 20.dp, if (app.cast.on != null || app.cast.joining != null) p.accent else p.soft) { menu(CastSheet) }
            if (desk && panel) { val shown = d.settings.songPanel && nav.side.let { it == null || it == "cover" }
                RoundB(Icons.Rounded.PanelRight, if (shown) tr("Hide the Now playing panel") else tr("Show the Now playing panel"), bit, 19.dp, if (shown) p.accent else p.soft) { nav.side = null; app.library.settings { it.copy(songPanel = !shown) } } }
            if (app.platform.floats) RoundB(Icons.Rounded.PictureInPictureAlt, tr("Small player"), bit, 19.dp, p.soft) { app.platform.float() }
            if (desk) { val v = app.cast.level ?: d.settings.volume; val was = remember { floatArrayOf(0.6f) }; /* Only where it comes to rest, not what it passes on the way down to nothing. */ LaunchedEffect(v) { if (v > 0f) { delay(400); was[0] = v } }; RoundB(if (v == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, tr("Mute"), bit, 20.dp, p.soft) { if (v > 0) { was[0] = v; app.player.volume(0f) } else app.player.volume(was[0]) }
                if (!tight) Slide(v, 0f..1f, tr("Volume"), Modifier.width(if (w >= 900.dp) 96.dp else 70.dp).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll) { val y = e.changes.first().scrollDelta.y; app.player.volume((app.player.volume - y * 0.04f).coerceIn(0f, 1f)) } } } }, step = 0.05f, thick = 5.dp) { app.player.volume(it) } }
        } }
    }
    // Where there is no room for the song's shape, a fine line says how far it is.
    if (slim && dur > 0) Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 30.dp).height(3.dp)) { drawRoundRect(p.text.copy(0.12f), cornerRadius = CornerRadius(size.height)); drawRoundRect(p.accent, size = Size(size.width * (pos.value.toFloat() / dur).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height)) } }
}

/** For the sofa: a rail on the left, large pages, and the song along the bottom. Left always leads to the rail and lands on the page one is on; Right leads back to the very thing one came from. */
@Composable
private fun TvShell(app: Bbm) {
    val nav = app.nav
    // The remote is never nowhere: when what it was on goes away, the page takes it again.
    var any by remember { mutableStateOf(true) }; LaunchedEffect(any, nav.open, nav.spot, nav.menu) { if (!any && !nav.open && !nav.spot && !nav.menu) { delay(240); if (nav.barred && nav.controls?.invoke() == true) return@LaunchedEffect; if (nav.page?.invoke() != true && nav.controls?.invoke() != true) nav.rail?.invoke() } }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key in listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter)) { nav.waits = false; nav.leaving = false }; false }.onFocusChanged { any = it.hasFocus }
        // Under the player and the search nothing takes the remote, not even when what it was on up there has just gone.
        .focusProperties { onEnter = { if (nav.open && app.player.queue.value.current != null || nav.spot) cancelFocusChange() } }.focusGroup()) {
        // Each part follows only what concerns it: a step of the remote or an opening rail builds nothing else anew.
        // While the rail is open all that lies behind it, with the shade over it, is one finished picture on the chip: the rail then moves over that alone. Not before the remote is used: as the app opens the rail holds it for a moment, and such a picture would make the first one late.
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = if (nav.railed && !nav.waits) CompositingStrategy.Offscreen else CompositingStrategy.Auto }) { WashGround(); TvPage(app); TvHints(app); TvShade(app) }
        TvRail(app)
    }
}
@Composable private fun TvPage(app: Bbm) { val nav = app.nav; val song = app.player.queue.collectAsState().value.current != null
    Box(Modifier.fillMaxSize().padding(start = 107.dp).focusGroup()) { Column(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalHead provides 17.dp, LocalFoot provides 10.dp, androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides Pivot) {
            // What runs on below melts into the ground before it reaches the bar, which is all one colour down there: two runs of colour and no extra layer.
            val p = paint; Pages(app, Modifier.weight(1f).fillMaxWidth().drawWithContent { drawContent(); if (song) { val h = 34.dp.toPx(); drawRect(Brush.verticalGradient(0f to p.ground.copy(0f), .55f to p.ground.copy(.72f), 1f to p.ground, startY = size.height - h, endY = size.height), Offset(0f, size.height - h), Size(size.width, h)) } }.ways(nav)) }
        TvBar(app) } }
}
@Composable private fun TvBar(app: Bbm) { val nav = app.nav; val menu = LocalMenu.current; val p = paint; val still = LocalStill.current; val q by app.player.queue.collectAsState()
    val t = q.current; if (t != null) { val pos = rememberPosition(1000); val dur = app.player.durationMs; val play = remember { FocusRequester() }
        DisposableEffect(Unit) { nav.controls = { runCatching { play.requestFocus() }.getOrDefault(false) }; onDispose { nav.controls = null; nav.inBar = false } }
        // A television draws everything at 0.94: what is 51 wide and 29 high here is the 48 and 27 that some screens cut off.
        // With the remote in it the bar comes up a little, in a bright rim. Whatever way leads there, one lands on the key that plays; Up leads back to where one was.
        val up = animateFloatAsState(if (nav.inBar) 1f else 0f, if (still) snap() else spring(0.96f, 580f), label = "bar")
        Row(Modifier.fillMaxWidth().padding(start = 39.dp, end = 51.dp, bottom = 29.dp).height(76.dp).graphicsLayer { translationY = -3.dp.toPx() * up.value }.onPreviewKeyEvent { if (it.type != KeyEventType.KeyDown) false else when (it.key) { Key.DirectionUp -> nav.page?.invoke() == true || nav.rail?.invoke() == true; Key.DirectionDown -> true; Key.Menu -> { menu(Menu.ForSong(t, playing = true)); true }; else -> false } }.onFocusChanged { nav.inBar = it.hasFocus }.focusProperties { onEnter = { runCatching { play.requestFocus() } }; onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }.focusGroup().shadow(if (nav.inBar) 12.dp else 6.dp, CircleShape).clip(CircleShape).background(p.panel).background(Brush.verticalGradient(listOf(Color.White.copy(if (nav.inBar) 0.20f else 0.11f), Color.White.copy(if (nav.inBar) 0.08f else 0.03f)))).border(if (nav.inBar) 2.5.dp else 1.dp, if (nav.inBar) SolidColor(Color.White.copy(0.92f)) else Brush.verticalGradient(listOf(Color.White.copy(0.34f), Color.White.copy(0.08f))), CircleShape).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).tap(CircleShape, sink = 0.99f, label = tr("Open the player")) { nav.show() }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) { Art(t.art, Modifier.size(58.dp), CircleShape, 384); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(t.title, Type.item.copy(fontSize = 19.sp, lineHeight = 24.sp)); T(t.artist, Type.small.copy(fontSize = 15.sp, lineHeight = 20.sp), color = paint.soft) }
            // How far the song is, in the middle of the bar where the eye looks for it.
            Row(Modifier.weight(1.3f).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { val st = Type.small.copy(fontSize = 15.sp, lineHeight = 20.sp); TimeText(pos, dur, live = t.live, style = st, color = p.text); if (!t.live && dur > 0) { Canvas(Modifier.weight(1f).padding(horizontal = 12.dp).height(5.dp)) { val r = CornerRadius(size.height); drawRoundRect(p.text.copy(0.18f), cornerRadius = r); drawRoundRect(p.accent, size = Size((size.width * (pos.value.toFloat() / dur).coerceIn(0f, 1f)).coerceAtLeast(size.height), size.height), cornerRadius = r) }; T(time(dur), st, color = p.soft) } } }
        RoundB(Icons.Rounded.OpenInFull, tr("Full player"), 50.dp, 24.dp) { nav.show() }; if (!t.live) Heart(t, 50.dp)
        RoundB(Icons.Rounded.SkipPrevious, tr("Previous"), 50.dp, 28.dp) { app.player.previous() }; PlayPause(52.dp, Color.Transparent, p.text, focus = play); RoundB(Icons.Rounded.SkipNext, tr("Next"), 50.dp, 28.dp) { app.player.next() }
        if (!t.live) RoundB(Icons.Rounded.Lyrics, tr("Lyrics"), 50.dp, 24.dp) { nav.show("lyrics") }; RoundB(Icons.AutoMirrored.Rounded.QueueMusic, tr("Up next"), 50.dp, 25.dp) { nav.show("queue") } } }
}
/** Where the keys of the remote lead from here: for a moment when a song begins to play, and whenever the remote leaves the page. They lie over the page and take no room from it. */
@Composable private fun TvHints(app: Bbm) { val nav = app.nav; val p = paint; val q by app.player.queue.collectAsState(); Box(Modifier.fillMaxSize()) {
        if (q.current != null) { var fresh by remember { mutableStateOf(true) }; LaunchedEffect(Unit) { delay(6_000); fresh = false }
            // Under a player or a sheet there is nothing to say.
            if (!nav.open && !nav.menu && !nav.spot) AnimatedVisibility(nav.inBar || nav.railed || fresh, Modifier.align(Alignment.BottomStart).padding(start = 159.dp, bottom = 111.dp), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(p.ground.copy(.90f)).padding(5.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val on = if (nav.deeper) tr("previous page") else tr("menu")
                    if (nav.inBar) { Hint(tr("Up"), tr(tr(tr("browse")))); Hint(tr("Menu"), tr("song options")); Hint(tr("Back"), on) }
                    else if (nav.railed) { Hint(tr("Right"), tr(tr(tr("browse")))); Hint(tr("Down"), tr("mini player from last tab")) }
                    else Hint(tr("Back"), if (nav.inner.isNotEmpty()) tr("one step") else if (nav.leaving) on else tr("mini player")) } } }
} }
@Composable private fun TvShade(app: Bbm) { val p = paint
    if (app.nav.railed) Box(Modifier.fillMaxHeight().fillMaxWidth(0.68f).background(Brush.horizontalGradient(0f to p.ground, 0.30f to p.ground.copy(0.985f), 0.44f to p.ground.copy(0.86f), 0.80f to p.ground.copy(0.28f), 1f to Color.Transparent)))
}
/** The rail lies over the page, so that nothing behind it moves when it opens. Its width is taken while it is laid out: nothing is composed for that. */
@Composable private fun BoxScope.TvRail(app: Bbm) { val nav = app.nav; val p = paint; val open = nav.railed; val still = LocalStill.current; val w = animateDpAsState(if (open) 243.dp else 107.dp, if (still) snap() else spring(0.9f, 480f), label = "rail"); val song = app.player.queue.collectAsState().value.current != null
    val list = tabs + listOf(Tab(Page.RadioPage, tr("Radio"), Icons.Rounded.Radio), Tab(Page.Mine2("downloads"), tr("Downloads"), Icons.Rounded.Download), Tab(Page.Studio, tr("Studio"), Icons.Rounded.Tune), Tab(Page.SettingsPage, tr("Settings"), Icons.Rounded.Settings)); val keys = remember { List(list.size + 1) { FocusRequester() } }
    val at = list.indexOfFirst { it.page == nav.current.page }.let { if (it >= 0) it else list.indexOfFirst { t -> t.page == nav.tab } }; val now by rememberUpdatedState(at); var foc by remember { mutableIntStateOf(at.coerceAtLeast(0)) }; val s = rememberStretch((if (open && foc >= 0) foc else at.coerceAtLeast(0)).toFloat()); val row = 50.dp;
    // Only who goes to the rail gets there. When what the remote was on goes away, the system would hand it to the first thing it finds, which is the rail.
    var asked by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { nav.rail = { asked = true; try { runCatching { keys[now.coerceIn(0, list.lastIndex)].requestFocus() }.getOrDefault(false) } finally { asked = false } }; onDispose { nav.rail = null } }
    Column(Modifier.layout { m, c -> val x = m.measure(c.copy(minWidth = w.value.roundToPx(), maxWidth = w.value.roundToPx())); layout(x.width, x.height) { x.place(0, 0) } }.fillMaxHeight().onPreviewKeyEvent { if (it.key == Key.DirectionDown && open && foc == list.lastIndex && song && it.type == KeyEventType.KeyDown) nav.controls?.invoke() == true else if (it.key == Key.DirectionRight) { if (it.type == KeyEventType.KeyDown && nav.page?.invoke() != true) nav.controls?.invoke(); true } else false }.onFocusChanged { nav.railed = it.hasFocus }.focusProperties { onEnter = { if (!asked && !nav.waits && requestedFocusDirection != FocusDirection.Left) cancelFocusChange() else runCatching { keys[now.coerceIn(0, list.lastIndex)].requestFocus() } } }.focusGroup().padding(start = 51.dp).padding(vertical = 29.dp), Arrangement.Center) { val pill = RoundedCornerShape(28.dp); Crest(if (open) Modifier.fillMaxWidth() else Modifier, 52.dp, words = open); Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(row).focusRequester(keys[list.size]).onFocusChanged { if (it.isFocused) foc = -1 }.tap(CircleShape, role = Role.Button) { nav.spot = true }.glass(CircleShape, navigation = true).semantics { contentDescription = tr("Search") }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { WaveRing(24.dp); if (open) { Spacer(Modifier.width(15.dp)); T(tr("Search"), Type.item, color = p.text) } }; Spacer(Modifier.height(12.dp))
            Column(Modifier.glass(pill, navigation = true).padding(5.dp).drawBehind { val h = 46.dp.toPx(); val origin = Offset(1.dp.toPx(), s.from * h); val box = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), (s.to - s.from + 1) * h); val corner = CornerRadius(23.dp.toPx()); drawRoundRect(if (open) p.text else p.fill, origin, box, corner) }) {
                list.forEachIndexed { i, t -> val lit = open && foc == i; Row(Modifier.fillMaxWidth().height(46.dp).focusRequester(keys[i]).onFocusChanged { if (it.hasFocus) foc = i }.tap(CircleShape, ring = false, role = Role.Tab) { nav.waits = true; if (i == at && nav.stack.size == 1) { if (t.page == Page.Home) nav.go(Page.Home); nav.page?.invoke() } else nav.place(t.page) }.semantics { selected = i == at; contentDescription = t.name }.padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) { Sign(t.page == Page.SettingsPage, i == at, 23.dp, if (lit) p.ground else if (i == at) (if (open) p.accent else p.onFill) else p.text.copy(.80f)) { Ic(t.icon, 23.dp, if (lit) p.ground else if (i == at) (if (open) p.accent else p.onFill) else p.text.copy(.80f)) }; if (open) { Spacer(Modifier.width(15.dp)); T(t.name, Type.item, color = if (lit) p.ground else if (i == at) p.accent else p.text.copy(.84f)) } } } }; Spacer(Modifier.weight(1f)) }
}
/** No page is a dead end for the remote: past its foot lies the song, to the left always the rail and never the song below, and to the right nothing. */
private fun Modifier.ways(nav: Nav): Modifier = composed { val focus = LocalFocusManager.current
    onKeyEvent { e -> if (e.type != KeyEventType.KeyDown) false else when (e.key) { Key.DirectionDown -> { if (!focus.moveFocus(FocusDirection.Down)) nav.controls?.invoke(); true }; Key.DirectionLeft -> { if (!focus.moveFocus(FocusDirection.Left)) nav.rail?.invoke(); true }; else -> false } }
        .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Left) nav.rail?.invoke() else if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }.focusGroup() }
/** What the remote is on stands at the same height, with its heading above and the next row in sight below. */
internal val Pivot = object : androidx.compose.foundation.gestures.BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float { val want = (containerSize * 0.32f).coerceAtMost((containerSize - size).coerceAtLeast(0f) * 0.6f); return offset - want } }

/** The player in a window of its own, above all others and as large as one likes: a strip, a card, a cover, or a tall sheet with the words of the song. What is shown follows from the room there is. */
@Composable
fun SmallPlayer(app: Bbm, pinned: Boolean = true, pin: () -> Unit = {}, shape: () -> Unit = {}, close: () -> Unit = {}, grip: Modifier = Modifier, large: () -> Unit) = CompositionLocalProvider(LocalApp provides app) { val q by app.player.queue.collectAsState(); val t = q.current; val tones = rememberTones(t?.art)
    BbmTheme(app, Form.Phone, false, tones) { Box(Modifier.fillMaxSize()) {
        FloatView(t, tones, pinned, pin, shape, close, grip, large)
        ReactionOverlay(app, compact = true)
    } } }
@Composable
private fun FloatView(t: Track?, tones: Tones?, pinned: Boolean, pin: () -> Unit, shape: () -> Unit, close: () -> Unit, grip: Modifier, large: () -> Unit) { val app = LocalApp.current; var over by remember { mutableStateOf(false) }; val pos = rememberPosition(250); val showWords = app.nav.side == "lyrics"; val line = if (showWords) rememberLine(t, pos).value else ""; val dur = app.player.durationMs; val name = t?.title ?: "1-wave"; val a by animateFloatAsState(if (over || t == null) 1f else 0f, tween(200), label = "over")
    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) { val w = maxWidth; val h = maxHeight; val sh = RoundedCornerShape(if (h < 118.dp) h / 2f else 30.dp); val strip = h < 118.dp; val tall = h > w * 1.25f && h > 330.dp; val card = !strip && !tall && w > h * 1.35f
        Box(Modifier.fillMaxSize().shadow(9.dp, sh).clip(sh).onPointerMove { over = it }.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll && e.changes.none { it.isConsumed }) app.player.volume((app.player.volume - e.changes.first().scrollDelta.y * 0.04f).coerceIn(0f, 1f)) } } }) { Fluid(tones); OnStage {
            val vol = app.library.data.collectAsState().value.settings.volume.let { app.cast.level ?: it }; var told by remember { mutableStateOf(false) }; val seen = remember { booleanArrayOf(false) }; LaunchedEffect(vol) { if (seen[0]) { told = true; delay(900); told = false }; seen[0] = true }
            val keys = @Composable { s: Dp, more: Boolean -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(s * 0.12f)) { if (more && t != null) Heart(t, s * 0.9f); if (w >= 300.dp || !strip) RoundB(Icons.Rounded.SkipPrevious, tr("Previous"), s, s * 0.52f) { app.player.previous() }; PlayPause(s * 1.18f); RoundB(Icons.Rounded.SkipNext, tr("Next"), s, s * 0.52f) { app.player.next() }; if (more) RoundB(Icons.Rounded.OpenInFull, tr("Large window"), s * 0.9f, s * 0.42f, onClick = large) } }
            val words = @Composable { m: Modifier, big: Boolean, mid: Boolean -> Column(m, horizontalAlignment = if (mid) Alignment.CenterHorizontally else Alignment.Start) { /* A long name runs past once; where there is hardly any room it is shortened. The handles of the window lie beside the name. */ T(name, if (big) Type.head else Type.item, Modifier.padding(end = if (card) 96.dp else 0.dp).then(if (w > 330.dp) Modifier.basicMarquee(iterations = if (LocalStill.current) 0 else 1) else Modifier)); if (t != null) Raised(if (strip) line.ifEmpty { t.artist } else t.artist, if (big) Type.item else Type.small, Color.White.copy(0.86f)) } }
            when {
                strip -> { val z = h * 0.70f; Row(Modifier.fillMaxSize().padding(horizontal = h * 0.13f), verticalAlignment = Alignment.CenterVertically) { Ring(if (dur > 0) pos.value.toFloat() / dur else 0f, z, Color.White, Modifier.brief(tr("Open the large window"), large), thick = 2.5.dp) { Art(t?.art, Modifier.size(z - 9.dp), CircleShape, 200) }; Spacer(Modifier.width(12.dp)); if (w > 210.dp) words(Modifier.weight(1f), h > 88.dp, false) else Spacer(Modifier.weight(1f)); if (w > 560.dp) { WaveBar(Modifier.width(w * 0.30f).padding(horizontal = 14.dp), slim = true, tall = h * 0.34f) }; keys(minOf(h * 0.46f, 46.dp), false)
                    if (w > 330.dp) AnimatedVisibility(over, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) { Row { if (w > 400.dp) { if (t != null && !t.live) { Heart(t, 28.dp); if (app.platform.form == Form.Desk && w > 440.dp) Dislike(t, 28.dp) }; RoundB(if (pinned) Icons.Rounded.PushPin else Icons.Rounded.Unpin, if (pinned) tr("Let other windows cover it") else tr("Keep above other windows"), 28.dp, 14.dp, onClick = pin) }; RoundB(Icons.Rounded.AspectRatio, tr("Another shape"), 28.dp, 14.dp, onClick = shape); RoundB(Icons.Rounded.Close, tr("Close"), 28.dp, 15.dp, onClick = close) } } } }
                card -> Row(Modifier.fillMaxSize().padding(h * 0.085f), verticalAlignment = Alignment.CenterVertically) { val r = RoundedCornerShape(minOf(h * 0.12f, 22.dp)); Art(t?.art, Modifier.fillMaxHeight().aspectRatio(1f).shadow(12.dp, r).brief(tr("Open the large window"), large), r, 900); Spacer(Modifier.width(h * 0.11f)); Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceBetween) { words(Modifier.padding(top = 2.dp), h > 190.dp, false); if (h > 150.dp && h <= 400.dp && line.isNotEmpty()) T(line, if (h > 280.dp) Type.head else Type.small, color = Color.White, lines = if (h > 240.dp) 2 else 1); if (showWords && h > 400.dp && t != null) Box(Modifier.weight(1f).padding(vertical = 6.dp).ownWheel()) { LyricsView(t, Modifier.fillMaxSize(), size = (h.value * 0.066f).coerceIn(16f, 30f), pad = 10.dp) }; WaveBar(slim = h < 230.dp, tall = (h * 0.17f).coerceIn(22.dp, 44.dp)); Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { keys((h * 0.23f).coerceIn(30.dp, 54.dp), w > 460.dp) } } }
                tall -> Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 48.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) { val room = h > 560.dp; val side = if (room) minOf(w - 36.dp, h * 0.36f) else minOf(w - 36.dp, h - 236.dp); val r = RoundedCornerShape(24.dp); Art(t?.art, Modifier.size(side.coerceAtLeast(60.dp)).shadow(16.dp, r).brief(tr("Open the large window"), large), r, 1000); Spacer(Modifier.height(14.dp)); words(Modifier, true, true)
                    if (showWords && room && t != null) Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp).ownWheel()) { LyricsView(t, Modifier.fillMaxSize(), size = (w.value * 0.062f).coerceIn(17f, 34f), pad = 10.dp) } else Spacer(Modifier.weight(1f)); WaveBar(slim = !room, tall = if (room) 38.dp else 26.dp); Spacer(Modifier.height(6.dp)); keys((w * 0.13f).coerceIn(38.dp, 58.dp), w > 290.dp) }
                else -> { Art(t?.art, Modifier.fillMaxSize(), RectangleShape, 1200); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(0.42f * a), 0.42f to Color.Black.copy(0.12f * a), 0.68f to Color.Black.copy(0.62f), 0.84f to Color.Black.copy(0.90f), 1f to Color.Black.copy(0.96f))))
                    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (h > 180.dp) words(Modifier, h > 240.dp, true); if (a > 0.01f || h <= 180.dp) Box(Modifier.graphicsLayer { alpha = if (h <= 180.dp) 1f else a }.padding(vertical = 6.dp)) { keys((h * 0.16f).coerceIn(32.dp, 56.dp), w > 280.dp) }; if (h > 150.dp) WaveBar(slim = true, tall = 24.dp) } } }
            if (told) Box(Modifier.align(Alignment.Center).clip(CircleShape).background(Color.Black.copy(0.66f)).padding(horizontal = 14.dp, vertical = 6.dp)) { T(tr("Volume {0} %", (vol * 100).roundToInt()), Type.small, color = Color.White) }
            // The handles of the window, which come with the mouse.
            if (!strip) Row(Modifier.align(Alignment.TopEnd).padding(8.dp).graphicsLayer { alpha = if (over) 1f else 0f }.clip(CircleShape).background(Color.Black.copy(0.34f)).padding(2.dp)) { val c = if (w > 220.dp) 28.dp else 24.dp; RoundB(if (pinned) Icons.Rounded.PushPin else Icons.Rounded.Unpin, if (pinned) tr("Let other windows cover it") else tr("Keep above other windows"), c, c * 0.5f, Color.White, onClick = pin); if (w > 150.dp) RoundB(Icons.Rounded.AspectRatio, tr("Another shape"), c, c * 0.5f, Color.White, onClick = shape); RoundB(Icons.Rounded.Close, tr("Close"), c, c * 0.54f, Color.White, onClick = close) }
            Canvas(Modifier.align(Alignment.BottomEnd).then(grip).padding(start = 5.dp, top = 5.dp, end = 7.dp, bottom = 7.dp).size(13.dp).graphicsLayer { alpha = a * 0.8f }) { for (k in 1..2) drawLine(Color.White, Offset(size.width, size.height * (1f - k * 0.45f)), Offset(size.width * (1f - k * 0.45f), size.height), 1.6.dp.toPx(), StrokeCap.Round) } }
            Box(Modifier.fillMaxSize().border(1.dp, Brush.linearGradient(listOf(Color.White.copy(0.42f), Color.White.copy(0.08f), Color.White.copy(0.24f))), sh)) } } }
/** The wheel belongs to what is in here, and not to the volume. */
private fun Modifier.ownWheel() = pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll) e.changes.forEach { it.consume() } } } }
/** A short click opens; a longer hold is left to the window, which is dragged by it. */
private fun Modifier.brief(label: String, go: () -> Unit) = semantics { contentDescription = label; role = Role.Button; onClick { go(); true } }.pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); val up = waitForUpOrCancellation(); if (up != null && up.uptimeMillis - d.uptimeMillis < 250) { up.consume(); go() } } }
private fun Modifier.onPointerMove(f: (Boolean) -> Unit) = pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Enter || e.type == PointerEventType.Move) f(true) else if (e.type == PointerEventType.Exit) f(false) } } }
/** The line being sung now, or nothing. */
@Composable private fun rememberLine(t: Track?, pos: State<Long>): State<String> { val d by LocalApp.current.library.data.collectAsState(); val ly = rememberLyrics(t)
    return remember(ly) { derivedStateOf { val l = (ly as? Load.Done)?.v; if (l?.synced != true) "" else l.lines.lastOrNull { it.start <= pos.value + d.settings.lyricsOffset + 150 }?.text.orEmpty().let { if (d.settings.letters == Letters.Own) it else Latin.of(it) } } } }
/** In Android's floating window, in three shapes: the cover, wide with the line being sung, tall with the lyrics. The buttons are Android's own. All sizes follow the window, which can be drawn larger with two fingers. */
@Composable
fun FloatingPicture(app: Bbm) = CompositionLocalProvider(LocalApp provides app) { val q by app.player.queue.collectAsState(); val t = q.current; val tones = rememberTones(t?.art); BbmTheme(app, Form.Phone, false, tones) { val pos = rememberPosition(250); val dur = app.player.durationMs; val showWords = app.nav.side == "lyrics"
    val ly = if (showWords && t != null) rememberLyrics(t) else null
    val now = if (showWords) rememberLine(t, pos).value else ""
    BoxWithConstraints(Modifier.fillMaxSize()) { val w = maxWidth; val h = maxHeight; val u = minOf(w, h); fun type(k: Float, base: TextStyle) = base.copy(fontSize = (u.value * k).coerceAtLeast(8f).sp, lineHeight = (u.value * k * 1.24f).coerceAtLeast(10f).sp)
        val names = @Composable { k: Float, m: Modifier -> Column(m) { T(t?.title ?: "1-wave", type(k, Type.item)); T(t?.artist.orEmpty(), type(k * 0.8f, Type.small), color = Color.White.copy(0.80f)) } }
        val way = @Composable { m: Modifier -> Canvas(m.fillMaxWidth().height((u * 0.022f).coerceAtLeast(2.dp))) { val r = CornerRadius(size.height); drawRoundRect(Color.White.copy(0.28f), cornerRadius = r); if (dur > 0) drawRoundRect(Color.White, size = Size(size.width * (pos.value.toFloat() / dur).coerceIn(0f, 1f), size.height), cornerRadius = r) } }
        Fluid(tones); OnStage { when {
            w > h * 1.3f -> Row(Modifier.fillMaxSize().padding(u * 0.085f), verticalAlignment = Alignment.CenterVertically) { val r = RoundedCornerShape(u * 0.10f); Art(t?.art, Modifier.fillMaxHeight().aspectRatio(1f).shadow(8.dp, r), r, 600); Spacer(Modifier.width(u * 0.08f)); Column(Modifier.weight(1f).fillMaxHeight()) { names(0.105f, Modifier); Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) { AnimatedContent(now, transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "line") { T(it, type(0.092f, Type.item), color = Color.White, lines = 3) } }; way(Modifier) } }
            h > w * 1.2f -> Column(Modifier.fillMaxSize().padding(u * 0.07f)) { val words = (ly as? Load.Done)?.v != null; if (words && t != null) { Row(verticalAlignment = Alignment.CenterVertically) { val r = RoundedCornerShape(u * 0.05f); Art(t.art, Modifier.size(u * 0.21f), r, 300); Spacer(Modifier.width(u * 0.05f)); names(0.070f, Modifier.weight(1f)) }; LyricsView(t, Modifier.weight(1f).fillMaxWidth().padding(vertical = u * 0.03f), size = (u.value * 0.088f).coerceAtLeast(10f), pad = 2.dp, plain = true) }
                else { val r = RoundedCornerShape(u * 0.08f); Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Art(t?.art, Modifier.aspectRatio(1f).shadow(10.dp, r), r, 800) }; names(0.080f, Modifier.padding(vertical = u * 0.04f)) }; way(Modifier) }
            else -> { Art(t?.art, Modifier.fillMaxSize(), RectangleShape, 1000); Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.30f to Color.Black.copy(0.66f), 0.62f to Color.Black.copy(0.88f), 1f to Color.Black.copy(0.95f))).padding(start = u * 0.075f, end = u * 0.075f, top = u * 0.20f, bottom = u * 0.07f)) { if (now.isNotEmpty()) { T(now, type(0.085f, Type.item), color = Color.White, lines = 2); Spacer(Modifier.height(u * 0.03f)) }; names(0.075f, Modifier); Spacer(Modifier.height(u * 0.045f)); way(Modifier) } } } } } } }

/** A step of the page itself that Back takes back first. */
@Composable fun OnBack(on: Boolean, go: () -> Unit) { val nav = LocalApp.current.nav; val now by rememberUpdatedState(go); if (on) DisposableEffect(Unit) { val f = { now() }; nav.inner += f; onDispose { nav.inner -= f } } }

/** The way through the app in a large window: one quiet column, or only its icons. Search stays above and the tools below, however long the list of playlists is. */
@Composable
private fun DesktopLibrary(app: Bbm, modifier: Modifier, slim: Boolean, /** A low window: the lines draw together, so that playlists stay in sight. */ tight: Boolean) {
    val p = paint
    val library by app.library.data.collectAsState()
    val visibleLists = remember(library.playlists) { distinctQueues(library.playlists) }
    val titles = remember(visibleLists) { playlistTitles(visibleLists) }
    val menu = LocalMenu.current
    val yours = listOf(
        Tab(Page.Mine2("liked"), tr("Liked songs"), Icons.Rounded.Favorite),
        Tab(Page.Mine2("queued"), tr("Queued songs"), Icons.AutoMirrored.Rounded.QueueMusic),
        Tab(Page.Mine2("downloads"), tr("Downloads"), Icons.Rounded.Download),
        Tab(Page.Mine2("own"), tr("Local files"), Icons.Rounded.Folder)
    )
    val tools = listOf(Tab(Page.Studio, tr("Studio"), Icons.Rounded.Tune), Tab(Page.SettingsPage, tr("Settings"), Icons.Rounded.Settings))
    val width by animateDpAsState(if (slim) 68.dp else 220.dp, if (LocalStill.current) snap() else spring(1f, 500f), label = "sidebar")
    val round = RoundedCornerShape(12.dp)
    @Composable fun Line(name: String, /** Left out, the blue ring of the search. */ icon: ImageVector?, active: Boolean = false, fill: Color = Color.Transparent, soft: Boolean = false, go: () -> Unit) {
        Row(Modifier.fillMaxWidth().height(if (tight) 34.dp else 40.dp).then(if (slim) Modifier.named(name) else Modifier).tap(round, label = name, onClick = go).semantics { contentDescription = name; selected = active }
            .clip(round).then(if (active) Modifier.litPill(round) else Modifier.background(fill)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon == null) WaveRing(21.dp) else Ic(icon, 20.dp, if (active) p.onAccent else if (soft) p.soft else p.text.copy(.82f))
            if (!slim) T(name, Type.item.copy(fontSize = 14.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium), Modifier.padding(start = 13.dp), if (active) p.onAccent else if (soft) p.soft else p.text)
        }
    }
    @Composable fun Links(l: List<Tab>) = l.forEach { x -> Line(x.name, x.icon, app.nav.current.page == x.page) { app.nav.go(x.page) } }
    @Composable fun Section(name: String, end: @Composable () -> Unit = {}) {
        if (slim) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp).height(1.dp).background(p.line))
        else Row(Modifier.fillMaxWidth().padding(top = if (tight) 4.dp else 12.dp).height(if (tight) 30.dp else 34.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T(name, Type.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold), Modifier.weight(1f), p.soft); end()
        }
    }
    val fold = { app.library.settings { it.copy(slimSidebar = !slim) } }
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.width(width).clip(shape).background(if (p.dark) Color.White.copy(if (p.pure) .07f else .045f) else Color.White.copy(.42f)).border(1.dp, p.edge, shape).padding(12.dp)) {
        if (slim) RoundB(Icons.Rounded.PanelLeft, tr("Wide sidebar"), 44.dp, 20.dp, p.soft, onClick = fold)
        else Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(36.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) { Wordmark(13.dp); Premium(Modifier.padding(top = 4.dp), 9f) }
            RoundB(Icons.Rounded.PanelLeft, tr("Compact sidebar"), 38.dp, 19.dp, p.soft, onClick = fold)
        }
        Spacer(Modifier.height(8.dp))
        Line(tr("Search"), null, fill = p.text.copy(.06f), soft = true) { app.nav.spot = true }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 10.dp)) {
            item { Links(tabs + Tab(Page.RadioPage, tr("Radio"), Icons.Rounded.Radio)) }
            item { Section(tr("Your music")); Links(yours) }
            item {
                Section(tr("Playlists")) { RoundB(Icons.Rounded.Add, tr("New playlist"), if (tight) 30.dp else 34.dp, 18.dp, p.text.copy(.82f)) { menu(Menu.Name(null)) } }
                if (slim) Line(tr("New playlist"), Icons.Rounded.Add, soft = true) { menu(Menu.Name(null)) }
            }
            items(visibleLists.size, { visibleLists[it].id }) { i ->
                val list = visibleLists[i]
                val page = Page.OwnList(list.id)
                val title = titles.getValue(list.id)
                Row(Modifier.fillMaxWidth().then(if (slim) Modifier.named(title) else Modifier).tap(round, label = title, hold = { menu(Menu.Name(list)) }) { app.nav.go(page) }
                    .semantics { contentDescription = title; selected = page == app.nav.current.page }
                    .clip(round).background(if (page == app.nav.current.page) p.text.copy(.14f) else Color.Transparent)
                    .padding(horizontal = 4.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(list, 36.dp)
                    if (!slim) Column(Modifier.weight(1f).padding(start = 11.dp)) {
                        T(title, Type.item.copy(fontSize = 14.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium))
                        T(songCount(list.tracks.size), Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp), color = p.soft)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(1.dp).background(p.line))
        Links(tools)
    }
}

/** All that is left of the column at the right once it is closed: a slim tab of glass at the rim. Pointed at, it says what it brings back; a click or a pull to the left does so. */
@Composable private fun PanelTab(what: String, back: () -> Unit) { val p = paint; val hand = remember { MutableInteractionSource() }; val over by hand.collectIsHoveredAsState(); var held by remember { mutableStateOf(false) }; val shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp); val go by rememberUpdatedState(back); val pull = remember { floatArrayOf(0f) }
    val (icon, name) = when (what) { "lyrics" -> Icons.Rounded.Lyrics to tr("Lyrics"); "queue" -> Icons.AutoMirrored.Rounded.QueueMusic to tr("Up next"); else -> Icons.Rounded.PanelRight to tr("Now playing") }
    Row(Modifier.hoverable(hand).onFocusChanged { held = it.isFocused }.draggable(rememberDraggableState { pull[0] += it }, androidx.compose.foundation.gestures.Orientation.Horizontal, onDragStarted = { pull[0] = 0f }, onDragStopped = { if (pull[0] < -12f) go() })
        .tap(shape, label = tr("Bring back {0}", name), onClick = back).semantics { contentDescription = tr("Bring back {0}", name) }.glass(shape, strong = true, lift = 5.dp).height(72.dp).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 18.dp, p.text, Modifier.rotate(180f))
        AnimatedVisibility(over || held, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) { Row(Modifier.padding(start = 4.dp, end = 13.dp), verticalAlignment = Alignment.CenterVertically) { Ic(icon, 19.dp, p.text); T(name, Type.item.copy(fontSize = 14.sp), Modifier.padding(start = 9.dp)) } } } }

/** Pushed to the right with a finger, the mouse or two fingers on a trackpad, it goes; let go too early, it comes back. */
@Composable private fun Modifier.awayRight(gone: () -> Unit): Modifier { val scope = rememberCoroutineScope(); val x = remember { Animatable(0f) }; val end by rememberUpdatedState(gone); val wide = remember { floatArrayOf(1f) }; val wait = remember { arrayOfNulls<Job>(1) }; val still = LocalStill.current
    suspend fun let(speed: Float) { if (x.value > wide[0] * 0.28f || speed > 900f && x.value > 12f) { if (still) x.snapTo(wide[0] * 1.2f) else x.animateTo(wide[0] * 1.2f, tween(170)); end(); /* Asked for again while it still folds up, it stands in its place. */ delay(500); x.snapTo(0f) } else x.animateTo(0f, spring(0.9f, 500f)) }
    return onSizeChanged { wide[0] = it.width.toFloat().coerceAtLeast(1f) }.graphicsLayer { translationX = x.value; alpha = 1f - 0.7f * (x.value / wide[0]).coerceIn(0f, 1f) }
        .draggable(rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d).coerceAtLeast(0f)) } }, androidx.compose.foundation.gestures.Orientation.Horizontal, onDragStopped = { v -> let(v) })
        .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type != PointerEventType.Scroll) continue; val d = e.changes.first().scrollDelta; if (abs(d.x) <= abs(d.y)) continue; e.changes.forEach { it.consume() }
            // A trackpad says how far, but not when the fingers are lifted: a short pause stands for that.
            wait[0]?.cancel(); wait[0] = scope.launch { x.snapTo((x.value - d.x * 24.dp.toPx()).coerceAtLeast(0f)); if (x.value > wide[0] * 0.45f) let(0f) else { delay(160); let(0f) } } } } } }

/** The song and what comes next, when it is asked for. Its keys are those of the bar below, and are not repeated here. */
@Composable private fun ListeningPane(app: Bbm, modifier: Modifier) {
    val q by app.player.queue.collectAsState()
    val t = q.current ?: return
    val p = paint
    LazyColumn(modifier.awayRight { app.library.settings { it.copy(songPanel = false) } }.clip(RoundedCornerShape(22.dp)).background(p.panel.part(if (p.dark) .55f else .62f)).border(1.dp, p.edge, RoundedCornerShape(22.dp)), contentPadding = PaddingValues(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(tr("Now playing"), Type.head, Modifier.weight(1f))
                RoundB(Icons.Rounded.Close, tr("Close the Now playing panel"), 38.dp, 19.dp, p.soft) { app.library.settings { it.copy(songPanel = false) } }
            }
            val shape = RoundedCornerShape(23.dp)
            Art(t.art, Modifier.fillMaxWidth().aspectRatio(1f).shadow(9.dp, shape).tap(shape, sink = 0.99f, label = tr("Open the player")) { app.nav.show() }, shape, 580)
            T(t.title, Type.head, Modifier.padding(top = 14.dp), lines = 2)
            T(t.artist, Type.small, color = p.soft)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                T(tr("Up next"), Type.item, Modifier.weight(1f))
                RoundB(Icons.AutoMirrored.Rounded.QueueMusic, tr("Open queue"), 44.dp, 21.dp) { app.nav.side = "queue" }
            }
        }
        val count = (q.tracks.size - q.index - 1).coerceIn(0, 8)
        if (count == 0) item { T(tr("End of queue"), Type.small, color = p.soft) }
        items(count) { offset ->
            val index = q.index + offset + 1
            val next = q.tracks[index]
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).tap(RoundedCornerShape(14.dp), label = next.title) {
                if (app.player.queue.value.tracks.getOrNull(index)?.id == next.id) app.player.jump(index)
            }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(next.art, Modifier.size(44.dp), RoundedCornerShape(12.dp), 120)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    T(next.title, Type.item)
                    T(next.artist, Type.small, color = p.soft)
                }
            }
        }
    }
}
