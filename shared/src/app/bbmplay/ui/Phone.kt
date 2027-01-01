package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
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

/** Home and Explore as they stand on an upright phone. Tablets, televisions and computers have a layout of their own. */
@Composable internal fun phoneLook() = LocalForm.current == Form.Phone && !LocalWide.current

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

/** The name of a section and, where there is more of it, an arrow that leads there. */
@Composable internal fun PhoneHeading(title: String, more: (() -> Unit)? = null, action: String = "See all") {
    Row(Modifier.fillMaxWidth().padding(start = side(), end = side() - 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, Type.head.copy(fontSize = 22.sp, lineHeight = 28.sp), Modifier.weight(1f).semantics { heading() }, lines = 2)
        if (more != null) Box(Modifier.heightIn(min = 48.dp).tap(RoundedCornerShape(16.dp), label = "$action, $title", onClick = more).semantics { contentDescription = "$action, $title" }.widthIn(min = 48.dp), contentAlignment = Alignment.CenterEnd) { Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 26.dp, paint.text, Modifier.padding(end = 6.dp)) }
    }
}
@Composable internal fun shelfMore(s: Shelf): (() -> Unit)? { val nav = LocalApp.current.nav
    return s.more?.let { m -> { nav.go(if (m.browse.startsWith("UC")) Page.ArtistPage(m.browse, s.title) else if (m.browse.startsWith("VL")) Page.Opened(Card(Kind.Playlist, m.browse, s.title, params = m.params)) else Page.Listing(s.title, m)) } } }

/** What can stand as a large card: an album or a list with a picture. New things first, then what is kept. */
internal fun heroCards(shelves: List<Shelf>, saved: List<Card>, most: Int = 6): List<Card> = (shelves.asSequence().flatMap { it.entries.asSequence() }.filterIsInstance<Tile>().map { it.card } + saved.asSequence())
    .filter { (it.kind == Kind.Album || it.kind == Kind.Playlist) && !it.art.isNullOrBlank() }.distinctBy { it.id }.take(most).toList()

/** Large pictures that lead the page, one at a time with the next one looking in. */
@Composable internal fun PhoneHero(cards: List<Card>) {
    val app = LocalApp.current; val menu = LocalMenu.current; val low = LocalLow.current; val st = rememberLazyListState(); val shape = RoundedCornerShape(26.dp)
    Room { room -> val w = if (cards.size > 1) (room * 0.56f).coerceIn(200.dp, 280.dp) else (room - side() * 2).coerceAtMost(280.dp); /* As square as the pictures are: nothing in them is cut, neither a headline nor the round badge of a ready-made list. */ val h = if (low) 160.dp else w
        LazyRow(Modifier.grab(st, true, fling = rememberSnapFlingBehavior(st)), st, PaddingValues(horizontal = side(), vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), flingBehavior = rememberSnapFlingBehavior(st)) {
            items(cards.size, key = { cards[it].id }) { i -> val c = cards[i]
                Box(Modifier.size(w, h).raisedCard(shape).tap(shape, sink = 0.98f, hold = { menu(Menu.ForCard(c)) }, label = "Open ${c.title}") { app.open(c) }) {
                    // Where a low screen leaves no room for all of it, that badge goes first.
                    Art(c.art, Modifier.fillMaxSize(), shape, 960, icon(c.kind), if (low && c.kind == Kind.Playlist) Alignment.BottomCenter else Alignment.Center)
                    CoverVeil(c.art, shape, 0.50f)
                    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 15.dp, end = 11.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            T(c.title, Type.title.copy(fontSize = 19.sp, lineHeight = 23.sp, letterSpacing = (-0.4).sp), color = Color.White, lines = 2)
                            val sub = c.subtitle.ifBlank { c.kind.name }; T(sub, Type.small, Modifier.padding(top = 3.dp), Color.White.copy(.90f))
                        }
                        PlayDisc(c, 44.dp, dark = true)
                    }
                }
            }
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
                Column(Modifier.weight(1f).fillMaxHeight().raisedCard(shape, crisp = true).tap(shape, label = "${o.name} songs, ${o.count}") { app.nav.go(Page.Mine2(o.page)) }.padding(horizontal = if (tight) 9.dp else 11.dp, vertical = if (low) 10.dp else 13.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Sign(o.icon, 36.dp); Spacer(Modifier.weight(1f)); if (o.art != null) Art(o.art, Modifier.size(if (tight) 34.dp else 36.dp), RoundedCornerShape(11.dp), 160) }
                    T(o.name, Type.item.copy(fontSize = 14.5.sp), Modifier.padding(top = if (low) 7.dp else 12.dp))
                    T(if (o.count == 0) if (tight) "No songs" else "No songs yet" else if (o.count == 1) "1 song" else "${o.count} songs", Type.small.copy(fontSize = 12.5.sp), Modifier.padding(top = 1.dp), color = paint.soft)
                }
        }
    }
}

/** How wide a cover stands in a row of Home, and how round. */
@Composable private fun tileWide() = if (LocalLow.current) 112.dp else 138.dp
private val TileShape = RoundedCornerShape(22.dp)
/** A picture and its name below it: nothing lies on the picture. A longer press offers all the rest, playing it at once too. */
@Composable private fun QuietTile(title: String, sub: String?, open: String, hold: () -> Unit, go: () -> Unit, picture: @Composable (Dp) -> Unit) { val w = tileWide()
    Column(Modifier.width(w).tap(TileShape, sink = 0.97f, label = open, hold = hold, onClick = go)) { picture(w)
        T(title, Type.item.copy(fontSize = 14.5.sp), Modifier.padding(top = 9.dp)); if (!sub.isNullOrBlank()) T(sub, Type.small.copy(fontSize = 12.5.sp), color = paint.soft) } }
@Composable private fun CardTile(c: Card) { val app = LocalApp.current; val menu = LocalMenu.current
    // The singer of an album is told, all else speaks for itself.
    val by = if (c.kind == Kind.Album) c.subtitle.split(" • ").lastOrNull { x -> x.any { !it.isDigit() } } else null
    QuietTile(c.title, by, "Open ${c.title}", { menu(Menu.ForCard(c)) }, { app.open(c) }) { w -> Art(c.art, Modifier.size(w), TileShape, 480, icon(c.kind)) } }

/** The lists one has made and those one keeps. */
@Composable internal fun PhonePlaylists(own: List<Playlist>, kept: List<Card>) {
    val app = LocalApp.current; val menu = LocalMenu.current; val st = rememberLazyListState()
    Column { PhoneHeading("Your playlists", { app.nav.go(Page.Mine) })
        LazyRow(Modifier.grab(st, true), st, PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(own.size, key = { "own" + own[it].id }) { i -> val l = own[i]; QuietTile(l.name, null, "Open ${l.name}", { menu(listMenu(app, l.name, l.tracks, l, menu)) }, { app.nav.go(Page.OwnList(l.id)) }) { w -> Cover(l, w, TileShape) } }
            items(kept.size, key = { "kept" + kept[it].id }) { CardTile(kept[it]) }
        }
    }
}

@Composable internal fun PhoneRecents(recent: List<Track>) {
    val app = LocalApp.current; val menu = LocalMenu.current; val st = rememberLazyListState()
    // The song in the player is on the page and in the bar already; it is not shown a third time.
    val q by app.player.queue.collectAsState(); val now = q.current?.id ?: recent.firstOrNull()?.id
    val picks = remember(recent, now) { recent.filter { it.id != now }.distinctBy { it.id }.take(16) }; if (picks.isEmpty()) return
    Column { PhoneHeading("Recently played")
        LazyRow(Modifier.grab(st, true), st, PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(picks.size, key = { picks[it].id }) { i -> val t = picks[i]
                QuietTile(t.title, t.artist, "Play ${t.title}", { menu(Menu.ForSong(t)) }, { app.player.play(picks, i, "Play it again") }) { w -> Art(t.art, Modifier.size(w), TileShape, 480) }
            }
        }
    }
}

@Composable internal fun PhoneArtists(artists: List<Card>, fresh: Boolean, edit: () -> Unit, circle: @Composable (Card) -> Unit) {
    if (artists.isEmpty()) { val shape = RoundedCornerShape(26.dp)
        Row(Modifier.padding(horizontal = side()).fillMaxWidth().raisedCard(shape).tap(shape, sink = 0.985f, label = "Pick artists", onClick = edit).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Sign(Icons.Rounded.Person, 48.dp); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { T("Make it yours", Type.item); T("Pick the artists you love", Type.small, color = paint.soft, lines = 2) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 24.dp, paint.soft) }
        return }
    val st = rememberLazyListState()
    Column { PhoneHeading(if (fresh) "Top artists" else "Your artists", edit, if (fresh) "Pick artists" else "Edit")
        LazyRow(Modifier.grab(st, true), st, PaddingValues(horizontal = side() - 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { items(artists.size) { circle(artists[it]) } } }
}

/** A shelf: songs as soft rows, four to a hand's width; singers round; albums and lists as large covers. */
@Composable internal fun PhoneShelf(s: Shelf) {
    val app = LocalApp.current; val st = rememberLazyListState()
    val songs = remember(s.entries) { s.entries.filterIsInstance<Song>() }
    if (s.entries.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        PhoneHeading(s.title, shelfMore(s))
        if (songs.size > s.entries.size / 2 && songs.size > 3 && (songs.size >= 24 || songs.none { it.track.video && it.track.art.orEmpty().contains("ytimg") })) {
            val rows = 4; val tracks = remember(songs) { songs.map { it.track } }; val snap = rememberSnapFlingBehavior(st)
            Room { room -> val w = if (songs.size > rows) room - side() * 2 - 14.dp else room - side() * 2
                LazyRow(Modifier.grab(st, true, fling = snap), st, PaddingValues(start = side() - 6.dp, end = side() - 6.dp, bottom = 10.dp), flingBehavior = snap) { items((songs.size + rows - 1) / rows) { c -> Column(Modifier.width(w + 12.dp)) {
                    for (i in c * rows until minOf((c + 1) * rows, songs.size)) SongRow(tracks[i], number = songs[i].rank, pad = 6.dp, card = true) { app.player.play(tracks, i, s.title, after = After.Similar) } } } } }
        } else LazyRow(Modifier.grab(st, true), st, PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(s.entries.size) { i -> when (val e = s.entries[i]) {
                is Song -> VideoTile(e.track, 226.dp) { app.player.playSong(e.track, s.title) }
                is Tile -> if (e.card.kind == Kind.Artist) FaceTile(e.card, 116.dp) else CardTile(e.card)
            } }
        }
    }
}

/** The ways out of Explore. */
@Composable internal fun PhoneDoors() {
    val app = LocalApp.current; val shape = RoundedCornerShape(24.dp)
    val doors = listOf(Triple("New releases", Icons.Rounded.NewReleases, Page.Listing("New releases", More("FEmusic_new_releases_albums"))), Triple("Radio", Icons.Rounded.Radio, Page.RadioPage), Triple("Free FLAC music", Icons.Rounded.Stadium, Page.ConcertsPage), Triple("Studio", Icons.Rounded.Tune, Page.Studio))
    Column(Modifier.padding(horizontal = side()), verticalArrangement = Arrangement.spacedBy(10.dp)) { doors.chunked(2).forEach { r -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { (name, icon, to) ->
        Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 68.dp).raisedCard(shape).tap(shape, label = name) { app.nav.go(to) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Sign(icon); T(name, Type.item.copy(fontSize = 15.sp), Modifier.padding(start = 11.dp), lines = 2) } } } } }
}

/** Moods and genres, each on its own colour. */
@Composable internal fun PhoneMoods(l: List<Mood>) {
    val app = LocalApp.current; val p = paint; val shape = RoundedCornerShape(20.dp)
    Column(Modifier.padding(horizontal = side()), verticalArrangement = Arrangement.spacedBy(10.dp)) { l.chunked(2).forEach { r -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        r.forEach { m -> val (a, b) = moodGround(Color(m.color).copy(alpha = 1f), p.dark)
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 64.dp).tap(shape, label = m.title) { app.nav.go(Page.Listing(m.title, More(m.browse, m.params))) }.clip(shape).background(Brush.linearGradient(listOf(a, b))).padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) { T(m.title, Type.item.copy(fontSize = 15.5.sp), color = p.text, lines = 2) } }
        if (r.size == 1) Spacer(Modifier.weight(1f)) } } }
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
