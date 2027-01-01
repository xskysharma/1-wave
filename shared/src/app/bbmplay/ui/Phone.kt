package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.audio.After
import app.bbmplay.data.*
import app.bbmplay.data.Card
import kotlinx.coroutines.*

/** Home and Explore as they stand under a hand: phones, upright, sideways or unfolded, and tablets. Televisions and computers have a layout of their own. */
@Composable internal fun phoneLook() = LocalForm.current == Form.Phone

/** Starts an album or a playlist without opening it first. */
private suspend fun playCard(app: Bbm, c: Card) {
    try {
        val songs = withContext(Dispatchers.Default) { openCard(app, c) }
        app.playAll(c.title, songs.tracks, songs.next)
    } catch (e: CancellationException) { throw e } catch (_: Exception) { app.say("That didn't load") }
}

/** Play, in the accent. The field that answers is never smaller than a finger. */
@Composable private fun PlayDisc(c: Card, size: Dp, modifier: Modifier = Modifier, /** It lies on the dark foot of a picture. */ dark: Boolean = false) {
    val app = LocalApp.current; val p = paint.let { if (dark && contrast(it.fill, Color(0xFF26262A)) < 2f) it.copy(fill = Color.White, onFill = Color.Black) else it }; val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }
    Box(modifier.size(size.coerceAtLeast(48.dp)).tap(CircleShape, sink = 0.88f, label = "Play ${c.title}") { if (!busy) { busy = true; scope.launch { try { playCard(app, c) } finally { busy = false } } } }, contentAlignment = Alignment.Center) {
        val soft = softKeys(); val g = rememberGlow(); val ink = if (soft) g.ink else p.onFill
        Box(Modifier.size(size).then(if (soft) Modifier.glowing(g) else Modifier.background(p.fill, CircleShape).border(1.dp, p.onFill.copy(.45f), CircleShape)), contentAlignment = Alignment.Center) {
            if (busy) LoadMark(size * 0.42f, ink) else Ic(Icons.Rounded.PlayArrow, size * 0.54f, ink)
        }
    }
}

@Composable internal fun PhoneGreeting(updates: @Composable () -> Unit) {
    val app = LocalApp.current; val day = daytime()
    Column(Modifier.fillMaxWidth().padding(horizontal = side())) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Crest(tall = 40.dp); Spacer(Modifier.weight(1f)); Stands { updates(); NumbersB() }; GearB()
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            T(day.words, if (LocalLow.current) Type.title.copy(fontSize = 24.sp) else Type.title, Modifier.weight(1f, false).semantics { heading() })
            Spacer(Modifier.width(12.dp)); Smiley(if (LocalLow.current) 46.dp else 58.dp, day = day)
        }
    }
}

/** The name of a section and, where there is more of it, an arrow: it leads there, or opens the rest right here ([open] says whether it is). */
@Composable internal fun PhoneHeading(title: String, more: (() -> Unit)? = null, action: String = "See all", open: Boolean? = null) {
    Row(Modifier.fillMaxWidth().padding(start = side(), end = side() - 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, Type.head.copy(fontSize = 22.sp, lineHeight = 28.sp), Modifier.weight(1f).semantics { heading() }, lines = 2)
        if (more != null) { val sign = when (open) { null -> Icons.AutoMirrored.Rounded.KeyboardArrowRight; true -> Icons.Rounded.KeyboardArrowUp; false -> Icons.Rounded.KeyboardArrowDown }; val says = (if (open == true) "Show less" else action) + ", " + title
            Box(Modifier.heightIn(min = 48.dp).tap(RoundedCornerShape(16.dp), label = says, onClick = more).semantics { contentDescription = says }.widthIn(min = 48.dp), contentAlignment = Alignment.CenterEnd) { Ic(sign, 26.dp, paint.text, Modifier.padding(end = 6.dp)) } }
    }
}

/** As many things as stand side by side, each at least [least] wide and never fewer than [few] across. Nothing here moves sideways: a hand that sweeps over it turns the section. [open] shows all of them, row below row. */
@Composable internal fun Still(count: Int, least: Dp, few: Int, open: Boolean, gap: Dp = 14.dp, edge: Dp = side(), /** Rows while it is closed. */ rows: Int = 1, seam: Dp = 18.dp, tile: @Composable (Int, Dp) -> Unit) = Room { room ->
    val n = across(room, least, few, gap, edge); val w = (room - edge * 2 - gap * (n - 1)) / n
    Column(Modifier.fillMaxWidth().padding(horizontal = edge), verticalArrangement = Arrangement.spacedBy(seam)) {
        for (r in 0 until ((count + n - 1) / n).coerceAtMost(if (open) Int.MAX_VALUE else rows)) Row(horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * n until minOf((r + 1) * n, count)) key(i) { tile(i, w) } }
    } }
private fun across(room: Dp, least: Dp, few: Int, gap: Dp, edge: Dp) = ((room - edge * 2 + gap) / (least + gap)).toInt().coerceAtLeast(few)
private val CoverLeast = 104.dp

/** A heading and what stands below it, as much as fits in [rows] lines; the arrow opens the rest. What is [chosen] is never hidden. */
@Composable internal fun PhoneRow(title: String, count: Int, least: Dp, few: Int, rows: Int = 1, chosen: Int = -1, tile: @Composable (Int, Dp) -> Unit) = Room { room ->
    val fits = across(room, least, few, 14.dp, side()) * rows; var open by rememberSaveable { mutableStateOf(chosen >= fits) }
    Column(Modifier.fillMaxWidth()) { PhoneHeading(title, if (count > fits) ({ open = !open }) else null, "Show all", open); Still(count, least, few, open, rows = rows, tile = tile) } }
/** The same without a heading: a key below it opens the rest. */
@Composable internal fun PhoneGrid(count: Int, least: Dp, few: Int, modifier: Modifier = Modifier, rows: Int = 1, chosen: Int = -1, gap: Dp = 14.dp, edge: Dp = side(), tile: @Composable (Int, Dp) -> Unit) = Room { room ->
    val fits = across(room, least, few, gap, edge) * rows; var open by rememberSaveable { mutableStateOf(chosen >= fits) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Still(count, least, few, open, gap, edge, rows, gap, tile); if (count > fits) Pill(if (open) "Show less" else "Show all", if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, modifier = Modifier.padding(top = 14.dp)) { open = !open } } }

/** Keys side by side, in as many lines as [lines] allows. Those that find no room wait behind [more]; the [chosen] one always shows. */
@Composable internal fun FitLine(count: Int, chosen: Int, lines: Int, modifier: Modifier = Modifier, pad: Dp = side(), more: @Composable () -> Unit = {}, item: @Composable (Int) -> Unit) =
    androidx.compose.ui.layout.Layout({ for (i in 0 until count) key(i) { Box { item(i) } }; Box { more() } }, modifier.fillMaxWidth().padding(horizontal = pad).focusGroup()) { parts, room ->
        val gap = 10.dp.roundToPx(); val l = parts.map { it.measure(Constraints(maxWidth = room.maxWidth)) }; val tall = l.maxOf { it.height }
        /** Where each of them would stand, or null if that takes too many lines. */
        fun lay(s: List<Int>): List<IntOffset>? { var x = 0; var y = 0; return s.map { i -> if (x > 0 && x + l[i].width > room.maxWidth) { x = 0; y++ }; if (y >= lines) return null; IntOffset(x, y * (tall + gap)).also { x += l[i].width + gap } } }
        val all = (0 until count).toList(); var show = all; var at = lay(all); var n = count
        while (at == null && n-- > 0) { show = (if (chosen in n until count) listOf(chosen) + all.take((n - 1).coerceAtLeast(0)) else all.take(n)) + count; at = lay(show) }
        layout(room.maxWidth, (at?.maxOfOrNull { it.y } ?: 0) + tall) { at?.forEachIndexed { k, o -> l[show[k]].placeRelative(o) } }
    }

/** The moods that fit in one line, the chosen one always among them, and a key that shows them all. */
@Composable internal fun PhoneMoodLine(moods: List<Mood>, chosen: Int, pick: (Int?) -> Unit) { val menu = LocalMenu.current
    FitLine(moods.size, chosen, 1, more = { Chip("More", false) { menu(Menu.Pick("What are you in the mood for?", listOf("Everything") + moods.map { it.title }, chosen + 1) { pick((it - 1).takeIf { i -> i >= 0 }) }) } }) { i -> Chip(moods[i].title, i == chosen) { pick(if (i == chosen) null else i) } } }
/** Keys in one line that scrolls; under a hand they take as many lines as they need instead. */
@OptIn(ExperimentalLayoutApi::class) @Composable internal fun Wrap(modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    if (LocalForm.current == Form.Phone) FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically) { content() }
    else Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(gap), Alignment.CenterVertically) { content() } }

@Composable internal fun shelfMore(s: Shelf): (() -> Unit)? { val nav = LocalApp.current.nav
    return s.more?.let { m -> { nav.go(if (m.browse.startsWith("UC")) Page.ArtistPage(m.browse, s.title) else if (m.browse.startsWith("VL")) Page.Opened(Card(Kind.Playlist, m.browse, s.title, params = m.params)) else Page.Listing(s.title, m)) } } }

/** A large picture with its name on its foot. */
@Composable private fun BigCard(c: Card, w: Dp) { val app = LocalApp.current; val menu = LocalMenu.current; val shape = RoundedCornerShape(24.dp)
    Box(Modifier.size(w).raisedCard(shape).tap(shape, sink = 0.98f, hold = { menu(Menu.ForCard(c)) }, label = "Open ${c.title}") { app.open(c) }) {
        // As square as the pictures are: nothing in them is cut, neither a headline nor the round badge of a ready-made list.
        Art(c.art, Modifier.fillMaxSize(), shape, 720, icon(c.kind)); CoverVeil(c.art, shape, 0.50f)
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 13.dp, end = 7.dp, bottom = 9.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(end = 4.dp, bottom = 3.dp)) { T(c.title, Type.item.copy(fontSize = 15.5.sp, lineHeight = 19.sp), color = Color.White, lines = 2); T(c.subtitle.ifBlank { c.kind.name }, Type.small.copy(fontSize = 12.5.sp), Modifier.padding(top = 2.dp), Color.White.copy(.90f)) }
            PlayDisc(c, 38.dp, dark = true)
        }
    }
}

/** A sign in a soft field of the accent. */
@Composable private fun Sign(i: ImageVector, size: Dp = 42.dp) { val p = paint; Box(Modifier.size(size).background(p.lit, CircleShape), contentAlignment = Alignment.Center) { Ic(i, size * 0.52f, readable(p.accent, p.lit, 3.5f)) } }

/** What is one's own: each with its sign, the newest picture in it and how much there is. */
@Composable internal fun PhoneQuick(d: LibraryData) {
    val app = LocalApp.current; val shape = RoundedCornerShape(24.dp); val low = LocalLow.current
    class Own(val name: String, val icon: ImageVector, val page: String, val count: Int, val art: String?)
    val downloaded = remember(d.downloads) { d.downloads.values.maxByOrNull { it.at }?.track?.art }
    Room { room -> val tight = room < 370.dp
        Row(Modifier.padding(horizontal = side()).widthIn(max = 840.dp).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(if (tight) 10.dp else 14.dp)) {
            for (o in listOf(Own("Liked", Icons.Rounded.Favorite, "liked", d.liked.size, d.liked.firstOrNull()?.art), Own("Queued", Icons.AutoMirrored.Rounded.QueueMusic, "queued", d.queuedSongs.size, d.queuedSongs.firstOrNull()?.art), Own("Downloads", Icons.Rounded.DownloadDone, "downloads", d.downloads.size, downloaded)))
                Column(Modifier.weight(1f).fillMaxHeight().raisedCard(shape).tap(shape, label = "${o.name} songs, ${o.count}") { app.nav.go(Page.Mine2(o.page)) }.padding(horizontal = if (tight) 9.dp else 11.dp, vertical = if (low) 10.dp else 13.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Sign(o.icon, 36.dp); Spacer(Modifier.weight(1f)); if (o.art != null) Art(o.art, Modifier.size(if (tight) 34.dp else 36.dp), RoundedCornerShape(11.dp), 160) }
                    T(o.name, Type.item.copy(fontSize = 14.5.sp), Modifier.padding(top = if (low) 7.dp else 12.dp))
                    T(if (o.count == 0) if (tight) "No songs" else "No songs yet" else if (o.count == 1) "1 song" else "${o.count} songs", Type.small.copy(fontSize = 12.5.sp), Modifier.padding(top = 1.dp), color = paint.soft)
                }
        }
    }
}

private val TileShape = RoundedCornerShape(20.dp)
/** A picture and its name below it: nothing lies on the picture. A longer press offers all the rest, playing it at once too. */
@Composable private fun QuietTile(w: Dp, title: String, sub: String?, open: String, hold: () -> Unit, go: () -> Unit, picture: @Composable (Dp) -> Unit) {
    Column(Modifier.width(w).tap(TileShape, sink = 0.97f, label = open, hold = hold, onClick = go)) { picture(w)
        T(title, Type.item.copy(fontSize = 14.sp, lineHeight = 18.sp), Modifier.padding(top = 9.dp), lines = 2); if (!sub.isNullOrBlank()) T(sub, Type.small.copy(fontSize = 12.5.sp), Modifier.padding(top = 1.dp), color = paint.soft) } }
@Composable private fun CardTile(c: Card, w: Dp) { val app = LocalApp.current; val menu = LocalMenu.current
    // The singer of an album is told, all else speaks for itself.
    val by = if (c.kind == Kind.Album) c.subtitle.split(" • ").lastOrNull { x -> x.any { !it.isDigit() } } else null
    QuietTile(w, c.title, by, "Open ${c.title}", { menu(Menu.ForCard(c)) }, { app.open(c) }) { Art(c.art, Modifier.size(w), TileShape, 480, icon(c.kind)) } }

/** The lists one has made and those one keeps. The arrow leads to all of them. */
@Composable internal fun PhonePlaylists(own: List<Playlist>, kept: List<Card>) {
    val app = LocalApp.current; val menu = LocalMenu.current
    Column { PhoneHeading("Your playlists", { app.nav.go(Page.Mine) })
        Still(own.size + kept.size, CoverLeast, 3, false) { i, w ->
            if (i < own.size) { val l = own[i]; QuietTile(w, l.name, null, "Open ${l.name}", { menu(listMenu(app, l.name, l.tracks, l, menu)) }, { app.nav.go(Page.OwnList(l.id)) }) { Cover(l, w, TileShape) } }
            else CardTile(kept[i - own.size], w) }
    }
}

@Composable internal fun PhoneRecents(recent: List<Track>) {
    val app = LocalApp.current; val menu = LocalMenu.current; var open by rememberSaveable { mutableStateOf(false) }
    // The song in the player is on the page and in the bar already; it is not shown a third time.
    val q by app.player.queue.collectAsState(); val now = q.current?.id ?: recent.firstOrNull()?.id
    val picks = remember(recent, now) { recent.filter { it.id != now }.distinctBy { it.id }.take(18) }; if (picks.isEmpty()) return
    Room { room -> val more = picks.size > across(room, CoverLeast, 3, 14.dp, side())
        Column { PhoneHeading("Recently played", if (more) ({ open = !open }) else null, "Show all", open)
            Still(picks.size, CoverLeast, 3, open) { i, w -> val t = picks[i]
                QuietTile(w, t.title, t.artist, "Play ${t.title}", { menu(Menu.ForSong(t)) }, { app.player.play(picks, i, "Play it again") }) { Art(t.art, Modifier.size(w), TileShape, 480) } }
        } }
}

@Composable internal fun PhoneArtists(artists: List<Card>, fresh: Boolean, edit: () -> Unit, circle: @Composable (Card, Dp) -> Unit) {
    if (artists.isEmpty()) { val shape = RoundedCornerShape(26.dp)
        Row(Modifier.padding(horizontal = side()).fillMaxWidth().raisedCard(shape).tap(shape, sink = 0.985f, label = "Pick artists", onClick = edit).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Sign(Icons.Rounded.Person, 48.dp); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { T("Make it yours", Type.item); T("Pick the artists you love", Type.small, color = paint.soft, lines = 2) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 24.dp, paint.soft) }
        return }
    var open by rememberSaveable { mutableStateOf(false) }
    Column { if (fresh) PhoneHeading("Top artists", edit, "Pick artists") else PhoneHeading("Your artists", { open = !open }, "Show all and edit", open)
        // The field that answers is a little wider than the picture, so the first picture still stands in line with the heading.
        Still(artists.size, 92.dp, 4, open && !fresh, 0.dp, side() - 8.dp) { i, w -> circle(artists[i], w - 16.dp) }
        if (open && !fresh) Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) { Pill("Edit artists", Icons.Rounded.Edit, onClick = edit) } }
}

/** A shelf: songs as soft rows, four of them; singers round; albums and lists as covers in one line, or [big] with their names on them. The arrow leads to all of it. */
@Composable internal fun PhoneShelf(s: Shelf, big: Boolean = false, more: (() -> Unit)? = null) {
    val app = LocalApp.current; if (s.entries.isEmpty()) return
    val songs = remember(s.entries) { s.entries.filterIsInstance<Song>() }; var open by rememberSaveable(s.title) { mutableStateOf(false) }; val away = more ?: shelfMore(s)
    val list = songs.size > s.entries.size / 2 && songs.size > 3 && (songs.size >= 24 || songs.none { it.track.video && it.track.art.orEmpty().contains("ytimg") })
    val faces = s.entries.all { it is Tile && it.card.kind == Kind.Artist }; val least = if (list) 320.dp else if (big || songs.isNotEmpty()) 146.dp else if (faces) 84.dp else CoverLeast; val few = if (list) 1 else if (big || songs.isNotEmpty()) 2 else 3; val rows = if (list) 4 else 1
    Room { room -> val gap = if (list) 12.dp else 14.dp; val edge = if (list) side() - 6.dp else side(); val n = across(room, least, few, gap, edge); val rest = s.entries.size > n * rows
        Column(Modifier.fillMaxWidth()) {
            if (away != null) PhoneHeading(s.title, away) else PhoneHeading(s.title, if (rest) ({ open = !open }) else null, "Show all", open)
            if (list) { val tracks = remember(songs) { songs.map { it.track } }; val deep = if (open) (songs.size + n - 1) / n else rows
                // Read downwards, column beside column.
                Row(Modifier.fillMaxWidth().padding(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(gap)) { for (c in 0 until n) Column(Modifier.weight(1f)) {
                    for (i in c * deep until minOf((c + 1) * deep, songs.size)) key(i) { SongRow(tracks[i], number = songs[i].rank, pad = 6.dp, card = true) { app.player.play(tracks, i, s.title, after = After.Similar) } } } } }
            else Still(s.entries.size, least, few, open && away == null, gap, edge) { i, w -> when (val e = s.entries[i]) {
                is Song -> VideoTile(e.track, if (e.track.video) w else w * 1.35f) { app.player.playSong(e.track, s.title) }
                is Tile -> if (e.card.kind == Kind.Artist) FaceTile(e.card, w) else if (big) BigCard(e.card, w) else CardTile(e.card, w)
            } }
        } }
}

/** The ways out of Explore. */
@Composable internal fun PhoneDoors() {
    val app = LocalApp.current; val shape = RoundedCornerShape(24.dp)
    val doors = listOf(Triple("New releases", Icons.Rounded.NewReleases, Page.Listing("New releases", More("FEmusic_new_releases_albums"))), Triple("Radio", Icons.Rounded.Radio, Page.RadioPage), Triple("Free FLAC music", Icons.Rounded.Stadium, Page.ConcertsPage), Triple("Studio", Icons.Rounded.Tune, Page.Studio))
    Room { room -> Column(Modifier.padding(horizontal = side()), verticalArrangement = Arrangement.spacedBy(10.dp)) { doors.chunked(if (room > 680.dp) 4 else 2).forEach { r -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { (name, icon, to) ->
        Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 68.dp).raisedCard(shape).tap(shape, label = name) { app.nav.go(to) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Sign(icon); T(name, Type.item.copy(fontSize = 15.sp), Modifier.padding(start = 11.dp), lines = 2) } } } } } }
}

/** Moods and genres, each on its own colour. */
@Composable internal fun PhoneMoods(l: List<Mood>) {
    val app = LocalApp.current; val p = paint; val shape = RoundedCornerShape(20.dp)
    Room { room -> val n = ((room - side() * 2) / 160.dp).toInt().coerceIn(2, 4); Column(Modifier.padding(horizontal = side()), verticalArrangement = Arrangement.spacedBy(10.dp)) { l.chunked(n).forEach { r -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        r.forEach { m -> val (a, b) = moodGround(Color(m.color).copy(alpha = 1f), p.dark)
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 64.dp).tap(shape, label = m.title) { app.nav.go(Page.Listing(m.title, More(m.browse, m.params))) }.clip(shape).background(Brush.linearGradient(listOf(a, b))).padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) { T(m.title, Type.item.copy(fontSize = 15.5.sp), color = p.text, lines = 2) } }
        repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
}
/** A mood's colour, deep enough for white words at night and pale enough for dark ones by day. */
internal fun moodGround(c: Color, dark: Boolean): Pair<Color, Color> = if (dark) calm(lerp(c, Color.Black, .30f), .13f).let { it to lerp(it, Color.Black, .35f) } else lerp(c, Color.White, .62f) to lerp(c, Color.White, .80f)

/** The accents by name, and the chosen one at work. */
@Composable internal fun AccentPicker(look: Look, saved: Long?, pick: (Long?) -> Unit) {
    val base = paint; val tv = LocalForm.current == Form.Tv; val chosen = if (saved == MONO) null else accentOf(saved) ?: Signature; val now = remember(look, base.dark, saved) { themePaint(look, base.dark, tv, saved) }
    Column(Modifier.padding(16.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(now.fill.copy(if (base.dark) .20f else .11f)).padding(14.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(now.fill, CircleShape), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.PlayArrow, 26.dp, now.onFill) }
            Column(Modifier.weight(1f).padding(start = 14.dp)) { T(chosen?.name ?: "Monochrome", Type.item); Row(Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(base.text.copy(.14f))) { Box(Modifier.fillMaxWidth(.6f).fillMaxHeight().background(now.accent, CircleShape)) } }
        }
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints { val all = listOf(Signature, null) + Accents; val n = if (maxWidth > 620.dp) 12 else if (maxWidth > 400.dp) 6 else 4
            Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) { all.chunked(n).forEach { r -> Row(Modifier.fillMaxWidth()) {
                r.forEach { a -> val on = a?.key == chosen?.key; val p = remember(look, base.dark, a) { themePaint(look, base.dark, tv, if (a == null) MONO else a.key.takeIf { a !== Signature }) }
                    Column(Modifier.weight(1f).tap(RoundedCornerShape(16.dp), role = Role.RadioButton, label = a?.name ?: "Monochrome") { pick(if (a == null) MONO else a.key.takeIf { a !== Signature }) }.semantics { selected = on }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(48.dp).border(2.5.dp, if (on) p.accent else Color.Transparent, CircleShape).padding(5.dp).background(if (a == null) Brush.linearGradient(listOf(Color.White, Color.DarkGray, Color.Black)) else if (a === Signature) glowOf(Color(0xFFFF4A98), p.card).let { Brush.linearGradient(listOf(it.from, it.to)) } else SolidColor(p.fill), CircleShape).border(1.dp, base.edge, CircleShape), contentAlignment = Alignment.Center) { if (on) Ic(Icons.Rounded.Check, 20.dp, if (a == null) Color.White else p.onFill) }
                        T(a?.name ?: "Mono", Type.small.copy(fontSize = 12.5.sp), Modifier.padding(top = 4.dp), if (on) base.text else base.soft) } }
                repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
    }
}
