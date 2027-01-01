package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * Nothing in the app may fade into what lies behind it. Every page, sheet and side of the player is drawn in every theme, and each word and sign is measured on the picture itself.
 * Always: the player and its sheets on a phone. FADE=phone, tv or desk: everything there. SHOT=start,start picks some, LOOK=Cream a theme; SHOTS=folder keeps what is faded.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class FadeTest {
    private val stars = listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June")
    /** White, black and coloured covers; COVER=0, 1, 2 says which one plays. */
    private val covers = kotlin.io.path.createTempDirectory().toFile().let { d -> listOf(0xFFFFFF to 0xF4F4F0, 0x000000 to 0x050507, 0xD81B60 to 0x1E88E5, 0xFFD54F to 0xFFF3C4, 0x2E7D32 to 0x81C784).mapIndexed { i, (a, b) -> val p = java.awt.image.BufferedImage(300, 300, 1); val g = p.createGraphics(); g.paint = java.awt.GradientPaint(0f, 0f, java.awt.Color(a), 300f, 300f, java.awt.Color(b)); g.fillRect(0, 0, 300, 300); g.dispose(); File(d, "$i.png").also { javax.imageio.ImageIO.write(p, "png", it) }.toURI().toString() } }
    private val first = System.getenv("COVER")?.toInt() ?: 2
    private fun song(i: Int) = Track("https://example.org/$i.opus", "Song number $i", listOf(Ref(stars[i % 4], "UC$i")), Ref("First Light"), covers[(i + first + 3) % covers.size], 190 + i * 3, source = Source.Archive)
    private fun card(i: Int, k: Kind) = Card(k, "$k-$i", if (k == Kind.Artist) stars[i % 4] else "Album number $i", if (k == Kind.Artist) "" else "Album • ${stars[i % 3]}", covers[(i + first + 3) % covers.size])
    private val words = Lyrics((0..30).map { app.bbmplay.data.Line(it * 4000L, it * 4000L + 3900, "A line of words, the ${it}th") }, true, false, "test")
    private fun light(c: Int): Double { fun f(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4) }; return 0.2126 * f(c shr 16 and 255) + 0.7152 * f(c shr 8 and 255) + 0.0722 * f(c and 255) }
    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }

    /** How clearly what is written in this place stands out from the most common colour there. */
    private fun clear(b: Bitmap, l: Int, t: Int, r: Int, d: Int, /** Three dots are few points in a large field. */ sign: Boolean): Double { val bins = HashMap<Int, Int>(); val px = ArrayList<Int>()
        for (y in t until d) for (x in l until r) { val c = b.getColor(x, y); px += c; bins.merge(c and 0xF8F8F8, 1, Int::plus) }
        if (px.size < 12) return 99.0; val back = light(bins.maxBy { it.value }.key) + 0.05
        val k = px.map { val v = light(it) + 0.05; maxOf(v, back) / minOf(v, back) }.sorted(); return k[(k.size * 0.985).toInt().coerceAtMost(k.lastIndex).let { maxOf(it, k.size - if (sign) 8 else 24).coerceAtLeast(0) }] }

    /** What lies beneath an open player or sheet is still there, but covered: it is known from the picture without them. */
    private val beneath = HashMap<String, Set<String>>()
    private val foot = listOf("Home", "Explore", "Library", "Search", "Player", "Lyrics", "Up next", "Next", "Previous", "Play", "Pause", "Song number 2", "Kabir Sen")
    /** The page steps back a little behind the player: its words stand at 95 % of their distance from the middle. */
    private fun same(key: String, word: String, x: Float, y: Float, w: Int, h: Int): Boolean { if (!key.startsWith("$word@")) return false; val (a, b) = key.substringAfterLast('@').split(',').map { it.toFloat() }; return listOf(1f, 0.95f).any { k -> kotlin.math.abs(w / 2f + (a - w / 2f) * k - x) < 7 && kotlin.math.abs(h / 2f + (b - h / 2f) * k - y) < 7 } }
    private suspend fun look(form: Form, w: Int, h: Int, name: String, look: Look, accent: Long?, menu: Menu?, wrong: MutableList<String>, base: String? = null, go: (Bbm) -> Unit) {
        if (base == null && System.getenv("SHOT")?.split(',')?.none { name.startsWith(it) } == true) return
        YtMusic.region = "IN"; YtMusic.language = "en"; val songs = (0..19).map(::song); val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(form, dir)); val loved = (0..5).map { card(it, Kind.Artist) }
        val feed = Feed(listOf(Shelf("New albums", (0..5).map { Tile(card(it, Kind.Album)) }), Shelf("Quick picks", (4..12).map { Song(song(it)) }), Shelf("Similar artists", loved.map { Tile(it) })))
        for (k in listOf("home:IN:en:null", "charts:IN:en", "explore:IN:en")) hold(k, feed); hold("moods:IN:en", Feed(emptyList(), moods = listOf("Moods" to (1..8).map { Mood("Mood $it", 0xFF3366FF, "b$it", null) }))); for (c in listOf("IN", a.platform.country)) hold("radio:" + Radio.popularIn(c), Radio.Found(RadioTest().stations())); hold("favourites:IN:en:" + loved.joinToString { it.id + ":" + it.title }, songs)
        hold("artist:UCx", Artist(Card(Kind.Artist, "UCx", "The singer", "Artist", covers.firstOrNull()), "2 million", "About the singer", songs.take(5), null, listOf(Shelf("Albums", (0..5).map { Tile(card(it, Kind.Album)) }))))
        a.library.settings { it.copy(welcomed = true, updates = false, look = look, accent = accent, favouriteArtists = loved, songPanel = form == Form.Desk) }; songs.take(9).forEach { a.library.like(it) }; songs.forEach { a.library.played(it); a.library.listened(it, 180) }
        a.library.create("Road trip", songs.take(9)); a.library.create("Late nights", songs.drop(9), imported = true); a.library.editQueued { songs }
        val mute = (a.platform as Shots.Fake).mute; mute.at = 22_000; a.player.play(songs, 2, "Road trip"); delay(60); mute.load(Playable(songs[2], Stream("x", "Opus", 160)), 22_000, true); go(a)
        val sc = ImageComposeScene(w, h, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, form, still = true, start = menu) }
        try { var t = 0L; repeat(if (base != null) 150 else 40) { t += 40_000_000; sc.render(t).close(); delay(if (base != null) 15 else 3) }; val img: Image = sc.render(t); val b = Bitmap.makeFromImage(img); val bad = ArrayList<String>(); val met = HashSet<String>(); val over = "-over-" in name; val sheet = "-sheet-" in name; val side = a.nav.open && !over
            val under = (if (over || sheet || side || a.nav.spot) beneath["$form"].orEmpty() else emptySet()) + (if (over) beneath["$form player"].orEmpty() else emptySet()) + (if (side) beneath["$form ${a.nav.side}"].orEmpty() else emptySet()) + (if (side && a.player.queue.value.current?.live == true) radio.flatMap { beneath["$form ${it.first}"].orEmpty() } else emptyList())
            /** A row of the page may name the same singer beneath the glass bars: only the one drawn last, in the song's pill, has to be read there. */
            val pill = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.filter { it.boundsInWindow.bottom > h - 150 }.mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.let { it to n.id } }.toMap()
            for (o in sc.semanticsOwners) for (n in all(o.unmergedRootSemanticsNode)) { val r = n.boundsInWindow; if (r.width < 4 || r.height < 6 || r.height < n.size.height * 0.8f || r.width < n.size.width * 0.8f) continue
                val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotBlank() }; val said = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "); val sign = text == null && said != null && n.config.getOrNull(SemanticsActions.OnClick) != null && r.width < 90 && r.height < 90
                if (text == null && !sign || text != null && text.none { it.isLetterOrDigit() } || n.config.getOrNull(SemanticsProperties.Disabled) != null) continue
                val key = "${text ?: said}@${r.left.toInt()},${r.top.toInt()}"; met += key; if (under.any { same(it, (text ?: said)!!, r.left, r.top, w, h) } || (over || side || sheet) && (text ?: said)!!.length < 2) continue
                if (!over && !side && !sheet && !a.nav.spot && r.bottom > h - 150 && ((text ?: said) !in foot || text != null && pill[text] != n.id)) continue
                val c = clear(b, r.left.toInt().coerceIn(0, w), r.top.toInt().coerceIn(0, h), r.right.toInt().coerceIn(0, w), r.bottom.toInt().coerceIn(0, h), text == null)
                if (c < 2.8) bad += "$name: '${(text ?: said)!!.take(40)}' ${"%.2f".format(c)} at ${r.left.toInt()},${r.top.toInt()} ${r.width.toInt()}x${r.height.toInt()}" }
            if (base != null) { beneath[base] = met; return }
            seen++; if (bad.isNotEmpty() || System.getenv("KEEP") != null) System.getenv("SHOTS")?.let { File(it).mkdirs(); File(it, "$name.png").writeBytes(img.encodeToData()!!.bytes) }; wrong += bad; bad.forEach { println("BAD $it") }; img.close(); b.close()
        } finally { sc.close(); a.player.pause(); a.scope.cancel(); dir.deleteRecursively() } }
    private var seen = 0

    private fun sheets(form: Form): List<Pair<String, Menu>> { val s = song(2); val some = listOf("One", "Two", "Three"); return listOf("controls" to Menu.Controls, "song" to Menu.ForSong(s, playing = true), "card" to Menu.ForCard(card(1, Kind.Album)), "add" to Menu.Add(listOf(s)), "sleep" to Menu.Sleep, "studio" to Menu.StudioMenu, "loads" to Menu.Loads, "where" to Menu.Where, "name" to Menu.Name(null),
        "ask" to Menu.Ask("Delete this?", "It is gone for good.", "Delete") {}, "phones" to Menu.Headphones, "server" to Menu.ServerMenu, "pick" to Menu.Pick("Choose", some, 1) {}, "loop" to LoopSheet(s), "diary" to DiarySheet, "proxy" to ProxySheet, "station" to StationSheet(null), "long" to Menu.Pick("Country", (1..60).map { "Country $it" }, 3) {}) + if (form == Form.Tv) emptyList() else listOf("lyriccard" to CardSheet(s, words, 3)) }
    private val sides: List<Pair<String, (Bbm) -> Unit>> = listOf("player" to { it.nav.open = true }, "lyrics" to { it.nav.open = true; it.nav.side = "lyrics" }, "queue" to { it.nav.open = true; it.nav.side = "queue" })
    private val radio: List<Pair<String, (Bbm) -> Unit>> = listOf("receiver" to 2, "name" to 6, "stations" to 2).map { (n, i) -> n to { a: Bbm -> val l = RadioTest().stations().map { it.track }; listOf(12, 1, 2).forEach { a.library.station(l[it]) }; a.player.play(l, i, "Popular in India"); a.nav.open = true; if (n == "stations") a.nav.side = "queue" } }
    /** Songs on their way, in every state, and some that are here. */
    private fun loading(a: Bbm, kept: Int = 4) { (10 until 10 + kept).forEach { a.library.downloaded(Downloaded(song(it), "/nowhere/$it", 5_000_000, "Opus", 160, 1000L + it)) }; a.downloads.jobs += listOf(Downloads.Job(song(20), Downloads.At.Loading, 3_400_000, 8_800_000, 1_260_000), Downloads.Job(song(21), Downloads.At.Failed, why = "It didn't arrive. Try again"), Downloads.Job(song(22), Downloads.At.Paused, 5_000_000, 7_700_000), Downloads.Job(song(23))) }
    private val looks = Look.entries.filter { it != Look.System && System.getenv("LOOK")?.split(',')?.contains(it.name) != false }
    /** ACCENT=all asks for every accent instead of none and one. */
    private val accents = if (System.getenv("ACCENT") == "all") Accents.map { it.name to it.key } else listOf(null to null, "mono" to MONO, "royal" to Accents.first { it.name == "Royal" }.key)

    private fun check(form: Form, w: Int, h: Int, everything: Boolean) = runBlocking(Dispatchers.Main) { val wrong = ArrayList<String>(); val n = form.name.lowercase()
        look(form, w, h, "base", Look.Dark, null, null, wrong, "$form") {}; look(form, w, h, "base-over-", Look.Dark, null, null, wrong, "$form player") { it.nav.open = true }
        // In a window the words and the queue also stand beside the page, which the open player covers.
        if (form != Form.Phone) for (x in listOf("lyrics", "queue")) look(form, w, h, "base", Look.Dark, null, null, wrong, "$form $x") { it.nav.side = x }
        for ((k, go) in radio) look(form, w, h, "base", Look.Dark, null, null, wrong, "$form $k") { go(it); it.nav.open = false }
        for (l in looks) for ((an, accent) in accents) { val m = "${l.name}${if (an == null) "" else "-$an"}"; if (an == "royal" && l !in listOf(Look.Cream, Look.Dark)) continue
            for ((k, go) in sides + radio) look(form, w, h, "$n-$k-$m", l, accent, null, wrong, go = go)
            for ((k, s) in sheets(form).let { if (everything) it else it.take(7) }) look(form, w, h, "$n-over-$k-$m", l, accent, s, wrong) { it.nav.open = true }
            // Studio has four parts; the menus above show the first.
            for (part in if (everything) 1..3 else listOf(1)) look(form, w, h, "$n-over-studio$part-$m", l, accent, Menu.StudioMenu, wrong) { it.nav.open = true; it.nav.studio = part }
            if (!everything) continue
            for (part in 1..3) look(form, w, h * 2, "$n-studio$part-$m", l, accent, null, wrong) { it.nav.studio = part; it.nav.go(Page.Studio) }
            for ((k, s) in sheets(form)) look(form, w, h, "$n-sheet-$k-$m", l, accent, s, wrong) {}
            look(form, w, h, "$n-sheet-loading-$m", l, accent, Menu.Loads, wrong) { loading(it, 0) }
            val tall = if (form == Form.Tv) h else h * 2
            val pages = listOf<Pair<String, (Bbm) -> Unit>>("home" to {}, "explore" to { it.nav.go(Page.Explore) }, "library" to { it.nav.go(Page.Mine) }, "liked" to { it.nav.go(Page.Mine2("liked")) }, "queued" to { it.nav.go(Page.Mine2("queued")) }, "downloads" to { it.nav.go(Page.Mine2("downloads")) }, "loading" to { loading(it); it.nav.go(Page.Mine2("downloads")) }, "own" to { it.nav.go(Page.Mine2("own")) },
                "list" to { it.nav.go(Page.OwnList(it.library.data.value.playlists[0].id)) }, "numbers" to { it.nav.go(Page.Rotation) }, "import" to { it.nav.go(Page.ImportPage()) }, "concerts" to { it.nav.go(Page.ConcertsPage) }, "radio" to { it.nav.go(Page.RadioPage) }, "studio" to { it.nav.go(Page.Studio) }, "artist" to { it.nav.go(Page.ArtistPage("UCx", "The singer")) }, "about" to { it.nav.go(Page.About) }, "search" to { it.nav.spot = true }, "settings" to { it.nav.go(Page.SettingsPage) }) +
                listOf("Look", "Player", "Lyrics", "Sound", "Car", "Music", "Downloads", "Network", "Backup", "App").map { p -> "set$p" to { a: Bbm -> a.nav.part = p; a.nav.go(Page.SettingsPage) } }
            for ((k, go) in pages) look(form, w, if (k == "search") h else tall, "$n-$k-$m", l, accent, null, wrong, go = go) }
        println("FADE $n: $seen screens, ${wrong.size} faded\n" + wrong.joinToString("\n")); assertTrue(wrong.joinToString("\n"), wrong.isEmpty()) }

    @Test fun player() = check(Form.Phone, 412, 915, false)
    @Test fun phone() { org.junit.Assume.assumeTrue(System.getenv("FADE") == "phone"); check(Form.Phone, 412, 915, true) }
    @Test fun tv() { org.junit.Assume.assumeTrue(System.getenv("FADE") == "tv"); check(Form.Tv, 960, 540, true) }
    @Test fun desk() { org.junit.Assume.assumeTrue(System.getenv("FADE") == "desk"); check(Form.Desk, 1320, 860, true) }

    /** Shapes, too: a card never sinks into the page, nor a sign's round field into its card, and the line round a card is seen from both sides, in every theme with every accent. */
    @Test fun everyShapeStandsOut() { val wrong = ArrayList<String>()
        for (l in Look.entries) for (night in listOf(false, true)) for (tv in listOf(false, true)) for (a in listOf(null) + Accents) { val p = themePaint(l, l.night(night), tv, a?.key)
            for ((n, q) in listOf("page" to p, "player" to staged(p), "light glass" to clear(p))) { val w = "$l $night tv=$tv ${a?.name} $n"; val edge = q.edge.compositeOver(q.card)
                fun see(what: String, x: androidx.compose.ui.graphics.Color, y: androidx.compose.ui.graphics.Color, least: Float) { val c = contrast(x, y); if (c < least) wrong += "$w: $what has $c" }
                if (q.dark && n == "page") { see("card on page", q.card, q.ground, 1.2f); see("pane on page", q.panel, q.ground, 1.2f); see("field on card", q.high, q.card, 1.12f) }
                see("line against page", edge, q.ground, 1.35f); see("line against card", edge, q.card, 1.2f); see("plain disc", q.disc, q.card, 1.25f); see("accent disc", q.lit, q.card, 1.25f); see("sign on plain disc", q.text, q.disc, 4.5f); see("sign on accent disc", readable(q.accent, q.lit, 3.5f), q.lit, 3.4f)
                // A raised key, asked for in white, in black or in the page's own colour, always shows its sign; and the glow shows its own.
                for (asked in listOf(q.text, q.soft, q.ground, androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color.Black)) see("sign on a raised key", keyInk(asked, q), if (q.dark) androidx.compose.ui.graphics.Color(0xFF3A3C44) else q.card, 3f)
                glowFor(a?.key, q).let { see("sign on the glow", it.ink, it.from, 3f); see("sign on the glow", it.ink, it.to, 3f); see("glow on card", it.to, q.card, 2.4f) }
                // Where the light behind the page is brightest the line still shows.
                if (n == "page") for (g in grounds(q.dark, q.pure, q.ground, q.high, q.text, q.glow, q.second).let { listOf(it[0], it[2], it[3]) }) see("line in the light", edge, g, 1.25f) } }
        assertTrue(wrong.distinct().joinToString("\n"), wrong.isEmpty()) }

    /** The sets of colours themselves: everything that is written on a page, a card or a pane can be read there, on the player and on both kinds of glass too. */
    @Test fun everySetOfColoursHoldsTogether() { val wrong = ArrayList<String>()
        for (l in Look.entries) for (night in listOf(false, true)) for (a in listOf(null) + Accents.map { it.key }) { val p = themePaint(l, l.night(night), false, a)
            for ((n, q) in listOf("page" to p, "player" to staged(p), "dark glass" to smoked(p), "light glass" to clear(p))) for ((g, c) in listOf("ground" to q.ground, "panel" to q.panel, "card" to q.card)) for ((k, ink, least) in listOf(Triple("text", q.text, 7f), Triple("name", q.name, 7f), Triple("soft", q.soft, 4.4f), Triple("faint", q.faint, 3f), Triple("accent", q.accent, 2.9f))) {
                val x = contrast(ink.compositeOver(c), c); if (x < least) wrong += "$l $night $n: $k on $g has $x" }
            for (q in listOf(p, staged(p), smoked(p), clear(p))) { if (contrast(q.onFill, q.fill) < 4.4f) wrong += "$l $night fill"; if (contrast(q.onAccent, q.accent) < 4.4f) wrong += "$l $night accent" } }
        assertTrue(wrong.distinct().joinToString("\n"), wrong.isEmpty()) }
}
