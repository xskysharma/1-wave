package app.bbmplay.data

import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

/** A file the user chose. It is opened when it is read, so a large archive never has to fit into memory. */
class Picked(val name: String, val open: () -> InputStream)

/** Song lists out of the files that music services give their users, and out of the archives those come in. */
object ListFiles {
    private const val TEXT = 32 * 1024 * 1024
    private const val ALL = 256L * 1024 * 1024
    private const val ENTRIES = 20_000
    private val kinds = setOf("json", "csv", "tsv", "txt", "xml", "m3u", "m3u8")
    private fun unknown() = IOException(tr("There are no songs 1-wave can read in this file. Choose the export itself: a ZIP, JSON, CSV, XML or text file."))
    private fun large() = IOException(tr("This file is too large to read. Unpack it and choose the playlist file inside."))

    fun read(f: Picked): List<Import.Found> {
        val out = f.open().use { s -> val b = BufferedInputStream(s, 65536); if (zipped(b)) archive(b) else one(f.name, b, false) }
        val seen = HashMap<String, Int>()
        val lists = out.filter { it.wanted.isNotEmpty() }.map { x ->
            // Two lists of one name stay two lists, here and at the next import.
            val n = seen.merge(x.origin.orEmpty(), 1, Int::plus)!!
            val whole = if (n > 1 && x.origin != null) x.copy(origin = "${x.origin}#$n") else x
            if (whole.wanted.size <= PlaylistFiles.LIMIT) whole else whole.copy(wanted = whole.wanted.take(PlaylistFiles.LIMIT), notice = "Only the first 10,000 songs of this list were read.")
        }
        return lists.ifEmpty { throw unknown() }
    }

    private fun peek(b: BufferedInputStream, n: Int): ByteArray {
        b.mark(n + 1); val a = ByteArray(n); var k = 0
        while (k < n) { val r = b.read(a, k, n - k); if (r < 0) break; k += r }
        b.reset(); return a.copyOf(k)
    }
    private fun zipped(b: BufferedInputStream) = peek(b, 4).let { it.size == 4 && it[0] == 'P'.code.toByte() && it[1] == 'K'.code.toByte() && it[2].toInt() == 3 && it[3].toInt() == 4 }

    private fun archive(s: InputStream): List<Import.Found> {
        val out = ArrayList<Import.Found>(); var songs: String? = null; var lists: String? = null
        var left = ALL; var count = 0
        fun walk(z: ZipInputStream, deep: Int) {
            while (true) {
                if (Thread.interrupted()) throw InterruptedException()
                val e = z.nextEntry ?: return
                if (++count > ENTRIES) throw large()
                val name = e.name.replace('\\', '/').substringAfterLast('/'); val kind = name.substringAfterLast('.', "").lowercase()
                if (e.isDirectory || name.startsWith(".")) continue
                // What is read out of an archive is counted as it comes: the sizes written inside can lie.
                val counted = object : InputStream() {
                    override fun read(): Int { val c = z.read(); if (c >= 0 && --left < 0) throw large(); return c }
                    override fun read(b: ByteArray, o: Int, n: Int): Int { val k = z.read(b, o, n); if (k > 0) { left -= k; if (left < 0) throw large() }; return k }
                }
                if (kind == "zip" && deep < 2) { walk(ZipInputStream(counted), deep + 1); continue }
                if (kind !in kinds) continue
                try {
                    when {
                        name.equals("Apple Music Library Tracks.json", true) -> songs = text(counted)
                        name.equals("Apple Music Library Playlists.json", true) -> lists = text(counted)
                        else -> out += one(name, BufferedInputStream(counted, 65536), true)
                    }
                } catch (e: InterruptedException) { throw e }
                catch (e: Exception) { if (left < 0) throw e /* Archives also hold searches, receipts and history. */ }
            }
        }
        walk(ZipInputStream(s), 0)
        songs?.let { t -> runCatching { out += apple(t, lists) } }
        return out
    }

    /** [strict]: only what is plainly a song list counts, because nobody chose this very file. */
    private fun one(name: String, b: BufferedInputStream, strict: Boolean): List<Import.Found> {
        val start = decode(peek(b, 600), cut = true).trimStart()
        if (start.startsWith("<?xml") || start.startsWith("<!DOCTYPE plist") || start.startsWith("<plist")) return Plist(b.bufferedReader()).library(title(name))
        return parse(name, text(b), strict)
    }
    private fun text(s: InputStream): String {
        val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536)
        while (true) { val n = s.read(b); if (n < 0) break; if (o.size() + n > TEXT) throw large(); o.write(b, 0, n) }
        return decode(o.toByteArray())
    }
    /** Apple Music writes its text files in UTF-16, older spreadsheets in the code page of Windows. */
    internal fun decode(b: ByteArray, cut: Boolean = false): String {
        fun at(i: Int) = b.getOrNull(i)?.toInt()?.and(255)
        if (at(0) == 0xFF && at(1) == 0xFE) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (at(0) == 0xFE && at(1) == 0xFF) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        val s = String(b, Charsets.UTF_8).removePrefix("\uFEFF")
        // One broken letter can be the cut end of a look at the start. Otherwise it means another code page.
        return if (s.count { it == '\uFFFD' } > if (cut) 1 else 0) String(b, charset("windows-1252")) else s
    }
    private fun title(file: String) = file.substringAfterLast('/').substringBeforeLast('.').replace(Regex("""[ _-]videos$""", RegexOption.IGNORE_CASE), "").trim().ifEmpty { "Imported songs" }
    private fun origin(kind: String, name: String) = "$kind:${name.trim().lowercase()}"
    private fun likes(name: String) = name.trim().lowercase() in setOf("liked songs", "liked music", "liked videos", "liked", "favorite songs", "favourite songs", "favorites", "favourites", "loved tracks", "favorite tracks", "favourite tracks")

    fun parse(name: String, text: String, strict: Boolean = false): List<Import.Found> {
        val t = text.trim()
        if (t.startsWith("{") || t.startsWith("[")) return fromJson(name, t)
        if (t.startsWith("#EXTM3U")) return listOf(m3u(title(name), t))
        table(t)?.let { return songs(title(name), it) }
        if (strict) return emptyList()
        val lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.count { " - " in it } * 2 < lines.size) return emptyList()
        return listOf(Import.Found(title(name), lines.map(Import::spoken), origin = origin("text", title(name))))
    }

    private fun fromJson(name: String, t: String): List<Import.Found> {
        val root = json.parseToJsonElement(t)
        if (root["format"].str == "1-wave/1") return PlaylistFiles.read(t).let { d -> listOf(Import.Found(d.name, d.songs.map { Import.Wanted(it.title, it.artist, it.seconds, it.video) }, origin = origin("1-wave", d.name), liked = likes(d.name))) }
        // "YourLibrary.json" in Spotify's data: the liked songs, without their lengths.
        val liked = root["tracks"].list.mapNotNull { x -> Import.Wanted(x["track"].str?.trim()?.ifEmpty { null } ?: return@mapNotNull null, x["artist"].str.orEmpty().trim(), 0, album = x["album"].str.orEmpty().trim()) }
        if (liked.isNotEmpty()) return listOf(Import.Found("Liked songs", liked, origin = "spotify:liked", liked = true))
        val lists = Import.spotifyFile(root)
        if (lists.isNotEmpty()) return lists.map { it.copy(origin = origin("spotify", it.name)) }
        return if (root.list.isNotEmpty()) apple(t, null).map { if (it.name == "Apple Music") it.copy(name = title(name)) else it } else emptyList()
    }

    /** The two files in the copy of the data that Apple gives out: all songs, and playlists that point to them. */
    internal fun apple(songs: String, lists: String?): List<Import.Found> {
        val all = LinkedHashMap<String, Import.Wanted>(); val loved = ArrayList<Import.Wanted>()
        json.parseToJsonElement(songs).list.forEachIndexed { i, x ->
            val w = Import.Wanted(x["Title"].str?.trim()?.ifEmpty { null } ?: return@forEachIndexed, x["Artist"].str.orEmpty().trim(), ((x["Track Duration"].long ?: 0L) / 1000L).coerceIn(0L, 86400L).toInt(), album = x["Album"].str.orEmpty().trim())
            all[x["Track Identifier"].str ?: "row $i"] = w
            if (x["Favorite Status - Track"].str.equals("FAVORITE", true) || x["Track Like Rating"].str.equals("liked", true)) loved += w
        }
        if (all.isEmpty()) return emptyList()
        val out = ArrayList<Import.Found>()
        if (loved.isNotEmpty()) out += Import.Found("Favourite songs", loved, origin = "apple:liked", liked = true)
        if (lists != null) for (p in json.parseToJsonElement(lists).list) {
            val ids = p["Playlist Item Identifiers"].list; val name = p["Title"].str ?: continue; val found = ids.mapNotNull { all[it.str] }
            if (found.isNotEmpty()) out += Import.Found(name, found, origin = origin("apple", name), notice = if (found.size < ids.size) "${ids.size - found.size} entries are not in this export." else null)
        }
        if (out.isEmpty()) out += Import.Found("Apple Music", all.values.toList(), origin = "apple:library")
        return out
    }

    private fun m3u(name: String, t: String): Import.Found {
        val out = ArrayList<Import.Wanted>(); val info = Regex("""^#EXTINF:\s*(-?\d+)[^,]*,(.*)$""")
        for (l in t.lineSequence()) { val m = info.find(l.trim()) ?: continue; if (m.groupValues[2].isNotBlank()) out += Import.spoken(m.groupValues[2]).copy(seconds = m.groupValues[1].toIntOrNull()?.coerceAtLeast(0) ?: 0) }
        return Import.Found(name, out, origin = origin("m3u", name))
    }

    // ---- tables
    internal class Table(val head: List<String>, val rows: List<List<String>>)
    private val titles = setOf("name", "track name", "track title", "title", "song title", "song", "song name", "track")
    private val artists = setOf("artist", "artists", "artist name", "artist name(s)", "artist names", "artist(s)", "artist name 1", "artist 1", "track artist")
    private val albums = setOf("album", "album name", "album title", "track album")
    private val videoIds = setOf("video id", "youtube music url", "song url", "youtube id")
    private val video = Regex("""[\w-]{11}""")
    private fun id(cell: String): String? = cell.trim().let { c -> if (video.matches(c)) c else if ("://" in c) Import.youtubeVideo(c) else null }

    /** A comma, a semicolon or a tab between the cells; line breaks may stand inside quotes. Null when this is no table of songs. */
    internal fun table(text: String): Table? {
        val first = text.lineSequence().first(); val sep = listOf('\t', ';', ',').maxByOrNull { s -> first.count { it == s } }!!
        val head = cells(first, sep).firstOrNull()?.map { it.trim().trimStart('\uFEFF').lowercase() } ?: return null
        val named = head.any { it in titles } && (sep in first)
        // Google writes the headings in the language of the account, but a video's id looks the same everywhere.
        val rest by lazy { cells(text, sep).drop(1) }
        if (!named && (head.first().let { id(it) != null && it.none { c -> c == ' ' } } || rest.take(20).let { r -> r.isEmpty() || r.any { id(it.first()) == null } })) return null
        if (named && head.none { it in artists || it in videoIds } && head.size < 2) return null
        return Table(head, rest)
    }
    private fun cells(text: String, sep: Char): List<List<String>> {
        val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val c = StringBuilder(); var quoted = false; var i = 0
        fun end() { row.add(c.toString()); c.setLength(0); if (row.size > 1 || row[0].isNotBlank()) rows.add(row); row = ArrayList() }
        while (i < text.length) {
            val ch = text[i++]
            when {
                quoted -> if (ch != '"') c.append(ch) else if (text.getOrNull(i) == '"') { c.append('"'); i++ } else quoted = false
                ch == '"' && c.isBlank() -> { c.setLength(0); quoted = true }
                ch == sep -> { row.add(c.toString()); c.setLength(0) }
                ch == '\n' -> end()
                ch != '\r' || sep == '\t' && text.getOrNull(i) != '\n' -> if (ch == '\r') end() else c.append(ch)
            }
        }
        if (c.isNotEmpty() || row.isNotEmpty()) end()
        return rows
    }
    /** One list, or several when a transfer tool wrote them all into one file. */
    internal fun songs(name: String, x: Table): List<Import.Found> {
        val h = x.head
        val t = h.indexOfFirst { it in titles }; val a = h.indexOfFirst { it in artists }; val al = h.indexOfFirst { it in albums }; val d = h.indexOfFirst { "duration" in it || it == "time" }
        val v = h.indexOfFirst { it in videoIds }.let { if (it < 0 && t < 0) 0 else it }; val l = h.indexOf("playlist name"); val k = h.indexOf("type")
        val whole = h.getOrNull(d).let { it == "time" || it?.contains("second") == true && "ms" !in it && "milli" !in it }
        fun clean(s: String) = s.trim().let { if (it.length > 1 && it[0] == '\'' && it[1] in "=@+-") it.drop(1) else it }
        val groups = LinkedHashMap<Pair<String, Boolean>, ArrayList<Import.Wanted>>()
        for (r in x.rows) {
            val title = r.getOrNull(t)?.let(::clean).orEmpty(); val id = r.getOrNull(v)?.let(::id)
            if (title.isEmpty() && id == null) continue
            val time = r.getOrNull(d)?.trim().orEmpty()
            val seconds = if (':' in time) time.split(':').fold(0L) { s, p -> s * 60 + (p.toLongOrNull() ?: 0L) } else (time.toDoubleOrNull()?.toLong() ?: 0L) / if (whole) 1 else 1000
            val list = r.getOrNull(l)?.trim().orEmpty().ifEmpty { name }; val liked = r.getOrNull(k)?.trim().equals("favorite", true) || likes(list)
            groups.getOrPut(list to liked) { ArrayList() } += Import.Wanted(title, clean(r.getOrNull(a).orEmpty()).replace(';', ','), seconds.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(), id, clean(r.getOrNull(al).orEmpty()))
        }
        return groups.map { (k, w) -> Import.Found(k.first, w, origin = origin(if (v >= 0) "youtube" else "table", k.first), liked = k.second) }
    }

    /**
     * Apple's own XML: "Export Library" and "Export Playlist". Read as it comes, because a large library is a large file,
     * and by hand, because an XML parser would follow the address of the DTD.
     */
    internal class Plist(private val r: BufferedReader) {
        private val names = setOf("Name", "Artist", "Album", "Total Time", "Loved", "Favorited", "Podcast", "Movie", "TV Show", "Track ID", "Master", "Folder", "Smart Info", "Distinguished Kind", "Music", "Visible", "Playlist Items")
        private class Tag(val name: String, val end: Boolean, val empty: Boolean)
        private fun until(stop: Char, keep: Boolean): String { val s = StringBuilder(); while (true) { val c = r.read(); if (c < 0) throw java.io.EOFException(); if (c.toChar() == stop) return s.toString(); if (keep) { if (s.length > 65536) throw large(); s.append(c.toChar()) } } }
        private fun tag(): Tag { while (true) { until('<', false); val t = until('>', true); if (t.startsWith("?") || t.startsWith("!")) continue; return Tag(t.trim('/').trim().substringBefore(' '), t.startsWith("/"), t.endsWith("/")) } }
        private fun words(): String { val s = until('<', true); until('>', false); return ENTITY.replace(s) { m -> when (val e = m.groupValues[1]) { "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; else -> runCatching { String(Character.toChars(if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt())) }.getOrDefault("") } } }
        private fun value(t: Tag, deep: Int): Any? { if (deep > 12) throw unknown(); return when (t.name) {
            "dict" -> if (t.empty) emptyMap<String, Any?>() else dict(deep) { it in names }
            "array" -> { val l = ArrayList<Any?>(); if (!t.empty) while (true) { val x = tag(); if (x.end) break; l += value(x, deep + 1) }; l }
            "true" -> true; "false" -> false
            else -> if (t.empty) "" else words() } }
        private fun dict(deep: Int, keep: (String) -> Boolean): Map<String, Any?> { val m = HashMap<String, Any?>(); while (true) { val k = tag(); if (k.end) return m; val name = words(); val v = value(tag(), deep + 1); if (keep(name)) m[name] = v } }

        fun library(file: String): List<Import.Found> {
            while (tag().name != "plist") {}
            tag()
            val songs = LinkedHashMap<String, Import.Wanted>(); val loved = ArrayList<Import.Wanted>(); val out = ArrayList<Import.Found>(); var mine = 0
            while (true) {
                val k = tag(); if (k.end) break
                when (words()) {
                    "Tracks" -> { if (!tag().empty) while (true) { val x = tag(); if (x.end) break; val id = words(); val s = value(tag(), 3) as? Map<*, *> ?: continue
                        if (songs.size >= 200_000) throw large()
                        if (s["Podcast"] == true || s["Movie"] == true || s["TV Show"] == true) continue
                        val w = Import.Wanted((s["Name"] as? String)?.trim()?.ifEmpty { null } ?: continue, (s["Artist"] as? String).orEmpty().trim(), ((s["Total Time"] as? String)?.toLongOrNull() ?: 0L).div(1000).coerceIn(0L, 86400L).toInt(), album = (s["Album"] as? String).orEmpty().trim())
                        songs[id] = w; if (s["Loved"] == true || s["Favorited"] == true) loved += w } }
                    "Playlists" -> for (p in value(tag(), 2) as? List<*> ?: emptyList<Any?>()) { p as? Map<*, *> ?: continue
                        // The library itself, folders and the lists that Music keeps for its own use.
                        if (p["Master"] == true || p["Folder"] == true || p["Music"] == true || p["Visible"] == false || p["Distinguished Kind"] != null) continue
                        val name = (p["Name"] as? String)?.ifBlank { null } ?: continue; val w = (p["Playlist Items"] as? List<*>).orEmpty().mapNotNull { songs[(it as? Map<*, *>)?.get("Track ID")] }
                        if (w.isNotEmpty()) { mine++; out += Import.Found(name, w, origin = origin("apple", name)) } }
                    else -> value(tag(), 2)
                }
            }
            if (loved.isNotEmpty()) out.add(0, Import.Found("Favourite songs", loved, origin = "apple:liked", liked = true))
            if (mine == 0 && songs.isNotEmpty()) out += Import.Found(file, songs.values.toList(), origin = origin("apple", file))
            return out
        }
        private companion object { val ENTITY = Regex("&(#x?[0-9a-fA-F]+|\\w+);") }
    }
}
