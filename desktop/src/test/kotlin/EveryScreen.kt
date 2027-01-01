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
    private class Size(val name: String, val form: Form, val w: Int, val h: Int, /** SHARP=2 draws for people to look at. */ val den: Float = System.getenv("SHARP")?.toFloat() ?: 1f)
    private val sizes = listOf(Size("phone", Form.Phone, 412, 915), Size("flip", Form.Phone, 360, 374), Size("fold", Form.Phone, 750, 830), Size("passport", Form.Phone, 440, 610), Size("side", Form.Phone, 915, 412), Size("tv", Form.Tv, 960, 540), Size("tall", Form.Tv, 960, 1500), Size("desk", Form.Desk, 1320, 860), Size("slim", Form.Desk, 760, 700))
    private val pages: List<Pair<String, (Bbm) -> Unit>> = listOf("home" to {}, "explore" to { it.nav.go(Page.Explore) }, "library" to { it.nav.go(Page.Mine) }, "liked" to { it.nav.go(Page.Mine2("liked")) }, "queued" to { it.nav.go(Page.Mine2("queued")) },
        "list" to { it.nav.go(Page.OwnList(it.library.data.value.playlists[0].id)) }, "numbers" to { it.nav.go(Page.Rotation) }, "import" to { it.nav.go(Page.ImportPage()) }, "concerts" to { it.nav.go(Page.ConcertsPage) }, "studio" to { it.nav.go(Page.Studio) }, "settings" to { it.nav.go(Page.SettingsPage) },
        "about" to { it.nav.go(Page.About) }, "look" to { it.nav.part = "Look"; it.nav.go(Page.SettingsPage) }, "radio" to { it.nav.go(Page.RadioPage) }, "artist" to { it.nav.go(Page.ArtistPage("UC1", stars[1])) }, "album" to { it.nav.go(Page.Opened(card(1, Kind.Album))) }, "downloads" to { it.nav.go(Page.Mine2("downloads")) }, "device" to { it.nav.go(Page.Mine2("own")) },
        "answers" to { hold("search:0:light", Results(null, (0..19).map { Song(song(it)) })); it.nav.ask = "light"; it.nav.spot = true }, "search" to { it.nav.spot = true }, "player" to { it.nav.open = true }, "lyrics" to { it.nav.open = true; it.nav.side = "lyrics" }, "queue" to { it.nav.open = true; it.nav.side = "queue" })

    @Test fun all() = runBlocking(Dispatchers.Main) { Assume.assumeNotNull(System.getenv("SHOTS")); val out = File(System.getenv("SHOTS")).apply { mkdirs() }; val want = System.getenv("SHOT")?.split(',')
        YtMusic.region = "IN"; YtMusic.language = "en"; val songs = (0..23).map(::song)
        val feed = Feed(listOf(Shelf("New albums", (0..9).map { Tile(card(it, Kind.Album)) }), Shelf("Quick picks", (4..19).map { Song(song(it)) }), Shelf("Similar artists", (0..7).map { Tile(card(it, Kind.Artist)) }), Shelf("Playlists for today", (2..9).map { Tile(card(it, Kind.Playlist)) })))
        for (z in sizes) for ((n, go) in pages) for (look in Look.entries) { val name = "${z.name}-$n-${look.name}"
            // Every page in the dark; the main ones on the main screens in all themes.
            if (want?.none { name.startsWith(it) } == true || want == null && look != Look.Dark && !(n in listOf("home", "library", "look", "player") && z.name in listOf("phone", "tv", "desk"))) continue
            val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(z.form, dir)); hold("home:IN:en:null", feed); hold("charts:IN:en", feed); hold("explore:IN:en", feed); hold("moods:IN:en", Feed(emptyList()))
            val loved = (0..7).map { card(it, Kind.Artist) }; hold("favourites:IN:en:" + loved.joinToString { it.id + ":" + it.title }, songs.take(16))
            hold("open:Album-1", Collection(card(1, Kind.Album), (0..10).map(::song), "Recorded over one winter in a house by the sea. ".repeat(5), "2024 • 11 songs", by = Ref(stars[1], "UC1"), shelves = listOf(Shelf("More from ${stars[1]}", (2..9).map { Tile(card(it, Kind.Album)) }))))
            hold("artist:UC1", Artist(card(1, Kind.Artist), "2.4 million", "Four friends who met at school and never stopped playing. ".repeat(6), (0..4).map(::song), More("songs"), listOf(Shelf("Albums", (0..8).map { Tile(card(it, Kind.Album)) }), Shelf("Fans might also like", (2..7).map { Tile(card(it, Kind.Artist)) }))))
            val waves = (0..8).map { Station(Track("https://radio.example/$it", "Radio ${names[it]}", listOf(Ref("Mumbai")), art = art(it), source = Source.Radio), 900L - it, "Jazz, Soul", "Hindi") }; hold("radio:" + Radio.popularIn("IN"), Radio.Found(waves)); waves.take(3).forEach { a.library.station(it.track) }
            a.library.settings { it.copy(welcomed = true, updates = false, remoteTold = 3, look = look, favouriteArtists = loved) }; songs.take(9).forEach { a.library.like(it) }; songs.forEach { a.library.played(it); a.library.listened(it, 180) }
            a.library.create("Road trip", songs.take(9)); a.library.create("Late nights", songs.drop(9)); a.library.create("From another app", songs.drop(5), imported = true); a.library.editQueued { songs }
            val mute = (a.platform as Shots.Fake).mute; mute.at = 62_000; a.player.play(songs, 2, "Road trip"); delay(150); mute.load(Playable(songs[2], Stream("x", "Opus", 160)), 62_000, true); go(a)
            val sc = ImageComposeScene((z.w * z.den).toInt(), (z.h * z.den).toInt(), Density(z.den), coroutineContext = Dispatchers.Main) { BbmApp(a, z.form, still = true) }
            try { var t = 0L; repeat(45) { t += 33_000_000; sc.render(t).close(); delay(5) }; File(out, "$name.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } catch (e: Exception) { println("$name: $e"); throw e } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } } }
}
