package app.bbmplay.cast

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bbmplay.Platform
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import java.io.IOException
import kotlin.math.abs

/**
 * Where the music sounds: on this device, or on a Chromecast, an AirPlay speaker or a television at home. The player doesn't notice the
 * difference, for this is an engine like any other, with the device's own engine ([home]) inside.
 *
 * It speaks the Cast protocol itself, to Google's standard receiver ([Far]), and AirPlay 2 to speakers like the HomePod ([AirVisit]).
 * So it needs no Google services on the phone and works on Windows and Linux too. The songs come from this device, over the network at home: it has to stay on.
 *
 * Everything here happens on the screen's thread, except what says otherwise.
 */
class Cast(private val home: Engine, private val platform: Platform, private val cache: SongCache, private val key: (Track) -> String, private val scope: CoroutineScope, private val art: (Track) -> String?) : Engine {
    /** What the player is asked to do when the sound moves: null keeps it playing or paused as it is. */
    var mover: ((Boolean?, () -> Unit) -> Unit) = { _, go -> go() }
    var say: (String) -> Unit = {}
    /** Somebody touched the speaker itself. */
    var touched: (Touch) -> Unit = {}
    /** The devices seen so far, the ones with a screen and the speakers. */
    val devices = mutableStateListOf<CastDevice>()
    /** The device that is being connected to. */
    var joining by mutableStateOf<CastDevice?>(null); private set
    /** The device that plays. */
    var on by mutableStateOf<CastDevice?>(null); private set
    /** The device can't change its volume from here. */
    val fixed get() = far?.stuck == true
    /** The line has dropped and is being taken up again. */
    var lost by mutableStateOf(false); private set
    private var far by mutableStateOf<Visit?>(null); private var join: Job? = null

    // ---- looking for devices
    private var finder: java.io.Closeable? = null; private var other: AutoCloseable? = null; private var lookers = 0; private val seen = HashMap<String, Long>()
    fun look(start: Boolean) { lookers = (lookers + if (start) 1 else -1).coerceAtLeast(0)
        if (lookers == 0) { finder?.close(); finder = null; runCatching { other?.close() }; other = null; return }
        if (finder != null) return
        fun found(d: CastDevice) { scope.launch { add(d) } }
        finder = Finder(::found); other = runCatching { platform.findCast(::found) }.getOrNull()
        // What was seen the last time is shown at once, and goes when it says nothing for a while.
        val mine = finder; seen.keys.toList().forEach { seen[it] = System.nanoTime() }
        scope.launch { while (finder === mine) { delay(5000); if (finder === mine && other == null) devices.removeAll { it.id != on?.id && it.id != joining?.id && System.nanoTime() - (seen[it.id] ?: 0) > 40_000_000_000L } } } }
    internal fun add(d: CastDevice) { seen[d.id] = System.nanoTime(); val i = devices.indexOfFirst { it.id == d.id }; if (i >= 0) { if (devices[i] != d) devices[i] = d } else { devices += d; devices.sortBy { it.name.lowercase() } } }

    // ---- going there and coming back
    fun connect(d: CastDevice) { if (on?.id == d.id && far != null || joining?.id == d.id) return; join?.cancel(); joining = d
        join = scope.launch { var f: Visit? = null
            try { f = if (d.air) AirVisit(d, house) else Far(d); f.begin(); val new = f; val old = far; mover(null) { far = new; on = d; lost = false; faded = null; home.load(null, 0, false) }; old?.bye(true); platform.carry(true); f = null }
            catch (e: CancellationException) { throw e } catch (e: Exception) { say(if (e is Refused) e.message!! else "Couldn't connect to ${d.name}. Check that it is on and on the same Wi-Fi") }
            finally { f?.bye(false); if (joining?.id == d.id && join === coroutineContext[Job]) joining = null } } }
    /** Brings the music back to this device, where it plays on. */
    fun back() { join?.cancel(); joining = null; leave(null, true) }
    private fun leave(play: Boolean?, end: Boolean) { val f = far ?: return; mover(play) { far = null; on = null; lost = false; faded = null }; f.bye(end); platform.carry(false) }
    /** What a visit to an AirPlay speaker needs from here. */
    private val house = object : AirVisit.House { override val scope get() = this@Cast.scope; override val platform get() = this@Cast.platform; override val cache get() = this@Cast.cache; override val key get() = this@Cast.key; override val art get() = this@Cast.art; override val listener get() = this@Cast.listener; override val speed get() = this@Cast.speed
        override fun lost(v: Visit, yes: Boolean) { if (far === v) lost = yes }
        override fun touched(v: Visit, what: Touch) { if (far === v) touched(what) }
        override fun left(v: Visit, why: String?) { if (far === v) { why?.let(say); leave(false, false) } } }

    // ---- as an engine
    override var listener: Engine.Listener? = null
    init { home.listener = object : Engine.Listener {
        private inline fun here(f: Engine.Listener.() -> Unit) { if (far == null) listener?.f() }
        override fun advanced() = here { advanced() }; override fun ended() = here { ended() }; override fun failed(track: Track, message: String) = here { failed(track, message) }
        override fun broke(track: Track, message: String) = here { broke(track, message) }; override fun silenced() = here { silenced() }; override fun changed() = here { changed() }
        override fun measured(track: Track, lufs: Double) { listener?.measured(track, lufs) } } }
    override val playing get() = far?.playing ?: home.playing
    override val waiting get() = far?.waiting ?: home.waiting
    override val positionMs get() = far?.positionMs ?: home.positionMs
    override val durationMs get() = far?.durationMs ?: home.durationMs
    override val bufferedMs get() = far?.durationMs ?: home.bufferedMs
    override val format get() = far?.let { "On ${it.device.name}" } ?: home.format
    override fun load(p: Playable?, startMs: Long, play: Boolean) { far?.load(p, startMs, play) ?: home.load(p, startMs, play) }
    override fun next(p: Playable?) { far?.next(p) ?: home.next(p) }
    override fun play() { far?.play() ?: home.play() }
    override fun pause() { far?.pause() ?: home.pause() }
    override fun seek(ms: Long) { far?.seek(ms) ?: home.seek(ms) }
    override fun sound(s: SoundSettings) { speed = s.speed; home.sound(s); far?.pace() }
    override fun level(track: Track, lufs: Double?) = home.level(track, lufs)
    override fun whole(p: Playable): Decoded? = if (far != null) null else home.whole(p)
    /** The same for whoever only wants to read a song: this device can do that wherever the music sounds. */
    fun read(p: Playable): Decoded? = home.whole(p)
    override fun release() { join?.cancel(); far?.bye(true); far = null; home.release() }
    private var speed = 1f

    /** How loud the other device is, from 0 to 1; null while the music sounds here. */
    override val level get() = far?.loud
    private var faded: Float? = null; private var turned = 0L; private var turning: Job? = null
    override fun volume(v: Float) { val f = far; if (f == null) home.volume(v) else { faded = null; turn(f, v) } }
    private fun turn(f: Visit, v: Float) { if (f.stuck) return; f.loud = v.coerceIn(0f, 1f); turned = System.nanoTime()
        // A finger on the slider says more than a line can take: only every so often, and always the last word.
        if (turning?.isActive != true) turning = scope.launch { var told = -1f; while (far === f && told != f.loud) { val x = f.loud ?: break; told = x; f.turnTo(x); delay(120) } } }
    /** For the sleep timer: [x] of the volume that was set. */
    override fun fade(x: Float, v: Float) { val f = far ?: return home.fade(x, v); val was = faded ?: level ?: return; if (x < 1f) { faded = was; turn(f, was * x) } else if (faded != null) { faded = null; turn(f, was) } }

    /** What a Cast device needs to know of a song. */
    private class Item(val p: Playable, val url: String, val type: String, val pieces: String? = null)

    /** One visit to one Cast device. */
    private inner class Far(override val device: CastDevice) : Visit {
        private var wire: Wire? = null; private lateinit var feed: Larder
        private var app: String? = null; private var room: String? = null
        /** What the device last said about itself. */
        private val host = MutableStateFlow<JsonElement?>(null); private val refusal = CompletableDeferred<String>()
        private var over = false
        /** Its volume, and whether it can't be changed from here. It says so while it is still being connected to, when the sound is still elsewhere. */
        override var loud by mutableStateOf<Float?>(null); override var stuck by mutableStateOf(false); private set
        private var now: Playable? = null; private var item: Item? = null; private var after: Playable? = null; private var afterItem: Item? = null
        private var media: Long? = null; private var place: Long? = null
        private var want = false; private var shape = "IDLE"; private var at = 0L; private var since = 0L; private var length = 0L
        private var loading: Job? = null; private var staging: Job? = null; private var ending: Job? = null; private var beats: Job? = null; private var again: Job? = null
        /** Songs that this device didn't take as they are. They go to it decoded. */
        private val hard = HashSet<String>()
        /** When something was last ordered: what the device says right after may still be about before. */
        private var ordered = 0L
        private fun fresh(ms: Long) = System.nanoTime() - ordered < ms * 1_000_000

        override val playing get() = want && now != null
        override val waiting get() = want && (loading?.isActive == true || lost || shape == "BUFFERING" || shape == "LOADING")
        override val durationMs get() = if (now?.track?.live == true) 0L else length.takeIf { it > 0 } ?: ((now?.track?.seconds ?: 0) * 1000L)
        override val positionMs: Long get() { val x = at + if (shape == "PLAYING" && !lost && loading?.isActive != true) ((System.nanoTime() - since) / 1_000_000 * pace).toLong() else 0L; val end = durationMs; return if (end > 0) x.coerceIn(0, end) else x.coerceAtLeast(0) }
        private val pace get() = if (now?.track?.live == true) 1.0 else speed.toDouble()
        private fun mark(ms: Long) { at = ms; since = System.nanoTime() }
        private fun tell() { listener?.changed() }

        // ---- the line
        private suspend fun open(): Wire = withContext(Dispatchers.IO) { var mine: Wire? = null
            Wire(device.host, device.port, { s, x -> scope.launch { if (!over && (wire == null || wire === mine)) hear(s, x) } }, { scope.launch { if (!over && wire === mine && mine != null) dropped() } }).also { mine = it } }
        override suspend fun begin() {
            val w = open(); if (over) { w.close(); throw IOException("Too late") }; wire = w; feed = withContext(Dispatchers.IO) { Larder(w.here) }
            w.order(Wire.HOST, Wire.ROOT) { put("type", "LAUNCH"); put("appId", APP) }
            // A television that sleeps takes a while.
            val a = withTimeoutOrNull(25_000) { coroutineScope { val no = launch { throw Refused(refusal.await()) }; val x = host.first { mine(it) != null }; no.cancel(); mine(x) } } ?: throw IOException("It didn't answer")
            app = a["sessionId"].str; room = a["transportId"].str ?: throw IOException("It didn't answer"); w.link(room!!); own(w) }
        private fun mine(x: JsonElement?) = x["applications"].list.firstOrNull { it["appId"].str == APP && it["transportId"].str != null }
        private fun own(w: Wire) { beats?.cancel(); beats = scope.launch { var n = 0; while (true) { w.tell(Wire.BEAT, Wire.ROOT) { put("type", "PING") }; room?.let { r -> w.tell(Wire.BEAT, r) { put("type", "PING") } }; if (n++ % 2 == 1 && media != null) status(); delay(5000) } } }
        private fun status() { val r = room ?: return; wire?.order(Wire.MEDIA, r) { put("type", "GET_STATUS") } }
        /** The Wi-Fi went, or the device was switched off. Music that is already there plays on meanwhile. */
        private fun dropped() { mark(positionMs); lost = far === this; wire = null; beats?.cancel(); tell()
            again?.cancel(); again = scope.launch { val until = System.nanoTime() + 45_000_000_000L; delay(500)
                while (System.nanoTime() < until) { try { host.value = null; val w = open(); if (over) { w.close(); return@launch }; wire = w
                        w.order(Wire.HOST, Wire.ROOT) { put("type", "GET_STATUS") }; val a = withTimeoutOrNull(5000) { host.first { it != null } }
                        if (a != null) { if (mine(a)["sessionId"].str != app) break
                            w.link(room!!); own(w); lost = false
                            if (w.here.hostAddress != address) { withContext(Dispatchers.IO) { val old = feed; feed = Larder(w.here); old.close() }; now?.let { load(it, positionMs, want) } } else if (media == null) now?.let { load(it, positionMs, want) } else status()
                            tell(); return@launch }
                        wire = null; w.close() } catch (e: CancellationException) { throw e } catch (_: Exception) { wire = null }
                    delay(2000) }
                if (far === this@Far) { say("The connection to ${device.name} was lost"); leave(false, false) } } }
        private val address get() = feed.here.hostAddress
        override fun bye(end: Boolean) { if (over) return; over = true; listOf(loading, staging, ending, beats, again).forEach { it?.cancel() }; val w = wire; val a = app; if (end && w != null && a != null) w.order(Wire.HOST, Wire.ROOT) { put("type", "STOP"); put("sessionId", a) }; w?.close(); if (::feed.isInitialized) { val f = feed; scope.launch(Dispatchers.IO) { f.close() } } }

        // ---- what it says
        private fun hear(s: Said, x: JsonElement) { when (x["type"].str) {
            "RECEIVER_STATUS" -> { val st = x["status"]; host.value = st; st["volume"]?.let { v -> stuck = v["controlType"].str == "fixed"; val l = v["level"].str?.toFloatOrNull(); if (l != null && (far !== this || faded == null) && (loud == null || System.nanoTime() - turned > 1_500_000_000L)) loud = if (v["muted"].str == "true") 0f else l }
                // Somebody closed it there, or sent something else to it: the song waits here, silently.
                if (app != null && far === this && !lost && mine(st)["sessionId"].str != app) leave(false, false) }
            "LAUNCH_ERROR" -> refusal.complete("${device.name} didn't let 1-wave in")
            "MEDIA_STATUS" -> if (s.from == room) x["status"].list.firstOrNull()?.let(::see)
            "CLOSE" -> if (s.from == room && far === this && !lost) leave(false, false) } }
        private fun see(m: JsonElement) { val it = item ?: return; if (loading?.isActive == true) return
            val session = m["mediaSessionId"].long ?: return; val what = m["media"]["contentId"].str; val spot = m["currentItemId"].long
            if (session != media) { if (what == null || what == it.url) { if (what == null) return; media = session } else if (what != afterItem?.url) { /* Another phone has taken the device over. */ if (m["playerState"].str != "IDLE") leave(false, false); return } else media = session }
            val state = m["playerState"].str ?: return
            // The next song has begun over there.
            val moved = afterItem != null && (what == afterItem?.url || what == null && spot != null && place != null && spot != place && state != "IDLE")
            if (moved) { ending?.cancel(); now = after; item = afterItem; after = null; afterItem = null; place = spot; length = 0; mark(0); shape = "PLAYING"; listener?.advanced() }
            else if (spot != null && state != "IDLE") place = spot
            m["media"]["duration"].str?.toDoubleOrNull()?.takeIf { d -> d > 0 && d < 1e6 }?.let { d -> length = (d * 1000).toLong() }
            if (state == "IDLE") { idle(m); return }
            ending?.cancel()
            val t = m["currentTime"].str?.toDoubleOrNull()?.let { x -> (x * 1000).toLong() }
            if (state == "PAUSED" && want || state == "PLAYING" && !want) { if (fresh(1500)) { poll(); return }; want = state == "PLAYING" }
            // Right after a jump it may still tell of the old place.
            if (t != null && !(fresh(1500) && abs(t - positionMs) > 3000)) mark(t) else mark(positionMs)
            shape = state; tell() }
        private var polling: Job? = null
        private fun poll() { if (polling?.isActive != true) polling = scope.launch { delay(1700); if (!over) status() } }
        private fun idle(m: JsonElement) { if (m["loadingItemId"].long != null) return
            when (m["idleReason"].str) {
                "FINISHED" -> if (ending?.isActive != true) ending = scope.launch { // The next one may be on its way in.
                    if (afterItem != null) delay(3500); val p = now ?: return@launch; if (!p.track.live && length <= 0) length = p.track.seconds * 1000L; mark(durationMs); shape = "IDLE"; want = false; media = null; after = null; afterItem = null; listener?.ended() }
                "ERROR" -> trouble()
                "CANCELLED" -> if (!fresh(1500)) { mark(positionMs); shape = "IDLE"; want = false; media = null; tell() } } }
        /** It couldn't play what it was given. */
        private fun trouble() { val i = item ?: return; val t = i.p.track; mark(positionMs); shape = "IDLE"; media = null; val why = feed.faults.remove(i.url.substringAfterLast('/'))
            if (why != null && i.type != "audio/wav" && !i.p.stream.local) { listener?.broke(t, "The connection broke off"); return }
            // Once more, decoded: every Cast device reads that.
            if (i.type != "audio/wav" && !t.live && !i.p.stream.hls && hard.add(t.id)) { load(i.p, at, want); return }
            listener?.failed(t, "${device.name} can't play this ${if (t.live) "station" else "song"}") }

        // ---- what it is told
        private suspend fun prepare(p: Playable): Item = withContext(Dispatchers.IO) { runInterruptible { val s = p.stream; val f = feed; val wave = p.track.id in hard
            fun item(u: String, t: String, n: String? = null) = Item(p, u, t, n)
            fun decoded(u: String): Item { val d = platform.decoded(u, 96_000) ?: throw IOException("${device.name} can't play this kind of file"); d.length; return item(f.put { Larder.of(d) }, "audio/wav") }
            if (s.hls) { val u = f.pass(s.url, s.headers); return@runInterruptible item(u, Larder.HLS, runCatching { pieces(s.url) }.getOrNull()) }
            if (p.track.live) { val q = (p.track.quality.orEmpty() + s.codec).uppercase(); return@runInterruptible item(f.pass(s.url, s.headers), if ("AAC" in q) "audio/aac" else if ("OGG" in q || "OPUS" in q || "FLAC" in q || "VORBIS" in q) "audio/ogg" else "audio/mpeg") }
            val known = p.track.quality.orEmpty() + s.codec
            if (s.local) { val u = if (s.url.startsWith("any://x/")) java.net.URLDecoder.decode(s.url.removePrefix("any://x/").replace("+", "%2B"), "UTF-8") else s.url
                if (wave || Formats.ending(u) in Formats.foreign) return@runInterruptible decoded(u)
                val open = { platform.channel(u) ?: throw IOException("The file has gone") }
                val head = open().use { c -> val b = java.nio.ByteBuffer.allocate(4096); while (b.hasRemaining() && c.read(b) >= 0) { /* on */ }; b.array().copyOf(b.position()) }
                val k = Larder.kind(head, known); return@runInterruptible if (k == null) decoded(u) else item(f.put { Larder.of(open, k) }, k) }
            // It comes in through the app's own cache, as if it were played here.
            val k = key(p.track); val e = cache.get(k, s.url, s.headers); e.hold()
            try { val b = ByteArray(4096); var n = 0; while (n < b.size) { val r = e.read(n.toLong(), b, n, b.size - n); if (r < 0) break; n += r }
                val type = Larder.kind(b.copyOf(n), known); val raw = f.put { Larder.of(cache.get(k, s.url, s.headers), type ?: "application/octet-stream") }
                if (type == null || wave) decoded(raw) else item(raw, type) } finally { e.drop() } } }
        /** How the pieces of a station's list are packed. The receiver can't tell by itself. */
        private fun pieces(url: String): String? { var u = url; repeat(3) { val t = Net.media.newCall(Net.request(u)).execute().use { if (!it.isSuccessful) return null; it.body.string() }; val l = t.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return null; val x = l.substringBefore('?')
            if (x.endsWith(".m3u8", true)) u = java.net.URI(u).resolve(l).toString() else return if (x.endsWith(".aac", true)) "aac" else if (x.endsWith(".mp3", true)) "mp3" else if (x.endsWith(".m4s", true) || x.endsWith(".mp4", true) || x.endsWith(".m4a", true)) "fmp4" else "ts_aac" }; return null }
        private fun JsonObjectBuilder.media(i: Item) = putJsonObject("media") { val t = i.p.track; put("contentId", i.url); put("contentUrl", i.url); put("contentType", i.type); put("streamType", if (t.live) "LIVE" else "BUFFERED"); if (!t.live && t.seconds > 0) put("duration", t.seconds); i.pieces?.let { put("hlsSegmentFormat", it) }
            putJsonObject("metadata") { put("metadataType", 3); put("title", t.title); if (t.artist.isNotEmpty()) put("artist", t.artist); t.album?.name?.let { put("albumName", it) }; picture(t)?.let { u -> putJsonArray("images") { addJsonObject { put("url", u) } } } } }
        /** A cover of the internet is fetched there; one that lies here, or on the user's own server, goes through this device. */
        private fun picture(t: Track): String? { val a = art(t) ?: return null; return when { a.startsWith("https://") && t.source != Source.Server -> a; a.startsWith("http") -> feed.pass(a); a.startsWith("file:") -> runCatching { java.io.File(java.net.URI(a)) }.getOrNull()?.takeIf { it.isFile }?.let { f -> feed.put { Larder.of({ java.io.RandomAccessFile(f, "r").channel }, if (f.name.endsWith("png", true)) "image/png" else "image/jpeg") } }
            a.startsWith("content:") -> feed.put { Larder.of({ platform.channel(a) ?: throw IOException("The picture has gone") }, "image/jpeg") }; else -> null } }

        override fun load(p: Playable?, ms: Long, play: Boolean) { loading?.cancel(); staging?.cancel(); ending?.cancel(); after = null; afterItem = null
            if (p == null) { val m = media; val r = room; if (m != null && r != null) wire?.order(Wire.MEDIA, r) { put("type", "STOP"); put("mediaSessionId", m) }; now = null; item = null; media = null; want = false; shape = "IDLE"; mark(0); tell(); return }
            now = p; item = null; media = null; place = null; want = play; shape = "LOADING"; length = 0; mark(if (p.track.live) 0 else ms)
            loading = scope.launch { var ok = false; var why: Exception? = null
                try { val i = prepare(p); val w = wire; val r = room; item = i
                    if (w != null && r != null) { val asked = want; val from = at
                        val a = w.ask(Wire.MEDIA, r, 30_000) { put("type", "LOAD"); media(i); put("autoplay", asked); if (!p.track.live) { put("currentTime", from / 1000.0); if (speed != 1f) put("playbackRate", speed) } }
                        val st = a["status"].list.firstOrNull()
                        if (a["type"].str == "MEDIA_STATUS" && st != null) { ok = true; media = st["mediaSessionId"].long; place = st["currentItemId"].long; shape = st["playerState"].str.takeIf { it != "IDLE" } ?: "BUFFERING"; ordered = System.nanoTime(); st["media"]["duration"].str?.toDoubleOrNull()?.takeIf { it > 0 && it < 1e6 }?.let { length = (it * 1000).toLong() }
                            // What was asked for while it was still loading.
                            if (abs(at - from) > 500) command("SEEK") { put("currentTime", at / 1000.0) } else mark(at); if (want != asked) command(if (want) "PLAY" else "PAUSE") } }
                    else ok = true /* The line is down: it is loaded when that is back. */ }
                catch (e: CancellationException) { throw e } catch (e: Exception) { why = e }
                loading = null
                if (ok) { tell(); poll() } else if (why != null && item == null) { shape = "IDLE"; if (!p.stream.local && Streams.offline(why)) listener?.broke(p.track, "The connection broke off") else listener?.failed(p.track, why.message ?: "This song can't be cast") } else if (wire != null) trouble() }
            tell() }
        private fun command(type: String, more: JsonObjectBuilder.() -> Unit = {}) { val m = media ?: return; val r = room ?: return; ordered = System.nanoTime(); wire?.order(Wire.MEDIA, r) { put("type", type); put("mediaSessionId", m); more() } }
        override fun next(p: Playable?) { val had = afterItem != null || staging?.isActive == true; staging?.cancel(); after = p; afterItem = null; if (!had && p == null) return
            staging = scope.launch { try { loading?.join(); val m = media ?: return@launch; val r = room ?: return@launch; val w = wire ?: return@launch
                // Whatever was waiting there before no longer counts.
                if (had) { val l = w.ask(Wire.MEDIA, r) { put("type", "QUEUE_GET_ITEM_IDS"); put("mediaSessionId", m) }["itemIds"].list.mapNotNull { it.long }; val here = l.indexOf(place); val rest = if (here < 0) emptyList() else l.drop(here + 1); if (rest.isNotEmpty()) w.ask(Wire.MEDIA, r) { put("type", "QUEUE_REMOVE"); put("mediaSessionId", m); putJsonArray("itemIds") { rest.forEach { add(it) } } } }
                if (p == null) return@launch
                val i = prepare(p); if (after !== p || media != m) return@launch
                afterItem = i; val a = w.ask(Wire.MEDIA, r) { put("type", "QUEUE_INSERT"); put("mediaSessionId", m); putJsonArray("items") { addJsonObject { put("autoplay", true); put("startTime", 0); put("preloadTime", 20); media(i) } } }
                // It keeps no queue: then the next song is sent when this one has ended.
                if (afterItem === i && a["type"].str.let { it == "INVALID_REQUEST" || it == "ERROR" || it == "INVALID_PLAYER_STATE" }) { afterItem = null; after = null }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Asked for again when its turn has come. */ after = null; afterItem = null } } }
        override fun play() { if (now == null) return; if (want && media != null) return; mark(positionMs); want = true; if (media == null && loading?.isActive != true && !lost) now?.let { load(it, at, true); return }; command("PLAY"); tell(); poll() }
        override fun pause() { mark(positionMs); val was = want; want = false; if (was) { if (shape == "PLAYING") shape = "PAUSED"; command("PAUSE"); poll() }; tell() }
        override fun seek(ms: Long) { mark(ms); if (loading?.isActive == true) return; if (shape == "PLAYING") shape = "BUFFERING"; command("SEEK") { put("currentTime", ms / 1000.0) }; tell(); poll() }
        override fun pace() { mark(positionMs); if (now?.track?.live != true) command("SET_PLAYBACK_RATE") { put("playbackRate", speed) } }
        override fun turnTo(x: Float) { wire?.order(Wire.HOST, Wire.ROOT) { put("type", "SET_VOLUME"); putJsonObject("volume") { put("level", x); if (x > 0) put("muted", false) } } }
    }
    companion object { /** Google's standard receiver. It is on every device, and nobody has to register for it. */ const val APP = "CC1AD845" }
}
