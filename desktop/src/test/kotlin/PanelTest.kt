package app.bbmplay

import androidx.compose.ui.text.font.FontWeight
import app.bbmplay.data.AppFont
import app.bbmplay.data.json
import app.bbmplay.ui.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** The sums behind the player's panel, the taps on the cover and the numbers. */
class PanelTest {
    @Test fun tapsAddUp() { val s = Skips()
        assertEquals(40_000L, s.step(1000, "a", true, 30_000, 200_000)); assertEquals(10, s.seconds)
        // The player may still say where it was: the place asked for last counts.
        assertEquals(50_000L, s.step(1300, "a", true, 30_100, 200_000)); assertEquals(60_000L, s.step(1600, "a", true, 30_100, 200_000)); assertEquals(30, s.seconds)
        assertTrue(s.follows(1700)); assertTrue(s.owns("a")); assertFalse(s.owns("b"))
        assertEquals("the other side begins anew", 50_000L, s.step(1900, "a", false, 60_000, 200_000)); assertEquals(10, s.seconds)
        assertFalse(s.follows(5000)); assertEquals(0L, s.step(5000, "a", false, 4_000, 200_000)); assertEquals(10, s.seconds)
        assertEquals("another song", 15_000L, s.step(5200, "b", false, 25_000, 200_000)); assertEquals(10, s.seconds); assertNull(s.step(9000, "b", true, 5, 0)) }

    @Test fun speedsAreShort() = assertEquals(listOf("0.5×", "0.75×", "1×", "1.05×", "1.25×", "1.5×", "2×"), listOf(0.5f, 0.75f, 1f, 1.05f, 1.25f, 1.5f, 2f).map(::speedText))

    @Test fun barsAddUp() { val today = LocalDate.of(2026, 3, 1); val days = mapOf(today to 60, today.minusDays(6) to 120, today.minusDays(29) to 30, LocalDate.of(2025, 4, 1) to 600)
        for (span in 0..3) { val from = spanStart(span, today); val inside = days.filterKeys { from == null || it >= from }; val b = trend(inside, span, today); assertEquals(Spans[span], inside.values.sum(), b.sumOf { it.seconds }); assertEquals(listOf(7, 30, 12, 12)[span], b.size) }
        assertEquals(listOf("2024", "2025", "2026"), trend(days + (LocalDate.of(2024, 5, 5) to 5), 3, today).map { it.label })
        assertEquals("under 1 min", playedFor(20)); assertEquals("59 min", playedFor(3599)); assertEquals("2 h", playedFor(7200)); assertEquals("1 h 46 min", playedFor(6360)) }

    /** What was chosen in an earlier version is still read, every font has its five weights here, and each has its licence. */
    @Test fun fontsAreComplete() { for (n in listOf("Wave", "Inter", "Sans", "Serif", "Mono")) assertEquals(n, json.decodeFromString<AppFont>("\"$n\"").name)
        val licences = File("../licences").list()!!.map { it.lowercase() }
        for (f in AppFont.entries) f.file?.let { for (w in 400..800 step 100) assertTrue("$it $w", File("../shared/res/font/${it}_$w.ttf").length() > 10_000); assertTrue(it, "$it-ofl.txt" in licences) } }
}
