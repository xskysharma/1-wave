package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlin.math.*

/** The sign for keeping a song: an arrow that falls into a round tray. While songs arrive it keeps falling. */
@Composable fun LoadMark(size: Dp, color: Color, modifier: Modifier = Modifier, moving: Boolean = false) { val still = LocalStill.current; val t = if (moving && !still) rememberInfiniteTransition(label = "fall").animateFloat(0f, 1f, infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing)), label = "fall") else remember { mutableFloatStateOf(-1f) }
    Canvas(modifier.size(size)) { val s = this.size.width; val w = s * 0.085f; val v = t.value
        drawPath(Path().apply { moveTo(s * 0.13f, s * 0.60f); lineTo(s * 0.13f, s * 0.68f); cubicTo(s * 0.13f, s * 0.82f, s * 0.20f, s * 0.88f, s * 0.33f, s * 0.88f); lineTo(s * 0.67f, s * 0.88f); cubicTo(s * 0.80f, s * 0.88f, s * 0.87f, s * 0.82f, s * 0.87f, s * 0.68f); lineTo(s * 0.87f, s * 0.60f) }, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        fun arrow(dy: Float, a: Float) { val c = color.copy(color.alpha * a); drawLine(c, Offset(s * 0.5f, s * 0.12f + dy), Offset(s * 0.5f, s * 0.62f + dy), w, StrokeCap.Round); drawPath(Path().apply { moveTo(s * 0.30f, s * 0.43f + dy); lineTo(s * 0.5f, s * 0.635f + dy); lineTo(s * 0.70f, s * 0.43f + dy) }, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        if (v < 0) arrow(0f, 1f) else clipRect(0f, 0f, s, s * 0.80f) { arrow(s * (0.60f * v), (1f - v).pow(0.7f)); arrow(s * (0.60f * v - 0.60f), v.pow(0.7f)) } } }

/** Songs on their way, always in reach: a round piece of glass with a ring. It can be put anywhere along the edges, and opens into the whole list. */
@Composable fun BoxScope.LoadBubble(app: Bbm, foot: Dp) { val l = app.downloads; val menu = LocalMenu.current; val p = paint; val tv = LocalForm.current == Form.Tv; val den = LocalDensity.current; val sc = rememberCoroutineScope(); val done = l.done != null; val bad = l.jobs.any { it.failed != null }; val left = l.left; val moving = l.jobs.any { it.busy && !it.stuck }; val rests = l.left == 0 && l.jobs.any { it.at == Downloads.At.Paused }
    val x = remember { Animatable(0f) }; val y = remember { Animatable(0f) }; var hold by remember { mutableStateOf(false) }; val grow by animateFloatAsState(if (hold) 1.12f else 1f, Springs.settle, label = "hold")
    BoxWithConstraints(Modifier.matchParentSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) { val far = with(den) { (maxWidth - 62.dp - 28.dp).toPx() }; val high = with(den) { (maxHeight - foot - 62.dp - 70.dp).toPx() }.coerceAtLeast(0f)
        AnimatedVisibility((l.jobs.isNotEmpty() || done) && !app.nav.open && !app.nav.spot && app.nav.current.page != Page.Mine2("downloads"), Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = foot + 12.dp).offset { IntOffset(x.value.roundToInt(), y.value.roundToInt()) }, enter = fadeIn() + scaleIn(spring(0.6f, 380f), 0.4f), exit = fadeOut() + scaleOut(tween(200), 0.5f)) {
            Box(Modifier.graphicsLayer { scaleX = grow; scaleY = grow }.pointerInput(far, high, tv) { if (!tv) detectDragGestures({ hold = true }, { hold = false; sc.launch { launch { x.animateTo(if (x.value < -far / 2) -far else 0f, spring(0.7f, 300f)) }; y.animateTo(y.value.coerceIn(-high, 0f), spring(0.7f, 300f)) } }, { hold = false }) { c, d -> c.consume(); sc.launch { x.snapTo((x.value + d.x).coerceIn(-far, 0f)); y.snapTo((y.value + d.y).coerceIn(-high, 0f)) } } }) {
                Box(Modifier.size(62.dp).shadow(16.dp, CircleShape).then(if (tv) Modifier else Modifier.tap(CircleShape, sink = 0.9f, hold = { menu(Menu.Where) }) { menu(Menu.Loads) }).glass(CircleShape, strong = true).semantics { contentDescription = if (left > 0) "$left songs on their way, ${(l.share * 100).toInt()} percent" else "Downloads" }, contentAlignment = Alignment.Center) {
                    AnimatedContent(if (rests) 3 else if (bad && left == 0) 1 else if (done && left == 0) 2 else 0, transitionSpec = { (fadeIn(tween(200)) + scaleIn(Springs.settle, 0.5f)) togetherWith fadeOut(tween(100)) }, label = "bubble") { k -> when (k) { 2 -> Box(Modifier.size(50.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Tick(28.dp, p.onAccent) }; 1 -> Ic(Icons.Rounded.Refresh, 26.dp, p.accent); 3 -> Ring(l.share, 52.dp, p.soft, thick = 3.5.dp) { Ic(Icons.Rounded.Pause, 24.dp, p.text) }; else -> Ring(l.share, 52.dp, p.accent, thick = 3.5.dp) { LoadMark(24.dp, p.text, moving = moving) } } } }
                if (left > 1) Box(Modifier.align(Alignment.TopEnd).offset(3.dp, (-3).dp).defaultMinSize(22.dp, 22.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(p.accent).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { T("$left", Type.tag.copy(fontSize = 11.5.sp, letterSpacing = 0.sp), color = p.onAccent) } } } } }

/** How far something has come. What moves wears the glow of the app, what rests is grey; before the first byte a light runs along it. */
@Composable internal fun LoadBar(share: Float, modifier: Modifier = Modifier, thick: Dp = 5.dp, rests: Boolean = false, seeks: Boolean = false, label: String? = null) { val p = paint; val glow = rememberGlow(); val quiet = LocalStill.current || LocalForm.current == Form.Tv || LocalApp.current.light
    val f = animateFloatAsState(share.coerceIn(0f, 1f), if (LocalStill.current) snap() else spring(1f, 90f), label = "load")
    val run = if (seeks && !quiet) rememberInfiniteTransition(label = "seek").animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing)), label = "seek") else null
    Canvas(modifier.fillMaxWidth().height(thick).semantics { progressBarRangeInfo = if (seeks) ProgressBarRangeInfo.Indeterminate else ProgressBarRangeInfo(share.coerceIn(0f, 1f), 0f..1f); if (label != null) contentDescription = label }) { val h = size.height; val r = CornerRadius(h / 2); drawRoundRect(p.text.copy(if (p.dark) 0.18f else 0.14f), cornerRadius = r)
        val rest = lerp(p.card.copy(alpha = 1f), p.text, 0.55f)
        // A bar that has begun is never narrower than it is high: otherwise its round end would be a speck.
        if (f.value > 0f) { val w = (size.width * f.value).coerceAtLeast(h); drawRoundRect(if (rests) SolidColor(rest) else Brush.horizontalGradient(listOf(glow.from, glow.to), 0f, w), size = Size(w, h), cornerRadius = r) }
        else if (run != null) { val w = size.width * 0.28f; val x = -w + (size.width + w) * run.value; clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, h, r)) }) { drawRoundRect(Brush.horizontalGradient(listOf(glow.from, glow.to), x, x + w), Offset(x, 0f), Size(w, h), r) } } } }

/** What can be done with a song on its way. */
private fun loadMenu(app: Bbm, j: Downloads.Job): Menu.Quick { val l = app.downloads; val id = j.track.id; val at = l.jobs.indexOfFirst { it.track.id == id }
    return Menu.Quick(j.track.title, j.track.artist, j.track.art, listOfNotNull(
        if (j.at == Downloads.At.Writing) null else if (j.failed != null) QuickAct(Icons.Rounded.Refresh, "Try again") { l.go(id) } else if (j.open) QuickAct(Icons.Rounded.Pause, "Pause") { l.pause(id) } else QuickAct(Icons.Rounded.PlayArrow, "Resume") { l.go(id) },
        if (!j.busy && at > 0) QuickAct(Icons.Rounded.ArrowUpward, "Download next") { l.first(id) } else null, QuickAct(Icons.Rounded.Close, if (j.failed != null) "Remove from this list" else "Stop this download") { l.cancel(id) })) }

/** One song on its way: how much, how long, and the key that fits. All else opens with a touch of the row. */
@Composable fun LoadRow(j: Downloads.Job, pad: Dp) { val app = LocalApp.current; val l = app.downloads; val p = paint; val menu = LocalMenu.current; val tv = LocalForm.current == Form.Tv; val id = j.track.id; val bad = j.failed != null; val rests = j.at == Downloads.At.Paused; val now by rememberUpdatedState(j); val open = { menu(loadMenu(app, now)) }
    Row((if (tv) Modifier.lane() else Modifier).fillMaxWidth().then(if (tv) Modifier.padding(horizontal = pad, vertical = Air.seam / 2).softCard(Air.row, cut = false) else Modifier.padding(start = pad - 8.dp, end = pad - 8.dp)).tap(Air.row, sink = 0.985f, hold = open, label = "Options for ${j.track.title}", onClick = open).then(if (tv) Modifier.padding(start = Air.inner, top = Air.inner, bottom = Air.inner, end = 20.dp) else Modifier.padding(start = 8.dp, top = 9.dp, bottom = 9.dp)), verticalAlignment = Alignment.CenterVertically) {
        Art(j.track.art, Modifier.size(Air.cover), Air.pic, 200); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { T(j.track.title, rowName()); T(j.words, rowSmall().copy(fontFeatureSettings = "tnum"), color = if (bad) lerp(p.text, Color(if (p.dark) 0xFFFF5C5C else 0xFFC81A2E), 0.75f) else p.soft, lines = if (bad) 2 else 1)
            if (!bad) LoadBar(j.progress, Modifier.padding(top = 6.dp), 4.dp, rests || j.at == Downloads.At.Waiting || j.stuck, j.at == Downloads.At.Finding && j.got == 0L) }
        // A remote has all of it behind OK.
        if (!tv) { Spacer(Modifier.width(6.dp)); if (j.at != Downloads.At.Writing) RoundB(if (bad) Icons.Rounded.Refresh else if (rests) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (bad) "Try again" else if (rests) "Resume" else "Pause", 44.dp, 21.dp, p.text) { if (j.open) l.pause(id) else l.go(id) }
            RoundB(Icons.Rounded.Close, if (bad) "Remove" else "Stop", 44.dp, 19.dp, p.soft) { l.cancel(id) } } } }

/** The head of everything on its way: what happens, how long it takes, and one bar for all of it. */
@Composable fun LoadHead(pad: Dp) { val l = LocalApp.current.downloads; val p = paint; val tv = LocalForm.current == Form.Tv; val rest = l.jobs.count { it.at == Downloads.At.Paused }; val failed = l.jobs.count { it.failed != null }; val left = l.left; val over = left == 0 && rest == 0; val waits = left > 0 && (l.wifi && l.jobs.none { it.busy } || l.cut)
    fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
    val lost = if (failed > 0) "$failed didn't arrive" else null
    val (head, sub) = when { over -> (if (failed == 1) "1 song didn't arrive" else "$failed songs didn't arrive") to "Try again, or remove ${if (failed == 1) "it" else "them"} from the list"
        left == 0 -> "Downloads are paused" to listOfNotNull("${songs(rest)} left", lost).joinToString(" • ")
        waits -> (if (l.wifi) "Waiting for Wi-Fi" else "Waiting for a connection") to listOfNotNull("${songs(left)} left", "starts by itself").joinToString(" • ")
        else -> "Downloading ${songs(left)}" to listOfNotNull(if (l.speed > 0) "${Downloads.mb(l.speed)}/s" else null, l.seconds.takeIf { it >= 0 }?.let(Downloads::span), lost).joinToString(" • ").ifEmpty { "Getting ready" } }
    Column((if (tv) Modifier.lane() else Modifier).fillMaxWidth().padding(horizontal = pad, vertical = Air.seam / 2).softCard(RoundedCornerShape(26.dp), cut = false).padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 10.dp)) { T(head, Type.head.copy(fontSize = 19.sp, lineHeight = 25.sp), lines = 2); T(sub, rowSmall().copy(fontFeatureSettings = "tnum"), color = p.soft, lines = 2) }
            if (left > 0) RoundB(Icons.Rounded.Pause, "Pause all", 48.dp, 23.dp, fill = p.text.copy(0.10f)) { l.pauseAll() } else RoundB(if (over) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, if (over) "Try again" else "Resume all", 48.dp, 23.dp, p.onFill, p.fill) { l.retry() } }
        if (!over) Row(Modifier.padding(top = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { LoadBar(l.share, Modifier.weight(1f), 8.dp, left == 0 || waits, label = "All downloads"); T("${(l.share * 100).toInt()}%", Type.item.copy(fontSize = 15.sp, fontFeatureSettings = "tnum"), Modifier.padding(start = 12.dp).widthIn(min = 38.dp), align = androidx.compose.ui.text.style.TextAlign.End) } } }

/** Everything on its way as rows of a list: the head, the first songs, and the others when they are asked for. */
internal fun LazyListScope.loads(l: Downloads, pad: Dp, all: Boolean, more: () -> Unit) { /* What moves comes first, then what needs a hand, then those in line. */ val j = l.jobs.sortedBy { if (it.busy && it.tries == 0) 0 else if (it.failed != null) 1 else 2 }; if (j.isEmpty()) return; val n = if (all || j.size <= FEW + 1) j.size else FEW
    item("loads:head") { LoadHead(pad) }
    items(n, { "job:" + j[it].track.id }, { "job" }) { i -> j.getOrNull(i)?.let { Box(Modifier.animateItem()) { LoadRow(it, pad) } } }
    if (j.size > FEW + 1) item("loads:more") { Row((if (LocalForm.current == Form.Tv) Modifier.lane() else Modifier).fillMaxWidth().padding(horizontal = pad, vertical = 8.dp), Arrangement.Center) { Pill(if (all) "Show fewer" else "Show all ${j.size}", if (all) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, onClick = more) } } }
/** So many songs on their way are shown at first. */ private const val FEW = 3

/** The floating pane: all that is on its way, and what has just arrived. */
@Composable fun LoadsPanel(modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val l = app.downloads; val d by app.library.data.collectAsState(); val p = paint; val menu = LocalMenu.current; var all by remember { mutableStateOf(false) }; val new = l.fresh.mapNotNull { d.downloads[it] }.ifEmpty { d.downloads.values.sortedByDescending { it.at } }.take(if (l.jobs.isEmpty()) 5 else 3)
    Rows(modifier, contentPadding = PaddingValues(bottom = 18.dp)) { item { T("Downloads", Type.title.copy(fontSize = 26.sp), Modifier.padding(start = 24.dp, bottom = 10.dp).semantics { heading() }) }
        if (l.jobs.isNotEmpty()) loads(l, 16.dp, all) { all = !all }
        else item { Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { LoadMark(26.dp, p.accent); Spacer(Modifier.width(14.dp)); T("Nothing is downloading. Touch this sign on a song, an album or a playlist to keep it.", Type.body, color = p.soft, lines = 3) } }
        if (new.isNotEmpty()) { item { T(if (l.fresh.isEmpty()) "Latest" else "Just arrived", Type.head.copy(fontSize = 18.sp), Modifier.padding(start = 24.dp, top = Air.part - 4.dp, bottom = 4.dp).semantics { heading() }) }; items(new.size) { i -> KeptRow(new[i], 16.dp) { app.player.play(new.map { it.track }, i, "Downloads") } } }
        item { Row((if (LocalForm.current == Form.Tv) Modifier.lane() else Modifier).fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) { Pill("All downloads", Icons.Rounded.OpenInFull) { close(); app.nav.go(Page.Mine2("downloads")) }; Pill("Folder", Icons.Rounded.Folder) { menu(Menu.Where) } } } } }

/** A kept song with its size, and the way to its file. A wide window has room for its sound, too. */
@Composable fun KeptRow(x: Downloaded, pad: Dp, onClick: () -> Unit) { val app = LocalApp.current; val menu = LocalMenu.current; val tv = LocalForm.current == Form.Tv; val sound = if (x.track.lossless || LocalForm.current == Form.Phone && !LocalWide.current) "" else listOf(x.codec, if (x.kbps > 0) "${x.kbps} kbps" else "").filter { it.isNotEmpty() }.joinToString(" ")
    SongRow(x.track, sub = listOf(Downloads.mb(x.size), x.track.artist, sound).filter { it.isNotEmpty() }.joinToString(" • "), pad = pad, mark = false, trailing = if (tv) null else ({ if (app.platform.reveals) RoundB(Icons.Rounded.FileOpen, "Show the file", 40.dp, 20.dp, paint.soft) { app.platform.reveal(x.file, app.library.data.value.settings.downloadPlace) }; RoundB(Icons.Rounded.MoreHoriz, "More for ${x.track.title}", 44.dp, 25.dp, paint.soft) { menu(Menu.ForSong(x.track)) } }), onClick = onClick) }

/** All places on this device where songs can be kept. */
@Composable fun WhereView(modifier: Modifier, back: () -> Unit) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val id = d.settings.downloadPlace; val all by produceState(emptyList<Place>(), id) { value = withContext(Dispatchers.IO) { app.platform.places().let { l -> if (l.any { it.id == id }) l else l + app.platform.placed(id) } } }
    fun set(x: String) { app.library.settings { it.copy(downloadPlace = x) } }
    Column(modifier.padding(bottom = 18.dp)) { T("Where songs are kept", Type.title.copy(fontSize = 24.sp), Modifier.padding(start = 24.dp, end = 60.dp).semantics { heading() }, lines = 2); T("New downloads go here. Songs you already have stay where they are and keep playing.", Type.small, Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp), p.soft, 3)
        all.forEach { x -> val on = x.id == id; val sh = RoundedCornerShape(24.dp); Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).tap(sh, sink = 0.985f, role = Role.RadioButton, label = x.name) { set(x.id) }.semantics { selected = on }.clip(sh).background(if (on) p.accent.copy(0.16f) else p.text.copy(0.055f)).border(1.5.dp, if (on) p.accent else Color.Transparent, sh).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Ic(if (x.id.startsWith("vol:")) Icons.Rounded.Save else Icons.Rounded.Folder, 23.dp, if (on) p.accent else p.soft); Spacer(Modifier.width(15.dp)); Column(Modifier.weight(1f)) { T(x.name, Type.item, lines = 2); T(listOfNotNull(x.about.ifEmpty { null }, if (x.free >= 0) "${Downloads.mb(x.free)} free" else null).joinToString(" • "), Type.small, color = p.soft, lines = 2) }; if (on) Ic(Icons.Rounded.Check, 22.dp, p.accent) } }
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) { if (app.platform.picksPlace) Pill("Another folder", Icons.Rounded.CreateNewFolder) { app.platform.pickPlace { set(it) } }; if (app.platform.reveals) Pill("Open the folder", Icons.Rounded.FileOpen) { app.platform.reveal(null, id) }; Pill("Done", Icons.Rounded.Check, onClick = back) } } }
