package app.bbmplay

import app.bbmplay.audio.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** A video is laid under its song: openings, cuts and scenes in between, and other recordings that must be told apart. */
class LipsTest {
    private val rate = 11_025
    /** Made-up music that never repeats itself: chords, a tune and noise like a drum's. */
    private fun music(seconds: Int, seed: Int): FloatArray { val r = java.util.Random(seed.toLong()); val o = FloatArray(seconds * rate); var i = 0
        while (i < o.size) { val n = (rate * (0.18 + r.nextDouble() * 0.3)).toInt(); val f = List(4) { 110.0 * 2.0.pow(r.nextInt(48) / 12.0) }; val v = List(4) { 0.05 + r.nextDouble() * 0.12 }
            for (k in 0 until min(n, o.size - i)) { val t = k / rate.toDouble(); var s = 0.0; for (j in f.indices) s += v[j] * (sin(2 * PI * f[j] * t) + 0.4 * sin(4 * PI * f[j] * t)); o[i + k] = (s * exp(-2.0 * t) + (r.nextDouble() - 0.5) * 0.25 * exp(-30.0 * t)).toFloat() }
            i += n }
        return o }
    /** As after another encoder: a little noise, another loudness, duller. */
    private fun worn(x: FloatArray): FloatArray { val r = java.util.Random(5); var y = 0f; return FloatArray(x.size) { y += 0.75f * (x[it] - y); y * 0.6f + (r.nextFloat() - 0.5f) * 0.008f } }
    private fun print(x: FloatArray) = Lips.print(Automix.Pcm(x, rate))
    private fun near(want: Long, got: Long) = assertTrue("$got instead of $want", abs(want - got) <= 40)
    private val song = music(150, 1)

    @Test fun anOpeningIsSteppedOver() { val l = Lips.match(print(song), print(worn(music(23, 2) + song + music(12, 3))))!!; assertEquals(1, l.size); near(23_000, l[0].shift); near(83_000, Lips.place(l, 60_000)) }
    @Test fun aVideoThatBeginsLaterIsNotThereYet() { val l = Lips.match(print(song), print(worn(song.copyOfRange(9 * rate, song.size))))!!; near(-9_000, l[0].shift); assertTrue(Lips.place(l, 3_000) < 0) }
    @Test fun aSceneInTheMiddle() { val cut = 70 * rate; val l = Lips.match(print(song), print(worn(music(5, 4) + song.copyOfRange(0, cut) + music(20, 6) + song.copyOfRange(cut, song.size))))!!
        assertEquals("$l", 2, l.size); near(5_000, l[0].shift); near(25_000, l[1].shift); assertTrue("${l[1].from}", abs(l[1].from - 70_000) < 400); assertEquals(l[1], Lips.next(l, 60_000)); assertNull(Lips.next(l, 80_000)) }
    @Test fun aShorterCut() { val l = Lips.match(print(song), print(worn(song.copyOfRange(0, 50 * rate) + song.copyOfRange(80 * rate, song.size))))!!; assertEquals("$l", 2, l.size); near(0, l[0].shift); near(-30_000, l[1].shift) }
    @Test fun anotherRecordingIsRefused() { assertNull(Lips.match(print(song), print(music(150, 9)))); assertNull(Lips.match(print(song), print(FloatArray(150 * rate)))) }
    @Test fun thePaceComesBackInStep() { assertEquals(1f, Lips.pace(10, 1f)); assertTrue(Lips.pace(100, 1f)!! in 1.05f..1.07f); assertTrue(Lips.pace(-400, 1.25f)!! in 1.09f..1.11f); assertNull(Lips.pace(5000, 1f)) }
}
