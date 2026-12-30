package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The large layouts, without a network: nothing is shown twice, and the listening panel stays the way it was left. SHOTS=folder keeps the pictures. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LayoutTest {
    private val dir = File("build/layout-${ProcessHandle.current().pid()}-${System.nanoTime()}").apply { mkdirs(); deleteOnExit() }
    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "Slow Garden", "Amber Road", "Night Market", "Glass Hills", "Far Coast", "Velvet Hour", "Blue Static", "Open Window", "Little Suns")
    private fun art(i: Int): String { val f = File(dir, "art-$i.png"); if (!f.exists()) { val b = BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB); val g = b.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val h = i * 0.137f; g.paint = GradientPaint(0f, 0f, Color.getHSBColor(h, .62f, .92f), 600f, 600f, Color.getHSBColor(h + .14f, .75f, .38f)); g.fillRect(0, 0, 600, 600)
        for (k in 0..4) { g.color = Color.getHSBColor(h + .3f + k * .05f, .5f, .95f).let { Color(it.red, it.green, it.blue, 90) }; val z = 420 - k * 70; g.fillOval(90 + (i * 53 + k * 40) % 260, 130 + (i * 31 + k * 20) % 200, z, z) }
        g.dispose(); ImageIO.write(b, "png", f) }; return f.toURI().toString() }
    private fun song(i: Int) = Track("https://example.org/$i.opus", names[i % names.size] + if (i >= names.size) " ${i / names.size + 1}" else "", listOf(Ref(listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June")[i % 4], "UC$i")), Ref("First Light"), art(i % 12), 190 + i * 3, source = Source.Archive)
    private fun card(i: Int, k: Kind = Kind.Album) = Card(k, "layout-card-$k-$i", if (k == Kind.Artist) listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June", "Ode", "Tall Pines", "Rukh", "Sol")[i % 8] else names[(i + 3) % 12], if (k == Kind.Artist) "" else "Album • " + listOf("Asha Rao", "The Lanterns", "Kabir Sen")[i % 3], art((i + 3) % 12))
    private fun app(form: Form, set: (Bbm) -> Unit = {}): Bbm { val songs = (0..23).map(::song)
        val feed = Feed(listOf(Shelf("New albums", (0..9).map { Tile(card(it)) }), Shelf("Quick picks", (4..19).map { Song(song(it)) }), Shelf("Playlists for today", (2..9).map { Tile(card(it, Kind.Playlist)) })))
        val a = Bbm(Shots.Fake(form, File(dir, "app-${System.nanoTime()}"))); hold("home:IN:en:null", feed); hold("charts:IN:en", Feed(emptyList())); hold("explore:IN:en", feed); hold("moods:IN:en", Feed(emptyList()))
        val stars = (0..7).map { card(it, Kind.Artist) }; hold("favourites:IN:en:" + stars.joinToString { it.id + ":" + it.title }, songs.take(16))
        a.library.settings { it.copy(welcomed = true, updates = false, favouriteArtists = stars, accent = System.getenv("ACCENT")?.toLong(16)) }; songs.take(9).forEach { a.library.like(it) }; songs.take(12).forEach { a.library.played(it) }; a.library.create("Road trip", songs.take(9)); a.library.create("Late nights", songs.drop(9).take(8)); set(a); return a }
    private suspend fun Bbm.start() { val l = (0..11).map(::song); (platform as Shots.Fake).mute.at = 62_000; player.play(l, 2, "Road trip"); delay(200); (platform as Shots.Fake).mute.load(Playable(l[2], Stream("x", "Opus", 160)), 62_000, true) }

    private class Scene(val sc: ImageComposeScene, val name: String) {
        var t = 0L
        suspend fun run(n: Int = 60) { repeat(n) { t += 32_000_000; sc.render(t); delay(8) } }
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        fun nodes() = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }
        fun said(what: String) = nodes().filter { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(what) == true || n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == what } == true }
        fun keys(what: String) = nodes().count { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(what) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
        /** How often a text stands on the screen, in sight. */
        fun titles(what: String) = nodes().count { it.config.getOrNull(SemanticsProperties.Text)?.any { x -> x.text == what } == true && it.boundsInRoot.height > 1f }
        suspend fun press(what: String, first: Boolean = false) { val l = nodes().filter { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(what) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }; assertTrue("$name: $what is there", l.isNotEmpty()); val n = if (first) l.minBy { it.boundsInRoot.left } else l.first(); n.config[SemanticsActions.OnClick].action!!.invoke(); run() }
        fun shot(n: String) { System.getenv("SHOTS")?.let { File(it).mkdirs(); File(it, "$n.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } } }
    private suspend fun scene(app: Bbm, form: Form, w: Int, h: Int, name: String, den: Float = System.getenv("DEN")?.toFloat() ?: 1f, more: suspend Scene.() -> Unit) { YtMusic.region = "IN"; YtMusic.language = "en"
        val s = Scene(ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { if (System.getenv("BAR") == null || form != Form.Desk) BbmApp(app, form, still = true) else androidx.compose.foundation.layout.Column { TitleRow("Neon Rivers • Kabir Sen", true, true, false, {}, {}, {}, lead = { Ways(app.nav, it) }) { it() }; androidx.compose.runtime.CompositionLocalProvider(LocalWays provides true) { BbmApp(app, form, still = true) } } }, name)
        try { s.run(130); s.shot(name); s.more() } finally { s.sc.close(); app.scope.cancel() } }
    private fun want(n: String) = System.getenv("SHOT")?.split(',')?.any { n.startsWith(it) } != false

    @Test fun looks() = runBlocking(Dispatchers.Main) {
        for (look in listOf(Look.Light, Look.Dark, Look.Black)) for ((n, f, z) in listOf(Triple("desk", Form.Desk, 1300 to 860), Triple("hd", Form.Desk, 1920 to 1040), Triple("small", Form.Desk, 1000 to 700), Triple("tv", Form.Tv, 960 to 540))) { val name = "$n-${look.name.lowercase()}"; if (!want(name)) continue
            val a = app(f) { it.library.settings { s -> s.copy(look = look) } }; a.start(); scene(a, f, z.first, z.second, name) {} }
        for ((n, page) in listOf("explore" to Page.Explore, "library" to Page.Mine, "liked" to Page.Mine2("liked"), "settings" to Page.SettingsPage, "studio" to Page.Studio)) for (f in listOf(Form.Desk, Form.Tv)) { val name = "page-${f.name.lowercase()}-$n"; if (!want(name)) continue
            val a = app(f) { it.library.settings { s -> s.copy(look = Look.Dark) } }; a.nav.go(page); if (n == "settings") a.nav.part = "Look"; a.start(); if (f == Form.Desk) scene(a, f, 1300, 860, name) {} else scene(a, f, 960, 540, name) {} }
    }
    /** Back retraces the way, Forward leads along it again, and a new way ends it. */
    @Test fun backAndForward() = runBlocking(Dispatchers.Main) { val a = app(Form.Desk); val n = a.nav; assertFalse(n.canNext)
        n.go(Page.Explore); n.go(Page.RadioPage); val radio = n.current.key; assertTrue(n.back()); assertEquals(Page.Explore, n.current.page); assertTrue(n.back()); assertEquals(Page.Home, n.current.page); assertFalse("nothing before Home", n.canBack)
        assertTrue(n.next()); assertEquals(Page.Explore, n.current.page); assertTrue(n.next()); assertEquals("the very page, where it was scrolled to", radio, n.current.key); assertFalse(n.next())
        n.back(); n.back(); n.next(); n.back(); assertEquals(Page.Home, n.current.page); n.next(); n.next(); assertEquals(radio, n.current.key)
        n.back(); n.go(Page.Mine2("liked")); assertFalse("a new way", n.canNext); a.scope.cancel() }
    /** With the keyboard alone: arrows reach the page and stay clear of the bar, Space plays, pages turn, and what is written stays text. */
    @Test fun byKeyboard() = runBlocking(Dispatchers.Main) { val a = app(Form.Desk) { it.library.settings { s -> s.copy(look = Look.Black) } }; val list = a.library.data.value.playlists.first { it.name == "Road trip" }; a.nav.go(Page.OwnList(list.id)); a.start()
        scene(a, Form.Desk, 1300, 760, "keys-start") {
            suspend fun hit(k: androidx.compose.ui.input.key.Key, alt: Boolean = false, ctrl: Boolean = false) { for (t in listOf(androidx.compose.ui.input.key.KeyEventType.KeyDown, androidx.compose.ui.input.key.KeyEventType.KeyUp)) { val e = androidx.compose.ui.input.key.KeyEvent(k, t, isAltPressed = alt, isCtrlPressed = ctrl); if (!sc.sendKeyEvent(e)) a.nav.keys!!.invoke(e) }; run(12) }
            val key = androidx.compose.ui.input.key.Key
            fun on() = nodes().lastOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun name() = on()?.let { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: all(n).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.joinToString { it.text } }
            val was = a.player.state.value.playing; hit(key.Spacebar); assertNotEquals("Space", was, a.player.state.value.playing); hit(key.Spacebar); assertEquals(was, a.player.state.value.playing)
            hit(key.DirectionDown); assertNotNull("the first arrow is on the page", on()); assertTrue(on()!!.boundsInRoot.left > 230); val seen = ArrayList<String>()
            repeat(14) { hit(key.DirectionDown); on()?.let { n -> seen += name().orEmpty(); if (seen.last().contains("Asha") || seen.last().contains("Kabir") || seen.last().contains("Mira")) assertTrue("clear of the bar: ${seen.last()} ${n.boundsInRoot}", n.boundsInRoot.bottom < 760 - 14 - 66 + 2) } }
            println("walked: $seen"); shot("keys-list"); assertTrue("walks the songs: $seen", seen.distinct().size >= 5)
            repeat(3) { hit(key.DirectionUp) }; repeat(5) { if (on()!!.boundsInRoot.right > 240) hit(key.DirectionLeft) }; shot("keys-left"); assertTrue("out to the sidebar: ${name()}", on()!!.boundsInRoot.right < 240)
            hit(key.DirectionLeft, alt = true); assertEquals(Page.Home, a.nav.current.page); hit(key.DirectionRight, alt = true); assertTrue(a.nav.current.page is Page.OwnList)
            hit(key.B, ctrl = true); assertTrue(a.library.data.value.settings.slimSidebar); hit(key.B, ctrl = true)
            hit(key.Slash, ctrl = true); run(20); assertTrue(said("Keyboard shortcuts").isNotEmpty()); shot("keys-sheet"); hit(key.Escape); run(20); assertTrue(said("Keyboard shortcuts").isEmpty())
            hit(key.F, ctrl = true); run(20); assertTrue(a.nav.spot); assertNotNull("the search is written in", a.nav.writer); val now = a.player.state.value.playing; hit(key.Spacebar); assertEquals("Space is a letter here", now, a.player.state.value.playing); hit(key.Escape); run(20); assertNull(a.nav.writer) } }
    /** The mouse that rests on a sign learns its name. */
    @Test fun signsSayTheirName() = runBlocking(Dispatchers.Main) { val a = app(Form.Desk); a.start(); scene(a, Form.Desk, 1300, 860, "named-off") { val at = nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Controls") == true }.boundsInRoot.center
        sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at); repeat(20) { delay(40); run(1) }; assertEquals("Controls", a.nav.named?.text); shot("named"); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.geometry.Offset(600f, 300f)); run(4); assertNull(a.nav.named) } }
    /** SHOTS only: each page of a window in several widths. */
    @Test fun survey() = runBlocking(Dispatchers.Main) { if (System.getenv("SURVEY") == null) return@runBlocking; val look = System.getenv("LOOK")?.let { Look.valueOf(it) } ?: Look.Black
        for (z in System.getenv("SURVEY").split(',')) { val (w, h) = z.split('x').map { it.toInt() }; for (n in listOf("home", "explore", "library", "liked", "album", "playlist", "radio", "studio", "settings", "listing", "own", "queued", "numbers", "player", "lyrics", "queue")) { if (!want(n)) continue; val a = app(Form.Desk) { it.library.settings { s -> s.copy(look = look) } }
            val c = card(1); hold("open:${c.id}", Collection(c.copy(title = "Paper Boats", subtitle = "Asha Rao • 2024"), (0..14).map(::song), "15 songs"))
            when (n) { "home" -> {}; "explore" -> a.nav.go(Page.Explore); "library" -> a.nav.go(Page.Mine); "liked" -> a.nav.go(Page.Mine2("liked")); "album" -> a.nav.go(Page.Opened(c)); "playlist" -> a.nav.go(Page.OwnList(a.library.data.value.playlists.first().id)); "radio" -> a.nav.go(Page.RadioPage); "studio" -> a.nav.go(Page.Studio); "settings" -> a.nav.go(Page.SettingsPage); "own" -> a.nav.go(Page.Mine2("own")); "queued" -> a.nav.go(Page.Mine2("queued")); "numbers" -> a.nav.go(Page.Rotation); "player", "lyrics", "queue" -> {}; else -> a.nav.go(Page.Mine2("downloads")) }
            a.start(); when (n) { "player" -> a.nav.show(); "lyrics", "queue" -> a.nav.side = n }; scene(a, Form.Desk, w, h, "$n-$w-${look.name.lowercase()}") {} } } }
    /** The whole window with its own title bar, in the colours of the page. */
    @Test fun titleBarWearsThePage() = runBlocking(Dispatchers.Main) { for (look in listOf(Look.Dark, Look.Light)) { val a = app(Form.Desk) { it.library.settings { s -> s.copy(look = look) } }; a.start(); YtMusic.region = "IN"; YtMusic.language = "en"; val den = System.getenv("DEN")?.toFloat() ?: 1f
        val s = Scene(ImageComposeScene((1300 * den).toInt(), (860 * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { androidx.compose.foundation.layout.Column { TitleRow("Neon Rivers • The Lanterns", look == Look.Dark, true, false, {}, {}, {}, lead = { Ways(a.nav, it) }) { it() }; androidx.compose.runtime.CompositionLocalProvider(LocalWays provides true) { BbmApp(a, Form.Desk, still = true) } } }, "bar")
        try { s.run(130); assertEquals(1, s.keys("Minimise")); assertEquals(look == Look.Dark, Chrome.paint?.dark); s.shot("window-${look.name.lowercase()}") } finally { s.sc.close(); a.scope.cancel() } } }
    /** Whatever colour comes, words on the page stay readable, and the title bar goes on where the page begins. */
    @Test fun colourNeverCostsReading() { val accents = listOf(0xFFC8102E, 0xFFE5A912, 0xFF2B47D9, 0xFF7430D6, 0xFF0B7F55, 0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFF00FFFF).map { androidx.compose.ui.graphics.Color(it) }
        for (dark in listOf(true, false)) for (black in listOf(false, true)) for (tv in listOf(false, true)) for (page in if (dark) listOf(null) else listOf(null, listOf(0xFFF4ECDC, 0xFF221B11, 0xFF63584A, 0xFF716554), listOf(0xFFE4ECF7, 0xFF111927, 0xFF4D596B, 0xFF5B687B))) for (a in accents) for (b in accents) { val glow = androidx.compose.ui.graphics.Color(if (dark) 0xFF49494D else 0xFFFFFFFF); val p = paintOf(dark, dark && black, tv, glow, glow, androidx.compose.ui.graphics.Color.Black, glow).let { x -> /* The cream and the bluish page as well. */ if (page == null) x else page.map { androidx.compose.ui.graphics.Color(it) }.let { (g, t, soft, faint) -> x.copy(ground = g, text = t, soft = soft, faint = faint, accent = t) } }; val w = washOf(p, a, b)
            for (x in 0..10) for (y in 0..6) { val c = w.at(x / 10f, y / 10f); assertTrue("$dark $a $b $x $y: ${contrast(p.soft, c)}", contrast(p.text, c) > 6.5f && contrast(p.soft, c) > 4.3f && contrast(p.faint, c) > 3f) } } }
    /** One press beside the heart dislikes the song that plays, in the bar and in the large player; the next takes it back. */
    @Test fun dislikeStandsBesideTheHeart() = runBlocking(Dispatchers.Main) { for ((n, w) in listOf("bar" to 1300, "narrow" to 900, "slim" to 640, "large" to 1300)) { val a = app(Form.Desk); a.start(); if (n == "large") a.nav.show(); val id = a.player.queue.value.current!!.id; fun no() = id in a.library.data.value.hidden
        scene(a, Form.Desk, w, 860, "dislike-$n") { assertTrue(a.library.isLiked(id)); press("Dislike"); assertTrue(n, no()); assertFalse(a.library.isLiked(id)); shot("dislike-$n-on"); press("Take back the dislike"); assertFalse(n, no()) } } }
    /** The song is in the bar and nowhere else until the panel is asked for; the panel can be closed on itself, and the choice is kept. */
    @Test fun panelIsOptionalAndRemembered() = runBlocking(Dispatchers.Main) {
        val a = app(Form.Desk); a.start(); fun on() = a.library.data.value.settings.songPanel
        scene(a, Form.Desk, 1300, 860, "panel-off") {
            assertFalse(on()); assertTrue(said("Now playing").isEmpty()); assertEquals("one set of keys", 1, keys("Next")); assertEquals("the title once", 1, titles("Neon Rivers"))
            press("Show the Now playing panel"); assertTrue(on()); assertTrue(said("Now playing").isNotEmpty()); assertEquals("its keys stay in the bar", 1, keys("Next")); shot("panel-on")
            // The queue takes the place of the panel, and gives it back.
            press("Up next"); assertEquals("queue", a.nav.side); assertTrue(said("Now playing").isEmpty()); press("Show the Now playing panel"); assertNull(a.nav.side); assertTrue(said("Now playing").isNotEmpty())
            press("Close the Now playing panel"); assertFalse(on()); assertTrue(said("Now playing").isEmpty())
            press("Show the Now playing panel"); press("Hide the Now playing panel"); assertFalse(on())
            press("Show the Now playing panel") }
        val s = json.encodeToString(Settings.serializer(), a.library.data.value.settings); assertTrue("kept in the library file", json.decodeFromString(Settings.serializer(), s).songPanel)
        assertFalse("off for libraries from before", json.decodeFromString(Settings.serializer(), "{}").songPanel) }
    /** Pushed to the right it goes, by hand and by trackpad; a small push does nothing. Gone is gone, after a new start too. */
    @Test fun panelIsPushedAway() = runBlocking(Dispatchers.Main) { val a = app(Form.Desk) { it.library.settings { s -> s.copy(songPanel = true) } }; a.start(); fun on() = a.library.data.value.settings.songPanel
        fun anew() = Bbm(Shots.Fake(Form.Desk, a.platform.dir)).library.data.value.settings.songPanel
        a.library.save(); assertTrue("kept open", anew())
        scene(a, Form.Desk, 1300, 860, "panel-push") { val mouse = androidx.compose.ui.input.pointer.PointerButton.Primary; fun p(x: Float) = androidx.compose.ui.geometry.Offset(x, 300f)
            suspend fun drag(by: Int) { sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, p(1080f)); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, p(1080f), button = mouse); for (i in 1..10) { sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, p(1080f + by * i / 10f)); run(2) }; run(8); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, p(1080f + by), button = mouse); run(40) }
            drag(40); assertTrue("too short", on()); assertFalse("and it did not open the player", a.nav.open); drag(190); assertFalse("pushed away", on()); assertTrue(said("Now playing").isEmpty()); press("Show the Now playing panel"); assertTrue(on()); run()
            repeat(8) { sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll, p(1080f), scrollDelta = androidx.compose.ui.geometry.Offset(-1f, 0f)); run(1) }; run(40); assertFalse("by trackpad", on())
            a.library.save(); assertFalse("after a new start", anew()) } }
    /** A closed column stays closed and leaves a tab that brings back the very one that was closed, after a new start too. */
    @Test fun theTabBringsThePanelBack() = runBlocking(Dispatchers.Main) { for (look in if (System.getenv("SHOTS") != null) Look.entries else listOf(Look.Mist)) { val a = app(Form.Desk) { it.library.settings { s -> s.copy(look = look) } }; fun last() = a.library.data.value.settings.lastPanel
        scene(a, Form.Desk, 1300, 860, "tab-none-$look") { assertEquals("nothing plays", 0, keys("Bring back")); a.start(); run(40); assertEquals(1, keys("Bring back Now playing")); shot("tab-$look")
            val at = nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Bring back Now playing") == true }.boundsInRoot; assertTrue("slim: $at", at.width <= 26 && at.right >= 1299); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at.center); run(30); shot("tab-over-$look"); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.geometry.Offset(600f, 40f))
            press("Bring back Now playing"); run(40); assertTrue(a.library.data.value.settings.songPanel); assertEquals(0, keys("Bring back")); press("Close the Now playing panel"); run(40); assertEquals(1, keys("Bring back Now playing"))
            press("Lyrics"); run(40); assertEquals("lyrics", a.nav.side); assertEquals("lyrics", last()); assertEquals(0, keys("Bring back")); press("Close lyrics"); run(40); assertNull(a.nav.side); assertFalse(a.library.data.value.settings.songPanel); press("Bring back Lyrics"); run(40); assertEquals("lyrics", a.nav.side)
            press("Up next"); run(40); assertEquals("queue", last()); press("Up next", true); run(40); assertNull(a.nav.side); assertEquals(1, keys("Bring back Up next")) }
        a.library.save(); assertEquals("queue", Bbm(Shots.Fake(Form.Desk, a.platform.dir)).library.data.value.settings.lastPanel) }
        val b = app(Form.Desk); b.start(); scene(b, Form.Desk, 1000, 700, "tab-small") { assertEquals("no room for a column, no tab", 0, keys("Bring back")) } }
    /** Drawn together to its icons, the sidebar still leads everywhere. */
    @Test fun slimSidebarReachesEverything() = runBlocking(Dispatchers.Main) {
        val a = app(Form.Desk); a.start(); scene(a, Form.Desk, 1300, 860, "sidebar") { fun first() = nodes().count { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Amber Road") == true }
            val was = first(); assertTrue(was > 0); press("On along the row"); assertTrue("the row moved on", first() < was); press("Back along the row"); assertEquals("and back", was, first())
            press("Compact sidebar"); assertTrue(a.library.data.value.settings.slimSidebar); shot("sidebar-slim")
            for ((n, p) in listOf("Explore" to Page.Explore, "Library" to Page.Mine, "Radio" to Page.RadioPage, "Liked songs" to Page.Mine2("liked"), "Queued songs" to Page.Mine2("queued"), "Downloads" to Page.Mine2("downloads"), "Local files" to Page.Mine2("own"), "Studio" to Page.Studio, "Settings" to Page.SettingsPage, "Home" to Page.Home)) { press(n, true); assertEquals(n, p, a.nav.current.page) }
            press("Road trip"); assertTrue(a.nav.current.page is Page.OwnList); press("Search", true); assertTrue(a.nav.spot); a.nav.spot = false; run(); press("Wide sidebar"); assertFalse(a.library.data.value.settings.slimSidebar) } }
    /** A television shows the song once, too: in the bar. Without one, Home offers to go on. */
    @Test fun televisionShowsTheSongOnce() = runBlocking(Dispatchers.Main) {
        val a = app(Form.Tv); a.start(); scene(a, Form.Tv, 960, 540, "tv-once") { assertEquals(1, keys("Next")); assertEquals(1, titles("Neon Rivers")) }
        val b = app(Form.Tv); scene(b, Form.Tv, 960, 540, "tv-quiet") { assertTrue(said("CONTINUE LISTENING").isNotEmpty()) } }
}
