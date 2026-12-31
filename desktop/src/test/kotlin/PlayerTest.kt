package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The queue while a song is still being fetched. */
class PlayerTest {
    private class Deaf : Engine { override var listener: Engine.Listener? = null; var at = 0L; var on = false; val got = ArrayList<Pair<String, Long>>()
        override val playing get() = on; override val waiting = false; override val positionMs get() = at; override val durationMs = 200_000L; override val bufferedMs = 90_000L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { if (p != null) got += p.track.id to startMs; at = startMs; on = play && p != null }
        override fun next(p: Playable?) {}; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { at = ms }; override fun volume(v: Float) {}; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {} }
    private val a = Track("a", "A", seconds = 200, source = Source.File); private val b = Track("b", "B", seconds = 100, source = Source.File)
    private val asked = ArrayList<Pair<String, String?>>()
    /** What YouTube Music would answer: each part holds five songs. */
    private var answer: (Int) -> List<Track> = { n -> List(5) { Track("more$n-$it", "More $n $it", listOf(Ref("X$it")), seconds = 200) } }
    private val tube = List(3) { Track("t$it", "T$it", listOf(Ref("S")), seconds = 200) }
    private var lib: Library? = null
    private fun with(f: suspend (Player, Deaf, () -> Unit) -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val dir = File(System.getProperty("java.io.tmpdir"), "player${System.nanoTime()}"); val e = Deaf(); var gate = CompletableDeferred<Unit>()
        val p = Player(e, s, Library(dir, CoroutineScope(Dispatchers.IO)).also { lib = it }, { t, _ -> gate.await(); Stream("/x/${t.id}", "FLAC") }).also { it.similar = { id, more -> asked += id to more; YtMusic.Station(answer(asked.size), "n${asked.size}", null) } }; f(p, e) { gate.complete(Unit); gate = CompletableDeferred() }; s.cancel(); dir.deleteRecursively(); Unit }
    private suspend fun settle() = delay(60)

    @Test fun selectedSongsExcludeRadioAndKeepDuplicates() = with { p, e, open ->
        p.play(listOf(a, b))
        p.cycleRepeat()
        p.add(listOf(b, a, b))
        p.playQueued()
        settle(); open(); settle()
        assertEquals(listOf(b, a, b), p.queue.value.tracks)
        assertEquals(Repeat.Off, p.queue.value.repeat)
        assertTrue(p.queue.value.once)
        assertEquals(b, p.queue.value.current)
        p.playQueued(2)
        settle(); open(); settle()
        e.at = 200_000; e.on = false; p.ended(); settle()
        assertFalse(p.state.value.playing)
        assertEquals(2, p.queue.value.index)
    }

    @Test fun changesToTheQueuedSongsAreHeardAtOnce() = with { p, _, open ->
        val l = List(6) { Track("$it", "$it", seconds = 200, source = Source.File) }; fun ids() = p.queue.value.tracks.joinToString("") { it.id }
        p.add(l); p.playQueued(2); settle(); open(); settle()
        p.arrangeQueued(listOf(0, 5, 1, 2, 3, 4)); assertEquals("051234", ids()); assertEquals("2", p.queue.value.current?.id)
        // The song that plays is taken off the list: it plays on, and later changes still count.
        p.arrangeQueued(listOf(0, 1, 2, 4, 5)); assertEquals("051234", ids()); assertEquals("2", p.queue.value.current?.id)
        p.arrangeQueued(listOf(0, 1, 2, 4)); assertEquals("05124", ids()); assertEquals("2", p.queue.value.current?.id)
        // Another list plays: it is left alone.
        p.play(listOf(a, b)); p.arrangeQueued(listOf(3, 2, 1, 0)); assertEquals("ab", ids())
        p.play(l, 0, QUEUED); p.arrangeQueued(listOf(0)); assertEquals("012345", ids())
    }

    @Test fun prematureEndRetriesSameSongThenWaitsForUser() = with { p, e, open ->
        p.play(listOf(a, b)); settle(); open(); settle()
        e.at = 41_000; e.on = false; p.ended(); settle(); open(); settle()
        assertEquals("a" to 41_000L, e.got.last())
        e.at = 41_100; e.on = false; p.ended(); settle()
        assertEquals(0, p.queue.value.index)
        assertEquals(41_100L, p.positionMs)
        assertNotNull(p.state.value.error)
        p.next(); settle(); open(); settle()
        assertEquals("b" to 0L, e.got.last())
    }

    @Test fun aResetPlaybackClockCannotAdvanceTheQueue() = with { p, e, open ->
        p.play(listOf(a,b)); settle(); open(); settle()
        p.seek(47_000); e.at = 0; e.on = false; p.ended(); settle(); open(); settle()
        assertEquals("a" to 47_000L, e.got.last())
        e.at = 200_000; e.on = false; p.ended(); settle(); open(); settle()
        assertEquals("b" to 0L, e.got.last())
    }

    @Test fun shortNetworkResponseIsNotTheTrackLength() {
        val song = a.copy(source = Source.YouTube)
        assertTrue(song.interrupted(34_000, 34_000))
        assertFalse(song.interrupted(199_500, 200_000))
        assertTrue(song.copy(source = Source.Radio).interrupted(200_000, 200_000))
        assertEquals("Mera Yaar", LyricsFinder.clean("Mera Yaar (From \"Lekh\")"))
        assertNull(LyricsFinder.textLyrics("<html>Unavailable</html>", "test"))
        assertEquals(2, LyricsFinder.textLyrics("first\nsecond", "test")?.lines?.size)
    }
    @Test fun showsTheNewSongWhileItLoads() = with { p, e, open -> p.play(listOf(a, b)); settle(); open(); settle(); e.at = 150_000; p.next(); settle(); assertEquals(0L, p.positionMs); assertEquals(100_000L, p.durationMs); assertEquals(0L, p.bufferedMs); open(); settle(); assertEquals("b" to 0L, e.got.last()); assertEquals(200_000L, p.durationMs) }
    @Test fun atTheEndItCanBePlayedAgain() = with { p, e, open -> p.play(listOf(a.copy(source = Source.YouTube))); settle(); open(); settle(); e.at = 200_000; e.on = false; p.ended(); settle(); assertFalse(p.state.value.playing); p.resume(); settle(); open(); settle(); assertEquals(2, e.got.size) }
    @Test fun pauseWhileLoadingKeepsThePlace() = with { p, e, open -> p.play(listOf(a)); settle(); p.seek(70_000); p.pause(); assertEquals(70_000L, p.positionMs); assertFalse(p.state.value.playing); p.resume(); settle(); assertEquals(70_000L, p.positionMs); open(); settle(); assertEquals("a" to 70_000L, e.got.last()); assertTrue(p.state.value.playing) }
    @Test fun aTapOnTheBarWhileLoadingCounts() = with { p, e, open -> p.play(listOf(a, b)); settle(); p.seek(42_000); open(); settle(); assertEquals("a" to 42_000L, e.got.single()) }

    private suspend fun Player.toEnd(e: Deaf, open: () -> Unit) { repeat(queue.value.tracks.size + 2) { e.at = 200_000; e.on = false; ended(); settle(); open(); settle() } }

    /** The reported fault: a playlist went on with songs that are not in it. */
    @Test fun aChosenListPlaysOnlyItsOwnSongs() = with { p, e, open ->
        p.play(tube, 0, "Gym"); settle(); open(); settle(); p.toEnd(e, open)
        assertEquals(tube, p.queue.value.tracks); assertEquals(2, p.queue.value.index); assertFalse(p.state.value.playing)
        var said = 0; p.last = { said++ }; p.next(); settle(); assertEquals(1, said); assertEquals(tube, p.queue.value.tracks)
        // Shuffled, and with a repeat that was taken back.
        p.play(tube, 0, "Gym", shuffle = true); settle(); open(); settle(); repeat(3) { p.cycleRepeat() }; p.toggleShuffle(); p.toEnd(e, open)
        assertEquals(tube.toSet(), p.queue.value.tracks.toSet()); assertTrue(asked.isEmpty())
        // A single song in a playlist is a list, too.
        p.play(tube.take(1), 0, "One"); settle(); open(); settle(); p.toEnd(e, open); assertEquals(1, p.queue.value.tracks.size); assertTrue(asked.isEmpty())
    }
    @Test fun aRestoredListStaysAsItWas() = runBlocking { val dir = File(System.getProperty("java.io.tmpdir"), "restored${System.nanoTime()}"); val s = CoroutineScope(coroutineContext + Job())
        // Written by an older version, which knew nothing of open queues.
        dir.mkdirs(); File(dir, "library.json").writeText(json.encodeToString(LibraryData.serializer(), LibraryData(queue = tube, queueIndex = 2, queueFrom = "Gym")).replace(Regex(",?\"queueOpen\":\\w+"), ""))
        val e = Deaf(); val p = Player(e, s, Library(dir, CoroutineScope(Dispatchers.IO)), { t, _ -> Stream("/x/${t.id}", "FLAC") }).also { it.similar = { id, more -> asked += id to more; YtMusic.Station(answer(1), null, null) } }
        p.resume(); settle(); assertTrue(p.state.value.playing); p.toEnd(e) {}; assertEquals(tube, p.queue.value.tracks); assertTrue(asked.isEmpty()); s.cancel(); dir.deleteRecursively(); Unit }
    @Test fun stationsAndSingleSongsGoOn() = with { p, _, open ->
        p.playRadio(tube[0]); settle(); open(); settle(); assertEquals(6, p.queue.value.tracks.size); assertTrue(p.queue.value.open)
        p.playSong(tube[1], "Search"); settle(); open(); settle(); assertEquals(6, p.queue.value.tracks.size)
        lib!!.settings { it.copy(autoplay = false) }; asked.clear(); p.playSong(tube[1], "Search"); settle(); open(); settle(); assertEquals(1, p.queue.value.tracks.size); assertTrue(asked.isEmpty())
    }
    @Test fun whoWantsItGetsMoreAfterAList() = with { p, e, open ->
        p.play(tube, 2, "Gym"); settle(); open(); settle(); assertEquals(3, p.queue.value.tracks.size)
        p.goOn(true); settle(); assertEquals(8, p.queue.value.tracks.size)
        // Taken back, what came by itself goes; the list is whole.
        p.goOn(false); settle(); assertEquals(tube, p.queue.value.tracks); p.toEnd(e, open); assertEquals(tube, p.queue.value.tracks)
        lib!!.settings { it.copy(listsGoOn = true) }; p.play(tube, 2, "Gym"); settle(); open(); settle(); assertEquals(8, p.queue.value.tracks.size)
    }
    @Test fun theRestOfALongListIsAddedToThatListOnly() = with { p, _, open ->
        p.play(tube, 0, "Long"); val turn = p.turn; settle(); open(); settle(); val more = List(4) { Track("r$it", "R$it") }
        p.extend(turn, more); assertEquals(tube + more, p.queue.value.tracks)
        p.toggleShuffle(); p.extend(turn, listOf(a)); assertTrue(a in p.queue.value.upNext); p.toggleShuffle(); assertEquals(tube + more + a, p.queue.value.tracks)
        p.play(tube, 0, "Other"); p.extend(turn, more); assertEquals(tube, p.queue.value.tracks)
        val t2 = p.turn; p.clearUpNext(); p.extend(t2, more); assertEquals(tube.take(1), p.queue.value.tracks)
    }
    @Test fun aLongListWaitsForItsLaterSongs() = with { p, e, open -> val more = List(4) { Track("r$it", "R$it", seconds = 200) }; var told = 0; p.last = { told++ }
        // Next at the end of what is here: the song that is on its way comes, and nobody says it was the last.
        p.play(tube, 2, "Long"); p.fill(p.turn, true); settle(); open(); settle(); p.next(); assertEquals(0, told); assertEquals(2, p.queue.value.index); p.extend(p.turn, more); settle(); assertEquals(3, p.queue.value.index); open(); settle(); assertEquals("r0", e.got.last().first)
        // The song ends by itself before the next part is there.
        p.play(tube, 2, "Long"); p.fill(p.turn, true); settle(); open(); settle(); p.toEnd(e, open); assertFalse(p.state.value.playing); p.extend(p.turn, more); settle(); open(); settle(); assertEquals(3, p.queue.value.index); assertTrue(p.state.value.playing)
        // Whoever pauses meanwhile is not played to.
        p.play(tube, 2, "Long"); p.fill(p.turn, true); settle(); open(); settle(); p.next(); p.pause(); p.extend(p.turn, more); settle(); assertEquals(2, p.queue.value.index); assertFalse(p.state.value.playing)
        // Nothing more came.
        p.play(tube, 2, "Long"); p.fill(p.turn, true); settle(); open(); settle(); p.next(); assertEquals(0, told); p.fill(p.turn, false); assertEquals(1, told); p.next(); assertEquals(2, told)
        // Similar songs come behind all of the list, not into its middle.
        lib!!.settings { it.copy(listsGoOn = true) }; asked.clear(); p.play(tube, 2, "Long"); p.fill(p.turn, true); settle(); open(); settle(); assertEquals(0, asked.size); p.extend(p.turn, more); p.fill(p.turn, false); assertEquals(tube + more, p.queue.value.tracks.take(7)) }
    @Test fun aStationKeepsToTheChosenLanguages() = with { p, _, open ->
        fun by(n: String, i: String) = Track(i, "Song $i", listOf(Ref(n)), seconds = 200)
        answer = { n -> listOf(by("Pawan Singh", "bho$n"), by("Hiphop Tamizha", "ta$n"), by("Arijit Singh", "hi$n"), by("Nobody knows", "x$n"), by("Karan Aujla", "pa$n")) }
        lib!!.settings { it.copy(tongues = listOf("hi", "pa")) }
        p.playRadio(by("Arijit Singh", "root")); settle(); open(); settle(); val ids = p.queue.value.tracks.map { it.id }
        assertTrue(ids.toString(), ids.none { it.startsWith("bho") || it.startsWith("ta") }); assertTrue("hi1" in ids && "pa1" in ids && "x1" in ids); assertTrue("the next part was asked for", asked.size > 1)
        // Whoever starts from a Tamil song wants Tamil there.
        asked.clear(); p.playRadio(by("Hiphop Tamizha", "root2")); settle(); open(); settle(); assertTrue(p.queue.value.tracks.any { it.id == "ta1" }); assertTrue(p.queue.value.tracks.none { it.id.startsWith("bho") })
    }
}
