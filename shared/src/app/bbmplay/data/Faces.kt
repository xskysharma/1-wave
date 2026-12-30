package app.bbmplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The pictures of singers, by address and by name. What was found once is kept on the disk: it is there without a network, and nobody is asked twice. */
class Faces(private val file: File, private val ask: suspend (String, String) -> String? = YtMusic::faceOf) {
    private val form = MapSerializer(String.serializer(), String.serializer())
    private val known: MutableMap<String, String> by lazy { ConcurrentHashMap(runCatching { json.decodeFromString(form, file.readText()) }.getOrNull().orEmpty()) }
    /** Who has no picture, until the app is started anew. */
    private val none = ConcurrentHashMap.newKeySet<String>()
    // A page full of singers asks for two at a time.
    private val gate = Semaphore(2)

    private fun keys(id: String?, name: String) = listOfNotNull(id?.takeIf { it.startsWith("UC") }, name.trim().lowercase().takeIf { it.isNotEmpty() }?.let { "n:$it" })
    /** With an address only the address counts: two singers can share a name. */
    fun of(id: String?, name: String): String? { val k = keys(id, name); return k.firstOrNull()?.let { known[it] } }
    fun missing(id: String?, name: String) = keys(id, name).firstOrNull()?.let { it in none } ?: true

    fun keep(id: String?, name: String, url: String?) {
        if (url.isNullOrBlank() || !url.startsWith("http")) return
        val face = YtMusic.face(url); val k = keys(id, name); if (k.isEmpty() || k.all { known[it] == face }) return
        if (known.size > 2000) known.clear()
        k.forEach { known[it] = face; none -= it }
        synchronized(this) { runCatching { file.parentFile?.mkdirs(); val t = File(file.path + ".new"); t.writeText(json.encodeToString(form, known.toMap())); if (!t.renameTo(file)) { file.delete(); t.renameTo(file) } } }
    }

    /** Looks a singer up. Null when there is no picture, or none can be had right now. */
    suspend fun find(id: String?, name: String): String? = withContext(Dispatchers.IO) { gate.withPermit {
        of(id, name) ?: if (missing(id, name)) null else try {
            val url = ask(id.orEmpty(), name)
            if (url.isNullOrBlank()) { keys(id, name).firstOrNull()?.let { none += it }; null } else { keep(id, name, url); of(id, name) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    } }
}
