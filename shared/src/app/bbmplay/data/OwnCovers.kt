package app.bbmplay.data

import java.io.File
import java.io.IOException
import java.io.InputStream

/** Pictures that the user chose for playlists. Each is kept as a still one for every small place, and beside it, when it moves, just as it came. */
object OwnCovers {
    /** Larger ones are only kept as a still picture; what is larger than [MOST] is not read at all. */
    const val MOVES = 20 shl 20; const val MOST = 60 shl 20; const val SIDE = 1024
    fun file(art: String?): File? = art?.takeIf { it.startsWith("file:") }?.let { runCatching { File(java.net.URI(it)) }.getOrNull() }
    /** The file that moves, if there is one. */
    fun moving(art: String?): File? = file(art)?.let { File(it.parentFile, it.nameWithoutExtension + ".move") }?.takeIf { it.isFile }
    /** Throws with words for the user when it can't be used. */
    fun keep(dir: File, from: InputStream, still: (ByteArray, Int) -> ByteArray?): String {
        val b = read(from); val s = still(b, SIDE) ?: throw IOException(tr("This file isn't a picture"))
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException(tr("The picture couldn't be kept")); val name = java.util.UUID.randomUUID().toString(); val f = File(dir, "$name.jpg")
        try { if (b.size <= MOVES && moves(b)) File(dir, "$name.move").writeBytes(b); f.writeBytes(s) } catch (e: IOException) { drop(f.toURI().toString()); throw IOException(tr("There is no room for the picture")) }
        return f.toURI().toString()
    }
    /** Only what was kept here is ever deleted: a name in a backup may point anywhere. */
    fun drop(art: String?) { val f = file(art) ?: return; if (f.parentFile?.name != DIR || f.extension != "jpg") return; moving(art)?.delete(); f.delete() }
    const val DIR = "playlist-covers"
    private fun read(i: InputStream): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > MOST) throw IOException(tr("This picture is too large")) }; return o.toByteArray() }
    /** Whether a GIF or a WebP has more than one picture. */
    fun moves(b: ByteArray): Boolean { fun at(i: Int, s: String) = i + s.length <= b.size && s.indices.all { b[i + it] == s[it].code.toByte() }
        if (at(0, "RIFF") && at(8, "WEBP")) return at(12, "VP8X") && b.size > 20 && b[20].toInt() and 2 != 0
        if (!at(0, "GIF8") || b.size < 14) return false
        // From block to block, until a second picture is met.
        fun u(i: Int) = b[i].toInt() and 255
        fun table(flags: Int) = if (flags and 128 != 0) 3 shl (flags and 7) + 1 else 0
        try { var i = 13 + table(u(10)); var n = 0; while (true) { when (u(i)) { 0x21 -> i += 2; 0x2C -> { if (++n > 1) return true; i += 10 + table(u(i + 9)) + 1 }; else -> return false }; while (u(i) != 0) i += u(i) + 1; i++ } } catch (_: IndexOutOfBoundsException) { return false } }
}
