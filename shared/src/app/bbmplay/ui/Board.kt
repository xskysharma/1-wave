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
import kotlinx.coroutines.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.bbmplay.audio.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.text.style.TextAlign

/** Search on a television. The field stands at the top, what is found right below it, and at the foot lies a keyboard as on a phone, with the words it expects above the keys. Nothing moves while one types: up leads to the words and the songs, down back to the very key one came from. */
@Composable
internal fun TvSearch(app: Bbm) { val nav = app.nav; val p = paint; val still = LocalStill.current; val grip = remember { Grip() }; val keep = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    AnimatedVisibility(nav.spot, enter = fadeIn(tween(if (still) 0 else 160)), exit = fadeOut(tween(if (still) 0 else 140))) {
        var q by remember { mutableStateOf(nav.ask) }; val clean = q.trim(); val full = nav.ask.isNotEmpty() && q == nav.ask; var own by remember { mutableStateOf(false) }; val d by app.library.data.collectAsState(); var sug by remember { mutableStateOf<Suggestions?>(null) }
        val board = remember { FocusRequester() }; val field = remember { FocusRequester() }; val top = remember { FocusRequester() }; val found = remember { FocusRequester() }; var held by remember { mutableStateOf(false) }
        var typing by remember { mutableStateOf(false) }
        fun resumeTyping() = runCatching { board.requestFocus() }.getOrDefault(false)
        LaunchedEffect(clean, full) { sug = null; if (clean.isEmpty() || full) { sug = null; return@LaunchedEffect }; delay(160); sug = runCatching { withContext(Dispatchers.Default) { YtMusic.suggest(clean) } }.getOrNull() }
        fun all(x: String) { val t = x.trim(); if (t.isEmpty()) return; own = false; if (app.link(t)) { nav.spot = false; return }; app.library.searched(t); q = t; nav.ask = t }
        fun play(t: Track) { nav.spot = false; if (t.source == Source.YouTube) app.player.playSong(t, word("Search")) else app.player.play(listOf(t), 0, word("Search")) }
        // Back goes one step: from the answers to the keys, from the TV's own keyboard to this one, then out.
        DisposableEffect(Unit) { nav.spotBack = { if (own) { own = false; true } else if (nav.ask.isNotEmpty() && q == nav.ask) { nav.ask = ""; true } else if (!typing) resumeTyping() else false }; onDispose { nav.spotBack = null } }
        LaunchedEffect(full, own) { /* Back from a song or an album that was found here: on to the very same line. */ if (full && !own && grip.of == nav.ask && grip.kept.known) { repeat(14) { delay(70); if (grip.kept.back() && grip.take()) return@LaunchedEffect }; if (grip.take()) return@LaunchedEffect }; grip.forget(); grip.of = nav.ask; val to = if (own) field else if (full) found else board; repeat(40) { delay(70); if (runCatching { to.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }; runCatching { top.requestFocus() } }
        LaunchedEffect(nav.menu) { if (nav.menu) grip.hold() else repeat(10) { delay(70); if (grip.back()) return@LaunchedEffect } }
        LaunchedEffect(held, full, own, nav.menu) { if (!held && !nav.menu) { delay(250); if (!grip.take() && !runCatching { (if (own) field else if (full) found else board).requestFocus() }.getOrDefault(false)) runCatching { top.requestFocus() } } }
        val big = Type.head.copy(fontSize = 22.sp, fontWeight = FontWeight.Medium); val words = remember(sug, d.searches, clean) { (if (clean.isEmpty()) d.searches else sug?.words.orEmpty().filter { !it.equals(clean, true) }).take(8) }
        val mine = remember(clean, d.liked, d.recent, d.playlists, d.downloads) { if (clean.isEmpty()) d.recent.take(12) else (d.recent + d.liked + d.downloads.values.map { it.track } + d.playlists.flatMap { it.tracks }).asSequence().filter { it.title.startsWith(clean, true) || it.title.contains(" $clean", true) || it.artist.startsWith(clean, true) }.distinctBy { it.id }.take(4).toList() }
        val menu = LocalMenu.current; val greets = d.settings.kiss; val stir = rememberStir(greets); val hits = remember(mine, sug) { val ids = mine.map { it.id }.toSet(); mine.map { Song(it) } + sug?.hits.orEmpty().filter { it !is Song || it.track.id !in ids } }
        Gripped(grip) { Column(Modifier.fillMaxSize().gripped(grip).then(if (nav.spot && !nav.menu) Modifier.stay() else Modifier).onFocusChanged { held = it.hasFocus }.background(p.ground).background(Brush.verticalGradient(listOf(p.glow.copy(if (p.pure) 0f else 0.22f), Color.Transparent)))
            // A keyboard that is plugged in, or a phone used as a remote, types here too.
            .onKeyEvent { e -> val c = e.utf16CodePoint; if (own || full || e.type != KeyEventType.KeyDown) false else if (e.key == Key.Backspace) { q = q.dropLast(1); true } else if (c in 32..0xFFFF && c != 127 && Character.isDefined(c) && !Character.isISOControl(c) && e.key != Key.DirectionCenter && e.key != Key.Enter) { q += c.toChar(); true } else false }) {
            Row(Modifier.fillMaxWidth().onPreviewKeyEvent { e -> !own && !full && e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown && resumeTyping() }.padding(start = 51.dp, end = 51.dp, top = 29.dp), verticalAlignment = Alignment.CenterVertically) {
                // The ring and its greeting stay where they are, so that the field keeps its width while one types.
                WaveRing(46.dp, stir = stir); if (greets) { Spacer(Modifier.width(14.dp)); T(Hello.WORDS, big) }; Spacer(Modifier.width(20.dp))
                Row(Modifier.weight(1f).height(56.dp).then(if (full) Modifier.focusRequester(top).tap(CircleShape, sink = 0.99f, label = tr("Change the search")) { nav.ask = "" } else if (!own) Modifier.focusRequester(top).tap(CircleShape, sink = 0.99f, label = tr("Return to keyboard")) { resumeTyping() } else Modifier).pane(CircleShape).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { if (q.isEmpty()) T(tr("Songs, artists, albums, lyrics"), big, color = p.faint)
                        if (own) BasicTextField(q, { q = it; if (it != nav.ask) nav.ask = "" }, Modifier.fillMaxWidth().focusRequester(field).semantics { contentDescription = tr("Search") }, textStyle = LocalTextStyle.current.merge(big).copy(color = p.text), singleLine = true, cursorBrush = SolidColor(p.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { if (clean.isEmpty()) own = false else all(clean) })
                        else Row(verticalAlignment = Alignment.CenterVertically) { if (q.isNotEmpty()) T(q, big, Modifier.semantics { contentDescription = tr("Asked: {0}", q) }); if (!full) { val blink = if (still) 1f else rememberInfiniteTransition(label = "caret").animateFloat(1f, 0f, infiniteRepeatable(keyframes { durationMillis = 1100; 1f at 0; 1f at 600; 0f at 650; 0f at 1100 }), label = "caret").value; Box(Modifier.padding(start = if (q.isEmpty()) 0.dp else 2.dp).width(2.dp).height(26.dp).graphicsLayer { alpha = blink }.background(p.accent)) } } }
                    if (full) Hint(tr("OK"), "change") else if (!own && !typing) Hint(tr("Back"), "keyboard") }
                Spacer(Modifier.width(12.dp)); RoundB(Icons.Rounded.Close, tr("Close the search"), 52.dp, 24.dp, fill = p.text.copy(0.10f)) { nav.spot = false } }
            if (full) Box(Modifier.weight(1f).padding(horizontal = 39.dp).padding(top = 4.dp).focusRequester(found).focusGroup()) { keep.SaveableStateProvider("answers" + nav.ask) { Answers(nav.ask, Modifier.fillMaxSize(), false) } }
            else { Column(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp)) { if (hits.isNotEmpty()) { T(if (clean.isEmpty()) tr("Play it again") else tr("Top results"), Type.small.copy(fontWeight = FontWeight.SemiBold), Modifier.padding(start = 57.dp, bottom = 6.dp), p.soft)
                    LazyHorizontalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 51.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(hits.size) { i -> val e = hits[i]; val (name, sub, art) = when (e) { is Song -> Triple(e.track.title, e.track.artist, e.track.art); is Tile -> Triple(e.card.title, e.card.subtitle.ifEmpty { tr(e.card.kind.name) }, e.card.art) }; val sh = RoundedCornerShape(18.dp); val round = e is Tile && e.card.kind == Kind.Artist
                        Row(Modifier.width(282.dp).fillMaxHeight().tap(sh, sink = 0.98f, label = name, hold = { menu(when (e) { is Song -> Menu.ForSong(e.track); is Tile -> Menu.ForCard(e.card) }) }) { when (e) { is Song -> play(e.track); is Tile -> { nav.spot = false; app.open(e.card) } } }.pane(sh).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) { val pic = Modifier.fillMaxHeight().padding(vertical = 8.dp).aspectRatio(1f); if (round) Face((e as Tile).card, pic, 200) else Art(art, pic, RoundedCornerShape(11.dp), 200); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { T(name, Type.item); T(sub, Type.small, color = p.soft) } } } } } }
                if (!own) Board(q, words, board, { typing = it }, { q = it }, { all(it) }, if (app.platform.hasVoice) ({ app.platform.listen { all(it) } }) else null) { own = true } }
        } } } }

private const val SHIFT = "shift"; private const val DEL = "del"; private const val SIGNS = "signs"; private const val WORLD = "world"; private const val SPACE = "space"; private const val GO = "go"
private val Letters1 = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"); private val Signs1 = listOf("1234567890", "@#&-+()/*", "\"':;!?_")

/** The keyboard of a phone, laid over the whole width of a television. Held down, a letter of the first row gives its number and the arrow empties the field. */
@Composable
private fun Board(text: String, words: List<String>, at: FocusRequester, keyboardFocus: (Boolean) -> Unit, type: (String) -> Unit, search: (String) -> Unit, voice: (() -> Unit)?, world: () -> Unit) { val p = paint; var big by remember { mutableStateOf(false) }; var signs by remember { mutableStateOf(false) }; val sh = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Column(Modifier.fillMaxWidth().clip(sh).background(p.panel).background(p.text.copy(0.05f)).border(1.dp, Brush.verticalGradient(listOf(p.text.copy(0.22f), Color.Transparent)), sh).padding(start = 51.dp, end = 51.dp, top = 8.dp, bottom = 29.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp).onPreviewKeyEvent { e -> e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown && runCatching { at.requestFocus() }.getOrDefault(false) }, verticalAlignment = Alignment.CenterVertically) { LazyRow(Modifier.weight(1f).focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { items(words.size) { i -> val w = words[i]; Row(Modifier.height(36.dp).tap(CircleShape, label = w) { search(w) }.clip(CircleShape).background(p.text.copy(0.10f)).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) { if (text.isBlank()) { Ic(Icons.Rounded.History, 16.dp, p.soft); Spacer(Modifier.width(7.dp)) }; T(w, Type.item) } } }
            if (words.isEmpty()) T(tr("Hold a top-row key for a number"), Type.small, color = p.faint); Spacer(Modifier.width(10.dp)); Hint(tr("OK"), "select"); if (voice != null) { Spacer(Modifier.width(8.dp)); RoundB(Icons.Rounded.Mic, tr("Speak"), 40.dp, 22.dp, p.accent, onClick = voice) } }
        // Back among the keys, the remote is on the one it left.
        Column(Modifier.fillMaxWidth().focusRequester(at).onFocusChanged { keyboardFocus(it.hasFocus) }.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(7.dp)) { val set = if (signs) Signs1 else Letters1
            fun put(s: String) { type(text + if (big) s.uppercase() else s); big = false }
            @Composable fun Line(keys: List<Pair<String, Float>>, inset: Float = 0f) { val ends = remember { listOf(FocusRequester(), FocusRequester()) }
                Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) { if (inset > 0) Spacer(Modifier.weight(inset))
                    keys.forEachIndexed { i, (k, wide) -> val first = i == 0; val last = i == keys.lastIndex; val num = if (!signs && keys.size == 10) "1234567890"[i].toString() else null
                        // From the last key of a row it goes on to the first, and the other way round.
                        val m = Modifier.weight(wide).fillMaxHeight().then(if (first) Modifier.focusRequester(ends[0]) else if (last) Modifier.focusRequester(ends[1]) else Modifier).onPreviewKeyEvent { e -> if (first && e.key == Key.DirectionLeft || last && e.key == Key.DirectionRight) { if (e.type == KeyEventType.KeyDown) runCatching { ends[if (first) 1 else 0].requestFocus() }; true } else false }
                        when (k) { SHIFT -> KeyCap(m, tr("Capital letter"), big, icon = Icons.Rounded.KeyboardArrowUp) { big = !big }; DEL -> KeyCap(m, tr("Delete"), icon = Icons.Rounded.Backspace, hold = { type("") }) { type(text.dropLast(1)) }; SIGNS -> KeyCap(m, if (signs) "ABC" else "?123", show = if (signs) "ABC" else "?123") { signs = !signs }; WORLD -> KeyCap(m, tr("The keyboard of this TV"), icon = Icons.Rounded.Language, onClick = world); SPACE -> KeyCap(m, tr("Space"), show = "space", quiet = true) { type("$text ") }; GO -> KeyCap(m, tr("Search for it"), true, icon = Icons.Rounded.Search) { search(text) }
                            else -> { val c = if (big) k.uppercase() else k; KeyCap(m, c, show = c, small = num, quiet = true, hold = num?.let { x -> { type(text + x) } }) { put(k) } } } }
                    if (inset > 0) Spacer(Modifier.weight(inset)) } }
            fun one(s: String) = s.map { it.toString() to 1f }
            Line(one(set[0])); Line(one(set[1]), 0.5f); Line(listOf(SHIFT to 1.5f) + one(set[2]) + (DEL to 1.5f)); Line(listOf(SIGNS to 1.5f, WORLD to 1f, "," to 1f, SPACE to 4f, "." to 1f, GO to 1.5f)) } } }

/** One key. The one the remote is on turns white, so that it is found at a glance from across the room. */
@Composable private fun KeyCap(modifier: Modifier, name: String, lit: Boolean = false, show: String? = null, small: String? = null, icon: ImageVector? = null, quiet: Boolean = false, hold: (() -> Unit)? = null, onClick: () -> Unit) { val p = paint; var on by remember { mutableStateOf(false) }; val sh = RoundedCornerShape(11.dp); val c = if (on) Color(0xFF131418) else if (lit) p.onAccent else p.text
    Box(modifier.onFocusChanged { on = it.isFocused }.tap(sh, sink = 0.92f, ring = false, hold = hold, label = name, onClick = onClick).clip(sh).background(if (on) Color.White else if (lit) p.accent else p.text.copy(if (quiet) 0.13f else 0.21f)).semantics { contentDescription = name }, contentAlignment = Alignment.Center) { if (icon != null) Ic(icon, 23.dp, c) else T(show.orEmpty(), Type.item.copy(fontSize = if (show == "space" || (show?.length ?: 0) > 1) 15.sp else 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium), color = if (show == "space" && !on) p.soft else c); if (small != null) T(small, Type.tag.copy(fontSize = 10.sp, letterSpacing = 0.sp), Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 7.dp), if (on) c.copy(0.7f) else p.faint) } }
