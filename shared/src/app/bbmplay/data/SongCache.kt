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
    /** What is being heard or downloaded right now stays. */
    fun clear() { val kept = synchronized(open) { open.values.filter { !it.held }.forEach { it.close(); open.remove(it.key) }; open.keys.mapTo(HashSet()) { name(it) } }; dir.listFiles()?.forEach { if (it.name.removeSuffix(".part") !in kept) it.delete() } }
    private fun trim() {
        val files = dir.listFiles()?.filter { !it.name.endsWith(".part") }?.sortedBy { it.lastModified() } ?: return
        var over = files.sumOf { it.length() } - limit()
        if (over <= 0) return
        synchronized(open) {
            val active = open.values.associateBy { name(it.key) }
            // Every file is a candidate, oldest first — the newest three
            // used to be exempt, so a cache that was only just over the
            // limit could never free anything. The song being heard is
            // still protected: its entry is held while it plays.
            for (f in files) {
                if (over <= 0) break
                val entry = active[f.name]
                if (entry != null) {
                    if (entry.held || !entry.complete) continue
                    entry.close()
                    open.remove(entry.key)
                }
                val bytes = f.length()
                if (f.delete()) over -= bytes
            }
        }
    }

    fun get(key: String, url: String, headers: Map<String, String> = emptyMap()): Entry = synchronized(open) {
        open.values.filter { it.idle }.sortedBy { it.touched }.dropLast(4).forEach { it.close(); open.remove(it.key) }
        open[key]?.let { old -> if (!old.usable && !old.held) { old.close(); open.remove(key) } }
        open[key]?.takeIf { it.usable }?.also { it.touched = System.currentTimeMillis() } ?: Entry(key, url, headers).also { open[key] = it }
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
        val usable: Boolean get() = synchronized(lock) { !closed && error == null }
        val held: Boolean get() = synchronized(lock) { readers > 0 }
        val idle: Boolean get() = synchronized(lock) { readers == 0 && (complete || System.currentTimeMillis() - touched > 30_000) }
        val complete: Boolean get() = synchronized(lock) { pieces >= 0 && have.cardinality() == pieces }
        /** How far it can play on from [from] without the network, in bytes. */
        fun readyFrom(from: Long): Long = synchronized(lock) { if (pieces < 0) 0 else minOf(length, have.nextClearBit((from / PIECE).toInt()).toLong() * PIECE) }
        private val job: Job

        init {
            if (done.length() > 0) { length = done.length(); pieces = count(length); have.set(0, pieces); file = RandomAccessFile(done, "r"); job = Job().apply { complete() } }
            else {
                file = RandomAccessFile(part, "rw").apply { setLength(0) }
                job = scope.launch(Dispatchers.IO) {
                    try { fetch() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        synchronized(lock) { error = e as? IOException ?: IOException("Unable to cache this track", e); lock.notifyAll() }
                    }
                }
            }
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
                    if (++fails >= 4 || (e as? HttpError)?.code in listOf(401, 403, 404, 410, 429)) { synchronized(lock) { error = e; lock.notifyAll() }; return }
                    delay(400L * fails * fails)
                }
            }
            // Windows lets no one rename a file that is open: it is closed, put in its place and opened again. Whoever reads waits at the lock for that moment.
            synchronized(lock) { if (!closed) { file?.close(); try { if (!part.renameTo(done)) { part.copyTo(done, true); part.delete() } } catch (e: IOException) { done.delete(); error = e }; file = RandomAccessFile(if (done.exists()) done else part, "r"); lock.notifyAll() } }
            trim()
        }
        // Some servers cap ranges below PIECE. Only release a piece to readers
        // once its last byte has arrived, even across several short responses.
        private var partialEnd = 0L
        private suspend fun piece(i: Int, span: Int) = runInterruptible(Dispatchers.IO) {
            val base = i.toLong() * PIECE
            val from = if (partialEnd in base until base + PIECE) partialEnd else base
            val req = Request.Builder().url(url).header("User-Agent", Net.BROWSER).apply { headers.forEach { (k, v) -> header(k, v) } }.header("Range", "bytes=$from-${base + span.toLong() * PIECE - 1}").build()
            Net.media.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw HttpError(r.code, url)
                val whole = r.code == 200
                val range = r.header("Content-Range").orEmpty().substringAfter("bytes ", "")
                val total = if (whole) r.body.contentLength() else range.substringAfter('/').toLongOrNull() ?: -1L
                if (total <= 0 || total > Int.MAX_VALUE.toLong() * PIECE) throw IOException("Invalid song size")
                val last = if (whole) total - 1 else range.substringAfter('-').substringBefore('/').toLongOrNull() ?: -1L
                if (!whole && (r.code != 206 || range.substringBefore('-').toLongOrNull() != from || last !in from until total))
                    throw IOException("Unexpected audio range")
                synchronized(lock) {
                    if (length >= 0 && length != total) throw IOException("The song size changed during transfer")
                    pieces = count(total)
                    length = total
                    lock.notifyAll()
                }
                val input = r.body.byteStream(); val buf = ByteArray(PIECE)
                var offset = if (whole) 0L else from
                while (offset <= last) {
                    val at = (offset / PIECE).toInt()
                    val pieceEnd = minOf(total, (at + 1L) * PIECE)
                    val need = (minOf(pieceEnd, last + 1) - offset).toInt(); var n = 0
                    while (n < need) { val k = input.read(buf, n, need - n); if (k < 0) throw IOException("The line dropped"); n += k }
                    synchronized(lock) {
                        if (closed) return@runInterruptible
                        file!!.seek(offset)
                        file!!.write(buf, 0, need)
                        offset += need
                        partialEnd = offset
                        if (offset == pieceEnd) { have.set(at); lock.notifyAll() }
                    }
                    // The listener jumped somewhere else: go there first.
                    if (!whole && synchronized(lock) { want !in i..at + 4 && !have[want] }) return@runInterruptible
                }
            }
        }
        /** Waits until the song's size is known. */
        fun size(): Long { synchronized(lock) { val until = System.currentTimeMillis() + 25_000; while (length < 0 && error == null && !closed) { val w = until - System.currentTimeMillis(); if (w <= 0) throw IOException("No answer"); lock.wait(w) }; if (length < 0) error?.let { throw it }; if (closed) throw IOException("Closed"); return length } }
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
        suspend fun whole(progress: (Float) -> Unit): File { while (!complete || !done.exists()) { if (synchronized(lock) { closed }) throw IOException("Download closed"); error?.let { throw it }; progress(synchronized(lock) { if (pieces <= 0) 0f else have.cardinality().toFloat() / pieces }); delay(200) }; return done }
        fun close() { job.cancel(); synchronized(lock) { if (closed) return; closed = true; runCatching { file?.close() }; lock.notifyAll() }; if (part.exists()) part.delete() }
    }
}
