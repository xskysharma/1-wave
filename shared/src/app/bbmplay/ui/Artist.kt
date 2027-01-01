package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.audio.After
import app.bbmplay.data.*
import app.bbmplay.data.Card
import kotlinx.coroutines.*

fun Nav.artist(a: Ref) = go(Page.ArtistPage(a.id.orEmpty(), a.name))

/** The people of a song: bold, standing out of the page, and each a way to all their music. As plates where there is room, as raised letters in lists. */
@Composable fun Names(t: Track, style: TextStyle = Type.small, modifier: Modifier = Modifier, plate: Boolean = false, color: Color = Color.Unspecified, after: String = "", most: Int = 3) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val tv = LocalForm.current == Form.Tv; val who = t.artists.filter { it.name.isNotBlank() }.take(most); val c = if (color != Color.Unspecified) color else p.name
    if (t.live || (who.isEmpty() && !(plate && !t.album?.id.isNullOrBlank()))) { T(listOf(t.artist, after).filter { it.isNotEmpty() }.joinToString(" • "), style, modifier, p.soft); return }
    if (plate) Row(modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        who.forEach { a -> Plate(a.name, style, Modifier.weight(1f, false)) { app.nav.artist(a) } }
        t.album?.takeIf { !it.id.isNullOrBlank() && it.name.isNotBlank() }?.let { a ->
            Plate(a.name, style, Modifier.weight(1f, false), label = tr("Open album {0}", a.name)) {
                val kind = if (t.source == Source.Archive) Kind.Concert else Kind.Album
                val id = if (t.source == Source.Server) "server:${a.id}" else a.id.orEmpty()
                app.nav.go(Page.Opened(Card(kind, id, a.name, art = t.art)))
            }
        }
    }
    // Read from the left: a name that has room stands whole, and only the last one is cut.
    else Row(modifier, verticalAlignment = Alignment.CenterVertically) { who.forEachIndexed { i, a -> if (i > 0) T(", ", style, color = p.faint)
            // In a list on a television the remote walks from song to song; the artist is in the song's menu there.
            Raised(a.name, style, c, Modifier.then(if (tv) Modifier else Modifier.tap(RoundedCornerShape(8.dp), sink = 0.93f, hold = a.id?.let { id -> { menu(Menu.ForCard(Card(Kind.Artist, id, a.name, word("Artist"), t.art))) } }, label = tr("All music by {0}", a.name)) { app.nav.artist(a) })) }
        if (after.isNotEmpty()) T(" • $after", style, color = p.soft) } }

/** The names of singers: plain, and a little stronger than the words around them. */
@Composable fun Raised(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) = Text3(text, style.copy(fontWeight = FontWeight.SemiBold, color = color), modifier)
@Composable private fun Text3(text: String, style: TextStyle, modifier: Modifier) = androidx.compose.foundation.text.BasicText(text, modifier, style = androidx.compose.material3.LocalTextStyle.current.merge(style), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)

/** The two colours of a plate, above and below: always dark under white words and light under dark ones, whatever the song or the accent brings. */
fun plate(p: app.bbmplay.ui.Paint): Pair<Color, Color> = if (p.dark) calm(lerp(Color(0xFF2A2B31), p.glow, 0.55f), 0.13f) to calm(lerp(Color(0xFF1B1C20), p.glow, 0.34f), 0.09f) else lerp(Color.White, p.glow, 0.08f) to lerp(Color.White, p.glow, 0.24f)
@Composable fun Plate(name: String, style: TextStyle, modifier: Modifier = Modifier, label: String = tr("All music by {0}", name), onClick: () -> Unit) { val p = paint; val sh = CircleShape; val (top, low) = plate(p)
    Row(modifier.padding(vertical = 3.dp).tap(sh, sink = 0.93f, grow = 1.03f, label = label, onClick = onClick).clip(sh).background(lerp(top, low, 0.5f)).border(1.dp, p.edge, sh).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Raised(name, style, p.text, Modifier.weight(1f, false)); Spacer(Modifier.width(2.dp)); Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 17.dp, p.soft) } }

/** A part of the page. It gathers every shelf that belongs to it. */
internal class Part(val name: String, val shelves: List<Shelf> = emptyList())
private fun year(c: Card) = Regex("\\b(19|20)\\d\\d\\b").find(c.subtitle)?.value?.toInt() ?: 0
private fun tiles(l: List<Shelf>) = l.flatMap { it.entries }.filterIsInstance<Tile>().map { it.card }.distinctBy { it.id }

/** Sorts an artist's shelves into parts, always in the same order. What fits nowhere is left for the overview alone. */
internal fun partsOf(a: Artist?, mine: Boolean): List<Part> = buildList { add(Part(word("Overview"))); if (a != null) {
    if (a.top.isNotEmpty()) add(Part(word("Songs")))
    // The first rule that fits takes the shelf: "Live albums" are albums, and "Playlists with live songs" are playlists.
    val rules = listOf<Pair<String, (Shelf) -> Boolean>>(
        tr("Similar") to { s -> s.entries.all { it is Tile && it.card.kind == Kind.Artist } },
        tr("Playlists") to { s -> s.entries.all { it is Tile && it.card.kind == Kind.Playlist } },
        tr("Singles") to { s -> singleNames.containsMatchIn(s.title) },
        tr("Albums") to { s -> albumNames.containsMatchIn(s.title) },
        tr("Live") to { s -> liveNames.containsMatchIn(s.title) && s.entries.any { it is Song } },
        tr("Videos") to { s -> videoNames.containsMatchIn(s.title) && s.entries.any { it is Song } })
    val sorted = a.shelves.filter { it.entries.isNotEmpty() }.groupBy { s -> rules.firstOrNull { it.second(s) }?.first }
    for (n in listOf(word("Albums"), word("Singles"), word("Videos"), word("Live"), word("Playlists"), word("Similar"))) sorted[n]?.let { add(Part(n, it)) } }
    if (mine) add(Part(word("Yours"))) }

/** YouTube Music names the rows of an artist in the language it is asked in. */
private val singleNames = Regex("single|\\bEPs?\\b|sencillo|सिंगल|أغان[ٍي] منفردة|أغنية منفردة|сингл|单曲|シングル|singel", RegexOption.IGNORE_CASE)
private val albumNames = Regex("album|álbum|एल्बम|ألبوم|альбом|专辑|アルバム", RegexOption.IGNORE_CASE)
private val liveNames = Regex("live|performance|en vivo|en directo|actuaci|ao vivo|apresenta|en concert|लाइव|مباشر|حي[ةّ]|выступлен|现场|ライブ|penampilan", RegexOption.IGNORE_CASE)
private val videoNames = Regex("video|vídeo|vidéo|वीडियो|फ़िल्म|فيديو|видео|клип|视频|動画|ビデオ", RegexOption.IGNORE_CASE)
/** What a part holds, in words. */
private fun count(n: Int, part: String) = when (part) { "Songs" -> songCount(n); "Albums" -> if (n == 1) tr("1 album") else tr("{0} albums", n); "Singles" -> if (n == 1) tr("1 single or EP") else tr("{0} singles and EPs", n); "Videos" -> if (n == 1) tr("1 video") else tr("{0} videos", n); "Live" -> if (n == 1) tr("1 live recording") else tr("{0} live recordings", n); "Playlists" -> if (n == 1) tr("1 playlist") else tr("{0} playlists", n); "Similar" -> if (n == 1) tr("1 artist") else tr("{0} artists", n); else -> "$n" }

/** Fades a picture out into whatever lies behind the page: below, and where there is room for it also to the left. */
private fun Modifier.melt(left: Boolean) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Black, 0.54f to Color.Black, 0.78f to Color.Black.copy(if (left) 0.62f else 0.24f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    if (left) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.18f to Color.Black.copy(0.16f), 0.52f to Color.Black, 1f to Color.Black), blendMode = BlendMode.DstIn) }

/** The parts side by side. The chosen one is lit and always in sight. */
@Composable private fun Tabs(parts: List<Part>, at: Int, pick: (Int) -> Unit) { val p = paint; val st = rememberLazyListState(); val tv = LocalForm.current == Form.Tv
    LaunchedEffect(at, parts.size) { val l = st.layoutInfo; val x = l.visibleItemsInfo.firstOrNull { it.index == at }; if (x == null) st.animateScrollToItem(at) else st.animateScrollBy(x.offset + x.size / 2f - (l.viewportEndOffset + l.viewportStartOffset) / 2f) }
    LazyRow((if (tv) Modifier.focusRestorer() else Modifier.focusGroup()).fillMaxWidth().grab(st, true).semantics { selectableGroup() }, st, PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(4.dp)) { items(parts.size, key = { parts[it].name }) { i -> val on = i == at; val g = if (on && softKeys()) rememberGlow(true) else null; val c by animateColorAsState(if (on) p.fill else Color.Transparent, label = "tab")
        Box(Modifier.height(44.dp).tap(CircleShape, role = Role.Tab) { pick(i) }.semantics { selected = on }.padding(vertical = 3.dp).then(if (g != null) Modifier.glowing(g, true) else Modifier.clip(CircleShape).background(c)).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { T(tr(parts[i].name), Type.item.copy(fontSize = 15.sp), color = if (on) g?.ink ?: p.onFill else p.soft) } } } }

/** How much there is and in which order, on one line. */
@Composable private fun Count(text: String, orders: List<String> = emptyList(), order: Int = 0, onOrder: (Int) -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = side()).padding(top = 8.dp, bottom = 12.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) { T(text, Type.head, Modifier.weight(1f).semantics { heading() })
        if (orders.isNotEmpty()) SortKey(orders, order, onOrder = onOrder) } }

/** Finds every song of an artist and downloads them, once the listener has seen how many there are. */
internal fun allOf(app: Bbm, id: String, name: String, menu: (Menu?) -> Unit, known: Artist? = null) { app.say(tr("Looking for all songs…")); app.scope.launch {
    val l = try { withContext(Dispatchers.Default) { val a = known ?: YtMusic.artist(id); val m = a.allSongs; if (m == null) a.top else { val c = YtMusic.collection(Card(Kind.Playlist, m.browse, tr("{0}: all songs", name), params = m.params)); val all = c.tracks.toMutableList(); var n = c.next
        // What was found so far counts, even if the line breaks half way.
        while (n != null && all.size < 3000) { val (t, more) = try { YtMusic.collectionMore(n) } catch (e: CancellationException) { throw e } catch (_: Exception) { break }; if (t.isEmpty()) break; all += t; n = more }; all.ifEmpty { a.top } } } }
        catch (e: CancellationException) { throw e } catch (e: Exception) { app.say(plain(e)); return@launch }
    val new = l.distinctBy { it.id }.filter { !it.live && !app.downloads.has(it.id) }
    if (new.isEmpty()) app.say(if (l.isEmpty()) tr("No songs found") else tr("Already on this device")) else menu(Menu.Ask(tr("Download {0} by {1}?", songCount(new.size), name), if (new.size == l.distinctBy { it.id }.size) tr("They come one after the other, and you can go on listening.") else tr("The others are already on this device."), tr("Download")) { app.downloads.add(new); app.say(tr("Downloading {0}", songCount(new.size))) }) } }

/** Everything by one artist, in order: songs, albums, singles, videos, playlists, who is like them, and what the listener already has. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun ArtistView(page: Page.ArtistPage) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val tv = LocalForm.current == Form.Tv; val st = rememberLazyListState()
    // A name without an address (a file of one's own, a concert) is looked up first.
    val l = load("artist:${page.id.ifEmpty { page.name }}") { YtMusic.artist(page.id.ifEmpty { YtMusic.artistNamed(page.name) ?: throw java.io.IOException(tr("Only the songs on this device are known for this name")) }) }
    val s = l.state.value; val a = (s as? Load.Done)?.v; val id = a?.card?.id ?: page.id; val name = a?.card?.title ?: page.name; val art = a?.card?.art ?: page.art
    fun by(t: Track) = t.artists.any { it.id != null && it.id == id || it.name.equals(name, true) }
    val kept = remember(d.downloads, id, name) { d.downloads.values.map { it.track }.filter(::by) }; val liked = remember(d.liked, id, name) { d.liked.filter(::by) }; val files = remember(app.own, id, name) { app.own.orEmpty().filter(::by) }; val lists = remember(d.playlists, id, name) { d.playlists.flatMap { it.tracks }.filter(::by) }
    val mine = remember(kept, liked, files, lists) { (files + kept + liked + lists).distinctBy { it.id } }
    val parts = remember(a, mine.isEmpty()) { partsOf(a, mine.isNotEmpty()) }
    LaunchedEffect(a) { if (a != null) app.faces.keep(id, name, a.card.art) }
    var tab by rememberSaveable { mutableStateOf(page.part) }; val part = parts.firstOrNull { it.name == tab } ?: parts[0]; var sort by rememberSaveable(tab) { mutableIntStateOf(0) }; var q by rememberSaveable(tab) { mutableStateOf("") }; var full by remember { mutableStateOf(false) }; val sc = rememberCoroutineScope(); val menu = LocalMenu.current; val low = LocalLow.current && !tv
    // The complete lists are read when their part is opened.
    val more = a?.allSongs.takeIf { part.name == "Songs" }; val songs = more?.let { m -> load("songs:$id") { YtMusic.collection(Card(Kind.Playlist, m.browse, tr("{0}: all songs", name), art = art, params = m.params)) } }; val first = (songs?.state?.value as? Load.Done)?.v; val later = remember(first) { mutableStateListOf<Track>() }
    LaunchedEffect(first) { var n = first?.next; while (n != null && later.size < 3000) { val (t, m) = try { withContext(Dispatchers.Default) { YtMusic.collectionMore(n) } } catch (e: CancellationException) { throw e } catch (_: Exception) { break }; if (t.isEmpty()) break; later += t; n = m } }
    val shelf = part.shelves.singleOrNull(); val listed = shelf?.more?.let { m -> load("part:$id:${part.name}") { if (m.browse.startsWith("VL")) YtMusic.collection(Card(Kind.Playlist, m.browse, shelf.title, params = m.params)).tracks.map { Song(it) } else YtMusic.page(m).shelves.flatMap { it.entries } } }
    val entries = ((listed?.state?.value as? Load.Done)?.v?.takeIf { it.size >= (shelf?.entries?.size ?: 0) } ?: part.shelves.flatMap { it.entries }).distinctBy { it.key }
    OnBack(part.name != "Overview" && page.part == "Overview") { tab = word("Overview") }
    fun pick(n: String) { tab = n; sc.launch { if (st.firstVisibleItemIndex > 0) st.scrollToItem(1) } }
    val self = Card(Kind.Artist, id, name, word("Artist"), art)
    fun play() { val t = a?.top?.ifEmpty { null } ?: mine; if (t.isNotEmpty()) app.player.play(t, 0, name, station = a?.radio, after = After.Similar) else app.say(tr("Nothing to play here")) }
    fun shuffle() { if (a == null) return app.player.play(mine, 0, name, shuffle = true); app.scope.launch { val t = runCatching { YtMusic.radio(null, a.shuffle ?: a.radio).tracks }.getOrNull()?.ifEmpty { null } ?: a.top; if (t.isNotEmpty()) app.player.play(t, 0, name, station = a.radio, after = After.Similar) } }
    fun station() { app.scope.launch { runCatching { YtMusic.radio(null, a?.radio) }.onSuccess { r -> app.player.play(r.tracks, 0, "Station: $name", station = a?.radio, after = After.Station) }.onFailure { app.say(tr("That didn't load")) } } }
    fun others(all: Boolean) { val t = a?.top?.ifEmpty { null } ?: mine; menu(Menu.Quick(name, acts = buildList { if (all && a?.radio != null) add(QuickAct(Icons.Rounded.Sensors, tr("Start a station"), tr("Endless songs like these")) { station() }); if (t.isNotEmpty()) { add(QuickAct(Icons.AutoMirrored.Rounded.PlaylistPlay, tr("Play top songs next")) { app.player.playNext(t); app.say(tr("Plays next")) }); add(QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, tr("Add top songs to Queued songs")) { app.player.add(t); app.say(tr("Added to Queued songs")) }) }
        if (id.startsWith("UC")) add(QuickAct(Icons.Rounded.Download, tr("Download all songs")) { allOf(app, id, name, menu, a) })
        if (id.startsWith("UC") && !tv) add(QuickAct(Icons.Rounded.IosShare, tr("Share")) { app.platform.share(name, "$name\nhttps://music.youtube.com/channel/$id") }) })) }
    BoxWithConstraints { val wide = maxWidth > 760.dp; val h = if (low) 0.dp else if (tv) 280.dp else if (wide) 380.dp else (maxWidth * 0.98f).coerceAtMost(430.dp); val sd = side(); val gap = 16.dp; val n = ((maxWidth - sd * 2 + gap) / (tile() + gap)).toInt().coerceAtLeast(2); val w = (maxWidth - sd * 2 - gap * (n - 1)) / n; val vn = ((maxWidth - sd * 2 + gap) / ((if (wide) 260.dp else 154.dp) + gap)).toInt().coerceAtLeast(2); val vw = (maxWidth - sd * 2 - gap * (vn - 1)) / vn
        val fn = ((maxWidth - sd * 2 + gap) / ((if (wide) 140.dp else 100.dp) + gap)).toInt().coerceAtLeast(3); val fw = (maxWidth - sd * 2 - gap * (fn - 1)) / fn
        val high = with(LocalDensity.current) { (h - 130.dp).coerceAtLeast(1.dp).toPx() }; val bare by remember(high) { derivedStateOf { st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset < high } }; LaunchedEffect(bare) { app.nav.under = !bare }; DisposableEffect(bare) { app.nav.bare = bare; onDispose { app.nav.bare = false } }
        val follows = d.saved.any { it.id == id }; fun follow() { app.library.keep((a?.card ?: self).copy(id = id, title = name, kind = Kind.Artist, art = art, subtitle = word("Artist"))) }
        val tight = !wide && !tv && maxWidth < 430.dp; val ready = a != null || mine.isNotEmpty(); val ring = Modifier.border(1.dp, p.edge, CircleShape)
        /** Everything that can be done with the artist as a whole. On a phone Play lies at the thumb. */
        val keys = @Composable { m: Modifier -> if (ready) Row(m.focusGroup(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (wide || tv) { Pill(tr("Play"), Icons.Rounded.PlayArrow, true, true) { play() }; Pill(tr("Shuffle"), Icons.Rounded.Shuffle, big = true) { shuffle() } }
            // On a narrow phone the words give way before the buttons do, and the station is found under More.
            Row(if (wide || tv) Modifier else Modifier.weight(1f), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                if (a != null) Pill(if (follows) tr("Following") else tr("Follow"), if (tight) null else if (follows) Icons.Rounded.Check else Icons.Rounded.Add, big = true, modifier = Modifier.weight(1f, false)) { follow() }
                if (!wide && !tv) RoundB(Icons.Rounded.Shuffle, tr("Shuffle"), 48.dp, 22.dp, fill = p.high.part(0.9f), modifier = ring) { shuffle() }
                if (a?.radio != null && !tight) RoundB(Icons.Rounded.Sensors, tr("Station"), 48.dp, 22.dp, fill = p.high.part(0.9f), modifier = ring) { station() }
                RoundB(Icons.Rounded.MoreHoriz, tr("More for {0}", name), 48.dp, 22.dp, fill = p.high.part(0.9f), modifier = ring) { others(tight) } }
            if (!wide && !tv) RoundB(Icons.Rounded.PlayArrow, tr("Play {0}", name), 58.dp, 30.dp, p.onFill, p.fill) { play() } } }
        Rows(Modifier.fillMaxSize().sweep { w -> val i = parts.indexOf(part) + w; if (i in parts.indices) { pick(parts[i].name); true } else i < 0 && app.nav.back() }, st, PaddingValues(bottom = LocalFoot.current + 28.dp)) {
            // Where there is little height the singer is a round picture beside the name, and the music begins at once.
            if (low) item(key = "head") { Column(Modifier.fillMaxWidth().padding(horizontal = sd).padding(top = LocalHead.current + 10.dp, bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { if (!LocalWays.current) { RoundB(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"), 44.dp, 23.dp) { app.nav.back() }; Spacer(Modifier.width(8.dp)) }; Face(self, Modifier.size(84.dp), 400, 3.dp); Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) { T(name, Type.title.copy(fontSize = 26.sp, lineHeight = 30.sp), Modifier.semantics { heading() }, lines = 2); a?.listeners?.let { T(it, Type.small, color = p.soft) } }
                    if (wide) keys(Modifier.padding(start = 12.dp)) }
                if (!wide) keys(Modifier.fillMaxWidth().padding(top = 12.dp)) } }
            else item(key = "head") { Column { val large = wide || tv
                Box(Modifier.fillMaxWidth().height(h)) {
                    // On a phone a square around the face fills the width; where there is room the whole picture stands at the right and melts away towards the name.
                    Art(if (large) art else art?.let(YtMusic::face), Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(if (large) 0.85f else 1f).graphicsLayer { translationY = if (st.firstVisibleItemIndex == 0) st.firstVisibleItemScrollOffset * 0.35f else 0f }.melt(large), RectangleShape, 1440, Icons.Rounded.Person, BiasAlignment(0f, -0.55f), letters = letters(name))
                    if (!large) Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(0.40f), Color.Transparent))))
                    if (!tv && !LocalWays.current) RoundB(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"), 44.dp, 23.dp, if (large) p.text else Color.White, if (large) p.high.part(0.9f) else Color.Black.copy(0.38f), Modifier.padding(top = LocalHead.current + 10.dp, start = sd)) { app.nav.back() }
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = sd).padding(bottom = if (large) 14.dp else 4.dp)) { T(name, if (large) Type.hero.copy(fontSize = 52.sp, lineHeight = 56.sp) else Type.hero, Modifier.fillMaxWidth(if (large) 0.6f else 1f).semantics { heading() }, p.text, 2); a?.listeners?.let { Spacer(Modifier.height(4.dp)); T(it, Type.item, color = p.soft) }; if (large) keys(Modifier.padding(top = 20.dp)) } }
                if (!large) keys(Modifier.fillMaxWidth().padding(horizontal = sd).padding(top = 14.dp, bottom = 6.dp)) } }
            if (parts.size > 1) stickyHeader(key = "parts") { val top = LocalHead.current; val stuck by remember { derivedStateOf { st.firstVisibleItemIndex >= 1 } }
                // Below the clock and the search field once the picture has gone.
                Box(Modifier.fillMaxWidth().then(if (stuck) Modifier.background(Brush.verticalGradient(0f to p.ground, 0.86f to p.ground.copy(0.97f), 1f to Color.Transparent)).padding(top = top) else Modifier).padding(vertical = 8.dp)) { Tabs(parts, parts.indexOf(part)) { pick(parts[it].name) } } }
            when (part.name) {
                "Songs" -> { val all = ((first?.tracks?.ifEmpty { null } ?: a!!.top) + later).distinctBy { it.id }; val shown = all.filter { q.isBlank() || it.title.contains(q, true) || it.album?.name.orEmpty().contains(q, true) }.let { x -> when (sort) { 2 -> x.sortedBy { it.title.lowercase() }; 3 -> x.sortedByDescending { it.seconds }; else -> x } }
                    item { Column(Modifier.fillMaxWidth()) { Count(count(all.size, part.name), listOf(tr("Popular"), tr("By album"), tr("A to Z"), tr("Longest")), sort) { sort = it }; BigPlay(shown, name, Modifier.padding(horizontal = sd)); if (all.size > 12 && !tv) Field(q, tr("Find a song"), Modifier.fillMaxWidth().padding(horizontal = sd).padding(top = 12.dp).widthIn(max = 760.dp)) { q = it }; Spacer(Modifier.height(8.dp)) } }
                    if (sort == 1) { val g = shown.groupBy { it.album?.name.orEmpty() }.toList().sortedWith(compareBy({ it.first.isEmpty() }, { -it.second.size })); val order = g.flatMap { it.second }; var k = 0
                        g.forEach { (al, x) -> val from = k; k += x.size; val ref = x[0].album; item { Row(Modifier.padding(horizontal = sd).padding(top = 16.dp, bottom = 4.dp).then(if (ref?.id != null) Modifier.tap(RoundedCornerShape(14.dp), sink = 0.98f) { app.open(Card(Kind.Album, ref.id, al, name, x[0].art)) } else Modifier), verticalAlignment = Alignment.CenterVertically) { Art(x[0].art, Modifier.size(46.dp), RoundedCornerShape(11.dp), 200); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { T(al.ifEmpty { tr("Other songs") }, Type.head.copy(fontSize = 17.sp)); T(if (x.size == 1) tr("1 song") else tr("{0} songs", x.size), Type.small, color = p.soft) }; if (ref?.id != null) Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint) } }
                            items(x.size) { i -> SongRow(x[i], art = false, number = i + 1) { app.player.play(order, from + i, name) } } } }
                    else items(shown.size) { i -> SongRow(shown[i], number = if (sort == 0 && q.isBlank()) i + 1 else null) { app.player.play(shown, i, name) } }
                    if (shown.isEmpty()) item { Sorry(tr("No song with these words"), Icons.Rounded.SearchOff, null) }; if (songs?.state?.value == Load.Busy) item { Busy() } }
                "Albums", "Singles" -> { val c = entries.filterIsInstance<Tile>().map { it.card }.let { x -> when (sort) { 1 -> x.sortedBy { year(it).let { y -> if (y == 0) 9999 else y } }; 2 -> x.sortedBy { it.title.lowercase() }; else -> x.sortedByDescending(::year) } }
                    item { Count(count(c.size, part.name), listOf(tr("Newest"), tr("Oldest"), tr("A to Z")), sort) { sort = it } }
                    items((c.size + n - 1) / n) { r -> Row(Modifier.padding(horizontal = sd).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * n until minOf((r + 1) * n, c.size)) TileView(c[i], w) } } }
                "Videos", "Live" -> { val v = entries.filterIsInstance<Song>().map { it.track }; item { Count(count(v.size, part.name)) }
                    items((v.size + vn - 1) / vn) { r -> Row(Modifier.padding(horizontal = sd).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * vn until minOf((r + 1) * vn, v.size)) VideoTile(v[i].copy(video = true), vw) { app.player.play(v, i, name) } } } }
                "Playlists", "Similar" -> { val c = entries.filterIsInstance<Tile>().map { it.card }; val round = part.name == "Similar"; val k = if (round) fn else n
                    item { Count(count(c.size, part.name)) }
                    items((c.size + k - 1) / k) { r -> Row(Modifier.padding(horizontal = sd).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * k until minOf((r + 1) * k, c.size)) if (round) FaceTile(c[i], fw, below = if (tv) null else ({ FollowKey(c[i]) })) else TileView(c[i], w) } } }
                "Yours" -> { val g = listOf(tr("On this device") to files, tr("Downloaded") to kept, tr("Liked") to liked, tr("In your playlists") to lists.filter { x -> liked.none { it.id == x.id } && kept.none { it.id == x.id } }.distinctBy { it.id }).filter { it.second.isNotEmpty() }
                    item { Column { Count(count(mine.size, word("Songs"))); BigPlay(mine, name, Modifier.padding(horizontal = sd)) } }; g.forEach { (t, x) -> item { Heading(t, modifier = Modifier.padding(top = Air.part - Air.seam / 2)) }; items(x.size) { i -> SongRow(x[i]) { app.player.play(x, i, name) } } } }
                else -> { when (s) { Load.Busy -> item { Busy() }; is Load.Failed -> { if (mine.isNotEmpty()) { item { Heading(tr("Your songs")) }; items(mine.size) { i -> SongRow(mine[i]) { app.player.play(mine, i, name) } } }; item { Sorry(s.why) { l.again() } } }
                    is Load.Done -> { val top = a!!.top; val new = tiles(parts.filter { it.name == "Albums" || it.name == "Singles" }.flatMap { it.shelves }).filter { year(it) > 0 }.maxByOrNull(::year)
                        val best = @Composable { m: Modifier -> Grouped(m, inset = 14.dp, radius = 26.dp) { top.take(5).forEachIndexed { i, t -> SongRow(t, number = i + 1, pad = 8.dp) { app.player.play(top, i, name, after = After.Similar) } } } }
                        if (wide && top.isNotEmpty() && new != null) item { Row(Modifier.fillMaxWidth().padding(top = 8.dp)) { Column(Modifier.weight(1f)) { Heading(tr("Top songs"), more = { pick(word("Songs")) }); Spacer(Modifier.height(Air.head)); best(Modifier.padding(start = sd, end = 20.dp)) }; Column(Modifier.width(300.dp).padding(end = sd)) { Heading(tr("Newest release"), pad = 0.dp); Spacer(Modifier.height(Air.head)); Newest(new, true) } } }
                        else { if (new != null) item { Box(Modifier.padding(horizontal = sd).padding(top = Air.head)) { Newest(new, false) } }
                            if (top.isNotEmpty()) item { Column(Modifier.padding(top = if (new != null) Air.part else 0.dp)) { Heading(tr("Top songs"), more = { pick(word("Songs")) }); Spacer(Modifier.height(Air.head)); best(Modifier.padding(horizontal = sd)) } } }
                        // The shelves stand in the order of the parts above, and those that belong to none come last.
                        val order = parts.flatMap { g -> g.shelves.map { it to g.name } }; val rest = a.shelves.filter { x -> x.entries.isNotEmpty() && order.none { it.first === x } }.map { it to null }
                        items(order + rest) { (x, to) -> Box(Modifier.padding(top = Air.part)) { ShelfView(x, if (to == "Similar") (if (wide) 140.dp else 112.dp) else tile(), more = to?.let { g -> { pick(g) } }) } }
                        if (!a.about.isNullOrBlank()) item { val sh = RoundedCornerShape(24.dp); Column(Modifier.padding(top = Air.part)) { Heading(tr("About")); Column(Modifier.padding(horizontal = sd, vertical = Air.head).widthIn(max = 860.dp).fillMaxWidth().tap(sh, sink = 0.99f, label = if (full) tr("Show less") else tr("Read more")) { full = !full }.raisedCard(sh).padding(18.dp)) { T(a.about, Type.body.copy(lineHeight = 22.sp), color = p.soft, lines = if (full) 200 else 4); T(if (full) tr("Show less") else tr("Read more"), Type.item.copy(fontSize = 14.5.sp), Modifier.padding(top = 10.dp), p.accent) } } } } } }
            }
        } } }

@Composable private fun Newest(c: Card, tall: Boolean) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val sh = RoundedCornerShape(24.dp); val m = Modifier.fillMaxWidth().tap(sh, sink = 0.98f, grow = 1.01f, hold = { menu(Menu.ForCard(c)) }, label = tr("Newest release: {0}", c.title)) { app.open(c) }.raisedCard(sh).padding(12.dp)
    if (tall) Column(m) { Art(c.art, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(16.dp), 800); Spacer(Modifier.height(12.dp)); T(c.title, Type.head.copy(fontSize = 18.sp), lines = 2); T(kindless(c), Type.small, color = p.soft) }
    else Row(m, verticalAlignment = Alignment.CenterVertically) { Art(c.art, Modifier.size(84.dp), RoundedCornerShape(16.dp), 400); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(tr("NEWEST RELEASE"), Type.tag, Modifier.padding(bottom = 3.dp), p.accent); T(c.title, Type.head.copy(fontSize = 18.sp), lines = 2); T(kindless(c), Type.small, color = p.soft) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 24.dp, p.faint) } }
