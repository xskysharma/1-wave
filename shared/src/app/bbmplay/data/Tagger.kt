package app.bbmplay.data

import java.io.File

/** Writes names, cover and lyrics into a finished song, with FFmpeg and without touching the sound. */
object Tagger {
    fun extension(codec: String) = when { codec.contains("opus", true) -> "opus"; codec.contains("aac", true) || codec.contains("mp4", true) || codec.contains("alac", true) -> "m4a"; codec.contains("flac", true) -> "flac"; codec.contains("mp3", true) -> "mp3"; else -> "mka" }
    fun name(t: Track): String = listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" - ").replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim(' ', '.').let(::short).trim(' ', '.').ifEmpty { "Song" }.let { if (Reserved.matches(it)) "_$it" else it }
    /** Windows keeps these names for itself, whatever comes after a full stop. */
    private val Reserved = Regex("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")
    /** File systems count bytes and not letters: a Hindi or Punjabi letter takes three, an emoji four, and 255 is the end. A letter is never cut in half. */
    private fun short(s: String): String { var i = 0; var bytes = 0; while (i < s.length) { val c = s.codePointAt(i); bytes += if (c < 0x80) 1 else if (c < 0x800) 2 else if (c < 0x10000) 3 else 4; val n = i + Character.charCount(c); if (bytes > 180 || n > 120) break; i = n }; return s.substring(0, i) }
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("=", "\\=").replace(";", "\\;").replace("#", "\\#").replace("\n", "\\\n")

    /** [run] starts FFmpeg with these words and says whether it went well. */
    fun write(song: File, out: File, t: Track, codec: String, cover: ByteArray?, lyrics: Lyrics?, work: File, run: (List<String>) -> Boolean): Boolean {
        work.mkdirs(); val meta = File(work, "tags.txt"); val pic = File(work, "cover.jpg"); val ext = extension(codec)
        val m = StringBuilder(";FFMETADATA1\n"); fun put(k: String, v: String?) { if (!v.isNullOrBlank()) m.append(k).append('=').append(esc(v)).append('\n') }
        put("title", t.title); put("artist", t.artist); put("album", t.album?.name); put("date", t.year)
        if (t.number > 0) { put("track", (t.number % 1000).toString()); if (t.number >= 1000) put("disc", (t.number / 1000).toString()) }
        // Whoever gets the file later must still be able to see whose it is and on what terms.
        t.rights?.let { r -> put("LICENSE", r.link ?: r.licence); put("COPYRIGHT", listOf(t.artist, r.licence).filter { it.isNotBlank() }.joinToString(" • ")); put("CONTACT", r.page) }
        lyrics?.let { l -> put("lyrics", if (l.synced) l.lines.joinToString("\n") { "[%02d:%02d.%02d]%s".format(java.util.Locale.ROOT, it.start / 60_000, it.start / 1000 % 60, it.start / 10 % 100, it.text) } else l.lines.joinToString("\n") { it.text }) }
        // Ogg keeps its picture as a text tag.
        if (ext == "opus" && cover != null) put("METADATA_BLOCK_PICTURE", java.util.Base64.getEncoder().encodeToString(block(cover)))
        meta.writeText(m.toString()); val attach = cover != null && ext in listOf("m4a", "flac", "mp3"); if (attach) pic.writeBytes(cover!!)
        val a = mutableListOf("-y", "-loglevel", "error", "-i", song.path, "-f", "ffmetadata", "-i", meta.path); if (attach) a += listOf("-i", pic.path)
        a += listOf("-map", "0:a:0"); if (attach) a += listOf("-map", "2:v:0", "-c:v", "copy", "-disposition:v:0", "attached_pic"); a += listOf("-map_metadata", "1", "-c:a", "copy")
        if (ext == "opus") a += listOf("-map_metadata:s:a:0", "1:g"); if (ext == "m4a") a += listOf("-movflags", "+faststart"); a += out.path
        val ok = try { run(a) && out.length() > 0 } finally { meta.delete(); pic.delete() }
        if (!ok) out.delete(); return ok
    }
    private fun block(jpg: ByteArray): ByteArray { val o = java.io.ByteArrayOutputStream(); val d = java.io.DataOutputStream(o); val mime = "image/jpeg"; d.writeInt(3); d.writeInt(mime.length); d.writeBytes(mime); d.writeInt(0); d.writeInt(0); d.writeInt(0); d.writeInt(24); d.writeInt(0); d.writeInt(jpg.size); d.write(jpg); return o.toByteArray() }
}
