package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlin.math.*

// The wheel of covers at the head of a playlist. It comes in turning, follows the finger and then rests: nothing moves on its own, so a page at rest costs nothing.

/** From this many different covers on a playlist gets a wheel; with fewer it keeps its folder. */
internal const val WHEEL = 5
/** The songs whose covers make the wheel, always an even number: every other cover lies on top, and so the ring has no seam. Few covers come round again. */
internal fun wheelOf(l: List<Track>, most: Int = 12): List<Track> {
    val c = l.asSequence().filter { !it.art.isNullOrEmpty() }.distinctBy { it.art }.take(most).toList(); if (c.size < WHEEL) return emptyList()
    val n = if (c.size >= most || c.size < most - 2) most else most - 2
    return List(n) { c[it % c.size] }
}
/** Which cover lies under a point, seen from the middle in widths of the wheel, or -1. [turn] is in degrees. */
internal fun coverAt(x: Float, y: Float, turn: Float, n: Int): Int {
    fun hit(i: Int): Boolean { val a = (i * 360f / n + turn) * PI.toFloat() / 180; val u = x * cos(a) + y * sin(a); val v = -x * sin(a) + y * cos(a); return abs(u) <= wide(n) / 2 && abs(v + ARM) <= TALL / 2 }
    if (hypot(x, y) < HOLE / 2) return -1
    return (0 until n step 2).firstOrNull(::hit) ?: (1 until n step 2).firstOrNull(::hit) ?: -1
}
private const val TALL = .28f; private const val ARM = .35f; private const val HOLE = .46f
private fun wide(n: Int) = .215f * 12 / n

@Composable internal fun Wheel(songs: List<Track>, count: Int, w: Dp, play: (Track) -> Unit) {
    val p = paint; val tv = LocalForm.current == Form.Tv; val rest = LocalStill.current || tv; val n = songs.size; val sc = rememberCoroutineScope(); val now by rememberUpdatedState(play)
    val turn = remember { Animatable(if (rest) 0f else -70f) }; val out = remember { Animatable(if (rest) 1f else 0f) }
    LaunchedEffect(Unit) { if (!rest) { delay(60); launch { turn.animateTo(0f, tween(1100, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))) }; out.animateTo(1f, spring(.8f, 130f)) } }
    val round = RoundedCornerShape(w * .034f); val line = maxOf(1.5.dp, w * .009f)
    Box(Modifier.size(w).then(if (tv) Modifier else Modifier.pointerInput(n) { detectTapGestures { o -> coverAt(o.x / size.width - .5f, o.y / size.height - .5f, turn.value, n).takeIf { it >= 0 }?.let { now(songs[it]) } } }.then(if (LocalForm.current == Form.Phone) Modifier /* A sweep is the page's, here too. */ else Modifier.pointerInput(Unit) {
        fun angle(o: Offset) = atan2(o.y - size.height / 2f, o.x - size.width / 2f) * 180f / PI.toFloat()
        var speed = 0f
        // Only a movement to the side takes hold, so that the page still scrolls from here; from then on the wheel stays under the finger.
        detectHorizontalDragGestures({ speed = 0f }, { sc.launch { turn.animateDecay(speed.coerceIn(-900f, 900f), exponentialDecay(.9f)) } }, { }) { c, _ -> c.consume()
            var d = angle(c.position) - angle(c.previousPosition); if (d > 180) d -= 360 else if (d < -180) d += 360
            val ms = (c.uptimeMillis - c.previousUptimeMillis).coerceAtLeast(1); speed = speed * .6f + d * 1000 / ms * .4f; sc.launch { turn.snapTo(turn.value + d) } } })), contentAlignment = Alignment.Center) {
        // One layer turns, and not each of its covers.
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn.value }.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            for (i in (1 until n step 2) + (0 until n step 2)) Art(songs[i].art, Modifier.size(w * wide(n), w * TALL).graphicsLayer { val v = out.value; val a = i * 360f / n * v; val r = a * PI.toFloat() / 180; val arm = w.toPx() * ARM * (.55f + .45f * v); translationX = sin(r) * arm; translationY = -cos(r) * arm; rotationZ = a }
                .border(line, Color.White.copy(.95f), round).border(.5.dp, Color.Black.copy(.22f), round), round, 320) }
        val disc = if (p.dark) p.panel.compositeOver(Color.Black) else p.panel.compositeOver(Color.White)
        // Its shade falls on the covers.
        Spacer(Modifier.size(w * (HOLE + .07f)).background(Brush.radialGradient(.80f to Color.Black.copy(if (p.dark) .55f else .28f), 1f to Color.Transparent), CircleShape))
        Column(Modifier.size(w * HOLE).background(disc, CircleShape).border(1.dp, p.edge, CircleShape).semantics(true) { }, Arrangement.Center, Alignment.CenterHorizontally) { val t = count.toString(); val big = with(LocalDensity.current) { (w * if (t.length > 3) .095f else .125f).toSp() }; val small = with(LocalDensity.current) { (w * .046f).coerceAtLeast(12.dp).toSp() }
            T(t, Type.hero.copy(fontSize = big, lineHeight = big * 1.1f), color = p.text); T(if (count == 1) "song" else "songs", Type.small.copy(fontSize = small, lineHeight = small * 1.3f), color = p.soft) }
    }
}

/** Who sings most in a list, the most frequent first. */
internal fun singers(l: List<Track>, most: Int = 4): List<Ref> { val n = LinkedHashMap<String, Int>(); val r = HashMap<String, Ref>()
    for (t in l) t.artists.firstOrNull()?.takeIf { it.name.isNotBlank() }?.let { a -> val k = a.name.trim().lowercase(); n[k] = (n[k] ?: 0) + 1; if (r[k]?.id == null) r[k] = a }
    return n.entries.sortedByDescending { it.value }.take(most).map { r.getValue(it.key) } }
internal fun faceCard(a: Ref) = Card(Kind.Artist, a.id.orEmpty(), a.name, "Artist", null)

/** The singers of a playlist: their faces, one over the edge of the other, and their names. */
@Composable internal fun Singers(l: List<Track>, modifier: Modifier = Modifier) { val s = remember(l) { singers(l, 5) }; if (s.isEmpty()) return; val p = paint; val faces = s.take(4); val names = s.take(3).map { it.name }
    Row(modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy((-7).dp)) { faces.forEach { Face(faceCard(it), Modifier.size(34.dp).background(p.ground, CircleShape).padding(2.dp), 120) } }
        Spacer(Modifier.width(10.dp)); T(if (s.size > 3) names.joinToString(", ") + " and more" else if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " & " + names.last(), Type.item.copy(fontSize = 14.sp), Modifier.weight(1f, false), p.soft, lines = 2) } }
