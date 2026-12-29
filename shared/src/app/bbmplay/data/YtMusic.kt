package app.bbmplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*

/** YouTube Music's catalogue, read without an account. */
object YtMusic {
    @Volatile var language = "en"
    // YouTube Music rejects unsupported gl values with HTTP 400 (e.g. MZ, where
    // the service has not launched). Map unsupported countries to a nearby
    // supported market so the catalogue loads with or without a VPN.
    private val supported = setOf("IN","US","GB","CA","AU","AE","PK","BD","NP","DE","FR","ES","IT","NL","SE","BR","MX","JP","KR","ID","TR","ZA","NG","EG","SA","SG","PH","PL","PT")
    private val fallback = mapOf("MZ" to "ZA", "ZW" to "ZA", "ZM" to "ZA", "BW" to "ZA", "NA" to "ZA", "AO" to "PT", "CV" to "PT", "ST" to "PT", "GW" to "PT", "GQ" to "ES", "ET" to "ZA", "TZ" to "ZA", "UG" to "ZA", "RW" to "ZA", "SO" to "ZA", "ER" to "ZA", "DJ" to "ZA", "MG" to "ZA", "MW" to "ZA", "LS" to "ZA", "SZ" to "ZA", "KM" to "ZA", "SC" to "ZA")
    fun marketOf(code: String): String { val c = code.uppercase(); return if (c in supported) c else fallback[c] ?: "US" }
    @Volatile var region = "US"; set(v) { val m = marketOf(v); if (m != field) visit = null; field = m }
    /** Ties the parts of one page together. It lives until the app closes and is stored nowhere. */
    @Volatile private var visit: String? = null
    private const val HOST = "https://music.youtube.com"

    private suspend fun ask(endpoint: String, query: String = "", market: String? = null, body: JsonObjectBuilder.() -> Unit): JsonElement = try {
        askOnce(endpoint, query, market, body)
    } catch (e: HttpError) {
        // Unsupported market or stale visitor token: retry once as US, fresh.
        if (e.code != 400) throw e
        visit = null
        askOnce(endpoint, query, "US", body)
    }
    private suspend fun askOnce(endpoint: String, query: String = "", market: String? = null, body: JsonObjectBuilder.() -> Unit): JsonElement = Net.json(
        "$HOST/youtubei/v1/$endpoint?prettyPrint=false$query",
        mapOf("User-Agent" to Net.BROWSER, "Origin" to HOST, "Referer" to "$HOST/"),
        buildJsonObject {
            putJsonObject("context") { putJsonObject("client") {
                put("clientName", "WEB_REMIX"); put("clientVersion", "1.20261215.01.00"); put("hl", language); put("gl", market ?: region)
                if (market == null) visit?.let { put("visitorData", it) }
            } }
            body()
        }.toString(), tries = if (market == null) 5 else 1,
    ).also { r -> if (market == null && visit == null) visit = r.at("responseContext", "visitorData").str }
    private suspend fun browse(id: String, params: String? = null) = ask("browse") { put("browseId", id); params?.let { put("params", it) } }
    private suspend fun more(endpoint: String, token: String) = ask(endpoint, "&ctoken=${Net.enc(token)}&continuation=${Net.enc(token)}") { put("continuation", token) }

    // ---- pages
    suspend fun home(params: String? = null): Feed = feed(browse("FEmusic_home", params))

    // One market per group, rotating daily. Regional requests never change the
    // listener's region, visitor token, Home cache or local continuation.
    private val podcastMarkets = listOf(
        listOf("US" to "United States", "MX" to "Mexico", "BR" to "Brazil"),
        listOf("GB" to "United Kingdom", "DE" to "Germany", "ES" to "Spain"),
        listOf("IN" to "India", "JP" to "Japan", "AU" to "Australia"),
        listOf("ZA" to "South Africa", "NG" to "Nigeria", "EG" to "Egypt")
    )

    suspend fun worldPodcasts(params: String? = null): List<Shelf> {
        val day = System.currentTimeMillis() / 86_400_000L
        val local = region
        val markets = podcastMarkets.map { group ->
            val choices = group.filterNot { it.first.equals(local, ignoreCase = true) }
            choices[(day % choices.size).toInt()]
        }
        return regionalPodcasts(markets) { code, name ->
            // Only accept show cards. A market which ignores the chip may send
            // ordinary music instead, and must not populate a podcast shelf.
            val shows = if (params.isNullOrBlank()) emptyList() else {
                val page = ask("browse", market = code) {
                    put("browseId", "FEmusic_home")
                    put("params", params)
                }
                feed(page).shelves.flatMap { it.entries }.filterIsInstance<Tile>()
                    .filter { it.card.kind == Kind.Podcast }
            }
            shows.ifEmpty {
                val page = ask("search", market = code) { put("query", "podcasts $name") }
                page.first("sectionListRenderer")["contents"].list.flatMap { section ->
                    section.all("musicResponsiveListItemRenderer").mapNotNull(::row) +
                        section.all("musicTwoRowItemRenderer").mapNotNull(::twoRow)
                }.filterIsInstance<Tile>().filter { it.card.kind == Kind.Podcast }
            }
        }
    }

    internal suspend fun regionalPodcasts(
        markets: List<Pair<String, String>>,
        fetch: suspend (String, String) -> List<Tile>
    ): List<Shelf> = coroutineScope {
        val results = markets.map { (code, name) ->
            async {
                try {
                    withTimeoutOrNull(6_000L) { fetch(code, name) }.orEmpty()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }.awaitAll()
        val seen = mutableSetOf<String>()
        val shelves = results.mapIndexedNotNull { index, shows ->
            val picks = shows.asSequence().filter { it.card.kind == Kind.Podcast && seen.add(it.key) }.take(10).toList()
            if (picks.isEmpty()) null else Shelf(markets[index].second, picks, strap = "PODCASTS AROUND THE WORLD")
        }
        if (shelves.isEmpty()) throw java.io.IOException("No international shows available right now")
        shelves
    }
    suspend fun explore(): Feed = feed(browse("FEmusic_explore"))
    suspend fun charts(): Feed = feed(ask("browse") { put("browseId", "FEmusic_charts"); putJsonObject("formData") { putJsonArray("selectedValues") { add(region) } } })
    suspend fun newReleases(): Feed = feed(browse("FEmusic_new_releases"))
    suspend fun moods(): Feed = feed(browse("FEmusic_moods_and_genres"))
    suspend fun page(m: More): Feed = feed(browse(m.browse, m.params))
    suspend fun feedMore(token: String): Feed = feed(more("browse", token))

    private fun feed(d: JsonElement): Feed {
        val box = d.first("sectionListRenderer") ?: d.first("sectionListContinuation")
        val moods = mutableListOf<Pair<String, List<Mood>>>()
        val items = box["contents"] ?: d.first("continuationItems")
        val shelves = items.list.mapNotNull { s ->
            val grid = s["gridRenderer"]
            val nav = s.all("musicNavigationButtonRenderer").mapNotNull(::mood)
            if (nav.isNotEmpty()) {
                val title = grid.at("header", "gridHeaderRenderer", "title").text ?: s.first("musicCarouselShelfBasicHeaderRenderer")["title"].text
                if (title != null) moods += title to nav
                return@mapNotNull null
            }
            shelf(s)
        }.filter { it.entries.isNotEmpty() }
        val chips = box.first("chipCloudRenderer")["chips"].list.mapNotNull { c ->
            val r = c["chipCloudChipRenderer"]; val b = r.at("navigationEndpoint", "browseEndpoint")
            Mood(r["text"].text ?: return@mapNotNull null, 0, b["browseId"].str ?: return@mapNotNull null, b["params"].str)
        }
        return Feed(shelves, token(box) ?: items.list.lastOrNull().first("continuationCommand")["token"].str, chips, moods)
    }

    private fun token(box: JsonElement?): String? = box["continuations"].list.firstNotNullOfOrNull { c -> (c as? JsonObject)?.values?.firstNotNullOfOrNull { it["continuation"].str } }
        ?: box["contents"].list.lastOrNull().first("continuationCommand")["token"].str

    private fun mood(r: JsonElement): Mood? {
        val b = r.at("clickCommand", "browseEndpoint")
        return Mood(r["buttonText"].text ?: return null, r.at("solid", "leftStripeColor").long ?: return null, b["browseId"].str ?: return null, b["params"].str)
    }

    private fun shelf(s: JsonElement): Shelf? {
        val c = s["musicCarouselShelfRenderer"]
        if (c != null) {
            val h = c.first("musicCarouselShelfBasicHeaderRenderer")
            return Shelf(h["title"].text ?: return null, entries(c["contents"]), browseOf(h.at("title", "runs", 0)) ?: browseOf(h.at("moreContentButton", "buttonRenderer")), h["strapline"].text)
        }
        val g = s["gridRenderer"]
        if (g != null) return Shelf(g.at("header", "gridHeaderRenderer", "title").text.orEmpty(), entries(g["items"]))
        val m = s["musicShelfRenderer"] ?: s["musicPlaylistShelfRenderer"]
        if (m != null) return Shelf(m["title"].text.orEmpty(), entries(m["contents"]), browseOf(m.at("title", "runs", 0)) ?: browseOf(m["bottomEndpoint"], wrapped = false))
        return null
    }
    private fun browseOf(e: JsonElement?, wrapped: Boolean = true): More? = (if (wrapped) e["navigationEndpoint"] else e)["browseEndpoint"].let { b -> b["browseId"].str?.let { More(it, b["params"].str) } }

    private fun entries(list: JsonElement?): List<Entry> = list.list.mapNotNull(::entry).distinctBy { it.key }
    private fun entry(e: JsonElement): Entry? =
        e["musicTwoRowItemRenderer"]?.let(::twoRow) ?: e["musicResponsiveListItemRenderer"]?.let(::row) ?: e["playlistPanelVideoRenderer"]?.let { panel(it)?.let(::Song) }
            ?: e["playlistPanelVideoWrapperRenderer"]?.at("primaryRenderer", "playlistPanelVideoRenderer")?.let { panel(it)?.let(::Song) }

    // ---- parts
    /** The largest picture on offer; Google's own are asked for at a size that stays sharp. */
    fun art(e: JsonElement?, size: Int = 544): String? = (e.first("thumbnails").list.lastOrNull()["url"].str)?.let { sized(it, size) }
    fun sized(url: String, size: Int): String = when {
        "googleusercontent.com" in url || "ggpht.com" in url -> url.replace(Regex("=[wsh]\\d+.*$"), "") + "=w$size-h$size-l${if (size < 800) 90 else 95}-rj"
        "i.ytimg.com" in url -> url.substringBefore('?')
        else -> if (url.startsWith("//")) "https:$url" else url
    }
    private val clip = Regex("i\\.ytimg\\.com/vi(?:_webp)?/([\\w-]{11})/")
    /** Where a picture can be had at this size, the best first. A video's own is asked for in its wide form: the older one is small and has black bars. */
    fun ways(url: String, size: Int): List<String> { clip.find(url)?.groupValues?.get(1)?.let { id -> val at = "https://i.ytimg.com/vi/$id/"; return ((if (size <= 180) listOf("mqdefault") else if (size <= 720) listOf("hq720", "sddefault") else listOf("maxresdefault", "hq720", "sddefault")).map { "$at$it.jpg" } + sized(url, size) + "${at}hqdefault.jpg").distinct() }
        if ("archive.org/services/img/" in url && "/full/" !in url) return if (size <= 180) listOf(url) else listOf("$url/full/pct:${if (size <= 544) 300 else 600}/0/default.jpg", url)
        if ("/rest/getCoverArt.view" in url) return listOf(url.replace(Regex("size=\\d+"), "size=$size")); return listOf(sized(url, size)) }
    /** Whether a picture is one that may have black bars above and below. */ fun square(url: String) = clip.containsMatchIn(url) && ("/hqdefault" in url || "/sddefault" in url || "/0.jpg" in url)
    private fun page(e: JsonElement?) = e.first("pageType").str.orEmpty()
    private fun kind(page: String): Kind? = when (page) {
        "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> Kind.Album
        "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL", "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" -> Kind.Artist
        "MUSIC_PAGE_TYPE_PLAYLIST" -> Kind.Playlist
        "MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE" -> Kind.Podcast
        else -> null
    }

    private fun twoRow(r: JsonElement): Entry? {
        val title = r["title"].text ?: return null
        val nav = r["navigationEndpoint"]; val art = art(r["thumbnailRenderer"]); val sub = r["subtitle"].runs
        val watch = nav["watchEndpoint"]
        val badge = "MUSIC_EXPLICIT_BADGE" in r["subtitleBadges"].toString()
        watch["videoId"].str?.let { id -> return Song(trackOf(id, title, sub, art, badge, watch)) }
        val b = nav["browseEndpoint"]; val id = b["browseId"].str ?: return null
        return Tile(Card(kind(page(b)) ?: return null, id, title, r["subtitle"].text.orEmpty(), art, b["params"].str))
    }

    private fun row(r: JsonElement): Entry? {
        val cols = r["flexColumns"].list.map { it.at("musicResponsiveListItemFlexColumnRenderer", "text") }
        val head = cols.firstOrNull().runs.firstOrNull()
        val title = cols.firstOrNull().text ?: return null
        val rest = cols.drop(1).flatMap { it.runs + listOf(DOT) }
        val art = art(r["thumbnail"])
        val watch = head.at("navigationEndpoint", "watchEndpoint") ?: r.at("overlay").first("watchEndpoint")
        val id = r.at("playlistItemData", "videoId").str ?: head.at("navigationEndpoint", "watchEndpoint", "videoId").str
        if (id != null) {
            val fixed = r["fixedColumns"].list.firstNotNullOfOrNull { it.at("musicResponsiveListItemFixedColumnRenderer", "text").text }
            val rank = r.at("customIndexColumn", "musicCustomIndexColumnRenderer", "text").text?.toIntOrNull()
            return Song(trackOf(id, title, rest, art, "MUSIC_EXPLICIT_BADGE" in r["badges"].toString(), watch, fixed), rank)
        }
        val b = r.at("navigationEndpoint", "browseEndpoint"); val to = b["browseId"].str ?: return null
        return Tile(Card(kind(page(b)) ?: return null, to, title, cols.drop(1).mapNotNull { it.text }.filter { it.isNotBlank() }.joinToString(" • "), art, b["params"].str))
    }
    private val DOT = buildJsonObject { put("text", " • ") }

    private fun panel(r: JsonElement): Track? = r["videoId"].str?.let { id ->
        trackOf(id, r["title"].text ?: return null, r["longBylineText"].runs, art(r["thumbnail"]), "MUSIC_EXPLICIT_BADGE" in r["badges"].toString(), r.at("navigationEndpoint", "watchEndpoint"), r["lengthText"].text)
    }

    /** Sorts the line under a title: links tell artists from albums, and a time is a time. */
    private fun trackOf(id: String, title: String, runs: List<JsonElement>, art: String?, explicit: Boolean, watch: JsonElement?, length: String? = null): Track {
        val artists = mutableListOf<Ref>(); var album: Ref? = null; var time = length; var year: String? = null
        for (run in runs) {
            val b = run.at("navigationEndpoint", "browseEndpoint"); val t = run["text"].str ?: continue
            when (kind(page(b))) {
                Kind.Artist -> artists += Ref(t, b["browseId"].str)
                Kind.Album -> album = Ref(t, b["browseId"].str)
                else -> if (TIME.matches(t.trim())) time = t.trim() else if (YEAR.matches(t.trim())) year = t.trim()
            }
        }
        if (artists.isEmpty()) runs.joinToString("") { it["text"].str.orEmpty() }.split(" • ").map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it !in WORDS && !TIME.matches(it) && !COUNT.containsMatchIn(it) }?.let { s -> s.split(", ", " & ").forEach { artists += Ref(it) } }
        val type = watch.first("musicVideoType").str
        return Track(id, title, artists, album, art, seconds(time), explicit, video = type != null && type != "MUSIC_VIDEO_TYPE_ATV", year = year)
    }
    private val TIME = Regex("(\\d+:)?\\d{1,2}:\\d{2}"); private val YEAR = Regex("(19|20)\\d\\d")
    private val COUNT = Regex("^[\\d.,]+\\s?[KMB]?\\s+(views|plays|subscribers|monthly)", RegexOption.IGNORE_CASE)
    private val WORDS = setOf("Song", "Video", "Album", "Single", "EP", "Artist", "Playlist", "Episode", "Podcast")
    fun seconds(t: String?): Int = t?.split(':')?.fold(0) { a, p -> a * 60 + (p.toIntOrNull() ?: 0) } ?: 0

    // ---- search
    suspend fun suggest(text: String): Suggestions {
        val d = ask("music/get_search_suggestions") { put("input", text) }
        return Suggestions(d.all("searchSuggestionRenderer").mapNotNull { it["suggestion"].text }.distinct(), d.all("musicResponsiveListItemRenderer").mapNotNull(::row))
    }

    suspend fun search(text: String, kind: SearchKind): Results {
        val first = searchOnce(text, kind)
        if (kind == SearchKind.All || first.entries.isNotEmpty() || first.top != null) return first
        // Filtered search can come back empty from some networks/markets while
        // the plain search works: fall back and keep only the asked kind.
        val plain = searchOnce(text, SearchKind.All)
        val keep: (Entry) -> Boolean = when (kind) {
            SearchKind.Songs, SearchKind.Videos -> { e -> e is Song }
            SearchKind.Albums -> { e -> e is Tile && e.card.kind == Kind.Album }
            SearchKind.Artists -> { e -> e is Tile && e.card.kind == Kind.Artist }
            SearchKind.Playlists -> { e -> e is Tile && e.card.kind == Kind.Playlist }
            SearchKind.All -> { _ -> true }
        }
        return Results(plain.top?.takeIf(keep), plain.entries.filter(keep), null)
    }
    private suspend fun searchOnce(text: String, kind: SearchKind): Results {
        val d = ask("search") { put("query", text); kind.params?.let { put("params", it) } }
        val box = d.first("sectionListRenderer")
        val card = box.first("musicCardShelfRenderer")
        val top = card?.let card@{ c ->
            val nav = c.at("title", "runs", 0, "navigationEndpoint"); val title = c["title"].text ?: return@card null; val art = art(c["thumbnail"])
            nav.at("watchEndpoint", "videoId").str?.let { return@card Song(trackOf(it, title, c["subtitle"].runs, art, false, nav["watchEndpoint"])) }
            val b = nav["browseEndpoint"]
            kind(page(b))?.let { k -> Tile(Card(k, b["browseId"].str ?: return@card null, title, c["subtitle"].text.orEmpty(), art, b["params"].str)) }
        }
        val shelf = box["contents"].list.firstNotNullOfOrNull { it["musicShelfRenderer"] }
        val rows0 = card["contents"].list.mapNotNull(::entry) + box["contents"].list.filter { it["musicCardShelfRenderer"] == null }.flatMap { s -> s.all("musicResponsiveListItemRenderer").mapNotNull(::row) }
        // Under an artist's own card the songs come without a name: it is theirs.
        val whose = (top as? Tile)?.card?.takeIf { it.kind == Kind.Artist }?.let { listOf(Ref(it.title, it.id)) }; val rows = rows0.map { if (whose != null && it is Song && it.track.artists.isEmpty()) Song(it.track.copy(artists = whose)) else it }
        return Results(top, rows.distinctBy { it.key }.filter { it.key != top?.key }, token(shelf))
    }
    suspend fun searchMore(token: String): Results {
        val c = more("search", token).first("musicShelfContinuation")
        return Results(null, entries(c["contents"]), token(c))
    }

    private fun flat(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]|feat\\.?.*$|- .*$"), "").filter { it.isLetterOrDigit() }
    /** The official song behind a file that lacks its cover or its names. Only when title, singer and length all agree: no cover is better than a wrong one. */
    suspend fun sure(t: Track): Track? { val x = flat(t.title); if (x.length < 2 || t.seconds < 20) return null; val a = flat(t.artists.firstOrNull()?.name.orEmpty()); val f = match(t.title, t.artist, t.seconds) ?: return null; val b = flat(f.artist); val off = kotlin.math.abs(f.seconds - t.seconds)
        return f.takeIf { flat(it.title) == x && if (a.isEmpty()) off <= 1 && x.length > 6 else off <= 3 && b.isNotEmpty() && (a in b || b in a) } }

    /** The best match for a song known only by its names, as in a playlist from elsewhere. */
    suspend fun match(title: String, artist: String, seconds: Int): Track? {
        val found = search("$title $artist", SearchKind.Songs).entries.filterIsInstance<Song>().map { it.track }.take(8)
        val t = flat(title); val a = flat(artist.substringBefore(','))
        return found.map { f ->
            val ft = flat(f.title); val fa = flat(f.artist)
            var p = 0.0
            if (t.isEmpty() || ft.isEmpty()) return@map f to 0.0
            if (ft == t) p += 3 else if (minOf(t.length, ft.length) >= 3 && (t in ft || ft in t)) p += 1.6 else return@map f to 0.0
            if (a.isNotEmpty() && fa.isNotEmpty()) {
                if (a in fa || fa in a) p += 2 else return@map f to 0.0
            }
            if (seconds > 0 && f.seconds > 0) p += when (kotlin.math.abs(seconds - f.seconds)) { in 0..3 -> 1.5; in 4..12 -> 0.6; else -> -1.0 }
            f to p
        }.maxByOrNull { it.second }?.takeIf { it.second >= 3.0 }?.first
    }

    // ---- opened pages
    /** The address of an artist who is only known by name; nobody else will do. */
    suspend fun artistNamed(name: String): String? { val n = flat(name); if (n.isEmpty()) return null; val r = search(name, SearchKind.Artists); return (listOfNotNull(r.top) + r.entries).filterIsInstance<Tile>().map { it.card }.firstOrNull { it.kind == Kind.Artist && flat(it.title) == n }?.id }
    suspend fun artist(id: String): Artist {
        val d = browse(id)
        val h = d.first("musicImmersiveHeaderRenderer") ?: d.first("musicVisualHeaderRenderer") ?: d.first("musicHeaderRenderer")
        val sections = d.first("sectionListRenderer")["contents"].list
        val top = sections.firstNotNullOfOrNull { it["musicShelfRenderer"] }
        val name = h["title"].text ?: d.at("microformat", "microformatDataRenderer", "title").str ?: "Artist"
        return Artist(
            Card(Kind.Artist, id, name, "", art(h["thumbnail"] ?: h["foregroundThumbnail"], 1200)),
            h["monthlyListenerCount"].text ?: h.first("subscriberCountText").text?.let { "$it subscribers" },
            h["description"].text ?: d.first("musicDescriptionShelfRenderer")["description"].text,
            entries(top["contents"]).filterIsInstance<Song>().map { it.track }, browseOf(top.at("title", "runs", 0)) ?: browseOf(top["bottomEndpoint"], false),
            sections.filter { it["musicCarouselShelfRenderer"] != null }.mapNotNull(::shelf).filter { it.entries.isNotEmpty() },
            h["startRadioButton"].first("playlistId").str, h["playButton"].first("playlistId").str,
        )
    }

    suspend fun collection(card: Card): Collection {
        val d = browse(card.id, card.params.takeIf { card.kind != Kind.Album })
        val h = d.first("musicResponsiveHeaderRenderer") ?: d.first("musicDetailHeaderRenderer")
        val shelf = d.first("musicPlaylistShelfRenderer") ?: d.first("musicShelfRenderer")
        val title = h["title"].text ?: card.title
        val art = art(h["thumbnail"]) ?: card.art
        val by = h["straplineTextOne"].runs.firstOrNull()?.let { Ref(it["text"].str.orEmpty(), it.at("navigationEndpoint", "browseEndpoint", "browseId").str) }
        val album = if (card.kind == Kind.Album) Ref(title, card.id) else null
        val tracks = entries(shelf["contents"]).filterIsInstance<Song>().map { it.track }
            .map { t -> if (album == null) t else t.copy(album = album, art = t.art ?: art, artists = t.artists.filter { it.id != null }.ifEmpty { listOfNotNull(by) }) }
        return Collection(
            card.copy(title = title, art = art, subtitle = h["subtitle"].text ?: card.subtitle), tracks,
            h.first("musicDescriptionShelfRenderer")["description"].text, h["secondSubtitle"].text.orEmpty(), token(shelf),
            d.all("musicCarouselShelfRenderer").mapNotNull { shelf(buildJsonObject { put("musicCarouselShelfRenderer", it) }) }.filter { it.entries.isNotEmpty() }, by,
        )
    }
    suspend fun collectionMore(token: String): Pair<List<Track>, String?> {
        val d = more("browse", token)
        val c = d.first("musicPlaylistShelfContinuation") ?: d.first("musicShelfContinuation")
        if (c != null) return entries(c["contents"]).filterIsInstance<Song>().map { it.track } to token(c)
        val items = d.first("continuationItems")
        return entries(items).filterIsInstance<Song>().map { it.track } to items.list.lastOrNull().first("continuationCommand")["token"].str
    }

    // ---- endless music
    class Station(val tracks: List<Track>, val next: String?, val related: String?)
    /** A station grown from one song, or a playlist with a station behind it. */
    suspend fun radio(videoId: String?, playlistId: String? = videoId?.let { "RDAMVM$it" }): Station {
        val d = ask("next") {
            videoId?.let { put("videoId", it) }; playlistId?.let { put("playlistId", it) }
            put("isAudioOnly", true); put("enablePersistentPlaylistPanel", true)
        }
        val related = d.all("tabRenderer").map { it.at("endpoint", "browseEndpoint") }.firstOrNull { it.first("pageType").str == "MUSIC_PAGE_TYPE_TRACK_RELATED" }["browseId"].str
        return station(d.first("playlistPanelRenderer"), related)
    }
    suspend fun radioMore(token: String): Station = station(more("next", token).first("playlistPanelContinuation"), null)
    private fun station(p: JsonElement?, related: String?) = Station(entries(p["contents"]).filterIsInstance<Song>().map { it.track }, token(p), related)
    suspend fun related(id: String): Feed = feed(browse(id))
    /** The words of a song as plain text, where YouTube Music shows any. */
    suspend fun lyrics(videoId: String): String? { val d = ask("next") { put("videoId", videoId); put("isAudioOnly", true) }; val at = d.all("tabRenderer").map { it.at("endpoint", "browseEndpoint") }.firstOrNull { it.first("pageType").str == "MUSIC_PAGE_TYPE_TRACK_LYRICS" }["browseId"].str ?: return null
        return browse(at).first("musicDescriptionShelfRenderer")["description"].text?.replace("\r", "")?.takeIf { it.isNotBlank() } }
    suspend fun track(id: String): Track? = radio(id).tracks.firstOrNull { it.id == id }
}
