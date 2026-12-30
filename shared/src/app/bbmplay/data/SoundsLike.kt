package app.bbmplay.data

import kotlinx.coroutines.*

/** Hears what was asked for on the device itself. The sound never leaves it and is never written down. */
interface Voice {
    /** Whether the voice pack is here. */
    val ready: Boolean
    /** The size of the pack, in bytes. */
    val size: Long
    /** Fetches the pack; [part] goes from 0 to 1. Throws when it can't. */
    suspend fun fetch(part: (Float) -> Unit)
    fun forget()
    /** Opens the microphone and listens until the speaker has finished or [enough] is called. Everything it may have been, the surest first; empty when nobody spoke. Throws [Deaf] when there is nothing to hear with. */
    suspend fun hear(draft: (String) -> Unit, loud: (Float) -> Unit): List<String>
    fun enough()
    /** Gives the memory back. */
    fun rest() {}
    class Deaf(why: String) : Exception(why)
}

/** Finds the song that was meant, although a name is easily misheard: every reading is looked up, as it is written and in Latin letters, and the songs that sound most like what was said come first. */
object SoundsLike {
    private val PAIRS = listOf("ph" to "f", "w" to "v", "z" to "j", "ee" to "i", "oo" to "u", "aa" to "a", "x" to "ks", "q" to "k", "ck" to "k", "sh" to "s", "c" to "k")
    private val ASIDE = Regex("\\(.*?\\)|\\[.*?]|- .*$"); private val BREATH = Regex("(?<=[bcdgjkt])h"); private val OTHER = Regex("remix|slowed|reverb|lofi|lo-fi|karaoke|cover|sped up|nightcore|lullab|instrumental|tribute", RegexOption.IGNORE_CASE); private val TWICE = Regex("(.)\\1+"); private val ENDS = Regex("[.,।?!…]+(\\s|$)")
    fun clean(s: String) = s.replace(ENDS, " ").trim()
    /** How a name sounds, roughly: the same for “Tum Hi Ho”, “Tum Hee Ho” and “तुम ही हो”. */
    internal fun key(s: String): String { var k = (if (Latin.reads(s)) Latin.of(s) else s).lowercase().replace(ASIDE, ""); k = java.text.Normalizer.normalize(k, java.text.Normalizer.Form.NFD); for ((a, b) in PAIRS) k = k.replace(a, b); return k.replace(BREATH, "").filter { it in 'a'..'z' || it in '0'..'9' }.replace(TWICE, "$1") }
    private fun alike(a: String, b: String, from: Int, to: Int): Float { val n = to - from; var last = IntArray(n + 1); var now = IntArray(n + 1); for (x in a) { for (j in 1..n) now[j] = if (x == b[from + j - 1]) last[j - 1] + 1 else maxOf(last[j], now[j - 1]); val t = last; last = now; now = t }; return 2f * last[n] / (a.length + n) }
    /** How well [a] is heard somewhere in [b], from 0 to 1. */
    internal fun near(a: String, b: String): Float { if (a.isEmpty() || b.isEmpty()) return 0f; if (a.length >= b.length) return alike(a, b, 0, b.length); var most = 0f; for (n in maxOf(1, a.length - 1)..a.length + 1) for (i in 0..b.length - n) most = maxOf(most, alike(a, b, i, i + n)); return most }
    internal fun score(t: Track, said: List<String>): Float { val title = key(t.title); val who = t.artists.map { key(it.name) }.filter { it.length > 3 }
        return said.maxOfOrNull { k -> val name = near(title, k) * minOf(1f, title.length / 4f); val by = who.map { it.length to near(it, k) }.filter { it.second > 0.7f }
            val told = ((if (name > 0.6f) title.length * name else 0f) + (by.maxOfOrNull { it.first } ?: 0)) / k.length
            name * 0.5f + (by.maxOfOrNull { it.second } ?: 0f) * 0.2f + minOf(1f, told) * 0.3f }?.let { if (OTHER.containsMatchIn(t.title) && said.none { k -> OTHER.containsMatchIn(k) }) it - 0.12f else it } ?: 0f }
    /** [mine] are songs that are already here; they are found without a network too. */
    suspend fun find(readings: List<String>, mine: List<Track> = emptyList(), look: suspend (String) -> List<Track> = { q -> YtMusic.search(q, SearchKind.Songs).entries.filterIsInstance<Song>().map { it.track } }): List<Track> = coroutineScope {
        val said = readings.map(::clean).filter { it.isNotEmpty() }.distinct(); val keys = said.map(::key).filter { it.isNotEmpty() }.distinct(); if (keys.isEmpty()) return@coroutineScope emptyList()
        val asked = (said + said.filter(Latin::reads).map(Latin::of)).distinct().take(6)
        val far = asked.map { q -> async(Dispatchers.IO) { try { withTimeoutOrNull(8000) { look(q) }.orEmpty().take(5).mapIndexed { i, t -> t to i } } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() } } }.awaitAll().flatten()
        withContext(Dispatchers.Default) { val near = mine.distinctBy { it.id }.map { it to score(it, keys) }.filter { it.second > 0.72f }
            (near + far.map { (t, i) -> t to score(t, keys) - 0.01f * i }).sortedByDescending { it.second }.map { it.first }.distinctBy { it.id }.distinctBy { key(it.title) + "|" + it.artists.firstOrNull()?.name.orEmpty().lowercase() }.take(6) } }
}
