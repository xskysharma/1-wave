package app.bbmplay.data

import kotlinx.serialization.Serializable
import java.text.Normalizer
import kotlin.math.abs

/** How well a found song answers one that was asked for. */
@Serializable enum class Fit { Wait, Sure, Check, None }
data class Scored(val track: Track, val points: Double, val fit: Fit)

/** Tells whether two services mean the same recording when only names and lengths are known. */
object Match {
    private val brackets = Regex("""\([^)]*\)|\[[^]]*]""")
    private val guests = Regex("""\s(?:feat|ft|featuring)\b.*$""")
    private val tail = Regex("""\s[-–—]\s.*$""")
    private val between = Regex("""\s*(?:[,;/&•]|\s(?:feat|ft|featuring|and|with|x)\b\.?)\s*""")
    private val other = listOf("live", "remix", "karaoke", "instrumental", "acoustic", "cover", "sped up", "slowed", "reverb", "nightcore", "demo", "8d", "lofi", "lo-fi", "tribute", "reprise", "mashup", "a cappella", "unplugged")
        .associateWith { Regex("""(?<![\p{L}\p{N}])${Regex.escape(it)}(?![\p{L}\p{N}])""") }

    /** Letters, digits and the vowel signs of Indian scripts; accents on Latin letters don't count. */
    internal fun plain(s: String): String = buildString {
        for (c in Normalizer.normalize(s.lowercase(), Normalizer.Form.NFKD)) when {
            c in '\u0300'..'\u036f' -> {}
            c.isLetterOrDigit() || c.category == CharCategory.NON_SPACING_MARK || c.category == CharCategory.COMBINING_SPACING_MARK -> append(c)
        }
    }
    /** The title without guests, versions and films. A title that is nothing else stays whole. */
    internal fun core(title: String): String {
        val t = title.lowercase()
        return plain(t.replace(brackets, " ").replace(guests, "").replace(tail, "")).ifEmpty { plain(t) }
    }
    private fun people(s: String) = (between.split(s.lowercase()) + s).map(::plain).filter { it.isNotEmpty() }.distinct()
    private fun samePerson(a: String, b: String) = a == b || minOf(a.length, b.length) >= 4 && (a in b || b in a)
    internal fun versions(title: String): Set<String> { val t = title.lowercase(); return other.filterValues { it.containsMatchIn(t) }.keys }

    fun score(w: Import.Wanted, f: Track): Scored {
        val a = core(w.title); val b = core(f.title)
        val same = a.isNotEmpty() && a == b
        var p = when { a.isEmpty() || b.isEmpty() -> return Scored(f, 0.0, Fit.None); same -> 3.0; minOf(a.length, b.length) >= 3 && (a in b || b in a) -> 1.6; else -> return Scored(f, 0.0, Fit.None) }
        val mine = people(w.artist); val its = people(f.artist)
        val known = mine.isNotEmpty() && its.isNotEmpty()
        if (known) { if (mine.any { m -> its.any { samePerson(m, it) } }) p += 2 else return Scored(f, 0.5, Fit.None) }
        val off = if (w.seconds > 0 && f.seconds > 0) abs(w.seconds - f.seconds) else -1
        if (off >= 0) p += if (off <= 3) 1.5 else if (off <= 12) 0.6 else -1.0
        val version = versions(w.title) == versions(f.title)
        if (!version) p -= 2
        if (w.album.isNotBlank() && f.album != null && core(w.album) == core(f.album.name)) p += 0.5
        return Scored(f, p, if (same && known && version && off <= 12) Fit.Sure else if (p >= 2.5) Fit.Check else Fit.None)
    }

    /** Everything found, best first. The order of the search decides between equals. */
    fun rank(w: Import.Wanted, found: List<Track>): List<Scored> =
        found.distinctBy { it.id }.map { score(w, it) }.sortedWith(compareByDescending<Scored> { it.fit == Fit.Sure }.thenByDescending { it.points })

    suspend fun find(w: Import.Wanted, search: suspend (String) -> List<Track>): List<Scored> {
        val first = rank(w, search("${w.title} ${w.artist}".trim()).take(10))
        if (first.firstOrNull()?.fit.let { it == Fit.Sure || it == Fit.Check }) return first
        // Long titles with films and guests can hide the song from the search.
        val short = w.title.replace(brackets, " ").replace(tail, "").trim().ifEmpty { w.title } + " " + w.artist.split(',', ';').first().trim()
        if (short.trim().equals("${w.title} ${w.artist}".trim(), true)) return first
        return rank(w, first.map { it.track } + search(short.trim()).take(10))
    }
}
