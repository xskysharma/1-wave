package app.bbmplay

import app.bbmplay.data.*
import org.junit.Assert.*
import org.junit.Test

/** What tells the language of a song, and what doesn't. */
class TonguesTest {
    private fun t(title: String, by: String = "Somebody", album: String? = null, id: String = title) = Track(id, title, by.split(" & ").map { Ref(it) }, album?.let { Ref(it) })
    private fun of(x: Track, d: LibraryData = LibraryData()) = Tongues.of(x, d)?.let { it.tongue to it.from }
    private fun words(s: String) = Lyrics(s.lines().map { Line(0, 0, it) }, false, false, "test")

    @Test fun titles() {
        for ((s, x) in listOf("Srivalli (Tamil)" to Tongue.Tamil, "Srivalli [Telugu Version]" to Tongue.Telugu, "Kesariya - Kannada" to Tongue.Kannada, "Ranjha Hindi Version" to Tongue.Hindi, "ਚੰਨ ਵੇ" to Tongue.Punjabi, "நான் பிழை" to Tongue.Tamil, "봄날" to Tongue.Korean)) assertEquals(s, x to Hint.Title, of(t(s)))
        assertEquals(Tongue.Tamil, of(t("Arabic Kuthu", album = "Beast (Tamil)"))?.first)
        assertEquals(Tongue.Bhojpuri to Hint.Sounds, of(t("Lagelu Jahar"))); assertEquals(Tongue.Bhojpuri to Hint.Sounds, of(t("हमार जान तोहार")))
        assertEquals(Tongue.Hindi to Hint.Sounds, of(t("तेरे बिना जीना"))); assertEquals(Tongue.Marathi, of(t("तू माझी आहे"))?.first)
        // Named, but not sung in.
        for (s in listOf("Suit Suit (From \"Hindi Medium\")", "Punjabi Wedding Song", "English Vinglish", "Excuses", "Nenjukkule", "Spanish Eyes")) assertNull(s, of(t(s)))
    }
    @Test fun singers() {
        assertEquals(Tongue.Bhojpuri to Hint.Singer, of(t("Coca Cola", "Khesari Lal Yadav & Shilpi Raj"))); assertEquals(Tongue.Tamil, of(t("X", "T-Series Tamil"))?.first)
        assertNull("they sing together in one of two", of(t("X", "Arijit Singh & Diljit Dosanjh"))); assertEquals("the title counts more", Tongue.Bengali, of(t("Tumi (Bengali)", "Arijit Singh"))?.first)
    }
    @Test fun whatTheUserSaysCounts() { val x = t("Excuses", "AP Dhillon", id = "e")
        assertEquals(Tongue.Hindi to Hint.You, of(x, LibraryData(tongues = mapOf("e" to "hi")))); assertEquals(Tongue.English to Hint.You, of(x, LibraryData(tongues = mapOf(Tongues.singer("AP Dhillon") to "en"))))
        assertEquals("lyrics count more than the singer", Tongue.English to Hint.Words, of(x, LibraryData(sung = mapOf("e" to "en?")))) }
    @Test fun lyrics() {
        assertEquals("ta", Tongues.sung(words("நான் பிழை நீ மழலை\nஎனக்குள் நீ இருந்தால்"))); assertEquals("hi", Tongues.sung(words("तू है तो मैं हूँ\nतेरे बिना नहीं जीना")))
        assertEquals("en?", Tongues.sung(words("I know that you are the one for me\nand when we are in the dark I will be with you\nit is all that I want, my love, you and me\nthis is what we are")))
        assertEquals("hi?", Tongues.sung(words("tum hi ho ab tum hi ho zindagi ab tum hi ho\nchain bhi mera dard bhi meri aashiqui ab tum hi ho\ntere liye hi jiya main khud ko jo yoon de diya hai\nteri wafa ne mujhko sambhala saare ghamon ko dil se nikala")))
        assertEquals("pa?", Tongues.sung(words("mainu lagda ae tu vi mere naal ve\nsohneya ve dil da ae haal ve\ntenu ki pata ae sanu ki hoya ve\nraat nu jatti da dil roya ve\nmainu das ve tenu kinna chahunda")))
        assertNull(Tongues.sung(words("la la la")))
    }
    @Test fun suggestions() { val d = LibraryData(); val c = setOf(Tongue.Hindi)
        assertTrue(Tongues.fits(t("X", "Pawan Singh"), d, emptySet())); assertFalse(Tongues.fits(t("X", "Pawan Singh"), d, c)); assertTrue(Tongues.fits(t("X"), d, c)); assertTrue(Tongues.fits(t("X", "Pawan Singh"), d, c, Tongue.Bhojpuri))
        fun list(s: String) = Tile(Card(Kind.Playlist, s, s))
        val s = Shelf("Mixes", listOf(list("Bhojpuri Hits"), list("Hindi & Tamil Hits"), list("Chill"), list("Hindi Romance"), Song(t("X", "Mangli"))))
        assertEquals(listOf("Hindi & Tamil Hits", "Chill", "Hindi Romance"), Tongues.sift(s, d, c).entries.map { (it as Tile).card.title }) }
}
