package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The page of an artist and the pictures of singers. Pictures are kept in build/shots; COVERS=folder gives them something to show. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ArtistTest {
    /** The next test sets up pictures of its own. */
    companion object { @OptIn(coil3.annotation.DelicateCoilApi::class) @org.junit.AfterClass @JvmStatic fun clear() = coil3.SingletonImageLoader.reset() }
    private fun pic(n: String) = System.getenv("COVERS")?.let { File(it, "$n.png").toURI().toString() }
    private val me = Ref("Mira Solen", "UCmira")
    private fun song(i: Int, video: Boolean = false) = Track("m$i", listOf("Night Garden", "Paper Boats", "Slow Light", "Kites", "Harbour", "Two Moons", "Afterglow", "Rooftops")[i % 8] + if (i > 7) " ${i / 8 + 1}" else "", listOf(me), Ref("Night Garden", "alb0"), pic("a${i % 12}"), 170 + i * 7, video = video)
    private fun disc(i: Int, kind: String) = Tile(Card(Kind.Album, "$kind$i", listOf("Night Garden", "Paper Boats", "Slow Light", "Kites", "Harbour")[i % 5], "$kind • ${2026 - i}", pic("a$i")))
    private val names = listOf("Tomas Reyl", "Anouk Vere", "The Low Tides", "Ishaan Rao", "Lena Fjord", "Koda", "Marlow & Finch", "Suri Bell")
    private val artist = Artist(Card(Kind.Artist, "UCmira", "Mira Solen", art = pic("wide")), "4.2M monthly listeners", "Mira Solen is a singer and songwriter. ".repeat(12), (0..7).map { song(it) }, null, listOf(
        Shelf("Fans might also like", names.mapIndexed { i, n -> Tile(Card(Kind.Artist, "UCs$i", n, "1.${i}M subscribers", if (i == 5) null else pic("s$i"))) }),
        Shelf("Featured on", (0..4).map { Tile(Card(Kind.Playlist, "VL$it", "Evening mix ${it + 1}", "Playlist • 50 songs", pic("a${it + 5}"))) }),
        Shelf("Live performances", (0..3).map { Song(song(it + 20, true)) }), Shelf("Videos", (0..5).map { Song(song(it + 10, true)) }),
        Shelf("Singles & EPs", (0..4).map { disc(it, "Single") }), Shelf("Albums", (0..4).map { disc(it, "Album") })), "RDmira", "RDmiraS")

    private class Stage(val app: Bbm, val scene: ImageComposeScene, val den: Float) { private var t = 0L
        suspend fun run(n: Int = 25) = repeat(n) { t += 16_000_000; scene.render(t); delay(4) }
        fun at(kind: PointerEventType, x: Float, y: Float) = scene.sendPointerEvent(kind, Offset(x * den, y * den))
        suspend fun roll(x: Float, y: Float, times: Int) = repeat(times) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(x * den, y * den), Offset(0f, 3f)); run(5) }
        fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(false) }
        fun said(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        fun sees(s: String) = nodes().any { s in said(it) }
        /** Presses the thing with this name, as a reader of the screen would. */
        suspend fun press(s: String) { var n: SemanticsNode? = nodes().first { x -> s in said(x) }; while (n != null && n.config.getOrNull(SemanticsActions.OnClick) == null) n = n.parent; n!!.config[SemanticsActions.OnClick].action!!(); run(40) }
        fun shot(name: String) = File(Shots.out, "$name.png").writeBytes(scene.render(t).encodeToData()!!.bytes) }
    private fun stage(form: Form, w: Int, h: Int, look: Look = Look.Dark, den: Float = if (form == Form.Desk) 1.25f else 2f, set: (Bbm) -> Unit = {}, f: suspend Stage.() -> Unit) = runBlocking(Dispatchers.Main) {
        val dir = kotlin.io.path.createTempDirectory().toFile(); val app = Bbm(Shots.Fake(form, dir)); app.library.settings { it.copy(welcomed = true, look = look, updates = false) }; hold("artist:UCmira", artist); app.nav.go(Page.ArtistPage("UCmira", "Mira Solen", artist.card.art)); set(app)
        val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form, still = true) }
        try { Stage(app, sc, den).apply { run(70); f() } } finally { sc.close(); app.scope.cancel(); dir.deleteRecursively() }; Unit }

    @Test fun shelvesAreSortedIntoParts() {
        assertEquals(listOf("Overview", "Songs", "Albums", "Singles", "Videos", "Live", "Playlists", "Similar", "Yours"), partsOf(artist, true).map { it.name })
        assertEquals(listOf("Overview", "Yours"), partsOf(null, true).map { it.name })
        // Two shelves of lists are one part, a shelf nobody knows is none, and "Live albums" are albums.
        val odd = artist.copy(top = emptyList(), shelves = artist.shelves.filter { it.title == "Featured on" } + Shelf("Playlists by Mira", listOf(Tile(Card(Kind.Playlist, "VLx", "Mine")))) + Shelf("Live albums", listOf(disc(7, "Album"))) + Shelf("Latest episodes", listOf(Tile(Card(Kind.Podcast, "p", "Talk")))))
        assertEquals(listOf("Overview", "Albums", "Playlists"), partsOf(odd, false).map { it.name }); assertEquals(2, partsOf(odd, false).last().shelves.size) }

    @Test fun aFaceIsASquareInEverySize() { val banner = "https://lh3.googleusercontent.com/abc=w2880-h1200-p-l90-rj"
        assertEquals("https://lh3.googleusercontent.com/abc=w720-h720-l90-rj", YtMusic.sized(banner, 720))
        assertEquals("https://lh3.googleusercontent.com/abc=w720-h720-p-l90-rj", YtMusic.sized(YtMusic.face(banner), 720)); assertEquals(YtMusic.face(banner), YtMusic.face(YtMusic.face(banner)))
        assertEquals("D" + "L", letters("Dua Lipa")); assertEquals("C", letters("Coldplay")); assertEquals("", letters("")) }

    @Test fun facesAreAskedForOnceAndKept() = runBlocking { val f = File(kotlin.io.path.createTempDirectory().toFile(), "faces.json"); var n = 0
        val ask: suspend (String, String) -> String? = { _, name -> n++; if (name == "Nobody") null else if (name == "Offline") throw java.io.IOException() else "https://lh3.googleusercontent.com/$name=w120-h120" }
        val a = Faces(f, ask); val url = "https://lh3.googleusercontent.com/Koda=w544-h544-p-l90-rj"
        assertEquals(url, a.find("UC1", "Koda")); assertEquals(url, a.find("UC1", "Koda")); assertEquals(1, n)
        assertNull(a.find("UC2", "Nobody")); assertNull(a.find("UC2", "Nobody")); assertEquals(2, n)
        // Without a line nobody is written off.
        assertNull(a.find("UC3", "Offline")); assertFalse(a.missing("UC3", "Offline"))
        assertEquals(url, Faces(f, ask).of("UC1", "Koda")); assertEquals(url, Faces(f, ask).of(null, "koda")); assertNull("another singer of that name", Faces(f, ask).of("UC9", "Koda")) }

    @Test fun phone() { for ((n, look) in listOf("dark" to Look.Dark, "light" to Look.Light)) stage(Form.Phone, 412, 915, look, set = { a -> a.library.like(song(3)) }) { shot("artist-phone-$n"); for (x in listOf("Play Mira Solen", "Shuffle", "Follow", "Back", "More for Mira Solen")) assertTrue(x, sees(x))
        if (n == "dark") { roll(200f, 700f, 5); shot("artist-phone-down"); roll(200f, 700f, 30); shot("artist-phone-end"); for (p in listOf("Songs", "Albums", "Singles", "Videos", "Playlists", "Similar", "Yours")) { press(p); shot("artist-phone-$p") } } } }
    @Test fun works() { stage(Form.Phone, 412, 915) { press("Follow"); assertTrue(app.library.data.value.saved.any { it.id == "UCmira" && it.kind == Kind.Artist && it.title == "Mira Solen" }); assertTrue(sees("Following")); press("More for Mira Solen"); assertTrue(sees("Start a station")); app.nav.back(); run(40); press("Play Mira Solen"); assertEquals("m0", app.player.queue.value.current?.id)
        press("Albums"); assertTrue(sees("5 albums")); press("Newest"); assertTrue(sees("A to Z")); press("Oldest"); assertTrue(sees("Oldest")); assertFalse(sees("Newest"))
        app.nav.back(); run(40); assertTrue(sees("Top songs")); assertFalse(sees("5 albums")) } }
    @Test fun sizes() { for ((n, w, h) in listOf(Triple("flip", 360, 374), Triple("passport", 440, 610), Triple("fold", 750, 830), Triple("side", 915, 412), Triple("small", 340, 700))) stage(Form.Phone, w, h, den = 1.5f) {
        // Nothing in the row of buttons is squeezed, whether one follows or not.
        repeat(2) { k -> for (x in listOf("Play Mira Solen", "Shuffle", "More for Mira Solen")) nodes().filter { x in said(it) && it.config.getOrNull(SemanticsProperties.Text) == null }.forEach { assertEquals("$n $x", it.size.height, it.size.width) }; if (k == 0) { shot("artist-$n"); press(if (sees("Follow")) "Follow" else "Following") } } } }
    @Test fun desk() { for ((n, look) in listOf("dark" to Look.Dark, "light" to Look.Light)) stage(Form.Desk, 1320, 860, look, set = { a -> if (n == "dark") a.library.settings { it.copy(accent = 0xFF5B6CFF) } }) { shot("artist-desk-$n"); if (n == "dark") { roll(900f, 600f, 6); shot("artist-desk-down"); press("Similar"); shot("artist-desk-Similar"); press("Follow Koda"); assertTrue(app.library.data.value.saved.any { it.title == "Koda" }); assertTrue(sees("Unfollow Koda")); press("Albums"); shot("artist-desk-Albums") } } }
    @Test fun tv() { stage(Form.Tv, 960, 540) { shot("artist-tv"); assertTrue(nodes().filter { "More for Mira Solen" in said(it) }.all { it.size.width == it.size.height }); press("Similar"); shot("artist-tv-Similar") } }
}
