package app.bbmplay.ui

import androidx.compose.animation.*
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
import app.bbmplay.data.*
import kotlinx.coroutines.*

fun Nav.artist(a: Ref) = go(Page.ArtistPage(a.id.orEmpty(), a.name))

/** The people of a song: bold, standing out of the page, and each a way to all their music. As plates where there is room, as raised letters in lists. */
@Composable fun Names(t: Track, style: TextStyle = Type.small, modifier: Modifier = Modifier, plate: Boolean = false, color: Color = Color.Unspecified, after: String = "", most: Int = 3, linked: Boolean = true) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val tv = LocalForm.current == Form.Tv; val who = t.artists.filter { it.name.isNotBlank() }.take(most); val c = if (color != Color.Unspecified) color else p.name
    if (t.live || (who.isEmpty() && !(plate && !t.album?.id.isNullOrBlank()))) { T(listOf(t.artist, after).filter { it.isNotEmpty() }.joinToString(" • "), style, modifier, p.soft); return }
    if (plate) Row(modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        who.forEach { a -> Plate(a.name, style, Modifier.weight(1f, false)) { app.nav.artist(a) } }
        t.album?.takeIf { !it.id.isNullOrBlank() && it.name.isNotBlank() }?.let { a ->
            Plate(a.name, style, Modifier.weight(1f, false), label = "Open album ${a.name}") {
                val kind = if (t.source == Source.Archive) Kind.Concert else Kind.Album
                val id = if (t.source == Source.Server) "server:${a.id}" else a.id.orEmpty()
                app.nav.go(Page.Opened(Card(kind, id, a.name, art = t.art)))
            }
        }
    }
    // Read from the left: a name that has room stands whole, and only the last one is cut.
    else Row(modifier, verticalAlignment = Alignment.CenterVertically) { who.forEachIndexed { i, a -> if (i > 0) T(", ", style, color = p.faint)
            // In a list on a television the remote walks from song to song; the artist is in the song's menu there.
            Raised(a.name, style, c, Modifier.then(if (tv || !linked) Modifier else Modifier.tap(RoundedCornerShape(8.dp), sink = 0.93f, hold = a.id?.let { id -> { menu(Menu.ForCard(Card(Kind.Artist, id, a.name, "Artist", t.art))) } }, label = "All music by ${a.name}") { app.nav.artist(a) })) }
        if (after.isNotEmpty()) T(" • $after", style, color = p.soft) } }

/** Letters with light on their upper edge and a shadow below. */
@Composable fun Raised(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) { val d = LocalDensity.current.density; val p = paint
    Text3(text, style.copy(fontWeight = FontWeight.ExtraBold, brush = Brush.verticalGradient(if (p.dark) listOf(lerp(color, Color.White, 0.55f), color) else listOf(color, lerp(color, Color.Black, 0.25f))), shadow = Shadow(Color.Black.copy(if (p.dark) 0.50f else 0f), Offset(0f, (if (p.dark) 1.4f else 0.8f) * d), (if (p.dark) 2.2f else 1.2f) * d)), modifier) }
@Composable private fun Text3(text: String, style: TextStyle, modifier: Modifier) = androidx.compose.foundation.text.BasicText(text, modifier, style = androidx.compose.material3.LocalTextStyle.current.merge(style), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)

/** The two colours of a plate, above and below: always dark under white words and light under dark ones, whatever the song or the accent brings. */
fun plate(p: app.bbmplay.ui.Paint): Pair<Color, Color> = if (p.dark) calm(lerp(Color(0xFF2A2B31), p.glow, 0.55f), 0.13f) to calm(lerp(Color(0xFF1B1C20), p.glow, 0.34f), 0.09f) else lerp(Color.White, p.glow, 0.08f) to lerp(Color.White, p.glow, 0.24f)
@Composable fun Plate(name: String, style: TextStyle, modifier: Modifier = Modifier, label: String = "All music by $name", onClick: () -> Unit) { val p = paint; val sh = CircleShape; val (top, low) = plate(p)
    Row(modifier.padding(vertical = 3.dp).tap(sh, sink = 0.93f, grow = 1.03f, label = label, onClick = onClick).shadow(7.dp, sh, ambientColor = Color.Black, spotColor = Color.Black).clip(sh).background(Brush.verticalGradient(listOf(top, low))).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) 0.48f else 1f), Color.Black.copy(if (p.dark) 0.28f else 0.10f))), sh).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Raised(name, style, p.text, Modifier.weight(1f, false)); Spacer(Modifier.width(2.dp)); Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 17.dp, p.soft) } }

private class Part(val name: String, val shelf: Shelf? = null)
private fun year(c: Card) = Regex("\\b(19|20)\\d\\d\\b").find(c.subtitle)?.value?.toInt() ?: 0
private fun tiles(l: List<Shelf>) = l.flatMap { it.entries }.filterIsInstance<Tile>().map { it.card }.distinctBy { it.id }

/** Everything by one artist, in order: songs, albums, singles, videos, and what the listener already has. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun ArtistView(page: Page.ArtistPage) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val tv = LocalForm.current == Form.Tv; val st = rememberLazyListState()
    // A name without an address (a file of one's own, a concert) is looked up first.
    val l = load("artist:${page.id.ifEmpty { page.name }}") { YtMusic.artist(page.id.ifEmpty { YtMusic.artistNamed(page.name) ?: throw java.io.IOException("Only the songs on this device are known for this name") }) }
    val s = l.state.value; val a = (s as? Load.Done)?.v; val id = a?.card?.id ?: page.id; val name = a?.card?.title ?: page.name; val art = a?.card?.art ?: page.art
    fun by(t: Track) = t.artists.any { it.id != null && it.id == id || it.name.equals(name, true) }
    val kept = remember(d.downloads, id, name) { d.downloads.values.map { it.track }.filter(::by) }; val liked = remember(d.liked, id, name) { d.liked.filter(::by) }; val files = remember(app.own, id, name) { app.own.orEmpty().filter(::by) }; val lists = remember(d.playlists, id, name) { d.playlists.flatMap { it.tracks }.filter(::by) }
    val mine = remember(kept, liked, files, lists) { (files + kept + liked + lists).distinctBy { it.id } }
    val parts = remember(a, mine.isEmpty()) { buildList { add(Part("Overview")); if (a != null) { if (a.top.isNotEmpty()) add(Part("Songs")); fun find(x: Regex) = a.shelves.firstOrNull { x.containsMatchIn(it.title) }
        find(Regex("album", RegexOption.IGNORE_CASE))?.let { add(Part("Albums", it)) }; find(Regex("single|\\bEPs?\\b", RegexOption.IGNORE_CASE))?.let { add(Part("Singles", it)) }; find(Regex("^video", RegexOption.IGNORE_CASE))?.let { add(Part("Videos", it)) }; find(Regex("live|performance", RegexOption.IGNORE_CASE))?.let { add(Part("Live", it)) } }; if (mine.isNotEmpty()) add(Part("Yours")) } }
    var tab by rememberSaveable { mutableStateOf(page.part) }; val part = parts.firstOrNull { it.name == tab } ?: parts[0]; var sort by rememberSaveable(tab) { mutableIntStateOf(0) }; var q by rememberSaveable(tab) { mutableStateOf("") }; var full by remember { mutableStateOf(false) }; val sc = rememberCoroutineScope()
    // The complete lists are read when their part is opened.
    val more = a?.allSongs.takeIf { part.name == "Songs" }; val songs = more?.let { m -> load("songs:$id") { YtMusic.collection(Card(Kind.Playlist, m.browse, "$name: all songs", art = art, params = m.params)) } }; val first = (songs?.state?.value as? Load.Done)?.v; val later = remember(first) { mutableStateListOf<Track>() }
    LaunchedEffect(first) { var n = first?.next; while (n != null && later.size < 3000) { val (t, m) = try { withContext(Dispatchers.Default) { YtMusic.collectionMore(n) } } catch (e: CancellationException) { throw e } catch (_: Exception) { break }; if (t.isEmpty()) break; later += t; n = m } }
    val shelf = part.shelf; val listed = shelf?.more?.let { m -> load("part:$id:${part.name}") { if (m.browse.startsWith("VL")) YtMusic.collection(Card(Kind.Playlist, m.browse, shelf.title, params = m.params)).tracks.map { Song(it) } else YtMusic.page(m).shelves.flatMap { it.entries } } }
    val entries = ((listed?.state?.value as? Load.Done)?.v?.takeIf { it.size >= (shelf?.entries?.size ?: 0) } ?: shelf?.entries.orEmpty()).distinctBy { it.key }
    OnBack(part.name != "Overview" && page.part == "Overview") { tab = "Overview" }
    fun pick(n: String) { tab = n; sc.launch { if (st.firstVisibleItemIndex > 0) st.scrollToItem(1) } }
    BoxWithConstraints { val wide = maxWidth > 760.dp; val h = if (tv) 300.dp else if (wide) 380.dp else (maxWidth * 0.98f).coerceAtMost(430.dp); val sd = side(); val gap = 16.dp; val n = ((maxWidth - sd * 2 + gap) / (tile() + gap)).toInt().coerceAtLeast(2); val w = (maxWidth - sd * 2 - gap * (n - 1)) / n; val vn = ((maxWidth - sd * 2 + gap) / ((if (wide) 260.dp else 154.dp) + gap)).toInt().coerceAtLeast(2); val vw = (maxWidth - sd * 2 - gap * (vn - 1)) / vn
        val high = with(LocalDensity.current) { (h - 130.dp).toPx() }; val bare by remember(high) { derivedStateOf { st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset < high } }; LaunchedEffect(bare) { app.nav.under = !bare }; DisposableEffect(bare) { app.nav.bare = bare; onDispose { app.nav.bare = false } }
        Rows(Modifier.fillMaxSize().sweep { w -> val i = parts.indexOf(part) + w; if (i in parts.indices) { pick(parts[i].name); true } else i < 0 && app.nav.back() }, st, PaddingValues(bottom = LocalFoot.current + 28.dp)) {
            item(key = "head") { Column { val foot = RoundedCornerShape(bottomStart = 34.dp, bottomEnd = 34.dp); Box(Modifier.fillMaxWidth().height(h - if (tv) 70.dp else 56.dp).clip(foot)) {
                // The picture as it is, darker only where words stand on it, whatever it shows.
                Art(art, Modifier.fillMaxSize().graphicsLayer { translationY = if (st.firstVisibleItemIndex == 0) st.firstVisibleItemScrollOffset * 0.35f else 0f }, RectangleShape, 1440, Icons.Rounded.Person, BiasAlignment(0f, -0.55f)); val shade = p.ground
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(0.46f), 0.24f to Color.Black.copy(0.06f), 0.42f to shade.copy(0.05f), 0.70f to shade.copy(0.88f), 1f to shade)))
                if (!tv) RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, Color.White, Color.Black.copy(0.38f), Modifier.padding(top = LocalHead.current + 10.dp, start = sd)) { app.nav.back() }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = sd, vertical = 20.dp)) { T(name, Type.hero, Modifier.semantics { heading() }, p.text, 2); a?.listeners?.let { Spacer(Modifier.height(4.dp)); T(it, Type.item, color = p.soft) } } }
                run { val slim = !wide && !tv; Row(Modifier.fillMaxWidth().padding(horizontal = sd).padding(top = 16.dp, bottom = 6.dp).focusGroup(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (a != null) { Pill("Shuffle", Icons.Rounded.Shuffle, true, true, if (slim) Modifier.weight(1.15f) else Modifier) { app.scope.launch { val t = runCatching { YtMusic.radio(null, a.shuffle ?: a.radio).tracks }.getOrNull()?.ifEmpty { null } ?: a.top; if (t.isNotEmpty()) app.player.play(t, 0, name, station = a.radio) } }
                        val f = d.saved.any { it.id == id }; Pill(if (f) "Following" else "Follow", if (slim) null else if (f) Icons.Rounded.Check else Icons.Rounded.Add, big = true, modifier = if (slim) Modifier.weight(1f) else Modifier) { app.library.keep(a.card.copy(id = id, kind = Kind.Artist, art = art, subtitle = "Artist")) }
                        if (a.radio != null) RoundB(Icons.Rounded.Sensors, "Station", 48.dp, 24.dp, fill = p.high.part(0.9f), modifier = Modifier.border(1.dp, p.line, CircleShape)) { app.scope.launch { runCatching { YtMusic.radio(null, a.radio) }.onSuccess { r -> app.player.play(r.tracks, 0, "Station: $name", station = a.radio) }.onFailure { app.say("That didn't load") } } } }
                        else if (mine.isNotEmpty()) Pill("Play yours", Icons.Rounded.PlayArrow, true, true) { app.player.play(mine, 0, name) } } } } }
            if (parts.size > 1) stickyHeader(key = "parts") { val top = LocalHead.current; val stuck by remember { derivedStateOf { st.firstVisibleItemIndex >= 1 } }
                // Below the clock and the search field once the picture has gone.
                Box(Modifier.fillMaxWidth().then(if (stuck) Modifier.background(Brush.verticalGradient(0f to p.ground.copy(0.96f), 0.8f to p.ground.copy(0.86f), 1f to Color.Transparent)).padding(top = top) else Modifier).padding(vertical = 8.dp)) { val at = parts.indexOf(part)
                    val room = (this@BoxWithConstraints.maxWidth - sd * 2) / parts.size; if (wide || room >= 64.dp) Glider(parts.size, at, Modifier.padding(horizontal = sd).widthIn(max = 116.dp * parts.size).fillMaxWidth().height(44.dp).clip(CircleShape).background(p.text.copy(if (p.dark) 0.09f else 0.07f)).padding(3.dp), name = { parts[it].name }, onPick = { pick(parts[it].name) }) { i, c -> T(parts[i].name, Type.item.copy(fontSize = 13.5.sp), Modifier.padding(horizontal = 2.dp), c) }
                    // More parts than fit: the strip keeps its shape between the margins, its ends run out softly, and the chosen part comes to the middle by itself.
                    else { val way = rememberScrollState(); val each = with(LocalDensity.current) { 78.dp.toPx() }; LaunchedEffect(at, way.maxValue) { way.animateScrollTo(((at + 0.5f) * each - way.viewportSize / 2f).toInt().coerceIn(0, way.maxValue)) }
                        Box(Modifier.padding(horizontal = sd).fillMaxWidth().clip(CircleShape).background(p.text.copy(if (p.dark) 0.09f else 0.07f)).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); val e = (34.dp.toPx() / size.width); val l = (way.value / 60f).coerceIn(0f, 1f); val r = ((way.maxValue - way.value) / 60f).coerceIn(0f, 1f); drawRect(Brush.horizontalGradient(0f to Color.Black.copy(1f - l), e to Color.Black, 1f - e to Color.Black, 1f to Color.Black.copy(1f - r)), blendMode = BlendMode.DstIn) }.horizontalScroll(way)) { Glider(parts.size, at, Modifier.width(78.dp * parts.size).height(44.dp).padding(3.dp), name = { parts[it].name }, onPick = { pick(parts[it].name) }) { i, c -> T(parts[i].name, Type.item.copy(fontSize = 13.5.sp), Modifier.padding(horizontal = 2.dp), c) } } } } }
            when (part.name) {
                "Songs" -> { val all = ((first?.tracks?.ifEmpty { null } ?: a!!.top) + later).distinctBy { it.id }; val shown = all.filter { q.isBlank() || it.title.contains(q, true) || it.album?.name.orEmpty().contains(q, true) }.let { x -> when (sort) { 2 -> x.sortedBy { it.title.lowercase() }; 3 -> x.sortedByDescending { it.seconds }; else -> x } }
                    item { Column(Modifier.fillMaxWidth().padding(top = 6.dp)) { Row(Modifier.padding(horizontal = sd), verticalAlignment = Alignment.CenterVertically) { T("${all.size} songs", Type.head, Modifier.weight(1f)); BigPlay(shown, name) }; Spacer(Modifier.height(10.dp)); if (all.size > 12 && !tv) Field(q, "Find a song", Modifier.fillMaxWidth().padding(horizontal = sd).widthIn(max = 760.dp)) { q = it }; Spacer(Modifier.height(10.dp)); Chips(listOf("Popular", "By album", "A to Z", "Longest"), sort) { sort = it }; Spacer(Modifier.height(8.dp)) } }
                    if (sort == 1) { val g = shown.groupBy { it.album?.name.orEmpty() }.toList().sortedWith(compareBy({ it.first.isEmpty() }, { -it.second.size })); val order = g.flatMap { it.second }; var k = 0
                        g.forEach { (al, x) -> val from = k; k += x.size; val ref = x[0].album; item { Row(Modifier.padding(horizontal = sd).padding(top = 16.dp, bottom = 4.dp).then(if (ref?.id != null) Modifier.tap(RoundedCornerShape(14.dp), sink = 0.98f) { app.open(Card(Kind.Album, ref.id, al, name, x[0].art)) } else Modifier), verticalAlignment = Alignment.CenterVertically) { Art(x[0].art, Modifier.size(46.dp), RoundedCornerShape(11.dp), 200); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { T(al.ifEmpty { "Other songs" }, Type.head.copy(fontSize = 17.sp)); T(if (x.size == 1) "1 song" else "${x.size} songs", Type.small, color = p.soft) }; if (ref?.id != null) Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint) } }
                            items(x.size) { i -> SongRow(x[i], art = false, number = i + 1) { app.player.play(order, from + i, name) } } } }
                    else items(shown.size) { i -> SongRow(shown[i], number = if (sort == 0 && q.isBlank()) i + 1 else null) { app.player.play(shown, i, name) } }
                    if (shown.isEmpty()) item { Sorry("No song with these words", Icons.Rounded.SearchOff, null) }; if (songs?.state?.value == Load.Busy) item { Busy() } }
                "Albums", "Singles" -> { val c = entries.filterIsInstance<Tile>().map { it.card }.let { x -> when (sort) { 1 -> x.sortedBy { year(it).let { y -> if (y == 0) 9999 else y } }; 2 -> x.sortedBy { it.title.lowercase() }; else -> x.sortedByDescending(::year) } }
                    item { T("${c.size} " + if (part.name == "Albums") "albums" else "singles and EPs", Type.head, Modifier.padding(start = sd, top = 6.dp, bottom = 10.dp)); Chips(listOf("Newest", "Oldest", "A to Z"), sort) { sort = it }; Spacer(Modifier.height(16.dp)) }
                    items((c.size + n - 1) / n) { r -> Row(Modifier.padding(horizontal = sd).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * n until minOf((r + 1) * n, c.size)) TileView(c[i], w) } } }
                "Videos", "Live" -> { val v = entries.filterIsInstance<Song>().map { it.track }; item { T("${v.size} " + if (part.name == "Live") "live recordings" else "videos", Type.head, Modifier.padding(start = sd, top = 6.dp, bottom = 14.dp)) }
                    items((v.size + vn - 1) / vn) { r -> Row(Modifier.padding(horizontal = sd).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * vn until minOf((r + 1) * vn, v.size)) VideoTile(v[i].copy(video = true), vw) { app.player.play(v, i, name) } } } }
                "Yours" -> { val g = listOf("On this device" to files, "Downloaded" to kept, "Liked" to liked, "In your playlists" to lists.filter { x -> liked.none { it.id == x.id } && kept.none { it.id == x.id } }.distinctBy { it.id }).filter { it.second.isNotEmpty() }
                    item { BigPlay(mine, name, Modifier.padding(horizontal = sd, vertical = 8.dp)) }; g.forEach { (t, x) -> item { Heading(t, modifier = Modifier.padding(top = 14.dp)) }; items(x.size) { i -> SongRow(x[i]) { app.player.play(x, i, name) } } } }
                else -> { when (s) { Load.Busy -> item { Busy() }; is Load.Failed -> { if (mine.isNotEmpty()) { item { Heading("Your songs") }; items(mine.size) { i -> SongRow(mine[i]) { app.player.play(mine, i, name) } } }; item { Sorry(s.why) { l.again() } } }
                    is Load.Done -> { val top = a!!.top; val new = tiles(parts.mapNotNull { it.shelf }).filter { year(it) > 0 }.maxByOrNull(::year)
                        if (wide && !tv && top.isNotEmpty() && new != null) item { Row(Modifier.fillMaxWidth().padding(top = 8.dp)) { Column(Modifier.weight(1f)) { Heading("Top songs", more = { pick("Songs") }); top.take(5).forEachIndexed { i, t -> SongRow(t, number = i + 1) { app.player.play(top, i, name) } } }; Column(Modifier.width(330.dp).padding(end = sd)) { Heading("Newest release", pad = 8.dp); Newest(new, true) } } }
                        else {
                            val releases = tiles(parts.mapNotNull { it.shelf }).filter { it.kind == Kind.Album && year(it) > 0 }.sortedByDescending(::year).take(3)
                            if (releases.isNotEmpty()) {
                                item { Heading("Latest releases") }
                                items(releases.size) { i -> CardRow(releases[i]) }
                            }
                            if (top.isNotEmpty()) {
                                item { Heading("Top songs", more = { pick("Songs") }) }
                                items(minOf(top.size, 5)) { i -> SongRow(top[i], number = i + 1) { app.player.play(top, i, name) } }
                            }
                        }
                        items(a.shelves.size) { i -> val x = a.shelves[i]; val go = parts.firstOrNull { it.shelf === x }; Box(Modifier.padding(top = 22.dp)) { ShelfView(x, more = go?.let { g -> { pick(g.name) } }) } }
                        if (!a.about.isNullOrBlank()) item { Column(Modifier.padding(top = 26.dp)) { Heading("About"); Box(Modifier.padding(horizontal = sd, vertical = 6.dp).widthIn(max = 860.dp).tap(RoundedCornerShape(12.dp), sink = 0.99f) { full = !full }) { T(a.about, Type.body.copy(lineHeight = 22.sp), color = p.soft, lines = if (full) 100 else 5) } } } } } } }
        } } }

@Composable private fun Newest(c: Card, tall: Boolean) { val app = LocalApp.current; val p = paint; val sh = RoundedCornerShape(24.dp); val m = Modifier.fillMaxWidth().tap(sh, sink = 0.98f, grow = 1.01f, label = c.title) { app.open(c) }.clip(sh).background(Brush.linearGradient(listOf(p.glow.copy(if (p.dark) 0.38f else 0.22f), p.high.part(0.8f)))).border(1.dp, p.line, sh).padding(12.dp)
    val words = @Composable { Column { T(c.title, Type.head.copy(fontSize = 18.sp), lines = 2); T(c.subtitle, Type.small, color = p.soft) } }
    if (tall) Column(m) { Art(c.art, Modifier.fillMaxWidth().aspectRatio(1.25f), RoundedCornerShape(16.dp), 800); Spacer(Modifier.height(12.dp)); words() } else Row(m, verticalAlignment = Alignment.CenterVertically) { Art(c.art, Modifier.size(96.dp), RoundedCornerShape(16.dp), 400); Spacer(Modifier.width(16.dp)); Box(Modifier.weight(1f)) { words() }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 24.dp, p.faint) } }
