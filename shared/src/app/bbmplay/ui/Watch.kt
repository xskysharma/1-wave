package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

// The video of a song: in the place of its cover, and over the whole screen.

/** The player, or the film that fills the screen in its stead: what nobody sees is not drawn behind it. */
@Composable fun NowPlaying(tones: Tones?, modifier: Modifier = Modifier, close: () -> Unit) { val app = LocalApp.current; val t = app.player.queue.collectAsState().value.current
    if (app.cinema.full && app.cinema.on && t != null && !t.live) Theatre(t, modifier) else Player(tones, modifier, close) }

/** The film itself. Until its first picture is there, the cover stands in its place. */
@Composable private fun FilmBox(t: Track, show: Cinema.Show, modifier: Modifier) { val app = LocalApp.current; var seen by remember(show) { mutableStateOf(false) }; val a = animateFloatAsState(if (seen) 1f else 0f, if (LocalStill.current) snap() else tween(260), label = "film"); val covered by remember(show) { derivedStateOf { a.value < 1f } }
    Box(modifier.background(Color.Black)) { if (covered) Art(t.art, Modifier.fillMaxSize(), RectangleShape, 900); app.platform.Film(show, Modifier.fillMaxSize().graphicsLayer { alpha = a.value }) { seen = true } } }

/** The film where the cover was, as large as that place allows. */
@Composable internal fun FilmStage(t: Track, show: Cinema.Show, side: Dp) { val c = LocalApp.current.cinema; val w = minOf(side, side * 0.76f * show.aspect); val r = RoundedCornerShape(minOf(20.dp, side * 0.07f)); val flat = LocalForm.current == Form.Tv || LocalApp.current.light
    Box(Modifier.size(w, w / show.aspect).then(if (flat) Modifier else Modifier.shadow(26.dp, r, spotColor = Color.Black, ambientColor = Color.Black)).clip(r).border(1.dp, Color.White.copy(0.16f), r)) { FilmBox(t, show, Modifier.fillMaxSize())
        if (LocalForm.current != Form.Tv && side >= 150.dp) RoundB(Icons.Rounded.OpenInFull, tr("Full screen"), 40.dp, 19.dp, Color.White, Color.Black.copy(0.46f), Modifier.align(Alignment.BottomEnd).padding(6.dp)) { c.full = true } } }

/** Song or video, at the foot of the picture. Where there is no room for it, the menu of the song has the same. */
@Composable internal fun BoxScope.FilmSwitch(t: Track, side: Dp) { val app = LocalApp.current; val c = app.cinema; if (!c.offers(t) && !(c.on && c.missing?.first == t.id)) return; val tv = LocalForm.current == Form.Tv; val small = side < 150.dp; val miss = c.missing?.takeIf { it.first == t.id }?.second
    // What it has to say is said once, and then leaves the cover alone.
    var told by remember(miss) { mutableStateOf(false) }; LaunchedEffect(miss) { if (miss != null) { delay(5000); told = true } }
    val words = if (!c.on || small) null else if (c.looking) tr("Looking for the video") else miss?.takeIf { !told }
    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        if (words != null) T(words, Type.small.copy(fontSize = 12.5.sp), Modifier.clip(CircleShape).background(Color.Black.copy(0.62f)).padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, Color.White)
        if (!tv && !small) Row(Modifier.clip(CircleShape).background(Color.Black.copy(0.62f)).border(1.dp, Color.White.copy(0.20f), CircleShape).padding(3.dp)) { val g = if (softKeys()) rememberGlow(true) else null; for ((name, on) in listOf(tr("Song") to !c.on, tr("Video") to c.on)) Box(Modifier.semantics { selected = on }.tap(CircleShape, sink = 0.95f, role = Role.Tab, label = name) { if (!on) { c.toggle(); app.platform.tick() } }.then(if (on && g != null) Modifier.glowing(g, true) else Modifier.clip(CircleShape).background(if (on) Color.White.copy(0.94f) else Color.Transparent)).height(34.dp).widthIn(min = 68.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            T(name, Type.small.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = if (!on) Color.White else g?.ink ?: Color(0xFF14151A)) } } } }

/** The line that is being sung, with its meaning under it when translations are wanted. */
@Composable private fun Caption(t: Track, size: Float) { val app = LocalApp.current; val l = (rememberLyrics(t) as? Load.Done)?.v?.takeIf { it.synced } ?: return; val s = app.library.data.collectAsState().value.settings; val foreign = remember(l) { Latin.reads(l) }; val latin = remember(l, foreign) { if (foreign) Latin.of(l) else null }; val meaning = rememberMeaning(l); val pos = rememberPosition(120)
    val i by remember(l, s.lyricsOffset) { derivedStateOf { l.lines.indexOfLast { it.start <= pos.value + s.lyricsOffset + 120 } } }; val own = l.lines.getOrNull(i)?.text?.takeIf { it.isNotBlank() } ?: return
    val said = latin?.lines?.getOrNull(i)?.text?.takeIf { it.isNotBlank() && it != own }; val means = meaning?.getOrNull(i)?.takeIf { it.isNotBlank() && it != own }; val alone = means != null && s.translateOnly
    val first = if (alone) means!! else if (s.letters == Letters.Hinglish && said != null) said else own; val under = listOfNotNull(said.takeIf { !alone && s.letters == Letters.Both }, means.takeIf { !alone })
    Column(Modifier.widthIn(max = 900.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(0.58f)).padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { T(first, Type.head.copy(fontSize = size.sp, lineHeight = (size * 1.3f).sp), color = Color.White, lines = 2, align = TextAlign.Center); for (x in under) T(x, Type.item.copy(fontSize = (size * 0.78f).sp, lineHeight = (size * 1.05f).sp), color = Color.White.copy(0.84f), lines = 2, align = TextAlign.Center) } }

/** The film over the whole screen. The keys come when they are asked for and leave by themselves. */
@Composable internal fun Theatre(t: Track, modifier: Modifier) { val app = LocalApp.current; val c = app.cinema; val tv = LocalForm.current == Form.Tv; val s by app.player.state.collectAsState(); val still = LocalStill.current; val show = c.show?.takeIf { it.song == t.id }; val miss = c.missing?.takeIf { it.first == t.id }?.second
    var up by remember { mutableStateOf(true) }; var touched by remember { mutableIntStateOf(0) }; val room = remember { FocusRequester() }; val play = remember { FocusRequester() }; val skips = remember { Skips() }
    fun seen() { up = true; touched++ }
    DisposableEffect(Unit) { val out = { c.full = false }; app.nav.film = out; app.platform.wide(true); onDispose { app.nav.film = null; c.full = false; app.platform.wide(false) } }
    DisposableEffect(s.playing) { app.platform.awake(s.playing); onDispose { app.platform.awake(false) } }
    LaunchedEffect(up, touched, s.playing, app.nav.menu) { if (up && s.playing && !still && !app.nav.menu) { delay(3800); up = false } }
    LaunchedEffect(miss) { if (miss != null) { delay(2600); c.full = false } }
    LaunchedEffect(up, app.nav.menu) { if (!app.nav.menu) repeat(6) { delay(40); if (runCatching { (if (up) play else room).requestFocus() }.getOrDefault(false)) return@LaunchedEffect } }
    OnStage { Box(modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e -> if (e.type != KeyEventType.KeyDown || e.key == Key.Back || e.key == Key.Escape) false else { val was = up; seen(); !was && e.key in listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter) } }.focusRequester(room).focusable()
        .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Move && e.changes.firstOrNull()?.let { it.type == PointerType.Mouse && !it.pressed } == true) seen() } } }, contentAlignment = Alignment.Center) {
        if (show != null) FilmBox(t, show, Modifier.aspectRatio(show.aspect)) else Art(t.art, Modifier.fillMaxHeight(0.52f).aspectRatio(1f), RoundedCornerShape(20.dp), 900)
        if (!tv) Box(Modifier.fillMaxSize().seekSurface(t, if (up) tr("Hide the controls") else tr("Show the controls"), skips = skips) { if (up) up = false else seen() }) { SkipGlow(skips, RectangleShape) { 1f } }
        AnimatedVisibility(up, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(160)), exit = fadeOut(tween(260))) { Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(0.72f), Color.Transparent))).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = if (tv) 48.dp else 14.dp, vertical = if (tv) 26.dp else 10.dp).padding(bottom = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!tv) { RoundB(Icons.Rounded.CloseFullscreen, tr("Back to the player"), 46.dp, 22.dp) { c.full = false }; Spacer(Modifier.width(8.dp)) }
            Column(Modifier.weight(1f)) { T(t.title, Type.head); T(t.artist, Type.small, color = Color.White.copy(0.78f)) }
            Way(Icons.Rounded.Lyrics, if (c.words) tr("Hide the lyrics") else tr("Show the lyrics"), c.words, 48.dp, true, false) { c.words = !c.words; seen() } } }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(if (up) Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.78f)))) else Modifier).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = if (tv) 48.dp else 22.dp).padding(top = 30.dp, bottom = if (tv) 26.dp else 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val words = if (show == null) miss ?: if (c.looking) tr("Looking for the video") else null else null
            if (words != null) T(words, Type.item, Modifier.clip(CircleShape).background(Color.Black.copy(0.62f)).padding(horizontal = 16.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite }, Color.White) else if (c.words) Caption(t, if (tv) 25f else if (LocalForm.current == Form.Desk) 22f else 18f)
            AnimatedVisibility(up, enter = fadeIn(tween(160)) + expandVertically(tween(180)), exit = fadeOut(tween(200)) + shrinkVertically(tween(240))) { Column(Modifier.padding(top = 10.dp).widthIn(max = 1100.dp), horizontalAlignment = Alignment.CenterHorizontally) { WaveBar(tall = if (tv) 40.dp else 32.dp)
                Row(Modifier.padding(top = 2.dp).focusGroup(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) { RoundB(Icons.Rounded.SkipPrevious, tr("Previous"), 50.dp, 26.dp, fill = Color.White.copy(0.14f)) { app.player.previous(); seen() }; PlayPause(60.dp, focus = play, glass = true, outlined = true); RoundB(Icons.Rounded.SkipNext, tr("Next"), 50.dp, 26.dp, fill = Color.White.copy(0.14f)) { app.player.next(); seen() } } } } } } } }
