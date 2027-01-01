package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assume
import org.junit.Test
import java.io.File

/** Every page on every kind of screen and in every theme, with made-up music. SHOTS=folder keeps the pictures, COVERS=folder has the covers, SHOT=start,start picks some. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class EveryScreen {
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private fun art(i: Int) = covers.getOrNull(i % maxOf(1, covers.size))
    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "Slow Garden", "Amber Road", "Night Market", "Glass Hills", "Far Coast", "Velvet Hour", "Blue Static", "Open Window", "Little Suns")
    private val stars = listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June", "Ode", "Tall Pines", "Rukh", "Sol")
    private fun song(i: Int) = Track("https://example.org/$i.opus", names[i % 12] + if (i > 11) " ${i / 12 + 1}" else "", listOf(Ref(stars[i % 4], "UC$i")), Ref("First Light"), art(i), 190 + i * 3, source = Source.Archive)
    private fun card(i: Int, k: Kind) = Card(k, "$k-$i", if (k == Kind.Artist) stars[i % 8] else names[(i + 3) % 12], if (k == Kind.Artist) "" else "Album • ${stars[i % 3]}", art(i + 3))
    private val tall = System.getenv("TALL")?.toFloat() ?: 1f
    private class Size(val name: String, val form: Form, val w: Int, val h: Int, /** SHARP=2 draws for people to look at. */ val den: Float = System.getenv("SHARP")?.toFloat() ?: 1f)
    private val sizes = listOf(Size("phone", Form.Phone, 412, 915), Size("flip", Form.Phone, 360, 374), Size("fold", Form.Phone, 750, 830), Size("passport", Form.Phone, 440, 610), Size("side", Form.Phone, 915, 412), Size("tv", Form.Tv, 960, 540), Size("desk", Form.Desk, 1320, 860), Size("slim", Form.Desk, 760, 700))
    private val pages: List<Pair<String, (Bbm) -> Unit>> = listOf<Pair<String, (Bbm) -> Unit>>("home" to {}, "explore" to { it.nav.go(Page.Explore) }, "library" to { it.nav.go(Page.Mine) }, "liked" to { it.nav.go(Page.Mine2("liked")) }, "queued" to { it.nav.go(Page.Mine2("queued")) },
        "list" to { it.nav.go(Page.OwnList(it.library.data.value.playlists[0].id)) }, "numbers" to { it.nav.go(Page.Rotation) }, "import" to { it.nav.go(Page.ImportPage()) }, "concerts" to { it.nav.go(Page.ConcertsPage) }, "studio" to { it.nav.go(Page.Studio) }, "settings" to { it.nav.go(Page.SettingsPage) },
        "about" to { it.nav.go(Page.About) }, "downloads" to { it.nav.go(Page.Mine2("downloads")) }, "own" to { it.nav.go(Page.Mine2("own")) }, "radio" to { it.nav.go(Page.RadioPage) }, "album" to { it.nav.go(Page.Opened(card(1, Kind.Album))) }, "artist" to { it.nav.go(Page.ArtistPage("UCx", "Asha Rao")) },
        "look" to { it.nav.part = "Look"; it.nav.go(Page.SettingsPage) }, "search" to { it.nav.spot = true }, "player" to { it.nav.open = true }, "lyrics" to { it.nav.open = true; it.nav.side = "lyrics" }, "queue" to { it.nav.open = true; it.nav.side = "queue" }) +
        listOf("Player", "Lyrics", "Sound", "Music", "Downloads", "Network", "Backup", "App").map { p -> "set$p" to { a: Bbm -> a.nav.part = p; a.nav.go(Page.SettingsPage) } } + sheets.keys.map { it to { _: Bbm -> } }
    /** The sheets, over Home. */
    private val sheets: Map<String, Menu> get() = mapOf("sheetsong" to Menu.ForSong(song(2)), "sheetcard" to Menu.ForCard(card(1, Kind.Album)), "sheetadd" to Menu.Add(listOf(song(2))), "sheetsleep" to Menu.Sleep, "sheetcontrols" to Menu.Controls)

    @Test fun all() = runBlocking(Dispatchers.Main) { Assume.assumeNotNull(System.getenv("SHOTS")); val out = File(System.getenv("SHOTS")).apply { mkdirs() }; val want = System.getenv("SHOT")?.split(',')
        YtMusic.region = "IN"; YtMusic.language = "en"; val songs = (0..23).map(::song)
        val feed = Feed(listOf(Shelf("New albums", (0..9).map { Tile(card(it, Kind.Album)) }), Shelf("Quick picks", (4..19).map { Song(song(it)) }), Shelf("Similar artists", (0..7).map { Tile(card(it, Kind.Artist)) }), Shelf("Playlists for today", (2..9).map { Tile(card(it, Kind.Playlist)) })))
        for (z in sizes) for ((n, go) in pages) for (look in Look.entries) { val name = "${z.name}-$n-${look.name}"
            // Every page in the dark; the main ones on the main screens in all themes.
            if (want?.none { name.startsWith(it) } == true || want == null && look != Look.Dark && !(n in listOf("home", "library", "look", "player") && z.name in listOf("phone", "tv", "desk"))) continue
            val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(z.form, dir)); hold("home:IN:en:null", feed); hold("charts:IN:en", feed); hold("explore:IN:en", feed); hold("moods:IN:en", Feed(emptyList(), moods = listOf("Moods" to listOf("Chill", "Workout", "Focus", "Party", "Sleep", "Romance", "Commute", "Feel good").mapIndexed { i, m -> Mood(m, listOf(0xFF3366FF, 0xFFE0457B, 0xFF1FA37A, 0xFFF2A33A)[i % 4], "b$i", null) })))
            hold("open:${card(1, Kind.Album).id}", Collection(card(1, Kind.Album), songs.take(14), null)); hold("artist:UCx", Artist(Card(Kind.Artist, "UCx", "Asha Rao", "Artist", art(5)), "2.4 million", "Singer and writer of slow songs about water, light and the road home.", songs.take(5), null, listOf(Shelf("Albums", (0..5).map { Tile(card(it, Kind.Album)) }), Shelf("Fans also like", (1..6).map { Tile(card(it, Kind.Artist)) }))))
            for (c in listOf("IN", a.platform.country)) hold("radio:" + Radio.popularIn(c), Radio.Found(RadioTest().stations()))
            val loved = (0..7).map { card(it, Kind.Artist) }; hold("favourites:IN:en:" + loved.joinToString { it.id + ":" + it.title }, songs.take(16))
            a.library.settings { it.copy(welcomed = true, updates = false, look = look, favouriteArtists = loved) }; songs.take(9).forEach { a.library.like(it) }; songs.forEach { a.library.played(it); a.library.listened(it, 180) }
            a.library.create("Road trip", songs.take(9)); a.library.create("Late nights", songs.drop(9)); a.library.create("From another app", songs.drop(5), imported = true); a.library.editQueued { songs }
            val mute = (a.platform as Shots.Fake).mute; mute.at = 62_000; a.player.play(songs, 2, "Road trip"); delay(150); mute.load(Playable(songs[2], Stream("x", "Opus", 160)), 62_000, true); go(a)
            val sc = ImageComposeScene((z.w * z.den).toInt(), (z.h * z.den * tall).toInt(), Density(z.den), coroutineContext = Dispatchers.Main) { BbmApp(a, z.form, still = true, start = sheets[n]) }
            try { var t = 0L; repeat(45) { t += 33_000_000; sc.render(t).close(); delay(5) }; File(out, "$name.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } catch (e: Exception) { println("$name: $e"); throw e } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } } }
}
