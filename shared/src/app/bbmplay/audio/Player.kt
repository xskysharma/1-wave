package app.bbmplay.audio

import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The sound of a song, found and ready to be played. */
data class Stream(val url: String, val codec: String, val kbps: Int = 0, val headers: Map<String, String> = emptyMap(), val until: Long = Long.MAX_VALUE, val size: Long = 0, val hls: Boolean = false,
    /** Its name in the cache when it isn't the song's own file, and the place that stands in for the song's own source. */
    val key: String? = null, val from: String? = null) {
    val local get() = !url.startsWith("http")
}
/** A song ready to be played, and how the one before goes over into it. */
class Playable(val track: Track, val stream: Stream, val mix: Mix? = null)
/** A part of a song that is heard again and again; without [b] only its beginning is set. */
data class Loop(val id: String, val a: Long, val b: Long? = null)
// A decoder may report the length of a truncated response as the whole song.
internal fun Track.expectedEnd(decoded: Long): Long {
    val known = seconds.toLong() * 1000L
    return if (source == Source.YouTube || source == Source.Server) maxOf(decoded, known)
        else decoded.takeIf { it > 0 } ?: known
}

internal fun Track.interrupted(at: Long, decoded: Long): Boolean {
    val end = expectedEnd(decoded)
    return live || (end > 0 && end - at > minOf(4000L, end / 4))
}


/** What each platform provides: something that makes sound. It knows this song and the next one, not the queue. */
interface Engine {
    interface Listener {
        /** The next song has taken over by itself. */
        fun advanced()
        fun ended()
        fun failed(track: Track, message: String)
        /** The song itself is fine, the way to it broke: worth taking up again by itself. */
        fun broke(track: Track, message: String) = failed(track, message)
        /** Told to be quiet from outside, also while nothing sounds yet: whatever is on its way must not begin to play. */
        fun silenced() {}
        /** The sound was paused from outside: a call, unplugged headphones. */
        fun changed()
        fun measured(track: Track, lufs: Double)
    }
    var listener: Listener?
    val playing: Boolean
    val waiting: Boolean
    val positionMs: Long
    val durationMs: Long
    val bufferedMs: Long
    /** "48 kHz • 24-bit" as it leaves the app. */
    val format: String?
    fun load(p: Playable?, startMs: Long, play: Boolean)
    fun next(p: Playable?)
    fun play()
    fun pause()
    fun seek(ms: Long)
    fun volume(v: Float)
    /** For the sleep timer: [x] of the volume [v] that was set. */
    fun fade(x: Float, v: Float) = volume(v * x)
    /** How loud another device is that plays in this one's place; null when the sound comes from here. */
    val level: Float? get() = null
    fun sound(s: SoundSettings)
    /** Whether short sounds of other apps only make the music quieter, instead of pausing it. Calls always pause it. */
    fun through(on: Boolean) {}
    fun level(track: Track, lufs: Double?)
    /** The song for close listening, once all of it is on this device. Null until then. */
    fun whole(p: Playable): Decoded? = null
    fun release()
}

enum class Repeat { Off, All, One }
data class QueueState(val tracks: List<Track> = emptyList(), val index: Int = -1, val from: String = "", val shuffled: Boolean = false, val repeat: Repeat = Repeat.Off, val once: Boolean = false,
    /** Similar songs may follow at the end: a station, or a single song with endless music. A list that was chosen holds only its own songs. */
    val open: Boolean = false) {
    val current get() = tracks.getOrNull(index)
    val upNext get() = if (index < 0) emptyList() else tracks.drop(index + 1)
}
data class PlayState(val playing: Boolean = false, val waiting: Boolean = false, val error: String? = null, val stream: Stream? = null, val sleepAt: Long? = null, val sleepAfterSong: Boolean = false)

/** What comes after the last song of what is played: nothing for a list that was chosen, similar songs for a single song or a row of suggestions if endless music is on, and always more for a station. */
enum class After { List, Similar, Station }

const val QUEUED = "Queued songs"
/** Whether what plays is this very list of queued songs. A playing song that was taken off the list may still be in between. */
fun QueueState.playsQueued(songs: List<Track>): Boolean {
    if (from != QUEUED || shuffled || index !in tracks.indices) return false
    val extra = tracks.size - songs.size
    if (extra !in 0..1) return false
    return songs.indices.all { songs[it].id == tracks[if (extra == 1 && it >= index) it + 1 else it].id }
}

/** The queue, and what happens when. The same on every platform. */
class Player(private val engine: Engine, private val scope: CoroutineScope, private val library: Library, private val streams: suspend (Track, Boolean) -> Stream) : Engine.Listener {
    /** More songs like the one with this id, or the next part of a station. */
    internal var similar: suspend (String, String?) -> YtMusic.Station = { id, more -> if (more != null) YtMusic.radioMore(more) else YtMusic.radio(id) }
    private val _queue = MutableStateFlow(QueueState()); val queue: StateFlow<QueueState> = _queue
    private val _state = MutableStateFlow(PlayState()); val state: StateFlow<PlayState> = _state
    /** The part that is repeated, or the beginning of one. */
    private val _loop = MutableStateFlow<Loop?>(null); val loop: StateFlow<Loop?> = _loop
    private var order: List<Track> = emptyList()
    private var station: String? = null
    /** The song a station was started from: its language is welcome there, whatever is chosen. */
    private var root: Track? = null
    /** Songs that were added by themselves, not by the user. */
    private val grown = HashSet<String>()
    /** Counts what was started: the rest of a long list is only added while that very list plays. */
    @Volatile var turn = 0L; private set
    /** Told when the user asks for the next song and there is none. */
    var last: () -> Unit = {}
    private var loading: Job? = null; private var preparing: Job? = null; private var growing: Job? = null; private var sleeping: Job? = null
    private var prepared: Pair<String, Stream>? = null
    private var retried: String? = null
    private var spare = 0
    private var retryPoint = 0L
    /** While the line is down the song waits here and is tried again; how often, and since when. */
    private var reconnect: Job? = null; private var tries = 0; private var downSince = 0L
    @Volatile private var generation = 0L
    private var stalled = 0; private var lastPosition = -1L
    private var heard = 0L; private var counted = false
    /** A song waiting to be loaded once the user presses play: the app starts silently where it stopped. */
    private var resting = 0L; private var rest = false
    /** Where a song that is still being fetched will begin; until then the engine speaks of the one before. */
    @Volatile private var coming: Long? = null

    val positionMs get() = coming ?: if (rest) resting else engine.positionMs
    val durationMs: Long get() = engine.durationMs.takeIf { it > 0 && !rest && coming == null } ?: ((queue.value.current?.seconds ?: 0) * 1000L)
    val bufferedMs get() = if (coming != null) 0L else engine.bufferedMs
    val format get() = engine.format
    /** How much of this song has been heard since it began, in ms. */
    val heardMs get() = heard

    init {
        engine.listener = this
        engine.sound(library.data.value.sound); engine.volume(library.data.value.settings.volume)
        scope.launch { library.data.map { it.sound }.distinctUntilChanged().drop(1).collect { old -> engine.sound(old) } }
        scope.launch { library.data.map { it.settings.playThrough }.distinctUntilChanged().collect { engine.through(it) } }
        scope.launch { library.data.map { Automix.allowed(it.sound) }.distinctUntilChanged().drop(1).collect { if (prepared != null) again() } }
        // The end of a repeated part is met more closely than the second below could.
        scope.launch { _loop.collectLatest { l -> val b = l?.b ?: return@collectLatest
            while (true) { if (queue.value.current?.id != l.id) { _loop.value = null; break }; val left = b - positionMs; if (!_state.value.playing || coming != null) delay(200) else if (left <= 0) { seek(l.a); delay(250) } else delay(left.coerceIn(15, 200)) } } }
        library.data.value.let { d -> if (d.queue.isNotEmpty()) { 
            // Only a part of a long queue is kept; the user's own list is there in full.
            val from = if (d.queueFrom == QUEUED && d.queueOnce && d.queuedSongs.size > d.queue.size) java.util.Collections.indexOfSubList(d.queuedSongs.map { it.id }, d.queue.map { it.id }) else -1
            val list = if (from >= 0) d.queuedSongs else d.queue
            _queue.value = QueueState(list, (from.coerceAtLeast(0) + d.queueIndex).coerceIn(list.indices), d.queueFrom, repeat = d.repeat, once = d.queueOnce, open = d.queueOpen); order = list; resting = d.queuePosition; rest = true } }
        // Counts what is really heard, and looks ahead.
        scope.launch { var n = 0; while (isActive) { delay(1000)
            // A short underrun may end between engine notifications. Reconcile the
            // spinner without interfering with a pending source change or a retry.
            if (coming != null || rest) continue
            if (_state.value.waiting && !engine.waiting) sync()
            val at = engine.positionMs
            val stuck = engine.playing && at == lastPosition && (engine.waiting || queue.value.current?.live == false)
            stalled = if (stuck) stalled + 1 else 0
            lastPosition = at
            if (stalled >= 12) {
                stalled = 0
                queue.value.current?.let { stopped(it, "Playback stalled. Press play to reconnect.", it.source != Source.File) }
                continue
            }
            if (engine.playing && !engine.waiting && !stuck) { heard += 1000; if (heard >= 10_000 && at > retryPoint + 8000L) { retried = null; tries = 0 }; count(); queue.value.current?.let { Heard.mark(it.id, positionMs, durationMs, Meter.take()) }; ahead() ; if (++n % 10 == 0) remember() } } }
    }

    // ---- starting
    fun play(tracks: List<Track>, at: Int = 0, from: String = "", shuffle: Boolean = false, station: String? = null, once: Boolean = false, after: After = After.List) {
        if (tracks.isEmpty()) return
        this.station = station; root = null; growing?.cancel(); grown.clear(); turn++
        val s = library.data.value.settings
        val open = !once && when (after) { After.Station -> true; After.Similar -> s.autoplay; After.List -> s.autoplay && s.listsGoOn }
        order = tracks
        val list = if (shuffle) { val f = tracks.getOrNull(at).takeIf { at > 0 }; val r = spread(tracks - setOfNotNull(f)); listOfNotNull(f) + r } else tracks
        leave(); retried = null; tries = 0; _queue.value = QueueState(list, if (shuffle) 0 else at.coerceIn(tracks.indices), from, shuffle, if (once) Repeat.Off else _queue.value.repeat, once, open)
        start(0)
    }
    /** One song, and a station of songs like it behind. */
    fun playRadio(t: Track, from: String = "Station") {
        play(listOf(t), 0, from, after = After.Station); root = t; if (t.source == Source.YouTube) grow(first = true)
    }
    /** One song that was picked by itself. Similar songs follow if endless music is on; otherwise it plays alone. */
    fun playSong(t: Track, from: String) { if (t.source == Source.YouTube && library.data.value.settings.autoplay) playRadio(t, from) else play(listOf(t), 0, from) }
    /** The list whose later songs are still on their way, and the song at its present end that waits for them. */
    private var filling: Long? = null; private var hungry: Long? = null
    private val fills get() = filling == turn
    /** Says that more songs of this list are coming, or that all have come. */
    fun fill(turn: Long, on: Boolean) { if (turn != this.turn) return; filling = if (on) turn else null
        if (!on) { val waits = hungry == generation; hungry = null; if (waits && !rest && !grows) last(); if (_queue.value.index >= 0 && _queue.value.upNext.isEmpty() && grows) grow { if (waits) next(!rest) } } }
    /** The songs of a long list that were still being fetched when it began. */
    fun extend(turn: Long, more: List<Track>) {
        if (turn != this.turn || more.isEmpty() || _queue.value.index < 0) return
        _queue.update { q -> q.copy(tracks = if (q.shuffled) q.tracks.take(q.index + 1) + spread(q.upNext + more) else q.tracks + more) }; order = order + more; again(); remember()
        if (hungry == generation) { hungry = null; next() }
    }
    private val grows get() = _queue.value.let { it.open && !it.once && it.repeat == Repeat.Off }
    /** Whether similar songs follow what plays now. Switched off, those that came by themselves and are still ahead go again. */
    fun goOn(on: Boolean) {
        if (!on) growing?.cancel()
        _queue.update { q -> if (on) q.copy(open = true, once = false, repeat = Repeat.Off) else q.copy(open = false, tracks = q.tracks.filterIndexed { i, t -> i <= q.index || t.id !in grown }) }
        if (!on) { val have = _queue.value.tracks.mapTo(HashSet()) { it.id }; order = order.filter { it.id !in grown || it.id in have } }
        again(); remember(); if (on && grows && _queue.value.upNext.isEmpty()) grow()
    }
    private fun start(at: Long, play: Boolean = true) {
        val t = _queue.value.current ?: return; val ms = if (t.live) 0L else at
        generation++; stalled = 0; lastPosition = -1L; rest = false; coming = ms; heard = 0; counted = false; preparing?.cancel(); loading?.cancel(); reconnect?.cancel(); reconnect = null
        // The old song stops at once: the tap has an answer before the network has.
        engine.pause()
        _state.update { it.copy(waiting = play, error = null, stream = null, playing = play) }
        loading = scope.launch {
            try {
                val s = prepared?.takeIf { it.first == t.id }?.second ?: withTimeoutOrNull(45_000L) { streams(t, retried == t.id) } ?: throw java.io.IOException("The connection timed out")
                currentCoroutineContext().ensureActive()
                prepared = null
                engine.level(t, library.loudness(t.id))
                engine.load(Playable(t, s), coming ?: ms, play); coming = null
                _state.update { it.copy(stream = s) }
                sync(); remember()
                if (_queue.value.upNext.isEmpty() && grows && t.source == Source.YouTube) grow()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { currentCoroutineContext().ensureActive(); stopped(t, e.message ?: "This song can't be played", e !is Unplayable && t.source != Source.File, asked = true) }
        }
    }

    // ---- controls
    fun toggle() = if (_state.value.playing) pause() else resume()
    fun resume() { tries = 0; if (rest) start(resting) else if (_state.value.error != null) start(positionMs) else if (coming == null) { engine.play(); sync() } }
    fun pause() { hungry = null; reconnect?.cancel(); reconnect = null; loading?.takeIf { it.isActive }?.let { it.cancel(); rest = true; resting = coming ?: 0; coming = null }; engine.pause(); _state.update { it.copy(playing = false, waiting = false) }; remember() }
    fun seek(ms: Long) { if (queue.value.current?.live == true) return; lastPosition = ms; if (coming != null) coming = ms else if (rest) resting = ms else engine.seek(ms.coerceIn(0, durationMs.coerceAtLeast(0))) }
    /** Repeats this song from [a] to [b]; with a beginning only it waits for the end, and without both it is over. */
    fun loop(a: Long?, b: Long?) { val t = queue.value.current ?: return; if (t.live) return; val end = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE; val was = _loop.value?.b != null; val from = a?.coerceIn(0, (end - 1500).coerceAtLeast(0))
        // Shorter than a second it would only stutter, and the very end already belongs to the next song.
        _loop.value = if (from == null) null else Loop(t.id, from, b?.coerceAtMost(end - 300)?.takeIf { it >= from + 1000 }); if (was || _loop.value?.b != null) again() }
    fun next(byHand: Boolean = true) {
        val q = _queue.value; if (q.index < 0) return
        val i = when { !byHand && q.repeat == Repeat.One -> q.index; q.index < q.tracks.lastIndex -> q.index + 1; fills -> { hungry = generation; return }; q.repeat == Repeat.All -> 0; else -> -1 }
        if (i >= 0) jump(i, byHand) else if (byHand && !grows) last() else if (byHand) grow { if (_queue.value.index < _queue.value.tracks.lastIndex) jump(_queue.value.index + 1) }
    }
    fun previous() { if (positionMs > 4000 && _queue.value.current?.live != true || _queue.value.index <= 0) { seek(0); resume() } else jump(_queue.value.index - 1) }
    fun jump(i: Int, byHand: Boolean = true) { if (i !in _queue.value.tracks.indices) return; leave(); _queue.update { it.copy(index = i) }; retried = null; tries = 0; start(0) }
    /** The volume of the device that plays: of this one, or of the one the music was sent to. */
    val volume get() = engine.level ?: library.data.value.settings.volume
    fun volume(v: Float) { val away = engine.level != null; engine.volume(v); if (!away) library.settings { it.copy(volume = v) } }
    private var before = 0f
    /** Silence, and with the next touch as loud as before. What was silent from the start comes back quietly. */
    fun mute() { val v = volume; if (v > 0f) { before = v; volume(0f) } else volume(if (before > 0f) before else 0.3f) }
    fun stop() { generation++; turn++; sleep(null); growing?.cancel(); preparing?.cancel(); preparing = null; prepared = null; leave(); pause(); coming = null; engine.load(null, 0, false); _queue.value = QueueState(repeat = _queue.value.repeat); _state.value = PlayState(); rest = false; remember() }

    /** The app was closed on a television: the sound and its decoder go, the song and its place stay. Nothing on its way may still begin to play. */
    fun close() { val t = _queue.value.current ?: return pause(); val at = if (t.live) 0L else positionMs; sleep(null); growing?.cancel(); preparing?.cancel(); preparing = null; prepared = null; pause(); finish()
        rest = true; resting = at; engine.load(null, 0, false); _state.value = PlayState(); remember() }

    /** The sound goes to another device or comes back: the same song goes on at the same place. [to] changes the device; [play] says how it goes on, null as it was. */
    fun move(play: Boolean?, to: () -> Unit) {
        val at = positionMs; val on = play ?: _state.value.playing; val t = _queue.value.current; val idle = rest; val h = heard; val c = counted
        preparing?.cancel(); preparing = null; prepared = null
        to()
        if (t == null || idle && !on) { reconnect?.cancel(); reconnect = null; if (t != null) _state.update { it.copy(playing = false, waiting = false) }; return }
        start(at, on); heard = h; counted = c
    }

    // ---- the queue
    /** Plays what is there in its order and then stops, whatever was chosen before. */
    fun stopAtEnd() { _queue.update { it.copy(repeat = Repeat.Off) }; goOn(false) }
    fun playOnce(on: Boolean) {
        if (on) { growing?.cancel(); station = null; order = _queue.value.tracks }
        _queue.update { if (on) it.copy(once = true, repeat = Repeat.Off, shuffled = false) else it.copy(once = false) }
        again(); remember()
    }
    fun cycleRepeat() { _queue.update { it.copy(once = false, repeat = Repeat.entries[(it.repeat.ordinal + 1) % 3]) }; again(); remember() }
    fun toggleShuffle() {
        val q = _queue.value; val c = q.current ?: return
        _queue.value = if (q.shuffled) { val i = order.indexOfFirst { it.id == c.id }; if (i >= 0) q.copy(tracks = order, index = i, shuffled = false) else q.copy(shuffled = false) }
        else { order = q.tracks; q.copy(tracks = q.tracks.take(q.index + 1) + spread(q.upNext), shuffled = true, once = false) }
        again()
    }
    /** Shuffles, but keeps songs of one artist apart. */
    private fun spread(l: List<Track>): List<Track> {
        val left = l.shuffled().toMutableList(); val out = ArrayList<Track>(l.size)
        while (left.isNotEmpty()) { val last = out.lastOrNull()?.artist; val i = left.indices.take(12).firstOrNull { left[it].artist != last } ?: 0; out += left.removeAt(i) }
        return out
    }
    /** The same song with better names or a better picture. */
    fun better(t: Track) { _queue.update { q -> q.copy(tracks = q.tracks.map { if (it.id == t.id) t else it }) }; order = order.map { if (it.id == t.id) t else it } }
    fun playNext(t: List<Track>) = insert(t, _queue.value.index + 1)
    fun add(t: List<Track>) {
        if (t.isEmpty()) return
        library.editQueued { it + t }
        if (_queue.value.current == null) play(t, from = QUEUED, once = true)
        else insert(t, _queue.value.tracks.size)
    }
    fun playQueued(at: Int = 0) {
        val songs = library.data.value.queuedSongs
        if (at in songs.indices) play(songs, at, QUEUED, once = true)
    }
    /** Rebuilds the queued songs from their old places: [places] says which old one stands where, and what is missing goes. When this list is what plays, the change is heard at once, and the song that plays goes on. */
    fun arrangeQueued(places: List<Int>) {
        val old = library.data.value.queuedSongs; if (places.any { it !in old.indices }) return
        val q = _queue.value; val live = q.playsQueued(old)
        library.editQueued { l -> places.mapNotNull { l.getOrNull(it) } }
        val now = q.current
        if (!live || now == null) return
        val whole = q.tracks.size == old.size; val had = if (whole) q.tracks else q.tracks.filterIndexed { i, _ -> i != q.index }
        val l = places.mapTo(ArrayList()) { had[it] }; var at = if (whole) places.indexOf(q.index) else -1
        if (at < 0) { at = places.count { it < q.index }; l.add(at, now) }
        _queue.value = q.copy(tracks = l, index = at); order = l; again(); remember()
    }
    /** Brings back the songs that stood at [gone] in [was], the queued songs as they were. What plays goes on; when it plays from this list, they come back there too. */
    fun unqueued(was: List<Track>, gone: Set<Int>) {
        val now = library.data.value.queuedSongs; val left = was.indices.filter { it !in gone }
        // Something else has been done to the list since: then they join its end.
        if (now.map { it.id } != left.map { was[it].id }) { add(gone.sorted().mapNotNull(was::getOrNull)); return }
        val q = _queue.value; val live = q.playsQueued(now)
        library.editQueued { was }
        if (!live) return
        val at = (if (q.tracks.size == now.size) left.getOrNull(q.index) else gone.firstOrNull { was.getOrNull(it)?.id == q.current?.id }) ?: return
        _queue.value = q.copy(tracks = was, index = at); order = was; again(); remember()
    }
    private fun insert(t: List<Track>, at: Int) {
        if (_queue.value.index < 0) return play(t)
        _queue.update { q -> val l = q.tracks.toMutableList(); l.addAll(at, t); q.copy(tracks = l) }; order = if (_queue.value.shuffled) order + t else _queue.value.tracks; again(); remember()
    }
    fun remove(i: Int) { val q = _queue.value; if (i == q.index || i !in q.tracks.indices) return; order = order - q.tracks[i]; _queue.value = q.copy(tracks = q.tracks.filterIndexed { k, _ -> k != i }, index = if (i < q.index) q.index - 1 else q.index); again() }
    fun move(a: Int, b: Int) {
        val q = _queue.value; if (a !in q.tracks.indices || b !in q.tracks.indices) return
        val l = q.tracks.toMutableList(); l.add(b, l.removeAt(a)); val c = q.index
        _queue.value = q.copy(tracks = l, index = when { a == c -> b; a < c && b >= c -> c - 1; a > c && b <= c -> c + 1; else -> c }); if (!q.shuffled) order = l; again(); remember()
    }
    /** Empties what is still to come, and hands it back for [bring]. What was shuffled away does not come back by itself later on. */
    fun clearUpNext(): List<Track> { val q = _queue.value; val gone = q.upNext; if (gone.isEmpty()) return gone; turn++; val kept = q.tracks.take(q.index + 1); if (q.shuffled) { val ids = kept.mapTo(HashSet()) { it.id }; order = order.filter { it.id in ids } }; _queue.value = q.copy(tracks = kept); again(); return gone }
    /** Puts back what was cleared a moment ago. */
    fun bring(l: List<Track>) { val q = _queue.value; if (q.index < 0 || l.isEmpty()) return; order = order + l; _queue.value = q.copy(tracks = q.tracks.take(q.index + 1) + l + q.upNext.filter { t -> l.none { it.id == t.id } }); again() }

    /** The next song changed: whatever was made ready no longer counts. */
    private fun again() { preparing?.cancel(); preparing = null; prepared = null; engine.next(null); ahead() }
    private fun following(): Track? { val q = _queue.value; return when { _loop.value?.let { it.b != null && it.id == q.current?.id } == true -> null; q.repeat == Repeat.One -> q.current; q.index < q.tracks.lastIndex -> q.tracks[q.index + 1]; q.repeat == Repeat.All -> q.tracks.firstOrNull(); else -> null } }
    /** Gets the next song ready once this one is under way. */
    private fun ahead() {
        val n = following() ?: return
        if (n.live || prepared?.first == n.id || preparing?.isActive == true || _state.value.sleepAfterSong) return
        val left = durationMs - positionMs
        if (positionMs < 2000 && left > 40_000) return
        val ticket = generation
        preparing = scope.launch {
            val s = runCatching { streams(n, false) }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: run { delay(8000); return@launch }
            currentCoroutineContext().ensureActive()
            if (ticket != generation || following()?.id != n.id || rest) return@launch
            prepared = n.id to s
            engine.level(n, library.loudness(n.id)); engine.next(Playable(n, s))
            join(n, s, ticket)
        }
        if (_queue.value.upNext.size < 4 && grows && _queue.value.tracks.any { it.source == Source.YouTube }) grow()
    }
    /** Looks for the best place to go over into [n], while there is still time. Without one the songs follow each other as usual. */
    private suspend fun join(n: Track, s: Stream, ticket: Long) {
        val now = _queue.value.current ?: return; val mine = _state.value.stream ?: return
        if (!Automix.allowed(library.data.value.sound) || !Automix.fits(now) || !Automix.fits(n) || now.id == n.id || Automix.together(now, n) || mine.hls || s.hls) return
        while (durationMs - positionMs > 45_000 || durationMs <= 0) {
            val a = engine.whole(Playable(now, mine)); val b = engine.whole(Playable(n, s))
            if (a == null || b == null) { delay(3000); if (ticket != generation) return; continue }
            val mix = runCatching { withContext(Dispatchers.IO) { runInterruptible { Automix.plan(now, n, a, b) } } }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return
            currentCoroutineContext().ensureActive()
            if (ticket == generation && !rest && prepared?.first == n.id && following()?.id == n.id && !_state.value.sleepAfterSong && positionMs < mix.outMs - 5000) engine.next(Playable(n, s, mix))
            return
        }
    }
    /** Lets the station play on: more songs like these. */
    private fun grow(first: Boolean = false, then: () -> Unit = {}) {
        if (!grows || fills) return
        growing?.takeIf { it.isActive }?.let { g -> scope.launch { g.join(); if (!g.isCancelled) then() }; return }
        val seed = _queue.value.tracks.lastOrNull { it.source == Source.YouTube } ?: return
        growing = scope.launch {
            val fresh = ArrayList<Track>(); var asked = 0
            // Songs in other languages than the chosen ones are left out; when little remains, the next part is asked for.
            for (round in 0..3) {
                val got = runCatching { withContext(Dispatchers.Default) { similar(seed.id, station) } }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: break
                station = got.next; asked++
                val have = (_queue.value.tracks + fresh).mapTo(HashSet()) { it.id }
                fresh += withContext(Dispatchers.Default) { val d = library.data.value; val tongues = Tongues.chosen(d.settings); val own = root?.let { Tongues.of(it, d)?.tongue }; library.taste().order(got.tracks.filter { it.id !in have && Tongues.fits(it, d, tongues, own) }) }
                if (fresh.size >= 5 || station == null) break
            }
            // Nobody can be asked: songs that are kept on this device go on.
            if (fresh.isEmpty() && asked == 0) { val d = library.data.value; val have = _queue.value.tracks.takeLast(60).mapTo(HashSet()) { it.id }; val tongues = Tongues.chosen(d.settings)
                fresh += withContext(Dispatchers.Default) { library.taste().order(d.downloads.values.map { it.track }.filter { it.id !in have && Tongues.fits(it, d, tongues, null) }.shuffled()).take(5) } }
            if (fresh.isEmpty() || !grows) return@launch
            if (!first) fresh.mapTo(grown) { it.id }
            _queue.update { it.copy(tracks = it.tracks + fresh) }; order = order + fresh; remember(); then(); ahead()
        }
    }

    // ---- sleep
    fun sleep(minutes: Int?) {
        sleeping?.cancel(); engine.fade(1f, library.data.value.settings.volume)
        _state.update { it.copy(sleepAt = minutes?.let { m -> System.currentTimeMillis() + m * 60_000L }, sleepAfterSong = false) }
        if (minutes != null) sleeping = scope.launch {
            delay((minutes * 60_000L - 20_000).coerceAtLeast(0)); fun v() = library.data.value.settings.volume
            for (i in 20 downTo 1) { engine.fade(i / 20f, v()); delay(1000) }
            pause(); engine.fade(1f, v()); _state.update { it.copy(sleepAt = null) }
        }
    }
    fun sleepAfterSong() { sleep(null); preparing?.cancel(); preparing = null; prepared = null; _state.update { it.copy(sleepAfterSong = true) }; engine.next(null) }

    // ---- what the engine says
    override fun advanced() { val token = generation; scope.launch {
        if (token != generation || coming != null || rest || prepared == null || prepared?.first != following()?.id) return@launch // the user was faster and chose for himself
        finish(); val q = _queue.value
        val i = when { q.repeat == Repeat.One -> q.index; q.index < q.tracks.lastIndex -> q.index + 1; else -> 0 }
        _queue.value = q.copy(index = i); heard = 0; counted = false; generation++; retried = null; stalled = 0; lastPosition = -1L
        _state.update { it.copy(stream = prepared?.second, error = null) }; prepared = null; preparing = null; sync(); remember()
    } }
    override fun ended() { val token = generation; scope.launch {
        if (token != generation || coming != null || rest) return@launch
        val current = _queue.value.current ?: return@launch
        val at = positionMs
        _loop.value?.let { l -> if (l.b != null && l.id == current.id) { start(l.a); return@launch } }
        if (current.live || (current.interrupted(at, durationMs) && !library.data.value.sound.skipSilence)) {
            stopped(current, "The stream ended early. Press play to reconnect.", current.live)
            return@launch
        }
        over()
    } }
    private fun over() {
        finish()
        if (_state.value.sleepAfterSong) { _state.update { it.copy(sleepAfterSong = false, playing = false, waiting = false) }; rest = true; resting = 0; next(false); pause(); return }
        val q = _queue.value
        if (following() != null) next(false) else { rest = true; resting = 0; _state.update { it.copy(playing = false, waiting = false) }; /* Without a station the song can still be played again. */ if (fills) hungry = generation else if (grows && q.current?.source == Source.YouTube) grow { if (rest && _queue.value.index == q.index) next(false) } }
    }
    override fun failed(track: Track, message: String) = stopped(track, message, false)
    override fun broke(track: Track, message: String) = stopped(track, message, true)
    override fun silenced() { scope.launch { if (_state.value.playing) pause() } }
    private fun stopped(track: Track, message: String, line: Boolean, asked: Boolean = false) {
        val token = generation
        scope.launch {
            if (token != generation || rest || track.id != _queue.value.current?.id) return@launch
            val at = if (track.live) 0L else positionMs.takeIf { it > 0 } ?: lastPosition.coerceAtLeast(0L)
            preparing?.cancel()
            preparing = null
            prepared = null
            if (_state.value.playing && retried != track.id) {
                retryPoint = at
                retried = track.id
                spare = 0
                start(at)
                return@launch
            }
            // A station has other streams to try; only then is it said to be off the air.
            if (_state.value.playing && track.live && !line && spare < 3) { spare++; start(0); return@launch }
            // Fetched anew it stops at the very same place, close to the end: the song is shorter than its listing says, and over.
            val end = track.expectedEnd(durationMs)
            if (_state.value.playing && !line && !track.live && at > 0 && kotlin.math.abs(at - retryPoint) < 3000 && end - at in 0..20_000) { generation++; coming = null; over(); return@launch }
            // The new link is no better. Once more: now the same recording is looked for elsewhere.
            if (_state.value.playing && !line && !asked && !track.live && track.source != Source.File && spare < 1) { spare++; start(at); return@launch }
            // Only the listener may skip an unavailable song. Pause at the last
            // position and let Play request a fresh source even for repeat-one.
            generation++
            retried = track.id
            resting = at
            rest = true
            coming = null
            engine.pause()
            // A tunnel or a sleeping router: the song keeps its place and goes on by itself. Pause still ends the wait.
            if (tries == 0) downSince = System.nanoTime()
            val again = line && _state.value.playing && System.nanoTime() - downSince < 600_000_000_000L
            _state.update { it.copy(error = if (track.live && !again) "This station is off the air right now" else message, playing = again, waiting = again) }
            remember()
            if (again) { val ticket = generation; val pause = minOf(2000L shl tries.coerceAtMost(4), 20_000L); tries++
                reconnect = scope.launch { delay(pause); if (ticket == generation && rest) start(resting) } }
        }
    }

    override fun changed() { sync() }
    override fun measured(track: Track, lufs: Double) { library.measured(track.id, lufs) }
    fun sync() {
        if (coming != null || rest) return
        val playing = engine.playing
        val waiting = playing && engine.waiting
        _state.update { if (coming != null) it else it.copy(playing = playing, waiting = waiting) }

    }

    private fun count() { val t = _queue.value.current ?: return; if (!counted && !t.live && heard >= minOf(30_000L, (t.seconds * 500L).coerceAtLeast(10_000L))) { counted = true; library.played(t) } }
    private fun finish() { _queue.value.current?.let { if (counted) library.listened(it, (heard / 1000).toInt()) }; counted = false; heard = 0 }
    /** The user goes on to something else. What was heard counts; a song left within its first moments was not wanted now. */
    private fun leave() { val t = _queue.value.current; if (t != null && !counted && !t.live && _state.value.error == null && library.data.value.settings.learns && heard in 1500..25_000 && positionMs < 60_000) library.passed(t); finish() }
    private fun remember() { val q = _queue.value; library.keepQueue(q, positionMs) }
}
