package app.bbmplay.data

import java.util.concurrent.ConcurrentHashMap

/** The languages songs are told apart by. */
enum class Tongue(val code: String, val label: String) {
    Hindi("hi", word("Hindi")), Punjabi("pa", word("Punjabi")), English("en", word("English")), Bhojpuri("bho", word("Bhojpuri")), Haryanvi("bgc", word("Haryanvi")), Urdu("ur", word("Urdu")), Bengali("bn", word("Bengali")), Marathi("mr", word("Marathi")),
    Gujarati("gu", word("Gujarati")), Tamil("ta", word("Tamil")), Telugu("te", word("Telugu")), Kannada("kn", word("Kannada")), Malayalam("ml", word("Malayalam")), Odia("or", word("Odia")), Assamese("as", word("Assamese")), Rajasthani("raj", word("Rajasthani")), Nepali("ne", word("Nepali")),
    Korean("ko", word("Korean")), Japanese("ja", word("Japanese")), Spanish("es", word("Spanish"));
    companion object { private val by = entries.associateBy { it.code }; fun of(code: String?) = by[code] }
}
/** Where the language of a song is known from. What is only [likely] can be wrong, and the app says so. */
enum class Hint(val words: String, val likely: Boolean) {
    You(word("Set by you"), false), Title(word("From the title"), false), Lyrics(word("From the lyrics"), false),
    Sounds(word("Read from the title, may be wrong"), true), Singer(word("From the singer, may be wrong"), true), Words(word("Read from the lyrics, may be wrong"), true)
}
data class Clue(val tongue: Tongue, val from: Hint)

/**
 * YouTube Music doesn't say what language a song is in. It is worked out on this device from what is there: what the user said,
 * a language named in the title or the album, the letters it is written in, the lyrics once they were shown, and singers who
 * sing in one language nearly always. Where nothing tells, the answer is null and never a guess.
 */
object Tongues {
    /** The name under which the language of all songs of one singer is kept. */
    fun singer(name: String) = "a:" + name.trim().lowercase()

    fun of(t: Track, d: LibraryData): Clue? {
        if (t.live) return null
        Tongue.of(d.tongues[t.id])?.let { return Clue(it, Hint.You) }
        if (d.tongues.isNotEmpty()) t.artists.firstNotNullOfOrNull { a -> Tongue.of(d.tongues[singer(a.name)]) }?.let { return Clue(it, Hint.You) }
        val own = read(t)
        if (own != null && !own.from.likely) return own
        // "hi" was plain to see, "hi?" is likely.
        d.sung[t.id]?.let { s -> Tongue.of(s.removeSuffix("?"))?.let { return Clue(it, if (s.endsWith("?")) Hint.Words else Hint.Lyrics) } }
        return own
    }

    /** Whether a song may be suggested to someone who chose [chosen]. What isn't known stays; [also] is the language of the song a station grows from. */
    fun fits(t: Track, d: LibraryData, chosen: Set<Tongue>, also: Tongue? = null): Boolean {
        if (chosen.isEmpty()) return true
        val x = of(t, d)?.tongue ?: return true
        return fits(x, chosen) || x == also
    }
    /** Hindi and Urdu are one language when sung. */
    private fun fits(x: Tongue, chosen: Set<Tongue>) = x in chosen || x == Tongue.Urdu && Tongue.Hindi in chosen || x == Tongue.Hindi && Tongue.Urdu in chosen
    fun chosen(s: Settings): Set<Tongue> = s.tongues.mapNotNullTo(LinkedHashSet()) { Tongue.of(it) }
    /** A row of suggestions without what is known to be in other languages: songs, and lists that name their language. */
    fun sift(s: Shelf, d: LibraryData, chosen: Set<Tongue>): Shelf {
        if (chosen.isEmpty()) return s
        val l = s.entries.filter { e -> when (e) { is Song -> fits(e.track, d, chosen); is Tile -> e.card.kind == Kind.Artist || label(e.card.title, true)?.let { fits(it.tongue, chosen) } != false } }
        return if (l.size == s.entries.size) s else s.copy(entries = l)
    }

    // ---- what the names say
    private val none = Any(); private val kept = ConcurrentHashMap<String, Any>()
    private fun read(t: Track): Clue? {
        val key = t.id + "\n" + t.title + "\n" + t.artist + "\n" + t.album?.name.orEmpty()
        kept[key]?.let { return it as? Clue }
        val c = names(t); if (kept.size > 20_000) kept.clear(); kept[key] = c ?: none; return c
    }
    private fun names(t: Track): Clue? {
        val said = label(t.title) ?: t.album?.let { label(it.name) }
        if (said?.from == Hint.Title) return said
        letters(t.title)?.let { return it }
        if (said != null) return said
        val known = t.artists.mapNotNullTo(HashSet()) { singers[it.name.trim().lowercase()] }
        // Singers of different languages together say nothing.
        if (known.size == 1) return Clue(known.first(), Hint.Singer)
        if (known.size > 1) return null
        // Channels are called "T-Series Bhojpuri" or "Sony Music Tamil".
        t.artists.firstNotNullOfOrNull { a -> bare.firstOrNull { it.second.containsMatchIn(a.name) } }?.let { return Clue(it.first, Hint.Singer) }
        return if (bhojpuri.containsMatchIn(t.title)) Clue(Tongue.Bhojpuri, Hint.Sounds) else null
    }
    private fun word(s: String) = Regex("""(?<![\p{L}\p{N}])(?:$s)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val spelled = Tongue.entries.associateWith { when (it) { Tongue.Bengali -> "bengali|bangla"; Tongue.Odia -> "odia|oriya"; Tongue.Haryanvi -> "haryanvi|haryanavi"; Tongue.Spanish -> "spanish|español"; else -> it.label.lowercase() } }
    /** "(Tamil)", "[Telugu Version]", "Kesariya - Kannada", "Hindi version": the language of this recording. "Hindi Medium" is a film, "Punjabi Wedding Song" is sung in Hindi. */
    private val marked = spelled.map { (k, v) -> k to Regex("""[(\[]\s*(?:from\s+)?(?:$v)(?:\s+(?:version|ver\.?|song|film|movie|dub|dubbed|remix|lyrical|original))?\s*[)\]]|\s[-–|]\s*(?:$v)(?:\s+(?:version|song))?\s*$|(?<![\p{L}])(?:$v)\s+version(?![\p{L}])""", RegexOption.IGNORE_CASE) }
    /** Languages that songs in other languages hardly ever name. */
    private val bare = listOf(Tongue.Bhojpuri, Tongue.Haryanvi, Tongue.Tamil, Tongue.Telugu, Tongue.Kannada, Tongue.Malayalam, Tongue.Marathi, Tongue.Gujarati, Tongue.Odia, Tongue.Assamese, Tongue.Rajasthani, Tongue.Nepali).map { it to word(spelled.getValue(it)) }
    private val all = spelled.map { (k, v) -> k to word(v) }
    internal fun label(s: String, list: Boolean = false): Clue? {
        // A list called "Hindi & Punjabi hits" holds both and is left alone.
        if (list) return all.filter { it.second.containsMatchIn(s) }.singleOrNull()?.let { Clue(it.first, Hint.Title) }
        val m = marked.filter { it.second.containsMatchIn(s) }; if (m.size == 1) return Clue(m[0].first, Hint.Title); if (m.size > 1) return null
        return bare.filter { it.second.containsMatchIn(s) }.singleOrNull()?.let { Clue(it.first, Hint.Sounds) }
    }
    private val bhojpuri = word("lagelu|lageli|tohar|tohra|tohre|hamar|hamra|bhatar|balamua|kamariya|odhaniya|jawaniya|bhauji|devghar|chhathi|saiyan ji|raja ji|khatiya|lahanga|nathuniya|piywa|piyawa|gawanwa|arkestra|orkestra")

    // ---- letters
    private fun script(c: Char): Tongue? = when (c) { in '\u0A00'..'\u0A7F' -> Tongue.Punjabi; in '\u0A80'..'\u0AFF' -> Tongue.Gujarati; in '\u0B00'..'\u0B7F' -> Tongue.Odia; in '\u0B80'..'\u0BFF' -> Tongue.Tamil; in '\u0C00'..'\u0C7F' -> Tongue.Telugu
        in '\u0C80'..'\u0CFF' -> Tongue.Kannada; in '\u0D00'..'\u0D7F' -> Tongue.Malayalam; in '\uAC00'..'\uD7A3' -> Tongue.Korean; in '\u3041'..'\u3096', in '\u30A1'..'\u30FA' -> Tongue.Japanese; else -> null }
    private val urdu = "ٹڈڑںے".toSet()
    private val north = mapOf(
        Tongue.Marathi to "आहे आहेत आणि मला तुला माझ्या तुझ्या माझं तुझं माझा तुझा माझी तुझी नाही झाली झाला झालं मी तू".split(' ').toSet() - setOf("तू"),
        Tongue.Bhojpuri to "बा बानी बाड़ू बाटे हमार तोहार तोहरा हमरा तोहरे हमरे रउआ लागेलू लागेला भइल गइल कइले भतार बलमुआ भोजपुरी".split(' ').toSet(),
        Tongue.Nepali to "छ छन् मेरो तिमी तिम्रो हाम्रो गर्छु भन्ने मलाई तिमीलाई".split(' ').toSet(),
        Tongue.Hindi to "है हैं में मैं मुझे तुझे नहीं क्या और से हो तू तेरे मेरे तेरा मेरा तेरी मेरी का की के को हम तुम ये वो ना".split(' ').toSet())
    private val split = Regex("""[^\p{L}\p{M}']+""")
    /** The writing of [s] when most of it is in one that belongs to few languages. */
    private fun letters(s: String): Clue? {
        val n = HashMap<Tongue, Int>(); var deva = 0; var bang = 0; var arab = 0; var axom = false; var ur = false
        for (c in s) { val k = script(c); if (k != null) n.merge(k, 1, Int::plus) else when (c) { in '\u0900'..'\u097F' -> deva++; in '\u0980'..'\u09FF' -> { bang++; if (c == 'ৰ' || c == 'ৱ') axom = true }; in '\u0600'..'\u06FF' -> { arab++; if (c in urdu) ur = true } } }
        val best = n.maxByOrNull { it.value }; val top = maxOf(best?.value ?: 0, deva, bang, arab); if (top < 2) return null
        return when (top) {
            best?.value -> Clue(best.key, Hint.Title)
            bang -> Clue(if (axom) Tongue.Assamese else Tongue.Bengali, if (axom) Hint.Title else Hint.Sounds)
            arab -> if (ur) Clue(Tongue.Urdu, Hint.Sounds) else null
            // Hindi, Marathi, Bhojpuri and Nepali share their letters; small words tell them apart.
            else -> devanagari(s, 1)?.let { Clue(it, Hint.Sounds) }
        }
    }
    private fun devanagari(s: String, least: Int): Tongue? {
        val w = split.split(s); val n = north.mapValues { (_, set) -> w.count { it in set } }
        val other = n.filterKeys { it != Tongue.Hindi }.maxBy { it.value }
        return if (other.value >= least && other.value * 3 >= n.getValue(Tongue.Hindi)) other.key else if (n.getValue(Tongue.Hindi) >= least) Tongue.Hindi else null
    }

    // ---- the lyrics
    private val small = mapOf(
        Tongue.English to "the you and i'm my me it of in is that your for with we don't i this are be what when all",
        Tongue.Hindi to "hai hain mein main mujhe tujhe kya nahi nahin hum tum koi yeh ye woh wo aur bhi kaise jaise mere tere meri raha rahi dil se ko ki ke hoon",
        Tongue.Punjabi to "da di de nu nu mainu menu tenu tainu ve vich sanu kude jatt naal haan kinna ohde mera tera ae nahio nahiyo hoya kyon ohnu jatti gallan",
        Tongue.Bhojpuri to "ba baani bani hamar tohar tohra hamra lagelu lagela rauwa kaile bhail gail hamke tohke tohse",
        Tongue.Spanish to "que el la los las de por una con mi te tu yo se es en no lo me un").mapValues { it.value.split(' ').toSet() }
    /** The language of lyrics as they are kept in [LibraryData.sung], or null when they don't tell. */
    fun sung(l: Lyrics): String? {
        val s = l.lines.joinToString("\n") { it.text }.take(6000)
        letters(s)?.let { c -> return if (c.from == Hint.Title) c.tongue.code else if (c.tongue == Tongue.Bengali) c.tongue.code else if (c.tongue == Tongue.Urdu) c.tongue.code + "?" else devanagari(s, 3)?.code }
        val w = split.split(s.lowercase().replace('’', '\'')).filter { it.isNotEmpty() }; if (w.size < 30) return null
        val n = small.mapValues { (_, set) -> w.count { it in set } }.entries.sortedByDescending { it.value }
        return if (n[0].value >= 10 && n[0].value * 100 >= w.size * 12 && n[0].value * 2 >= n[1].value * 3) n[0].key.code + "?" else null
    }

    // ---- singers who are at home in one language
    private val singers: Map<String, Tongue> = buildMap {
        fun put(t: Tongue, names: String) = names.split(',').forEach { put(it.trim().lowercase(), t) }
        put(Tongue.Bhojpuri, "Pawan Singh, Khesari Lal Yadav, Shilpi Raj, Arvind Akela Kallu, Arvind Akela Kallu Ji, Pramod Premi Yadav, Ritesh Pandey, Neelkamal Singh, Samar Singh, Antra Singh Priyanka, Dinesh Lal Yadav, Dinesh Lal Yadav Nirahua, Gunjan Singh, Ankush Raja, Tuntun Yadav, Akshara Singh, Rakesh Mishra, Indu Sonali, Bharat Sharma Vyas, Shivani Singh, Golu Gold, Vijay Chauhan, Khushbu Tiwari KT, Srishti Bharti, Anupma Yadav, Chandan Chanchal, Awadhesh Premi Yadav, Ankush Raja, Karishma Kakkar, Lado Madheshiya, Dhananjay Dhadkan")
        put(Tongue.Haryanvi, "Masoom Sharma, Sapna Choudhary, Gulzaar Chhaniwala, Renuka Panwar, Raju Punjabi, Ajay Hooda, Sumit Goswami, Amit Saini Rohtakiya, KD Desi Rock, Ndee Kundu, Khasa Aala Chahar, Diler Kharkiya, Diler Singh Kharkiya, Dhanda Nyoliwala, Vishvajeet Choudhary, Pranjal Dahiya, Ruchika Jangid, Sandeep Surila, Manisha Sharma, Ashu Twinkle")
        put(Tongue.Tamil, "Hiphop Tamizha, Santhosh Narayanan, G. V. Prakash Kumar, G.V. Prakash Kumar, D. Imman, Gana Bala, Sean Roldan, Vijay Antony, Yuvan Shankar Raja, Arivu, Leon James, T. M. Soundararajan, Sirkazhi Govindarajan, Ghibran, Sam C.S.")
        put(Tongue.Telugu, "Thaman S, Mangli, Ram Miriyala, Rahul Sipligunj, Anurag Kulkarni, Ghantasala, Mickey J. Meyer, Chowrasta, Bheems Ceciroleo, Sai Vignesh")
        put(Tongue.Kannada, "Arjun Janya, Chandan Shetty, Raghu Dixit, Ravi Basrur, All OK, V. Harikrishna"); put(Tongue.Malayalam, "Sushin Shyam, Shaan Rahman, Jakes Bejoy, Vidhu Prathap, Vineeth Sreenivasan, Rex Vijayan, Bijibal, Gopi Sundar, Dabzee, M. G. Sreekumar")
        put(Tongue.Marathi, "Anand Shinde, Adarsh Shinde, Swapnil Bandodkar, Vaishali Samant, Milind Shinde, Prahlad Shinde, Avadhoot Gupte"); put(Tongue.Gujarati, "Kinjal Dave, Geeta Rabari, Aditya Gadhvi, Kirtidan Gadhvi, Jignesh Barot, Jignesh Kaviraj, Kajal Maheriya, Vikram Thakor, Rakesh Barot")
        put(Tongue.Bengali, "Anupam Roy, Nachiketa Chakraborty, Rupam Islam, Fossils, Anjan Dutt, Imran Mahmudul, Habib Wahid, Tahsan, Lopamudra Mitra, Hemanta Mukherjee, Chandrabindoo"); put(Tongue.Assamese, "Neel Akash"); put(Tongue.Odia, "Human Sagar, Ira Mohanty, Tapu Mishra"); put(Tongue.Nepali, "Narayan Gopal, Sajjan Raj Vaidya, Sushant KC, Nepathya, The Elements Nepal")
        put(Tongue.Punjabi, "Diljit Dosanjh, Sidhu Moose Wala, Sidhu Moosewala, AP Dhillon, Karan Aujla, Shubh, Ammy Virk, Gurdas Maan, Babbu Maan, Amrinder Gill, Satinder Sartaaj, Jasmine Sandlas, Nimrat Khaira, Sunanda Sharma, Kulwinder Billa, Parmish Verma, Mankirt Aulakh, Garry Sandhu, Ranjit Bawa, Sharry Mann, Sharry Maan, Prem Dhillon, Arjan Dhillon, Tarsem Jassar, Cheema Y, Gurinder Gill, Gippy Grewal, Jordan Sandhu, Kaka, Himmat Sandhu, Navaan Sandhu, Surjit Bindrakhia, Kuldeep Manak, Amar Singh Chamkila, Chani Nattan, Harnoor, Jass Manak, Karan Randhawa, R Nait, Wazir Patar, Nirvair Pannu, Khan Bhaini, Baani Sandhu, Jassa Dhillon, Sukha, Hans Raj Hans, Malkit Singh, Sukshinder Shinda, Dr Zeus, Korala Maan, Varinder Brar, Ninja, Maninder Buttar, Miss Pooja, Kaur B, Happy Raikoti, Jaz Dhami")
        put(Tongue.Hindi, "Arijit Singh, Kishore Kumar, Lata Mangeshkar, Mohammed Rafi, Mohd. Rafi, Mukesh, Asha Bhosle, Kumar Sanu, Udit Narayan, Alka Yagnik, Jubin Nautiyal, Neha Kakkar, Atif Aslam, KK, Mohit Chauhan, Pritam, Vishal-Shekhar, Darshan Raval, Anuv Jain, Badshah, Tulsi Kumar, Himesh Reshammiya, Jagjit Singh, Anu Malik, Sachin-Jigar, Amit Trivedi, Vishal Mishra, Ankit Tiwari, Palak Muchhal, DIVINE, KR\$NA, Raftaar, Seedhe Maut, MC STAN, King, MITRAZ, Aditya Rikhari, Faheem Abdullah, Tanishk Bagchi, R. D. Burman, R.D. Burman, Jatin-Lalit, Nadeem-Shravan, Lucky Ali, The Local Train, Yo Yo Honey Singh, Abhijeet, Abhijeet Bhattacharya, Hariharan, Kavita Krishnamurthy, Emiway Bantai, Dhvani Bhanushali, Stebin Ben, Zaeden")
        put(Tongue.English, "Taylor Swift, Ed Sheeran, The Weeknd, Drake, Justin Bieber, Ariana Grande, Billie Eilish, Dua Lipa, Coldplay, Imagine Dragons, Maroon 5, Adele, Bruno Mars, Eminem, Post Malone, Lana Del Rey, Harry Styles, Olivia Rodrigo, Sabrina Carpenter, Kendrick Lamar, Travis Scott, Kanye West, Rihanna, Beyoncé, Katy Perry, Selena Gomez, Charlie Puth, Shawn Mendes, One Direction, The Beatles, Queen, Michael Jackson, Linkin Park, Arctic Monkeys, OneRepublic, The Chainsmokers, Sia, Lady Gaga, SZA, Sam Smith, John Legend, Halsey, Metallica, Nirvana, Radiohead, Pink Floyd, Fleetwood Mac, ABBA, Hozier, Doja Cat, Miley Cyrus, Ellie Goulding, Twenty One Pilots, The Neighbourhood, Cigarettes After Sex, Benson Boone, Teddy Swims")
        put(Tongue.Korean, "BTS, BLACKPINK, TWICE, EXO, Stray Kids, SEVENTEEN, NewJeans, IVE, aespa, LE SSERAFIM, ITZY, Red Velvet, IU, ENHYPEN, TOMORROW X TOGETHER"); put(Tongue.Japanese, "YOASOBI, Kenshi Yonezu, Ado, RADWIMPS, Official HIGE DANdism, LiSA, Fujii Kaze, King Gnu")
        put(Tongue.Spanish, "Bad Bunny, KAROL G, Peso Pluma, Feid, Rauw Alejandro, Maluma, Ozuna, J Balvin, Daddy Yankee, Luis Fonsi, Rosalía, Aventura, Romeo Santos, Maná")
    }
}
