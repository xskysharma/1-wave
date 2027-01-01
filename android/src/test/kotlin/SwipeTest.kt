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

/** A phone without keys at its foot: a swipe from the edge is Back, one across the page leads to the next section, whatever lies under the finger. */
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

    /** Covers, singers, songs, moods: wherever the hand begins, the section turns, and both ways. */
    @Test fun aSwipeAnywhereTurnsTheSection() { ready(); filled(); ui { app.player.pause() }
        fun there(x: String) = rule.onAllNodes(hasText(x), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        for (x in listOf("Liked", "Podcasts", "Your playlists", "Evening drive", "Your artists", "Singer 1", "New releases", "Release 1", "Recently played", "Song 3")) {
            // The bars at the foot are no part of the page.
            repeat(8) { if (!there(x) || at(x) > high() * 0.72f) { rule.onRoot().performTouchInput { swipe(Offset(width * 0.03f, height * 0.6f), Offset(width * 0.03f, height * 0.45f), 400) }; pass(700) } }
            across(x, true); assertEquals("from $x", Page.Explore, app.nav.current.page); across("Release 1", false); assertEquals("back over the large cards", Page.Home, app.nav.current.page) }
        across("Song 3", false); assertEquals("nothing lies before Home", Page.Home, app.nav.current.page)
        ui { app.nav.go(Page.Explore) }; across("Explore", true); assertEquals(Page.Mine, app.nav.current.page) }

    /** An open foldable: the same rows, more of each, and nothing in them takes the swipe. */
    @Test @Config(qualifiers = "w740dp-h840dp-xhdpi") fun aSwipeTurnsTheSectionOnAFoldToo() { ready(); filled(); ui { app.player.pause() }
        for (x in listOf("Your playlists", "Evening drive", "Singer 1")) { repeat(8) { if (rule.onAllNodes(hasText(x), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() || at(x) > high() * 0.72f) { rule.onRoot().performTouchInput { swipe(Offset(width * 0.02f, height * 0.6f), Offset(width * 0.02f, height * 0.45f), 400) }; pass(700) } }
            across(x, true); assertEquals("from $x", Page.Explore, app.nav.current.page); across("Release 1", false); assertEquals(Page.Home, app.nav.current.page) } }

    /** Home is short at first; an arrow opens a row where it stands, and the key at the end brings the whole feed. */
    @Test fun theRestOfHomeWaitsForATouch() { ready(); filled(); fun there(x: String) = rule.onAllNodes(hasText(x), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        fun down() { rule.onRoot().performTouchInput { swipe(Offset(width * 0.03f, height * 0.65f), Offset(width * 0.03f, height * 0.25f), 500) }; pass(900) }
        fun find(x: String) { repeat(12) { if (!there(x) || at(x) > high() * 0.72f) down() }; assertTrue(x, there(x)) }
        rule.onNodeWithText("More", useUnmergedTree = true).performClick(); pass(900); assertTrue("every mood is in the sheet", there("Sleep")); back()
        find("Your artists"); assertFalse(there("Singer 5")); rule.onNodeWithContentDescription("Show all and edit, Your artists").performClick(); pass(900); assertTrue(there("Singer 5")); assertTrue(there("Edit artists")); rule.onNodeWithContentDescription("Show less, Your artists").performClick(); pass(900); assertFalse(there("Singer 5"))
        find("Show more"); val end = at("Show more"); fun below() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading), useUnmergedTree = true).fetchSemanticsNodes().count { it.boundsInRoot.bottom > end - 60f }
        assertEquals("the page ends here", 0, below()); rule.onNodeWithText("Show more", useUnmergedTree = true).performClick(); pass(900); assertFalse(there("Show more")); assertTrue("and now goes on", below() > 0) }

    /** One's own lists take the place of the first covers; an arrow leads to all of them, and nothing lies on the pictures. */
    @Test fun ownListsLeadTheRows() { ready(); fun there(x: String) = rule.onAllNodes(hasText(x), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue(there("Mixed for you")); assertFalse(there("Your playlists")); assertFalse("no key on a picture", rule.onAllNodesWithContentDescription("Play 90s Bollywood Dance").fetchSemanticsNodes().isNotEmpty())
        ui { app.library.create("Evening drive", songs(5)) }; assertTrue(there("Your playlists")); assertTrue(there("Evening drive"))
        rule.onNodeWithContentDescription("See all, Your playlists").performClick(); pass(900); assertEquals(Page.Mine, app.nav.current.page); back(); assertEquals(Page.Home, app.nav.current.page)
        rule.onNodeWithText("Evening drive", useUnmergedTree = true).performClick(); pass(900); assertTrue(app.nav.current.page is Page.OwnList) }

    private fun high() = rule.onRoot().fetchSemanticsNode().boundsInRoot.height
    /** Someone who has used the app for a while. */
    private fun filled() {
        ui { songs(8).reversed().forEach { app.library.like(it) }; songs(7).reversed().forEach { app.library.played(it) }; app.library.editQueued { songs(5).drop(1) }; listOf("Evening drive", "Gym", "Rain").forEachIndexed { i, n -> app.library.create(n, songs(8).drop(i * 2).take(if (i == 0) 5 else 1)) }; app.library.settings { it.copy(favouriteArtists = (1..5).map { i -> Card(Kind.Artist, "UCa$i", "Singer $i", art = sleeve(i + 3)) }) }; app.player.play(listOf(Track("https://radio.example/a", "kishorekumarradio", listOf(Ref("India • Hindi")), art = sleeve(3), source = Source.Radio))) }; ui { app.player.pause() } }

    private fun pictures(n: String, looks: List<Look>) { ready()
        filled()
        for (l in looks) { app.library.settings { it.copy(look = l) }; repeat(4) { pass(900); Thread.sleep(120) }; snap("space-$n-$l"); rule.onRoot().performTouchInput { swipe(Offset(width * 0.03f, height * 0.75f), Offset(width * 0.03f, height * 0.12f), 900) }; repeat(3) { pass(900); Thread.sleep(80) }; snap("space-$n-$l-below"); rule.onRoot().performTouchInput { swipe(Offset(width * 0.03f, height * 0.75f), Offset(width * 0.03f, height * 0.12f), 900) }; repeat(3) { pass(900); Thread.sleep(80) }; snap("space-$n-$l-end"); ui { app.nav.go(Page.Explore) }; repeat(3) { pass(900); Thread.sleep(80) }; snap("space-$n-$l-explore"); ui { app.nav.go(Page.Home) } } }
    @Test fun homeInEveryTheme() = pictures("phone", Look.entries.filter { it != Look.System })
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun homeSmall() = pictures("small", listOf(Look.Cream))
    @Test @Config(qualifiers = "w380dp-h420dp-xhdpi") fun homeFlip() = pictures("flip", listOf(Look.Cream))
    @Test @Config(qualifiers = "w740dp-h840dp-xhdpi") fun homeFold() = pictures("fold", listOf(Look.Cream, Look.Black))
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun homeSideways() = pictures("side", listOf(Look.Cream))

    /** Everything there is to see on a page: a station register, an artist, a shelf and songs on the device. */
    private fun pages(): List<Pair<String, Page>> { filled(); ui { app.player.pause() }; val country = app.platform.country
        hold("radio:" + Radio.popularIn(country), Radio.Found((1..9).map { Station(Track("https://radio.example/$it", "Station $it", listOf(Ref("India • Hindi")), art = sleeve(it), source = Source.Radio), plays = 900L - it, place = "India", language = "Hindi") }))
        val covers = (1..7).map { Tile(Card(Kind.Album, "al$it", "Album $it", "Album • Ammy Virk • 2026", sleeve(it))) }; hold("list:shelves:null", Feed(listOf(Shelf("First", covers), Shelf("Second", covers.reversed()), Shelf("Songs", songs(9).map { Song(it) }))))
        songs(6).forEachIndexed { i, t -> app.library.downloaded(Downloaded(t, "/nowhere/${t.title}.opus", 4_000_000, "Opus", 160, 1000L + i)) }
        return listOf("Radio" to Page.RadioPage, "Liked" to Page.Mine2("liked"), "Queued" to Page.Mine2("queued"), "Downloads" to Page.Mine2("downloads"), "Device" to Page.Mine2("own"), "Shelves" to Page.Listing("Shelves", More("shelves")), "Playlist" to Page.OwnList(app.library.data.value.playlists.first { it.name == "Evening drive" }.id), "FLAC" to Page.ConcertsPage, "Settings" to Page.SettingsPage) }
    /** In every section and on every height of it: to the left leads on, to the right leads back. */
    @Test fun aSwipeWorksInEverySection() { ready(); val wrong = mutableListOf<String>()
        for ((n, page) in pages()) for (down in 0..1) for (y in listOf(.16f, .26f, .36f, .46f, .56f, .66f, .74f)) for (left in listOf(true, false)) { ui { app.nav.fresh(); app.nav.go(page) }; pass(500)
            if (down == 1) { rule.onRoot().performTouchInput { swipe(Offset(width * 0.03f, height * 0.7f), Offset(width * 0.03f, height * 0.2f), 500) }; pass(700) }
            across(high() * y, left); val now = app.nav.current.page; if (now != if (left) Page.Explore else Page.Home) wrong += "$n at $y, down $down, left $left: $now" }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty()) }
    /** The Library turns its three parts first, and behind them lies the search. */
    @Test fun theLibraryTurnsItsPartsToo() { ready(); pages(); for (y in listOf(.12f, .3f, .4f, .5f, .6f, .72f)) { ui { app.nav.fresh(); app.nav.go(Page.Mine) }; pass(500)
            repeat(2) { across(high() * y, true); assertEquals("part ${it + 2} at $y", Page.Mine, app.nav.current.page); assertFalse("part ${it + 2} at $y", app.nav.spot) }; across(high() * y, true); assertTrue("search at $y", app.nav.spot); ui { app.nav.spot = false }; repeat(3) { across(high() * y, false) }; assertEquals("back at $y", Page.Explore, app.nav.current.page) } }
    /** The page one left by a swipe waits as it was. */
    @Test fun anOpenedPageWaitsWhereItWasLeft() { ready(); ui { app.nav.go(Page.Mine2("liked")) }; across(high() * .5f, true); assertEquals(Page.Explore, app.nav.current.page); across("Explore", false); assertEquals(Page.Mine2("liked"), app.nav.current.page); across(high() * .5f, false); assertEquals(Page.Home, app.nav.current.page) }
    private fun everywhere(n: String, looks: List<Look>) { ready(); val l = pages(); for (k in looks) { ui { app.library.settings { it.copy(look = k) } }; for ((name, page) in l + listOf("Studio" to Page.Studio, "Library" to Page.Mine)) { ui { app.nav.fresh(); app.nav.go(page) }; repeat(3) { pass(700); Thread.sleep(60) }; if (page == Page.Studio) { rule.onAllNodesWithText("Equaliser", useUnmergedTree = true).onFirst().performClick(); pass(900) }; snap("sections-$n-$k-$name") } } }
    @Test fun sectionsInCreamAndBlack() = everywhere("phone", listOf(Look.Cream, Look.Black))
}
