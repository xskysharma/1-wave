package app.bbmplay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

/**
 * The music video of the song that plays. The song itself goes on untouched, in the quality that was chosen for it, and the video
 * is laid under it without its own sound: going there and back never interrupts the music or loses the place.
 */
class Cinema(private val app: Bbm) {
    /** Whether videos are offered at all. They are not for now: without this there is no button for them anywhere, and nothing is looked for. */
    internal var offered = false
    internal var seek: suspend (Track) -> List<Track> = Clips::find
    /** A video, ready to be shown. [laps] say where it stands while the song is heard. */
    class Show(val song: String, val clip: String, val film: Stream, val laps: List<Lap>, private val app: Bbm) {
        /** Where the video is now; below zero before it begins. */
        fun place() = Lips.place(laps, app.player.positionMs)
        val entry: SongCache.Entry get() = app.cinema.films.get(key, film.url, film.headers).also { it.window = 48 }
        val key get() = Streams.filmKey(clip, film)
        val aspect get() = film.width.toFloat() / film.height
        /** It can't be shown after all. */
        fun failed() = app.cinema.failed(this)
    }
    val films = SongCache(File(app.platform.cache, "films"), app.scope) { (if (app.platform.weak) 96L else 400L) shl 20 }.also { it.renew = app.streams::renewedFilm }

    /** Whether the listener wants to see videos. It lasts until the app is closed: nobody pays for a film he didn't ask for. */
    var on by mutableStateOf(false); private set
    var show by mutableStateOf<Show?>(null); private set
    var looking by mutableStateOf(false); private set
    /** The song that has no video, and why. */
    var missing by mutableStateOf<Pair<String, String>?>(null); private set
    /** The film fills the whole screen. */
    var full by mutableStateOf(false)
    /** The words of the song over the film. */
    var words by mutableStateOf(true)
    private var job: Job? = null; private var ahead: Pair<String, Deferred<Show?>>? = null; private val broken = HashSet<String>()

    fun offers(t: Track?) = offered && t != null && app.platform.films.isNotEmpty() && Clips.fits(t)
    fun toggle() { if (!offered) return; if (on) { on = false; full = false; job?.cancel(); ahead?.second?.cancel(); ahead = null; show = null; looking = false; missing = null } else { on = true; missing = null; follow() } }

    private fun follow() { job?.cancel(); job = app.scope.launch { app.player.queue.map { it.current }.distinctUntilChangedBy { it?.id }.collectLatest { t ->
        show = null; missing = null; looking = false; if (t == null) return@collectLatest
        if (!offers(t)) { missing = t.id to tr("No video for this one"); return@collectLatest }
        looking = true
        try { val s = (ahead?.takeIf { it.first == t.id }?.second ?: async { ready(t) }).await(); show = s; if (s == null) missing = t.id to tr("No video found for this song") }
        catch (e: CancellationException) { currentCoroutineContext().ensureActive() } catch (e: Exception) { missing = t.id to if (Streams.offline(e)) tr("Connect to watch the video") else tr("The video can't be shown right now") }
        finally { looking = false }
        // The next one is found while this one still plays, so that it is there from its first note.
        while (true) { delay(3000); val left = app.player.durationMs - app.player.positionMs; val n = app.player.queue.value.upNext.firstOrNull() ?: continue
            if (left in 1..50_000 && ahead?.first != n.id && offers(n)) { ahead?.second?.cancel(); ahead = n.id to app.scope.async(SupervisorJob()) { try { ready(n) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } } }
    } } }
    private fun failed(s: Show) { if (show !== s) return; show = null; if (broken.add(s.key)) { looking = true; app.scope.launch { val t = app.player.queue.value.current?.takeIf { it.id == s.song && on }
        val n = try { t?.let { ready(it, again = true) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (on && app.player.queue.value.current?.id == s.song) { looking = false; show = n; if (n == null) missing = s.song to tr("The video can't be shown right now") } } } else missing = s.song to tr("The video can't be shown right now") }

    /** How many lines are worth fetching: a phone's screen shows no more, and mobile data is dear. */
    internal fun lines() = if (app.platform.metered()) (if (app.library.data.value.settings.mobile == Quality.Saver) 360 else 480) else if (app.platform.form == Form.Phone || app.platform.weak) 720 else 1080

    private suspend fun ready(t: Track, again: Boolean = false): Show? { val f = found(t) ?: return null; val clip = f.clip ?: return null
        val l = app.streams.films(clip, again).filter { Streams.filmKey(clip, it) !in broken }; return Show(t.id, clip, Streams.chooseFilm(l, lines(), app.platform.films) ?: return null, f.laps, app) }

    private suspend fun found(t: Track): Clips.Found? {
        // The sound of a video is the song already.
        if (t.source == Source.YouTube && t.video) return Clips.Found(t.id)
        withContext(Dispatchers.IO) { Clips.kept(t.id) }?.let { return it }
        var sure = true; var guess: Clips.Found? = null
        for (v in seek(t)) { currentCoroutineContext().ensureActive()
            val laps = try { compare(t, v) } catch (e: TimeoutCancellationException) { sure = false; null } catch (e: CancellationException) { throw e } catch (e: Exception) { if (Streams.offline(e)) throw e; sure = false; null }
            if (laps != null) return Clips.Found(v.id, laps).also { withContext(Dispatchers.IO) { Clips.keep(t.id, it) } }
            // What could not be heard is only believed when both are equally long. It isn't kept.
            if (!sure && guess == null && t.seconds > 0 && kotlin.math.abs(t.seconds - v.seconds) <= 1) guess = Clips.Found(v.id) }
        if (guess == null && sure) withContext(Dispatchers.IO) { Clips.keep(t.id, Clips.Found(null)) }
        return guess
    }
    /** Listens to both. Null when they are not the same recording. */
    private suspend fun compare(t: Track, v: Track): List<Lap>? = withTimeout(60_000) { coroutineScope {
        val mine = async { print(whole(t) ?: throw java.io.IOException(tr("The song isn't here yet"))) }
        val its = async { val s = Streams.voice(app.streams.options(v.id)) ?: throw java.io.IOException(tr("No sound"))
            val e = films.get("voice:${v.id}", s.url, s.headers); e.hold(); try { print(app.cast.read(Playable(v, Stream(e.whole {}.path, s.codec))) ?: throw java.io.IOException(tr("The video can't be read"))) } finally { e.drop() } }
        val a = mine.await(); val b = its.await(); withContext(Dispatchers.Default) { Lips.match(a, b) } } }
    private suspend fun print(d: Decoded): Lips.Print = withContext(Dispatchers.IO) { runInterruptible { Lips.print(Automix.read(d, 0, d.facts.ms.coerceIn(1000, 1_500_000))) } }
    /** All of the song: most have come in long before they are over. One that is not heard yet is fetched here. */
    private suspend fun whole(t: Track): Decoded? { val now = app.player.queue.value.current?.id == t.id
        val s = (if (now) app.player.state.value.stream else null) ?: app.streams.of(t); if (s.hls) return null
        val e = if (s.local) null else app.songs.get(app.streams.key(t), s.url, s.headers); e?.hold(); try { e?.whole {}; return app.cast.read(Playable(t, s)) } finally { e?.drop() } }
}
