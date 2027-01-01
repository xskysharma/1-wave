package app.bbmplay.data

import app.bbmplay.audio.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.*

@Serializable data class Playlist(val id: String, val name: String, val tracks: List<Track> = emptyList(), val made: Long = 0, val about: String = "", /** Brought from another service or a file. */ val imported: Boolean = false, /** Where an imported list came from: bringing it over again adds to it. */ val origin: String? = null, /** A picture the user chose for it. */ val art: String? = null)
/** Copies of one playlist that were put together, as they were before, so that it can be taken back. */
@Serializable data class Combined(val into: String, val originals: List<Playlist>)
@Serializable enum class Look { System, Dark, Black, Light, /** Warm off-white. */ Cream, /** Bluish off-white. */ Mist;
    /** Whether this look is dark, on a device that is dark itself or not. */
    fun night(system: Boolean) = when (this) { System -> system; Dark, Black -> true; Light, Cream, Mist -> false } }
/** [file] begins the names of the five weights that travel with the app; without one the device's own font is used. The names are kept in the library file. */
@Serializable enum class AppFont(val label: String, val about: String, val file: String? = null) {
    Wave("Figtree", word("1-wave's own"), "figtree"), Jakarta("Plus Jakarta Sans", word("Modern and open"), "plusjakartasans"),
    Manrope("Manrope", word("Clean and even"), "manrope"), DmSans("DM Sans", word("Soft and round"), "dmsans"),
    Outfit("Outfit", word("Bold shapes"), "outfit"), Poppins("Poppins", word("Hindi letters too"), "poppins"),
    Inter("Inter", word("Made for screens")), Serif("Literata", word("Serif, like a book"), "literata"),
    Mono("JetBrains Mono", word("Every letter as wide"), "jetbrainsmono"), Sans(word("Device font"), word("As in your settings"))
}
@Serializable enum class Stage(val label: String) { Cover(word("Cover")), Vinyl(word("Record")), Orbit(word("Orbit")) }
@Serializable enum class Quality(val label: String) { Best(word("Best")), Balanced(word("Balanced")), Saver(word("Data saver")) }
@Serializable enum class DnsMode(val label: String) {
    System(word("System")), Cloudflare("Cloudflare (HTTPS)"), Google("Google (HTTPS)")
}
@Serializable
data class Settings(
    val look: Look = Look.System, val accent: Long? = null, val stage: Stage = Stage.Cover, val motion: Boolean = true, val glass: Boolean = true, val navigationGlass: Boolean = true, val touch3d: Boolean = true,
    val quality: Quality = Quality.Best, val mobile: Quality = Quality.Balanced, val downloads: Quality = Quality.Best, val downloadWifi: Boolean = true,
    /** Where songs are kept (empty: the music folder), and how many arrive side by side. */
    val downloadPlace: String = "", val downloadMany: Int = 2,
    val autoplay: Boolean = true, val volume: Float = 1f, val cacheMb: Int = 1024, val hideExplicit: Boolean = false, val region: String? = null, val language: String? = null,
    val musicFolders: List<String> = emptyList(), val chosenFoldersOnly: Boolean = false, val serverHost: String = "", val serverUser: String = "", val updates: Boolean = true, val updateLoad: Boolean = true, val lyricsSize: Float = 1f, val lyricsOffset: Int = 0, val letters: Letters = Letters.Own,
    val scale: Float = 1f, val welcomed: Boolean = false, val favouriteArtists: List<Card> = emptyList(), val skipTalk: Boolean = true, val slim: Boolean = false,
    /** The line being sung on the lock screen, missing covers looked up, and the small player when the app is left. */
    val lockLyrics: Boolean = false, val playerLyrics: Boolean = false, val lockPlayer: Boolean = true, val lockAsked: Boolean = false, val findCovers: Boolean = true, val autoFloat: Boolean = false, val floatShape: Int = 0,
    /** In the car: a sound of its own (the name of a preset or of an own sound), music that goes on by itself, and what the sound was before. */
    val carSound: String = "", val carPlay: Boolean = false, val homeSound: SoundSettings? = null, val learns: Boolean = true, val kiss: Boolean = true,
    val appFont: AppFont = AppFont.Wave,
    val dns: DnsMode = DnsMode.System,
    /** Liked songs are downloaded by themselves; the screen stays on while words run; lyrics also in another language, and in which (empty: the device's); a server of one's own for the listening diary. */
    val keepLiked: Boolean = false, val lyricsAwake: Boolean = true, val translate: Boolean = false, val translateTo: String = "", val translateOnly: Boolean = false, val listenHost: String = "",
    /** In a large window: the song and what comes next in a column of their own, and the sidebar drawn together to its icons. */
    val songPanel: Boolean = false, val slimSidebar: Boolean = false,
    /** What stood in that column last, for the tab that brings it back: song, lyrics or queue. */
    val lastPanel: String = "song",
    /** On a phone: the music ends when the app is swiped out of the recent apps. */
    val stopSwept: Boolean = false,
    /** Similar songs also follow playlists, albums and other lists that were chosen; [autoplay] alone means single songs. */
    val listsGoOn: Boolean = false,
    /** The languages suggested songs may be in, as codes; empty means all. */
    val tongues: List<String> = emptyList(),
)
/** A sound of the user's own, under a name. */
@Serializable data class OwnSound(val name: String, val sound: SoundSettings)
@Serializable
data class MasterRestore(val quality: Quality, val mobile: Quality, val downloads: Quality, val sound: SoundSettings)

@Serializable
data class LibraryData(
    val liked: List<Track> = emptyList(), val playlists: List<Playlist> = emptyList(), val saved: List<Card> = emptyList(), val recent: List<Track> = emptyList(),
    val downloads: Map<String, Downloaded> = emptyMap(), val stations: List<Track> = emptyList(), val searches: List<String> = emptyList(), val hidden: Set<String> = emptySet(),
    val sound: SoundSettings = SoundSettings(), val settings: Settings = Settings(), val curves: List<EqCurve> = emptyList(), val sounds: List<OwnSound> = emptyList(),
    val queue: List<Track> = emptyList(), val queueIndex: Int = 0, val queueFrom: String = "", val queuePosition: Long = 0, val repeat: Repeat = Repeat.Off, val details: Map<String, Track> = emptyMap(),
    /** Downloads that have not arrived yet. */
    val waiting: List<Track> = emptyList(),
    /** Songs that were left soon after they began: stations learn from them. */
    val passed: List<Passed> = emptyList(),
    val masterRestore: MasterRestore? = null, val queueOnce: Boolean = false, /** Whether similar songs may follow what is in the queue. */ val queueOpen: Boolean = false,
    /** The language of songs, and under "a:name" of singers, as the user set it; and of songs whose lyrics told. */
    val tongues: Map<String, String> = emptyMap(), val sung: Map<String, String> = emptyMap(),
    val queuedSongs: List<Track> = emptyList(),
    /** How the playlists stand in the library. */
    val playlistGrid: Boolean = true, val playlistSort: Int = 0,
    /** Copies left by older versions are put together once; [combined] keeps them until the user has seen it. */
    val playlistsTidied: Boolean = false, val combined: List<Combined> = emptyList(),
    /** How the songs of a list are sorted, by the list's name; lists that stand as they are kept are not in here. */
    val orders: Map<String, String> = emptyMap(),
    /** Downloads that were removed a moment ago: their files go once it can't be taken back any more. */
    val leaving: List<Downloaded> = emptyList(),
)
@Serializable data class Downloaded(val track: Track, val file: String, val size: Long, val codec: String, val kbps: Int, val at: Long)
/** One listening: short names, because there are many. */
@Serializable data class Play(val t: Long, val s: Int, val i: String, val n: String, val a: String, val ai: String? = null, val p: String? = null, /** How long the song is. */ val l: Int = 0, /** Its album and where that is found, since 2.0.25. */ val al: String? = null, val ad: String? = null)

/** Everything that is the user's. It stays in plain files on this device. */
internal enum class SongReaction { Like, Unlike, Hide }

class Library(private val dir: File, private val scope: CoroutineScope) {
    // Each active window sees the action once. Never replay it after restoring a window or library.
    private val events = MutableSharedFlow<SongReaction>(extraBufferCapacity = 8,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    internal val reactions = events.asSharedFlow()
    private val file = File(dir, "library.json"); private val plays = File(dir, "plays.jsonl"); private val loud = File(dir, "loudness.json")
    private val _data: MutableStateFlow<LibraryData>
    val data: StateFlow<LibraryData> get() = _data
    private val _history = MutableStateFlow<List<Play>>(emptyList()); val history: StateFlow<List<Play>> = _history
    private val levels = java.util.concurrent.ConcurrentHashMap<String, Double>()
    private val dirty = Channel<Unit>(Channel.CONFLATED)
    /** Where the song is. It changes all the time and concerns no page, so it only joins the rest in the file. */
    @Volatile private var spot = 0L
    /** The place in the song has a small file of its own: it changes every few seconds, the library doesn't. */
    @Serializable private data class Spot(val song: String, val ms: Long)
    private val spots = File(dir, "spot.json")
    private var written: LibraryData? = null; @Volatile private var heardLevels = false
    /** Whether the last attempt to write the library came to nothing: a full disk, a folder that is locked. */
    private val _unsaved = MutableStateFlow(false); val unsaved: StateFlow<Boolean> = _unsaved

    init {
        dir.mkdirs()
        _data = MutableStateFlow(read(file) ?: read(File(dir, "library.new")) ?: read(File(dir, "library.old")) ?: LibraryData()); spot = _data.value.queuePosition
        runCatching { json.decodeFromString<Spot>(spots.readText()) }.getOrNull()?.let { s -> val d = _data.value
            if (d.queue.getOrNull(d.queueIndex)?.id == s.song) { spot = s.ms; _data.value = d.copy(queuePosition = s.ms) } }
        if (!_data.value.playlistsTidied) change { d -> val (lists, put) = combineCopies(d.playlists); d.copy(playlists = lists, combined = d.combined + put, playlistsTidied = true) }
        Net.configureDns(_data.value.settings)
        scope.launch(Dispatchers.IO) {
            val before = runCatching { plays.useLines { l -> l.mapNotNull { runCatching { json.decodeFromString<Play>(it) }.getOrNull() }.toList() } }.getOrDefault(emptyList()).takeLast(60_000)
            _history.update { now -> if (now.isEmpty()) before else (before + now).distinctBy { it.t to it.i } }
            runCatching { levels.putAll(json.decodeFromString<Map<String, Double>>(loud.readText())) }
        }
        scope.launch(Dispatchers.IO) { for (x in dirty) { delay(400); if (!save()) { delay(10_000); dirty.trySend(Unit) } } }
    }
    private fun read(f: File) = runCatching { json.decodeFromString<LibraryData>(f.readText()) }.getOrNull()
    /** Written beside the old file and then swapped: a power cut never leaves half a library. Says whether everything is on the disk. */
    @Synchronized fun save(): Boolean {
        val now = _data.value; val at = spot
        val ok = runCatching {
            if (now !== written) {
                val tmp = File(dir, "library.new"); java.io.FileOutputStream(tmp).use { it.write(json.encodeToString(now.copy(queuePosition = at)).toByteArray()); it.fd.sync() }
                if (file.exists()) runCatching { swap(file, File(dir, "library.old")) }
                swap(tmp, file); written = now
            }
            now.queue.getOrNull(now.queueIndex)?.let { put(spots, json.encodeToString(Spot(it.id, at))) }
            if (heardLevels) { heardLevels = false; runCatching { put(loud, json.encodeToString(levels.toMap())) }.onFailure { heardLevels = true; throw it } }
        }.onFailure { if (!_unsaved.value) System.err.println("The library was not saved: $it") }.isSuccess
        _unsaved.value = !ok
        return ok
    }
    private fun put(f: File, text: String) { val n = File(f.path + ".new"); n.writeText(text); swap(n, f) }
    /** Windows doesn't rename over a file that exists, and a virus scanner may hold one for a moment. */
    private fun swap(from: File, to: File) {
        for (i in 0..3) try { java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); return }
            catch (e: java.io.IOException) { if (i == 3) throw e; Thread.sleep(40L shl i) }
    }
    private inline fun change(f: (LibraryData) -> LibraryData) { _data.update(f); dirty.trySend(Unit) }

    fun rememberDetails(found: List<Track>) = change { state ->
        val merged = LinkedHashMap(state.details)
        for (t in found) { merged.remove(t.id); merged[t.id] = t }
        while (merged.size > 12000) merged.remove(merged.keys.first())
        state.copy(details = merged)
    }
    fun settings(f: (Settings) -> Settings) {
        change { it.copy(settings = f(it.settings)) }
        Net.configureDns(_data.value.settings)
    }
    fun toggleMaster() = change { d ->
        val s = d.settings
        val saved = d.masterRestore
        if (saved == null) d.copy(
            masterRestore = MasterRestore(s.quality, s.mobile, s.downloads, d.sound),
            settings = s.copy(quality = Quality.Best, mobile = Quality.Best, downloads = Quality.Best),
            sound = d.sound.copy(on = false, even = false, pure = true, speed = 1f, pitch = 1f,
                crossfade = 0, skipSilence = false, automix = false)
        ) else d.copy(masterRestore = null, sound = saved.sound,
            settings = s.copy(quality = saved.quality, mobile = saved.mobile, downloads = saved.downloads))
    }
    fun sound(f: (SoundSettings) -> SoundSettings) = change { it.copy(sound = f(it.sound)) }
    fun like(t: Track) {
        val after = _data.updateAndGet { d ->
            if (d.liked.any { it.id == t.id }) d.copy(liked = d.liked.filter { it.id != t.id }) else d.copy(liked = listOf(t) + d.liked, hidden = d.hidden - t.id)
        }
        dirty.trySend(Unit)
        if (after.settings.kiss)
            events.tryEmit(if (after.liked.firstOrNull()?.id == t.id) SongReaction.Like else SongReaction.Unlike)
    }
    /** Takes the likes back from many songs at once, without a reaction for each. */
    fun unlike(ids: Set<String>) = change { d -> d.copy(liked = d.liked.filter { it.id !in ids }) }
    /** Puts likes back where they were in [before]; songs liked since then stay on top. */
    fun relike(before: List<Track>) = change { d -> val had = before.mapTo(HashSet()) { it.id }; d.copy(liked = d.liked.filter { it.id !in had } + before) }
    fun isLiked(id: String) = data.value.liked.any { it.id == id }
    fun keep(c: Card) = change { d -> d.copy(saved = if (d.saved.any { it.id == c.id }) d.saved.filter { it.id != c.id } else listOf(c) + d.saved) }
    /** A station that was typed in, first among yours, or in the place of [old]. */
    fun ownStation(t: Track, old: Track? = null) = change { d -> val at = d.stations.indexOfFirst { it.id == (old ?: t).id }; val rest = d.stations.filter { it.id != t.id && it.id != old?.id }; d.copy(stations = rest.toMutableList().apply { add(at.coerceIn(0, size), t) }) }
    fun station(t: Track) = change { d -> d.copy(stations = if (d.stations.any { it.id == t.id }) d.stations.filter { it.id != t.id } else listOf(t) + d.stations) }
    /** Dislikes a song, or takes the dislike back. It then stays out of recommendations, and is no longer a liked song. */
    fun hide(id: String) {
        val after = _data.updateAndGet { d -> if (id in d.hidden) d.copy(hidden = d.hidden - id) else d.copy(hidden = d.hidden + id, liked = d.liked.filter { it.id != id }) }
        dirty.trySend(Unit)
        if (after.settings.kiss && id in after.hidden) events.tryEmit(SongReaction.Hide)
    }
    fun searched(q: String) = change { d -> d.copy(searches = (listOf(q) + d.searches.filter { !it.equals(q, true) }).take(20)) }
    fun forgetSearch(q: String?) = change { d -> d.copy(searches = if (q == null) emptyList() else d.searches - q) }
    fun create(name: String, tracks: List<Track> = emptyList(), imported: Boolean = false, origin: String? = null): Playlist { val p = Playlist(java.util.UUID.randomUUID().toString(), name.trim().ifEmpty { "My playlist" }, tracks, System.currentTimeMillis(), imported = imported, origin = origin); change { it.copy(playlists = listOf(p) + it.playlists) }; return p }
    fun playlist(id: String, f: (Playlist) -> Playlist) = change { d -> d.copy(playlists = d.playlists.map { if (it.id == id) f(it) else it }) }
    /** Songs liked elsewhere. They stand behind the ones liked here. */
    fun likeAll(t: List<Track>) = change { d -> val have = d.liked.mapTo(HashSet()) { it.id }; d.copy(liked = d.liked + t.filter { have.add(it.id) }, hidden = d.hidden - have) }
    fun addTo(id: String, t: List<Track>) = playlist(id) { p -> val have = p.tracks.mapTo(HashSet()) { it.id }; p.copy(tracks = p.tracks + t.filter { it.id !in have }) }
    /** Gives a playlist a picture of its own, or takes it away. */
    fun picture(id: String, art: String?) { val old = data.value.playlists.firstOrNull { it.id == id }?.art; change { d -> d.copy(playlists = d.playlists.map { if (it.id == id) it.copy(art = art) else it }) }; if (old != art) scope.launch(Dispatchers.IO) { OwnCovers.drop(old) } }
    fun delete(id: String) = delete(setOf(id))
    /** Removes playlists, and saved ones from elsewhere, completely. Their own pictures go a little later, for as long as it can be taken back. */
    fun delete(ids: Set<String>) { val l = data.value.playlists.filter { it.id in ids }.mapNotNull { it.art }; remove(ids); if (l.isNotEmpty()) scope.launch(Dispatchers.IO) { delay(app.bbmplay.UNDO + 1500); val used = data.value.playlists.mapTo(HashSet()) { it.art }; l.forEach { if (it !in used) OwnCovers.drop(it) } } }
    private fun remove(ids: Set<String>) = change { d -> d.copy(playlists = d.playlists.filter { it.id !in ids }, saved = d.saved.filter { it.id !in ids }, combined = d.combined.filter { it.into !in ids }) }
    fun arrangePlaylists(grid: Boolean = data.value.playlistGrid, sort: Int = data.value.playlistSort) = change { it.copy(playlistGrid = grid, playlistSort = sort) }
    fun order(list: String, by: String?) = change { d -> d.copy(orders = if (by == null) d.orders - list else (d.orders - list + (list to by)).let { m -> if (m.size > 400) m.entries.drop(m.size - 400).associate { it.key to it.value } else m }) }
    /** Puts what was taken from the user's lists back where it was in [was]; everything that changed since then stays. */
    fun undelete(was: LibraryData, ids: Set<String>) = change { d -> d.copy(playlists = putBack(was.playlists, d.playlists, ids) { it.id }, saved = putBack(was.saved, d.saved, ids) { it.id }, combined = d.combined + was.combined.filter { it.into in ids && it !in d.combined }) }
    fun takeOut(list: String, ids: Set<String>) = playlist(list) { p -> p.copy(tracks = p.tracks.filter { it.id !in ids }) }
    fun putIn(was: Playlist, ids: Set<String>) = playlist(was.id) { p -> p.copy(tracks = putBack(was.tracks, p.tracks, ids) { it.id }) }
    fun keepCombined() = change { it.copy(combined = emptyList()) }
    fun separateCombined() = change { d -> d.copy(playlists = separate(d.playlists, d.combined), combined = emptyList()) }
    fun downloaded(d: Downloaded) = change { it.copy(downloads = it.downloads + (d.track.id to d)) }
    fun waiting(l: List<Track>) = change { it.copy(waiting = l) }
    /** Takes downloads off the list. They wait in [LibraryData.leaving] until [gone] or [takeBack]. */
    fun leave(ids: Set<String>) = change { d -> d.copy(downloads = d.downloads - ids, leaving = d.leaving + ids.mapNotNull { d.downloads[it] }) }
    fun takeBack(files: Set<String>) = change { d -> d.copy(downloads = d.downloads + d.leaving.filter { it.file in files && it.track.id !in d.downloads }.associateBy { it.track.id }, leaving = d.leaving.filter { it.file !in files || it.track.id in d.downloads }) }
    fun gone(files: Set<String>) = change { d -> d.copy(leaving = d.leaving.filter { it.file !in files }) }
    fun keepSound(name: String, s: SoundSettings) = change { d -> d.copy(sounds = d.sounds.filter { it.name != name } + OwnSound(name, s)) }
    fun dropSound(name: String) = change { d -> d.copy(sounds = d.sounds.filter { it.name != name }) }
    fun keepCurve(c: EqCurve) = change { d -> d.copy(curves = listOf(c) + d.curves.filter { it.name != c.name }) }
    fun editQueued(edit: (List<Track>) -> List<Track>) = change { d ->
        d.copy(queuedSongs = edit(d.queuedSongs))
    }
    fun keepQueue(q: QueueState, ms: Long) { spot = ms; dirty.trySend(Unit); change { d -> val from = (q.index - 40).coerceAtLeast(0); d.copy(queue = q.tracks.drop(from).take(KEPT), queueIndex = (q.index - from).coerceAtLeast(0), queueFrom = q.from, repeat = q.repeat, queueOnce = q.once, queueOpen = q.open) } }

    fun played(t: Track) = change { d -> d.copy(recent = (listOf(t) + d.recent.filter { it.id != t.id }).take(200)) }
    fun listened(t: Track, seconds: Int) {
        val p = Play(System.currentTimeMillis(), seconds, t.id, t.title, t.artists.firstOrNull()?.name.orEmpty(), t.artists.firstOrNull()?.id, t.art, t.seconds, t.album?.name?.takeIf { it.isNotBlank() }, t.album?.id)
        _history.update { it + p }; scope.launch(Dispatchers.IO) { runCatching { synchronized(plays) { plays.appendText(json.encodeToString(p) + "\n") } } }
    }
    fun passed(t: Track) = change { d -> d.copy(passed = (d.passed + Passed(System.currentTimeMillis(), t.id, t.artists.firstOrNull()?.name.orEmpty())).takeLast(800)) }
    fun taste() = Taste(if (data.value.settings.learns) history.value else emptyList(), data.value)
    fun clearHistory() { _history.value = emptyList(); scope.launch(Dispatchers.IO) { synchronized(plays) { plays.delete() } }; change { it.copy(recent = emptyList(), passed = emptyList()) } }
    fun tongue(t: Track): Clue? = Tongues.of(t, data.value)
    /** Sets the language of a song or, by [Tongues.singer], of all songs of a singer; null takes it back. */
    fun setTongue(key: String, x: Tongue?) = change { d -> d.copy(tongues = if (x == null) d.tongues - key else d.tongues + (key to x.code)) }
    /** The lyrics of a song told its language. */
    fun sung(id: String, code: String) { if (data.value.sung[id] == code) return; change { d -> var m = d.sung - id + (id to code); if (m.size > 6000) m = m.entries.drop(1000).associate { it.key to it.value }; d.copy(sung = m) } }
    fun loudness(id: String) = levels[id]
    fun measured(id: String, lufs: Double) { levels[id] = lufs; heardLevels = true; dirty.trySend(Unit) }

    /** Whether this is the cover of a song that was heard. Looking back, singers come with one of these. */
    fun isCover(url: String): Boolean { val base = url.substringBefore("=w").substringBefore("=s"); return history.value.any { it.p?.startsWith(base) == true } || data.value.recent.any { it.art?.startsWith(base) == true } }
    // ---- looking back
    data class Top(val name: String, val sub: String, val art: String?, val id: String?, val plays: Int, val seconds: Int)
    data class Look(val seconds: Int, val plays: Int, val songs: List<Top>, val artists: List<Top>, val hours: List<Int>, val days: Map<LocalDate, Int>, val streak: Int, val fresh: Int)
    fun lookBack(from: Long, zone: ZoneId = ZoneId.systemDefault()): Look {
        val all = history.value; val l = all.filter { it.t >= from }; val before = all.asSequence().filter { it.t < from }.mapTo(HashSet()) { it.a }
        val hours = IntArray(24); val days = HashMap<LocalDate, Int>()
        for (p in l) { val z = Instant.ofEpochMilli(p.t).atZone(zone); hours[z.hour] += p.s; days.merge(z.toLocalDate(), p.s, Int::plus) }
        val songs = l.groupBy { it.i }.values.map { g -> Top(g[0].n, g[0].a, g.last().p, g[0].i, g.size, g.sumOf { it.s }) }.sortedByDescending { it.seconds }
        val artists = l.filter { it.a.isNotEmpty() }.groupBy { it.a }.values.map { g -> Top(g[0].a, songCount(g.distinctBy { it.i }.size), g.last().p, g.firstNotNullOfOrNull { it.ai }, g.size, g.sumOf { it.s }) }.sortedByDescending { it.seconds }
        // A streak does not end where the chosen time begins.
        val ever = all.mapTo(HashSet()) { Instant.ofEpochMilli(it.t).atZone(zone).toLocalDate() }
        var streak = 0; var d = LocalDate.now(zone); if (d !in ever) d = d.minusDays(1); while (d in ever) { streak++; d = d.minusDays(1) }
        return Look(l.sumOf { it.s }, l.size, songs, artists, hours.toList(), days, streak, artists.count { it.name !in before })
    }

    // ---- backup
    @Serializable private data class Backup(val app: String = "1-wave", val made: Long = 0, val library: LibraryData, val plays: List<Play> = emptyList())
    fun export(): String = json.encodeToString(Backup("1-wave", System.currentTimeMillis(), data.value.copy(downloads = emptyMap(), leaving = emptyList(), waiting = emptyList(), queue = emptyList()), history.value))
    /** Adds what the backup has and this device lacks; nothing here is taken away. */
    fun import(text: String): Int {
        val b = json.decodeFromString<Backup>(text); val o = b.library
        val before = data.value.let { it.liked.size + it.playlists.size + it.saved.size }
        val here = data.value.playlists.mapTo(HashSet()) { it.id }
        change { d -> d.copy(
            liked = (d.liked + o.liked.filter { it.id !in d.hidden }).distinctBy { it.id }, queuedSongs = d.queuedSongs.ifEmpty { o.queuedSongs }, masterRestore = o.masterRestore, saved = (d.saved + o.saved).distinctBy { it.id }, stations = (d.stations + o.stations).distinctBy { it.id }, recent = (d.recent + o.recent).distinctBy { it.id }.take(200),
            playlists = d.playlists.map { p -> o.playlists.firstOrNull { it.id == p.id }?.let { q -> p.copy(tracks = (p.tracks + q.tracks).distinctBy { it.id }) } ?: p } + o.playlists.filter { q -> d.playlists.none { it.id == q.id } }.map { if (OwnCovers.file(it.art)?.isFile == true) it else it.copy(art = null) },
            curves = (d.curves + o.curves).distinctBy { it.name }, sounds = (d.sounds + o.sounds).distinctBy { it.name }, tongues = o.tongues + d.tongues, sung = o.sung + d.sung, sound = o.sound, settings = o.settings.copy(musicFolders = d.settings.musicFolders, chosenFoldersOnly = d.settings.chosenFoldersOnly, downloadPlace = d.settings.downloadPlace, volume = d.settings.volume, homeSound = d.settings.homeSound, dns = d.settings.dns, translate = d.settings.translate, translateOnly = d.settings.translateOnly, listenHost = d.settings.listenHost), hidden = d.hidden + (o.hidden - d.liked.mapTo(HashSet()) { it.id })) }
        // An older backup may bring its copies along.
        change { d -> val (lists, put) = combineCopies(d.playlists) { it.id !in here }; d.copy(playlists = lists, combined = d.combined + put) }
        // Importing a backup never opts this device into a third-party resolver.
        Net.configureDns(_data.value.settings)
        val have = history.value.mapTo(HashSet()) { it.t }; val add = b.plays.filter { it.t !in have }
        if (add.isNotEmpty()) { _history.value = (history.value + add).sortedBy { it.t }; scope.launch(Dispatchers.IO) { synchronized(plays) { plays.writeText(history.value.joinToString("\n", postfix = "\n") { json.encodeToString(it) }) } } }
        return data.value.let { it.liked.size + it.playlists.size + it.saved.size } - before
    }
}

/** [now] with those of [ids] that are missing, each behind the one it stood behind in [was]. */
internal fun <T> putBack(was: List<T>, now: List<T>, ids: Set<String>, key: (T) -> String): List<T> {
    val out = now.toMutableList(); val here = now.mapTo(HashSet(), key); var at = 0
    for (x in was) { val k = key(x); if (k in here) { val i = out.indexOfFirst { key(it) == k }; if (i >= 0) at = i + 1 } else if (k in ids) { out.add(at++, x); here += k } }
    return out
}

/** How much of a queue outlasts the app: long playlists are to go on with their own songs. */
private const val KEPT = 1500

internal fun songCount(size: Int) = if (size == 1) tr("1 song") else tr("{0} songs", size)

/** Older versions saved a searched queue under the name "Search": it is called after its first song. */
internal fun playlistTitle(list: Playlist): String = if (list.name.trim().equals("Search", true))
    list.tracks.firstOrNull()?.title?.takeIf { it.isNotBlank() }?.let { tr("{0} mix", it) } ?: tr("Saved mix") else list.name

/** The same playlist saved twice: one name, and the same beginning or at least half of the shorter one in common. */
internal fun isCopy(a: Playlist, b: Playlist): Boolean {
    if (a.tracks.isEmpty() || b.tracks.isEmpty() || !playlistTitle(a).trim().equals(playlistTitle(b).trim(), true)) return false
    if (a.tracks[0].id == b.tracks[0].id) return true
    val x = a.tracks.mapTo(HashSet()) { it.id }; val y = b.tracks.mapTo(HashSet()) { it.id }
    return x.count { it in y } * 2 >= minOf(x.size, y.size)
}

/** Puts copies together into the longest of them. Every song of every copy is kept. [fresh]: only groups with such a list are touched. */
internal fun combineCopies(lists: List<Playlist>, fresh: (Playlist) -> Boolean = { true }): Pair<List<Playlist>, List<Combined>> {
    val groups = ArrayList<MutableList<Playlist>>()
    for (l in lists) (groups.firstOrNull { g -> g.any { isCopy(it, l) } } ?: ArrayList<Playlist>().also { groups += it }) += l
    val put = ArrayList<Combined>()
    val out = groups.flatMap { g ->
        if (g.size == 1 || g.none(fresh)) return@flatMap g
        val base = g.maxBy { it.tracks.size }; val have = base.tracks.mapTo(HashSet()) { it.id }
        put += Combined(base.id, g.toList())
        listOf(base.copy(name = playlistTitle(base), tracks = base.tracks + (g - base).flatMap { it.tracks }.filter { have.add(it.id) },
            art = base.art ?: g.firstNotNullOfOrNull { it.art }, made = g.maxOf { it.made }, about = base.about.ifBlank { g.firstOrNull { it.about.isNotBlank() }?.about.orEmpty() }, imported = g.any { it.imported }))
    }
    return out to put
}
/** The way back. Songs that were added to the combined playlist since then stay in it. */
internal fun separate(lists: List<Playlist>, put: List<Combined>): List<Playlist> = lists.flatMap { l ->
    val c = put.lastOrNull { it.into == l.id } ?: return@flatMap listOf(l)
    val had = c.originals.flatMapTo(HashSet()) { o -> o.tracks.map { it.id } }
    c.originals.map { o -> if (o.id == l.id) o.copy(tracks = o.tracks + l.tracks.filter { it.id !in had }) else o }
}

// Presentation only. Old queues keep their identifiers, contents and editable names.
internal fun playlistTitles(lists: List<Playlist>): Map<String, String> {
    val used = hashSetOf<String>()
    val sequence = hashMapOf<String, Int>()
    return lists.associate { list ->
        val base = playlistTitle(list)
        var n = sequence[base] ?: 1
        var name = base
        while (!used.add(name.lowercase())) { n++; name = "$base ($n)" }
        sequence[base] = n
        list.id to name
    }
}

internal fun distinctQueues(lists: List<Playlist>): List<Playlist> {
    val seen = HashSet<List<String>>()
    return lists.filter { pl ->
        !pl.name.trim().equals("Search", true) || pl.tracks.isEmpty() || pl.about.isNotBlank() ||
            seen.add(pl.tracks.map { it.id })
    }
}