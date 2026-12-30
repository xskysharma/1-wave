package app.bbmplay.data

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The covers of downloaded songs. They stay for as long as the songs do: without a network, and when the picture cache is emptied. */
class KeptCovers(private val dir: File) {
    private val here = ConcurrentHashMap.newKeySet<String>()
    private val one = Mutex()
    private fun key(url: String) = java.security.MessageDigest.getInstance("SHA-256").digest(name(url).toByteArray()).take(12).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) } + ".jpg"

    /** Looks once at what lies on the disk. */
    suspend fun open() = withContext(Dispatchers.IO) { dir.listFiles()?.forEach { if (it.name.endsWith(".jpg") && it.length() > 0) here += it.name else it.delete() } }
    /** The kept copy of this picture, in any of its sizes. Never touches the disk. */
    fun of(url: String): File? = if (here.isEmpty()) null else key(url).let { k -> if (k in here) File(dir, k) else null }
    /** Fetches the picture unless it is here; false when it could not be had. */
    suspend fun keep(url: String?): Boolean {
        if (url == null || !url.startsWith("http")) return true
        return one.withLock { withContext(Dispatchers.IO) {
            val k = key(url); if (k in here) return@withContext true
            val b = YtMusic.ways(url, SIZE).firstNotNullOfOrNull { w -> try { runInterruptible { Net.media.newCall(Net.request(w)).execute().use { r -> if (r.isSuccessful) r.body.bytes().takeIf { it.isNotEmpty() } else null } } } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } ?: return@withContext false
            // Written beside and then renamed, so that no half picture is ever shown.
            runCatching { dir.mkdirs(); val n = File(dir, "$k.new"); n.writeBytes(b); check(n.renameTo(File(dir, k))); here += k }.isSuccess
        } }
    }
    /** Lets the picture go, unless one of the songs that [stay] still shows it. */
    fun drop(url: String?, stay: List<Track>) { val u = url ?: return; if (stay.any { t -> t.art?.let(::name) == name(u) }) return; val k = key(u); if (here.remove(k)) File(dir, k).delete() }

    companion object {
        /** Large enough for a phone and for every list, small enough for a thousand songs. */
        const val SIZE = 720
        /** One name for a picture in all its sizes. */
        fun name(url: String) = url.replace(Regex("=[wsh]\\d+[^/]*$"), "").substringBefore('?').let { if ("/rest/getCoverArt" in it) url.replace(Regex("&size=\\d+"), "") else it }
    }
}
