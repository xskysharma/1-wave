package app.bbmplay.data

import app.bbmplay.audio.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.*

@Serializable data class Playlist(val id: String, val name: String, val tracks: List<Track> = emptyList(), val made: Long = 0, val about: String = "")
@Serializable enum class Look { System, Dark, Black, Light }
@Serializable enum class AppFont(val label: String) {
    Wave("1-wave (Figtree)"), Inter("Inter"), Sans("System sans"), Serif("Serif"), Mono("Monospace")
}
@Serializable enum class Stage { Cover, Vinyl, Orbit }
@Serializable enum class Quality(val label: String) { Best("Best"), Balanced("Balanced"), Saver("Data saver") }
@Serializable enum class DnsMode(val label: String) {
    System("System"), Cloudflare("Cloudflare (HTTPS)"), Google("Google (HTTPS)")
}
@Serializable
data class Settings(
    val look: Look = Look.System, val accent: Long? = null, val stage: Stage = Stage.Cover, val motion: Boolean = true, val glass: Boolean = true, val touch3d: Boolean = true,
    val quality: Quality = Quality.Best, val mobile: Quality = Quality.Balanced, val downloads: Quality = Quality.Best, val downloadWifi: Boolean = true,
    /** Where songs are kept (empty: the music folder), and how many arrive side by side. */
    val downloadPlace: String = "", val downloadMany: Int = 2,
    val autoplay: Boolean = true, val volume: Float = 1f, val cacheMb: Int = 1024, val hideExplicit: Boolean = false, val region: String? = null, val language: String? = null,
    val musicFolders: List<String> = emptyList(), val serverHost: String = "", val serverUser: String = "", val updates: Boolean = true, val updateLoad: Boolean = true, val lyricsSize: Float = 1f, val lyricsOffset: Int = 0, val letters: Letters = Letters.Own,
    val scale: Float = 1f, val welcomed: Boolean = false, val skipTalk: Boolean = true, val slim: Boolean = false,
    /** The line being sung on the lock screen, missing covers looked up, and the small player when the app is left. */
    val lockLyrics: Boolean = false, val playerLyrics: Boolean = false, val lockPlayer: Boolean = true, val lockAsked: Boolean = false, val findCovers: Boolean = true, val autoFloat: Boolean = false, val floatShape: Int = 0,
    /** In the car: a sound of its own (the name of a preset or of an own sound), music that goes on by itself, and what the sound was before. */
    val carSound: String = "", val carPlay: Boolean = false, val homeSound: SoundSettings? = null, val learns: Boolean = true, val kiss: Boolean = true,
    val appFont: AppFont = AppFont.Wave,
    val dns: DnsMode = DnsMode.System,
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
    val masterRestore: MasterRestore? = null, val queueOnce: Boolean = false,
    val queuedSongs: List<Track> = emptyList(),
)
@Serializable data class Downloaded(val track: Track, val file: String, val size: Long, val codec: String, val kbps: Int, val at: Long)
/** One listening: short names, because there are many. */
@Serializable data class Play(val t: Long, val s: Int, val i: String, val n: String, val a: String, val ai: String? = null, val p: String? = null, /** How long the song is. */ val l: Int = 0)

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

    init {
        dir.mkdirs()
        // library.new is the last save that was fully written but not yet
        // swapped in: a valid recovery copy when library.json is missing or
        // corrupt. library.old is the previous good save.
        _data = MutableStateFlow(read(file) ?: read(File(dir, "library.new")) ?: read(File(dir, "library.old")) ?: LibraryData()); spot = _data.value.queuePosition
        Net.configureDns(_data.value.settings)
        scope.launch(Dispatchers.IO) {
            _history.value = runCatching { plays.useLines { l -> l.mapNotNull { runCatching { json.decodeFromString<Play>(it) }.getOrNull() }.toList() } }.getOrDefault(emptyList()).takeLast(60_000)
            runCatching { levels.putAll(json.decodeFromString<Map<String, Double>>(loud.readText())) }
        }
        scope.launch(Dispatchers.IO) { for (x in dirty) { delay(400); runCatching { save() }.onFailure { it.printStackTrace() } } }
    }
    private fun read(f: File) = runCatching { json.decodeFromString<LibraryData>(f.readText()) }.getOrNull()
    /** Written beside the old file and then swapped: a power cut never leaves half a library.
     * A failed rename is an error, not a silent no-op: it is thrown so the
     * app's CoroutineExceptionHandler reports it instead of the library
     * quietly never being saved. The previous good copy stays in library.old
     * (and the just-written copy in library.new) for the next start. */
    @Synchronized fun save() {
        val tmp = File(dir, "library.new"); tmp.writeText(json.encodeToString(_data.value.copy(queuePosition = spot)))
        if (file.exists()) { val old = File(dir, "library.old"); old.delete(); if (!file.renameTo(old)) throw java.io.IOException("Could not back up the library") }
        if (!tmp.renameTo(file)) throw java.io.IOException("Could not save the library")
        loud.writeText(json.encodeToString(levels.toMap()))
    }
    private inline fun change(f: (LibraryData) -> LibraryData) { _data.update(f); dirty.trySend(Unit) }

    /** What was found out about one of the user's own files; nothing found is remembered as well. */
    fun detail(t: Track) = change { it.copy(details = (if (it.details.size > 4000) it.details.entries.drop(500).associate { e -> e.toPair() } else it.details) + (t.id to t)) }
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
                crossfade = 0, skipSilence = false)
        ) else d.copy(masterRestore = null, sound = saved.sound,
            settings = s.copy(quality = saved.quality, mobile = saved.mobile, downloads = saved.downloads))
    }
    fun sound(f: (SoundSettings) -> SoundSettings) = change { it.copy(sound = f(it.sound)) }
    fun like(t: Track) {
        val after = _data.updateAndGet { d ->
            d.copy(liked = if (d.liked.any { it.id == t.id }) d.liked.filter { it.id != t.id } else listOf(t) + d.liked)
        }
        dirty.trySend(Unit)
        if (after.settings.kiss && after.settings.motion)
            events.tryEmit(if (after.liked.firstOrNull()?.id == t.id) SongReaction.Like else SongReaction.Unlike)
    }
    fun isLiked(id: String) = data.value.liked.any { it.id == id }
    fun keep(c: Card) = change { d -> d.copy(saved = if (d.saved.any { it.id == c.id }) d.saved.filter { it.id != c.id } else listOf(c) + d.saved) }
    fun station(t: Track) = change { d -> d.copy(stations = if (d.stations.any { it.id == t.id }) d.stations.filter { it.id != t.id } else listOf(t) + d.stations) }
    fun hide(id: String) {
        val after = _data.updateAndGet { d -> d.copy(hidden = if (id in d.hidden) d.hidden - id else d.hidden + id) }
        dirty.trySend(Unit)
        if (after.settings.kiss && after.settings.motion && id in after.hidden) events.tryEmit(SongReaction.Hide)
    }
    fun searched(q: String) = change { d -> d.copy(searches = (listOf(q) + d.searches.filter { !it.equals(q, true) }).take(20)) }
    fun forgetSearch(q: String?) = change { d -> d.copy(searches = if (q == null) emptyList() else d.searches - q) }
    fun create(name: String, tracks: List<Track> = emptyList()): Playlist { val p = Playlist(java.util.UUID.randomUUID().toString(), name.trim().ifEmpty { "My playlist" }, tracks, System.currentTimeMillis()); change { it.copy(playlists = listOf(p) + it.playlists) }; return p }
    fun playlist(id: String, f: (Playlist) -> Playlist) = change { d -> d.copy(playlists = d.playlists.map { if (it.id == id) f(it) else it }) }
    fun addTo(id: String, t: List<Track>) = playlist(id) { p -> val have = p.tracks.mapTo(HashSet()) { it.id }; p.copy(tracks = p.tracks + t.filter { it.id !in have }) }
    fun delete(id: String) = change { d -> d.copy(playlists = d.playlists.filter { it.id != id }) }
    fun downloaded(d: Downloaded) = change { it.copy(downloads = it.downloads + (d.track.id to d)) }
    fun waiting(l: List<Track>) = change { it.copy(waiting = l) }
    fun forgetDownload(id: String) = change { it.copy(downloads = it.downloads - id) }
    fun keepSound(name: String, s: SoundSettings) = change { d -> d.copy(sounds = d.sounds.filter { it.name != name } + OwnSound(name, s)) }
    fun dropSound(name: String) = change { d -> d.copy(sounds = d.sounds.filter { it.name != name }) }
    fun keepCurve(c: EqCurve) = change { d -> d.copy(curves = listOf(c) + d.curves.filter { it.name != c.name }) }
    fun editQueued(edit: (List<Track>) -> List<Track>) = change { d ->
        d.copy(queuedSongs = edit(d.queuedSongs))
    }
    fun keepQueue(q: QueueState, ms: Long) { spot = ms; dirty.trySend(Unit); change { d -> val from = (q.index - 40).coerceAtLeast(0); d.copy(queue = q.tracks.drop(from).take(240), queueIndex = (q.index - from).coerceAtLeast(0), queueFrom = q.from, repeat = q.repeat, queueOnce = q.once) } }

    fun played(t: Track) = change { d -> d.copy(recent = (listOf(t) + d.recent.filter { it.id != t.id }).take(200)) }
    fun listened(t: Track, seconds: Int) {
        val p = Play(System.currentTimeMillis(), seconds, t.id, t.title, t.artists.firstOrNull()?.name.orEmpty(), t.artists.firstOrNull()?.id, t.art, t.seconds)
        _history.update { it + p }; scope.launch(Dispatchers.IO) { runCatching { synchronized(plays) { plays.appendText(json.encodeToString(p) + "\n") } } }
    }
    fun passed(t: Track) = change { d -> d.copy(passed = (d.passed + Passed(System.currentTimeMillis(), t.id, t.artists.firstOrNull()?.name.orEmpty())).takeLast(800)) }
    fun taste() = Taste(if (data.value.settings.learns) history.value else emptyList(), data.value)
    fun clearHistory() { _history.value = emptyList(); scope.launch(Dispatchers.IO) { synchronized(plays) { plays.delete() } }; change { it.copy(recent = emptyList(), passed = emptyList()) } }
    fun loudness(id: String) = levels[id]
    fun measured(id: String, lufs: Double) { levels[id] = lufs; dirty.trySend(Unit) }

    // ---- looking back
    data class Top(val name: String, val sub: String, val art: String?, val id: String?, val plays: Int, val seconds: Int)
    data class Look(val seconds: Int, val plays: Int, val songs: List<Top>, val artists: List<Top>, val hours: List<Int>, val days: Map<LocalDate, Int>, val streak: Int, val fresh: Int)
    fun lookBack(from: Long, zone: ZoneId = ZoneId.systemDefault()): Look {
        val all = history.value; val l = all.filter { it.t >= from }; val before = all.asSequence().filter { it.t < from }.mapTo(HashSet()) { it.a }
        val hours = IntArray(24); val days = HashMap<LocalDate, Int>()
        for (p in l) { val z = Instant.ofEpochMilli(p.t).atZone(zone); hours[z.hour] += p.s; days.merge(z.toLocalDate(), p.s, Int::plus) }
        val songs = l.groupBy { it.i }.values.map { g -> Top(g[0].n, g[0].a, g.last().p, g[0].i, g.size, g.sumOf { it.s }) }.sortedByDescending { it.seconds }
        val artists = l.filter { it.a.isNotEmpty() }.groupBy { it.a }.values.map { g -> Top(g[0].a, "${g.distinctBy { it.i }.size} songs", g.last().p, g.firstNotNullOfOrNull { it.ai }, g.size, g.sumOf { it.s }) }.sortedByDescending { it.seconds }
        var streak = 0; var d = LocalDate.now(zone); if (d !in days) d = d.minusDays(1); while (d in days) { streak++; d = d.minusDays(1) }
        return Look(l.sumOf { it.s }, l.size, songs, artists, hours.toList(), days, streak, artists.count { it.name !in before })
    }

    // ---- backup
    @Serializable private data class Backup(val app: String = "1-wave", val made: Long = 0, val library: LibraryData, val plays: List<Play> = emptyList())
    fun export(): String = json.encodeToString(Backup("1-wave", System.currentTimeMillis(), data.value.copy(downloads = emptyMap(), waiting = emptyList(), queue = emptyList()), history.value))
    /** Adds what the backup has and this device lacks; nothing here is taken away. */
    fun import(text: String): Int {
        val b = json.decodeFromString<Backup>(text); val o = b.library
        val before = data.value.let { it.liked.size + it.playlists.size + it.saved.size }
        change { d -> d.copy(
            liked = (d.liked + o.liked).distinctBy { it.id }, saved = (d.saved + o.saved).distinctBy { it.id }, stations = (d.stations + o.stations).distinctBy { it.id }, recent = (d.recent + o.recent).distinctBy { it.id }.take(200),
            playlists = d.playlists.map { p -> o.playlists.firstOrNull { it.id == p.id }?.let { q -> p.copy(tracks = (p.tracks + q.tracks).distinctBy { it.id }) } ?: p } + o.playlists.filter { q -> d.playlists.none { it.id == q.id } },
            curves = (d.curves + o.curves).distinctBy { it.name }, sounds = (d.sounds + o.sounds).distinctBy { it.name }, sound = o.sound, settings = o.settings.copy(musicFolders = d.settings.musicFolders, downloadPlace = d.settings.downloadPlace, volume = d.settings.volume, homeSound = d.settings.homeSound, dns = d.settings.dns), hidden = d.hidden + o.hidden) }
        // Importing a backup never opts this device into a third-party resolver.
        Net.configureDns(_data.value.settings)
        val have = history.value.mapTo(HashSet()) { it.t }; val add = b.plays.filter { it.t !in have }
        if (add.isNotEmpty()) { _history.value = (history.value + add).sortedBy { it.t }; scope.launch(Dispatchers.IO) { synchronized(plays) { plays.writeText(history.value.joinToString("\n", postfix = "\n") { json.encodeToString(it) }) } } }
        return data.value.let { it.liked.size + it.playlists.size + it.saved.size } - before
    }
}
