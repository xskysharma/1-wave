package app.bbmplay.data

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** "5.1" for six channels; nothing for mono and stereo. */
internal fun surround(channels: Int): String? = when (channels) { 3 -> "3.0"; 4 -> "4.0"; 5 -> "5.0"; 6 -> "5.1"; 7 -> "6.1"; 8 -> "7.1"; else -> null }

/**
 * What a FLAC file says about itself: its exact format, every tag and its cover. Only the head of the file is read and nothing is
 * decoded or started for it, so that a library of many thousand files is read in a moment.
 */
internal class FlacFile private constructor(val quality: String, val seconds: Int, private val tags: Map<String, List<String>>, val cover: Cover?) {
    /** [bytes] is null when a picture with this [key] is known already. */
    class Cover(val key: String, val bytes: ByteArray?)

    fun all(vararg names: String): List<String> = names.firstNotNullOfOrNull { n -> tags[n]?.takeIf { it.isNotEmpty() } }.orEmpty()
    fun tag(vararg names: String): String? = all(*names).firstOrNull()
    val number: Int get() = trackNumber(tag("TRACKNUMBER", "TRACK"), tag("DISCNUMBER", "DISC"))
    val lyrics: String? get() = tag("LYRICS", "SYNCEDLYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")

    companion object {
        private const val PEEK = 64 * 1024
        private const val TAGS = 4 shl 20

        /** Null when this is no FLAC file, or a damaged one. [known] says whether a cover is kept already and need not be read again. */
        fun read(input: InputStream, known: (String) -> Boolean = { true }): FlacFile? = try { parse(DataInputStream(input.buffered(PEEK)), known) } catch (_: EOFException) { null }

        private fun parse(s: DataInputStream, known: (String) -> Boolean): FlacFile? {
            val head = ByteArray(42); s.readFully(head, 0, 4)
            // Some programs put an ID3 tag in front, where it doesn't belong.
            if (String(head, 0, 3, Charsets.ISO_8859_1) == "ID3") {
                s.readUnsignedShort().let { /* the rest of the version, and the flags */ }
                var size = 0; repeat(4) { size = (size shl 7) or (s.readUnsignedByte() and 127) }
                s.leap(size); s.readFully(head, 0, 4)
            }
            s.readFully(head, 4, 38)
            val quality = flacDetails(head.inputStream()) ?: return null
            fun u(i: Int) = head[i].toLong() and 255
            val rate = (u(18) shl 12) or (u(19) shl 4) or (u(20) shr 4)
            val samples = ((u(21) and 15) shl 32) or (u(22) shl 24) or (u(23) shl 16) or (u(24) shl 8) or u(25)
            val tags = HashMap<String, MutableList<String>>(); var cover: Cover? = null; var front = false
            var last = head[4] < 0
            while (!last) {
                val block = s.readInt(); last = block < 0; val type = (block ushr 24) and 127; val size = block and 0xffffff
                when {
                    type == 4 && size in 8..TAGS -> comments(ByteArray(size).also(s::readFully), tags)
                    type == 6 && size >= 32 && !front -> picture(s, size, known)?.let { (kind, c) -> if (cover == null || kind == 3) cover = c; front = kind == 3 }
                    type == 127 -> return null
                    else -> s.leap(size)
                }
            }
            return FlacFile(quality, (samples / rate).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), tags, cover)
        }

        private fun comments(b: ByteArray, out: MutableMap<String, MutableList<String>>) {
            val x = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            fun text(): String? { if (x.remaining() < 4) return null; val n = x.int; if (n < 0 || n > x.remaining()) return null; val t = String(b, x.position(), n, Charsets.UTF_8); x.position(x.position() + n); return t }
            text() ?: return; if (x.remaining() < 4) return
            repeat(x.int.coerceIn(0, 10_000)) {
                val t = text() ?: return; val at = t.indexOf('=')
                if (at > 0) t.substring(at + 1).trim().takeIf { it.isNotEmpty() }?.let { v -> out.getOrPut(t.substring(0, at).trim().uppercase(java.util.Locale.ROOT)) { ArrayList(1) } += v }
            }
        }

        /** The kind of picture (3 is the front cover) and the picture. Whatever is inside, exactly [size] bytes are taken. */
        private fun picture(s: DataInputStream, size: Int, known: (String) -> Boolean): Pair<Int, Cover>? {
            var left = size
            fun int(): Int { left -= 4; return s.readInt() }
            fun give(): Pair<Int, Cover>? { s.leap(left); return null }
            val kind = int(); val mimeSize = int(); if (mimeSize < 0 || mimeSize > left - 24) return give()
            val mime = ByteArray(mimeSize).also(s::readFully); left -= mimeSize
            val words = int(); if (words < 0 || words > left - 20) return give()
            s.leap(words); left -= words; s.leap(16); left -= 16
            val n = int(); if (n <= 0 || n > left || String(mime, Charsets.ISO_8859_1) == "-->") return give()
            val start = ByteArray(minOf(n, PEEK)).also(s::readFully); left -= start.size
            // All songs of an album carry the same picture: its beginning and its length tell it apart, and it is kept once.
            val key = java.security.MessageDigest.getInstance("SHA-256").run { update(start); digest(n.toString().toByteArray()) }.take(12).joinToString("") { "%02x".format(it) }
            val bytes = if (known(key)) null else start.copyOf(n).also { s.readFully(it, start.size, n - start.size); left -= n - start.size }
            s.leap(left); return kind to Cover(key, bytes)
        }

        private fun DataInputStream.leap(count: Int) { var n = count; while (n > 0) { val k = skipBytes(n); if (k > 0) n -= k else { readByte(); n-- } } }
    }
}

/** Disc and track in one number that sorts them: 2003 is the third song of the second disc. 0 when the file doesn't say. */
internal fun trackNumber(track: String?, disc: String?): Int {
    fun first(s: String?) = s?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull()?.takeIf { it in 1..999 }
    return (first(track) ?: return 0) + 1000 * (first(disc) ?: 1).let { if (it > 1) it else 0 }
}
