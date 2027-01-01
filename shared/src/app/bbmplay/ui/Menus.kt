package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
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
import kotlinx.coroutines.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

sealed interface Menu { data class ForSong(val t: Track, val playing: Boolean = false, val list: String? = null) : Menu; data class ForCard(val c: Card) : Menu; data class Add(val t: List<Track>) : Menu; data object Sleep : Menu; data object Controls : Menu; data object StudioMenu : Menu; data object Loads : Menu; data object Where : Menu; data class Name(val p: Playlist?, val t: List<Track> = emptyList()) : Menu; data class Ask(val title: String, val text: String, val yes: String, val run: () -> Unit) : Menu; /** What a longer press on a button offers. */ data class Quick(val title: String, val sub: String = "", val art: String? = null, val acts: List<QuickAct>) : Menu; data object Headphones : Menu; data object Update : Menu; data object ServerMenu : Menu; data class Pick(val title: String, val options: List<String>, val chosen: Int, /** Other words an option is found by, such as USA. */ val also: List<List<String>> = emptyList(), val run: (Int) -> Unit) : Menu }
class QuickAct(val icon: ImageVector, val name: String, val sub: String? = null, val on: Boolean = false, val stays: Boolean = false, val go: () -> Unit)
val LocalMenu = staticCompositionLocalOf<(Menu?) -> Unit> { {} }

/** Menus rise from the foot of a phone and stand in the middle of everything larger. */
@Composable fun MenuHost(menu: Menu?, back: () -> Unit, all: () -> Unit) { var last by remember { mutableStateOf<Menu?>(null) }; if (menu != null) last = menu; val vis = remember { MutableTransitionState(false) }; vis.targetState = menu != null; if (!vis.currentState && !vis.targetState && vis.isIdle) return; val wide = LocalWide.current || LocalForm.current == Form.Tv; val m = last ?: return; val f = remember { FocusRequester() }; var any by remember { mutableStateOf(true) }
    // A choice made in a sheet of its own leads back to where the question came from; every other sheet closes all.
    val close = if (m is Menu.Pick || m is Menu.Where || m is Menu.Headphones) back else all
    val big = m is Menu.StudioMenu || m is Menu.Loads || m is Menu.Where || m is Menu.Headphones || m is Menu.Update
    if (LocalForm.current == Form.Tv && menu != null) { val fm = LocalFocusManager.current; LaunchedEffect(menu) { repeat(60) { delay(60); if (runCatching { f.requestFocus() }.getOrDefault(false)) return@LaunchedEffect } }
        // What it was on may go away while the sheet stays, as a song does that has stopped loading.
        LaunchedEffect(any, menu) { if (!any) { delay(300); repeat(20) { if (runCatching { f.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; delay(90) } } } }
    Box(Modifier.fillMaxSize().stay().onPreviewKeyEvent { if ((it.key == Key.Escape || it.key == Key.Back) && it.type == KeyEventType.KeyDown) { back(); true } else false }) { AnimatedVisibility(vis, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) { Box(Modifier.fillMaxSize().background(Color.Black.copy(if (paint.dark) 0.45f else 0.22f)).pointerInput(Unit) { detectTapGestures { close() } }) }
        AnimatedVisibility(vis, Modifier.align(if (wide) Alignment.Center else Alignment.BottomCenter).windowInsetsPadding(WindowInsets.statusBars), enter = if (wide) scaleIn(spring(0.8f, 500f), 0.92f) + fadeIn() else slideInVertically(spring(0.86f, 420f)) { it }, exit = if (wide) scaleOut(targetScale = 0.95f) + fadeOut() else slideOutVertically(tween(200)) { it }) { val sh = if (wide) RoundedCornerShape(30.dp) else RoundedCornerShape(32.dp); val p = paint
            LaunchedEffect(Unit) { delay(60); runCatching { f.requestFocus() } }
            Box(Modifier.then(if (wide) Modifier.padding(24.dp).width(if (m is Menu.StudioMenu) 1060.dp else if (big) 640.dp else 440.dp) else Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(horizontal = 10.dp).padding(bottom = 10.dp).widthIn(max = 560.dp).fillMaxWidth()).heightIn(max = if (big) 900.dp else if (m is Menu.Controls) 760.dp else 640.dp).shadow(40.dp, sh).glass(sh, strong = true).pointerInput(Unit) { detectTapGestures { } }) {
                Column(Modifier.focusRequester(f).onFocusChanged { any = it.hasFocus }.focusGroup()) { if (!wide) Box(Modifier.fillMaxWidth().height(26.dp).pointerInput(Unit) { var y = 0f; detectVerticalDragGestures({ y = 0f }, { if (y > 40) close() }) { _, d -> y += d } }, contentAlignment = Alignment.Center) { Box(Modifier.size(38.dp, 5.dp).clip(CircleShape).background(p.text.copy(0.25f))) } else Spacer(Modifier.height(16.dp)); MenuBody(m, close) }
                // Every sheet can be closed by hand; Esc, Back and a touch outside do the same.
                if (m !is Menu.StudioMenu && LocalForm.current != Form.Tv) RoundB(Icons.Rounded.Close, tr("Close"), 36.dp, 18.dp, p.soft, p.text.copy(0.10f), Modifier.align(Alignment.TopEnd).padding(top = if (wide) 12.dp else 10.dp, end = 12.dp), onClick = close) } } } }

@Composable private fun Act(i: ImageVector, text: String, color: Color = paint.text, sub: String? = null, end: (@Composable () -> Unit)? = null, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).tap(RoundedCornerShape(16.dp), sink = 0.98f, onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) { Ic(i, 23.dp, color); Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) { T(text, Type.item.copy(fontSize = 15.5.sp), color = color); if (sub != null) T(sub, Type.small, color = paint.soft, lines = 2) }; end?.invoke() }
@Composable private fun Top(art: String?, title: String, sub: String, who: Card? = null) = Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (who != null) Face(who, Modifier.size(62.dp), 240, 2.dp) else Art(art, Modifier.size(62.dp), RoundedCornerShape(14.dp), 240); Spacer(Modifier.width(15.dp)); Column(Modifier.padding(end = 34.dp)) { T(title, Type.head.copy(fontSize = 18.sp), lines = 2); T(sub, Type.small, color = paint.soft) } }

private val marks = Regex("\\p{M}+")
/** Whether a name holds what was typed; accents and capitals make no difference. */
internal fun has(name: String, ask: String) = bare(ask) in bare(name)
private fun bare(s: String) = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD).replace(marks, "").lowercase()
/** Where [ask] is found in a long list: what begins with it first, then a later word that does, then the rest. Accents don't matter. */
internal fun found(ask: String, options: List<String>, also: List<List<String>> = emptyList()): List<Int> { val a = bare(ask); if (a.isEmpty()) return options.indices.toList()
    return options.indices.mapNotNull { i -> val o = bare(options[i]); val rank = when { o.startsWith(a) || also.getOrNull(i)?.any { bare(it) == a } == true -> 0; " $a" in o -> 1; a in o || a.length > 2 && also.getOrNull(i)?.any { bare(it).startsWith(a) } == true -> 2; else -> return@mapNotNull null }; rank to i }.sortedBy { it.first }.map { it.second } }
/** A choice from a long list: its search stays in sight, and the list opens at what is chosen. */
@Composable private fun ColumnScope.LongPick(m: Menu.Pick, close: () -> Unit) { val p = paint; var ask by remember(m) { mutableStateOf("") }; val l = remember(m, ask) { found(ask, m.options, m.also) }; val st = androidx.compose.foundation.lazy.rememberLazyListState((m.chosen - 2).coerceAtLeast(0)); val fr = remember { FocusRequester() }; val tv = LocalForm.current == Form.Tv
    fun take(i: Int) { close(); m.run(i) }
    LaunchedEffect(ask) { if (ask.isNotEmpty()) st.scrollToItem(0) }
    // With a keyboard at hand one can type at once; on a phone it would only cover the list.
    if (LocalForm.current == Form.Desk) LaunchedEffect(Unit) { delay(250); runCatching { fr.requestFocus() } }
    T(m.title, Type.head, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    Field(ask, if (tv) tr("Search, press Left") else tr("Search"), Modifier.padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 8.dp), focus = fr, onDone = { if (ask.isNotBlank()) l.firstOrNull()?.let(::take) }) { ask = it }
    // A remote would have to climb the whole list to the search: Left leads straight there.
    Rows(Modifier.weight(1f).fillMaxWidth().then(if (tv) Modifier.onPreviewKeyEvent { if (it.key == Key.DirectionLeft) { if (it.type == KeyEventType.KeyDown) runCatching { fr.requestFocus() }; true } else false } else Modifier), st, PaddingValues(bottom = 14.dp)) { if (l.isEmpty()) item("none") { T(tr("Nothing by this name"), Type.body, Modifier.padding(horizontal = 24.dp, vertical = 14.dp), p.soft) }
        items(l.size, { l[it] }) { k -> val i = l[k]; Act(if (i == m.chosen) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, m.options[i], if (i == m.chosen) p.accent else p.text) { take(i) } } } }

@Composable private fun ColumnScope.MenuBody(m: Menu, close: () -> Unit) { val app = LocalApp.current; val open = LocalMenu.current; val d by app.library.data.collectAsState(); val p = paint; val sc = Modifier.roll(); val tv = LocalForm.current == Form.Tv
    when (m) {
        is OwnSheet -> with(m) { Body(close) }
        Menu.Loads -> LoadsPanel(Modifier.weight(1f, false), close); Menu.Where -> WhereView(sc, close)
        is Menu.Quick -> Column(sc.padding(bottom = 14.dp)) { if (m.art != null || m.sub.isNotEmpty()) Top(m.art, m.title, m.sub) else T(m.title, Type.head, Modifier.padding(horizontal = 24.dp, vertical = 8.dp)); m.acts.forEach { a -> Act(a.icon, a.name, if (a.on) p.accent else p.text, a.sub, if (a.on) ({ Ic(Icons.Rounded.Check, 21.dp, p.accent) }) else null) { if (!a.stays) close(); a.go() } } }
        is Menu.ForSong -> { val t = m.t; Column(sc.padding(bottom = 14.dp)) { Top(t.art, t.title, listOf(t.artist, t.album?.name.orEmpty()).filter { it.isNotEmpty() }.joinToString(" • ")); Spacer(Modifier.height(4.dp)); fun go(f: () -> Unit) { close(); f() }
            val liked = d.liked.any { it.id == t.id }; Act(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) tr("Remove from liked songs") else tr("Like"), if (liked) (if (p.dark) Color(0xFFFF4D6D) else Color(0xFFC81A40)) else p.text) { go { app.like(t) } }
            if (m.playing && app.cinema.offers(t)) app.cinema.on.let { on -> Act(if (on) Icons.Rounded.Album else Icons.Rounded.Videocam, if (on) tr("Back to the cover") else tr("Watch the video")) { go { app.cinema.toggle(); if (!on) app.nav.side = "cover" } } }
            if (m.playing && !t.live) Act(Icons.Rounded.Repeat, tr("Repeat a part")) { open(LoopSheet(t)) }
            if (!m.playing) Act(Icons.AutoMirrored.Rounded.PlaylistPlay, tr("Play next")) { go { app.player.playNext(listOf(t)); app.say(tr("Plays next")) } }
        Act(Icons.AutoMirrored.Rounded.QueueMusic, tr("Add to Queued songs")) { go {
            app.player.add(listOf(t))
            app.say(tr("Added to Queued songs"))
        } }
            if (t.live) Act(Icons.Rounded.Radio, if (d.stations.any { it.id == t.id }) tr("Remove from your stations") else tr("Keep this station")) { go { keepStation(app, t, open) } } else Act(Icons.AutoMirrored.Rounded.PlaylistAdd, tr("Add to a playlist")) { open(Menu.Add(listOf(t))) }
            if (t.live && Radio.mine(t) && d.stations.any { it.id == t.id }) Act(Icons.Rounded.Edit, tr("Change name or address")) { open(StationSheet(t)) }
            if (m.list != null) d.playlists.firstOrNull { it.id == m.list }?.takeIf { x -> x.tracks.any { it.id == t.id } }?.let { x -> Act(Icons.Rounded.RemoveCircleOutline, tr("Remove from this playlist")) { go { dropSongs(app, x.id, setOf(t.id)) } }
                val i = x.tracks.indexOfFirst { it.id == t.id }; if (x.tracks.size > 1 && orderOf(d, "list:${x.id}", listOrders) == Order.Own) Act(Icons.Rounded.UnfoldMore, tr("Move to a place…"), sub = tr("Number {0} of {1}", i + 1, x.tracks.size)) { open(MoveTo(tr("Move “{0}”", t.title), 1, x.tracks.size, null) { to -> app.library.playlist(x.id) { l -> val at = l.tracks.indexOfFirst { it.id == t.id }; if (at < 0) l else l.copy(tracks = moved(l.tracks.size, listOf(at), to).map { l.tracks[it] }) } }) } }
            if (t.source == Source.YouTube) Act(Icons.Rounded.Sensors, tr("Start a station"), sub = tr("Endless songs like this one")) { go { app.player.playRadio(t, "Station: ${t.title}") } }
            if (!t.live && t.source != Source.File) { val has = d.downloads.containsKey(t.id); Act(if (has) Icons.Rounded.DeleteOutline else Icons.Rounded.Download, if (has) tr("Remove the download") else tr("Download")) { if (has && tv) dropDownloads(app, setOf(t.id), true, open) else go { if (has) app.downloads.delete(setOf(t.id)) else app.downloads.add(listOf(t)) } } }
            t.album?.takeIf { it.id != null }?.let { a -> Act(Icons.Rounded.Album, tr("Go to the album"), sub = a.name) { go { app.nav.go(Page.Opened(Card(if (t.source == Source.Archive) Kind.Concert else Kind.Album, if (t.source == Source.Server) "server:${a.id}" else a.id!!, a.name, art = t.art))) } } }
            t.artists.filter { it.id != null }.take(3).forEach { a -> Act(Icons.Rounded.Person, tr("Go to {0}", a.name)) { go { app.nav.go(Page.ArtistPage(a.id!!, a.name)) } } }
            if (!t.live) { val x = app.tongue(t); Act(Icons.Rounded.Language, x?.let { tr("Language: {0}", tr(it.tongue.label)) } ?: tr("Set the language"), sub = x?.from?.words?.let { tr(it) } ?: tr("Not known for this song")) { open(tongueMenu(app, t, open)) } }
            t.rights?.let { r -> Act(Icons.Rounded.Description, r.licence, sub = r.words(t.artist)) { go { (r.page ?: r.link)?.let(app.platform::open) } } }
            if (!tv && t.source == Source.YouTube) Act(Icons.Rounded.IosShare, tr("Share")) { go { app.platform.share(t.title, tr("{0} by {1}\nhttps://music.youtube.com/watch?v={2}", t.title, t.artist, t.id)) } }
            if (t.source == Source.YouTube) Act(Icons.Rounded.VisibilityOff, if (t.id in d.hidden) tr("Allow in recommendations") else tr("Dislike and hide from recommendations")) { go { app.library.hide(t.id) } } } }
        is Menu.ForCard -> { val c = m.c; val sco = rememberCoroutineScope(); Column(sc.padding(bottom = 14.dp)) { Top(c.art, c.title, if (isKind(c.subtitle)) tr(c.kind.name) else c.subtitle, c.takeIf { it.kind == Kind.Artist }); fun play(shuffle: Boolean) { close(); app.scope.launch { runCatching { if (c.kind == Kind.Artist) app.player.play(YtMusic.artist(c.id).top, 0, c.title, shuffle = shuffle, after = After.Similar) else openCard(app, c).let { app.playAll(c.title, it.tracks, it.next, shuffle = shuffle) } }.onFailure { app.say(tr("That didn't load")) } } }
            fun with(f: (List<Track>) -> Unit) { close(); app.scope.launch { runCatching { if (c.kind == Kind.Artist) YtMusic.artist(c.id).top else openCard(app, c).whole() }.onSuccess(f).onFailure { app.say(tr("That didn't load")) } } }
            Act(Icons.Rounded.PlayArrow, tr("Play")) { play(false) }; Act(Icons.Rounded.Shuffle, tr("Shuffle")) { play(true) }; Act(Icons.AutoMirrored.Rounded.PlaylistPlay, tr("Play next")) { with { app.player.playNext(it); app.say(if (it.isEmpty()) tr("Nothing to play here") else tr("Plays next")) } }; Act(Icons.AutoMirrored.Rounded.QueueMusic, tr("Add to Queued songs")) { with { app.player.add(it); app.say(if (it.isEmpty()) tr("Nothing to play here") else tr("Added to Queued songs")) } }
            val s = d.saved.any { it.id == c.id }; Act(if (s) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd, if (s) tr("Remove from your library") else if (c.kind == Kind.Artist) tr("Follow") else tr("Keep in your library")) { close(); app.library.keep(c) }; Act(Icons.Rounded.Download, if (c.kind == Kind.Artist) tr("Download all songs") else tr("Download all")) { if (c.kind == Kind.Artist) { close(); allOf(app, c.id, c.title, open) } else with { app.downloads.add(it) } } } }
        is Menu.Add -> { var find by remember { mutableStateOf("") }; T(tr("Add to a playlist"), Type.head, Modifier.padding(horizontal = 24.dp, vertical = 8.dp)); if (d.playlists.size > 8 && !tv) Field(find, tr("Find a playlist"), Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth()) { find = it }
            val shown = d.playlists.filter { has(it.name, find) }; Column(sc.padding(bottom = 14.dp)) { if (find.isBlank()) Act(Icons.Rounded.Add, tr("New playlist"), p.accent) { open(Menu.Name(null, m.t)) } else if (shown.isEmpty()) T(tr("No playlist with this name"), Type.body, Modifier.padding(horizontal = 24.dp, vertical = 14.dp), p.soft); shown.forEach { pl -> val had = remember(pl.tracks, m.t) { val h = pl.tracks.mapTo(HashSet()) { it.id }; m.t.distinctBy { it.id }.count { it.id in h } }; val all = m.t.distinctBy { it.id }.size; Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).tap(RoundedCornerShape(16.dp)) { app.library.addTo(pl.id, m.t); app.say(if (had == all) (if (all == 1) tr("Already in {0}", pl.name) else tr("All of them are already in {0}", pl.name)) else if (had > 0) tr("Added {0} to {1}. The others were already there", songCount(all - had), pl.name) else tr("Added to {0}", pl.name)); close() }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Cover(pl, 48.dp); Spacer(Modifier.width(15.dp)); Column(Modifier.weight(1f)) { T(pl.name, Type.item); T(if (had == all) tr("Already in this playlist") else songCount(pl.tracks.size), Type.small, color = p.soft) }; if (had == all) Ic(Icons.Rounded.Check, 21.dp, p.accent) } } } }
        is Menu.Name -> Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) { var n by remember { mutableStateOf(m.p?.name.orEmpty()) }; val fr = remember { FocusRequester() }; LaunchedEffect(Unit) { delay(250); runCatching { fr.requestFocus() } }; fun ok() { if (n.isBlank()) return; if (m.p == null) { val x = app.library.create(n, m.t); if (m.t.isEmpty()) app.nav.go(Page.OwnList(x.id)) else app.say(tr("Added to {0}", x.name)) } else app.library.playlist(m.p.id) { it.copy(name = n.trim()) }; close() }
            T(if (m.p == null) tr("New playlist") else tr("Rename"), Type.head, Modifier.padding(vertical = 10.dp)); Field(n, tr("Name"), icon = null, focus = fr, action = ImeAction.Done, onDone = ::ok) { n = it }; Spacer(Modifier.height(18.dp)); Pill(if (m.p == null) tr("Create") else tr("Save"), filled = true, big = true, modifier = Modifier.fillMaxWidth(), onClick = ::ok) }
        is MoveTo -> MoveToView(m, close)
        is Menu.Ask -> Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp, top = 8.dp)) { T(m.title, Type.head, lines = 3); Spacer(Modifier.height(8.dp)); T(m.text, Type.body, color = p.soft, lines = 12); Spacer(Modifier.height(22.dp)); Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Pill(tr("Cancel"), big = true, modifier = Modifier.weight(1f), onClick = close); Pill(m.yes, filled = true, big = true, modifier = Modifier.weight(1f)) { close(); m.run() } } }
        is Menu.Pick -> if (m.options.size >= 12) LongPick(m, close) else Column(sc.padding(bottom = 14.dp)) { T(m.title, Type.head, Modifier.padding(horizontal = 24.dp, vertical = 8.dp)); m.options.forEachIndexed { i, o -> Act(if (i == m.chosen) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, o, if (i == m.chosen) p.accent else p.text) { close(); m.run(i) } } }
        Menu.Sleep -> { val s by app.player.state.collectAsState(); Column(sc.padding(bottom = 14.dp)) { T(tr("Sleep timer"), Type.head, Modifier.padding(horizontal = 24.dp, vertical = 8.dp)); s.sleepAt?.let { T(tr("Stops in {0} minutes. The music fades out gently.", ((it - System.currentTimeMillis()) / 60_000 + 1)), Type.body, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), p.accent, 2) }
            for (n in listOf(10, 20, 30, 45, 60, 90)) Act(Icons.Rounded.Bedtime, tr("{0} minutes", n)) { app.player.sleep(n); close() }; Act(Icons.AutoMirrored.Rounded.LastPage, tr("When this song ends")) { app.player.sleepAfterSong(); close() }; if (s.sleepAt != null || s.sleepAfterSong) Act(Icons.Rounded.Close, tr("Turn off"), p.accent) { app.player.sleep(null); close() } } }
        Menu.Controls -> Controls(sc, close)
        Menu.StudioMenu -> StudioView(Modifier.weight(1f, false), PaddingValues(bottom = 24.dp), close)
        Menu.Headphones -> HeadphonePicker(close)
        Menu.Update -> UpdateView(close)
        Menu.ServerMenu -> { var h by remember { mutableStateOf(d.settings.serverHost) }; var u by remember { mutableStateOf(d.settings.serverUser) }; var pw by remember { mutableStateOf("") }; var say by remember { mutableStateOf<String?>(null) }; val s2 = rememberCoroutineScope(); Column(sc.padding(horizontal = 24.dp).padding(bottom = 24.dp)) { T(tr("Your music server"), Type.head, Modifier.padding(vertical = 8.dp)); T(tr("Navidrome, Gonic, Ampache and others that speak Subsonic. Files play as they are, lossless included. The password stays on this device."), Type.body, color = p.soft, lines = 5); Spacer(Modifier.height(14.dp)); Field(h, tr("Address, such as https://music.example.com"), icon = Icons.Rounded.Dns, action = ImeAction.Next) { h = it }; Spacer(Modifier.height(10.dp)); Field(u, tr("User"), icon = Icons.Rounded.Person, action = ImeAction.Next) { u = it }; Spacer(Modifier.height(10.dp)); Field(pw, tr("Password"), icon = Icons.Rounded.Key, secret = true, action = ImeAction.Done) { pw = it }; say?.let { T(it, Type.small, Modifier.padding(top = 10.dp), p.accent, 3) }; Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (d.settings.serverHost.isNotEmpty()) Pill(tr("Forget"), big = true, modifier = Modifier.weight(1f)) { app.library.settings { it.copy(serverHost = "", serverUser = "") }; app.platform.secret("server", null); forgetPages(); close() }; Pill(tr("Connect"), filled = true, big = true, modifier = Modifier.weight(1f)) { val host = h.trim().let { if ("://" in it) it else "https://$it" }; say = tr("Connecting…"); s2.launch { try { Server(host, u.trim(), pw).ping(); app.platform.secret("server", pw); app.library.settings { it.copy(serverHost = host, serverUser = u.trim()) }; forgetPages(); app.say(tr("Connected")); close() } catch (e: CancellationException) { throw e } catch (e: Exception) { say = plain(e) } } } } } }
    } }
suspend fun openCard(app: Bbm, c: Card): app.bbmplay.data.Collection = when { c.id.startsWith("server:") -> (app.server() ?: error(tr("Your music server isn't set up"))).album(c); c.kind == Kind.Concert -> Concerts.open(c); else -> YtMusic.collection(c) }

/** Four covers make a playlist's picture. */
@Composable fun Cover(pl: Playlist, size: Dp, shape: Shape = RoundedCornerShape(size * 0.14f)) { val a = remember(pl.tracks) { pl.tracks.asSequence().mapNotNull { it.art }.distinct().take(4).toList() }; if (pl.art != null) Art(pl.art, Modifier.size(size), shape, 544, Icons.AutoMirrored.Rounded.QueueMusic) else if (a.size < 4) Art(a.firstOrNull(), Modifier.size(size), shape, 544, Icons.AutoMirrored.Rounded.QueueMusic) else Column(Modifier.size(size).clip(shape)) { for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Art(a[r * 2 + c], Modifier.weight(1f).fillMaxHeight(), RectangleShape, 300) } } }

/** The app's sign: the logo set into a capsule, with its name where there is room. */
@Composable fun Crest(modifier: Modifier = Modifier, tall: Dp = 46.dp, words: Boolean = true, name: Boolean = true, end: (@Composable () -> Unit)? = null) { val inner = tall * 0.70f
    Row(modifier.height(tall).then(if (words) Modifier else Modifier.width(tall)).raisedCard(CircleShape).padding(start = tall * 0.15f, end = if (words) tall * 0.24f else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(inner), contentAlignment = Alignment.Center) { Logo(inner) }
        if (words) { Spacer(Modifier.width(tall * 0.18f)); if (name) { Column(Modifier.weight(1f, end != null)) { Wordmark(tall * 0.27f); Premium(Modifier.padding(top = tall * 0.09f), (tall.value * 0.20f).coerceAtLeast(9f)) } } else Premium(size = tall.value * 0.29f); end?.invoke() } } }

private fun outline(d: String, k: Float) = androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath().apply { transform(Matrix().apply { scale(k, k) }) }

/** The app's name as it stands in the logo, whatever font the app wears. [tall] is the height of the figure 1. */
@Composable fun Wordmark(tall: Dp, modifier: Modifier = Modifier, color: Color = paint.text) = Spacer(modifier.semantics { text = androidx.compose.ui.text.AnnotatedString("1-wave") }.size(tall * (LogoArt.NAME_W / LogoArt.NAME_H), tall)
    .drawWithCache { val name = outline(LogoArt.NAME, size.height / LogoArt.NAME_H); onDrawBehind { drawPath(name, color) } })

/** "Premium" on its glass capsule, as in the logo. The capsule brings its own ground, so the word can be read on every page. */
@Composable fun Premium(modifier: Modifier = Modifier, size: Float = 11f) { val dark = paint.dark; val tall = (size / 0.636f).dp
    Spacer(modifier.semantics { text = androidx.compose.ui.text.AnnotatedString("Premium") }.size(tall * (438f / 108f), tall).drawWithCache { val h = this.size.height; val w = this.size.width; val k = h / 108f; val word = outline(LogoArt.PREMIUM, k); val line = maxOf(1f, 3.5f * k)
        val fill = Brush.verticalGradient(if (dark) listOf(Color(0xFF4B3B66), Color(0xFF2C2240)) else listOf(Color(0xFFF1ECFB), Color(0xFFDCD1F4))); val edge = if (dark) Color(0xFF8D7BB0) else Color(0xFFC3B3E6)
        val shine = Brush.verticalGradient(listOf(Color.White.copy(if (dark) 0.22f else 0.45f), Color.White.copy(0f)), 0f, h * 0.5f)
        onDrawBehind { drawRoundRect(fill, cornerRadius = CornerRadius(h / 2)); drawRoundRect(shine, Offset(h * 0.09f, h * 0.06f), Size(w - h * 0.18f, h * 0.44f), CornerRadius(h * 0.22f)); drawRoundRect(edge, Offset(line / 2, line / 2), Size(w - line, h - line), CornerRadius((h - line) / 2), Stroke(line))
            translate((w - LogoArt.PREMIUM_W * k) / 2, (h - LogoArt.PREMIUM_H * k) / 2) { drawPath(word, if (dark) Color(0xFFF3ECFF) else Color(0xFF1F2230)) } } }) }

/** The whole logo: the square, the name below it and "Premium", with the distances of the drawing. [wide] is the side of the square. */
@Composable fun LogoSign(wide: Dp, modifier: Modifier = Modifier, mark: @Composable (Dp) -> Unit = { Logo(it) }) { val k = wide / 682f
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) { mark(wide); Spacer(Modifier.height(k * 56f)); Wordmark(k * LogoArt.NAME_H); Spacer(Modifier.height(k * 46f)); Premium(size = k.value * 108f * 0.636f) } }

/** The start of the app on a computer: the logo for a moment, while the first page loads behind it. It takes no clicks and no keys. */
@Composable fun Opening(app: Bbm) { val p = paint; var on by remember { mutableStateOf(!app.opened) }; if (!on) return; val seen = remember { Animatable(1f) }
    LaunchedEffect(Unit) { delay(650); seen.animateTo(0f, tween(320)); on = false }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value }.background(p.ground), contentAlignment = Alignment.Center) { LogoSign(150.dp, Modifier.graphicsLayer { val s = 1.12f - 0.12f * seen.value; scaleX = s; scaleY = s }) } }

/** The logo, drawn from its outline at whatever size it has, so that it is sharp on every screen. */
@Composable fun Logo(size: Dp) { val dark = paint.dark; Spacer(Modifier.size(size).drawWithCache { val k = this.size.width / 682f
    fun shape(d: String) = androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath().apply { transform(Matrix().apply { scale(k, k) }) }
    val tile = shape(LogoArt.TILE); val one = shape(LogoArt.ONE); val wave = shape(LogoArt.WAVE); val ink = Brush.linearGradient(*LogoArt.stops.map { it.first to Color(it.second) }.toTypedArray(), start = Offset(LogoArt.X0 * k, LogoArt.Y0 * k), end = Offset(LogoArt.X1 * k, LogoArt.Y1 * k))
    val rim = Brush.verticalGradient(listOf(Color(0xFF6A6573), Color(0xFF2A2730))); val line = Stroke(maxOf(1f, 5f * k))
    onDrawBehind { drawPath(tile, Color.Black); if (dark) drawPath(tile, rim, style = line); drawPath(one, ink); drawPath(wave, Color.White) } }) }

/** News from the maker: which version, what is new in it, and how far it has come. */
@Composable private fun ColumnScope.UpdateView(close: () -> Unit) { val app = LocalApp.current; val u = app.updates; val r = u.found; val p = paint; val density = LocalDensity.current.density; val tv = LocalForm.current == Form.Tv; val sh = RoundedCornerShape(26.dp); val low = LocalLow.current
    // The remote stands on the next step at once; Up reads what is new, Back leaves.
    val first = remember { FocusRequester() }; if (tv) LaunchedEffect(u.progress != null, u.ready != null, u.installing) { delay(420); repeat(40) { if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; delay(80) } }
    val read = rememberScrollState(); val sc = rememberCoroutineScope()
    Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 18.dp, top = 2.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = if (tv) 0.dp else if (LocalWide.current) 40.dp else 28.dp).clip(sh).background(Brush.linearGradient(listOf(Color(0xFF2A1046), Color(0xFF14102E), Color(0xFF07070B)))).drawBehind { drawCircle(Brush.radialGradient(listOf(Color(0xFFB145FB).copy(0.62f), Color.Transparent), Offset(size.width * 0.16f, 0f), size.width * 0.55f), size.width * 0.55f, Offset(size.width * 0.16f, 0f)); drawCircle(Brush.radialGradient(listOf(Color(0xFF4F6BFF).copy(0.45f), Color.Transparent), Offset(size.width, size.height), size.width * 0.5f), size.width * 0.5f, Offset(size.width, size.height)) }.border(1.dp, Brush.linearGradient(listOf(Color.White.copy(0.45f), Color.White.copy(0.06f), Color.White.copy(0.22f))), sh).padding(if (low) 14.dp else 20.dp)) { OnStage { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.shadow(20.dp, RoundedCornerShape(18.dp), spotColor = Color(0xFFB145FB))) { Logo(if (low) 56.dp else 76.dp) }; Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { Wordmark(19.dp); Spacer(Modifier.width(10.dp)); Premium(size = 10.5f) }; Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { Stamp(app.platform.version, false); Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 16.dp, Color.White.copy(0.7f)); Stamp(r?.version.orEmpty(), true) } } } } }
        // Whose work it is.
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().then(if (tv) Modifier else Modifier.tap(CircleShape, sink = 0.98f, label = tr("{0} on X", MAKER)) { app.platform.open("https://x.com/$HANDLE") }).pane(CircleShape).padding(start = 7.dp, end = 16.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFB145FB), Color(0xFF5A4BE8)))), contentAlignment = Alignment.Center) { T(MAKER.split(' ').joinToString("") { it.take(1) }, Type.item, color = Color.White) }; Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Raised(MAKER, Type.item.copy(fontSize = 15.5.sp), p.text); T(tr("Made this version for you"), Type.small, color = p.soft) }; if (!tv) T("@$HANDLE", Type.small.copy(fontWeight = FontWeight.SemiBold), color = p.accent) }
        Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { T(tr("What's new"), Type.head, Modifier.weight(1f)); if (r != null) T(Downloads.mb(r.size), Type.small, color = p.soft) }
        val news = remember(r) { r?.notes.orEmpty().lines().map { it.trim() }.filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("#") && !it.contains("checksum", true) }.map { l -> (if (l.startsWith("#")) "#" + l.trimStart('#', ' ') else l.drop(2)).replace("**", "").replace("`", "") }.let { l -> l.filterIndexed { i, x -> !x.startsWith("#") || l.getOrNull(i + 1)?.startsWith("#") == false } }.take(40) }
        Box(Modifier.weight(1f, false)) { var here by remember { mutableStateOf(false) }; Column(Modifier.then(if (tv) Modifier.onFocusChanged { here = it.isFocused }.onKeyEvent { e -> val d = if (e.key == Key.DirectionDown && read.canScrollForward) 1 else if (e.key == Key.DirectionUp && read.canScrollBackward) -1 else 0; if (d != 0 && e.type == KeyEventType.KeyDown) sc.launch { read.animateScrollBy(d * 130.dp.value * density) }; d != 0 }.focusable().border(2.dp, if (here) p.text.copy(0.75f) else Color.Transparent, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).verticalScroll(read) else Modifier.roll()).padding(horizontal = 6.dp, vertical = 4.dp)) { if (news.isEmpty()) T(tr("Better sound, better looks and repairs."), Type.body, color = p.soft); news.forEach { l -> if (l.startsWith("#")) T(l.drop(1), Type.item, Modifier.padding(top = 10.dp, bottom = 2.dp), p.accent, 2) else Row(Modifier.padding(vertical = 5.dp)) { Box(Modifier.padding(top = 3.dp).size(17.dp).clip(CircleShape).background(p.accent.copy(0.18f)), contentAlignment = Alignment.Center) { Tick(11.dp, p.accent) }; Spacer(Modifier.width(11.dp)); T(l, Type.body, lines = 8) } } } }
        u.note?.let { T(it, Type.small, Modifier.padding(horizontal = 6.dp, vertical = 6.dp), p.accent, 3) }; Spacer(Modifier.height(12.dp)); val pr = u.progress
        if (pr != null) { Row(verticalAlignment = Alignment.CenterVertically) { Filling(pr, if (pr >= 1f) tr("Checking") else tr("Downloading"), Modifier.weight(1f), 52.dp); Spacer(Modifier.width(10.dp)); RoundB(Icons.Rounded.Pause, tr("Pause"), 52.dp, 23.dp, fill = p.text.copy(0.10f), modifier = Modifier.focusRequester(first)) { u.stop() } }
            T(listOfNotNull(tr("{0} of {1}", Downloads.mb(u.got, false), Downloads.mb(r?.size ?: 0)), if (u.speed > 0) "${Downloads.mb(u.speed)}/s" else null, u.left?.let { if (it < 60) "$it s left" else tr("{0} min left", it / 60 + 1) }, tr("goes on when you close this")).joinToString(" • "), Type.small.copy(fontFeatureSettings = "tnum"), Modifier.padding(start = 6.dp, top = 9.dp), p.soft, 2) }
        else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Pill(tr("Later"), big = true, modifier = Modifier.weight(1f)) { u.card = false; close() }; NextStep(Modifier.weight(1.5f).focusRequester(first), true) } } }
@Composable private fun Stamp(v: String, new: Boolean) = Box(Modifier.clip(CircleShape).background(if (new) Color.White else Color.White.copy(0.16f)).padding(horizontal = 11.dp, vertical = 4.dp)) { T(v, Type.item.copy(fontSize = 13.sp, lineHeight = 16.sp), color = if (new) Color(0xFF1A0E2B) else Color.White.copy(0.85f)) }
