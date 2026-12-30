package app.bbmplay.audio

import kotlinx.serialization.Serializable
import kotlin.math.*

/** From [from] on in the song, the video shows the same music [shift] ms later than the song has it. Both in ms. */
@Serializable data class Lap(val from: Long, val shift: Long)

/**
 * Where a video stands while the song itself is heard. Videos have openings, scenes without music and other endings, so the same
 * second of both is seldom the same moment of the music. Both are listened to, and the video is laid under the song piece by piece.
 *
 * The way of listening is the well-known one of Haitsma and Kalker: for each moment 32 yes-or-no answers about how the strength of
 * neighbouring pitches changes. They stay the same through every kind of compression, and another recording gives other answers.
 */
object Lips {
    private const val SIZE = 1024; private const val HOP = 64; private const val BANDS = 33
    /** Below this share of wrong answers two moments are the same music; chance alone gives a half. */
    private const val SAME = 0.34f
    private const val BLOCK = 256

    class Print(val marks: IntArray, /** Moments without sound say nothing. */ val quiet: BooleanArray, val rate: Int) { fun ms(i: Int) = i * 1000L * HOP / rate }

    /** What is heard, moment by moment. About 5,500 values a second are enough: only the middle pitches count. */
    fun print(p: Automix.Pcm): Print {
        val step = max(1, (p.rate / 5512.0).roundToInt()); val rate = p.rate / step; val x = FloatArray(p.data.size / step) { i -> var s = 0f; for (k in 0 until step) s += p.data[i * step + k]; s / step }
        val n = max(0, (x.size - SIZE) / HOP + 1); val marks = IntArray(n); val quiet = BooleanArray(n); val win = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
        val edge = IntArray(BANDS + 1) { (300.0 * (2000.0 / 300.0).pow(it / BANDS.toDouble()) * SIZE / rate).roundToInt() }
        val re = FloatArray(SIZE); val im = FloatArray(SIZE); var was = FloatArray(BANDS); var now = FloatArray(BANDS)
        for (i in 0 until n) { var loud = 0f; for (k in 0 until SIZE) { val v = x[i * HOP + k]; loud += v * v; re[k] = v * win[k]; im[k] = 0f }
            Meter.fft(re, im); for (b in 0 until BANDS) { var e = 0f; for (k in edge[b] until max(edge[b] + 1, edge[b + 1])) e += re[k] * re[k] + im[k] * im[k]; now[b] = e }
            var m = 0; if (i > 0) for (b in 0 until 32) if (now[b] - now[b + 1] - (was[b] - was[b + 1]) > 0) m = m or (1 shl b)
            marks[i] = m; quiet[i] = loud / SIZE < 1e-7f; val t = was; was = now; now = t }
        return Print(marks, quiet, rate) }

    /** The laps of [clip] under [song]; null when the video holds another recording, such as a concert or somebody's own version. */
    fun match(song: Print, clip: Print): List<Lap>? {
        val a = song.marks; val b = clip.marks; if (a.size < BLOCK * 2 || b.size < BLOCK || song.rate != clip.rate) return null
        // Moments that are exactly alike vote for a distance. True distances get many votes, chance spreads its own thinly.
        val at = HashMap<Int, IntArray>(); val count = HashMap<Int, Int>()
        for (i in b.indices) if (!clip.quiet[i] && b[i] != 0) { val l = at.getOrPut(b[i]) { IntArray(8) }; val c = count[b[i]] ?: 0; if (c < l.size) { l[c] = i; count[b[i]] = c + 1 } }
        val votes = IntArray(a.size + b.size)
        for (i in a.indices) if (!song.quiet[i]) { val l = at[a[i]] ?: continue; for (k in 0 until count.getValue(a[i])) votes[l[k] - i + a.size]++ }
        val ways = ArrayList<Int>(); val sum = IntArray(votes.size) { i -> votes[i] + (if (i > 0) votes[i - 1] else 0) + (if (i < votes.size - 1) votes[i + 1] else 0) }
        repeat(24) { var top = -1; for (i in sum.indices) if (sum[i] > 2 && (top < 0 || sum[i] > sum[top])) top = i; if (top < 0) return@repeat; ways += top - a.size; for (i in max(0, top - 6)..min(sum.size - 1, top + 6)) sum[i] = 0 }
        if (ways.isEmpty()) return null

        fun wrong(from: Int, d: Int): Float { var bad = 0; var n = 0; for (i in from until from + BLOCK) { val j = i + d; if (j !in b.indices || i !in a.indices) return 1f; if (song.quiet[i]) continue; bad += Integer.bitCount(a[i] xor b[j]); n += 32 }; return if (n < BLOCK * 8) 1f else bad.toFloat() / n }
        // Every piece of the song finds its best place by itself.
        val half = BLOCK / 2; val n = (a.size - BLOCK) / half + 1; val found = arrayOfNulls<Int>(n); var heard = 0; var sure = 0
        for (k in 0 until n) { val from = k * half; if ((from until from + BLOCK).count { !song.quiet[it] } < BLOCK / 4) continue; heard++
            var best = 1f; for (w in ways) for (d in w - 2..w + 2) { val e = wrong(from, d); /* A chorus sounds twice: what goes on as before is preferred. */ val fair = if (k > 0 && found[k - 1]?.let { abs(it - d) <= 2 } == true) e - 0.05f else e; if (e < SAME && fair < best) { best = fair; found[k] = d } }
            if (found[k] != null) sure++ }
        // Half of the song at least has to be in the video.
        if (heard == 0 || sure < heard * 0.5) return null

        // Equal neighbours are one lap. One that is over within four seconds is a slip of the ear.
        class Run(var from: Int, var to: Int, val d: Int)
        val runs = ArrayList<Run>(); for (k in 0 until n) { val d = found[k] ?: continue; val r = runs.lastOrNull(); if (r != null && abs(r.d - d) <= 3) r.to = k else runs += Run(k, k, d) }
        val least = (4000.0 / song.ms(half)).roundToInt(); val real = runs.filter { it.to - it.from + 1 >= least }.ifEmpty { listOf(runs.maxBy { it.to - it.from }) }
        val laps = ArrayList<Lap>(); var last: Run? = null
        for (r in real) { val l = last; if (l != null && abs(l.d - r.d) <= 3) { l.to = r.to; continue }
            // The very moment of the change lies between the last piece of the one and the first of the other.
            val from = if (l == null) 0L else { val lo = l.to * half; val hi = min(a.size - 1, r.from * half + BLOCK); var cut = hi; var best = Int.MAX_VALUE; var cost = 0; for (i in lo until hi) cost += miss(a, b, i, r.d); for (i in lo..hi) { if (cost < best) { best = cost; cut = i }; if (i < hi) cost += miss(a, b, i, l.d) - miss(a, b, i, r.d) }; song.ms(cut + SIZE / HOP / 2) }
            laps += Lap(from, clip.ms(abs(r.d)) * if (r.d < 0) -1 else 1); last = r }
        return laps }
    private fun miss(a: IntArray, b: IntArray, i: Int, d: Int): Int { val j = i + d; return if (j in b.indices && i in a.indices) Integer.bitCount(a[i] xor b[j]) else 16 }

    /** Where the video is when the song is at [ms]; below zero before it begins. */
    fun place(laps: List<Lap>, ms: Long): Long = ms + (laps.lastOrNull { it.from <= ms } ?: laps.firstOrNull() ?: Lap(0, 0)).shift
    /** Where the next lap begins after [ms], and where the video goes on there. */
    fun next(laps: List<Lap>, ms: Long): Lap? = laps.firstOrNull { it.from > ms }

    /** How fast a player has to go to come back in step: [behind] ms late it hurries a little, early it takes its time; it has no sound that would give that away. Null when only a jump helps. */
    fun pace(behind: Long, speed: Float): Float? = when { abs(behind) > 1200 -> null; abs(behind) < 30 -> speed; else -> speed * (1f + (behind / 1000f * 0.9f).coerceIn(-0.3f, 0.3f)) }
}
