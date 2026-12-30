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
    private fun with(f: suspend (Player, Deaf, () -> Unit) -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val dir = File(System.getProperty("java.io.tmpdir"), "player${System.nanoTime()}"); val e = Deaf(); var gate = CompletableDeferred<Unit>()
        val p = Player(e, s, Library(dir, CoroutineScope(Dispatchers.IO)), { t, _ -> gate.await(); Stream("/x/${t.id}", "FLAC") }); f(p, e) { gate.complete(Unit); gate = CompletableDeferred() }; s.cancel(); dir.deleteRecursively(); Unit }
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
}
