package app.bbmplay.ui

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
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** A kind of station: the word the register knows it by, its name, its sign and its colour. */
private class RadioKind(val tag: String, val name: String, val icon: ImageVector, val color: Color)
private val Kinds by lazy { listOf(
    RadioKind("bollywood", "Bollywood", Icons.Rounded.Clapperboard, Color(0xFFE0368C)), RadioKind("news", "News", Icons.Rounded.Newspaper, Color(0xFF2B6FE0)), RadioKind("sports", "Sports", Icons.Rounded.Trophy, Color(0xFFE88A12)),
    RadioKind("pop", "Pop", Icons.Rounded.MusicNote, Color(0xFF7C3AED)), RadioKind("talk", "Talk", Icons.Rounded.Mic, Color(0xFF0E8F86)), RadioKind("classical", "Classical", Icons.Rounded.Piano, Color(0xFFB4664E)),
    RadioKind("rock", "Rock", Icons.Rounded.Guitar, Color(0xFFD0342C)), RadioKind("jazz", "Jazz", Icons.Rounded.Album, Color(0xFF9A7400)), RadioKind("lofi", "Lo-fi", Icons.Rounded.Headphones, Color(0xFF5B6CFF)),
    RadioKind("electronic", "Electronic", Icons.Rounded.GraphicEq, Color(0xFF0B8FC4)), RadioKind("chillout", "Chill", Icons.Rounded.Bedtime, Color(0xFF4B5FA8)), RadioKind("oldies", "Oldies", Icons.Rounded.Radio, Color(0xFF2E8B57))) }
/** All words the filter offers; the ones above come first. */
private val radioTags by lazy { Kinds.map { it.tag to it.name } + listOf("hiphop" to "Hip-hop", "metal" to "Metal", "ambient" to "Ambient", "country" to "Country", "blues" to "Blues", "reggae" to "Reggae") }
private val radioLanguages = listOf("Any language", "Hindi", "English", "Punjabi", "Urdu", "Bengali", "Tamil", "Telugu", "Marathi", "Gujarati", "Kannada", "Malayalam", "Nepali", "Arabic", "French", "Spanish", "German", "Italian", "Portuguese", "Russian", "Japanese", "Korean", "Chinese", "Turkish", "Dutch", "Indonesian")
private val radioSorts = listOf("Clicks", "Trend", "Votes", "Name")
private val radioCountries by lazy { listOf("" to "All countries") + java.util.Locale.getISOCountries().map { it to java.util.Locale("", it).getDisplayCountry(java.util.Locale.ENGLISH) }.sortedBy { it.second } }
/** What people type for a country besides its name: its codes, and what it is called in daily life. */
internal val countryWords by lazy { radioCountries.map { wordsFor(it.first) } }
private val moreWords = mapOf("GB" to listOf("UK", "England", "Britain", "Scotland", "Wales"), "US" to listOf("America"), "AE" to listOf("UAE", "Emirates", "Dubai"), "NL" to listOf("Holland"), "TR" to listOf("Turkey"), "MM" to listOf("Burma"), "CZ" to listOf("Czech Republic"), "CI" to listOf("Ivory Coast"), "IN" to listOf("Bharat", "Hindustan"))
internal fun wordsFor(c: String) = if (c.isEmpty()) emptyList() else listOfNotNull(c, runCatching { java.util.Locale("", c).isO3Country }.getOrNull()?.takeIf { it.isNotEmpty() }) + moreWords[c].orEmpty()
private const val MINE = 0; private const val NEAR = 1; private const val LOSSLESS = 2; private const val WORLD = 3
/** So many stations stand in the row at the top; the list below goes on after them. */
private const val TOP = 12

/** Set by a key that asks for a station: the page then opens with the cursor in its search. */
internal var stationSought by mutableStateOf(false)

@Composable
fun RadioView() {
    val app = LocalApp.current; val menu = LocalMenu.current; val form = LocalForm.current; val sc = rememberCoroutineScope(); val st = rememberLazyListState()
    // Only what this page shows: the library itself changes every few seconds.
    val saved by remember { app.library.data.map { it.stations }.distinctUntilChanged() }.collectAsState(app.library.data.value.stations)
    val region by remember { app.library.data.map { it.settings.region }.distinctUntilChanged() }.collectAsState(app.library.data.value.settings.region)
    val tuned by remember { app.player.queue.map { q -> q.current?.takeIf { it.live } }.distinctUntilChanged() }.collectAsState(app.player.queue.value.current?.takeIf { it.live })
    val home = (region ?: app.platform.country).uppercase(); val homeName = remember(home) { radioCountries.firstOrNull { it.first == home }?.second }
    var pick by rememberSaveable { mutableIntStateOf(if (saved.isNotEmpty()) MINE else NEAR) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var tag by rememberSaveable { mutableIntStateOf(0) }; var language by rememberSaveable { mutableIntStateOf(0) }; var country by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }; var descending by rememberSaveable { mutableStateOf(true) }
    var q by rememberSaveable { mutableStateOf("") }; var ask by remember { mutableStateOf(q.trim()) }
    LaunchedEffect(q) { if (q.isNotBlank()) delay(350); ask = q.trim() }
    val code = if (pick == NEAR) home else radioCountries[country].first
    val query = Radio.filterQuery(ask, radioTags.getOrNull(tag - 1)?.first.orEmpty(), if (language == 0) "" else radioLanguages[language], code, pick == LOSSLESS, sort, descending)
    // The row at the top and the first list ask for the same: it is read once.
    val near = Radio.popularIn(home); val first = load("radio:$near", 30) { Radio.stations(near) }
    val l = if (query == near || pick == MINE) first else load("radio:$query", 30) { Radio.stations(query) }
    val top = (first.state.value as? Load.Done)?.v?.list?.take(TOP).orEmpty()
    val searching = ask.isNotEmpty()
    // The whole list goes along, so that Next and the needle of the receiver lead to its neighbours.
    fun play(t: Track, from: List<Station>, name: String) { if (app.player.queue.value.current?.id == t.id) app.player.toggle() else app.player.play(from.map { it.track }, from.indexOfFirst { it.track.id == t.id }.coerceAtLeast(0), name) }
    val popularName = if (homeName != null) "Popular in $homeName" else "Popular near you"
    fun kind(i: Int) { tag = if (tag == i) 0 else i; if (pick == MINE) pick = NEAR; if (form != Form.Tv) sc.launch { st.animateScrollToItem(3) } }

    val listTitle = listOfNotNull(when (pick) { MINE -> "Your stations"; NEAR -> if (query == near && top.size > 3) "More near you" else "Near you"; LOSSLESS -> "Lossless stations"; else -> radioCountries[country].second.takeIf { country > 0 } ?: "Around the world" }, radioTags.getOrNull(tag - 1)?.second?.takeIf { pick != MINE }).joinToString(" · ")
    // On a phone the search and its filters lie at the bottom, right above the bars, where the thumb is.
    val low = form == Form.Phone && !LocalLow.current; val field = remember { FocusRequester() }; val typed = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    LaunchedEffect(stationSought) { if (stationSought) { delay(350); if (form != Form.Tv) runCatching { field.requestFocus() }; stationSought = false } }
    LaunchedEffect(ask) { if (low && ask.isNotEmpty()) st.scrollToItem(0) }
    val tuning = @Composable { by: Dp -> RoundB(Icons.Rounded.Tune, "Station filters", by, by / 2, fill = if (filters) paint.fill else paint.high, color = if (filters) paint.onFill else paint.text) { filters = !filters; if (filters && pick == MINE) pick = NEAR; if (low && filters) sc.launch { st.animateScrollToItem(if (searching) 1 else 4) } } }
    // A station of one's own is kept, shown and played at once.
    val add = { typed: String -> menu(StationSheet(null, typed) { t -> pick = MINE; q = ""; ask = ""; app.player.play(listOf(t) + app.library.data.value.stations.filter { it.id != t.id }, 0, "Your stations") }) }
    val adding = @Composable { by: Dp -> RoundB(Icons.Rounded.Add, "Add a station", by, by / 2, fill = paint.high) { add("") } }
    Box(Modifier.fillMaxSize()) {
    Rows(state = st, contentPadding = if (low) PaddingValues(top = LocalHead.current + 12.dp, bottom = LocalFoot.current + 92.dp) else pads()) {
        item("head", "head") {
            PageTop("Radio", sub = "Live stations from all over the world") { if (!low) { adding(46.dp); Spacer(Modifier.width(10.dp)); tuning(46.dp) } }
            if (!low) Field(q, "Search stations", focus = field, modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = side(), vertical = 6.dp)) { q = it }
        }
        if (!searching) {
            item("banner", "banner") { RadioBanner(tuned, homeName, tuned?.let { t -> saved.any { it.id == t.id } } == true, top.isNotEmpty()) { top.randomOrNull()?.let { play(it.track, top, popularName) } } }
            item("popular", "popular") { if (top.size > 3) Popular(top, popularName, tuned?.id) { play(it, top, popularName) } else if (first.state.value == Load.Busy) PopularGhosts() }
            item("kinds", "kinds") { KindRow(tag, ::kind) }
        }
        item("tabs", "tabs") {
            Heading(listTitle, modifier = Modifier.padding(top = Air.part - Air.head))
            PageTabs(listOf("Mine", "Near you", "Lossless", "World"), pick, Modifier.padding(horizontal = side()).widthIn(max = 580.dp).fillMaxWidth(), 48.dp) { pick = it; if (it == NEAR || it == WORLD) country = 0 }
            if (pick != MINE && filters) {
                Spacer(Modifier.height(10.dp))
                Chips(listOf(if (tag == 0) "All kinds" else radioTags[tag - 1].second, radioLanguages[language], if (pick == NEAR) "Near you · $code" else radioCountries[country].second, "Sort · " + radioSorts[sort], if (descending) "↓ Descending" else "↑ Ascending", "Reset"), -1) { when (it) {
                    0 -> menu(Menu.Pick("Kind of station", listOf("All kinds") + radioTags.map { t -> t.second }, tag) { i -> tag = i })
                    1 -> menu(Menu.Pick("Station language", radioLanguages, language) { i -> language = i })
                    2 -> menu(Menu.Pick("Country", radioCountries.map { c -> c.second }, if (pick == NEAR) radioCountries.indexOfFirst { c -> c.first == code } else country, countryWords) { i -> country = i; if (pick == NEAR) pick = WORLD })
                    3 -> menu(Menu.Pick("Sort stations by", radioSorts, sort) { i -> sort = i; descending = i != 3 })
                    4 -> descending = !descending
                    else -> { tag = 0; language = 0; country = 0; sort = 0; descending = true; pick = WORLD; q = ""; ask = "" } } }
            }
            Spacer(Modifier.height(10.dp))
        }
        val shown: List<Station> = if (pick == MINE) saved.filter { ask.isEmpty() || it.title.contains(ask, true) || it.artist.contains(ask, true) }.map { Station(it) }
            else (l.state.value as? Load.Done)?.v?.list.orEmpty().let { if (query == near && top.size > 3) it.drop(TOP) else it }
        val state = l.state.value
        if (pick != MINE && state is Load.Busy) item("busy") { Busy() }
        else if (pick != MINE && state is Load.Failed) item("failed") { Sorry(state.why) { l.again() } }
        else if (shown.isEmpty()) item("none") { when {
            pick == MINE && ask.isEmpty() -> Sorry("Your favourite stations live here. Press the star on a station to keep it", Icons.Rounded.StarBorder, "Find stations near you") { pick = NEAR }
            query == near && top.size > 3 -> Sorry("That's every station near you", Icons.Rounded.Radio, "Look around the world") { pick = WORLD; country = 0 }
            pick != WORLD || country > 0 -> Sorry("No stations found here", Icons.Rounded.Radio, "Look around the world") { pick = WORLD; country = 0 }
            else -> Sorry("No stations found. If you know its stream address, you can add it", Icons.Rounded.Radio, "Add a station") { add(ask.takeIf { "://" in it || '/' in it }.orEmpty()) } } }
        else { if (pick != MINE && (state as? Load.Done)?.v?.kept == true) item("kept") { KeptNotice { first.again(); l.again() } }
            if (pick == MINE && !searching) item("own", "own") { Pill("Add a station", Icons.Rounded.Add, modifier = Modifier.padding(horizontal = side(), vertical = 4.dp)) { add("") } }
            stationRows(shown, tuned?.id, saved) { t -> play(t, shown, listTitle) } }
        item("source") { T("Stations and play counts come from Radio Browser, a public register. The list kept for bad days is from Verified Radio Streams.", Type.small, Modifier.padding(horizontal = side(), vertical = 16.dp), paint.soft, 2) }
    }
    if (low) Field(q, "Search stations", Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(LocalFoot.current, typed) + 8.dp).padding(horizontal = side()).widthIn(max = 620.dp).fillMaxWidth().background(paint.ground, RoundedCornerShape(28.dp)), focus = field, end = { adding(42.dp); Spacer(Modifier.width(6.dp)); tuning(42.dp) }) { q = it }
    }
}

/** The register is silent: what is shown was kept for that. */
@Composable private fun KeptNotice(again: () -> Unit) { val sh = RoundedCornerShape(16.dp)
    Row(Modifier.padding(horizontal = side(), vertical = 4.dp).fillMaxWidth().raisedCard(sh).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.CloudOff, 19.dp, paint.soft); T("The live directory isn't answering. These stations are kept in the app.", Type.small, Modifier.weight(1f).padding(horizontal = 11.dp), paint.soft, 3); Pill("Try again", onClick = again) } }

/** The stations below one another; two side by side where there is room. */
private fun LazyListScope.stationRows(l: List<Station>, now: String?, saved: List<Track>, play: (Track) -> Unit) {
    items((l.size + 1) / 2, { "s:" + l[it * 2].track.id }, { "station" }) { i -> Room { room ->
        val pair = l.subList(i * 2, minOf(i * 2 + 2, l.size)); val row = @Composable { s: Station, m: Modifier -> StationRow(s, s.track.id == now, saved.any { it.id == s.track.id }, m) { play(s.track) } }
        val rim = side() - if (LocalForm.current == Form.Tv) 8.dp else 0.dp
        if (room > 740.dp) Row(Modifier.padding(horizontal = rim), Arrangement.spacedBy(if (LocalForm.current == Form.Tv) 20.dp else 14.dp)) { pair.forEach { row(it, Modifier.weight(1f)) }; if (pair.size == 1) Spacer(Modifier.weight(1f)) }
        else Column(Modifier.padding(horizontal = rim)) { pair.forEach { row(it, Modifier) } } } }
}

/** One station: its round picture, what it is, a star that keeps it, and the sign that starts it. The star is reached from the row with Right. */
@Composable private fun StationRow(s: Station, now: Boolean, kept: Boolean, modifier: Modifier = Modifier, play: () -> Unit) {
    val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val t = s.track; val tv = LocalForm.current == Form.Tv; val sh = if (tv) RoundedCornerShape(24.dp) else Air.row
    // On a narrow phone the place says more than the country, and the sound's format is found in the player.
    val wide = LocalWide.current || LocalForm.current == Form.Tv; val near = listOfNotNull(s.place, s.language, s.kind)
    val about = if (wide || near.isEmpty()) listOfNotNull(t.artist.ifEmpty { null }, t.quality?.takeIf { !t.lossless }).joinToString(" • ") else near.joinToString(" • ")
    Row(modifier.fillMaxWidth().then(if (tv) Modifier.padding(vertical = 3.dp).clip(sh).background(if (now) p.text.copy(.09f) else Color.Transparent) else Modifier.songField(now)), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).tap(sh, sink = .985f, label = "Play ${t.title}", hold = { menu(Menu.ForSong(t)) }, onClick = play).padding(start = if (tv) 8.dp else Air.inner, top = if (tv) 8.dp else Air.line, bottom = if (tv) 8.dp else Air.line, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PlaySign(now, 40.dp, first = true) { StationLogo(t, if (tv) 54.dp else Air.cover, CircleShape) }
            Column(Modifier.weight(1f).padding(start = Air.text)) {
                T(t.title, rowName(), color = if (now) p.accent else p.text)
                Row(verticalAlignment = Alignment.CenterVertically) { if (t.lossless) { Tag("LOSSLESS"); Spacer(Modifier.width(6.dp)) }; T(about, rowSmall(), color = p.soft) }
            }
            if (s.plays > 0 && LocalWide.current) Plays(s.plays, p.soft, Modifier.padding(start = 10.dp))
        }
        RoundB(if (kept) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (kept) "Remove from your stations" else "Keep this station", 42.dp, 21.dp, if (kept) starred(p) else p.soft) { keepStation(app, t, menu) }
        if (!tv && now) Box(Modifier.padding(start = 2.dp, end = 10.dp).tap(CircleShape, sink = .88f, onClick = play).semantics { contentDescription = if (now) "Play or pause ${t.title}" else "Start ${t.title}" }) { PlaySign(now, 40.dp) }
        else Spacer(Modifier.width(if (tv) 8.dp else 4.dp))
    }
}
/** Gold, as deep as the page asks for. */
@Composable internal fun starred(p: Paint) = remember(p) { readable(Color(0xFFE5A912), p.accentGrounds().let { l -> if (p.dark) l.maxBy { it.luminance() } else l.minBy { it.luminance() } }, 3.2f) }
@Composable private fun Plays(n: Long, color: Color, modifier: Modifier = Modifier) = Row(modifier.clearAndSetSemantics { contentDescription = "$n plays in the last 24 hours" }, verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Headphones, 13.dp, color); Spacer(Modifier.width(4.dp)); T("%,d".format(java.util.Locale.ENGLISH, n), Type.small.copy(fontSize = 12.5.sp), color = color) }

/** The round play sign. Only the station that is on listens to the player. With [first] it lies as moving bars on the station's picture. */
@Composable private fun PlaySign(now: Boolean, size: Dp, first: Boolean = false, under: (@Composable () -> Unit)? = null) {
    val p = paint
    if (first) { Box(contentAlignment = Alignment.Center) { under?.invoke(); if (now) Box(Modifier.matchParentSize().clip(CircleShape).background(Color.Black.copy(.55f)), contentAlignment = Alignment.Center) { Dancing() } }; return }
    val on = now && LocalApp.current.player.state.collectAsState().value.playing
    val g = if (softKeys()) rememberGlow() else null
    // In a list only the station that plays glows; the others wait as raised keys.
    Box(Modifier.size(size).then(if (g == null) Modifier.clip(CircleShape).background(p.fill) else if (now) Modifier.glowing(g) else Modifier.raised()), contentAlignment = Alignment.Center) { Ic(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, size * .46f, if (g == null) p.onFill else if (now) g.ink else p.text) }
}

private val plates = listOf(0xFF7C3AED, 0xFFE0368C, 0xFF2B6FE0, 0xFF0E8F86, 0xFFE8742A, 0xFFB4664E, 0xFF5B6CFF, 0xFF2E8B57).map { Color(it) }
private fun plate(t: Track) = plates[(t.title.hashCode() and 0x7fffffff) % plates.size]
/** The station's own picture on white, as most are made for; without one its first letters on a colour of its own. */
@Composable internal fun StationLogo(t: Track, size: Dp, shape: Shape) {
    val c = calm(plate(t), .16f); val letters = remember(t.title) { t.title.split(' ', '-', '.').filter { it.firstOrNull()?.isLetterOrDigit() == true }.take(2).joinToString("") { it.take(1).uppercase() } }
    Box(Modifier.size(size).clip(shape).background(c), contentAlignment = Alignment.Center) {
        T(letters.ifEmpty { "FM" }, Type.head.copy(fontSize = (size.value * .34f).sp, lineHeight = (size.value * .4f).sp), Modifier.clearAndSetSemantics { }, Color.White)
        if (t.art != null) Picture(t.art, Modifier.matchParentSize())
    }
}
/** Nothing at all until the picture is there, so that the letters show wherever it stays away. */
@Composable private fun Picture(url: String, modifier: Modifier) { var there by remember(url) { mutableStateOf(false) }
    coil3.compose.AsyncImage(url, null, modifier.then(if (there) Modifier.background(Color.White) else Modifier), contentScale = androidx.compose.ui.layout.ContentScale.Fit, onSuccess = { there = true }) }

// ---- the top of the page
/** What is on, or an invitation to be surprised: one line on the page itself, with the key at its end. */
@Composable private fun RadioLine(on: Track?, where: String?, kept: Boolean, ready: Boolean, surprise: () -> Unit) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val g = rememberGlow()
    Row(Modifier.padding(horizontal = side()).padding(top = 12.dp, bottom = 24.dp).widthIn(max = 760.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (on != null) { Art(on.art, Modifier.size(64.dp), RoundedCornerShape(16.dp), 240, Icons.Rounded.Radio); Spacer(Modifier.width(Air.text)) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            if (on != null) Row(Modifier.padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) { Dancing(12.dp, p.accent); Spacer(Modifier.width(7.dp)); T("ON AIR", Type.tag, color = p.accent) }
            T(on?.title ?: "Tune in to the world", Type.head.copy(fontSize = 22.sp, lineHeight = 27.sp), lines = 2)
            T(on?.let { listOfNotNull(it.artist.ifEmpty { null }, it.quality).joinToString(" • ") } ?: if (where != null) "Start with what $where listens to" else "News, music and talk, live", Type.small, Modifier.padding(top = 3.dp), p.soft, 2)
        }
        if (on != null) { RoundB(if (kept) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (kept) "Remove the station on air" else "Keep the station on air", 44.dp, 22.dp, if (kept) p.accent else p.soft) { keepStation(app, on, menu) }; Spacer(Modifier.width(6.dp)); GlowPlay(56.dp) }
        else if (ready) Box(Modifier.size(56.dp).tap(CircleShape, sink = 0.90f, onClick = surprise).semantics { contentDescription = "Surprise me" }.glowing(g), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.PlayArrow, 30.dp, g.ink) }
    }
}
/** What is on, or an invitation to be surprised, beside a small picture drawn by the app itself in the chosen accent. */
@Composable private fun RadioBanner(on: Track?, where: String?, kept: Boolean, ready: Boolean, surprise: () -> Unit) {
    if (LocalForm.current != Form.Tv) { RadioLine(on, where, kept, ready, surprise); return }
    val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val sh = RoundedCornerShape(28.dp); val wide = LocalWide.current || LocalForm.current == Form.Tv
    val chosen by remember { app.library.data.map { it.settings.accent }.distinctUntilChanged() }.collectAsState(app.library.data.value.settings.accent)
    val base = remember(chosen) { calm(accentOf(chosen)?.let { Color(it.key) } ?: Color(0xFF5B34D6), .10f) }
    val white = remember(p) { staged(p).copy(soft = Color.White.copy(.88f), fill = Color.White, onFill = Color(0xFF14110F)) }
    Box(Modifier.padding(horizontal = side(), vertical = 10.dp).fillMaxWidth().heightIn(min = if (LocalForm.current == Form.Tv) 172.dp else if (wide) 212.dp else 196.dp).clip(sh).background(base), contentAlignment = Alignment.CenterStart) {
        RadioScene(base, Modifier.matchParentSize())
        CompositionLocalProvider(LocalPaint provides white) {
            Column(Modifier.fillMaxWidth(if (wide) .56f else .53f).padding(start = if (wide) 30.dp else 20.dp, top = 18.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { if (on != null) { Dancing(12.dp); Spacer(Modifier.width(7.dp)) }; T(if (on != null) "ON AIR" else "LIVE RADIO", Type.tag, color = white.soft) }
                T(on?.title ?: "Tune in to the world", (if (wide) Type.title else Type.head.copy(fontSize = 24.sp, lineHeight = 28.sp)), Modifier.padding(top = 5.dp), lines = 2)
                T(on?.let { listOfNotNull(it.artist.ifEmpty { null }, it.quality).joinToString(" • ") } ?: if (where != null) "Start with what $where listens to" else "News, music and talk, live", Type.small, Modifier.padding(top = 4.dp), white.soft, 2)
                if (on != null || ready) Row(Modifier.padding(top = 14.dp).then(if (LocalForm.current == Form.Tv) Modifier.lane().focusGroup() else Modifier), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    if (on != null) { PlayPause(48.dp, Color.White, white.onFill)
                        RoundB(if (kept) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (kept) "Remove the station on air" else "Keep the station on air", 44.dp, 21.dp, fill = Color.White.copy(.16f)) { keepStation(app, on, menu) }
                        RoundB(Icons.Rounded.OpenInFull, "Open the player", 44.dp, 19.dp, fill = Color.White.copy(.16f)) { app.nav.show() } }
                    else Pill("Surprise me", Icons.Rounded.PlayArrow, filled = true, onClick = surprise)
                }
            }
        }
    }
}

/** A little radio in the hills by night. Flat colours only, and it stands still. */
@Composable private fun RadioScene(base: Color, modifier: Modifier) = Canvas(modifier.clearAndSetSemantics { }) {
    val k = size.height / 200f; val ox = size.width - 232f * k
    fun at(x: Float, y: Float) = Offset(ox + x * k, y * k)
    val cream = Color(0xFFFFE8CF); val warm = Color(0xFFFF9A5A); val rose = Color(0xFFFF7FA8); val ink = lerp(base, Color.Black, .45f); val pale = lerp(base, Color.White, .16f)
    drawCircle(pale.copy(.75f), 78f * k, at(146f, 92f)); drawCircle(lerp(base, Color.White, .26f).copy(.8f), 54f * k, at(146f, 92f))
    for ((x, y, r) in listOf(Triple(38f, 34f, 1.6f), Triple(214f, 78f, 1.8f), Triple(76f, 22f, 1.3f), Triple(182f, 18f, 1.5f), Triple(24f, 86f, 1.4f), Triple(224f, 24f, 1.4f))) drawCircle(cream.copy(.8f), r * k, at(x, y))
    fun hill(y0: Float, c1: Float, y1: Float, c: Color) = drawPath(Path().apply { moveTo(0f, size.height); lineTo(0f, y0 * k); cubicTo(size.width * .35f, c1 * k, size.width * .6f, (y1 + 34f) * k, size.width, y1 * k); lineTo(size.width, size.height); close() }, c)
    hill(196f, 172f, 134f, lerp(base, Color.White, .10f)); hill(206f, 196f, 162f, ink)
    // What the aerial sends out.
    for (i in 1..3) drawArc(warm.copy(1f - i * .22f), 205f, 130f, false, at(196f - i * 13f, 42f - i * 13f), Size(i * 26f * k, i * 26f * k), style = Stroke(3f * k, cap = StrokeCap.Round))
    // Leaves beside it.
    for ((dx, dy, w) in listOf(Triple(-20f, -44f, 9f), Triple(-2f, -60f, 10f), Triple(16f, -40f, 9f))) drawPath(Path().apply { val a = at(66f, 180f); val b = at(66f + dx, 180f + dy); val m = Offset((a.x + b.x) / 2, (a.y + b.y) / 2); moveTo(a.x, a.y); quadraticTo(m.x - w * k, m.y, b.x, b.y); quadraticTo(m.x + w * k, m.y, a.x, a.y); close() }, if (dx < -10f) Color(0xFF3FBF9B) else Color(0xFF63D6B2))
    // The set: aerial, handle, body, speaker, dial and two knobs.
    drawLine(cream, at(186f, 100f), at(196f, 44f), 3f * k, StrokeCap.Round); drawCircle(warm, 4.6f * k, at(196f, 42f))
    drawRoundRect(cream, at(106f, 82f), Size(62f * k, 40f * k), CornerRadius(14f * k), Stroke(6f * k))
    drawRoundRect(ink, at(90f, 172f), Size(16f * k, 12f * k), CornerRadius(4f * k)); drawRoundRect(ink, at(184f, 172f), Size(16f * k, 12f * k), CornerRadius(4f * k))
    drawRoundRect(lerp(cream, warm, .55f), at(74f, 98f), Size(142f * k, 80f * k), CornerRadius(18f * k)); drawRoundRect(cream, at(74f, 98f), Size(142f * k, 73f * k), CornerRadius(18f * k))
    val s = at(112f, 135f); drawCircle(ink, 28f * k, s); drawCircle(rose, 21f * k, s); drawCircle(ink, 15f * k, s); drawCircle(cream, 5f * k, s)
    drawRoundRect(ink, at(150f, 110f), Size(54f * k, 22f * k), CornerRadius(6f * k)); for (i in 0..6) drawLine(cream.copy(.75f), at(157f + i * 6.7f, 116f), at(157f + i * 6.7f, if (i % 3 == 0) 125f else 121f), 1.5f * k, StrokeCap.Round); drawLine(warm, at(181f, 112.5f), at(181f, 129.5f), 2.4f * k, StrokeCap.Round)
    for ((x, c) in listOf(162f to warm, 192f to rose)) { drawCircle(c, 9.5f * k, at(x, 150f)); drawLine(ink, at(x, 150f), at(x + 3.6f, 144.6f), 2f * k, StrokeCap.Round) }
    // Two notes that got away.
    fun note(x: Float, y: Float, z: Float, c: Color) { drawOval(c, at(x - 5f * z, y - 3.6f * z), Size(10f * z * k, 7.4f * z * k)); drawLine(c, at(x + 4f * z, y), at(x + 4f * z, y - 21f * z), 2.2f * z * k, StrokeCap.Round); drawPath(Path().apply { val a = at(x + 4f * z, y - 21f * z); moveTo(a.x, a.y); quadraticTo(a.x + 9f * z * k, a.y + 4f * z * k, a.x + 6f * z * k, a.y + 13f * z * k) }, c, style = Stroke(2.4f * z * k, cap = StrokeCap.Round)) }
    note(66f, 92f, 1.15f, rose); note(92f, 58f, .9f, warm)
}

/** The stations started most often in this country, as the register counts them. */
@Composable private fun Popular(l: List<Station>, title: String, now: String?, play: (Track) -> Unit) {
    val st = rememberLazyListState(); val form = LocalForm.current; val lead = remember { FocusRequester() }
    Column { Steps(st, form == Form.Desk && LocalWide.current, false) { Heading(title, if (l.any { it.plays > 0 }) "Most played in the last 24 hours" else null) }
        LazyRow((if (form == Form.Tv) Modifier.lane().focusRestorer(lead) else Modifier.focusGroup()).grab(st, true), st, PaddingValues(horizontal = side(), vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(l.size, { l[it].track.id }) { i -> StationCard(l[i], l[i].track.id == now, if (i == 0) Modifier.focusRequester(lead) else Modifier) { play(l[i].track) } } } }
}
@Composable private fun StationCard(s: Station, now: Boolean, modifier: Modifier, play: () -> Unit) {
    val p = paint; val menu = LocalMenu.current; val t = s.track; val sh = RoundedCornerShape(24.dp); val (a, _) = moodGround(plate(t), p.dark)
    Column(modifier.width(164.dp).tap(sh, grow = 1.04f, label = "Play ${t.title}", hold = { menu(Menu.ForSong(t)) }, onClick = play).raisedCard(sh)) {
        Box(Modifier.fillMaxWidth().height(124.dp).background(a)) {
            Box(Modifier.align(Alignment.Center).offset(y = if (s.plays > 0) 12.dp else 0.dp)) { StationLogo(t, 66.dp, RoundedCornerShape(20.dp)) }
            if (s.plays > 0) Plays(s.plays, Color.White, Modifier.align(Alignment.TopStart).padding(9.dp).clip(CircleShape).background(Color.Black.copy(.62f)).padding(horizontal = 8.dp, vertical = 3.dp))
            Box(Modifier.align(Alignment.BottomEnd).padding(9.dp)) { PlaySign(now, 34.dp) }
        }
        Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) { T(t.title, Type.item.copy(fontSize = 15.sp), color = if (now) p.accent else p.text); T(listOfNotNull(s.place, s.language).distinct().joinToString(" • ").ifEmpty { "Live radio" }, Type.small.copy(fontSize = 13.sp), color = p.soft) }
    }
}
/** Holds the place, so that nothing below jumps when the stations arrive. */
@Composable private fun PopularGhosts() { val p = paint; Column(Modifier.semantics { contentDescription = "Loading" }) { Box(Modifier.padding(start = side() + 4.dp, top = 24.dp, bottom = 14.dp).size(190.dp, 22.dp).clip(CircleShape).background(p.high)); Row(Modifier.wrapContentWidth(Alignment.Start, true).padding(start = side(), top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(14.dp)) { repeat(8) { Box(Modifier.size(164.dp, 184.dp).clip(RoundedCornerShape(24.dp)).background(p.high)) } } } }

/** What one may be in the mood for; pressed again it is let go. */
@Composable private fun KindRow(chosen: Int, pick: (Int) -> Unit) {
    val st = rememberLazyListState(); val form = LocalForm.current; val lead = remember { FocusRequester() }; val p = paint; val sh = RoundedCornerShape(24.dp)
    Column(Modifier.padding(top = 8.dp)) { Steps(st, form == Form.Desk && LocalWide.current, false) { Heading("What are you in the mood for?") }
        LazyRow((if (form == Form.Tv) Modifier.lane().focusRestorer(lead) else Modifier.focusGroup()).grab(st, true), st, PaddingValues(horizontal = side(), vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(Kinds.size) { i -> val k = Kinds[i]; val on = chosen == i + 1; val c = calm(k.color, .17f)
                Column((if (i == 0) Modifier.focusRequester(lead) else Modifier).width(108.dp).tap(sh, grow = 1.04f, role = androidx.compose.ui.semantics.Role.Tab, label = k.name) { pick(i + 1) }.semantics { selected = on }.raisedCard(sh).then(if (on) Modifier.border(2.dp, p.accent, sh) else Modifier).padding(horizontal = 8.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(52.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) { Ic(if (on) Icons.Rounded.Check else k.icon, 25.dp, Color.White) }
                    T(k.name, Type.item.copy(fontSize = 14.sp), Modifier.padding(top = 10.dp), align = TextAlign.Center) } } } }
}

/** Keeps a station, or lets go of it. One that was typed in stands in no register, so it can be brought back; a television asks first. */
internal fun keepStation(app: Bbm, t: Track, open: (Menu?) -> Unit) { val gone = app.library.data.value.stations.any { it.id == t.id }
    if (!gone || !Radio.mine(t)) app.library.station(t)
    else if (app.platform.form == Form.Tv) open(Menu.Ask("Remove ${t.title}?", "You added this station yourself. To have it back you would type its address again.", "Remove") { app.library.station(t) })
    else { app.library.station(t); app.say("Removed ${t.title}") { if (app.library.data.value.stations.none { it.id == t.id }) app.library.station(t) } } }

/** A station by its address, for those that no register knows. It is asked before it is kept, and can be kept all the same when it is silent just now. */
internal class StationSheet(val old: Track?, val typed: String = "", val done: (Track) -> Unit = {}) : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val sc = rememberCoroutineScope()
    var at by remember { mutableStateOf(old?.id ?: typed) }; var name by remember { mutableStateOf(old?.title.orEmpty()) }; var say by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }; var silent by remember { mutableStateOf(false) }; val first = remember { FocusRequester() }; val second = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(250); runCatching { (if (old == null) first else second).requestFocus() } }
    fun keep(url: String, called: String?, quality: String?) { val t = Radio.byHand(url, name.trim().ifEmpty { called ?: url.substringAfter("://").substringBefore('/').substringBefore(':').removePrefix("www.") }, quality)
        app.library.ownStation(t, old); app.say(if (old == null) "Added ${t.title}" else "Saved"); close(); if (old == null) done(t) }
    fun ok() { if (busy) return; if (at.isBlank()) { say = "Type or paste the station's stream address"; return }
        if (old != null && at.trim() == old.id) { keep(old.id, old.title, old.quality); return }
        busy = true; silent = false; say = "Listening for the station…"
        sc.launch { try { val h = Radio.hear(at); keep(h.url, h.name, h.quality) } catch (e: CancellationException) { throw e } catch (e: Exception) { silent = Radio.meant(at).isNotEmpty(); say = plain(e, "Nothing answers at this address. Check it for a typing mistake") } finally { busy = false } } }
    Column(Modifier.roll().padding(horizontal = 24.dp).padding(bottom = 24.dp)) { T(if (old == null) "Add a station" else "Change this station", Type.head, Modifier.padding(vertical = 8.dp).padding(end = 34.dp))
        T("Paste the address of its live stream. Most stations give it on their website, often under Listen live or Streams.", Type.body, color = p.soft, lines = 5); Spacer(Modifier.height(14.dp))
        Field(at, "Stream address", icon = Icons.Rounded.Link, focus = first, action = ImeAction.Next, onDone = { runCatching { second.requestFocus() } }) { at = it; say = null; silent = false }; Spacer(Modifier.height(10.dp))
        Field(name, "Name, if you like", icon = Icons.Rounded.Radio, focus = second, action = ImeAction.Done, onDone = ::ok) { name = it.take(80) }
        say?.let { T(it, Type.small, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, p.text, 4) }; Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (silent) Pill("Keep it anyway", big = true, modifier = Modifier.weight(1f)) { keep(Radio.meant(at).first(), null, null) }
            Pill(if (busy) "Checking…" else if (silent) "Try again" else if (old == null) "Add and play" else "Save", filled = true, big = true, modifier = Modifier.weight(1f)) { ok() } } } } }
