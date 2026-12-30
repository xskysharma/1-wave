package app.bbmplay.data

import kotlinx.coroutines.CancellationException
import java.security.MessageDigest

/** A piece of a song, in milliseconds. */
data class Span(val from: Long, val to: Long)

/** The talking, adverts and silent endings in music videos, marked by the volunteers of SponsorBlock (sponsor.ajay.app, data under CC BY-NC-SA 4.0).
 *  Only the first four letters of a scrambled song number are sent. Many videos share them, so the service can't tell which one is playing. */
object Skips {
    private const val HOST = "https://sponsor.ajay.app/api/skipSegments/"
    private const val WHAT = "[\"music_offtopic\",\"sponsor\",\"selfpromo\",\"interaction\"]"
    private val kept = object : LinkedHashMap<String, List<Span>>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<Span>>?) = size > 120 }

    internal fun scrambled(id: String) = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    /** Nothing is ever skipped because of an error: without an answer the song simply plays. */
    suspend fun of(t: Track, lengthMs: Long): List<Span> {
        if (t.source != Source.YouTube || t.live) return emptyList()
        synchronized(kept) { kept[t.id] }?.let { return it }
        val text = try { Net.text("$HOST${scrambled(t.id).take(4)}?categories=${Net.enc(WHAT)}&actionType=skip", tries = 2) }
            catch (e: CancellationException) { throw e } catch (e: HttpError) { if (e.code == 404) "[]" else return emptyList() } catch (_: Exception) { return emptyList() }
        return runCatching { read(text, t.id, lengthMs) }.getOrDefault(emptyList()).also { l -> synchronized(kept) { kept[t.id] = l } }
    }
    /** The pieces for [id], in order and joined where they touch. Marks made for another cut of the video are left out. */
    internal fun read(text: String, id: String, lengthMs: Long): List<Span> {
        val mine = json.parseToJsonElement(text).list.firstOrNull { it["videoID"].str == id } ?: return emptyList()
        val all = mine["segments"].list.mapNotNull { s ->
            val of = s["videoDuration"].str?.toDoubleOrNull() ?: 0.0
            if (of > 0 && lengthMs > 0 && kotlin.math.abs(of * 1000 - lengthMs) > 3000) return@mapNotNull null
            val from = s["segment"].list.getOrNull(0).str?.toDoubleOrNull() ?: return@mapNotNull null; val to = s["segment"].list.getOrNull(1).str?.toDoubleOrNull() ?: return@mapNotNull null
            if (!from.isFinite() || !to.isFinite() || from < 0 || to - from < 0.5) null else Span((from * 1000).toLong(), (to * 1000).toLong().let { if (lengthMs > 0) minOf(it, lengthMs) else it })
        }.filter { it.to > it.from }.sortedBy { it.from }
        val out = ArrayList<Span>(); for (s in all) { val l = out.lastOrNull(); if (l != null && s.from <= l.to + 250) out[out.lastIndex] = Span(l.from, maxOf(l.to, s.to)) else out += s }
        // Marks that cover nearly everything are a mistake or a prank.
        return if (lengthMs > 0 && out.sumOf { it.to - it.from } > lengthMs * 0.8) emptyList() else out
    }
}
