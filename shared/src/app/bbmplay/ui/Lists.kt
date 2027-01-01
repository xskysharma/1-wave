package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.data.Card
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.*

// The user's own lists: playlists in the library, queued songs and liked songs. They share one quiet row, one way to select and one bar for what is selected.

// ---- shared parts
/** Whether something is selected; [order] shows its place in the selection when that matters. */
@Composable private fun Mark(on: Boolean, order: Int = 0) { val p = paint
    Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) p.text else p.ground.copy(.35f)).border(1.5.dp, if (on) p.text else p.soft, CircleShape), contentAlignment = Alignment.Center) {
        if (on && order > 0) T("$order", Type.tag.copy(letterSpacing = 0.sp), color = p.ground) else if (on) Ic(Icons.Rounded.Check, 17.dp, p.ground) } }

/** A song in a long list, on a raised card of its own: one line for the name and one for who sings. [picked]: null while nothing is being selected. */
@Composable
internal fun QuietRow(t: Track, modifier: Modifier = Modifier, number: Int? = null, playing: Boolean? = null, picked: Boolean? = null, order: Int = 0, hold: (() -> Unit)? = null, /** Whether the row ends in a key that plays it. */ plays: Boolean = true, end: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val app = LocalApp.current; val p = paint; val soft = softKeys(); val sh = Air.row; val phone = LocalForm.current == Form.Phone
    val same by remember(t.id) { app.player.queue.map { it.current?.id == t.id }.distinctUntilChanged() }.collectAsState(app.player.queue.value.current?.id == t.id)
    val here by remember(t.id) { app.library.data.map { t.id in it.downloads }.distinctUntilChanged() }.collectAsState(t.id in app.library.data.value.downloads)
    val now = playing ?: same
    Row(modifier.fillMaxWidth().padding(horizontal = side()).padding(vertical = if (soft) Air.seam / 2 else 4.dp).height(if (phone) 72.dp else if (soft) 70.dp else 68.dp).softCard(sh, now, cut = false).then(if (LocalForm.current == Form.Tv && picked == null) /* Nothing lies beside a song, save the deeds while some are picked. */ Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier).tap(sh, sink = .985f, hold = hold, onClick = onClick)
        .then(if (picked != null) Modifier.semantics { selected = picked } else Modifier).clip(sh)
        .background(if (picked == true) p.text.copy(.12f) else if (now && !soft) p.text.copy(.12f) else Color.Transparent).padding(start = Air.inner, end = if (soft) 4.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (number != null) Rank(number, now)
        Box { Art(t.art, Modifier.size(if (phone) Air.cover else 50.dp), Air.pic, 200); if (now) Box(Modifier.matchParentSize().clip(Air.pic).background(Color.Black.copy(.5f)), contentAlignment = Alignment.Center) { Dancing() } }
        if (wideRow()) { Row(Modifier.weight(1.25f).padding(start = Air.text, end = 20.dp), verticalAlignment = Alignment.CenterVertically) { T(t.title, rowName(), Modifier.weight(1f, false), if (now) p.accent else p.text); if (here) { Spacer(Modifier.width(8.dp)); Ic(Icons.Rounded.DownloadForOffline, 14.dp, p.accent) } }
            Box(Modifier.weight(1f).padding(end = 20.dp)) { Names(t, Type.small) }; AlbumCell(t, Modifier.weight(1f).padding(end = 12.dp)); if (t.seconds > 0) T(time(t.seconds * 1000L), Type.small, Modifier.padding(horizontal = 10.dp), p.faint) }
        else Column(Modifier.weight(1f).padding(start = Air.text, end = 8.dp)) {
            T(t.title, rowName(), color = if (now) p.accent else p.text)
            Row(verticalAlignment = Alignment.CenterVertically) { if (here) { Ic(Icons.Rounded.DownloadForOffline, 14.dp, p.accent); Spacer(Modifier.width(5.dp)) }
                T(t.artist.ifBlank { t.album?.name.orEmpty() }, rowSmall(), Modifier.weight(1f, false), p.soft); if (phone && t.seconds > 0) T(" • " + time(t.seconds * 1000L), rowSmall(), color = p.soft) } }
        if (picked != null) Box(Modifier.padding(end = 12.dp)) { Mark(picked, order) } else { if (soft && plays && !t.live) RowPlay(t, now, onClick); end?.invoke() }
    }
}

internal class Deed(val icon: ImageVector, val name: String, val run: () -> Unit)
/** What can be done with everything selected. It floats at the foot, so that it is in reach from anywhere in a long list; on a television it stands to the right of the list, one step of the remote away. */
@Composable
internal fun PicksBar(count: Int, all: Boolean, deeds: List<Deed>, selectAll: () -> Unit, close: () -> Unit) {
    val p = paint; val tv = LocalForm.current == Form.Tv; val sh = RoundedCornerShape(26.dp)
    @Composable fun Button(d: Deed, m: Modifier) { val on = count > 0; Column(m.tap(RoundedCornerShape(16.dp), label = d.name, enabled = on, onClick = d.run).alpha(if (on) 1f else .38f).padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) { Ic(d.icon, 22.dp, p.text); T(d.name, Type.small.copy(fontSize = 12.sp), Modifier.padding(top = 4.dp)) } }
    val head = @Composable { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundB(Icons.Rounded.Close, "Stop selecting", 40.dp, 20.dp, onClick = close); T("$count selected", Type.item, Modifier.weight(1f).padding(horizontal = 4.dp))
        if (!tv) Pill(if (all) "Select none" else "Select all", onClick = selectAll) } }
    Box(Modifier.fillMaxSize().padding(top = LocalHead.current, bottom = LocalFoot.current + 8.dp).padding(horizontal = if (tv) side() else 14.dp), contentAlignment = if (tv) Alignment.CenterEnd else Alignment.BottomCenter) {
        // Right leads to the first deed from any row, not to the one that happens to stand beside it: that may be Remove.
        if (tv) { val first = remember { FocusRequester() }; val some by rememberUpdatedState(count > 0)
            Column(Modifier.width(TvBar).focusProperties { onEnter = { if (some && requestedFocusDirection == FocusDirection.Right) first.requestFocus() } }.focusGroup().raisedCard(sh).padding(8.dp)) { head(); Pill(if (all) "Select none" else "Select all", modifier = Modifier.fillMaxWidth(), onClick = selectAll); deeds.forEachIndexed { i, d -> Button(d, (if (i == 0) Modifier.focusRequester(first) else Modifier).fillMaxWidth()) } } }
        else Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().raisedCard(sh).pointerInput(Unit) { detectTapGestures { } }.padding(8.dp)) { head(); Row(Modifier.fillMaxWidth().padding(top = 2.dp)) { deeds.forEach { Button(it, Modifier.weight(1f)) } } }
    }
}
/** The same for songs of any list. [drop] takes them off a list of the user's own. */
@Composable internal fun SongPicksBar(picks: SongPicks, shown: List<Track>, from: String, drop: (() -> Unit)?, extra: Deed? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val all = shown.isNotEmpty() && shown.all { it.id in picks.chosen }
    PicksBar(picks.chosen.size, all, listOfNotNull(
        Deed(Icons.Rounded.PlayArrow, "Play") { app.player.play(picks.ordered(shown), 0, from, once = true); picks.clear() },
        Deed(Icons.AutoMirrored.Rounded.QueueMusic, "Queue") { app.player.add(picks.ordered(shown)); app.say("Added to Queued songs"); picks.clear() },
        Deed(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist") { menu(Menu.Add(picks.ordered(shown))); picks.clear() },
        drop?.let { Deed(Icons.Rounded.RemoveCircleOutline, "Remove", it) }, extra),
        { if (all) picks.chosen.clear() else picks.chosen.putAll(shown.associateBy { it.id }) }, picks::clear) }
private val TvBar = 196.dp
/** Leaves room for the bar, so that it never covers the last rows. */
@Composable internal fun roomy(on: Boolean): PaddingValues { val tv = LocalForm.current == Form.Tv; return PaddingValues(top = LocalHead.current + 12.dp, bottom = LocalFoot.current + if (on && !tv) 150.dp else 28.dp, end = if (on && tv) TvBar + 12.dp else 0.dp) }
@Composable private fun Notice(text: String, sub: String?, yes: String, run: () -> Unit, no: String? = null, away: () -> Unit = {}) = Row(Modifier.padding(horizontal = side(), vertical = 6.dp).widthIn(max = 760.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(paint.text.copy(.07f)).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) { T(text, Type.item, lines = 2); if (sub != null) T(sub, Type.small, color = paint.soft, lines = 2) }
    Pill(yes, onClick = run); if (no != null) { Spacer(Modifier.width(6.dp)); Pill(no, filled = true, onClick = away) } }
internal fun playTime(l: List<Track>): String { val m = l.sumOf { it.seconds.toLong() } / 60; return when { m <= 0 -> ""; m < 60 -> "$m min"; else -> "${m / 60} h ${m % 60} min" } }
internal fun span(l: List<Track>): String = listOf(songCount(l.size), playTime(l)).filter { it.isNotEmpty() }.joinToString(" • ")

// ---- playlists
/** Asks once, then removes the playlist for good. */
internal fun askDelete(app: Bbm, name: String, id: String, done: () -> Unit = {}) = Menu.Ask("Delete “$name”?", "The songs themselves stay in Liked songs, Downloads and your other playlists.", "Delete") { dropLists(app, setOf(id), "Deleted $name"); done() }
internal fun dropLists(app: Bbm, ids: Set<String>, words: String) { val was = app.library.data.value; app.library.delete(ids); app.say(words) { app.library.undelete(was, ids) } }
/** Takes songs off a playlist of the user's own, with a way back. */
internal fun dropSongs(app: Bbm, list: String, ids: Set<String>) { val was = app.library.data.value.playlists.firstOrNull { it.id == list } ?: return; app.library.takeOut(list, ids); app.say(if (ids.size == 1) "Removed from ${playlistTitle(was)}" else "Removed ${songCount(ids.size)}") { app.library.putIn(was, ids) } }
/** Removes downloads. A television has no way back, so it asks first. */
internal fun dropDownloads(app: Bbm, ids: Set<String>, tv: Boolean, menu: (Menu?) -> Unit) { if (tv) menu(Menu.Ask(if (ids.size == 1) "Remove this download?" else "Remove ${ids.size} downloads?", "The songs can be downloaded again.", "Remove") { app.downloads.delete(ids) }) else app.downloads.delete(ids) }
/** What an empty page offers. */
internal const val FIND = "Find songs"

private class Listed(val id: String, val name: String, val sub: String, val own: Playlist?, val card: Card?, val size: Int)
internal class ListPicks { var active by mutableStateOf(false); val ids = mutableStateListOf<String>(); fun clear() { active = false; ids.clear() }; fun toggle(id: String) { if (!ids.remove(id)) ids += id } }
private val listSorts = listOf("Newest first", "Name", "Most songs")
private fun listed(d: LibraryData): List<Listed> {
    val names = playlistTitles(d.playlists)
    val l = d.playlists.map { Listed(it.id, names.getValue(it.id), songCount(it.tracks.size), it, null, it.tracks.size) } +
        d.saved.filter { it.kind == Kind.Playlist || it.kind == Kind.Podcast }.map { Listed(it.id, it.title, it.subtitle.ifEmpty { it.kind.name }, null, it, -1) }
    return when (d.playlistSort) { 1 -> l.sortedBy { it.name.lowercase() }; 2 -> l.sortedByDescending { it.size }; else -> l }
}

/** The playlists of the library, as covers or as a list. Everything here can be deleted, one by one or together. */
@Composable internal fun rememberPlaylistShelf(d: LibraryData): LazyListScope.() -> Unit {
    val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val tv = LocalForm.current == Form.Tv
    val picks = remember { ListPicks() }; OnBack(picks.active) { picks.clear() }
    val every = remember(d.playlists, d.saved, d.playlistSort) { listed(d) }
    // Where the lists come from; asked only when there is more than one answer.
    val kinds = remember(every) { listOf("Made here" to every.filter { it.own?.imported == false }, "Imported" to every.filter { it.own?.imported == true }, "Saved" to every.filter { it.card != null }).filter { it.second.isNotEmpty() } }
    var kind by rememberSaveable { mutableStateOf("") }; val part = if (kinds.size < 2) every else kinds.firstOrNull { it.first == kind }?.second ?: every
    var find by rememberSaveable { mutableStateOf("") }; val asks = every.size > 12 && !tv; val all = if (!asks || find.isBlank()) part else part.filter { has(it.name, find) }
    // The rows need the number of columns before they are laid out; the head of the section knows the width.
    var room by remember { mutableStateOf(0.dp) }; val sd = side(); val shelf = shelving(room, sd)
    fun open(x: Listed) { if (picks.active) picks.toggle(x.id) else if (x.card != null) app.open(x.card) else app.nav.go(Page.OwnList(x.id)) }
    fun more(x: Listed) { menu(if (x.card != null) Menu.ForCard(x.card) else listMenu(app, x.name, x.own!!.tracks, x.own, menu)) }
    fun hold(x: Listed) { if (tv) more(x) else { picks.active = true; if (x.id !in picks.ids) picks.ids += x.id } }
    if (picks.active) PicksLayer {
        val chosen = all.filter { it.id in picks.ids }; val songs = chosen.flatMap { it.own?.tracks.orEmpty() }
        PicksBar(chosen.size, chosen.size == all.size, listOfNotNull(
            if (songs.isEmpty()) null else Deed(Icons.Rounded.PlayArrow, "Play") { app.player.play(songs, 0, if (chosen.size == 1) chosen[0].name else "Your playlists"); picks.clear() },
            if (songs.isEmpty()) null else Deed(Icons.AutoMirrored.Rounded.QueueMusic, "Queue") { app.player.add(songs); app.say("Added to Queued songs"); picks.clear() },
            Deed(Icons.Rounded.DeleteOutline, "Delete") { val ids = chosen.mapTo(HashSet()) { it.id }; menu(Menu.Ask(if (chosen.size == 1) "Delete “${chosen[0].name}”?" else "Delete ${chosen.size} playlists?", "The songs themselves stay in Liked songs and Downloads.", "Delete") { dropLists(app, ids, if (ids.size == 1) "Deleted ${chosen[0].name}" else "Deleted ${ids.size} playlists"); picks.clear() }) }),
            { if (chosen.size == all.size) picks.ids.clear() else { picks.ids.clear(); picks.ids += all.map { it.id } } }, picks::clear)
    }
    return {
        // On a television they stand among the cards at the top.
        if (!tv) item(key = "queued songs") { val sh = RoundedCornerShape(22.dp); Row(Modifier.fillMaxWidth().padding(horizontal = sd, vertical = 6.dp).raisedCard(sh).tap(sh, sink = .985f) { app.nav.go(Page.Mine2("queued")) }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Lens(Icons.AutoMirrored.Rounded.QueueMusic, 46.dp); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { T(QUEUED, Type.item); T(if (d.queuedSongs.isEmpty()) "Nothing queued yet" else songCount(d.queuedSongs.size), Type.small, color = p.soft) }
            Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint) } }
        if (d.combined.isNotEmpty()) item(key = "combined") { val n = d.combined.sumOf { it.originals.size - 1 }
            Notice(if (n == 1) "A duplicate playlist was combined" else "$n duplicate playlists were combined", "Every song was kept", "Undo", { app.library.separateCombined() }, "OK") { app.library.keepCombined() } }
        if (asks) item(key = "playlists find") { Field(find, "Find a playlist", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = sd, vertical = 6.dp)) { find = it } }
        if (part.isNotEmpty()) item(key = "playlists head") { Room { w -> SideEffect { if (room != w) room = w }
            Row(Modifier.fillMaxWidth().padding(start = sd + 2.dp, end = sd - 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                T(if (all.size == 1) "1 playlist" else "${all.size} playlists", Type.item, Modifier.weight(1f), p.soft)
                Stands { RoundB(Icons.Rounded.Sort, "Sort playlists: ${listSorts[d.playlistSort.coerceIn(0, 2)]}", 44.dp, 21.dp) { menu(Menu.Pick("Sort playlists", listSorts, d.playlistSort) { app.library.arrangePlaylists(sort = it) }) }
                RoundB(if (d.playlistGrid) Icons.Rounded.ViewList else Icons.Rounded.GridView, if (d.playlistGrid) "Show as list" else "Show as grid", 44.dp, 21.dp) { app.library.arrangePlaylists(grid = !d.playlistGrid) }
                RoundB(Icons.Rounded.Checklist, "Select playlists", 44.dp, 21.dp) { if (picks.active) picks.clear() else picks.active = true } }
            } }
            if (kinds.size > 1) Chips(listOf("All") + kinds.map { it.first }, kinds.indexOfFirst { it.first == kind } + 1, Modifier.padding(bottom = 8.dp)) { picks.clear(); kind = if (it == 0) "" else kinds[it - 1].first } }
        if (all.isEmpty() && part.isNotEmpty()) item(key = "playlists none") { Sorry("No playlist with this name", Icons.Rounded.SearchOff, null) }
        if (d.playlistGrid) items((all.size + shelf.columns - 1) / shelf.columns, { "playlists " + all[it * shelf.columns].id }) { r -> FolderRow(shelf, r * shelf.columns, all.size) { i -> val x = all[i]; PlaylistTile(x, shelf.width, if (picks.active) x.id in picks.ids else null, { hold(x) }, { more(x) }) { open(x) } } }
        else items(all.size, { "playlist " + all[it].id }) { i -> val x = all[i]; val on = picks.active && x.id in picks.ids; val sh = RoundedCornerShape(18.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = sd - 10.dp).tap(sh, sink = .985f, hold = { hold(x) }) { open(x) }.semantics { if (picks.active) selected = on }.clip(sh).background(if (on) p.text.copy(.12f) else Color.Transparent).padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Picture(x, 60.dp, RoundedCornerShape(13.dp)); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { T(x.name, Type.item.copy(fontSize = 16.sp)); T(x.sub, Type.small, color = p.soft) }
                if (picks.active) Box(Modifier.padding(end = 12.dp)) { Mark(on) } else if (!tv) RoundB(Icons.Rounded.MoreHoriz, "Options for ${x.name}", 44.dp, 23.dp, p.soft) { more(x) } } }
        if (picks.active) item(key = "playlists foot") { Spacer(Modifier.height(124.dp)) }
    }
}
/** The bar lies over the page and not in its list. */
@Composable private fun PicksLayer(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().zIndex(1f)) { content() }
@Composable private fun Picture(x: Listed, size: Dp, shape: Shape) { if (x.own != null) Cover(x.own, size, shape) else Art(x.card?.art, Modifier.size(size), shape, 544, icon(x.card?.kind ?: Kind.Playlist)) }
private fun sign(x: Listed) = if (x.own?.imported == true) Icons.Rounded.FileDownload else if (x.card != null) (if (x.card.kind == Kind.Podcast) Icons.Rounded.Podcasts else Icons.Rounded.Bookmark) else Icons.Rounded.MusicNote
@Composable private fun PlaylistTile(x: Listed, w: Dp, picked: Boolean?, hold: () -> Unit, more: () -> Unit, open: () -> Unit) { val app = LocalApp.current; val c = remember(x.own, x.card) { x.own?.let { covers(it.tracks) } ?: listOfNotNull(x.card?.art) }; val face = remember(x.own) { x.own?.let { singers(it.tracks, 1).firstOrNull() } }
    FolderTile(x.name, x.sub, c, w, sign(x), x.id, picked, if (picked != null) ({ Mark(picked) }) else null, if (x.own?.tracks.isNullOrEmpty()) null else ({ app.player.play(x.own!!.tracks, 0, x.name) }), more, face, hold, x.own?.art, open) }

/** Keeps the queue as a playlist. One that was saved before is not saved again next to itself: the user is asked what is meant. */
internal fun saveQueue(app: Bbm, name: String, tracks: List<Track>, menu: (Menu?) -> Unit) {
    if (tracks.isEmpty()) return
    val lists = app.library.data.value.playlists; val new = Playlist("", name, tracks)
    val old = lists.filter { isCopy(it, new) }; val ids = tracks.mapTo(HashSet()) { it.id }
    if (old.any { o -> val had = o.tracks.mapTo(HashSet()) { it.id }; had.containsAll(ids) }) { app.say("Already saved in $name"); return }
    val o = old.maxByOrNull { it.tracks.size }
    if (o == null) { app.library.create(name, tracks); app.say("Saved $name"); return }
    val had = o.tracks.mapTo(HashSet()) { it.id }; val more = ids.count { it !in had }
    menu(Menu.Quick("$name is already saved", acts = listOf(
        QuickAct(Icons.AutoMirrored.Rounded.PlaylistAdd, if (more == 1) "Add the new song to it" else "Add the $more new songs to it") { app.library.addTo(o.id, tracks.distinctBy { it.id }); app.say("Added to $name") },
        QuickAct(Icons.Rounded.Add, "Save as a separate playlist", stays = true) { menu(Menu.Name(null, tracks)) })))
}

// ---- queued songs
/** The order after the songs at [chosen] were taken out and put in one after the other, the first of them at [to] (counted from 0). */
internal fun moved(size: Int, chosen: List<Int>, to: Int): List<Int> { val out = chosen.filter { it in 0 until size }.distinct(); val set = out.toHashSet(); val rest = (0 until size).filter { it !in set }; val at = to.coerceIn(0, rest.size); return rest.take(at) + out + rest.drop(at) }

/** Asks for a place in the list by its number. */
internal class MoveTo(val title: String, val count: Int, val size: Int, val next: (() -> Unit)?, val go: (Int) -> Unit) : Menu
@Composable internal fun MoveToView(m: MoveTo, close: () -> Unit) { val p = paint; val last = (m.size - m.count + 1).coerceAtLeast(1); var n by remember { mutableStateOf("") }; val at = n.toIntOrNull()?.coerceIn(1, last); val tv = LocalForm.current == Form.Tv
    fun ok(x: Int) { close(); m.go(x - 1) }; fun step(d: Int) { n = ((at ?: if (d > 0) 0 else 2) + d).coerceIn(1, last).toString() }
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp, top = 8.dp)) {
        T(m.title, Type.head, Modifier.padding(end = 34.dp), lines = 2); T(if (m.count == 1) "Choose its new place, from 1 to $last" else "They go in the order you selected them", Type.small, Modifier.padding(top = 4.dp), p.soft, lines = 2); Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("First", modifier = Modifier.weight(1f)) { ok(1) }; m.next?.let { f -> Pill("Play next", modifier = Modifier.weight(1.3f)) { close(); f() } }; Pill("Last", modifier = Modifier.weight(1f)) { ok(last) } }; Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("−", big = true, modifier = Modifier.width(56.dp)) { step(-1) }
            Box(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(18.dp)).background(p.text.copy(.08f)).border(1.dp, p.edge, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                val style = LocalTextStyle.current.merge(Type.title).copy(color = p.text, textAlign = TextAlign.Center)
                if (n.isEmpty()) T("Place", Type.item, color = p.faint)
                if (tv) T(n, Type.title) else BasicTextField(n, { x -> n = x.filter(Char::isDigit).take(6) }, Modifier.writes().fillMaxWidth().semantics { contentDescription = "New place in the list" }, singleLine = true, textStyle = style, cursorBrush = SolidColor(p.accent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { at?.let(::ok) }) }
            Pill("+", big = true, modifier = Modifier.width(56.dp)) { step(1) } }
        Spacer(Modifier.height(16.dp)); Pill(if (at == null) "Move" else "Move to $at", filled = true, big = true, modifier = Modifier.fillMaxWidth().alpha(if (at == null) .4f else 1f)) { at?.let(::ok) }
    } }

/** Songs that match, with their places. A number finds the song at that place. */
internal fun findQueued(songs: List<Track>, q: String): List<Int> { val s = q.trim(); if (s.isEmpty()) return songs.indices.toList(); val n = s.toIntOrNull(); return songs.indices.filter { it + 1 == n || songs[it].title.contains(s, true) || songs[it].artist.contains(s, true) }.let { l -> if (n == null) l else l.sortedBy { it + 1 != n } } }

@Composable internal fun QueuedSongs() {
    val app = LocalApp.current; val d by app.library.data.collectAsState(); val songs = d.queuedSongs; val q by app.player.queue.collectAsState(); val p = paint; val menu = LocalMenu.current; val tv = LocalForm.current == Form.Tv
    var find by rememberSaveable { mutableStateOf("") }; var picking by remember { mutableStateOf(false) }; val chosen = remember { mutableStateListOf<Int>() }
    fun clear() { picking = false; chosen.clear() }; OnBack(picking) { clear() }; OnBack(!picking && find.isNotEmpty()) { find = "" }
    LaunchedEffect(songs.size) { chosen.removeAll { it !in songs.indices } }
    val live = remember(q, songs) { q.playsQueued(songs) }; val at = if (live && q.tracks.size == songs.size) q.index else -1
    val shown = remember(songs, find) { findQueued(songs, find) }
    fun put(l: List<Int>, to: Int) { app.player.arrangeQueued(moved(songs.size, l, to)); clear() }
    // Right behind the song that plays, wherever that one ends up.
    fun next(l: List<Int>) { val x = l.filter { it != at }; put(x, songs.indices.count { it !in x && it <= at }) }
    fun drop(l: List<Int>) { val gone = l.toHashSet(); app.player.arrangeQueued(songs.indices.filter { it !in gone }); clear(); app.say(if (gone.size == 1) "Removed from Queued songs" else "Removed ${songCount(gone.size)}") { app.player.unqueued(songs, gone) } }
    fun ask(l: List<Int>) = MoveTo(if (l.size == 1) "Move “${songs[l[0]].title}”" else "Move ${l.size} songs", l.size, songs.size, if (at >= 0 && l != listOf(at)) ({ next(l) }) else null) { put(l, it) }
    fun more(i: Int) = songs[i].let { t -> Menu.Quick(t.title, "Number ${i + 1} of ${songs.size}", t.art, listOfNotNull(
        if (at >= 0 && i != at) QuickAct(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play next") { next(listOf(i)) } else null,
        if (songs.size > 1) QuickAct(Icons.Rounded.UnfoldMore, "Move to a place…", stays = true) { menu(ask(listOf(i))) } else null,
        if (i > 0) QuickAct(Icons.Rounded.ArrowUpward, "Move to the top") { put(listOf(i), 0) } else null,
        if (i < songs.lastIndex) QuickAct(Icons.Rounded.ArrowDownward, "Move to the end") { put(listOf(i), songs.size) } else null,
        QuickAct(Icons.Rounded.RemoveCircleOutline, "Remove from Queued songs") { drop(listOf(i)) },
        QuickAct(Icons.Rounded.MoreHoriz, "Song options", stays = true) { menu(Menu.ForSong(t)) })) }

    // A song is dragged by its handle. The page itself follows the finger: the row it began on may scroll out of sight on the way.
    val st = rememberLazyListState(); var held by remember { mutableIntStateOf(-1) }; var y by remember { mutableFloatStateOf(0f) }; var grab by remember { mutableFloatStateOf(0f) }; val density = LocalDensity.current
    val drags = !tv && !picking && find.isBlank() && songs.size > 1; val dragsNow by rememberUpdatedState(drags); val size by rememberUpdatedState(songs.size); val put1 by rememberUpdatedState<(Int, Int) -> Unit> { a, b -> put(listOf(a), b) }
    fun row(at: Float) = st.layoutInfo.let { l -> l.visibleItemsInfo.firstOrNull { it.index in 1..size && at >= it.offset - l.viewportStartOffset && at < it.offset - l.viewportStartOffset + it.size } }
    fun target(): Int = row(y)?.let { it.index - 1 } ?: st.layoutInfo.visibleItemsInfo.filter { it.index in 1..size }.let { v -> val l = st.layoutInfo; if (v.isEmpty()) held else if (y < v.first().offset - l.viewportStartOffset) v.first().index - 1 else v.last().index - 1 }
    val goal by remember { derivedStateOf { if (held < 0) -1 else target() } }
    val head = with(density) { LocalHead.current.toPx() }; val foot = with(density) { LocalFoot.current.toPx() }
    if (held >= 0) LaunchedEffect(Unit) { val zone = with(density) { 84.dp.toPx() }; val most = with(density) { 1700.dp.toPx() }; var last = withFrameNanos { it }
        while (true) { val t = withFrameNanos { it }; val dt = ((t - last) / 1e9f).coerceIn(0f, .1f); last = t; val h = st.layoutInfo.viewportSize.height; val up = head + zone - y; val down = y - (h - foot - zone); fun pace(x: Float) = most * (.12f + .88f * (x / zone).coerceAtMost(1f))
            val v = if (up > 0) -pace(up) else if (down > 0) pace(down) else 0f; if (v != 0f) st.scrollBy(v * dt) } }
    val turned = LocalLayoutDirection.current == LayoutDirection.Rtl; val edge = side() - 10.dp
    Box(Modifier.fillMaxSize().pointerInput(turned) { awaitEachGesture { val down = awaitFirstDown(false, PointerEventPass.Initial); val x = if (turned) down.position.x else this.size.width - down.position.x
        val r = row(down.position.y); if (!dragsNow || r == null || x < edge.toPx() || x > edge.toPx() + 48.dp.toPx()) return@awaitEachGesture
        down.consume(); y = down.position.y; grab = y - (r.offset - st.layoutInfo.viewportStartOffset); held = r.index - 1; app.platform.tick()
        try { while (true) { val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break; c.consume(); if (!c.pressed) { val a = held; val b = target(); held = -1; if (a >= 0 && a != b) put1(a, b); break }; y = c.position.y } } finally { held = -1 } } }) {
        Rows(Modifier.fillMaxSize(), st, roomy(picking)) {
            item(key = "head") { Column {
                fun sweep() = menu(Menu.Ask("Clear all ${songCount(songs.size)}?", "What plays now goes on.", "Clear") { val was = songs; clear(); find = ""; app.library.editQueued { emptyList() }; app.say("Queued songs cleared") { app.library.editQueued { l -> was + l } } })
                PageTop(QUEUED, sub = if (songs.isEmpty()) null else span(songs)) { if (songs.isNotEmpty() && !tv) RoundB(Icons.Rounded.DeleteSweep, "Clear queued songs") { sweep() } }
                if (songs.isNotEmpty()) { Row(Modifier.fillMaxWidth().padding(start = side(), end = side() - 6.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Pill("Play in order", Icons.Rounded.PlayArrow, filled = true, big = true) { app.player.playQueued() }; if (!tv) Spacer(Modifier.weight(1f)) else Spacer(Modifier.width(9.dp)); Stands { if (at > 6 && find.isBlank()) RoundB(Icons.Rounded.MusicNote, "Go to the song that plays", 46.dp, 21.dp) { app.scope.launch { st.scrollToItem(at + 1, -with(density) { 160.dp.roundToPx() }) } }; RoundB(Icons.Rounded.Checklist, "Select songs", if (tv) 48.dp else 46.dp, 22.dp, fill = if (tv) p.text.copy(.09f) else Color.Transparent) { if (picking) clear() else picking = true }; if (tv) { Spacer(Modifier.width(9.dp)); RoundB(Icons.Rounded.DeleteSweep, "Clear queued songs", 48.dp, 22.dp, fill = p.text.copy(.09f)) { sweep() } } } }
                    if (songs.size > 12 && !tv) Field(find, "Find a song or type its number", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { find = it }
                    if (q.from == QUEUED && !live && q.shuffled) T("Shuffle is on. Changes count the next time you play this list.", Type.small, Modifier.padding(horizontal = side(), vertical = 6.dp), p.soft, 2) }
            } }
            items(shown.size, { "queued:${shown[it]}:${songs[shown[it]].id}" }) { k -> val i = shown[k]; val t = songs[i]
                val step = st.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 1 + held }?.size?.toFloat() ?: with(density) { 80.dp.toPx() }
                val gap by animateFloatAsState(when { held < 0 -> 0f; i > held && i <= goal -> -step; i < held && i >= goal -> step; else -> 0f }, if (held < 0 || LocalStill.current) snap() else tween(130), label = "gap")
                QuietRow(t, Modifier.graphicsLayer { translationY = gap; alpha = if (i == held) 0f else 1f }, number = i + 1, playing = if (live) i == at else null, picked = if (picking) i in chosen else null, order = chosen.indexOf(i) + 1, plays = LocalWide.current,
                    hold = { if (tv) menu(more(i)) else { picking = true; if (i !in chosen) chosen += i } },
                    end = if (tv) null else ({ Row(verticalAlignment = Alignment.CenterVertically) { RoundB(Icons.Rounded.MoreHoriz, "Options for ${t.title}", 44.dp, 23.dp, p.soft) { menu(more(i)) }; if (drags) Box(Modifier.size(44.dp).semantics { contentDescription = "Drag to move" }, contentAlignment = Alignment.Center) { Ic(Icons.Rounded.DragHandle, 22.dp, p.soft) } } })) {
                    if (picking) { if (!chosen.remove(i)) chosen += i } else app.player.playQueued(i) } }
            if (songs.isEmpty()) item { Sorry((if (LocalForm.current == Form.Desk) "Right-click" else "Hold") + " a song anywhere and choose Add to Queued songs", Icons.AutoMirrored.Rounded.QueueMusic, FIND) { app.nav.spot = true } } else if (shown.isEmpty()) item { Sorry("No matching songs", Icons.Rounded.SearchOff, null) }
        }
        if (held in songs.indices) QuietRow(songs[held], Modifier.offset { IntOffset(0, (y - grab).roundToInt()) }.padding(horizontal = 6.dp), number = goal + 1, plays = false, end = { Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.DragHandle, 22.dp, p.text) } }) { }
        if (picking) PicksBar(chosen.size, chosen.isNotEmpty() && chosen.size == shown.size, listOf(
            Deed(Icons.Rounded.UnfoldMore, "Move") { menu(ask(chosen.toList())) },
            Deed(Icons.Rounded.ArrowUpward, "To top") { put(chosen.toList(), 0) },
            Deed(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist") { menu(Menu.Add(chosen.map { songs[it] })); clear() },
            Deed(Icons.Rounded.RemoveCircleOutline, "Remove") { drop(chosen.toList()) }),
            { val all = chosen.size == shown.size; chosen.clear(); if (!all) chosen += shown }, ::clear)
    }
}

// ---- liked songs
@Composable internal fun LikedSongs() {
    val app = LocalApp.current; val d by app.library.data.collectAsState(); val l = d.liked; val p = paint; val menu = LocalMenu.current; val tv = LocalForm.current == Form.Tv; val name = "Liked songs"
    val sort = orderOf(d, "liked", datedOrders); val plays = playsFor(sort); var find by rememberSaveable { mutableStateOf("") }; var finding by rememberSaveable { mutableStateOf(false) }
    val picks = remember { SongPicks() }; OnBack(picks.active) { picks.clear() }; OnBack(!picks.active && finding) { finding = false; find = "" }
    // What was unliked a moment ago, with the list as it was.
    var before by remember { mutableStateOf<List<Track>?>(null) }; var gone by remember { mutableIntStateOf(0) }
    var tongue by rememberSaveable { mutableStateOf("") }
    val shown = remember(l, sort, find, plays, tongue, d.tongues, d.sung) { inTongue(l, tongue, d).filter { find.isBlank() || it.title.contains(find.trim(), true) || it.artist.contains(find.trim(), true) || it.album?.name.orEmpty().contains(find.trim(), true) }.let { ordered(it, sort, plays) } }
    fun unlike(ids: Set<String>) { before = l; gone = l.count { it.id in ids }; app.library.unlike(ids); picks.clear(); find = "" }
    fun options() = Menu.Quick(name, songCount(l.size), l.firstOrNull()?.art, listOfNotNull(
        QuickAct(Icons.Rounded.Checklist, "Select songs") { picks.active = true }, QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, "Add all to Queued songs") { app.player.add(shown); app.say("Added to Queued songs") },
        if (l.all { it.id in d.downloads }) null else QuickAct(Icons.Rounded.Download, "Download all") { app.downloads.add(l) }, if (tv) null else QuickAct(Icons.Rounded.IosShare, "Export playlist", stays = true) { menu(exportMenu(app, name, shown)) },
        QuickAct(Icons.Rounded.FavoriteBorder, "Unlike all songs", stays = true) { menu(Menu.Ask("Unlike all ${songCount(l.size)}?", "Liked songs will be empty. Your playlists and downloads stay as they are.", "Unlike all") { unlike(l.mapTo(HashSet()) { it.id }) }) }))
    Box(Modifier.fillMaxSize()) {
        Rows(Modifier.fillMaxSize().sweep { step -> if (picks.active) false else if (step < 0) app.nav.back() else false }, contentPadding = roomy(picks.active)) {
            item(key = "head") { Column {
                PageTop(name, sub = if (l.isEmpty()) null else span(l)) { if (l.isNotEmpty() && !tv) RoundB(Icons.Rounded.MoreHoriz, "Options for liked songs", 44.dp, 24.dp) { menu(options()) } }
                if (l.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = side(), end = side() - 6.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("Play", Icons.Rounded.PlayArrow, true, true) { if (shown.isNotEmpty()) app.player.play(shown, 0, name) }; Spacer(Modifier.width(8.dp)); RoundB(Icons.Rounded.Shuffle, "Shuffle", 48.dp, 22.dp, fill = p.text.copy(.09f)) { if (shown.isNotEmpty()) app.player.play(shown, 0, name, shuffle = true) }
                    // On a television the keys stand together, and the order at the end of the same row.
                    if (tv) { Spacer(Modifier.width(9.dp)); RoundB(Icons.Rounded.Checklist, "Select songs", 48.dp, 22.dp, fill = p.text.copy(.09f)) { if (picks.active) picks.clear() else picks.active = true }; Spacer(Modifier.width(9.dp)); RoundB(Icons.Rounded.MoreHoriz, "Options for liked songs", 48.dp, 23.dp, fill = p.text.copy(.09f)) { menu(options()) }; Spacer(Modifier.weight(1f)); if (l.size > 1) SongSort("liked", datedOrders, sort) }
                    else { Spacer(Modifier.weight(1f)); Stands { if (l.size > 8) RoundB(Icons.Rounded.Search, "Find in liked songs", 46.dp, 21.dp) { finding = !finding; find = "" }; RoundB(Icons.Rounded.Checklist, "Select songs", 46.dp, 22.dp) { if (picks.active) picks.clear() else picks.active = true } } } }
                if (l.size > 1 && !tv) SongSort("liked", datedOrders, sort, Modifier.padding(horizontal = side() - 10.dp))
                if (l.isNotEmpty()) TongueChips(l, tongue, Modifier.padding(top = 4.dp, bottom = Air.head)) { tongue = it }
                if (finding && l.isNotEmpty()) Field(find, "Find", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { find = it }
                before?.let { b -> Notice("${songCount(gone)} unliked", null, "Undo", { app.library.relike(b); before = null }, "OK") { before = null } }
            } }
            items(shown.size, { "liked:" + shown[it].id }) { i -> val t = shown[i]
                QuietRow(t, picked = if (picks.active) t.id in picks.chosen else null, hold = { if (tv) menu(Menu.ForSong(t)) else { picks.active = true; picks.chosen[t.id] = t } }, end = if (tv) null else ({ RoundB(Icons.Rounded.MoreHoriz, "More for ${t.title}", 44.dp, 23.dp, p.soft) { menu(Menu.ForSong(t)) } })) { if (picks.active) picks.toggle(t) else app.player.play(shown, i, name) } }
            if (l.isEmpty()) item { Sorry("Touch the heart on a song you love, and it waits for you here", Icons.Rounded.FavoriteBorder, FIND) { app.nav.spot = true } } else if (shown.isEmpty()) item { Sorry("No matching songs", Icons.Rounded.SearchOff, null) }
        }
        if (picks.active) SongPicksBar(picks, shown, name, null, Deed(Icons.Rounded.FavoriteBorder, "Unlike") { unlike(picks.chosen.keys.toHashSet()) })
    }
}
