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
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.bbmplay.audio.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.text.style.TextAlign

/** One thing that Spotlight can do. */
private class Find(val section: String, val name: String, val sub: String, val icon: ImageVector, val art: String? = null, val round: Boolean = false, /** The song, where it is one: it has options of its own. */ val track: Track? = null, val go: () -> Unit)

/** Search that floats over whatever is on the page, the only one there is. Its field lies low, under the thumb and above the keyboard, and the answers grow upwards from it, the best one nearest; at a desk it hangs in the upper half, where the eyes are. Type, press Enter, done. The arrows move the lit field, and the first answer finishes the word one is typing. */
@Composable
fun Spotlight(app: Bbm) { if (LocalForm.current == Form.Tv) { TvSearch(app); return }; val nav = app.nav; val p = paint; val still = LocalStill.current; val form = LocalForm.current; val desk = form == Form.Desk; val low = LocalLow.current; val haze = LocalHaze.current; val soft = form == Form.Phone && haze != null && app.platform.blurs && app.library.data.collectAsState().value.settings.glass
    // On a phone the whole page melts away behind the search.
    AnimatedVisibility(nav.spot, enter = fadeIn(tween(140)), exit = fadeOut(tween(160))) { Box(Modifier.fillMaxSize().then(if (soft) Modifier.hazeEffect(haze) { blurRadius = 30.dp; noiseFactor = 0f; backgroundColor = p.ground; tints = listOf(HazeTint(p.ground.copy(0.35f))) } else Modifier).background(Color.Black.copy(if (form == Form.Phone && !soft) 0.46f else if (p.dark) 0.34f else 0.14f)).pointerInput(Unit) { detectTapGestures { nav.spot = false } }) }
    BoxWithConstraints(Modifier.fillMaxSize()) { val spacious = desk && !low && maxWidth >= 660.dp; val maxHeight = maxHeight; val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding(); val top = if (desk) (maxHeight * 0.16f).coerceIn(18.dp, 148.dp) else WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + if (low) 6.dp else 12.dp; val rim = if (form == Form.Phone) 12.dp else 20.dp; val bottom = if (desk) 0.dp else maxOf(ime, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()) + if (low) 8.dp else if (ime > 60.dp) 16.dp else (maxHeight * 0.13f).coerceIn(48.dp, 112.dp)
        AnimatedVisibility(nav.spot, Modifier.align(if (desk) Alignment.TopCenter else Alignment.BottomCenter).sweep(steps = false) { w -> if (w < 0) { nav.spot = false; true } else false }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(top = top, start = rim, end = rim, bottom = bottom), enter = fadeIn(tween(120)) + (if (desk) scaleIn(spring(0.74f, 480f), 0.93f) else scaleIn(spring(0.80f, 420f), 0.90f, androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)) + slideInVertically(spring(0.80f, 380f)) { it / 4 }), exit = fadeOut(tween(130)) + (if (desk) scaleOut(tween(150), 0.97f) else scaleOut(tween(160), 0.94f, androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)) + slideOutVertically(tween(170)) { it / 6 })) {
            var q by remember { mutableStateOf(nav.ask) }; val full = nav.ask.isNotEmpty() && q == nav.ask; val keys = LocalSoftwareKeyboardController.current; val focus = remember { FocusRequester() }; val fm = LocalFocusManager.current; val d by app.library.data.collectAsState(); val clean = q.trim(); var sug by remember(clean, full) { mutableStateOf<Suggestions?>(null) }; var at by remember(clean) { mutableIntStateOf(0) }; var editing by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { if (!full) repeat(12) { delay(20); if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect } }
            // A previous query must never be selectable while its replacement is loading.
            val talk = if (desk) rememberTalk(app) else null; val talks = talk?.on == true
            // Songs that sound like what was said, until something else is typed.
            val sounds = talk?.found.orEmpty().takeIf { it.isNotEmpty() && clean == talk?.heard }.orEmpty()
            if (talk != null) LaunchedEffect(talk.heard) { val h = talk.heard; if (h.isNotEmpty()) { q = h; nav.ask = if (talk.found.isEmpty()) h else ""; app.library.searched(h); runCatching { focus.requestFocus() } } }
            LaunchedEffect(clean, full) {
                sug = null
                if (clean.isEmpty() || full) return@LaunchedEffect
                delay(180)
                sug = try { withContext(Dispatchers.IO) { YtMusic.suggest(clean) } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
            }
            // The shell intercepts Back before the text field. Restore the editable
            // query first, then dismiss search on the following Back.
            if (nav.spot) DisposableEffect(nav) {
                nav.spotBack = {
                    if (talk?.on == true) { talk.stop(); true } else if (nav.ask.isNotEmpty() && nav.ask == q) {
                        nav.ask = ""
                        runCatching { focus.requestFocus() }
                        true
                    } else false
                }
                onDispose { nav.spotBack = null }
            }
            fun page(x: Page) { nav.spot = false; nav.go(x) }; fun all(x: String) { val t = x.trim(); if (t.isEmpty()) return; if (app.link(t)) { nav.spot = false; return }; app.library.searched(t); q = t; nav.ask = t; keys?.hide(); fm.clearFocus() }
            val pages = listOf(Find("Go to", "Home", "", Icons.Rounded.Home) { page(Page.Home) }, Find("Go to", "Explore", "", Icons.Rounded.Explore) { page(Page.Explore) }, Find("Go to", "Library", "", Icons.Rounded.LibraryMusic) { page(Page.Mine) }, Find("Go to", "Liked songs", "", Icons.Rounded.FavoriteBorder) { page(Page.Mine2("liked")) }, Find("Go to", "Downloads", "", Icons.Rounded.Download) { page(Page.Mine2("downloads")) }, Find("Go to", "On this device", "", Icons.Rounded.Folder) { page(Page.Mine2("own")) }, Find("Go to", "Radio", "", Icons.Rounded.Radio) { page(Page.RadioPage) }, Find("Go to", "Studio", "", Icons.Rounded.Tune) { page(Page.Studio) }, Find("Go to", "Settings", "", Icons.Rounded.Settings) { page(Page.SettingsPage) })
            fun song(sec: String, t: Track) = Find(sec, t.title, t.artist, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote, t.art, track = t) { nav.spot = false; if (t.source == Source.YouTube) app.player.playSong(t, "Search") else app.player.play(listOf(t), 0, "Search") }
            val mine = remember(clean, d.liked, d.recent, d.playlists, d.downloads, app.own) { if (clean.isEmpty()) emptyList() else (d.recent + d.liked + d.downloads.values.map { it.track } + d.playlists.flatMap { it.tracks } + app.own.orEmpty()).asSequence().filter { it.title.startsWith(clean, true) || it.title.contains(" $clean", true) || it.artist.startsWith(clean, true) }.distinctBy { it.id }.take(4).toList() }
            val l = remember(clean, mine, sug, sounds, d.recent, d.searches, d.playlists, spacious) { buildList { if (sounds.isNotEmpty()) { sounds.forEach { add(song("Sounds like", it)) }; add(Find("Everywhere", "Show all for “$clean”", "", Icons.Rounded.TravelExplore) { all(clean) }) } else if (clean.isEmpty()) { d.recent.take(4).forEach { add(song("Play it again", it)) }; d.searches.take(3).forEach { w -> add(Find("Lately", w, "", Icons.Rounded.History) { all(w) }) }; addAll(pages.take(3)); if (!spacious) addAll(pages.drop(3).dropLast(1)); add(pages.last()) } else {
                pages.filter { it.name.startsWith(clean, true) }.forEach { add(it) }; mine.forEach { add(song("Yours", it)) }; d.playlists.filter { it.name.contains(clean, true) }.take(3).forEach { x -> add(Find("Yours", x.name, songCount(x.tracks.size), Icons.AutoMirrored.Rounded.QueueMusic, x.tracks.firstOrNull()?.art) { page(Page.OwnList(x.id)) }) }
                sug?.hits?.take(4)?.forEach { e -> when (e) { is Song -> add(song("Top hits", e.track)); is Tile -> add(Find("Top hits", e.card.title, e.card.subtitle.ifEmpty { e.card.kind.name }, icon(e.card.kind), e.card.art, e.card.kind == Kind.Artist) { nav.spot = false; app.open(e.card) }) } }
                sug?.words?.filter { !it.equals(clean, true) }?.take(4)?.forEach { w -> add(Find("Suggestions", w, "", Icons.Rounded.Search) { all(w) }) }; add(Find("Everywhere", "Show all for “$clean”", "", Icons.Rounded.TravelExplore) { all(clean) }) } } }
            val pick = at.coerceIn(0, (l.size - 1).coerceAtLeast(0)); val rest = l.getOrNull(pick)?.name?.takeIf { clean.isNotEmpty() && it.startsWith(q, true) && it.length > q.length }?.drop(q.length).orEmpty(); val sh = RoundedCornerShape(30.dp); val st = rememberLazyListState()
            // Rows and headings, with the place of each choice.
            val rows = remember(l) { buildList<Any> { var sec = ""; l.forEachIndexed { i, f -> if (f.section != sec) { if (!desk && sec.isNotEmpty()) add(sec); sec = f.section; if (desk) add(sec) }; add(i) }; if (!desk && sec.isNotEmpty()) add(sec) } }
            LaunchedEffect(pick, rows) { val r = rows.indexOf(pick); val v = st.layoutInfo.visibleItemsInfo; if (r >= 0 && v.isNotEmpty() && (r < v.first().index + 1 || r > v.last().index - 1)) st.animateScrollToItem((r - 2).coerceAtLeast(0)) }
            val split = form == Form.Phone; 
            // One quiet rim that catches the light from above, whatever song plays.
            @Composable fun Modifier.pane(s: Shape) = shadow(if (desk) 22.dp else 14.dp, s, spotColor = Color.Black.copy(0.5f), ambientColor = Color.Black.copy(0.35f)).glass(s, strong = true).border(1.dp, Brush.verticalGradient(if (p.dark) listOf(Color.White.copy(0.34f), Color.White.copy(0.08f), Color.White.copy(0.18f)) else listOf(Color.White, Color.White.copy(0.5f), Color.White.copy(0.9f))), s)
            val menu = LocalMenu.current; val greets = d.settings.kiss; val stir = rememberStir(greets); if (talk != null) Follow(talk, stir)
            Column(Modifier.widthIn(max = if (desk) 736.dp else 640.dp).fillMaxWidth().graphicsLayer { val pull = if (nav.peels == "spot") nav.peel else 0f; if (pull > 0.001f) { translationY = 60.dp.toPx() * pull; alpha = 1f - 0.4f * pull } }.then(if (split) Modifier else Modifier.pane(sh)).pointerInput(Unit) { detectTapGestures { } }.onPreviewKeyEvent { e -> if (talks && e.type == KeyEventType.KeyDown && e.key == Key.Escape) { talk?.stop(); true } else if (talks && e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter) && talk?.step == Talk.Step.Hear) { talk.tap(); true } else if (e.type != KeyEventType.KeyDown || !editing || e.isCtrlPressed || e.isMetaPressed || e.isAltPressed) false else when (e.key) { (if (desk) Key.DirectionDown else Key.DirectionUp) -> if (full || l.isEmpty()) false else { at = (pick + 1).coerceAtMost(l.lastIndex); true }; (if (desk) Key.DirectionUp else Key.DirectionDown) -> if (full) false else { at = (pick - 1).coerceAtLeast(0); true }; Key.Enter, Key.NumPadEnter -> if (full || clean.isEmpty() && split) false else { l.getOrNull(pick)?.go?.invoke(); true }; Key.Tab -> if (!full && !e.isShiftPressed && rest.isNotEmpty()) { q += rest; true } else false; Key.Escape -> { if (q.isEmpty()) nav.spot = false else { q = ""; nav.ask = "" }; true }; else -> false } }
                .then(if (still || desk || ime > 0.dp) Modifier else Modifier.animateContentSize(spring(0.94f, 520f)))) {
                val space = (maxHeight - top - bottom - (if (desk) (if (spacious && clean.isEmpty()) 160.dp else 100.dp) else if (full) 146.dp else 84.dp)).coerceAtLeast(0.dp)
                // Where there is no room for the welcome it stands in the field for a moment, and gives way to the first letter.
                val welcome = greets && clean.isEmpty() && space >= if (desk) 380.dp else 330.dp; var fresh by remember { mutableStateOf(!still) }; LaunchedEffect(Unit) { delay(2200); fresh = false }; val brief = fresh && greets && !welcome
                val room = if (welcome) space - 86.dp else space
                val field = @Composable { Row(Modifier.fillMaxWidth().height(if (low) 54.dp else 64.dp).padding(start = 22.dp, end = if (desk) 22.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) { WaveRing(28.dp, if (talk != null) Modifier.tap(CircleShape, label = "Voice search") { talk.tap() } else Modifier, stir); Spacer(Modifier.width(15.dp)); val big = Type.head.copy(fontSize = if (form == Form.Phone) 19.sp else 22.sp, fontWeight = FontWeight.Medium)
                    Box(Modifier.weight(1f)) { if (q.isEmpty()) Crossfade(brief, animationSpec = tween(if (still) 0 else 260), label = "hint") { hi -> T(if (hi) Hello.WORDS else if (form == Form.Phone) "Songs, artists, lyrics, links" else "Search songs, artists, albums or links", big, color = if (hi) p.text else p.faint) } else if (rest.isNotEmpty()) Row { T(q, big, color = Color.Transparent); T(rest, big, color = p.faint.copy(0.75f)) }
                        BasicTextField(q, { if (talks && it != q) talk?.stop(); q = it; if (it != nav.ask) nav.ask = "" }, Modifier.fillMaxWidth().focusRequester(focus).writes().onFocusChanged { editing = it.isFocused }.semantics { contentDescription = "Search" }, textStyle = LocalTextStyle.current.merge(big).copy(color = p.text), singleLine = true, cursorBrush = SolidColor(p.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { if (clean.isNotEmpty()) all(clean) }) }
                    l.getOrNull(pick)?.takeIf { clean.isNotEmpty() && !full }?.art?.let { Art(it, Modifier.size(38.dp), RoundedCornerShape(11.dp), 160) }
                    if (desk) { if (q.isNotEmpty()) RoundB(Icons.Rounded.Close, "Clear search", 40.dp, 20.dp, p.soft) { q = ""; nav.ask = ""; runCatching { focus.requestFocus() } } else { if (talk != null && !talks) { RoundB(Icons.Rounded.Mic, "Speak", 40.dp, 21.dp, p.soft) { talk.tap() }; Spacer(Modifier.width(8.dp)) }; Hint("Esc", if (talks) "cancel" else "close") } } else { if (q.isNotEmpty()) RoundB(Icons.Rounded.Close, "Clear", 44.dp, 21.dp, p.soft) { q = ""; nav.ask = ""; runCatching { focus.requestFocus() } } else if (app.platform.hasVoice) RoundB(Icons.Rounded.Mic, "Speak", 44.dp, 23.dp, p.accent) { app.platform.listen { all(it) } } else RoundB(Icons.Rounded.Close, "Close", 44.dp, 21.dp, p.soft) { nav.spot = false } } } }
                val seam = @Composable { Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(p.line)) }
                if (desk) {
                    field()
                    if (welcome && !talks) Welcome(stir, Modifier.fillMaxWidth().padding(start = 12.dp, end = 22.dp, top = 6.dp, bottom = 20.dp), tap = talk?.let { t -> { t.tap() } })
                    if (spacious && clean.isEmpty() && !talks) {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pages.drop(3).take(5).forEach { shortcut ->
                                Row(Modifier.weight(1f).height(44.dp).tap(CircleShape, label = shortcut.name) { shortcut.go() }
                                    .background(p.text.copy(0.07f), CircleShape).padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                    Ic(shortcut.icon, 18.dp, p.accent)
                                    Spacer(Modifier.width(6.dp))
                                    T(when (shortcut.name) { "Liked songs" -> "Liked"; "On this device" -> "Device"; else -> shortcut.name }, Type.small)
                                }
                            }
                        }
                    }
                    seam()
                }
                val found = @Composable { if (talks) TalkPane(talk!!, stir) else if (split && clean.isEmpty()) Start(d, Modifier.heightIn(max = room), { all(it) }, { page(it) }, { t -> nav.spot = false; if (t.source == Source.YouTube) app.player.playSong(t, "Search") else app.player.play(listOf(t), 0, "Search") }) else if (full) Answers(nav.ask, if (desk) Modifier.heightIn(max = minOf(640.dp, room)) else Modifier.heightIn(max = room), !desk) else Rows(reverseLayout = !desk, modifier = Modifier.heightIn(max = minOf(if (desk) 430.dp else 620.dp, room)), state = st, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) { items(rows.size) { i -> val r = rows[i]; if (r is String) T(r, Type.small.copy(fontWeight = FontWeight.SemiBold), Modifier.padding(start = 12.dp, top = if (i == 0) 2.dp else 10.dp, bottom = 5.dp), p.faint) else { val n = r as Int; val f = l[n]; val on = n == pick && (desk || clean.isNotEmpty()); val c = p.text
                    Row(Modifier.fillMaxWidth().height(if (desk) 60.dp else 58.dp).then(if (desk) Modifier else Modifier.tap(RoundedCornerShape(15.dp), sink = 0.985f, ring = false, label = f.name, hold = f.track?.let { t -> { keys?.hide(); menu(Menu.ForSong(t)) } }) { f.go() }).clip(RoundedCornerShape(15.dp)).background(if (on) p.text.copy(0.11f) else Color.Transparent).then(if (desk) Modifier.pointerInput(n) { awaitPointerEventScope { while (true) if (awaitPointerEvent().type == PointerEventType.Move) at = n } }.pointerInput(f) { detectTapGestures { f.go() } }.semantics(true) { contentDescription = f.name; selected = on; onClick { f.go(); true } } else Modifier.semantics { contentDescription = f.name; selected = on }).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) { val z = if (f.round) CircleShape else RoundedCornerShape(9.dp); if (f.round) Face(Card(Kind.Artist, "", f.name, art = f.art), Modifier.size(if (desk) 34.dp else 40.dp), 120) else if (f.art != null) Art(f.art, Modifier.size(if (desk) 34.dp else 40.dp), z, 120) else Box(Modifier.size(if (desk) 34.dp else 40.dp).clip(z).background(c.copy(0.10f)), contentAlignment = Alignment.Center) { Ic(f.icon, 19.dp, c) }
                        Spacer(Modifier.width(13.dp)); if (!desk || f.art != null || f.track != null) Column(Modifier.weight(1f)) { T(f.name, Type.item, color = c); if (f.sub.isNotEmpty()) T(f.sub, Type.small, color = p.soft) } else T(f.name, Type.item, Modifier.weight(1f, false), c); if (desk && f.art == null && f.track == null && f.sub.isNotEmpty()) { Spacer(Modifier.width(9.dp)); T(f.sub, Type.small, color = p.soft) }; if (on && desk) { Spacer(Modifier.weight(0.001f)); Spacer(Modifier.width(8.dp)); Ic(Icons.AutoMirrored.Rounded.KeyboardReturn, 17.dp, c.copy(0.8f)) }; f.track?.let { t -> RoundB(Icons.Rounded.MoreHoriz, "More for ${t.title}", 44.dp, 22.dp, p.soft) { keys?.hide(); menu(Menu.ForSong(t)) } } } } } } }
                if (split) { Column(Modifier.fillMaxWidth().pane(sh)) { if (welcome) Welcome(stir, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)); found() }; Spacer(Modifier.height(10.dp)); Box(Modifier.fillMaxWidth().pointerInput(Unit) { detectVerticalDragGestures { _, v -> if (v > 16) nav.spot = false } }.pane(CircleShape)) { field() } } else { found(); if (!desk) { seam(); field() } }
            } } } }

/** Before the first letter: what was played, asked and opened last, with the nearest things at the thumb. */
@Composable private fun Start(d: LibraryData, modifier: Modifier, ask: (String) -> Unit, page: (Page) -> Unit, play: (Track) -> Unit) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val head = @Composable { s: String, end: (@Composable () -> Unit)? -> Row(Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) { T(s, Type.item, Modifier.weight(1f).semantics { heading() }, p.soft); end?.invoke() } }
    val phone = LocalForm.current == Form.Phone; val sst = rememberScrollState(); OwnRoom { Column(modifier.grab(sst, turned = true).verticalScroll(sst, reverseScrolling = true).padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (d.recent.isNotEmpty()) { head("Play it again", null); val l = d.recent.take(12); val tile = @Composable { t: Track, w: Dp -> val sh = RoundedCornerShape(16.dp); Column(Modifier.width(w).tap(sh, label = t.title, hold = { menu(Menu.ForSong(t)) }) { play(t) }) { Art(t.art, Modifier.size(w), sh, 300, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); Spacer(Modifier.height(6.dp)); T(t.title, Type.small, color = p.text); T(t.artist, Type.tag.copy(letterSpacing = 0.sp), color = p.soft) } }
            if (phone) Still(l.size, 72.dp, 4, false, 12.dp, 18.dp) { i, w -> tile(l[i], w) } else LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(l) { tile(it, 96.dp) } }; Spacer(Modifier.height(4.dp)) }
        head("Go to", null); val ways = listOf(Triple(Icons.Rounded.FavoriteBorder, "Liked", Page.Mine2("liked")), Triple(Icons.Rounded.Download, "Downloads", Page.Mine2("downloads")), Triple(Icons.Rounded.Radio, "Radio", Page.RadioPage), Triple(Icons.Rounded.Folder, "Device", Page.Mine2("own")), Triple(Icons.Rounded.Tune, "Studio", Page.Studio), Triple(Icons.Rounded.Settings, "Settings", Page.SettingsPage)); val way = @Composable { (i, n, x): Triple<androidx.compose.ui.graphics.vector.ImageVector, String, Page>, m: Modifier -> Column(m.tap(RoundedCornerShape(16.dp), label = n) { page(x) }.padding(horizontal = 5.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(52.dp).then(if (softKeys()) Modifier.raised() else Modifier.clip(CircleShape).background(p.accent.copy(0.11f))), contentAlignment = Alignment.Center) { Sign(x == Page.SettingsPage, false, 23.dp, p.text) { Ic(i, 23.dp, p.text) } }; Spacer(Modifier.height(6.dp)); T(n, Type.small.copy(letterSpacing = 0.sp), color = p.text) } }
        if (phone) Still(ways.size, 76.dp, 3, true, 4.dp, 14.dp, seam = 6.dp) { i, w -> way(ways[i], Modifier.width(w)) } else LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { items(ways) { way(it, Modifier.widthIn(min = 76.dp)) } }
        if (d.searches.isNotEmpty()) { head("Searched lately") { Box(Modifier.height(34.dp).tap(CircleShape, label = "Clear the searches") { app.library.forgetSearch(null) }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { T("Clear", Type.small, color = p.accent) } }
            val l = d.searches.take(12); val word = @Composable { w: String -> Row(Modifier.height(42.dp).tap(CircleShape, label = w) { ask(w) }.then(if (softKeys()) Modifier.raised() else Modifier.clip(CircleShape).background(p.text.copy(0.08f))).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.History, 17.dp, p.soft); Spacer(Modifier.width(8.dp)); T(w, Type.item) } }
            if (phone) FitLine(l.size, -1, 2, pad = 16.dp) { word(l[it]) } else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(l) { word(it) } } } } } }

/** All that was found, by kind. At the foot of the screen the kinds stand right above the field. */
@Composable internal fun Answers(asked: String, modifier: Modifier, low: Boolean) { val app = LocalApp.current; val sc = rememberCoroutineScope(); var chosenKind by rememberSaveable(asked) { mutableIntStateOf(0) }; val kinds = SearchKind.entries.map { it.label } + "Concerts" + "Radio" + if (app.server() != null) listOf("My server") else emptyList(); val kind = chosenKind.takeIf { it in kinds.indices } ?: 0; val st = key(asked, kind) { rememberLazyListState() }
    val res = load("search:$kind:$asked") { when { kind < SearchKind.entries.size -> app.search(asked, SearchKind.entries[kind]); kinds[kind] == "Concerts" -> Results(null, Concerts.search(asked)); kinds[kind] == "Radio" -> Results(null, Radio.search(asked).map { Song(it) }); else -> Results(null, app.server()?.search(asked).orEmpty().map { Song(it) }) } }
    val v = res.state.value; val later = remember(v) { mutableStateListOf<Entry>() }; var next by remember(v) { mutableStateOf((v as? Load.Done)?.v?.next) }; var busy by remember(v) { mutableStateOf(false) }; val chips = @Composable { Chips(kinds, kind, Modifier.padding(vertical = 10.dp), 16.dp) { chosenKind = it } }
    CompositionLocalProvider(LocalWide provides false) { Column { if (!low) chips()
        Rows(modifier.weight(1f, false).fillMaxWidth(), st, PaddingValues(vertical = 8.dp)) { when (v) { Load.Busy -> item { Busy() }; is Load.Failed -> item { Sorry(v.why) { res.again() } }
            is Load.Done -> { val l = (v.v.entries + later).filter { it.key != v.v.top?.key }.distinctBy { it.key }; val songs = l.filterIsInstance<Song>().map { it.track }
                if (v.v.spare) item { Box(Modifier.tap(RoundedCornerShape(12.dp), label = "Search again") { res.again() }.padding(horizontal = 16.dp, vertical = 12.dp)) { T("YouTube Music doesn't answer. This is from your own music and open collections. Tap to try again", Type.small, color = paint.soft, lines = 3) } }
                v.v.top?.let { t -> item { TopHit(t) { if (t is Song) { app.nav.spot = false; app.player.playSong(t.track, "Search: $asked") } else app.open((t as Tile).card) } } }
                items(l.size) { EntryRow(l[it], l, "Search: $asked", radio = kind < SearchKind.entries.size, songs) }; if (next != null) item { Busy() }; if (l.isEmpty() && v.v.top == null) item { Sorry("Nothing found for “$asked”", Icons.Rounded.SearchOff, null) } } } }
        if (low) chips() } }
    NearEnd(st, next) { val n = next; if (n != null && !busy) { busy = true; sc.launch { try { val r = withContext(Dispatchers.Default) { YtMusic.searchMore(n) }; later += r.entries; next = r.next.takeIf { r.entries.isNotEmpty() } } catch (e: CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } } }
