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
@Composable fun BoxScope.LoadBubble(app: Bbm, foot: Dp) { val l = app.downloads; val menu = LocalMenu.current; val p = paint; val tv = LocalForm.current == Form.Tv; val den = LocalDensity.current; val sc = rememberCoroutineScope(); val done = l.done != null; val bad = l.jobs.any { it.failed != null }; val left = l.left; val moving = l.jobs.any { it.busy }
    val x = remember { Animatable(0f) }; val y = remember { Animatable(0f) }; var hold by remember { mutableStateOf(false) }; val grow by animateFloatAsState(if (hold) 1.12f else 1f, Springs.settle, label = "hold")
    BoxWithConstraints(Modifier.matchParentSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) { val far = with(den) { (maxWidth - 62.dp - 28.dp).toPx() }; val high = with(den) { (maxHeight - foot - 62.dp - 70.dp).toPx() }.coerceAtLeast(0f)
        AnimatedVisibility((l.jobs.isNotEmpty() || done) && !app.nav.open && !app.nav.spot, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = foot + 12.dp).offset { IntOffset(x.value.roundToInt(), y.value.roundToInt()) }, enter = fadeIn() + scaleIn(spring(0.6f, 380f), 0.4f), exit = fadeOut() + scaleOut(tween(200), 0.5f)) {
            Box(Modifier.graphicsLayer { scaleX = grow; scaleY = grow }.pointerInput(far, high, tv) { if (!tv) detectDragGestures({ hold = true }, { hold = false; sc.launch { launch { x.animateTo(if (x.value < -far / 2) -far else 0f, spring(0.7f, 300f)) }; y.animateTo(y.value.coerceIn(-high, 0f), spring(0.7f, 300f)) } }, { hold = false }) { c, d -> c.consume(); sc.launch { x.snapTo((x.value + d.x).coerceIn(-far, 0f)); y.snapTo((y.value + d.y).coerceIn(-high, 0f)) } } }) {
                Box(Modifier.size(62.dp).shadow(16.dp, CircleShape).then(if (tv) Modifier else Modifier.tap(CircleShape, sink = 0.9f, hold = { menu(Menu.Where) }) { menu(Menu.Loads) }).glass(CircleShape, strong = true).semantics { contentDescription = if (left > 0) tr("{0} songs on their way, {1} percent", left, (l.share * 100).toInt()) else tr("Downloads") }, contentAlignment = Alignment.Center) {
                    AnimatedContent(if (bad && left == 0) 1 else if (done && left == 0) 2 else 0, transitionSpec = { (fadeIn(tween(200)) + scaleIn(Springs.settle, 0.5f)) togetherWith fadeOut(tween(100)) }, label = "bubble") { k -> when (k) { 2 -> Box(Modifier.size(50.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Tick(28.dp, p.onAccent) }; 1 -> Ic(Icons.Rounded.Refresh, 26.dp, p.accent); else -> Ring(l.share, 52.dp, p.accent, thick = 3.5.dp) { LoadMark(24.dp, p.text, moving = moving) } } } }
                if (left > 1) Box(Modifier.align(Alignment.TopEnd).offset(3.dp, (-3).dp).defaultMinSize(22.dp, 22.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(p.accent).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { T("$left", Type.tag.copy(fontSize = 11.5.sp, letterSpacing = 0.sp), color = p.onAccent) } } } } }

/** One song on its way: how much, how fast, how long, and what can be done about it. */
@Composable fun LoadRow(j: Downloads.Job, pad: Dp, first: Boolean) { val app = LocalApp.current; val l = app.downloads; val p = paint; val tv = LocalForm.current == Form.Tv; val id = j.track.id; val bad = j.failed != null; val f = animateFloatAsState(j.progress, spring(1f, 90f), label = "load")
    Row(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = 5.dp).raisedCard(RoundedCornerShape(24.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(j.track.art, Modifier.size(50.dp), RoundedCornerShape(12.dp), 160); Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) { T(j.track.title, Type.item); T(j.words, Type.small.copy(fontFeatureSettings = "tnum"), color = if (bad) lerp(p.text, Color(0xFFFF5C5C), 0.7f) else p.soft, lines = 2)
            if (!bad) Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(p.text.copy(0.12f)).drawBehind { drawRoundRect(p.accent, size = Size(size.width * f.value, size.height), cornerRadius = CornerRadius(size.height)) }.semantics { progressBarRangeInfo = ProgressBarRangeInfo(j.progress, 0f..1f) }) }
        Spacer(Modifier.width(6.dp)); if (!first && j.at == Downloads.At.Waiting && !tv) RoundB(Icons.Rounded.ArrowUpward, tr("Next in line"), 40.dp, 19.dp, p.soft) { l.first(id) }
        if (j.at != Downloads.At.Writing) RoundB(if (bad) Icons.Rounded.Refresh else if (j.at == Downloads.At.Paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (bad) tr("Try again") else if (j.at == Downloads.At.Paused) tr("Go on") else tr("Pause"), 40.dp, 19.dp, p.text) { if (j.open) l.pause(id) else l.go(id) }
        RoundB(Icons.Rounded.Close, tr("Stop"), 40.dp, 18.dp, p.soft) { l.cancel(id) } } }

/** The head of everything on its way: the whole share, speed and count. */
@Composable fun LoadHead(modifier: Modifier = Modifier) { val app = LocalApp.current; val l = app.downloads; val p = paint; val n = l.jobs.size; val total = l.jobs.sumOf { it.total }; val got = l.jobs.sumOf { it.got }; val rest = l.jobs.any { !it.open }; val failed = l.jobs.count { it.at == Downloads.At.Failed }; val blocked = failed > 0 && l.left == 0
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { if (blocked) Box(Modifier.size(62.dp).background(p.text.copy(.08f), CircleShape), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Refresh, 27.dp, p.text) } else Ring(l.share, 62.dp, p.accent, thick = 5.dp) { Rolling("${(l.share * 100).toInt()}%", Type.item.copy(fontSize = 14.sp), p.text) }; Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { T(if (blocked) tr("{0} failed", failed) else if (l.left == 0) tr("Downloads paused") else if (l.left == 1) tr("1 song downloading") else tr("{0} songs downloading", l.left), Type.head.copy(fontSize = 18.sp)); T(if (blocked) tr("Retry failed songs") else listOfNotNull(if (l.speed > 0) "${Downloads.mb(l.speed)}/s" else null, if (total > 0) tr("{0} of {1}", Downloads.mb(got, false), Downloads.mb(total)) else null).joinToString(" • ").ifEmpty { if (l.left == 0) tr("Resume when ready") else tr("Getting ready") }, Type.small.copy(fontFeatureSettings = "tnum"), color = p.soft) }
        if (l.left > 0) RoundB(Icons.Rounded.Pause, tr("Pause all"), 46.dp, 22.dp, fill = p.text.copy(0.10f)) { l.pauseAll() } else if (rest) RoundB(if (blocked) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, if (blocked) tr("Retry failed songs") else tr("Resume all"), 46.dp, 22.dp, p.ground, p.text) { l.retry() } } }

/** Where songs are kept, how much room is there, and the way to change it. */
@Composable fun PlaceRow(modifier: Modifier = Modifier) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val menu = LocalMenu.current; val id = d.settings.downloadPlace; val now by produceState(Place(id, "…"), id, app.downloads.fresh.size) { value = withContext(Dispatchers.IO) { app.platform.placed(id) } }; val sh = RoundedCornerShape(24.dp)
    Row(modifier.fillMaxWidth().tap(sh, sink = 0.985f, label = tr("Change where songs are kept")) { menu(Menu.Where) }.raisedCard(sh).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(p.accent.copy(0.18f)), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Folder, 21.dp, p.accent) }; Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { T(tr("Kept in {0}", now.name), Type.item, lines = 2); listOfNotNull(now.about.ifEmpty { null }, if (now.free >= 0) tr("{0} free", Downloads.mb(now.free)) else null).joinToString(" • ").let { if (it.isNotEmpty()) T(it, Type.small, color = p.soft) } }; Spacer(Modifier.width(8.dp)); T(tr("Change"), Type.item.copy(fontSize = 14.sp), color = p.accent) } }

/** The floating pane: all that is on its way, what has just arrived, and where it goes. */
@Composable fun LoadsPanel(modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val l = app.downloads; val d by app.library.data.collectAsState(); val p = paint; val new = l.fresh.mapNotNull { d.downloads[it] }.ifEmpty { d.downloads.values.sortedByDescending { it.at }.take(5) }
    Rows(modifier, contentPadding = PaddingValues(bottom = 18.dp)) { item { T(tr("Downloads"), Type.title.copy(fontSize = 26.sp), Modifier.padding(start = 24.dp, bottom = 14.dp).semantics { heading() }) }
        if (l.jobs.isNotEmpty()) { item { LoadHead(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp)) }; items(l.jobs.size, { l.jobs[it].track.id }) { i -> Box(Modifier.animateItem()) { LoadRow(l.jobs[i], 14.dp, i == 0) } } }
        else item { Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { LoadMark(26.dp, p.accent); Spacer(Modifier.width(14.dp)); T(tr("Nothing on its way. Touch this sign on a song, an album or a playlist to keep it."), Type.body, color = p.soft, lines = 3) } }
        item { PlaceRow(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
        if (new.isNotEmpty()) { item { T(if (l.fresh.isEmpty()) tr("Lately") else tr("Just arrived"), Type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp), p.soft) }; items(new.size) { i -> KeptRow(new[i], 20.dp) { app.player.play(new.map { it.track }, i, word("Downloads")) } } }
        item { Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.Center) { Pill(tr("All downloads"), Icons.Rounded.OpenInFull) { close(); app.nav.go(Page.Mine2("downloads")) } } } } }

/** A kept song with its size and sound, and the way to its file. */
@Composable fun KeptRow(x: Downloaded, pad: Dp, onClick: () -> Unit) { val app = LocalApp.current; val menu = LocalMenu.current; val tv = LocalForm.current == Form.Tv
    SongRow(x.track, sub = listOf(x.track.artist, listOf(x.codec, if (x.kbps > 0) tr("{0} kbps", x.kbps) else "").filter { it.isNotEmpty() }.joinToString(" "), Downloads.mb(x.size)).filter { it.isNotEmpty() }.joinToString(" • "), pad = pad, trailing = if (tv) null else ({ if (app.platform.reveals) RoundB(Icons.Rounded.FileOpen, tr("Show the file"), 40.dp, 20.dp, paint.soft) { app.platform.reveal(x.file, app.library.data.value.settings.downloadPlace) }; RoundB(Icons.Rounded.MoreHoriz, tr("More for {0}", x.track.title), 40.dp, 21.dp, paint.soft) { menu(Menu.ForSong(x.track)) } }), onClick = onClick) }

/** All places on this device where songs can be kept. */
@Composable fun WhereView(modifier: Modifier, back: () -> Unit) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val id = d.settings.downloadPlace; val all by produceState(emptyList<Place>(), id) { value = withContext(Dispatchers.IO) { app.platform.places().let { l -> if (l.any { it.id == id }) l else l + app.platform.placed(id) } } }
    fun set(x: String) { app.library.settings { it.copy(downloadPlace = x) } }
    Column(modifier.padding(bottom = 18.dp)) { T(tr("Where songs are kept"), Type.title.copy(fontSize = 24.sp), Modifier.padding(start = 24.dp, end = 60.dp).semantics { heading() }, lines = 2); T(tr("New downloads go here. Songs you already have stay where they are and keep playing."), Type.small, Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp), p.soft, 3)
        all.forEach { x -> val on = x.id == id; val sh = RoundedCornerShape(24.dp); Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).tap(sh, sink = 0.985f, role = Role.RadioButton, label = x.name) { set(x.id) }.semantics { selected = on }.clip(sh).background(if (on) p.accent.copy(0.16f) else p.text.copy(0.055f)).border(1.5.dp, if (on) p.accent else Color.Transparent, sh).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Ic(if (x.id.startsWith("vol:")) Icons.Rounded.Save else Icons.Rounded.Folder, 23.dp, if (on) p.accent else p.soft); Spacer(Modifier.width(15.dp)); Column(Modifier.weight(1f)) { T(x.name, Type.item, lines = 2); T(listOfNotNull(x.about.ifEmpty { null }, if (x.free >= 0) tr("{0} free", Downloads.mb(x.free)) else null).joinToString(" • "), Type.small, color = p.soft, lines = 2) }; if (on) Ic(Icons.Rounded.Check, 22.dp, p.accent) } }
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) { if (app.platform.picksPlace) Pill(tr("Another folder"), Icons.Rounded.CreateNewFolder) { app.platform.pickPlace { set(it) } }; if (app.platform.reveals) Pill(tr("Open the folder"), Icons.Rounded.FileOpen) { app.platform.reveal(null, id) }; Pill(tr("Done"), Icons.Rounded.Check, onClick = back) } } }
