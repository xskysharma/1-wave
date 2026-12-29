package app.bbmplay.data

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Lyrics from LRCLIB, an open library: word by word where somebody timed the words, else line by line. */
object LyricsFinder {
    private const val HOST = "https://lrclib.net/api"

    private data class Hit(val lyrics: Lyrics, val time: Long)
    private val kept = object : LinkedHashMap<String, Hit>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Hit>?) = size > 80
    }

    // A slow request for the previous track must not hold up the next one.
    private class Gate(val lock: Mutex = Mutex(), var users: Int = 0)
    private val gates = mutableMapOf<String, Gate>()
    internal suspend fun <T> forSong(key: String, block: suspend () -> T): T {
        val gate = synchronized(gates) { gates.getOrPut(key) { Gate() }.also { it.users++ } }
        try {
            return gate.lock.withLock { block() }
        } finally {
            synchronized(gates) { if (--gate.users == 0) gates.remove(key) }
        }
    }

    suspend fun find(t: Track): Lyrics? {
        if (t.live) return null
        // The separator keeps "ab"+"c" and "a"+"bc" apart; lyrics cached
        // under the old joined key are simply fetched once more.
        val key = t.id + "\n" + t.artist
        return forSong(key) {
            if (t.source == Source.File) {
                withContext(Dispatchers.IO) { beside(t) }?.let { return@forSong it }
            }
            val prior = synchronized(kept) { kept[key] }
            // Recheck provisional plain lyrics later in case a timed version appears.
            if (prior != null && (prior.lyrics.synced || System.nanoTime() - prior.time < 600_000_000_000L))
                return@forSong prior.lyrics
            val saved = prior?.lyrics ?: stored(key)?.takeIf { it.lines.any { line -> line.text.isNotBlank() } }
            val result = if (saved?.synced == true) saved else withContext(Dispatchers.Default) {
                resolve(t, saved, ::ask, ::spare)
            }
            if (result != null) {
                currentCoroutineContext().ensureActive()
                if (t.seconds in 1..3600 || t.source == Source.YouTube) {
                    if (result !== saved) store(key, result)
                    synchronized(kept) { kept[key] = Hit(result, System.nanoTime()) }
                }
            }
            result
        }
    }

    internal suspend fun resolve(
        t: Track, saved: Lyrics?, request: suspend (String) -> JsonElement?,
        alternate: suspend (Track) -> Lyrics?
    ): Lyrics? {
        var usable = saved
        var failure: Exception? = null
        try {
            val result = withTimeoutOrNull(if (saved == null) 7000L else 1800L) {
                search(t, request) { usable = it }
            }
            if (result != null) return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
        }
        usable?.let { return it }
        currentCoroutineContext().ensureActive()
        return withTimeoutOrNull(8000L) { alternate(t) } ?: failure?.let { throw it }
    }
    /** When the library has nothing or doesn't answer: the words that YouTube Music shows, without times. */
    private suspend fun spare(t: Track): Lyrics? {
        if (t.source != Source.YouTube) return null
        val native = withTimeoutOrNull(4400L) {
            try { YtMusic.lyrics(t.id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
        textLyrics(native, "YouTube Music")?.let { return it }
        // Only public track metadata, never a file path, server URL or listening history.
        val artist = t.artists.firstOrNull()?.name?.removeSuffix(" - Topic")?.trim().orEmpty()
        val song = clean(t.title)
        if (artist.isEmpty() || song.isBlank()) return null
        fun segment(value: String) = Net.enc(value).replace("+", "%20")
        return try {
            val result = ask("https://api.lyrics.ovh/v1/${segment(artist)}/${segment(song)}")
            textLyrics(result["lyrics"].str, "Lyrics.ovh")
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    internal fun textLyrics(value: String?, source: String): Lyrics? {
        val text = value?.trim()?.removePrefix("\uFEFF")?.takeIf {
            it.isNotBlank() && it.length <= 250_000 && !it.startsWith("<") && !it.equals("null", true)
        } ?: return null
        val lines = text.lines()
        if (lines.size > 5000 || lines.any { it.length > 4096 }) return null
        return Lyrics(lines.map { Line(0, 0, it.trim()) }, false, false, source)
    }

    private fun place(key: String) = Net.cacheDir?.let { java.io.File(java.io.File(it, "lyrics"), java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(12).joinToString("") { b -> "%02x".format(b) } + ".json") }
    private suspend fun stored(key: String): Lyrics? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { place(key)?.takeIf { it.length() > 0 }?.let { f -> json.decodeFromString<Lyrics>(f.readText()).also { f.setLastModified(System.currentTimeMillis()) } } }.getOrNull() }
    private suspend fun store(key: String, l: Lyrics) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { val f = place(key) ?: return@runCatching; f.parentFile!!.mkdirs(); val w = java.io.File(f.path + ".new"); w.writeText(json.encodeToString(l)); if (!w.renameTo(f)) { w.copyTo(f, true); w.delete() }; val all = f.parentFile!!.listFiles().orEmpty(); if (all.size > 3000) all.sortedBy { it.lastModified() }.take(500).forEach { it.delete() } } } }
    /** An .lrc file next to the user's own song comes first. */
    private fun beside(t: Track): Lyrics? {
        val file = java.io.File(t.id)
        if (!file.isAbsolute) return null
        for (ext in listOf("lrc", "LRC", "lyrics.txt", "txt")) {
            val f = java.io.File(file.parentFile, file.nameWithoutExtension + "." + ext)
            val text = runCatching { f.takeIf { it.isFile && it.length() in 1..250_000 }?.readText() }.getOrNull() ?: continue
            if (ext.equals("lrc", true)) {
                val timed = runCatching { lrc(text) }.getOrNull().orEmpty()
                if (timed.isNotEmpty()) return Lyrics(timed, true, timed.any { it.words.isNotEmpty() }, "Your file")
            } else textLyrics(text, "Your file")?.let { return it }
        }
        return null
    }
    // Cancel the underlying request even if its response body has stalled.
    private suspend fun ask(url: String): JsonElement? {
        val text = suspendCancellableCoroutine<String?> { pending ->
            val call = Net.client.newCall(Net.request(url))
            call.timeout().timeout(4, java.util.concurrent.TimeUnit.SECONDS)
            pending.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) = pending.resumeWithException(e)
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val body = try {
                        response.use {
                            when {
                                it.isSuccessful -> { val source = it.body.source(); if (source.request(4_194_305L)) null else it.body.string() }
                                it.code in 400..499 && it.code != 429 -> null
                                else -> throw HttpError(it.code, url)
                            }
                        }
                    } catch (e: Exception) {
                        pending.resumeWithException(e)
                        return
                    }
                    pending.resume(body)
                }
            })
        }
        return text?.let { json.parseToJsonElement(it) }
    }

    private suspend fun search(t: Track, request: suspend (String) -> JsonElement?, found: (Lyrics) -> Unit): Lyrics? {
        val title = clean(t.title)
        val names = t.artists.flatMap { val credit = it.name.removeSuffix(" - Topic").trim(); listOf(credit) + credit.split(", ") }.filter { it.isNotBlank() }.distinct()
        val artist = names.firstOrNull().orEmpty()
        val seconds = t.seconds.takeIf { it in 1..3600 }
        if (title.isBlank()) return null
        val exact = if (artist.isEmpty()) null else request(
            "$HOST/get?artist_name=${Net.enc(artist)}&track_name=${Net.enc(title)}" +
                (t.album?.name?.takeIf { it.isNotBlank() }?.let { "&album_name=${Net.enc(it)}" } ?: "") +
                (seconds?.let { "&duration=$it" } ?: "")
        )
        best(listOfNotNull(exact), seconds)?.let { return it }
        fun asPlain(l: Lyrics) = if (!l.synced) l else Lyrics(l.lines.map { Line(0, 0, it.text) }, false, false, l.source)
        var plain = read(exact)?.let(::asPlain)
        plain?.let(found)
        val ways = buildList {
            names.take(3).forEach { add("track_name=${Net.enc(title)}&artist_name=${Net.enc(it)}") }
            val labels = parts(t.title)
            if (labels.size > 1) add("q=${Net.enc(labels.take(2).joinToString(" "))}")
            add("q=${Net.enc("$title $artist".trim())}")
        }.distinct()
        for (w in ways) {
            currentCoroutineContext().ensureActive()
            val matches = request("$HOST/search?$w").list.filter { same(t, it) }
            best(matches, seconds)?.let { return it }
            if (plain == null) {
                plain = matches.firstNotNullOfOrNull { read(it) }?.let(::asPlain)
                plain?.let(found)
            }
        }
        return plain
    }
    /** Timed words of a version as long as this one, the closest first. */
    private fun best(l: kotlin.collections.Collection<kotlinx.serialization.json.JsonElement>, long: Int?): Lyrics? { fun off(e: kotlinx.serialization.json.JsonElement) = if (long == null) 0 else kotlin.math.abs((e["duration"].str?.toDoubleOrNull()?.toInt() ?: -99) - long)
        return l.filter { (it["syncedLyrics"].str != null || it["lyricsfile"].str != null) && off(it) <= 4 }.sortedWith(compareByDescending<kotlinx.serialization.json.JsonElement> { it["hasWordSync"].str == "true" }.thenBy { off(it) }).firstNotNullOfOrNull { e -> read(e)?.takeIf { it.synced } } }
    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK }
    private fun parts(s: String) = clean(s).split(Regex("\\s+[-\\u2013\\u2014|]\\s+|\\s*\\|\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
    /** The same song by one of the same people. A video often carries the singer in its title and its channel as the singer. */
    private fun same(t: Track, e: kotlinx.serialization.json.JsonElement): Boolean { val mine = (listOf(clean(t.title)) + parts(t.title)).map(::plain).filter { it.isNotEmpty() }; val its = plain(clean(e["trackName"].str.orEmpty())); val by = plain(e["artistName"].str.orEmpty()); if (its.isEmpty() || by.isEmpty() || its !in mine) return false
        val all = plain(t.title); return t.artists.any { val a = plain(it.name.removeSuffix(" - Topic")); a.isNotEmpty() && (a in by || by in a) } || by in all && all != its }

    /** "Song (Official Video)" is still "Song". */
    fun clean(title: String): String = title
        .replace(Regex("""(?i)\s*[\[(]\s*from\s+[^)\]]+[)\]]"""), "")
        .replace(Regex("\\s*[(\\[](official|lyric|lyrics|audio|video|visualizer|remaster|hd|4k|full)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*[(\\[]?(feat\\.|ft\\.)[^)\\]]*[)\\]]?", RegexOption.IGNORE_CASE), "").trim().ifEmpty { title }

    private fun read(e: kotlinx.serialization.json.JsonElement?): Lyrics? {
        if (e == null) return null
        e["lyricsfile"].str?.let { words(it) }?.takeIf { it.any { l -> l.words.isNotEmpty() } }?.let { return Lyrics(it, true, true, "LRCLIB") }
        e["syncedLyrics"].str?.let { lrc(it) }?.takeIf { it.isNotEmpty() }?.let { return Lyrics(it, true, it.any { l -> l.words.isNotEmpty() }, "LRCLIB") }
        return e["plainLyrics"].str?.takeIf { it.isNotBlank() }?.let { p -> Lyrics(p.lines().map { Line(0, 0, it.trim()) }, false, false, "LRCLIB") }
    }

    private val STAMP = Regex("\\[(\\d+):(\\d{1,2}(?:[.:]\\d+)?)]"); private val WORD = Regex("<(\\d+):(\\d{1,2}(?:\\.\\d+)?)>([^<]*)")
    private fun ms(m: String, s: String): Long? {
        val minutes = m.toLongOrNull()?.takeIf { it in 0..1_000_000L } ?: return null
        val seconds = s.replace(':', '.').toDoubleOrNull()?.takeIf { it < 60 } ?: return null
        return minutes * 60_000 + (seconds * 1000).toLong()
    }

    /** The common .lrc format, with its extension for single words. */
    fun lrc(text: String): List<Line> {
        val raw = text.lines().flatMap { l ->
            val body = l.replace(STAMP, "").trim()
            STAMP.findAll(l).mapNotNull { m -> ms(m.groupValues[1], m.groupValues[2])?.let { it to body } }.toList()
        }.sortedBy { it.first }
        if (raw.none { it.second.isNotBlank() }) return emptyList()
        return raw.mapIndexed { i, (at, body) ->
            val end = raw.getOrNull(i + 1)?.first ?: (at + 6_000)
            val w = WORD.findAll(body).mapNotNull { m -> ms(m.groupValues[1], m.groupValues[2])?.let { it to m.groupValues[3] } }.toList()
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
