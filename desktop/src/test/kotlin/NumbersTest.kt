package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File
import java.time.*
import javax.imageio.ImageIO

/** What the numbers page counts, and how it looks. SHOTS=folder keeps the pictures, SHOT=start,start picks some. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class NumbersTest {
    private val zone = ZoneOffset.UTC; private val today = LocalDate.of(2026, 3, 4)
    private fun ms(d: LocalDate, h: Int = 12) = d.atTime(h, 0).toInstant(zone).toEpochMilli()

    @Test fun everyCutAddsUp() { val days = (0..900 step 7).associate { today.minusDays(it.toLong()) to 60 + it }
        for (span in 0..3) { val from = spanStart(span, today); val inside = days.filterKeys { from == null || it >= from }
            for (c in cuts(span, days.keys.min(), today)) { val b = trend(inside, span, today, c); assertEquals("$span $c", inside.values.sum(), b.sumOf { it.seconds }) } }
        // 4 March 2026 is a Wednesday, so the thirty days from 3 February touch five weeks.
        assertEquals(listOf("3 Feb to 8 Feb", "9 Feb to 15 Feb", "16 Feb to 22 Feb", "23 Feb to 1 Mar", "2 Mar to 4 Mar"), trend(emptyMap(), 1, today, Cut.Weeks).map { it.name })
        assertEquals(listOf(Cut.Months, Cut.Weeks), cuts(3, today.minusMonths(3), today)); assertEquals(Cut.Years, cuts(3, today.minusYears(9), today).single()) }

    @Test fun linesAreRoundAndCover() { for (t in listOf(0, 20, 61, 700, 3599, 3601, 40_000, 900_000, 50_000_000)) { val r = rungs(t); assertTrue("$t $r", r.last() >= t && r.size in 1..3 && r[0] > 0) } }

    /** Bars stand off their card in every theme with every accent, and the chosen one stands off the others. */
    @Test fun barsAreSeenInEveryTheme() { val wrong = ArrayList<String>(); for (l in Look.entries) for (night in listOf(false, true)) for (tv in listOf(false, true)) for (a in listOf(null, MONO) + Accents.map { it.key }) { val p = themePaint(l, l.night(night), tv, a); val card = p.card.copy(alpha = 1f); val g = glowFor(a, p); val q = hushed(g.to, card)
        if (contrast(q, card) < 1.8f || contrast(g.to, card) < 3f || contrast(g.to, q) < 1.25f) wrong += "$l $tv $a: ${contrast(q, card)} ${contrast(g.to, card)} ${contrast(g.to, q)}" }; assertTrue(wrong.joinToString("\n"), wrong.isEmpty()) }

    @Test fun peakGoesOverMidnight() { assertEquals("11 pm to 2 am", peak(List(24) { if (it == 23 || it == 0 || it == 1) 9 else 0 })); assertEquals("50% more than the 7 days before", change(150, 100, 0)); assertEquals("25% less than the 7 days before", change(75, 100, 0)); assertNull(change(75, 0, 0)) }

    @Test fun albumsWeekAndTheTimeBefore() {
        fun play(back: Long, id: String, s: Int, al: String? = null, ad: String? = null, h: Int = 12) = Play(ms(today.minusDays(back), h), s, id, "Song $id", "Singer", null, null, 200, al, ad)
        // Song b was heard before albums were noted, but the library knows where it belongs; c has none and is in no album.
        val known = mapOf("b" to Track("b", "Song b", listOf(Ref("Singer")), Ref("First", "A1"), "cover", 200))
        val all = listOf(play(20, "a", 500), play(10, "a", 100), play(2, "a", 100, "First", "A1", 9), play(1, "b", 50), play(0, "c", 30, h = 1))
        val dir = kotlin.io.path.createTempDirectory().toFile(); val scope = CoroutineScope(SupervisorJob()); val lib = Library(dir, scope); fill(lib, all); val from = ms(today.minusDays(6), 0)
        val n = numbers(all, lib.lookBack(from, zone), from, ms(today.minusDays(13), 0), ms(today.minusDays(7)), known, zone)
        assertEquals(listOf("First"), n.albums.map { it.top.name }); assertEquals(150, n.albums[0].top.seconds); assertEquals("A1", n.albums[0].top.id); assertEquals(listOf("a", "b"), n.albums[0].songs.map { it.id })
        assertEquals(100, n.before); assertEquals(180, n.week.sumOf { it.sum() }); assertEquals(30, n.week[2][1]); assertEquals(today.minusDays(20), n.first); assertEquals(listOf("a", "b", "c"), n.songs.map { it.id }); assertEquals("cover", n.songs[1].art)
        assertNull("nothing to compare with", numbers(all.drop(2), lib.lookBack(from, zone), from, ms(today.minusDays(13), 0), ms(today.minusDays(7)), known, zone).before)
        // A listening keeps its album from now on, and one written by an older version is still read.
        lib.listened(Track("d", "D", listOf(Ref("Singer")), Ref("Second", "A2")), 40); assertEquals("Second" to "A2", lib.history.value.last().let { it.al to it.ad }); assertNull(json.decodeFromString<Play>("""{"t":1,"s":2,"i":"x","n":"X","a":"Y"}""").al)
        scope.cancel(); dir.deleteRecursively() }
    @Suppress("UNCHECKED_CAST") private fun fill(l: Library, p: List<Play>) { val f = Library::class.java.getDeclaredField("_history").apply { isAccessible = true }; (f.get(l) as MutableStateFlow<List<Play>>).value = p }

    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "Slow Garden", "Amber Road", "Night Market", "Glass Hills", "Far Coast", "Velvet Hour", "Blue Static", "Open Window", "Little Suns")
    private val stars = listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June", "Ode", "Tall Pines", "Rukh")
    private fun art(dir: File, i: Int): String { val f = File(dir, "art-$i.png"); if (!f.exists()) { val b = BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB); val g = b.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); val h = i * 0.137f
        g.paint = GradientPaint(0f, 0f, Color.getHSBColor(h, .62f, .92f), 400f, 400f, Color.getHSBColor(h + .14f, .75f, .38f)); g.fillRect(0, 0, 400, 400); g.color = Color.getHSBColor(h + .4f, .5f, .95f); g.stroke = BasicStroke(14f); for (k in 1..4) g.drawOval(200 - k * 50, 400 - k * 50, k * 100, k * 100); g.dispose(); ImageIO.write(b, "png", f) }; return f.toURI().toString() }
    /** A year and a half of evenings, more on weekends. */
    private fun year(dir: File): List<Play> { val r = java.util.Random(7); val now = LocalDate.now(); val z = ZoneId.systemDefault(); return (0..540).flatMap { back -> val d = now.minusDays(back.toLong()); val n = if (r.nextInt(6) == 0) 0 else 3 + r.nextInt(if (d.dayOfWeek.value > 5) 22 else 11); (0 until n).mapNotNull { val i = (abs(r.nextGaussian()) * 9).toInt() % 40; val h = if (r.nextInt(3) == 0) 7 + r.nextInt(3) else 17 + r.nextInt(6)
        val t = d.atTime(h, r.nextInt(60), r.nextInt(60)).atZone(z).toInstant().toEpochMilli(); if (t > System.currentTimeMillis()) null else Play(t, 150 + r.nextInt(120), "https://example.org/$i.opus", names[i % 12] + if (i > 11) " ${i / 12 + 1}" else "", stars[i % 7], null, art(dir, i % 12), 260, listOf("First Light", "Harbour", "After Rain", "Small Hours", "Kites")[i % 5]) } }.sortedBy { it.t } }
    private fun abs(d: Double) = kotlin.math.abs(d)

    @Test fun pictures() = runBlocking(Dispatchers.Main) { Assume.assumeNotNull(System.getenv("SHOTS")); val out = File(System.getenv("SHOTS")).apply { mkdirs() }; val want = System.getenv("SHOT")?.split(','); val den = System.getenv("SHARP")?.toFloat() ?: 1f; YtMusic.region = "IN"; YtMusic.language = "en"
        for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 2900), Triple("flip", Form.Phone, 360 to 374), Triple("fold", Form.Phone, 750 to 1800), Triple("tv", Form.Tv, 960 to 540), Triple("tvlong", Form.Tv, 960 to 2200), Triple("desk", Form.Desk, 1320 to 1900), Triple("slim", Form.Desk, 760 to 1900), Triple("homephone", Form.Phone, 412 to 915), Triple("homedesk", Form.Desk, 1320 to 860), Triple("hometv", Form.Tv, 960 to 540))) for (look in Look.entries) for (span in if (look == Look.Black && !n.startsWith("home")) 0..3 else listOf(1)) { val name = "$n-${look.name}-$span"; if (want?.none { name.startsWith(it) } == true) continue
            val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(f, dir)); fill(a.library, year(dir)); a.library.settings { it.copy(welcomed = true, updates = false, look = look, accent = System.getenv("ACCENT")?.toLong(16)) }; hold("home:IN:en:null", Feed(listOf(Shelf("New albums", (0..9).map { Tile(Card(Kind.Album, "a$it", names[it], "Album", art(dir, it))) })))); if (!n.startsWith("home")) a.nav.go(Page.Rotation)
            val sc = ImageComposeScene((z.first * den).toInt(), (z.second * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(a, f, still = true) }
            fun all(x: SemanticsNode): List<SemanticsNode> = listOf(x) + x.children.flatMap { all(it) }
            try { var t = 0L; suspend fun run(k: Int) = repeat(k) { t += 33_000_000; sc.render(t).close(); delay(5) }
                run(20)
                if (span != 1) { sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(Spans[span]) == true }.config[SemanticsActions.OnClick].action!!.invoke() }; run(40); File(out, "$name.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } } }
}
