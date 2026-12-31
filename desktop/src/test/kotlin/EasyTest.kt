package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

/** One way to sort, a way back from every removal, and pages that say what to do. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class EasyTest {
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "Slow Garden", "Amber Road", "Night Market", "Glass Hills", "Far Coast")
    private val stars = listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June")
    private fun song(i: Int) = Track("https://example.org/$i.opus", names[i % 8] + if (i > 7) " ${i / 8 + 1}" else "", listOf(Ref(stars[i % 4], "UC${i % 4}")), Ref("Album ${i % 3}"), covers.getOrNull(i % maxOf(1, covers.size)), 150 + i * 37 % 200, source = Source.Archive)
    private class Stage(val app: Bbm, val scene: ImageComposeScene, val den: Float) { private var t = 0L
        suspend fun run(n: Int = 25) { repeat(n) { t += 16_000_000; scene.render(t).close(); delay(3) } }
        private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
        fun nodes() = scene.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }
        private fun says(n: SemanticsNode, w: String) = n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == w } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == w } == true || n.config.getOrNull(SemanticsActions.OnClick)?.label == w
        fun sees(w: String) = nodes().any { says(it, w) }
        fun texts() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }
        suspend fun press(w: String) { val n = nodes().last { says(it, w) && it.boundsInRoot.width > 0 }; val c = n.boundsInRoot.center; for (k in listOf(PointerEventType.Move, PointerEventType.Press)) scene.sendPointerEvent(k, c); run(3); scene.sendPointerEvent(PointerEventType.Release, c); run(35) }
        fun shot(name: String) { System.getenv("SHOTS")?.let { d -> File(d).mkdirs(); File(d, "$name.png").writeBytes(scene.render(t).encodeToData()!!.bytes) } } }
    private fun stage(form: Form, w: Int, h: Int, look: Look = Look.Black, set: (Bbm) -> Unit = {}, f: suspend Stage.() -> Unit) = runBlocking(Dispatchers.Main) {
        val dir = kotlin.io.path.createTempDirectory().toFile(); val app = Bbm(Shots.Fake(form, dir)); app.library.settings { it.copy(welcomed = true, look = look, updates = false) }; set(app)
        val den = if (form == Form.Phone) 2f else 1f; val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form, still = true) }
        try { Stage(app, sc, den).apply { run(40); f() } } finally { sc.close(); app.scope.cancel(); dir.deleteRecursively() }; Unit }
    private fun Bbm.kept(l: List<Track>) = l.forEachIndexed { i, t -> library.downloaded(Downloaded(t, "/nowhere/${t.title}.opus", 4_000_000, "Opus", 160, 1000L + i)) }

    @Test fun everyOrder() { val l = (0..5).map(::song) + song(6).copy(artists = emptyList(), album = null); fun by(o: Order, plays: Map<String, Int> = emptyMap(), last: Boolean = false) = ordered(l, o, plays, last)
        assertEquals(l, by(Order.Own)); assertEquals(l, by(Order.Added)); assertEquals(l.reversed(), by(Order.Added, last = true))
        assertEquals(l.map { it.title }.sorted(), by(Order.Title).map { it.title }); assertEquals("no singer: last", l[6], by(Order.Artist).last()); assertEquals("no album: last", l[6], by(Order.Album).last())
        assertEquals(l.map { it.seconds }.sortedDescending(), by(Order.Length).map { it.seconds }); assertEquals(listOf(l[4], l[2], l[0]), by(Order.Plays, mapOf(l[2].id to 3, l[4].id to 9)).take(3)) }
    @Test fun putBackWhereItWas() { fun back(was: String, now: String, ids: String) = putBack(was.toList(), now.toList(), ids.map { it.toString() }.toSet()) { it.toString() }.joinToString("")
        assertEquals("abcd", back("abcd", "acd", "b")); assertEquals("abcd", back("abcd", "", "abcd")); assertEquals("what is new stays", "abcxd", back("abcd", "axd", "bc")); assertEquals("only what is asked for", "abd", back("abcd", "ad", "b")); assertEquals("nothing twice", "abcd", back("abcd", "abcd", "b")) }
    @Test fun aSortIsRemembered() = stage(Form.Phone, 412, 915, set = { a -> (0..11).forEach { a.library.like(song(it)) }; a.nav.go(Page.Mine2("liked")) }) {
        assertTrue(sees("Newest")); press("Sorted by Newest. Change the order"); assertTrue(sees("Most played")); shot("sort-sheet"); press("Title"); assertTrue(sees("Sorted by Title. Change the order")); shot("sort-liked")
        val t = texts().filter { x -> names.any { x.startsWith(it) } }; assertEquals(t.sorted(), t); app.library.save(); assertEquals("Title", Library(app.platform.dir, app.scope).data.value.orders["liked"])
        press("Sorted by Title. Change the order"); press("Newest"); assertTrue("what is usual needs no note", app.library.data.value.orders.isEmpty()) }
    @Test fun aSongLeavesAPlaylistAndComesBack() = stage(Form.Phone, 412, 915, set = { a -> val p = a.library.create("Road trip", (0..5).map(::song)); a.nav.go(Page.OwnList(p.id)) }) {
        val ids = { app.library.data.value.playlists[0].tracks.map { it.title } }; val was = ids()
        press("More for ${was[1]}"); shot("list-menu"); press("Remove from this playlist"); assertEquals(was - was[1], ids()); assertTrue(sees("Undo")); shot("undo"); press("Undo"); assertEquals(was, ids()); assertFalse(sees("Undo"))
        press("More for ${was[1]}"); press("Move to a place…"); press("First"); assertEquals(listOf(was[1], was[0]), ids().take(2)) }
    @Test fun aPlaylistComesBack() = stage(Form.Desk, 1320, 860, set = { a -> listOf("One", "Two", "Three").forEach { n -> a.library.create(n, (0..5).map(::song)) }; a.nav.go(Page.Mine) }) { val was = app.library.data.value.playlists
        dropLists(app, setOf(was[1].id), "Deleted Two"); run(20); assertEquals(2, app.library.data.value.playlists.size); shot("undo-desk"); KeyEvent(Key.Z, KeyEventType.KeyDown, isCtrlPressed = true).let { if (!scene.sendKeyEvent(it)) app.nav.keys?.invoke(it) }; run(10); assertEquals(was, app.library.data.value.playlists) }
    /** Many playlists or albums are searched instead of scrolled; a few need no field. */
    @Test fun aLongLibraryHasASearch() { fun fill(a: Bbm, n: Int) { (1..n).forEach { a.library.create("Mix $it", listOf(song(it))); a.library.keep(Card(Kind.Album, "al$it", "Record $it", "Asha Rao")) }; a.nav.go(Page.Mine) }
        suspend fun Stage.type(field: String, w: String) { nodes().last { it.config.getOrNull(SemanticsActions.SetText) != null && it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(field) == true }.config[SemanticsActions.SetText].action!!(androidx.compose.ui.text.AnnotatedString(w)); run(30) }
        for ((form, w, h) in listOf(Triple(Form.Phone, 412, 915), Triple(Form.Desk, 1320, 860))) {
            stage(form, w, h, set = { fill(it, 3) }) { assertTrue(!sees("Find a playlist")) }
            stage(form, w, h, set = { fill(it, 20) }) { assertTrue(sees("Find a playlist")); shot("find-$form"); type("Find a playlist", "mix 17"); assertTrue("$form" + texts(), sees("Mix 17") && !sees("Mix 15")); type("Find a playlist", "zzz"); assertTrue(sees("No playlist with this name") && sees("Find a playlist")); shot("find-none-$form")
                press("Albums"); type("Find an album", "record 4"); assertTrue("$form" + texts(), sees("Record 4") && !sees("Record 20")); shot("find-album-$form") } } }
    @Test fun downloadsWaitBeforeTheirFilesGo() = stage(Form.Phone, 412, 915, set = { a -> a.kept((0..9).map(::song)); a.nav.go(Page.Mine2("downloads")) }) { val was = app.library.data.value.downloads; shot("downloads")
        val f = File(app.platform.dir, "song.opus").apply { writeText("x") }; app.library.downloaded(Downloaded(song(20), f.path, 1, "Opus", 160, 5)); app.downloads.delete(setOf(song(20).id, song(1).id)); run(10); assertEquals(9, app.library.data.value.downloads.size); assertTrue(f.exists()); assertEquals(2, app.library.data.value.leaving.size)
        press("Undo"); assertEquals(was.keys + song(20).id, app.library.data.value.downloads.keys); assertTrue(app.library.data.value.leaving.isEmpty()); app.downloads.sweep(setOf(f.path)); assertEquals(11, app.library.data.value.downloads.size)
        app.downloads.delete(setOf(song(20).id)); app.downloads.sweep(setOf(f.path)); assertTrue(app.library.data.value.leaving.isEmpty()) }
    @Test fun queuedSongsComeBack() = stage(Form.Phone, 412, 915, set = { a -> a.library.editQueued { (0..5).map(::song) } }) { val l = app.library.data.value.queuedSongs; app.player.playQueued(3); run(5)
        fun drop(gone: Set<Int>) { app.player.arrangeQueued(l.indices.filter { it !in gone }); app.player.unqueued(l, gone); assertEquals(l, app.library.data.value.queuedSongs); assertEquals(l, app.player.queue.value.tracks); assertEquals(3, app.player.queue.value.index) }
        drop(setOf(1)); drop(setOf(0, 5)); drop(setOf(3)); drop(setOf(2, 3, 4)) }
    @Test fun wordsAndNotCodes() { assertEquals(OFFLINE, plain(java.net.UnknownHostException("music.youtube.com"))); assertEquals(OFFLINE, plain(IOException("Unable to resolve host"))); assertTrue("full" in plain(IOException("write failed: ENOSPC (No space left on device)")))
        assertTrue("(500)" in plain(HttpError(500, "https://a/b"))); assertEquals("This list is empty.", plain(IOException("This list is empty."))); assertFalse("json" in plain(IllegalArgumentException("Unexpected json token at offset 3")).lowercase()); assertEquals("This song is private", plain(Unplayable("This song is private"))) }
    @Test fun nothingTwice() = stage(Form.Phone, 412, 915, set = { a -> a.library.create("Road trip", listOf(song(1))); a.library.create("Gym"); a.library.like(song(1)); a.nav.go(Page.Mine2("liked")) }) { press("More for ${song(1).title}"); press("Add to a playlist"); assertTrue(sees("Already in this playlist")); shot("add"); press("Road trip"); assertTrue(sees("Already in Road trip")); assertEquals(1, app.library.data.value.playlists.first { it.name == "Road trip" }.tracks.size) }
    /** Pages without music and without internet, for people to look at; with the internet away, the downloads are offered. */
    @Test fun emptyAndOffline() = try { for ((n, form, w) in listOf(Triple("phone", Form.Phone, 412), Triple("desk", Form.Desk, 1320), Triple("tv", Form.Tv, 960))) { val h = when (form) { Form.Phone -> 915; Form.Desk -> 860; else -> 540 }
        for (p in listOf("liked", "downloads", "queued")) stage(form, w, h, set = { it.nav.go(Page.Mine2(p)) }) { assertTrue("$n $p", sees("Find songs")); shot("empty-$n-$p") }
        stage(form, w, h, set = { it.library.settings { s -> s.copy(welcomed = false) } }) { assertTrue(n, sees("Bring my playlists")); shot("welcome-$n") }
        stage(form, w, h, set = { Net.configureProxy(ProxyAddress.read("http://127.0.0.1:9")); it.kept((0..4).map(::song)); it.nav.go(Page.Opened(Card(Kind.Album, "offline-$n", "Far Coast", "Asha Rao"))) }) { var k = 0; while (!sees("You're offline") && k++ < 300) run(10); assertTrue(n + texts(), sees("Play my downloads")); shot("offline-$n"); press("Play my downloads"); assertEquals(5, app.player.queue.value.tracks.size) } } } finally { Net.configureProxy(null) }
    @Test fun lists() { for ((n, form, w) in listOf(Triple("phone", Form.Phone, 412), Triple("desk", Form.Desk, 1320), Triple("tv", Form.Tv, 960))) for (look in listOf(Look.Black, Look.Cream)) { val h = when (form) { Form.Phone -> 915; Form.Desk -> 860; else -> 540 }
        val set = { a: Bbm -> (11 downTo 0).forEach { a.library.like(song(it)) }; a.kept((0..9).map(::song)); a.library.create("Road trip", (0..9).map(::song)); a.library.order("liked", "Title"); Unit }
        stage(form, w, h, look, { set(it); it.nav.go(Page.Mine2("liked")) }) { shot("list-$n-$look-liked") }; stage(form, w, h, look, { set(it); it.nav.go(Page.Mine2("downloads")) }) { shot("list-$n-$look-downloads") }; stage(form, w, h, look, { set(it); it.nav.go(Page.OwnList(it.library.data.value.playlists[0].id)) }) { shot("list-$n-$look-own") } } }
}
