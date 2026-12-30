package app.bbmplay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import app.bbmplay.audio.Lap
import app.bbmplay.audio.Lips
import app.bbmplay.ui.LocalAwake
import kotlinx.coroutines.delay
import org.jetbrains.skia.*
import java.util.concurrent.ArrayBlockingQueue
import kotlin.math.*

/**
 * The pictures of a video for a song that plays by itself. FFmpeg hands them over one after the other, each with its time, and
 * the one that belongs to this moment of the song is shown: so nothing can drift apart, however long the song is.
 * [input] is asked for its address off the screen's thread.
 */
internal class Projector(private val ffmpeg: String, private val input: () -> String, private val laps: List<Lap>, private val width: Int, private val height: Int, fps: Int, private val song: () -> Long, private val playing: () -> Boolean, private val failed: () -> Unit) {
    /** 60 pictures a second would only cost twice as much. */
    private val rate = if (fps > 31) fps / 2 else fps.coerceAtLeast(10)
    private class Frame(val ms: Long, val image: Image)
    private inner class Reader(val from: Long) {
        val frames = ArrayBlockingQueue<Frame>(8); @Volatile var over = false; @Volatile var got = 0; @Volatile private var stop = false; @Volatile private var proc: Process? = null
        /** The time of the last picture that came. */ @Volatile var last = from
        private val worker = Thread({ try {
            val p = ProcessBuilder(ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "quiet", "-ss", "%d.%03d".format(java.util.Locale.ROOT, from / 1000, from % 1000), "-i", input(), "-map", "0:v:0", "-an", "-sn", "-vf", "fps=$rate,scale=$width:$height:flags=bilinear,format=bgra", "-f", "rawvideo", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start(); proc = p
            val row = width * 4; val b = ByteArray(row * height); val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE); val i = p.inputStream
            while (!stop) { if (i.readNBytes(b, 0, b.size) < b.size) break; val f = Frame(from + got * 1000L / rate, Image.makeRaster(info, b, row)); try { frames.put(f) } catch (e: InterruptedException) { f.image.close(); throw e }; got++; last = f.ms }
        } catch (_: InterruptedException) {} catch (_: java.io.IOException) {} finally { over = true; proc?.destroyForcibly(); if (stop) empty() } }, "film").apply { isDaemon = true; start() }
        private fun empty() { while (true) (frames.poll() ?: break).image.close() }
        fun close() { stop = true; proc?.destroyForcibly(); worker.interrupt(); empty() }
    }
    private var now: Reader? = null; private var later: Reader? = null; private var begun = 0L; private var lead = 600L; private var bad = 0
    /** The picture of this moment; null before the video begins. */
    var image: Image? = null; private set

    private fun start(r: Reader) { now?.close(); now = r; begun = System.nanoTime() }
    private fun put(i: Image?) { image?.close(); image = i }
    /** Looks at the song once more. True when there is another picture to draw. */
    fun step(): Boolean { val at = song(); val want = Lips.place(laps, at); val on = playing()
        // The scene that comes next is opened before it is needed.
        val next = Lips.next(laps, at); if (on && next != null && next.from - at < 2500 && later == null) later = Reader((next.from + next.shift).coerceAtLeast(0))
        if (want < 0) { if (now == null) start(Reader(0)); val had = image != null; put(null); return had }
        val l = later; if (l != null && abs(want - l.from) < 700 && (now?.from != l.from) && (next == null || next.from + next.shift != l.from)) { later = null; start(l) } else if (l != null && (next == null || next.from - at > 4000)) { l.close(); later = null }
        val r = now
        val lost = r == null || want < (if (r.got == 0) r.from - 1500 else min(r.from, r.last) - 1200) || !r.over && want > r.last + 2500 || want < r.last - 1500 - 8000L / rate
        if (lost) { val waited = (System.nanoTime() - begun) / 1_000_000
            // One that is only slow is given time, and then a larger start.
            if (r == null || waited > lead + 900 || want < r.from - 1500) { if (r != null && want > r.last + 2500 && waited < 8000) lead = min(lead * 3 / 2, 4000); start(Reader(if (on) want + lead else want)) } }
        val c = now ?: return false
        if (c.over && c.got == 0) { c.close(); now = null; if (++bad >= 3) { failed(); bad = 0 }; begun = System.nanoTime(); return false }
        var new: Image? = null; while (true) { val f = c.frames.peek() ?: break; /* The very first one may come a moment early: better than none. */ if (f.ms > want + 1000 / rate / 2 && (image != null || new != null)) break; c.frames.poll(); new?.close(); new = f.image; bad = 0 }
        if (new != null) put(new); return new != null }
    fun close() { now?.close(); later?.close(); now = null; later = null; put(null) }
}

private var server: Pair<app.bbmplay.data.SongCache, LocalServer>? = null
private fun lend(show: Cinema.Show, films: app.bbmplay.data.SongCache): String { val s = synchronized(LocalServer::class) { server?.takeIf { it.first === films } ?: (films to LocalServer(films)).also { server = it } }.second; if (show.film.local) return show.film.url; show.entry; return s.address(show.key, show.film).first }

@Composable internal fun FilmScreen(ffmpeg: String, show: Cinema.Show, modifier: Modifier, ready: () -> Unit) { val app = app.bbmplay.ui.LocalApp.current; val told by rememberUpdatedState(ready); if (!LocalAwake.current) return
    BoxWithConstraints(modifier) { val px = with(LocalDensity.current) { min(maxHeight.toPx(), maxWidth.toPx() / show.aspect) }
        // No more points than are seen: a small picture costs little.
        val lines = (listOf(240, 360, 480, 720, 1080).firstOrNull { it >= px * 0.92f } ?: 1080).coerceAtMost(show.film.height) / 2 * 2
        val reel = remember(show, lines) { Projector(ffmpeg, { lend(show, app.cinema.films) }, show.laps, (lines * show.aspect / 2).roundToInt() * 2, lines, show.film.fps, { app.player.positionMs }, { app.player.state.value.let { it.playing && !it.waiting } }, show::failed) }
        val tick = remember(reel) { mutableIntStateOf(0) }; DisposableEffect(reel) { onDispose { reel.close() } }
        LaunchedEffect(reel) { while (true) { if (reel.step()) { if (tick.intValue == 0) told(); tick.intValue++ }; if (app.player.state.value.playing) withFrameNanos { } else delay(60) } }
        Canvas(Modifier.fillMaxSize()) { tick.intValue; val i = reel.image ?: return@Canvas; val k = min(size.width / i.width, size.height / i.height); val w = i.width * k; val h = i.height * k
            drawIntoCanvas { it.nativeCanvas.drawImageRect(i, Rect.makeWH(i.width.toFloat(), i.height.toFloat()), Rect.makeXYWH((size.width - w) / 2, (size.height - h) / 2, w, h), SamplingMode.LINEAR, null, true) } } } }
