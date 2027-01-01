package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

// Folders: covers look out of a frosted pocket, and fan out under a finger, the mouse or the remote, and when the folder is opened.

/** Up to three different covers of a list. */
internal fun covers(l: List<Track>): List<String> = l.asSequence().mapNotNull { it.art }.distinct().take(3).toList()

private val stamps = listOf(Color(0xFFFFD9A0) to Color(0xFFB4470F), Color(0xFFA9D4FF) to Color(0xFF124A8C), Color(0xFFFFC2B4) to Color(0xFFB02A25), Color(0xFFCDE9B5) to Color(0xFF2F6419), Color(0xFFDCCBFF) to Color(0xFF55309C))

/** The picture alone, 0.92 times as high as it is wide. [open]: how far the covers have come out, from 0 to 1. [key] picks the colour of the stamp. */
@Composable internal fun Folder(covers: List<String>, w: Dp, open: () -> Float, modifier: Modifier = Modifier, sign: ImageVector = Icons.Rounded.MusicNote, key: String = "", corner: (@Composable () -> Unit)? = null, play: (@Composable () -> Unit)? = null) {
    // A television draws no shadows: a page of folders has dozens of them.
    val p = paint; val simple = LocalApp.current.light; val flat = simple || LocalForm.current == Form.Tv; val (paper, ink) = stamps[Math.floorMod(key.hashCode(), stamps.size)]
    val back = if (p.dark) Color(0xFF34353B) else Color(0xFFFFFFFF); val pane = if (p.dark) Color(0xFF212227) else Color(0xFFFCFCFD); val line = if (p.dark) Color.White.copy(.16f) else Color(0xFF1B2430).copy(.10f)
    val top = w * .42f; val pocket = RoundedCornerShape(w * .10f); val cover = w * .42f; val round = RoundedCornerShape(w * .05f)
    Box(modifier.size(w, w * .92f)) {
        // The back of the folder with its tab.
        Spacer(Modifier.padding(top = w * .24f).fillMaxWidth().height(w * .5f).drawWithCache { val r = size.width * .09f; val tab = size.width * .42f; val d = size.width * .055f
            val s = Path().apply { moveTo(0f, size.height); lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); lineTo(tab - r, 0f); cubicTo(tab - r * .3f, 0f, tab - r * .3f, d, tab + r * .5f, d); lineTo(size.width - r, d); quadraticTo(size.width, d, size.width, d + r); lineTo(size.width, size.height); close() }
            onDrawBehind { drawPath(s, back); drawPath(s, line, style = Stroke(1.dp.toPx())) } })
        // The middle one lies on top of the other two.
        val order = when (covers.size) { 0 -> listOf(1); 1 -> listOf(1); 2 -> listOf(0, 1); else -> listOf(0, 2, 1) }
        for (place in order) { val url = when (covers.size) { 0 -> null; 1 -> covers[0]; 2 -> covers[1 - place]; else -> covers[listOf(1, 0, 2)[place]] }; val side = place - 1
            Art(url, Modifier.align(Alignment.TopCenter).size(cover).graphicsLayer { val v = open(); val u = w.toPx(); translationX = side * u * (.25f + .035f * v); translationY = u * ((if (side == 0) .27f else .31f) + ((if (side == 0) .015f else .055f) - (if (side == 0) .27f else .31f)) * v); rotationZ = side * (5f + 9f * v)
                shadowElevation = if (flat) 0f else 5.dp.toPx(); shape = round; clip = false }.border(maxOf(1.5.dp, w * .012f), Color.White.copy(.94f), round), round, 320) }
        // The pocket. A picture of a few points, drawn large, is as soft as frosted glass and costs next to nothing.
        Box(Modifier.padding(top = top).fillMaxWidth().height(w * .5f).then(if (flat || p.pure) Modifier else Modifier.shadow(7.dp, pocket, clip = false)).clip(pocket).background(pane)) {
            // A television takes the colour of the stamp instead: no picture more to fetch, and nothing to blur.
            if (flat) Spacer(Modifier.matchParentSize().background(Brush.linearGradient(listOf(paper.copy(if (p.dark) .30f else .42f), Color.Transparent))))
            else covers.firstOrNull()?.let { Art(it, Modifier.matchParentSize().blur(16.dp).alpha(if (p.dark) .46f else .34f), RectangleShape, 24, soft = true) }
            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(pane.copy(.30f), pane.copy(.82f)))).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) .34f else .95f), line)), pocket)) }
        // A stamp on a paper clip says where the list comes from.
        val st = w * .20f
        Box(Modifier.offset(w * .71f, top - w * .035f).size(st, st * 1.14f).graphicsLayer { rotationZ = 7f - 5f * open() }.drawWithCache { val e = PathEffect.dashPathEffect(floatArrayOf(.1f, size.width / 7)); val clip = 1.4.dp.toPx(); onDrawWithContent {
            drawRoundRect(Color.White, cornerRadius = CornerRadius(size.width * .06f)); drawRect(paper, Offset(size.width * .08f, size.width * .08f), Size(size.width * .84f, size.height - size.width * .16f)); drawRect(pane, style = Stroke(size.width * .075f, cap = StrokeCap.Round, pathEffect = e)); drawContent()
            drawRoundRect(Color(0xFF8B9099), Offset(size.width * .42f, -size.height * .16f), Size(size.width * .17f, size.height * .34f), CornerRadius(size.width), style = Stroke(clip)) } }, contentAlignment = Alignment.Center) { Ic(sign, st * .5f, ink) }
        if (corner != null) Box(Modifier.align(Alignment.BottomStart).padding(w * .055f)) { corner() }
        // Under the stamp, clear of the face.
        if (play != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = w * .045f, bottom = w * .05f)) { play() }
    }
}

/** A folder that can be opened. [face] is the singer heard most in it, [mark] stands in its place while folders are being selected, and [play] is the button at the other corner. */
@Composable internal fun FolderTile(name: String, sub: String, covers: List<String>, w: Dp, sign: ImageVector = Icons.Rounded.MusicNote, key: String = name, picked: Boolean? = null, mark: (@Composable () -> Unit)? = null, play: (() -> Unit)? = null, more: (() -> Unit)? = null, face: Ref? = null, hold: (() -> Unit)? = null, /** A picture of its own takes the place of the folder. */ whole: String? = null, onOpen: () -> Unit) {
    val p = paint; val tv = LocalForm.current == Form.Tv; val still = LocalStill.current; val keys = LocalKeys.current.value || tv; val sc = rememberCoroutineScope()
    var focus by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }; var down by remember { mutableStateOf(false) }; var opening by remember { mutableStateOf(false) }
    val v = animateFloatAsState(if (picked == null && (focus && keys || over || down || opening)) 1f else 0f, if (still) snap() else spring(.68f, 420f), label = "folder")
    Column(Modifier.width(w)) {
        Box(Modifier.onFocusChanged { focus = it.hasFocus }.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Final); val c = e.changes.firstOrNull() ?: continue
            when (e.type) { PointerEventType.Enter -> over = c.type == PointerType.Mouse; PointerEventType.Exit -> { over = false; down = false }; PointerEventType.Press -> down = true; PointerEventType.Release -> down = false; PointerEventType.Move -> if (down && c.isConsumed) down = false } } } }
            // The covers are seen to come out before the page changes.
            .tap(RoundedCornerShape(w * .10f), sink = .98f, hold = hold, label = "$name, $sub") { if (still || picked != null) onOpen() else if (!opening) { opening = true; sc.launch { try { delay(150); onOpen(); delay(400) } finally { opening = false } } } }.semantics { if (picked != null) selected = picked }) {
            if (whole != null) Box(Modifier.size(w, w * .82f)) { val r = RoundedCornerShape(w * .10f); Art(whole, Modifier.fillMaxSize().border(1.dp, p.text.copy(.12f), r), r, 544)
                if (mark != null) Box(Modifier.align(Alignment.BottomStart).padding(w * .055f)) { mark() }
                if (play != null && mark == null && !tv) RoundB(Icons.Rounded.PlayArrow, tr("Play {0}", name), (w * .23f).coerceIn(36.dp, 46.dp), (w * .12f).coerceIn(19.dp, 24.dp), p.ground, p.text.copy(.94f), Modifier.align(Alignment.BottomEnd).padding(w * .045f), onClick = play) }
            // Closed, a folder needs less room above; the covers may reach over it.
            else Folder(covers, w, { v.value }, Modifier.layout { m, c -> val x = m.measure(c); val less = (w * .10f).roundToPx(); layout(x.width, x.height - less) { x.place(0, -less) } }, sign = sign, key = key, corner = mark ?: face?.let { a -> { Face(faceCard(a), Modifier.size((w * .21f).coerceIn(30.dp, 44.dp)).background(p.panel, CircleShape).border(2.dp, if (p.dark) Color.White.copy(.94f) else p.edge, CircleShape).padding(1.5.dp).clearAndSetSemantics { }, 120) } },
                play = if (play != null && mark == null && !tv) ({ RoundB(Icons.Rounded.PlayArrow, tr("Play {0}", name), (w * .23f).coerceIn(36.dp, 46.dp), (w * .12f).coerceIn(19.dp, 24.dp), p.ground, p.text.copy(.94f), onClick = play) }) else null) }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(vertical = 3.dp)) { T(name, Type.item.copy(fontSize = 15.5.sp)); T(sub, Type.small, color = p.soft) }
            if (more != null && picked == null && !tv) RoundB(Icons.Rounded.MoreHoriz, tr("Options for {0}", name), 40.dp, 21.dp, p.soft, onClick = more) }
    }
}
/** How many folders stand side by side, and how wide each is. */
internal class Shelving(val columns: Int, val width: Dp, val gap: Dp)
internal fun shelving(room: Dp, side: Dp): Shelving { val gap = 14.dp; val r = (if (room <= 0.dp) 400.dp else room) - side * 2; val n = ((r + gap) / ((if (r < 560.dp) 144.dp else 172.dp) + gap)).toInt().coerceIn(2, 8); return Shelving(n, (r - gap * (n - 1)) / n, gap) }
@Composable internal fun FolderRow(s: Shelving, from: Int, count: Int, tile: @Composable (Int) -> Unit) = Row(Modifier.padding(horizontal = side(), vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(s.gap)) { for (i in from until minOf(from + s.columns, count)) key(i) { tile(i) } }

/** The folder of an opened playlist: it comes in closed and shows its covers. */
@Composable internal fun OpenFolder(l: List<Track>, w: Dp, sign: ImageVector, key: String) { val still = LocalStill.current; val v = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { if (!still) { delay(90); v.animateTo(1f, spring(.62f, 210f)) } }; val c = remember(l) { covers(l) }; Folder(c, w, { v.value }, sign = sign, key = key) }
