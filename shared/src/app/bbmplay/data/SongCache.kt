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
    companion object { const val PIECE = 256 * 1024
        private fun count(l: Long) = ((l + PIECE - 1) / PIECE).toInt()
        /** Bytes in the pieces that are here; the last piece is shorter. */
        private fun held(have: BitSet, length: Long): Long { val n = count(length); return have.cardinality().toLong() * PIECE - if (n > 0 && have[n - 1]) n.toLong() * PIECE - length else 0 }
        private const val SIP = 16 * 1024; /** How long a song that has begun waits for the network to come back. */ private const val PATIENCE = 180_000L }
    private val open = HashMap<String, Entry>()
    /** Finds a new link to the same file when the old one has run out while the song was still coming in. */
    @Volatile var renew: (suspend (String) -> app.bbmplay.audio.Stream?)? = null
    // Half a song is kept only for a download, and only as long as somebody may still come back for it.
    init { dir.mkdirs(); val all = dir.listFiles().orEmpty(); val old = System.currentTimeMillis() - 14 * 86_400_000L; val maps = all.filter { it.name.endsWith(".map") && it.lastModified() > old }.mapTo(HashSet()) { it.name.removeSuffix(".map") }; val parts = all.filter { it.name.endsWith(".part") }.mapTo(HashSet()) { it.name.removeSuffix(".part") }
        all.forEach { val n = it.name.substringBeforeLast('.'); if (it.name.endsWith(".part") && n !in maps || it.name.endsWith(".map") && (n !in maps || n !in parts) || it.name.endsWith(".new")) it.delete() } }

    /** What is here of a download that has not come in whole: its key, its length and the pieces. */
    class Left(val key: String, val length: Long, val have: BitSet) { val got get() = held(have, length) }
    private fun left(f: File): Left? = runCatching { val l = f.readLines(); val n = l[1].toLong(); val b = BitSet(); l[2].forEachIndexed { i, c -> if (c == '1') b.set(i) }; Left(l[0], n, b).takeIf { n > 0 && l[2].length == count(n) } }.getOrNull()
    /** All downloads that stopped half way, also those from before the app was closed. */
    fun halves(): List<Left> = dir.listFiles()?.filter { it.name.endsWith(".map") }?.mapNotNull(::left).orEmpty()
    /** Throws away the halves that nobody wants any more. */
    fun discard(which: (String) -> Boolean) { val busy = synchronized(open) { open.keys.toSet() }; dir.listFiles()?.filter { it.name.endsWith(".map") }?.forEach { f -> val k = runCatching { f.useLines { it.first() } }.getOrNull(); if (k == null || k !in busy && which(k)) { File(dir, f.name.removeSuffix(".map") + ".part").delete(); f.delete() } } }

    private fun name(key: String) = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    /** The finished song under [key], if it is here. */
    fun finished(key: String): File? = File(dir, name(key)).takeIf { it.length() > 0 }?.also { it.setLastModified(System.currentTimeMillis()) }
    /** Whether all of the song that is played under [key] has arrived. */
    fun whole(key: String): Boolean = synchronized(open) { open[key]?.complete } == true
    val size: Long get() = dir.listFiles()?.sumOf { it.length() } ?: 0
    /** What is being heard or downloaded right now stays. */
    fun clear() { val kept = synchronized(open) { open.values.filter { !it.held }.forEach { it.close(); open.remove(it.key) }; open.keys.mapTo(HashSet()) { name(it) } }; dir.listFiles()?.forEach { if (it.name.removeSuffix(".part").removeSuffix(".map") !in kept) it.delete() } }
    private fun trim() {
        val files = dir.listFiles()?.filter { !it.name.endsWith(".part") && !it.name.endsWith(".map") && !it.name.endsWith(".new") }?.sortedBy { it.lastModified() } ?: return
        var over = files.sumOf { it.length() } - limit()
        if (over <= 0) return
        synchronized(open) {
            val active = open.values.associateBy { name(it.key) }
            for (f in files.dropLast(3)) {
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

    inner class Entry(val key: String, private var url: String, private var headers: Map<String, String>) {
        private val done = File(dir, name(key)); private val part = File(dir, name(key) + ".part"); private val map = File(dir, name(key) + ".map")
        /** A download goes on where it stopped, even after the app was closed. */ private val stays = key.startsWith("dl:"); private var noted = 0; /** What was found here may belong to an older file: the first answer tells. */ private var unsure = false
        private val lock = Object(); private val have = BitSet()
        private var file: RandomAccessFile? = null; private var pieces = -1; private var want = 0; private var readers = 0; private var closed = false
        @Volatile var length = -1L; private set
        @Volatile var error: IOException? = null; private set
        @Volatile var touched = System.currentTimeMillis()
        /** Bytes that are here. */
        val got: Long get() = synchronized(lock) { if (length <= 0) 0 else { val i = (partialEnd / PIECE).toInt(); held(have, length) + if (i < pieces && !have[i]) partialEnd - i.toLong() * PIECE else 0 } }
        /** While this is set nothing more is fetched; what is here stays. */
        @Volatile var halted = false
        /** How many pieces are fetched ahead of the reader before it rests; 0 for everything. A film is large, and is often left half way. */
        @Volatile var window = 0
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
                val old = if (stays && part.exists()) left(map)?.takeIf { it.key == key && part.length() >= minOf(it.length, it.have.length().toLong() * PIECE) } else null
                file = RandomAccessFile(part, "rw").apply { if (old == null) setLength(0) }
                if (old != null) { length = old.length; pieces = count(length); have.or(old.have); noted = have.cardinality(); unsure = true } else map.delete()
                job = scope.launch(Dispatchers.IO) {
                    try { fetch() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        synchronized(lock) { error = e as? IOException ?: IOException("Unable to cache this track", e); lock.notifyAll() }
                    }
                }
            }
        }
        /** Writes down which pieces are here, once they have really reached the disk. */
        private fun note() { if (!stays || length <= 0) return; runCatching { file?.fd?.sync(); val t = File(dir, map.name + ".new"); t.writeText("$key\n$length\n" + String(CharArray(pieces) { if (have[it]) '1' else '0' })); if (!t.renameTo(map)) { t.copyTo(map, true); t.delete() }; noted = have.cardinality() } }

        private suspend fun fetch() {
            var fails = 0; var since = 0L; var renewed = 0L
            while (currentCoroutineContext().isActive) {
                if (halted) synchronized(lock) { if (!closed && have.cardinality() != noted) note() }
                if (halted || window > 0 && synchronized(lock) { pieces > 0 && have.nextClearBit(want) - want > window && have.nextClearBit(want) < pieces }) { delay(150); continue }
                val i = synchronized(lock) { if (pieces < 0) 0 else { var n = have.nextClearBit(want); if (n >= pieces) n = have.nextClearBit(0); if (n >= pieces) -1 else n } }
                if (i < 0) break
                // Several pieces in one go while they are missing in a row.
                val span = synchronized(lock) { if (pieces < 0) 2 else { val e = have.nextSetBit(i).let { if (it < 0) pieces else it }; (e - i).coerceIn(1, 4) } }
                val had = partialEnd
                try { piece(i, span); fails = 0 } catch (e: CancellationException) { throw e } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    val code = (e as? HttpError)?.code
                    // The link has run out half way: a new one to the same file goes on where the old one stopped.
                    if (code in listOf(401, 403, 404, 410) && length > 0 && (renewed == 0L || System.nanoTime() - renewed > 60_000_000_000L)) {
                        renewed = System.nanoTime()
                        val s = try { renew?.invoke(key) } catch (x: CancellationException) { currentCoroutineContext().ensureActive(); null } catch (_: Exception) { null }
                        if (s != null && !s.local && !s.hls && s.url != url) { url = s.url; headers = s.headers; continue }
                    }
                    if (partialEnd != had) fails = 0
                    if (++fails == 1) since = System.nanoTime()
                    // A line that is gone may come back, and until then there is still music in store. Only a clear no, or a song that never began, ends it.
                    val wait = code == null && length > 0 && Streams.offline(e) && System.nanoTime() - since < PATIENCE * 1_000_000
                    if (code in listOf(401, 403, 404, 410, 429) || fails >= 4 && !wait) { synchronized(lock) { error = e; lock.notifyAll() }; return }
                    delay(minOf(400L * fails * fails, 3000L))
                }
            }
            // Windows lets no one rename a file that is open: it is closed, put in its place and opened again. Whoever reads waits at the lock for that moment.
            synchronized(lock) { if (!closed) { file?.close(); try { if (!part.renameTo(done)) { part.copyTo(done, true); part.delete() } } catch (e: IOException) { done.delete(); error = e }; map.delete(); file = RandomAccessFile(if (done.exists()) done else part, "r"); lock.notifyAll() } }
            trim()
        }
        // Some servers cap ranges below PIECE, so one piece may come in several
        // responses. What lies before this mark in its piece can be read already.
        @Volatile private var partialEnd = 0L
        /** Where the bytes that can be read without a gap from [at] on come to an end; [at] itself when there are none. */
        private fun ready(at: Long): Long {
            val i = (at / PIECE).toInt(); val n = have.nextClearBit(i); val whole = minOf(length, n.toLong() * PIECE)
            return maxOf(at, if (partialEnd > whole && partialEnd / PIECE == n.toLong()) partialEnd else whole)
        }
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
                    if (unsure && length != total) { have.clear(); noted = 0; length = total; file?.setLength(0) }
                    unsure = false
                    if (length >= 0 && length != total) throw IOException("The song size changed during transfer")
                    pieces = count(total)
                    length = total
                    lock.notifyAll()
                }
                val input = r.body.byteStream(); val buf = ByteArray(SIP)
                var offset = if (whole) 0L else from
                while (offset <= last) {
                    val at = (offset / PIECE).toInt()
                    val pieceEnd = minOf(total, (at + 1L) * PIECE)
                    val need = input.read(buf, 0, minOf(buf.size.toLong(), minOf(pieceEnd, last + 1) - offset).toInt()); if (need < 0) throw java.io.EOFException("The line dropped")
                    synchronized(lock) {
                        if (closed) return@runInterruptible
                        file!!.seek(offset)
                        file!!.write(buf, 0, need)
                        offset += need
                        partialEnd = offset
                        if (offset == pieceEnd) { have.set(at); if (have.cardinality() - noted >= 4) note() }; lock.notifyAll()
                    }
                    // Paused: not one more byte.
                    if (halted) return@runInterruptible
                    // The listener jumped somewhere else: go there first.
                    if (!whole && synchronized(lock) { want !in i..at + 4 && !have[want] }) return@runInterruptible
                }
            }
        }
        /** Waits until the song's size is known. */
        fun size(): Long { synchronized(lock) { val until = System.currentTimeMillis() + 25_000; while (length < 0 && error == null && !closed) { val w = until - System.currentTimeMillis(); if (w <= 0) throw IOException("No answer"); lock.wait(w) }; if (length < 0) error?.let { throw it }; return length } }
        /** Reads up to [n] bytes at [at], waiting for them; -1 at the end. */
        fun read(at: Long, b: ByteArray, off: Int, n: Int): Int {
            if (size() <= at) return -1
            synchronized(lock) {
                touched = System.currentTimeMillis(); val i = (at / PIECE).toInt(); want = i
                val until = System.currentTimeMillis() + 30_000
                while (ready(at) <= at) { error?.let { throw it }; if (closed) throw IOException("Closed"); val w = until - System.currentTimeMillis(); if (w <= 0) throw IOException("The network is too slow"); lock.wait(w) }
                val end = ready(at); val k = minOf(n.toLong(), end - at).toInt()
                file!!.seek(at); file!!.readFully(b, off, k); return k
            }
        }
        fun hold() = synchronized(lock) { readers++; touched = System.currentTimeMillis() }
        fun drop() = synchronized(lock) { readers--; touched = System.currentTimeMillis() }
        /** Waits for the whole song. */
        suspend fun whole(progress: (Float) -> Unit): File { while (!complete || !done.exists()) { if (synchronized(lock) { closed }) throw IOException("Download closed"); error?.let { throw it }; progress(synchronized(lock) { if (pieces <= 0) 0f else have.cardinality().toFloat() / pieces }); delay(200) }; return done }
        /** [keep]: what has come in of a download waits for the next try. */
        fun close(keep: Boolean = true) { job.cancel(); val wait = keep && stays && length > 0; synchronized(lock) { if (closed) return; if (wait && part.exists() && have.cardinality() != noted) note(); closed = true; runCatching { file?.close() }; lock.notifyAll() }; if (!wait) { part.delete(); map.delete() } }
    }
}
