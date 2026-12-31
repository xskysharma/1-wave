package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The radio page without a network, on stations made up here. SHOTS=folder keeps the pictures, SHOT=phone,tv picks some, LOOK=Cream a theme. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class RadioTest {
    private val names = listOf("Radio Aurora", "City Beats 98.3 FM", "Radio Mirage 93.5 FM", "Old Town Jazz 104.8", "Morning Raga", "Harbour News 102.6 FM", "Night Owl Lounge", "Desi Parade", "Velvet Strings", "Campus Wave", "Tabla Lane", "Radio Meridian", "Hill Station One", "The Cricket Room", "Lamp Light FM", "Sunday Vinyl", "Coastline", "Metro Talk", "Quiet Hours", "Paper Lantern Radio")
    private val places = listOf("Mumbai", "Delhi", "Karnataka", "Goa", "Punjab"); private val tongues = listOf("Hindi", "English", "Kannada", "Konkani", "Punjabi")
    internal fun stations(n: Int = 20) = (0 until n).map { i -> Station(Track("https://radio.example/$i", names[i % names.size], listOf(Ref("India • ${tongues[i % 5]} • ${listOf("Pop", "News", "Jazz")[i % 3]}")), source = Source.Radio, quality = if (i == 13) "FLAC lossless" else "AAC 128 kbps"), (4200 / (i + 1)).toLong(), places[i % 5], tongues[i % 5], "Pop") }

    private suspend fun open(form: Form, w: Int, h: Int, name: String, look: Look = Look.Dark, accent: Long? = null, live: Boolean = true, at: Int = 2, set: (Bbm) -> Unit = {}, start: Menu? = null, more: suspend (Bbm, () -> List<SemanticsNode>, suspend () -> Unit) -> Unit = { _, _, _ -> }) {
        val den = System.getenv("DEN")?.toFloat() ?: 1f; val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(form, dir)); val l = stations()
        a.library.settings { it.copy(welcomed = true, updates = false, look = look, accent = accent, region = "IN") }; hold("radio:" + Radio.popularIn("IN"), Radio.Found(l))
        if (live) a.player.play(l.map { it.track }, at, "Popular in India"); a.nav.go(Page.RadioPage); set(a)
        if (live) (a.platform as Shots.Fake).mute.load(Playable(l[at].track, Stream("x", "AAC", 128)), 0, true)
        val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(a, form, still = true, start = start) }; var t = 0L
        suspend fun run() = repeat(50) { t += 32_000_000; sc.render(t).close(); delay(6) }
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        try { run(); System.getenv("SHOTS")?.let { File(it).mkdirs(); File(it, "$name.png").writeBytes(sc.render(t).encodeToData()!!.bytes) }; more(a, { sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) } }) { run() } } finally { sc.close(); a.player.pause(); a.scope.cancel(); dir.deleteRecursively() } }

    @Test fun looks() = runBlocking(Dispatchers.Main) { org.junit.Assume.assumeTrue(System.getenv("SHOTS") != null); val royal = Accents.first { it.name == "Amethyst" }.key
        for (l in Look.entries.filter { it != Look.System && System.getenv("LOOK")?.split(',')?.contains(it.name) != false }) for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 1500), Triple("desk", Form.Desk, 1300 to 1150), Triple("tv", Form.Tv, 960 to 540)))
            for ((k, accent) in listOf("" to null, "-amethyst" to royal)) if (System.getenv("SHOT")?.split(',')?.contains(n + k) != false) open(f, z.first, z.second, "$n$k-${l.name}", l, accent, live = k.isEmpty()) }

    /** The sheet for a station of one's own. */
    @Test fun sheet() = runBlocking(Dispatchers.Main) { org.junit.Assume.assumeTrue(System.getenv("SHOTS") != null)
        for (l in listOf(Look.Dark, Look.Cream)) for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("desk", Form.Desk, 1300 to 860), Triple("tv", Form.Tv, 960 to 540))) for (k in listOf("mine", "sheet", "pick")) if (System.getenv("SHOT")?.split(',')?.contains("a-$n") != false) open(f, z.first, z.second, "a-$n-$k-${l.name}", l, live = false, set = { a -> stations().slice(listOf(12, 1)).forEach { a.library.station(it.track) }; a.library.ownStation(Radio.byHand("https://x.example/live", "Garden Radio", "MP3 128 kbps")) }, start = when (k) { "sheet" -> StationSheet(null); "pick" -> Menu.Pick("Country", listOf("All countries") + java.util.Locale.getISOCountries().map { java.util.Locale("", it).getDisplayCountry(java.util.Locale.ENGLISH) }.sorted(), 100) {}; else -> null }) }

    /** The receiver on every kind of screen. */
    @Test fun receiver() = runBlocking(Dispatchers.Main) { org.junit.Assume.assumeTrue(System.getenv("SHOTS") != null)
        for (l in Look.entries.filter { it != Look.System && System.getenv("LOOK")?.split(',')?.contains(it.name) != false }) for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("desk", Form.Desk, 1300 to 860), Triple("tv", Form.Tv, 960 to 540), Triple("fold", Form.Phone, 840 to 900), Triple("flip", Form.Phone, 380 to 420), Triple("short", Form.Phone, 360 to 640), Triple("flat", Form.Phone, 915 to 412)))
            for ((k, at) in listOf("" to 2, "-name" to 6, "-list" to 2)) if (System.getenv("SHOT")?.split(',')?.contains("r-$n$k") != false) open(f, z.first, z.second, "r-$n$k-${l.name}", l, at = at, set = { a -> stations().slice(listOf(12, 1, 2)).forEach { a.library.station(it.track) }; a.nav.open = true; if (k == "-list") a.nav.side = "queue" }) }

    private fun List<SemanticsNode>.key(what: String) = firstOrNull { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(what) == true || n.config.getOrNull(SemanticsActions.OnClick)?.label == what }
    private fun List<SemanticsNode>.says(what: String) = any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == what } == true }
    @Test fun aStationIsPlayedAndKept() = runBlocking(Dispatchers.Main) { open(Form.Phone, 412, 1700, "use", live = false) { a, nodes, run ->
        suspend fun press(x: String) { val n = nodes().key(x); assertNotNull(x, n); n!!.config[SemanticsActions.OnClick].action!!.invoke(); run() }
        assertTrue(nodes().says("Popular in India")); assertTrue(nodes().says("More near you")); assertEquals("a station stands on the page once", 1, nodes().count { it.config.getOrNull(SemanticsProperties.Text)?.any { x -> x.text == names[0] } == true })
        press("Play ${names[0]}"); assertEquals(names[0], a.player.queue.value.current?.title); assertTrue(nodes().says("ON AIR"))
        press("Keep the station on air"); assertEquals(listOf(names[0]), a.library.data.value.stations.map { it.title }); press("Remove the station on air"); assertTrue(a.library.data.value.stations.isEmpty())
        press("Keep this station"); assertEquals(1, a.library.data.value.stations.size)
        hold("radio:" + Radio.filterQuery("", "news", "", "IN", false, 0, true), Radio.Found(stations(3))); press("News"); assertTrue(nodes().says("Near you · News")); press("News"); assertTrue(nodes().says("More near you")) } }

    /** The needle leads from station to station, and a preset back to a kept one. */
    @Test fun theNeedleTunes() = runBlocking(Dispatchers.Main) { val l = stations(); open(Form.Phone, 412, 915, "tune", set = { it.library.station(l[9].track); it.nav.open = true }) { a, nodes, run ->
        suspend fun press(x: String) { val n = nodes().key(x); assertNotNull(x, n); n!!.config[SemanticsActions.OnClick].action!!.invoke(); run() }; fun now() = a.player.queue.value.current?.title
        assertNotNull(nodes().key("93.5 FM")); val tuner = nodes().key("Tuner")!!; assertEquals(names[2], tuner.config[SemanticsProperties.StateDescription])
        tuner.config[SemanticsActions.SetProgress].action!!.invoke(5f); run(); assertEquals(names[5], now()); press("Next"); assertEquals(names[6], now()); press("Previous"); assertEquals(names[5], now())
        press("Preset 1, ${names[9]}"); assertEquals(names[9], now()); press("Stations"); assertEquals("queue", a.nav.side); press("Play ${names[1]}"); assertEquals(names[1], now()) } }

    /** Without the register there are still stations: the answer of last time, and the list in the app. */
    @Test fun thereIsAlwaysAList() { Radio.packed = { RadioTest::class.java.getResourceAsStream("/raw/stations.bin") }; val near = Radio.packed(Radio.popularIn("IN")); assertTrue("${near.size}", near.size > 90); assertTrue(near.all { it.track.artist.startsWith("India") && it.track.id.startsWith("https") && it.plays == 0L })
        assertEquals(100, Radio.packed(Radio.filterQuery("", "", "", "", false, 0, true)).size); assertTrue(Radio.packed(Radio.filterQuery("mirchi", "", "", "", false, 0, true)).all { it.track.title.contains("mirchi", true) }); assertTrue(Radio.packed(Radio.filterQuery("", "jazz", "", "", false, 3, false)).isNotEmpty()) }

    @Test fun aFrequencyComesFromTheNameOnly() { for ((n, f) in listOf("Radio City 91.1" to ("91.1" to "FM"), "Red FM 93,5" to ("93.5" to "FM"), "98 FM" to ("98.0" to "FM"), "WNYC 820 AM" to ("820" to "AM"), "Radio 2000" to null, "Hits 90s" to null, "Radio 128 kbps" to null, "Kiss FM" to null, "Hits of the 90 FM" to ("90.0" to "FM"), "100.5.1 test" to null, "AM 1010 news" to ("1010" to "AM"), "FM 2 Classic" to null)) assertEquals(n, f, Radio.frequency(n)) }

    private fun serve(f: (com.sun.net.httpserver.HttpExchange) -> Unit) = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply { executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }; createContext("/") { x -> runCatching { f(x) }; x.close() }; start() }
    private fun air(x: com.sun.net.httpserver.HttpExchange) { val u = x.requestURI.path
        fun head(kind: String, code: Int = 200) { x.responseHeaders["Content-Type"] = kind; x.sendResponseHeaders(code, 0) }
        when (u) { "/live" -> { x.responseHeaders["icy-name"] = "Garden Radio"; x.responseHeaders["icy-br"] = "128"; head("audio/mpeg"); /* A stream has no end. */ while (true) { x.responseBody.write(ByteArray(4096)); Thread.sleep(20) } }
            "/a.pls" -> { head("audio/x-scpls"); x.responseBody.write("[playlist]\nNumberOfEntries=1\nFile1=/live\n".toByteArray()) }; "/a.m3u" -> { head("audio/x-mpegurl"); x.responseBody.write("#EXTM3U\n#EXTINF:-1,Garden\nlive\n".toByteArray()) }
            "/hls" -> { head("application/vnd.apple.mpegurl"); x.responseBody.write("#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:6,\na.ts\n".toByteArray()) }; "/round.m3u" -> { head("audio/x-mpegurl"); x.responseBody.write("round.m3u".toByteArray()) }
            "/;" -> head("audio/aac"); "/", "/about" -> { head("text/html"); x.responseBody.write("<html>".toByteArray()) }; "/picture" -> head("image/png"); else -> head("text/plain", 404) } }

    /** A typed address: streams, lists that point to them, and all that is no station. */
    @Test fun anAddressIsHeardFirst() { val s = serve(::air); val at = "http://127.0.0.1:${s.address.port}"
        fun hear(x: String) = runBlocking { Radio.hear(x) }
        fun no(x: String) = try { hear(x); fail(x); "" } catch (e: Exception) { plain(e, "nothing") }
        try { val a = hear("  $at/live "); assertEquals("$at/live", a.url); assertEquals("Garden Radio", a.name); assertEquals("MP3 128 kbps", a.quality)
            for (l in listOf("/a.pls", "/a.m3u")) assertEquals(l, "$at/live", hear(at + l).url); assertEquals("HLS", hear("$at/hls").quality); assertEquals("$at/hls", hear("$at/hls").url); assertEquals("without a beginning", "$at/live", hear("127.0.0.1:${s.address.port}/live").url); assertEquals("the sound behind the page", "$at/;", hear("$at/").url)
            assertTrue(no("$at/about").startsWith("This is a web page")); assertTrue(no("$at/picture").startsWith("There is no radio stream")); assertTrue(no("$at/gone").contains("404")); assertTrue(no("$at/round.m3u").contains("lists")); assertTrue(no("my station").startsWith("That isn't a full address")); assertTrue(no("file:///etc/passwd").startsWith("That isn't a full address"))
        } finally { s.stop(0) } }

    /** From the sheet to the air: typed, heard, kept and played; then renamed, let go of and brought back. */
    @Test fun aStationIsAddedByHand() = runBlocking(Dispatchers.Main) { val s = serve(::air); val at = "http://127.0.0.1:${s.address.port}"; try { open(Form.Phone, 412, 1700, "add", live = false) { a, nodes, run ->
        suspend fun press(x: String) { val n = nodes().key(x) ?: nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == x } == true }.let { n -> generateSequence(n) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null } }; assertNotNull(x, n); n!!.config[SemanticsActions.OnClick].action!!.invoke(); run() }
        suspend fun type(x: String, t: String) { val n = nodes().filter { it.config.getOrNull(SemanticsActions.SetText) != null }.key(x); assertNotNull(x, n); n!!.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString(t)); run() }
        fun kept() = a.library.data.value.stations.map { it.title }
        press("Add a station"); type("Stream address", "$at/about"); press("Add and play"); run(); assertTrue(kept().isEmpty()); assertTrue(nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("This is a web page") } == true })
        type("Stream address", "$at/a.pls"); press("Add and play"); run(); assertEquals(listOf("Garden Radio"), kept()); assertEquals("$at/live", a.player.queue.value.current?.id); assertTrue(nodes().says("Your stations"))
        val t = a.library.data.value.stations.single(); assertTrue(Radio.mine(t)); assertEquals("nobody else is asked for it", t.id, Radio.another(t))
        a.library.ownStation(t.copy(title = "My garden"), t); run(); assertEquals(listOf("My garden"), kept())
        keepStation(a, a.library.data.value.stations.single()) {}; assertTrue(kept().isEmpty()); a.toasts.last().undo!!.invoke(); assertEquals(listOf("My garden"), kept()) } } finally { s.stop(0) } }

    /** The long list of countries is searched, by name, by an everyday word and without accents. */
    @Test fun aCountryIsFoundByTyping() = runBlocking(Dispatchers.Main) { val l = listOf("All", "Guinea", "India", "British Indian Ocean Territory", "Côte d’Ivoire", "Papua New Guinea", "United States"); assertEquals(listOf("India", "British Indian Ocean Territory"), found("ind", l).map { l[it] }); assertEquals(listOf("Guinea", "Papua New Guinea"), found("GUINEA ", l).map { l[it] }); assertEquals(listOf(4), found("cote", l)); assertEquals(listOf(6), found("usa", l, l.map { if (it == "United States") listOf("US", "USA") else emptyList() })); assertEquals(l.indices.toList(), found(" ", l)); assertTrue(found("zz", l).isEmpty())
        open(Form.Phone, 412, 915, "pick", live = false, start = null) { a, nodes, run -> suspend fun press(x: String) { val n = nodes().key(x) ?: nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == x } == true }.let { n -> generateSequence(n) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null } }; assertNotNull(x, n); n!!.config[SemanticsActions.OnClick].action!!.invoke(); run() }
            press("Station filters"); press("Near you · IN"); assertTrue("it opens at the chosen one", nodes().says("India")); val f = nodes().filter { it.config.getOrNull(SemanticsActions.SetText) != null }.key("Search")!!
            f.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("uk")); run(); assertTrue(nodes().says("United Kingdom")); assertFalse(nodes().says("Albania")); press("United Kingdom"); assertFalse(a.nav.menu); assertTrue(nodes().says("United Kingdom")) } }

    /** Only what the register says: no count where it has none, and the short name of a country. */
    @Test fun theRegisterIsReadAsItIs() { fun read(s: String) = Radio.station(Json.parseToJsonElement(s))
        val a = read("""{"url_resolved":"https://x/1","name":" One ","countrycode":"GB","country":"The United Kingdom Of Great Britain And Northern Ireland","state":"","language":"english,welsh","tags":"news,talk","codec":"MP3","bitrate":128,"clickcount":321,"favicon":"http://x/a.png"}""")!!
        assertEquals("One", a.track.title); assertEquals("United Kingdom • English • News", a.track.artist); assertEquals(321L, a.plays); assertEquals("United Kingdom", a.place); assertEquals("MP3 128 kbps", a.track.quality); assertNull(a.track.art)
        val b = read("""{"url_resolved":"https://x/2","name":"Two","codec":"FLAC","bitrate":0}""")!!; assertEquals(0L, b.plays); assertNull(b.place); assertEquals("Radio", b.track.artist); assertTrue(b.track.lossless)
        assertNull(read("""{"url_resolved":"","name":"Three"}""")) }
}
