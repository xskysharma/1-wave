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
import app.bbmplay.data.Card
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

/** The listening of the last [days], worked out beside the screen; until then the last answer stays. */
private val looks = HashMap<Int, Library.Look>(); private val rooted = HashMap<String, List<String>>()
@Composable private fun look(days: Int, n: Int): Library.Look { val app = LocalApp.current; val v by produceState(looks[days] ?: Library.Look(0, 0, emptyList(), emptyList(), List(24) { 0 }, emptyMap(), 0, 0), days, n) { value = withContext(Dispatchers.Default) { app.library.lookBack(System.currentTimeMillis() - days * 86_400_000L) }.also { looks[days] = it } }; return v }

@Composable
fun PageView(page: Page, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    when (page) {
        Page.Home -> HomePage(); Page.Explore -> ExplorePage(); Page.Mine -> MinePage()
        is Page.Opened -> OpenedPage(page.card); is Page.ArtistPage -> ArtistView(page); is Page.Listing -> ListingPage(page.title, page.more); is Page.Mine2 -> MineList(page.what); is Page.OwnList -> OwnListPage(page.id)
        Page.RadioPage -> RadioView(); Page.ConcertsPage -> ConcertsView(); Page.Studio -> StudioView(Modifier.widthIn(max = 1560.dp), PaddingValues(top = LocalHead.current + 14.dp, bottom = LocalFoot.current + 24.dp)); Page.Rotation -> LookBack(); Page.SettingsPage -> SettingsView(); is Page.ImportPage -> ImportView(page.link); is Page.ImportSong -> ImportSongView(page.want); Page.Licences -> LicencesView(); Page.About -> AboutView()
    }
}
@Composable fun pads() = PaddingValues(top = LocalHead.current + 12.dp, bottom = LocalFoot.current + 28.dp)

/** The name of the page; pages opened from others get a way back. */
@Composable
fun PageTop(title: String, back: Boolean = true, sub: String? = null, end: (@Composable RowScope.() -> Unit)? = null) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back && LocalForm.current != Form.Tv && !LocalWays.current) { RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = paint.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) { T(title, if (LocalLibraryRail.current) Type.title.copy(fontSize = 38.sp, lineHeight = 44.sp) else Type.title, Modifier.semantics { heading() }); if (sub != null) T(sub, Type.small, color = paint.soft) }
        if (end != null) Stands { end() }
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
    val app = LocalApp.current
    val data by app.library.data.collectAsState()
    val country = data.settings.region ?: app.platform.country
    val language = data.settings.language ?: app.platform.language
    key(country, language) { HomeFeed("$country:$language") }
}

@Composable
private fun HomeFeed(regionKey: String) {
    val menu = LocalMenu.current; val app = LocalApp.current; val d by app.library.data.collectAsState(); val hist by app.library.history.collectAsState(); val form = LocalForm.current; val st = rememberLazyListState(); val sc = rememberCoroutineScope()
    var refresh by rememberSaveable(regionKey) { mutableLongStateOf(0L) }
    val market = if (refresh == 0L) regionKey else regionKey + ":" + refresh
    fun reloadHome() { refresh = System.nanoTime() }
    var seenRise by rememberSaveable { mutableIntStateOf(app.nav.rise) }
    LaunchedEffect(app.nav.rise) { if (seenRise != app.nav.rise) { seenRise = app.nav.rise; st.scrollToItem(0); reloadHome() } }

    var mood by remember(app.nav.rise) { mutableStateOf<Mood?>(null) }
    // An upright phone shows little at first; the whole feed comes when it is asked for, or with a mood.
    var whole by rememberSaveable(app.nav.rise) { mutableStateOf(false) }; val calm = (phoneLook() || LocalLibraryRail.current) && !whole && mood == null
    val selected = mood; val podcasts = selected?.title?.startsWith("Podcast", ignoreCase = true) == true
    val home = load("home:$market:${selected?.params}") { YtMusic.home(selected?.params) }; val chips = remember(regionKey) { mutableStateListOf<Mood>() }
    val later = remember(home.state, home.state.value) { mutableStateListOf<Shelf>() }; var next by remember(home.state, home.state.value) { mutableStateOf((home.state.value as? Load.Done)?.v?.next) }; var busy by remember(home.state) { mutableStateOf(false) }
    (home.state.value as? Load.Done)?.v?.chips?.let { c -> LaunchedEffect(c) { if (chips.isEmpty() || mood == null && c.isNotEmpty() && chips.toList() != c) { chips.clear(); chips += c } } }
    val lately = look(45, hist.size); val repeat = remember(lately) { lately.songs.filter { it.plays > 1 && it.id?.length == 11 }.take(12).map { x -> Track(x.id!!, x.name, listOf(Ref(x.sub)), art = x.art) } }
    val seed = remember(hist.size / 5) { hist.takeLast(40).filter { it.i.length == 11 }.groupBy { it.a }.maxByOrNull { it.value.size }?.value?.last() }
    // A page of songs one has not heard yet, near to all that one loves; made anew each morning, afternoon and evening.
    val rk = "$market ${hist.size / 12} ${d.liked.size / 6} ${LocalDate.now()} ${LocalTime.now().hour / 6} ${d.settings.learns}"; val roots by produceState(rooted[rk] ?: emptyList(), rk) { value = rooted[rk] ?: (if (d.settings.learns && hist.size + d.liked.size >= 6) withContext(Dispatchers.Default) { app.library.taste().seeds(3) } else emptyList()).also { rooted[rk] = it } }
    val country = regionKey.substringBefore(':')
    val local = regionName(country)
    val charts = if (selected == null) load("charts:$market") { YtMusic.charts() } else null
    // What Explore shows as new; asked for once Home itself stands, and kept for both.
    val fresh = if (phoneLook() && selected == null && home.state.value is Load.Done) (load("explore:$market") { YtMusic.explore() }.state.value as? Load.Done)?.v?.shelves?.firstOrNull { it.more?.browse?.contains("new_releases") == true && it.entries.size > 2 } else null
    val favourites = d.settings.favouriteArtists
    var editing by rememberSaveable { mutableStateOf(false) }
    val choosing = !d.settings.welcomed || editing
    val draft = remember(favourites, choosing) { mutableStateOf(favourites) }
    OnBack(choosing && (form != Form.Tv || editing)) {
        draft.value = favourites
        editing = false
        if (!d.settings.welcomed) app.library.settings { it.copy(welcomed = true) }
        sc.launch { st.scrollToItem(0) }
    }
    fun sifted(l: List<Shelf>): List<Shelf> = Tongues.chosen(d.settings).let { c -> if (c.isEmpty()) l else l.map { Tongues.sift(it, d, c) }.filter { it.entries.isNotEmpty() } }
    val playingNow = app.player.queue.collectAsState().value.current != null
    val rail = LocalLibraryRail.current; val tv = form == Form.Tv
    val stage = (rail || tv) && !choosing && selected == null
    // One large picture opens the page: the first album of the feed, or one of the user's own.
    val featured = remember(stage, home.state.value, d.saved, d.settings.tongues) {
        if (!stage) emptyList() else {
            val feed = sifted((home.state.value as? Load.Done)?.v?.shelves.orEmpty())
            (feed.asSequence().flatMap { it.entries.asSequence() }
                .filterIsInstance<Tile>().map { it.card } + d.saved.asSequence())
                .filter { it.kind == Kind.Album && !it.art.isNullOrBlank() }
                .distinctBy { it.title to it.subtitle }.take(12).map { Tile(it) }.toList()
        }
    }
    val refreshing = refresh != 0L && home.state.value is Load.Busy
    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = { if (!refreshing) reloadHome() },
        modifier = Modifier.fillMaxSize(), state = pull,
        // Without a finger to pull it, the ring only shows while something is loading.
        indicator = { if (form == Form.Phone || refreshing) androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter)) }
    ) {
    val gap = if (LocalLow.current) 24.dp else 34.dp
    // While the player card is in sight, the small player at the foot would only say the same again.
    val card = phoneLook() && !LocalLow.current && LocalPage.current; val told by remember(st) { derivedStateOf { st.layoutInfo.visibleItemsInfo.any { it.key == "own" && it.offset + 120 > 0 } } }
    if (card) { LaunchedEffect(told) { app.nav.told = told }; DisposableEffect(Unit) { onDispose { app.nav.told = false } } }
    if (phoneLook()) Rows(Modifier.fillMaxSize(), st, pads(), verticalArrangement = Arrangement.spacedBy(gap)) {
        val shelves = sifted((home.state.value as? Load.Done)?.v?.shelves.orEmpty())
        val kept = d.saved.filter { it.kind == Kind.Playlist }.take(12)
        val lead = if (mood != null || kept.isNotEmpty() || d.playlists.isNotEmpty()) null else shelves.firstOrNull { s -> s.entries.count { it is Tile && it.card.kind != Kind.Artist && !it.card.art.isNullOrBlank() } > 2 }
        val edit = { editing = true; sc.launch { st.scrollToItem(0) }; Unit }
        // Greeting and player are one head: what stands wider apart begins below them.
        item("greeting") { Box(Modifier.layout { m, c -> val x = m.measure(c); val less = (gap - (if (gap < 26.dp) gap else 26.dp)).roundToPx(); layout(x.width, x.height - less) { x.place(0, 0) } }) { if (LocalWide.current) HomeHead() else PhoneGreeting { HomeUpdates() } } }
        if (choosing) item("artist-picker") {
            val options = remember(shelves, lately) {
                lately.artists.map { Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art) } +
                    shelves.flatMap { it.entries }.filterIsInstance<Tile>().map { it.card }.filter { it.kind == Kind.Artist }
            }
            ArtistPicker(favourites, options, regionKey, draft) { chosen ->
                app.library.settings { it.copy(welcomed = true, favouriteArtists = chosen) }
                editing = false
            }
        }
        // What is one's own stands right under the greeting: the three lists and the song, as one block.
        item("own") { Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { ContinueCard(); PhoneQuick(d) } }
        if (chips.isNotEmpty()) item("moods") { PhoneMoodLine(chips, chips.indexOf(mood)) { i -> mood = i?.let(chips::getOrNull) } }
        if (mood == null) {
            // One's own lists come first; who has none finds the first covers of the feed here, and not again further down.
            if (kept.isNotEmpty() || d.playlists.isNotEmpty()) item("playlists") { PhonePlaylists(d.playlists.take(12), kept) } else if (lead != null) item("lead") { PhoneShelf(lead) }
            if (!choosing) {
                val known = (favourites + lately.artists.map { Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art) }).distinctBy { it.title.lowercase() }.take(16)
                item("artists") { PhoneArtists(known, favourites.isEmpty(), edit) { a, w -> ArtistCircle(a, false, w) { app.open(a) } } }
            }
            if (fresh != null) item("new-releases") { PhoneShelf(fresh.copy(title = "New releases")) }
            // The page ends soon: what one played last and one list made for the listener. All the rest waits behind "Show more".
            val mix = !choosing && favourites.isNotEmpty(); val chart = ((charts?.state?.value as? Load.Done)?.v?.shelves)?.let { l -> l.firstOrNull { shelf -> shelf.entries.any { it is Song } } ?: l.firstOrNull { it.entries.isNotEmpty() } }; val noneMade = !mix && roots.isEmpty() && seed == null
            val near: @Composable () -> Unit = { seed?.let { BecauseYouPlayed(it.i, it.a, market, d.hidden) { s -> PhoneShelf(s) } } }; val new: @Composable () -> Unit = { NewForYou(roots, market) { PhoneShelf(it) } }
            // What has nothing to show leaves no gap either.
            if (d.recent.isNotEmpty() || !noneMade) item("recent-artwork") { Column(verticalArrangement = Arrangement.spacedBy(gap)) { PhoneRecents(d.recent)
                if (mix) PersonalMix(favourites, market, quiet = true) { PhoneShelf(it) } else if (roots.isNotEmpty()) new() else near() } }
            if (whole && (mix && roots.isNotEmpty() || seed != null && (mix || roots.isNotEmpty()))) item("made") { Column(verticalArrangement = Arrangement.spacedBy(gap)) { if (mix && roots.isNotEmpty()) new(); if (mix || roots.isNotEmpty()) near() } }
            if (chart != null && (whole || noneMade)) item("country:$market") { PhoneShelf(chart.copy(title = chart.title + " · " + local)) }
            if (whole && repeat.size >= 6) item("repeat") { PhoneShelf(Shelf("On repeat", repeat.map { Song(it) })) }
        }
        if (podcasts) item("podcasts") {
            val world = load("podcast-world:$market", 180) { YtMusic.worldPodcasts(selected?.params) }
            when (val result = world.state.value) {
                Load.Busy -> Busy()
                is Load.Failed -> Sorry("Couldn’t load international podcasts") { world.again() }
                is Load.Done -> Column(verticalArrangement = Arrangement.spacedBy(26.dp)) { result.v.forEach { PhoneShelf(it) } }
            }
        }
        when (val s = home.state.value) {
            Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { home.again() } }
            is Load.Done -> { val l = sifted(s.v.shelves + later).filter { it !== lead && it != lead }; if (calm) { if (l.isNotEmpty() || repeat.size >= 6) item("more") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Pill("Show more", Icons.Rounded.KeyboardArrowDown) { whole = true } } } } else { items(l.size) { PhoneShelf(l[it]) }; if (next != null) item { Busy() } } }
        }
    } else if (rail) Rows(Modifier.fillMaxSize(), st, pads(), verticalArrangement = Arrangement.spacedBy(38.dp)) {
        // A window says little: one row of covers, two short lists, the singers, and one list made for the listener. All the rest waits behind "Show more".
        val done = (home.state.value as? Load.Done)?.v; val shelves = sifted(done?.shelves.orEmpty())
        item { HomeHead() }
        if (choosing) item("artist-picker") {
            val options = remember(shelves, lately) { lately.artists.map { Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art) } + shelves.flatMap { it.entries }.filterIsInstance<Tile>().map { it.card }.filter { it.kind == Kind.Artist } }
            ArtistPicker(favourites, options, regionKey, draft) { chosen -> app.library.settings { it.copy(welcomed = true, favouriteArtists = chosen) }; editing = false }
        }
        if (!playingNow) item("current-track") { ContinueCard() }
        val chart = (charts?.state?.value as? Load.Done)?.v?.shelves?.firstOrNull { s -> s.entries.count { it is Song } > 4 }
        if (mood == null) {
            if (featured.isNotEmpty()) item("album-rail") { ShelfView(Shelf("Featured albums", featured)) }
            val lists = listOfNotNull(Shelf("Recently played", d.recent.distinctBy { it.id }.take(5).map { Song(it) }).takeIf { it.entries.size > 2 }, chart?.copy(title = chart.title + " · " + local, strap = null), Shelf("On repeat", repeat.map { Song(it) }).takeIf { repeat.size > 2 }).take(2)
            if (lists.isNotEmpty()) item("two-lists") { ShortLists(lists) }
            if (!choosing) {
                val known = (favourites + lately.artists.map { Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art) }).distinctBy { it.title.lowercase() }.take(16)
                item("artists") { Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = side()), verticalAlignment = Alignment.CenterVertically) {
                        T(if (favourites.isEmpty()) "Make it yours" else "Your artists", Type.head.copy(fontSize = 22.sp, lineHeight = 28.sp), Modifier.weight(1f))
                        Pill(if (favourites.isEmpty()) "Pick artists" else "Edit") { editing = true; sc.launch { st.scrollToItem(0) } }
                    }
                    if (known.isNotEmpty()) LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = side() - 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(known.size) { i -> ArtistCircle(known[i], false, 104.dp) { app.open(known[i]) } } }
                } }
                if (favourites.isNotEmpty()) item("artist-mix") { PersonalMix(favourites, market, quiet = true) }
            }
        }
        if (!calm) {
            if (chips.isNotEmpty()) item("moods") { Chips(chips.map { it.title }, chips.indexOf(mood)) { i -> mood = if (mood == chips[i]) null else chips[i] } }
            if (mood == null) {
                if (roots.isNotEmpty()) item { NewForYou(roots, market) { ShelfView(it) } }
                if (seed != null) item { BecauseYouPlayed(seed.i, seed.a, market, d.hidden) { ShelfView(it) } }
            }
        }
        if (podcasts) item { val world = load("podcast-world:$market", 180) { YtMusic.worldPodcasts(selected?.params) }
            when (val result = world.state.value) { Load.Busy -> Busy(); is Load.Failed -> Sorry("Couldn’t load international podcasts") { world.again() }; is Load.Done -> Column(verticalArrangement = Arrangement.spacedBy(38.dp)) { result.v.forEach { ShelfView(it) } } } }
        when (val s = home.state.value) {
            Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { home.again() } }
            is Load.Done -> { val l = sifted(s.v.shelves + later); if (calm) { if (l.isNotEmpty() || chips.isNotEmpty()) item("more") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Pill("Show more", Icons.Rounded.KeyboardArrowDown) { whole = true } } } } else { items(l.size) { ShelfView(l[it]) }; if (next != null) item { Busy() } } }
        }
    }
else
    Rows(Modifier.fillMaxSize(), st, pads(), verticalArrangement = Arrangement.spacedBy(if (LocalLow.current) 14.dp else if (form == Form.Phone) 26.dp else 20.dp)) {
        item { HomeHead() }
        if (choosing) item("artist-picker") {
            val shelves = (home.state.value as? Load.Done)?.v?.shelves.orEmpty()
            val options = remember(shelves, lately) {
                lately.artists.map { Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art) } +
                    shelves.flatMap { it.entries }.filterIsInstance<Tile>().map { it.card }.filter { it.kind == Kind.Artist }
            }
            ArtistPicker(favourites, options, regionKey, draft) { chosen ->
                app.library.settings { it.copy(welcomed = true, favouriteArtists = chosen) }
                editing = false
            }
        }
        // The song that plays is in the bar at the foot of a large screen, and is not shown a second time.
        if (!(tv && playingNow)) item("current-track") { ContinueCard() }
        if (featured.isNotEmpty()) {
            item("album-stage") { AlbumStage(featured.first().card) }
            if (featured.size > 1) item("album-rail") {
                ShelfView(Shelf("Featured albums", featured.drop(1)), poster = true)
            }
        }
        item("quick-access") { if (form == Form.Phone) PhoneQuick(d) else QuickGrid(d) }
        if (!choosing && selected == null) {
            item("preferences") {
                Row(Modifier.fillMaxWidth().padding(horizontal = side()), verticalAlignment = Alignment.CenterVertically) {
                    T(if (favourites.isEmpty()) "Make it yours" else "Your artists", Type.head.copy(fontSize = 22.sp, lineHeight = 28.sp), Modifier.weight(1f).padding(start = if (tv) 4.dp else 0.dp))
                    Pill(if (favourites.isEmpty()) "Pick artists" else "Edit") {
                        editing = true
                        sc.launch { st.scrollToItem(0) }
                    }
                }
            }
            if (favourites.isNotEmpty()) {
                item("chosen-artists") {
                    val lead = remember { FocusRequester() }
                    LazyRow(if (tv) Modifier.lane().focusRestorer(lead) else Modifier, contentPadding = PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(if (tv) 22.dp else 14.dp)) {
                        items(favourites.size) { i ->
                            val artist = favourites[i]
                            Box(if (i == 0) Modifier.focusRequester(lead) else Modifier) { ArtistCircle(artist, false, if (tv) 104.dp else 72.dp) { app.open(artist) } }
                        }
                    }
                }
                item("artist-mix") { PersonalMix(favourites, market) }
            }
        }
        if (mood == null) {
            val artists = lately.artists.filterNot { a -> favourites.any { it.title.equals(a.name, true) } }.take(12)
            if (artists.isNotEmpty()) item("top-artists") {
                ShelfView(Shelf("Top artists", artists.map { Tile(Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art)) }),
                    tile = if (form == Form.Phone) 92.dp else 120.dp)
            }
            val album = (home.state.value as? Load.Done)?.v?.shelves?.asSequence()
                ?.flatMap { it.entries.asSequence() }?.filterIsInstance<Tile>()?.map { it.card }
                ?.firstOrNull { it.kind == Kind.Album && it.art != null }
            if (album != null && featured.isEmpty()) item("featured-album") {
                val shape = RoundedCornerShape(26.dp)
                Column {
                    Heading("Featured album")
                    Box(Modifier.padding(horizontal = side()).fillMaxWidth().height(if (form == Form.Phone) 166.dp else 210.dp)
                        .raisedCard(shape).tap(shape, label = "Open " + album.title) { app.open(album) }) {
                        Art(album.art, Modifier.fillMaxSize(), shape, 960)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.84f)))))
                        Row(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                T(album.title, Type.head, color = Color.White, lines = 2)
                                if (album.subtitle.isNotBlank()) T(album.subtitle, Type.small, color = Color.White.copy(.86f))
                            }
                            Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 30.dp, Color.White)
                        }
                    }
                }
            }
            if (d.recent.isNotEmpty()) item("recent-artwork") { RecentCovers(d.recent) }
        }

        if (chips.isNotEmpty()) item { Chips(chips.map { it.title }, chips.indexOf(mood)) { i -> mood = if (mood == chips[i]) null else chips[i] } }
        if (mood == null) {
            val regional = (charts?.state?.value as? Load.Done)?.v?.shelves
            val chart = regional?.firstOrNull { shelf -> shelf.entries.any { it is Song } }
                ?: regional?.firstOrNull { it.entries.isNotEmpty() }
            if (chart != null) item("country:$market") {
                ShelfView(chart.copy(title = chart.title + " · " + local, strap = null))
            }

            if (repeat.size >= 6) item { ShelfView(Shelf("On repeat", repeat.map { Song(it) }, strap = "YOUR LAST WEEKS")) }
            if (roots.isNotEmpty()) item { NewForYou(roots, market) { ShelfView(it) } }
            if (seed != null) item { BecauseYouPlayed(seed.i, seed.a, market, d.hidden) { ShelfView(it) } }
        }
        if (podcasts) item {
            val world = load("podcast-world:$market", 180) { YtMusic.worldPodcasts(selected?.params) }
            when (val result = world.state.value) {
                Load.Busy -> Busy()
                is Load.Failed -> Sorry("Couldn’t load international podcasts") { world.again() }
                is Load.Done -> Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    result.v.forEach { ShelfView(it) }
                }
            }
        }
        when (val s = home.state.value) {
            Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { home.again() } }
            is Load.Done -> { val l = sifted(s.v.shelves + later); items(l.size) { ShelfView(l[it]) }; if (next != null) item { Busy() } }
        }
    }
    }
    key(home.state) { val pageScope = rememberCoroutineScope(); NearEnd(st, next.takeIf { !calm }) { val n = next; if (n != null && !busy && !calm) { busy = true; pageScope.launch { try { val f = withContext(Dispatchers.Default) { YtMusic.feedMore(n) }; later += f.shelves; next = f.next.takeIf { f.shelves.isNotEmpty() } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } } }
}

@Composable
private fun NewForYou(roots: List<String>, market: String, show: @Composable (Shelf) -> Unit) {
    val app = LocalApp.current
    val found = load("foryou:$market:${roots.joinToString()}:${LocalApp.current.library.data.collectAsState().value.settings.tongues.joinToString()}", 6 * 60) {
        val d = app.library.data.value; val tongues = Tongues.chosen(d.settings)
        val taste = app.library.taste()
        val lists = roots.map { runCatching { YtMusic.radio(it).tracks }.getOrDefault(emptyList()) }
        taste.order((0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }.filterNot(taste::known).filter { Tongues.fits(it, d, tongues) }).take(24)
    }.state.value
    if (found is Load.Done && found.v.size > 5) show(Shelf("New for you", found.v.map { Song(it) }, strap = "LEARNED FROM YOUR LISTENING"))
}
@Composable
private fun BecauseYouPlayed(id: String, artist: String, market: String, hidden: Set<String>, show: @Composable (Shelf) -> Unit) {
    val found = load("because:$market:$id", 24 * 60) { YtMusic.radio(id).tracks.filter { it.id != id && it.id !in hidden } }.state.value
    val d by LocalApp.current.library.data.collectAsState(); val tongues = Tongues.chosen(d.settings); val l = if (found is Load.Done) found.v.filter { Tongues.fits(it, d, tongues) }.take(24) else emptyList()
    if (l.size > 5) show(Shelf("Because you played $artist", l.map { Song(it) }, strap = "MADE HERE, FOR YOU"))
}

/** The queue is restored before playback starts. Never start audio just by opening Home. */
/** Two short lists side by side: what one played last, and what is played a lot. */
@Composable
private fun ShortLists(lists: List<Shelf>) { val app = LocalApp.current; val m = side()
    Row(Modifier.fillMaxWidth().padding(horizontal = m), horizontalArrangement = Arrangement.spacedBy(36.dp)) { lists.forEach { s -> val songs = remember(s) { s.entries.filterIsInstance<Song>().map { it.track }.take(24) }
        Column(Modifier.weight(1f)) { Heading(s.title, pad = 0.dp, more = s.more?.let { m -> { app.nav.go(if (m.browse.startsWith("VL")) Page.Opened(Card(Kind.Playlist, m.browse, s.title, params = m.params)) else Page.Listing(s.title, m)) } }); Spacer(Modifier.height(Air.head))
            Column(Modifier.layout { x, c -> val by = Air.inner.roundToPx(); val w = x.measure(c.copy(minWidth = c.maxWidth + by, maxWidth = c.maxWidth + by)); layout(c.maxWidth, w.height) { w.place(-by, 0) } }) { songs.take(5).forEachIndexed { i, t -> SongRow(t, pad = 8.dp) { app.player.play(songs, i, s.title, after = After.Similar) } } } } } }
}

@Composable
private fun RecentCovers(recent: List<Track>) {
    val app = LocalApp.current
    val menu = LocalMenu.current
    val picks = remember(recent) { recent.asSequence().distinctBy { it.id }.take(16).toList() }
    val state = rememberLazyListState()
    val snap = rememberSnapFlingBehavior(state)
    val p = paint
    Column {
        Steps(state, LocalForm.current == Form.Desk && LocalWide.current, false) { Heading("Recently played") }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = ((maxWidth - side() * 2 - 14.dp) / 2).coerceIn(116.dp, 188.dp)
            LazyRow(Modifier.grab(state, true, fling = snap), state = state, flingBehavior = snap, contentPadding = PaddingValues(horizontal = side(), vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(picks.size, key = { picks[it].id }) { i ->
                    val track = picks[i]
                    val sh = RoundedCornerShape(20.dp)
                    // The cover with its name below. A long press or a right click opens the menu.
                    Column(Modifier.width(w).tap(sh, label = track.title, hold = { menu(Menu.ForSong(track)) }) {
                        app.player.play(picks, i, "Play it again")
                    }) {
                        Art(track.art, Modifier.fillMaxWidth().aspectRatio(1f), sh, 448)
                        Spacer(Modifier.height(9.dp))
                        T(track.title, Type.item.copy(fontSize = 14.sp))
                        T(track.artist, Type.small.copy(fontSize = 12.5.sp), color = p.soft)
                    }
                }
            }
        }
    }
}

/** An album across the whole page: its cover, and its colours melted behind it. On a television it is one single place for the remote. */
@Composable
private fun AlbumStage(album: Card) {
    val app = LocalApp.current; val tv = LocalForm.current == Form.Tv; val menu = LocalMenu.current; val shape = RoundedCornerShape(26.dp)
    val dark = Color(0xFF0C0C10); var asked by remember(album.id) { mutableStateOf(false) }; val glow = rememberGlow(true)
    // The picture lies at the right and melts into its own colour, on which the words stand. One picture and two runs of colour: light enough for any television.
    val tones = rememberTones(album.art) ?: Violet; val base = calm(androidx.compose.ui.graphics.lerp(tones.glow, dark, .26f), .11f); val far = calm(androidx.compose.ui.graphics.lerp(tones.second, dark, .46f), .07f); val high = if (tv) 192.dp else 288.dp
    Box(Modifier.padding(horizontal = side()).fillMaxWidth().height(high).tap(shape, sink = 0.99f, label = "Open " + album.title, hold = { menu(Menu.ForCard(album)) }) { app.open(album) }.clip(shape).drawBehind { drawRect(Brush.horizontalGradient(listOf(far, base), 0f, size.width - high.toPx() * 1.5f)) }) {
        Art(album.art, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(high * 1.5f), androidx.compose.ui.graphics.RectangleShape, 960)
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(high * 1.5f + 1.dp).background(Brush.horizontalGradient(0f to base, .10f to base.copy(.96f), .42f to base.copy(.52f), .80f to base.copy(.08f), 1f to Color.Transparent)))
        Row(Modifier.fillMaxSize().padding(horizontal = if (tv) 30.dp else 38.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.fillMaxWidth(if (tv) .66f else .60f)) {
                T("Featured album", Type.small, color = Color.White.copy(.78f))
                T(album.title, Type.hero.copy(fontSize = if (tv) 40.sp else 46.sp, lineHeight = if (tv) 44.sp else 50.sp, letterSpacing = (-1).sp), Modifier.padding(top = 4.dp), Color.White, 2)
                if (album.subtitle.isNotBlank()) T(album.subtitle, Type.item.copy(fontWeight = FontWeight.Medium), Modifier.padding(top = 6.dp), Color.White.copy(.84f))
                if (!tv) Row(Modifier.padding(top = 20.dp).height(44.dp).tap(CircleShape, label = "Play " + album.title) {
                    if (!asked) { asked = true; app.scope.launch { try { app.player.play(openCard(app, album).tracks, 0, album.title) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { app.say("That didn't load") } finally { asked = false } } }
                }.semantics { contentDescription = "Play " + album.title }.glowing(glow, true).padding(start = 16.dp, end = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (asked) LoadMark(20.dp, glow.ink) else Ic(Icons.Rounded.PlayArrow, 20.dp, glow.ink); T("Play", Type.item.copy(fontSize = 15.sp), Modifier.padding(start = 9.dp), glow.ink)
                }
            }
        }
    }
}

@Composable
private fun HomeUpdates() {
    val app = LocalApp.current
    val u = app.updates
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        if (checking) LoadMark(22.dp, paint.text)
        else RoundB(Icons.Rounded.SystemUpdateAlt, "Check for updates", 44.dp, 22.dp) {
            if (u.found != null) u.shown = true
            else if (!checking) {
                checking = true
                scope.launch {
                    try {
                        u.look(false)
                        if (u.found == null) app.say(u.note ?: "No update available")
                    } finally { checking = false }
                }
            }
        }
        Dot(Modifier.align(Alignment.TopEnd).padding(3.dp))
    }
}

@Composable
private fun ContinueCard() {
    val options = LocalMenu.current
    val app = LocalApp.current
    val q by app.player.queue.collectAsState()
    val state by app.player.state.collectAsState()
    val library by app.library.data.collectAsState()
    val current = q.current
    val recent = library.recent
    val song = current ?: recent.firstOrNull() ?: return
    val playing = current != null && state.playing
    val shape = RoundedCornerShape(26.dp)
    val p = paint
    val large = LocalWide.current || LocalForm.current == Form.Tv
    val cover = RoundedCornerShape(if (large) 18.dp else 14.dp)
    val title = remember(song) { playerCredits(song).first }
    Column(Modifier.padding(horizontal = side()).fillMaxWidth()
        .raisedCard(shape, crisp = true)
        .padding(horizontal = if (large) 16.dp else 12.dp)
        .padding(top = if (large) 12.dp else 10.dp, bottom = if (current == null || song.live) { if (large) 12.dp else 10.dp } else 3.dp)) {
        Row(Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically) {
        val openSong = { if (current == null) app.continueListening(); app.nav.show(); Unit }
        val area = Modifier.weight(1f).padding(end = if (large) 16.dp else 0.dp)
        Row(if (current == null) area.tap(cover, label = "Open player, $title", onClick = openSong)
            else area.seekSurface(song, "Open player, $title", single = openSong), verticalAlignment = Alignment.CenterVertically) {
            Art(song.art, Modifier.size(if (large) 108.dp else 60.dp), cover, 320)
            Column(Modifier.weight(1f).padding(horizontal = if (large) 20.dp else 12.dp)) {
                T(if (song.live) { if (playing) "ON AIR" else if (current == null) "LIVE RADIO" else "LIVE RADIO • PAUSED" } else if (playing) "NOW PLAYING" else if (current == null) "CONTINUE LISTENING" else "PAUSED", Type.tag, color = p.soft)
                T(title, if (large) Type.title else Type.head.copy(fontSize = 19.sp, lineHeight = 23.sp), lines = 2)
                val length = if (!large && current == null && !song.live && song.seconds > 0) time(song.seconds * 1000L) else ""
                val subtitle = listOf(song.artist.ifBlank { song.album?.name.orEmpty() }, length).filter { it.isNotBlank() }.joinToString(" • ")
                if (subtitle.isNotBlank()) T(subtitle, Type.small, Modifier.padding(top = 3.dp), p.soft)
            }
        }
        if (current != null && !song.live) {
            Heart(song, 44.dp)
            RoundB(Icons.Rounded.MoreHoriz, "Song options", 44.dp, 23.dp) { options(Menu.ForSong(song, playing = true)) }
        } else if (softKeys()) { val g = rememberGlow(); val size = if (large) 58.dp else 48.dp
            Box(Modifier.size(size).tap(CircleShape, sink = 0.90f) { if (playing) app.player.pause() else app.continueListening() }.semantics { contentDescription = if (playing) "Pause" else "Play" }.glowing(g), contentAlignment = Alignment.Center) { Morph(playing, size * 0.46f, g.ink) }
        } else RoundB(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (playing) "Pause" else "Play", if (large) 58.dp else 48.dp,
            if (large) 30.dp else 25.dp, p.onFill, p.fill, Modifier.lifted()) {
            if (playing) app.player.pause() else app.continueListening()
        }
    }
        if (current != null && !song.live) key(song.id, q.index) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (large) 10.dp else 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WaveBar(tall = if (large) 36.dp else 30.dp)
                PlayerTransport(null, !large)
            }
        } else if (large && !song.live && song.seconds > 0) {
            T(time(song.seconds * 1000L), Type.tag, Modifier.padding(top = 6.dp), p.soft)
        }
    }
}

/** What a longer press on a list of songs offers. */
fun listMenu(app: Bbm, name: String, l: List<Track>, own: Playlist? = null, menu: (Menu?) -> Unit = {}) = Menu.Quick(name, if (l.size == 1) "1 song" else "${l.size} songs", own?.art ?: l.firstOrNull()?.art, listOfNotNull(
    if (l.isEmpty()) null else QuickAct(Icons.Rounded.PlayArrow, "Play") { app.player.play(l, 0, name) }, if (l.size < 2) null else QuickAct(Icons.Rounded.Shuffle, "Shuffle") { app.player.play(l, 0, name, shuffle = true) }, if (l.isEmpty()) null else QuickAct(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play next") { app.player.playNext(l); app.say("Plays next") },
    if (l.isEmpty()) null else QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, "Add to Queued songs") { app.player.add(l); app.say("Added to Queued songs") },
    if (l.isEmpty() || l.all { it.id in app.library.data.value.downloads || it.live || it.source == Source.File }) null else QuickAct(Icons.Rounded.Download, "Download all") { app.downloads.add(l) }, if (own == null || l.isEmpty()) null else QuickAct(Icons.Rounded.IosShare, "Export playlist", stays = true) { menu(exportMenu(app, name, l)) }, own?.let { o -> QuickAct(Icons.Rounded.Edit, "Rename", stays = true) { menu(Menu.Name(o)) } }, own?.takeIf { app.platform.picks }?.let { o -> QuickAct(Icons.Rounded.Image, if (o.art == null) "Choose a picture" else "Change the picture") { choosePicture(app, o.id) } }, own?.takeIf { it.art != null }?.let { o -> QuickAct(Icons.Rounded.RemoveCircleOutline, "Remove the picture") { app.library.picture(o.id, null) } }, own?.let { o -> QuickAct(Icons.Rounded.DeleteOutline, "Delete playlist", stays = true) { menu(askDelete(app, name, o.id)) } }))
@Composable
private fun QuickGrid(d: LibraryData) {
    val app = LocalApp.current
    val p = paint
    val tv = LocalForm.current == Form.Tv
    Row(Modifier.padding(horizontal = side()).widthIn(max = 840.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 16.dp else 8.dp)) {
        @Composable fun Shortcut(title: String, icon: ImageVector, page: String, count: Int) {
            val open = { app.nav.go(Page.Mine2(page)) }
            if (tv) Row(Modifier.weight(1f).height(64.dp).raisedCard(RoundedCornerShape(18.dp)).tap(RoundedCornerShape(18.dp), label = "$title, $count songs", onClick = open).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Ic(icon, 24.dp, p.text); Column(Modifier.padding(start = 14.dp)) { T(title, Type.item); T(songCount(count), Type.small, color = p.soft) }
            } else Column(Modifier.weight(1f).raisedCard(RoundedCornerShape(18.dp)).tap(RoundedCornerShape(18.dp), label = "$title, $count songs", onClick = open).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Ic(icon, 24.dp, p.text)
                T(title, Type.item.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    Modifier.padding(top = 7.dp), color = p.text, lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Shortcut("Liked songs", Icons.Rounded.Favorite, "liked", d.liked.size)
        Shortcut("Queued songs", Icons.AutoMirrored.Rounded.QueueMusic, "queued", d.queuedSongs.size)
        Shortcut("Downloads", Icons.Rounded.DownloadDone, "downloads", d.downloads.size)
    }

}

/** The head of Home wherever there is width: one line with the greeting, the name and the keys. */
@Composable private fun HomeHead() { val app = LocalApp.current; val form = LocalForm.current; val rail = LocalLibraryRail.current; val tv = form == Form.Tv
    val day = daytime()
            // In a window the name with "Premium" always stands at the top: in the sidebar, or here while that shows only icons or is not there.
            val tall = form != Form.Tv && !LocalWide.current && !LocalLow.current; val slim = app.library.data.collectAsState().value.settings.slimSidebar; val crest = if (form == Form.Desk) !tall && (!rail || slim) else !tv && LocalWide.current && !LocalLow.current
            val hello = @Composable { m: Modifier -> Row(m, verticalAlignment = Alignment.CenterVertically) { AnimatedContent(day, Modifier.weight(1f, false), transitionSpec = { (fadeIn(tween(400)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(200)) }, label = "day") { T(it.words, if (LocalLow.current) Type.title.copy(fontSize = 24.sp) else if (rail) Type.title.copy(fontSize = 38.sp, lineHeight = 44.sp) else Type.title) }; Spacer(Modifier.width(12.dp)); Smiley(if (LocalLow.current) 48.dp else 62.dp, day = day) } }
            Column(Modifier.fillMaxWidth().padding(horizontal = side())) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { if (tall) { Crest(tall = 48.dp); Spacer(Modifier.weight(1f)) } else hello(Modifier.weight(1f)); if (crest) Crest(tall = if (LocalLow.current) 40.dp else 46.dp)
                
                Stands { HomeUpdates(); NumbersB(); if (form != Form.Desk || !rail) GearB() } }; if (tall) hello(Modifier.padding(top = 14.dp)) } }

// ---- explore
@Composable
fun ExplorePage() {
    val app = LocalApp.current
    val data by app.library.data.collectAsState()
    val country = data.settings.region ?: app.platform.country
    val language = data.settings.language ?: app.platform.language
    key(country, language) { ExploreFeed("$country:$language") }
}

@Composable
private fun ExploreFeed(market: String) {
    val app = LocalApp.current; val rail = LocalLibraryRail.current; val ex = load("explore:$market") { YtMusic.explore() }; val ch = load("charts:$market") { YtMusic.charts() }; val moods = load("moods:$market", 24 * 60) { YtMusic.moods() }
    if (phoneLook()) Rows(Modifier.fillMaxSize(), contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(Air.part)) {
        val shelves = (ex.state.value as? Load.Done)?.v?.shelves.orEmpty()
        // The first shelf of covers leads the page as large cards, and is not shown twice.
        val lead = shelves.firstOrNull { s -> s.entries.count { it is Tile && it.card.kind != Kind.Artist && !it.card.art.isNullOrBlank() } > 2 }
        item("top") { PageTop("Explore", false) { RoundB(Icons.Rounded.Refresh, "Refresh Explore") { ex.again(); ch.again(); moods.again() }; if (!LocalWide.current) GearB() } }
        item("doors") { PhoneDoors() }
        if (lead != null) item("lead") { PhoneShelf(lead, big = true) }
        (ch.state.value as? Load.Done)?.v?.shelves?.forEach { s -> item { PhoneShelf(s) } }
        when (val s = ex.state.value) { Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { ex.again() } }; is Load.Done -> (shelves - listOfNotNull(lead).toSet()).forEach { x -> item { PhoneShelf(x) } } }
        (moods.state.value as? Load.Done)?.v?.moods?.forEach { (name, l) -> item { Column { PhoneHeading(name); PhoneMoods(l) } } }
    } else
    Rows(Modifier.fillMaxSize(), contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(Air.part)) {
        item { PageTop("Explore", false) { RoundB(Icons.Rounded.Refresh, "Refresh Explore") { ex.again(); ch.again(); moods.again() }; if (LocalForm.current == Form.Phone && !LocalWide.current) GearB() } }
        // In a window Radio and Studio stand in the sidebar; the other two are quiet pills under the title.
        if (rail) item { Row(Modifier.padding(horizontal = side()), Arrangement.spacedBy(10.dp)) { Pill("New releases", Icons.Rounded.NewReleases) { app.nav.go(Page.Listing("New releases", More("FEmusic_new_releases_albums"))) }; Pill("Free FLAC music", Icons.Rounded.Stadium) { app.nav.go(Page.ConcertsPage) } } }
        else item { val l = listOf(Quad("New releases", "Albums and singles", Icons.Rounded.NewReleases) to Page.Listing("New releases", More("FEmusic_new_releases_albums")), Quad("Free FLAC music", "Concerts and albums", Icons.Rounded.Stadium) to Page.ConcertsPage, Quad("Radio", "50,000 stations", Icons.Rounded.Radio) to Page.RadioPage, Quad("Studio", "Shape your sound", Icons.Rounded.Tune) to Page.Studio)
            BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = if (maxWidth > 760.dp) 4 else 2; Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { (q, to) -> val sh = RoundedCornerShape(24.dp)
                Column(Modifier.weight(1f).height(if (LocalLow.current) 104.dp else 112.dp).tap(sh, grow = 1.03f) { app.nav.go(to) }.clip(sh).background(paint.panel.part(if (paint.dark) 0.72f else 0.92f)).border(1.dp, paint.edge, sh).padding(15.dp)) { Lens(q.icon, 35.dp); Spacer(Modifier.weight(1f)); T(q.title, Type.item); T(q.sub, Type.small, color = paint.soft) } } } } } } }
        (ch.state.value as? Load.Done)?.v?.shelves?.forEach { s -> item { ShelfView(s.copy(strap = s.strap)) } }
        when (val s = ex.state.value) { Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { ex.again() } }; is Load.Done -> items(s.v.shelves.size) { ShelfView(s.v.shelves[it], tile = if (it == 0 && LocalForm.current != Form.Phone) tile() * 1.12f else tile(), poster = it == 0 && LocalForm.current != Form.Phone && !rail) } }
        (moods.state.value as? Load.Done)?.v?.moods?.forEach { (name, l) -> item { Heading(name); Spacer(Modifier.height(6.dp)); MoodGrid(l) } }
    }
}
/** A picture sign on its own colour, the same size everywhere. */
private class Quad(val title: String, val sub: String, val icon: ImageVector)
@Composable
private fun MoodGrid(l: List<Mood>) { val app = LocalApp.current
    BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = (maxWidth / 172.dp).toInt().coerceIn(2, 7); Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { m -> val c = Color(m.color).copy(alpha = 1f); val sh = RoundedCornerShape(16.dp)
        Row(Modifier.weight(1f).height(56.dp).tap(sh) { app.nav.go(Page.Listing(m.title, More(m.browse, m.params))) }.raisedCard(sh).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(c)); T(m.title, Type.item.copy(fontSize = 14.sp), Modifier.padding(horizontal = 13.dp), lines = 2) } }; repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
}

@Composable
fun ListingPage(title: String, more: More) {
    val l = load("list:${more.browse}:${more.params}") { YtMusic.page(more) }
    when (val s = l.state.value) {
        is Load.Done -> { val one = s.v.shelves.singleOrNull(); if (one != null && one.entries.size > 8 && one.entries.all { it is Tile }) CardGrid(title, one.entries.map { (it as Tile).card }) else Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(Air.part)) { item { PageTop(title) }; items(s.v.shelves.size) { ShelfView(s.v.shelves[it]) }; if (s.v.shelves.isEmpty()) item { Sorry("Nothing here right now", Icons.Rounded.MusicOff, null) } } }
        else -> Column(Modifier.padding(pads())) { PageTop(title); if (s is Load.Failed) Sorry(s.why) { l.again() } else Ghosts() }
    }
}
@Composable
fun CardGrid(title: String, cards: List<Card>, head: (@Composable () -> Unit)? = null) = BoxWithConstraints { val sd = side(); val gap = 16.dp; val n = ((maxWidth - sd * 2 + gap) / (tile() + gap)).toInt().coerceAtLeast(2); val w = (maxWidth - sd * 2 - gap * (n - 1)) / n
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(20.dp)) { item { PageTop(title); head?.invoke() }; items((cards.size + n - 1) / n) { r -> Row(Modifier.padding(horizontal = sd), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * n until minOf((r + 1) * n, cards.size)) TileView(cards[i], w) } } } }

@Composable
fun EntryRow(e: Entry, all: List<Entry>, from: String = "Search", radio: Boolean = true, songs: List<Track> = all.filterIsInstance<Song>().map { it.track }) { val app = LocalApp.current
    when (e) { is Song -> SongRow(e.track) { if (radio) app.player.playSong(e.track, from) else app.player.play(songs, songs.indexOf(e.track).coerceAtLeast(0), from) }; is Tile -> CardRow(e.card) } }
@Composable
fun CardRow(c: Card, end: (@Composable () -> Unit)? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val sh: Shape = if (c.kind == Kind.Artist) CircleShape else Air.pic; val tv = LocalForm.current == Form.Tv; val pic = if (LocalForm.current == Form.Phone) Air.cover else 50.dp
    // It lies as a song does, so that a mixed list stands in one line.
    Row(Modifier.fillMaxWidth().padding(horizontal = side() - if (tv) 8.dp else Air.inner).tap(Air.row, sink = 0.985f, hold = { menu(Menu.ForCard(c)) }) { app.open(c) }.padding(start = if (tv) 8.dp else Air.inner, end = 4.dp, top = if (tv) 7.dp else Air.line, bottom = if (tv) 7.dp else Air.line), verticalAlignment = Alignment.CenterVertically) { if (c.kind == Kind.Artist) Face(c, Modifier.size(pic), 200) else Art(c.art, Modifier.size(pic), sh, 200, icon(c.kind)); Spacer(Modifier.width(Air.text)); Column(Modifier.weight(1f).padding(end = 8.dp)) { T(c.title, rowName()); T(c.subtitle.ifEmpty { c.kind.name }, rowSmall(), color = paint.soft) }; end?.invoke() ?: Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, paint.faint, Modifier.padding(end = 10.dp)) } }
@Composable
fun TopHit(e: Entry, onClick: () -> Unit) { val sh = RoundedCornerShape(26.dp); val p = paint; val c = (e as? Tile)?.card; val t = (e as? Song)?.track
    Row(Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp).tap(sh, sink = 0.985f, onClick = onClick).raisedCard(sh).padding(16.dp), verticalAlignment = Alignment.CenterVertically) { if (c?.kind == Kind.Artist) Face(c, Modifier.size(96.dp), 400) else Art(c?.art ?: t?.art, Modifier.size(96.dp), RoundedCornerShape(18.dp), 400); Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) { T("TOP RESULT", Type.tag, color = p.accent); T(c?.title ?: t!!.title, Type.title.copy(fontSize = 25.sp, lineHeight = 29.sp), lines = 2); T(c?.subtitle?.ifEmpty { c.kind.name } ?: t!!.artist, Type.small, color = p.soft) }; if (t != null) Box(Modifier.size(50.dp).clip(CircleShape).background(p.text), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.PlayArrow, 30.dp, p.ground) } } }

// ---- albums, playlists, concerts
@Composable
private fun CollectionPage(c: Card, tracks: List<Track>, facts: String, about: String? = null, by: Ref? = null, own: String? = null, shelves: List<Shelf> = emptyList(), numbers: Boolean, state: Load<*>, again: () -> Unit, st: LazyListState = rememberLazyListState(), more: Boolean = false, next: String? = null, picture: (@Composable (Dp) -> Unit)? = null, people: Boolean = false, extra: (@Composable () -> Unit)? = null) {
    val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val menu = LocalMenu.current; val art = c.art ?: tracks.firstOrNull()?.art; var find by remember { mutableStateOf("") }; var finding by remember { mutableStateOf(false) }; OnBack(finding) { finding = false; find = "" }; var full by remember { mutableStateOf(false) }
    DisposableEffect(art) { app.nav.cover = art; onDispose { if (app.nav.cover == art) app.nav.cover = null } }
    val onTv = LocalForm.current == Form.Tv; val picks = remember(c.id) { SongPicks() }; var tongue by rememberSaveable(c.id) { mutableStateOf("") }
    OnBack(picks.active) { picks.clear() }
    BoxWithConstraints { val wide = maxWidth > 700.dp; val orders = if (own != null) listOrders else foreignOrders; val sorts = c.kind == Kind.Playlist && tracks.size > 1; val key = "list:${c.id}"; val sort = if (sorts) orderOf(d, key, orders) else Order.Own; val plays = playsFor(sort)
        val heard = if (own == null) tracks else inTongue(tracks, tongue, d); val inOrder = remember(heard, sort, plays) { ordered(heard, sort, plays, newestLast = true) }; val shown = if (find.isBlank()) inOrder else inOrder.filter { it.title.contains(find, true) || it.artist.contains(find, true) }; val size = (if (wide) 240.dp else (maxWidth * 0.58f).coerceAtMost(280.dp)).coerceAtMost((maxHeight * 0.42f).coerceAtLeast(120.dp))
        // On an upright phone the cover reaches from edge to edge, up behind the clock, and melts into the page.
        val melts = LocalForm.current == Form.Phone && !wide && !LocalLow.current && picture == null && art != null && c.kind != Kind.Podcast; val across = maxWidth; /* On a short screen Play stays in sight. */ val deep = minOf(maxWidth, maxHeight * 0.52f); val above = LocalHead.current + 12.dp
        if (melts) { val high = with(LocalDensity.current) { (deep * 0.7f).toPx() }; val bare by remember(high) { derivedStateOf { st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset < high } }; val here = LocalPage.current; if (here) { LaunchedEffect(bare) { app.nav.bare = bare }; DisposableEffect(Unit) { onDispose { app.nav.bare = false } } } }
        Rows(Modifier.fillMaxSize(), st, roomy(picks.active)) {
            item { Box {
                if (melts) Art(art, Modifier.layout { m, k -> val w = across.roundToPx(); val x = m.measure(Constraints.fixed(w, (deep * 1.06f).roundToPx())); layout(k.maxWidth, 0) { x.place(0, -above.roundToPx()) } }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache { val end = Brush.verticalGradient(0f to Color.Black, .25f to Color.Black.copy(.90f), .55f to Color.Black.copy(.46f), .8f to Color.Black.copy(.12f), 1f to Color.Transparent, startY = this.size.height * .48f, endY = this.size.height); onDrawWithContent { drawContent(); drawRect(end, blendMode = BlendMode.DstIn) } }, RectangleShape, 1000, icon(c.kind))
                Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 4.dp)) { if (LocalForm.current != Form.Tv && !LocalWays.current) RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = p.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.weight(1f)); if (tracks.size > 8 && LocalForm.current != Form.Tv) RoundB(Icons.Rounded.Search, "Find in this list", 44.dp, 22.dp, fill = p.high.part(0.8f)) { finding = !finding; find = "" } }
                val info = @Composable { al: Alignment.Horizontal -> Column(horizontalAlignment = al) { val ta = if (al == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start
                    if (c.kind == Kind.Concert) { Tag(if (c.id.startsWith(FreeAlbums.MARK)) "FREE ALBUM" else if (tracks.isNotEmpty() && tracks.none { it.lossless }) "CONCERT" else "LOSSLESS CONCERT"); Spacer(Modifier.height(8.dp)) }
                    T(c.title, Type.title.copy(fontSize = if (wide) 40.sp else 27.sp, lineHeight = if (wide) 44.sp else 31.sp), lines = 3, align = ta); val who = by?.name ?: c.subtitle
                    if (people) Singers(tracks, Modifier.padding(top = 4.dp)) else if (who.isNotEmpty()) Box(if (by?.id?.startsWith("UC") == true) Modifier.tap(RoundedCornerShape(8.dp)) { app.nav.go(Page.ArtistPage(by.id, by.name)) }.padding(vertical = 3.dp) else Modifier.padding(vertical = 3.dp)) { if (by?.id?.startsWith("UC") == true) Plate(by.name, Type.item.copy(fontSize = 15.sp)) { app.nav.artist(by) } else T(who, Type.item.copy(fontSize = 16.sp), color = p.soft, lines = 2, align = ta) }
                    val total = tracks.sumOf { it.seconds }; T(facts.ifEmpty { listOfNotNull(songCount(tracks.size).takeIf { tracks.isNotEmpty() }, if (total > 0) "${total / 60} minutes" else null).joinToString(" • ") }, Type.small, color = p.faint, lines = 2, align = ta); Spacer(Modifier.height(16.dp))
                    Row(Modifier.focusGroup(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) { if (tracks.isNotEmpty()) { val spot = LocalSpot.current; val kept = LocalKept.current; val lead = remember { FocusRequester() }
                        // On a television the remote begins at Play: at the first song the title would have scrolled away.
                        if (spot != null) SideEffect { if (spot.value == null && kept?.known != true) spot.value = lead }
                        Pill("Play", Icons.Rounded.PlayArrow, true, true, Modifier.focusRequester(lead)) { app.playAll(c.title, inOrder, next) }; RoundB(Icons.Rounded.Shuffle, "Shuffle", 48.dp, 23.dp, fill = p.high) { app.playAll(c.title, heard, next, shuffle = true) }
                        SaveButton(tracks); if (own == null || LocalForm.current == Form.Tv) RoundB(Icons.Rounded.Checklist, "Select songs", 48.dp, 22.dp, fill = p.high) { if (picks.active) picks.clear() else picks.active = true } }
                        if (own == null) { val k = d.saved.any { it.id == c.id }; RoundB(if (k) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (k) "Remove from your library" else "Keep in your library", 48.dp, 23.dp, if (k) p.accent else p.text, p.high) { app.library.keep(c.copy(art = art)) } } else RoundB(Icons.Rounded.MoreHoriz, "More", 48.dp, 23.dp, fill = p.high) { d.playlists.firstOrNull { it.id == own }?.let { pl -> val deeds = listOfNotNull<Pair<String, () -> Unit>>(if (tracks.isEmpty() || onTv) null else "Select songs" to { picks.active = true }, "Rename" to { app.scope.launch { delay(250); menu(Menu.Name(pl)) } }, if (app.platform.picks) (if (pl.art == null) "Choose a picture" else "Change the picture") to { choosePicture(app, pl.id) } else null, if (pl.art != null) "Remove the picture" to { app.library.picture(pl.id, null) } else null, "Copy as text" to { app.platform.copy(pl.tracks.joinToString("\n") { "${it.artist} - ${it.title}" }); app.say("Copied") }, "Export playlist" to { app.scope.launch { delay(250); menu(exportMenu(app, pl.name, pl.tracks)) } }, "Delete" to { app.scope.launch { delay(250); menu(askDelete(app, c.title, own) { app.nav.back() }) } })
                            menu(Menu.Pick(pl.name, deeds.map { it.first }, -1) { i -> deeds.getOrNull(i)?.second?.invoke() }) } } } } }
                val pic = @Composable { picture?.invoke(size) ?: Art(art, Modifier.size(size).shadow(26.dp, RoundedCornerShape(26.dp), spotColor = Color.Black), RoundedCornerShape(26.dp), 900, icon(c.kind)) }
                if (wide) Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 14.dp), verticalAlignment = Alignment.Bottom) { pic(); Spacer(Modifier.width(30.dp)); Box(Modifier.weight(1f)) { info(Alignment.Start) } } else Column(Modifier.fillMaxWidth().padding(horizontal = side()), horizontalAlignment = Alignment.CenterHorizontally) { if (melts) Spacer(Modifier.height((deep * 0.96f - above - 52.dp).coerceAtLeast(0.dp))) else { pic(); Spacer(Modifier.height(20.dp)) }; info(Alignment.CenterHorizontally) }
                } }
                if (finding) Field(find, "Find in this list", Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 10.dp)) { find = it }
                if (!about.isNullOrBlank()) Box(Modifier.padding(horizontal = side(), vertical = 10.dp).tap(RoundedCornerShape(10.dp), sink = 0.99f) { full = !full }) { T(about, Type.body, color = p.soft, lines = if (full) 60 else 2) }
                extra?.invoke(); Spacer(Modifier.height(12.dp))
                if (own != null) TongueChips(tracks, tongue, Modifier.padding(bottom = 10.dp)) { tongue = it }
            }
            if (sorts) item(key = "sort") { SongSort(key, orders, sort, Modifier.padding(horizontal = side() - 10.dp)) }
            if (state is Load.Busy) item { Busy() }; if (state is Load.Failed) item { Sorry(state.why, again = again) }
            items(shown.size, { "track:" + it + ":" + shown[it].id }) { i ->
                val t = shown[i]
                if (picks.active) PickRow(picks, t)
                else SongRow(t, number = if (numbers) i + 1 else null, art = !numbers || softKeys(), sub = if (numbers) t.artist.ifBlank { c.subtitle } else null, list = own) {
                    if (app.player.queue.value.current?.id != t.id) app.playAll(c.title, shown, next.takeIf { find.isBlank() }, i)
                    app.nav.show()
                }
            }
            if (state is Load.Done && tracks.isEmpty()) item { if (own != null) Sorry("Add songs with More, then Add to a playlist", Icons.AutoMirrored.Rounded.PlaylistAdd, FIND) { app.nav.spot = true } else Sorry("Nothing in here yet", Icons.Rounded.MusicOff, null) }
            if (more) item { Busy() }
            items(shelves.size) { Box(Modifier.padding(top = Air.part)) { ShelfView(shelves[it]) } }
        }
        if (picks.active) SongPicksBar(picks, shown, c.title, if (own == null) null else ({ val ids = picks.chosen.keys.toHashSet(); dropSongs(app, own, ids); picks.clear() })) }
}
@Composable
fun OpenedPage(card: Card) { val app = LocalApp.current; val sc = rememberCoroutineScope(); val l = load("open:${card.id}") { openCard(app, card) }; val s = l.state.value; val c = (s as? Load.Done)?.v; val later = remember(c) { mutableStateListOf<Track>() }; var next by remember(c) { mutableStateOf(c?.next) }; var busy by remember { mutableStateOf(false) }; val st = rememberLazyListState()
    CollectionPage(c?.card?.let { x -> x.copy(art = x.art ?: card.art) } ?: card, c?.tracks.orEmpty() + later, c?.facts.orEmpty(), c?.about, c?.by, shelves = c?.shelves.orEmpty(), numbers = card.kind == Kind.Album || card.kind == Kind.Concert, state = s, again = l.again, st = st, more = next != null, next = next, extra = c?.rights?.let { r -> { RightsRow(r, Modifier.padding(horizontal = side(), vertical = 6.dp)) } })
    LaunchedEffect(c, next) { val n = next; if (n != null && !busy) { busy = true; try { val (t, m) = withContext(Dispatchers.Default) { YtMusic.collectionMore(n) }; later += t; next = m.takeIf { t.isNotEmpty() && later.size < 5000 } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } }
@Composable
fun OwnListPage(id: String) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val pl = d.playlists.firstOrNull { it.id == id } ?: return Column(Modifier.padding(pads())) { PageTop("Playlist"); Sorry("This playlist is gone", Icons.Rounded.MusicOff, null) }
    val tv = LocalForm.current == Form.Tv; val wheel = remember(pl.tracks, tv) { wheelOf(pl.tracks, if (tv) 8 else 12) }
    CollectionPage(Card(Kind.Playlist, id, remember(d.playlists, id) { playlistTitles(d.playlists).getValue(id) }, "Your playlist", pl.art ?: pl.tracks.firstOrNull()?.art), pl.tracks, if (wheel.isEmpty()) "" else remember(pl.tracks) { playTime(pl.tracks) }, pl.about, own = id, numbers = false, state = Load.Done(Unit), again = {}, people = remember(pl.tracks) { singers(pl.tracks, 1).isNotEmpty() }, picture = { if (pl.art != null) OwnCover(pl.art, it) else if (pl.tracks.isEmpty()) Cover(pl, it, RoundedCornerShape(26.dp)) else if (wheel.isNotEmpty()) Wheel(wheel, pl.tracks.size, if (tv) it * .8f else if (LocalLow.current) it else it * 1.25f) { t -> app.player.play(pl.tracks, pl.tracks.indexOf(t).coerceAtLeast(0), pl.name) } else OpenFolder(pl.tracks, it * 1.08f, if (pl.imported) Icons.Rounded.FileDownload else Icons.Rounded.MusicNote, pl.id) }) }

// ---- concerts
@Composable
fun ConcertsView() { var part by rememberSaveable { mutableIntStateOf(0) }; if (part > 0) { FreeMusicView(part) { part = it }; return }; var q by rememberSaveable { mutableStateOf("") }; var ask by remember { mutableStateOf(q) }; LaunchedEffect(q) { delay(500); ask = q.trim() }
    if (ask.length > 2) { val l = load("concerts:$ask") { Concerts.search(ask) }; val s = l.state.value; if (s is Load.Done && s.v.isNotEmpty()) { CardGrid("Lossless concerts", s.v.map { (it as Tile).card }) { ConcertField(q) { q = it } }; return }; Column(Modifier.padding(pads())) { PageTop("Free FLAC music"); ConcertField(q) { q = it }; when (s) { is Load.Failed -> Sorry(s.why) { l.again() }; is Load.Done -> Sorry("No concerts found. Bands decide themselves whether their shows may be shared", Icons.Rounded.Stadium, null); else -> Busy() } }; return }
    val all = Concerts.Pick.entries.map { p -> load("concerts:${p.name}") { Concerts.shelf(p) } }
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(Air.part)) { item { PageTop("Free FLAC music"); T("Whole shows in FLAC, many in 24-bit, shared with the bands' blessing. Every detail of the recording arrives.", Type.body, Modifier.padding(horizontal = side(), vertical = 4.dp).widthIn(max = 700.dp), paint.soft, 4); FreeParts(part) { part = it }; ConcertField(q) { q = it } }; items(all.size) { i -> when (val s = all[i].state.value) { is Load.Done -> ShelfView(s.v); is Load.Failed -> if (i == 0) Sorry(s.why) { all.forEach { it.again() } }; else -> Ghosts(1) /* Holds its place, so that a late shelf pushes nothing out from under the remote or the finger. */ } } } }
@Composable private fun ConcertField(q: String, f: (String) -> Unit) = Field(q, "Band, place or year", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 8.dp), onChange = f)

// ---- library
@Composable
fun MinePage() { val app = LocalApp.current; val d by app.library.data.collectAsState(); val menu = LocalMenu.current; val p = paint; val form = LocalForm.current; var f by rememberSaveable { mutableIntStateOf(0) }; var find by rememberSaveable(f) { mutableStateOf("") }; val kinds = listOf("Playlists", "Albums", "Artists")
    val playlists = rememberPlaylistShelf(d)
    Rows(Modifier.sweep { w -> val n = f + w; if (n in kinds.indices) { f = n; true } else if (n < 0) { app.nav.go(Page.Explore); true } else { app.nav.spot = true; true } }, contentPadding = pads()) {
        item { PageTop("Library", false) { if (form != Form.Tv) { RoundB(Icons.Rounded.FileDownload, "Bring playlists from elsewhere", 44.dp, 23.dp) { app.nav.go(Page.ImportPage()) }; RoundB(Icons.Rounded.Add, "New playlist", 44.dp, 26.dp) { menu(Menu.Name(null)) } }; if (form == Form.Phone && !LocalWide.current) GearB() }
            if (!LocalLibraryRail.current || form == Form.Tv) {
            class B(val t: String, val n: String, val i: ImageVector, val to: Page); val jobs = app.downloads.jobs.size
            val l = listOfNotNull(B("Liked", songCount(d.liked.size), Icons.Rounded.Favorite, Page.Mine2("liked")), if (form == Form.Tv) null else B("Queued", songCount(d.queuedSongs.size), Icons.AutoMirrored.Rounded.QueueMusic, Page.Mine2("queued")), B("Downloads", if (jobs > 0) "$jobs on their way" else songCount(d.downloads.size), Icons.Rounded.DownloadDone, Page.Mine2("downloads")), B(if (form == Form.Tv) "On this device" else "This device", "Your own files", Icons.Rounded.Folder, Page.Mine2("own")), if (form == Form.Tv) B("In numbers", "Your listening", Icons.Rounded.Insights, Page.Rotation) else null)
            // Four round keys with their names below, without boxes.
            if (form != Form.Tv) Box(Modifier.padding(vertical = 10.dp)) { Doors(l.map { b -> Door(b.t, b.n, b.i) { app.nav.go(b.to) } }) }
            else BoxWithConstraints(Modifier.padding(horizontal = side(), vertical = 8.dp)) { val n = if (maxWidth > 760.dp) 4 else 2; Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { b -> val sh = RoundedCornerShape(22.dp); Column(Modifier.weight(1f).height(112.dp).raisedCard(sh).tap(sh, grow = 1.03f) { app.nav.go(b.to) }.padding(15.dp)) { Lens(b.i, 35.dp); Spacer(Modifier.weight(1f)); T(b.t, Type.item); T(b.n, Type.small, color = p.soft) } } } } } }; Spacer(Modifier.height(10.dp)) }
            PageTabs(kinds, f, Modifier.padding(horizontal = side()).widthIn(max = 460.dp).fillMaxWidth()) { f = it }; Spacer(Modifier.height(10.dp)) }
        if (f == 0) playlists()
        val kept = d.saved.filter { when (f) { 0 -> false; 1 -> it.kind == Kind.Album || it.kind == Kind.Concert; else -> it.kind == Kind.Artist } }.let { x -> if (d.orders[kinds[f]] == Order.Title.name) x.sortedBy { it.title.lowercase() } else x }; val s = if (find.isBlank()) kept else kept.filter { has(it.title, find) || has(it.subtitle, find) }
        if (kept.size > 12 && form != Form.Tv) item(key = "find") { Field(find, if (f == 1) "Find an album" else "Find an artist", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { find = it } }
        if (kept.isNotEmpty() && s.isEmpty()) item { Sorry("Nothing here with this name", Icons.Rounded.SearchOff, null) }
        if (f != 0 && s.size > 1) item { SortKey(listOf("Newest", "Name"), if (d.orders[kinds[f]] == Order.Title.name) 1 else 0, Modifier.padding(horizontal = side() - 10.dp)) { app.library.order(kinds[f], if (it == 1) Order.Title.name else null) } }
        items(s.size) { CardRow(s[it]) }
        if (f == 1 && app.server() != null) item { val a = load("server:new", 10) { app.server()!!.albums("newest") }.state.value; if (a is Load.Done) Box(Modifier.padding(top = Air.part)) { ShelfView(Shelf("On your server", a.v, strap = "YOUR OWN MUSIC")) } }
        if (kept.isEmpty() && (f != 0 || d.playlists.isEmpty() && d.saved.none { it.kind == Kind.Playlist || it.kind == Kind.Podcast })) item { Sorry(when (f) { 0 -> "Make your first playlist, or bring yours from another service"; 1 -> "Albums you keep appear here"; else -> "Artists you follow appear here" }, icon(when (f) { 0 -> Kind.Playlist; 1 -> Kind.Album; else -> Kind.Artist }), if (f == 0) "Bring my playlists" else null) { app.nav.go(Page.ImportPage()) } }
    } }
@Composable
fun MineList(what: String) { if (what == "own") { DeviceLibrary(); return }; if (what == "queued") { QueuedSongs(); return }; if (what == "liked") { LikedSongs(); return }; val export = LocalMenu.current; val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint
    val (title, l) = when (what) { "downloads" -> "Downloads" to remember(d.downloads) { d.downloads.values.sortedByDescending { it.at }.map { it.track } }; else -> "On this device" to app.own.orEmpty() }; val sort = orderOf(d, what, datedOrders); val plays = playsFor(sort); val picks = remember { SongPicks() }; OnBack(picks.active) { picks.clear() }; val tv = LocalForm.current == Form.Tv; var q by rememberSaveable(what) { mutableStateOf("") }
    var format by rememberSaveable(what) { mutableIntStateOf(0) }
    var tongue by rememberSaveable(what) { mutableStateOf("") }
    val filtered = remember(l, format, tongue, d.tongues, d.sung) { inTongue(when (format) {
        1 -> l.filter { it.lossless }
        2 -> l.filter { it.flac }
        else -> l
    }, tongue, d) }
    val shown = remember(filtered, sort, q, plays) { (if (q.isBlank()) filtered else filtered.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album?.name.orEmpty().contains(q, true) }).let { ordered(it, sort, plays) } }
    Box(Modifier.fillMaxSize()) { Rows(Modifier.fillMaxSize().sweep { step -> if (step < 0 && !picks.active) app.nav.back() else false }, contentPadding = roomy(picks.active)) { item { val sz = if (what == "downloads") remember(d.downloads) { d.downloads.values.sumOf { it.size } } else 0L; PageTop(title, sub = songCount(l.size) + if (what == "downloads" && sz > 0) " • ${sz shr 20} MB" else "") { if (shown.isNotEmpty() && LocalForm.current != Form.Tv) RoundB(Icons.Rounded.IosShare, "Export playlist", 44.dp, 23.dp) { export(exportMenu(app, title, shown)) } }
            if (l.isNotEmpty()) {
        if (what == "downloads") {
            Chips(listOf("All · " + l.size, "Lossless · " + remember(l) { l.count { it.lossless } }, "FLAC · " + remember(l) { l.count { it.flac } }), format) { format = it }
            TongueChips(l, tongue, Modifier.padding(top = 8.dp)) { tongue = it }
            if (shown.isEmpty()) T("No matching songs", Type.small, Modifier.padding(horizontal = side(), vertical = 10.dp), p.soft)
        }
        if (shown.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = side(), end = side() - 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) { BigPlay(shown, title); Spacer(Modifier.weight(1f)); Stands { RoundB(Icons.Rounded.Checklist, "Select songs", 46.dp, 22.dp) { if (picks.active) picks.clear() else picks.active = true } } }; if (l.size > 12 && LocalForm.current != Form.Tv) Field(q, "Find", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { q = it }; if (l.size > 1) SongSort(what, datedOrders, sort, Modifier.padding(horizontal = side() - 10.dp)) } }
        if (what == "downloads") { val j = app.downloads.jobs; if (j.isNotEmpty()) { item { LoadHead(Modifier.widthIn(max = 900.dp).padding(horizontal = side(), vertical = 10.dp)) }; items(j.size, { "job:" + j[it].track.id }) { i -> Box(Modifier.animateItem().widthIn(max = 900.dp)) { LoadRow(j[i], side() - 8.dp, i == 0) } } }; item { PlaceRow(Modifier.widthIn(max = 900.dp).padding(horizontal = side() - 8.dp, vertical = 10.dp)) } }
        if (l.isEmpty() && app.downloads.jobs.isEmpty()) item { Sorry("Songs you download play without internet. Touch the download sign on a song, an album or a playlist", Icons.Rounded.DownloadForOffline, FIND) { app.nav.spot = true } }
        items(shown.size) { i -> val x = if (what == "downloads") d.downloads[shown[i].id] else null; if (picks.active) PickRow(picks, shown[i]) else if (x != null) KeptRow(x, side()) { app.player.play(shown, i, title) } else SongRow(shown[i]) { app.player.play(shown, i, title) } } }
        if (picks.active) SongPicksBar(picks, shown, title, { val ids = picks.chosen.keys.toHashSet(); if (ids.isNotEmpty()) { dropDownloads(app, ids, tv, export); picks.clear() } }) } }


// ---- sending playlists
internal fun exportMenu(app: Bbm, name: String, songs: List<Track>): Menu.Quick {
    fun save(ext: String) {
        app.scope.launch {
            val content = withContext(Dispatchers.Default) {
                val doc = PlaylistFiles.document(name, songs)
                when (ext) {
                    "json" -> PlaylistFiles.encode(doc)
                    "csv" -> PlaylistFiles.csv(doc.songs)
                    else -> songs.joinToString("\n") { it.artist + " - " + it.title }
                }
            }
            val safe = name.filter { it.isLetterOrDigit() || it in " -_" }.take(70).trim()
            app.platform.saveText("1-wave " + safe + "." + ext, content) { app.say(if (it) "Playlist saved" else "Not saved") }
        }
    }
    return Menu.Quick("Export playlist", "Song details only", acts = listOf(
        QuickAct(Icons.Rounded.FileDownload, "1-wave playlist", "JSON with YouTube Music IDs") { save("json") },
        QuickAct(Icons.Rounded.IosShare, "CSV", "For spreadsheets and transfer tools") { save("csv") },
        QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, "Text", "One artist and song per line") { save("txt") }
    ))
}

// ---- settings
internal val Regions = listOf("IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia", "AE" to "United Arab Emirates", "PK" to "Pakistan", "BD" to "Bangladesh", "NP" to "Nepal", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy", "NL" to "Netherlands", "SE" to "Sweden", "BR" to "Brazil", "MX" to "Mexico", "JP" to "Japan", "KR" to "South Korea", "ID" to "Indonesia", "TR" to "Turkey", "ZA" to "South Africa", "NG" to "Nigeria", "EG" to "Egypt", "SA" to "Saudi Arabia", "SG" to "Singapore", "PH" to "Philippines", "PL" to "Poland", "PT" to "Portugal")
internal fun regionName(code: String) = Regions.firstOrNull { it.first == code }?.second ?: java.util.Locale.Builder().runCatching { setRegion(code).build().getDisplayCountry(java.util.Locale.ENGLISH) }.getOrNull()?.ifBlank { null } ?: code
/** The countries to choose from. The user's own is among them even when it isn't one of the usual ones, so that there is a way back to it. */
internal fun regions(own: String, chosen: String) = listOf(own, chosen).filter { c -> c.length == 2 && Regions.none { it.first == c } }.distinct().map { it to regionName(it) } + Regions
internal val Looks = listOf("System", "Dark", "Black", "Light", "Cream", "Mist")
internal fun round20(v: Float) = (v * 20).roundToInt() / 20f
@Composable fun LicencesView() { val app = LocalApp.current; val t = remember { app.platform.licences().split("\n\n") }; Rows(contentPadding = pads()) { item { PageTop("Open-source licences") }; items(t.size) { Box(Modifier.focusable()) { T(t[it], Type.small, Modifier.padding(horizontal = side(), vertical = 6.dp), paint.soft, 1000) } } } }

internal data class FolderContents(val children: List<Pair<String, List<Track>>>, val direct: List<Track>, val all: List<Track>)

internal fun folderContents(library: List<Track>, path: String, search: String): FolderContents {
    val prefix = if (path.isEmpty()) "" else "$path/"
    val groups = LinkedHashMap<String, MutableList<Track>>()
    val direct = ArrayList<Track>()
    for (t in library) {
        val folder = t.localFolder ?: if (t.id.startsWith("/") || t.id.getOrNull(1) == ':' || t.id.startsWith("\\\\")) {
            val parent = t.id.replace('\\', '/').substringBeforeLast('/', "").ifEmpty { "/" }
            when { parent.startsWith("//") -> "Network/" + parent.trimStart('/'); parent.startsWith("/") -> "Filesystem$parent"; else -> parent }
        } else "Other files"
        val location = folder.trimEnd('/')
        if (location != path && !location.startsWith(prefix)) continue
        if (search.isNotBlank() && !location.contains(search, true) && !t.title.contains(search, true) && !t.artist.contains(search, true)) continue
        if (location == path) direct.add(t)
        else groups.getOrPut(location.substring(prefix.length).substringBefore('/')) { ArrayList() }.add(t)
    }
    val children = groups.toList().sortedBy { it.first.lowercase() }
    val here = direct.sortedBy { it.title.lowercase() }
    return FolderContents(children, here, here + children.flatMap { it.second })
}

@Composable
private fun FolderBrowser(library: List<Track>, exit: () -> Unit) {
    val app = LocalApp.current
    val p = paint
    var path by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var recursive by rememberSaveable { mutableStateOf(false) }
    fun open(value: String) { path = value; recursive = false; query = "" }
    fun up() { if (path.isEmpty()) exit() else open(path.substringBeforeLast('/', "")) }
    OnBack(true) { up() }
    val contents by key(path, query, library) {
        produceState<FolderContents?>(null) {
            if (query.isNotBlank()) delay(180)
            value = withContext(Dispatchers.Default) { folderContents(library, path, query.trim()) }
        }
    }
    val state = rememberLazyListState()
    LaunchedEffect(path, query) { state.scrollToItem(0) }
    val current = contents
    val title = path.substringAfterLast('/').ifEmpty { "Folders" }
    val tracks = if (recursive) current?.all.orEmpty() else current?.direct.orEmpty()
    var room by remember { mutableStateOf(0.dp) }; val edge = side()
    Rows(Modifier.fillMaxSize(), state, pads()) {
        item {
            Room { w -> SideEffect { if (room != w) room = w } }
            Column(Modifier.padding(horizontal = side(), vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 48.dp, 24.dp, fill = p.panel) { up() }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        T(title, Type.title, lines = 2)
                        T(path.ifBlank { "On this device" }, Type.small, color = p.soft, lines = 3)
                    }
                    RoundB(Icons.Rounded.Refresh, "Rescan music", 48.dp, 22.dp) { app.readOwn() }
                }
                Field(query, "Find folders, songs or artists", Modifier.fillMaxWidth().padding(vertical = 12.dp)) { query = it }
                if (current != null && current.children.isNotEmpty()) {
                    Toggle("Include subfolders", "${current.direct.size} here · ${current.all.size} in total", recursive) { recursive = !recursive }
                }
                if (tracks.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Play · ${tracks.size}", Icons.Rounded.PlayArrow, true) { app.player.play(tracks, 0, title, once = true) }
                    Pill("Shuffle", Icons.Rounded.Shuffle) { app.player.play(tracks, 0, title, shuffle = true, once = true) }
                }
            }
        }
        if (current == null) item { Busy() }
        else if (current.all.isEmpty()) item { T("No music found here", Type.body, Modifier.padding(side()), p.soft) }
        else if (!recursive) {
            val shelf = shelving(room, edge)
            items((current.children.size + shelf.columns - 1) / shelf.columns) { r -> FolderRow(shelf, r * shelf.columns, current.children.size) { i -> val (name, songs) = current.children[i]
                FolderTile(name, songCount(songs.size), remember(songs) { covers(songs) }, shelf.width, Icons.Rounded.Folder, play = { app.player.play(songs, 0, name, once = true) }) { open(if (path.isEmpty()) name else "$path/$name") } } }
        }
        items(tracks.size) { i -> SongRow(tracks[i]) { app.player.play(tracks, i, title, once = true) } }
    }
}
@Composable
private fun ArtistCircle(artist: Card, checked: Boolean, size: Dp = 72.dp, pick: () -> Unit) {
    val p = paint
    Column(Modifier.width(size + 16.dp).tap(RoundedCornerShape(18.dp), label = artist.title, onClick = pick)
        .semantics { selected = checked }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
            Face(artist, Modifier.fillMaxSize(), if (size > 72.dp) 320 else 240, 2.5.dp)
            if (checked) Box(Modifier.fillMaxSize().background(Color.Black.copy(.55f)), contentAlignment = Alignment.Center) {
                Ic(Icons.Rounded.Check, 30.dp, Color.White)
            }
        }
        T(artist.title, Type.small, Modifier.padding(top = 6.dp), if (checked) p.text else p.soft, lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun ArtistPicker(saved: List<Card>, options: List<Card>, region: String, draft: MutableState<List<Card>>, finish: (List<Card>) -> Unit) {
    val app = LocalApp.current
    var picks by draft; val new = remember { !app.library.data.value.settings.welcomed }
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val results = if (term.length >= 2) load("pick:$region:$term") {
        delay(350)
        val r = YtMusic.search(term, SearchKind.Artists)
        (listOfNotNull(r.top) + r.entries).filterIsInstance<Tile>().map { it.card }.filter { it.kind == Kind.Artist }
    } else null
    val defaults = remember(region) {
        val names = if (region.startsWith("IN:")) listOf("Arijit Singh", "Diljit Dosanjh", "Shreya Ghoshal", "B Praak", "A.R. Rahman") else emptyList()
        (names + listOf("The Weeknd", "SZA", "Billie Eilish", "Coldplay", "Adele", "Kendrick Lamar", "Taylor Swift", "BTS", "Dua Lipa", "Bad Bunny", "Rihanna", "Bruno Mars")).map { Card(Kind.Artist, "", it) }
    }
    val found = (results?.state?.value as? Load.Done)?.v
    val choices = (if (term.isEmpty()) saved + options + defaults else found.orEmpty() + (picks + options + defaults).filter { it.title.contains(term, true) })
        .filter { it.title.isNotBlank() }.distinctBy { it.title.lowercase() }.take(24)
    Column(Modifier.padding(horizontal = side()).fillMaxWidth().raisedCard(RoundedCornerShape(30.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T(if (new) "Welcome to 1-wave" else "Your artists", Type.head)
        T("Choose up to 10 artists to shape your Home feed.", Type.small, color = paint.soft, lines = 2)
        Field(query, "Find an artist", Modifier.fillMaxWidth(), end = {
            if (query.isNotEmpty()) RoundB(Icons.Rounded.Close, "Clear search", 40.dp, 18.dp) { query = "" }
        }) { query = it }
        if (picks.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(picks.size) { i ->
                val a = picks[i]
                Row(Modifier.height(42.dp).raisedCard(CircleShape).tap(CircleShape, label = "Remove " + a.title) { picks = picks - a }
                    .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(a.title, Type.small, Modifier.widthIn(max = 145.dp))
                    Spacer(Modifier.width(8.dp))
                    Ic(Icons.Rounded.Close, 16.dp, paint.soft)
                }
            }
        }
        if (results?.state?.value is Load.Busy) T("Searching…", Type.small)
        else if (results?.state?.value is Load.Failed) Pill("Retry search") { results?.again() }
        else if (choices.isEmpty()) T("No artists found. Try another name.", Type.small)
        key(term) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val columns = choices.chunked(if (choices.size > 5) 2 else 1)
                items(columns.size) { i ->
                    Column { columns[i].forEach { a ->
                        val existing = picks.firstOrNull { it.title.equals(a.title, true) }
                        ArtistCircle(a, existing != null) {
                            if (existing != null) picks = picks - existing
                            else if (picks.size < 10) picks = picks + a
                            else app.say("Remove an artist to choose another")
                        }
                    } }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Pill(if (saved.isEmpty()) "Skip" else "Cancel") { finish(saved) }
            Pill("Save  ·  " + picks.size + "/10", filled = true) { finish(picks) }
        }
        // Whoever comes from another app wants the playlists first. The card is still here afterwards.
        if (new) Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = .985f) { app.nav.go(Page.ImportPage()) }.padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic(Icons.Rounded.FileDownload, 22.dp, paint.accent); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { T("Bring my playlists", Type.item); T("From another music app, without a password", Type.small, color = paint.soft, lines = 2) }
            Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, paint.soft)
        }
    }
}

@Composable
private fun PersonalMix(artists: List<Card>, market: String, /** Says nothing until there is something to show. */ quiet: Boolean = false, show: @Composable (Shelf) -> Unit = { ShelfView(it) }) {
    val mix = load("favourites:$market:" + artists.joinToString { it.id + ":" + it.title }) {
        val lists = artists.chunked(3).flatMap { group ->
            coroutineScope {
                group.map { a -> async {
                    try {
                        withTimeoutOrNull(7000L) {
                            val id = a.id.takeIf { it.startsWith("UC") } ?: YtMusic.artistNamed(a.title)
                            id?.let { YtMusic.artist(it).top.take(3) }
                        }.orEmpty()
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { emptyList<Track>() }
                } }.awaitAll()
            }
        }
        (0..2).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }.distinctBy { it.id }
            .ifEmpty { error("No songs available") }
    }
    when (val state = mix.state.value) {
        is Load.Done -> show(Shelf("Made for you", state.v.map { Song(it) }))
        is Load.Failed -> if (!quiet) Pill("Retry artist mix", modifier = Modifier.padding(horizontal = side())) { mix.again() }
        Load.Busy -> if (!quiet) T("Finding songs from your artists…", Type.small, Modifier.padding(horizontal = side()), paint.soft)
    }
}

internal data class DeviceView(val songs: List<Track>, val groups: List<Pair<String,List<Track>>>)

internal fun deviceView(platform: Platform, all: List<Track>, tab: Int, selected: String?, query: String, format: Int, sort: Int, plays: Map<String, Int> = emptyMap()): DeviceView {
    val term = query.trim()
    val matches = all.filter { t ->
        (format == 0 || (format == 1 && t.lossless) || (format == 2 && t.flac) || (format == 3 && t.highResolution)) &&
            (term.isEmpty() || t.title.contains(term, true) || t.artist.contains(term, true) || t.album?.name.orEmpty().contains(term, true))
    }
    val groups = linkedMapOf<String, MutableList<Track>>()
    if (tab != 0) for (t in matches) {
        val names = if (tab == 1) listOf(t.album?.name?.ifBlank { null } ?: "Unknown album")
            else t.artists.map { it.name }.filter { it.isNotBlank() }.distinct().ifEmpty { listOf("Unknown artist") }
        for (name in names) groups.getOrPut(name) { mutableListOf() }.add(t)
    }
    if (tab != 0 && selected == null) return DeviceView(matches, groups.toList().sortedBy { it.first.lowercase() })
    val songs = if (selected == null) matches else groups[selected].orEmpty()
    // An opened album plays in its own order.
    val album = sort == 0 && tab == 1 && selected != null && songs.any { it.number > 0 }
    if (sort == 0 && !album) return DeviceView(songs, emptyList())
    if (sort > 3) return DeviceView(ordered(songs, Order.entries[sort + 1], plays), emptyList())
    fun place(t: Track) = "%06d".format(java.util.Locale.ROOT, if (t.number > 0) t.number else 999_999)
    val keys = songs.map { when { album -> place(it); sort == 1 -> it.title; sort == 2 -> it.artist; else -> it.album?.name.orEmpty() + "\u0000" + place(it) }.lowercase() }
    val order = if (keys.size >= 256) platform.orderKeys(keys) else null
    val sorted = order?.map { songs[it] } ?: keys.indices.sortedBy { keys[it] }.map { songs[it] }
    return DeviceView(sorted, emptyList())
}

@Composable private fun MusicSources(settings: app.bbmplay.data.Settings, changed: () -> Unit) {
    val app = LocalApp.current
    val paths = settings.musicFolders
    var expanded by rememberSaveable { mutableStateOf(false) }
    OnBack(expanded) { expanded = false }
    Column(Modifier.padding(horizontal = side(), vertical = 6.dp).fillMaxWidth()
        .raisedCard(RoundedCornerShape(24.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("Choose folder", Icons.Rounded.CreateNewFolder, filled = true) {
                app.platform.pickFolder { path ->
                    val current = app.library.data.value.settings
                    expanded = true
                    if (path in current.musicFolders) app.say("Folder already included")
                    else {
                        app.library.settings { it.copy(musicFolders = it.musicFolders + path) }
                        changed()
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (paths.isNotEmpty()) Pill(if (expanded) "Done" else "Manage (" + paths.size + ")") { expanded = !expanded }
        }
        T(if (paths.isEmpty()) "Add music from a folder and its subfolders."
            else if (settings.chosenFoldersOnly) "Scanning only your chosen folders"
            else "Device music and your chosen folders", Type.small, color = paint.soft, lines = 2)
        if (expanded && paths.isNotEmpty()) {
            Segments(listOf("Include device", "Folders only"), if (settings.chosenFoldersOnly) 1 else 0, Modifier.fillMaxWidth(), 48.dp) { i ->
                if ((i == 1) != settings.chosenFoldersOnly) {
                    app.library.settings { it.copy(chosenFoldersOnly = i == 1) }
                    changed()
                }
            }
            paths.forEach { path ->
                val label = remember(path) {
                    if (path.startsWith("content:")) runCatching {
                        java.net.URLDecoder.decode(path.substringAfter("/tree/").replace("+", "%2B"), "UTF-8")
                    }.getOrDefault(path) else path
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Ic(Icons.Rounded.Folder, 22.dp, paint.soft)
                    T(label, Type.small, Modifier.weight(1f).padding(horizontal = 10.dp), lines = 3)
                    RoundB(Icons.Rounded.Close, "Remove folder " + label, 48.dp, 20.dp) {
                        app.library.settings {
                            val left = it.musicFolders - path
                            it.copy(musicFolders = left, chosenFoldersOnly = left.isNotEmpty() && it.chosenFoldersOnly)
                        }
                        if (paths.size == 1) expanded = false
                        changed()
                    }
                }
            }
            T("Removing a folder keeps your files. Removing the last one restores device music.", Type.small, color = paint.soft, lines = 3)
        }
    }
}

@Composable private fun DeviceLibrary() {
    val app = LocalApp.current
    val library by app.library.data.collectAsState()
    val menu = LocalMenu.current
    val all = app.own.orEmpty()
    val tv = LocalForm.current == Form.Tv
    LaunchedEffect(Unit) { if (app.own == null) app.readOwn() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var format by rememberSaveable { mutableIntStateOf(0) }
    // An opened album begins in its own order, however the whole list is sorted.
    var inside by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var folders by rememberSaveable { mutableStateOf(false) }
    val album = tab == 1 && group != null
    val sort = if (album) inside else datedOrders.indexOf(orderOf(library, "own", datedOrders))
    val plays = playsFor(datedOrders[sort])
    if (folders) { FolderBrowser(all) { folders = false }; return }
    OnBack(group != null || query.isNotEmpty()) { if (query.isNotEmpty()) query = "" else group = null }
    val state = rememberLazyListState()
    LaunchedEffect(tab, group, query, format, sort) { state.scrollToItem(0) }
    val view by key(tab, group, query, format, sort, plays) {
        produceState<DeviceView?>(null, all) {
            if (query.isNotEmpty()) delay(170)
            val args = Triple(tab, group, query)
            val filter = format
            val ordering = sort
            value = withContext(Dispatchers.Default) { deviceView(app.platform, all, args.first, args.second, args.third, filter, ordering, plays) }
        }
    }
    val result = view
    val tracks = result?.songs.orEmpty()
    val title = group ?: "On this device"
    val browsing = tab != 0 && group == null
    val picks = remember(tab, group) { SongPicks() }
    OnBack(picks.active) { picks.clear() }
    Rows(Modifier.fillMaxSize(), state, pads()) {
        item {
            PageTop("On this device", sub = if (app.scanning) "Scanning…" else songCount(all.size)) {
                if (!tv && tracks.isNotEmpty()) RoundB(Icons.Rounded.IosShare, "Export playlist", 44.dp, 22.dp) { menu(exportMenu(app, title, tracks)) }
                RoundB(Icons.Rounded.Refresh, "Look again", 44.dp, 22.dp) { app.readOwn() }
            }
            if (!tv) MusicSources(library.settings) {
                picks.clear(); tab = 0; group = null; query = ""; format = 0
                app.readOwn(sourcesChanged = true)
            }
            if (all.isNotEmpty()) Column(Modifier.padding(horizontal = side(), vertical = 8.dp)
                .raisedCard(RoundedCornerShape(26.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segments(listOf("Songs", "Albums", "Artists", "Folders"), tab, Modifier.fillMaxWidth(), 48.dp) {
                    if (it == 3) folders = true else { tab = it; group = null; query = "" }
                }
                if (group != null) Pill(title.take(24), Icons.AutoMirrored.Rounded.ArrowBack) { group = null; query = "" }
                if (!tv) Field(query, "Search songs, artists and albums", Modifier.fillMaxWidth()) { query = it }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Lossless", "FLAC", "Hi-res").forEachIndexed { i, label ->
                        Pill(label, filled = format == i) { format = i }
                    }
                }
                if (!browsing) { if (album) SortKey(listOf("In order") + datedOrders.drop(1).map { it.label }, sort) { inside = it } else SongSort("own", datedOrders, datedOrders[sort]) }
            }
        }
        if (all.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = side(), vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tracks.isNotEmpty() && !picks.active) BigPlay(tracks, title)
            if (!browsing) SelectionBar(picks, tracks, title, 0.dp)
            Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!app.scanning && library.settings.findCovers) {
                    val progress = app.lookupProgress
                    Pill(if (progress == null) "Find missing details online" else "Stop · " + progress, Icons.Rounded.Search) { app.toggleLookup() }
                }
            }
        }
        }
        when {
            result == null || app.own == null -> item { Busy() }
            tracks.isEmpty() -> item { Sorry(if (all.isEmpty()) "No music files found on this device" else "No matching songs", Icons.Rounded.MusicOff, null) }
            browsing -> items(result.groups.size, { result.groups[it].first }) { i ->
                val (name, songs) = result.groups[i]
                val shape = RoundedCornerShape(22.dp)
                Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 6.dp).raisedCard(shape)
                    .tap(shape, label = name) { group = name; query = ""; inside = 0 }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VisibleCover(songs.first())
                    Art(songs.first().art, Modifier.size(58.dp), if (tab == 2) CircleShape else RoundedCornerShape(15.dp), 160)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        T(name, Type.item)
                        T(songCount(songs.size), Type.small, color = paint.soft)
                    }
                    Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, paint.soft)
                }
            }
            else -> items(tracks.size) { i ->
                val t = tracks[i]
                VisibleCover(t)
                if (picks.active) PickRow(picks, t) else SongRow(t, sub = listOfNotNull(t.artist.takeIf { it.isNotBlank() }, t.album?.name, t.year, t.quality).joinToString(" · ")) {
                    if (app.player.queue.value.current?.id != t.id) app.player.play(tracks, i, title)
                    app.nav.show()
                }
            }
        }
    }
}

internal class SongPicks {
    var active by mutableStateOf(false)
    val chosen = mutableStateMapOf<String, Track>()
    fun clear() { active = false; chosen.clear() }
    fun toggle(t: Track) { if (chosen.remove(t.id) == null) chosen[t.id] = t }
    fun ordered(songs: List<Track>): List<Track> {
        val remaining = chosen.toMutableMap()
        return songs.filter { remaining.remove(it.id) != null } + remaining.values
    }
}

@Composable private fun SelectionBar(picks: SongPicks, songs: List<Track>, title: String, pad: Dp = side()) {
    val app = LocalApp.current
    val menu = LocalMenu.current
    Row(Modifier.padding(horizontal = pad, vertical = 4.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!picks.active) Pill("Select songs", Icons.Rounded.Check) { picks.active = true }
        else {
            Pill("Cancel", Icons.Rounded.Close) { picks.clear() }
            T(picks.chosen.size.toString() + " selected", Type.small)
            if (picks.chosen.isNotEmpty()) {
                Pill("Play", Icons.Rounded.PlayArrow, filled = true) { app.player.play(picks.ordered(songs), 0, title, once = true); picks.clear() }
                Pill("Queue", Icons.AutoMirrored.Rounded.QueueMusic) { app.player.add(picks.ordered(songs)); picks.clear() }
                Pill("Add to playlist", Icons.Rounded.Add) { menu(Menu.Add(picks.ordered(songs))); picks.clear() }
            }
            Pill("Select all") { picks.chosen.putAll(songs.associateBy { it.id }) }
        }
    }
}

@Composable private fun PickRow(picks: SongPicks, t: Track) {
    val checked = picks.chosen.containsKey(t.id)
    val p = paint
    Row(Modifier.fillMaxWidth().padding(horizontal = side() - Air.inner)
        .clip(Air.row).background(if (checked) p.text.copy(.10f) else Color.Transparent)
        .semantics { selected = checked }.tap(label = t.title) { picks.toggle(t) }.padding(start = Air.inner, end = 14.dp, top = Air.line, bottom = Air.line),
        verticalAlignment = Alignment.CenterVertically) {
        Art(t.art, Modifier.size(if (LocalForm.current == Form.Phone) Air.cover else 50.dp), Air.pic, 200)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            T(t.title, rowName())
            T(t.artist, rowSmall(), color = p.soft)
        }
        Box(Modifier.size(28.dp).border(1.dp, p.soft, CircleShape)
            .background(if (checked) p.text else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            if (checked) Ic(Icons.Rounded.Check, 18.dp, p.ground)
        }
    }
}

@Composable private fun VisibleCover(t: Track) {
    val app = LocalApp.current
    LaunchedEffect(t.id, t.art) {
        delay(850)
        app.visibleCover(t)
    }
}
