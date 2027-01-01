package app.bbmplay.ui

import app.bbmplay.data.tr
import app.bbmplay.data.word
import androidx.compose.ui.graphics.*
import app.bbmplay.data.Look

/** A colour in three strengths: [key] fills buttons and is what the settings keep, [day] writes on light pages and [night] on dark ones. */
class Accent(private val named: String, val key: Long, val day: Long, val night: Long) { val name get() = tr(named); internal fun isNamed(n: String) = named == n }

/** Chosen on purpose: black and white, and no accent at all. */
const val MONO = 0L
/** The accent of the app itself, until another one is chosen: pink that leans towards purple. */
val Signature = Accent(word("Wave"), 0xFFD12A82, 0xFFB01A6C, 0xFFFF86BF)

val Accents = listOf(
    Accent(word("Cherry"), 0xFFC8102E, 0xFFB30D28, 0xFFFF7386),
    Accent(word("Mustard"), 0xFFE5A912, 0xFF7A5700, 0xFFF3C044),
    Accent(word("Tangerine"), 0xFFF26A1B, 0xFFA63F00, 0xFFFF9455),
    Accent(word("Royal"), 0xFF2B47D9, 0xFF2B47D9, 0xFF93A5FF),
    Accent(word("Amethyst"), 0xFF7430D6, 0xFF6A29C9, 0xFFC09CFF),
    Accent(word("Emerald"), 0xFF0B7F55, 0xFF08663F, 0xFF46D39C),
    Accent(word("Peacock"), 0xFF0A7C86, 0xFF07646D, 0xFF4DD2DD),
    Accent(word("Azure"), 0xFF0B79D0, 0xFF0A5FA8, 0xFF6FBDFF),
    Accent(word("Orchid"), 0xFFD0328C, 0xFFA81C6D, 0xFFFF8CC7),
    Accent(word("Copper"), 0xFFB4664E, 0xFF8A4530, 0xFFF0AC94),
)

/** The colours offered up to 2.0.17 live on as the new one nearest to them. */
private val before = mapOf(0xFFFF7A45 to "Tangerine", 0xFFFF4D6D to "Cherry", 0xFFE0368C to "Orchid", 0xFFA855F7 to "Amethyst", 0xFF5B6CFF to "Royal", 0xFF1FA2FF to "Azure", 0xFF14B8A6 to "Peacock", 0xFF22B455 to "Emerald", 0xFFE5B100 to "Mustard")
fun accentOf(saved: Long?): Accent? = saved?.takeIf { it != MONO }?.let { s -> Accents.firstOrNull { it.key == s } ?: before[s]?.let { n -> Accents.first { it.isNamed(n) } } ?: Accent(word("Custom"), s, s, s) }

/** Black or white, whichever is read more easily on [c]. */
fun inkOn(c: Color): Color = if (contrast(Color.White, c) >= 4.5f) Color.White else Color(0xFF14110F).let { if (contrast(it, c) >= 4.5f) it else Color.Black }

/** What a light theme is made of: the page, its cards, what is written on them, and the shade in its corners. */
class Paper(val ground: Color, val card: Color, val ink: Color, val soft: Color, val faint: Color, val shade: Color) { companion object {
    val Day = Paper(Color(0xFFEBEFF1), Color(0xFFFDFEFE), Color(0xFF14161A), Color(0xFF555B64), Color(0xFF636973), Color(0xFFD6D6DB))
    val Cream = Paper(Color(0xFFF4ECDC), Color(0xFFFFFBF2), Color(0xFF221B11), Color(0xFF63584A), Color(0xFF716554), Color(0xFFE6D8BD))
    val Mist = Paper(Color(0xFFE4ECF7), Color(0xFFF9FBFF), Color(0xFF111927), Color(0xFF4D596B), Color(0xFF5B687B), Color(0xFFC6D6EC))
    fun of(look: Look) = when (look) { Look.Cream -> Cream; Look.Mist -> Mist; else -> Day } } }

/** The colours of the whole app: a neutral page and one accent. Cover colours stay in the artwork and the full-screen player. */
fun themePaint(look: Look, night: Boolean, tv: Boolean, accent: Long?): Paint {
    val paper = Paper.of(look); val glow = if (night) Color(0xFF49494D) else Color.White
    val base = paintOf(night, night && look == Look.Black, tv, glow, if (night) Color(0xFF232326) else paper.shade, Color.Black, glow, paper)
    return base.copy(name = base.text).accented(accent)
}

/** Everything an accent is written on: the page and its lights, panes, and a raised card with the row that plays on it. */
fun Paint.accentGrounds(): List<Color> { return grounds(dark, pure, ground, high, text, glow, second) + panel + card + lerp(card, text, 0.12f) }

/** These colours with the chosen accent. A deep fill is raised on a dark page until its edge can be seen. */
fun Paint.accented(saved: Long?): Paint {
    val a = if (saved != MONO) accentOf(saved) ?: Signature else return copy(accent = text, onAccent = if (dark) Color.Black else Color.White, fill = text, onFill = ground)
    val hard = accentGrounds().let { l -> if (dark) l.maxBy { it.luminance() } else l.minBy { it.luminance() } }
    val ink = readable(Color(if (dark) a.night else a.day), hard); val fill = if (dark) readable(Color(a.key), lerp(ground, high, 0.5f), 3f) else Color(a.key)
    return copy(accent = ink, onAccent = inkOn(ink), fill = fill, onFill = inkOn(fill))
}
