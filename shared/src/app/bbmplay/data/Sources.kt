package app.bbmplay.data

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Live concerts that their bands let everyone record and share, kept by the Internet Archive in FLAC. */
object Concerts {
    private const val HOST = "https://archive.org"
    enum class Pick(val label: String, val query: String, val sort: String) {
        Loved("Most played concerts", "collection:etree AND format:(24bit Flac)", "downloads desc"),
        Fresh("New recordings", "collection:etree AND format:(24bit Flac)", "publicdate desc"),
        Classics("From the seventies", "collection:etree AND format:(Flac) AND year:[1968 TO 1979]", "downloads desc"),
        Rated("Highest rated", "collection:etree AND format:(24bit Flac) AND num_reviews:[5 TO 500]", "avg_rating desc"),
    }
    suspend fun shelf(p: Pick, rows: Int = 24): Shelf = Shelf(p.label, find(p.query, p.sort, rows), strap = "LOSSLESS")
    suspend fun search(text: String): List<Entry> { val t = words(text); return if (t.isEmpty()) emptyList() else find("collection:etree AND format:(Flac) AND (title:($t) OR creator:($t))", "downloads desc", 24) }
    /** Letters and digits only: other signs mean something to the search. In small letters, or "and" and "or" would too. */
    internal fun words(text: String) = text.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").lowercase().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    internal fun cover(id: String) = "$HOST/services/img/$id"
    internal suspend fun ask(q: String, sort: String, rows: Int, vararg more: String) = Net.json("$HOST/advancedsearch.php?q=${Net.enc(q)}" + (listOf("identifier", "title", "creator", "date", "venue") + more).joinToString("") { "&fl[]=$it" } + "&sort[]=${Net.enc(sort)}&rows=$rows&output=json", tries = 2)

    private suspend fun find(q: String, sort: String, rows: Int): List<Entry> = ask(q, sort, rows).at("response", "docs").list.mapNotNull { x ->
        val id = x["identifier"].str ?: return@mapNotNull null
        val who = x["creator"].one ?: return@mapNotNull null
        Tile(Card(Kind.Concert, id, who, listOfNotNull(x["venue"].str, x["date"].str?.take(10)).joinToString(" • ").ifEmpty { x["title"].str.orEmpty() }, cover(id)))
    }

    /** The same file straight from one of the machines that hold it, each time another: the Archive's front door is what fails most often. Null when it can't be told. */
    suspend fun another(url: String): String? { val rest = url.removePrefix("$HOST/download/").takeIf { it != url } ?: return null
        val at = places(Net.json("$HOST/metadata/${rest.substringBefore('/')}", tries = 1, seconds = 8)); if (at.isEmpty()) return null
        return at[turn.getAndIncrement().mod(at.size)] + "/" + rest.substringAfter('/') }
    private val turn = java.util.concurrent.atomic.AtomicInteger()
    internal fun places(d: kotlinx.serialization.json.JsonElement?): List<String> { val dir = d["dir"].str
        return (d.at("alternate_locations", "workable").list.map { it["server"].str to it["dir"].str } + (d["workable_servers"].list.map { it.str } + d["d1"].str + d["d2"].str).map { it to dir })
            .filter { (s, p) -> s?.endsWith(".archive.org") == true && p?.startsWith("/") == true }.map { (s, p) -> "https://$s$p" }.distinct() }
    suspend fun open(card: Card): Collection = read(card, Net.json("$HOST/metadata/${card.id.removePrefix(FreeAlbums.MARK)}", tries = 2))
    /** So that the tenth song comes after the second, also where the numbers have no zeros in front. */
    private fun natural(name: String) = Regex("\\d+").replace(name) { it.value.padStart(12, '0') }
    /** A concert, or an album from a free label. */
    internal fun read(card: Card, d: kotlinx.serialization.json.JsonElement?): Collection {
        val m = d["metadata"]; val free = card.id.startsWith(FreeAlbums.MARK); val id = card.id.removePrefix(FreeAlbums.MARK)
        val who = m["creator"].one ?: card.title
        // What is kept back can't be fetched. A show that is only for listening keeps its lossless files back, and offers others.
        val files = d["files"].list.filter { it["private"].str != "true" }
        fun of(vararg f: String) = files.filter { it["format"].str in f }
        val best = of("24bit Flac").ifEmpty { of("Flac") }.ifEmpty { of("VBR MP3", "MP3") }
        if (best.isEmpty()) throw java.io.IOException(if (free) "This album can't be fetched any more" else "This concert can't be fetched any more")
        val held = "stream_only" in (m["collection"].list.mapNotNull { it.str } + listOfNotNull(m["collection"].str)) || m["access-restricted-item"].str == "true"
        val url = m["licenseurl"].one; val licence = Licences.name(url)
        val rights = Rights(licence ?: if (free) "Licence not stated" else "Shared with the band's permission, not for sale", Licences.link(url), "$HOST/details/$id", "Internet Archive", save = !held && (!free || licence != null))
        val album = Ref(m["title"].one ?: card.title, card.id)
        val tracks = best.map { it to trackNumber(it["track"].str, it["disc"].str) }.sortedWith(compareBy({ if (free) it.second else 0 }, { natural(it.first["name"].str.orEmpty()) })).mapIndexed { i, (f, n) ->
            val name = f["name"].str.orEmpty(); val len = f["length"].str
            val q = when (f["format"].str) { "24bit Flac" -> "FLAC 24-bit"; "Flac" -> "FLAC 16-bit"; else -> "MP3" }
            Track("$HOST/download/$id/${name.split('/').joinToString("/") { Net.enc(it) }}", f["title"].one ?: if (free) name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ') else "Track ${i + 1}", listOf(Ref(if (free) f["artist"].one ?: f["creator"].one ?: who else who)), album, card.art,
                if (len?.contains(':') == true) YtMusic.seconds(len) else len?.toDoubleOrNull()?.toInt() ?: 0, source = Source.Archive, quality = q, year = m["year"].str ?: m["date"].str?.take(4), number = if (n > 0) n else i + 1, rights = rights)
        }
        val facts = listOfNotNull(m["venue"].str, m["coverage"].str, m["date"].str?.take(10)).joinToString(" • ")
        return Collection(card.copy(title = album.name), tracks, m["description"].one?.replace(Regex("<br ?/?>|</p>|</div>"), "\n")?.replace(Regex("<[^>]*>"), "")?.trim(), facts, by = Ref(who), rights = rights)
    }
}

/** A station with what the register says of it. [plays] is how often it was started within the last 24 hours, in all apps that use the register; 0 when it doesn't say. */
@kotlinx.serialization.Serializable class Station(val track: Track, val plays: Long = 0, val place: String? = null, val language: String? = null, val kind: String? = null)
/** Radio from all over the world, from the community's Radio Browser. */
object Radio {
    /** What stands below the name of a station that somebody typed in. */
    const val BY_HAND = "Added by you"
    fun mine(t: Track) = t.source == Source.Radio && t.artists.singleOrNull()?.name == BY_HAND
    fun byHand(url: String, name: String, quality: String?) = Track(url, name, listOf(Ref(BY_HAND)), source = Source.Radio, quality = quality)

    /** What answers at an address: the stream itself, also when a small list only points to it, and what it says of itself. */
    class Heard(val url: String, val name: String?, val quality: String?)
    /** The addresses that may be meant by what was typed. Without a beginning the safe one is asked first. */
    internal fun meant(typed: String): List<String> { val t = typed.trim().trim('<', '>', '"').replace(Regex("^(icy|icyx|shout)://", RegexOption.IGNORE_CASE), "http://"); if (t.isEmpty() || t.any { it.isWhitespace() }) return emptyList()
        val l = if ("://" in t) listOf(t) else listOf("https://$t", "http://$t"); return l.filter { x -> x.toHttpUrlOrNull()?.host?.let { '.' in it || ':' in it || it == "localhost" } == true } }
    /** Asks an address whether it is a station. Throws words that can be shown when it is something else. */
    suspend fun hear(typed: String): Heard { val ways = meant(typed); if (ways.isEmpty()) throw java.io.IOException("That isn't a full address. It looks like https://radio.example.com/live")
        var fault: Exception? = null
        for (w in ways) try { return hear(w, 0) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (fault == null || e.javaClass == java.io.IOException::class.java) fault = e }
        throw fault!! }
    private suspend fun hear(url: String, deep: Int): Heard { if (deep > 3) throw java.io.IOException("This list only leads to more lists")
        var next: String? = null
        val h = try { Net.media.fetch(Net.request(url), 12) { r -> if (!r.isSuccessful) throw HttpError(r.code, url)
            val kind = r.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase(); val path = r.request.url.encodedPath.lowercase()
            val page = "html" in kind; val list = !page && (listOf("mpegurl", "scpls", "pls+xml", "xspf").any { it in kind } || listOf(".pls", ".m3u", ".m3u8").any { path.endsWith(it) })
            if (!page && !list && !(kind.isEmpty() || kind.startsWith("audio/") || kind.startsWith("video/") || "ogg" in kind || "octet-stream" in kind)) throw java.io.IOException("There is no radio stream at this address")
            // Such servers show people a page and keep the sound one step further.
            if (page) { if (path == "/" && r.request.url.query == null && deep == 0) next = r.request.url.newBuilder().encodedPath("/;").build().toString() else throw java.io.IOException("This is a web page, not a stream. Look for the station's stream address, often ending in .mp3, .aac or .m3u8"); return@fetch null }
            if (list) { val source = r.body.source(); source.request(65_536); val text = source.buffer.readUtf8(minOf(source.buffer.size, 65_536)); if ("#EXT-X-" in text) return@fetch Heard(url, null, "HLS")
                next = first(text)?.let { r.request.url.resolve(it)?.toString() } ?: throw java.io.IOException("This list holds no stream"); return@fetch null }
            val sort = when { "flac" in kind -> "FLAC lossless"; "mpeg" in kind || "mp3" in kind -> "MP3"; "aac" in kind -> "AAC"; "opus" in kind -> "Opus"; "ogg" in kind -> "Ogg"; else -> null }
            val rate = r.header("icy-br")?.substringBefore(',')?.trim()?.toIntOrNull()?.takeIf { it in 8..2000 }
            Heard(url, r.header("icy-name")?.trim()?.takeIf { it.length > 1 && !it.equals("no name", true) }?.take(80), if (sort != null && rate != null && "lossless" !in sort) "$sort $rate kbps" else sort) }
        } catch (e: java.net.ProtocolException) { /* The oldest servers greet with "ICY 200 OK". */ if ("ICY 200" in e.message.orEmpty()) Heard(url, null, null) else throw e }
        return h ?: hear(next!!, deep + 1) }
    /** The first stream in a playlist file of any of the usual kinds. */
    internal fun first(text: String): String? = Regex("(?im)^\\s*File\\d+\\s*=\\s*(\\S+)").find(text)?.groupValues?.get(1) ?: Regex("(?i)<location>\\s*([^<\\s]+)").find(text)?.groupValues?.get(1)?.replace("&amp;", "&")
        ?: text.lineSequence().map { it.trim().removePrefix("\uFEFF") }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("[") && !it.startsWith("<") }

    internal fun filterQuery(name: String, tag: String, language: String, country: String, lossless: Boolean, sort: Int, descending: Boolean): String {
        val order = listOf("clickcount", "clicktrend", "votes", "name").getOrNull(sort) ?: "clickcount"
        return buildString {
            append("order=$order&reverse=$descending&limit=100")
            if (name.isNotBlank()) append("&name=" + Net.enc(name.trim()))
            if (tag.isNotBlank()) append("&tag=" + Net.enc(tag))
            if (language.isNotBlank()) append("&language=" + Net.enc(language.lowercase()))
            if (country.isNotBlank()) append("&countrycode=" + Net.enc(country.uppercase()))
            if (lossless) append("&codec=FLAC")
        }
    }
    /** Stations, and whether they come from a list kept for bad days instead of the register itself. */
    class Found(val list: List<Station>, val kept: Boolean = false)
    /**
     * Something always comes back: from the first server of the register that answers, or what this very question brought last time, or the list that travels with the app.
     * After a failure the servers are given less time, so that nobody waits twice for the same outage.
     */
    suspend fun stations(query: String): Found {
        val fault = try { val l = withTimeout(if (System.nanoTime() - downAt < 120_000_000_000L) 4_000L else 11_000L) { ask(query) }
            downAt = Long.MIN_VALUE / 2; if (l.isNotEmpty()) { keep(query, l); return Found(l) }; null
        } catch (e: TimeoutCancellationException) { java.net.SocketTimeoutException("The radio register is silent") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e }
        if (fault != null) { downAt = System.nanoTime(); kept(query)?.let { return Found(it, true) } }
        val l = packed(query); if (l.isEmpty() && fault != null) throw fault
        return Found(l, fault != null)
    }
    @Volatile private var downAt = Long.MIN_VALUE / 2

    private fun place(query: String) = Net.cacheDir?.let { java.io.File(java.io.File(it, "radio"), java.security.MessageDigest.getInstance("SHA-1").digest(query.toByteArray()).joinToString("") { b -> "%02x".format(b) } + ".json") }
    internal fun keep(query: String, l: List<Station>) { runCatching { val f = place(query) ?: return; f.parentFile.mkdirs(); val t = java.io.File(f.path + ".new"); t.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Station.serializer()), l)); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) }
        // A few dozen questions are enough.
        f.parentFile.listFiles()?.sortedByDescending { it.lastModified() }?.drop(60)?.forEach { it.delete() } } }
    private fun kept(query: String): List<Station>? = runCatching { place(query)?.takeIf { it.isFile }?.let { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Station.serializer()), it.readText()).map { x -> /* Old counts say nothing about today. */ Station(x.track, 0, x.place, x.language, x.kind) } } }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** 7,707 stations from 188 countries, each heard before it was listed (github.com/eyalev/verified-radio-streams, public domain). The most played come first. */
    @Volatile var packed: () -> java.io.InputStream? = { null }
    internal class Packed(val station: Station, val country: String, val language: String, val kinds: String)
    /** Read once; a list that could not be read is tried again. */
    private var unpacked: List<Packed> = emptyList()
    private val all: List<Packed> @Synchronized get() { if (unpacked.isEmpty()) unpacked = runCatching { packed()?.let { java.util.zip.GZIPInputStream(it).bufferedReader().useLines { l -> l.mapNotNull(::unpack).toList() } } }.getOrNull().orEmpty(); return unpacked }
    internal fun unpack(line: String): Packed? { val c = line.split('\t'); if (c.size < 8) return null
        val place = country(c[2]); val tongue = c[4].replaceFirstChar { it.uppercase() }.ifEmpty { null }; val kind = c[5].substringBefore(',').replaceFirstChar { it.uppercase() }.ifEmpty { null }
        val rate = c[7].toLongOrNull() ?: 0; val q = when { c[6].isEmpty() -> null; c[6] == "FLAC" -> "FLAC lossless"; rate > 0 -> "${c[6]} $rate kbps"; else -> c[6] }
        return Packed(Station(Track(c[1], c[0], listOf(Ref(listOfNotNull(place, tongue, kind).joinToString(" • ").ifEmpty { "Radio" })), source = Source.Radio, quality = q), 0, c[3].ifEmpty { null } ?: place, tongue, kind), c[2], c[4], c[5]) }
    /** The list in the app, asked the way the register is asked. */
    internal fun packed(query: String, from: List<Packed> = all): List<Station> { val ask = query.split('&').associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
        val l = from.filter { x -> (ask["name"]?.let { x.station.track.title.contains(it, true) } ?: true) && (ask["tag"]?.let { x.kinds.contains(it, true) } ?: true) && (ask["language"]?.let { x.language.contains(it, true) } ?: true) && (ask["countrycode"]?.let { x.country.equals(it, true) } ?: true) && (ask["codec"]?.let { x.station.track.quality.orEmpty().contains(it, true) } ?: true) }
        return (if (ask["order"] == "name") l.sortedBy { it.station.track.title.lowercase() } else l).take(100).map { it.station } }

    /** The way to a station broke: another stream it sends on, one after the other, and then the first again. The same name in another country is another station. */
    suspend fun another(t: Track): String { if (mine(t)) return t.id; val l = streams.getOrPut(t.id) { val own = t.artist.substringBefore(" • ")
            val same = { x: Track -> x.title.trim().equals(t.title.trim(), true) && x.artist.substringBefore(" • ") == own }
            val live = try { withTimeoutOrNull(5_000L) { ask("name=${Net.enc(t.title)}&nameExact=true&order=clickcount&reverse=true&limit=20") }.orEmpty() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
            (listOf(t.id) + (live.map { it.track } + all.map { it.station.track }).filter(same).map { it.id }).distinct() }
        val n = (turns[t.id] ?: 0) + 1; turns[t.id] = n; return l[n % l.size] }
    private val streams = java.util.concurrent.ConcurrentHashMap<String, List<String>>(); private val turns = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private val fm = Regex("""(?<![\d.,])(8[7-9]|9\d|10[0-8])[.,](\d{1,2})(?![\d.,]*\d)"""); private val whole = Regex("""(?i)(?<![\d.,])(8[89]|9\d|10[0-7])\s?(?:fm|mhz)\b|\bfm\s?(8[89]|9\d|10[0-7])(?![\d.,]*\d)"""); private val am = Regex("""(?i)(?<![\d.,])(\d{3,4})\s?(?:am|khz)\b|\bam\s?(\d{3,4})(?![\d.,]*\d)""")
    /** Where a station is found on an old radio, if its own name says so: "Radio Sol 103.7" is 103.7 on FM. The register doesn't know, and nothing is guessed. */
    fun frequency(name: String): Pair<String, String>? { fm.find(name)?.let { m -> val v = "${m.groupValues[1]}.${m.groupValues[2]}"; if (v.toDouble() in 87.5..108.0) return v to "FM" }
        whole.find(name)?.let { m -> return m.groupValues.drop(1).first { it.isNotEmpty() } + ".0" to "FM" }
        am.find(name)?.let { m -> val v = m.groupValues.drop(1).first { it.isNotEmpty() }; if (v.toInt() in 530..1710) return v to "AM" }; return null }

    /** Known servers of the register, the last that answered in front. When all are silent, the register is asked for its present ones. */
    @Volatile private var hosts = listOf("https://de1.api.radio-browser.info", "https://de2.api.radio-browser.info", "https://fi1.api.radio-browser.info", "https://at1.api.radio-browser.info", "https://nl1.api.radio-browser.info")
    private suspend fun ask(q: String): List<Station> = try { ask(q, hosts) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
        val more = Net.json("https://all.api.radio-browser.info/json/servers", tries = 1, seconds = 4).list.mapNotNull { it["name"].str }.filter { it.endsWith(".radio-browser.info") }.map { "https://$it" }.distinct() - hosts.toSet()
        if (more.isEmpty()) throw e; ask(q, more) }
    /** One that says nothing isn't waited for long: the next is asked beside it. */
    private suspend fun ask(q: String, from: List<String>): List<Station> = race(1_500L, from.map { h -> suspend {
        Net.json("$h/json/stations/search?hidebroken=true&$q", tries = 1, seconds = 7).list.mapNotNull(::station).distinctBy { it.track.id }.also { if (hosts.firstOrNull() != h) hosts = listOf(h) + (hosts - h) } } }) ?: emptyList()
    private fun country(code: String) = java.util.Locale("", code).getDisplayCountry(java.util.Locale.ENGLISH).takeIf { it.isNotEmpty() && !it.equals(code, true) }
    /** The question without a word, a kind or a language: what people in this country listen to. */
    internal fun popularIn(country: String) = filterQuery("", "", "", country, false, 0, true)
    internal fun station(s: kotlinx.serialization.json.JsonElement): Station? {
        fun word(k: String) = s[k].str?.trim()?.takeIf { it.isNotEmpty() }
        val url = s["url_resolved"].str?.takeIf { it.startsWith("http") } ?: return null
        val codec = word("codec")?.takeIf { it != "UNKNOWN" }; val rate = s["bitrate"].long ?: 0
        val q = when { codec == null -> null; codec.equals("FLAC", true) -> "FLAC lossless"; rate > 0 -> "$codec $rate kbps"; else -> codec }
        // The code gives "United Kingdom" where the register writes out the whole kingdom.
        val country = word("countrycode")?.let(::country) ?: word("country")
        fun first(k: String) = word(k)?.split(',')?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }
        val language = first("language"); val kind = first("tags")
        val track = Track(url, word("name") ?: return null, listOf(Ref(listOfNotNull(country, language, kind).joinToString(" • ").ifEmpty { "Radio" })), art = s["favicon"].str?.takeIf { it.startsWith("https") }, source = Source.Radio, quality = q)
        return Station(track, s["clickcount"].long ?: 0, word("state") ?: country, language, kind)
    }
    suspend fun lossless() = ask("codec=FLAC&order=votes&reverse=true&limit=60").map { it.track }
    suspend fun near(country: String) = stations(popularIn(country)).list.map { it.track }
    suspend fun top() = ask("order=clickcount&reverse=true&limit=60").map { it.track }
    suspend fun genre(tag: String) = ask("tag=${Net.enc(tag)}&order=votes&reverse=true&limit=60").map { it.track }
    suspend fun search(text: String) = stations(filterQuery(text, "", "", "", false, 2, true)).list.map { it.track }
    val genres = listOf("jazz", "classical", "bollywood", "lofi", "rock", "electronic", "ambient", "hip hop", "80s", "news")
}

/** The user's own music server: Navidrome, Jellyfin with its plugin, Gonic, Ampache. It sends files as they are. */
class Server(private val host: String, private val user: String, private val password: String) {
    private fun url(method: String, extra: String = "", salt: String = java.util.UUID.randomUUID().toString().take(10)): String {
        val token = java.security.MessageDigest.getInstance("MD5").digest((password + salt).toByteArray()).joinToString("") { "%02x".format(it) }
        return "${host.trimEnd('/')}/rest/$method.view?u=${Net.enc(user)}&t=$token&s=$salt&v=1.16.1&c=1-wave&f=json$extra"
    }
    private suspend fun ask(method: String, extra: String = ""): kotlinx.serialization.json.JsonElement? {
        val r = Net.json(url(method, extra), tries = 2)["subsonic-response"]
        if (r["status"].str != "ok") throw java.io.IOException(r.at("error", "message").str ?: "The server refused")
        return r
    }
    suspend fun lyrics(t: Track): Lyrics? {
        suspend fun read(method: String, extra: String) = try {
            kotlinx.coroutines.withTimeoutOrNull(1800L) { ask(method, extra) }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        val versions = read("getLyricsBySongId", "&id=" + Net.enc(t.id)).at("lyricsList", "structuredLyrics").list
        var fallback: Lyrics? = null
        for (version in versions.take(12)) {
            val rows = version["line"].list
            if (rows.isEmpty() || rows.size > 5000) continue
            val offset = (version["offset"].long ?: 0L).coerceIn(-60000L, 60000L)
            val values = rows.map { it["value"].str.orEmpty() }
            if (values.none { it.isNotBlank() } || values.any { it.length > 4096 }) continue
            val times = rows.mapNotNull { it["start"].long?.takeIf { n -> n in 0..86400000L }?.let { n -> (n - offset).coerceAtLeast(0L) } }
            if (version["synced"].str == "true" && times.size == rows.size && times.zipWithNext().all { it.first <= it.second }) {
                return Lyrics(values.mapIndexed { i, text -> Line(times[i], times.getOrNull(i + 1) ?: (times[i] + 6000L), text) }, true, false, "OpenSubsonic")
            }
            if (fallback == null) fallback = LyricsFinder.textLyrics(values.joinToString("\n"), "OpenSubsonic")
        }
        if (fallback != null || t.artist.isBlank()) return fallback
        val legacy = read("getLyrics", "&artist=" + Net.enc(t.artist) + "&title=" + Net.enc(t.title))
        return LyricsFinder.textLyrics(legacy.at("lyrics", "value").str, "Subsonic")
    }
    suspend fun ping() { ask("ping") }
    /** Plays from a fresh address each time, so that no password stands in the library. */
    fun stream(id: String) = url("stream", "&id=${Net.enc(id)}&format=raw")
    /** A cover keeps its address, or it would be fetched anew each time it is seen. */
    fun art(id: String) = url("getCoverArt", "&id=${Net.enc(id)}&size=600", "c0ver" + Integer.toHexString("$host $user".hashCode()))
    private fun track(s: kotlinx.serialization.json.JsonElement) = Track(s["id"].str.orEmpty(), s["title"].str.orEmpty(), listOf(Ref(s["artist"].str.orEmpty())), s["album"].str?.let { Ref(it, s["albumId"].str) },
        s["coverArt"].str?.let { "server:$it" }, s["duration"].long?.toInt() ?: 0, source = Source.Server,
        quality = listOfNotNull(s["suffix"].str?.uppercase(), s["bitDepth"].long?.takeIf { it > 0 }?.let { "$it-bit" }, s["samplingRate"].long?.takeIf { it > 0 }?.let { "${it / 1000.0} kHz".replace(".0 ", " ") }, s["bitRate"].long?.takeIf { s["bitDepth"].long == null }?.let { "$it kbps" }).joinToString(" "))
    suspend fun albums(type: String): List<Entry> = ask("getAlbumList2", "&type=$type&size=60").at("albumList2", "album").list.map { Tile(Card(Kind.Album, "server:${it["id"].str}", it["name"].str.orEmpty(), it["artist"].str.orEmpty(), it["coverArt"].str?.let { c -> "server:$c" })) }
    suspend fun album(card: Card): Collection { val a = ask("getAlbum", "&id=${Net.enc(card.id.removePrefix("server:"))}")["album"]; return Collection(card, a["song"].list.map(::track), facts = listOfNotNull(a["year"].str, a["genre"].str).joinToString(" • ")) }
    suspend fun search(q: String): List<Track> = ask("search3", "&query=${Net.enc(q)}&songCount=40&albumCount=0&artistCount=0").at("searchResult3", "song").list.map(::track)
}

/** Measured corrections for thousands of headphones, from the AutoEq project. */
object AutoEq {
    private const val RAW = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"
    data class Phone(val name: String, val by: String, val path: String)
    @Volatile private var index: List<Phone>? = null
    suspend fun all(): List<Phone> = index ?: Net.text("$RAW/INDEX.md").lines().mapNotNull { l ->
        val m = ROW.find(l) ?: return@mapNotNull null
        Phone(m.groupValues[1], m.groupValues[3].trim(), m.groupValues[2].removePrefix("./"))
    }.also { index = it }
    private val ROW = Regex("^- \\[(.+?)]\\((.+)\\) by (.+)$")
    suspend fun load(p: Phone): app.bbmplay.audio.EqCurve {
        val file = java.net.URLDecoder.decode(p.path.substringAfterLast('/').replace("+", "%2B"), "UTF-8")
        return parse(Net.text("$RAW/${p.path}/${Net.enc("$file ParametricEQ.txt")}"), p.name)
    }
    /** "Filter 1: ON PK Fc 105 Hz Gain 6.1 dB Q 0.70", as AutoEq, Equalizer APO and many others write it. */
    fun parse(text: String, name: String): app.bbmplay.audio.EqCurve {
        val pre = Regex("Preamp:\\s*(-?[\\d.]+)").find(text)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val bands = Regex("ON\\s+(PK|LSC?|HSC?|LP|HP)\\s+Fc\\s+([\\d.]+)\\s*Hz(?:\\s+Gain\\s+(-?[\\d.]+)\\s*dB)?(?:\\s+Q\\s+([\\d.]+))?").findAll(text).map { m ->
            val t = when (m.groupValues[1].take(2)) { "LS" -> app.bbmplay.audio.BandType.LowShelf; "HS" -> app.bbmplay.audio.BandType.HighShelf; "LP" -> app.bbmplay.audio.BandType.LowPass; "HP" -> app.bbmplay.audio.BandType.HighPass; else -> app.bbmplay.audio.BandType.Peak }
            app.bbmplay.audio.EqBand(t, m.groupValues[2].toFloat(), m.groupValues[3].toFloatOrNull() ?: 0f, m.groupValues[4].toFloatOrNull() ?: 0.707f)
        }.toList()
        if (bands.isEmpty()) throw java.io.IOException("No filters in this text")
        return app.bbmplay.audio.EqCurve(name, pre, bands)
    }
}

/** Playlists from elsewhere, read from their public pages. */
object Import {
    @kotlinx.serialization.Serializable
    data class Wanted(val title: String, val artist: String, val seconds: Int, val video: String? = null, val album: String = "")
    /** [origin] stays the same when the same list is brought over again. [liked]: these are the songs with a heart. */
    data class Found(val name: String, val wanted: List<Wanted> = emptyList(), val card: Card? = null, val notice: String? = null, val origin: String? = null, val liked: Boolean = false)
    /** "Artist - Title", as people write songs down. */
    internal fun spoken(line: String): Wanted { val parts = line.split(" - ", limit = 2); return if (parts.size == 2) Wanted(parts[1].trim(), parts[0].trim(), 0) else Wanted(line.trim(), "", 0) }
    private const val MAX = PlaylistFiles.LIMIT
    private const val PREVIEW = "Only publicly listed tracks can be read. For private or incomplete lists, import an exported file."
    /** Known so that a shared link gets a helpful answer. Their terms forbid reading the pages, so they are never asked. */
    private val closed = mapOf("spotify.link" to "Spotify", "open.spotify.com" to "Spotify", "spotify.com" to "Spotify", "www.spotify.com" to "Spotify", "music.apple.com" to "Apple Music")
    private val short = setOf("link.deezer.com", "deezer.page.link", "dzr.page.link")
    private val hosts = short + closed.keys + setOf("deezer.com", "www.deezer.com", "api.deezer.com", "tidal.com", "www.tidal.com", "listen.tidal.com", "embed.tidal.com", "jiosaavn.com", "www.jiosaavn.com", "saavn.com", "www.saavn.com", "gaana.com", "www.gaana.com")
    private val yt = setOf("youtube.com", "music.youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")
    private val url = Regex("""(?:^|[\s(<])https?://[^\s<>]+""", RegexOption.IGNORE_CASE)
    private fun allowed(u: okhttp3.HttpUrl, names: Set<String>) =
        u.host in names && u.username.isEmpty() && u.password.isEmpty() && u.port == (if (u.isHttps) 443 else 80)
    private fun parse(text: String, names: Set<String>): okhttp3.HttpUrl? {
        val raw = url.find(text)?.value?.trimStart { it.isWhitespace() || it == '(' || it == '<' }?.trimEnd('.', ',', ')', ']', '"', '\'') ?: return null
        if ('\\' in raw || '@' in raw.substringAfter("://").substringBefore('/')) return null
        return raw.toHttpUrlOrNull()?.takeIf { allowed(it, names) }?.newBuilder()?.scheme("https")?.port(443)?.build()
    }
    fun service(text: String): String? = parse(text, hosts)?.toString()
    fun youtubeList(link: String): String? = parse(link, yt)?.queryParameter("list")?.takeIf { it.matches(Regex("""[\w-]{1,200}""")) }
    fun youtubeVideo(link: String): String? {
        val u = parse(link, yt) ?: return null
        val id = when {
            u.host == "youtu.be" -> u.pathSegments.firstOrNull()
            u.pathSegments.firstOrNull() in listOf("shorts", "embed", "live") -> u.pathSegments.getOrNull(1)
            else -> u.queryParameter("v")
        }
        return id?.takeIf { it.matches(Regex("""[\w-]{11}""")) }
    }

    // Spotify account data exports can contain multiple playlists and podcast rows.
    fun spotifyFile(text: String): List<Found> = spotifyFile(json.parseToJsonElement(text))
    internal fun spotifyFile(root: kotlinx.serialization.json.JsonElement): List<Found> {
        val lists = root["playlists"].list.ifEmpty { if (root["items"] != null) listOf(root) else emptyList() }
        return lists.mapNotNull { p ->
            val rows = p["items"].list
            val songs = rows.mapNotNull { row ->
                val t = row["track"]
                val title = t["trackName"].str?.trim()?.takeIf { it.isNotEmpty() }
                title?.let { Wanted(it, t["artistName"].str.orEmpty().trim(), 0, album = t["albumName"].str.orEmpty().trim()) }
            }
            if (songs.isEmpty()) null else Found(p["name"].str ?: "Spotify", songs.take(MAX),
                notice = if (rows.size > minOf(MAX, songs.size))
                    "Skipped ${rows.size - minOf(MAX, songs.size)} unavailable, non-song or excess entries." else null)
        }
    }

    fun matchKey(title: String, artist: String) = title.trim().lowercase() to artist.trim().lowercase()

    suspend fun read(link: String): Found {
        val input = link.trim().removePrefix("\uFEFF")
        ListFiles.table(input)?.let { t ->
            val songs = ListFiles.songs("Imported songs", t).flatMap { it.wanted }
            return Found("Imported songs", songs.take(MAX), notice = if (songs.size > MAX) "Only the first 10,000 songs were read." else null)
        }
        service(input)?.let { return from(it).copy(origin = it) }
        youtubeList(input)?.let { return Found("", card = Card(Kind.Playlist, "VL" + it.removePrefix("VL"), "Playlist"), origin = "youtube:list:" + it.removePrefix("VL")) }
        if (url.containsMatchIn(input)) throw java.io.IOException("Use a public playlist link from a supported service.")
        val lines = input.lines().filter { it.isNotBlank() }
        if (lines.size > 1 || " - " in input) return Found("Imported songs", notice = if (lines.size > MAX) "Only the first 10,000 songs were read." else null, wanted = lines.take(MAX).map(::spoken))
        throw java.io.IOException("Paste a public playlist or a list of songs.")
    }
    private val gone get() = java.io.IOException("This list is private, empty or unavailable. Try a public link or an exported file.")
    private fun clean(s: String) = s.replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace('\u00a0', ' ').trim()
    private val reader by lazy {
        Net.client.newBuilder().followRedirects(false).followSslRedirects(false)
            .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build()
    }
    // Validate each hop before sending it. Never follow an arbitrary URL from an embed or a pagination response.
    private suspend fun fetch(address: String, resolve: Boolean = false): String = kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) {
        var u = address.toHttpUrlOrNull() ?: throw gone
        repeat(6) {
            if (!u.isHttps || !allowed(u, hosts) || u.host in closed) throw gone
            if (resolve && u.host !in short) return@runInterruptible u.toString()
            val request = Net.request(u.toString(), mapOf("User-Agent" to Net.BROWSER))
            reader.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    u = response.header("Location")?.let { u.resolve(it) } ?: throw gone
                } else {
                    if (!response.isSuccessful || resolve) throw gone
                    val source = response.body.source()
                    if (source.request(8_388_609L)) throw java.io.IOException("Playlist page too large. Import an exported file instead.")
                    return@runInterruptible response.body.string()
                }
            }
        }
        throw gone
    }
    private suspend fun page(url: String) = fetch(url)
    private suspend fun from(first: String): Found {
        val u = first.toHttpUrlOrNull() ?: throw gone
        closed[u.host]?.let { throw java.io.IOException("$it doesn't allow other apps to read its links. Bring your playlists with the file that $it gives you.") }
        val target = if (u.host in short) fetch(first, resolve = true).toHttpUrlOrNull() ?: throw gone else u
        val link = target.newBuilder().fragment(null).query(null).build().toString()
        val found = when (target.host) {
            "deezer.com", "www.deezer.com", "api.deezer.com" -> deezer(link)
            "tidal.com", "www.tidal.com", "listen.tidal.com", "embed.tidal.com" -> tidal(link)
            "jiosaavn.com", "www.jiosaavn.com", "saavn.com", "www.saavn.com" -> try { saavn(link).also { if (it.wanted.isEmpty()) throw gone } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { publicCredits(page(link), "JioSaavn") }
            "gaana.com", "www.gaana.com" -> publicCredits(page(link), "Gaana")
            else -> throw gone
        }
        val tracks = found.wanted.filter { it.title.isNotBlank() }.take(MAX)
        if (tracks.isEmpty()) throw gone
        return found.copy(wanted = tracks, notice = if (tracks.size == MAX) "Reached the 10,000 song limit." else found.notice)
    }
    private suspend fun deezer(link: String): Found {
        val (kind, id) = Regex("""deezer\.com/(?:\w\w(?:-\w\w)?/)?(playlist|album|track)/(\d+)""").find(link)?.destructured ?: throw gone
        val base = "https://api.deezer.com/$kind/$id"
        val d = json.parseToJsonElement(page(base))
        val name = d["title"].str ?: throw gone
        if (kind == "track") return Found(name, listOf(deezerTrack(d)))
        return Found(name, deezerEntries(d["nb_tracks"].long) { index ->
            json.parseToJsonElement(page("$base/tracks?limit=200&index=$index"))
        })
    }
    private fun deezerTrack(x: kotlinx.serialization.json.JsonElement) =
        Wanted(x["title"].str.orEmpty(), x.at("artist", "name").str.orEmpty(), x["duration"].long?.toInt() ?: 0)
    internal suspend fun deezerEntries(expected: Long?, get: suspend (Int) -> kotlinx.serialization.json.JsonElement): List<Wanted> {
        val out = ArrayList<Wanted>()
        var total = expected
        while (out.size < MAX) {
            val response = get(out.size)
            if (response["error"] != null) throw gone
            val rows = response["data"].list
            total = response["total"].long ?: total
            if (rows.isEmpty()) {
                if (out.size.toLong() < (total ?: 0L)) throw gone
                break
            }
            out += rows.take(MAX - out.size).map(::deezerTrack)
            if (total?.let { out.size.toLong() >= it } == true) break
            if (total == null && response["next"].str.isNullOrBlank() && rows.size < 200) break
        }
        return out
    }

    private suspend fun tidal(link: String): Found { val m = Regex("tidal\\.com/(?:browse/)?(?:album/\\d+/)?(playlist|album|track)s?/([\\w-]+)").find(link) ?: throw gone; val (kind, id) = m.destructured; val title = Regex("og:title\" content=\"([^\"]*)").find(page("https://tidal.com/browse/$kind/$id"))?.groupValues?.get(1)?.let(::clean).orEmpty(); val who = if (kind == "playlist") "" else title.substringBefore(" - ", "")
        if (kind == "track") return Found(title, listOf(Wanted(title.substringAfter(" - "), who, 0)))
        val l = page("https://embed.tidal.com/${kind}s/$id").split("<list-item").drop(1).map { x -> fun slot(n: String): String { return clean(Regex("slot=\"$n\"[^>]*>(.*?)</(?:span|time)>", RegexOption.DOT_MATCHES_ALL).find(x)?.groupValues?.get(1).orEmpty().replace(Regex("<[^>]*>"), "")) }
            Wanted(slot("title"), slot("artist").ifEmpty { who }, YtMusic.seconds(slot("duration"))) }; return Found(title.removePrefix("$who - ").ifEmpty { "Tidal" }, l, notice = PREVIEW) }
    /** Read only public track credits. Never follow URLs embedded in structured data. */
    internal fun publicCredits(html: String, provider: String): Found {
        val scripts = Regex("""(?is)<script\b[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script\s*>""")
        fun nodes(value: kotlinx.serialization.json.JsonElement): List<kotlinx.serialization.json.JsonElement> =
            if (value is kotlinx.serialization.json.JsonArray) value else listOf(value)
        fun recording(row: kotlinx.serialization.json.JsonElement): Wanted? {
            val item = if (row is kotlinx.serialization.json.JsonObject && row.containsKey("item")) row["item"] ?: return null else row
            if (item !is kotlinx.serialization.json.JsonObject) return null
            val kind = item["@type"]?.str
            if (kind != null && kind != "MusicRecording" && kind != "Song") return null
            val title = clean(item["name"]?.str.orEmpty()).takeIf { it.isNotEmpty() } ?: return null
            val artist = (item["byArtist"] ?: item["artist"])?.let { artists ->
                nodes(artists).mapNotNull { if (it is kotlinx.serialization.json.JsonObject) it["name"]?.str else it.str }
                    .joinToString(", ")
            }.orEmpty()
            val duration = runCatching { java.time.Duration.parse(item["duration"]?.str.orEmpty()).seconds.coerceIn(0L, 86400L).toInt() }.getOrDefault(0)
            return Wanted(title, clean(artist), duration)
        }
        val candidates = scripts.findAll(html).take(24).mapNotNull { match ->
            runCatching { json.parseToJsonElement(match.groupValues[1]) }.getOrNull()
        }.flatMap { nodes(it).asSequence() }.flatMap { node ->
            if (node is kotlinx.serialization.json.JsonObject && node.containsKey("@graph")) node["@graph"]?.list.orEmpty().asSequence() else sequenceOf(node)
        }
        var best: Found? = null
        for (node in candidates) {
            if (node !is kotlinx.serialization.json.JsonObject) continue
            val group = node["track"] ?: node["tracks"] ?: node["itemListElement"]
            val rows = when {
                group is kotlinx.serialization.json.JsonObject && group.containsKey("itemListElement") -> group["itemListElement"]?.list.orEmpty()
                group != null -> nodes(group)
                node["@type"]?.str == "MusicRecording" -> listOf(node)
                else -> continue
            }
            val credits = rows.asSequence().mapNotNull(::recording).take(MAX).toList()
            if (credits.size > (best?.wanted?.size ?: 0)) {
                best = Found(clean(node["name"]?.str.orEmpty()).ifBlank { provider }, credits, notice = PREVIEW)
            }
        }
        return best ?: throw gone
    }
    private suspend fun saavn(link: String): Found { val m = Regex("saavn\\.com/(?:s/)?(song|album|playlist|featured)/(?:[^?#\\s]*/)?([\\w-]+)").find(link) ?: throw gone; val kind = if (m.groupValues[1] == "featured") "playlist" else m.groupValues[1]
        suspend fun ask(n: Int): kotlinx.serialization.json.JsonElement { return Net.json("https://www.jiosaavn.com/api.php?__call=webapi.get&token=${m.groupValues[2]}&type=$kind&p=$n&n=100&includeMetaTags=0&ctx=web6dot0&api_version=4&_format=json&_marker=0", tries = 2) }
        val d = ask(1)
        fun w(x: kotlinx.serialization.json.JsonElement): Wanted { val i = x["more_info"]; return Wanted(clean(x["title"].str.orEmpty()), clean(i.at("artistMap", "primary_artists").list.mapNotNull { it["name"].str }.joinToString(", ").ifEmpty { i["music"].str.orEmpty() }), i["duration"].str?.toIntOrNull() ?: 0) }
        if (kind == "song") return d["songs"].list.map(::w).let { Found(it.firstOrNull()?.title.orEmpty(), it.take(1)) }; val out = d["list"].list.map(::w).toMutableList(); val all = d["list_count"].str?.toIntOrNull() ?: 0; var n = 2; while (out.size < all && n <= 50) { val x = ask(n++)["list"].list; if (x.isEmpty()) break; out += x.map(::w) }; return Found(clean(d["title"].str.orEmpty()).ifEmpty { "JioSaavn" }, out) }
}
