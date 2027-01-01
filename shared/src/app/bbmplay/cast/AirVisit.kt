package app.bbmplay.cast

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bbmplay.Platform
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors

/** What can be asked for on the device itself. */
enum class Touch { Play, Pause, Toggle, Next, Previous }

/** One visit to one device, of whatever kind: what [Cast] needs from it to be an engine. */
internal interface Visit {
    val device: CastDevice
    /** Its volume, and whether it can't be changed from here. */
    var loud: Float?; val stuck: Boolean
    val playing: Boolean; val waiting: Boolean; val durationMs: Long; val positionMs: Long
    suspend fun begin()
    /** [end]: it falls silent. Otherwise what is there may play on. */
    fun bye(end: Boolean)
    fun load(p: Playable?, ms: Long, play: Boolean); fun next(p: Playable?); fun play(); fun pause(); fun seek(ms: Long)
    /** The speed has changed. */
    fun pace()
    fun turnTo(x: Float)
}

/**
 * One visit to an AirPlay speaker. Unlike a Cast device it fetches nothing and knows no songs: it gets one long sound, in the time
 * it takes to hear it. So the songs are decoded here, one is joined to the next without a gap, and everything that the player wants
 * to know, this device works out from what it has sent and when.
 *
 * What is called from outside is called on the screen's thread; the sound is sent on one of its own.
 */
internal class AirVisit(override val device: CastDevice, private val house: House) : Visit {
    interface House { val scope: CoroutineScope; val platform: Platform; val cache: SongCache; val key: (Track) -> String; val art: (Track) -> String?; val listener: Engine.Listener?; val speed: Float
        /** A touch on the speaker itself. */ fun touched(v: Visit, what: Touch)
        fun lost(v: Visit, yes: Boolean); /** The speaker was taken by somebody else, or can't be found again: [why] is for the listener. */ fun left(v: Visit, why: String?) }

    override var loud by mutableStateOf<Float?>(null); override val stuck get() = false
    private val scope get() = house.scope; private val lock = Object(); private val pen = Executors.newSingleThreadScheduledExecutor { Thread(it, "air-out").apply { isDaemon = true } }
    @Volatile private var over = false; @Volatile private var line: AirLine? = null; @Volatile private var sound: AirSound? = null
    private val store = lazy { Larder(java.net.InetAddress.getByName("127.0.0.1")) }; private val feed by store; private var again: Job? = null

    // ---- the line
    private fun open() { var mine: AirLine? = null; val l = AirLine(device, ::hear) { well -> scope.launch { if (!over && mine != null && line === mine) dropped(well) } }; mine = l
        val s = try { AirSound(l).also { try { it.open() } catch (e: Exception) { it.close(); throw e } } } catch (e: Exception) { l.close(); throw e }
        synchronized(lock) { if (over || l.dead) { s.close(); l.close(); throw IOException("Too late") }; line = l; sound = s; dirty = false; sounding = false; lock.notifyAll() } }
    override suspend fun begin() { withContext(Dispatchers.IO) { open() }; loud = line?.volume
        pen.scheduleWithFixedDelay({ runCatching { line?.alive() } }, 2, 2, java.util.concurrent.TimeUnit.SECONDS)
        Thread({ run() }, "air-mixer").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() } }
    /** Hung up in good order it was: somebody else plays there now, and isn't driven out again. Otherwise the Wi-Fi went, and it is looked for. */
    private fun dropped(well: Boolean) { val at = positionMs
        synchronized(lock) { sound?.close(); sound = null; line = null; restart(at) }
        if (well) { synchronized(lock) { on = false }; house.left(this, null); return }
        house.lost(this, true); tell(); again?.cancel()
        again = scope.launch { val until = System.nanoTime() + 45_000_000_000L; delay(500)
            while (System.nanoTime() < until) { try { withContext(Dispatchers.IO) { open() }; loud?.let(::turnTo); house.lost(this@AirVisit, false); tell(); return@launch } catch (e: CancellationException) { throw e } catch (_: Exception) {}; delay(2000) }
            if (!over) house.left(this@AirVisit, "The connection to ${device.name} was lost") } }
    /** The four letters that AirPlay has for each key, and the volume when somebody turns it over there. */
    private fun hear(x: Map<*, *>) { if (x["type"] != "sendMediaRemoteCommand") return; val what = x["value"]
        if (what == "dvlc") { val v = ((x["volume"] ?: (x["params"] as? Map<*, *>)?.get("volume")) as? Number)?.toFloat()?.takeIf { it in 0f..1f } ?: return; scope.launch { if (!over && System.nanoTime() - turned > 1_500_000_000L) loud = v }; return }
        val t = when (what) { "play" -> Touch.Play; "paus" -> Touch.Pause; "plps" -> Touch.Toggle; "nitm" -> Touch.Next; "pitm" -> Touch.Previous; else -> return }
        scope.launch { if (!over) house.touched(this@AirVisit, t) } }
    /** When the volume was last changed from here: the speaker repeats it, a little late. */
    private var turned = 0L
    private fun post(f: (AirLine) -> Unit) { try { pen.execute { line?.let { runCatching { f(it) } } } } catch (_: java.util.concurrent.RejectedExecutionException) {} }
    override fun bye(end: Boolean) { val s: AirSound?; val l: AirLine?; synchronized(lock) { if (over) return; over = true; now?.close(); after?.close(); s = sound; l = line; lock.notifyAll() }; again?.cancel()
        // Said on its own thread, after what was said before.
        pen.execute { runCatching { l?.close() }; s?.close(); if (store.isInitialized()) feed.close() }; pen.shutdown() }
    override fun turnTo(x: Float) { turned = System.nanoTime(); post { it.turnTo(x) } }

    // ---- one song, decoded
    private inner class Voice(val p: Playable, from: Long) {
        val live = p.track.live; private val pace = if (live) 1f else house.speed; private val start = if (live) 0L else from
        private val pipe = ArrayBlockingQueue<ByteArray>(64); private var head: ByteArray? = null; private var at = 0; private var frames = 0L
        @Volatile private var done = false; @Volatile private var stop = false; @Volatile private var proc: Process? = null
        @Volatile var lengthMs = p.track.seconds * 1000L; /** What went wrong, and whether it was the way to the song rather than the song. */ @Volatile var error: String? = null; @Volatile var broken = false
        val ready get() = pipe.size >= 4 || done; /** Nothing more will come. */ val over get() = done && head == null && pipe.isEmpty(); val silent get() = frames == 0L
        val ms get() = start + later(frames); fun later(frames: Long) = (frames * 1000.0 / AirSound.RATE * pace).toLong()
        fun frames(ms: Long) = (ms * AirSound.RATE / 1000.0 / pace).toLong()
        private val worker = Thread({ decode() }, "air-decoder").apply { isDaemon = true; start() }
        private fun decode() { var at: String? = null
            try { at = address(p); val d = house.platform.decoded(at, AirSound.RATE) ?: throw IOException("${device.name} can't play this kind of file")
                val pr = d.run(start, AirSound.RATE, pace, if (p.stream.hls) listOf("-user_agent", Net.APP, "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5") + (Net.proxy?.takeIf { !it.socks }?.let { listOf("-http_proxy", it.full) } ?: emptyList()) else emptyList()) { if (it > 0) lengthMs = it }; proc = pr; if (stop) { pr.destroy(); return }
                val i = pr.inputStream; var any = false
                while (!stop) { val b = ByteArray(16 * 1024); var n = 0; while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) break; n += k }; n -= n % 4; if (n == 0) break; any = true; pipe.put(if (n == b.size) b else b.copyOf(n)); if (n < b.size) break }
                val bad = !stop && pr.waitFor() != 0; val why = at.takeIf { it.startsWith("http://127.0.0.1") }?.let { feed.faults.remove(it.substringAfterLast('/')) }
                if (stop) return; if (why != null) { error = "The connection broke off"; broken = true } else if (!any && (start == 0L || lengthMs - start > 1500)) error = "This ${if (live) "station" else "song"} can't be played" else if (live || bad) { error = "The connection broke off"; broken = live || !p.stream.local }
            } catch (_: InterruptedException) {} catch (e: Throwable) { if (!stop) { error = e.message ?: "This song can't be played"; broken = !p.stream.local && e is Exception && Streams.offline(e) } }
            finally { done = true; if (!stop) synchronized(lock) { lock.notifyAll() } } }
        /** Puts what there is into [b] from [from] on; how many bytes that was. */
        fun take(b: ByteArray, from: Int): Int { var n = from; while (n < b.size) { val h = head ?: pipe.poll()?.also { head = it; at = 0 } ?: break; val k = minOf(b.size - n, h.size - at); System.arraycopy(h, at, b, n, k); n += k; at += k; if (at == h.size) head = null }; frames += (n - from) / 4; return n - from }
        fun close() { stop = true; proc?.destroy(); worker.interrupt(); pipe.clear() }
    }
    /** Where FFmpeg finds a song: what comes from the internet goes through the app's own cache, as if it were played here. */
    private fun address(p: Playable): String { val s = p.stream; return when {
        s.local -> if (s.url.startsWith("any://x/")) java.net.URLDecoder.decode(s.url.removePrefix("any://x/").replace("+", "%2B"), "UTF-8") else s.url
        s.hls -> s.url
        p.track.live -> feed.pass(s.url, s.headers)
        else -> feed.put { Larder.of(house.cache.get(house.key(p.track), s.url, s.headers), "application/octet-stream") } } }

    // ---- the sound. All of this under the lock.
    /** From this frame on [voice] is heard, beginning at [ms]; it stands still while nothing came. Without a voice it is the end of the last one. */
    private class Mark(val frame: Long, val voice: Voice?, val ms: Long, val moves: Boolean)
    private val marks = ArrayDeque<Mark>(); private var now: Voice? = null; private var after: Voice? = null
    /** The one the listener hears: the one being sent may already be the next. */
    private var heard: Voice? = null
    private var on = false; private var rest = 0L; private var tail = false; /** What was sent counts no more. */ private var dirty = false; private var sounding = false; private var turn = 0; private var waited = false

    private fun run() { val b = ByteArray(AirSound.SIZE)
        while (!over) try { step(b) } catch (_: InterruptedException) { return } catch (_: IOException) { /* The line notices by itself. */ Thread.sleep(20) } catch (e: Throwable) { e.printStackTrace(); Thread.sleep(200) } }
    private fun step(b: ByteArray) {
        val s: AirSound; var flush = false; var late = 0L
        synchronized(lock) { s = sound ?: run { lock.wait(300); return }; if (dirty) { dirty = false; flush = sounding; sounding = false } }
        if (flush) { s.flush(); return }
        synchronized(lock) { if (dirty || sound !== s) return; val v = now
            if (!on || v == null) { lock.wait(500); return }
            if (!sounding) { if (!v.ready) { lock.wait(10); return }
                if (v.over && v.silent && v.error != null) { finish(v); return }
                s.jump(); sounding = true; tail = false; marks.clear(); marks += Mark(s.head, v, v.ms, true); heard = v; describe(v, s.head, v.ms) }
            watch(s); if (!sounding || dirty) return
            late = s.spare; if (late < -500_000_000L) { /* The computer slept, or had no time at all. */ s.jump(); marks += Mark(s.head, now.takeIf { !tail }, now!!.ms, true); late = 0 }
            if (late <= 0) fill(b, s) }
        if (late > 0) { Thread.sleep(late / 1_000_000, (late % 1_000_000).toInt()); return }
        s.send(b) }
    private fun fill(b: ByteArray, s: AirSound) { var n = 0
        while (n < b.size) { val v = now ?: break
            if (!tail) { val was = v.ms; val k = v.take(b, n); if (k > 0 && !marks.last().moves) marks += Mark(s.head + n / 4, v, was, true); n += k; if (n == b.size) break
                if (!v.over) { if (marks.last().moves) marks += Mark(s.head + n / 4, v, v.ms, false); break } }
            val a = after?.takeIf { it.error == null && v.error == null }
            if (a != null && a.ready) { after = null; now = a; tail = false; marks += Mark(s.head + n / 4, a, a.ms, true) } else { if (!tail) { tail = true; marks += Mark(s.head + n / 4, null, v.ms, false) }; break } }
        b.fill(0, n, b.size) }
    private fun here(s: AirSound): Mark? { val f = s.heard; var m: Mark? = null; for (x in marks) if (x.frame <= f) m = x else break; return m }
    /** Notices what the listener has come to by now. */
    private fun watch(s: AirSound) { val m = here(s) ?: return; while (marks.first() !== m) marks.removeFirst(); val v = m.voice
        if (v == null) { val last = heard!!; if (tail) finish(last); return }
        if (v !== heard) { heard = v; describe(v, m.frame, m.ms); say { advanced() } }
        val w = !m.moves; if (w != waited) { waited = w; say { changed() } } }
    /** The last sound has been heard. */
    private fun finish(v: Voice) { rest = v.ms; on = false; dirty = true; tail = false; marks.clear(); now = null; after?.close(); after = null; heard = null; val why = v.error; length = v.lengthMs; v.close(); post { it.state(false) }
        say { if (why == null) ended() else if (v.broken) broke(v.p.track, why) else failed(v.p.track, why) } }
    private fun say(f: Engine.Listener.() -> Unit) { val t = turn; scope.launch { if (!over && t == turn) house.listener?.f() } }
    private fun tell() { house.listener?.changed() }
    private var length = 0L

    private fun live(v: Voice?) = v?.live == true
    /** Begins anew at [ms] in the song that is heard. */
    private fun restart(ms: Long) { val n = now ?: return; val h = heard ?: n; if (h !== n) { after?.close(); after = Voice(n.p, 0) }; n.close(); now = Voice(h.p, ms); heard = null; rest = if (h.live) 0 else ms; tail = false; dirty = true; marks.clear(); lock.notifyAll() }

    // ---- as the player sees it
    override val playing get() = synchronized(lock) { on && now != null }
    override val waiting get() = synchronized(lock) { on && now != null && (!sounding || sound?.let(::here)?.moves == false && !tail || sound?.let(::here) == null) }
    override val durationMs get() = synchronized(lock) { (heard ?: now)?.let { if (it.live) 0L else it.lengthMs } ?: length }
    override val positionMs: Long get() = synchronized(lock) { val s = sound; if (!sounding || s == null) return rest; val m = here(s) ?: return rest; val v = m.voice ?: return m.ms; val x = if (m.moves) m.ms + v.later(s.heard - m.frame) else m.ms; if (v.live || v.lengthMs <= 0) x else x.coerceIn(0, v.lengthMs) }
    override fun load(p: Playable?, ms: Long, play: Boolean) { synchronized(lock) { turn++; val a = after?.takeIf { p != null && ms == 0L && it.p.track.id == p.track.id && it.p.stream == p.stream && it.error == null }; if (a == null) after?.close(); after = null; now?.close(); heard = null; length = 0
            now = a ?: p?.let { Voice(it, ms) }; on = play && p != null; rest = if (p == null || p.track.live) 0 else ms; tail = false; dirty = true; marks.clear(); waited = true; lock.notifyAll() }; tell() }
    override fun next(p: Playable?) { synchronized(lock) { after?.close(); after = p?.let { Voice(it, 0) } } }
    override fun play() { synchronized(lock) { val v = now; if (on || v == null) return; /* A station goes on with what is said now, not with what was said then. */ if (v.live) restart(0); on = true; waited = true; lock.notifyAll() }; tell() }
    override fun pause() { synchronized(lock) { if (on) { val at = positionMs; on = false; if (now != null) { restart(at); if (live(now)) now!!.close() }; post { it.state(false) } } }; tell() }
    override fun seek(ms: Long) { synchronized(lock) { if (live(heard ?: now)) return; restart(ms) }; tell() }
    override fun pace() { synchronized(lock) { if (!live(heard ?: now)) restart(positionMs) } }

    // ---- for the phones at home that show what plays
    private fun describe(v: Voice, frame: Long, ms: Long) { val t = v.p.track; val s = sound ?: return; val begin = frame - v.frames(ms); val number = s.number
        post { l -> l.about(t.title, t.artist, t.album?.name.orEmpty(), number, frame); if (!v.live && v.lengthMs > 0) l.progress(begin, maxOf(frame, s.heard), begin + v.frames(v.lengthMs))
            l.offer(t.title, t.artist, t.album?.name.orEmpty(), ms, if (v.live) 0 else v.lengthMs, true) }
        // The picture may take its time: it doesn't hold up the volume.
        scope.launch(Dispatchers.IO) { val b = runCatching { picture(t) }.getOrNull() ?: return@launch; if (heard === v) post { it.picture(b, b[0] == 0x89.toByte(), number, frame) } } }
    private fun picture(t: Track): ByteArray? { val a = house.art(t) ?: return null
        val b = if (a.startsWith("http")) Net.media.newCall(Net.request(a)).execute().use { if (!it.isSuccessful) return null; it.body.bytes() } else if (a.startsWith("file:") || a.startsWith("content:")) (house.platform.channel(a) ?: return null).use { c -> java.nio.channels.Channels.newInputStream(c).readBytes() } else return null
        return b.takeIf { it.size in 100..2_000_000 && (it[0] == 0xFF.toByte() && it[1] == 0xD8.toByte() || it[0] == 0x89.toByte() && it[1] == 'P'.code.toByte()) } }
}
