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
import java.io.File

/** The app's own words in every language it speaks. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class WordsTest {
    private val others = Speech.entries.filter { it != Speech.English }
    @org.junit.After fun back() = Words.use(null, "en")

    /** Every text that stands in the code inside tr("…") or word("…"). */
    private fun asked(): Set<String> = listOf("../shared/src", "../android/src/main", "src/main").flatMap { File(it).walk().filter { f -> f.extension == "kt" } }.flatMap { f ->
        val s = f.readText().let { if (f.name == "Words.kt") it.substringAfter("internal val KindWords") else it }
        Regex("""\b(tr|word)\("((?:[^"\\]|\\.)*)"""").findAll(s).map { it.groupValues[1] to plain(it.groupValues[2]) }.filter { (how, t) -> how == "tr" || t.first().isUpperCase() || t.first().isDigit() }.map { it.second } + Regex("""/\* word \*/ "([^"]*)"""").findAll(s).map { it.groupValues[1] } }.toSet()
    private fun plain(s: String) = Regex("""\\(u[0-9a-fA-F]{4}|.)""").replace(s) { m -> Regex.escapeReplacement(m.groupValues[1].let { if (it == "n") "\n" else if (it.length == 5) it.drop(1).toInt(16).toChar().toString() else it }) }.replace("\\$", "$")
    private val gap = Regex("""\{(\d)(:[^}]*)?\}""")

    @Test fun everyTextIsTranslated() { val all = asked(); assertTrue("${all.size}", all.size > 1000); val wrong = ArrayList<String>()
        for (s in others) { val book = Words.read(s); val forms = mapOf(Speech.Russian to 3, Speech.Arabic to 5, Speech.Chinese to 1, Speech.Japanese to 1, Speech.Indonesian to 1)[s] ?: 2
            (all - book.keys).forEach { wrong += "${s.code} lacks: $it" }
            File("../shared/words/words/${s.code}.txt").readLines().filter { it.isNotBlank() && !it.startsWith("# ") }.also { l -> l.filter { " = " !in it }.forEach { wrong += "${s.code} can't read: $it" }; l.map { it.substringBefore(" = ") }.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { wrong += "${s.code} says twice: $it" } }
            for ((k, v) in book) { if (v.isBlank()) wrong += "${s.code} is empty: $k"
                // The same values, and none that the English text doesn't have. A number may be said twice, or be in the word itself (one song, two songs).
                val has = gap.findAll(k).map { it.groupValues[1] }.toSet(); val says = gap.findAll(v).map { it.groupValues[1] }.toSet(); if (has != says) wrong += "${s.code} has other values: $k = $v"
                gap.findAll(v).map { it.groupValues[2] }.filter { it.isNotEmpty() }.forEach { f -> if (f.count { it == '|' } + 1 != forms) wrong += "${s.code} needs $forms forms: $v" }
                if (v.count { it == '{' } != gap.findAll(v).count()) wrong += "${s.code} has a broken place: $v" } }
        assertTrue(wrong.take(60).joinToString("\n") + "\n${wrong.size}", wrong.isEmpty()) }

    @Test fun formsFollowTheNumber() { fun f(s: Speech, vararg n: Long) = n.map { s.form(it) }
        assertEquals(listOf(0, 1, 1, 2, 2, 2, 0, 1, 2), f(Speech.Russian, 1, 2, 4, 5, 11, 12, 21, 22, 111)); assertEquals(listOf(4, 0, 1, 2, 2, 3, 3, 4, 2), f(Speech.Arabic, 0, 1, 2, 3, 10, 11, 99, 100, 103)); assertEquals(listOf(0, 0, 1), f(Speech.French, 0, 1, 2)); assertEquals(listOf(1, 0, 1), f(Speech.Spanish, 0, 1, 2))
        assertEquals("5 песен", Words.fill("{0} {0:песня|песни|песен}", Speech.Russian, arrayOf(5))); assertEquals("1,204 песни", Words.fill("{0} {0:песня|песни|песен}", Speech.Russian, arrayOf("1,204"))); assertEquals("a \$1 b", Words.fill("a {0} b", Speech.French, arrayOf("\$1"))) }

    @Test fun theLanguageIsFound() { Words.use(null, "de"); assertEquals(Speech.English, Words.speech); Words.use(null, "in"); assertEquals(Speech.Indonesian, Words.speech); Words.use("ar", "de"); assertEquals(Speech.Arabic, Words.speech); Words.use(null, "pt-BR"); assertEquals(Speech.Portuguese, Words.speech); Words.use(null, "zh_TW"); assertEquals(Speech.Chinese, Words.speech) }

    /** Draws every page with each text between brackets, and with songs whose names are Greek: a Latin letter outside of brackets is a text that stands in English for everybody. */
    @Test fun nothingIsFixedInEnglish() = runBlocking(Dispatchers.Main) { val marks = object : AbstractMap<String, String>() { override val entries get() = emptySet<Map.Entry<String, String>>(); override fun get(key: String) = "⟦$key⟧" }; Words.use(Speech.English, marks)
        fun song(i: Int) = Track("https://example.org/$i.opus", "Ωδή ${i + 1}", listOf(Ref("Ήχος ${i % 4}", "UC$i")), Ref("Φως", "a$i"), null, 190 + i * 3, source = Source.Archive)
        fun card(i: Int, k: Kind) = Card(k, "$k-$i", "Ψαλμός $i", if (k == Kind.Artist) "" else "Album • Ήχος ${i % 3}", null)
        val songs = (0..23).map(::song); val feed = Feed(listOf(Shelf("Ύμνοι", (0..9).map { Tile(card(it, Kind.Album)) }), Shelf("Άσματα", (4..19).map { Song(song(it)) }), Shelf("Φωνές", (0..7).map { Tile(card(it, Kind.Artist)) }))); val found = java.util.TreeMap<String, String>()
        val station = Track("http://example.org/live", "Κύμα", emptyList<Ref>(), source = Source.Radio)
        val first: List<Pair<String, (Bbm) -> Unit>> = listOf("home" to {}, "explore" to { it.nav.go(Page.Explore) }, "library" to { it.nav.go(Page.Mine) }, "liked" to { it.nav.go(Page.Mine2("liked")) }, "queued" to { it.nav.go(Page.Mine2("queued")) }, "downloads" to { it.nav.go(Page.Mine2("downloads")) }, "own" to { it.nav.go(Page.Mine2("own")) },
            "list" to { it.nav.go(Page.OwnList(it.library.data.value.playlists[0].id)) }, "numbers" to { it.nav.go(Page.Rotation) }, "import" to { it.nav.go(Page.ImportPage()) }, "studio" to { it.nav.go(Page.Studio) }, "settings" to { it.nav.go(Page.SettingsPage) }, "about" to { it.nav.go(Page.About) }, "radio" to { it.nav.go(Page.RadioPage) },
            "artist" to { it.nav.go(Page.ArtistPage("UC1", "Ήχος 1")) }, "search" to { it.nav.spot = true }, "player" to { it.nav.open = true }, "lyrics" to { it.nav.open = true; it.nav.side = "lyrics" }, "queue" to { it.nav.open = true; it.nav.side = "queue" }, "live" to { it.player.play(listOf(station), 0, "Your stations"); it.nav.open = true })
        val pages = first + listOf("Look", "Player", "Lyrics", "Sound", "Car", "Music", "Downloads", "Network", "Backup", "App").map { p -> "settings $p" to { a: Bbm -> a.nav.part = p; a.nav.go(Page.SettingsPage) } }
        val menus = listOf<Menu>(Menu.ForSong(songs[0]), Menu.ForSong(station), Menu.ForCard(card(0, Kind.Album)), Menu.ForCard(card(0, Kind.Artist)), Menu.Add(songs.take(2)), Menu.Sleep, Menu.Controls, Menu.StudioMenu, Menu.Loads, Menu.Where, Menu.Name(null), Menu.Update, Menu.ServerMenu, DiarySheet, ProxySheet, LoopSheet(songs[2]), TonguesSheet, KeysSheet, StationSheet(null), CastSheet)
        val brands = Regex("1-wave|Spotify|Apple Music|YouTube Music|YouTube|Deezer|Tidal|FLAC|DNS|HTTPS?|SOCKS5|Cloudflare|Google Cast|Google|Aakash Sharma|aakash\\S*|@\\S+|xskysharma\\S*|GitHub|github\\.com|x\\.com|ListenBrainz|Opus|kbps|kHz|Hz|dB|Figtree|Plus Jakarta Sans|Manrope|DM Sans|Outfit|Poppins|Inter|Literata|JetBrains Mono|Aa|LUFS|USB|DAC|AS|Premium|Wave|EQ|HI-RES|Hi-Res|Ctrl|Alt|Esc|OK|ABC|CSV|TV|\\bP\\d\\b|\\bQ\\b|[\\d.]+ ?k\\b|X\\b|India|Music/1-wave|Page ↑|Custom SA\\d+|(?<=Headphones).*")
        suspend fun look(name: String, form: Form, menu: Menu?, go: (Bbm) -> Unit) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(form, dir)); hold("home:IN:en:null", feed); hold("charts:IN:en", feed); hold("explore:IN:en", feed); hold("moods:IN:en", Feed(emptyList()))
            a.library.settings { it.copy(welcomed = true, updates = false) }; songs.take(9).forEach { a.library.like(it) }; songs.forEach { a.library.played(it); a.library.listened(it, 180) }; a.library.create("Αα", songs.take(9)); a.library.create("Ββ", songs.drop(9)); a.library.editQueued { songs }
            val mute = (a.platform as Shots.Fake).mute; mute.at = 62_000; a.player.play(songs, 2, "Liked songs"); delay(60); mute.load(Playable(songs[2], Stream("x", "Opus", 160)), 62_000, true); go(a)
            val sc = ImageComposeScene(if (form == Form.Phone) 412 else 1100, if (form == Form.Phone) 2600 else 1500, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, form, still = true, start = menu) }
            try { var t = 0L; repeat(14) { t += 33_000_000; sc.render(t).close(); delay(4) }
                fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
                sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.flatMap { n -> val c = n.config; c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + listOfNotNull(c.getOrNull(SemanticsProperties.StateDescription), c.getOrNull(SemanticsActions.OnClick)?.label) }.distinct().forEach { said ->
                    var s = said; repeat(4) { s = Regex("⟦[^⟦⟧]*⟧").replace(s, " ") }; if (Regex("[A-Za-z]{2}").containsMatchIn(brands.replace(s, ""))) found.putIfAbsent(said, "$form $name") } } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } }
        val forms = System.getenv("FORMS")?.split(',')?.map { Form.valueOf(it) } ?: listOf(Form.Phone, Form.Tv, Form.Desk)
        for (f in forms) { for ((n, go) in pages) look(n, f, null, go); for (m in menus) look(m.toString().take(30), f, m) {} }
        assertTrue(found.entries.joinToString("\n") { "${it.value}: ${it.key}" }, found.isEmpty()) }
}
