package app.bbmplay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import app.bbmplay.data.*
import kotlinx.coroutines.delay

/** Whose it is and where it comes from, in one line. */
internal fun Rights.words(by: String = ""): String = listOfNotNull(by.takeIf { it.isNotBlank() }?.let { tr("By {0}", it) }, from.takeIf { it.isNotEmpty() }, if (save) null else tr("Only for listening")).joinToString(" • ")

/** The licence of what is shown. It leads to the page of the music, where its maker is named, and to the text of the licence. */
@Composable
fun RightsRow(r: Rights, modifier: Modifier = Modifier) { val app = LocalApp.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(r.licence, Icons.Rounded.Description, modifier = Modifier.weight(1f, false)) { (r.link ?: r.page)?.let(app.platform::open) }
        if (r.link != null && r.page != null) Pill(r.from.ifEmpty { tr("Source") }, Icons.Rounded.Language, modifier = Modifier.weight(1f, false)) { app.platform.open(r.page) }
    }
    if (!r.save) T(tr("Only for listening: downloads are not allowed"), Type.small, Modifier.padding(horizontal = side()), paint.soft, 2)
}

/** The three kinds of free music that arrive without loss. */
@Composable
internal fun FreeParts(part: Int, go: (Int) -> Unit) = Segments(listOf(tr("Concerts"), tr("Albums"), tr("Classical")), part, Modifier.padding(horizontal = side(), vertical = 8.dp).widthIn(max = 460.dp).fillMaxWidth(), onPick = go)

/** Albums from free labels, and recordings from Wikimedia Commons. Each shelf comes by itself: a source that is down takes nothing else along. */
@Composable
internal fun FreeMusicView(part: Int, go: (Int) -> Unit) {
    val app = LocalApp.current; val albums = part == 1; OnBack(true) { go(0) }
    var q by rememberSaveable(part) { mutableStateOf("") }; var ask by remember(part) { mutableStateOf(q.trim()) }; LaunchedEffect(part, q) { delay(500); ask = q.trim() }
    val source = if (albums) "The Internet Archive" else "Wikimedia Commons"
    // Commons asks its guests to be sparing: one list at a time, and only when somebody wants to see it.
    var pick by rememberSaveable { mutableIntStateOf(0) }
    val shelves: List<Loader<Shelf>> = key(part, if (ask.length > 2) ask else "", pick) {
        if (ask.length > 2) listOf(load("free:$part:$ask") { Shelf(tr("Found"), if (albums) FreeAlbums.search(ask) else Commons.find(ask).map { Song(it) }) })
        else if (albums) FreeAlbums.Pick.entries.map { p -> load("free:${p.name}") { FreeAlbums.shelf(p) } }
        else Commons.Pick.entries[pick].let { p -> listOf(load("commons:${p.name}", 24 * 60) { Shelf(tr(p.label), Commons.of(p).map { Song(it) }) }) }
    }
    val states = shelves.map { it.state.value }; val failed = states.filterIsInstance<Load.Failed>()
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(if (albums) Air.part else 0.dp)) {
        item {
            PageTop(if (albums) tr("Free albums") else tr("Free classical"))
            T(if (albums) tr("Whole albums in FLAC that their labels give away. Yours to keep, on the terms shown with each.") else tr("Recordings in FLAC that are free for everyone. The licence is in the menu of each."), Type.body, Modifier.padding(horizontal = side(), vertical = 4.dp).widthIn(max = 700.dp), paint.soft, 4)
            FreeParts(part, go)
            Field(q, if (albums) tr("Album, artist or style") else tr("Composer, work or instrument"), Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 8.dp)) { q = it }
            if (!albums && ask.length <= 2) Chips(Commons.Pick.entries.map { tr(it.label) }, pick) { pick = it }
        }
        if (failed.size == states.size) item { Sorry("$source: ${failed.first().why}") { shelves.forEach { it.again() } } }
        else if (states.none { it is Load.Done }) item { if (albums) Ghosts() else Busy() }
        else {
            states.forEach { s -> if (albums && s !is Load.Done && s !is Load.Failed) { item { Ghosts(1) }; return@forEach }; val shelf = (s as? Load.Done)?.v?.takeIf { it.entries.isNotEmpty() } ?: return@forEach
                if (albums) item { ShelfView(shelf) }
                else { val songs = shelf.entries.filterIsInstance<Song>().map { it.track }
                    items(songs.size) { i -> val t = songs[i]; SongRow(t, sub = listOfNotNull(t.artist.ifBlank { null }, t.rights?.licence).joinToString(" • ")) { app.player.play(songs, i, word("Free classical")) } } }
            }
            if (states.all { it is Load.Done && it.v.entries.isEmpty() }) item { Sorry(tr("Nothing found"), Icons.Rounded.MusicOff, null) }
            if (failed.isNotEmpty()) item { Row(Modifier.padding(horizontal = side(), vertical = 12.dp)) { Pill(tr("Load the rest"), Icons.Rounded.Refresh) { shelves.forEach { if (it.state.value is Load.Failed) it.again() } } } }
        }
    }
}
