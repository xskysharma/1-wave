package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.*
import kotlin.math.*

/** The user's own FLAC files: what is read from them, in what order they stand, and how they leave the app. */
class FlacTest {
    private val dir = File("build/flac-${System.nanoTime()}").apply { mkdirs(); Runtime.getRuntime().addShutdownHook(Thread { deleteRecursively() }) }
    private val tool: Tool = { a, _ -> ProcessBuilder(listOf("ffmpeg") + a).start() }
    private fun ff(vararg a: String) = ProcessBuilder(listOf("ffmpeg", "-hide_banner", "-nostdin", "-y", "-loglevel", "error") + a).redirectErrorStream(true).start().let { p -> val t = p.inputStream.bufferedReader().readText(); assertEquals(t, 0, p.waitFor()) }
    private fun flac(name: String, rate: Int = 44_100, channels: Int = 2, bits: Int = 16, seconds: Int = 2): File = File(dir, name).also { f ->
        ff("-f", "lavfi", "-i", "sine=frequency=440:sample_rate=$rate:duration=$seconds", "-ac", "$channels", "-c:a", "flac", "-sample_fmt", if (bits > 16) "s32" else "s16", "-map_metadata", "-1", f.path) }

    private fun block(type: Int, body: ByteArray, last: Boolean = false) = java.nio.ByteBuffer.allocate(4 + body.size).putInt((if (last) 1 shl 31 else 0) or (type shl 24) or body.size).put(body).array()
    private fun words(vararg t: String): ByteArray { val all = t.map { it.toByteArray() }; val b = java.nio.ByteBuffer.allocate(12 + all.sumOf { 4 + it.size }).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.putInt(4).put("test".toByteArray()).putInt(all.size); all.forEach { b.putInt(it.size).put(it) }; return b.array() }
    private fun picture(kind: Int, data: ByteArray): ByteArray { val m = "image/jpeg".toByteArray(); return java.nio.ByteBuffer.allocate(32 + m.size + data.size).putInt(kind).putInt(m.size).put(m).putInt(0).putInt(0).putInt(0).putInt(0).putInt(0).putInt(data.size).put(data).array() }
    /** The same sound with other notes in front of it. */
    private fun dressed(f: File, name: String, vararg blocks: ByteArray): File { val b = f.readBytes(); var at = 4; while (true) { val h = java.nio.ByteBuffer.wrap(b, at, 4).int; at += 4 + (h and 0xffffff); if (h < 0) break }
        val head = b.copyOf(42).also { it[4] = 0 }; return File(dir, name).apply { writeBytes(head + blocks.fold(ByteArray(0)) { x, y -> x + y } + block(1, ByteArray(8), true) + b.copyOfRange(at, b.size)) } }
    private fun found(f: File, at: Long = 1, near: String? = null) = OwnFiles.Found(f.path, f.name, at, { f.path }, near, open = { f.inputStream() })

    @Test fun everythingInTheHeadIsRead() {
        val plain = flac("plain.flac", 96_000, 6, 24); val back = ByteArray(500) { 7 }; val front = ByteArray(100_000) { (it * 31).toByte() }
        val f = dressed(plain, "03 - x.flac", block(6, picture(4, back)), block(4, words("TITLE=Näher", "artist=One", "ARTIST=Two", "ALBUM=Day", "DATE=2019-04-01", "TRACKNUMBER=3/12", "DISCNUMBER=2", "LYRICS=[00:01.00]Hello\n[00:02.00]World", "LICENSE=http://creativecommons.org/licenses/by-sa/4.0/", "broken")), block(6, picture(3, front)))
        val own = OwnFiles(File(dir, "cache"), { _, _ -> throw java.io.IOException("not needed") }); val t = own.one(found(f))
        assertEquals("Näher", t.title); assertEquals(listOf("One", "Two"), t.artists.map { it.name }); assertEquals("Day", t.album?.name); assertEquals("2019", t.year); assertEquals(2003, t.number); assertEquals(2, t.seconds)
        assertEquals("FLAC 24-bit 96 kHz 5.1", t.quality); assertTrue(t.lossless && t.highResolution && t.flac); assertEquals("CC BY-SA 4.0", t.rights?.licence)
        assertArrayEquals("the front cover, not the back", front, File(java.net.URI(t.art!!)).readBytes())
        assertEquals(listOf("Hello", "World"), LyricsFinder.inside(f.inputStream().use { FlacFile.read(it) }!!.lyrics!!)!!.lines.map { it.text })
        // With a note in front that doesn't belong there, and cut off anywhere.
        val id3 = File(dir, "id3.flac").apply { writeBytes("ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, 5) + ByteArray(5) + f.readBytes()) }; assertEquals("Näher", own.one(found(id3)).title)
        val b = f.readBytes(); for (n in listOf(0, 3, 41, 60, 700, 5000, 90_000)) assertNull("$n bytes", FlacFile.read(b.copyOf(n).inputStream()))
        assertNull(FlacFile.read(ByteArray(5000) { -1 }.inputStream()))
        // Both ways of reading agree.
        val slow = OwnFiles(File(dir, "slow"), tool).one(OwnFiles.Found(f.path, f.name, 1, { f.path })); assertEquals(t.title, slow.title); assertEquals(t.number, slow.number); assertEquals(t.seconds, slow.seconds); assertTrue(slow.quality!!.startsWith("FLAC 24-bit 96 kHz"))
        assertEquals("a file without names has its own", "Song", own.one(found(plain.copyTo(File(dir, "07 - Band - Song.flac")))).title)
    }

    @Test fun aLargeLibraryIsReadInAMoment() = runBlocking {
        val one = dressed(flac("one.flac"), "one-art.flac", block(4, words("TITLE=T", "ALBUM=A")), block(6, picture(3, ByteArray(300_000) { it.toByte() }))); val many = File(dir, "many").apply { mkdirs() }
        val files = (1..3000).map { File(many, "$it.flac").also { f -> java.nio.file.Files.createLink(f.toPath(), one.toPath()) } }
        val cache = File(dir, "big"); val own = OwnFiles(cache) { _, _ -> throw java.io.IOException("FFmpeg isn't needed") }
        val t0 = System.nanoTime(); assertEquals(3000, own.read(files.map { found(it) }, "own.json").size); val ms = (System.nanoTime() - t0) / 1_000_000; println("3000 files in $ms ms"); assertTrue("$ms ms", ms < 20_000)
        assertEquals("one picture for the album", 1, File(cache, "covers").listFiles()!!.size)
        // Kept until a file changes; one that can't be read keeps what was known of it.
        val dead = Track("gone", "Known", source = Source.File, quality = "FLAC"); var opened = 0
        val again = own.read(files.take(3).mapIndexed { i, f -> OwnFiles.Found(f.path, f.name, if (i == 0) 2 else 1, { f.path }, open = { opened++; f.inputStream() }) } + OwnFiles.Found("gone", "gone.flac", 1, { "gone" }, open = { throw java.io.IOException() }, otherwise = dead), "own.json")
        assertEquals(1, opened); assertEquals(4, again.size); assertTrue(dead in again)
    }

    @Test fun anOlderLibraryIsReadAgainOnce() = runBlocking {
        val f = dressed(flac("old.flac"), "old-tag.flac", block(4, words("TITLE=T", "TRACKNUMBER=5"))); val cache = File(dir, "old").apply { mkdirs() }
        File(cache, "own.json").writeText("""{"${f.path}":{"at":1,"track":{"id":"${f.path}","title":"T","source":"File","quality":"FLAC 16-bit 44.1 kHz"}},"x.mp3":{"at":1,"track":{"id":"x.mp3","title":"M","source":"File","quality":"MP3"}}}""")
        val l = OwnFiles(cache) { _, _ -> throw java.io.IOException() }.read(listOf(found(f), OwnFiles.Found("x.mp3", "x.mp3", 1, { "x.mp3" })), "own.json"); assertEquals(5, l.first { it.id == f.path }.number); assertEquals("M", l.first { it.id == "x.mp3" }.title)
    }

    @Test fun albumsPlayInTheirOrder() {
        fun t(n: Int, a: String) = Track("$a$n", "Song $n", listOf(Ref("B")), Ref(a), source = Source.File, quality = "FLAC", number = n)
        val all = listOf(t(2001, "X"), t(10, "X"), t(1, "Y"), t(2, "X"), t(0, "X")); val p = Shots.Fake(Form.Desk, dir)
        assertEquals(listOf(2, 10, 2001, 0), deviceView(p, all, 1, "X", "", 0, 0).songs.map { it.number })
        assertEquals(listOf(2, 10, 2001, 0, 1), deviceView(p, all, 0, null, "", 0, 3).songs.map { it.number })
        assertEquals("the newest stay first in the whole list", all, deviceView(p, all, 0, null, "", 0, 0).songs)
        assertEquals(0, trackNumber(null, "1")); assertEquals(7, trackNumber("07/12", "1/1")); assertEquals(3004, trackNumber("4", "3")); assertEquals(0, trackNumber("A1", null))
        assertTrue(Track("w", "w", quality = "WAVPACK 24-bit 96 kHz").highResolution)
    }

    @Test fun surroundBecomesStereoWithoutGettingLouder() {
        for (n in 3..8) { val (l, r) = Downmix.of(n); assertEquals(1f, l.sum(), 1e-5f); assertEquals(1f, r.sum(), 1e-5f); assertTrue(l[0] > 0 && l[1] == 0f && r[1] > 0 && r[0] == 0f); if (n >= 6) assertEquals("no bass channel", 0f, l[3] + r[3], 0f) }
    }

    // ---- the desktop engine
    private class Tape(val rate: Int, override val bits: Int) : FfmpegEngine.Output { val l = ArrayList<Float>(); override val delayFrames = 0
        override fun write(b: FloatArray, frames: Int) { synchronized(l) { for (i in 0 until frames * 2) l += b[i] }; Thread.sleep(1) }
        override fun hold(on: Boolean) {}; override fun flush() {}; override fun close() {} }
    private class Ear : Engine.Listener { val said = LinkedBlockingQueue<String>(); override fun advanced() { said += "advanced" }; override fun ended() { said += "ended" }; override fun failed(track: Track, message: String) { said += "failed $message" }; override fun changed() {}; override fun measured(track: Track, lufs: Double) {} }
    private fun engine(ear: Ear, open: (Int, Int) -> FfmpegEngine.Output) = FfmpegEngine("ffmpeg", SongCache(File(dir, "songs"), CoroutineScope(Dispatchers.IO), { 1L shl 30 }), { it.id }, open).apply { listener = ear }
    private fun song(f: File, q: String) = Playable(Track(f.path, f.name, seconds = 2, source = Source.File, quality = q), Stream(f.path, q))

    /** Left untouched, a song with another rate isn't bent to the one before; songs of one rate still follow without a gap. */
    @Test fun everySongLeavesAtItsOwnRate() { val low = song(flac("low.flac"), "FLAC 16-bit 44.1 kHz"); val same = song(flac("same.flac"), "FLAC 16-bit 44.1 kHz"); val high = song(flac("high.flac", 96_000, bits = 24), "FLAC 24-bit 96 kHz")
        val ear = Ear(); val opened = CopyOnWriteArrayList<Tape>(); val e = engine(ear) { r, b -> Tape(r, b).also { opened += it } }
        try { e.sound(SoundSettings(on = false, pure = true)); e.load(low, 0, true); e.next(same); assertEquals("advanced", ear.said.poll(20, TimeUnit.SECONDS)); e.next(high); assertEquals("ended", ear.said.poll(20, TimeUnit.SECONDS)); e.load(high, 0, true); assertEquals("ended", ear.said.poll(20, TimeUnit.SECONDS))
            assertEquals(listOf(44_100, 96_000), opened.map { it.rate }); assertEquals(4.0, opened[0].l.size / 2 / 44_100.0, 0.05); assertEquals(2.0, opened[1].l.size / 2 / 96_000.0, 0.05) } finally { e.release() } }

    @Test fun aDeviceThatCantDoTheRateStillPlays() { val f = song(flac("fine.flac", 192_000, bits = 24), "FLAC 24-bit 192 kHz"); val ear = Ear(); val asked = CopyOnWriteArrayList<Int>(); val opened = CopyOnWriteArrayList<Tape>()
        val e = engine(ear) { r, b -> asked += r; if (r > 96_000) throw java.io.IOException("not this one"); Tape(r, b).also { opened += it } }
        try { e.sound(SoundSettings(on = false, pure = true)); e.load(f, 0, true); assertEquals("ended", ear.said.poll(20, TimeUnit.SECONDS)); assertEquals(listOf(192_000, 96_000), asked.toList()); assertEquals(2.0, opened[0].l.size / 2 / 96_000.0, 0.05)
            // It is remembered: the next such song goes on without a gap.
            e.load(f, 0, true); e.next(f); assertEquals("advanced", ear.said.poll(20, TimeUnit.SECONDS)); assertFalse(192_000 in asked.drop(1)) } finally { e.release() }
        val mute = Ear(); val none = engine(mute) { _, _ -> throw java.io.IOException("none") }; try { none.load(f, 0, true); assertTrue(mute.said.poll(20, TimeUnit.SECONDS)!!.startsWith("failed No sound device")) } finally { none.release() } }
}
