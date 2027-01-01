package app.bbmplay

import app.bbmplay.data.*
import com.sun.jna.*
import kotlinx.coroutines.*
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import javax.sound.sampled.*
import kotlin.math.*

/** Where the sound comes from: 16 kHz, one channel, from -1 to 1. [read] waits for the next piece; null at the end. */
internal interface Mic : AutoCloseable { fun read(): FloatArray? }

/** The microphone that the system has chosen. */
internal class SystemMic private constructor(private val line: TargetDataLine, private val rate: Int, private val ways: Int) : Mic {
    private val step = rate / 16_000; private val raw = ByteArray(rate / 25 * ways * 2)
    override fun read(): FloatArray? { var n = 0; while (n < raw.size) { val r = line.read(raw, n, raw.size - n); if (r <= 0) return null; n += r }
        val each = step * ways; return FloatArray(raw.size / 2 / each) { i -> var sum = 0f; for (k in 0 until each) { val at = (i * each + k) * 2; sum += ((raw[at + 1].toInt() shl 8) or (raw[at].toInt() and 255)).toShort() / 32768f }; sum / each } }
    override fun close() { runCatching { line.stop() }; runCatching { line.close() } }
    companion object {
        fun open(): Mic { for ((rate, ways) in listOf(16_000 to 1, 48_000 to 1, 48_000 to 2)) { val f = AudioFormat(rate.toFloat(), 16, ways, true, false)
            // Two seconds of room: what is said while the voice pack is being read is not lost.
            runCatching { val l = AudioSystem.getTargetDataLine(f); try { l.open(f, rate * ways * 2 * 2); l.start() } catch (e: Exception) { l.close(); throw e }; return SystemMic(l, rate, ways) } }
            throw Voice.Deaf("no microphone") } }
}

internal interface VoiceLibrary : com.sun.jna.Library {
    fun wave_voice_open(asr: ByteArray, asrLen: Long, vad: ByteArray, vadLen: Long, threads: Int): Pointer?
    fun wave_voice_start(v: Pointer): Int
    fun wave_voice_push(v: Pointer, sound: FloatArray, n: Int): Int
    fun wave_voice_draft(v: Pointer): Pointer?
    fun wave_voice_finish(v: Pointer): Pointer?
    fun wave_voice_text_free(s: Pointer)
    fun wave_voice_close(v: Pointer)
}

/** Speech to text on this computer. The voice pack is fetched once, when it is asked for, and checked before it is used. */
internal class Ear(private val dir: File, private val lib: VoiceLibrary? = library, private val mic: () -> Mic = SystemMic::open) : Voice {
    private class Part(val name: String, val size: Long, val sum: String)
    @Volatile private var stop = false; private val lock = Any(); private var model: Pointer? = null; @Volatile private var ears: Mic? = null
    private fun file(p: Part) = File(dir, p.name)
    override val ready get() = PARTS.all { file(it).length() == it.size }
    override val size get() = PARTS.sumOf { it.size }

    override suspend fun fetch(part: (Float) -> Unit) = withContext(Dispatchers.IO) { dir.mkdirs(); var before = 0L
        for (p in PARTS) { val f = file(p); if (f.length() != p.size) { val half = File(dir, p.name + ".part")
            try { val job = currentCoroutineContext()
                Net.client.fetch(Net.request(HOST + p.name), 600) { r -> if (!r.isSuccessful) throw java.io.IOException("answer ${r.code}"); val sum = MessageDigest.getInstance("SHA-256"); var n = 0L; val b = ByteArray(1 shl 16)
                    r.body.byteStream().use { from -> half.outputStream().use { to -> while (true) { job.ensureActive(); val k = from.read(b); if (k < 0) break; n += k; if (n > p.size) break; sum.update(b, 0, k); to.write(b, 0, k); part((before + n).toFloat() / size) } } }
                    if (n != p.size || sum.digest().joinToString("") { "%02x".format(it) } != p.sum) throw java.io.IOException("the file is not the right one") }
                java.nio.file.Files.move(half.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } finally { half.delete() } }; before += p.size }
        part(1f) }

    override fun forget() { rest(); dir.deleteRecursively() }
    /** A microphone that was pulled out may never say another word: then it is closed from here, or what listens would wait for it for ever. */
    override fun enough() { stop = true; ears?.let { m -> beside { Thread.sleep(1500); if (ears === m) m.close() } } }
    /** The window never waits for this: the voice pack may just be read in, which takes seconds. */
    override fun rest() { stop = true; beside { synchronized(lock) { model?.let { lib?.wave_voice_close(it) }; model = null } } }
    private fun beside(f: () -> Unit) { Thread({ runCatching(f) }, "voice-rest").apply { isDaemon = true; start() } }

    private fun text(p: Pointer?): String { if (p == null) return ""; try { return p.getString(0, "UTF-8") } finally { lib!!.wave_voice_text_free(p) } }
    private fun load(lib: VoiceLibrary): Pointer = model ?: run { val (a, v) = PARTS.map { p -> GZIPInputStream(file(p).inputStream().buffered()).use { it.readBytes() } }
        (lib.wave_voice_open(a, a.size.toLong(), v, v.size.toLong(), (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)) ?: throw java.io.IOException("the voice pack can't be read")).also { model = it } }

    override suspend fun hear(draft: (String) -> Unit, loud: (Float) -> Unit): List<String> = withContext(Dispatchers.IO) { val job = currentCoroutineContext(); job.ensureActive(); stop = false; val lib = lib ?: throw Voice.Deaf("no engine")
        mic().use { from -> ears = from; try { synchronized(lock) { val m = load(lib); if (lib.wave_voice_start(m) != 1) return@withContext emptyList(); var heard = 0; var silent = true; var shown = ""
            while (!stop) { job.ensureActive(); val s = from.read() ?: break; heard += s.size; val power = sqrt(s.fold(0f) { a, x -> a + x * x } / s.size)
                if (power > 0f) silent = false else if (silent && heard > 16_000 * PATIENCE) throw Voice.Deaf("only silence")
                loud(((20 * log10(power + 1e-6f) + 50) / 38).coerceIn(0f, 1f))
                val end = lib.wave_voice_push(m, s, s.size); val now = text(lib.wave_voice_draft(m)); if (now != shown) { shown = now; draft(now) }
                if (end != 0) break; if (shown.isEmpty() && heard > 16_000 * 8) break }
            from.close(); loud(0f)
            text(lib.wave_voice_finish(m)).lines().filter { it.isNotBlank() } } } finally { ears = null } } }

    companion object {
        /** Seconds of nothing at all before the microphone counts as off. A Mac asks first whether the app may listen, and is silent until the answer. */
        private val PATIENCE = if (Desk.mac) 7 else 2
        // One fixed state of the makers' own files. The Hindi pack also understood English and Punjabi names best.
        private const val HOST = "https://raw.githubusercontent.com/dkaraush/tinyasr/b96f6cd1c8d98f86b74098f58cad70a89b64b7c6/models/"
        private val PARTS = listOf(Part("hi-mr-ur.tzf.gz", 31_845_599, "5f537351717b1770462a9d5b5c073e02a8f861b7610afcf517f7b7127cff3840"), Part("silero_vad.onnx.gz", 1_936_861, "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13"))
        /** Null where this build has no speech engine; the search is then the same as before. */
        internal val library: VoiceLibrary? by lazy { runCatching { val name = System.mapLibraryName("wave_voice")
            // On a Mac it lies signed inside the app, like wave_sort.
            System.getProperty("bbmplay.native")?.let { File(it, name) }?.takeIf { it.isFile }?.let { return@runCatching Native.load(it.path, VoiceLibrary::class.java) }
            val from: InputStream = Ear::class.java.getResourceAsStream("/native/$name") ?: return@runCatching null
            val f = kotlin.io.path.createTempFile("wave-voice-", "-$name").toFile(); f.deleteOnExit(); from.use { a -> f.outputStream().use { a.copyTo(it) } }; Native.load(f.absolutePath, VoiceLibrary::class.java) }.getOrNull() }
    }
}
