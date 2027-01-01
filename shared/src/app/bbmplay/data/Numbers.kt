package app.bbmplay.data

import java.time.*

/** An album that was heard from, and its songs that were heard. */
data class HeardAlbum(val top: Library.Top, val songs: List<Track>)

/** All that the numbers page says about a stretch of time, counted from what was really played. */
class Numbers(
    val look: Library.Look, val albums: List<HeardAlbum>, val songs: List<Track>,
    /** Seconds for every hour of every day of the week, Monday first. */
    val week: List<List<Int>>,
    /** Seconds in the stretch just before, up to the same moment; nothing when the listening had not begun by then. */
    val before: Int?,
    /** The day of the very first song. */
    val first: LocalDate?,
)

/** Songs the library knows, by their id: they have the album and the length that a listening may lack. */
internal fun known(d: LibraryData): Map<String, Track> { val m = HashMap<String, Track>()
    fun put(l: Iterable<Track>) = l.forEach { t -> val had = m[t.id]; if (had == null || had.album == null && t.album != null) m[t.id] = t }
    put(d.recent); put(d.liked); d.playlists.forEach { put(it.tracks) }; put(d.queuedSongs); put(d.downloads.values.map { it.track }); return m }

private fun named(a: Ref?) = a?.takeIf { it.name.isNotBlank() && it.name != "<unknown>" }
private fun Play.album(known: Map<String, Track>) = named(al?.let { Ref(it, ad) }) ?: named(known[i]?.album)

/** The song as it can be played again. */
internal fun Play.track(known: Map<String, Track>): Track = known[i] ?: Track(i, n, if (a.isEmpty()) emptyList() else listOf(Ref(a, ai)), album(known), p, l, source = if (i.length == 11) Source.YouTube else if ("archive.org" in i || "upload.wikimedia.org" in i) Source.Archive else Source.File)

/** [from] is where the stretch begins (null: at the first song), [prior] where the one before it began and [until] where that one is cut off, so that both are equally long. */
internal fun numbers(all: List<Play>, look: Library.Look, from: Long?, prior: Long?, until: Long, known: Map<String, Track>, zone: ZoneId): Numbers {
    val here = if (from == null) all else all.filter { it.t >= from }; val oldest = all.minOfOrNull { it.t }
    val week = Array(7) { IntArray(24) }; for (p in here) { val z = Instant.ofEpochMilli(p.t).atZone(zone); week[z.dayOfWeek.value - 1][z.hour] += p.s }
    val last = here.associateBy { it.i }
    val albums = here.mapNotNull { p -> p.album(known)?.let { it to p } }.groupBy { (r, p) -> r.id ?: "${r.name}\n${p.a}" }.values.map { g -> val (ref, p) = g.last(); val singers = g.map { it.second.a }.distinct()
        HeardAlbum(Library.Top(ref.name, if (singers.size > 2) tr("Various artists") else singers.filter { it.isNotEmpty() }.joinToString(", "), g.lastOrNull { it.second.p != null }?.second?.p, g.firstNotNullOfOrNull { it.first.id }, g.size, g.sumOf { it.second.s }), g.map { it.second }.distinctBy { it.i }.map { it.track(known) }) }.sortedByDescending { it.top.seconds }
    return Numbers(look, albums, look.songs.take(50).mapNotNull { x -> last[x.id]?.track(known)?.let { if (it.art == null) it.copy(art = x.art) else it } }, week.map { it.toList() },
        if (from == null || prior == null || oldest == null || oldest >= prior) null else all.sumOf { if (it.t in prior until until) it.s else 0 }, oldest?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() })
}
