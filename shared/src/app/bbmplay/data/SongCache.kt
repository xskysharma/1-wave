package app.bbmplay.data

import kotlinx.coroutines.*
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.BitSet

/**
 * Songs on their way and songs already here. A song is fetched in pieces, first those that are played next, so that
 * skipping forward doesn't wait for what lies between. A finished one plays again without the network.
 */
class SongCache(private val dir: File, private val scope: CoroutineScope, private val limit: () -> Long) {
    companion object { const val PIECE = 256 * 1024 }
    private val open = HashMap<String, Entry>()
    init { dir.mkdirs(); dir.listFiles()?.forEach { if (it.name.endsWith(".part")) it.delete() } }

    private fun name(key: String) = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    /** The finished song under [key], if it is here. */
    fun finished(key: String): File? = File(dir, name(key)).takeIf { it.length() > 0 }?.also { it.setLastModified(System.currentTimeMillis()) }
    val size: Long get() = dir.listFiles()?.sumOf { it.length() } ?: 0
    fun clear() { synchronized(open) { open.values.forEach { it.close() }; open.clear() }; dir.listFiles()?.forEach { it.delete() } }
    private fun trim() { val l = dir.listFiles()?.filter { !it.name.endsWith(".part") }?.sortedBy { it.lastModified() } ?: return; var over = l.sumOf { it.length() } - limit(); for (f in l.dropLast(3)) { if (over <= 0) break; over -= f.length(); f.delete() } }

    fun get(key: String, url: String, headers: Map<String, String> = emptyMap()): Entry = synchronized(open) {
        open.values.filter { it.idle }.sortedBy { it.touched }.dropLast(4).forEach { it.close(); open.remove(it.key) }
        open[key]?.takeIf { it.error == null }?.also { it.touched = System.currentTimeMillis() } ?: Entry(key, url, headers).also { open[key] = it }
    }

    inner class Entry(val key: String, private val url: String, private val headers: Map<String, String>) {
        private val done = File(dir, name(key)); private val part = File(dir, name(key) + ".part")
        private val lock = Object(); private val have = BitSet()
        private var file: RandomAccessFile? = null; private var pieces = -1; private var want = 0; private var readers = 0; private var closed = false
        @Volatile var length = -1L; private set
        @Volatile var error: IOException? = null; private set
        @Volatile var touched = System.currentTimeMillis()
        /** Bytes that are here. */
        val got: Long get() = synchronized(lock) { if (length <= 0) 0 else minOf(length, have.cardinality().toLong() * PIECE) }
        /** While this is set nothing more is fetched; what is here stays. */
        @Volatile var halted = false
        val idle: Boolean get() = synchronized(lock) { readers == 0 && (complete || System.currentTimeMillis() - touched > 30_000) }
        val complete: Boolean get() = synchronized(lock) { pieces >= 0 && have.cardinality() == pieces }
        /** How far it can play on from [from] without the network, in bytes. */
        fun readyFrom(from: Long): Long = synchronized(lock) { if (pieces < 0) 0 else minOf(length, have.nextClearBit((from / PIECE).toInt()).toLong() * PIECE) }
        private val job: Job

        init {
            if (done.length() > 0) { length = done.length(); pieces = count(length); have.set(0, pieces); file = RandomAccessFile(done, "r"); job = Job().apply { complete() } }
            else { file = RandomAccessFile(part, "rw"); job = scope.launch(Dispatchers.IO) { fetch() } }
        }
        private fun count(l: Long) = ((l + PIECE - 1) / PIECE).toInt()

        private suspend fun fetch() {
            var fails = 0
            while (currentCoroutineContext().isActive) {
                if (halted) { delay(150); continue }
                val i = synchronized(lock) { if (pieces < 0) 0 else { var n = have.nextClearBit(want); if (n >= pieces) n = have.nextClearBit(0); if (n >= pieces) -1 else n } }
                if (i < 0) break
                // Several pieces in one go while they are missing in a row.
                val span = synchronized(lock) { if (pieces < 0) 2 else { val e = have.nextSetBit(i).let { if (it < 0) pieces else it }; (e - i).coerceIn(1, 4) } }
                try { piece(i, span); fails = 0 } catch (e: CancellationException) { throw e } catch (e: IOException) {
                    if (++fails >= 4 || (e as? HttpError)?.code in listOf(403, 404, 410)) { synchronized(lock) { error = e; lock.notifyAll() }; return }
                    delay(400L * fails * fails)
                }
            }
            // Windows lets no one rename a file that is open: close it, atomically replace the target without a slow copy inside the lock, then reopen.
            synchronized(lock) { if (!closed) { file?.close(); try { java.nio.file.Files.move(part.toPath(), done.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) { try { if (done.exists()) done.delete(); if (!part.renameTo(done)) { part.copyTo(done, true); part.delete() } } catch (e: IOException) { done.delete(); error = e } }; file = RandomAccessFile(if (done.exists()) done else part, "r"); lock.notifyAll() } }
            trim()
        }
        private suspend fun piece(i: Int, span: Int) = runInterruptible(Dispatchers.IO) {
            val from = i.toLong() * PIECE
            val req = Request.Builder().url(url).header("User-Agent", Net.BROWSER).apply { headers.forEach { (k, v) -> header(k, v) } }.header("Range", "bytes=$from-${from + span.toLong() * PIECE - 1}").build()
            Net.media.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw HttpError(r.code, url)
                val whole = r.code == 200
                if (length < 0) synchronized(lock) {
                    length = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: r.body.contentLength()
                    if (length <= 0) throw IOException("The song's size is unknown")
                    pieces = count(length)
                }
                val input = r.body.byteStream(); val buf = ByteArray(PIECE); var at = if (whole) 0 else i; val end = if (whole) pieces else minOf(pieces, i + span)
                while (at < end) {
                    val need = minOf(PIECE.toLong(), length - at.toLong() * PIECE).toInt(); var n = 0
                    while (n < need) { val k = input.read(buf, n, need - n); if (k < 0) throw IOException("The line dropped"); n += k }
                    synchronized(lock) { if (closed) return@runInterruptible; file!!.seek(at.toLong() * PIECE); file!!.write(buf, 0, need); have.set(at); lock.notifyAll() }
                    at++
                    // The listener jumped somewhere else: go there first.
                    if (!whole && synchronized(lock) { want !in i..at + 4 && !have[want] }) return@runInterruptible
                }
            }
        }
        /** Waits until the song's size is known. */
        fun size(): Long { synchronized(lock) { val until = System.currentTimeMillis() + 25_000; while (length < 0 && error == null && !closed) { val w = until - System.currentTimeMillis(); if (w <= 0) throw IOException("No answer"); lock.wait(w) }; error?.let { throw it }; return length } }
        /** Reads up to [n] bytes at [at], waiting for them; -1 at the end. */
        fun read(at: Long, b: ByteArray, off: Int, n: Int): Int {
            if (size() <= at) return -1
            synchronized(lock) {
                touched = System.currentTimeMillis(); val i = (at / PIECE).toInt(); want = i
                val until = System.currentTimeMillis() + 30_000
                while (!have[i]) { error?.let { throw it }; if (closed) throw IOException("Closed"); val w = until - System.currentTimeMillis(); if (w <= 0) throw IOException("The network is too slow"); lock.wait(w) }
                val end = minOf(length, have.nextClearBit(i).toLong() * PIECE); val k = minOf(n.toLong(), end - at).toInt()
                file!!.seek(at); file!!.readFully(b, off, k); return k
            }
        }
        fun hold() = synchronized(lock) { readers++; touched = System.currentTimeMillis() }
        fun drop() = synchronized(lock) { readers--; touched = System.currentTimeMillis() }
        /** Waits for the whole song. */
        suspend fun whole(progress: (Float) -> Unit): File { while (!complete || !done.exists()) { error?.let { throw it }; progress(synchronized(lock) { if (pieces <= 0) 0f else have.cardinality().toFloat() / pieces }); delay(200) }; return done }
        fun close() { job.cancel(); synchronized(lock) { closed = true; runCatching { file?.close() }; lock.notifyAll() }; if (part.exists()) part.delete() }
    }
}
