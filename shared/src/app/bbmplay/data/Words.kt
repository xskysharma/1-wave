package app.bbmplay.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/*
 * The app's own words in other languages. (The languages songs are sung in are [Tongues], and have nothing to do with these.)
 *
 * In the code every text stands in English, inside [tr]:
 *     T(tr("Liked songs"))      say(tr("Deleted {0}", name))      tr("{0} songs", n)
 * and shared/words/words/<language>.txt holds "English = translation", one a line. A text that no file knows is shown in English.
 * Where a number changes the words beside it, the translation lists the forms: "{0} {0:песня|песни|песен}". A # in a form is the number.
 * WordsTest names every text that lacks a translation, and every translation that no text asks for.
 */

/** A language the app speaks, under the name it has for itself. [tube] is what YouTube Music calls it. */
enum class Speech(val code: String, val label: String, val tube: String = code, val rightToLeft: Boolean = false) {
    English("en", "English"), Hindi("hi", "हिन्दी"), Spanish("es", "Español"), Portuguese("pt", "Português"), Arabic("ar", "العربية", rightToLeft = true),
    French("fr", "Français"), Russian("ru", "Русский"), Chinese("zh", "简体中文", "zh-CN"), Indonesian("id", "Bahasa Indonesia"), Japanese("ja", "日本語");

    val locale: Locale get() = if (this == Chinese) Locale.SIMPLIFIED_CHINESE else Locale.forLanguageTag(code)

    /** Which of the forms "a|b|c" belongs to [n]. The order is that of Unicode's plural rules: one, two, few, many, other. */
    fun form(n: Long): Int { val ten = n % 10; val hundred = n % 100; return when (this) {
        Chinese, Japanese, Indonesian -> 0
        French, Portuguese, Hindi -> if (n == 0L || n == 1L) 0 else 1
        Russian -> if (ten == 1L && hundred != 11L) 0 else if (ten in 2..4 && hundred !in 12..14) 1 else 2
        Arabic -> if (n == 1L) 0 else if (n == 2L) 1 else if (hundred in 3..10) 2 else if (hundred >= 11) 3 else 4
        else -> if (n == 1L) 0 else 1 } }

    companion object {
        /** Android still calls Indonesian "in". */
        fun of(code: String?): Speech? = if (code == "in") Indonesian else entries.firstOrNull { it.code == code?.substringBefore('-')?.substringBefore('_')?.lowercase() } } }

object Words {
    private class Book(val speech: Speech, val words: Map<String, String>)
    private var book by mutableStateOf(Book(Speech.English, emptyMap()))
    /** The language spoken now. */
    val speech: Speech get() = book.speech
    val locale: Locale get() = book.speech.locale

    /** Speaks [chosen], or the device's own language, or English when it is none of ours. */
    fun use(chosen: String?, device: String) { val s = Speech.of(chosen) ?: Speech.of(device) ?: Speech.English; if (s != book.speech) book = Book(s, read(s)) }

    /** For the tests. */
    internal fun use(s: Speech, words: Map<String, String>) { book = Book(s, words) }

    internal fun read(s: Speech): Map<String, String> = if (s == Speech.English) emptyMap() else
        Words::class.java.getResourceAsStream("/words/${s.code}.txt")?.bufferedReader(Charsets.UTF_8)?.useLines { l -> l.filter { " = " in it && !it.startsWith("# ") }.associate { it.substringBefore(" = ").replace("\\n", "\n") to it.substringAfter(" = ").replace("\\n", "\n") } }.orEmpty()

    internal fun say(english: String, with: Array<out Any?>): String { val b = book; val t = b.words[english] ?: english.substringBefore('¦'); return if (with.isEmpty() && '{' !in t) t else fill(t, b.speech, with) }

    private val gap = Regex("\\{(\\d)(?::([^}]*))?\\}")
    /** Puts the values in their places, and picks the form that goes with a number. */
    internal fun fill(text: String, speech: Speech, with: Array<out Any?>) = gap.replace(text) { m -> val v = with.getOrNull(m.groupValues[1].toInt()); val forms = m.groupValues[2]
        Regex.escapeReplacement(if (forms.isEmpty()) v.toString() else forms.split('|').let { f -> f[speech.form(number(v)).coerceAtMost(f.lastIndex)].replace("#", v.toString()) }) }
    /** Counts come as numbers, or as text like "1,204". */
    private fun number(v: Any?): Long = (v as? Number)?.toLong() ?: v.toString().filter(Char::isDigit).toLongOrNull() ?: 0L
}

/** An English text in the language of the app, with [with] in the places {0}, {1} … Where one English word has two meanings, a note after ¦ tells them apart: tr("Country¦music"). */
fun tr(english: String, vararg with: Any?): String = Words.say(english, with)
/** Marks an English text that is translated later, where it is shown: names that are kept, compared, or made before the language is known. */
fun word(english: String): String = english

/** What YouTube Music calls a song, an album and so on, in the languages it is asked in. */
internal val KindWords = ("Song|Video|Album|Single|EP|Artist|Playlist|Episode|Podcast|गाना|वीडियो|एल्बम|सिंगल|ईपी|कलाकार|प्लेलिस्ट|एपिसोड|पॉडकास्ट|" +
    "Canción|Vídeo|Álbum|Sencillo|Artista|Lista|Lista de reproducción|Episodio|Pódcast|Música|Episódio|أغنية|فيديو|ألبوم|أغنية منفردة|ألبوم قصير|فنان|الفنان|قائمة تشغيل|حلقة|بودكاست|" +
    "Titre|Vidéo|Artiste|Épisode|Трек|Композиция|Песня|Видео|Альбом|Сингл|Мини-альбом|Исполнитель|Плейлист|Выпуск|Подкаст|歌曲|视频|专辑|单曲|艺人|音乐人|播放列表|单集|分集|播客|" +
    "Lagu|Artis|曲|動画|アルバム|シングル|アーティスト|プレイリスト|エピソード|ポッドキャスト").split('|').toSet()
/** Those of them that the app itself may have kept, in English. */
private val EnglishKinds by lazy { Kind.entries.map { it.label } + word("Single") + word("Song") + word("Video") + word("Episode") }
/** What a card is and whose: "Album • Asha Rao". */
internal fun kindly(c: Card): String = c.subtitle.split(" • ").let { l -> if (c.subtitle.isBlank()) tr(c.kind.label) else if (l[0] in EnglishKinds) (listOf(tr(l[0])) + l.drop(1)).joinToString(" • ") else c.subtitle }
/** What stands below the title of a card, without the word for what it is: the page says that already. */
internal fun kindless(c: Card): String = c.subtitle.substringBefore(" • ").let { if (it !in KindWords) c.subtitle else if (" • " in c.subtitle) c.subtitle.substringAfter(" • ") else "" }

/** The name of what plays, for reading. It is kept in English, so that it can be told apart in every language. */
internal fun queueName(from: String): String = when { from.startsWith("Station: ") -> tr("Station: {0}", from.substringAfter(": ")); from.startsWith("Search: ") -> tr("Search: {0}", from.substringAfter(": ")); else -> tr(from) }
