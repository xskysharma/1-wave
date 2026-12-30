package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.ui.studioSafe
import app.bbmplay.data.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SoundTest {
    @Test fun seekGestureRespectsTrackBoundaries() {
        assertEquals(0L, app.bbmplay.ui.jumpTarget(2500L, 60000L, false))
        assertEquals(60000L, app.bbmplay.ui.jumpTarget(55000L, 60000L, true))
        assertEquals(40000L, app.bbmplay.ui.jumpTarget(30000L, 60000L, true))
        assertEquals(20000L, app.bbmplay.ui.jumpTarget(30000L, 60000L, false))
        assertNull(app.bbmplay.ui.jumpTarget(1000L, 0L, false))
    }
    @Test fun localGroupingAndPlaylistNames() {
        val a = Track("a", "Echo", listOf(Ref("One"), Ref("Two")), Ref("Day"), quality = "FLAC 24-bit")
        val b = Track("b", "Bird", listOf(Ref("Two")), Ref("Night"), quality = "MP3")
        val names = playlistTitles(listOf(Playlist("1", "Search", listOf(a)), Playlist("2", "Search", listOf(a))))
        assertEquals(2, names.values.toSet().size)
        assertFalse("Search" in names.values)
        val exact = Playlist("1", "Search", listOf(a,b))
        val reversed = Playlist("3", "Search", listOf(b,a))
        val saved = listOf(exact, exact.copy(id = "2"), reversed)
        assertEquals(listOf(exact, reversed), distinctQueues(saved))
        assertEquals(3, saved.size)
        val platform = Shots.Fake(Form.Desk, kotlin.io.path.createTempDirectory().toFile())
        val songs = listOf(a,b)
        val picks = app.bbmplay.ui.SongPicks()
        picks.toggle(b)
        picks.toggle(a)
        assertEquals(songs, picks.ordered(songs))
        picks.toggle(a)
        assertEquals(listOf(b), picks.ordered(songs))
        picks.clear()
        assertTrue(picks.chosen.isEmpty())
        assertEquals(listOf(b,a), app.bbmplay.ui.deviceView(platform,songs,2,"Two","",0,1).songs)
        assertEquals(listOf(a), app.bbmplay.ui.deviceView(platform,songs,1,"Day","echo",2,0).songs)
        assertEquals(emptyList<Track>(), app.bbmplay.ui.deviceView(platform,songs,1,"Night","",2,0).songs)
    }

    @Test fun savedCopiesAreCombinedWithoutLosingASong() {
        fun s(i: Int) = Track("s$i", "Song $i")
        val first = Track("s0", "Beliya")
        val long = Playlist("1", "Search", listOf(first) + (1..55).map(::s)); val short = Playlist("2", "Beliya mix", listOf(first) + (30..80).map(::s), imported = true)
        val exact = long.copy(id = "3"); val other = Playlist("4", "Beliya mix", listOf(s(900), s(901))); val empty = Playlist("5", "New"); val empty2 = Playlist("6", "New")
        val all = listOf(short, long, other, exact, empty, empty2)
        val (lists, put) = combineCopies(all)
        assertEquals(listOf("1", "4", "5", "6"), lists.map { it.id }); assertEquals("Beliya mix", lists[0].name); assertTrue(lists[0].imported)
        assertEquals((long.tracks + short.tracks).map { it.id }.toSet(), lists[0].tracks.map { it.id }.toSet()); assertEquals(81, lists[0].tracks.size)
        assertEquals(long.tracks, lists[0].tracks.take(56))
        // Undone, everything is as it was, and what was added meanwhile stays.
        val later = lists.map { if (it.id == "1") it.copy(tracks = it.tracks + s(500)) else it }
        val back = separate(later, put); assertEquals(all.map { it.id }.toSet(), back.map { it.id }.toSet()); assertEquals(short, back.first { it.id == "2" }); assertEquals(long.tracks + s(500), back.first { it.id == "1" }.tracks)
        assertEquals(listOf(long, exact), combineCopies(listOf(long, exact)) { it.id == "9" }.first)
    }
    @Test fun libraryCombinesOnceAndLikesComeBack() {
        val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Track("a", "A"); val b = Track("b", "B"); val c = Track("c", "C")
        java.io.File(dir, "library.json").writeText("""{"playlists":[{"id":"1","name":"Mix","tracks":[{"id":"a","title":"A"},{"id":"b","title":"B"}]},{"id":"2","name":"Mix","tracks":[{"id":"a","title":"A"},{"id":"c","title":"C"}]}]}""")
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO); val l = Library(dir, scope)
        assertEquals(listOf(listOf(a, b, c)), l.data.value.playlists.map { it.tracks }); l.separateCombined(); l.save()
        assertEquals(2, Library(dir, scope).data.value.playlists.size)
        l.like(b); l.like(a); val before = l.data.value.liked; l.unlike(setOf("a", "b")); assertTrue(l.data.value.liked.isEmpty()); l.like(c); l.relike(before); assertEquals(listOf(c, a, b), l.data.value.liked)
        l.delete(setOf("1", "2")); assertTrue(l.data.value.playlists.isEmpty())
    }
    @Test fun songsMoveToAnyPlace() {
        val l = app.bbmplay.ui.moved(1000, listOf(399, 9), 1); assertEquals(listOf(0, 399, 9, 1), l.take(4)); assertEquals(1000, l.toSet().size)
        assertEquals(listOf(1, 2, 0), app.bbmplay.ui.moved(3, listOf(0), 99)); assertEquals(listOf(2, 0, 1), app.bbmplay.ui.moved(3, listOf(2), 0))
        val songs = List(1000) { Track("$it", "Song ${it + 1}") }; assertEquals(399, app.bbmplay.ui.findQueued(songs, "400").first()); assertEquals(1000, app.bbmplay.ui.findQueued(songs, " ").size)
    }

    @Test fun nativeOrderMatchesJvm() {
        val keys = List(10000) { listOf("", "द", "Z", "a", "🙂", "a")[it % 6] }
        if (javaClass.getResource("/native/" + System.mapLibraryName("wave_sort")) != null) {
            assertEquals(keys.indices.sortedBy { keys[it] }, LocalOrder.sort(keys)?.toList())
        }
    }

    @Test fun equaliserAlwaysHasOneValuePerBand() {
        val original = SoundSettings(sliders = Presets.equaliser.getValue("Rock"))
        assertSame(original, original.studioSafe())
        val partial = original.copy(sliders = listOf(20f, Float.NaN, -22f, 0.5f)).studioSafe()
        assertEquals(listOf(12f, 0f, -12f, 0.5f) + List(6) { 0f }, partial.sliders)
        val extra = original.copy(sliders = original.sliders + 5f).studioSafe()
        assertEquals(original, extra)
        assertTrue(extra.response(160).all { it.isFinite() })
    }

    private val rate = 48_000
    private fun tone(hz: Double, amp: Double = 0.1, sec: Double = 1.0) = FloatArray((rate * sec).toInt() * 2) { i -> (amp * sin(2 * PI * hz * (i / 2) / rate)).toFloat() }
    private fun level(b: FloatArray, from: Int = b.size / 2): Double { var s = 0.0; for (i in from until b.size) s += b[i] * b[i]; return 10 * log10(s / (b.size - from)) }

    @Test fun untouchedWhenFlat() { val a = tone(997.0, 0.9); val b = a.copyOf(); Dsp(rate).apply { set(SoundSettings()) }.run(b, b.size / 2); assertArrayEquals(a, b, 0f) }
    @Test fun slidersDoWhatTheySay() {
        for ((i, hz) in SoundSettings.HZ.withIndex()) for (g in listOf(-6f, 6f)) { val s = SoundSettings(sliders = List(10) { if (it == i) g else 0f })
            val a = tone(hz.toDouble()); val b = a.copyOf(); Dsp(rate).apply { set(s) }.run(b, b.size / 2); assertEquals("$hz", g.toDouble(), level(b) - level(a), 0.35) }
    }
    @Test fun theDrawnCurveIsTheHeardOne() { val s = SoundSettings(bass = 0.7f, clarity = 0.5f, sliders = Presets.equaliser["Rock"]!!); val r = s.response(200)
        for (hz in listOf(60.0, 400.0, 3000.0, 12000.0)) { val a = tone(hz, 0.03); val b = a.copyOf(); Dsp(rate).apply { set(s) }.run(b, b.size / 2); val i = (ln(hz / 20) / ln(1000.0) * 199).roundToInt(); assertEquals("$hz", r[i].toDouble(), level(b) - level(a), 0.5) } }
    @Test fun neverCrackles() { val s = SoundSettings(sliders = List(10) { 12f }, bass = 1f, clarity = 1f, width = 1f, room = 1f, orbit = true); val b = tone(80.0, 0.99, 2.0); Dsp(rate).apply { set(s); level = 2.0 }.run(b, b.size / 2); assertTrue("${b.maxOf { abs(it) }}", b.all { abs(it) <= 0.986f && !it.isNaN() }) }
    @Test fun singTakesTheMiddleOut() { val a = tone(1000.0); val b = a.copyOf(); Dsp(rate).apply { set(SoundSettings(sing = true)) }.run(b, b.size / 2); assertTrue(level(b) - level(a) < -20) }
    /** The ITU's own reference: a 997 Hz tone at -20 dBFS in both channels reads -20 LUFS. */
    @Test fun loudnessIsMeasuredRight() { val b = tone(997.0, 0.1, 6.0); val d = Dsp(rate).apply { set(SoundSettings()) }; d.run(b, b.size / 2); assertEquals(-20.0, d.loudness.value()!!, 0.6) }
    @Test fun barsRiseWhereTheToneIs() { Meter.watchers.incrementAndGet(); val b = tone(2000.0, 0.5, 0.2); Meter.feed(b, b.size / 2, rate); val o = FloatArray(32); Meter.bars(o); val top = o.indices.maxBy { o[it] }; assertEquals(ln(2000 / 40.0) / ln(350.0) * 32, top.toDouble(), 1.6); Meter.watchers.decrementAndGet() }
    @Test fun readsLyrics() {
        val l = LyricsFinder.lrc("[00:10.50]<00:10.50>Hello <00:11.00>world\n[00:12.00]Next [00:20]"); assertEquals(10_500, l[0].start); assertEquals("Hello world", l[0].text); assertEquals(2, l[0].words.size)
        val w = LyricsFinder.words("version: \"1.0\"\nlines:\n- text: \"I been \"\n  start_ms: 100\n  end_ms: 900\n  words:\n  - text: \"I \"\n    start_ms: 100\n    end_ms: 200\n  - text: 'don''t'\n    start_ms: 200\n    end_ms: 900\nplain: x"); assertEquals(1, w.size); assertEquals(100L, w[0].start); assertEquals("don't", w[0].words[1].text); assertEquals(900L, w[0].words[1].end)
    }
    @Test fun readsEqualiserTexts() { val c = AutoEq.parse("Preamp: -6.3 dB\nFilter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70\nFilter 2: ON PK Fc 2000 Hz Gain -3 dB Q 1.4\nFilter 3: OFF PK Fc 1 Hz Gain 1 dB Q 1", "x"); assertEquals(-6.3f, c.preamp); assertEquals(2, c.bands.size); assertEquals(BandType.LowShelf, c.bands[0].type) }
    @Test fun readsLists() = kotlinx.coroutines.runBlocking { assertEquals(Import.Wanted("Kesariya", "Arijit Singh", 0), Import.read("Arijit Singh - Kesariya\nAdele - Hello").wanted[0]); assertEquals(200, Import.read("Track Name,Artist Name(s),Track Duration (ms)\n\"A, B\",C,200000").wanted[0].seconds) }
}
