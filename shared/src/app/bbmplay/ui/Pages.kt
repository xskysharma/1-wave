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
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.bbmplay.audio.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.*
import java.time.*

@Composable
fun PageView(page: Page, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    when (page) {
        Page.Home -> HomePage(); Page.Explore -> ExplorePage(); Page.Mine -> MinePage()
        is Page.Opened -> OpenedPage(page.card); is Page.ArtistPage -> ArtistView(page); is Page.Listing -> ListingPage(page.title, page.more); is Page.Mine2 -> MineList(page.what); is Page.OwnList -> OwnListPage(page.id)
        Page.RadioPage -> RadioView(); Page.ConcertsPage -> ConcertsView(); Page.Studio -> StudioView(Modifier.widthIn(max = 1180.dp), PaddingValues(top = LocalHead.current + 14.dp, bottom = LocalFoot.current + 24.dp)); Page.Rotation -> LookBack(); Page.SettingsPage -> SettingsView(); is Page.ImportPage -> ImportView(page.link); Page.Licences -> LicencesView(); Page.About -> AboutView()
    }
}
@Composable fun pads() = PaddingValues(top = LocalHead.current + 12.dp, bottom = LocalFoot.current + 28.dp)

/** The name of the page; pages opened from others get a way back. */
@Composable
fun PageTop(title: String, back: Boolean = true, sub: String? = null, end: (@Composable RowScope.() -> Unit)? = null) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back && LocalForm.current != Form.Tv) { RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = paint.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) { T(title, Type.title, Modifier.semantics { heading() }); if (sub != null) T(sub, Type.small, color = paint.soft) }
        end?.invoke(this)
    }
}
@Composable
fun BigPlay(list: List<Track>, from: String, modifier: Modifier = Modifier, radio: Boolean = false) {
    val app = LocalApp.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Play", Icons.Rounded.PlayArrow, true, true) { app.player.play(list, 0, from) }
        Pill("Shuffle", Icons.Rounded.Shuffle, big = true) { app.player.play(list, 0, from, shuffle = true) }
    }
}
/** Starts reading the next part shortly before the end of the list is reached. */
@Composable
fun NearEnd(st: LazyListState, key: Any?, more: () -> Unit) {
    val near by remember(st) { derivedStateOf { val i = st.layoutInfo; i.totalItemsCount > 0 && (i.visibleItemsInfo.lastOrNull()?.index ?: 0) >= i.totalItemsCount - 5 } }
    LaunchedEffect(near, key) { if (near) more() }
}

// ---- home
@Composable
fun HomePage() {
    val menu = LocalMenu.current; val app = LocalApp.current; val d by app.library.data.collectAsState(); val hist by app.library.history.collectAsState(); val form = LocalForm.current; val st = rememberLazyListState(); val sc = rememberCoroutineScope()
    var mood by remember { mutableStateOf<Mood?>(null) }
    val home = load("home:${mood?.params}:${YtMusic.region}") { YtMusic.home(mood?.params) }; val chips = remember { mutableStateListOf<Mood>() }
    val later = remember(home.state, home.state.value) { mutableStateListOf<Shelf>() }; var next by remember(home.state, home.state.value) { mutableStateOf((home.state.value as? Load.Done)?.v?.next) }; var busy by remember { mutableStateOf(false) }
    (home.state.value as? Load.Done)?.v?.chips?.let { c -> LaunchedEffect(c) { if (chips.isEmpty()) chips += c } }
    val repeat = remember(hist.size) { app.library.lookBack(System.currentTimeMillis() - 45L * 86_400_000).songs.filter { it.plays > 1 && it.id?.length == 11 }.take(12).map { x -> Track(x.id!!, x.name, listOf(Ref(x.sub)), art = x.art) } }
    val seed = remember(hist.size / 5) { hist.takeLast(40).filter { it.i.length == 11 }.groupBy { it.a }.maxByOrNull { it.value.size }?.value?.last() }
    // A page of songs one has not heard yet, near to all that one loves; made anew each morning, afternoon and evening.
    val roots = remember(hist.size / 12, d.liked.size / 6, LocalDate.now(), LocalTime.now().hour / 6) { if (d.settings.learns && hist.size + d.liked.size >= 6) app.library.taste().seeds(3) else emptyList() }
    Rows(Modifier.fillMaxSize(), st, pads(), verticalArrangement = Arrangement.spacedBy(if (LocalLow.current) 18.dp else 26.dp)) {
        item { val day = daytime()
            val tall = form != Form.Tv && !LocalWide.current && !LocalLow.current; val hello = @Composable { m: Modifier -> Row(m, verticalAlignment = Alignment.CenterVertically) { AnimatedContent(day, Modifier.weight(1f, false), transitionSpec = { (fadeIn(tween(400)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(200)) }, label = "day") { T(it.words, if (LocalLow.current) Type.title.copy(fontSize = 24.sp) else Type.title) }; Spacer(Modifier.width(12.dp)); Smiley(if (LocalLow.current) 40.dp else 50.dp, sleepy = day == Daytime.Night) } }
            Column(Modifier.fillMaxWidth().padding(horizontal = side())) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { if (tall) { Crest(tall = 48.dp); Spacer(Modifier.weight(1f)) } else hello(Modifier.weight(1f)); if (form == Form.Tv || LocalWide.current && !LocalLow.current) Crest(tall = 46.dp)
                if (form == Form.Phone) { RoundB(Icons.Rounded.Insights, "My music in numbers", 44.dp, 23.dp) { app.nav.go(Page.Rotation) }; GearB() } }; if (tall) hello(Modifier.padding(top = 14.dp)) } }
        item { StationCard() }
        if (d.saved.isNotEmpty() || d.playlists.isNotEmpty() || d.liked.isNotEmpty()) item { QuickGrid(d) }
        if (chips.isNotEmpty()) item { Chips(chips.map { it.title }, chips.indexOf(mood)) { i -> mood = if (mood == chips[i]) null else chips[i] } }
        if (mood == null) {
            if (d.recent.isNotEmpty()) item { ShelfView(Shelf("Play it again", d.recent.take(24).map { Song(it) })) }
            if (repeat.size >= 6) item { ShelfView(Shelf("On repeat", repeat.map { Song(it) }, strap = "YOUR LAST WEEKS")) }
            if (roots.isNotEmpty()) item { val r = load("foryou:${roots.joinToString()}", 6 * 60) { val taste = app.library.taste(); val l = roots.map { runCatching { YtMusic.radio(it).tracks }.getOrDefault(emptyList()) }; taste.order((0 until (l.maxOfOrNull { it.size } ?: 0)).flatMap { i -> l.mapNotNull { it.getOrNull(i) } }.filterNot(taste::known)).take(24) }.state.value; if (r is Load.Done && r.v.size > 5) ShelfView(Shelf("New for you", r.v.map { Song(it) }, strap = "LEARNED FROM YOUR LISTENING")) }
            if (seed != null) item { val r = load("because:${seed.i}", 24 * 60) { YtMusic.radio(seed.i).tracks.filter { it.id != seed.i && it.id !in d.hidden }.take(24) }.state.value; if (r is Load.Done && r.v.size > 5) ShelfView(Shelf("Because you played ${seed.a}", r.v.map { Song(it) }, strap = "MADE HERE, FOR YOU")) }
        }
        when (val s = home.state.value) {
            Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { home.again() } }
            is Load.Done -> { val l = s.v.shelves + later; items(l.size) { ShelfView(l[it]) }; if (next != null) item { Busy() } }
        }
    }
    NearEnd(st, next) { val n = next; if (n != null && !busy) { busy = true; sc.launch { try { val f = YtMusic.feedMore(n); later += f.shelves; next = f.next.takeIf { f.shelves.isNotEmpty() } } catch (e: CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } }
}

/** One press, and music that fits this listener never ends. A quiet pane; the only strong thing on it is the button. */
@Composable
private fun StationCard() {
    val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val d by app.library.data.collectAsState(); val hist by app.library.history.collectAsState(); val low = LocalLow.current; val roomy = LocalWide.current && !low || LocalForm.current == Form.Tv; val sh = RoundedCornerShape(28.dp)
    val week = remember(hist.size) { app.library.lookBack(System.currentTimeMillis() - 7L * 86_400_000) }; val covers = remember(d.recent, d.liked) { (d.recent + d.liked).mapNotNull { it.art }.distinct().take(3) }
    val q by app.player.queue.collectAsState(); val s by app.player.state.collectAsState(); val mine = q.from == "My station" && s.playing
    Column(Modifier.fillMaxWidth().padding(horizontal = side()).tap(sh, sink = 0.985f, grow = 1.01f, hold = { menu(Menu.Quick("My station", acts = listOfNotNull(QuickAct(Icons.Rounded.Sensors, "A new mix") { app.scope.launch { myStation(app) } }, if (d.liked.isEmpty()) null else QuickAct(Icons.Rounded.Shuffle, "Shuffle liked songs") { app.player.play(d.liked, 0, "Liked songs", shuffle = true) }, QuickAct(Icons.Rounded.Insights, "My music in numbers") { app.nav.go(Page.Rotation) }))) }) { if (mine) app.player.pause() else if (q.from == "My station" && q.current != null) app.player.resume() else app.scope.launch { myStation(app) } }.semantics(true) { contentDescription = "My station" }.pane(sh, if (mine) 0.45f else 0f)) {
        Row(Modifier.fillMaxWidth().padding(if (low) 14.dp else if (roomy) 22.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T("My station", Type.title.copy(fontSize = if (roomy) 32.sp else 25.sp, lineHeight = if (roomy) 37.sp else 30.sp)); T(if (d.recent.isEmpty() && d.liked.isEmpty()) "Press play and like what you enjoy. It learns on this device." else if (low) "Endless, from what you love" else "Endless, from what you love and what comes near it", Type.small, color = p.soft, lines = 2); Spacer(Modifier.height(if (low) 10.dp else 16.dp))
                Row(Modifier.height(44.dp).clip(CircleShape).background(p.text).padding(start = 14.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) { AnimatedContent(mine, transitionSpec = { (fadeIn() + scaleIn(Springs.pop, 0.6f)) togetherWith fadeOut() }, label = "mine") { Ic(if (it) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 24.dp, p.ground) }; Spacer(Modifier.width(7.dp)); T(if (mine) "Pause" else "Play", Type.item, color = p.ground) } }
            // The last covers, fanned like cards in a hand.
            if (covers.isNotEmpty()) { val z = if (roomy) 116.dp else 84.dp; Box(Modifier.padding(start = 12.dp, end = 10.dp).size(z * 1.35f, z * 1.12f), contentAlignment = Alignment.Center) { covers.reversed().forEachIndexed { k, a -> val n = k - (covers.size - 1) / 2f; Art(a, Modifier.size(z).graphicsLayer { rotationZ = n * 11f; translationX = n * z.toPx() * 0.24f; translationY = abs(n) * z.toPx() * 0.05f }.shadow(10.dp, RoundedCornerShape(z * 0.18f)).border(1.dp, Color.White.copy(0.16f), RoundedCornerShape(z * 0.18f)), RoundedCornerShape(z * 0.18f), 320) } } } }
        if (week.plays > 0 && !low) { Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(p.line)); Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 13.dp)) { val l = listOf((week.seconds / 60).let { if (it < 600) "$it min" else "${it / 60} h" } to "This week", "${week.plays}" to "Songs", "${week.artists.size}" to "Artists"); l.forEachIndexed { i, (n, t) -> if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(p.line)); Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Rolling(n, Type.head.copy(fontSize = 18.sp), p.text); T(t, Type.small, color = p.faint) } } } }
    }
}
/** What a longer press on a list of songs offers. */
fun listMenu(app: Bbm, name: String, l: List<Track>, own: Playlist? = null, menu: (Menu?) -> Unit = {}) = Menu.Quick(name, if (l.size == 1) "1 song" else "${l.size} songs", l.firstOrNull()?.art, listOfNotNull(
    if (l.isEmpty()) null else QuickAct(Icons.Rounded.PlayArrow, "Play") { app.player.play(l, 0, name) }, if (l.size < 2) null else QuickAct(Icons.Rounded.Shuffle, "Shuffle") { app.player.play(l, 0, name, shuffle = true) }, if (l.isEmpty()) null else QuickAct(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play next") { app.player.playNext(l); app.say("Plays next") },
    if (l.isEmpty() || l.all { it.id in app.library.data.value.downloads || it.live || it.source == Source.File }) null else QuickAct(Icons.Rounded.Download, "Download all") { app.downloads.add(l) }, own?.let { o -> QuickAct(Icons.Rounded.Edit, "Rename", stays = true) { menu(Menu.Name(o)) } }))
/** Mixes stations of several favourites with the favourites themselves. */
suspend fun myStation(app: Bbm) {
    val d = app.library.data.value; val taste = withContext(Dispatchers.Default) { app.library.taste() }; val seeds = taste.seeds(4).ifEmpty { d.recent.filter { it.source == Source.YouTube }.map { it.id }.take(8).shuffled().take(2) }
    app.say("Tuning your station…")
    try {
        val lists = coroutineScope { if (seeds.isEmpty()) listOf(async { YtMusic.charts().shelves.flatMap { it.entries }.filterIsInstance<Song>().map { it.track }.ifEmpty { YtMusic.home().shelves.flatMap { it.entries }.filterIsInstance<Song>().map { it.track } } }) else seeds.map { async { runCatching { YtMusic.radio(it).tracks }.getOrDefault(emptyList()) } } }.awaitAll()
        val own = d.liked.shuffled().take(8); val mix = LinkedHashMap<String, Track>(); val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) { lists.shuffled().forEach { l -> l.getOrNull(i)?.let { mix.putIfAbsent(it.id, it) } } }; val best = withContext(Dispatchers.Default) { taste.order(mix.values.toList()) }.toMutableList(); own.filterNot { x -> best.any { it.id == x.id } }.forEachIndexed { i, x -> best.add((i * 5 + 3).coerceAtMost(best.size), x) }
        if (best.isEmpty()) app.say("No connection. Your downloads still play") else app.player.play(best, 0, "My station")
    } catch (e: CancellationException) { throw e } catch (e: Exception) { app.say(plain(e)) }
}
@Composable
private fun QuickGrid(d: LibraryData) {
    val app = LocalApp.current
    class Q(val title: String, val art: String?, val icon: ImageVector, val hold: (() -> Unit)? = null, val go: () -> Unit); val menu = LocalMenu.current
    val l = buildList { if (d.liked.isNotEmpty()) add(Q("Liked songs", null, Icons.Rounded.Favorite, { menu(listMenu(app, "Liked songs", d.liked)) }) { app.nav.go(Page.Mine2("liked")) }); if (d.downloads.isNotEmpty()) add(Q("Downloads", null, Icons.Rounded.DownloadDone, { menu(listMenu(app, "Downloads", d.downloads.values.map { it.track })) }) { app.nav.go(Page.Mine2("downloads")) }); d.playlists.take(3).forEach { p -> add(Q(p.name, p.tracks.firstOrNull()?.art, Icons.AutoMirrored.Rounded.QueueMusic, { menu(listMenu(app, p.name, p.tracks, p, menu)) }) { app.nav.go(Page.OwnList(p.id)) }) }; d.saved.take(8).forEach { c -> add(Q(c.title, c.art, icon(c.kind), { menu(Menu.ForCard(c)) }) { app.open(c) }) } }.take(8)
    BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = if (maxWidth > 700.dp) 4 else if (maxWidth < 250.dp) 1 else 2
        Column(Modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(9.dp)) { l.take(if (l.size >= n) l.size / n * n else l.size).chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { r.forEach { q -> val sh = RoundedCornerShape(20.dp)
            Row(Modifier.weight(1f).height(58.dp).tap(sh, hold = q.hold, onClick = q.go).pane(sh).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (q.art == null) Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(paint.accent.copy(0.18f)), contentAlignment = Alignment.Center) { Ic(q.icon, 22.dp, paint.accent) } else Art(q.art, Modifier.size(42.dp), RoundedCornerShape(12.dp), 200, q.icon); T(q.title, Type.item.copy(fontSize = 13.5.sp, lineHeight = 17.sp), Modifier.padding(horizontal = 12.dp), lines = 2) } }
            repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
}

// ---- explore
@Composable
fun ExplorePage() {
    val app = LocalApp.current; val ex = load("explore:${YtMusic.region}") { YtMusic.explore() }; val ch = load("charts:${YtMusic.region}") { YtMusic.charts() }; val moods = load("moods", 24 * 60) { YtMusic.moods() }
    Rows(Modifier.fillMaxSize(), contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item { PageTop("Explore", false) { if (LocalForm.current == Form.Phone && !LocalWide.current) GearB() } }
        item { val l = listOf(Quad("New releases", "Albums and singles", Icons.Rounded.NewReleases) to Page.Listing("New releases", More("FEmusic_new_releases_albums")), Quad("Lossless concerts", "FLAC, up to 24-bit", Icons.Rounded.Stadium) to Page.ConcertsPage, Quad("Radio", "50,000 stations", Icons.Rounded.Radio) to Page.RadioPage, Quad("Studio", "Shape your sound", Icons.Rounded.Tune) to Page.Studio)
            BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = if (maxWidth > 760.dp) 4 else 2; Column(Modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { (q, to) -> val sh = RoundedCornerShape(24.dp)
                Column(Modifier.weight(1f).height(if (LocalLow.current) 104.dp else 112.dp).tap(sh, grow = 1.03f) { app.nav.go(to) }.pane(sh).padding(15.dp)) { Lens(q.icon, 35.dp); Spacer(Modifier.weight(1f)); T(q.title, Type.item); T(q.sub, Type.small, color = paint.soft) } } } } } } }
        (ch.state.value as? Load.Done)?.v?.shelves?.forEach { s -> item { ShelfView(s.copy(strap = s.strap ?: "CHARTS")) } }
        when (val s = ex.state.value) { Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { ex.again() } }; is Load.Done -> items(s.v.shelves.size) { ShelfView(s.v.shelves[it]) } }
        (moods.state.value as? Load.Done)?.v?.moods?.forEach { (name, l) -> item { Heading(name); Spacer(Modifier.height(6.dp)); MoodGrid(l) } }
    }
}
/** A picture sign on its own colour, the same size everywhere. */
private class Quad(val title: String, val sub: String, val icon: ImageVector)
@Composable
private fun MoodGrid(l: List<Mood>) { val app = LocalApp.current
    BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = (maxWidth / 172.dp).toInt().coerceIn(2, 7); Column(Modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { m -> val c = Color(m.color).copy(alpha = 1f); val sh = RoundedCornerShape(16.dp)
        Row(Modifier.weight(1f).height(56.dp).tap(sh) { app.nav.go(Page.Listing(m.title, More(m.browse, m.params))) }.pane(sh).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(c)); T(m.title, Type.item.copy(fontSize = 14.sp), Modifier.padding(horizontal = 13.dp), lines = 2) } }; repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
}

@Composable
fun ListingPage(title: String, more: More) {
    val l = load("list:${more.browse}:${more.params}") { YtMusic.page(more) }
    when (val s = l.state.value) {
        is Load.Done -> { val one = s.v.shelves.singleOrNull(); if (one != null && one.entries.size > 8 && one.entries.all { it is Tile }) CardGrid(title, one.entries.map { (it as Tile).card }) else Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(22.dp)) { item { PageTop(title) }; items(s.v.shelves.size) { ShelfView(s.v.shelves[it]) }; if (s.v.shelves.isEmpty()) item { Sorry("Nothing here right now", Icons.Rounded.MusicOff, null) } } }
        else -> Column(Modifier.padding(pads())) { PageTop(title); if (s is Load.Failed) Sorry(s.why) { l.again() } else Ghosts() }
    }
}
@Composable
fun CardGrid(title: String, cards: List<Card>, head: (@Composable () -> Unit)? = null) = BoxWithConstraints { val sd = side(); val gap = 16.dp; val n = ((maxWidth - sd * 2 + gap) / (tile() + gap)).toInt().coerceAtLeast(2); val w = (maxWidth - sd * 2 - gap * (n - 1)) / n
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(20.dp)) { item { PageTop(title); head?.invoke() }; items((cards.size + n - 1) / n) { r -> Row(Modifier.padding(horizontal = sd), horizontalArrangement = Arrangement.spacedBy(gap)) { cards.drop(r * n).take(n).forEach { TileView(it, w) } } } } }

@Composable
fun EntryRow(e: Entry, all: List<Entry>, from: String = "Search", radio: Boolean = true, songs: List<Track> = all.filterIsInstance<Song>().map { it.track }) { val app = LocalApp.current
    when (e) { is Song -> SongRow(e.track) { if (radio) app.player.playRadio(e.track, from) else app.player.play(songs, songs.indexOf(e.track).coerceAtLeast(0), from) }; is Tile -> CardRow(e.card) } }
@Composable
fun CardRow(c: Card, end: (@Composable () -> Unit)? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val sh: Shape = if (c.kind == Kind.Artist) CircleShape else RoundedCornerShape(11.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = side() - 8.dp).tap(RoundedCornerShape(16.dp), sink = 0.985f, hold = { menu(Menu.ForCard(c)) }) { app.open(c) }.padding(start = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) { Art(c.art, Modifier.size(56.dp), sh, 200, icon(c.kind)); Spacer(Modifier.width(13.dp)); Column(Modifier.weight(1f)) { T(c.title, Type.item); T(c.subtitle.ifEmpty { c.kind.name }, Type.small, color = paint.soft) }; end?.invoke() ?: Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, paint.faint, Modifier.padding(end = 10.dp)) } }
@Composable
fun TopHit(e: Entry, onClick: () -> Unit) { val sh = RoundedCornerShape(26.dp); val p = paint; val c = (e as? Tile)?.card; val t = (e as? Song)?.track
    Row(Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp).tap(sh, sink = 0.985f, onClick = onClick).pane(sh, 0.25f).padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Art(c?.art ?: t?.art, Modifier.size(96.dp), if (c?.kind == Kind.Artist) CircleShape else RoundedCornerShape(18.dp), 400); Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) { T("TOP RESULT", Type.tag, color = p.accent); T(c?.title ?: t!!.title, Type.title.copy(fontSize = 25.sp, lineHeight = 29.sp), lines = 2); T(c?.subtitle?.ifEmpty { c.kind.name } ?: t!!.artist, Type.small, color = p.soft) }; if (t != null) Box(Modifier.size(50.dp).clip(CircleShape).background(p.text), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.PlayArrow, 30.dp, p.ground) } } }

// ---- albums, playlists, concerts
@Composable
private fun CollectionPage(c: Card, tracks: List<Track>, facts: String, about: String? = null, by: Ref? = null, own: String? = null, shelves: List<Shelf> = emptyList(), numbers: Boolean, state: Load<*>, again: () -> Unit, st: LazyListState = rememberLazyListState(), more: Boolean = false, picture: (@Composable (Dp) -> Unit)? = null, extra: (@Composable () -> Unit)? = null) {
    val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val menu = LocalMenu.current; val art = c.art ?: tracks.firstOrNull()?.art; var find by remember { mutableStateOf("") }; var finding by remember { mutableStateOf(false) }; OnBack(finding) { finding = false; find = "" }; var full by remember { mutableStateOf(false) }
    BoxWithConstraints { val wide = maxWidth > 700.dp; val shown = if (find.isBlank()) tracks else tracks.filter { it.title.contains(find, true) || it.artist.contains(find, true) }; val size = if (wide) 240.dp else (maxWidth * 0.58f).coerceAtMost(280.dp)
        Rows(Modifier.fillMaxSize(), st, pads()) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 4.dp)) { if (LocalForm.current != Form.Tv) RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = p.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.weight(1f)); if (tracks.size > 8 && LocalForm.current != Form.Tv) RoundB(Icons.Rounded.Search, "Find in this list", 44.dp, 22.dp, fill = p.high.part(0.8f)) { finding = !finding; find = "" } }
                val info = @Composable { al: Alignment.Horizontal -> Column(horizontalAlignment = al) { val ta = if (al == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start
                    if (c.kind == Kind.Concert) { Tag("LOSSLESS CONCERT"); Spacer(Modifier.height(8.dp)) }
                    T(c.title, Type.title.copy(fontSize = if (wide) 40.sp else 27.sp, lineHeight = if (wide) 44.sp else 31.sp), lines = 3, align = ta); val who = by?.name ?: c.subtitle
                    if (who.isNotEmpty()) Box(if (by?.id?.startsWith("UC") == true) Modifier.tap(RoundedCornerShape(8.dp)) { app.nav.go(Page.ArtistPage(by.id, by.name)) }.padding(vertical = 3.dp) else Modifier.padding(vertical = 3.dp)) { if (by?.id?.startsWith("UC") == true) Plate(by.name, Type.item.copy(fontSize = 15.sp)) { app.nav.artist(by) } else T(who, Type.item.copy(fontSize = 16.sp), color = p.soft, lines = 2, align = ta) }
                    val total = tracks.sumOf { it.seconds }; T(facts.ifEmpty { listOfNotNull("${tracks.size} songs".takeIf { tracks.isNotEmpty() }, if (total > 0) "${total / 60} minutes" else null).joinToString(" • ") }, Type.small, color = p.faint, lines = 2, align = ta); Spacer(Modifier.height(16.dp))
                    Row(Modifier.focusGroup(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) { if (tracks.isNotEmpty()) { Pill("Play", Icons.Rounded.PlayArrow, true, true) { app.player.play(tracks, 0, c.title) }; RoundB(Icons.Rounded.Shuffle, "Shuffle", 48.dp, 23.dp, fill = p.high) { app.player.play(tracks, 0, c.title, shuffle = true) }
                        SaveButton(tracks) }
                        if (own == null) { val k = d.saved.any { it.id == c.id }; RoundB(if (k) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (k) "Remove from your library" else "Keep in your library", 48.dp, 23.dp, if (k) p.accent else p.text, p.high) { app.library.keep(c.copy(art = art)) } } else RoundB(Icons.Rounded.MoreHoriz, "More", 48.dp, 23.dp, fill = p.high) { d.playlists.firstOrNull { it.id == own }?.let { pl -> menu(Menu.Pick(pl.name, listOf("Rename", "Copy as text", "Delete"), -1) { i -> when (i) { 0 -> app.scope.launch { delay(250); menu(Menu.Name(pl)) }; 1 -> { app.platform.copy(pl.tracks.joinToString("\n") { "${it.artist} - ${it.title}" }); app.say("Copied") }; else -> { app.library.delete(own); app.nav.back() } } }) } } } } }
                val pic = @Composable { picture?.invoke(size) ?: Art(art, Modifier.size(size).shadow(26.dp, RoundedCornerShape(26.dp), spotColor = Color.Black), RoundedCornerShape(26.dp), 900, icon(c.kind)) }
                if (wide) Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 14.dp), verticalAlignment = Alignment.Bottom) { pic(); Spacer(Modifier.width(30.dp)); Box(Modifier.weight(1f)) { info(Alignment.Start) } } else Column(Modifier.fillMaxWidth().padding(horizontal = side()), horizontalAlignment = Alignment.CenterHorizontally) { pic(); Spacer(Modifier.height(20.dp)); info(Alignment.CenterHorizontally) }
                if (finding) Field(find, "Find in this list", Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 10.dp)) { find = it }
                if (!about.isNullOrBlank()) Box(Modifier.padding(horizontal = side(), vertical = 10.dp).tap(RoundedCornerShape(10.dp), sink = 0.99f) { full = !full }) { T(about, Type.body, color = p.soft, lines = if (full) 60 else 2) }
                extra?.invoke(); Spacer(Modifier.height(12.dp))
            }
            if (state is Load.Busy) item { Busy() }; if (state is Load.Failed) item { Sorry(state.why, again = again) }
            items(shown.size) { i -> val t = shown[i]; SongRow(t, number = if (numbers) i + 1 else null, art = !numbers, sub = t.artist.takeIf { numbers && it.isNotEmpty() }) { app.player.play(shown, i, c.title) } }
            if (state is Load.Done && tracks.isEmpty()) item { Sorry("Nothing in here yet", Icons.Rounded.MusicOff, null) }
            if (more) item { Busy() }
            items(shelves.size) { Box(Modifier.padding(top = 24.dp)) { ShelfView(shelves[it]) } }
        } }
}
@Composable
fun OpenedPage(card: Card) { val app = LocalApp.current; val sc = rememberCoroutineScope(); val l = load("open:${card.id}") { openCard(app, card) }; val s = l.state.value; val c = (s as? Load.Done)?.v; val later = remember(c) { mutableStateListOf<Track>() }; var next by remember(c) { mutableStateOf(c?.next) }; var busy by remember { mutableStateOf(false) }; val st = rememberLazyListState()
    CollectionPage(c?.card?.let { x -> x.copy(art = x.art ?: card.art) } ?: card, c?.tracks.orEmpty() + later, c?.facts.orEmpty(), c?.about, c?.by, shelves = c?.shelves.orEmpty(), numbers = card.kind == Kind.Album || card.kind == Kind.Concert, state = s, again = l.again, st = st, more = next != null)
    LaunchedEffect(c, next) { val n = next; if (n != null && !busy) { busy = true; try { val (t, m) = YtMusic.collectionMore(n); later += t; next = m.takeIf { t.isNotEmpty() && later.size < 5000 } } catch (e: CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } }
@Composable
fun OwnListPage(id: String) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val pl = d.playlists.firstOrNull { it.id == id } ?: return Column(Modifier.padding(pads())) { PageTop("Playlist"); Sorry("This playlist is gone", Icons.Rounded.MusicOff, null) }
    CollectionPage(Card(Kind.Playlist, id, pl.name, "Your playlist", pl.tracks.firstOrNull()?.art), pl.tracks, "", pl.about, own = id, numbers = false, state = Load.Done(Unit), again = {}, picture = { Cover(pl, it, RoundedCornerShape(26.dp)) }) }

// ---- radio and concerts
private val Genres = listOf("bollywood", "pop", "rock", "jazz", "classical", "electronic", "chillout", "lofi", "hiphop", "news", "metal", "ambient", "country", "blues", "reggae", "oldies")
@Composable
fun RadioView() { val app = LocalApp.current; val d by app.library.data.collectAsState(); var pick by rememberSaveable { mutableIntStateOf(if (d.stations.isNotEmpty()) 0 else 1) }; val c = d.settings.region ?: app.platform.country; val names = listOf("Mine", "Near you", "Lossless", "World") + Genres.map { it.replaceFirstChar(Char::uppercase) }; var q by remember { mutableStateOf("") }; var ask by remember { mutableStateOf("") }; LaunchedEffect(q) { delay(400); ask = q.trim() }
    val l = load("radio:$pick:$ask:$c", 30) { if (ask.length > 1) Radio.search(ask) else when (pick) { 0 -> emptyList(); 1 -> Radio.near(c); 2 -> Radio.lossless(); 3 -> Radio.top(); else -> Radio.genre(Genres[pick - 4]) } }
    Rows(contentPadding = pads()) { item { PageTop("Radio", sub = "Live from everywhere"); Field(q, "Name of a station", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { q = it }; Spacer(Modifier.height(6.dp)); Chips(names, if (ask.length > 1) -1 else pick) { q = ""; ask = ""; pick = it }; Spacer(Modifier.height(10.dp)) }
        if (pick == 0 && ask.length < 2) { val s = d.stations; items(s.size) { i -> SongRow(s[i], sub = s[i].quality) { app.player.play(listOf(s[i]), 0, "Radio") } }; if (s.isEmpty()) item { Sorry("Stations you keep appear here. Hold a station to keep it", Icons.Rounded.Radio, null) } }
        else when (val s = l.state.value) { Load.Busy -> item { Busy() }; is Load.Failed -> item { Sorry(s.why) { l.again() } }; is Load.Done -> { items(s.v.size) { i -> val t = s.v[i]; SongRow(t, sub = listOfNotNull(t.quality?.takeIf { !t.lossless }, t.artist.ifEmpty { null }).joinToString(" • "), trailing = if (LocalForm.current == Form.Tv) null else ({ val on = d.stations.any { it.id == t.id }; RoundB(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (on) "Remove from your stations" else "Keep this station", 42.dp, 21.dp, if (on) Color(0xFFFF4D6D) else paint.soft) { app.library.station(t) } })) { app.player.play(listOf(t), 0, "Radio") } }; if (s.v.isEmpty()) item { Sorry("No stations found", Icons.Rounded.Radio, null) } } } } }
@Composable
fun ConcertsView() { var q by rememberSaveable { mutableStateOf("") }; var ask by remember { mutableStateOf(q) }; LaunchedEffect(q) { delay(500); ask = q.trim() }
    if (ask.length > 2) { val l = load("concerts:$ask") { Concerts.search(ask) }; val s = l.state.value; if (s is Load.Done && s.v.isNotEmpty()) { CardGrid("Lossless concerts", s.v.map { (it as Tile).card }) { ConcertField(q) { q = it } }; return }; Column(Modifier.padding(pads())) { PageTop("Lossless concerts"); ConcertField(q) { q = it }; when (s) { is Load.Failed -> Sorry(s.why) { l.again() }; is Load.Done -> Sorry("No concerts found. Bands decide themselves whether their shows may be shared", Icons.Rounded.Stadium, null); else -> Busy() } }; return }
    val all = Concerts.Pick.entries.map { p -> load("concerts:${p.name}") { Concerts.shelf(p) } }
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(22.dp)) { item { PageTop("Lossless concerts"); T("Whole shows in FLAC, many in 24-bit, shared with the bands' blessing. Every detail of the recording arrives.", Type.body, Modifier.padding(horizontal = side(), vertical = 4.dp).widthIn(max = 700.dp), paint.soft, 4); ConcertField(q) { q = it } }; items(all.size) { i -> when (val s = all[i].state.value) { is Load.Done -> ShelfView(s.v); is Load.Failed -> if (i == 0) Sorry(s.why) { all.forEach { it.again() } }; else -> if (i == 0) Ghosts() } } } }
@Composable private fun ConcertField(q: String, f: (String) -> Unit) = Field(q, "Band, place or year", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 8.dp), onChange = f)

// ---- library
@Composable
fun MinePage() { val app = LocalApp.current; val d by app.library.data.collectAsState(); val menu = LocalMenu.current; val p = paint; val form = LocalForm.current; var f by rememberSaveable { mutableIntStateOf(0) }; val kinds = listOf("Playlists", "Albums", "Artists")
    Rows(Modifier.sweep { w -> val n = f + w; if (n in kinds.indices) { f = n; true } else if (n < 0) { app.nav.go(Page.Explore); true } else false }, contentPadding = pads()) {
        item { PageTop("Library", false) { if (form != Form.Tv) { RoundB(Icons.Rounded.FileDownload, "Bring playlists from elsewhere", 44.dp, 23.dp) { app.nav.go(Page.ImportPage()) }; RoundB(Icons.Rounded.Add, "New playlist", 44.dp, 26.dp) { menu(Menu.Name(null)) } }; if (form == Form.Phone && !LocalWide.current) GearB() }
            class B(val t: String, val n: String, val i: ImageVector, val to: Page); val jobs = app.downloads.jobs.size
            val l = listOf(B("Liked", "${d.liked.size} songs", Icons.Rounded.Favorite, Page.Mine2("liked")), B("Downloads", if (jobs > 0) "$jobs on their way" else "${d.downloads.size} songs", Icons.Rounded.DownloadDone, Page.Mine2("downloads")), B("On this device", "Your own files", Icons.Rounded.Folder, Page.Mine2("own")), B("In numbers", "Your listening", Icons.Rounded.Insights, Page.Rotation))
            BoxWithConstraints(Modifier.padding(horizontal = side(), vertical = 8.dp)) { val n = if (maxWidth > 760.dp) 4 else 2; Column(Modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { b -> val sh = RoundedCornerShape(22.dp); Column(Modifier.weight(1f).height(112.dp).tap(sh, grow = 1.03f) { app.nav.go(b.to) }.pane(sh).padding(15.dp)) { Lens(b.i, 35.dp); Spacer(Modifier.weight(1f)); T(b.t, Type.item); T(b.n, Type.small, color = p.soft) } } } } } }
            Spacer(Modifier.height(10.dp)); Segments(kinds, f, Modifier.padding(horizontal = side()).widthIn(max = 460.dp).fillMaxWidth()) { f = it }; Spacer(Modifier.height(10.dp)) }
        if (f == 0) { items(d.playlists.size) { i -> val pl = d.playlists[i]; Row(Modifier.fillMaxWidth().padding(horizontal = side() - 8.dp).tap(RoundedCornerShape(16.dp), sink = 0.985f, hold = { menu(listMenu(app, pl.name, pl.tracks, pl, menu)) }) { app.nav.go(Page.OwnList(pl.id)) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { Cover(pl, 58.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(pl.name, Type.item); T("${pl.tracks.size} songs", Type.small, color = p.soft) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint) } } }
        val s = d.saved.filter { when (f) { 0 -> it.kind == Kind.Playlist || it.kind == Kind.Podcast; 1 -> it.kind == Kind.Album || it.kind == Kind.Concert; else -> it.kind == Kind.Artist } }; items(s.size) { CardRow(s[it]) }
        if (f == 1 && app.server() != null) item { val a = load("server:new", 10) { app.server()!!.albums("newest") }.state.value; if (a is Load.Done) Box(Modifier.padding(top = 16.dp)) { ShelfView(Shelf("On your server", a.v, strap = "YOUR OWN MUSIC")) } }
        if (s.isEmpty() && (f != 0 || d.playlists.isEmpty())) item { Sorry(when (f) { 0 -> "Make your first playlist, or bring yours from another service"; 1 -> "Albums you keep appear here"; else -> "Artists you follow appear here" }, icon(when (f) { 0 -> Kind.Playlist; 1 -> Kind.Album; else -> Kind.Artist }), if (f == 0 && form != Form.Tv) "Bring my playlists" else null) { app.nav.go(Page.ImportPage()) } }
    } }
@Composable
fun MineList(what: String) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; if (what == "own" && app.own == null) LaunchedEffect(Unit) { app.readOwn() }
    val (title, l) = when (what) { "liked" -> "Liked songs" to d.liked; "downloads" -> "Downloads" to d.downloads.values.sortedByDescending { it.at }.map { it.track }; else -> "On this device" to app.own.orEmpty() }; var sort by remember { mutableIntStateOf(0) }; var q by remember { mutableStateOf("") }
    val shown = remember(l, sort, q) { l.filter { q.isBlank() || it.title.contains(q, true) || it.artist.contains(q, true) || it.album?.name.orEmpty().contains(q, true) }.let { x -> when (sort) { 1 -> x.sortedBy { it.title.lowercase() }; 2 -> x.sortedBy { it.artist.lowercase() }; 3 -> x.sortedBy { it.album?.name.orEmpty().lowercase() }; else -> x } } }
    Rows(contentPadding = pads()) { item { val sz = d.downloads.values.sumOf { it.size }; PageTop(title, sub = "${l.size} songs" + if (what == "downloads" && sz > 0) " • ${sz shr 20} MB" else "") { if (what == "own") { if (LocalForm.current != Form.Tv) RoundB(Icons.Rounded.CreateNewFolder, "Add a folder", 44.dp, 23.dp) { app.platform.pickFolder { f -> app.library.settings { it.copy(musicFolders = (it.musicFolders + f).distinct()) }; app.readOwn() } }; RoundB(Icons.Rounded.Refresh, "Look again", 44.dp, 23.dp) { app.readOwn() } } }
            if (l.isNotEmpty()) { BigPlay(shown, title, Modifier.padding(horizontal = side(), vertical = 10.dp)); if (l.size > 12 && LocalForm.current != Form.Tv) Field(q, "Find", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { q = it }; Segments(listOf("Newest", "Title", "Artist", "Album"), sort, Modifier.padding(horizontal = side(), vertical = 8.dp).widthIn(max = 460.dp).fillMaxWidth()) { sort = it } } }
        if (what == "downloads") { val j = app.downloads.jobs; if (j.isNotEmpty()) { item { LoadHead(Modifier.widthIn(max = 900.dp).padding(horizontal = side(), vertical = 10.dp)) }; items(j.size, { "job:" + j[it].track.id }) { i -> Box(Modifier.animateItem().widthIn(max = 900.dp)) { LoadRow(j[i], side() - 8.dp, i == 0) } } }; item { PlaceRow(Modifier.widthIn(max = 900.dp).padding(horizontal = side() - 8.dp, vertical = 10.dp)) } }
        if (what == "own" && app.own == null) item { Busy() } else if (l.isEmpty() && app.downloads.jobs.isEmpty()) item { Sorry(when (what) { "liked" -> "Touch the heart on a song you love"; "downloads" -> "Songs you download play without a network"; else -> "No music files found on this device" }, Icons.Rounded.MusicOff, null) }
        items(shown.size) { i -> val x = if (what == "downloads") d.downloads[shown[i].id] else null; if (x != null) KeptRow(x, side()) { app.player.play(shown, i, title) } else SongRow(shown[i]) { app.player.play(shown, i, title) } } } }

// ---- looking back
@Composable
fun LookBack() { val app = LocalApp.current; val h by app.library.history.collectAsState(); val p = paint; var span by rememberSaveable { mutableIntStateOf(1) }; val days = listOf(7, 30, 365, 36500)
    val l = remember(h.size, span) { app.library.lookBack(System.currentTimeMillis() - days[span] * 86_400_000L) }
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(14.dp)) { item { PageTop("In numbers", sub = "Counted on this device, seen by nobody else"); Spacer(Modifier.height(8.dp)); Segments(listOf("Week", "Month", "Year", "All time"), span, Modifier.padding(horizontal = side()).widthIn(max = 460.dp).fillMaxWidth()) { span = it } }
        if (l.plays == 0) item { Sorry("Play some music, and your story begins here", Icons.Rounded.Insights, null) } else {
            item { val sh = RoundedCornerShape(28.dp); Column(Modifier.fillMaxWidth().padding(horizontal = side()).pane(sh)) { Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) { Tide(0.42f); Column(horizontalAlignment = Alignment.CenterHorizontally) { val m = l.seconds / 60; Rolling(if (m >= 120) "${m / 60} h ${m % 60} min" else "$m min", Type.hero, p.text); T("of music", Type.item, color = p.soft) } }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 15.dp)) { listOf("${l.plays}" to "Songs", "${l.artists.size}" to "Artists", "${l.fresh}" to "New to you", "${l.streak}" to if (l.streak == 1) "Day" else "Days in a row").forEachIndexed { i, (n, t) -> if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(p.line)); Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Rolling(n, Type.head.copy(fontSize = 19.sp), p.text); T(t, Type.small, color = p.faint) } } } } }
            item { Heading("When you listen"); val top = (l.hours.maxOrNull() ?: 1).coerceAtLeast(1); Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 8.dp).height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) { l.hours.forEachIndexed { i, s -> Column(Modifier.weight(1f).semantics(true) { contentDescription = "$i o'clock: ${s / 60} minutes" }, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.fillMaxWidth().height((4 + 82f * s / top).dp).clip(RoundedCornerShape(5.dp)).background(if (s == top) p.accent else p.accent.copy(0.38f))); T(if (i % 6 == 0) "$i" else "", Type.tag, color = p.faint) } } } }
            item { ShelfView(Shelf("Your artists", l.artists.take(15).map { Tile(Card(Kind.Artist, it.id.orEmpty(), it.name, "${it.seconds / 60} min", it.art)) })) }
            item { Heading("Your songs") }; val songs = l.songs.take(50).map { x -> Track(x.id!!, x.name, listOf(Ref(x.sub)), art = x.art, source = if (x.id.length == 11) Source.YouTube else if ("archive.org" in x.id) Source.Archive else Source.File) }; items(songs.size) { i -> SongRow(songs[i], number = i + 1, sub = "${songs[i].artist} • ${l.songs[i].plays} times") { app.player.play(songs, i, "Your songs") } } } } }

// ---- bringing playlists
@Composable
fun ImportView(link: String) { val app = LocalApp.current; val p = paint; var text by remember { mutableStateOf(link) }; val sc = rememberCoroutineScope(); var note by remember { mutableStateOf<String?>(null) }; var done by remember { mutableFloatStateOf(-1f) }; var missed by remember { mutableStateOf<List<Import.Wanted>>(emptyList()) }
    fun go() { sc.launch { note = "Reading…"; missed = emptyList(); try { val f = Import.read(text.trim()); if (f.card != null) { val c = YtMusic.collection(f.card); val all = c.tracks.toMutableList(); var n = c.next; while (n != null && all.size < 5000) { note = "${all.size} songs…"; val (t, m) = YtMusic.collectionMore(n); all += t; n = m.takeIf { t.isNotEmpty() } }; val pl = app.library.create(c.card.title, all); note = null; app.nav.back(); app.nav.go(Page.OwnList(pl.id)) } else {
            val got = arrayOfNulls<Track>(f.wanted.size); var k = 0; done = 0f; f.wanted.indices.chunked(4).forEach { c -> coroutineScope { c.map { i -> launch { got[i] = runCatching { f.wanted[i].let { YtMusic.match(it.title, it.artist, it.seconds) } }.getOrNull() } } }; k += c.size; done = k.toFloat() / f.wanted.size; note = "“${f.name}”: found ${got.count { it != null }} of ${f.wanted.size}" }
            val pl = app.library.create(f.name, got.filterNotNull()); missed = f.wanted.filterIndexed { i, _ -> got[i] == null }; done = -1f; note = "“${pl.name}” is in your library: ${pl.tracks.size} of ${f.wanted.size} songs"; if (missed.isEmpty()) { app.nav.back(); app.nav.go(Page.OwnList(pl.id)) } } } catch (e: CancellationException) { throw e } catch (e: Exception) { done = -1f; note = plain(e) } } }
    LaunchedEffect(Unit) { if (link.isNotEmpty()) go() }
    Rows(contentPadding = pads()) { item { PageTop("Bring your music"); Column(Modifier.padding(horizontal = side()).widthIn(max = 760.dp)) { T("Paste the link of a public playlist or album from Spotify, Apple Music, Deezer, Tidal, JioSaavn or YouTube. A list of songs works as well, one “Artist - Song” on each line, or the CSV that other tools export.", Type.body, color = p.soft, lines = 8); Spacer(Modifier.height(16.dp)); Field(text, "Link or list", Modifier.fillMaxWidth(), Icons.Rounded.Link, lines = 6) { text = it }; Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Pill("Bring it here", Icons.Rounded.FileDownload, true, true) { if (done < 0) go() }; Pill("From a file", Icons.Rounded.FileOpen, big = true) { app.platform.pickText { text = it; go() } } }; note?.let { Spacer(Modifier.height(18.dp)); T(it, Type.item, lines = 3) }; if (done >= 0) { Spacer(Modifier.height(12.dp)); Filling(done, "Looking for your songs", Modifier.fillMaxWidth()) }; if (missed.isNotEmpty()) { Spacer(Modifier.height(16.dp)); T("Not found:", Type.item); missed.take(50).forEach { T("${it.artist} - ${it.title}", Type.small, color = p.soft) } } } } } }

// ---- settings
val Accents = listOf(null, 0xFFFF7A45, 0xFFFF4D6D, 0xFFE0368C, 0xFFA855F7, 0xFF5B6CFF, 0xFF1FA2FF, 0xFF14B8A6, 0xFF22B455, 0xFFE5B100)
internal val Regions = listOf("IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia", "AE" to "United Arab Emirates", "PK" to "Pakistan", "BD" to "Bangladesh", "NP" to "Nepal", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy", "NL" to "Netherlands", "SE" to "Sweden", "BR" to "Brazil", "MX" to "Mexico", "JP" to "Japan", "KR" to "South Korea", "ID" to "Indonesia", "TR" to "Turkey", "ZA" to "South Africa", "NG" to "Nigeria", "EG" to "Egypt", "SA" to "Saudi Arabia", "SG" to "Singapore", "PH" to "Philippines", "PL" to "Poland", "PT" to "Portugal")
internal val Looks = listOf("System", "Dark", "Black", "Light")
internal fun round20(v: Float) = (v * 20).roundToInt() / 20f
@Composable fun LicencesView() { val app = LocalApp.current; val t = remember { app.platform.licences().split("\n\n") }; Rows(contentPadding = pads()) { item { PageTop("Open-source licences") }; items(t.size) { Box(Modifier.focusable()) { T(t[it], Type.small, Modifier.padding(horizontal = side(), vertical = 6.dp), paint.soft, 1000) } } } }
