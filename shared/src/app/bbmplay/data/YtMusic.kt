package app.bbmplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*

/** YouTube Music's catalogue, read without an account. */
object YtMusic {
    @Volatile var language = "en"; set(v) { if (v != field) served = null; field = v }
    @Volatile var region = "US"; set(v) { if (v != field) { visit = null; served = null }; field = v }
    /** Country and language YouTube Music does answer, once it has refused the listener's own. */
    @Volatile private var served: Pair<String, String>? = null
    /** Ties the parts of one page together. It lives until the app closes and is stored nowhere. */
    @Volatile private var visit: String? = null
    private const val HOST = "https://music.youtube.com"
    /** The same catalogue under YouTube's main address, for networks that don't reach the first. */
    private const val SPARE = "https://www.youtube.com"
    @Volatile private var spareUntil = System.nanoTime()

    private suspend fun ask(endpoint: String, query: String = "", market: String? = null, body: JsonObjectBuilder.(String) -> Unit): JsonElement {
        if (market != null) return send(endpoint, query, market, language, false, body)
        val own = served ?: (region to language)
        return understood(own, visit != null, { served = it }) { (land, tongue), known -> send(endpoint, query, land, tongue, true, body, known) }
    }

    /**
     * YouTube Music answers 400 to countries it isn't sold in and to languages it doesn't speak, whatever is asked. Then the
     * same is asked as from the United States, and in English; what works is kept. No list of countries has to be right for that.
     */
    internal suspend fun <T> understood(own: Pair<String, String>, visited: Boolean, keep: (Pair<String, String>) -> Unit, send: suspend (Pair<String, String>, Boolean) -> T): T {
        val refused = try { return send(own, visited) } catch (e: HttpError) { if (e.code != 400) throw e; e }
        // The token of the visit may have aged: that alone is no reason to leave the country.
        val ways = (if (visited) listOf(own) else emptyList()) + listOf("US" to own.second, own.first to "en", "US" to "en").filter { it != own }.distinct()
        for (w in ways) try { return send(w, false).also { if (w != own) keep(w) } } catch (e: HttpError) { if (e.code != 400) throw e }
        throw refused
    }

    private suspend fun send(endpoint: String, query: String, land: String, tongue: String, own: Boolean, body: JsonObjectBuilder.(String) -> Unit, known: Boolean = false): JsonElement {
        val pass = visit.takeIf { own && known }
        val text = buildJsonObject {
            putJsonObject("context") { putJsonObject("client") {
                put("clientName", "WEB_REMIX"); put("clientVersion", "1.20261215.01.00"); put("hl", tongue); put("gl", land)
                pass?.let { put("visitorData", it) }
            } }
            body(land)
        }.toString()
        val headers = mapOf("User-Agent" to Net.BROWSER, "Origin" to HOST, "Referer" to "$HOST/")
        suspend fun at(host: String, tries: Int, seconds: Long) = Net.json("$host/youtubei/v1/$endpoint?prettyPrint=false$query", headers, text, tries, seconds)
        val r = if (!own) at(HOST, 1, 30)
            else if (System.nanoTime() - spareUntil < 0) at(SPARE, 3, 20)
            else try { at(HOST, 2, 12) } catch (e: CancellationException) { throw e } catch (e: java.io.IOException) {
                currentCoroutineContext().ensureActive()
                if (e is HttpError && e.code in 400..499 && e.code !in listOf(403, 429)) throw e
                // An answer that asks for patience gets patience; only silence leads to the other address.
                if (e is HttpError) at(HOST, 3, 20) else at(SPARE, 3, 20).also { spareUntil = System.nanoTime() + 300_000_000_000L }
            }
        if (own && (visit == null || !known)) visit = r.at("responseContext", "visitorData").str
        return r
    }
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
            if (picks.isEmpty()) null else Shelf(markets[index].second, picks, strap = tr("PODCASTS AROUND THE WORLD"))
        }
        if (shelves.isEmpty()) throw java.io.IOException(tr("No international shows available right now"))
        shelves
    }
    suspend fun explore(): Feed = feed(browse("FEmusic_explore"))
    suspend fun charts(): Feed = feed(ask("browse") { put("browseId", "FEmusic_charts"); putJsonObject("formData") { putJsonArray("selectedValues") { add(it) } } })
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
        // A square that was cut around the face stays one in every size.
        "googleusercontent.com" in url || "ggpht.com" in url -> url.replace(Regex("=[wsh]\\d+.*$"), "") + "=w$size-h$size${if (faced(url)) "-p" else ""}-l${if (size < 800) 90 else 95}-rj"
        "i.ytimg.com" in url -> url.substringBefore('?')
        else -> if (url.startsWith("//")) "https:$url" else url
    }
    private val cut = Regex("=w(\\d+)-h(\\d+)-p\\b")
    private fun faced(url: String) = cut.find(url)?.let { it.groupValues[1] == it.groupValues[2] } == true
    /** A singer's picture as a square around the face. Artist pages offer a wide banner, of which a circle would show a blurred strip. */
    fun face(url: String): String = if (("googleusercontent.com" in url || "ggpht.com" in url) && !faced(url)) url.replace(Regex("=[wsh]\\d+.*$"), "") + "=w544-h544-p-l90-rj" else url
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
    private val COUNT = Regex("^[\\d.,]+\\s?(?:[KMB]|mil|mi|M|k|Md|тыс\\.?|млн|млрд|rb|jt|miliar|万|亿|億|हज़ार|लाख|करोड़|ألف|مليون|مليار)?(?:\\s+de)?\\s*(views|plays|subscribers|monthly|visualiza|reproduc|reprodu|vistas|suscri|inscri|oyentes|ouvintes|vues|lectures|écoutes|abonnés|auditeurs|просмотр|прослуш|подписч|слушател|次|万|億|亿|位|回|人|x ditonton|ditonton|diputar|tayangan|pemutaran|subscriber|pelanggan|pendengar|व्यू|बार|सदस्य|श्रोता|मशاهد|مشاهد|تشغيل|استماع|مشترك|مستمع)", RegexOption.IGNORE_CASE)
    private val WORDS = KindWords
    fun seconds(t: String?): Int = t?.split(':')?.fold(0) { a, p -> a * 60 + (p.toIntOrNull() ?: 0) } ?: 0

    // ---- search
    suspend fun suggest(text: String): Suggestions {
        val d = ask("music/get_search_suggestions") { put("input", text) }
        return Suggestions(d.all("searchSuggestionRenderer").mapNotNull { it["suggestion"].text }.distinct(), d.all("musicResponsiveListItemRenderer").mapNotNull(::row))
    }

    suspend fun search(text: String, kind: SearchKind): Results {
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
    /** Music videos for these words, and whether each is the artist's own official one. */
    suspend fun clips(text: String): List<Pair<Track, Boolean>> { val d = ask("search") { put("query", text); put("params", SearchKind.Videos.params) }
        val own = d.all("watchEndpoint").filter { it.first("musicVideoType").str == "MUSIC_VIDEO_TYPE_OMV" }.mapNotNullTo(HashSet()) { it["videoId"].str }
        return d.all("musicResponsiveListItemRenderer").mapNotNull { (row(it) as? Song)?.track }.distinctBy { it.id }.map { it to (it.id in own) } }
    suspend fun searchMore(token: String): Results {
        val c = more("search", token).first("musicShelfContinuation")
        return Results(null, entries(c["contents"]), token(c))
    }

    private fun flat(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]|\\bfeat\\b\\.?.*$|- .*$"), "").filter { it.isLetterOrDigit() }
    /** The official song behind a file that lacks its cover or its names. Only when title, singer and length all agree: no cover is better than a wrong one. */
    suspend fun sure(t: Track): Track? { val x = flat(t.title); if (x.length < 2 || t.seconds < 20) return null; val a = flat(t.artists.firstOrNull()?.name.orEmpty()); val f = match(t.title, t.artist, t.seconds) ?: return null; val b = flat(f.artist); val off = kotlin.math.abs(f.seconds - t.seconds)
        return f.takeIf { flat(it.title) == x && if (a.isEmpty()) off <= 1 && x.length > 6 else off <= 3 && b.isNotEmpty() && (a in b || b in a) } }

    /** The best match for a song known only by its names, as in a playlist from elsewhere. */
    suspend fun match(title: String, artist: String, seconds: Int): Track? {
        return candidates(Import.Wanted(title, artist, seconds)).firstOrNull { it.fit != Fit.None }?.track
    }
    suspend fun candidates(w: Import.Wanted): List<Scored> = Match.find(w) { q -> search(q, SearchKind.Songs).entries.filterIsInstance<Song>().map { it.track } }

    // ---- opened pages
    /** The address of an artist who is only known by name; nobody else will do. */
    suspend fun artistNamed(name: String): String? { val n = flat(name); if (n.isEmpty()) return null; val r = search(name, SearchKind.Artists); return (listOfNotNull(r.top) + r.entries).filterIsInstance<Tile>().map { it.card }.firstOrNull { it.kind == Kind.Artist && flat(it.title) == n }?.id }
    /** The picture of a singer known by address or by name, or null when there is none. */
    suspend fun faceOf(id: String, name: String): String? {
        val n = flat(name); val r = if (n.isEmpty()) null else search(name, SearchKind.Artists)
        val all = r?.let { (listOfNotNull(it.top) + it.entries).filterIsInstance<Tile>().map { t -> t.card }.filter { c -> c.kind == Kind.Artist } }.orEmpty()
        val hit = if (id.startsWith("UC")) all.firstOrNull { it.id == id } else all.firstOrNull { flat(it.title) == n }
        return hit?.art ?: if (id.startsWith("UC")) artist(id).card.art else null
    }
    suspend fun artist(id: String): Artist {
        val d = browse(id)
        val h = d.first("musicImmersiveHeaderRenderer") ?: d.first("musicVisualHeaderRenderer") ?: d.first("musicHeaderRenderer")
        val sections = d.first("sectionListRenderer")["contents"].list
        val top = sections.firstNotNullOfOrNull { it["musicShelfRenderer"] }
        val name = h["title"].text ?: d.at("microformat", "microformatDataRenderer", "title").str ?: tr("Artist")
        return Artist(
            Card(Kind.Artist, id, name, "", art(h["thumbnail"] ?: h["foregroundThumbnail"], 1200)),
            h["monthlyListenerCount"].text ?: h.first("subscriberCountText").text?.let { tr("{0} subscribers", it) },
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
