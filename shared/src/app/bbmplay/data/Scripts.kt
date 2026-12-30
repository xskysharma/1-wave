package app.bbmplay.data

import java.text.Normalizer

/** Korean, Cyrillic, Greek, Japanese kana and more scripts of India in Latin letters, by simple rules and without a network. Hindi, Punjabi and Urdu have [Latin]. */
object Scripts {
    private enum class Kind(val own: String) { Korean("한국어"), Cyrillic("Кириллица"), Greek("Ελληνικά"), Kana("かな"), Gujarati("ગુજરાતી"), Tamil("தமிழ்"), Telugu("తెలుగు"), Kannada("ಕನ್ನಡ"), Malayalam("മലയാളം") }
    private fun kind(c: Char): Kind? = when (c) { in '\uAC00'..'\uD7A3' -> Kind.Korean; in '\u0400'..'\u045F', 'ґ', 'Ґ', 'ў' -> Kind.Cyrillic; in '\u0386'..'\u03CE', in '\u1F00'..'\u1FFC' -> Kind.Greek; in '\u3041'..'\u3096', in '\u30A1'..'\u30FA', 'ー' -> Kind.Kana
        in '\u0A81'..'\u0AFF' -> Kind.Gujarati; in '\u0B82'..'\u0BFF' -> Kind.Tamil; in '\u0C00'..'\u0C7F' -> Kind.Telugu; in '\u0C80'..'\u0CFF' -> Kind.Kannada; in '\u0D00'..'\u0D7F' -> Kind.Malayalam; else -> null }
    private fun han(s: String) = s.any { it in '\u4E00'..'\u9FFF' || it in '\u3400'..'\u4DBF' }
    /** One foreign letter is a sign or a joke, not a language. */
    fun reads(s: String) = s.count { kind(it) != null } >= 2
    /** Kana beside Chinese characters is left alone: half a line in Latin letters can't be sung. */
    fun reads(l: Lyrics) = l.lines.any { reads(it.text) } && (main(l) != Kind.Kana || l.lines.none { han(it.text) })
    private fun main(l: Lyrics): Kind? { val n = HashMap<Kind, Int>(); for (x in l.lines) for (c in x.text) kind(c)?.let { n.merge(it, 1, Int::plus) }; return n.maxByOrNull { it.value }?.key }
    fun own(l: Lyrics) = main(l)?.own ?: "Original"

    fun of(s: String) = trace(s).first
    /** Like [Latin.trace]: the text, and for every place in [s] the place in the result. */
    fun trace(s: String): Pair<String, IntArray> { val o = StringBuilder(); val at = IntArray(s.length + 1); var i = 0; var fresh = true
        while (i < s.length) { val k = kind(s[i]); if (k == null) { val c = s[i]; o.append(if (c in '\u0300'..'\u036F' && i > 0 && kind(s[i - 1]) != null) "" else if (c == '、') "," else if (c == '。') "." else if (c == '　') " " else c); at[++i] = o.length; continue }
            var j = i; while (j < s.length && (kind(s[j]) == k || s[j] == '\u200C' || s[j] == '\u200D' || s[j] in '\u0300'..'\u036F')) j++
            val word = s.substring(i, j); val base = o.length; val out: List<String> = when (k) { Kind.Korean -> korean(word); Kind.Cyrillic -> cyrillic(word, s); Kind.Greek -> greek(word); Kind.Kana -> kana(word); Kind.Gujarati -> gujarati(word); else -> south(word, k) }
            out.forEachIndexed { n, x -> o.append(x); at[i + n + 1] = o.length }
            if (fresh && o.length > base) { o[base] = o[base].uppercaseChar(); fresh = false }; i = j }
        return o.toString() to at }

    // ---- Korean, as it is said: the end of one block leans on the beginning of the next
    private val lead = "g kk n d tt r m b pp s ss _ j jj ch k t p h".split(' ').map { if (it == "_") "" else it }
    private val vowel = "a ae ya yae eo e yeo ye o wa wae oe yo u wo we wi yu eu ui i".split(' ')
    private val shut = "_ k k k n n n t l k m l l l p l m p p t t ng t t k t p t".split(' ').map { if (it == "_") "" else it }
    /** What stays and what moves over when the next block begins with a vowel. */
    private val move = "_,_ _,g _,kk k,s _,n n,j _,n _,d _,r l,g l,m l,b l,s l,t l,p _,r _,m _,b p,s _,s _,ss ng,_ _,j _,ch _,k _,t _,p _,_".split(' ').map { p -> p.split(',').map { if (it == "_") "" else it } }
    private fun korean(w: String): List<String> { val out = ArrayList<String>(); var carry: String? = null
        for (i in w.indices) { if (w[i] !in '\uAC00'..'\uD7A3') { out += ""; continue }; val c = w[i] - '\uAC00'; val l = c / 588; val v = c % 588 / 28; val f = c % 28; val n = w.getOrNull(i + 1)?.takeIf { it in '\uAC00'..'\uD7A3' }?.let { it - '\uAC00' }; val nl = n?.let { it / 588 } ?: -1; val nv = n?.let { it % 588 / 28 } ?: -1
            val start = carry ?: lead[l]; carry = null; var end = shut[f]
            if (f > 0 && nl >= 0) { val h = f == 27 || f == 6 || f == 15
                if (nl == 11) { val (a, b) = move[f]; end = a; if (b.isNotEmpty()) carry = if (nv == 20 && (f == 7)) "j" else if (nv == 20 && (f == 25 || f == 13)) "ch" else b else carry = "" }
                else if (h && nl in listOf(0, 3, 12)) { end = if (f == 27) "" else if (f == 6) "n" else "l"; carry = when (nl) { 0 -> "k"; 3 -> "t"; else -> "ch" } }
                else if (nl == 2 || nl == 6 || nl == 5) { end = when (end) { "k" -> "ng"; "t" -> "n"; "p" -> "m"; else -> end }; if (nl == 5) { if (end == "l" || end == "n" && shut[f] == "n") { end = "l"; carry = "l" } else carry = "n" } else if (nl == 2 && end == "l") carry = "l" } }
            else if (f == 27) end = "t"
            out += start + vowel[v] + end }
        return out }

    private val russian = mapOf('а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
        'і' to "i", 'ї' to "yi", 'є' to "ye", 'ґ' to "g", 'ў' to "w", 'ђ' to "dj", 'ј' to "j", 'љ' to "lj", 'њ' to "nj", 'ћ' to "ć", 'џ' to "dž", 'ѓ' to "gj", 'ќ' to "kj", 'ѕ' to "dz")
    private fun cyrillic(w: String, whole: String): List<String> { val ukrainian = whole.any { it.lowercaseChar() in "іїєґ" }; val serbian = whole.any { it.lowercaseChar() in "ђјљњћџ" }
        return w.mapIndexed { i, c -> val l = c.lowercaseChar(); val soft = i == 0 || w[i - 1].lowercaseChar() in "аеёиоуыэюяьъіїє"
            val x = if (ukrainian && l == 'г') "h" else if (ukrainian && l == 'и') "y" else if (serbian && l == 'ц') "c" else if (serbian && l == 'х') "h" else if (l == 'е' && soft && !ukrainian && !serbian) "ye" else russian[l] ?: ""; if (c.isUpperCase()) x.replaceFirstChar { it.uppercaseChar() } else x } }

    private val hellenic = mapOf('α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'ζ' to "z", 'η' to "i", 'θ' to "th", 'ι' to "i", 'κ' to "k", 'λ' to "l", 'μ' to "m", 'ν' to "n", 'ξ' to "x", 'ο' to "o", 'π' to "p", 'ρ' to "r", 'σ' to "s", 'ς' to "s", 'τ' to "t", 'υ' to "y", 'φ' to "f", 'χ' to "ch", 'ψ' to "ps", 'ω' to "o")
    private fun greek(w: String): List<String> { fun bare(c: Char) = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first().lowercaseChar()
        val out = ArrayList<String>(); var i = 0; val hard = "θκξπσςτφχψ"
        while (i < w.length) { val a = bare(w[i]); val b = w.getOrNull(i + 1)?.let(::bare); val apart = w.getOrNull(i + 1)?.let { Normalizer.normalize(it.toString(), Normalizer.Form.NFD).contains('\u0308') } == true
            val two = if (b == null || apart) null else when ("$a$b") { "ου" -> "ou"; "αι" -> "ai"; "ει" -> "ei"; "οι" -> "oi"; "αυ", "ευ" -> hellenic.getValue(a) + if (i + 2 >= w.length || bare(w[i + 2]) in hard) "f" else "v"; "μπ" -> if (i == 0) "b" else "mp"; "ντ" -> if (i == 0) "d" else "nt"; "γκ" -> if (i == 0) "g" else "ng"; "γγ" -> "ng"; "τζ" -> "tz"; else -> null }
            val x = two ?: hellenic[a].orEmpty(); out += if (w[i].isUpperCase()) x.replaceFirstChar { it.uppercaseChar() } else x; if (two != null) { out[out.lastIndex] = ""; out += if (w[i].isUpperCase()) x.replaceFirstChar { it.uppercaseChar() } else x; i++ }; i++ }
        return out }

    private val syllables: Map<Char, String> = HashMap<Char, String>().apply {
        val rows = mapOf("あいうえお" to "a i u e o", "かきくけこ" to "ka ki ku ke ko", "さしすせそ" to "sa shi su se so", "たちつてと" to "ta chi tsu te to", "なにぬねの" to "na ni nu ne no", "はひふへほ" to "ha hi fu he ho", "まみむめも" to "ma mi mu me mo", "やゆよ" to "ya yu yo", "らりるれろ" to "ra ri ru re ro", "わゐゑをん" to "wa i e o n",
            "がぎぐげご" to "ga gi gu ge go", "ざじずぜぞ" to "za ji zu ze zo", "だぢづでど" to "da ji zu de do", "ばびぶべぼ" to "ba bi bu be bo", "ぱぴぷぺぽ" to "pa pi pu pe po", "ゔ" to "vu")
        for ((k, v) in rows) k.toList().zip(v.split(' ')).forEach { (c, x) -> put(c, x) } }
    private fun kana(w: String): List<String> { val h = w.map { if (it in '\u30A1'..'\u30F6') it - 0x60 else it }; val out = ArrayList<String>(); var twice = false
        for (c in h) { if (c == 'っ') { twice = true; out += ""; continue }
            if (c == 'ー') { out += out.lastOrNull { it.isNotEmpty() }?.last()?.takeIf { it in "aiueo" }?.toString().orEmpty(); continue }
            val small = "ぁぃぅぇぉゃゅょゎ".indexOf(c); val last = out.lastOrNull { it.isNotEmpty() }
            if (small >= 0) { val x = "a i u e o ya yu yo wa".split(' ')[small]; val at = out.lastIndex
                if (last != null && at >= 0 && out[at].isNotEmpty() && last.last() in "aiueo" && (small >= 5 && last.endsWith("i") || small < 5 && last.last() in "ueio" && last.length > 1)) { val stem = last.dropLast(1); out[at] = stem; out += if (small in 5..7) { if (stem.endsWith("sh") || stem.endsWith("ch") || stem.endsWith("j")) x.drop(1) else x } else x } else out += if (last == "u" && small < 5) "w$x".also { out[at] = "" } else x
                continue }
            var x = syllables[c].orEmpty(); if (twice && x.isNotEmpty()) { x = (if (x.startsWith("ch")) "t" else x.take(1).takeIf { it !in listOf("a", "i", "u", "e", "o", "n") }.orEmpty()) + x; twice = false }; out += x }
        return out }

    /** Gujarati has the order and the silent vowels of Hindi, so that Hindi's rules serve it. */
    private fun gujarati(w: String): List<String> { val (t, at) = Latin.trace(w.map { if (it in '\u0A81'..'\u0AE3') it - 0x180 else it }.joinToString("")); val low = t.replaceFirstChar { it.lowercaseChar() }; return w.indices.map { low.substring(at[it], at[it + 1]) } }

    private val stops = mapOf(0x15 to "k", 0x16 to "kh", 0x17 to "g", 0x18 to "gh", 0x19 to "ng", 0x1A to "ch", 0x1B to "chh", 0x1C to "j", 0x1D to "jh", 0x1E to "nj", 0x1F to "t", 0x20 to "th", 0x21 to "d", 0x22 to "dh", 0x23 to "n", 0x24 to "th", 0x25 to "th", 0x26 to "d", 0x27 to "dh", 0x28 to "n", 0x29 to "n", 0x2A to "p", 0x2B to "ph", 0x2C to "b", 0x2D to "bh", 0x2E to "m", 0x2F to "y", 0x30 to "r", 0x31 to "r", 0x32 to "l", 0x33 to "l", 0x34 to "zh", 0x35 to "v", 0x36 to "sh", 0x37 to "sh", 0x38 to "s", 0x39 to "h")
    private val alone = mapOf(0x05 to "a", 0x06 to "aa", 0x07 to "i", 0x08 to "ee", 0x09 to "u", 0x0A to "oo", 0x0B to "ri", 0x0E to "e", 0x0F to "e", 0x10 to "ai", 0x12 to "o", 0x13 to "o", 0x14 to "au")
    /** The four scripts of the south: every vowel is spoken, none is swallowed at the end. */
    private fun south(w: String, k: Kind): List<String> { val base = when (k) { Kind.Tamil -> 0x0B80; Kind.Telugu -> 0x0C00; Kind.Kannada -> 0x0C80; else -> 0x0D00 }; val out = ArrayList<String>()
        fun code(i: Int) = w.getOrNull(i)?.let { it.code - base } ?: -1
        for (i in w.indices) { val c = code(i); val n = code(i + 1); val b = code(i - 1)
            out += if (c in stops) { var x = stops.getValue(c); if (k == Kind.Kannada || k == Kind.Telugu) { if (k == Kind.Telugu && c == 0x24 && i == 0) x = "t" }
                val bound = n == 0x4D; val doubled = bound && code(i + 2) == c; val second = b == 0x4D && code(i - 2) == c; val nasal = b == 0x4D && code(i - 2) in listOf(0x19, 0x1E, 0x23, 0x28, 0x29, 0x2E)
                // Tamil writes hard and soft with one letter and tells them apart by where they stand.
                if (k == Kind.Tamil) x = when (c) { 0x15 -> if (i == 0 || doubled || second || bound || b == 0x4D && !nasal) "k" else "g"; 0x1A -> if (doubled || second) "ch" else if (nasal) "j" else "s"; 0x1F -> if (doubled || second || bound) "t" else "d"; 0x24 -> if (i == 0 || doubled || second || bound || b == 0x4D && !nasal) "th" else "dh"; 0x2A -> if (i == 0 || doubled || second || bound || b == 0x4D && !nasal) "p" else "b"; else -> x }
                if (k == Kind.Malayalam && c == 0x31 && (doubled || second)) x = "t"
                // "Paattu", not "paathththu": a doubled sound of two letters is written once and a half.
                if (doubled && x.length > 1) x = if (x == "ch") "c" else x.take(1); if (k == Kind.Tamil && c == 0x19 && n == 0x4D && code(i + 2) == 0x15) x = "n"; if (c == 0x1E && n == 0x4D && code(i + 2) in listOf(0x1A, 0x1C)) x = "n"
                x + if (bound || n in 0x3E..0x4C || n == 0x57) "" else "a" }
            else if (c in alone) alone.getValue(c) else when (c) { 0x3E -> "aa"; 0x3F -> "i"; 0x40 -> "ee"; 0x41 -> "u"; 0x42 -> "oo"; 0x43 -> "ri"; 0x46, 0x47 -> "e"; 0x48 -> "ai"; 0x4A, 0x4B -> "o"; 0x4C -> "au"; 0x02 -> if (n < 0 || n in 0x2A..0x2E) "m" else "n"; 0x03 -> if (k == Kind.Tamil) "" else "h"
                0x7A, 0x7B -> "n"; 0x7C -> "r"; 0x7D, 0x7E -> "l"; 0x7F -> "k"; in 0x66..0x6F -> ('0' + (c - 0x66)).toString(); else -> "" } }
        return out }
}
