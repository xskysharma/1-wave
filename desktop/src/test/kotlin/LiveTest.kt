package app.bbmplay

import app.bbmplay.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Asks the real services. Needs the internet. */
class LiveTest {
    private fun say(f: Feed) { println("  next=${f.next?.take(12)} chips=${f.chips.map { it.title }} moods=${f.moods.map { it.first to it.second.size }}"); f.shelves.forEach { s -> println("  [${s.title}] ${s.entries.size} more=${s.more?.browse} :: " + s.entries.take(2).joinToString(" | ") { e -> when (e) { is Song -> e.track.run { "$title ~ $artist ~ ${album?.name} ~ $seconds ~ v=$video ~ ${e.rank}" }; is Tile -> e.card.run { "$kind $title ~ $subtitle" } } }) } }
    @Test fun home() = runBlocking { YtMusic.region = "IN"; val f = YtMusic.home(); say(f); assertTrue(f.shelves.isNotEmpty()); say(YtMusic.feedMore(f.next!!)) }
    @Test fun homeGoesOn() = runBlocking { YtMusic.region = "IN"; val f = YtMusic.home(); println("next: ${f.next?.take(20)}"); val g = YtMusic.feedMore(f.next!!); say(g); assertTrue(g.shelves.isNotEmpty()) }
    @Test fun explore() = runBlocking { val f = YtMusic.explore(); say(f); assertTrue(f.moods.isNotEmpty()); val c = YtMusic.charts(); say(c); assertTrue(c.shelves.any { it.entries.size > 9 }); val m = YtMusic.moods(); say(m); say(YtMusic.page(m.moods[1].second[3].let { More(it.browse, it.params) })) ; say(YtMusic.newReleases()) }
    @Test fun search() = runBlocking {
        val r = YtMusic.search("the weeknd blinding lights", SearchKind.All); println("top ${r.top}"); r.entries.take(6).forEach(::println); assertNotNull(r.top)
        for (k in SearchKind.entries.drop(1)) { val x = YtMusic.search("arijit singh", k); println("$k ${x.entries.size} next=${x.next != null} ${x.entries.firstOrNull()}"); assertTrue("$k", x.entries.size > 5) }
        val s = YtMusic.search("arijit singh", SearchKind.Songs); val m = YtMusic.searchMore(s.next!!); println("more ${m.entries.size} ${m.next != null}"); assertTrue(m.entries.isNotEmpty())
        println(YtMusic.suggest("arij")); println(YtMusic.match("BbY WOW", "KAROL G, Judeline, rusowsky", 225))
    }
    @Test fun pages() = runBlocking {
        val a = YtMusic.artist("UClYV6hHlupm_S_ObS1W-DYw"); println("${a.card} ${a.listeners} radio=${a.radio} all=${a.allSongs} ${a.about?.take(60)}"); a.top.forEach(::println); say(Feed(a.shelves)); assertTrue(a.top.size > 3)
        val album = a.shelves.flatMap { it.entries }.filterIsInstance<Tile>().first { it.card.kind == Kind.Album }.card
        val c = YtMusic.collection(album); println("${c.card} facts=${c.facts} by=${c.by} next=${c.next != null}"); c.tracks.take(3).forEach(::println); assertTrue(c.tracks.isNotEmpty()); assertTrue(c.tracks.all { it.seconds > 0 && it.artist.isNotEmpty() && it.art != null })
        val all = YtMusic.collection(Card(Kind.Playlist, a.allSongs!!.browse, "", params = a.allSongs!!.params)); println("all songs ${all.tracks.size} next=${all.next != null}"); all.next?.let { println("+" + YtMusic.collectionMore(it).first.size) }
        val r = YtMusic.radio("4NRXx6U8ABQ"); println("radio ${r.tracks.size} related=${r.related}"); assertTrue(r.tracks.size > 20); println("+" + YtMusic.radioMore(r.next!!).tracks.size); say(YtMusic.related(r.related!!))
    }
    /** Songs as they come from links, videos and queues: without a length, with an odd one, with the singer in the title. */
    @Test fun lyricsNeverAnswerWithAnError() = runBlocking { val d = java.nio.file.Files.createTempDirectory("words").toFile(); Net.cacheDir = d
        fun t(id: String, n: String, by: List<String>, s: Int) = Track(id, n, by.map { Ref(it) }, seconds = s)
        for ((x, timed) in listOf(t("a1", "Alfaaz", listOf("Hamza Malik", "Zain Zohaib"), 0) to true, t("a2", "Alfaaz", listOf("Hamza Malik", "Zain Zohaib"), 183) to true, t("a3", "Hamza Malik - Alfaaz (Official Video)", listOf("Some Channel"), 184) to true, t("a4", "Alfaaz", listOf("Hamza Malik"), 9000) to true, t("a5", "Alfaaz", listOf("Zain Zohaib", "Hamza Malik"), 184) to true, t("a6", "", listOf(""), 0) to false, t("a7", "zzqqxx nothing like it", listOf("Nobody Atall"), 100) to false)) {
            val l = LyricsFinder.find(x); println("LYRICS ${x.title} by ${x.artist}, ${x.seconds} s: ${l?.source} synced ${l?.synced}, ${l?.lines?.size} lines"); assertEquals(x.toString(), timed, l?.synced == true) }
        assertEquals("two with a known length are kept on the device, and none of the others", 3, java.io.File(d, "lyrics").listFiles()!!.size)
        // After a restart they come from the device and not from the net: what is written there is what one gets.
        val one = t("a2", "Alfaaz", listOf("Hamza Malik", "Zain Zohaib"), 183); java.io.File(d, "lyrics").listFiles()!!.forEach { it.writeText(it.readText().replace("LRCLIB", "from the device")) }; (LyricsFinder::class.java.getDeclaredField("kept").apply { isAccessible = true }.get(LyricsFinder) as MutableMap<*, *>).clear(); assertEquals("from the device", LyricsFinder.find(one)!!.source)
        val y = YtMusic.lyrics("fJ9rUzIMcZQ"); println("SPARE ${y?.take(60)}"); assertTrue(y != null && y.length > 100) }
    @Test fun lyrics() = runBlocking { val l = LyricsFinder.find(Track("x", "Blinding Lights (Official Video)", listOf(Ref("The Weeknd")), seconds = 200))!!; println("${l.byWord} ${l.lines.take(3)}"); assertTrue(l.synced && l.byWord); assertTrue(l.lines.zipWithNext().all { (a, b) -> a.start <= b.start }); println(LyricsFinder.find(Track("x", "Kesariya", listOf(Ref("Arijit Singh")), seconds = 268))?.lines?.take(3)) }
    @Test fun lossless() = runBlocking { for (p in Concerts.Pick.entries) { val s = Concerts.shelf(p, 4); println(s); assertTrue(p.name, s.entries.isNotEmpty()) }; val c = Concerts.open((Concerts.shelf(Concerts.Pick.Loved, 1).entries[0] as Tile).card); println("${c.card} ${c.facts}"); c.tracks.take(3).forEach(::println); assertTrue(c.tracks[0].lossless); println(Concerts.search("grateful dead").take(2)) }
    @Test fun radio() = runBlocking { val l = Radio.lossless(); println(l.size); l.take(5).forEach(::println); assertTrue(l.all { it.lossless }); println(Radio.near("IN").take(3)) }
    @Test fun headphones() = runBlocking { val all = AutoEq.all(); println(all.size); assertTrue(all.size > 4000); for (n in listOf("Sony WH-1000XM4", "Apple AirPods Pro", "Samsung Galaxy Buds")) { val p = all.first { it.name.startsWith(n) }; println("$p ${AutoEq.load(p)}") } }
}
