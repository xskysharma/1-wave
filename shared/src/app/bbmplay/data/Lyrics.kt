package app.bbmplay.data

import kotlinx.coroutines.sync.withLock

/** Lyrics from LRCLIB, an open library: word by word where somebody timed the words, else line by line. */
object LyricsFinder {
    private const val HOST = "https://lrclib.net/api"

    private val kept = object : LinkedHashMap<String, java.util.Optional<Lyrics>>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, java.util.Optional<Lyrics>>?) = size > 80 }
    private val one = kotlinx.coroutines.sync.Mutex()
    /** Asked once for each song, however many places show it. What was found stays on the device: the same song has its words without a connection too, and while the library is down. */
    suspend fun find(t: Track): Lyrics? = one.withLock { val key = t.id + t.artist; synchronized(kept) { kept[key] }?.let { return@withLock it.orElse(null) }; val sure = t.seconds in 1..3600
        fun keep(l: Lyrics?) { if (sure) synchronized(kept) { kept[key] = java.util.Optional.ofNullable(l) } }
        (beside(t) ?: stored(key))?.let { keep(it); return@withLock it }
        val l = try { search(t).also { if (it != null && sure) store(key, it) } ?: spare(t) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return@withLock spare(t) ?: throw e }
        keep(l); l }
    /** When the library has nothing or doesn't answer: the words that YouTube Music shows, without times. */
    private suspend fun spare(t: Track): Lyrics? = if (t.source != Source.YouTube) null else try { YtMusic.lyrics(t.id)?.let { p -> Lyrics(p.lines().map { Line(0, 0, it.trim()) }, false, false, "YouTube Music") } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    private fun place(key: String) = Net.cacheDir?.let { java.io.File(java.io.File(it, "lyrics"), java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(12).joinToString("") { b -> "%02x".format(b) } + ".json") }
    private suspend fun stored(key: String): Lyrics? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { place(key)?.takeIf { it.length() > 0 }?.let { f -> json.decodeFromString<Lyrics>(f.readText()).also { f.setLastModified(System.currentTimeMillis()) } } }.getOrNull() }
    private suspend fun store(key: String, l: Lyrics) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { val f = place(key) ?: return@runCatching; f.parentFile!!.mkdirs(); val w = java.io.File(f.path + ".new"); w.writeText(json.encodeToString(l)); runCatching { java.nio.file.Files.move(w.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }.onFailure { f.delete(); w.renameTo(f) }; val all = f.parentFile!!.listFiles().orEmpty(); if (all.size > 3000) all.sortedBy { it.lastModified() }.take(500).forEach { it.delete() } } } }
    /** An .lrc file next to the user's own song comes first. */
    private fun beside(t: Track): Lyrics? = if (t.source != Source.File || ':' in t.id.take(9).drop(2)) null else runCatching { java.io.File(t.id.substringBeforeLast('.') + ".lrc").takeIf { it.length() in 1..1_000_000 }?.readText()?.let(::lrc)?.takeIf { it.isNotEmpty() }?.let { l -> Lyrics(l, true, l.any { it.words.isNotEmpty() }, "your file") } }.getOrNull()
    /** A question that the library doesn't understand is a "no" and never an error in front of the listener; only a connection that fails or a library that is down is one. */
    private suspend fun ask(url: String) = try { Net.json(url, tries = 2) } catch (e: HttpError) { if (e.code in 400..499 && e.code != 429) null else throw e }
    private suspend fun search(t: Track): Lyrics? {
        val title = clean(t.title); val names = t.artists.map { it.name }.filter { it.isNotBlank() }; val artist = names.firstOrNull() ?: ""
        // The library takes lengths from a second to an hour; without one, it is asked without.
        val long = t.seconds.takeIf { it in 1..3600 }
        val exact = if (artist.isEmpty()) null else ask("$HOST/get?artist_name=${Net.enc(artist)}&track_name=${Net.enc(title)}" + if (long != null) "&duration=$long" else "")
        read(exact)?.takeIf { it.synced }?.let { return it }
        // Then more freely: by each singer, by words alone, and for a video by what stands on either side of its dash.
        val ways = buildList { names.take(3).forEach { add("track_name=${Net.enc(title)}&artist_name=${Net.enc(it)}") }; add("q=${Net.enc("$title $artist".trim())}"); if (parts(t.title).size > 1) add("q=${Net.enc(parts(t.title).take(2).joinToString(" "))}") }.distinct()
        val seen = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        for (w in ways) { ask("$HOST/search?$w")?.list.orEmpty().filter { same(t, it) }.forEach { seen[it["id"].str ?: it.toString()] = it }
            best(seen.values, long)?.let { return it } }
        // The words are right even where another version keeps another time: then they stand still.
        return read(exact) ?: seen.values.firstNotNullOfOrNull { e -> read(e) }?.let { l -> if (l.synced) Lyrics(l.lines.map { Line(0, 0, it.text) }, false, false, l.source) else l }
    }
    /** Timed words of a version as long as this one, the closest first. */
    private fun best(l: kotlin.collections.Collection<kotlinx.serialization.json.JsonElement>, long: Int?): Lyrics? { fun off(e: kotlinx.serialization.json.JsonElement) = if (long == null) 0 else kotlin.math.abs((e["duration"].str?.toDoubleOrNull()?.toInt() ?: -99) - long)
        return l.filter { it["syncedLyrics"].str != null && off(it) <= 4 }.sortedWith(compareByDescending<kotlinx.serialization.json.JsonElement> { it["hasWordSync"].str == "true" }.thenBy { off(it) }).firstNotNullOfOrNull { e -> read(e)?.takeIf { it.synced } } }
    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    private fun parts(s: String) = clean(s).split(Regex("\\s+[-–—|]\\s+|\\s*\\|\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
    /** The same song by one of the same people. A video often carries the singer in its title and its channel as the singer. */
    private fun same(t: Track, e: kotlinx.serialization.json.JsonElement): Boolean { val mine = (listOf(clean(t.title)) + parts(t.title)).map(::plain).filter { it.isNotEmpty() }; val its = plain(clean(e["trackName"].str.orEmpty())); val by = plain(e["artistName"].str.orEmpty()); if (its.isEmpty() || by.isEmpty() || its !in mine) return false
        val all = plain(t.title); return t.artists.any { val a = plain(it.name.removeSuffix(" - Topic")); a.isNotEmpty() && (a in by || by in a) } || by in all && all != its }

    /** "Song (Official Video)" is still "Song". */
    fun clean(title: String): String = title
        .replace(Regex("\\s*[(\\[](official|lyric|lyrics|audio|video|visualizer|remaster|hd|4k|full)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*[(\\[]?(feat\\.|ft\\.)[^)\\]]*[)\\]]?", RegexOption.IGNORE_CASE), "").trim().ifEmpty { title }

    private fun read(e: kotlinx.serialization.json.JsonElement?): Lyrics? {
        if (e == null) return null
        e["lyricsfile"].str?.let { words(it) }?.takeIf { it.any { l -> l.words.isNotEmpty() } }?.let { return Lyrics(it, true, true, "LRCLIB") }
        e["syncedLyrics"].str?.let { lrc(it) }?.takeIf { it.isNotEmpty() }?.let { return Lyrics(it, true, it.any { l -> l.words.isNotEmpty() }, "LRCLIB") }
        return e["plainLyrics"].str?.takeIf { it.isNotBlank() }?.let { p -> Lyrics(p.lines().map { Line(0, 0, it.trim()) }, false, false, "LRCLIB") }
    }

    private val STAMP = Regex("\\[(\\d+):(\\d{1,2}(?:[.:]\\d+)?)]"); private val WORD = Regex("<(\\d+):(\\d{1,2}(?:\\.\\d+)?)>([^<]*)")
    private fun ms(m: String, s: String) = m.toLong() * 60_000 + (s.replace(':', '.').toDouble() * 1000).toLong()

    /** The common .lrc format, with its extension for single words. */
    fun lrc(text: String): List<Line> {
        val raw = text.lines().flatMap { l ->
            val body = l.replace(STAMP, "").trim()
            STAMP.findAll(l).map { m -> ms(m.groupValues[1], m.groupValues[2]) to body }.toList()
        }.sortedBy { it.first }
        return raw.mapIndexed { i, (at, body) ->
            val end = raw.getOrNull(i + 1)?.first ?: (at + 6_000)
            val w = WORD.findAll(body).map { ms(it.groupValues[1], it.groupValues[2]) to it.groupValues[3] }.toList()
            Line(at, end, body.replace(Regex("<[^>]*>"), "").trim(), w.mapIndexedNotNull { j, (s, t) -> if (t.isBlank()) null else Word(s, w.getOrNull(j + 1)?.first ?: end, t) })
        }
    }

    /** LRCLIB's own file with a time for every word: a small, fixed part of YAML. */
    fun words(text: String): List<Line> {
        val out = mutableListOf<Line>(); var inside = false
        var line: Line? = null; val words = mutableListOf<Word>(); var word: Word? = null
        fun closeWord() { word?.let { words += it }; word = null }
        fun close() { closeWord(); line?.let { out += it.copy(words = words.toList()) }; words.clear(); line = null }
        for (l in text.lines()) {
            if (!inside) { inside = l.startsWith("lines:"); continue }
            if (l.isNotBlank() && !l.startsWith(" ") && !l.startsWith("-")) break
            val indent = l.length - l.trimStart().length; val s = l.trim().removePrefix("- ")
            val key = s.substringBefore(':'); val v = s.substringAfter(':', "").trim()
            if (key == "text") { if (indent == 0) { close(); line = Line(0, 0, unquote(v).trim()) } else { closeWord(); word = Word(0, 0, unquote(v)) } }
            else if (key == "start_ms" || key == "end_ms") {
                val n = v.toLongOrNull() ?: continue; val w = word
                if (w != null && indent > 2) word = if (key == "start_ms") w.copy(start = n) else w.copy(end = n)
                else line = line?.let { if (key == "start_ms") it.copy(start = n) else it.copy(end = n) }
            }
        }
        close()
        return out.map { l -> if (l.end > l.start) l else l.copy(end = l.words.lastOrNull()?.end ?: (l.start + 4000)) }
    }
    private fun unquote(v: String): String = when {
        v.startsWith("\"") -> runCatching { json.decodeFromString<String>(v) }.getOrElse { v.trim('"') }
        v.startsWith("'") -> v.removeSurrounding("'").replace("''", "'")
        else -> v
    }
}
