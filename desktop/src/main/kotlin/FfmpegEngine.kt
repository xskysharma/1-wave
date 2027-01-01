package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.data.*
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.*
import javax.sound.sampled.*
import kotlin.math.*

/** Hands a song that is still arriving to FFmpeg, at an address only this computer can reach. */
class LocalServer(private val cache: SongCache) {
    // The oldest address goes, never the one that is being played: FFmpeg comes back to it for every jump inside the file.
    private val songs = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, SongCache.Entry>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, SongCache.Entry>?) = size > 24 })
    private val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 8).apply {
        executor = Executors.newCachedThreadPool { Thread(it, "song").apply { isDaemon = true } }
        createContext("/") { x ->
            val e = songs[x.requestURI.path.trim('/')]
            try {
                if (e == null) { x.sendResponseHeaders(404, -1); return@createContext }
                e.hold()
                try {
                    val size = e.size(); val m = Regex("bytes=(\\d+)-(\\d*)").find(x.requestHeaders.getFirst("Range").orEmpty())
                    val from = m?.groupValues?.get(1)?.toLong() ?: 0; val to = (m?.groupValues?.get(2)?.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
                    x.responseHeaders["Accept-Ranges"] = "bytes"
                    if (from >= size) { x.sendResponseHeaders(416, -1); return@createContext }
                    if (m != null) x.responseHeaders["Content-Range"] = "bytes $from-$to/$size"
                    x.sendResponseHeaders(if (m != null) 206 else 200, to - from + 1)
                    val b = ByteArray(64 * 1024); var at = from
                    /* Closed by hand only when all has gone out: after a break the exchange itself cuts the line, or FFmpeg would wait for the rest for ever. */ val o = x.responseBody; run { while (at <= to) { val n = e.read(at, b, 0, min(b.size.toLong(), to - at + 1).toInt()); if (n < 0) break; o.write(b, 0, n); at += n }; if (at > to) o.close() }
                } finally { e.drop() }
            } catch (_: IOException) {} finally { x.close() }
        }
        start()
    }
    fun address(key: String, s: Stream): Pair<String, SongCache.Entry> { val e = cache.get(key, s.url, s.headers); val id = Integer.toHexString(key.hashCode()) + java.lang.Long.toHexString(System.nanoTime()); songs[id] = e; return "http://127.0.0.1:${http.address.port}/$id" to e }
}

/** Decodes with FFmpeg and mixes on its own: gapless to the sample, and real crossfades. */
class FfmpegEngine(private val ffmpeg: String, private val cache: SongCache, private val key: (Track) -> String, private val open: (Int, Int) -> Output = ::Speakers) : Engine {
    interface Output { val bits: Int; val delayFrames: Int; fun write(b: FloatArray, frames: Int); fun hold(on: Boolean); fun flush(); fun close() }

    private val server by lazy { LocalServer(cache) }
    override var listener: Engine.Listener? = null
    private fun key(p: Playable) = p.stream.key ?: key(p.track)
    private val lock = Object()
    @Volatile private var rate = 48_000
    @Volatile private var out: Output? = null
    @Volatile private var now: Voice? = null; private var after: Voice? = null; private var fading: Voice? = null
    private var wanted: Playable? = null
    @Volatile private var on = false; @Volatile private var alive = true
    @Volatile private var gain = 1f; private var gainNow = 0f
    @Volatile private var sound = SoundSettings()
    private val levels = ConcurrentHashMap<String, Double>()
    override val playing get() = on && now != null
    override val waiting get() = on && now?.let { !it.ready } == true
    override val positionMs get() = now?.let { v -> (v.positionMs - (runCatching { out?.delayFrames }.getOrNull() ?: 0) * 1000L / rate * v.speed).toLong().coerceAtLeast(v.startMs) } ?: broke
    override val durationMs get() = now?.lengthMs ?: 0
    override val bufferedMs get() = now?.let { v -> v.entry?.let { e -> if (e.length > 0 && v.lengthMs > 0) (e.readyFrom((v.positionMs.toDouble() / v.lengthMs * e.length).toLong()).toDouble() / e.length * v.lengthMs).toLong() else 0L } ?: v.lengthMs } ?: 0
    override val format get() = now?.let { v -> listOfNotNull(v.sourceFormat, out?.let { "output %s kHz %d-bit".format((rate / 1000.0).toString().removeSuffix(".0"), it.bits) }).joinToString(" • ") }

    /** One song being decoded. */
    private inner class Voice(val p: Playable, val startMs: Long, val s: SoundSettings) {
        val speed = if (p.track.live) 1f else s.speed
        private val pipe = ArrayBlockingQueue<FloatArray>(96); private val end = FloatArray(0)
        /** So much has to be there before it sounds: little at first, more than a second once it has run dry, or it would stop again at once. */ @Volatile var need = 6
        private var head: FloatArray? = null; private var at = 0
        @Volatile var ready = false; @Volatile var over = false; @Volatile var error: String? = null; @Volatile private var stop = false
        @Volatile var sourceFormat: String? = null; @Volatile var lengthMs = p.track.seconds * 1000L; var entry: SongCache.Entry? = null
        @Volatile private var frames = 0L; @Volatile private var proc: Process? = null
        val dsp = Dsp(rate).apply { set(s); level = gainFor(p.track, s) }
        fun set(n: SoundSettings) { dsp.set(n); dsp.level = gainFor(p.track, n) }
        var measured = false
        /** It is the line that failed, and neither the song nor a clear no from its server. */
        val line get() = !p.stream.local && entry?.error !is HttpError && (entry?.error != null || positionMs > startMs)
        /** The line broke before the song was over. */
        val cut get() = error != null || (entry?.error != null && entry?.complete == false) ||
            (!s.skipSilence && p.track.interrupted(positionMs, lengthMs))
        /** Enough has arrived to go on without another stop. */
        fun hasMore() = pipe.size >= need || over || !worker.isAlive
        val positionMs get() = startMs + (frames * 1000.0 / rate * speed).toLong()

        private val worker = Thread({ decode() }, "decoder").apply { isDaemon = true; start() }
        private fun decode() {
            try {
                val url = p.stream.url
                val input = if (p.stream.local || p.stream.hls || p.track.live) url else server.address(key(p), p.stream).let { entry = it.second; it.first }
                val a = mutableListOf(ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "info")
                if (startMs > 0) a += listOf("-ss", "%d.%03d".format(java.util.Locale.ROOT, startMs / 1000, startMs % 1000))
                if (p.track.live) a += listOf("-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5", "-user_agent", Net.APP)
                a += listOf("-i", input, "-vn", "-sn", "-map", "0:a:0")
                val f = mutableListOf<String>()
                if (s.skipSilence && !p.track.live) f += "silenceremove=start_periods=1:start_threshold=-55dB:start_silence=0.15:stop_periods=-1:stop_duration=1.6:stop_threshold=-55dB"
                if (!p.track.live && (s.speed != 1f || s.pitch != 1f)) {
                    f += "aresample=$rate"; if (s.pitch != 1f) f += listOf("asetrate=${(rate * s.pitch).roundToInt()}", "aresample=$rate")
                    var t = s.speed / s.pitch; require(t.isFinite() && t > 0f) { "Invalid playback speed" }; while (t < 0.5f) { f += "atempo=0.5"; t /= 0.5f }; if (abs(t - 1f) > 0.002f) f += "atempo=%.4f".format(java.util.Locale.ROOT, t)
                }
                if (f.isNotEmpty()) a += listOf("-af", f.joinToString(","))
                a += listOf("-ac", "2", "-ar", "$rate", "-f", "f32le", "-")
                val pr = ProcessBuilder(a).apply { if (input == url && !p.stream.local) Net.proxy?.takeIf { !it.socks }?.let { x -> environment()["http_proxy"] = x.full } }.start(); proc = pr; if (stop) { pr.destroyForcibly(); return }
                Thread({ pr.errorStream.bufferedReader().forEachLine { l -> note(l) } }, "ffmpeg-says").apply { isDaemon = true; start() }
                val i = pr.inputStream; val raw = ByteArray(2048 * 8); var any = false
                while (!stop) {
                    val n = fill(i, raw); if (n <= 0) break
                    val b = FloatArray(n / 4); java.nio.ByteBuffer.wrap(raw, 0, n).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(b)
                    any = true; pipe.put(b); if (pipe.size >= need) ready = true
                }
                // Pulled to the very end there is nothing left to read, and nothing wrong.
                if (any && !stop && pr.waitFor() != 0 && !stop) error = "The decoder stopped before the end"
                if (!any && !stop && (startMs == 0L || lengthMs - startMs > 1500 || entry?.error != null)) error = entry?.error?.let { if (it is HttpError) "YouTube stopped sending this song" else it.message } ?: "This sound can't be read"
            } catch (_: InterruptedException) {} catch (e: Throwable) { if (!stop) error = e.message ?: "This song can't be played" }
            if (!stop) runCatching { pipe.put(end) }; ready = true
        }
        private fun fill(i: InputStream, b: ByteArray): Int { var n = 0; while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) break; n += k }; return n - n % 8 }
        private fun note(l: String) {
            if ("Duration:" in l) Regex("Duration: (\\d+):(\\d+):([\\d.]+)").find(l)?.let { m -> val (h, mi, se) = m.destructured; val d = ((h.toInt() * 3600 + mi.toInt() * 60) * 1000L + (se.toDouble() * 1000).toLong()); if (d > 0) lengthMs = d }
            if (sourceFormat == null && "Audio:" in l && "Stream #0" in l) {
                val c = l.substringAfter("Audio: "); val hz = Regex("(\\d+) Hz").find(c)?.groupValues?.get(1)?.toInt()
                val bits = when { "(24 bit)" in c -> "24-bit"; Regex("\\b(s16|s16p)\\b").containsMatchIn(c) && c.startsWith("flac") -> "16-bit"; else -> null }
                sourceFormat = listOfNotNull(c.substringBefore(' ').substringBefore(',').uppercase().replace("PCM_", "PCM ").replace("MP3FLOAT", "MP3"), hz?.let { "${it / 1000.0} kHz".replace(".0 ", " ") }, bits).joinToString(" ")
            }
        }
        /** Mixes up to [n] frames into [o]; returns how many there were. */
        fun take(o: FloatArray, from: Int, n: Int, g0: Float, g1: Float): Int {
            var done = 0
            while (done < n) {
                var h = head
                if (h == null) { h = pipe.poll() ?: break; if (h === end) { over = true; break }; dsp.run(h, h.size / 2); head = h; at = 0 }
                val k = min(n - done, h.size / 2 - at)
                if (g0 == 1f && g1 == 1f) for (i in 0 until k * 2) o[(from + done) * 2 + i] += h[at * 2 + i]
                else for (i in 0 until k) { val g = g0 + (g1 - g0) * (done + i) / n; o[(from + done + i) * 2] += h[(at + i) * 2] * g; o[(from + done + i) * 2 + 1] += h[(at + i) * 2 + 1] * g }
                done += k; at += k; frames += k; if (at == h.size / 2) head = null
            }
            return done
        }
        fun close() { stop = true; ready = true; proc?.destroyForcibly(); worker.interrupt(); pipe.clear()
            if (!measured && dsp.loudness.seconds > 45) { measured = true; dsp.loudness.value()?.let { listener?.measured(p.track, it) } } }
    }
    /** All songs at the same loudness; never louder than the limiter can carry with grace. */
    private fun gainFor(t: Track, s: SoundSettings): Double = if (!s.on || !s.even || s.pure && t.lossless) 1.0 else levels[t.id]?.let { 10.0.pow(((-14.0 - it).coerceIn(-14.0, 5.0)) / 20) } ?: 1.0

    /** One bad moment must not silence the app for good: without this thread nothing sounds any more. */
    private fun mixing() { while (alive) try { mix() } catch (e: Throwable) { e.printStackTrace(); val v = now; runCatching { synchronized(lock) { if (now != null) { broke = now!!.positionMs; now?.close(); now = null; on = false } } }; v?.let { listener?.failed(it.p.track, "This sound can't be played") }; Thread.sleep(100) } }
    private val mixer = Thread({ mixing() }, "mixer").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
    private fun mix() {
        val n = 960; val b = FloatArray(n * 2)
        while (alive) {
            // The player hears it when the sound begins or runs dry: nobody else would tell it that the waiting is over. A gap of a blink is not worth a word.
            if (!waiting) { dry = 0L; if (said) { said = false; listener?.changed() } } else { val t = System.nanoTime(); if (dry == 0L) dry = t; if (!said && t - dry > 250_000_000) { said = true; listener?.changed() } }
            var serial = 0L; var tell: (() -> Unit)? = null; var o: Output? = null; var ask: Triple<Voice, Int, Int>? = null
            synchronized(lock) {
                serial = loadSerial
                val v = now
                if (v == null || (!on && gainNow == 0f) || !v.ready) { if (v == null || !on) withOutput { it.hold(true) }; lock.wait(if (v != null && on) 8 else 200); return@synchronized }
                if (v.error != null && v.positionMs <= v.startMs) { val p = v.p; val m = v.error!!; broke = v.startMs; now = null; on = false; val line = v.line; v.close(); tell = { if (line) listener?.broke(p.track, m) else listener?.failed(p.track, m) }; return@synchronized }
                b.fill(0f)
                val fade = if (v.p.track.live) 0L else sound.crossfade * 1000L; val mix = after?.p?.mix?.takeIf { Automix.allowed(sound) && !v.p.track.live }; val left = v.p.track.expectedEnd(v.lengthMs) - v.positionMs; val f = fading; val a = after
                var g = 1f; val loud = on // the last piece of the last song keeps its level
                if (f != null) {
                    val total = max(1f, fadeMs * rate / 1000f); val x0 = (fadeAt / total).coerceIn(0f, 1f); fadeAt += n; val x1 = (fadeAt / total).coerceIn(0f, 1f)
                    f.take(b, 0, n, cos(x0 * PI / 2).toFloat(), cos(x1 * PI / 2).toFloat()); v.take(b, 0, n, sin(x0 * PI / 2).toFloat(), sin(x1 * PI / 2).toFloat())
                    if (x1 >= 1f || f.over) { f.close(); fading = null }
                    g = 1f
                } else if (on && a != null && a.ready && a.error == null && (if (mix != null) left > 0 && v.positionMs >= mix.outMs else fade > 0 && v.lengthMs > fade * 3 && left in 1..fade)) {
                    fadeMs = mix?.fadeMs ?: fade
                    fading = v; now = a; after = null; wanted = null; fadeAt = 0f; tell = { listener?.advanced() }; return@synchronized
                } else {
                    var got = v.take(b, 0, n, 1f, 1f)
                    if (v.over) {
                        val measuredEnd = v
                        if (v.cut || v.p.track.live) { broke = v.positionMs; val line = v.line; val short = v.error == null && v.entry?.error == null && !v.p.track.live; now = null; on = false; v.close(); tell = { val m = v.error ?: v.entry?.error?.message ?: "The connection broke off"; if (short) listener?.ended() else if (line) listener?.broke(v.p.track, m) else listener?.failed(v.p.track, m) } }
                        else if (a != null && a.error == null) { got += a.take(b, got, n - got, 1f, 1f); now = a; after = null; wanted = null; measuredEnd.close(); tell = { listener?.advanced() } }
                        else { broke = v.positionMs; now = null; on = false; v.close(); after?.close(); after = null; tell = { listener?.ended() } }
                    } else if (got == 0) { v.ready = false; v.need = 30; if (!v.over) { lock.wait(5); v.ready = v.hasMore() }; return@synchronized }
                }
                val to = if (loud) gain * g else 0f; val g0 = gainNow; val step = 1f / 12f; gainNow = if (to > g0) min(to, g0 + step) else max(to, g0 - step)
                if (g0 != 1f || gainNow != 1f) for (i in 0 until n) { val x = g0 + (gainNow - g0) * i / n; b[2 * i] *= x; b[2 * i + 1] *= x }
                o = out; if (o == null) ask = Triple(v, rate, if (sound.pure && v.p.track.lossless) 24 else 16)
            }
            ask?.let { (v, r, bits) -> o = opened(v, r, bits) }
            // Unplugged: the next round opens whatever the computer plays through now.
            o?.let { x -> try { x.hold(false); Meter.feed(b, n, rate); x.write(b, n) } catch (_: Exception) { synchronized(lock) { if (out === x) out = null }; runCatching { x.close() }; Thread.sleep(200) } }
            if (serial == loadSerial) tell?.invoke()
        }
    }
    /** Opening the speakers can take a moment: outside the lock, so that the window never waits for it. */
    private fun opened(v: Voice, r: Int, bits: Int): Output? {
        val attempt = runCatching { open(r, bits) }
        val device = attempt.getOrNull()
        // A slow device change can finish after a seek, track change, or release.
        val accepted = synchronized(lock) {
            if (!alive || now !== v || rate != r || out != null) false
            else {
                if (device == null && r != 48_000) {
                    // The device doesn't take this rate: the nearest one below it, and in the end the one that all take.
                    refused += r; rate = lower(r)
                    val at = v.positionMs; v.close(); now = voice(v.p, at)
                    after?.close(); after = null
                    lock.notifyAll()
                } else if (device == null) {
                    refused.clear() // there was no device at all: the next one may do more
                    broke = v.positionMs
                    now = null
                    on = false
                    v.close()
                } else out = device
                true
            }
        }
        if (!accepted) {
            runCatching { device?.close() }
            return null
        }
        if (device == null && r == 48_000) listener?.failed(v.p.track, "No sound device: " + attempt.exceptionOrNull()?.message)
        return device
    }

    // Caller holds lock. A removed USB or Bluetooth device can fail even on stop or flush.
    private inline fun withOutput(action: (Output) -> Unit) {
        val active = out ?: return
        try { action(active) } catch (_: Exception) { discardOutput() }
    }
    private fun discardOutput() {
        val active = out ?: return
        out = null
        runCatching { active.close() }
    }
    private var fadeAt = 0f; private var fadeMs = 0L; /** Whether the player was told that the song is still on its way. */ @Volatile private var said = false; private var dry = 0L
    private fun voice(p: Playable, ms: Long) = Voice(p, ms, sound)
    override fun load(p: Playable?, startMs: Long, play: Boolean) = synchronized(lock) {
        loadSerial++
        // The next song has been decoding since the last one began: when it is chosen by hand it is simply let in.
        val waiting = after?.takeIf { a -> p != null && startMs == 0L && a.p.track.id == p.track.id && a.p.stream == p.stream && a.error == null }; if (waiting != null) after = null
        now?.close(); after?.close(); fading?.close(); after = null; fading = null; wanted = null; broke = 0L; gainNow = 0f; withOutput { it.flush() }
        // Lossless files leave at their own rate when nothing else is asked for.
        val r = rateFor(p)
        val same = r == rate && sound.pure == wasPure; if (!same || out == null) { discardOutput(); rate = r; wasPure = sound.pure }
        now = waiting?.takeIf { same } ?: run { waiting?.close(); p?.let { voice(it, startMs) } }; on = play && p != null; said = true; lock.notifyAll()
    }
    @Volatile private var loadSerial = 0L
    private var wasPure = false; /** Where the song stood when it failed. */ @Volatile private var broke = 0L
    private fun probe(p: Playable): Int? = if (!p.stream.local) null else runCatching { val pr = ProcessBuilder(ffmpeg, "-hide_banner", "-nostdin", "-i", p.stream.url).redirectErrorStream(true).start(); /* The window waits for this: a drive that sleeps must not freeze it. */ pr.onExit().orTimeout(1500, TimeUnit.MILLISECONDS).whenComplete { _, late -> if (late != null) pr.destroyForcibly() }; Regex("Audio:.*?(\\d+) Hz").find(pr.inputStream.bufferedReader().readText())?.groupValues?.get(1)?.toInt() }.getOrNull()
    /** Rates that the sound device has turned down. */
    private val refused = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
    private fun lower(r: Int) = if (r > 48_000) r / 2 else 48_000
    /** The rate at which this song leaves: its own when lossless files are left untouched. */
    private fun rateFor(p: Playable?): Int {
        val own = if (sound.pure && p?.track?.lossless == true) p.track.quality?.let { q -> Regex("([\\d.]+) kHz").find(q)?.groupValues?.get(1)?.toDoubleOrNull()?.times(1000)?.roundToInt() } ?: probe(p) ?: 48_000 else 48_000
        var r = own.takeIf { it in 8_000..384_000 } ?: 48_000; while (r != 48_000 && r in refused) r = lower(r); return r
    }
    override fun next(p: Playable?) = synchronized(lock) { after?.close(); wanted = p
        // Untouched means at its own rate: a song with another one waits until this has ended, and the device is opened anew for it.
        after = p?.takeIf { !sound.pure || sound.crossfade > 0 || it.mix != null || rateFor(it) == rate }?.let { voice(it, it.mix?.inMs ?: 0) } }
    override fun whole(p: Playable): Decoded? { val u = p.stream.url; val f = if (p.stream.local) File(u) else if (p.stream.hls || p.track.live) null else cache.finished(key(p)); return f?.takeIf { it.isFile }?.let { x -> Decoded({ a, _ -> ProcessBuilder(listOf(ffmpeg) + a).start() }, { null }, x.path) } }
    override fun play() { synchronized(lock) { if (now != null) on = true; lock.notifyAll() }; listener?.changed() }
    override fun pause() { synchronized(lock) { on = false; if (now?.ready == false) gainNow = 0f; lock.notifyAll() }; listener?.changed() }
    override fun seek(ms: Long) = synchronized(lock) { val v = now ?: return@synchronized; fading?.close(); fading = null; if (v.p.track.live) return@synchronized; v.close(); gainNow = 0f; withOutput { it.flush() }; now = voice(v.p, ms); said = true; lock.notifyAll() }
    override fun volume(v: Float) { gain = v.coerceIn(0f, 1f).let { it * it } }
    override fun sound(s: SoundSettings) = synchronized(lock) {
        val old = sound; sound = s; val v = now ?: return@synchronized
        val redo = old.speed != s.speed || old.pitch != s.pitch || old.skipSilence != s.skipSilence
        // Only another speed or pitch needs new decoding. Everything else is done on the last step to the speakers: a dial is heard at once and the music never stops for it.
        if (redo && !v.p.track.live) { val ms = positionMs; v.close(); withOutput { it.flush() }; now = voice(v.p, ms); after?.close(); after = wanted?.let { voice(it, it.mix?.takeIf { Automix.allowed(s) }?.inMs ?: 0) }; lock.notifyAll() }
        else for (x in listOfNotNull(v, after, fading)) x.set(s)
    }
    override fun level(track: Track, lufs: Double?) { if (lufs != null) levels[track.id] = lufs }
    override fun release() { alive = false; synchronized(lock) { now?.close(); after?.close(); fading?.close(); discardOutput(); lock.notifyAll() } }
}

/** The computer's own output, through Java's sound system. */
class Speakers(private val rate: Int, bits: Int) : FfmpegEngine.Output {
    private val line: SourceDataLine; override val bits: Int
    init {
        fun of(b: Int) = AudioFormat(rate.toFloat(), b, 2, true, false)
        var l: SourceDataLine? = null; var got = 16
        for (b in listOf(bits, 16).distinct()) { l = runCatching { AudioSystem.getSourceDataLine(of(b)).apply { open(of(b), rate / 6 * 2 * b / 8) } }.getOrNull(); if (l != null) { got = b; break } }
        line = l ?: throw IOException("none found"); this.bits = got
    }
    override val delayFrames get() = (line.bufferSize - line.available()) / line.format.frameSize
    private var buf = ByteArray(0); private val rnd = java.util.SplittableRandom()
    override fun write(b: FloatArray, frames: Int) {
        val w = bits / 8; if (buf.size != frames * 2 * w) buf = ByteArray(frames * 2 * w)
        for (i in 0 until frames * 2) {
            if (w == 3) { val x = (b[i] * 8388608.0).roundToInt().coerceIn(-8388608, 8388607); buf[i * 3] = x.toByte(); buf[i * 3 + 1] = (x shr 8).toByte(); buf[i * 3 + 2] = (x shr 16).toByte() }
            else { val f = b[i] * 32768.0; val r = Math.rint(f); val x = (if (f == r) r else Math.rint(f + rnd.nextDouble() - rnd.nextDouble())).toInt().coerceIn(-32768, 32767); buf[i * 2] = x.toByte(); buf[i * 2 + 1] = (x shr 8).toByte() }
        }
        if (line.write(buf, 0, buf.size) > 0) dead = 0 else if (++dead > 5) throw IOException("The sound device has gone")
    }
    private var dead = 0
    override fun hold(on: Boolean) { if (on == line.isRunning) if (on) line.stop() else line.start() }
    override fun flush() { line.flush() }
    override fun close() { try { line.stop(); line.flush() } finally { line.close() } }
}
