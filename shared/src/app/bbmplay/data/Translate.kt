package app.bbmplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import java.io.File
import java.io.IOException

/** Lyrics in the listener's own language. It is asked for by hand, the words then go to Google Translate, and what comes back is kept on this device. */
object Translate {
    val Languages = listOf("en" to "English", "hi" to "Hindi", "pa" to "Punjabi", "ur" to "Urdu", "bn" to "Bengali", "ta" to "Tamil", "te" to "Telugu", "mr" to "Marathi", "gu" to "Gujarati", "ar" to "Arabic", "zh-CN" to "Chinese", "nl" to "Dutch", "fil" to "Filipino", "fr" to "French", "de" to "German", "id" to "Indonesian", "it" to "Italian", "ja" to "Japanese", "ko" to "Korean", "fa" to "Persian", "pl" to "Polish", "pt" to "Portuguese", "ru" to "Russian", "es" to "Spanish", "sv" to "Swedish", "th" to "Thai", "tr" to "Turkish", "uk" to "Ukrainian", "vi" to "Vietnamese")
    fun target(chosen: String, device: String) = Languages.firstOrNull { it.first == chosen }?.first ?: Languages.firstOrNull { it.first.substringBefore('-') == device }?.first ?: "en"

    /** [lines] stand beside those of the lyrics; empty when the song is in that language already. */
    @Serializable data class Result(val from: String, val lines: List<String>)
    private const val HOST = "https://translate.googleapis.com/translate_a/single"
    private const val ROOM = 1800

    internal fun batches(l: List<String>): List<List<String>> { val out = ArrayList<List<String>>(); var now = ArrayList<String>(); var n = 0
        for (s in l) { if (now.isNotEmpty() && n + s.length + 1 > ROOM) { out += now; now = ArrayList(); n = 0 }; now += s; n += s.length + 1 }; if (now.isNotEmpty()) out += now; return out }
    /** The translation of a batch line by line, or null when lines were joined or lost on the way. */
    internal fun read(text: String, count: Int): Pair<String, List<String>?> { val r = json.parseToJsonElement(text).list
        val all = r.getOrNull(0).list.mapNotNull { it.list.getOrNull(0).str }.joinToString("").trimEnd('\n'); return r.getOrNull(2).str.orEmpty() to all.split('\n').map { it.trim() }.takeIf { it.size == count } }
    private suspend fun ask(q: String, to: String): String = withContext(Dispatchers.IO) { kotlinx.coroutines.runInterruptible {
        val body = FormBody.Builder().add("q", q).build(); val url = "$HOST?client=gtx&sl=auto&tl=$to&dt=t"
        Net.client.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", Net.APP).post(body).build()).execute().use { x -> if (!x.isSuccessful) throw HttpError(x.code, url); x.body.string().also { if (!it.trimStart().startsWith("[")) throw IOException(tr("Translation isn't available right now")) } } } }

    suspend fun of(l: Lyrics, to: String, ask: suspend (String, String) -> String = ::ask): Result {
        val texts = l.lines.map { it.text.replace('\n', ' ').trim() }; val want = texts.filter { it.any(Char::isLetter) }.distinct(); if (want.isEmpty()) return Result(to, emptyList())
        val f = Net.cacheDir?.let { File(it, "translations/" + java.security.MessageDigest.getInstance("SHA-1").digest((to + "\n" + texts.joinToString("\n")).toByteArray()).joinToString("") { b -> "%02x".format(java.util.Locale.ROOT, b) } + ".json") }
        withContext(Dispatchers.IO) { f?.takeIf { it.exists() }?.let { runCatching { json.decodeFromString<Result>(it.readText()) }.getOrNull() } }?.let { return it }
        val said = HashMap<String, String>(); val from = HashMap<String, Int>()
        for (b in batches(want)) { val (lang, got) = read(ask(b.joinToString("\n"), to), b.size); from.merge(lang, b.size, Int::plus)
            // Joined lines can't be told apart any more: then each is asked for by itself, as long as they are few.
            val lines = got ?: if (b.size <= 12) b.map { s -> read(ask(s, to), 1).second?.first() ?: s } else b.chunked(12).flatMap { c -> read(ask(c.joinToString("\n"), to), c.size).second ?: throw IOException(tr("Translation isn't available for this song")) }
            b.forEachIndexed { i, s -> said[s] = lines[i] } }
        val main = from.maxByOrNull { it.value }?.key.orEmpty()
        val r = Result(main, if (main.substringBefore('-') == to.substringBefore('-') && from.size == 1) emptyList() else texts.map { s -> said[s]?.takeIf { !it.equals(s, true) }.orEmpty() })
        withContext(Dispatchers.IO) { if (f != null) runCatching { f.parentFile.mkdirs(); f.writeText(json.encodeToString(r)); f.parentFile.listFiles()?.sortedByDescending { it.lastModified() }?.drop(400)?.forEach { it.delete() } } }
        return r
    }
    fun why(e: Throwable): String { if (e is CancellationException) throw e; return when { (e as? HttpError)?.code == 429 -> "Too many translations just now. Try again later"; e is java.net.UnknownHostException -> "Connect to translate"; else -> "Translation isn't available right now" } }
}
