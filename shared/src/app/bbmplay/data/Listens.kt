package app.bbmplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File

/** One listening for ListenBrainz. [at] is when the song began, in seconds. */
@Serializable data class Listen(val at: Long, val title: String, val artist: String, val album: String? = null, val seconds: Int = 0, val video: String? = null)

/** A listening diary on ListenBrainz, or on a server of one's own that speaks the same language. It stays off until the user enters a token, and what can't be sent waits on the device. */
class Listens(private val dir: File, private val token: () -> String?, private val host: () -> String, private val version: String, private val post: suspend (String, Map<String, String>, String) -> Unit = { u, h, b -> Net.text(u, h, b, tries = 1) }) {
    private val file = File(dir, "listens.json"); private val gate = Mutex(); private val sending = Mutex()
    private var waiting: List<Listen>? = null
    private fun load() = waiting ?: runCatching { json.decodeFromString<List<Listen>>(file.readText()) }.getOrDefault(emptyList()).also { waiting = it }
    private fun keep(l: List<Listen>) { waiting = l; runCatching { dir.mkdirs(); val n = File(dir, "listens.new"); n.writeText(json.encodeToString(l)); if (!n.renameTo(file)) { file.delete(); n.renameTo(file) } } }
    suspend fun left(): Int = withContext(Dispatchers.IO) { gate.withLock { load().size } }
    suspend fun forget() = withContext(Dispatchers.IO) { gate.withLock { keep(emptyList()) } }
    private fun head(t: String) = mapOf("Authorization" to "Token $t")
    private fun url(what: String) = root(host()) + what

    /** "Listening now", which nobody keeps: when it fails there is nothing to make up for. */
    suspend fun now(t: Track) { val k = token() ?: return; val l = of(t, 0) ?: return
        try { post(url("submit-listens"), head(k), body("playing_now", listOf(l))) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
    suspend fun heard(t: Track, at: Long) { if (token() == null) return; val l = of(t, at) ?: return; withContext(Dispatchers.IO) { gate.withLock { keep((load() + l).takeLast(5000)) } }; send() }

    /** Sends what waits. Returns null when all went well, else what is wrong. */
    suspend fun send(): String? = sending.withLock { var size = 50
        while (true) { val k = token() ?: return null; val some = withContext(Dispatchers.IO) { gate.withLock { load().take(size) } }; if (some.isEmpty()) return null
            try { post(url("submit-listens"), head(k), body(if (some.size == 1) "single" else "import", some)) }
            catch (e: CancellationException) { throw e }
            catch (e: HttpError) { when { e.code == 401 || e.code == 403 -> return "The token was not accepted"
                // Something in there is refused for ever: found by asking one at a time, and only that one is dropped.
                e.code == 400 && some.size > 1 -> { size = 1; continue }; e.code == 400 -> {}; else -> return "ListenBrainz is not answering. Your songs wait here" } }
            catch (_: Exception) { return "No connection. Your songs wait here" }
            withContext(Dispatchers.IO) { gate.withLock { keep(load() - some.toSet()) } } }
        @Suppress("UNREACHABLE_CODE") null }

    private fun of(t: Track, at: Long): Listen? { val a = t.artists.joinToString(", ") { it.name }.trim(); return if (t.live || t.title.isBlank() || a.isBlank()) null else Listen(at, t.title, a, t.album?.name?.takeIf { it.isNotBlank() && it != "<unknown>" }, t.seconds, t.id.takeIf { t.source == Source.YouTube }) }
    internal fun body(kind: String, l: List<Listen>) = buildJsonObject { put("listen_type", kind); putJsonArray("payload") { for (x in l) addJsonObject { if (kind != "playing_now") put("listened_at", x.at)
        putJsonObject("track_metadata") { put("artist_name", x.artist); put("track_name", x.title); x.album?.let { put("release_name", it) }
            putJsonObject("additional_info") { put("media_player", "1-wave"); put("submission_client", "1-wave"); put("submission_client_version", version); if (x.seconds > 0) put("duration_ms", x.seconds * 1000L); x.video?.let { put("origin_url", "https://music.youtube.com/watch?v=$it"); put("music_service", "music.youtube.com") } } } } } }.toString()
    companion object {
        const val HOST = "https://api.listenbrainz.org/1/"
        fun root(s: String): String { val t = s.trim().ifEmpty { return HOST }.let { if ("://" in it) it else "https://$it" }.trimEnd('/'); return if (t.endsWith("/1")) "$t/" else "$t/1/" }
        /** Half the song or four minutes, as ListenBrainz asks; very short pieces don't count. */
        fun enough(heardMs: Long, lengthMs: Long) = lengthMs >= 30_000 && heardMs >= minOf(240_000L, lengthMs / 2)
        /** The user's name for a token; an error when it isn't valid. */
        suspend fun check(host: String, token: String): String { val r = Net.json(root(host) + "validate-token", mapOf("Authorization" to "Token $token"), tries = 1); if (r["valid"].str != "true") throw java.io.IOException(tr("This token isn't valid")); return r["user_name"].str.orEmpty() }
    }
}
