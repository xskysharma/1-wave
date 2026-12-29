package app.bbmplay.data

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
    suspend fun search(text: String): List<Entry> = find("collection:etree AND format:(Flac) AND (title:(${text.filter { it.isLetterOrDigit() || it == ' ' }}) OR creator:(${text.filter { it.isLetterOrDigit() || it == ' ' }}))", "downloads desc", 24)

    private suspend fun find(q: String, sort: String, rows: Int): List<Entry> {
        val d = Net.json("$HOST/advancedsearch.php?q=${Net.enc(q)}&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=date&fl[]=venue&sort[]=${Net.enc(sort)}&rows=$rows&output=json", tries = 2)
        return d.at("response", "docs").list.mapNotNull { x ->
            val id = x["identifier"].str ?: return@mapNotNull null
            val who = x["creator"].str ?: x["creator"].at(0).str ?: return@mapNotNull null
            Tile(Card(Kind.Concert, id, who, listOfNotNull(x["venue"].str, x["date"].str?.take(10)).joinToString(" • ").ifEmpty { x["title"].str.orEmpty() }, "$HOST/services/img/$id"))
        }
    }

    suspend fun open(card: Card): Collection {
        val d = Net.json("$HOST/metadata/${card.id}", tries = 2); val m = d["metadata"]
        val who = m["creator"].str ?: m["creator"].at(0).str ?: card.title
        val files = d["files"].list
        fun of(vararg f: String) = files.filter { it["format"].str in f }
        val best = of("24bit Flac").ifEmpty { of("Flac") }.ifEmpty { of("VBR MP3", "MP3") }
        val album = Ref(m["title"].str ?: card.title, card.id)
        // Concert files are named "01 - Song", "02 - Song", …: a plain
        // string sort puts "10" before "2". Sort by the leading track
        // number first, falling back to the name for files without one.
        fun leadingNumber(name: String) = Regex("^(\\d+)").find(name.substringAfterLast('/'))?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
        val tracks = best.sortedWith(compareBy({ leadingNumber(it["name"].str.orEmpty()) }, { it["name"].str.orEmpty() })).mapIndexed { i, f ->
            val name = f["name"].str.orEmpty(); val len = f["length"].str
            val q = when (f["format"].str) { "24bit Flac" -> "FLAC 24-bit"; "Flac" -> "FLAC 16-bit"; else -> "MP3" }
            Track("$HOST/download/${card.id}/${name.split('/').joinToString("/") { Net.enc(it) }}", f["title"].str ?: "Track ${i + 1}", listOf(Ref(who)), album, card.art,
                if (len?.contains(':') == true) YtMusic.seconds(len) else len?.toDoubleOrNull()?.toInt() ?: 0, source = Source.Archive, quality = q, year = m["year"].str)
        }
        val facts = listOfNotNull(m["venue"].str, m["coverage"].str, m["date"].str?.take(10)).joinToString(" • ")
        return Collection(card.copy(title = album.name), tracks, m["description"].str?.replace(Regex("<br ?/?>|</p>|</div>"), "\n")?.replace(Regex("<[^>]*>"), "")?.trim(), facts, by = Ref(who))
    }
}

/** Radio from all over the world, from the community's Radio Browser. */
object Radio {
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
    suspend fun filtered(query: String) = ask(query)

    private val hosts = listOf("https://de1.api.radio-browser.info", "https://de2.api.radio-browser.info", "https://fi1.api.radio-browser.info", "https://nl1.api.radio-browser.info")
    private suspend fun ask(q: String): List<Track> {
        var last: Exception? = null
        for (h in hosts) try {
            return Net.json("$h/json/stations/search?hidebroken=true&$q", tries = 1).list.mapNotNull(::station).distinctBy { it.id }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { last = e }
        throw last!!
    }
    private fun station(s: kotlinx.serialization.json.JsonElement): Track? {
        val url = s["url_resolved"].str?.takeIf { it.startsWith("http") } ?: return null
        val codec = s["codec"].str?.takeIf { it.isNotBlank() && it != "UNKNOWN" }; val rate = s["bitrate"].long ?: 0
        val q = when { codec == null -> null; codec.equals("FLAC", true) -> "FLAC lossless"; rate > 0 -> "$codec $rate kbps"; else -> codec }
        val place = listOfNotNull(s["country"].str?.takeIf { it.isNotBlank() }, s["language"].str?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }, s["tags"].str?.split(',')?.firstOrNull { it.isNotBlank() }?.replaceFirstChar { it.uppercase() })
        return Track(url, s["name"].str?.trim()?.ifEmpty { null } ?: return null, listOf(Ref(place.joinToString(" • ").ifEmpty { "Radio" })), art = s["favicon"].str?.takeIf { it.startsWith("https") }, source = Source.Radio, quality = q)
    }
    suspend fun lossless() = ask("codec=FLAC&order=votes&reverse=true&limit=60")
    suspend fun near(country: String) = ask("countrycode=$country&order=clickcount&reverse=true&limit=60")
    suspend fun top() = ask("order=clickcount&reverse=true&limit=60")
    suspend fun genre(tag: String) = ask("tag=${Net.enc(tag)}&order=votes&reverse=true&limit=60")
    suspend fun search(text: String) = ask("name=${Net.enc(text)}&order=votes&reverse=true&limit=60")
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
    data class Wanted(val title: String, val artist: String, val seconds: Int)
    data class Found(val name: String, val wanted: List<Wanted> = emptyList(), val card: Card? = null, val notice: String? = null)
    private const val MAX = 5000
    private const val PREVIEW = "Only publicly listed tracks can be read. For private or incomplete lists, import an exported file."
    private val short = setOf("spotify.link", "link.deezer.com", "deezer.page.link", "dzr.page.link")
    private val hosts = short + setOf("open.spotify.com", "spotify.com", "www.spotify.com", "deezer.com", "www.deezer.com", "api.deezer.com", "music.apple.com", "tidal.com", "www.tidal.com", "listen.tidal.com", "embed.tidal.com", "jiosaavn.com", "www.jiosaavn.com", "saavn.com", "www.saavn.com", "gaana.com", "www.gaana.com")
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

    suspend fun read(link: String): Found {
        val input = link.trim().removePrefix("\uFEFF")
        val header = input.lineSequence().first().lowercase()
        if ((header.contains("track name") || header.contains("track title") ||
            (header.contains("artist") && (header.contains("title") || header.startsWith("name\t")))) &&
            (header.contains(',') || header.contains('\t'))) {
            return Found("Imported songs", csv(input.lines()).filter { it.title.isNotBlank() }.take(MAX))
        }
        service(input)?.let { return from(it) }
        youtubeList(input)?.let { return Found("", card = Card(Kind.Playlist, "VL" + it.removePrefix("VL"), "Playlist")) }
        if (url.containsMatchIn(input)) throw java.io.IOException("Use a public playlist link from a supported service.")
        val lines = input.lines().filter { it.isNotBlank() }
        if (lines.size > 1 || " - " in input) return Found("Imported songs", lines.take(MAX).map { line ->
            val parts = line.split(" - ", limit = 2)
            if (parts.size == 2) Wanted(parts[1].trim(), parts[0].trim(), 0) else Wanted(line.trim(), "", 0)
        })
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
            if (!u.isHttps || !allowed(u, hosts)) throw gone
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
        val target = if (u.host in short) fetch(first, resolve = true).toHttpUrlOrNull() ?: throw gone else u
        val link = target.newBuilder().fragment(null).query(null).build().toString()
        val found = when (target.host) {
            "open.spotify.com", "spotify.com", "www.spotify.com" -> spotify(link)
            "deezer.com", "www.deezer.com", "api.deezer.com" -> deezer(link)
            "music.apple.com" -> apple(link + (target.queryParameter("i")?.takeIf { it.all(Char::isDigit) }?.let { "?i=$it" } ?: ""))
            "tidal.com", "www.tidal.com", "listen.tidal.com", "embed.tidal.com" -> tidal(link)
            "jiosaavn.com", "www.jiosaavn.com", "saavn.com", "www.saavn.com" -> try { saavn(link).also { if (it.wanted.isEmpty()) throw gone } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { publicCredits(page(link), "JioSaavn") }
            "gaana.com", "www.gaana.com" -> publicCredits(page(link), "Gaana")
            else -> throw gone
        }
        val tracks = found.wanted.filter { it.title.isNotBlank() }.take(MAX)
        if (tracks.isEmpty()) throw gone
        return found.copy(wanted = tracks, notice = if (tracks.size == MAX) "Only the first 5,000 songs were read." else found.notice)
    }
    internal fun script(html: String, id: String): kotlinx.serialization.json.JsonElement {
        val open = Regex("""<script\b[^>]*\bid\s*=\s*["']${Regex.escape(id)}["'][^>]*>""", RegexOption.IGNORE_CASE).find(html) ?: throw gone
        val start = open.range.last + 1
        val end = html.indexOf("</script>", start, ignoreCase = true)
        if (end <= start) throw gone
        return json.parseToJsonElement(html.substring(start, end))
    }
    private suspend fun spotify(link: String): Found {
        val m = Regex("""spotify\.com/(?:intl-[\w-]+/)?(?:embed/)?(?:user/[^/]+/)?(playlist|album|track)/([\w-]+)""").find(link) ?: throw gone
        val (type, id) = m.destructured
        val entity = script(page("https://open.spotify.com/embed/$type/$id"), "__NEXT_DATA__").first("entity") ?: throw gone
        return spotifyEntries(entity, type == "track")
    }
    internal fun spotifyEntries(e: kotlinx.serialization.json.JsonElement, single: Boolean): Found {
        val name = e["name"].str ?: e["title"].str ?: "Spotify"
        val rows = if (single) listOf(e) else e["trackList"].list.ifEmpty { e.at("tracks", "items").list }
        return Found(clean(name), rows.mapNotNull { item ->
            val track = item["track"] ?: item
            val title = track["title"].str ?: track["name"].str ?: return@mapNotNull null
            val artist = track["subtitle"].str ?: track["artists"].list.mapNotNull { it["name"].str }.joinToString(", ")
            Wanted(clean(title), clean(artist), ((track["duration"].long ?: track["duration_ms"].long ?: 0L) / 1000L).toInt())
        }, notice = if (single) null else PREVIEW)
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

    private suspend fun apple(link: String): Found { val m = Regex("music\\.apple\\.com/(\\w\\w)/(playlist|album|song)/(?:[^/?#]+/)?([\\w.-]+)").find(link) ?: throw gone; val (land, kind, id) = m.destructured; val one = Regex("[?&]i=(\\d+)").find(link)?.groupValues?.get(1) ?: id.takeIf { kind == "song" }
        val d = script(page("https://music.apple.com/$land/$kind/x/$id" + if (one != null && kind != "song") "?i=$one" else ""), "serialized-server-data").let { if (it is kotlinx.serialization.json.JsonArray) it else it["data"] }; val sec = d.at(0).at("data", "sections").list
        val l = sec.flatMap { it["items"].list }.filter { it["artistName"].str != null && it["duration"].long != null }; val name = d.first("pageTitle").str.orEmpty().substringBefore(" - ").replace('\u200e', ' ').trim().ifEmpty { "Apple Music" }
        fun w(x: kotlinx.serialization.json.JsonElement) = Wanted(x["title"].str.orEmpty(), x["artistName"].str.orEmpty(), ((x["duration"].long ?: 0) / 1000).toInt())
        return Found(name, if (one != null) l.filter { it.at("contentDescriptor", "identifiers", "storeAdamID").str == one }.ifEmpty { l.filter { it["isProminent"].str == "true" } }.take(1).map(::w) else l.map(::w), notice = if (one == null) PREVIEW else null) }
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
    private fun csv(lines: List<String>): List<Wanted> {
        val separator = if ('\t' in lines.first()) '\t' else ','
        fun cells(l: String): List<String> {
            val out = mutableListOf(StringBuilder())
            var quoted = false
            var i = 0
            while (i < l.length) {
                val ch = l[i++]
                when {
                    ch == '"' && quoted && l.getOrNull(i) == '"' -> { out.last().append('"'); i++ }
                    ch == '"' -> quoted = !quoted
                    ch == separator && !quoted -> out.add(StringBuilder())
                    else -> out.last().append(ch)
                }
            }
            return out.map { it.toString() }
        }
        val head = cells(lines[0]).map { it.trim().lowercase() }
        val t = head.indexOfFirst { it in setOf("name", "track name", "track title", "title") }
        val a = head.indexOfFirst { it in setOf("artist", "artists", "artist name", "artist name(s)", "artist names", "artist(s)") }
        val d = head.indexOfFirst { "duration" in it || it == "time" }
        return lines.asSequence().drop(1).map(::cells).filter { t in it.indices }.take(MAX).map {
            val value = it.getOrNull(d)?.trim().orEmpty()
            val seconds = if (':' in value) value.split(':').fold(0L) { total, part -> total * 60 + (part.toLongOrNull() ?: 0L) }
                else (value.toLongOrNull() ?: 0L) / (if (head.getOrNull(d) == "time" || head.getOrNull(d)?.contains("seconds") == true) 1 else 1000)
            Wanted(it[t].trim(), it.getOrNull(a).orEmpty().replace(';', ','), seconds.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
        }.toList()
    }
}
