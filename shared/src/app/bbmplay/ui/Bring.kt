package app.bbmplay.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

/** One way in: what the service gives out by itself, in the order the user has to do it. */
private class Gate(val name: String, val icon: ImageVector, val about: String, val steps: List<String>, val page: Pair<String, String>? = null, val note: String? = null)
private val Gates = listOf(
    Gate("Spotify", Icons.Rounded.GraphicEq, "Playlists and liked songs, from your data file",
        listOf("On Spotify's privacy page, ask for your Account data.", "Spotify sends an email with a ZIP file, usually within a few days.", "Choose that ZIP here. It does not have to be unpacked."),
        "Spotify's privacy page" to "https://www.spotify.com/account/privacy/", "Spotify doesn't allow other apps to read its links."),
    Gate("Apple Music", Icons.Rounded.MusicNote, "Playlists and favourites, from the Music app or Apple",
        listOf("On a Mac: in Music, choose File, Library, Export Library or Export Playlist, and XML.", "Without a Mac: ask Apple for a copy of your data and tick Apple Media Services.", "Choose the XML file or the ZIP here."),
        "Apple's data page" to "https://privacy.apple.com/", "Apple doesn't allow other apps to read its links."),
    Gate("YouTube Music", Icons.Rounded.PlayArrow, "Any public playlist by link, the rest from Google Takeout",
        listOf("For a public or unlisted playlist, paste its link above. Every song keeps its exact version.", "For private playlists and your library, open Google Takeout and select only YouTube and YouTube Music.", "Choose the ZIP that Google sends you."),
        "Google Takeout" to "https://takeout.google.com/"),
    Gate("Deezer", Icons.Rounded.Speaker, "Complete public playlists, by link",
        listOf("In Deezer, make the playlist public and copy its link.", "Paste the link above.", "For your favourites, add them all to a playlist first and share that one."), note = "You can make the playlist private again afterwards."),
    Gate("Tidal", Icons.Rounded.LibraryMusic, "Public playlists, by link",
        listOf("In Tidal, make the playlist public and copy its link.", "Paste the link above.", "For your favourites, add them all to a playlist first and share that one."), note = "Tidal gives out no playlist file of its own, and may show only the first songs of a long list."),
    Gate("Another app or a list", Icons.AutoMirrored.Rounded.QueueMusic, "CSV, 1-wave, M3U or text files, JioSaavn and Gaana links",
        listOf("Choose a file with one song per line, or a table with titles and artists.", "Or paste lines such as Artist - Title above.")),
)

@Composable private fun Wide(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = side()).widthIn(max = 760.dp).fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Buttons(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun ImportView(link: String) {
    val app = LocalApp.current; val s by app.importer.state.collectAsState()
    var text by rememberSaveable { mutableStateOf(link) }; var flac by rememberSaveable { mutableStateOf(false) }; var way by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(link) { if (link.isEmpty()) app.importer.restore() else if (!app.importer.ask(link)) app.say("Finish the import that is open first") }
    when (s.at) {
        Bringing.Idle, Bringing.Reading -> Start(s, text, { text = it }, flac, { flac = !flac }, way) { way = if (way == it) -1 else it }
        Bringing.Choose -> Choose(s)
        Bringing.Saved -> Saved(s)
        else -> Review(s)
    }
}

@Composable private fun Start(s: ImportState, text: String, type: (String) -> Unit, flac: Boolean, turn: () -> Unit, way: Int, pick: (Int) -> Unit) {
    val app = LocalApp.current; val p = paint; val tv = LocalForm.current == Form.Tv
    fun file() = app.platform.pickFile { app.importer.file(it, flac) }
    Rows(contentPadding = pads()) {
        item { PageTop("Bring your music", sub = "Playlists and liked songs, no password") }
        item { Wide {
            if (s.at == Bringing.Reading) { Busy(); T(s.note.ifEmpty { "Reading the list" }, Type.item, color = p.soft); Pill("Stop", Icons.Rounded.Close) { app.importer.reset() } }
            else {
                if (tv) FromPhone()
                Field(text, "Paste a link or a list of songs", Modifier.fillMaxWidth(), Icons.Rounded.Link, lines = if (tv) 1 else 4, onDone = { if (text.isNotBlank()) app.importer.link(text, flac) }) { type(it) }
                Buttons { Pill("Read the list", Icons.Rounded.Link, true) { if (text.isBlank()) app.say("Paste a link or a list first") else app.importer.link(text, flac) }; Pill("Choose a file", Icons.Rounded.FileOpen) { file() } }
                if (s.note.isNotBlank()) T(s.note, Type.item, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, p.accent, 5)
            }
        } }
        if (s.at == Bringing.Idle) {
            item { Spacer(Modifier.height(14.dp)); Wide { Grouped(radius = 24.dp) { Gates.forEachIndexed { i, w -> Column {
                Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = 0.985f) { pick(i) }.semantics { stateDescription = if (way == i) "Open" else "Closed" }.padding(vertical = 14.dp, horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) { Lens(w.icon, 36.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(w.name, Type.item); T(w.about, Type.small, color = p.soft, lines = 2) }; Ic(Icons.Rounded.KeyboardArrowDown, 22.dp, p.faint, Modifier.rotate(if (way == i) 180f else 0f)) }
                AnimatedVisibility(way == i) { Column(Modifier.padding(start = 70.dp, end = 20.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    w.steps.forEachIndexed { n, t -> Row { T("${n + 1}", Type.item, Modifier.width(22.dp), p.accent); T(t, Type.body, Modifier.weight(1f), lines = 5) } }
                    if (w.note != null) T(w.note, Type.small, color = p.soft, lines = 4)
                    Buttons { if (w.page != null && !tv) Pill(w.page.first, Icons.AutoMirrored.Rounded.OpenInNew) { app.platform.open(w.page.second) }; if (w.page != null || i == Gates.lastIndex) Pill("Choose a file", Icons.Rounded.FileOpen) { file() } }
                } }
            } } } } }
            if (!tv) item { Spacer(Modifier.height(14.dp)); Wide { Grouped(radius = 24.dp) { Toggle("Only my own FLAC files", "Match against the music on this device and leave out everything else", flac, turn) } } }
            item { Wide { T("1-wave looks up each title and artist in YouTube Music. Nothing is downloaded from the service you come from.", Type.small, Modifier.padding(top = 14.dp), p.soft, 4) } }
        }
    }
}

/** On a television: a link or a file from the phone, for as long as this page is open. */
@Composable private fun FromPhone() {
    val app = LocalApp.current; val p = paint; val scope = rememberCoroutineScope(); var door by remember { mutableStateOf<Handoff?>(null) }
    DisposableEffect(Unit) {
        fun run(f: () -> Unit) { app.scope.launch { f() } }
        val h = Handoff(java.io.File(app.platform.cache, "handoff"), link = { t -> run { app.importer.link(t) } }, file = { f -> run { app.importer.file(f) } })
        val job = scope.launch { if (withContext(Dispatchers.IO) { h.open() }) door = h }
        onDispose { job.cancel(); h.close() }
    }
    val d = door ?: return
    Grouped(Modifier.focusable(), radius = 24.dp) { Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) { Lens(Icons.Rounded.Sensors, 44.dp); Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) {
        T("Send it from your phone", Type.item); T("On the same Wi-Fi, open this address in the phone's browser and enter the code", Type.small, color = p.soft, lines = 2)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { T(d.address.orEmpty(), Type.head); T(d.code.chunked(3).joinToString(" "), Type.head, color = p.accent) } } } }
}

@Composable private fun Choose(s: ImportState) {
    val app = LocalApp.current; val p = paint; val n = s.chosen.sumOf { it.rows.size }; val all = s.lists.all { it.on }
    Rows(contentPadding = pads()) {
        item { PageTop("Choose what to bring", sub = "${s.lists.size} lists found") }
        item { Wide { Buttons {
            Pill(if (n == 0) "Nothing chosen" else "Bring ${songCount(n)}", Icons.Rounded.Check, true) { if (n == 0) app.say("Choose at least one list") else app.importer.start() }
            Pill(if (all) "Choose none" else "Choose all", Icons.Rounded.Check) { app.importer.chooseAll(!all) }; Pill("Discard", Icons.Rounded.Close) { app.importer.reset() } } } }
        items(s.lists.size) { i -> val l = s.lists[i]; Box(Modifier.padding(horizontal = side() - 6.dp).widthIn(max = 772.dp)) { Toggle(l.name, songCount(l.rows.size) + (if (l.liked) ", goes to Liked songs" else "") + (l.notice?.let { ". $it" } ?: ""), l.on) { app.importer.choose(i, !l.on) } } }
    }
}

@Composable private fun Review(s: ImportState) {
    val app = LocalApp.current; val p = paint; val busy = s.at == Bringing.Matching; val lists = s.chosen
    val rows = remember(s.lists) { lists.flatMap { it.rows } }; val waiting = remember(rows) { rows.count { it.fit == Fit.Wait } }
    val groups = remember(rows) { listOf(Fit.Check, Fit.None, Fit.Sure).map { f -> rows.filter { it.fit == f } } }
    var tab by rememberSaveable { mutableIntStateOf(-1) }; val shown = if (tab >= 0) tab else groups.indexOfFirst { it.isNotEmpty() }.coerceAtLeast(0).let { if (busy) 2 else it }
    val library by app.library.data.collectAsState(); val again = remember(s.lists, library.playlists) { lists.filter { app.importer.before(it) != null } }; var copy by rememberSaveable { mutableStateOf(false) }
    val ready = remember(s.lists) { lists.sumOf { l -> l.rows.mapNotNullTo(HashSet()) { it.pick?.id }.size } }
    Rows(contentPadding = pads()) {
        item { PageTop(lists.singleOrNull()?.name ?: "${lists.size} lists", sub = lists.firstNotNullOfOrNull { it.notice }) }
        item { Wide {
            if (busy) {
                Filling((rows.size - waiting).toFloat() / rows.size.coerceAtLeast(1), "Finding your songs", Modifier.fillMaxWidth())
                T("${rows.size - waiting} of ${rows.size}. You can leave this page and keep listening.", Type.small, color = p.soft, lines = 2)
                Buttons { Pill("Pause", Icons.Rounded.Pause) { app.importer.pause() }; Pill("Discard", Icons.Rounded.Close) { app.importer.reset() } }
            } else {
                if (s.at == Bringing.Paused) {
                    T(listOf(s.note, "${songCount(waiting)} still to find.").filter { it.isNotEmpty() }.joinToString(" "), Type.item, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, p.accent, 4)
                    Buttons { Pill("Go on", Icons.Rounded.PlayArrow, true) { app.importer.start() }; if (ready > 0) Pill("Leave the rest out", Icons.Rounded.SkipNext) { app.importer.review() }; Pill("Discard", Icons.Rounded.Close) { app.importer.reset() } }
                } else {
                    if (lists.size == 1) { val i = s.lists.indexOf(lists[0]); if (!lists[0].liked) Field(lists[0].name, "Name of the playlist", Modifier.fillMaxWidth(), Icons.AutoMirrored.Rounded.QueueMusic) { app.importer.name(i, it) }
                        Grouped(radius = 24.dp) { Toggle("Put them into Liked songs", "Instead of a playlist of their own", lists[0].liked) { app.importer.liked(i, !lists[0].liked) } } }
                    if (again.isNotEmpty()) Grouped(radius = 24.dp) { Toggle("Make a separate copy", if (again.size == 1) "“${again[0].name}” was brought before. Otherwise only new songs are added to it" else "${again.size} lists were brought before. Otherwise only new songs are added to them", copy) { copy = !copy } }
                    Buttons { Pill(if (ready == 0) "Nothing to save" else "Save ${songCount(ready)}", Icons.Rounded.Check, true, true) { if (ready > 0) app.importer.save(copy) else app.say("No song was found yet") }; Pill("Discard", Icons.Rounded.Close, big = true) { app.importer.reset() } }
                }
            }
        } }
        item { Spacer(Modifier.height(10.dp)); Chips(listOf("To check ${groups[0].size}", "Not found ${groups[1].size}", "Found ${groups[2].size}"), shown) { tab = it } }
        if (!busy && shown == 0 && groups[0].isNotEmpty()) item { Wide { T("These may be another version. They are saved too, unless you change them or leave them out.", Type.small, Modifier.padding(top = 8.dp), p.soft, 3); Pill("All of these are right", Icons.Rounded.Check) { app.importer.settleAll() } } }
        if (groups[shown].isEmpty()) item { T(if (busy) "Songs appear here as they are found" else "Nothing here", Type.item, Modifier.padding(horizontal = side(), vertical = 24.dp), p.soft) }
        items(groups[shown].size) { i -> Line(groups[shown][i], !busy) }
    }
}

@Composable private fun Line(r: Brought, on: Boolean) {
    val app = LocalApp.current; val p = paint; val asked = listOf(r.want.title.ifBlank { "YouTube video ${r.want.video}" }, r.want.artist).filter { it.isNotBlank() }.joinToString(" • "); val t = r.pick
    fun open() { if (on) app.nav.go(Page.ImportSong(r.want)) else app.say("Pause first to change a song") }
    Row(Modifier.padding(horizontal = side() - 8.dp).widthIn(max = 776.dp).fillMaxWidth().tap(RoundedCornerShape(18.dp), sink = 0.985f, label = "Change", onClick = ::open).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(t?.art, Modifier.size(50.dp), RoundedCornerShape(12.dp), 200, if (t == null) Icons.Rounded.SearchOff else Icons.Rounded.MusicNote); Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) { T(t?.title ?: r.want.title.ifBlank { "YouTube video ${r.want.video}" }, Type.item); T((t?.artist ?: r.want.artist).ifBlank { "Unknown artist" }, Type.small, color = p.soft); if (r.fit == Fit.Check) T("Asked for: $asked", Type.small, color = p.faint, lines = 2) }
        if (r.fit == Fit.Check && on) RoundB(Icons.Rounded.Check, "This is right: ${t?.title}", 44.dp, 24.dp, p.accent) { app.importer.settle(r.want, t) }
        else Ic(if (t == null) Icons.Rounded.Search else Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint, Modifier.padding(horizontal = 10.dp))
    }
}

/** Another version, another song, or none: chosen by hand. */
@Composable
fun ImportSongView(want: Import.Wanted) {
    val app = LocalApp.current; val p = paint; val s by app.importer.state.collectAsState(); val row = remember(s, want) { s.lists.firstNotNullOfOrNull { l -> l.rows.firstOrNull { it.want == want } } }
    var text by rememberSaveable { mutableStateOf("${want.title} ${want.artist}".trim()) }; var found by remember { mutableStateOf<List<Track>?>(null) }; var note by remember { mutableStateOf("") }; var job by remember { mutableStateOf<Job?>(null) }; val scope = rememberCoroutineScope()
    fun look() { if (text.isBlank()) return; job?.cancel(); note = "Searching"; job = scope.launch { try {
        val l = withContext(Dispatchers.Default) { YtMusic.search(text, SearchKind.Songs).entries.filterIsInstance<Song>().map { it.track } }; found = l; note = if (l.isEmpty()) "Nothing was found" else "" } catch (e: CancellationException) { throw e } catch (e: Exception) { note = plain(e) } } }
    fun choose(t: Track?) { app.importer.settle(want, t); app.nav.back() }
    val shown = found ?: row?.let { (listOfNotNull(it.pick) + it.others).distinctBy { t -> t.id } }.orEmpty()
    Rows(contentPadding = pads()) {
        item { PageTop("Find the right song", sub = listOf(want.title, want.artist, want.album, if (want.seconds > 0) time(want.seconds * 1000L) else "").filter { it.isNotBlank() }.joinToString(" • ")) }
        item { Wide { Field(text, "Title and artist", Modifier.fillMaxWidth(), onDone = ::look) { text = it }; Buttons { Pill("Search", Icons.Rounded.Search, true) { look() }; Pill("Leave it out", Icons.Rounded.RemoveCircleOutline) { choose(null) } }; if (note.isNotEmpty()) T(note, Type.item, color = p.soft, lines = 3) } }
        items(shown, key = { it.id }) { t -> SongRow(t, trailing = { if (t.seconds > 0) T(time(t.seconds * 1000L), Type.small, color = p.faint); Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { if (t.id == row?.pick?.id) Ic(Icons.Rounded.Check, 22.dp, p.accent, label = "Chosen now") } }) { choose(t) } }
    }
}

@Composable private fun Saved(s: ImportState) {
    val app = LocalApp.current; val missing = remember(s) { s.chosen.flatMap { it.rows }.filter { it.pick == null } }; val likes = s.chosen.isNotEmpty() && s.chosen.all { it.liked }
    Rows(contentPadding = pads()) {
        item { PageTop("Your music is here", sub = "${songCount(s.added)} added" + (if (s.skipped > 0) ", ${s.skipped} were already there or repeated" else "") + if (missing.isNotEmpty()) ", ${missing.size} not found" else "") }
        item { Wide { Buttons {
            Pill(if (s.opened != null) "Open the playlist" else if (likes) "Open Liked songs" else "Open Library", Icons.AutoMirrored.Rounded.QueueMusic, true, true) { app.importer.reset(); app.nav.back(); app.nav.go(if (s.opened != null) Page.OwnList(s.opened) else if (likes) Page.Mine2("liked") else Page.Mine) }
            Pill("Bring more", Icons.Rounded.Add, big = true) { app.importer.reset() }
            if (missing.isNotEmpty() && LocalForm.current != Form.Tv) Pill("Save the missing ones as a list", Icons.Rounded.FileDownload, big = true) { app.platform.saveText("1-wave not found.csv", PlaylistFiles.csv(missing.map { PlaylistFiles.Item(it.want.title, it.want.artist, it.want.seconds, it.want.video) })) { if (it) app.say("Saved") } }
        } } }
        items(missing.size) { i -> Line(missing[i], false) }
    }
}
