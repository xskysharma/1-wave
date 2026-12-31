package app.bbmplay.data

import app.bbmplay.audio.Lap
import kotlinx.serialization.Serializable
import java.io.File

/** Finds the video that belongs to a song. Names only narrow it down: whether it really holds the same recording is heard afterwards. */
object Clips {
    /** What was found for a song: [clip] is null when there is nothing, and that is asked again after a few days. */
    @Serializable data class Found(val clip: String?, val laps: List<Lap> = emptyList(), val at: Long = 0)
    private val still = Regex("""(?i)\b(?:lyrics?|lyrical|letra|audio|visuali[sz]er|jukebox|status|slideshow)\b""")
    private val strange = Regex("""(?i)\b(?:reaction|cover|karaoke|tutorial|lesson|instrumental|8d|slowed|reverb|sped up|nightcore|mashup|remix|live|concert|dance practice|behind the scenes|making of|teaser|trailer|promo|full album|loop|1 hour|shorts?)\b""")

    fun fits(t: Track) = !t.live && t.source != Source.Archive && t.title.isNotBlank() && (t.video || t.artist.isNotBlank()) && (t.seconds == 0 || t.seconds in 40..1200)

    /** The best three, the official ones first. */
    fun rank(t: Track, rows: List<Pair<Track, Boolean>>): List<Track> { val name = Match.core(t.title); val who = t.artists.map { Match.plain(it.name) }.filter { it.length > 1 }
        return rows.mapIndexedNotNull { i, (v, own) -> val said = Match.plain(v.title); val by = said + " " + Match.plain(v.artist)
            if (name.isEmpty() || name !in said || who.isNotEmpty() && who.none { it in by } && !own) return@mapIndexedNotNull null
            // A video may tell a story around the song, but hardly one of ten minutes.
            if (t.seconds > 0 && v.seconds > 0 && (v.seconds < t.seconds * 0.6 || v.seconds > t.seconds + 420)) return@mapIndexedNotNull null
            var p = -i * 0.3; if (own) p += 5; if (who.any { it in by }) p += 2; if (still.containsMatchIn(v.title)) p -= 4
            if (strange.findAll(v.title).any { !t.title.contains(it.value, true) }) p -= 5
            v to p }.filter { it.second > -4 }.sortedByDescending { it.second }.take(3).map { it.first } }

    suspend fun find(t: Track): List<Track> = rank(t, YtMusic.clips(t.title.replace(Regex("""(?i)\s*[\[(](?:from|feat|ft)\b[^)\]]*[)\]]"""), "") + " " + t.artists.take(2).joinToString(" ") { it.name }))

    private fun file(id: String) = Net.cacheDir?.let { File(it, "clips/" + java.security.MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { b -> "%02x".format(java.util.Locale.ROOT, b) } + ".json") }
    fun kept(id: String): Found? = file(id)?.takeIf { it.isFile }?.let { f -> runCatching { json.decodeFromString<Found>(f.readText()) }.getOrNull() }?.takeIf { it.clip != null || System.currentTimeMillis() - it.at < 3 * 86_400_000L }
    fun keep(id: String, f: Found) { runCatching { val to = file(id) ?: return; to.parentFile.mkdirs(); to.writeText(json.encodeToString(Found.serializer(), f.copy(at = System.currentTimeMillis()))); to.parentFile.listFiles()?.takeIf { it.size > 1200 }?.sortedByDescending { it.lastModified() }?.drop(1000)?.forEach { it.delete() } } }
}
