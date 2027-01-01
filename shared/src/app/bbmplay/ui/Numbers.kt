package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.*
import kotlin.math.*

/** One bar: what stands under it (or nothing), what it is called when touched, and how long music played. */
internal data class Stave(val label: String, val name: String, val seconds: Int)
internal val Spans get() = listOf(tr("Week"), tr("Month"), tr("Year"), tr("All time"))

/** Dates in the language of the app. Chinese and Japanese put the month first. */
private fun dates(pattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(if (Words.speech == Speech.Chinese || Words.speech == Speech.Japanese) when (pattern) { "d MMM" -> "M月d日"; "EEE d MMM" -> "M月d日 EEE"; "MMMM yyyy" -> "yyyy年M月"; "d MMMM yyyy" -> "yyyy年M月d日"; else -> pattern } else if (pattern == "MMM") "LLL" else if (pattern == "MMMM yyyy") "LLLL yyyy" else pattern, Words.locale)

/** The first day that counts. Whole days and months, so that the bars add up to the number above them. */
internal fun spanStart(span: Int, today: LocalDate): LocalDate? = when (span) { 0 -> today.minusDays(6); 1 -> today.minusDays(29); 2 -> today.withDayOfMonth(1).minusMonths(11); else -> null }

/** How finely the time is cut. */
internal enum class Cut { Days, Weeks, Months, Years }
/** What a stretch can be cut into, the usual one first. */
internal fun cuts(span: Int, first: LocalDate?, today: LocalDate): List<Cut> = when (span) { 0 -> listOf(Cut.Days); 1 -> listOf(Cut.Days, Cut.Weeks); 2 -> listOf(Cut.Months, Cut.Weeks)
    else -> { val months = ChronoUnit.MONTHS.between(YearMonth.from(first ?: today), YearMonth.from(today)) + 1; if (months <= 12) listOf(Cut.Months, Cut.Weeks) else if (months <= 48) listOf(Cut.Years, Cut.Months) else listOf(Cut.Years) } }

/** The bars of a stretch, without a gap: whatever was heard in it is in exactly one of them. Weeks begin on Monday; the first and the last may be cut short. */
internal fun trend(days: Map<LocalDate, Int>, span: Int, today: LocalDate, cut: Cut = cuts(span, days.keys.minOrNull(), today)[0]): List<Stave> {
    val day = dates("d MMM"); val named = dates("EEE d MMM"); val month = dates("MMM"); val full = dates("MMMM yyyy")
    val from = spanStart(span, today) ?: days.keys.minOrNull() ?: today
    return when (cut) {
        Cut.Days -> generateSequence(from) { it.plusDays(1) }.takeWhile { it <= today }.map { d -> Stave(if (span == 0) d.format(dates("EEE")) else d.format(day), if (d == today) tr("Today") else d.format(named), days[d] ?: 0) }.toList()
        Cut.Weeks -> { val sums = HashMap<LocalDate, Int>(); fun monday(d: LocalDate) = d.minusDays(d.dayOfWeek.value - 1L)
            days.forEach { (d, s) -> sums.merge(monday(d), s, Int::plus) }
            generateSequence(monday(from)) { it.plusWeeks(1) }.takeWhile { it <= today }.map { w -> val a = maxOf(w, from); val b = minOf(w.plusDays(6), today); Stave(a.format(day), if (a == b) a.format(day) else tr("{0} to {1}", a.format(day), b.format(day)), sums[w] ?: 0) }.toList() }
        Cut.Months -> { val sums = HashMap<YearMonth, Int>(); days.forEach { (d, s) -> sums.merge(YearMonth.from(d), s, Int::plus) }; generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(today) }.map { Stave(it.format(month), it.format(full), sums[it] ?: 0) }.toList() }
        Cut.Years -> (from.year..today.year).map { y -> Stave("$y", "$y", days.entries.sumOf { if (it.key.year == y) it.value else 0 }) }
    }
}

/** Where the lines behind the bars lie: two or three round lengths of time, the last one at or above the tallest bar. */
internal fun rungs(top: Int): List<Int> { val m = listOf(1, 2, 5, 10, 15, 20, 30, 60, 120, 180, 300, 600, 900, 1200, 1800, 3000, 6000, 12000, 30000, 60000, 120000, 300000); val step = (m.firstOrNull { it * 60 * 3 >= top } ?: ((top / 180) + 1)) * 60; return (1..((top + step - 1) / step).coerceAtLeast(1)).map { it * step } }
private fun rung(seconds: Int) = (seconds / 60).let { if (it < 60) tr("{0} min", it) else if (it % 60 == 0) tr("{0} h", "%,d".format(it / 60)) else tr("{0} h {1}", it / 60, it % 60) }

internal fun playedFor(seconds: Int): String { val m = seconds / 60; return if (seconds in 1..59) tr("under 1 min") else if (m >= 60) (if (m % 60 > 0) tr("{0} h {1} min", m / 60, m % 60) else tr("{0} h", m / 60)) else tr("{0} min", m) }
private fun hour(i: Int) = if (Words.speech in listOf(Speech.Spanish, Speech.Portuguese, Speech.French, Speech.Russian, Speech.Chinese, Speech.Indonesian, Speech.Japanese)) "%d:00".format(i % 24) else when { i % 24 == 0 -> tr("{0} am", 12); i % 24 == 12 -> tr("{0} pm", 12); i % 24 < 12 -> tr("{0} am", i % 24); else -> tr("{0} pm", i % 24 - 12) }

/** The hours of music that are heard most: the three in a row with the most in them. */
internal fun peak(hours: List<Int>): String { val i = (0..23).maxBy { h -> (0..2).sumOf { hours[(h + it) % 24] } }; return tr("{0} to {1}", hour(i), hour(i + 3)) }
internal fun change(now: Int, before: Int, span: Int): String? = if (before < 60) null else ((now - before) * 100.0 / before).roundToInt().let { val n = "%,d".format(abs(it)); when (span) {
    0 -> if (it == 0) tr("As much as the 7 days before") else if (it > 0) tr("{0}% more than the 7 days before", n) else tr("{0}% less than the 7 days before", n)
    1 -> if (it == 0) tr("As much as the 30 days before") else if (it > 0) tr("{0}% more than the 30 days before", n) else tr("{0}% less than the 30 days before", n)
    else -> if (it == 0) tr("As much as the 12 months before") else if (it > 0) tr("{0}% more than the 12 months before", n) else tr("{0}% less than the 12 months before", n) } }

/** The accent, as far from the card as a bar needs to be to be seen, yet well behind the chosen one. */
internal fun hushed(c: Color, card: Color): Color { var a = 0.34f; while (a < 0.9f) { val x = c.copy(alpha = a).compositeOver(card); if (contrast(x, card) >= 1.9f) return x; a += 0.04f }; return c }

/** Bars on one line, drawn in one go. The tallest is chosen until another is touched or pointed at. On a television, OK steps into the bars and Left and Right walk along them. */
@Composable
private fun Bars(title: String, bars: List<Stave>, tall: Dp, every: Int = 0, head: (@Composable () -> Unit)? = null) { val p = paint; if (bars.isEmpty()) return; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val g = rememberGlow()
    var picked by remember(bars) { mutableIntStateOf(bars.indices.maxBy { bars[it].seconds }) }; val here = bars[picked.coerceIn(bars.indices)]
    var on by remember { mutableStateOf(false) }; var inside by remember { mutableStateOf(false) }
    val grow = remember(bars) { Animatable(if (still) 1f else 0f) }; LaunchedEffect(bars) { grow.animateTo(1f, spring(0.85f, 220f)) }
    val lines = remember(bars) { rungs(bars.maxOf { it.seconds }) }; val pen = rememberTextMeasurer(); val st = Type.small.copy(fontSize = if (tv) 13.sp else 12.sp, lineHeight = 15.sp, fontFamily = LocalAppFont.current, color = p.soft)
    val sides = remember(lines, st) { lines.map { pen.measure(rung(it), st) } }; val feet = remember(bars, st) { bars.map { pen.measure(it.label, st) } }
    val quiet = remember(g, p.card) { hushed(g.to, p.card.copy(alpha = 1f)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(here.name, Type.small, color = p.soft); T(if (here.seconds == 0) tr("No music") else playedFor(here.seconds), Type.item.copy(fontSize = 17.sp, lineHeight = 23.sp)) }; if (tv && on) { Hint(tr("OK"), if (inside) tr("Done") else tr("Look closer")); Spacer(Modifier.width(10.dp)) }; head?.invoke() }
    Spacer(Modifier.height(12.dp))
    val gap = 8.dp
    fun Density.left() = sides.maxOf { it.size.width } + gap.toPx()
    fun PointerInputScope.at(x: Float): Int { val l = left(); return ((x - l) / (size.width - l) * bars.size).toInt().coerceIn(bars.indices) }
    OnBack(inside) { inside = false }
    val keys = if (!tv) Modifier else Modifier.onFocusChanged { on = it.isFocused; if (!on) inside = false }.onPreviewKeyEvent { e -> val down = e.type == KeyEventType.KeyDown; when (e.key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (down) inside = !inside; true }
        Key.DirectionLeft, Key.DirectionRight -> if (inside) { if (down) picked = (picked + if (e.key == Key.DirectionLeft) -1 else 1).coerceIn(bars.indices); true } else false
        else -> false } }.stop(RoundedCornerShape(14.dp)).padding(6.dp)
    Canvas(keys.fillMaxWidth().height(tall + 24.dp).semantics { contentDescription = "$title. ${here.name}: ${playedFor(here.seconds)}" }
        .pointerInput(bars, sides) { detectTapGestures { picked = at(it.x) } }
        .pointerInput(bars, sides) { detectDragGesturesAfterLongPress(onDragStart = { picked = at(it.x) }) { c, _ -> c.consume(); picked = at(c.position.x) } }
        .pointerInput(bars, sides) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); val c = e.changes.first(); if (c.type == PointerType.Mouse && !c.pressed && e.type == PointerEventType.Move) picked = at(c.position.x) } } }) {
        val l = left(); val foot = size.height - 24.dp.toPx(); val roof = sides.last().size.height / 2f; val h = foot - roof; val each = (size.width - l) / bars.size; val wide = min(each - (if (bars.size > 40) 1.dp else if (bars.size > 12) 2.dp else 6.dp).toPx(), 34.dp.toPx()).coerceAtLeast(1.dp.toPx()); val most = lines.last().toFloat()
        lines.forEachIndexed { i, s -> val y = foot - h * s / most; drawLine(p.line, Offset(l, y), Offset(size.width, y), 1.dp.toPx()); val t = sides[i]; drawText(t, topLeft = Offset(l - gap.toPx() - t.size.width, y - t.size.height / 2f)) }
        drawLine(p.edge, Offset(l, foot), Offset(size.width, foot), 1.dp.toPx())
        val glow = Brush.verticalGradient(listOf(g.to, g.from), roof, foot)
        bars.forEachIndexed { i, b -> val x = l + each * i + (each - wide) / 2; val r = min(wide / 2, 6.dp.toPx())
            if (b.seconds == 0) { if (i == picked) drawCircle(p.soft, 2.dp.toPx(), Offset(x + wide / 2, foot - 5.dp.toPx())); return@forEachIndexed }
            // A little music is still seen: no bar is lower than it is round.
            val tallness = max(h * b.seconds / most * grow.value.coerceAtLeast(0f), 3.dp.toPx()); val bar = Path().apply { addRoundRect(RoundRect(x, foot - tallness, x + wide, foot, topLeftCornerRadius = CornerRadius(r), topRightCornerRadius = CornerRadius(r))) }
            if (i == picked) drawPath(bar, glow) else drawPath(bar, quiet) }
        // As many names as there is room for, counted from the end, where today is.
        val need = feet.maxOf { it.size.width } + 8.dp.toPx(); val step = if (every > 0) every else ceil(need / each).toInt().coerceAtLeast(1); val at = if (every > 0) 0 else (bars.size - 1) % step
        // One that would run into its neighbour at the edge gives way.
        var free = size.width + need; for (i in (at until bars.size step step).reversed()) { val t = feet[i]; val x = (l + each * (i + 0.5f) - t.size.width / 2f).coerceIn(l, max(l, size.width - t.size.width)); if (x + t.size.width + 6.dp.toPx() > free) continue; free = x; drawText(t, if (i == picked) p.text else p.soft, Offset(x, foot + 7.dp.toPx())) } }
}

/** The week as a carpet: a row for each day, a field for each hour, the fuller the brighter. */
@Composable
private fun Carpet(week: List<List<Int>>) { val p = paint; val g = rememberGlow(); val tv = LocalForm.current == Form.Tv; val names = listOf(tr("Mon"), tr("Tue"), tr("Wed"), tr("Thu"), tr("Fri"), tr("Sat"), tr("Sun")); val whole = listOf(tr("Mondays"), tr("Tuesdays"), tr("Wednesdays"), tr("Thursdays"), tr("Fridays"), tr("Saturdays"), tr("Sundays"))
    val top = week.maxOf { it.max() }.coerceAtLeast(1); var picked by remember(week) { mutableStateOf((0 until 168).maxBy { week[it / 24][it % 24] }) }; val card = p.card.copy(alpha = 1f)
    val pen = rememberTextMeasurer(); val st = Type.small.copy(fontSize = if (tv) 13.sp else 12.sp, lineHeight = 15.sp, fontFamily = LocalAppFont.current, color = p.soft); val left = remember(st) { names.map { pen.measure(it, st) } }; val feet = remember(st) { listOf(0, 6, 12, 18).map { it to pen.measure(hour(it), st) } }
    // One colour in five steps; the emptiest is only just off the card.
    val steps = remember(g, p) { val low = p.disc; val full = readable(g.to, card, 3f); listOf(low) + (1..4).map { lerp(hushed(g.to, card), full, (it - 1) / 3f) } }
    fun step(s: Int) = if (s == 0) 0 else ceil(4.0 * s / top).toInt().coerceIn(1, 4)
    T("${whole[picked / 24]}, ${hour(picked % 24)}", Type.small, color = p.soft); T(playedFor(week[picked / 24][picked % 24]).let { if (week[picked / 24][picked % 24] == 0) tr("No music") else it }, Type.item.copy(fontSize = 17.sp, lineHeight = 23.sp)); Spacer(Modifier.height(14.dp))
    fun Density.lead() = left.maxOf { it.size.width } + 8.dp.toPx()
    fun PointerInputScope.at(o: Offset): Int { val l = lead(); return ((o.y / (size.height - 24.dp.toPx()) * 7).toInt().coerceIn(0, 6)) * 24 + ((o.x - l) / (size.width - l) * 24).toInt().coerceIn(0, 23) }
    Canvas((if (tv) Modifier.stop(RoundedCornerShape(14.dp)).padding(6.dp) else Modifier).fillMaxWidth().height(7 * 19.dp + 24.dp).semantics { contentDescription = tr("Hour by hour. Most on {0}, {1}", whole[picked / 24], hour(picked % 24)) }
        .pointerInput(week) { detectTapGestures { picked = at(it) } }
        .pointerInput(week) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); val c = e.changes.first(); if (c.type == PointerType.Mouse && !c.pressed && e.type == PointerEventType.Move) picked = at(c.position) } } }) {
        val l = lead(); val w = (size.width - l) / 24; val foot = size.height - 24.dp.toPx(); val h = foot / 7; val gap = 2.dp.toPx(); val round = CornerRadius(min(4.dp.toPx(), w / 3))
        for (d in 0..6) { drawText(left[d], topLeft = Offset(0f, h * d + (h - left[d].size.height) / 2)); for (x in 0..23) { val o = Offset(l + w * x + gap / 2, h * d + gap / 2); val z = Size(w - gap, h - gap); drawRoundRect(steps[step(week[d][x])], o, z, round)
            if (d * 24 + x == picked) drawRoundRect(p.text, o, z, round, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())) } }
        feet.forEach { (x, t) -> drawText(t, topLeft = Offset(l + w * x + gap / 2, foot + 7.dp.toPx())) } }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).clearAndSetSemantics { }, Arrangement.End, Alignment.CenterVertically) { T(tr("Less"), st, color = p.soft); Spacer(Modifier.width(6.dp)); steps.forEach { Box(Modifier.padding(horizontal = 1.5.dp).size(12.dp).background(it, RoundedCornerShape(3.dp))) }; Spacer(Modifier.width(6.dp)); T(tr("More"), st, color = p.soft) }
}

@Composable
private fun Fact(icon: ImageVector, number: String, name: String, modifier: Modifier) { val p = paint
    Row(modifier.raisedCard(RoundedCornerShape(24.dp)).semantics(true) { }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(p.lit, CircleShape), contentAlignment = Alignment.Center) { Ic(icon, 20.dp, readable(p.accent, p.lit, 3.5f)) }; Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Rolling(number, Type.head, p.text); T(name, Type.small.copy(fontSize = 13.sp), color = p.soft, lines = 2) } } }

/** One line of a ranking: the place, the picture, the name, and a bar as long as its share of the first one's time. */
@Composable
private fun Placed(place: Int, name: String, sub: String, seconds: Int, most: Int, picture: @Composable () -> Unit, label: String, onClick: () -> Unit) { val p = paint; val g = rememberGlow(); val quiet = remember(g, p.card) { hushed(g.to, p.card.copy(alpha = 1f)) }
    Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(18.dp), sink = 0.985f, label = label, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        T("$place", Type.item, Modifier.width(26.dp), p.soft, align = androidx.compose.ui.text.style.TextAlign.Center); Spacer(Modifier.width(6.dp)); Box(Modifier.size(50.dp)) { picture() }; Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { T(name, Type.item, Modifier.weight(1f)); Spacer(Modifier.width(10.dp)); T(playedFor(seconds), Type.small, color = p.text) }
            if (sub.isNotEmpty()) T(sub, Type.small.copy(fontSize = 13.sp), color = p.soft); Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).background(p.disc, CircleShape)) { Box(Modifier.fillMaxWidth((seconds.toFloat() / most.coerceAtLeast(1)).coerceIn(0.02f, 1f)).fillMaxHeight().background(if (place == 1) Brush.horizontalGradient(listOf(g.from, g.to)) else SolidColor(quiet), CircleShape)) } } } }

/** The way to the numbers, beside the settings on every Home. */
@Composable internal fun NumbersB() { val app = LocalApp.current; Stands { RoundB(Icons.Rounded.Insights, tr("My music in numbers"), 46.dp, 25.dp) { app.nav.go(Page.Rotation) } } }

/** What is on the page, together with the stretch it was counted for: the old numbers stay until the new ones are there. */
private class Counted(val span: Int, val today: LocalDate, val n: Numbers)
private fun count(app: Bbm, h: List<Play>, span: Int, today: LocalDate): Counted { val zone = ZoneId.systemDefault(); val start = spanStart(span, today); fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val back: (LocalDateTime) -> LocalDateTime = { when (span) { 0 -> it.minusDays(7); 1 -> it.minusDays(30); else -> it.minusMonths(12) } }
    return Counted(span, today, numbers(h, app.library.lookBack(start?.let(::ms) ?: 0L), start?.let(::ms), start?.let { back(it.atStartOfDay()).atZone(zone).toInstant().toEpochMilli() }, back(LocalDateTime.now(zone)).atZone(zone).toInstant().toEpochMilli(), known(app.library.data.value), zone)) }

// ---- looking back
/** What was counted last. Coming back to the page shows it at once, and the page stands where one left it. */
private var counted: Pair<List<*>, Counted>? = null
@Composable
fun LookBack() { val app = LocalApp.current; val h by app.library.history.collectAsState(); val p = paint; val still = LocalStill.current; var span by rememberSaveable { mutableIntStateOf(1) }
    val today = LocalDate.now(); var got by remember { mutableStateOf(if (still) count(app, h, span, today) else counted?.takeIf { it.first === h && it.second.span == span && it.second.today == today }?.second) }
    // Years of listening take a moment to count, so that is done aside and the page stays smooth.
    LaunchedEffect(h, span, today) { got = if (still) count(app, h, span, today) else withContext(Dispatchers.Default) { count(app, h, span, today) }.also { counted = h to it } }
    var cut by rememberSaveable(span) { mutableIntStateOf(0) }; var more by rememberSaveable { mutableStateOf(false) }; var allSongs by rememberSaveable { mutableStateOf(false) }
    // The new numbers come in from the side the hand has pulled them from.
    val slide = remember { Animatable(0f) }; var from by remember { mutableIntStateOf(span) }
    LaunchedEffect(got?.span) { val to = got?.span ?: return@LaunchedEffect; if (to != from && !still) { slide.snapTo(if (to > from) 1f else -1f); from = to; slide.animateTo(0f, Springs.soft) } else from = to }
    val wide = LocalWide.current; val body = Modifier.graphicsLayer { translationX = slide.value * 72.dp.toPx(); alpha = 1f - abs(slide.value).coerceAtMost(1f) * 0.75f }.fillMaxWidth().padding(horizontal = side()).widthIn(max = 1240.dp)
    val card = Modifier.fillMaxWidth().raisedCard(RoundedCornerShape(28.dp)).padding(18.dp); val c = got
    Rows(Modifier.fillMaxSize().sweep { step -> val to = span + step; if (to in Spans.indices) { span = to; true } else if (step < 0) app.nav.back() else false }, contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTop(tr("In numbers"), sub = tr("Counted on this device, seen by nobody else")); Spacer(Modifier.height(8.dp)); Segments(Spans, span, Modifier.padding(horizontal = side()).widthIn(max = 460.dp).fillMaxWidth(), 44.dp) { span = it } }
        if (c == null) return@Rows
        val l = c.n.look; val s = c.span
        if (l.plays == 0) { item { Box(body) { Sorry(if (h.isEmpty()) tr("Play some music, and your story begins here") else listOf(tr("Nothing played in the last 7 days"), tr("Nothing played in the last 30 days"), tr("Nothing played in the last 12 months"), tr("Nothing played yet"))[s], Icons.Rounded.Insights, null) } }; return@Rows }
        item { Box(body) { val ways = remember(c) { cuts(s, c.n.first, c.today) }; val way = ways[if (s == span) cut.coerceIn(ways.indices) else 0]; val bars = remember(c, way) { trend(l.days, s, c.today, way) }
            val chart = @Composable { Bars(when (way) { Cut.Days -> tr("Day by day"); Cut.Weeks -> tr("Week by week"); Cut.Months -> tr("Month by month"); Cut.Years -> tr("Year by year") }, bars, if (wide) 180.dp else 124.dp, head = if (ways.size < 2) null else { { Segments(ways.map { tr(it.name) }, ways.indexOf(way), Modifier.width(166.dp), 38.dp) { cut = it } } }) }
            val sum = @Composable { m: Modifier -> Column(m) { T(listOf(tr("Last 7 days"), tr("Last 30 days"), tr("Last 12 months"), tr("Since {0}", (c.n.first ?: c.today).format(dates("d MMMM yyyy"))))[s], Type.small, color = p.soft)
                Spacer(Modifier.height(4.dp)); Rolling(playedFor(l.seconds), if (wide) Type.hero else Type.title.copy(fontSize = 34.sp, lineHeight = 38.sp), p.text)
                val days = (ChronoUnit.DAYS.between(maxOf(spanStart(s, c.today) ?: LocalDate.MIN, c.n.first ?: c.today), c.today) + 1).toInt().coerceAtLeast(1)
                T(if (days > 1) tr("of music, about {0} a day", playedFor(l.seconds / days)) else tr("of music"), Type.item, color = p.soft, lines = 2)
                val turn = c.n.before?.let { change(l.seconds, it, s) }
                if (turn != null) { val up = l.seconds >= c.n.before; Spacer(Modifier.height(10.dp)); Row(Modifier.background(p.lit, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { val ink = readable(p.text, p.lit); Ic(if (up) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, 18.dp, ink); Spacer(Modifier.width(7.dp)); T(turn, Type.small, color = ink, lines = 2) } } } }
            if (wide) Row(card, verticalAlignment = Alignment.CenterVertically) { sum(Modifier.weight(0.38f)); Spacer(Modifier.width(24.dp)); Column(Modifier.weight(0.62f)) { chart() } } else Column(card) { sum(Modifier); Spacer(Modifier.height(14.dp)); chart() } } }
        item { Box(body) { val facts = listOf(Triple(Icons.Rounded.MusicNote, "%,d".format(l.plays), if (l.plays == 1) tr("Song played") else tr("Songs played")), Triple(Icons.Rounded.Person, "${l.artists.size}", if (l.artists.size == 1) tr("Artist") else tr("Artists")),
            if (s < 3) Triple(Icons.Rounded.NewReleases, "${l.fresh}", if (l.fresh == 1) tr("New artist") else tr("New artists")) else Triple(Icons.Rounded.LibraryMusic, "%,d".format(l.songs.size), tr("Different songs")), Triple(Icons.Rounded.History, "${l.streak}", if (l.streak == 1) tr("Day in a row") else tr("Days in a row")))
            BoxWithConstraints { val each = if (maxWidth > 640.dp) 4 else 2; Column(Modifier.stop(RoundedCornerShape(24.dp)), verticalArrangement = Arrangement.spacedBy(10.dp)) { facts.chunked(each).forEach { r -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { (i, n, t) -> Fact(i, n, t, Modifier.weight(1f).fillMaxHeight()) } } } } } } }
        val stars = l.artists.filter { it.name.isNotBlank() }
        val artists = @Composable { m: Modifier -> Column(m.raisedCard(RoundedCornerShape(28.dp)).padding(horizontal = 12.dp, vertical = 16.dp)) { T(tr("Your artists"), Type.head, Modifier.padding(start = 6.dp, bottom = 6.dp).semantics { heading() })
            val few = if (wide && s > 0) 7 else 5; stars.take(if (more) 15 else few).forEachIndexed { i, x -> val who = Card(Kind.Artist, x.id.orEmpty(), x.name, art = x.art); Placed(i + 1, x.name, (if (x.plays == 1) tr("1 play") else tr("{0} plays", x.plays)), x.seconds, stars[0].seconds, { Face(who, Modifier.fillMaxSize().border(1.dp, p.edge, CircleShape), 200) }, tr("Open {0}", x.name)) { app.open(who) } }
            if (stars.size > few) Box(Modifier.padding(start = 6.dp, top = 10.dp)) { Pill(if (more) tr("Show fewer") else tr("Show {0}", minOf(15, stars.size))) { more = !more } } } }
        val clock = @Composable { m: Modifier -> Column(m.raisedCard(RoundedCornerShape(28.dp)).padding(18.dp)) { T(tr("When you listen"), Type.head, Modifier.semantics { heading() }); T(tr("Mostly from {0}", peak(l.hours)), Type.small, color = p.soft); Spacer(Modifier.height(14.dp))
            val hours = remember(c) { l.hours.mapIndexed { i, x -> Stave(hour(i), tr("{0} to {1}", hour(i), hour(i + 1)), x) } }; Bars(tr("Around the clock"), hours, 92.dp, every = 6) } }
        val carpet = @Composable { m: Modifier -> Column(m.raisedCard(RoundedCornerShape(28.dp)).padding(18.dp)) { T(tr("Your week"), Type.head, Modifier.semantics { heading() }); Spacer(Modifier.height(10.dp)); Carpet(c.n.week) } }
        // A single week would only say again what the first graph says.
        if (wide) { item { Row(body, Arrangement.spacedBy(12.dp)) { if (stars.isNotEmpty()) artists(Modifier.weight(1f)); Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { clock(Modifier.fillMaxWidth()); if (s > 0) carpet(Modifier.fillMaxWidth()) } } } }
        else if (stars.isNotEmpty()) item { Box(body) { artists(Modifier.fillMaxWidth()) } }
        if (c.n.albums.isNotEmpty()) item { AlbumRow(c.n.albums.take(15)) }
        if (!wide) { item { Box(body) { clock(Modifier.fillMaxWidth()) } }; if (s > 0) item { Box(body) { carpet(Modifier.fillMaxWidth()) } } }
        val songs = c.n.songs; item { Heading(tr("Your songs")) }; items(if (allSongs) songs.size else min(10, songs.size)) { i -> val x = l.songs[i]; SongRow(songs[i], number = i + 1, gap = 0.dp, sub = ((if (x.plays == 1) tr("1 play") else tr("{0} plays", x.plays))).let { n -> if (LocalForm.current == Form.Phone && !wide) listOf(n, songs[i].artist) else listOf(songs[i].artist, n, playedFor(x.seconds)) }.filter { it.isNotEmpty() }.joinToString(" • ")) { app.player.play(songs, i, word("Your songs")) } }
        if (songs.size > 10) item { Box(Modifier.padding(horizontal = side(), vertical = 6.dp)) { Pill(if (allSongs) tr("Show fewer") else tr("Show {0}", songs.size)) { allSongs = !allSongs } } } }
}

/** The albums heard most, as covers. One that can't be opened plays the songs that were heard from it. */
@Composable private fun AlbumRow(l: List<HeardAlbum>) { val app = LocalApp.current; val form = LocalForm.current; val st = shelfState(); val lead = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth()) { Steps(st, form == Form.Desk && LocalWide.current, false) { Heading(tr("Your albums")) }; Spacer(Modifier.height(4.dp))
        androidx.compose.foundation.lazy.LazyRow((if (form == Form.Tv) Modifier.lane().focusRestorer(lead) else Modifier.focusGroup()).grab(st, true), st, contentPadding = PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(if (form == Form.Tv) 20.dp else 15.dp)) {
            items(l.size) { i -> val x = l[i]; val c = Card(Kind.Album, x.top.id.orEmpty(), x.top.name, playedFor(x.top.seconds) + if (x.top.sub.isEmpty()) "" else " • ${x.top.sub}", x.top.art)
                TileView(c, tile(), if (i == 0) Modifier.focusRequester(lead) else Modifier) { if (x.top.id != null) app.open(c) else app.player.play(x.songs, 0, x.top.name) } } } } }
