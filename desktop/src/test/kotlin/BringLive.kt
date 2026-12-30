package app.bbmplay

import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** Real songs, looked up in the real catalogue. */
class BringLive {
    @Test fun wellKnownSongsAreFoundForSure() = runBlocking {
        YtMusic.region = "US"; YtMusic.language = "en"
        val l = listOf(Import.Wanted("Yellow", "Coldplay", 266), Import.Wanted("Kesariya (From \"Brahmastra\")", "Pritam, Arijit Singh, Amitabh Bhattacharya", 268), Import.Wanted("Hello", "Adele", 295), Import.Wanted("Feather (feat. Cise Starr & Akin from CYNE)", "Nujabes", 175),
            Import.Wanted("Bohemian Rhapsody - Remastered 2011", "Queen", 354), Import.Wanted("Déjà Vu (feat. Jay-Z)", "Beyoncé", 240), Import.Wanted("Tum Hi Ho", "Arijit Singh", 262), Import.Wanted("Hotel California - Live On MTV, 1994", "Eagles", 432), Import.Wanted("Blinding Lights", "The Weeknd", 0), Import.Wanted("Zzqx no such song", "Nobody Qqz", 100))
        val got = l.map { w -> val r = YtMusic.candidates(w).firstOrNull(); println("LIVE ${w.title} | ${w.artist} ${w.seconds} -> ${r?.fit} ${r?.points} ${r?.track?.title} | ${r?.track?.artist} ${r?.track?.seconds}"); delay(300); r?.fit }
        assertTrue(got.take(9).count { it == Fit.Sure } >= 7); assertTrue(got.last() == null || got.last() == Fit.None)
        val t = YtMusic.track("dQw4w9WgXcQ"); println("LIVE video $t"); assertTrue(t!!.title.contains("Never Gonna"))
    }
}
