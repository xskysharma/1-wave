package app.bbmplay.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** On what terms a song is shared: shown beside it, and written into the file that is kept. */
@Serializable
data class Rights(
    /** "CC BY-SA 4.0", or in words. */
    val licence: String,
    /** The text of the licence. */
    val link: String? = null,
    /** Where the song comes from: the page that names its maker. */
    val page: String? = null,
    val from: String = "",
    /** False when it may be heard but not kept. */
    val save: Boolean = true,
)

object Licences {
    /** The name of an open licence from its address. Null for anything that isn't one: nothing is guessed. */
    fun name(url: String?): String? {
        val m = Regex("^https?://(?:www\\.)?creativecommons\\.org/(licenses|publicdomain|licences)/([a-z+-]+)(?:/(\\d\\.\\d))?(?:/|$)", RegexOption.IGNORE_CASE).find(url?.trim() ?: return null) ?: return null
        val kind = m.groupValues[2].lowercase(); val v = m.groupValues[3].let { if (it.isEmpty()) "" else " $it" }
        return when {
            m.groupValues[1].equals("publicdomain", true) -> when (kind) { "zero" -> "CC0$v"; "mark" -> "Public domain"; else -> null }
            kind == "publicdomain" -> "Public domain"
            kind in setOf("by", "by-sa", "by-nc", "by-nd", "by-nc-sa", "by-nc-nd", "by-nd-nc") -> "CC " + kind.uppercase() + v
            else -> null
        }
    }
    /** The same address over a safe line. */
    fun link(url: String?): String? = url?.trim()?.takeIf { name(it) != null }?.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
}

/** Whole albums that small labels give away under a Creative Commons licence, kept by the Internet Archive in FLAC. */
object FreeAlbums {
    /** Marks an album of this kind among the Archive's other collections. */
    const val MARK = "free:"
    /** Released by the labels themselves, under an open licence, and allowed to be kept. */
    private const val OPEN = "collection:netlabels AND mediatype:audio AND format:(Flac OR \"24bit Flac\") AND licenseurl:(*creativecommons.org*) AND NOT collection:stream_only"
    enum class Pick(val label: String, val more: String, val sort: String) {
        Loved("Most downloaded", "", "downloads desc"),
        Fresh("New releases", "", "publicdate desc"),
        Fine("In 24-bit", " AND format:(\"24bit Flac\")", "downloads desc"),
        Ambient("Ambient", " AND subject:(ambient)", "downloads desc"),
        Electronic("Electronic", " AND subject:(electronic OR electronica OR techno OR house)", "downloads desc"),
        Jazz("Jazz and acoustic", " AND subject:(jazz OR acoustic OR folk)", "downloads desc"),
        Classical("Classical and piano", " AND subject:(classical OR piano OR orchestral)", "downloads desc"),
        Rock("Rock and indie", " AND subject:(rock OR indie OR punk)", "downloads desc"),
    }
    suspend fun shelf(p: Pick, rows: Int = 24) = Shelf(p.label, find(OPEN + p.more, p.sort, rows), strap = "FREE TO KEEP")
    suspend fun search(text: String): List<Entry> { val t = Concerts.words(text); return if (t.isEmpty()) emptyList() else find("$OPEN AND (title:($t) OR creator:($t) OR subject:($t))", "downloads desc", 36) }
    private suspend fun find(q: String, sort: String, rows: Int): List<Entry> = entries(Concerts.ask(q, sort, rows, "licenseurl"))
    /** The songs of this singer's free albums with that title: two albums at most are opened for it. */
    suspend fun holding(t: Track): List<Track> { val who = Concerts.words(t.artists.firstOrNull()?.name.orEmpty()); if (who.isEmpty()) return emptyList()
        val all = find("$OPEN AND creator:(\"$who\")", "downloads desc", 12).map { (it as Tile).card }; val album = t.album?.name?.let(Match::core)
        return all.sortedByDescending { album != null && Match.core(it.title) == album }.take(2).flatMap { c -> val l = try { Concerts.open(c).tracks } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }; l.filter { Match.core(it.title) == Match.core(t.title) } } }
    internal fun entries(d: JsonElement?): List<Entry> = d.at("response", "docs").list.mapNotNull { x ->
        val id = x["identifier"].str ?: return@mapNotNull null
        val licence = Licences.name(x["licenseurl"].one) ?: return@mapNotNull null
        Tile(Card(Kind.Concert, MARK + id, x["title"].one ?: return@mapNotNull null, listOfNotNull(x["creator"].one, licence).joinToString(" • "), Concerts.cover(id)))
    }
}

/** Recordings in FLAC from Wikimedia Commons, where everything is under a free licence or in the public domain. */
object Commons {
    private const val HOST = "https://commons.wikimedia.org/w/api.php"
    enum class Pick(val label: String, val query: String) {
        Orchestra("Orchestra", "symphony OR orchestra OR overture"),
        Piano("Piano", "piano OR sonata OR nocturne"),
        Chamber("Chamber music", "quartet OR quintet OR trio"),
        Voices("Voices", "choir OR aria OR song"),
    }
    suspend fun of(p: Pick) = search(p.query)
    suspend fun search(text: String, rows: Int = 50): List<Track> = tracks(Net.json("$HOST?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&gsrlimit=$rows&gsrsearch=${Net.enc("filemime:flac $text")}" +
        "&prop=imageinfo&iiprop=${Net.enc("url|size|mime|extmetadata")}&iiextmetadatalanguage=en&iiextmetadatafilter=${Net.enc("LicenseShortName|LicenseUrl|Artist|ObjectName")}", tries = 1))
    /** What somebody searches for, without the signs that mean something to the search itself. */
    suspend fun find(text: String): List<Track> = Concerts.words(text).let { if (it.isEmpty()) emptyList() else search(it) }

    internal fun tracks(d: JsonElement?): List<Track> { if (d["error"] != null) throw java.io.IOException("The search is busy. Try again in a moment"); return found(d) }
    private fun found(d: JsonElement?): List<Track> = d.at("query", "pages").list.sortedBy { it["index"].long ?: Long.MAX_VALUE }.mapNotNull { p ->
        val i = p["imageinfo"].at(0); val m = i["extmetadata"]; fun of(k: String) = m[k]["value"].str?.let(::plain)?.takeIf { it.isNotEmpty() }
        val url = i["url"].str?.takeIf { it.startsWith("https://upload.wikimedia.org/") } ?: return@mapNotNull null
        if (i["mime"].str?.contains("flac") != true) return@mapNotNull null
        // A page without a clear licence is still being looked at by the people there.
        val licence = of("LicenseShortName") ?: return@mapNotNull null
        val seconds = i["duration"].str?.toDoubleOrNull()?.toInt() ?: 0
        // Single words and signals are no music.
        if (seconds in 1..44) return@mapNotNull null
        val title = (of("ObjectName") ?: p["title"].str.orEmpty()).removePrefix("File:").replace(Regex("\\.flac$", RegexOption.IGNORE_CASE), "").replace('_', ' ').trim()
        Track(url, title.ifEmpty { return@mapNotNull null }, listOfNotNull(of("Artist")?.take(120)?.let { Ref(it) }), seconds = seconds, source = Source.Archive, quality = "FLAC",
            rights = Rights(licence, of("LicenseUrl")?.replaceFirst("http://", "https://")?.takeIf { it.startsWith("https://") }, i["descriptionurl"].str?.takeIf { it.startsWith("https://commons.wikimedia.org/") }, "Wikimedia Commons"))
    }
    private fun plain(html: String) = html.replace(Regex("(?is)<(style|script)\\b.*?</\\1>"), "").replace(Regex("<[^>]*>"), " ").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()
}

/** The Archive gives one value or a list of them. */
internal val JsonElement?.one: String? get() = (str ?: at(0).str)?.trim()?.takeIf { it.isNotEmpty() }
