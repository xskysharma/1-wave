package app.bbmplay.audio

import app.bbmplay.data.tr
import app.bbmplay.data.Track
import java.io.IOException
import kotlin.math.*

/** How one song goes over into the next: this one is left at [outMs], the next comes in at [inMs], and both are heard for [fadeMs]. */
data class Mix(val outMs: Long, val inMs: Long, val fadeMs: Long, val beat: Boolean = false)

/** Listens to the end of a song and the beginning of the next before they meet, and finds the place where they join best.
 *  Silence is left out, a song that fades away by itself is not faded twice, and two songs of one pace are laid beat upon beat.
 *  Nothing is stretched or shifted in pitch: songs whose pace doesn't match get a short, plain transition instead. */
object Automix {
    /** Music as one row of numbers. */
    class Pcm(val data: FloatArray, val rate: Int)
    /** [from] and [to]: where sound begins and ends; [sinks]: where the song starts to fade away by itself, or null. [beats] in ms, empty when there is no clear pace. */
    class Edge(val from: Long, val to: Long, val sinks: Long?, val beatMs: Double, val beats: List<Long>)
    private const val HEAD = 24_000L; private const val TAIL = 32_000L; private const val HOP = 10
    private val kept = object : LinkedHashMap<String, Edge>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Edge>?) = size > 60 }

    /** Songs that belong together on a record are left as the record has them. */
    fun together(a: Track, b: Track) = a.album != null && b.album != null && (a.album.id != null && a.album.id == b.album.id || a.album.name.isNotBlank() && a.album.name == b.album.name && a.artist == b.artist)
    fun fits(t: Track) = !t.live && (t.seconds == 0 || t.seconds in 60..1200)
    fun allowed(s: SoundSettings) = s.automix && !s.skipSilence && s.speed == 1f && s.pitch == 1f

    /** Null when the two can't be joined well. Reads and counts: never on the screen's thread. */
    fun plan(a: Track, b: Track, one: Decoded, two: Decoded): Mix? { val la = one.facts.ms; val lb = two.facts.ms; if (la < 60_000 || lb < 60_000) return null
        val end = synchronized(kept) { kept["end:${a.id}:$la"] } ?: edge(read(one, la - TAIL, TAIL + 500), la - TAIL).also { synchronized(kept) { kept["end:${a.id}:$la"] = it } }
        val start = synchronized(kept) { kept["start:${b.id}:$lb"] } ?: edge(read(two, 0, HEAD), 0).also { synchronized(kept) { kept["start:${b.id}:$lb"] = it } }
        return join(end, start, la) }

    internal fun join(a: Edge, b: Edge, length: Long): Mix? {
        // A long silence at an edge can be hidden music or part of the work.
        if (a.to <= length - TAIL + 4000 || b.from > 12_000) return null
        val into = (b.from - 30).coerceAtLeast(0)
        val near = a.beatMs > 0 && b.beatMs > 0 && abs(a.beatMs / b.beatMs - 1) < 0.012
        if (near && a.sinks == null) { val fade = (a.beatMs * 8).toLong().coerceIn(3000, 7000); val target = a.to - fade
            // The next song's first beat falls on one of this song's.
            val first = b.beats.firstOrNull { it >= into } ; if (first != null) a.beats.filter { it - (first - into) <= target + a.beatMs / 2 && it - (first - into) > length - TAIL }.minByOrNull { abs(it - (first - into) - target) }?.let { k ->
                val out = k - (first - into); return Mix(out, into, min(fade, a.to - out).coerceAtLeast(1500), true) } }
        val fade = if (a.sinks != null) (a.to - a.sinks).coerceIn(2000, 8000) else 2500
        return Mix((a.to - fade).coerceAtLeast(length - TAIL), into, fade) }

    /** [ms] of the song from [from] on, both sides together and at a low rate: enough for loudness and beats. */
    fun read(d: Decoded, from: Long, ms: Long): Pcm { val f = d.facts; val step = max(1, (f.rate / 11025.0).roundToInt()); val w = f.bits / 8; val frame = w * 2; val n = (ms * f.rate / 1000 / step).toInt(); val out = FloatArray(n); var got = 0
        d.open(44 + max(0, from) * f.rate / 1000 * frame).use { s -> val b = ByteArray(step * frame * 512); while (got < n) { var k = 0; while (k < b.size) { val r = s.read(b, k, b.size - k); if (r < 0) break; k += r }; val whole = k / (step * frame); if (whole == 0) break
            for (i in 0 until min(whole, n - got)) { var sum = 0f; var at = i * step * frame; repeat(step * 2) { sum += if (w == 3) (((b[at + 2].toInt() shl 16) or ((b[at + 1].toInt() and 255) shl 8) or (b[at].toInt() and 255)) / 8388608f) else ((b[at + 1].toInt() shl 8) or (b[at].toInt() and 255)) / 32768f; at += w }; out[got + i] = sum / (step * 2) }
            got += min(whole, n - got); if (k < b.size) break } }
        if (got < f.rate / step) throw IOException(tr("Nothing to listen to")); return Pcm(if (got == n) out else out.copyOf(got), f.rate / step) }

    internal fun edge(p: Pcm, offset: Long): Edge { val hop = p.rate * HOP / 1000.0; val n = (p.data.size / hop).toInt(); val level = FloatArray(n); val rise = FloatArray(n)
        // Three parts of the sound, deep, middle and high: a beat is where they grow together.
        var low = 0f; var mid = 0f; val c1 = (1 - exp(-2 * PI * 180 / p.rate)).toFloat(); val c2 = (1 - exp(-2 * PI * 1800 / p.rate)).toFloat(); val was = FloatArray(3) { -9f }
        for (i in 0 until n) { val e = FloatArray(3); var all = 0f; val a = (i * hop).toInt(); val b = min(p.data.size, ((i + 1) * hop).toInt()); for (k in a until b) { val x = p.data[k]; low += c1 * (x - low); mid += c2 * (x - mid); val m = mid - low; val h = x - mid; e[0] += low * low; e[1] += m * m; e[2] += h * h; all += x * x }
            level[i] = 10 * log10(all / max(1, b - a) + 1e-9f); for (j in 0..2) { val v = ln(e[j] / max(1, b - a) + 1e-6f); if (i > 0) rise[i] += max(0f, v - was[j]) * (if (j == 0) 1.4f else 1f); was[j] = v } }
        val body = level.sorted().let { it[(it.size * 0.7).toInt()] }; val floor = max(-58f, body - 38f)
        // One click is not yet music: the sound has to stay for a moment.
        fun sounds(i: Int) = level[i] > floor && (i until min(n, i + 6)).count { level[it] > floor } >= min(4, n - i)
        val from = (0 until n).firstOrNull(::sounds) ?: 0; val to = ((n - 1) downTo 0).firstOrNull { level[it] > floor } ?: (n - 1)
        // Loudness by the second, from the end back: does it climb without a break?
        fun loud(i: Int): Float { val a = max(from, i - 50); val b = min(to, i + 50); if (b <= a) return level[i.coerceIn(0, n - 1)]; var s = 0.0; for (k in a..b) s += 10.0.pow(level[k] / 10.0); return (10 * log10(s / (b - a + 1) + 1e-9)).toFloat() }
        var sinks: Long? = null; if (loud(to - 30) < body - 12) { var i = to - 30; while (i > from + 60 && loud(i) < body - 3.5f) i -= 10; val t = (to - i) * HOP; if (t in 1500..16_000) sinks = offset + i * HOP }
        val (beat, beats) = pace(rise, from, to); return Edge(offset + from * HOP, offset + (to + 1) * HOP, sinks, beat, beats.map { offset + it }) }

    /** The length of a beat and where the beats fall; nothing when the pace is not clear. */
    private fun pace(raw: FloatArray, from: Int, to: Int): Pair<Double, List<Long>> { val n = to - from; if (n < 800) return 0.0 to emptyList(); val r = FloatArray(n) { raw[from + it] }; val win = 40; var sum = 0.0; val mean = FloatArray(n)
        for (i in 0 until n) { sum += r[i]; if (i >= win) sum -= r[i - win]; mean[i] = (sum / min(i + 1, win)).toFloat() }; val x = FloatArray(n) { max(0f, r[it] - mean[it]) }
        fun like(lag: Double): Double { var s = 0.0; val k = floor(lag).toInt(); val f = lag - k; for (i in 0 until n - k - 1) s += x[i] * (x[i + k] * (1 - f) + x[i + k + 1] * f); return s / (n - k) }
        val zero = like(0.0); if (sqrt(zero) < 0.05) return 0.0 to emptyList()
        // 78 to 156 beats a minute; twice and four times the length must agree, which half and wrong lengths don't.
        fun score(l: Double) = like(l) + 0.6 * like(2 * l) + 0.6 * like(4 * l)
        var best = 0.0; var top = 0.0; var all = 0.0; var count = 0; var l = 38.4; while (l <= 77) { val s = score(l); all += s; count++; if (s > top) { top = s; best = l }; l += 0.25 }
        if (top < all / count * 1.7 || top < zero * 0.45) return 0.0 to emptyList()
        // Finer, over many beats at once, and then the place of the first one.
        var fine = best; var sure = -1.0; var d = -0.5; while (d <= 0.5) { val s = like((best + d) * 8) + like((best + d) * 4); if (s > sure) { sure = s; fine = best + d }; d += 0.02 }
        var phase = 0.0; var most = -1.0; var p = 0.0; while (p < fine) { var s = 0.0; var i = p; while (i < n - 1) { val k = i.toInt(); s += max(x[k], x[k + 1]) + 0.5 * x[min(n - 1, k + 2)]; i += fine }; if (s > most) { most = s; phase = p }; p += 0.5 }
        val beats = ArrayList<Long>(); var i = phase; while (i < n) { beats += ((from + i) * HOP).roundToLong(); i += fine }; return fine * HOP to beats }
}
