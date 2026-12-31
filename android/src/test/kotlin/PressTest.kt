package app.bbmplay

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.semantics.*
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

/** A television where everything is pressed: on every page OK and the menu key on each thing there is, through every sheet that opens, and Back again. The remote must always be on something, and Back must lead to where one was. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad")
class PressTest {
    init { Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm; private val nav get() = app.nav; private val wrong = ArrayList<String>()
    private fun pass(ms: Long) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(25) }
    private fun snap(n: String) { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(System.getProperty("java.io.tmpdir"), "press-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    private fun key(k: Int) { rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k)) }; pass(400) }
    private fun ui(f: () -> Unit) { rule.runOnUiThread(f) }
    private val DOWN = KeyEvent.KEYCODE_DPAD_DOWN; private val UP = KeyEvent.KEYCODE_DPAD_UP; private val LEFT = KeyEvent.KEYCODE_DPAD_LEFT; private val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT; private val OK = KeyEvent.KEYCODE_DPAD_CENTER; private val BACK = KeyEvent.KEYCODE_BACK
    private fun node() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()
    private fun named(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: n.config.getOrNull(SemanticsActions.OnClick)?.label ?: "?${n.size}"
    private fun on() = node()?.let(::named) ?: "NOTHING"
    private fun at() = node()?.let { val b = it.boundsInRoot; "${named(it)}@${b.left.toInt()},${b.top.toInt()}" } ?: "NOTHING"
    private fun where() = when { nav.menu -> "sheet"; nav.spot -> "search"; nav.open -> "player/${nav.side.takeIf { it != "cover" }}"; else -> nav.current.page::class.simpleName + "#" + nav.stack.size + if (nav.railed) " rail" else if (nav.inBar) " bar" else "" }
    private fun note(s: String) { wrong += s; println("!! $s") }
    private val songs = (1..14).map { Track("id$it", "Song $it", listOf(Ref("Singer $it", "UC$it")), Ref("Album", "MPREb$it"), seconds = 200) }

    /** The world as it is before each press: what was pressed may have taken things away. */
    private fun fill() { ui { if (app.library.data.value.liked.size < 8) songs.take(8).forEach { t -> if (app.library.data.value.liked.none { it.id == t.id }) app.library.like(t) }; if (app.library.data.value.queuedSongs.size < 5) app.library.editQueued { songs.take(5) }
        while (app.library.data.value.playlists.size < 3) app.library.create("Mine ${app.library.data.value.playlists.size}", songs.take(7)); if (app.library.data.value.stations.isEmpty()) app.library.station(station(1)) } }
    private fun station(i: Int) = Track("https://radio.example/$i", "Station $i", listOf(Ref("Somewhere")), source = Source.Radio)
    private fun world() { org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java)); app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, updates = false) }; pass(1500)
        val market = "${app.platform.country}:${app.platform.language}"; val cards = (1..5).map { Tile(Card(Kind.Album, "album$it", "Album $it", "Album • Singer")) }; val lists = (1..4).map { Tile(Card(Kind.Playlist, "list$it", "List $it", "Playlist")) }
        val feed = Feed(listOf(Shelf("New", cards, More("more1")), Shelf("Songs", songs.take(6).map { Song(it) }), Shelf("Lists", lists), Shelf("Singers", (1..4).map { Tile(Card(Kind.Artist, "UC$it", "Singer $it", "Artist")) })), chips = listOf(Mood("Calm", 0, "c1", "x"), Mood("Loud", 0, "c2", "y")))
        for (k in listOf("home:$market:null", "home:$market:x", "home:$market:y", "explore:$market", "charts:$market", "list:more1:null", "list:b1:null", "list:b2:null")) hold(k, feed); hold("moods:$market", Feed(emptyList(), moods = listOf("Moods" to (1..2).map { Mood("Mood $it", 0xFF3366FF, "b$it", null) })))
        for (c in cards + lists) hold("open:${c.card.id}", Collection(c.card, songs.take(9), "What it is about. ".repeat(12), "9 songs", shelves = listOf(Shelf("More like it", cards)), by = Ref("Singer 1", "UC1")))
        for (i in 0..14) { hold("open:MPREb$i", Collection(Card(Kind.Album, "MPREb$i", "Album"), songs)); hold("artist:UC$i", Artist(Card(Kind.Artist, "UC$i", "Singer $i", "Artist"), "2 million", "About the singer. ".repeat(20), songs.take(5), More("songs"), listOf(Shelf("Albums", cards), Shelf("Fans might also like", (1..4).map { Tile(Card(Kind.Artist, "UC$it", "Singer $it", "Artist")) })))) }
        hold("radio:" + Radio.popularIn((app.library.data.value.settings.region ?: app.platform.country).uppercase()), Radio.Found((1..9).map { Station(station(it), 100L - it, "Somewhere", "English") }))
        ui { songs.forEach { app.library.played(it); repeat(3) { _ -> app.library.listened(it, 100) } }; (1..3).forEach { app.library.keep(Card(Kind.Album, "album$it", "Album $it", "Album")) }; app.library.keep(Card(Kind.Artist, "UC2", "Singer 2", "Artist")) }; fill(); ui { app.player.play(songs, 3) }; pass(1500) }

    /** The remote is put on the first thing of that kind that is in sight. */
    private fun touch(k: String, kind: (String) -> String): Boolean { val n = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().firstOrNull { kind(named(it)) == k && it.boundsInRoot.height > 30 && it.boundsInRoot.left > 200 && it.boundsInRoot.top < 860 || kind(named(it)) == k && (nav.open || nav.spot) } ?: return false; ui { n.config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke() }; pass(500); return kind(on()) == k }

    /** Everything in the sheet that is open: how it is named and how many steps down it lies. */
    private fun sheet(from: String): List<String> { val seen = ArrayList<String>(); seen += at(); var n = 0; var still = 0; while (n++ < 45 && still < 2) { val a = at(); key(DOWN); if (!nav.menu) { note("$from: Down leads out of the sheet from $a"); return seen }; if (node() == null) note("$from: nothing has the remote in the sheet"); if (at() == a) still++ else { still = 0; if (at() !in seen) seen += at() }
            var r = 0; var was = at(); val row = was; while (r++ < 6) { key(RIGHT); if (!nav.menu) { note("$from: Right leads out of the sheet"); return seen }; if (at() == was) break; was = at(); if (was !in seen) seen += was }; repeat(r - 1) { key(LEFT) }; if (at() != row && r > 1) println("   side $from: $row, back on ${at()}") }
        return seen.map { it.substringBefore('@') }.distinct() }
    private fun toItem(name: String): Boolean { if (on() == name) return true; repeat(45) { key(UP); if (on() == name) return true; val a = at(); if (a == at() && it > 25) return@repeat }; repeat(45) { if (on() == name) return true; key(DOWN); if (on() == name) return true; var r = 0; var was = at(); while (r++ < 5) { key(RIGHT); if (on() == name) return true; if (at() == was) break; was = at() }; repeat(r - 1) { key(LEFT) } }; return false }

    /** Back until one is where one was. */
    private fun home(start: String, spot: String, from: String, deep: Boolean) { var n = 0; val way = ArrayList<String>(); fun bare(s: String) = s.removeSuffix(" bar").removeSuffix(" rail")
        while (n++ < 7) { if (node() == null) { pass(900); if (node() == null) note("$from: nothing has the remote at ${where()}") }; if (bare(where()) == bare(start)) break; way += where() + ":" + on(); key(BACK); pass(1100) }
        // A page that was opened from the player or the search is one's own way out of it, and so are the keys that close something.
        if (bare(where()) != bare(start) && (way.any { "Page" in it || "Opened" in it } && start.startsWith("player") || "Hide the" in from || "Close the search" in from || "Stations" in from)) return
        if (bare(where()) != bare(start)) { note("$from: Back does not return to $start but to ${where()}, $way"); return }
        if (nav.railed) { note("$from: ends on the rail, $way"); key(RIGHT); pass(500) }; if (nav.inBar) { key(UP); pass(500); if (nav.inBar) note("$from: Up does not leave the bar") }
        if (at() != spot) { if (on() == spot.substringBefore('@')) println("   moved $from: $spot now ${at()}") else if (deep) println("   ELSEWHERE $from: from $spot to ${at()}, $way") else note("$from: was on $spot, now on ${at()}, $way") } }

    private fun press(name: String, k: Int, tag: String, deep: Boolean, again: () -> Boolean) { val start = where(); val spot = at(); val from = "$name / ${on()} / $tag"; key(k); pass(1300); if (node() == null) { pass(900); if (node() == null) note("$from: nothing has the remote after it, at ${where()}") }
        val now = where()
        if (now == start && at() == spot) { println("  $from: stays"); return }; println("  $from: ${now}, on ${on()}")
        if (nav.menu) { if (at() == spot) note("$from: the sheet does not take the remote"); val items = sheet(from); println("   sheet $items"); home(start, spot, from, false)
            if (deep) for (x in items) { if (x.startsWith("Song ") || x.startsWith("?")) continue; fill(); pass(300); if (at() != spot && !again()) { println("   cannot get back to $spot"); return }; key(k); pass(1300); if (!nav.menu) break; if (!toItem(x)) { println("   not found again: $x"); home(start, spot, from, true); continue }
                key(OK); pass(1300); val f = "$from > $x"; if (node() == null) { pass(900); if (node() == null) note("$f: nothing has the remote, at ${where()}") }; println("   > $x: ${where()} on ${on()}"); if (nav.menu) { val more = sheet(f); println("     sheet $more") }; home(start, spot, f, true) } }
        else home(start, spot, from, true) }

    private fun pages(): List<Pair<String, () -> Unit>> { fun p(n: String, x: Page): Pair<String, () -> Unit> { return Pair(n) { ui { nav.go(x) } } }
        val own = app.library.data.value.playlists.first().id; val market = Card(Kind.Album, "album1", "Album 1", "Album")
        return listOf("home" to { ui { nav.go(Page.Home) } }, p("explore", Page.Explore), p("library", Page.Mine), p("radio", Page.RadioPage), p("liked", Page.Mine2("liked")), p("queued", Page.Mine2("queued")), p("downloads", Page.Mine2("downloads")), p("device", Page.Mine2("own")), p("numbers", Page.Rotation), p("concerts", Page.ConcertsPage), p("playlist", Page.OwnList(own)), p("studio", Page.Studio), p("settings", Page.SettingsPage), p("about", Page.About), p("artist", Page.ArtistPage("UC1", "Singer 1")), p("album", Page.Opened(market)), p("listing", Page.Listing("New", More("more1"))), p("import", Page.ImportPage()), p("licences", Page.Licences),
            "player" to { ui { nav.show() } }, "words" to { ui { nav.show("lyrics") } }, "queue" to { ui { nav.show("queue") } }, "answers" to { hold("search:0:song", Results(null, songs.map { Song(it) })); ui { nav.ask = "song"; nav.spot = true } }, "receiver" to { ui { app.player.play((1..5).map(::station), 1, "Radio") }; pass(900); ui { nav.show() } }) }

    @Test fun everythingIsPressed() { Assume.assumeTrue(app.platform.form == Form.Tv); world(); val ask = System.getenv("PRESS"); if (ask == null) for (k in listOf("http", "https")) { /* Without a network, so that every run meets the same pages. */ System.setProperty("$k.proxyHost", "127.0.0.1"); System.setProperty("$k.proxyPort", "9") }; /* All of it takes a quarter of an hour: PRESS=all, or the names of some pages. */ val want = (ask ?: "liked,concerts,listing,player,answers,receiver").split(','); val deep = ask != null
        for ((name, go) in pages().filter { want == listOf("all") || it.first in want }) { println("=== $name"); fun fresh() { ui { nav.fresh() }; pass(900); fill(); go(); pass(2300) }; fresh(); println("opens on ${at()}"); snap(name); val done = HashSet<String>(); val start = where(); var row = 0; var stuck = 0
            fun kind(s: String) = s.replace(Regex("\\d+"), "#")
            while (row < 45 && stuck < 1 && !nav.inBar) { // One row after the other, and along each.
                var col = 0; while (col < 9 && !nav.inBar) { val here = at(); val k = kind(on()); if (done.add(k)) { fun again(): Boolean { fresh(); repeat(row + 3) { if (touch(k, ::kind)) return true; key(DOWN) }; return touch(k, ::kind) }
                        println(" row $row,$col $here"); fill(); press(name, OK, "OK", deep, ::again); if (kind(on()) != k || where() != start) { if (!again()) { println("   lost the way to $here, on ${at()}"); fresh(); break } }
                        if (!name.startsWith("settings")) { press(name, KeyEvent.KEYCODE_MENU, "menu key", deep && kind(on()).let { it.startsWith("Song") || it.startsWith("Album") || it.startsWith("Mine") }, ::again); if (kind(on()) != k || where() != start) again() } }
                    val a = at(); key(RIGHT); if (at() == a || where() != start) break; col++ }
                if (where() != start) { if (nav.inBar) key(UP) else fresh() }; repeat(col) { if (!nav.railed) key(LEFT) }; if (nav.railed) { key(RIGHT); pass(400) }
                val a = at(); key(DOWN); row++; if (at() == a || nav.inBar || where() != start) stuck++ } }
        println("PRESSED ${wrong.size}\n" + wrong.joinToString("\n")); assertTrue(wrong.joinToString("\n"), wrong.isEmpty()) }
}
