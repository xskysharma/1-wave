package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Playlists, queued songs and liked songs in a real window. Pictures are kept in build/shots; COVERS=folder gives the songs covers. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ListsTest {
    private val art = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private val names = listOf("Beliya" to "B Praak", "Mera Yaar" to "Ammy Virk", "Qismat" to "Ammy Virk", "Parindey" to "Bilal Saeed", "Waalian" to "Harnoor", "Chann Vekhya" to "Harnoor", "Khaab" to "Akhil", "Tera Mera Viah" to "Jass Manak")
    private fun song(i: Int) = names[i % names.size].let { (n, a) -> Track("s$i", if (i < names.size) n else "$n ${i + 1}", listOf(Ref(a)), Ref(n), art.getOrNull(i % maxOf(1, art.size)), 180 + i % 90, source = Source.File) }
    private class Stage(val app: Bbm, val scene: ImageComposeScene, val den: Float) { private var t = 0L
        suspend fun run(n: Int = 25) = repeat(n) { t += 16_000_000; scene.render(t); delay(4) }
        fun at(kind: PointerEventType, x: Float, y: Float) = scene.sendPointerEvent(kind, Offset(x * den, y * den))
        suspend fun tap(x: Float, y: Float) { at(PointerEventType.Move, x, y); at(PointerEventType.Press, x, y); run(3); at(PointerEventType.Release, x, y); run(30) }
        /** A window of its own does not move the focus by the arrows, as a television does. */
        suspend fun key(k: Key) { val way = when (k) { Key.DirectionDown -> FocusDirection.Down; Key.DirectionRight -> FocusDirection.Right; else -> null }; if (way != null) { focus?.moveFocus(way); return run(3) }; scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown)); run(2); scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp)); run(2) }
        companion object { var focus: FocusManager? = null }
        fun shot(name: String) = File(Shots.out, "$name.png").writeBytes(scene.render(t).encodeToData()!!.bytes)
    }
    private fun stage(form: Form, w: Int, h: Int, look: Look = Look.Dark, still: Boolean = true, set: (Bbm) -> Unit = {}, f: suspend Stage.() -> Unit) = runBlocking(Dispatchers.Main) {
        val dir = kotlin.io.path.createTempDirectory().toFile(); val app = Bbm(Shots.Fake(form, dir)); app.library.settings { it.copy(welcomed = true, look = look, updates = false) }; set(app)
        val den = if (form == Form.Desk) 1.25f else 2f; val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { Stage.focus = androidx.compose.ui.platform.LocalFocusManager.current; BbmApp(app, form, still = still) }
        try { Stage(app, sc, den).apply { run(60); f() } } finally { sc.close(); app.scope.cancel(); dir.deleteRecursively() }; Unit }
    private fun Bbm.lists() { library.create("Gym", (4..7).map(::song)); library.create("Late nights", (2..40).map(::song)); library.create("From Spotify", (5..60).map(::song), imported = true); library.create("Road trip", (3..12).map(::song)); library.create("Beliya mix", (0..79).map(::song)) }

    @Test fun library() { for ((n, look) in listOf("dark" to Look.Dark, "light" to Look.Light, "black" to Look.Black)) stage(Form.Phone, 412, 915, look, set = { it.lists(); it.nav.go(Page.Mine) }) { repeat(6) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(400f, 900f), Offset(0f, 6f)); run(8) }; run(60); shot("lists-phone-$n")
        if (n == "dark") { app.library.arrangePlaylists(grid = false); run(40); shot("lists-phone-rows") } } }
    @Test fun wide() { stage(Form.Desk, 1320, 860, set = { it.lists(); it.nav.go(Page.Mine) }) { run(60); at(PointerEventType.Move, 420f, 600f); run(40); shot("lists-desk") }; stage(Form.Tv, 960, 540, set = { it.lists(); it.nav.go(Page.Mine) }) { repeat(8) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(900f, 600f), Offset(0f, 6f)); run(6) }; run(60); shot("lists-tv") } }
    @Test fun remote() { stage(Form.Tv, 960, 540, set = { a -> a.library.editQueued { (0..199).map(::song) }; a.lists(); a.nav.go(Page.Mine) }) { run(60); repeat(6) { key(Key.DirectionDown); run(14); shot("tv-down$it") }; run(40); shot("tv-focus") } }
    @Test fun remotePicks() { stage(Form.Tv, 960, 540, set = { a -> a.library.editQueued { (0..199).map(::song) }; a.nav.go(Page.Mine); a.nav.go(Page.Mine2("queued")) }) { run(60); /* From Play, one step to the key that picks. */ key(Key.DirectionRight); run(14); key(Key.Enter); run(20); shot("tv-p1"); repeat(3) { key(Key.DirectionDown); run(14) }; key(Key.Enter); run(20); shot("tv-p2"); key(Key.DirectionRight); run(20); shot("tv-p3")
        key(Key.DirectionDown); key(Key.Enter); run(20); assertEquals(listOf("s2", "s0", "s1"), app.library.data.value.queuedSongs.take(3).map { it.id }) } }
    @Test fun moveAndNotice() { stage(Form.Phone, 412, 915, set = { a -> a.library.editQueued { (0..999).map(::song) } ; a.nav.go(Page.Mine); a.nav.go(Page.Mine2("queued")) }) { run(30); tap(357f, 113f); tap(180f, 400f); tap(180f, 330f); shot("queue-picks"); tap(70f, 795f); run(40); shot("queue-move"); tap(117f, 727f); assertEquals(listOf("s2", "s1", "s0", "s3"), app.library.data.value.queuedSongs.take(4).map { it.id }) } }
    /** The two mixes of an older version: one folder, a word about it, and the way back. */
    @Test fun copiesAreCombined() = runBlocking(Dispatchers.Main) { val dir = kotlin.io.path.createTempDirectory().toFile()
        File(dir, "library.json").writeText(json.encodeToString(LibraryData.serializer(), LibraryData(playlists = listOf(Playlist("1", "Search", (0..55).map(::song)), Playlist("2", "Search", (listOf(0) + (20..70)).map(::song)), Playlist("3", "Search", (0..55).map(::song))), settings = Settings(welcomed = true, look = Look.Dark, updates = false))))
        val app = Bbm(Shots.Fake(Form.Phone, dir)); app.nav.go(Page.Mine); val sc = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { BbmApp(app, Form.Phone, still = true) }
        try { Stage(app, sc, 2f).apply { run(60); assertEquals(listOf(71), app.library.data.value.playlists.map { it.tracks.size }); shot("lists-combined"); app.library.separateCombined(); run(20); assertEquals(3, app.library.data.value.playlists.size) } } finally { sc.close(); app.scope.cancel(); dir.deleteRecursively() }; Unit }
    /** The wheel comes in turning, and a finger that moves to the side turns it further. A touch on a cover plays that song. */
    @Test fun wheel() { org.junit.Assume.assumeTrue("needs COVERS", art.isNotEmpty()); stage(Form.Phone, 412, 915, still = false, set = { a -> a.lists(); a.nav.go(Page.OwnList(a.library.data.value.playlists.first { it.name == "Beliya mix" }.id)) }) { shot("wheel-0"); run(90); shot("wheel-1")
        val x = 206f; val y = 205f; at(PointerEventType.Move, x, y - 100); at(PointerEventType.Press, x, y - 100); for (k in 1..8) { at(PointerEventType.Move, x + 11f * k, y - 100 + k * 4f); run(1) }; shot("wheel-2"); at(PointerEventType.Release, x + 88, y - 68); run(150); shot("wheel-3")
        assertNull("turning is no touch", app.player.queue.value.current); tap(x, y - 100); assertNotNull(app.player.queue.value.current); assertEquals(80, app.player.queue.value.tracks.size) } }
    @Test fun wheelMath() { val l = (0..30).map { song(it).copy(art = "a${it % 7}") }; assertEquals(12, wheelOf(l).size); assertEquals(emptyList<Track>(), wheelOf(l.map { it.copy(art = "a") })); for (n in 5..20) { val w = wheelOf((0 until n).map { song(it).copy(art = "a$it") }); assertEquals(0, w.size % 2); w.indices.forEach { assertNotEquals("$n", w[it].art, w[(it + 1) % w.size].art) } }
        assertEquals(0, coverAt(0f, -.35f, 0f, 12)); assertEquals(3, coverAt(.35f, 0f, 0f, 12)); assertEquals(11, coverAt(0f, -.35f, 30f, 12)); assertEquals(-1, coverAt(0f, 0f, 0f, 12)); assertEquals(-1, coverAt(.5f, .5f, 0f, 12)); assertEquals("Ammy Virk", singers((0..3).map(::song)).first().name) }
    @Test fun opened() { stage(Form.Phone, 412, 915, set = { it.lists(); it.nav.go(Page.OwnList(it.library.data.value.playlists[0].id)) }) { run(60); shot("lists-open") } }
    @Test fun liked() { stage(Form.Phone, 412, 915, set = { a -> (19 downTo 0).forEach { a.library.like(song(it)) }; a.nav.go(Page.Mine); a.nav.go(Page.Mine2("liked")) }) { run(40); shot("liked-phone")
        // Held, a song starts a selection; the next touch adds to it.
        at(PointerEventType.Move, 180f, 420f); at(PointerEventType.Press, 180f, 420f); val t0 = System.nanoTime(); while (System.nanoTime() - t0 < 900_000_000L) run(5); at(PointerEventType.Release, 180f, 420f); run(20); tap(180f, 490f); shot("liked-picks")
        assertFalse(app.nav.open); assertEquals(20, app.library.data.value.liked.size) } }
    @Test fun aSongIsDraggedInALongQueue() { stage(Form.Phone, 412, 915, set = { a -> a.library.editQueued { (0..999).map(::song) }; a.nav.go(Page.Mine); a.nav.go(Page.Mine2("queued")) }) { run(40); shot("queue-phone")
        val x = 412f - 34f; val y = 420f; fun ids() = app.library.data.value.queuedSongs.map { it.id }
        val old = ids()
        at(PointerEventType.Move, x, y); at(PointerEventType.Press, x, y); run(4); for (k in 1..10) { at(PointerEventType.Move, x, y + 13.2f * k); run(2) }; run(10); shot("queue-drag"); at(PointerEventType.Release, x, y + 132f); run(20)
        val new = ids(); assertEquals(old.toSet(), new.toSet()); val a = old.indices.first { old[it] != new[it] }; assertEquals("two places further down", old[a], new[a + 2]); assertEquals(old[a + 1], new[a])
        // Held at the edge, the list runs along underneath, far past where the song began.
        at(PointerEventType.Move, x, y); at(PointerEventType.Press, x, y); run(3); at(PointerEventType.Move, x, 700f); run(4); at(PointerEventType.Move, x, 800f); run(160); val held = ids(); at(PointerEventType.Release, x, 800f); run(20)
        val b = held.indices.first { held[it] != ids()[it] }; val to = ids().indexOf(held[b]); println("dragged from $b to $to"); assertTrue("$to", to > b + 15); assertEquals(1000, ids().toSet().size); shot("queue-after") } }
}
