package app.bbmplay

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import app.bbmplay.ui.plain as inWords
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** A fold across the screen ([level]) or from top to bottom, from [from] to [to]. */
data class Fold(val level: Boolean, val from: Int, val to: Int)

enum class Form { Phone, Desk, Tv }
/** How long something can be taken back, in milliseconds. */
internal const val UNDO = 6000L

/** What only the platform itself can do. */
interface Platform {
    fun orderKeys(keys: List<String>): IntArray? = null
    fun localFlac(path: String): String? = File(path).takeIf { it.isAbsolute && it.isFile }?.inputStream()?.use { flacDetails(it) }
    /** One of the user's own files, for reading. */
    fun openOwn(id: String): java.io.InputStream? = File(id).takeIf { it.isAbsolute && it.isFile }?.inputStream()
    /** The list of radio stations that travels with the app, packed. */
    fun stations(): java.io.InputStream? = null
    val form: Form
    val version: String
    val dir: File
    val cache: File
    val country: String
    val language: String
    val hasVoice: Boolean get() = false
    /** Speech to text by the app itself, where the system has none to offer. */
    val voice: app.bbmplay.data.Voice? get() = null
    /** Whether this device can blur what lies behind a pane. */
    val blurs: Boolean get() = true
    /** The bent light at the rim of smoked glass, where the graphics chip can run a program of ours; null where it can't. */
    fun lens(): app.bbmplay.ui.GlassLens? = null
    /** A device with little memory, such as a television with one gigabyte. */ val weak: Boolean get() = false
    /** A picture that will not change any more: the graphics chip may keep it, instead of being handed a new copy for every frame. */
    fun settled(b: androidx.compose.ui.graphics.ImageBitmap) = b
    fun font(weight: FontWeight): Font
    /** One weight of a font that travels with the app. */
    fun face(family: AppFont, weight: FontWeight): Font = font(weight)
    fun engine(cache: SongCache, key: (Track) -> String): Engine
    fun metered(): Boolean = false
    fun open(url: String)
    fun share(title: String, text: String)
    fun copy(text: String)
    fun pickText(done: (String) -> Unit)
    /** Any file, an archive too, opened only when it is read. */
    fun pickFile(done: (Picked) -> Unit) = pickText { t -> done(Picked("Imported songs.txt") { t.byteInputStream() }) }
    fun saveText(name: String, text: String, done: (Boolean) -> Unit)
    fun pickFolder(done: (String) -> Unit) {}
    fun listen(done: (String) -> Unit) {}
    /** The music files on this device. */
    suspend fun ownMusic(folders: List<String>): List<Track>
    suspend fun scanMusic(folders: List<String>, includeDefault: Boolean): List<Track> = ownMusic(folders)
    suspend fun ownMusic(settings: Settings): List<Track> =
        scanMusic(settings.musicFolders, !settings.chosenFoldersOnly || settings.musicFolders.isEmpty())
    /** The kinds of moving pictures that can be shown here, the best first; none where there is no screen for them. */
    val films: List<String> get() = emptyList()
    /** The moving picture of a song, without sound: it follows the song wherever that goes. [ready] is called with the first picture. */
    @androidx.compose.runtime.Composable fun Film(show: Cinema.Show, modifier: androidx.compose.ui.Modifier, ready: () -> Unit) {}
    /** Whether the user can choose a picture of their own here, and the way to it. */
    val picks: Boolean get() = false
    fun pickPicture(done: (Picked) -> Unit) {}
    /** The first picture of a file as a JPEG, no side longer than [side]; null when it isn't a picture. */
    fun still(picture: ByteArray, side: Int): ByteArray? = null
    /** A picture that moves, as long as it is seen. */
    @androidx.compose.runtime.Composable fun Moving(file: File, modifier: androidx.compose.ui.Modifier) {}
    /** Turns a phone on its side for a film and hides what the system shows around it, and back. */
    fun wide(on: Boolean) {}
    /** Puts a finished song where the user keeps music, with its names and picture inside; returns the place. */
    suspend fun store(song: File, t: Track, codec: String, place: String = ""): String
    fun remove(file: String)
    /** Where songs can be kept: the music folder first, then cards, sticks and other drives. */
    fun places(): List<Place> = listOf(Place("", "Music/1-wave")); fun placed(id: String): Place = places().let { l -> l.firstOrNull { it.id == id } ?: Place(id, id) }
    /** Any other folder, chosen in the system's own window. */
    val picksPlace: Boolean get() = false; fun pickPlace(done: (String) -> Unit) = pickFolder(done)
    /** Shows a kept song in the system's file manager; without one, the folder. */
    val reveals: Boolean get() = false; fun reveal(file: String?, place: String) {}
    /** The songs on their way, for the taskbar, the dock or a notification; null when nothing is. */
    fun loading(l: Loading?) {}; fun loaded(last: Track, count: Int) {}
    suspend fun second(id: String): List<Stream> = emptyList()
    /** Takes the place of the first reader, where there is no YouTube to ask: in tests. */
    val reader: (suspend (String) -> List<Stream>)? get() = null
    fun secret(key: String): String?
    fun secret(key: String, value: String?)
    /** Installs or opens a new version that has been fetched and checked. */
    fun install(file: File) {}
    /** Whether the app is in sight, and what to do when a new version is ready while it is not. */
    val front: Boolean get() = true; fun updateReady(version: String) {}
    /** The name of the file for this device in a release, or null when it updates another way. */
    fun updateFile(names: List<String>): String? = null
    fun tick() {}
    /** Keeps the screen from going dark while [on]. */
    fun awake(on: Boolean) {}
    /** Gives a picture away: to other apps on a phone, into a file on a computer. */
    fun sharePicture(name: String, picture: androidx.compose.ui.graphics.ImageBitmap, done: (Boolean) -> Unit) = done(false)
    /** Puts a picture where it can be pasted; false where that isn't possible. */
    fun copyPicture(picture: androidx.compose.ui.graphics.ImageBitmap): Boolean = false
    /** The app's mark, as a picture. */
    fun badge(): androidx.compose.ui.graphics.ImageBitmap
    /** A player of its own over the lock screen: whether there is one, whether the system lets it open, and the way to that permission. */
    val locks: Boolean get() = false; val lockAllowed: Boolean get() = true; fun allowLock() {}
    /** A small player that stays above other apps. */
    val floats: Boolean get() = false
    fun float() {}
    /** Whether the song's picture is really there. */
    fun hasArt(t: Track): Boolean = t.art != null
    fun licences(): String
    fun soft(b: coil3.request.ImageRequest.Builder): coil3.request.ImageRequest.Builder = b
    /** A file of the user's or of the app, to be read from any place in it. */
    fun channel(id: String): java.nio.channels.FileChannel? = (if (id.startsWith("file:")) File(java.net.URI(id)) else File(id)).takeIf { it.isAbsolute && it.isFile }?.let { java.io.RandomAccessFile(it, "r").channel }
    /** A song of any kind as one long WAV, at no more than [most] Hz: a file, or an address on this device. */
    fun decoded(address: String, most: Int): Decoded? = null
    /** The system's own way of finding Cast devices, beside the app's; closed when nobody looks any more. */
    fun findCast(found: (app.bbmplay.cast.CastDevice) -> Unit): AutoCloseable? = null
    /** While [on], this device hands out music to another one and must not fall asleep. */
    fun carry(on: Boolean) {}
    /** Whether lossless music can go past the system's mixer to a USB DAC. */
    val exact: Boolean get() = false
}

/** The app's parts, once per process. */
class Bbm(val platform: Platform) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> e.printStackTrace() })
    init { Net.cacheDir = platform.cache; Radio.packed = platform::stations; Net.configureProxy(platform.secret("proxy")?.let(ProxyAddress::read)) }
    /** Only what lies behind is painted more simply: from the start on a television, whose graphics chip is small, elsewhere when pictures are seen to come too late. */ var light by mutableStateOf(platform.weak || platform.form == Form.Tv)
    val library = Library(platform.dir, scope)
    val faces = app.bbmplay.data.Faces(java.io.File(platform.cache, "faces.json"))
    private var serverFor: Triple<String, String, String>? = null; private var serverNow: Server? = null
    fun server(): Server? {
        val s = library.data.value.settings; val p = platform.secret("server") ?: return null; if (s.serverHost.isBlank()) return null
        val k = Triple(s.serverHost, s.serverUser, p); if (k != serverFor) { serverFor = k; serverNow = Server(s.serverHost, s.serverUser, p) }
        return serverNow
    }
    val songs = SongCache(File(platform.cache, "songs"), scope) { library.data.value.settings.cacheMb.toLong() shl 20 }
    val streams = Streams(library, songs, platform::metered, platform::second, ::server, reader = platform.reader).also { songs.renew = it::renewed }
    /** Sends the music to televisions and speakers at home. */
    val cast = app.bbmplay.cast.Cast(platform.engine(songs, streams::key), platform, songs, streams::key, scope) { t -> t.art?.let { a -> if (a.startsWith("http")) app.bbmplay.ui.resolveArt(this, a, 1000) else a } ?: app.bbmplay.ui.resolveArt(this, t.art, 1000) }
    val engine: Engine = cast
    val player = Player(engine, scope, library, streams::of).also { cast.mover = it::move; cast.say = ::say }
    val covers = KeptCovers(File(platform.dir, "covers"))
    val downloads = Downloads(this)
    val cinema = Cinema(this)
    val importer = Importer(scope, File(platform.dir, "import.json"), library, YtMusic::candidates, YtMusic::track, ::wholeList, ::ownFlac)
    private suspend fun wholeList(card: Card, found: (Int) -> Unit): app.bbmplay.data.Collection {
        val c = YtMusic.collection(card); val all = c.tracks.toMutableList(); val seen = HashSet<String>(); var n = c.next
        while (all.size < PlaylistFiles.LIMIT) { val token = n ?: break; if (!seen.add(token)) break; found(all.size); val (more, next) = YtMusic.collectionMore(token); all += more; n = next; if (more.isEmpty()) break }
        return c.copy(tracks = all, next = n)
    }
    private suspend fun ownFlac(): (Import.Wanted) -> Track? {
        val local = withContext(Dispatchers.IO) { platform.ownMusic(library.data.value.settings).filter { it.flac || it.id.endsWith(".flac", true) }.groupBy { Import.matchKey(it.title, it.artist) } }
        return { w -> local[Import.matchKey(w.title, w.artist)]?.firstNotNullOfOrNull { t -> if (w.seconds > 0 && t.seconds > 0 && kotlin.math.abs(w.seconds - t.seconds) > 4) null else platform.localFlac(t.id)?.let { t.copy(quality = it) } } }
    }
    /** The window has come in once; and it is on its way out. */
    /** Where the cover of the player stands on the screen: the floating window grows out of it. */
    var coverAt by mutableStateOf<IntArray?>(null)
    var opened = false; var leaving by mutableStateOf(false)
    val updates = Updates(this)
    /** How often the little face has thrown a kiss, and from where. */
    var kisses by mutableIntStateOf(0); var kissFrom: androidx.compose.ui.geometry.Offset? = null
    /** Likes a song or takes the like back; a new like earns a kiss. */
    fun like(t: Track, from: androidx.compose.ui.geometry.Offset? = null) { val new = library.data.value.liked.none { it.id == t.id }; library.like(t); if (new && library.data.value.settings.kiss) { kissFrom = from; kisses++ } }
    val nav = Nav()
    /** The system kept the lock screen player away: asked about once. */
    var askLock by mutableStateOf(false)
    /** Where a folding phone bends while it stands half open, in pixels of the window; null when it lies flat. */
    var fold by mutableStateOf<Fold?>(null)
    /** Words from the app; [undo] takes back what they tell of. */
    class Said(val id: Long, val text: String, val undo: (() -> Unit)? = null)
    val toasts = mutableStateListOf<Said>()
    fun say(text: String, undo: (() -> Unit)? = null) { if (undo == null && toasts.lastOrNull()?.text == text) return; val s = Said(System.nanoTime(), text, undo); if (undo != null) toasts.clear(); toasts += s; scope.launch { delay(if (undo == null) 2600 else UNDO); toasts.remove(s) } }
    fun undo(s: Said) { if (toasts.remove(s)) s.undo?.invoke() }
    /** Own music, read once and again on request. */
    /** On a car's screen right now. */
    var car by mutableStateOf(false)
    var own by mutableStateOf<List<Track>?>(null)
    var scanning by mutableStateOf(false)
        private set
    var lookupProgress by mutableStateOf<String?>(null)
        private set
    private var lookup: Job? = null

    private var rescan = false
    fun readOwn(sourcesChanged: Boolean = false) {
        if (scanning) { if (sourcesChanged) rescan = true; return }
        scanning = true
        lookup?.cancel()
        scope.launch {
            try {
                val raw = platform.ownMusic(library.data.value.settings)
                own = withContext(Dispatchers.IO) { raw.map { t ->
                    val local = t.copy(album = t.album?.takeUnless { it.name == "<unknown>" })
                    val cached = cachedDetail(local)
                    if (cached == null) local else mergeDetail(local, cached, cached.art != null && platform.hasArt(local))
                } }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (own == null) own = emptyList(); say("Could not read your music. Check folder access.") }
            finally { scanning = false; if (rescan && isActive) { rescan = false; readOwn() } }
        }
    }

    private fun cachedDetail(t: Track) = library.data.value.details[t.id]?.takeIf {
        it.title == t.title && it.seconds == t.seconds && (it.art != null || it.artists.isNotEmpty() || it.album != null)
    }
    private fun mergeDetail(t: Track, d: Track, keepArt: Boolean = false) =
        t.copy(artists = t.artists.ifEmpty { d.artists }, album = t.album ?: d.album,
            art = if (keepArt) t.art else d.art ?: t.art, year = t.year ?: d.year)

    private val visibleLock = Mutex()
    private val detailsLock = Mutex()
    private val albumArt = LinkedHashMap<Pair<String,String>, String>()

    suspend fun visibleCover(t: Track) {
        if (t.source != Source.File || t.art?.startsWith("https://") == true) return
        visibleLock.withLock {
            if (scanning || lookup?.isActive == true || !library.data.value.settings.findCovers) return
            try {
                if (withContext(Dispatchers.IO) { platform.hasArt(t) }) return
                delay(450)
                lookupTrack(t)?.let { applyDetails(listOf(it)) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { delay(2500) }
        }
    }

    private suspend fun albumCover(t: Track): String? {
        val album = t.album?.name?.trim()?.takeIf { it.length > 1 && it != "<unknown>" } ?: return null
        val artist = t.artists.firstOrNull()?.name?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val key = album.lowercase() to artist.lowercase()
        synchronized(albumArt) { albumArt[key]?.let { return it } }
        val results = YtMusic.search("$album $artist", SearchKind.Albums)
        val cover = (listOfNotNull(results.top) + results.entries).filterIsInstance<Tile>()
            .map { it.card }.firstOrNull { card ->
                card.kind == Kind.Album && card.title.trim().equals(album, true) &&
                    card.subtitle.split('•', '·', ',').any { it.trim().equals(artist, true) } &&
                    card.art?.startsWith("https://") == true
            }?.art ?: return null
        synchronized(albumArt) {
            if (albumArt.size >= 256) albumArt.remove(albumArt.keys.first())
            albumArt[key] = cover
        }
        return cover
    }

    private suspend fun lookupTrack(t: Track, bulk: Boolean = false): Track? = withContext(Dispatchers.IO) {
        if (!library.data.value.settings.findCovers || t.source != Source.File || t.title.isBlank()) return@withContext null
        val art = platform.hasArt(t)
        if (art && t.artists.isNotEmpty() && (!bulk || t.album != null)) return@withContext null
        val cached = cachedDetail(t)
        if (cached != null && (art || cached.art != null)) {
            if (!bulk && mergeDetail(t, cached, art) != t) return@withContext cached.copy(art = cached.art.takeUnless { art })
            return@withContext null
        }
        if (bulk) delay(500)
        if (!library.data.value.settings.findCovers) return@withContext null
        val cover = if (!art) withTimeoutOrNull(6000) { albumCover(t) } else null
        if (cover != null) return@withContext t.copy(art = cover)
        val match = withTimeoutOrNull(12000) { YtMusic.sure(t) } ?: return@withContext null
        val detail = Track(t.id, t.title, match.artists, match.album, match.art.takeUnless { art },
            t.seconds, source = Source.File, year = match.year)
        detail.takeIf { mergeDetail(t, it) != t }
    }

    private suspend fun applyDetails(found: List<Track>): Unit = detailsLock.withLock {
        if (found.isEmpty() || !library.data.value.settings.findCovers) return@withLock
        val byId = found.associateBy { it.id }
        val before = own
        val updated = withContext(Dispatchers.Default) {
            library.rememberDetails(found)
            before?.map { t -> byId[t.id]?.let { mergeDetail(t, it) } ?: t }
        }
        if (own === before) own = updated
        player.queue.value.current?.let { t -> byId[t.id]?.let { player.better(mergeDetail(t, it)) } }
        Unit
    }

    fun toggleLookup() {
        if (lookup?.isActive == true) { lookup?.cancel(); return }
        val tracks = own ?: return
        if (scanning || !library.data.value.settings.findCovers) return
        lookup = scope.launch {
            var total = 0
            var errors = 0
            try {
                for ((batch, chunk) in tracks.chunked(12).withIndex()) {
                    val found = mutableListOf<Track>()
                    for ((i, t) in chunk.withIndex()) {
                        ensureActive()
                        if (!library.data.value.settings.findCovers) return@launch
                        lookupProgress = (batch * 12 + i + 1).toString() + " / " + tracks.size
                        try {
                            lookupTrack(t, bulk = true)?.let { found.add(it) }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { errors++; delay(1500) }
                    }
                    applyDetails(found)
                    total += found.size
                    if (errors >= 5) break
                }
                say("Updated " + songCount(total) + if (errors > 0) " · Some lookups failed" else "")
            } finally { lookupProgress = null }
        }
    }
    private fun market() = library.data.value.settings.let { YtMusic.region = it.region ?: platform.country; YtMusic.language = it.language ?: platform.language }
    /** Takes a backup in. Its country counts at once, not only after the next start. */
    fun restore(backup: String): Int = library.import(backup).also { market() }
    val verse = Verse(this)
    val extras = Extras(this)

    init {
        market()
        val left = library.data.value.leaving.mapTo(HashSet()) { it.file }; scope.launch { delay(3000); downloads.sweep(left); downloads.resume() }
        scope.launch { covers.open(); delay(6000); downloads.fetchCovers() }
        // The song that was playing last is looked up before anybody presses play; the first search of a session takes longest.
        scope.launch { delay(1500); val t = player.queue.value.current; if (t?.source == Source.YouTube && !player.state.value.playing) try { streams.of(t) } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Play asks again and says why. */ } }
        player.last = { say("That was the last song") }
        scope.launch { library.unsaved.collect { if (it) say("Your library couldn't be saved. Check the free space on this device") } }
        // Words are fetched while the song begins, and those of the next one before it does: opening them never waits for the network.
        scope.launch { player.queue.map { q -> q.current to q.upNext.firstOrNull() }.distinctUntilChangedBy { (a, b) -> a?.id to b?.id }.collectLatest { (now, next) ->
            if (now == null) return@collectLatest
            player.state.first { it.playing && !it.waiting }
            for ((t, pause) in listOf(now to 300L, next to 8000L)) { delay(pause); if (t != null && !t.live && t.source in listOf(Source.YouTube, Source.Server)) try { words(t) } catch (e: CancellationException) { throw e } catch (_: Exception) { /* The page of the words asks again. */ } }
        } }
        scope.launch {
            yield() // Let startup restore the current download before checking for a new one.
            while (true) {
                if (library.data.value.settings.updates && updates.progress == null) updates.look(quiet = true)
                delay(6 * 3_600_000L)
            }
        }
    }
    init { scope.launch {
        player.queue.map { it.current }.distinctUntilChangedBy { it?.id }.collectLatest { t ->
            if (t?.source != Source.File) return@collectLatest
            delay(1500)
            if (lookup?.isActive == true) return@collectLatest
            try { lookupTrack(t)?.let { applyDetails(listOf(it)) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Offline. Retry on a later play. */ }
        }
    } }
    fun link(text: String): Boolean {
        val t = text.trim()
        Import.youtubeList(t)?.let { nav.go(Page.Opened(Card(Kind.Playlist, "VL${it.removePrefix("VL")}", "Playlist"))); return true }
        Import.youtubeVideo(t)?.let { id -> scope.launch { runCatching { YtMusic.track(id) }.getOrNull()?.let { player.playSong(it, "Link") } ?: say("This link can't be opened") }; return true }
        Regex("music\\.youtube\\.com/(browse|channel)/([\\w-]+)").find(t)?.let { m -> val id = m.groupValues[2]; nav.go(if (id.startsWith("UC")) Page.ArtistPage(id, "") else Page.Opened(Card(Kind.Album, id, "Album"))); return true }
        // One song from another service plays at once, found again among the app's own sources; a list goes to the page that brings it in.
        Import.service(t)?.let { l -> if (Regex("/(track|song)/|[?&]i=\\d").containsMatchIn(l)) { say("Looking for this song…"); scope.launch { try { val w = Import.read(l).wanted.first(); YtMusic.match(w.title, w.artist, w.seconds)?.let { player.playSong(it, "Link") } ?: say("“${w.title}” wasn't found") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { say(app.bbmplay.ui.plain(e)) } } } else nav.go(Page.ImportPage(l)); return true }
        return false
    }
    fun open(c: Card) = nav.go(if (c.kind == Kind.Artist) Page.ArtistPage(c.id, c.title, c.art) else Page.Opened(c))
}

/** The words of a song. Some come without their length; the player knows it as soon as they sound, and only then can the right version be told from others. */
suspend fun Bbm.words(t: Track): Lyrics? = lookUp(t)?.also { l -> if (!t.live) withContext(Dispatchers.Default) { Tongues.sung(l) }?.let { library.sung(t.id, it) } }
private suspend fun Bbm.lookUp(t: Track): Lyrics? {
    if (t.source == Source.Server) {
        val local = try { withContext(Dispatchers.IO) { server()?.lyrics(t) } }
            catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (local != null) return local
    }
    if (t.source == Source.File && t.flac) withContext(Dispatchers.IO) { LyricsFinder.beside(t) ?: runCatching { platform.openOwn(t.id)?.use { FlacFile.read(it) }?.lyrics?.let(LyricsFinder::inside) }.getOrNull() }?.let { return it }
    if (t.seconds in 1..3600 || t.live) return LyricsFinder.find(t)
    // Media3 getters are confined to the application looper, even on a cache miss.
    repeat(6) {
        val duration = withContext(Dispatchers.Main.immediate) {
            if (player.queue.value.current?.id == t.id) player.durationMs else null
        } ?: return LyricsFinder.find(t)
        if (duration >= 1000L) return LyricsFinder.find(t.copy(seconds = (duration / 1000).toInt()))
        delay(200)
    }
    return LyricsFinder.find(t)
}

/** What language a song is in, and where that is known from; null when nothing tells. */
fun Bbm.tongue(t: Track): Clue? = library.tongue(t)

/** Plays a list from elsewhere to its real end: [next] leads to the songs that are not here yet, and they are added behind as they arrive. */
fun Bbm.playAll(name: String, songs: List<Track>, next: String?, at: Int = 0, shuffle: Boolean = false) {
    if (songs.isEmpty()) { say("Nothing to play here"); return }
    player.play(songs, at, name, shuffle = shuffle); if (next != null) { val turn = player.turn; player.fill(turn, true); scope.launch { try { rest(next, { player.turn == turn }) { player.extend(turn, it) } } catch (e: CancellationException) { throw e } catch (_: Exception) { if (player.turn == turn) say("The rest of this list didn't load") } finally { player.fill(turn, false) } } }
}
/** Reads the parts of a long list that are still missing, one by one. */
private suspend fun rest(from: String, wanted: () -> Boolean = { true }, part: suspend (List<Track>) -> Unit) {
    var next: String? = from; var size = 0; var failed = 0
    while (next != null && size < 5000 && wanted()) {
        val (t, more) = try { withContext(Dispatchers.Default) { YtMusic.collectionMore(next!!) } } catch (e: CancellationException) { throw e } catch (e: Exception) { if (++failed > 4) throw e; delay(3000L * failed); continue }
        if (t.isEmpty()) break
        failed = 0; size += t.size; part(t); next = more
    }
}
/** All songs of an opened list, also those that come in later parts. */
suspend fun app.bbmplay.data.Collection.whole(): List<Track> { val l = tracks.toMutableList(); next?.let { rest(it) { t -> l += t } }; return l }

fun Bbm.continueListening() {
    if (player.queue.value.current != null) player.resume()
    else {
        val recent = library.data.value.recent
        if (recent.isNotEmpty()) player.play(recent, 0, "Recently played")
        else say("Play a song first")
    }
}

/** The line being sung, for places outside the app: lock screen, notification, taskbar. Null when the song has no timed words. */
class Verse(app: Bbm) { private val _line = MutableStateFlow<String?>(null); val line: StateFlow<String?> = _line
    init { if (app.platform.form != Form.Tv) app.scope.launch { combine(app.player.queue.map { it.current }.distinctUntilChangedBy { it?.id }, app.library.data.map { it.settings.lockLyrics }.distinctUntilChanged()) { t, on -> t.takeIf { on } }.collectLatest { t -> _line.value = null; if (t == null || t.live) return@collectLatest
        app.player.state.first { it.playing }; suspend fun timed() = try { app.words(t) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }?.takeIf { it.synced }
        val l = timed() ?: run { LyricsFinder.better.first { it == t.id }; timed() } ?: return@collectLatest
        val foreign = Latin.reads(l)
        while (true) { val at = app.player.positionMs + app.library.data.value.settings.lyricsOffset + 200; _line.value = l.lines.lastOrNull { it.start <= at }?.text.orEmpty().let { if (!foreign || app.library.data.value.settings.letters == Letters.Own) it else Latin.of(it) }; delay(if (app.player.state.value.playing) 250 else 900) } } } } }

sealed interface Page {
    data object Home : Page; data object Explore : Page; data object Mine : Page
    data class Opened(val card: Card) : Page
    data class ArtistPage(val id: String, val name: String, val art: String? = null, val part: String = "Overview") : Page
    data class Listing(val title: String, val more: More) : Page
    data class Mine2(val what: String) : Page
    data class OwnList(val id: String) : Page
    data object RadioPage : Page; data object ConcertsPage : Page; data object Studio : Page; data object Rotation : Page; data object SettingsPage : Page
    data object Licences : Page
    data object About : Page
    data class ImportPage(val link: String = "") : Page
    /** One song of an import, to be found by hand. */
    data class ImportSong(val want: Import.Wanted) : Page
}
val Tabs = listOf(Page.Home, Page.Explore, Page.Mine)

/** Where the user is. Each tab remembers its own way in. */
class Nav {
    class Entry(val page: Page, val found: Boolean = false) { val key = "${page::class.simpleName}-${System.nanoTime()}" }
    private val stacks = Tabs.associateWith { mutableStateListOf(Entry(it)) }
    var tab by mutableStateOf<Page>(Page.Home); private set
    /** In a window: where Up and Down begin on a page as long as nothing on it has the keys. */
    var begin: (() -> Boolean)? = null
    /** What the keys of a keyboard do everywhere in the app. */
    var keys: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null
    var forward by mutableStateOf(true); private set
    /** The player covers the page. */
    var open by mutableStateOf(false)
    var side by mutableStateOf<String?>(null)
    /** A sheet lies over everything. */
    var menu by mutableStateOf(false)
    /** Closes the uppermost sheet; what lay below it comes back. */
    var shut: (() -> Unit)? = null
    /** Steps inside a page: an open field, a chosen part. The last one that opened is the first to close. */
    val inner = mutableStateListOf<() -> Unit>()
    /** The search that floats over the page in a large window, and what was asked for there. */
    var spot by mutableStateOf(false); var ask by mutableStateOf("")
    /** On a television: the way to the rail, the page's own focus, and which of the two the remote is in. */
    var rail: (() -> Boolean)? = null; var page: (() -> Boolean)? = null; var railed by mutableStateOf(false)
    /** The page that has just opened takes the remote as soon as it has something to show, unless the user has moved on already. */
    var waits by mutableStateOf(true)
    /** On a television: the way to the song at the foot, whether the remote is there, and whether the user is on the way out, so that Back doesn't stop at the song on every page. */
    var controls: (() -> Boolean)? = null; var inBar by mutableStateOf(false); var leaving by mutableStateOf(false)
    /** What lay over the page gives the remote to the song at the foot: always the player, and a sheet that was opened from there. */ var barred = false
    /** A step back inside the search; false when it can close. */
    var spotBack: (() -> Boolean)? = null
    val stack get() = stacks.getValue(tab)
    val current get() = stack.last()
    /** A touch on the page one is on leads back to its top. */
    var rise by mutableIntStateOf(0); private set
    /** The Back gesture under way: how far the finger is, and what gives way to it. */
    var peel by mutableFloatStateOf(0f); var peels by mutableStateOf("")
    /** The way out of a film that fills the screen. */ var film by mutableStateOf<(() -> Unit)?>(null)
    /** On a phone: Back has been used on Home, and the next one closes the app. */ var leaves by mutableStateOf(false)
    fun peeled() = when { menu || open && film != null -> ""; spot -> "spot"; open -> if (side == "lyrics" || side == "queue") "" else "player"; inner.isNotEmpty() -> ""; else -> "page" }
    /** What Back has just left, the nearest last: a page, or a tab with nothing opened on it. */
    private class Left(val tab: Page, val entry: Entry?)
    private val ahead = mutableStateListOf<Left>()
    val canNext get() = ahead.isNotEmpty() && !menu
    /** Forward again to where Back came from; the page stands as it was left. */
    fun next(): Boolean { if (!canNext) return false; val x = ahead.removeAt(ahead.lastIndex); open = false; spot = false; forward = true; if (tab != x.tab) { before.addLast(tab); tab = x.tab }; x.entry?.let { stack += it }; return true }
    /** What is being written in. */ var writer: Any? = null
    /** Moves the page that is open. */ var turn: ((app.bbmplay.ui.Turn) -> Boolean)? = null
    /** The key the mouse rests on. */ var named by mutableStateOf<app.bbmplay.ui.Named?>(null)
    fun go(p: Page) { ahead.clear(); leaves = false
        if (p == Page.Home) {
            barred = false; open = false; spot = false; side = null; ask = ""
            before.clear(); forward = false; tab = Page.Home
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            rise++
            return
        }
        val found = spot && ask.isNotEmpty(); val here = !open && !spot; barred = false; open = false; spot = false; forward = true; if (p in Tabs) { if (tab == p && stack.size == 1 && here) rise++; if (tab == p) while (stack.size > 1) stack.removeAt(stack.lastIndex) else { forward = Tabs.indexOf(p) > Tabs.indexOf(tab); before.remove(p); before.addLast(tab); tab = p } } else if (current.page != p) stack += Entry(p, found) }
    /** From the rail of a television: one place at a time, so that Back never walks through all that was looked at. */
    fun place(p: Page) { ahead.clear(); if (p in Tabs) go(p) else { barred = false; open = false; forward = true; before.clear(); tab = Page.Home; while (stack.size > 1) stack.removeAt(stack.lastIndex); stack += Entry(p) } }
    /** The tabs on the way here, so that Back retraces the steps one by one. */
    private val before = ArrayDeque<Page>()
    /** The player shows words or queue beside the picture; on a small screen it opens with the picture. */
    var roomy = false; private var stepped = false
    /** Where the song and its picture lie at the foot of the page: the player grows out of there and returns to it. */
    var bar: androidx.compose.ui.geometry.Rect? = null; var thumb: androidx.compose.ui.geometry.Rect? = null
    fun show(with: String? = null) { side = with; began = with; open = true; spot = false }
    /** What the player opened with: from there Back leads out of it. */ private var began: String? = null; val leads get() = side == began
    fun close() { open = false; barred = true; waits = false; leaving = false; began = null; if (stepped) { side = null; stepped = false } }
    /** The subject that is open in Settings. */
    /** A picture reaches up behind the clock; and: something of the page has been pushed up under the clock. */ var bare by mutableStateOf(false); var under by mutableStateOf(false); var part by mutableStateOf(""); var studio by mutableIntStateOf(0)
    /** After a fault: everything shut, on the start page. */
    fun fresh() { ahead.clear(); spot = false; ask = ""; open = false; side = null; menu = false; shut = null; inner.clear(); before.clear(); stacks.values.forEach { while (it.size > 1) it.removeAt(it.lastIndex) }; tab = Page.Home }
    val canBack get() = menu || side == "queue" || side == "lyrics" || inner.isNotEmpty() || spot || open || rail != null && !railed || stack.size > 1 || tab != Page.Home
    /** From the song at the foot, or on the way out, Back leads to the page before; from Home to the rail. */ val deeper get() = stack.size > 1 || tab != Page.Home
    /** A sweep across the page, 1 for the next section and -1 for the one before: from an opened page it leads back, behind the last section lies the search. */
    fun step(w: Int): Boolean { if (stack.size > 1) return w < 0 && back(); val i = Tabs.indexOf(tab) + w; /* Home stands as it was left: only a touch on its sign leads to its top and asks for new things. */ if (i == 0) { ahead.clear(); before.clear(); forward = false; tab = Page.Home } else if (i in Tabs.indices) go(Tabs[i]) else if (i == Tabs.size) spot = true else return false; return true }
    fun back(): Boolean { forward = false; when { menu && shut != null -> shut!!(); spot -> if (spotBack?.invoke() != true) spot = false; open && film != null -> film!!(); open -> if ((side == "lyrics" || side == "queue") && side != began) { side = "cover"; stepped = true } else { close(); side = null }; side == "queue" || side == "lyrics" -> side = null; inner.isNotEmpty() && !inBar -> inner.last()(); !inBar && !railed && !leaving && controls?.invoke() == true -> waits = false; stack.size > 1 -> { leaving = true; val x = stack.removeAt(stack.lastIndex); ahead += Left(tab, x); if (x.found) spot = true }; before.isNotEmpty() -> { leaving = true; ahead += Left(tab, null); tab = before.removeLast() }; tab != Page.Home -> { leaving = true; ahead += Left(tab, null); tab = Page.Home }; rail != null && !railed && run { waits = false; rail?.invoke() == true } -> {}; else -> return false }; return true }
}

/** A place where songs can be kept. */
data class Place(val id: String, val name: String, val about: String = "", val free: Long = -1)
/** What the system shows of the songs on their way: taskbar, dock, notification. */
data class Loading(val left: Int, val name: String, val share: Float, val speed: Long, val paused: Boolean, val update: Boolean = false, /** What it waits for. */ val why: String? = null)

/** The names of all sounds that can be chosen with one touch, and what each does to the present one. */
fun Bbm.sounds(): List<String> = Presets.equaliser.keys.toList() + library.data.value.sounds.map { it.name }
fun Bbm.sound(name: String, s: SoundSettings): SoundSettings = library.data.value.sounds.firstOrNull { it.name == name }?.sound?.copy(on = true) ?: Presets.equaliser[name]?.let { s.copy(on = true, sliders = it) } ?: s
fun Bbm.soundNow(): String? { val d = library.data.value; val s = d.sound; if (!s.on) return "Flat"; return d.sounds.firstOrNull { it.sound.copy(on = true) == s }?.name ?: Presets.equaliser.entries.firstOrNull { it.value == s.sliders }?.key }
/** The car has come or gone: its sound comes and goes with it. */
fun Bbm.inCar(on: Boolean) { car = on; val d = library.data.value; val x = d.settings
    if (on) { if (x.carSound.isNotEmpty() && x.homeSound == null) { val was = d.sound; library.settings { it.copy(homeSound = was) }; library.sound { sound(x.carSound, it) } }; if (x.carPlay && player.queue.value.current != null && !player.state.value.playing) player.resume() }
    else x.homeSound?.let { was -> library.sound { was }; library.settings { it.copy(homeSound = null) } } }

/** Songs to keep: a few side by side, each with its size, speed and time left; every one can be stopped and taken up again. */
class Downloads(private val app: Bbm) {
    enum class At { Waiting, Finding, Loading, Writing, Paused, Failed }
    data class Job(val track: Track, val at: At = At.Waiting, val got: Long = 0, val total: Long = 0, val speed: Long = 0, val why: String? = null, /** How often it found no connection, and when it asks again. */ val tries: Int = 0, val after: Long = 0, /** Nothing has come in for some seconds. */ val stuck: Boolean = false) {
        val progress: Float get() = if (total <= 0) 0f else (got.toFloat() / total).coerceIn(0f, 1f)
        val failed: String? get() = why.takeIf { at == At.Failed }; val seconds: Long get() = if (speed <= 0 || total <= 0) -1 else (total - got) / speed
        val busy get() = at == At.Finding || at == At.Loading || at == At.Writing; val open get() = at != At.Failed && at != At.Paused
        private val much get() = if (total > 0) "${mb(got, got < 100 shl 10)} of ${mb(total)}" else null
        /** "3.1 of 8.4 MB • 5 s left" */
        val words: String get() = when (at) { At.Waiting -> listOfNotNull(if (tries > 0) "Waiting for a connection" else "In line", much.takeIf { got > 0 }).joinToString(" • "); At.Finding -> if (tries > 0) "Waiting for a connection" else "Finding the best sound"; At.Writing -> "Almost done"; At.Failed -> why ?: "Didn't work"; At.Paused -> listOfNotNull("Paused", much).joinToString(" • ")
            At.Loading -> if (stuck || tries > 0) listOfNotNull("Waiting for a connection", much).joinToString(" • ") else listOfNotNull(much ?: "Starting", seconds.takeIf { it >= 0 }?.let(::span)).joinToString(" • ") }
    }
    companion object { /** How long it still takes. */ fun span(s: Long) = if (s < 60) "${s.coerceAtLeast(1)} s left" else if (s < 3600) "${(s + 30) / 60} min left" else "${s / 3600} h ${s / 60 % 60} min left"
        fun mb(b: Long, unit: Boolean = true): String = when { b >= 1L shl 30 -> "%.1f".format(java.util.Locale.ROOT, b / 1073741824.0) + if (unit) " GB" else ""; b >= 100L shl 20 -> "${b shr 20}" + if (unit) " MB" else ""; b >= 100 shl 10 || !unit -> "%.1f".format(java.util.Locale.ROOT, b / 1048576.0) + if (unit) " MB" else ""; else -> "${b shr 10} KB" } }
    val jobs = mutableStateListOf<Job>()
    /** What has arrived since the app was opened, the newest first. */
    val fresh = mutableStateListOf<String>()
    /** The song that has just arrived, for a moment. */
    var done by mutableStateOf<Track?>(null); private set
    /** The floating panel is open. */
    var shown by mutableStateOf(false)
    private val work = HashMap<String, kotlinx.coroutines.Job>(); private val parts = HashMap<String, SongCache.Entry>(); private var told = false; private var later: kotlinx.coroutines.Job? = null; private var guard: kotlinx.coroutines.Job? = null
    val speed: Long get() = jobs.sumOf { it.speed }; val left: Int get() = jobs.count { it.open }
    /** Songs of this round that have arrived. */
    var round by mutableIntStateOf(0); private set
    /** All of it together, the finished ones of this round included. What failed is told apart, and holds nothing up. */
    val share: Float get() { val l = jobs.filter { it.at != At.Failed }; val n = round + l.size; return if (n == 0) (if (jobs.isEmpty()) 1f else 0f) else (round + l.sumOf { it.progress.toDouble() }.toFloat()) / n }
    /** Everything waits for Wi-Fi, as the user wished. */
    var wifi by mutableStateOf(false); private set
    /** Nothing moves, because there is no connection. */
    val cut: Boolean get() = jobs.any { it.stuck || it.at == At.Waiting && it.tries > 0 } && jobs.none { it.busy && !it.stuck && it.tries == 0 }
    /** Time until the last one is here, or -1. A song whose size is not known yet counts like the others. */
    val seconds: Long get() { val l = jobs.filter { it.open }; val known = l.filter { it.total > 0 }; val v = speed; if (v <= 0 || known.isEmpty()) return -1; val usual = known.sumOf { it.total } / known.size; return l.sumOf { if (it.total > 0) it.total - it.got else usual } / v }
    fun has(id: String) = app.library.data.value.downloads.containsKey(id)
    fun add(all: List<Track>) {
        val l = all.filter { it.rights?.save != false }
        if (l.isEmpty() && all.isNotEmpty()) { app.say("This may be played here, but not downloaded"); return }
        val new = l.filter { !it.live && it.source != Source.File && !has(it.id) && jobs.none { j -> j.track.id == it.id && j.failed == null } }.distinctBy { it.id }
        if (new.isEmpty()) { app.say("Already on this device"); return }
        if (jobs.isEmpty()) round = 0
        jobs.removeAll { j -> new.any { it.id == j.track.id } }; jobs += new.map { Job(it) }; note(); run()
    }
    /** What was still on its way when the app was closed. */
    fun resume() { val l = app.library.data.value.waiting.filter { !has(it.id) && jobs.none { j -> j.track.id == it.id } }.distinctBy { it.id }; if (l.isEmpty()) return; val rest = app.library.data.value.resting
        jobs += l.map { Job(it, if (it.id in rest) At.Paused else At.Waiting) }; run()
        // How far each had come before.
        app.scope.launch { val half = withContext(Dispatchers.IO) { app.songs.halves() }; if (half.isNotEmpty()) for (j in jobs.toList()) if (j.total <= 0) half.firstOrNull { it.key.startsWith("dl:${j.track.id}:") }?.let { h -> set(j.track.id) { if (it.total > 0) it else it.copy(got = h.got, total = h.length) } } } }
    private fun note() = app.library.waiting(jobs.map { it.track }, jobs.filter { it.at == At.Paused }.mapTo(HashSet()) { it.track.id })
    private fun set(id: String, f: (Job) -> Job) { val i = jobs.indexOfFirst { it.track.id == id }; if (i >= 0) jobs[i] = f(jobs[i]) }
    private fun leave(id: String) { work.remove(id)?.cancel(); parts.remove(id)?.let { it.halted = false; it.drop() } }
    private fun discard(ids: Set<String>) { app.scope.launch(Dispatchers.IO) { app.songs.discard { k -> k.startsWith("dl:") && ids.any { k.startsWith("dl:$it:") } } } }
    fun cancel(id: String) { parts[id]?.close(keep = false); leave(id); discard(setOf(id)); jobs.removeAll { it.track.id == id }; note(); run() }
    fun clear() { jobs.toList().forEach { parts[it.track.id]?.close(keep = false); leave(it.track.id) }; discard(jobs.mapTo(HashSet()) { it.track.id }); jobs.clear(); note(); tell() }
    fun pause(id: String) { work.remove(id)?.cancel(); parts[id]?.halted = true; set(id) { it.copy(at = At.Paused, speed = 0, stuck = false) }; note(); run() }
    fun go(id: String) { set(id) { it.copy(at = At.Waiting, why = null, tries = 0, after = 0) }; note(); run() }
    fun first(id: String) { val i = jobs.indexOfFirst { it.track.id == id }; if (i > 0) { val j = jobs.removeAt(i); jobs.add(0, j); if (!j.busy) { if (jobs.count { it.busy } >= app.library.data.value.settings.downloadMany.coerceIn(1, 4)) jobs.lastOrNull { it.at == At.Finding || it.at == At.Loading }?.let { x -> work.remove(x.track.id)?.cancel(); parts[x.track.id]?.halted = true; set(x.track.id) { it.copy(at = At.Waiting, speed = 0, stuck = false) } }; go(id) } } }
    fun pauseAll() { jobs.filter { it.open && it.at != At.Writing }.forEach { j -> work.remove(j.track.id)?.cancel(); parts[j.track.id]?.halted = true; set(j.track.id) { it.copy(at = At.Paused, speed = 0, stuck = false) } }; note(); tell() }
    /** Everything that rests goes on, and what failed is tried once more. */
    fun retry() { jobs.filter { !it.open || it.at == At.Waiting }.forEach { j -> set(j.track.id) { it.copy(at = At.Waiting, why = null, tries = 0, after = 0) } }; note(); run() }
    private fun tell() = app.platform.loading(if (jobs.none { it.at != At.Failed }) null else { val j = jobs.firstOrNull { it.busy } ?: jobs.first { it.at != At.Failed }; Loading(left, j.track.title, share, speed, jobs.none { it.open }, why = if (wifi) "Waiting for Wi-Fi" else if (cut) "Waiting for a connection" else null) })
    private fun run() { val s = app.library.data.value.settings; wifi = s.downloadWifi && app.platform.metered() && jobs.any { it.at == At.Waiting }; tell()
        if (s.downloadWifi && app.platform.metered()) { if (jobs.any { it.at == At.Waiting }) { if (!told) { told = true; app.say("Downloads wait for Wi-Fi") }; later?.cancel(); later = app.scope.launch { delay(15_000); run() } }; return }
        told = false; while (jobs.count { it.busy } < s.downloadMany.coerceIn(1, 4)) { val now = System.currentTimeMillis(); val j = jobs.firstOrNull { it.at == At.Waiting && it.after <= now } ?: break; set(j.track.id) { it.copy(at = At.Finding) }; start(j.track) }; watch()
        // Those that found no connection ask again a little later.
        again?.cancel(); jobs.filter { it.at == At.Waiting && it.after > 0 }.minOfOrNull { it.after }?.let { at -> again = app.scope.launch { delay((at - System.currentTimeMillis()).coerceAtLeast(500)); run() } } }
    private var again: kotlinx.coroutines.Job? = null; private var shownAt = 0L
    /** Wi-Fi can go while songs are on their way. Then they wait where they are instead of going on over mobile data. */
    private fun watch() { if (guard?.isActive == true) return; guard = app.scope.launch { while (jobs.any { it.busy }) { delay(2_000)
        if (app.library.data.value.settings.downloadWifi && app.platform.metered()) { jobs.filter { it.at == At.Finding || it.at == At.Loading }.forEach { j -> work.remove(j.track.id)?.cancel(); parts[j.track.id]?.halted = true; set(j.track.id) { it.copy(at = At.Waiting, speed = 0, stuck = false) } }; if (jobs.any { it.at == At.Waiting }) run() } } } }
    private fun start(t: Track) { work[t.id] = app.scope.launch { try {
        val s = if (t.source == Source.YouTube) {
            val options = app.streams.options(t.id).filterNot { it.hls }
            if (options.isEmpty()) throw java.io.IOException("Only streaming is available for this track")
            Streams.choose(options, app.library.data.value.settings.downloads)
        } else app.streams.of(t)
        val key = "dl:${t.id}:${s.codec}:${s.kbps}"
        // After a pause the quality may have been changed: then it is another file.
        val e = if (s.local) null else (parts[t.id]?.takeIf { it.error == null && it.key == key } ?: app.songs.get(key, s.url, s.headers).also { n -> n.hold(); parts.put(t.id, n)?.drop() }).also { it.halted = false }
        // The speed is what came in over the last few seconds, so that the number stands still enough to be read.
        val seen = ArrayDeque<Pair<Long, Long>>(); var most = 0L; var grew = System.currentTimeMillis()
        val f = e?.whole { val now = System.currentTimeMillis(); val g = e.got; if (g > most) { most = g; grew = now }; seen.addLast(now to g); while (seen.size > 2 && now - seen.first().first > 4000) seen.removeFirst(); val dt = now - seen.first().first; val v = if (dt < 400) 0 else (g - seen.first().second) * 1000 / dt; set(t.id) { it.copy(at = At.Loading, got = g, total = e.length.coerceAtLeast(0), speed = v, stuck = now - grew > 6000, tries = if (v > 0) 0 else it.tries) }; if (now - shownAt > 900) { shownAt = now; tell() } } ?: File(s.url)
        set(t.id) { it.copy(at = At.Writing, got = f.length(), total = f.length(), speed = 0, stuck = false) }
        val details = if (t.flac || s.codec.contains("FLAC", true)) withContext(Dispatchers.IO) {
            if (t.source == Source.Server) {
                f.inputStream().use { serverFlacDetails(it) }
                    ?: throw java.io.IOException("Expected a FLAC file. Check the original on your music server and retry.")
            } else f.inputStream().use { flacDetails(it) }
        } else null
        val track = if (details != null) t.copy(quality = details) else t
        val at = app.platform.store(f, track, s.codec, app.library.data.value.settings.downloadPlace)
        app.library.downloaded(Downloaded(track, at, f.length(), if (track.lossless) track.quality!! else s.codec, s.kbps, System.currentTimeMillis())); work.remove(t.id); leave(t.id); jobs.removeAll { it.track.id == t.id }; round++; fresh.remove(t.id); fresh.add(0, t.id); note(); discard(setOf(t.id)); app.scope.launch { app.covers.keep(track.art) }
        // The line is there: nobody has to wait any longer.
        jobs.filter { it.at == At.Waiting && it.after > 0 }.forEach { j -> set(j.track.id) { it.copy(after = 0) } }
        if (jobs.none { it.at != At.Failed }) { done = t; app.platform.loaded(t, round); app.scope.launch { delay(2600); if (done === t) done = null }; if (jobs.isNotEmpty()) lost(); round = 0 }; run()
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        val status = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<HttpError>().firstOrNull()?.code
        if (status in listOf(401, 403, 404, 410) && t.source == Source.YouTube) app.streams.forgetOptions(t.id)
        work.remove(t.id)
        val was = parts[t.id]
        leave(t.id)
        // Without a connection a whole list would fail in a moment. It waits instead, and asks again for about ten minutes.
        val n = jobs.firstOrNull { it.track.id == t.id }?.tries ?: 0
        if (status == null && Streams.offline(e) && n < 12) { set(t.id) { it.copy(at = At.Waiting, speed = 0, stuck = false, tries = n + 1, after = System.currentTimeMillis() + minOf(60, 5 shl n.coerceAtMost(4)) * 1000L) }; run(); return@launch }
        val message = when (status) {
            401, 403 -> if (t.source == Source.Server) "Your music server refused it ($status). Check the password in Settings" else "It was refused for now ($status). Try again in a few minutes"
            404, 410 -> "The song has moved ($status). Try again to look for it anew"
            429 -> "Too many downloads at once. Try again in a few minutes"
            else -> inWords(e, "It didn't arrive. Try again")
        }
        set(t.id) { it.copy(at = At.Failed, why = message, speed = 0, stuck = false, got = was?.got ?: 0, total = was?.length?.coerceAtLeast(0) ?: 0) }
        if (jobs.none { it.open }) { lost(); if (jobs.none { it.at == At.Paused }) round = 0 }
        run()
    } } }
    private fun lost() { val n = jobs.count { it.at == At.Failed }; if (n > 0) app.say(if (n == 1) "One song didn't arrive. Look in Downloads" else "$n songs didn't arrive. Look in Downloads") }
    /** Songs that an earlier version downloaded get their covers too, without being downloaded again. */
    suspend fun fetchCovers() { var missed = 0
        for (t in app.library.data.value.downloads.values.map { it.track }) { val art = t.art?.takeIf { it.startsWith("http") } ?: continue; if (app.covers.of(art) != null) continue
            if (app.library.data.value.settings.downloadWifi && app.platform.metered()) return
            if (!has(t.id)) continue
            if (app.covers.keep(art)) missed = 0 else if (++missed == 3) return
            delay(150) } }
    /** The songs leave the list at once, and their files a little later: until then it can be taken back. */
    fun delete(ids: Set<String>) { val l = ids.mapNotNull { app.library.data.value.downloads[it] }; if (l.isEmpty()) return; val files = l.mapTo(HashSet()) { it.file }; app.library.leave(ids)
        app.say(if (l.size == 1) "Download removed" else "${l.size} downloads removed") { app.library.takeBack(files) }
        app.scope.launch { delay(UNDO + 1500); sweep(files) } }
    /** Removes the files of songs that left. What was taken back in the meantime stays. */
    fun sweep(files: Set<String>) { val d = app.library.data.value; val go = d.leaving.filter { it.file in files }; if (go.isEmpty()) return
        // A file that a song on the list plays from stays.
        val used = d.downloads.values.mapTo(HashSet()) { it.file }; app.library.gone(go.mapTo(HashSet()) { it.file })
        go.forEach { x -> if (x.file !in used) app.platform.remove(x.file); app.covers.drop(x.track.art, app.library.data.value.downloads.values.map { it.track }) } }
}

/** New versions, from the app's own releases. */
class Updates(private val app: Bbm) {
    data class Release(val version: String, val notes: String, val file: String, val url: String, val size: Long, val sha: String)
    var found by mutableStateOf<Release?>(null); var progress by mutableStateOf<Float?>(null); var shown by mutableStateOf(false); /** The floating card is up. */ var card by mutableStateOf(false); var installing by mutableStateOf(false); var note by mutableStateOf<String?>(null)
    private var revision = 0L
    suspend fun look(quiet: Boolean) {
        // The file that is being installed must not be put away by a look in between.
        if (installing) return
        if (job?.isActive == true) { if (!quiet) shown = true; return }
        val ticket = ++revision
        val previous = found
        fun stale() = ticket != revision || installing || job?.isActive == true ||
            found != previous || (quiet && !app.library.data.value.settings.updates)
        try {
            val r = Net.json("https://api.github.com/repos/$REPO/releases/latest", mapOf("Accept" to "application/vnd.github+json"), tries = 2)
            if (stale()) return
            val v = r["tag_name"].str.orEmpty().trimStart('v'); val names = r["assets"].list.associateBy { it["name"].str.orEmpty() }
            val f = app.platform.updateFile(names.keys.toList())?.let { names[it] }
            if (newer(v, app.platform.version) && f != null && f["digest"].str?.startsWith("sha256:") == true) { val n = Release(v, r["body"].str.orEmpty(), f["name"].str!!, f["browser_download_url"].str!!, f["size"].long ?: 0, f["digest"].str!!.removePrefix("sha256:"))
                val cached = withContext(Dispatchers.IO) {
                    File(dir, n.file).takeIf { it.isFile && it.length() == n.size && sum(it) == n.sha }
                }
                if (stale()) return
                if (previous?.sha != n.sha) got = 0
                found = n
                ready = cached
                note = null
                if (!quiet) shown = true else { offer(); if (ready == null && app.library.data.value.settings.updateLoad && !app.platform.metered()) fetch(byHand = false) } }
            else if (newer(v, app.platform.version)) {
                if (!quiet) note = "The package for this device is not ready yet"
            } else if (v.isNotBlank() && (previous == null || !newer(previous.version, v))) {
                note = "You have the newest version"
                found = null
                ready = null
                card = false
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (!quiet && !stale()) note = if ((e as? HttpError)?.code == 404) "You have the newest version" else "Couldn't look for updates: ${e.message}" }
    }
    private val dir get() = File(app.platform.cache, "update"); private var offered = ""; private var hand = false
    private fun sum(f: File): String { val md = java.security.MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; md.update(b, 0, k) } }; return md.digest().joinToString("") { "%02x".format(it) } }
    /** Says once that there is something new, and once that it is ready; what was put aside stays aside until the next start. */
    private fun offer() { val r = found ?: return; val k = "${r.sha}${ready != null}"; if (offered == k) return; offered = k; card = true; if (ready != null && !app.platform.front) app.platform.updateReady(r.version) }
    /** Waits for the download that runs, if one does. */
    suspend fun join() { job?.join() }
    /** The system has said how the installation went; null when the user turned it down. */
    fun over(text: String?) { installing = false; note = text; if (ready != null) card = true }
    /** How much has come, how fast, and the finished file. */
    var got by mutableStateOf(0L); var speed by mutableStateOf(0L); var ready by mutableStateOf<File?>(null); private var job: Job? = null
    val left: Int? get() = found?.let { if (speed > 0) ((it.size - got).coerceAtLeast(0) / speed).toInt() else null }
    /** Holds the download; what is here stays, and the next start goes on from there. */
    fun stop() { revision++; job?.cancel(); job = null; progress = null; speed = 0; note = null; if (app.downloads.jobs.isEmpty()) app.platform.loading(null) }
    fun install() { val f = ready ?: return; if (!f.exists()) { ready = null; fetch(); return }; installing = true; note = null; runCatching { app.platform.install(f) }.onFailure { over("The new version couldn't be installed: ${it.message ?: "try again"}"); return }; app.scope.launch { delay(60_000); installing = false } }
    /** Runs on when the window is closed, and after a break in the network. What the user started by hand is installed at once; what came by itself waits to be asked. */
    fun fetch(byHand: Boolean = true) { if (byHand) hand = true
        val r = found ?: return; if (job?.isActive == true || installing || ready != null) return; revision++; hand = byHand; progress = (got.toFloat() / r.size.coerceAtLeast(1)).coerceIn(0f, 1f); note = null
        if ((hand || app.platform.form != Form.Desk) && app.downloads.jobs.isEmpty()) app.platform.loading(Loading(1, "1-wave ${r.version}", progress ?: 0f, 0L, false, update = true))
        job = app.scope.launch {
            try {
                val part = File(dir, "${r.version}-${r.file}.part"); val f = File(dir, r.file)
                withContext(Dispatchers.IO) {
                    dir.mkdirs(); dir.listFiles()?.filter { it != part }?.forEach { it.deleteRecursively() }; if (part.length() > r.size) part.delete(); var misses = 0; var furthest = part.length()
                    while (part.length() < r.size) try { val from = part.length()
                        Net.media.newCall(Net.request(r.url, if (from > 0) mapOf("Range" to "bytes=$from-") else emptyMap())).execute().use { x -> if (!x.isSuccessful) throw HttpError(x.code, r.url); val on = x.code == 206
                            if (on && x.header("Content-Range")?.startsWith("bytes $from-") != true) throw java.io.IOException("Unexpected update range")
                            var n = if (on) from else 0L; val b = ByteArray(1 shl 16); var told = 0L; var mark = n; var at = System.nanoTime(); var pace = 0.0
                            java.io.FileOutputStream(part, on).use { o -> val i = x.body.byteStream(); while (true) { val k = i.read(b); if (k < 0) { if (n < r.size) throw java.io.EOFException("Incomplete update"); break }; ensureActive(); if (n + k > r.size) throw java.io.IOException("Unexpected update size"); o.write(b, 0, k); n += k; if (n > furthest) { furthest = n; misses = 0 }; val now = System.nanoTime(); if (now - told > 200_000_000L || n >= r.size) { told = now; val dt = (now - at) / 1e9; if (dt > 0.5) { val v = (n - mark) / dt; pace = if (pace == 0.0) v else pace * 0.6 + v * 0.4; mark = n; at = now }; val s = pace.toLong(); withContext(Dispatchers.Main) { got = n; speed = s; progress = (n.toFloat() / r.size.coerceAtLeast(1)).coerceIn(0f, 1f); if ((hand || app.platform.form != Form.Desk) && app.downloads.jobs.isEmpty()) app.platform.loading(Loading(1, "1-wave ${r.version}", progress ?: 0f, s, false, update = true)) } } } } }
                        if (part.length() < r.size) throw java.io.IOException("The network stopped") } catch (e: CancellationException) { throw e } catch (e: java.io.IOException) { ensureActive(); if (++misses > 5) throw e; delay(1500L * misses) }
                    ensureActive(); if (sum(part) != r.sha) { part.delete(); withContext(Dispatchers.Main) { got = 0 }; throw java.io.IOException("The file arrived damaged") }
                    f.delete(); if (!part.renameTo(f)) throw java.io.IOException("There is no room for the file")
                }
                ready = f; if (hand && app.platform.front) install() else offer()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (hand) note = "The update didn't arrive: ${plain(e)}" }
            progress = null; speed = 0; if (app.downloads.jobs.isEmpty()) app.platform.loading(null)
        }
    }
    private fun plain(e: Exception) = if (e is java.net.UnknownHostException) "no connection" else e.message ?: "try again"
    companion object { const val REPO = "xskysharma/1-wave"
        fun newer(a: String, b: String): Boolean { fun p(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val x = p(a); val y = p(b); for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrNull(i) ?: 0) - (y.getOrNull(i) ?: 0); if (d != 0) return d > 0 }; return false } }
}
