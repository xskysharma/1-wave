package app.bbmplay

import app.bbmplay.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Reads real public lists of other services, and finds one of their songs again. */
class ImportLive {
    private fun list(link: String, least: Int) = runBlocking { val f = Import.read(link); println("${f.name}: ${f.wanted.size} songs, first ${f.wanted.first()}"); assertTrue(f.name.isNotBlank()); assertTrue("${f.wanted.size}", f.wanted.size >= least); assertTrue(f.wanted.all { it.title.isNotBlank() }); assertTrue(f.wanted.count { it.artist.isNotBlank() } > f.wanted.size * 0.9); assertFalse("&quot;" in f.wanted.joinToString()) }
    @Test fun deezer() { list("https://www.deezer.com/en/playlist/1111143121", 80); list("https://www.deezer.com/album/302127", 14); list("https://www.deezer.com/track/3135556?utm_source=x", 1) }
    @Test fun tidal() { list("https://tidal.com/browse/playlist/36ea71a8-445e-41a4-82ab-6628c581535d", 20); list("https://tidal.com/browse/album/17927863", 5); list("https://tidal.com/track/570268437/u", 1) }
    @Test fun saavn() { list("https://www.jiosaavn.com/featured/dumdaar-hits/8MT-LQlP35c_", 10); list("https://www.jiosaavn.com/song/janiye-2.0-from-chor-nikal-ke-bhaga-2/OAUACCZhZUc", 1) }
    @Test fun sameSong() = runBlocking { val w = Import.read("https://www.deezer.com/track/3135556").wanted.first(); val t = YtMusic.match(w.title, w.artist, w.seconds)!!; println("$w -> $t"); assertTrue(t.title.startsWith("Harder, Better")); assertTrue("Daft Punk" in t.artist) }
    /** Nothing but the known services is ever asked, whatever a text looks like. */
    @Test fun strangers() { for (x in listOf("https://evil.example/open.spotify.com/playlist/1", "https://spotify.com.evil.example/playlist/1", "https://notdeezer.com/playlist/1", "file:///etc/passwd")) assertNull(x, Import.service(x)) }
}
