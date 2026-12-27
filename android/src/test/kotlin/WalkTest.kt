package app.bbmplay

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import app.bbmplay.data.*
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
    // The simulator can't blur, and must meet its native side on this thread first; a TV has no touch.
    init { Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm
    private fun pass(ms: Long) { rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(60) }
    private fun snap(n: String) { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(System.getProperty("java.io.tmpdir"), "bbm-android-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    private fun key(k: Int, n: Int = 1) = repeat(n) { rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k)) }; pass(400) }
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()?.config?.let { c -> (c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull() ?: c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.firstOrNull()?.text) }

    @Test fun everyPageAndHome() {
        app.library.settings { it.copy(glass = false) }; pass(1500); snap("home-${app.platform.form}")
        for (p in listOf(Page.Explore, Page.Mine, Page.Studio, Page.SettingsPage, Page.About, Page.Rotation, Page.RadioPage, Page.ConcertsPage, Page.Mine2("liked"), Page.Licences)) { rule.runOnUiThread { app.nav.go(p) }; pass(900) }
        // The floating search opens over the page and Back takes it away; the face laughs when touched.
        rule.runOnUiThread { app.nav.go(Page.Home); app.nav.spot = true }; pass(900); snap("spot-${app.platform.form}"); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(500); assertFalse(app.nav.spot)
        if (app.platform.form == Form.Phone) { rule.onNodeWithContentDescription("Smiley").performClick(); pass(700); snap("smile"); pass(3000) }
        if (app.platform.form == Form.Phone) { val m = rule.activity.getSystemService(android.content.pm.ShortcutManager::class.java); assertEquals(listOf("downloads", "liked", "search", "station"), m.dynamicShortcuts.map { it.id }.sorted())
            // A country chooser over the settings: Back returns to the settings, and the app stays.
            rule.runOnUiThread { app.nav.part = "Music"; app.nav.go(Page.SettingsPage) }; pass(900); rule.onNodeWithText("Country", useUnmergedTree = true).performClick(); pass(900); assertTrue("the chooser is open", app.nav.menu); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(900); assertFalse(app.nav.menu); assertEquals(Page.SettingsPage, app.nav.current.page); assertFalse(rule.activity.isFinishing) }
        var n = 0; while (app.nav.canBack && n++ < 30) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(500) }
        assertEquals(Page.Home, app.nav.current.page); assertTrue("$n", n < 25)
    }
    /** A finger on the bar carries the bright field to a page, back to the first one too; a sweep across a page leads to the next, and in the settings back to the list. */
    @Test fun aSweepOfTheHand() { Assume.assumeTrue(app.platform.form == Form.Phone); app.library.settings { it.copy(glass = false, welcomed = true) }; pass(1500)
        fun bar(from: String, to: String) { val a = rule.onAllNodesWithContentDescription(from).fetchSemanticsNodes().last().boundsInRoot.center; val b = rule.onAllNodesWithContentDescription(to).fetchSemanticsNodes().last().boundsInRoot.center; rule.onRoot().performTouchInput { swipe(a, b, 300) }; pass(900) }
        fun page(left: Boolean, y: Float = 0.11f) { rule.onRoot().performTouchInput { val a = androidx.compose.ui.geometry.Offset(width * 0.75f, height * y); val b = androidx.compose.ui.geometry.Offset(width * 0.2f, height * y); if (left) swipe(a, b, 220) else swipe(b, a, 220) }; pass(900) }
        bar("Home", "Library"); assertEquals(Page.Mine, app.nav.tab); bar("Library", "Home"); assertEquals("back to where the bar began", Page.Home, app.nav.tab); bar("Home", "Explore"); assertEquals(Page.Explore, app.nav.tab); bar("Explore", "Home"); assertEquals(Page.Home, app.nav.tab)
        page(true); assertEquals(Page.Explore, app.nav.tab); page(false); assertEquals(Page.Home, app.nav.tab)
        rule.runOnUiThread { app.nav.go(Page.SettingsPage) }; pass(900); rule.onNodeWithText("Appearance").performClick(); pass(900); assertEquals("Look", app.nav.part); snap("look"); page(false, 0.5f); assertEquals("", app.nav.part); assertEquals(Page.SettingsPage, app.nav.current.page); page(false, 0.5f); assertEquals(Page.Home, app.nav.current.page)
        rule.runOnUiThread { app.nav.go(Page.Studio) }; pass(900); val was = app.nav.studio; page(true, 0.25f); assertEquals(was + 1, app.nav.studio); page(false, 0.09f); assertEquals(was, app.nav.studio) }
    /** The locked phone shows the song, its keys work, and there is no way from there into the app. No words are sung there unless asked for. */
    @Test fun theLockedScreen() { Assume.assumeTrue(app.platform.form == Form.Phone); assertFalse(app.library.data.value.settings.lockLyrics); assertFalse(app.library.data.value.settings.playerLyrics); org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        rule.runOnUiThread { app.player.play((0..5).map { Track("w$it", "Song $it", listOf(Ref("Singer", "UC1")), seconds = 200) }, 2) }; pass(600)
        val c = org.robolectric.Robolectric.buildActivity(LockActivity::class.java).setup(); assertTrue(LockActivity.here); val v = c.get().window.decorView; repeat(6) { pass(200) }; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(System.getProperty("java.io.tmpdir"), "bbm-android-lock.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        assertTrue(c.get().intent.component?.className?.endsWith("LockActivity") != false); c.pause().stop().destroy(); assertFalse(LockActivity.here) }
    /** A new version floats over the page on phones; on a television its window has the remote on the next step. Android's own installer gets the very file. */
    @Test fun aNewVersionIsInstalled() { app.library.settings { it.copy(glass = false, welcomed = true, updates = false) }; pass(1500); val tv = app.platform.form == Form.Tv; val f = java.io.File(rule.activity.cacheDir, "update/new.apk").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(70_000) { it.toByte() }) }
        rule.runOnUiThread { app.updates.found = Updates.Release("9.0.0", "### New\n" + (1..30).joinToString("\n") { "- Line $it of what is new" }, "new.apk", "", f.length(), ""); app.updates.ready = f; app.updates.card = true }; pass(2600); snap("version")
        if (tv) { assertEquals("Install", focused()); key(KeyEvent.KEYCODE_DPAD_UP); key(KeyEvent.KEYCODE_DPAD_DOWN, 3); snap("version-news"); key(KeyEvent.KEYCODE_DPAD_DOWN, 25); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Install", focused()) } else { rule.onNodeWithText("1-wave 9.0.0 is ready", useUnmergedTree = true).assertExists(); rule.onNodeWithText("What's new", useUnmergedTree = true).performClick(); pass(900); snap("version-news"); rule.runOnUiThread { app.nav.back() }; pass(900) }
        // The system here answers at once and closes the session, so its birth is what counts.
        val i = rule.activity.packageManager.packageInstaller; val born = java.util.concurrent.CopyOnWriteArrayList<Int>(); i.registerSessionCallback(object : android.content.pm.PackageInstaller.SessionCallback() { override fun onCreated(id: Int) { born += id }; override fun onBadgingChanged(id: Int) {}; override fun onActiveChanged(id: Int, on: Boolean) {}; override fun onProgressChanged(id: Int, x: Float) {}; override fun onFinished(id: Int, ok: Boolean) {} }, android.os.Handler(android.os.Looper.getMainLooper()))
        if (tv) key(KeyEvent.KEYCODE_DPAD_CENTER) else rule.onAllNodesWithText("Install", useUnmergedTree = true).onFirst().performClick()
        val t0 = System.nanoTime(); while (born.isEmpty() && System.nanoTime() - t0 < 8_000_000_000L) { pass(100); Thread.sleep(20) }; assertEquals("one session with Android's installer: ${app.updates.note}", 1, born.size)
        rule.runOnUiThread { app.updates.over(null) }; pass(900); rule.runOnUiThread { app.updates.found = null; app.updates.ready = null; app.updates.card = false } }
    /** The small window drawn large again shows the player, not the page behind it; the page is as it was left. A second touch on a tab leads to its top. */
    @Test fun theSmallWindowOpensThePlayer() { Assume.assumeTrue(app.platform.form == Form.Phone); app.library.settings { it.copy(glass = false, welcomed = true) }; pass(1200)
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
        // The player: every button within reach, Back closes it and the song is where it was.
        rule.runOnUiThread { app.player.play(songs, 3); app.nav.open = true }; pass(1500); println("player: ${on()}"); snap("tv-player"); assertTrue(on() in listOf("Pause", "Play")); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Next", on()); key(KeyEvent.KEYCODE_DPAD_LEFT, 2); assertEquals("Previous", on()); key(KeyEvent.KEYCODE_DPAD_DOWN); println("tools: ${on()}"); key(KeyEvent.KEYCODE_DPAD_UP); key(KeyEvent.KEYCODE_DPAD_UP); println("bar: ${on()}"); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); key(KeyEvent.KEYCODE_DPAD_RIGHT); if (on() == "Like") key(KeyEvent.KEYCODE_DPAD_LEFT); val tool = on(); if (tool == "Controls") { key(KeyEvent.KEYCODE_DPAD_CENTER); pass(700); println("sheet: ${on()}"); assertTrue(app.nav.menu); key(KeyEvent.KEYCODE_BACK); pass(1500); assertTrue(app.nav.open); println("after the sheet: ${on()}"); assertEquals("where one was", tool, on()) } else println("tool: $tool"); key(KeyEvent.KEYCODE_BACK); pass(900); assertFalse(app.nav.open); assertEquals("where one was", here, on())
        // Back leads from the page to the song at the foot, once more to the page before; from there it goes on without stopping again.
        fun back() { key(KeyEvent.KEYCODE_BACK); pass(900); println("back: ${app.nav.current.page}, open ${app.nav.open}, side ${app.nav.side}, on ${on()}") }
        back(); assertTrue(app.nav.inBar); assertTrue(on() in listOf("Pause", "Play")); snap("tv-bar"); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Next", on()); key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Lyrics", on())
        // The words open from the bar and close to the bar.
        key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertTrue(app.nav.open); assertEquals("lyrics", app.nav.side); println("words: ${on()}"); assertTrue(on().isNotEmpty()); snap("tv-words"); back(); assertFalse(app.nav.open); assertEquals("Lyrics", on())
        // Up goes back to the page, and down past its end to the song.
        key(KeyEvent.KEYCODE_DPAD_UP); assertFalse(app.nav.inBar); assertFalse(app.nav.railed); back(); assertTrue(app.nav.inBar); back(); assertEquals(Page.Home, app.nav.current.page); assertFalse(app.nav.inBar); back(); assertTrue("the rail: ${on()}", app.nav.railed); assertFalse("then out", app.nav.canBack); key(KeyEvent.KEYCODE_DPAD_RIGHT)
        // The queue inside the player: Back leaves it and the hands work at once.
        rule.runOnUiThread { app.nav.show() }; pass(1500); assertTrue(on() in listOf("Pause", "Play")); key(KeyEvent.KEYCODE_DPAD_DOWN); var n2 = 0; while (on() != "Up next" && n2++ < 6) key(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("Up next", on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(1500); assertEquals("queue", app.nav.side); println("queue: ${on()}"); assertTrue("on the song that plays: ${on()}", on().contains("Song")); snap("tv-queue"); key(KeyEvent.KEYCODE_DPAD_DOWN, 2); key(KeyEvent.KEYCODE_DPAD_UP); assertTrue(on().contains("Song"))
        back(); assertTrue(app.nav.open); assertEquals("cover", app.nav.side); val hand = on(); assertTrue("something in hand", hand.isNotEmpty()); key(KeyEvent.KEYCODE_DPAD_UP); println("up: ${on()}"); assertNotEquals("the remote works again", hand, on()); key(KeyEvent.KEYCODE_DPAD_CENTER); assertTrue(app.nav.open); back(); assertFalse(app.nav.open); assertTrue(on().isNotEmpty())
        // Closing Android TV cleanly stops playback instead of leaving music running in the background.
        rule.runOnUiThread { app.player.play(songs, 0) }; pass(600); assertTrue(app.player.state.value.playing)
        rule.runOnUiThread { (rule.activity.application as BbmApplication).stopTvPlayback() }; pass(400); assertFalse("TV playback stops when app closes", app.player.state.value.playing)
    }
    /** The search of a television: its own keys, the way up to what is found and back to the very same key. */
    private fun board(on: () -> String) { println("  search: ${on()}"); assertEquals("q", on()); snap("tv-spot"); key(KeyEvent.KEYCODE_DPAD_CENTER); key(KeyEvent.KEYCODE_DPAD_RIGHT, 2); assertEquals("e", on()); key(KeyEvent.KEYCODE_DPAD_CENTER); pass(900); rule.onNode(androidx.compose.ui.test.hasContentDescription("Asked: qe")).assertExists()
        key(KeyEvent.KEYCODE_DPAD_LEFT, 3); assertEquals("round the end of a row", "p", on()); key(KeyEvent.KEYCODE_DPAD_RIGHT, 3); assertEquals("e", on()); key(KeyEvent.KEYCODE_DPAD_UP); println("  above the keys: ${on()}"); assertTrue(on().isNotEmpty() && on() != "e"); assertFalse(app.nav.railed); key(KeyEvent.KEYCODE_DPAD_UP, 4); println("  at the top: ${on()}"); assertTrue(on().isNotEmpty()); key(KeyEvent.KEYCODE_DPAD_LEFT); assertFalse("the search keeps the remote", app.nav.railed)
        var n = 0; while (on().length != 1 && n++ < 7) key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("back on the same key", "e", on()); key(KeyEvent.KEYCODE_DPAD_DOWN, 3); println("  last row: ${on()}"); assertTrue(on().isNotEmpty())
        // What is found, and Back to the keys, and Back once more out.
        rule.runOnUiThread { app.nav.ask = "qe" }; pass(3500); println("  found: ${on()}"); assertTrue(on().isNotEmpty()); key(KeyEvent.KEYCODE_BACK); pass(900); assertTrue(app.nav.spot); println("  keys again: ${on()}"); assertTrue(on().isNotEmpty()); key(KeyEvent.KEYCODE_BACK); pass(1500); assertFalse(app.nav.spot) }
}
