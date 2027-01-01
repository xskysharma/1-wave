package app.bbmplay

import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException

/** One line of a list from elsewhere, and the song that stands for it here. */
@Serializable data class Brought(val want: Import.Wanted, val fit: Fit = Fit.Wait, val pick: Track? = null, /** What else was found. */ val others: List<Track> = emptyList())
@Serializable data class BroughtList(val name: String, val rows: List<Brought>, val origin: String? = null, val liked: Boolean = false, val notice: String? = null, val on: Boolean = true)
@Serializable enum class Bringing { Idle, Reading, Choose, Matching, Paused, Review, Saved }
@Serializable data class ImportState(
    val at: Bringing = Bringing.Idle, val lists: List<BroughtList> = emptyList(), val note: String = "", val flac: Boolean = false,
    /** What came of it: the playlist to open, and how many songs were new. */
    val opened: String? = null, val added: Int = 0, val skipped: Int = 0,
) {
    val chosen: List<BroughtList> get() = lists.filter { it.on }
    val busy: Boolean get() = at == Bringing.Reading || at == Bringing.Matching
}

/**
 * Brings lists from other services over. It belongs to the app and not to a page, so it goes on while the user
 * is elsewhere, and what it has found is kept in a file: a long list is never begun twice.
 */
class Importer(
    private val scope: CoroutineScope, private val file: File, private val library: Library,
    private val seek: suspend (Import.Wanted) -> List<Scored>,
    private val video: suspend (String) -> Track?,
    private val open: suspend (Card, (Int) -> Unit) -> app.bbmplay.data.Collection,
    private val owned: suspend () -> (Import.Wanted) -> Track?,
    private val waits: List<Long> = listOf(4_000, 15_000, 45_000),
) {
    private val _state = MutableStateFlow(ImportState()); val state: StateFlow<ImportState> = _state
    private var job: Job? = null; private var restored = false; private val writing = Mutex()

    /** Takes up what was left when the app was closed. */
    fun restore() {
        if (restored) return; restored = true
        scope.launch {
            val old = withContext(Dispatchers.IO) { if (!file.exists()) null else runCatching { json.decodeFromString(ImportState.serializer(), file.readText()) }.getOrNull() } ?: return@launch
            if (old.lists.isEmpty()) return@launch
            _state.compareAndSet(ImportState(), old.copy(at = if (old.at == Bringing.Matching) Bringing.Paused else old.at, note = if (old.at == Bringing.Matching) tr("This import was interrupted.") else old.note))
        }
    }
    private suspend fun keep() = withContext(NonCancellable + Dispatchers.IO) { writing.withLock { runCatching {
        val s = _state.value
        if (s.lists.isEmpty() || s.at == Bringing.Saved) file.delete()
        else { file.parentFile?.mkdirs(); val t = File(file.path + ".new"); t.writeText(json.encodeToString(ImportState.serializer(), s)); if (!t.renameTo(file)) { file.delete(); t.renameTo(file) } }
    } } }

    /** The link that a page was opened with last, so that coming back to the page doesn't begin again. */
    var asked = ""; private set
    fun ask(link: String): Boolean { if (link == asked) return true; if (_state.value.at !in listOf(Bringing.Idle, Bringing.Saved)) return false; asked = link; link(link); return true }
    fun link(text: String, flac: Boolean = false) = begin(flac) { listOf(withContext(Dispatchers.Default) { Import.read(text) }) }
    fun file(f: Picked, flac: Boolean = false) = begin(flac) { runInterruptible(Dispatchers.IO) { ListFiles.read(f) } }

    private fun begin(flac: Boolean, read: suspend () -> List<Import.Found>) {
        restored = true; val old = job; old?.cancel()
        _state.value = ImportState(Bringing.Reading, flac = flac)
        job = scope.launch {
            try {
                old?.join()
                val lists = read().map { f -> bring(f, flac) }
                if (lists.all { it.rows.isEmpty() }) throw IOException(tr("This list is empty."))
                // One list starts at once; of several, the user says which.
                _state.value = ImportState(if (lists.size > 1) Bringing.Choose else Bringing.Matching, lists, flac = flac)
                keep()
                if (lists.size == 1) match()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _state.value = ImportState(note = app.bbmplay.ui.plain(e), flac = flac) }
        }
    }
    private suspend fun bring(f: Import.Found, flac: Boolean): BroughtList {
        val card = f.card ?: return withContext(Dispatchers.Default) { BroughtList(f.name.ifBlank { tr("Imported songs") }, f.wanted.map { Brought(it) }, f.origin, f.liked, f.notice) }
        val c = open(card) { n -> _state.update { it.copy(note = tr("{0} found", songCount(n))) } }
        return BroughtList(c.card.title, c.tracks.take(PlaylistFiles.LIMIT).map { t -> val w = Import.Wanted(t.title, t.artist, t.seconds, t.id, t.album?.name.orEmpty()); if (flac) Brought(w) else Brought(w, Fit.Sure, t) }, f.origin,
            notice = if (c.next != null || c.tracks.size > PlaylistFiles.LIMIT) tr("Only the first songs of this list could be read.") else null)
    }

    private fun list(i: Int, f: (BroughtList) -> BroughtList) { _state.update { s -> if (i !in s.lists.indices) s else s.copy(lists = s.lists.mapIndexed { n, l -> if (n == i) f(l) else l }) } }
    private fun later() { scope.launch { keep() } }
    fun choose(i: Int, on: Boolean) = list(i) { it.copy(on = on) }
    fun chooseAll(on: Boolean) = _state.update { s -> s.copy(lists = s.lists.map { it.copy(on = on) }) }
    fun liked(i: Int, on: Boolean) { list(i) { it.copy(liked = on) }; later() }
    fun name(i: Int, name: String) { list(i) { it.copy(name = name) } }

    /** Begins, goes on after a pause, and asks again for songs that could not be asked for. */
    fun start() {
        val s = _state.value; if (s.busy || s.chosen.isEmpty()) return
        _state.value = s.copy(at = Bringing.Matching, note = "")
        val old = job; job = scope.launch { old?.join(); match() }
    }
    fun pause() { if (_state.value.at != Bringing.Matching) return; job?.cancel(); _state.update { it.copy(at = Bringing.Paused, note = "") }; later() }
    fun review() { if (_state.value.at == Bringing.Paused) { _state.update { it.copy(at = Bringing.Review) }; later() } }
    fun reset() { job?.cancel(); restored = true; asked = ""; _state.value = ImportState(); later() }

    private suspend fun match() = withContext(Dispatchers.Default) {
        val s = _state.value; val rows = s.lists.map { it.rows.toMutableList() }
        // The same song in several lists is looked for once.
        val places = LinkedHashMap<Import.Wanted, MutableList<Pair<Int, Int>>>()
        s.lists.forEachIndexed { i, l -> if (l.on) l.rows.forEachIndexed { k, r -> if (r.fit == Fit.Wait) places.getOrPut(r.want) { ArrayList(1) } += i to k } }
        fun put(w: Import.Wanted, r: Brought) = places.getValue(w).forEach { (i, k) -> rows[i][k] = r }
        fun show() = _state.update { n -> n.copy(lists = n.lists.mapIndexed { i, l -> l.copy(rows = rows[i].toList()) }) }
        var shown = System.nanoTime(); var kept = shown
        try {
            val own = if (s.flac) owned() else null
            var failed = 0; var why: Exception? = null
            for (batch in places.keys.toList().chunked(4)) {
                var todo = batch; var turn = 0
                while (true) {
                    val got = coroutineScope { todo.map { w -> async { try { w to one(w, own) } catch (e: CancellationException) { throw e } catch (e: Exception) { why = e; w to null } } }.awaitAll() }
                    got.forEach { (w, r) -> if (r != null) put(w, r) }
                    todo = got.filter { it.second == null }.map { it.first }
                    // One refused question is let go for now. When none is answered, the network or YouTube wants a rest.
                    if (todo.isEmpty() || todo.size < got.size) break
                    if (turn == waits.size) { show(); _state.update { it.copy(at = Bringing.Paused, note = why?.let { e -> app.bbmplay.ui.plain(e) } ?: tr("No connection")) }; keep(); return@withContext }
                    delay(waits[turn++])
                }
                failed += todo.size
                val now = System.nanoTime()
                if (now - shown > 300_000_000L) { shown = now; show() }
                if (now - kept > 8_000_000_000L) { kept = now; show(); keep() }
            }
            show(); ensureActive()
            _state.update { it.copy(at = if (failed > 0) Bringing.Paused else Bringing.Review, note = if (failed > 0) tr("{0} could not be looked up.", songCount(failed)) else "") }
            keep()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { show(); _state.update { it.copy(at = Bringing.Paused, note = app.bbmplay.ui.plain(e)) }; keep() }
    }
    private suspend fun one(w: Import.Wanted, own: ((Import.Wanted) -> Track?)?): Brought {
        if (own != null) return withContext(Dispatchers.IO) { own(w) }.let { if (it == null) Brought(w, Fit.None) else Brought(w, Fit.Sure, it) }
        val id = w.video
        if (id != null) {
            if (w.title.isNotBlank()) return Brought(w, Fit.Sure, Track(id, w.title, listOf(Ref(w.artist)), w.album.ifBlank { null }?.let { Ref(it) }, "https://i.ytimg.com/vi/$id/hqdefault.jpg", w.seconds))
            // Google's playlist files hold nothing but the video.
            val t = video(id) ?: return Brought(w, Fit.None)
            return Brought(w.copy(title = t.title, artist = t.artist, seconds = t.seconds), Fit.Sure, t)
        }
        val found = seek(w); val best = found.firstOrNull()
        return if (best == null || best.fit == Fit.None) Brought(w, Fit.None, others = found.take(6).map { it.track }) else Brought(w, best.fit, best.track, found.drop(1).take(5).map { it.track })
    }

    /** The user's own word on a song: another one, the one that was found, or none. It counts wherever the same line stands. */
    fun settle(want: Import.Wanted, pick: Track?) {
        _state.update { s -> if (s.busy) s else s.copy(lists = s.lists.map { l -> if (l.rows.none { it.want == want }) l else l.copy(rows = l.rows.map { r -> if (r.want != want) r else r.copy(fit = if (pick == null) Fit.None else Fit.Sure, pick = pick, others = (listOfNotNull(r.pick) + r.others).distinctBy { it.id }.filter { it.id != pick?.id }) }) }) }
        later()
    }
    fun settleAll() { _state.update { s -> if (s.busy) s else s.copy(lists = s.lists.map { l -> l.copy(rows = l.rows.map { if (it.fit == Fit.Check) it.copy(fit = Fit.Sure) else it }) }) }; later() }

    /** The playlist that an earlier import of the same list made. */
    fun before(l: BroughtList): Playlist? = l.origin?.takeIf { !l.liked }?.let { o -> library.data.value.playlists.firstOrNull { it.origin == o } }

    /** Puts everything into the library. A list that was brought before gets what is new; no song stands twice in one list. */
    fun save(copies: Boolean = false) {
        val s = _state.value; if (s.busy || s.at == Bringing.Saved) return
        var added = 0; var skipped = 0; var last: String? = null
        for (l in s.chosen) {
            val all = l.rows.mapNotNull { it.pick }; val songs = all.distinctBy { it.id }; if (songs.isEmpty()) continue
            val old = if (copies) null else before(l)
            val have = (if (l.liked) library.data.value.liked else old?.tracks.orEmpty()).mapTo(HashSet()) { it.id }
            val fresh = songs.count { it.id !in have }; added += fresh; skipped += all.size - fresh
            when { l.liked -> library.likeAll(songs); old != null -> { library.addTo(old.id, songs); last = old.id }; else -> last = library.create(l.name, songs, imported = true, origin = l.origin).id }
        }
        if (added + skipped == 0) return
        _state.value = s.copy(at = Bringing.Saved, opened = last.takeIf { s.chosen.count { l -> l.rows.any { it.pick != null } } == 1 }, added = added, skipped = skipped, note = "")
        later()
    }
}
