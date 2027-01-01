package app.bbmplay

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import app.bbmplay.data.*
import app.bbmplay.ui.hold
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The app on a phone or a television: every page opens, Back leads home, and a remote reaches everything. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class WalkTest {
    @Test fun homeReturnsToRootAcrossTabsAndOverlays() {
        val nav = Nav()
        nav.go(Page.SettingsPage)
        nav.go(Page.Explore)
        nav.show("queue")
        nav.go(Page.Home)
        assertEquals(Page.Home, nav.current.page)
        assertFalse(nav.open)
        assertNull(nav.side)
        assertFalse(nav.back())
        val first = nav.rise
        nav.spot = true
        nav.go(Page.Home)
        assertFalse(nav.spot)
        assertTrue(nav.rise > first)
    }

    // The simulator can't blur, and must meet its native side on this thread first; a TV has no touch.
    init { Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm
    private fun pass(ms: Long) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(60) }
    private fun snap(n: String) { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(System.getProperty("java.io.tmpdir"), "bbm-android-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    private fun key(k: Int, n: Int = 1) = repeat(n) { rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k)) }; pass(400) }
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()?.config?.let { c -> (c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull() ?: c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.firstOrNull()?.text) }

    @Test fun everyPageAndHome() {
        app.library.settings { it.copy(glass = false, navigationGlass = false) }; pass(1500); snap("home-${app.platform.form}")
        for (p in listOf(Page.Explore, Page.Mine, Page.Studio, Page.SettingsPage, Page.About, Page.Rotation, Page.RadioPage, Page.ConcertsPage, Page.Mine2("liked"), Page.Licences)) { rule.runOnUiThread { app.nav.go(p) }; pass(900) }
        // The floating search opens over the page and Back takes it away; the face laughs when touched.
        rule.runOnUiThread { app.nav.go(Page.Home); app.nav.spot = true }; pass(900); snap("spot-${app.platform.form}"); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(500); assertFalse(app.nav.spot)
        if (app.platform.form == Form.Phone) { rule.onNodeWithContentDescription("Smiley").performClick(); pass(700); snap("smile"); pass(3000) }
        if (app.platform.form == Form.Phone) { val m = rule.activity.getSystemService(android.content.pm.ShortcutManager::class.java); assertEquals(listOf("downloads", "liked", "resume", "search"), m.dynamicShortcuts.map { it.id }.sorted())
            // A country chooser over the settings: Back returns to the settings, and the app stays.
            rule.runOnUiThread { app.nav.part = "Music"; app.nav.go(Page.SettingsPage) }; pass(900); rule.onNodeWithText("Country", useUnmergedTree = true).performClick(); pass(900); assertTrue("the chooser is open", app.nav.menu); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(900); assertFalse(app.nav.menu); assertEquals(Page.SettingsPage, app.nav.current.page); assertFalse(rule.activity.isFinishing) }
        var n = 0; while (app.nav.canBack && n++ < 30) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(500) }
        assertEquals(Page.Home, app.nav.current.page); assertTrue("$n", n < 25)
    }
    /** A finger on the bar carries the bright field to a page, back to the first one too; a sweep across a page leads to the next, and in the settings back to the list. */
    @Test fun aSweepOfTheHand() { Assume.assumeTrue(app.platform.form == Form.Phone); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true) }; pass(1500)
        fun bar(from: String, to: String) { val a = rule.onAllNodesWithContentDescription(from).fetchSemanticsNodes().last().boundsInRoot.center; val b = rule.onAllNodesWithContentDescription(to).fetchSemanticsNodes().last().boundsInRoot.center; rule.onRoot().performTouchInput { swipe(a, b, 300) }; pass(900) }
        fun page(left: Boolean, y: Float = 0.11f) { rule.onRoot().performTouchInput { val a = androidx.compose.ui.geometry.Offset(width * 0.75f, height * y); val b = androidx.compose.ui.geometry.Offset(width * 0.2f, height * y); if (left) swipe(a, b, 220) else swipe(b, a, 220) }; pass(900) }
        bar("Home", "Library"); assertEquals(Page.Mine, app.nav.tab); bar("Library", "Home"); assertEquals("back to where the bar began", Page.Home, app.nav.tab); bar("Home", "Explore"); assertEquals(Page.Explore, app.nav.tab); bar("Explore", "Home"); assertEquals(Page.Home, app.nav.tab)
        page(true); assertEquals(Page.Explore, app.nav.tab); page(false); assertEquals(Page.Home, app.nav.tab)
        rule.runOnUiThread { app.nav.go(Page.SettingsPage) }; pass(900); rule.onNodeWithText("Appearance").performClick(); pass(900); assertEquals("Look", app.nav.part); snap("look"); page(false, 0.5f); assertEquals("", app.nav.part); assertEquals(Page.SettingsPage, app.nav.current.page); page(false, 0.5f); assertEquals(Page.Home, app.nav.current.page)
        rule.runOnUiThread {
            app.library.like(Track("swipe-a", "Azure"))
            app.library.like(Track("swipe-b", "Blue"))
            app.nav.go(Page.Mine2("liked"))
        }
        pass(900)
        // The order of a list is remembered, so a sweep doesn't change it by accident: it is chosen from a list.
        rule.onNodeWithText("Newest", useUnmergedTree = true).performClick(); pass(900); rule.onNodeWithText("Title", useUnmergedTree = true).performClick(); pass(900)
        assertEquals("Title", app.library.data.value.orders["liked"]); page(true, 0.55f); assertEquals("Title", app.library.data.value.orders["liked"]); assertEquals("on to the next section", Page.Explore, app.nav.current.page); page(false, 0.11f); assertEquals("and the list waited", Page.Mine2("liked"), app.nav.current.page)
        page(false, 0.55f)
        assertEquals(Page.Home, app.nav.current.page)
        rule.runOnUiThread { app.nav.go(Page.Studio) }; pass(900); val was = app.nav.studio; page(true, 0.25f); assertEquals(was + 1, app.nav.studio); page(false, 0.09f); assertEquals(was, app.nav.studio) }
    /** The locked phone shows the song, its keys work, and there is no way from there into the app. No words are sung there unless asked for. */
    @Test fun theLockedScreen() { Assume.assumeTrue(app.platform.form == Form.Phone); assertFalse(app.library.data.value.settings.lockLyrics); assertFalse(app.library.data.value.settings.playerLyrics); org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        rule.runOnUiThread { app.player.play((0..5).map { Track("w$it", "Song $it", listOf(Ref("Singer", "UC1")), seconds = 200) }, 2) }; pass(600)
        val c = org.robolectric.Robolectric.buildActivity(LockActivity::class.java).setup(); assertTrue(LockActivity.here); val v = c.get().window.decorView; repeat(6) { pass(200) }; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(System.getProperty("java.io.tmpdir"), "bbm-android-lock.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        assertTrue(c.get().intent.component?.className?.endsWith("LockActivity") != false); c.pause().stop().destroy(); assertFalse(LockActivity.here) }
    /** A new version floats over the page on phones; on a television its window has the remote on the next step. Android's own installer gets the very file. */
    @Test fun aNewVersionIsInstalled() { app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500); val tv = app.platform.form == Form.Tv; val f = java.io.File(rule.activity.cacheDir, "update/new.apk").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(70_000) { it.toByte() }) }
        rule.runOnUiThread { app.updates.found = Updates.Release("9.0.0", "### New\n" + (1..30).joinToString("\n") { "- Line $it of what is new" }, "new.apk", "", f.length(), ""); app.updates.ready = f; app.updates.card = true }; pass(2600); snap("version")
        if (tv) { assertEquals("Install", focused()); key(KeyEvent.KEYCODE_DPAD_UP); key(KeyEvent.KEYCODE_DPAD_DOWN, 3); snap("version-news"); key(KeyEvent.KEYCODE_DPAD_DOWN, 25); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Install", focused()) } else { rule.onNodeWithText("1-wave 9.0.0 is ready", useUnmergedTree = true).assertExists(); rule.onNodeWithText("What's new", useUnmergedTree = true).performClick(); pass(900); snap("version-news"); rule.runOnUiThread { app.nav.back() }; pass(900) }
        // The system here answers at once and closes the session, so its birth is what counts.
        val i = rule.activity.packageManager.packageInstaller; val born = java.util.concurrent.CopyOnWriteArrayList<Int>(); i.registerSessionCallback(object : android.content.pm.PackageInstaller.SessionCallback() { override fun onCreated(id: Int) { born += id }; override fun onBadgingChanged(id: Int) {}; override fun onActiveChanged(id: Int, on: Boolean) {}; override fun onProgressChanged(id: Int, x: Float) {}; override fun onFinished(id: Int, ok: Boolean) {} }, android.os.Handler(android.os.Looper.getMainLooper()))
        if (tv) key(KeyEvent.KEYCODE_DPAD_CENTER) else rule.onAllNodesWithText("Install", useUnmergedTree = true).onFirst().performClick()
        val t0 = System.nanoTime(); while (born.isEmpty() && System.nanoTime() - t0 < 8_000_000_000L) { pass(100); Thread.sleep(20) }; assertEquals("one session with Android's installer: ${app.updates.note}", 1, born.size)
        rule.runOnUiThread { app.updates.over(null) }; pass(900); rule.runOnUiThread { app.updates.found = null; app.updates.ready = null; app.updates.card = false } }
    /** The small window drawn large again shows the player, not the page behind it; the page is as it was left. A second touch on a tab leads to its top. */
    @Test fun theSmallWindowOpensThePlayer() { Assume.assumeTrue(app.platform.form == Form.Phone); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true) }; pass(1200)
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java)); val songs = (1..40).map { Track("id$it", "Song $it", listOf(Ref("Singer $it")), seconds = 200) }
        rule.runOnUiThread { app.library.create("Walk", songs); app.nav.go(Page.OwnList(app.library.data.value.playlists.first { it.name == "Walk" }.id)); app.player.play(songs, 3) }; pass(1500); assertFalse(app.nav.open)
        fun small(on: Boolean) { rule.runOnUiThread { rule.activity.onPictureInPictureModeChanged(on, rule.activity.resources.configuration) }; pass(900) }
        rule.runOnUiThread { app.nav.spot = true }; pass(600); small(true); snap("floating"); assertTrue(rule.onAllNodesWithContentDescription("Search").fetchSemanticsNodes().isEmpty()); small(false); snap("floating-large"); assertTrue("the player is open", app.nav.open); assertFalse(app.nav.spot); assertTrue(rule.onAllNodesWithContentDescription("Close the player").fetchSemanticsNodes().isNotEmpty())
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(900); assertFalse(app.nav.open); assertTrue(app.nav.current.page is Page.OwnList); assertEquals(0f, app.nav.peel, 0.01f)
        rule.runOnUiThread { app.nav.go(Page.Home) }; pass(600); val r = app.nav.rise; rule.runOnUiThread { app.nav.go(Page.Home) }; pass(600); assertEquals(r + 1, app.nav.rise) }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun aRemoteIsEnough() {
        Assume.assumeTrue(app.platform.form == Form.Tv);  pass(2500); println("first: ${focused()}"); snap("tv")
        // The light behind the page reaches over the whole picture: no edge where a layer would end.
        rule.runOnUiThread { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
            fun sum(x: Int, y: Int) = b.getPixel(x, y).let { android.graphics.Color.red(it) + android.graphics.Color.green(it) + android.graphics.Color.blue(it) }
            val x = 3; for (y in 8 until v.height - 8) assertTrue("an edge at $y", kotlin.math.abs(sum(x, y) - sum(x, y + 4)) < 14) }
        // The simulator has no real services to connect to.
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        val songs = (1..30).map { Track("id$it", "Song $it", listOf(Ref("Singer $it")), seconds = 200) }; fun on() = focused().orEmpty()
        assertFalse("starts on the page, not on the rail: ${on()}", app.nav.railed)
        // Left leads to the rail and onto the page one is on; Right leads back.
        key(KeyEvent.KEYCODE_DPAD_LEFT, 2); println("rail: ${on()}"); assertTrue(app.nav.railed); assertEquals("Home", on()); snap("tv-rail"); key(KeyEvent.KEYCODE_DPAD_RIGHT); println("back: ${on()}"); assertFalse(app.nav.railed); assertTrue(on().isNotEmpty())
        var searched = false; for (n in 0..6) { key(KeyEvent.KEYCODE_DPAD_LEFT, 2); val from = on(); key(if (n == 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN); println("$from, on to ${on()}"); assertNotEquals(from, on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); if (app.nav.spot) { board(::on); searched = true }; println("  opened ${app.nav.current.page}, on ${on()}"); assertFalse("the page takes the remote: ${on()}", app.nav.railed); assertTrue(on().isNotEmpty()) }
        assertTrue("the rail leads to the search", searched)
        // Back: first to the rail, then home, then out.
        var n = 0; while (app.nav.canBack && n++ < 6) { key(KeyEvent.KEYCODE_BACK); pass(700); println("back to ${app.nav.current.page}, on ${on()}") }; assertTrue("$n", n <= 4); assertEquals(Page.Home, app.nav.current.page)
        // A long list, down and up again, away and back to the very same song.
        rule.runOnUiThread { app.library.create("Walk", songs); app.nav.go(Page.OwnList(app.library.data.value.playlists.first { it.name == "Walk" }.id)) }; pass(1500); key(KeyEvent.KEYCODE_DPAD_DOWN, 9); val here = on(); println("list: $here"); snap("tv-list"); key(KeyEvent.KEYCODE_DPAD_LEFT, 2); assertTrue("rail from a list: ${on()}", app.nav.railed); key(KeyEvent.KEYCODE_DPAD_RIGHT); println("same: ${on()}"); assertEquals(here, on())
        // A thumb that rests on OK opens the song's sheet, and nothing in the sheet is pressed by it.
        fun down(k: Int, r: Int) = rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, k, r)) }
        val liked = app.library.data.value.liked.size; for (r in 0..24) { down(KeyEvent.KEYCODE_DPAD_CENTER, r); pass(50) }; rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)) }; pass(700); println("held: ${on()}"); assertTrue("the sheet is open", app.nav.menu); assertEquals("nothing was pressed", liked, app.library.data.value.liked.size); key(KeyEvent.KEYCODE_BACK); pass(1500); assertFalse(app.nav.menu); assertEquals("back on the song", here, on())
        // The player: every button within reach, Back closes it and leads to the song at the foot, Up from there to where one was.
        rule.runOnUiThread { app.player.play(songs, 3); app.nav.open = true }; pass(1500); println("player: ${on()}"); snap("tv-player"); assertTrue(on() in listOf("Pause", "Play")); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Next", on()); key(KeyEvent.KEYCODE_DPAD_LEFT, 2); assertEquals("Previous", on()); key(KeyEvent.KEYCODE_DPAD_DOWN); println("tools: ${on()}"); key(KeyEvent.KEYCODE_DPAD_UP); key(KeyEvent.KEYCODE_DPAD_UP); println("bar: ${on()}"); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); key(KeyEvent.KEYCODE_DPAD_RIGHT); if (on() == "Like") key(KeyEvent.KEYCODE_DPAD_LEFT); val tool = on(); if (tool == "Controls") { key(KeyEvent.KEYCODE_DPAD_CENTER); pass(700); println("sheet: ${on()}"); assertTrue(app.nav.menu); key(KeyEvent.KEYCODE_BACK); pass(1500); assertTrue(app.nav.open); println("after the sheet: ${on()}"); assertEquals("where one was", tool, on()) } else println("tool: $tool"); key(KeyEvent.KEYCODE_BACK); pass(900); assertFalse(app.nav.open); assertTrue(app.nav.inBar); assertTrue(on() in listOf("Pause", "Play")); key(KeyEvent.KEYCODE_DPAD_UP); assertEquals("where one was", here, on())
        // Back leads from the page to the song at the foot, once more to the page before; from there it goes on without stopping again.
        fun back() { key(KeyEvent.KEYCODE_BACK); pass(900); println("back: ${app.nav.current.page}, open ${app.nav.open}, side ${app.nav.side}, on ${on()}") }
        back(); assertTrue(app.nav.inBar); assertTrue(on() in listOf("Pause", "Play")); snap("tv-bar"); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Next", on()); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Lyrics", on())
        // The words open from the bar and close to the bar, on the key that plays.
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertTrue(app.nav.open); assertEquals("lyrics", app.nav.side); println("words: ${on()}"); assertTrue(on().isNotEmpty()); snap("tv-words"); back(); assertFalse(app.nav.open); assertTrue(on() in listOf("Pause", "Play"))
        // Up goes back to the page, and down past its end to the song.
        key(KeyEvent.KEYCODE_DPAD_UP); assertFalse(app.nav.inBar); assertFalse(app.nav.railed); println("up from the bar: ${on()}"); assertEquals("the very song", here, on()); back(); assertTrue(app.nav.inBar); back(); assertEquals(Page.Home, app.nav.current.page); assertFalse(app.nav.inBar); back(); assertTrue("the rail: ${on()}", app.nav.railed); assertFalse("then out", app.nav.canBack); key(KeyEvent.KEYCODE_DPAD_RIGHT)
        // The queue inside the player: Back leaves it and the hands work at once.
        rule.runOnUiThread { app.nav.show() }; pass(1500); assertTrue(on() in listOf("Pause", "Play")); key(KeyEvent.KEYCODE_DPAD_DOWN); var n2 = 0; while (on() != "Up next" && n2++ < 6) key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Up next", on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertEquals("queue", app.nav.side); println("queue: ${on()}"); assertTrue("on the song that plays: ${on()}", on().contains("Song")); snap("tv-queue"); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); key(KeyEvent.KEYCODE_DPAD_UP); assertTrue(on().contains("Song"))
        back(); assertTrue(app.nav.open); assertEquals("cover", app.nav.side); val hand = on(); assertTrue("something in hand", hand.isNotEmpty()); key(KeyEvent.KEYCODE_DPAD_UP); println("up: ${on()}"); assertNotEquals("the remote works again", hand, on()); key(KeyEvent.KEYCODE_DPAD_CENTER); assertTrue(app.nav.open); back(); assertFalse(app.nav.open); assertTrue(app.nav.inBar); assertTrue(on() in listOf("Pause", "Play"))
    }
    /** The song at the foot of a television: whatever way one comes, the remote is on Pause; Up, Back and OK each lead to one place, and never round in a circle. */
    /** The channel keys of the remote change the song, on a page and in the player; in the studio they are left to its points. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun theChannelKeys() { Assume.assumeTrue(app.platform.form == Form.Tv); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(2000)
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java)); fun at() = app.player.queue.value.index
        rule.runOnUiThread { app.player.play((1..9).map { Track("id$it", "Song $it", listOf(Ref("Singer $it")), seconds = 200) }, 3) }; pass(900); assertEquals(3, at()); key(KeyEvent.KEYCODE_CHANNEL_UP); assertEquals(4, at()); key(KeyEvent.KEYCODE_CHANNEL_DOWN); assertEquals(3, at())
        rule.runOnUiThread { app.nav.show(); app.player.sleep(25) }; pass(1500); snap("tv-sleep"); key(KeyEvent.KEYCODE_CHANNEL_UP); assertEquals(4, at()); rule.runOnUiThread { app.nav.go(Page.Studio) }; pass(1500); key(KeyEvent.KEYCODE_CHANNEL_UP); assertEquals("in the studio", 4, at()) }

    /** Home with music on it: the large album has the remote first, every row lies one press below the last, and the rail gives back the very tile one left. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun homeRowByRow() {
        Assume.assumeTrue(app.platform.form == Form.Tv)
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java)); fun on() = focused().orEmpty()
        app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500)
        val market = "${app.platform.country}:${app.platform.language}"; val albums = (1..9).map { Tile(Card(Kind.Album, "album$it", "Album $it", "Album • Singer", "file:///none$it.png")) }
        hold("home:$market:null", Feed(listOf(Shelf("New", albums), Shelf("Lists", (1..6).map { Tile(Card(Kind.Playlist, "list$it", "List $it", "Playlist")) })))); hold("charts:$market", Feed(emptyList()))
        // Coming back shows what is there; going Home anew would ask the network.
        rule.runOnUiThread { app.nav.go(Page.Explore) }; pass(1500); rule.runOnUiThread { app.nav.back() }; pass(2500); assertEquals(Page.Home, app.nav.current.page)
        rule.runOnUiThread { app.player.play((1..5).map { Track("id$it", "Song $it", listOf(Ref("Singer")), seconds = 200) }, 1) }; pass(1500); println("home: ${on()}"); snap("tv-home")
        fun step(k: Int): String { key(k); pass(500); return on().also { println("$k: $it") } }
        repeat(3) { if (!onStage()) key(KeyEvent.KEYCODE_DPAD_UP); pass(300) }
        if (!onStage()) key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("the large album: ${on()}", onStage())
        assertEquals("Album 2", step(KeyEvent.KEYCODE_DPAD_DOWN)); assertEquals("Album 3", step(KeyEvent.KEYCODE_DPAD_RIGHT))
        key(KeyEvent.KEYCODE_DPAD_LEFT); pass(300); key(KeyEvent.KEYCODE_DPAD_LEFT); pass(500); assertTrue(app.nav.railed); assertEquals("Home", on()); assertEquals("Album 2", step(KeyEvent.KEYCODE_DPAD_RIGHT)); assertFalse(app.nav.railed)
        val row = step(KeyEvent.KEYCODE_DPAD_DOWN); assertTrue("the shortcuts: $row", row.isNotEmpty() && !row.startsWith("Album")); snap("tv-home-row")
        var n = 0; while (!app.nav.inBar && n++ < 14) step(KeyEvent.KEYCODE_DPAD_DOWN); assertTrue("down leads to the song at last", app.nav.inBar); step(KeyEvent.KEYCODE_DPAD_UP); assertFalse(app.nav.inBar)
    }
    /** On a television OK steps into a graph, Left and Right walk along it, and Back steps out of it and not off the page. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun graphByRemote() { Assume.assumeTrue(app.platform.form == Form.Tv)
        app.library.settings { it.copy(welcomed = true, updates = false) }; rule.runOnUiThread { repeat(4) { app.library.listened(Track("id$it", "Song $it", listOf(Ref("Singer $it"))), 300) }; app.nav.go(Page.Rotation) }; pass(2000)
        fun bar() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull().orEmpty()
        var n = 0; while (!bar().startsWith("Day by day") && n++ < 6) { key(KeyEvent.KEYCODE_DPAD_DOWN); pass(300) }; val first = bar(); assertTrue(first, first.startsWith("Day by day. Today")); snap("tv-graph")
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(300); key(KeyEvent.KEYCODE_DPAD_LEFT); pass(300); val next = bar(); assertTrue(next, next.startsWith("Day by day") && next != first); key(KeyEvent.KEYCODE_DPAD_RIGHT); pass(300); assertEquals(first, bar())
        key(KeyEvent.KEYCODE_BACK); pass(300); assertEquals(Page.Rotation, app.nav.current.page); key(KeyEvent.KEYCODE_DPAD_DOWN); pass(300); assertNotEquals(first, bar()) }
    /** Every page of a television by remote alone: what the remote is on is always there and wholly in sight, every row leads on, the rail gives back the place one left, and Back goes one place at a time. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun everyPageByRemote() {
        Assume.assumeTrue(app.platform.form == Form.Tv); val nav = app.nav; val wrong = ArrayList<String>()
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500)
        val songs = (1..24).map { Track("id$it", "Song $it", listOf(Ref("Singer $it", "UC$it")), Ref("Album"), seconds = 200) }; val market = "${app.platform.country}:${app.platform.language}"
        val cards = (1..9).map { Tile(Card(Kind.Album, "album$it", "Album $it", "Album • Singer", "file:///none$it.png")) }; val feed = Feed(listOf(Shelf("New", cards), Shelf("Songs", songs.take(12).map { Song(it) }), Shelf("Lists", (1..8).map { Tile(Card(Kind.Playlist, "list$it", "List $it", "Playlist")) })))
        hold("explore:$market", feed); hold("charts:$market", Feed(listOf(Shelf("Charts", (1..9).map { Tile(Card(Kind.Album, "chart$it", "Chart $it", "Album")) })))); hold("moods:$market", Feed(emptyList(), moods = listOf("Moods" to (1..9).map { Mood("Mood $it", 0xFF3366FF, "b$it", null) })))
        rule.runOnUiThread { songs.take(14).forEach { app.library.like(it) }; songs.forEach { app.library.played(it); repeat(3) { _ -> app.library.listened(it, 100) } }; repeat(5) { app.library.create("List of mine $it", songs.drop(it).take(9 + it)) }; app.library.editQueued { songs.take(6) }; (1..6).forEach { app.library.keep(Card(Kind.Album, "kept$it", "Kept $it", "Album")) }; app.player.play(songs, 3) }; pass(1500)
        fun node() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()
        fun on() = focused() ?: node()?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label ?: node()?.let { "?" + it.boundsInRoot } ?: ""
        fun look(where: String) { val n = node(); if (n == null) { wrong += "$where: nothing has the remote"; return }; val b = n.boundsInRoot; val whole = minOf(n.size.height.toFloat(), 500f); if (b.height < whole * 0.85f || b.width < minOf(n.size.width.toFloat(), 1500f) * 0.7f) wrong += "$where: '${on()}' is cut off, ${b.width.toInt()}x${b.height.toInt()} of ${n.size}" }
        fun step(k: Int, where: String): String { key(k); pass(350); look(where); return on() + "@" + node()?.boundsInRoot?.let { "${it.left.toInt()},${it.top.toInt()}" } }
        fun at() = on() + "@" + node()?.boundsInRoot?.let { "${it.left.toInt()},${it.top.toInt()}" }
        hold("artist:UCx", Artist(Card(Kind.Artist, "UCx", "The singer", "Artist"), "2 million", "About the singer", songs.take(5), null, listOf(Shelf("Albums", cards), Shelf("Singles", (1..6).map { Tile(Card(Kind.Album, "single$it", "Single $it", "Single")) }), Shelf("Fans might also like", (1..6).map { Tile(Card(Kind.Artist, "UCo$it", "Other $it", "Artist")) }))))
        hold("radio:" + Radio.popularIn((app.library.data.value.settings.region ?: app.platform.country).uppercase()), Radio.Found((1..24).map { Station(Track("https://radio.example/$it", "Station $it", listOf(Ref("Somewhere")), source = Source.Radio), 100L - it, "Somewhere", "English") }))
        val own = app.library.data.value.playlists.first().id
        for ((name, page) in listOf("explore" to Page.Explore, "library" to Page.Mine, "radio" to Page.RadioPage, "liked" to Page.Mine2("liked"), "queued" to Page.Mine2("queued"), "downloads" to Page.Mine2("downloads"), "device" to Page.Mine2("own"), "numbers" to Page.Rotation, "concerts" to Page.ConcertsPage, "playlist" to Page.OwnList(own), "studio" to Page.Studio, "settings" to Page.SettingsPage, "about" to Page.About, "artist" to Page.ArtistPage("UCx", "The singer")).filter { x -> System.getenv("PAGES")?.split(',')?.contains(x.first) != false }) {
            rule.runOnUiThread { nav.go(Page.Home) }; pass(900); rule.runOnUiThread { nav.go(page) }; pass(2500); look("$name opens"); val way = arrayListOf(on()); snap("walk-$name")
            // Down to the end: every press leads somewhere, and the last one to the song at the foot.
            var last = ""; var n = 0; while (!nav.inBar && n++ < 45) { last = at(); val now = step(KeyEvent.KEYCODE_DPAD_DOWN, "$name down $n"); if (nav.railed) { wrong += "$name: down leads to the rail"; break }; if (now == last) { wrong += "$name: stuck going down on $now"; break }; way += now.substringBefore('@')
                // Along the row and back.
                if (!nav.inBar && n <= 6) { var r = 0; var was = now; while (r < 12) { val b0 = node()?.boundsInRoot; val x = step(KeyEvent.KEYCODE_DPAD_RIGHT, "$name row $n right $r"); if (x == was) break; val b1 = node()?.boundsInRoot
                    if (name != "settings" && b0 != null && b1 != null && minOf(b0.bottom, b1.bottom) - maxOf(b0.top, b1.top) <= 0f && x.substringBefore('@') != was.substringBefore('@')) wrong += "$name: right leaves the row, from $was to $x"; if (nav.inBar) { wrong += "$name: right leads to the bar from $was"; break }; was = x; r++ }; repeat(r) { if (!nav.railed) step(KeyEvent.KEYCODE_DPAD_LEFT, "$name row $n back") }; if (nav.railed) { key(KeyEvent.KEYCODE_DPAD_RIGHT); pass(500) }; if (at() != now) println("SIDE $name row $n: $now, back on ${at()}") } }; if (!nav.inBar && n > 45) wrong += "$name: the song at the foot is never reached"
            println("WAY $name: $way"); if (name == "numbers" && way.size < 6) wrong += "numbers: the page is passed over, $way"; if (nav.inBar) { val up = step(KeyEvent.KEYCODE_DPAD_UP, "$name up from the bar"); if (nav.inBar) wrong += "$name: up does not leave the bar, $up" }
            // Up to the top again, then the rail and back to the same place.
            last = ""; n = 0; while (n++ < 50) { val now = step(KeyEvent.KEYCODE_DPAD_UP, "$name up $n"); if (now == last || nav.railed || nav.inBar) break; last = now }; println("TOP $name: ${on()} railed ${nav.railed}")
            if (!nav.railed) { var l = 0; var here = on(); while (!nav.railed && l++ < 12) { here = on(); step(KeyEvent.KEYCODE_DPAD_LEFT, "$name left") }; if (!nav.railed) wrong += "$name: left never reaches the rail, on ${on()}" else { key(KeyEvent.KEYCODE_DPAD_RIGHT); pass(600); if (on() != here) wrong += "$name: the rail gave back ${on()} and not $here" } }
            // Back: the song, the page before, Home.
            n = 0; val back = ArrayList<String>(); while (nav.canBack && n++ < 8) { key(KeyEvent.KEYCODE_BACK); pass(900); back += "${nav.current.page::class.simpleName}/${on()}${if (nav.railed) " rail" else if (nav.inBar) " bar" else ""}"; look("$name back $n") }; println("BACK $name: $back"); if (nav.current.page != Page.Home || n > 4) wrong += "$name: Back took $n, $back" }
        println("WRONG " + wrong.size + "\n" + wrong.joinToString("\n")); assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
    /** The player, the words, the queue, the search and a song's sheet: whichever way the arrows are pressed, the remote is on something in sight, stays inside, and gets to every button there is. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun everyButtonByArrows() {
        Assume.assumeTrue(app.platform.form == Form.Tv); val nav = app.nav; val wrong = ArrayList<String>()
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500)
        val songs = (1..24).map { Track("id$it", "Song $it", listOf(Ref("Singer $it", "UC$it")), Ref("Album"), seconds = 200) }
        hold("search:0:song", Results(null, songs.map { Song(it) })); rule.runOnUiThread { songs.take(9).forEach { app.library.played(it) }; listOf("one", "two", "three").forEach { app.library.searched(it) }; app.player.play(songs, 3) }; pass(1500)
        fun named(n: androidx.compose.ui.semantics.SemanticsNode) = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull() ?: n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.firstOrNull()?.text ?: n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label ?: "?"
        fun node() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()
        val arrows = listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT)
        fun roam(name: String, inside: () -> Boolean) { snap("roam-$name"); val seen = LinkedHashSet<String>(); val dice = java.util.Random(7); var lost = 0; println("OPENS $name on ${node()?.let(::named)}")
            fun mark(k: Int) { val n = node(); if (n != null && named(n) in listOf("Home", "Smiley", "Check for updates", "Liked songs", "Pick artists")) wrong += "$name: on '${named(n)}' beneath, after $k"; if (n == null) { lost++; return }; seen += named(n); val b = n.boundsInRoot; if (b.height < minOf(n.size.height, 500) * 0.8f || b.width < n.size.width * 0.7f) wrong += "$name: '${named(n)}' cut off after $k, ${b.width.toInt()}x${b.height.toInt()} of ${n.size}" }
            mark(0); var k = arrows[0]; for (i in 0 until 170) { if (dice.nextInt(3) == 0) k = arrows[dice.nextInt(4)]; val was = node()?.let(::named); key(k); mark(k); if (!inside()) { wrong += "$name: $k on '$was' leads out"; break } }
            val all = rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 }.map(::named).toSet(); println("SEEN $name: $seen"); println("MISSED $name: ${all - seen}"); if (lost > 0) wrong += "$name: $lost presses with nothing in hand" }
        for (side in listOf("cover", "lyrics", "queue")) { rule.runOnUiThread { nav.side = side; nav.open = true }; pass(1800)
            if (side == "queue") { fun on() = node()?.let { named(it) }
                fun order() = app.player.queue.value.tracks.map { it.title }
                key(KeyEvent.KEYCODE_DPAD_DOWN, 3); assertEquals("Song 7", on()); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Move up", on()); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Move down", on()); key(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals("Move up", on()); key(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals("Song 7", on())
                key(KeyEvent.KEYCODE_DPAD_RIGHT); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(500); assertEquals(5, order().indexOf("Song 7")); assertEquals("Move up", on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(500); assertEquals(4, order().indexOf("Song 7")); assertEquals("Move down", on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(500); key(KeyEvent.KEYCODE_DPAD_LEFT, 2); assertEquals("with its song", "Song 7", on()) }
            roam(side) { nav.open && nav.side == side }; rule.runOnUiThread { nav.open = false }; pass(1500) }
        rule.runOnUiThread { nav.spot = true }; pass(2500); roam("board") { nav.spot }
        rule.runOnUiThread { nav.spot = false }; pass(1500); rule.runOnUiThread { nav.ask = "song"; nav.spot = true }; pass(2500); roam("answers") { nav.spot && nav.ask == "song" }
        key(KeyEvent.KEYCODE_BACK); pass(1200); println("BACK answers: spot ${nav.spot} ask '${nav.ask}' on ${node()?.let(::named)}"); var n = 0; while (nav.spot && n++ < 4) { key(KeyEvent.KEYCODE_BACK); pass(1200); println("BACK: spot ${nav.spot} on ${node()?.let(::named)}") }; if (nav.spot) wrong += "Back does not leave the search"
        rule.runOnUiThread { nav.go(Page.Mine2("queued")) }; pass(1500); rule.runOnUiThread { app.library.editQueued { songs.take(6) } }; pass(1500); rule.runOnUiThread { nav.page?.invoke() }; pass(600); println("LIST on ${node()?.let(::named)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN); val held = node()?.let { named(it) }; key(KeyEvent.KEYCODE_MENU); pass(1200); assertTrue("the sheet of $held", nav.menu); roam("sheet") { nav.menu }; key(KeyEvent.KEYCODE_BACK); pass(1500); assertFalse(nav.menu); assertEquals("back on the song", held, node()?.let { named(it) })
        println("ROAMED " + wrong.size + "\n" + wrong.distinct().joinToString("\n")); assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
    private fun onStage() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label?.startsWith("Open Album 1") == true

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun theSongAtTheFoot() {
        Assume.assumeTrue(app.platform.form == Form.Tv); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(2500)
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java)); val nav = app.nav
        fun on() = focused().orEmpty()
        val songs = (1..14).map { Track("id$it", "Song $it", listOf(Ref("Singer $it", "UC$it")), seconds = 200) }
        fun press(k: Int, n: Int = 1) { key(k, n); pass(900); println("$k: ${nav.current.page::class.simpleName}, open ${nav.open}, on ${on()}") }
        // The song in the bar is one large key, named after what stands in it.
        fun inSong() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().last().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Open the player"
        fun list() { rule.runOnUiThread { nav.go(Page.OwnList(app.library.data.value.playlists.first { it.name == "Foot" }.id)) }; pass(1800) }
        fun bar(why: String) { assertFalse(why, nav.open); assertTrue("$why: in the bar, not on ${on()}", nav.inBar); assertTrue("$why: on ${on()}", on() in listOf("Pause", "Play")) }
        rule.runOnUiThread { app.library.create("Foot", songs) }
        // Without a song Back goes just a page back, from a tab too, and from Home to the rail.
        rule.runOnUiThread { nav.go(Page.Explore) }; pass(1500); list(); press(KeyEvent.KEYCODE_BACK); assertEquals(Page.Explore, nav.current.page); assertFalse(nav.railed); press(KeyEvent.KEYCODE_BACK); assertEquals(Page.Home, nav.current.page); assertFalse(nav.railed); press(KeyEvent.KEYCODE_BACK); assertTrue(nav.railed); assertFalse(nav.canBack); press(KeyEvent.KEYCODE_DPAD_RIGHT); assertFalse(nav.railed)
        // The player closes to the bar, however it was opened: from outside, from a page, from the song in the bar, from its keys, and with two quick presses.
        rule.runOnUiThread { nav.go(Page.Explore) }; pass(1500); list(); key(KeyEvent.KEYCODE_DPAD_DOWN, 5); val here = on(); assertTrue(here, here.startsWith("Song")); rule.runOnUiThread { app.player.play(songs, 3) }; pass(900); assertEquals("a song that starts takes nothing away", here, on()); snap("tv-page")
        rule.runOnUiThread { nav.open = true }; pass(1500); press(KeyEvent.KEYCODE_BACK); bar("from outside"); pass(2500); bar("and it stays there"); press(KeyEvent.KEYCODE_DPAD_UP); assertEquals(here, on())
        rule.runOnUiThread { nav.show() }; pass(1500); press(KeyEvent.KEYCODE_BACK); bar("from a page")
        key(KeyEvent.KEYCODE_DPAD_LEFT, 3); assertEquals("Full player", on()); press(KeyEvent.KEYCODE_DPAD_CENTER); assertTrue(nav.open); press(KeyEvent.KEYCODE_BACK); bar("from Full player")
        key(KeyEvent.KEYCODE_DPAD_LEFT, 4); assertTrue("on the song: ${on()}", inSong()); snap("tv-bar-song"); press(KeyEvent.KEYCODE_DPAD_CENTER); assertTrue("OK on the song opens the player", nav.open); press(KeyEvent.KEYCODE_BACK); bar("from the song")
        key(KeyEvent.KEYCODE_DPAD_RIGHT, 3); assertEquals("Up next", on()); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals("queue", nav.side); press(KeyEvent.KEYCODE_BACK); bar("from the queue key")
        rule.runOnUiThread { nav.show(); nav.side = "lyrics" }; pass(1500); press(KeyEvent.KEYCODE_BACK); assertTrue("the words first", nav.open); press(KeyEvent.KEYCODE_BACK); bar("after the words")
        rule.runOnUiThread { nav.show(); nav.side = "queue" }; pass(1500); rule.runOnUiThread { nav.back(); nav.back() }; pass(3000); bar("two quick presses")
        // A sheet that was opened from the bar gives the remote back to it.
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)); rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)) }; pass(1200); assertTrue("the sheet", nav.menu); press(KeyEvent.KEYCODE_BACK); pass(900); bar("after a sheet")
        // Both ends hold the remote, and so does the floor.
        key(KeyEvent.KEYCODE_DPAD_RIGHT, 6); assertEquals("Up next", on()); assertTrue(nav.inBar); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); assertEquals("Up next", on()); key(KeyEvent.KEYCODE_DPAD_LEFT, 7); assertTrue("on the song: ${on()}", inSong()); key(KeyEvent.KEYCODE_DPAD_LEFT, 2); println("left of the bar: ${on()}"); assertTrue(on().isNotEmpty()); assertTrue(nav.inBar); assertTrue("on the song: ${on()}", inSong())
        // Up leads to the very item, Back to the bar, Down past the last row too.
        press(KeyEvent.KEYCODE_DPAD_UP); assertEquals(here, on()); press(KeyEvent.KEYCODE_BACK); bar("Back on a page"); press(KeyEvent.KEYCODE_DPAD_UP); assertEquals(here, on()); var n = 0; while (!nav.inBar && n++ < 25) key(KeyEvent.KEYCODE_DPAD_DOWN); bar("down past the end"); key(KeyEvent.KEYCODE_DPAD_UP); assertEquals("Song 14", on())
        // From the bar Back goes on, page by page, and doesn't come round again: the page before, Home, the rail, out.
        press(KeyEvent.KEYCODE_BACK); bar("once more"); press(KeyEvent.KEYCODE_BACK); assertEquals(Page.Explore, nav.current.page); assertFalse(nav.inBar); assertFalse(nav.railed); assertTrue(on().isNotEmpty()); press(KeyEvent.KEYCODE_BACK); assertEquals(Page.Home, nav.current.page); assertFalse(nav.inBar); press(KeyEvent.KEYCODE_BACK); assertTrue(nav.railed); assertFalse("then out", nav.canBack); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        // At Home: the bar, then the rail.
        val home = on(); press(KeyEvent.KEYCODE_BACK); bar("at Home"); snap("tv-bar-home"); press(KeyEvent.KEYCODE_DPAD_UP); assertEquals(home, on()); press(KeyEvent.KEYCODE_BACK); bar("at Home again"); press(KeyEvent.KEYCODE_BACK); assertTrue(nav.railed); assertFalse(nav.canBack); snap("tv-rail-song"); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        // A page that is opened from inside the player takes the remote itself, though the player came from the bar.
        press(KeyEvent.KEYCODE_BACK); bar("before the player"); rule.runOnUiThread { nav.show() }; pass(1500); rule.runOnUiThread { nav.go(Page.SettingsPage) }; pass(2500); assertFalse(nav.open); assertFalse("the page has it: ${on()}", nav.inBar || nav.railed); assertTrue(on().isNotEmpty()); snap("tv-settings")
        // Nothing of the bar is cut off or too near the edge, and its keys are large enough.
        val d = rule.activity.resources.displayMetrics.density; val box = rule.onRoot().fetchSemanticsNode().boundsInRoot; for (k in listOf("Full player", "Like", "Previous", if (app.player.state.value.playing) "Pause" else "Play", "Next", "Lyrics", "Up next")) { val b = rule.onAllNodesWithContentDescription(k).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }.boundsInRoot; assertTrue("$k ${b.width / d}", b.width / d >= 45.9f && b.height / d >= 45.9f); assertTrue(k, box.right - b.right >= 48 * d && box.bottom - b.bottom >= 27 * d) }
    }
    /** The receiver, the player for radio: the arrows reach the tuner, every key and preset, and the stations; the ends of the scale let go of the remote, and Back goes the usual way. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun theReceiverWithARemote() { Assume.assumeTrue(app.platform.form == Form.Tv); val nav = app.nav
        org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java)); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500)
        val l = (1..6).map { Track("https://radio.example/$it", "Station $it", listOf(Ref("Somewhere")), source = Source.Radio) }; rule.runOnUiThread { app.library.station(l[0]); app.player.play(l, 1, "Radio") }; pass(2500)
        fun keys() = rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0 }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label ?: it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull() }
        // The page beneath is still there, but covered.
        val beneath = keys().toSet(); rule.runOnUiThread { nav.open = true }; pass(2500)
        fun on() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()?.config?.let { c -> c.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label ?: focused() }.orEmpty()
        fun now() = app.player.queue.value.current?.title
        println("RECEIVER opens on ${on()}"); snap("tv-receiver"); assertTrue(on(), on() in listOf("Play", "Pause", "Retry", "Loading") || on().isNotEmpty())
        val seen = LinkedHashSet<String>(); val dice = java.util.Random(3); val ways = listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT); repeat(130) { key(ways[dice.nextInt(4)]); assertTrue("stays inside", nav.open && !nav.railed); assertTrue("something has the remote", on().isNotEmpty()); seen += on() }
        println("RECEIVER seen $seen"); val all = keys().toList().filter { it !in beneath } + listOf("Previous", "Next", "Stations"); println("RECEIVER missed ${all - seen}"); assertTrue("Tuner" in seen); assertTrue("$all $seen", (all - seen).isEmpty())
        fun to(x: String) { var n = 0; while (on() != x && n++ < 12) key(KeyEvent.KEYCODE_DPAD_UP); assertEquals(x, on()) }
        to("Tuner"); val was = l.indexOfFirst { it.title == now() }; val step = if (was < 5) 1 else -1; key(if (step > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT); pass(1500); assertEquals(l[was + step].title, now()); assertEquals("Tuner", on())
        rule.runOnUiThread { nav.side = "queue" }; pass(1500); println("RECEIVER list on ${on()}"); snap("tv-receiver-list"); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); assertTrue(on().isNotEmpty()); println("RECEIVER list further ${on()}")
        key(KeyEvent.KEYCODE_BACK); pass(900); assertTrue("the receiver first", nav.open); key(KeyEvent.KEYCODE_BACK); pass(900); assertFalse(nav.open); assertTrue("in the bar", nav.inBar) }
    /** A station of one's own on a television: the key at the head of the page opens the sheet, the arrows lead through it, and Back closes it. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun aStationByHandWithARemote() { Assume.assumeTrue(app.platform.form == Form.Tv); val nav = app.nav; app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500)
        rule.runOnUiThread { nav.go(Page.RadioPage) }; pass(2500); fun on() = focused().orEmpty()
        var n = 0; while (on() != "Search stations" && n++ < 6) key(KeyEvent.KEYCODE_DPAD_UP); key(KeyEvent.KEYCODE_DPAD_UP); n = 0; while (on() != "Add a station" && n++ < 4) key(if (on() == "Station filters") KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Add a station", on())
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertTrue("the sheet", nav.menu); assertEquals("Stream address", on()); snap("tv-station"); key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("Name, if you like", on()); key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("Add and play", on())
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(600); assertTrue("nothing typed, nothing added", nav.menu && app.library.data.value.stations.isEmpty()); key(KeyEvent.KEYCODE_BACK); pass(1200); assertFalse(nav.menu); assertEquals("Add a station", on()) }
    /** A long choice on a television opens in its list, Left leads to its search, and Down back to what is found. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun aLongChoiceWithARemote() { Assume.assumeTrue(app.platform.form == Form.Tv); val nav = app.nav; app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false, region = "IN") }; pass(1500)
        rule.runOnUiThread { nav.go(Page.RadioPage) }; pass(2500); rule.onNodeWithContentDescription("Station filters").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); pass(900)
        fun chip() = focused().orEmpty()
        val chips = listOf("All kinds", "Any language", "Near you · IN", "Sort · Clicks", "↓ Descending", "Reset"); var n = 0; while (chip() !in chips && n++ < 12) { key(KeyEvent.KEYCODE_DPAD_DOWN); println("DOWN ${chip()}") }; n = 0; while (chip() != "Near you · IN" && n++ < 5) key(if (chips.indexOf(chip()) < 2) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT); println("CHIP ${focused()}"); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertTrue("the sheet", nav.menu); snap("tv-country"); println("CHOICE opens on ${focused()}")
        val search = "Search, press Left"; assertNotEquals(search, focused()); key(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals(search, focused()); rule.onNodeWithContentDescription(search).performTextInput("usa"); pass(900); key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("United States", focused()); snap("tv-country-found"); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertFalse(nav.menu) }
    /** The settings of a television: the list shows what the remote is on, Right and OK lead in, Left and Back lead out to the same line, and the search leads to a single setting. */
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad") fun theSettingsWithARemote() { Assume.assumeTrue(app.platform.form == Form.Tv); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true) }; pass(1500); val nav = app.nav
        fun on() = focused().orEmpty()
        rule.runOnUiThread { nav.go(Page.SettingsPage) }; pass(2500); assertEquals("Appearance", on()); key(KeyEvent.KEYCODE_DPAD_DOWN, 3); pass(900); assertEquals("Sound", on()); assertEquals("Sound", nav.part); snap("tv-settings-sound")
        key(KeyEvent.KEYCODE_DPAD_RIGHT); println("in: ${on()}"); assertNotEquals("Sound", on()); assertFalse(nav.railed); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); println("further: ${on()}"); snap("tv-settings-in"); key(KeyEvent.KEYCODE_BACK); pass(600); assertEquals("Sound", on())
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(600); println("OK: ${on()}"); assertNotEquals("Sound", on()); key(KeyEvent.KEYCODE_DPAD_LEFT); println("left: ${on()}"); assertEquals("Sound", on())
        // Every category is reached, and the one that was open is there again after the rail.
        val seen = ArrayList<String>(); repeat(7) { seen += nav.part; key(KeyEvent.KEYCODE_DPAD_DOWN); pass(700) }; println("down: $seen, ${on()}"); assertTrue("$seen", seen.containsAll(listOf("Sound", "Music", "Downloads", "Network", "Backup", "App"))); key(KeyEvent.KEYCODE_DPAD_UP); pass(600); val was = on()
        key(KeyEvent.KEYCODE_DPAD_LEFT); println("rail: ${on()}"); assertTrue(nav.railed); key(KeyEvent.KEYCODE_DPAD_RIGHT); pass(600); assertEquals(was, on())
        rule.onNodeWithContentDescription("Search settings").performTextInput("history"); pass(900); key(KeyEvent.KEYCODE_DPAD_DOWN); println("found: ${on()}"); var n = 0; while (on() != "Clear listening history" && n++ < 4) key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("Clear listening history", on()); snap("tv-settings-search")
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); pass(500); assertEquals("Backup", nav.part); snap("tv-settings-sought"); println("sought: ${on()}"); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(900); assertTrue("the setting itself has the remote", nav.menu); key(KeyEvent.KEYCODE_BACK); pass(1500); assertFalse(nav.menu); assertEquals(Page.SettingsPage, nav.current.page) }
    /** The search of a television: its own keys, the way up to what is found and back to the very same key. */
    private fun board(on: () -> String) { println("  search: ${on()}"); assertEquals("q", on()); snap("tv-spot"); key(KeyEvent.KEYCODE_DPAD_CENTER); key(KeyEvent.KEYCODE_DPAD_RIGHT, 2); assertEquals("e", on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(900); rule.onNode(androidx.compose.ui.test.hasContentDescription("Asked: qe")).assertExists()
        key(KeyEvent.KEYCODE_DPAD_LEFT, 3); assertEquals("round the end of a row", "p", on()); key(KeyEvent.KEYCODE_DPAD_RIGHT, 3); assertEquals("e", on()); key(KeyEvent.KEYCODE_DPAD_UP); println("  above the keys: ${on()}"); assertTrue(on().isNotEmpty() && on() != "e"); assertFalse(app.nav.railed); key(KeyEvent.KEYCODE_DPAD_UP, 4); println("  at the top: ${on()}"); assertTrue(on().isNotEmpty()); key(KeyEvent.KEYCODE_DPAD_LEFT); assertFalse("the search keeps the remote", app.nav.railed)
        var n = 0; while (on().length != 1 && n++ < 7) key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("back on the same key", "e", on()); key(KeyEvent.KEYCODE_DPAD_DOWN, 3); println("  last row: ${on()}"); assertTrue(on().isNotEmpty())
        // What is found, and Back to the keys, and Back once more out.
        rule.runOnUiThread { app.nav.ask = "qe" }; pass(3500); println("  found: ${on()}"); snap("tv-found"); assertTrue(on().isNotEmpty()); key(KeyEvent.KEYCODE_BACK); pass(900); assertTrue(app.nav.spot); println("  keys again: ${on()}"); assertTrue(on().isNotEmpty()); key(KeyEvent.KEYCODE_BACK); pass(1500); assertFalse(app.nav.spot) }
}
