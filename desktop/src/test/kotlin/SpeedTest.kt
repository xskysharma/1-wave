package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assume
import org.junit.Test
import java.io.File

/** How long the pictures take while pages open, lists move and the player comes up, on a phone, a computer and a television. Everything is painted in software here: only the comparison of two versions says something. SPEED=name of the version, COVERS=folder. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SpeedTest {
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private fun art(i: Int) = covers.getOrNull(i % maxOf(1, covers.size))
    internal fun song(i: Int) = Track("https://example.org/$i.opus", "Song number $i", listOf(Ref("Singer ${i % 9}", "UC$i")), Ref("Album ${i % 12}"), art(i), 190 + i, source = Source.Archive)
    private fun card(i: Int, k: Kind) = Card(k, "$k-$i", "$k number $i", if (k == Kind.Artist) "" else "Album • Singer ${i % 9}", art(i + 3))
    /** As the real app does it: a finished picture is told so, and is not copied each time it is drawn. */
    private class Desk0(form: Form, dir: File) : Shots.Base(form, dir) { override fun settled(b: androidx.compose.ui.graphics.ImageBitmap) = b.also { it.asSkiaBitmap().setImmutable() } }
    /** The app on a screen that is never seen. With WORK=1 only the app's own work is timed, the part that costs the same on every graphics chip: the drawing is written down but not painted. */
    private class Stage(val w: Int, val h: Int, den: Float, content: @androidx.compose.runtime.Composable () -> Unit) { private val dry = (System.getenv("WORK") == "1").also { if (it) ImageComposeScene(8, 8).close() }
        private val seen = if (dry) null else ImageComposeScene(w, h, Density(den), coroutineContext = Dispatchers.Main, content = content)
        private val pace = if (dry) androidx.compose.ui.platform.FrameRecomposer(Dispatchers.Main) else null; private val quiet = pace?.let { f -> androidx.compose.ui.scene.CanvasLayersComposeScene(f, density = Density(den), size = androidx.compose.ui.unit.IntSize(w, h)).also { it.setContent(f.compositionContext, content) } }
        fun render(t: Long) { if (seen != null) seen.render(t).close() else org.jetbrains.skia.PictureRecorder().use { r -> pace!!.performFrame(t); quiet!!.measureAndLayout(); quiet.draw(r.beginRecording(org.jetbrains.skia.Rect.makeWH(w.toFloat(), h.toFloat())).asComposeCanvas()); r.finishRecordingAsPicture().close() } }
        fun png(t: Long) = seen?.render(t)?.encodeToData()?.bytes; fun stirred() = seen?.hasInvalidations() ?: (pace!!.hasPendingWork() || quiet!!.hasPendingMeasureOrLayout || quiet.hasPendingDraw); fun close() { seen?.close(); quiet?.close(); pace?.close() }
        fun point(e: PointerEventType, at: Offset, by: Offset = Offset.Zero, type: PointerType = PointerType.Mouse, ms: Long = System.currentTimeMillis()) { seen?.sendPointerEvent(e, at, by, type = type, timeMillis = ms); quiet?.sendPointerEvent(e, at, by, type = type, timeMillis = ms) } }
    private val said = LinkedHashMap<String, ArrayList<FloatArray>>()
    private fun put(k: String, v: FloatArray) { said.getOrPut(k) { ArrayList() }.add(v) }
    @Test fun all() = runBlocking(Dispatchers.Main) { val name = System.getenv("SPEED"); Assume.assumeNotNull(name)
        YtMusic.region = "IN"; YtMusic.language = "en"; val songs = (0 until 400).map(::song)
        val forms = (System.getenv("FORMS") ?: "phone,desk,tv").split(','); val rounds = (System.getenv("ROUNDS") ?: "4").toInt(); val looks = (System.getenv("LOOKS") ?: "Dark").split(',').map { Look.valueOf(it) }
        for (look in looks) for (f in forms) { said.clear(); val form = when (f) { "phone" -> Form.Phone; "tv" -> Form.Tv; else -> Form.Desk }; val (w, h, den) = when (f) { "phone" -> Triple(540, 1200, 1.3125f); "tv" -> Triple(960, 540, 1f); else -> Triple(1320, 860, 1f) }
            repeat(rounds) { round(it, form, look, w, h, den, songs) }
            for ((k, l) in said) {
                val late = if (l.size > 1) l.drop(1) else l
                val mid = (0..3).map { i -> late.map { it[i] }.sorted()[late.size / 2] }
                println("SPEED %-8s %-5s %-5s %-12s median %6.1f  slow tenth %6.1f  slowest %6.1f  all %7.0f | first round %6.0f".format(name, f, look, k, mid[0], mid[1], mid[2], mid[3], l[0][3]))
            }
        }
    }
    /** Fills the app with the same songs and shelves every time. */
    internal fun seed(a: Bbm, songs: List<Track>, look: Look = Look.Dark) { YtMusic.region = "IN"; YtMusic.language = "en"
        val feed = Feed(listOf(Shelf("New albums", (0..9).map { Tile(card(it, Kind.Album)) }), Shelf("Quick picks", (4..19).map { Song(song(it)) }), Shelf("Similar artists", (0..7).map { Tile(card(it, Kind.Artist)) }), Shelf("Playlists for today", (2..9).map { Tile(card(it, Kind.Playlist)) }), Shelf("More albums", (10..19).map { Tile(card(it, Kind.Album)) }), Shelf("Songs again", (24..39).map { Song(song(it)) })))
        hold("home:IN:en:null", feed); hold("charts:IN:en", feed); hold("explore:IN:en", feed); hold("moods:IN:en", Feed(emptyList())); val loved = (0..7).map { card(it, Kind.Artist) }; hold("favourites:IN:en:" + loved.joinToString { it.id + ":" + it.title }, songs.take(16))
        a.library.settings { it.copy(welcomed = true, updates = false, look = look, favouriteArtists = loved) }; songs.forEach { a.library.like(it) }; songs.take(24).forEach { a.library.played(it); a.library.listened(it, 180) }
        a.library.create("Road trip", songs.take(60)); a.library.create("Late nights", songs.drop(9).take(20));  }
    private suspend fun round(n: Int, form: Form, look: Look, w: Int, h: Int, den: Float, songs: List<Track>) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Desk0(form, dir)); if (form == Form.Tv) a.light = true
        seed(a, songs, look); val mute = (a.platform as Desk0).mute; mute.at = 62_000; a.player.play(songs.take(40), 2, "Road trip"); delay(150); mute.load(Playable(songs[2], Stream("x", "Opus", 160)), 62_000, true)
        var t = 0L; val ms = ArrayList<Float>(); val born = System.nanoTime(); val sc = Stage(w, h, den) { BbmApp(a, form) }
        fun one() { t += 16_666_667; val t0 = System.nanoTime(); sc.render(t); ms += (System.nanoTime() - t0) / 1e6f }
        fun say(k: String) { val s = ms.sorted(); put(k, floatArrayOf(s[s.size / 2], s[s.size * 9 / 10], s.last(), s.sum())); ms.clear() }
        suspend fun part(k: String?, frames: Int, go: suspend (Int) -> Unit = {}) { ms.clear(); repeat(frames) { go(it); one(); delay(1) }; if (k != null) say(k) else ms.clear() }
        suspend fun rest() { repeat(50) { one(); delay(4) }; ms.clear() }
        val x = w * 0.5f; var y = 0f
        suspend fun move(k: String, times: Int, up: Boolean = false) = if (form == Form.Phone) { ms.clear(); repeat(times) { y = h * (if (up) 0.35f else 0.7f); sc.point(PointerEventType.Press, Offset(x, y), type = PointerType.Touch, ms = t / 1_000_000)
                repeat(9) { y += h * (if (up) 0.035f else -0.035f); sc.point(PointerEventType.Move, Offset(x, y), type = PointerType.Touch, ms = t / 1_000_000 + 16); one(); delay(1) }; sc.point(PointerEventType.Release, Offset(x, y), type = PointerType.Touch, ms = t / 1_000_000 + 17); repeat(16) { one(); delay(1) } }; say(k) }
            else part(k, times * 25) { if (it % 6 == 0) sc.point(PointerEventType.Scroll, Offset(x, h * 0.5f), Offset(0f, if (up) -2f else 2f)) }
        one(); val first = (System.nanoTime() - born) / 1e6f; ms.clear(); put("first", floatArrayOf(first, first, first, first)); part("opening", 40); rest(); part("rest", 20); var moved = 0; repeat(60) { t += 16_666_667; if (sc.stirred()) { moved++; sc.render(t) }; delay(16) }; put("redraws/60", FloatArray(4) { moved.toFloat() }); ms.clear()
        move("home", 3); move("home-up", 3, true); rest()
        part("to-liked", 30) { if (it == 0) a.nav.go(Page.Mine2("liked")) }; rest(); move("liked", 5); rest(); System.getenv("SHOTS")?.let { s -> if (n == 0) File(s, "speed-${System.getenv("SPEED")}-$form-$look.png").let { f -> sc.png(t)?.let(f::writeBytes) } }
        part("to-list", 30) { if (it == 0) a.nav.go(Page.OwnList(a.library.data.value.playlists.first { p -> p.name == "Road trip" }.id)) }; rest(); move("list", 3); rest()
        part("to-explore", 30) { if (it == 0) a.nav.go(Page.Explore) }; rest(); part("to-mine", 30) { if (it == 0) a.nav.go(Page.Mine) }; rest()
        part("player", 40) { if (it == 0) a.nav.show() }; rest(); part("player-rest", 20); part("player-shut", 30) { if (it == 0) a.nav.close() }; sc.close(); a.scope.cancel(); dir.deleteRecursively() }
}
