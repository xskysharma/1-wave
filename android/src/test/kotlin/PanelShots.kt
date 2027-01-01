package app.bbmplay

import android.graphics.Bitmap
import android.view.PixelCopy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import app.bbmplay.data.Collection as Album
import app.bbmplay.data.*
import app.bbmplay.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.roundToInt

/** The player's panel, the double tap, the fonts and the numbers, touched as by a hand. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class PanelShots {
    init { System.setProperty("robolectric.pixelCopyRenderMode", "hardware"); Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm
    private fun pass(ms: Long) { rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(40) }
    /** As Android's own renderer draws it, with the live blur and the lens of the glass. */
    private fun snap(n: String) { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); var got = -1; PixelCopy.request(rule.activity.window, b, { got = it }, android.os.Handler(android.os.Looper.getMainLooper())); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals(PixelCopy.SUCCESS, got); File(System.getProperty("java.io.tmpdir"), "bbm-android-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    /** A made-up cover with hard edges and bright colours, so that glass has something to show. */
    private val cover by lazy { val b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(1); c.drawColor(0xFFE8562A.toInt()); p.color = 0xFFF9C846.toInt(); c.drawCircle(420f, 190f, 130f, p); p.color = 0xFF1C6E8C.toInt(); c.drawRect(0f, 380f, 600f, 600f, p); p.color = 0xFF12355B.toInt(); c.drawCircle(170f, 420f, 150f, p); File(rule.activity.cacheDir, "cover.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }.let { "file://" + it.path } }
    private fun ui(f: () -> Unit) { rule.runOnUiThread(f); pass(700) }
    /** Covers that can be told apart. */
    private fun sleeve(i: Int): String { val b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(1)
        fun hue(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((h + 360f) % 360f, s, v))
        val h = i * 83f
        p.shader = android.graphics.LinearGradient(0f, 0f, 400f, 400f, hue(h, 0.75f, 0.85f), hue(h + 50, 0.85f, 0.35f), android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 400f, 400f, p); p.shader = null
        p.color = hue(h + 170, 0.35f, 1f); when (i % 3) { 0 -> c.drawCircle(270f, 140f, 80f, p); 1 -> { p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 14f; for (r in 1..4) c.drawCircle(200f, 400f, r * 75f, p) }; else -> for (x in 0..6) c.drawRoundRect(40f + x * 48, 330f - 60 - (x * 97 + i * 40) % 170, 66f + x * 48, 330f, 13f, 13f, p) }
        return File(rule.activity.cacheDir, "sleeve$i.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.let { "file://" + it.path } }
    private fun song(i: Int, title: String = "Song $i") = Track("local$i-long", title, listOf(Ref("Ammy Virk", "UC$i")), art = cover, seconds = 244)
    private fun ready() { Assume.assumeTrue(app.platform.form == Form.Phone); org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        app.library.settings { it.copy(glass = false, navigationGlass = true, welcomed = true, look = Look.Dark, motion = false) }; pass(1200) }

    @Test fun thePlayersPanel() { ready()
        ui { app.player.play(listOf(song(1, "Qismat"), song(2)), 0, "Road trip"); app.nav.open = true }; pass(1200); snap("now")
        rule.onNodeWithContentDescription("Volume and controls").performClick(); pass(900); snap("controls")
        fun volume() = (app.library.data.value.settings.volume * 100).roundToInt()
        rule.onNodeWithText("Night").performClick(); pass(300); assertEquals(5, volume()); rule.onNodeWithContentDescription("Volume up one percent").performClick(); pass(300); assertEquals(6, volume())
        rule.onNodeWithText("Mute").performClick(); pass(300); assertEquals(0, volume()); rule.onNodeWithText("Unmute").performClick(); pass(300); assertEquals(6, volume())
        rule.onNodeWithContentDescription("1-wave volume").performTouchInput { swipe(Offset(width * 0.1f, centerY), Offset(width * 0.6f, centerY), 200) }; pass(300); assertEquals(60f, volume().toFloat(), 3f)
        assertTrue(rule.onAllNodesWithText("Reset").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("1.5×").performClick(); pass(500); assertEquals(1.5f, app.library.data.value.sound.speed); snap("controls-fast")
        rule.onNodeWithText("Reset").performClick(); pass(500); assertEquals(1f, app.library.data.value.sound.speed)
        app.library.sound { it.copy(speed = 1.25f) }; rule.onNodeWithContentDescription("Close").performClick(); pass(900); snap("now-fast")
        rule.onNodeWithText("1.25×, reset").performClick(); pass(500); assertEquals(1f, app.library.data.value.sound.speed) }

    /** The raised keys on the player, on Home and in a list, in every theme and with bright and deep accents. */
    @Test fun raisedKeys() { ready(); val l = (1..9).map { song(it, listOf("Qismat", "Noon Glow", "Stunt Vibe", "Strange Clouds", "Natural Heart", "Metal At Midnight", "Slow Rain", "City Lights", "Paper Boats")[it - 1]).copy(art = sleeve(it)) }.toMutableList()
        // The one that plays is a real, silent file, so that the line moves.
        val f = File(rule.activity.cacheDir, "raised.wav"); val n = 244 * 16000; f.writeBytes(java.nio.ByteBuffer.allocate(44 + n).order(java.nio.ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n).array()); l[3] = l[3].copy(id = f.path, source = Source.File)
        ui { l.reversed().forEach { app.library.like(it) }; app.player.play(l, 3, "Road trip"); app.player.seek(84_000) }; pass(1200)
        val album = Card(Kind.Album, "raised-album", "Paper Boats", "Ammy Virk", sleeve(4)); hold("open:raised-album", Album(album, l, null))
        val market = "${app.platform.country}:${app.platform.language}"; hold("home:$market:null", Feed(listOf(Shelf("New albums", (1..5).map { Tile(Card(Kind.Album, "new$it", l[9 - it].title, "Ammy Virk", sleeve(it + 4))) }))))
        for ((look, accent) in listOf(Look.Black to null, Look.Dark to 0xFF2B47D9L, Look.Light to null, Look.Cream to 0xFFE5A912L, Look.Mist to 0xFFD0328CL)) { app.library.settings { it.copy(look = look, accent = accent) }; ui { app.player.play(l, 3, "Road trip"); app.player.seek(84_000) }; pass(300); ui { app.player.toggle() }; pass(100)
            ui { app.nav.open = false; app.nav.go(Page.Home) }; pass(900); snap("raised-$look-home"); ui { app.nav.go(Page.Mine2("liked")) }; pass(900); snap("raised-$look-list"); ui { app.nav.open = true; app.nav.side = "cover" }; pass(1200); snap("raised-$look-player"); ui { app.nav.open = false; app.nav.go(Page.Opened(album)) }; pass(1200); snap("raised-$look-album"); ui { app.nav.back() } }
        app.library.settings { it.copy(look = Look.Black, accent = null) }; ui { app.nav.open = false; app.nav.go(Page.Home) }; repeat(6) { pass(900); Thread.sleep(150) }; snap("raised-again-home")
        ui { app.nav.open = false }; pass(900); app.nav.go(Page.Mine2("liked")); pass(900); val before = app.player.queue.value.current?.id; rule.onAllNodesWithText("Stunt Vibe", useUnmergedTree = true).onFirst().performClick(); pass(700); assertNotEquals(before, app.player.queue.value.current?.id); assertEquals(song(3).id, app.player.queue.value.current?.id) }

    /** Every other page in the raised look: nothing may look left over. */
    @Test fun raisedPages() { ready(); val l = (1..9).map { song(it, "Song of rain $it").copy(art = sleeve(it)) }; val market = "${app.platform.country}:${app.platform.language}"
        val cards = (1..9).map { Tile(Card(Kind.Album, "album$it", "Album $it", "Ammy Virk", sleeve(it))) }; val feed = Feed(listOf(Shelf("New albums", cards), Shelf("Songs", l.map { Song(it) })))
        hold("explore:$market", feed); hold("charts:$market", feed); hold("moods:$market", Feed(emptyList(), moods = listOf("Moods" to (1..6).map { Mood("Mood $it", 0xFF3366FF, "b$it", null) })))
        hold("artist:UCx", Artist(Card(Kind.Artist, "UCx", "Ammy Virk", "Artist", sleeve(3)), "2 million", "About the singer", l.take(5), null, listOf(Shelf("Albums", cards))))
        hold("radio:" + Radio.popularIn((app.library.data.value.settings.region ?: app.platform.country).uppercase()), Radio.Found((1..12).map { Station(Track("https://radio.example/$it", "Station $it", listOf(Ref("Mumbai")), source = Source.Radio), 100L - it, "Mumbai", "Hindi") }))
        ui { l.forEach { app.library.like(it) }; app.library.create("Evening drive", l); app.library.create("Gym", l.take(4)); app.library.editQueued { l.take(4) }; app.player.play(l, 3, "Road trip") }; pass(1200); val own = app.library.data.value.playlists.first().id
        for (look in listOf(Look.Black, Look.Light)) { app.library.settings { it.copy(look = look) }
            fun page(name: String, p: Page, part: String = "") { ui { app.nav.open = false; app.nav.go(Page.Home) }; pass(300); ui { app.nav.part = part; app.nav.go(p) }; pass(1600); snap("page-$look-$name") }
            page("explore", Page.Explore); page("library", Page.Mine); page("radio", Page.RadioPage); page("queued", Page.Mine2("queued")); page("playlist", Page.OwnList(own)); page("artist", Page.ArtistPage("UCx", "Ammy Virk")); page("settings", Page.SettingsPage); page("sound", Page.SettingsPage, "Sound"); page("music", Page.SettingsPage, "Music"); page("studio", Page.Studio); page("downloads", Page.Mine2("downloads")); page("about", Page.About)
            ui { app.nav.go(Page.Mine2("liked")) }; pass(900); rule.onNodeWithContentDescription("More for Song of rain 2").performClick(); pass(1200); snap("page-$look-menu"); ui { app.nav.back() }; pass(600)
            ui { app.nav.open = true; app.nav.side = "queue" }; pass(1200); snap("page-$look-upnext"); ui { app.nav.side = "cover" }; pass(500); rule.onNodeWithContentDescription("Volume and controls").performClick(); pass(1200); snap("page-$look-controls"); ui { app.nav.back(); app.nav.open = false }; pass(600) } }

    /** A cover that fills the head of the player, as bright as a cover can be: the words on it and the name below it stay readable in every theme. */
    @Test fun fullCover() { ready(); fun whole(n: String) = android.graphics.BitmapFactory.decodeFile(File(System.getProperty("java.io.tmpdir"), "bbm-android-$n.png").path)
        val b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888); b.eraseColor(-1); val white = File(rule.activity.cacheDir, "white.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.let { "file://" + it.path }
        for (look in Look.entries) { app.library.settings { it.copy(look = look) }
            for ((n, art) in listOf("white" to white, "sleeve" to sleeve(3), "cover" to cover)) { if (n != "white" && look != Look.Black && look != Look.Light) continue
                ui { app.player.play(listOf(song(1, "Paper Boats").copy(id = "local-$look-$n", art = art), song(2)), 0, "Road trip"); app.nav.open = true; app.nav.side = "cover" }; pass(1200); snap("full-$look-$n")
                val m = whole("full-$look-$n"); val top = android.graphics.Color.luminance(m.getPixel(m.width / 2, m.height / 5)); if (n == "white") assertTrue("$look: the picture is not there", top > 0.5f)
                for (w in listOf("Playing from", "Road trip", "Paper Boats")) { val r = rule.onAllNodesWithText(w, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.last { it.top > 0 }
                    // The ground right beside the word, on the line of the word.
                    val x = if (w == "Paper Boats") r.left.toInt() - 8 else r.left.toInt() - 12; val l = (r.top.toInt()..r.bottom.toInt()).maxOf { y -> android.graphics.Color.luminance(m.getPixel(x, y)) }; assertTrue("$look, $n: white on $l behind $w", 1.05f / (l + 0.05f) >= 4.5f) } } }
        rule.onNodeWithContentDescription("Close the player").assertIsDisplayed() }

    @Test fun tapsOnTheCover() { ready()
        ui { app.player.play(listOf(song(1), song(2)), 0); app.nav.open = true }; pass(1000)
        val cover = rule.onNodeWithContentDescription("Show lyrics"); val shown = { s: String -> rule.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        fun taps(n: Int, x: Float) { cover.performTouchInput { repeat(n) { if (it > 0) advanceEventTime(110); down(Offset(width * x, centerY)); advanceEventTime(30); up() } }; pass(260) }
        taps(2, 0.8f); assertTrue(shown("10 seconds")); assertNotEquals("lyrics", app.nav.side); pass(1500)
        taps(4, 0.8f); assertTrue(shown("30 seconds")); snap("skip"); pass(1500)
        taps(3, 0.2f); assertTrue(shown("20 seconds")); snap("skip-back"); assertNotEquals("lyrics", app.nav.side); pass(1500)
        // One touch still opens the words, and a sweep still leads there.
        taps(1, 0.5f); pass(900); assertEquals("lyrics", app.nav.side); ui { app.nav.side = "cover" }; pass(500)
        cover.performTouchInput { swipe(Offset(width * 0.8f, centerY), Offset(width * 0.1f, centerY), 200) }; pass(700); assertEquals("lyrics", app.nav.side) }

    @Test fun numbersAndSweeps() { ready(); val songs = (1..14).map { song(it) }
        ui { songs.forEachIndexed { i, t -> repeat(1 + i % 4) { app.library.listened(t, 200 + 20 * i) } }
            // As if it had been going on for a year.
            val f = Library::class.java.getDeclaredField("_history").apply { isAccessible = true }; @Suppress("UNCHECKED_CAST") val h = f.get(app.library) as kotlinx.coroutines.flow.MutableStateFlow<List<Play>>; val now = System.currentTimeMillis()
            h.value = (0..400).map { k -> val back = if (k < 60) k * 11L else if (k < 160) k * 6L else k * 21L; Play(now - back * 3_600_000L, 90 + k * 37 % 200, songs[k % 14].id, songs[k % 14].title, "Singer ${k % 9}") }; app.nav.go(Page.Rotation) }; pass(1200); snap("numbers")
        fun at(name: String) = rule.onNodeWithContentDescription(name).assertIsSelected()
        fun sweep(left: Boolean) { rule.onRoot().performTouchInput { val a = Offset(width * 0.75f, height * 0.5f); val b = Offset(width * 0.2f, height * 0.5f); if (left) swipe(a, b, 220) else swipe(b, a, 220) }; pass(1200) }
        at("Month"); sweep(true); at("Year"); snap("numbers-year"); sweep(true); at("All time"); sweep(true); assertEquals("behind the last one lies the next section", Page.Explore, app.nav.current.page); sweep(false); at("All time"); sweep(false); sweep(false); sweep(false); at("Week"); snap("numbers-week")
        ui { app.library.settings { it.copy(look = Look.Light) } }; snap("numbers-light"); sweep(false); assertNotEquals(Page.Rotation, app.nav.current.page) }

    @Test fun everyFont() { ready()
        ui { app.library.like(song(1, "ਕਿਸਮਤ Qismat")); app.library.like(song(2, "किस्मत बदल दी")); app.library.like(song(3, "قسمت")); app.library.like(song(4, "The Quick Brown Fox")); app.nav.part = "Look"; app.nav.go(Page.SettingsPage) }; pass(900)
        val seen = HashSet<Int>()
        for (f in AppFont.entries) { app.library.settings { it.copy(appFont = f) }; ui { app.nav.go(Page.Mine2("liked")) }; pass(600); snap("font-${f.name}")
            val b = android.graphics.BitmapFactory.decodeFile(File(System.getProperty("java.io.tmpdir"), "bbm-android-font-${f.name}.png").path); val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); assertTrue("${f.name} looks like another font", seen.add(px.contentHashCode())) }
        ui { app.library.settings { it.copy(appFont = AppFont.Jakarta) }; app.nav.part = "Look"; app.nav.go(Page.SettingsPage) }; pass(900); rule.mainClock.autoAdvance = true; rule.onNodeWithText("JetBrains Mono").performScrollTo(); /* Clear of the bar at the foot. */ rule.mainClock.autoAdvance = false; pass(500); snap("fonts"); rule.onNodeWithText("Poppins").performClick(); pass(400); assertEquals(AppFont.Poppins, app.library.data.value.settings.appFont) }

    private fun sizes(n: String) { ready(); app.library.settings { it.copy(appFont = AppFont.Poppins) }; app.library.sound { it.copy(speed = 1.25f) }
        ui { app.player.play(listOf(song(1, "Qismat"), song(2)), 0, "A playlist with quite a long name for this place"); app.nav.open = true }; pass(1000); snap("now-$n")
        rule.onAllNodesWithContentDescription("Volume and controls").onFirst().let { x -> if (x.fetchSemanticsNodeOrNull() != null) x.performClick() }; pass(900); snap("controls-$n"); rule.onNodeWithText("Volume").assertIsDisplayed()
        rule.onNodeWithText("Reset").performScrollTo().assertIsDisplayed()
        ui { app.library.settings { it.copy(look = Look.Light) }; rule.activity.onBackPressedDispatcher.onBackPressed(); app.nav.open = false; app.nav.go(Page.Rotation) }; snap("numbers-$n"); app.library.sound { it.copy(speed = 1f) } }
    private fun SemanticsNodeInteraction.fetchSemanticsNodeOrNull() = runCatching { fetchSemanticsNode() }.getOrNull()
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun aSmallPhone() = sizes("small")
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.3f) fun largeLetters() = sizes("large")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi") fun aTablet() = sizes("tablet")

    /** Every key of the player lies in the lower part, whole, large enough and clear of the others, on phones of every shape. */
    private fun shape(n: String, fold: Fold? = null, from: Float = 0.5f, panels: Boolean = true, low: Boolean = false, cover: Boolean = low) { ready(); val dm = rule.activity.resources.displayMetrics
        ui { app.library.like(song(3)); app.fold = fold?.let { Fold(it.level, (it.from * dm.density).toInt(), (it.to * dm.density).toInt()) }; app.player.play((1..12).map { song(it, if (it == 1) "Qismat" else "Song $it") }, 0, "Road trip"); app.nav.open = true; app.nav.side = "cover" }; pass(1200)
        fun check(where: String) { snap("$n-$where"); val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
            // Where a list needs the height, the outer screen keeps what one does with the song on the player's own face.
            val acts = if (rule.onAllNodesWithContentDescription("Volume and controls").fetchSemanticsNodes().isEmpty()) { assertTrue("$n $where: the acts are gone", cover && where != "cover"); emptyList() } else listOf(listOf("Like"), listOf("Volume and controls"), listOf("More"))
            val keys = (acts + listOf(listOf("Home"), listOf("Player"), listOf("Previous"), listOf("Play", "Pause"), listOf("Next"), listOf("Lyrics"), listOf("Up next"))).map { names ->
                val b = names.flatMap { x -> rule.onAllNodesWithContentDescription(x).fetchSemanticsNodes() }.map { it.boundsInRoot }.filter { it.top > root.height * if (low && names[0] in listOf("Previous", "Play", "Next") && where != "cover") 0f else from }.lastOrNull()
                assertNotNull("$n $where: ${names[0]} is not at the foot", b); assertTrue("$n $where: ${names[0]} $b is cut off", b!!.left >= 0 && b.right <= root.right && b.bottom <= root.bottom && minOf(b.height, b.width) >= 37 * dm.density); names[0] to b }
            for ((i, a) in keys.withIndex()) for (b in keys.drop(i + 1)) assertTrue("$n $where: ${a.first} lies over ${b.first}", a.second.intersect(b.second).let { it.width < 2 || it.height < 2 }) }
        rule.onNodeWithContentDescription("Close the player").assertIsDisplayed(); check("cover"); if (panels) for (x in listOf("lyrics", "queue")) { ui { app.nav.side = x }; pass(500); check(x) }; ui { app.fold = null; app.nav.side = "cover" } }
    /** The glass bar leads home, and the music goes on. */
    @Test fun homeFromThePlayer() { ready(); ui { app.nav.go(Page.Mine2("liked")); app.player.play(listOf(song(1), song(2)), 0); app.nav.open = true }; pass(1000)
        rule.onAllNodesWithContentDescription("Home").onLast().performClick(); pass(900)
        assertFalse(app.nav.open); assertEquals(Page.Home, app.nav.current.page); assertEquals("local1-long", app.player.queue.value.current?.id)
        ui { app.nav.go(Page.Mine2("liked")); app.nav.open = true }; pass(900); rule.onNodeWithContentDescription("Close the player").performTouchInput { swipeDown(centerY, centerY + 200f) }; pass(900); assertFalse(app.nav.open); assertEquals(Page.Mine2("liked"), app.nav.current.page) }
    @Test fun anOrdinaryPhone() = shape("phone", from = 0.6f)
    @Test @Config(qualifiers = "w360dp-h374dp-xhdpi") fun flipOutside() = shape("flip-out", from = 0.32f, cover = true)
    @Test @Config(qualifiers = "w412dp-h300dp-land-xhdpi") fun flipOutsideWide() = shape("flip-wide", from = 0.3f, low = true)
    @Test @Config(qualifiers = "w411dp-h960dp-xhdpi") fun flipStanding() = shape("flip-half", Fold(true, 470, 490))
    @Test @Config(qualifiers = "w440dp-h610dp-xhdpi") fun passport() = shape("passport", from = 0.55f)
    @Test @Config(qualifiers = "w480dp-h540dp-xhdpi") fun passportShort() = shape("passport-short")
    @Test @Config(qualifiers = "w750dp-h830dp-hdpi") fun foldOpen() = shape("fold-open", from = 0.6f)
    @Test @Config(qualifiers = "w750dp-h830dp-hdpi") fun foldLikeABook() = shape("fold-book", Fold(false, 367, 383), 0.6f)
    @Test @Config(qualifiers = "w830dp-h750dp-land-hdpi") fun foldStanding() = shape("fold-half", Fold(true, 367, 383))
    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") fun onItsSide() = shape("side", from = 0.45f)
}
