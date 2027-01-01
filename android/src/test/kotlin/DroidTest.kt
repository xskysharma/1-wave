package app.bbmplay

import android.os.Looper
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAudioTrack
import java.io.File
import java.nio.*
import kotlin.math.*

@RunWith(RobolectricTestRunner::class)
class DroidTest {
    private val c = ApplicationProvider.getApplicationContext<BbmApplication>()
    private val said = ArrayList<String>()
    private fun wave(name: String, from: Int, n: Int, amp: Double = 0.5): File { val f = File(c.cacheDir, name); val b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(48000).putInt(192000).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4); for (i in from until from + n) { val x = (amp * 32767 * sin(2 * PI * 440 * i / 48000)).roundToInt().toShort(); b.putShort(x).putShort(x) }; f.writeBytes(b.array()); return f }
    private fun song(f: File, s: Int) = Playable(Track(f.path, f.name, seconds = s, source = Source.File), Stream(f.path, "WAV"))
    private fun engine() = ExoEngine(c, SongCache(File(c.cacheDir, "s"), CoroutineScope(Dispatchers.IO), { 1L shl 28 }), { it.id }, false, { u -> Decoded({ a, _ -> ProcessBuilder(listOf("ffmpeg") + a).start() }, { null }, u) }).apply { listener = object : Engine.Listener { override fun advanced() { said += "advanced" }; override fun ended() { said += "ended" }; override fun failed(track: Track, message: String) { said += "failed $message" }; override fun changed() {}; override fun measured(track: Track, lufs: Double) {} } }
    private fun until(sec: Int, f: () -> Boolean): Boolean { val t = System.nanoTime(); while (System.nanoTime() - t < sec * 1_000_000_000L) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)); if (f()) return true; Thread.sleep(3) }; return false }
    private fun hear(): ArrayList<Float> { val l = ArrayList<Float>(); ShadowAudioTrack.addAudioDataListener { _, d, f -> val b = ByteBuffer.wrap(d).order(ByteOrder.nativeOrder()); val fl = f.encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT; synchronized(l) { while (b.remaining() >= if (fl) 8 else 4) { if (fl) { l += b.float; b.float } else { l += b.short / 32768f; b.short } } } }; return l }

    @Test fun twoSongsWithoutAGap() {
        val l = hear(); val e = engine(); e.load(song(wave("a.wav", 0, 100_003), 2), 0, false); e.next(song(wave("b.wav", 100_003, 90_001), 2))
        until(1) { false }; e.play() // the clock runs fast here: both songs are loaded before it starts
        assertTrue("$said", until(25) { "ended" in said }); assertEquals(listOf("advanced", "ended"), said); println("${l.size} samples, ${e.format}")
        val x = synchronized(l) { l.toFloatArray() }; assertEquals(190_004.0, x.size.toDouble(), 4.0); val s = (-3..3).minBy { k -> (20_000 until 20_200).sumOf { abs(x[it + k] - 0.5 * sin(2 * PI * 440 * it / 48000)) } }
        println("shift $s, around: ${(100_000..100_010).map { x[it + s] }}, zeros at ${x.indices.filter { it > 20 && x[it] == 0f }.take(12)}")
        var run = 0; for (i in 2 until x.size) { if (x[i] == 0f && x[i-1] == 0f) run++ else { if (run > 2) println("silence of $run before $i samples"); run = 0 } }
        for (i in 13_000 until 189_990) assertEquals("at $i, ${org.robolectric.shadows.ShadowLog.getLogs().filter { it.tag.startsWith("DefaultAudio") || "Audio" in it.tag }.map { it.msg }}", 0.5 * sin(2 * PI * 440 * i / 48000), x[i + s].toDouble(), 1e-3); e.release()
    }
    @Test fun crossfadeKeepsThirdSongPreparedDuringFirstOverlap() {
        val e = engine()
        val songs = (1..3).map { song(wave("overlap-$it.wav", 0, 336_000), 7) }
        try {
            e.sound(SoundSettings(crossfade = 2))
            e.load(songs[0], 0, false)
            e.next(songs[1])
            until(1) { false }
            e.play()
            assertTrue(until(25) { "advanced" in said })
            // Simulate an immediate preload while the outgoing deck still plays.
            e.next(songs[2])
            assertTrue(until(30) { "ended" in said })
            assertEquals(listOf("advanced", "advanced", "ended"), said)
        } finally { e.release() }
    }
    @Test fun fadesIntoTheNext() { val e = engine(); e.sound(SoundSettings(crossfade = 1)); e.load(song(wave("c.wav", 0, 240_000), 5), 0, true); e.next(song(wave("d.wav", 0, 240_000), 5)); assertTrue("$said", until(25) { "ended" in said }); assertEquals(listOf("advanced", "ended"), said); e.release() }
    /** Automix: this song is left before its end, and the next one comes in after its silence. */
    @Test fun goesOverWhereThePlanSays() { val e = engine(); e.sound(SoundSettings(automix = true)); val a = song(wave("m1.wav", 0, 384_000), 8); val b = song(wave("m2.wav", 0, 384_000), 8); assertEquals(8000.0, e.whole(a)!!.facts.ms.toDouble(), 30.0); assertEquals(11_025.0 * 2, Automix.read(e.whole(a)!!, 1000, 2000).let { it.data.size * 11_025.0 / it.rate }, 40.0)
        e.load(a, 0, false); e.next(b); until(1) { false }; e.next(Playable(b.track, b.stream, Mix(3000, 1500, 1000))); until(1) { false }; e.play(); assertTrue("$said", until(25) { "advanced" in said }); val at = e.positionMs; assertTrue("$at", at in 1400..2600)
        assertTrue("$said", until(25) { "ended" in said }); assertEquals(listOf("advanced", "ended"), said); e.release() }
    @Test fun aLyricCardIsHandedOver() { val p = androidx.compose.ui.graphics.ImageBitmap(40, 50); var ok = false; c.bbm.platform.sharePicture("1-wave card.png", p) { ok = it }; assertTrue(ok); val i = shadowOf(c).nextStartedActivity; assertEquals(android.content.Intent.ACTION_CHOOSER, i.action)
        @Suppress("DEPRECATION") val send = i.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!; assertEquals("image/png", send.type); assertEquals("content", send.clipData!!.getItemAt(0).uri.scheme); val b = android.graphics.BitmapFactory.decodeFile(File(c.cacheDir, "share/1-wave card.png").path); assertEquals(40, b.width) }
    @Test fun fasterAndHigher() { val l = hear(); val e = engine(); e.sound(SoundSettings(speed = 1.25f, pitch = 1.25f, bass = 0.4f)); e.load(song(wave("e.wav", 0, 240_000), 5), 1000, true); assertTrue("$said", until(25) { "ended" in said }); println("${l.size / 48000.0} s"); assertEquals(4 / 1.25, l.size / 48000.0, 0.1); e.release() }
    @Test fun saysWhatIsWrong() { val f = File(c.cacheDir, "bad.wav").apply { writeText("not music at all") }; val e = engine(); e.load(song(f, 5), 0, true); assertTrue(until(20) { said.any { it.startsWith("failed") } }); println(said); e.release() }
    private fun turned(from: File, name: String, codec: String, vararg more: String): File { val f = File(c.cacheDir, name); val p = ProcessBuilder(listOf("ffmpeg", "-y", "-nostdin", "-loglevel", "error", "-i", from.path, "-c:a", codec) + more + f.path).redirectErrorStream(true).start(); val t = p.inputStream.bufferedReader().readText(); assertEquals(t, 0, p.waitFor()); return f }
    /** WavPack goes to FFmpeg at once; a file in disguise after Android has given up. Both are entered in the middle, and the following song waits behind. */
    @Test fun readsWhatAndroidCannot() { val w = wave("f.wav", 0, 240_000)
        for (f in listOf(turned(w, "f.wv", "wavpack"), turned(w, "odd.bin", "tta", "-f", "tta"))) { said.clear(); val l = hear(); val e = engine(); e.load(song(f, 5), 2000, true); e.next(song(wave("g.wav", 0, 48_000), 1)); assertTrue("${f.name} $said", until(25) { "ended" in said }); assertEquals(f.name, listOf("advanced", "ended"), said); println("${f.name}: ${l.size / 48000.0} s"); assertEquals(f.name, 4.0, l.size / 48000.0, 0.12); e.release() } }
    /** Headphones pulled out while a song is still on its way: it must not begin on the loudspeaker. A closed engine listens no more. */
    @Test fun unpluggedBeforeItSounds() { val e = engine(); val was = e.listener!!; var quiet = 0; e.listener = object : Engine.Listener by was { override fun silenced() { quiet++ } }
        fun pull() { c.sendBroadcast(android.content.Intent(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)); shadowOf(Looper.getMainLooper()).idle() }
        pull(); assertEquals(1, quiet); e.release(); pull(); assertEquals(1, quiet) }
    /** A song from the network that has come in whole hands over like a file does. */
    @Test fun aStreamThatHasArrivedIsFollowedWithoutAGap() { val files = listOf(wave("n1.wav", 0, 336_000), wave("n2.wav", 0, 96_000)).map { it.readBytes() }
        val s = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1")); Thread { while (true) { val k = runCatching { s.accept() }.getOrNull() ?: break; Thread { runCatching { k.use { val i = it.getInputStream().bufferedReader(); val path = i.readLine().split(' ')[1]; var r = ""; while (true) { val l = i.readLine(); if (l.isNullOrEmpty()) break; if (l.startsWith("Range", true)) r = l }
            val b = files[path.trim('/').toInt()]; val (x, y) = Regex("(\\d+)-(\\d+)").find(r)!!.destructured; val from = x.toInt(); val to = min(y.toInt(), b.size - 1); it.getOutputStream().apply { write("HTTP/1.1 206 Part\r\nContent-Range: bytes $from-$to/${b.size}\r\nContent-Length: ${to - from + 1}\r\nConnection: close\r\n\r\n".toByteArray()); write(b, from, to - from + 1); flush() } } } }.start() } }.apply { isDaemon = true }.start()
        fun far(n: Int, sec: Int) = "http://127.0.0.1:${s.localPort}/$n".let { Playable(Track(it, "n$n", seconds = sec, source = Source.Archive), Stream(it, "WAV")) }
        val e = engine(); e.load(far(0, 7), 0, false); e.next(far(1, 2)); Thread.sleep(800); until(1) { false }; e.play(); assertTrue("$said", until(25) { "ended" in said }); assertEquals(listOf("advanced", "ended"), said); e.release(); s.close() }
    /** The waiting song, chosen by hand, starts from its first sample without loading again. */
    @Test fun theNextIsThereAtOnce() { val e = engine(); val b = song(wave("i.wav", 0, 96_000), 2); e.load(song(wave("h.wav", 0, 480_000), 10), 0, false); e.next(b); until(1) { false }; e.load(b, 0, true); assertTrue(e.playing); assertTrue("$said", until(20) { "ended" in said }); assertEquals(listOf("ended"), said); e.release() }
    /** A message's sound pauses the music and lets it go on; where the user wishes it only makes it quieter. A call always pauses it. */
    @Test fun otherSoundsPauseOnlyWhereTheyMay() { val am = c.getSystemService(android.media.AudioManager::class.java); val e = engine(); e.load(song(wave("p.wav", 0, 2_880_000), 60), 0, true); until(1) { false }; val f = shadowOf(am).lastAudioFocusRequest.audioFocusRequest.let { r -> org.robolectric.util.ReflectionHelpers.callInstanceMethod<android.media.AudioManager.OnAudioFocusChangeListener>(r, "getOnAudioFocusChangeListener") }
        fun heard(x: Int) { f.onAudioFocusChange(x); shadowOf(Looper.getMainLooper()).idle() }
        val lost = android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT; val back = android.media.AudioManager.AUDIOFOCUS_GAIN
        heard(lost); assertFalse(e.playing); heard(back); assertTrue(e.playing)
        e.through(true); heard(lost); assertTrue(e.playing); heard(back); assertTrue(e.playing)
        am.mode = android.media.AudioManager.MODE_IN_CALL; heard(lost); assertFalse(e.playing); am.mode = android.media.AudioManager.MODE_NORMAL; heard(back); assertTrue(e.playing); e.release() }
}
