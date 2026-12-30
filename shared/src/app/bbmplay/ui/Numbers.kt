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
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import java.time.*
import java.time.format.DateTimeFormatter

/** One bar: what stands under it (or nothing), what it is called when touched, and how long music played. */
internal data class Stave(val label: String, val name: String, val seconds: Int)
internal val Spans = listOf("Week", "Month", "Year", "All time")

/** The first day that counts. Whole days and months, so that the bars add up to the number above them. */
internal fun spanStart(span: Int, today: LocalDate): LocalDate? = when (span) { 0 -> today.minusDays(6); 1 -> today.minusDays(29); 2 -> today.withDayOfMonth(1).minusMonths(11); else -> null }

/** Days for a week and a month, months for a year, and years once there are more than twelve months. */
internal fun trend(days: Map<LocalDate, Int>, span: Int, today: LocalDate): List<Stave> {
    val day = DateTimeFormatter.ofPattern("d MMM"); val month = DateTimeFormatter.ofPattern("MMM"); val full = DateTimeFormatter.ofPattern("MMMM yyyy")
    if (span <= 1) { val n = if (span == 0) 7 else 30; return (n - 1 downTo 0).map { back -> val d = today.minusDays(back.toLong()); Stave(if (span == 0) d.format(DateTimeFormatter.ofPattern("EEE")) else if (back % 7 == 1) d.format(day) else "", d.format(DateTimeFormatter.ofPattern("EEE d MMM")), days[d] ?: 0) } }
    val now = YearMonth.from(today); val first = if (span == 2) now.minusMonths(11) else days.keys.minOrNull()?.let { YearMonth.from(it) } ?: now
    val sums = HashMap<YearMonth, Int>(); days.forEach { (d, s) -> sums.merge(YearMonth.from(d), s, Int::plus) }
    val months = generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= now }.toList()
    if (months.size <= 12) return months.map { Stave(it.format(month), it.format(full), sums[it] ?: 0) }
    return (first.year..now.year).map { y -> Stave("$y", "$y", sums.entries.sumOf { if (it.key.year == y) it.value else 0 }) }
}

internal fun playedFor(seconds: Int): String { val m = seconds / 60; return if (seconds in 1..59) "under 1 min" else if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min" }
private fun hour(i: Int) = when { i % 24 == 0 -> "12 am"; i % 24 == 12 -> "12 pm"; i % 24 < 12 -> "${i % 24} am"; else -> "${i % 24 - 12} pm" }

/** Bars on one line. The tallest is chosen until another is touched or pointed at, and its value stands above them all. */
@Composable
private fun Bars(title: String, bars: List<Stave>, tall: Dp, marks: List<String>? = null) { val p = paint; val top = bars.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: return; val still = LocalStill.current
    var picked by remember(bars) { mutableIntStateOf(bars.indices.maxBy { bars[it].seconds }) }; val here = bars[picked.coerceIn(bars.indices)]
    val grow = remember(bars) { Animatable(if (still) 1f else 0f) }; LaunchedEffect(bars) { grow.animateTo(1f, spring(0.85f, 220f)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T(title, Type.item, Modifier.weight(1f)); Spacer(Modifier.width(12.dp)); T("${here.name}, ${playedFor(here.seconds)}", Type.small, color = p.soft) }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().height(tall).pointerInput(bars) { detectTapGestures { picked = (it.x / size.width * bars.size).toInt().coerceIn(bars.indices) } }
        .pointerInput(bars) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); val c = e.changes.first(); if (c.type == PointerType.Mouse && !c.pressed && e.type == PointerEventType.Move) picked = (c.position.x / size.width * bars.size).toInt().coerceIn(bars.indices) } } },
        horizontalArrangement = Arrangement.spacedBy(if (bars.size > 12) 2.dp else 6.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEachIndexed { i, b -> Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "${b.name}: ${playedFor(b.seconds)}" }, contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.widthIn(max = 30.dp).fillMaxWidth().fillMaxHeight(if (b.seconds == 0) 0.001f else 0.04f + 0.96f * b.seconds / top).graphicsLayer { scaleY = grow.value.coerceAtLeast(0f); transformOrigin = TransformOrigin(0.5f, 1f) }.clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (i == picked) p.accent else p.accent.copy(0.40f))) } } }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line)); Spacer(Modifier.height(6.dp))
    val st = Type.small.copy(fontSize = 11.5.sp, lineHeight = 15.sp)
    // Marks get the width of all the bars up to the next one, so that none is ever cut short.
    if (marks != null) Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) { marks.forEach { T(it, st, Modifier.weight(1f), p.faint) } }
    else if (bars.any { it.label.isEmpty() }) { val lead = bars.indexOfFirst { it.label.isNotEmpty() }; Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) { if (lead > 0) Spacer(Modifier.weight(lead.toFloat())); val at = bars.indices.filter { bars[it].label.isNotEmpty() }; at.forEachIndexed { k, i -> val until = at.getOrNull(k + 1) ?: bars.size; if (until - i >= 4) T(bars[i].label, st, Modifier.weight((until - i).toFloat()), p.faint) else Spacer(Modifier.weight((until - i).toFloat())) } } }
    else Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(if (bars.size > 12) 2.dp else 0.dp)) { bars.forEach { T(it.label, st, Modifier.weight(1f), p.faint, align = androidx.compose.ui.text.style.TextAlign.Center) } }
}

@Composable
private fun Fact(icon: ImageVector, number: String, name: String, modifier: Modifier) { val p = paint
    Row(modifier.raisedCard(RoundedCornerShape(24.dp)).semantics(true) { }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(p.text.copy(0.09f)), contentAlignment = Alignment.Center) { Ic(icon, 20.dp, p.text) }; Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Rolling(number, Type.head, p.text); T(name, Type.small.copy(fontSize = 13.sp), color = p.soft, lines = 2) } } }

// ---- looking back
@Composable
fun LookBack() { val app = LocalApp.current; val h by app.library.history.collectAsState(); val p = paint; val still = LocalStill.current; var span by rememberSaveable { mutableIntStateOf(1) }
    val today = LocalDate.now(); val zone = ZoneId.systemDefault(); val start = spanStart(span, today)
    val l = remember(h.size, span, today) { app.library.lookBack(start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: 0L) }
    val bars = remember(l, span) { trend(l.days, span, today) }; val hours = remember(l) { l.hours.mapIndexed { i, s -> Stave("", "${hour(i)} to ${hour(i + 1)}", s) } }
    // The new numbers come in from the side the hand has pulled them from.
    val slide = remember { Animatable(0f) }; var from by remember { mutableIntStateOf(span) }
    LaunchedEffect(span) { if (span != from && !still) { slide.snapTo(if (span > from) 1f else -1f); from = span; slide.animateTo(0f, Springs.soft) } else from = span }
    val body = Modifier.graphicsLayer { translationX = slide.value * 72.dp.toPx(); alpha = 1f - kotlin.math.abs(slide.value).coerceAtMost(1f) * 0.75f }.fillMaxWidth().padding(horizontal = side()).widthIn(max = 900.dp)
    val card = Modifier.fillMaxWidth().raisedCard(RoundedCornerShape(28.dp)).padding(18.dp)
    Rows(Modifier.fillMaxSize().sweep { step -> val to = span + step; if (to in Spans.indices) { span = to; true } else if (step < 0) app.nav.back() else false }, contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTop("In numbers", sub = "Counted on this device, seen by nobody else"); Spacer(Modifier.height(8.dp)); Segments(Spans, span, Modifier.padding(horizontal = side()).widthIn(max = 460.dp).fillMaxWidth(), 44.dp) { span = it } }
        if (l.plays == 0) item { Box(body) { Sorry(if (h.isEmpty()) "Play some music, and your story begins here" else listOf("Nothing played in the last 7 days", "Nothing played in the last 30 days", "Nothing played in the last 12 months", "Nothing played yet")[span], Icons.Rounded.Insights, null) } } else {
            item { Box(body) { Column(Modifier.stop(RoundedCornerShape(28.dp)).then(card)) {
                T(listOf("Last 7 days", "Last 30 days", "Last 12 months", "Since " + (l.days.keys.minOrNull() ?: today).format(DateTimeFormatter.ofPattern("d MMMM yyyy")))[span], Type.small, color = p.soft)
                Spacer(Modifier.height(4.dp)); Rolling(playedFor(l.seconds), Type.hero, p.text)
                val days = (java.time.temporal.ChronoUnit.DAYS.between(maxOf(start ?: LocalDate.MIN, h.minOfOrNull { it.t }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today), today) + 1).toInt().coerceAtLeast(1)
                T("of music" + if (days > 1) ", about ${playedFor(l.seconds / days)} a day" else "", Type.item, color = p.soft)
                Spacer(Modifier.height(22.dp)); Bars(if (span <= 1) "Day by day" else if (bars.size <= 12 && bars.none { it.label.length == 4 && it.label.all(Char::isDigit) }) "Month by month" else "Year by year", bars, 112.dp)
            } } }
            item { Box(body) { val facts = listOf(Triple(Icons.Rounded.MusicNote, "${l.plays}", if (l.plays == 1) "Song played" else "Songs played"), Triple(Icons.Rounded.Person, "${l.artists.size}", if (l.artists.size == 1) "Artist" else "Artists"),
                if (span < 3) Triple(Icons.Rounded.NewReleases, "${l.fresh}", if (l.fresh == 1) "New artist" else "New artists") else Triple(Icons.Rounded.LibraryMusic, "${l.songs.size}", "Different songs"), Triple(Icons.Rounded.History, "${l.streak}", if (l.streak == 1) "Day in a row" else "Days in a row"))
                BoxWithConstraints { val each = if (maxWidth > 640.dp) 4 else 2; Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { facts.chunked(each).forEach { r -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { (i, n, t) -> Fact(i, n, t, Modifier.weight(1f).fillMaxHeight()) } } } } } } }
            item { Box(body) { Column(Modifier.stop(RoundedCornerShape(28.dp)).then(card)) { Bars("When you listen", hours, 96.dp, listOf(hour(0), hour(6), hour(12), hour(18))) } } }
            item { ShelfView(Shelf("Your artists", l.artists.take(15).map { Tile(Card(Kind.Artist, it.id.orEmpty(), it.name, playedFor(it.seconds), it.art)) })) }
            item { Heading("Your songs") }; val songs = l.songs.take(50).map { x -> Track(x.id!!, x.name, listOf(Ref(x.sub)), art = x.art, source = if (x.id.length == 11) Source.YouTube else if ("archive.org" in x.id || "upload.wikimedia.org" in x.id) Source.Archive else Source.File) }; items(songs.size) { i -> SongRow(songs[i], number = i + 1, sub = "${songs[i].artist} • ${l.songs[i].plays} " + if (l.songs[i].plays == 1) "time" else "times") { app.player.play(songs, i, "Your songs") } } } } }
