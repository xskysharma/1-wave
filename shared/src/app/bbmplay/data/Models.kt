package app.bbmplay.data

import kotlinx.serialization.Serializable


// STREAMINFO follows the native FLAC marker and the four-byte metadata header.
internal fun flacDetails(input: java.io.InputStream): String? {
    val b = ByteArray(42)
    try { java.io.DataInputStream(input).readFully(b) } catch (_: java.io.EOFException) { return null }
    fun byte(i: Int) = b[i].toInt() and 255
    if (String(b, 0, 4, Charsets.US_ASCII) != "fLaC" || (byte(4) and 127) != 0 ||
        byte(5) != 0 || byte(6) != 0 || byte(7) != 34) return null
    val hz = (byte(18) shl 12) or (byte(19) shl 4) or (byte(20) shr 4)
    val bits = (((byte(20) and 1) shl 4) or (byte(21) shr 4)) + 1
    if (hz !in 1..655350 || bits !in 4..32) return null
    return "FLAC $bits-bit " + (hz / 1000.0).toString().removeSuffix(".0") + " kHz" + surround(((byte(20) shr 1) and 7) + 1)?.let { " $it" }.orEmpty()
}

// Check native FLAC structure before storing a personal server response.
// This is not a full decode or proof of the original recording's provenance.
internal fun serverFlacDetails(input: java.io.InputStream): String? {
    val stream = java.io.DataInputStream(input.buffered())
    fun skipBytesExactly(count: Int) {
        var left = count
        while (left > 0) {
            val n = stream.skipBytes(left)
            if (n == 0) throw java.io.EOFException()
            left -= n
        }
    }
    return try {
        val prefix = ByteArray(42)
        stream.readFully(prefix, 0, 3)
        if (String(prefix, 0, 3, Charsets.US_ASCII) == "ID3") {
            val version = stream.readUnsignedByte()
            if (version !in 2..4) return null
            stream.readUnsignedByte()
            val flags = stream.readUnsignedByte()
            var size = 0
            repeat(4) {
                val part = stream.readUnsignedByte()
                if (part > 127) return null
                size = size * 128 + part
            }
            skipBytesExactly(size + if (version == 4 && (flags and 16) != 0) 10 else 0)
            stream.readFully(prefix)
        } else stream.readFully(prefix, 3, 39)
        val details = flacDetails(prefix.inputStream()) ?: return null
        fun u16(at: Int) = ((prefix[at].toInt() and 255) shl 8) or (prefix[at + 1].toInt() and 255)
        if (u16(8) < 16 || u16(10) < u16(8)) return null
        var last = prefix[4].toInt() < 0
        while (!last) {
            val block = stream.readInt()
            val type = (block ushr 24) and 127
            if (type == 0 || type == 127) return null
            last = block < 0
            skipBytesExactly(block and 0xffffff)
        }
        val sync = stream.readUnsignedShort()
        val format = stream.readUnsignedByte()
        val channels = stream.readUnsignedByte()
        if ((sync and 0xfffe) != 0xfff8 || format < 16 || (format and 15) == 15 ||
            channels >= 176 || (channels and 1) != 0 || (channels and 14) == 6) return null
        // Even the shortest frame needs a sample/frame number, header CRC,
        // at least one subframe and a two-byte footer.
        val minFrameSize = (u16(12) shl 8) or (prefix[14].toInt() and 255)
        skipBytesExactly(maxOf(10, minFrameSize) - 5)
        if (stream.read() == -1) null else details
    } catch (_: java.io.EOFException) { null }
}

private val losslessToken = Regex("""(?i)\b(?:flac|alac|wav|wave|aiff|lossless|wavpack|ape|tta|tak|shorten|truehd|mlp|dts-hd ma|dsd\d*)\b""")
private val highDepth = Regex("""(?i)\b(?:24|32)[ -]bit\b""")

@Serializable data class Ref(val name: String, val id: String? = null)

/** Where a song's sound comes from. */
@Serializable enum class Source { YouTube, File, Archive, Radio, Server }

@Serializable
data class Track(
    /** A YouTube video id, or an address (file path, http link) for the other sources. */
    val id: String,
    val title: String,
    val artists: List<Ref> = emptyList(),
    val album: Ref? = null,
    val art: String? = null,
    val seconds: Int = 0,
    val explicit: Boolean = false,
    val source: Source = Source.YouTube,
    /** "FLAC 24-bit", "MP3 320 kbps": known before playing for files, concerts and radio. */
    val quality: String? = null,
    val video: Boolean = false,
    val year: String? = null,
    @kotlinx.serialization.Transient val localFolder: String? = null,
    /** Its place on the album: disc * 1000 + track, or 0. */
    val number: Int = 0,
    /** The terms it is shared under, for songs from open collections. */
    val rights: Rights? = null,
) {
    val artist: String get() = artists.joinToString(", ") { it.name }
    val lossless: Boolean get() = quality?.let(losslessToken::containsMatchIn) == true
    val highResolution: Boolean get() = lossless && highDepth.containsMatchIn(quality.orEmpty())
    val flac: Boolean get() = quality?.contains("FLAC", true) == true
    val live: Boolean get() = source == Source.Radio
    companion object { val LOSSLESS = listOf("FLAC", "ALAC", "WAV", "AIFF", "Lossless", "APE", "TTA", "TAK", "SHORTEN", "TRUEHD", "MLP", "DTS-HD MA", "DSD") }
}

@Serializable enum class Kind { Album, Artist, Playlist, Concert, Podcast }

@Serializable
data class Card(val kind: Kind, val id: String, val title: String, val subtitle: String = "", val art: String? = null, val params: String? = null)

sealed interface Entry { val key: String }
data class Song(val track: Track, val rank: Int? = null) : Entry { override val key get() = "s:${track.id}" }
data class Tile(val card: Card) : Entry { override val key get() = "c:${card.id}" }

data class More(val browse: String, val params: String? = null)
data class Shelf(val title: String, val entries: List<Entry>, val more: More? = null, val strap: String? = null) {
    /** The same for an app of songs: null for a section of music videos, and without lists of them such as "Top weekly videos", in the languages the catalogue speaks. "Video game music" is music. */
    fun songs(): Shelf? = if (videos.containsMatchIn(title)) null else entries.filterNot { it is Tile && it.card.kind == Kind.Playlist && videos.containsMatchIn(it.card.title) }.let { l -> if (l.isEmpty()) null else if (l.size == entries.size) this else copy(entries = l) }
    private companion object { val videos = Regex("""(?i)v[ií]d[eé]o(?![\s-]*(?:game|jeu|juego|jogo|spiel))|wideo|teledysk|видео|відео|βίντεο|वीडियो|विडियो|व्हिडिओ|ভিডিও|ਵੀਡੀਓ|વિડિઓ|வீடியோ|వీడియో|ವೀಡಿಯೊ|വീഡിയോ|ویڈیو|فيديو|ویدیو|וידאו|วิดีโอ|ビデオ|動画|비디오|视频|影片|影音""") }
}
data class Mood(val title: String, val color: Long, val browse: String, val params: String?)

data class Feed(val shelves: List<Shelf>, val next: String? = null, val chips: List<Mood> = emptyList(), val moods: List<Pair<String, List<Mood>>> = emptyList())

/** An album, a playlist or a concert, opened. */
data class Collection(
    val card: Card, val tracks: List<Track>, val about: String? = null, val facts: String = "", val next: String? = null,
    val shelves: List<Shelf> = emptyList(), val by: Ref? = null, val rights: Rights? = null,
)

data class Artist(
    val card: Card, val listeners: String? = null, val about: String? = null, val top: List<Track> = emptyList(), val allSongs: More? = null,
    val shelves: List<Shelf> = emptyList(), val radio: String? = null, val shuffle: String? = null,
)

enum class SearchKind(val label: String, val params: String?) {
    All("All", null), Songs("Songs", "EgWKAQIIAWoKEAkQBRAKEAMQBA=="), Albums("Albums", "EgWKAQIYAWoKEAkQChAFEAMQBA=="),
    Artists("Artists", "EgWKAQIgAWoKEAkQChAFEAMQBA=="), Playlists("Playlists", "Eg-KAQwIABAAGAAgACgBMABqChAEEAMQCRAFEAo="),
}
data class Suggestions(val words: List<String>, val hits: List<Entry>)
data class Results(val top: Entry?, val entries: List<Entry>, val next: String? = null,
    /** Found without YouTube Music, which didn't answer. */
    val spare: Boolean = false)

@Serializable data class Word(val start: Long, val end: Long, val text: String)
@Serializable data class Line(val start: Long, val end: Long, val text: String, val words: List<Word> = emptyList())
@Serializable data class Lyrics(val lines: List<Line>, val synced: Boolean, val byWord: Boolean, val source: String)
