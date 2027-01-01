package app.bbmplay.audio

import app.bbmplay.data.word
import kotlinx.serialization.Serializable
import kotlin.math.*

@Serializable enum class BandType { Peak, LowShelf, HighShelf, LowPass, HighPass }
@Serializable data class EqBand(val type: BandType, val hz: Float, val gain: Float, val q: Float)
@Serializable data class EqCurve(val name: String, val preamp: Float, val bands: List<EqBand>)

/** Everything the studio can change. The defaults leave every sample as it came. */
@Serializable
data class SoundSettings(
    val on: Boolean = true,
    /** The ten sliders, in dB. */
    val sliders: List<Float> = List(10) { 0f },
    /** Bands of the user's own, on top of the sliders. */
    val parametric: List<EqBand> = emptyList(),
    /** The correction measured for a pair of headphones. */
    val headphones: EqCurve? = null,
    val bass: Float = 0f,
    val clarity: Float = 0f,
    /** The soft round tone of a valve amplifier. */
    val warmth: Float = 0f,
    val width: Float = 0f,
    val crossfeed: Float = 0f,
    val room: Float = 0f,
    /** -1 is all left, 1 all right. */
    val balance: Float = 0f,
    val mono: Boolean = false,
    /** Makes room for what the curve lifts, so that the limiter has nothing to do. */
    val headroom: Boolean = false,
    val orbit: Boolean = false,
    val sing: Boolean = false,
    val even: Boolean = true,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val crossfade: Int = 0,
    /** Songs run into each other where they fit best, see [Automix]. */
    val automix: Boolean = false,
    val skipSilence: Boolean = false,
    /** Sends lossless files to the output untouched. */
    val pure: Boolean = false,
    /** And past the phone's mixer, to a USB DAC. */
    val exact: Boolean = false,
) {
    companion object { val HZ = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f) }
    val bands: List<EqBand> get() = buildList {
        sliders.forEachIndexed { i, g -> if (abs(g) > 0.05f) add(EqBand(BandType.Peak, HZ[i], g, 1.41f)) }
        addAll(parametric); headphones?.let { addAll(it.bands) }
        if (bass > 0.01f) add(EqBand(BandType.LowShelf, 95f, bass * 10f, 0.8f))
        if (clarity > 0.01f) { add(EqBand(BandType.Peak, 3200f, clarity * 3.5f, 0.9f)); add(EqBand(BandType.HighShelf, 9000f, clarity * 5f, 0.7f)) }
    }
    val flat: Boolean get() = !on || (bands.isEmpty() && width == 0f && crossfeed == 0f && room == 0f && warmth == 0f && balance == 0f && !mono && !orbit && !sing)
}

/** A second-order filter, after Robert Bristow-Johnson's cookbook. */
class Biquad {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private val z1 = DoubleArray(2); private val z2 = DoubleArray(2)

    fun set(band: EqBand, rate: Int): Biquad {
        val f = min(band.hz.toDouble(), rate * 0.49); val a = 10.0.pow(band.gain / 40.0)
        val w = 2 * PI * f / rate; val c = cos(w); val al = sin(w) / (2 * band.q.coerceAtLeast(0.05f)); val r = 2 * sqrt(a) * al
        val a0: Double
        when (band.type) {
            BandType.Peak -> { a0 = 1 + al / a; b0 = 1 + al * a; b1 = -2 * c; b2 = 1 - al * a; a1 = -2 * c; a2 = 1 - al / a }
            BandType.LowShelf -> { a0 = (a + 1) + (a - 1) * c + r; b0 = a * ((a + 1) - (a - 1) * c + r); b1 = 2 * a * ((a - 1) - (a + 1) * c); b2 = a * ((a + 1) - (a - 1) * c - r); a1 = -2 * ((a - 1) + (a + 1) * c); a2 = (a + 1) + (a - 1) * c - r }
            BandType.HighShelf -> { a0 = (a + 1) - (a - 1) * c + r; b0 = a * ((a + 1) + (a - 1) * c + r); b1 = -2 * a * ((a - 1) + (a + 1) * c); b2 = a * ((a + 1) + (a - 1) * c - r); a1 = 2 * ((a - 1) - (a + 1) * c); a2 = (a + 1) - (a - 1) * c - r }
            BandType.LowPass -> { a0 = 1 + al; b0 = (1 - c) / 2; b1 = 1 - c; b2 = (1 - c) / 2; a1 = -2 * c; a2 = 1 - al }
            BandType.HighPass -> { a0 = 1 + al; b0 = (1 + c) / 2; b1 = -(1 + c); b2 = (1 + c) / 2; a1 = -2 * c; a2 = 1 - al }
        }
        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0
        return this
    }
    fun run(x: Double, ch: Int): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]; z2[ch] = b2 * x - a2 * y
        return y
    }
    fun clear() { z1.fill(0.0); z2.fill(0.0) }
    /** The filter's effect at [hz], in dB: what the curve on the screen shows. */
    fun db(hz: Double, rate: Int): Double {
        val w = 2 * PI * hz / rate; val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = b1 * s1 + b2 * s2; val dr = 1 + a1 * c1 + a2 * c2; val di = a1 * s1 + a2 * s2
        return 10 * log10(((nr * nr + ni * ni) / (dr * dr + di * di)).coerceAtLeast(1e-12))
    }
}

fun SoundSettings.response(points: Int, rate: Int = 48_000): FloatArray {
    val f = bands.map { Biquad().set(it, rate) }
    return FloatArray(points) { i -> val hz = 20.0 * 1000.0.pow(i / (points - 1.0)); f.sumOf { it.db(hz, rate) }.toFloat() }
}

/** How loud a song is as a whole, after the ITU's BS.1770 (gated), so that all can play equally loud. */
class Loudness(rate: Int) {
    private val shelf = Biquad().set(EqBand(BandType.HighShelf, 1500f, 4f, 0.707f), rate); private val high = Biquad().set(EqBand(BandType.HighPass, 38f, 0f, 0.5f), rate)
    private val block = rate * 4 / 10; private var n = 0; private var sum = 0.0
    private val blocks = ArrayList<Double>()
    fun add(l: Double, r: Double) {
        val a = high.run(shelf.run(l, 0), 0); val b = high.run(shelf.run(r, 1), 1)
        sum += a * a + b * b
        if (++n == block) { val p = sum / n; if (lufs(p) > -70) blocks += p; n = 0; sum = 0.0 }
    }
    private fun lufs(p: Double) = -0.691 + 10 * log10(p.coerceAtLeast(1e-12))
    val seconds: Double get() = blocks.size * 0.4
    fun value(): Double? {
        if (blocks.size < 8) return null
        val gate = lufs(blocks.average()) - 10
        return lufs(blocks.filter { lufs(it) > gate }.ifEmpty { blocks }.average())
    }
    fun clear() { blocks.clear(); n = 0; sum = 0.0; shelf.clear(); high.clear() }
}

/** A room out of eight echoes and four diffusers for each ear. */
private class Room(rate: Int) {
    private class Line(size: Int) { val b = DoubleArray(size.coerceAtLeast(1)); var i = 0; var low = 0.0 }
    private val k = rate / 44_100.0
    private val combs = Array(2) { ch -> intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { Line(((it + ch * 23) * k).toInt()) } }
    private val alls = Array(2) { ch -> intArrayOf(556, 441, 341, 225).map { Line(((it + ch * 23) * k).toInt()) } }
    fun run(x: Double, ch: Int): Double {
        var y = 0.0
        for (c in combs[ch]) { val o = c.b[c.i]; c.low = o * 0.72 + c.low * 0.28; c.b[c.i] = x * 0.02 + c.low * 0.86; if (++c.i == c.b.size) c.i = 0; y += o }
        for (a in alls[ch]) { val o = a.b[a.i]; a.b[a.i] = y + o * 0.5; y = o - y * 0.5; if (++a.i == a.b.size) a.i = 0 }
        return y
    }
    fun clear() { (combs + alls).forEach { l -> l.forEach { it.b.fill(0.0); it.low = 0.0 } } }
}

/**
 * The studio's signal path, for one stream of stereo samples between -1 and 1.
 * With flat settings and no levelling nothing is touched, not even by a multiplication.
 */
class Dsp(val rate: Int) {
    private var s = SoundSettings()
    private var filters: Array<Biquad> = emptyArray(); private var pre = 1.0
    private val lowKeep = Biquad().set(EqBand(BandType.LowPass, 160f, 0f, 0.707f), rate)
    private val feedLow = Biquad().set(EqBand(BandType.LowPass, 700f, 0f, 0.6f), rate)
    private val delay = Array(2) { DoubleArray((rate * 0.0003).toInt().coerceAtLeast(1)) }; private var di = 0
    private var room: Room? = null; private var turn = 0.0
    private var limit = 1.0; private var levelNow = 1.0
    @Volatile var level = 1.0
    val loudness = Loudness(rate)

    fun set(next: SoundSettings) {
        if (next == s && filters.isNotEmpty()) return
        val bands = if (next.on) next.bands else emptyList()
        // Filters keep their memory while a slider moves, so nothing clicks.
        filters = Array(bands.size) { i -> (filters.getOrNull(i)?.takeIf { filters.size == bands.size } ?: Biquad()).set(bands[i], rate) }
        val lift = if (next.on && next.headroom) next.response(160, rate).max().coerceAtLeast(0f) else 0f
        pre = if (!next.on) 1.0 else if (next.headroom) 10.0.pow(-lift / 20.0) else 10.0.pow((next.headphones?.preamp ?: 0f) / 20.0)
        if (next.room > 0f && room == null) room = Room(rate)
        hot = if (next.on) next.warmth.toDouble() else 0.0; s = next
    }
    // A valve's bend: a little more on one side of the wave than on the other, which adds mostly the octave above. Quiet sounds keep their level.
    private var hot = 0.0; private val bias = 0.22; private val rest = tanh(bias); private val slope = 1 - rest * rest; private val dc = DoubleArray(2)
    private fun warm(x: Double, ch: Int): Double { val d = 0.6 + 1.6 * hot; val y = (tanh(x * d + bias) - rest) / (d * slope); dc[ch] += (y - dc[ch]) * 0.0005; return x + (y - dc[ch] - x) * min(1.0, hot * 1.4) }
    fun clear() { filters.forEach { it.clear() }; room?.clear(); limit = 1.0; delay.forEach { it.fill(0.0) } }

    fun run(b: FloatArray, frames: Int, meter: Boolean = true) {
        val flat = s.flat && pre == 1.0; val lev = level
        if (meter) for (i in 0 until frames) loudness.add(b[2 * i].toDouble(), b[2 * i + 1].toDouble())
        if (flat && lev == 1.0 && levelNow == 1.0) return
        val wide = 1.0 + s.width * 1.2; val feed = s.crossfeed * 0.45; val rm = room.takeIf { s.on && s.room > 0f }
        for (i in 0 until frames) {
            var l = b[2 * i].toDouble(); var r = b[2 * i + 1].toDouble()
            levelNow += (lev - levelNow) * 0.00006
            l *= levelNow; r *= levelNow
            if (!flat) {
                l *= pre; r *= pre
                for (f in filters) { l = f.run(l, 0); r = f.run(r, 1) }
                if (hot > 0) { l = warm(l, 0); r = warm(r, 1) }
                if (s.sing) { val low = lowKeep.run((l + r) / 2, 0); val side = (l - r) * 0.85; l = side + low; r = -side + low }
                if (s.width != 0f) { val m = (l + r) / 2; val d = (l - r) / 2 * wide; l = m + d; r = m - d }
                if (feed > 0) {
                    val dl = delay[0][di]; val dr = delay[1][di]
                    delay[0][di] = feedLow.run(l, 0); delay[1][di] = feedLow.run(r, 1); if (++di == delay[0].size) di = 0
                    val g = 1 / (1 + feed); l = (l + dr * feed) * g; r = (r + dl * feed) * g
                }
                if (rm != null) { val w = s.room * 1.4; val m = (l + r) / 2; l = l * (1 - s.room * 0.25) + rm.run(m, 0) * w; r = r * (1 - s.room * 0.25) + rm.run(m, 1) * w }
                if (s.mono) { val m = (l + r) / 2; l = m; r = m }
                if (s.balance > 0) l *= 1.0 - s.balance else if (s.balance < 0) r *= 1.0 + s.balance
                if (s.orbit) { turn += 2 * PI / (rate * 9.0); if (turn > 2 * PI) turn -= 2 * PI; val p = sin(turn) * 0.75; val m = (l + r) / 2; l = (l * 0.4 + m * 0.6) * (1 - p) ; r = (r * 0.4 + m * 0.6) * (1 + p) }
            }
            // Turns down in an instant and comes back slowly: loud settings never crackle.
            limit += (1 - limit) * 0.00008
            val top = max(abs(l), abs(r)); if (top * limit > 0.985) limit = 0.985 / top
            b[2 * i] = (l * limit).toFloat(); b[2 * i + 1] = (r * limit).toFloat()
        }
        if (abs(lev - levelNow) < 1e-5) levelNow = lev
    }
}

/** The last moments of what is heard, for the moving pictures. */
/** The shape of the songs as they were heard: one height for each of [N] parts. Nothing is guessed: a part nobody has heard yet has none. */
object Heard {
    const val N = 120
    private val all = object : LinkedHashMap<String, FloatArray>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, FloatArray>?) = size > 60 }
    fun of(id: String): FloatArray = synchronized(all) { all.getOrPut(id) { FloatArray(N) } }
    /** Marks the second before [ms]. */
    fun mark(id: String, ms: Long, whole: Long, v: Float) { if (whole <= 0) return; val a = of(id); val to = (ms * N / whole).toInt().coerceIn(0, N - 1); val from = ((ms - 1000).coerceAtLeast(0) * N / whole).toInt().coerceIn(0, to); for (i in from..to) a[i] = max(a[i], v) }
}
object Meter {
    const val SIZE = 2048
    private val ring = FloatArray(SIZE * 2); @Volatile private var at = 0
    /** How many pictures follow the music; without one there is less to do. */
    val watchers = java.util.concurrent.atomic.AtomicInteger(); private val watched get() = watchers.get() > 0
    @Volatile private var rate = 48_000
    /** How loud it is just now, 0 to 1, and the loudest since [take] was last asked. */
    @Volatile var level = 0f; private set
    @Volatile private var peak = 0f
    fun take(): Float { val p = peak; peak = 0f; return p }
    fun feed(b: FloatArray, frames: Int, r: Int) {
        if (frames > 0) { var s = 0f; var i = 0; var n = 0; while (i < frames) { val x = b[2 * i] + b[2 * i + 1]; s += x * x; n++; i += 8 }; val v = ((10 * log10(s / n / 4 + 1e-9f) + 42) / 36).coerceIn(0f, 1f); level = v; if (v > peak) peak = v }
        if (!watched) return
        rate = r; var p = at
        for (i in 0 until frames) { ring[p] = (b[2 * i] + b[2 * i + 1]) * 0.5f; p = (p + 1) and (ring.size - 1) }
        at = p
    }
    private val re = FloatArray(SIZE); private val im = FloatArray(SIZE)
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
    /** [bars] levels between 0 and 1, low tones first. Only for the screen's thread. */
    fun bars(out: FloatArray) {
        val from = at - SIZE
        for (i in 0 until SIZE) { re[i] = ring[(from + i) and (ring.size - 1)] * window[i]; im[i] = 0f }
        fft(re, im)
        var lo = 1
        for (i in out.indices) {
            val hz = 40.0 * 350.0.pow((i + 1.0) / out.size); val hi = max(lo + 1, (hz * SIZE / rate).toInt().coerceAtMost(SIZE / 2 - 1))
            var m = 0f; for (k in lo until hi) m = max(m, re[k] * re[k] + im[k] * im[k]); lo = hi.coerceAtMost(SIZE / 2 - 2)
            val db = 10 * log10(m / (SIZE * SIZE / 16f) + 1e-9f) + i * 14f / out.size
            out[i] = ((db + 56) / 56).coerceIn(0f, 1f)
        }
    }
    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size; var j = 0
        for (i in 1 until n) { var bit = n shr 1; while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }; j = j or bit; if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val b = im[i]; im[i] = im[j]; im[j] = b } }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len; val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            for (i in 0 until n step len) { var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) { val a = i + k; val b = a + len / 2; val tr = re[b] * cr - im[b] * ci; val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr; im[b] = im[a] - ti; re[a] += tr; im[a] += ti; val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr } }
            len = len shl 1
        }
    }
}

/** Ready-made sounds. */
object Presets {
    val equaliser = linkedMapOf(
        word("Flat") to List(10) { 0f },
        word("Studio") to listOf(1f, 1.5f, 1f, 0f, -0.5f, 0f, 1f, 1.5f, 2f, 2f),
        word("Bass") to listOf(6f, 5.5f, 4f, 2f, 0f, 0f, 0f, 0.5f, 1f, 1f),
        word("Bollywood") to listOf(3f, 3f, 2f, 0f, 1f, 2f, 2.5f, 2.5f, 3f, 2f),
        word("Vocal") to listOf(-3f, -2f, -1f, 1f, 3f, 4f, 3.5f, 2f, 0.5f, -0.5f),
        word("Hip-hop") to listOf(5f, 4.5f, 2f, 1f, -1f, -0.5f, 1f, 0f, 1.5f, 2.5f),
        word("Rock") to listOf(4f, 3f, 1.5f, 0f, -1f, -0.5f, 1f, 2.5f, 3.5f, 3.5f),
        word("Electronic") to listOf(5f, 4f, 1f, -0.5f, -2f, 1f, 0.5f, 1f, 3.5f, 4.5f),
        word("Classical") to listOf(3f, 2.5f, 2f, 1f, -0.5f, -0.5f, 0f, 1.5f, 2.5f, 3f),
        word("Late night") to listOf(-4f, -2f, 0f, 1f, 1.5f, 1.5f, 1f, 0f, -1.5f, -3f),
        word("Laptop") to listOf(0f, 0f, 5f, 4f, 1.5f, 0f, 1f, 2.5f, 2f, 0f),
    )
    data class Remix(val name: String, val about: String, val change: (SoundSettings) -> SoundSettings)
    private fun SoundSettings.plain() = copy(speed = 1f, pitch = 1f, room = 0f, orbit = false, sing = false, width = 0f, bass = 0f, warmth = 0f)
    val remixes = listOf(
        Remix(word("Original"), word("As it was made")) { it.plain() },
        Remix(word("Slowed"), word("Slower and deeper, in a big room")) { it.plain().copy(speed = 0.85f, pitch = 0.88f, room = 0.45f) },
        Remix(word("Nightcore"), word("Fast and bright")) { it.plain().copy(speed = 1.22f, pitch = 1.22f) },
        Remix(word("8D"), word("Circles around your head. For headphones")) { it.plain().copy(orbit = true, room = 0.2f) },
        Remix(word("Sing"), word("Turns the voice down on most songs")) { it.plain().copy(sing = true) },
        Remix(word("Concert"), word("A wide stage and a hall")) { it.plain().copy(room = 0.35f, width = 0.5f, bass = 0.25f) },
        Remix(word("Vinyl"), word("Warm and round, like an old record player")) { it.plain().copy(warmth = 0.7f, bass = 0.2f, width = -0.15f) },
        Remix(word("Club"), word("Heavy low end")) { it.plain().copy(bass = 0.8f, width = 0.25f, room = 0.1f) },
    )
}
