package app.bbmplay.data

import kotlinx.serialization.Serializable

/** In which letters lyrics are shown. */
@Serializable enum class Letters { Own, Hinglish, Both }

/** Punjabi, Hindi and Bengali in the letters people type in: "ਤੇਰੇ ਨਾਲੋਂ" becomes "Tere naalon", "আমার মন" becomes "Amar mon".
 *  It works by the sound of the letters, on the device and without a network. All three scripts have the same order in
 *  Unicode, so that one table serves them, with Bengali sounds of its own. Urdu, and Punjabi in Arabic letters, is read by [Urdu]. */
object Latin {
    private val consonants = mapOf('क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng", 'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n", 'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", '\u0929' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m", 'य' to "y", 'र' to "r", '\u0931' to "r", 'ल' to "l", 'ळ' to "l", '\u0934' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h", '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z", '\u095C' to "d", '\u095D' to "dh", '\u095E' to "f", '\u095F' to "y")
    /** A letter with a dot below it, written as two signs. */
    private val dotted = mapOf('क' to '\u0958', 'ख' to '\u0959', 'ग' to '\u095A', 'ज' to '\u095B', 'ड' to '\u095C', 'ढ' to '\u095D', 'फ' to '\u095E', 'य' to '\u095F', 'स' to 'श', 'ल' to 'ळ', 'न' to '\u0929', 'र' to '\u0931')
    private val signs = mapOf('ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri", 'ॅ' to "e", 'ॆ' to "e", 'े' to "e", 'ै' to "ai", 'ॉ' to "o", 'ॊ' to "o", 'ो' to "o", 'ौ' to "au")
    private val vowels = mapOf('अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ऍ' to "e", 'ऎ' to "e", 'ए' to "e", 'ऐ' to "ai", 'ऑ' to "o", 'ऒ' to "o", 'ओ' to "o", 'औ' to "au")
    /** Words that everyone writes in one certain way. */
    private val known = mapOf("ਇਹ" to "eh", "ਉਹ" to "oh", "ਇਹਨਾਂ" to "ehna", "ਉਹਨਾਂ" to "ohna", "ਇਸ਼ਕ" to "ishq", "ਕਿਉਂ" to "kyun", "ਗਿਆ" to "gaya", "ਕਿਆ" to "kya", "ਕੀ" to "ki", "ਇੱਕ" to "ikk", "ਇਕ" to "ik", "ਹਾਂ" to "haan", "ਕੱਲ੍ਹ" to "kal", "ਕੱਲ" to "kal",
        "यह" to "yeh", "वह" to "woh", "वो" to "woh", "में" to "mein", "इश्क" to "ishq", "इश्क़" to "ishq", "क्यूँ" to "kyun", "क्यूं" to "kyun", "मुहब्बत" to "mohabbat", "हाँ" to "haan", "हां" to "haan",
        "ਤੁਸੀਂ" to "tussi", "ਤੁਸੀ" to "tussi", "ਅਸੀਂ" to "assi", "ਅਸੀ" to "assi", "ਸੋਹਣਿਆ" to "sohneya", "ਹੋਇਆ" to "hoya", "ਚਾਹੁੰਦਾ" to "chahunda", "ਚਾਹੁੰਦੀ" to "chahundi", "ਪੰਜਾਬ" to "punjab", "ਪੰਜਾਬੀ" to "punjabi", "ਵਰਗਾ" to "warga", "ਵਰਗੀ" to "wargi", "ਵਰਗੇ" to "warge", "हम" to "hum", "हमें" to "humein", "हमको" to "humko", "हमने" to "humne", "ख़्वाब" to "khwab", "ख्वाब" to "khwab", "ख़्वाबों" to "khwabon", "ख्वाबों" to "khwabon", "आसमान" to "aasman", "आसमां" to "aasman", "आसमाँ" to "aasman", "जिंदगी" to "zindagi", "जिन्दगी" to "zindagi", "जिंदा" to "zinda", "वहाँ" to "wahan", "वहां" to "wahan", "वहीं" to "wahin", "वही" to "wahi", "इंतज़ार" to "intezaar", "इंतजार" to "intezaar", "इन्तज़ार" to "intezaar", "वफ़ा" to "wafa", "वफा" to "wafa", "बेवफ़ा" to "bewafa", "बेवफा" to "bewafa", "वक़्त" to "waqt", "वक्त" to "waqt", "आवाज़" to "awaaz", "आवाज" to "awaaz", "कुछ" to "kuch", "मेहरबान" to "meherbaan", "इबादत" to "ibaadat", "नजर" to "nazar", "जरा" to "zara", "जमीन" to "zameen", "जमाना" to "zamana", "जमाने" to "zamane", "मंजिल" to "manzil", "हजार" to "hazaar", "हजारों" to "hazaaron", "रोज" to "roz", "चीज" to "cheez", "गम" to "gham", "सफर" to "safar", "सिर्फ" to "sirf", "मैंने" to "maine", "आ" to "aa", "ਆ" to "aa", "ਰਿਹਾ" to "reha", "तूफान" to "toofan", "बाजार" to "bazaar", "गजल" to "ghazal", "जुल्फ" to "zulf", "जुल्फें" to "zulfein", "इजहार" to "izhaar", "फिजा" to "fiza", "खुदा" to "khuda", "दुआएँ" to "duaayein", "मुहब्बतें" to "mohabbatein").mapKeys { (k, _) -> plain(k) }
    /** Bengali words whose sound the letters alone do not give: a silent ব or ম, জ্ঞ, and a final sound that stays.
     *  Kept apart from [known], as the same letters are another word in Hindi: দিল is "dilo", दिल is "dil". */
    private val knownBengali = mapOf("হ্যাঁ" to "hya", "দুঃখ" to "dukkho", "স্বপ্ন" to "shopno", "স্বাধীন" to "shadhin", "স্বামী" to "shami", "স্বর্গ" to "shorgo", "স্বাদ" to "shad", "স্বভাব" to "shobhab", "বিশ্ব" to "bishsho", "বিশ্বাস" to "bishshash", "নিঃশ্বাস" to "nishshash", "শ্বাস" to "shash", "আশ্বাস" to "ashshash", "আত্মা" to "atta", "পদ্ম" to "poddo", "স্মৃতি" to "sriti", "স্মরণ" to "shoron", "বিস্ময়" to "bishmoy", "জ্ঞান" to "gyan", "বিজ্ঞান" to "biggan", "অজ্ঞান" to "oggan", "অজ্ঞ" to "oggo", "বিজ্ঞ" to "biggo", "চিহ্ন" to "chinho", "ব্রহ্ম" to "brommo", "যাওয়া" to "jawa", "খাওয়া" to "khawa", "দেওয়া" to "dewa", "নেওয়া" to "newa", "হওয়া" to "howa", "পাওয়া" to "pawa", "চাওয়া" to "chawa", "গাওয়া" to "gawa", "চাঁদ" to "chand", "ফাঁদ" to "fad", "আসবে" to "ashbe", "আসছি" to "ashchhi", "আসছে" to "ashchhe", "হাসবে" to "hashbe", "হাসছি" to "hashchhi", "বসবে" to "boshbe", "বড়" to "boro", "ছোট" to "chhoto", "গাঢ়" to "garho", "লক্ষ্য" to "lokkho", "লক্ষ" to "lokkho", "দ্বন্দ্ব" to "dondho", "অদ্বিতীয়" to "odditiyo", "ছিল" to "chhilo", "গেল" to "gelo", "হল" to "holo", "এল" to "elo", "দিল" to "dilo", "নিল" to "nilo", "পেল" to "pelo", "মৌন" to "mouno", "যৌন" to "jouno", "কত" to "koto", "যত" to "joto", "তত" to "toto", "মত" to "moto", "শত" to "shoto", "গত" to "goto", "পিছনে" to "pichhone", "পেছনে" to "pechhone", "কেন" to "keno", "যেন" to "jeno", "সেই" to "sei", "ফরিদপুর" to "faridpur", "সিংহ" to "shingho", "পুরনো" to "purono").mapKeys { (k, _) -> plain(k) }

    private fun punjabi(c: Char) = c in '\u0A05'..'\u0A39' || c in '\u0A59'..'\u0A5E'
    private fun bengali(c: Char) = c in '\u0981'..'\u0982' || c in '\u0985'..'\u09B9' || c in '\u09CE'..'\u09DF'
    private fun indic(s: String) = s.any { it in '\u0904'..'\u0939' || it in '\u0958'..'\u095F' || punjabi(it) || bengali(it) }
    /** Arabic letters alone say little: Arabic and Persian stay as they are. Ask for the whole song, as one short line can lack the signs of Urdu. */
    fun reads(s: String) = indic(s) || Urdu.letters(s) && Urdu.reads(sequenceOf(s))
    fun reads(l: Lyrics) = l.lines.any { indic(it.text) } || l.lines.any { Urdu.letters(it.text) } && Urdu.reads(l.lines.asSequence().map { it.text })
    /** The name of the script in its own letters. */
    fun own(l: Lyrics) = if (l.lines.any { x -> x.text.any(::punjabi) }) "ਪੰਜਾਬੀ" else if (l.lines.any { x -> x.text.any(::bengali) }) "বাংলা" else if (l.lines.any { indic(it.text) }) "हिन्दी" else Urdu.own(l.lines.asSequence().map { it.text })
    /** What the Latin letters are called for this song: Banglish for Bengali, Hinglish for the rest. */
    fun romanName(l: Lyrics) = if (l.lines.any { x -> x.text.any(::bengali) }) "Banglish" else "Hinglish"
    private fun plain(s: String) = one(s).joinToString("") { it.c.toString() }

    /** One sign in the common table, and how far the text had come after it. */
    internal class Sign(val c: Char, val from: Int, var to: Int)
    private const val TWICE = '\u0001'; private const val KHANDA = '\u0002'; private const val NASAL = 'ं'; private const val STOP = '्'
    // Bengali sits 0x80 before Hindi in Unicode and Punjabi 0x100 after it, letter for letter. Two Bengali signs are
    // not in the common table: ং is the ঙ sound, and ৎ is a ত with no sound after it.
    private fun one(s: String): List<Sign> { val l = ArrayList<Sign>(); s.forEachIndexed { i, x -> val c = when (x) { '\u0A71' -> TWICE; '\u0A70', '\u0A02', '\u0A01', 'ँ', '\u0981' -> NASAL; '\u0982' -> 'ङ'; '\u09CE' -> KHANDA; in '\u0983'..'\u09CD' -> x - 0x80; in '\u09DC'..'\u09DF' -> x - 0x80; in '\u0A03'..'\u0A6F' -> x - 0x100; else -> x }
        if (c == '़') { val last = l.lastOrNull(); val d = last?.let { dotted[it.c] }; if (d != null) l[l.lastIndex] = Sign(d, last.from, i + 1) else last?.to = i + 1 } else l += Sign(c, i, i + 1) }; return l }
    private fun part(c: Char) = c in consonants || c in signs || c in vowels || c == TWICE || c == KHANDA || c == NASAL || c == STOP || c == 'ः' || c == '\u0A75' || c == 'ऽ' || c == '\u0957'

    /** A sound: a consonant with its vowel, or a vowel alone. */
    private class Beat(val c: Char?, var v: String, val from: Int) { var to = from; var twice = false; var nasal = false; var bound = false; val open get() = v == SILENT; var gone = false }
    private const val SILENT = "·"

    /** The text in Latin letters, and for every place in [s] the place in the result: the light that runs through a line needs it. */
    fun trace(s: String): Pair<String, IntArray> { val l = one(s); val o = StringBuilder(); val at = IntArray(s.length + 1); var i = 0; val urdu = if (Urdu.letters(s)) Urdu.pieces(s) else emptyList(); var u = 0
        fun mark(from: Int, to: Int, start: Int) { for (k in from + 1..to) at[k] = start + (o.length - start) * (k - from) / (to - from) }
        while (i < l.size) { val c = l[i].c
            if (u < urdu.size && l[i].from >= urdu[u].from) { val x = urdu[u++]; val b = o.length; o.append(x.text); mark(x.from, x.to, b); while (i < l.size && l[i].from < x.to) i++; continue }
            if (!part(c)) { val b = o.length; when (c) { '।', '॥' -> o.append('.'); in '०'..'९' -> o.append('0' + (c - '०')); in '০'..'৯' -> o.append('0' + (c - '০')); in '۰'..'۹' -> o.append('0' + (c - '۰')); in '٠'..'٩' -> o.append('0' + (c - '٠')); '۔' -> o.append('.'); '،' -> o.append(','); '؟' -> o.append('?'); '؛' -> o.append(';'); '٪' -> o.append('%'); in '\u064B'..'\u065F', 'ـ', in '\u200E'..'\u200F', in '\u202A'..'\u202E', in '\u2066'..'\u2069' -> {}; 'ॐ' -> o.append("Om"); '\u200C', '\u200D' -> {}; else -> o.append(if (c == s[l[i].from]) c else s[l[i].from]) }; mark(l[i].from, l[i].to, b); i++; continue }
            var j = i; while (j < l.size && (part(l[j].c) || (l[j].c == '\u200C' || l[j].c == '\u200D') && j + 1 < l.size && part(l[j + 1].c))) j++
            // A line can contain both scripts. Apply nasal and vowel rules to each word separately.
            val word = l.subList(i, j)
            val gurmukhi = word.any { punjabi(s[it.from]) }
            val bengali = word.any { bengali(s[it.from]) }
            val b = o.length; val w = (if (bengali) knownBengali else known)[word.joinToString("") { it.c.toString() }]
            if (w != null) { o.append(w); mark(word.first().from, word.last().to, b) } else for (x in beats(word, gurmukhi, bengali)) { val y = o.length; o.append(x.second); mark(x.first.from, x.first.to, y) }
            i = j }
        for (k in 1..s.length) if (at[k] < at[k - 1]) at[k] = at[k - 1]
        for (k in o.indices) if (o[k].isLetter()) { o[k] = o[k].uppercaseChar(); break }
        return o.toString() to at }

    /** A word given in the signs of Hindi, sound by sound, for [Urdu]. */
    internal class Sound(val from: Int, val to: Int, val text: String)
    internal fun sound(word: List<Sign>) = beats(word, false).map { Sound(it.first.from, it.first.to, it.second) }

    private fun beats(word: List<Sign>, gurmukhi: Boolean, bengali: Boolean = false): List<Pair<Beat, String>> { val l = ArrayList<Beat>(); var twice = false
        for (s in word) { val last = l.lastOrNull(); when (val c = s.c) {
            in consonants -> l += Beat(c, SILENT, s.from).also { it.twice = twice; twice = false }
            in vowels -> l += Beat(null, vowels.getValue(c), s.from)
            in signs -> if (last != null) last.v = signs.getValue(c) else l += Beat(null, signs.getValue(c), s.from)
            KHANDA -> l += Beat('त', "", s.from).also { it.bound = true }
            STOP -> last?.let { it.v = ""; it.bound = true }; NASAL -> last?.nasal = true; TWICE -> twice = true; 'ः' -> {}; else -> {} }
            l.lastOrNull()?.to = s.to }
        // The short vowel that is written nowhere: silent at the end, and between two sounds that lean on each other.
        // In Bengali it is an "o", and the last letter of a joined pair keeps it: "koshto", "bondho", "montro".
        // A final হ keeps it too: "sneho", "moho", "deho".
        val e = l.lastIndex; for (i in e downTo 0) { val x = l[i]; if (!x.open) continue; val n = l.getOrNull(i + 1); val p = l.getOrNull(i - 1)
            if (i == e) x.gone = !x.nasal && i > 0 && !(p!!.bound && x.c != null && (bengali || x.c in "रयव")) && !(bengali && x.c == 'ह')
            else if (n!!.c != null && !x.nasal && !n.twice && !n.bound && i > 0 && !(n.open && n.gone) && !(p!!.nasal && x.c != 'म') && !p.bound && !(p.open && p.gone)) { x.gone = true; x.twice = false } }
        // "kahna" is said and written "kehna". Bengali keeps its "o": "shohoj", "moha".
        if (!bengali) for (i in 1..e) { val x = l[i]; val p = l[i - 1]; if (x.c == 'ह' && p.open && !p.gone && !p.nasal && p.c != null && (x.v == "i" || x.open)) { p.v = "e"; if (x.v == "i") x.v = "" } }
        var first = true; return l.mapIndexed { i, x -> val n = l.getOrNull(i + 1); val p = l.getOrNull(i - 1); val o = StringBuilder()
            if (x.c != null) { val c = when {
                // Bengali sounds of its own. য is a "j", য় a "y", ড় an "r" and ফ an "f"; স is "sh" until it joins
                // the next letter, when it is "s" ("skul", "stri"). ক্ষ is "kkh" in a word and "kh" at its start.
                // A joined য doubles the letter before it ("shotto", "onno", "moddhe"), is a "j" after র
                // ("shurjo") and a "y" in the first pair of a word ("byatha").
                bengali && x.c == '\u095C' -> "r"; bengali && x.c == '\u095D' -> "rh"; bengali && x.c == '\u095F' -> "y"
                bengali && x.c == 'य' && p?.bound == true -> if (p.c == 'र') "j" else if (i == 1) "y" else consonants.getValue(p.c!!)
                bengali && x.c == 'य' -> "j"; bengali && x.c == 'फ' -> "f"
                bengali && x.c == 'स' -> if (x.bound && n?.c != 'व') "s" else "sh"
                bengali && x.c == 'क' && x.bound && n?.c == 'ष' && i == 0 -> "kh"
                bengali && x.c == 'ष' && p?.bound == true && p.c == 'क' -> if (i == 1) "" else "kh"
                bengali && x.c == 'ञ' && x.bound -> "n"
                bengali && x.bound && n?.c == 'य' && i > 0 -> consonants.getValue(x.c).removeSuffix("h")
                x.c == 'व' && x.v == "aa" -> "w"; x.c == 'ञ' && p?.bound == true && p.c == 'ज' -> "y"
                x.c == 'ह' && p?.bound == true && p.c == '\u095C' -> "h"; else -> consonants.getValue(x.c) }
                if (x.twice && c.length == 1) o.append(c); o.append(if (x.c == 'ज' && x.bound && n?.c == 'ञ' && !bengali) "g" else c) }
            var v = if (x.gone) "" else if (x.open) (if (bengali) "o" else "a") else x.v
            // Bengali vowels as they are typed: অ is "o", আ and া are "a", ঐ and ৈ are "oi", ঔ and ৌ are "ou".
            if (bengali) v = when (v) { "a" -> "o"; "aa" -> "a"; "ee" -> "i"; "oo" -> "u"; "ai" -> "oi"; "au" -> "ou"; else -> v }
            val shut = n?.c != null && i + 1 == e && (n.gone || n.v == ""); val long = first && n != null || shut
            // "Yaadein", as it is written nearly always.
            if (x.nasal && n == null && v == "e" && !gurmukhi && !bengali) v = "ei"
            // "Pyaar", not "piaar".
            if (x.c != null && v == "i" && i == 0 && n?.c == null && n?.v == "aa" && l.getOrNull(i + 2)?.c != null) v = "y"
            else if (v == "aa" && !long && !(first && x.nasal)) v = "a" else if (v == "ee" && (!long || n?.c == null && n != null)) v = "i" else if (v == "oo" && (!long && !(x.nasal && !gurmukhi) || n?.c == null && n != null || x.nasal && gurmukhi && n == null)) v = "u"
            if (!bengali && x.c == null && p != null && (v.startsWith("a") && (p.v == "i" || p.v == "ee") || v == "e" && (p.open || p.v in listOf("i", "ee", "aa", "o"))) && !(p.v == "i" && i == 1 && p.c != null && n?.c != null && x.v == "aa")) o.append('y')
            o.append(v); if (v.isNotEmpty() && v != "y") first = false
            // A Bengali ঁ only colours its vowel ("kade", "bashi"); ং was read as ঙ already.
            if (x.nasal && !bengali && !(gurmukhi && n == null && x.v == "oo")) o.append(if (n?.c != null && consonants.getValue(n.c)[0] in "pbm") "m" else "n")
            x to o.toString() } }

    fun of(s: String) = trace(s).first
    /** The same lyrics in Latin letters; every word keeps its time. */
    fun of(l: Lyrics) = if (reads(l)) l.copy(lines = l.lines.map(::of)) else l
    fun of(l: Line): Line { if (!indic(l.text) && !Urdu.letters(l.text)) return l; if (l.words.isEmpty()) return l.copy(text = of(l.text)); val (t, at) = trace(l.words.joinToString("") { it.text }); var n = 0; return l.copy(text = t.trim(), words = l.words.map { w -> val a = at[n]; n += w.text.length; w.copy(text = t.substring(a, at[n])) }) }
}
