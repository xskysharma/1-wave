package app.bbmplay

import android.graphics.Bitmap
import android.view.PixelCopy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A phone without keys at its foot: a swipe from the edge is Back, one across the page leads to the next section, and rows keep what is theirs. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class SwipeTest {
    init { System.setProperty("robolectric.pixelCopyRenderMode", "hardware"); Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm
    private fun pass(ms: Long) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(40) }
    private fun ui(f: () -> Unit) { rule.runOnUiThread(f); pass(900) }
    private fun back() = ui { rule.activity.onBackPressedDispatcher.onBackPressed() }
    /** Whether the app would take the next Back itself; if not, Android closes it. */
    private fun takes() = rule.activity.onBackPressedDispatcher.hasEnabledCallbacks()
    private fun snap(n: String) { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); PixelCopy.request(rule.activity.window, b, { }, android.os.Handler(android.os.Looper.getMainLooper())); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); File(System.getProperty("java.io.tmpdir"), "bbm-android-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    /** Like the picture of a ready-made list: a round badge in its upper corner. */
    private fun sleeve(i: Int): String { val b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(1)
        fun hue(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((h + 360f) % 360f, s, v))
        val h = i * 83f
        p.shader = android.graphics.LinearGradient(0f, 0f, 400f, 400f, hue(h, 0.7f, 0.9f), hue(h + 50, 0.8f, 0.4f), android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 400f, 400f, p); p.shader = null; p.color = hue(h + 170, 0.35f, 1f); c.drawCircle(270f, 190f, 80f, p); p.color = 0x99FFFFFF.toInt(); c.drawCircle(28f, 28f, 14f, p)
        return File(rule.activity.cacheDir, "swipe$i.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.let { "file://" + it.path } }
    private fun ready() { Assume.assumeTrue(app.platform.form == Form.Phone); org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        val market = "${app.platform.country}:${app.platform.language}"; val lists = (1..5).map { Tile(Card(Kind.Playlist, "VLlist$it", listOf("90s Bollywood Dance", "00s Bollywood Dance", "Evening rain", "Road trip", "Slow songs")[it - 1], "Alka Yagnik, Udit Narayan", sleeve(it))) }
        hold("home:$market:null", Feed(listOf(Shelf("Mixed for you", lists), Shelf("New albums", (1..5).map { Tile(Card(Kind.Album, "new$it", "Album $it", "Ammy Virk", sleeve(it + 4))) })), chips = listOf("Podcasts", "Energise", "Romance", "Party", "Commute", "Sad", "Focus", "Sleep").map { Mood(it, 0xFF3366FF, "b", it) }))
        hold("explore:$market", Feed(listOf(Shelf("New releases", (1..6).map { Tile(Card(Kind.Album, "ex$it", "Release $it", "Album • Ammy Virk • 2026", sleeve(it))) }, more = More("FEmusic_new_releases_albums"))))); hold("charts:$market", Feed(emptyList())); hold("moods:$market", Feed(emptyList()))
        app.library.settings { it.copy(glass = false, navigationGlass = true, welcomed = true, look = Look.Cream, accent = null, motion = false) }; ui { app.nav.fresh(); app.nav.leaves = false; app.nav.rise }; pass(1500) }
    private fun songs(n: Int) = (1..n).map { Track("sw$it-long", "Song $it", listOf(Ref("Ammy Virk", "UC$it")), art = sleeve(it), seconds = 244) }
    /** A finger across the row or the free place that shows [on]. */
    private fun across(on: String, left: Boolean) = across(at(on), left)
    private fun at(on: String) = rule.onAllNodes(hasText(on) or hasContentDescription(on), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.center.y
    private fun across(y: Float, left: Boolean) { rule.onRoot().performTouchInput { val a = Offset(width * 0.8f, y); val b = Offset(width * 0.25f, y); if (left) swipe(a, b, 220) else swipe(b, a, 220) }; pass(1200) }

    @Test fun backGoesStepByStepAndAsksBeforeItCloses() { ready()
        ui { app.nav.go(Page.Explore) }; ui { app.nav.go(Page.Mine) }; ui { app.nav.go(Page.Mine2("liked")) }
        back(); assertEquals(Page.Mine, app.nav.current.page); back(); assertEquals(Page.Explore, app.nav.current.page); back(); assertEquals(Page.Home, app.nav.current.page)
        assertTrue("Home takes the first one", takes()); assertFalse(app.nav.leaves); back(); assertFalse(rule.activity.isFinishing); assertTrue(app.nav.leaves); assertEquals("Go back once more to close 1-wave", app.toasts.last().text)
        assertFalse("the second one is Android's", takes()); pass(3000); assertFalse(app.nav.leaves); assertTrue("later it asks again", takes())
        // Another page in between: it asks again there, too.
        back(); assertFalse(takes()); ui { app.nav.go(Page.Explore) }; assertTrue(takes()); back(); assertEquals(Page.Home, app.nav.current.page); assertTrue(takes()); assertFalse(app.nav.leaves) }

    @Test fun backLeavesWhatLiesOverThePageFirst() { ready()
        ui { app.nav.go(Page.Explore); app.nav.spot = true }; back(); assertFalse(app.nav.spot); assertEquals(Page.Explore, app.nav.current.page)
        ui { app.player.play(songs(4), 0, "Test"); app.nav.show() }; assertTrue(app.nav.open); rule.onNodeWithContentDescription("Volume and controls").performClick(); pass(900); assertTrue(app.nav.menu)
        back(); assertFalse(app.nav.menu); assertTrue(app.nav.open); back(); assertFalse(app.nav.open); assertEquals(Page.Explore, app.nav.current.page); back(); assertEquals(Page.Home, app.nav.current.page); assertFalse(app.nav.leaves) }

    @Test fun aSwipeTurnsTheSectionAndRowsKeepTheirs() { ready()
        // The heading over a row is free ground.
        across("Mixed for you", true); assertEquals(Page.Explore, app.nav.current.page)
        // The large cards move by themselves, and at their beginning the page turns back.
        val row = at("Release 1"); across(row, true); assertEquals("the row moved", Page.Explore, app.nav.current.page); across(row, false); assertEquals("and back", Page.Explore, app.nav.current.page)
        repeat(3) { if (app.nav.current.page == Page.Explore) across("New releases", false) }; assertEquals(Page.Home, app.nav.current.page)
        across("90s Bollywood Dance", false); assertEquals("nothing lies before Home", Page.Home, app.nav.current.page); across("90s Bollywood Dance", true); assertEquals(Page.Home, app.nav.current.page)
        across("Liked", true); assertEquals("the three cards are free ground", Page.Explore, app.nav.current.page); across("Explore", true); assertEquals(Page.Mine, app.nav.current.page) }

    /** One's own lists take the place of the first covers; an arrow leads to all of them, and nothing lies on the pictures. */
    @Test fun ownListsLeadTheRows() { ready(); fun there(x: String) = rule.onAllNodes(hasText(x), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue(there("Mixed for you")); assertFalse(there("Your playlists")); assertFalse("no key on a picture", rule.onAllNodesWithContentDescription("Play 90s Bollywood Dance").fetchSemanticsNodes().isNotEmpty())
        ui { app.library.create("Evening drive", songs(5)) }; assertTrue(there("Your playlists")); assertTrue(there("Evening drive"))
        rule.onNodeWithContentDescription("See all, Your playlists").performClick(); pass(900); assertEquals(Page.Mine, app.nav.current.page); back(); assertEquals(Page.Home, app.nav.current.page)
        rule.onNodeWithText("Evening drive", useUnmergedTree = true).performClick(); pass(900); assertTrue(app.nav.current.page is Page.OwnList) }

    /** A row at its beginning gives the page the swipe. */
    @Test fun aRowAtItsBeginningTurnsBack() { ready(); ui { app.nav.go(Page.Explore) }; across("Release 1", false); assertEquals(Page.Home, app.nav.current.page) }

    private fun pictures(n: String, looks: List<Look>) { ready()
        ui { songs(8).reversed().forEach { app.library.like(it) }; app.library.editQueued { songs(5).drop(1) }; listOf("Evening drive", "Gym", "Rain").forEachIndexed { i, n -> app.library.create(n, songs(8).drop(i * 2).take(if (i == 0) 5 else 1)) }; app.library.settings { it.copy(favouriteArtists = (1..5).map { i -> Card(Kind.Artist, "UCa$i", "Singer $i", art = sleeve(i + 3)) }) }; app.player.play(listOf(Track("https://radio.example/a", "kishorekumarradio", listOf(Ref("India • Hindi")), art = sleeve(3), source = Source.Radio))) }; ui { app.player.pause() }
        for (l in looks) { app.library.settings { it.copy(look = l) }; repeat(4) { pass(900); Thread.sleep(120) }; snap("space-$n-$l"); rule.onRoot().performTouchInput { swipe(Offset(width * 0.03f, height * 0.75f), Offset(width * 0.03f, height * 0.12f), 900) }; repeat(3) { pass(900); Thread.sleep(80) }; snap("space-$n-$l-below"); ui { app.nav.go(Page.Home) } } }
    @Test fun homeInEveryTheme() = pictures("phone", Look.entries.filter { it != Look.System })
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun homeSmall() = pictures("small", listOf(Look.Cream))
    @Test @Config(qualifiers = "w380dp-h420dp-xhdpi") fun homeFlip() = pictures("flip", listOf(Look.Cream))
    @Test @Config(qualifiers = "w740dp-h840dp-xhdpi") fun homeFold() = pictures("fold", listOf(Look.Cream, Look.Black))
}
