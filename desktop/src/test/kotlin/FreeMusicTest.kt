package app.bbmplay

import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Music that may be kept: only with a licence, always with its maker's name, and never what is for listening only. */
class FreeMusicTest {
    private fun j(s: String) = json.parseToJsonElement(s)
    @Test fun onlyOpenLicencesHaveAName() {
        for ((u, n) in listOf("http://creativecommons.org/licenses/by-nc-sa/3.0/" to "CC BY-NC-SA 3.0", "https://creativecommons.org/licenses/by/4.0/deed.de" to "CC BY 4.0", "http://creativecommons.org/publicdomain/zero/1.0/" to "CC0 1.0", "https://creativecommons.org/publicdomain/mark/1.0/" to "Public domain", "http://creativecommons.org/licenses/publicdomain/" to "Public domain",
            "https://creativecommons.org.evil.com/licenses/by/4.0/" to null, "https://example.com/?u=https://creativecommons.org/licenses/by/4.0/" to null, "https://creativecommons.org/licenses/other/4.0/" to null, "All rights reserved" to null, "" to null, null to null)) assertEquals(u, n, Licences.name(u))
        assertEquals("https://creativecommons.org/licenses/by/3.0/", Licences.link("http://creativecommons.org/licenses/by/3.0/")); assertNull(Licences.link("http://example.com"))
    }
    @Test fun albumsWithoutALicenceAreLeftOut() {
        val l = FreeAlbums.entries(j("""{"response":{"docs":[{"identifier":"a","title":"One","creator":["X","Y"],"licenseurl":"http://creativecommons.org/licenses/by/3.0/"},{"identifier":"b","title":"Two","creator":"Z"},{"identifier":"c","title":"Three","licenseurl":"http://example.com/mine"}]}}""")).map { (it as Tile).card }
        assertEquals(listOf(Card(Kind.Concert, "free:a", "One", "X • CC BY 3.0", "https://archive.org/services/img/a")), l)
        assertEquals("a and b not c", Concerts.words("A AND (b) \"NOT\" c:*"))
    }
    private fun item(collection: String, licence: String?, private: Boolean = false) = j("""{"metadata":{"title":"Day","creator":"Band","collection":$collection,"date":"2011-02-03"${licence?.let { ",\"licenseurl\":\"$it\"" }.orEmpty()}},"files":[
        {"name":"b side.flac","format":"Flac","title":"Second","track":"2/2","length":"61.5","private":"$private"},{"name":"z.flac","format":"Flac","title":"First","track":"01","length":"02:03","artist":"Guest","private":"$private"},{"name":"a.mp3","format":"VBR MP3","title":"Second","track":"2","length":"61"},{"name":"cover.jpg","format":"JPEG"}]}""")
    @Test fun anAlbumBringsItsTermsAlong() {
        val c = Concerts.read(Card(Kind.Concert, "free:day", "Day"), item("[\"netlabels\"]", "http://creativecommons.org/licenses/by-nc/3.0/"))
        assertEquals(listOf("First", "Second"), c.tracks.map { it.title }); assertEquals(listOf("Guest", "Band"), c.tracks.map { it.artist }); assertEquals(listOf(1, 2), c.tracks.map { it.number }); assertEquals(listOf(123, 61), c.tracks.map { it.seconds }); assertEquals("https://archive.org/download/day/b%20side.flac", c.tracks[1].id); assertEquals("free:day", c.tracks[0].album?.id)
        val r = c.tracks[0].rights!!; assertEquals(Rights("CC BY-NC 3.0", "https://creativecommons.org/licenses/by-nc/3.0/", "https://archive.org/details/day", "Internet Archive", true), r); assertEquals(r, c.rights)
        assertFalse("no licence, no download", Concerts.read(Card(Kind.Concert, "free:day", "Day"), item("[\"netlabels\"]", null)).rights!!.save)
    }
    @Test fun aShowForListeningOnlyIsNotKept() {
        val c = Concerts.read(Card(Kind.Concert, "show", "Band"), item("[\"etree\",\"stream_only\"]", null, private = true)); assertEquals(listOf("MP3"), c.tracks.map { it.quality }); assertFalse(c.rights!!.save)
        val open = Concerts.read(Card(Kind.Concert, "show", "Band"), item("[\"etree\"]", null)); assertTrue(open.rights!!.save); assertTrue(open.tracks.all { it.flac })
        runBlocking(Dispatchers.Main) { val d = File("build/free-${System.nanoTime()}").apply { mkdirs() }; val a = Bbm(Shots.Fake(Form.Desk, d)); try { a.downloads.add(c.tracks); assertTrue(a.downloads.jobs.isEmpty()); assertTrue(a.toasts.last().second.contains("not downloaded")) } finally { a.scope.cancel(); d.deleteRecursively() } }
    }
    @Test fun commonsNamesMakerAndLicence() {
        fun page(i: Int, title: String, more: String, meta: String) = """{"index":$i,"title":"File:$title","imageinfo":[{"url":"https://upload.wikimedia.org/x/$i.flac","descriptionurl":"https://commons.wikimedia.org/wiki/File:$i.flac",$more,"extmetadata":{$meta}}]}"""
        val by = """"LicenseShortName":{"value":"CC BY-SA 3.0"},"LicenseUrl":{"value":"http://creativecommons.org/licenses/by-sa/3.0"}"""
        val l = Commons.tracks(j("""{"query":{"pages":[${page(2, "Second_piece.flac", "\"mime\":\"audio/x-flac\",\"duration\":200.4", "$by,\"Artist\":{\"value\":\"<a href='//x'>Ann &amp; Bo</a>\"}")},${page(1, "First.FLAC", "\"mime\":\"audio/flac\",\"duration\":90", "\"LicenseShortName\":{\"value\":\"Public domain\"}")},${page(3, "word.flac", "\"mime\":\"audio/flac\",\"duration\":2", by)},${page(4, "none.flac", "\"mime\":\"audio/flac\",\"duration\":90", "\"Artist\":{\"value\":\"x\"}")},${page(5, "wav.wav", "\"mime\":\"audio/wav\",\"duration\":90", by)}]}}"""))
        assertEquals(listOf("First", "Second piece"), l.map { it.title }); assertEquals("Ann & Bo", l[1].artist); assertEquals(200, l[1].seconds); assertEquals("https://creativecommons.org/licenses/by-sa/3.0", l[1].rights?.link); assertEquals("https://commons.wikimedia.org/wiki/File:2.flac", l[1].rights?.page); assertEquals("Public domain", l[0].rights?.licence); assertTrue(l.all { it.flac && it.source == Source.Archive })
        assertTrue(Commons.tracks(j("""{"batchcomplete":true}""")).isEmpty())
        assertThrows(java.io.IOException::class.java) { Commons.tracks(j("""{"error":{"code":"cirrussearch-too-busy-error"}}""")) }
    }
    /** The licence stays with the file, whoever gets it, and the sound isn't touched. */
    @Test fun theTermsAreWrittenIntoTheFile() { val d = File("build/tags-${System.nanoTime()}").apply { mkdirs() }; try {
        fun ff(a: List<String>) = ProcessBuilder(listOf("ffmpeg", "-nostdin", "-hide_banner") + a).redirectErrorStream(true).start().let { p -> val t = p.inputStream.bufferedReader().readText(); if (p.waitFor() == 0) t else null }
        val song = File(d, "in.flac"); assertNotNull(ff(listOf("-f", "lavfi", "-i", "sine=duration=2", song.path))); val out = File(d, "out.flac")
        val t = Track("x", "One", listOf(Ref("Ann")), Ref("Day"), quality = "FLAC", number = 2004, rights = Rights("CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/", "https://archive.org/details/day", "Internet Archive"))
        assertTrue(Tagger.write(song, out, t, "FLAC", null, null, File(d, "work")) { ff(it) != null })
        val f = out.inputStream().use { FlacFile.read(it) }!!; assertEquals("https://creativecommons.org/licenses/by/4.0/", f.tag("LICENSE")); assertEquals("https://archive.org/details/day", f.tag("CONTACT")); assertEquals("Ann • CC BY 4.0", f.tag("COPYRIGHT")); assertEquals(2004, f.number)
        fun md5(x: File) = ff(listOf("-loglevel", "error", "-i", x.path, "-f", "md5", "-"))
        assertEquals(md5(song), md5(out))
    } finally { d.deleteRecursively() } }
    @Test fun olderLibrariesStillOpen() { val t = json.decodeFromString<Track>("""{"id":"a","title":"b","source":"Archive","quality":"FLAC"}"""); assertNull(t.rights); assertEquals(0, t.number); val r = t.copy(rights = Rights("CC0", save = false), number = 3); assertEquals(r, json.decodeFromString<Track>(json.encodeToString(Track.serializer(), r))) }
}
