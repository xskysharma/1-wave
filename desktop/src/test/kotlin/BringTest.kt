package app.bbmplay

import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.util.zip.*

/** Lists from other services: read from their files, matched, corrected and saved. */
class BringTest {
    private fun zip(vararg f: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> f.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }.toByteArray()
    private fun read(name: String, b: ByteArray) = ListFiles.read(Picked(name) { b.inputStream() })
    private fun read(name: String, s: String) = read(name, s.toByteArray())
    private fun w(t: String, a: String, s: Int = 0, album: String = "") = Import.Wanted(t, a, s, album = album)
    private fun t(id: String, n: String, a: String, s: Int = 0, album: String? = null) = Track(id, n, listOf(Ref(a)), album?.let { Ref(it) }, null, s)

    // ---- files
    @Test fun spotifysZipGivesPlaylistsAndLikedSongsAndNothingElse() {
        val lists = """{"playlists":[{"name":"Road trip","items":[{"track":{"trackName":"Yellow","artistName":"Coldplay","albumName":"Parachutes","trackUri":"spotify:track:x"},"addedDate":"2024-01-01"}]},{"name":"Road trip","items":[{"track":{"trackName":"Clocks","artistName":"Coldplay"}}]}]}"""
        val library = """{"tracks":[{"artist":"Adele","album":"25","track":"Hello","uri":"spotify:track:y"}],"albums":[],"shows":[]}"""
        val got = read("my_spotify_data.zip", zip("Spotify Account Data/Playlist1.json" to lists.toByteArray(), "Spotify Account Data/YourLibrary.json" to library.toByteArray(), "Spotify Account Data/StreamingHistory_music_0.json" to """[{"endTime":"x","artistName":"a","trackName":"b","msPlayed":1}]""".toByteArray(), "Spotify Account Data/Read_Me_First.pdf" to ByteArray(9), "Spotify Account Data/Userdata.json" to """{"username":"x"}""".toByteArray()))
        assertEquals(listOf("Road trip", "Road trip", "Liked songs"), got.map { it.name })
        assertEquals("two lists of one name stay two", 3, got.map { it.origin }.distinct().size)
        assertEquals(w("Hello", "Adele", album = "25"), got.last().wanted.single()); assertTrue(got.last().liked); assertFalse(got[0].liked)
    }
    private val plist = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd"><plist version="1.0"><dict><key>Major Version</key><integer>1</integer><key>Features</key><integer>5</integer><key>Tracks</key><dict>
        <key>101</key><dict><key>Track ID</key><integer>101</integer><key>Name</key><string>Me &amp; Mr. Jones &#38; Co</string><key>Artist</key><string>Amy Winehouse</string><key>Total Time</key><integer>153000</integer><key>Loved</key><true/><key>Artwork</key><data>QUJD</data></dict>
        <key>102</key><dict><key>Name</key><string>A talk</string><key>Podcast</key><true/></dict><key>103</key><dict><key>Name</key><string>Kesariya</string><key>Artist</key><string>Arijit Singh</string><key>Comments</key><string/></dict></dict>
        <key>Playlists</key><array><dict><key>Name</key><string>Library</string><key>Master</key><true/><key>Playlist Items</key><array><dict><key>Track ID</key><integer>101</integer></dict></array></dict>
        <dict><key>Name</key><string>Evening</string><key>Playlist ID</key><integer>9</integer><key>Playlist Items</key><array><dict><key>Track ID</key><integer>103</integer></dict><dict><key>Track ID</key><integer>101</integer></dict><dict><key>Track ID</key><integer>102</integer></dict></array></dict><dict><key>Name</key><string>Empty</string></dict></array><key>Music Folder</key><string>file:///x</string></dict></plist>"""
    @Test fun applesXmlKeepsPlaylistsAndFavourites() {
        val got = read("Library.xml", plist)
        assertEquals(listOf("Favourite songs", "Evening"), got.map { it.name })
        assertEquals(listOf(w("Kesariya", "Arijit Singh"), w("Me & Mr. Jones & Co", "Amy Winehouse", 153)), got[1].wanted); assertTrue(got[0].liked)
        assertTrue(runCatching { read("cut.xml", plist.take(700)) }.isFailure)
    }
    @Test fun applesTextIsUtf16() {
        val s = "Name\tArtist\tComposer\tAlbum\tGrouping\tGenre\tSize\tTime\rTum Hi Ho\tArijit Singh\t\tAashiqui 2\t\tPop\t1\t262\r"
        val got = read("Evening.txt", byteArrayOf(-1, -2) + s.toByteArray(Charsets.UTF_16LE)).single()
        assertEquals("Evening", got.name); assertEquals(w("Tum Hi Ho", "Arijit Singh", 262, "Aashiqui 2"), got.wanted.single())
    }
    @Test fun applesDataCopyIsAZipInAZip() {
        val songs = """[{"Title":"One","Artist":"A","Track Duration":61000,"Track Identifier":1},{"Title":"Two","Artist":"B","Track Identifier":2}]"""; val lists = """[{"Title":"Mine","Playlist Item Identifiers":[2,1,7]}]"""
        val got = read("Apple.zip", zip("Apple Media Services information/Apple_Media_Services.zip" to zip("x/Apple Music Library Playlists.json" to lists.toByteArray(), "x/Apple Music Library Tracks.json" to songs.toByteArray()))).single()
        assertEquals("Mine", got.name); assertEquals(listOf("Two", "One"), got.wanted.map { it.title }); assertNotNull(got.notice)
    }
    @Test fun takeoutIsReadInAnyLanguage() {
        val got = read("takeout.zip", zip(
            "Takeout/YouTube and YouTube Music/playlists/Road trip-videos.csv" to "Video ID,Playlist Video Creation Timestamp\nabcdefghijk,2024-01-01T00:00:00+00:00\nABCDEFGHIJ-,2024-01-01T00:00:00+00:00\n".toByteArray(),
            "Takeout/YouTube und YouTube Music/Playlists/Fahrt.csv" to "Video-ID,Zeitstempel\nabcdefghijk,2024\n".toByteArray(),
            "Takeout/YouTube and YouTube Music/playlists/playlists.csv" to "Playlist ID,Add new videos to top,Playlist Title (Original)\nPLabcdefghijklmnop,False,Road trip\n".toByteArray(),
            "Takeout/YouTube and YouTube Music/music (library and uploads)/music library songs.csv" to "Video ID,Song Title,Album Title,Artist Name 1\nabcdefghijk,\"Hello, you\",25,Adele\n".toByteArray(),
            "Takeout/YouTube and YouTube Music/subscriptions/subscriptions.csv" to "Channel Id,Channel Url,Channel Title\nUC1,http://x,Y\n".toByteArray()))
        assertEquals(listOf("Road trip", "Fahrt", "music library songs"), got.map { it.name }); assertEquals(listOf("abcdefghijk", "ABCDEFGHIJ-"), got[0].wanted.map { it.video }); assertEquals("Hello, you", got[2].wanted.single().title)
    }
    @Test fun tablesFromTransferTools() {
        val got = read("My Library.csv", "Track name,Artist name,Album,Playlist name,Type,ISRC\nA,X,,Party,Playlist,\nB,Y,,Loved tracks,Favorite,\nC,\"Tyler, The Creator\",,Party,Playlist,\n")
        assertEquals(listOf("Party" to false, "Loved tracks" to true), got.map { it.name to it.liked }); assertEquals(listOf("A", "C"), got[0].wanted.map { it.title }); assertEquals("Tyler, The Creator", got[0].wanted[1].artist)
        assertEquals("X", read("s.csv", "title;artist;album;isrc\nA;X;Y;\n").single().wanted.single().artist)
        assertEquals("two\nlines", read("q.csv", "Title,Artist\n\"two\nlines\",X\n").single().wanted.single().title)
        assertEquals(w("Song", "Band", 200), read("a.m3u8", "#EXTM3U\n#EXTINF:200,Band - Song\nx.mp3\n").single().wanted.single())
        for (bad in listOf("Dear all,\nthis is a letter.\nBye" to "letter.txt", "{\"a\":1}" to "x.json", "<html></html>" to "x.html", "" to "e.txt")) assertTrue(bad.second, runCatching { read(bad.second, bad.first) }.isFailure)
    }

    // ---- matching
    @Test fun theSameRecordingAndNoOther() {
        fun fit(a: Import.Wanted, b: Track) = Match.score(a, b).fit
        assertEquals(Fit.Sure, fit(w("Beyoncé Song (feat. JAY-Z)", "Beyoncé", 200), t("1", "Beyonce Song", "Beyoncé & JAY-Z", 201)))
        assertEquals(Fit.Sure, fit(w("Yellow - 2011 Remaster", "Coldplay", 266), t("1", "Yellow", "Coldplay", 267)))
        assertEquals(Fit.Sure, fit(w("Kesariya (From \"Brahmastra\")", "Pritam, Arijit Singh", 268), t("1", "Kesariya", "Arijit Singh", 268)))
        assertEquals("a live version is asked about", Fit.Check, fit(w("Yellow", "Coldplay"), t("1", "Yellow (Live in Buenos Aires)", "Coldplay")))
        assertEquals(Fit.Check, fit(w("Yellow", "Coldplay", 266), t("1", "Yellow", "Coldplay", 400)))
        assertEquals("nobody named", Fit.Check, fit(w("Yellow", ""), t("1", "Yellow", "Coldplay")))
        assertEquals("another singer", Fit.None, fit(w("Hello", "Adele", 295), t("1", "Hello", "Lionel Richie", 251)))
        assertEquals("karaoke", Fit.None, fit(w("Hello", "Adele"), t("1", "Hello (Karaoke Version)", "Sing King")))
        assertEquals("a word that begins like a guest", Fit.Sure, fit(w("Feather", "Nujabes"), t("1", "Feather", "Nujabes")))
        assertEquals("vowel signs count", Fit.None, fit(w("दिल", "A B C D"), t("1", "दाल", "A B C D")))
        assertEquals("a title in brackets", Fit.Sure, fit(w("(I Can't Get No)", "The Rolling Stones"), t("1", "(I Can't Get No)", "The Rolling Stones")))
        assertEquals("the better of two", "b", Match.rank(w("Yellow", "Coldplay", 266), listOf(t("a", "Yellow (Live)", "Coldplay", 266), t("b", "Yellow", "Coldplay", 266))).first().track.id)
    }
    @Test fun aLongTitleIsAskedForAgainInShort() = runBlocking {
        val asked = ArrayList<String>(); val got = Match.find(w("Kesariya (From \"Brahmastra\")", "Arijit Singh, Pritam")) { q -> asked += q; if (asked.size == 1) emptyList() else listOf(t("1", "Kesariya", "Arijit Singh")) }
        assertEquals("Kesariya Arijit Singh", asked[1]); assertEquals(Fit.Sure, got.single().fit)
    }

    // ---- the import itself
    private class Desk1(val dir: File = File("build/bring-${System.nanoTime()}").apply { mkdirs() }, val seek: suspend (Import.Wanted) -> List<Scored>) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); val library = Library(dir, scope)
        val importer = Importer(scope, File(dir, "import.json"), library, seek, { id -> if (id == "goneeeeeeee") null else Track(id, "Title $id", listOf(Ref("Someone"))) }, { _, _ -> error("no") }, { { _ -> null } }, listOf(1, 1))
        suspend fun until(vararg b: Bringing) = withTimeout(30_000) { importer.state.first { it.at in b } }
        fun end() { scope.cancel(); dir.deleteRecursively() }
    }
    private fun echo(w: Import.Wanted) = Match.rank(w, listOf(Track("id-${w.title}", w.title, listOf(Ref(w.artist)))))
    private fun csv(n: IntRange, name: String = "Mix.csv") = Picked(name) { ("Title,Artist\n" + n.joinToString("\n") { "S$it,A" }).byteInputStream() }

    @Test fun tenThousandSongsWithoutARepeatOrAFreeze() = runBlocking {
        val asked = java.util.concurrent.atomic.AtomicInteger(); val d = Desk1 { asked.incrementAndGet(); echo(it) }
        d.importer.file(Picked("Big.csv") { ("Title,Artist\n" + (0 until 10_000).joinToString("\n") { "S${it % 9_000},A" }).byteInputStream() })
        val s = d.until(Bringing.Review); assertEquals(10_000, s.lists.single().rows.size); assertEquals("each song is asked for once", 9_000, asked.get())
        d.importer.save(); val p = d.library.data.value.playlists.single(); assertEquals(9_000, p.tracks.size); assertEquals(p.tracks.size, p.tracks.distinctBy { it.id }.size); assertEquals("S0", p.tracks[0].title)
        assertEquals(9_000, d.importer.state.value.added); assertEquals(1_000, d.importer.state.value.skipped); d.end()
    }
    @Test fun broughtAgainAddsOnlyWhatIsNew() = runBlocking {
        val d = Desk1 { echo(it) }; d.importer.file(csv(1..5)); d.until(Bringing.Review); d.importer.save()
        d.importer.file(csv(3..8)); d.until(Bringing.Review); assertNotNull(d.importer.before(d.importer.state.value.lists[0])); d.importer.save()
        assertEquals((1..8).map { "S$it" }, d.library.data.value.playlists.single().tracks.map { it.title }); assertEquals(3, d.importer.state.value.added)
        d.importer.file(csv(1..2)); d.until(Bringing.Review); d.importer.save(copies = true); assertEquals(2, d.library.data.value.playlists.size)
        // The same songs as liked ones stand behind those that were liked here.
        d.library.like(Track("mine", "Mine")); d.importer.file(csv(1..2)); d.until(Bringing.Review); d.importer.liked(0, true); d.importer.save(); d.importer.save()
        assertEquals(listOf("mine", "id-S1", "id-S2"), d.library.data.value.liked.map { it.id }); assertEquals(2, d.library.data.value.playlists.size); d.end()
    }
    @Test fun noNetworkPausesAndNothingIsCalledMissing() = runBlocking {
        var online = true; val d = Desk1 { if (!online) throw UnknownHostException("x"); if (it.title == "S9") emptyList() else echo(it) }
        d.importer.file(Picked("Mix.csv") { online = false; csv(1..12).open() }); val s = d.until(Bringing.Paused); assertEquals("No connection", s.note); assertEquals(12, s.lists[0].rows.count { it.fit == Fit.Wait })
        // The app is closed here: another one takes the list up from the file.
        delay(200); val e = Desk1(d.dir) { if (it.title == "S9") emptyList() else echo(it) }; e.importer.restore(); e.until(Bringing.Paused); e.importer.start(); val r = e.until(Bringing.Review).lists[0].rows
        assertEquals(listOf("S9"), r.filter { it.fit == Fit.None }.map { it.want.title }); assertEquals(11, r.count { it.fit == Fit.Sure })
        e.importer.settle(r.first { it.fit == Fit.None }.want, Track("hand", "S nine")); e.importer.settle(r[0].want, null); e.importer.save()
        assertEquals(11, e.library.data.value.playlists[0].tracks.size); assertTrue(e.library.data.value.playlists[0].tracks.any { it.id == "hand" }); delay(200); assertFalse("nothing is left to take up", File(d.dir, "import.json").exists()); d.scope.cancel(); e.end()
    }
    @Test fun oneRefusedSongStopsNothing() = runBlocking {
        val bad = java.util.concurrent.atomic.AtomicBoolean(true); val d = Desk1 { if (it.title == "S3" && bad.get()) throw IOException("x"); echo(it) }
        d.importer.file(csv(1..12)); assertEquals(1, d.until(Bringing.Paused).lists[0].rows.count { it.fit == Fit.Wait }); bad.set(false); d.importer.start(); assertEquals(12, d.until(Bringing.Review).lists[0].rows.count { it.fit == Fit.Sure }); d.end()
    }
    @Test fun severalListsAreChosenAndVideosFindTheirNames() = runBlocking {
        val d = Desk1 { echo(it) }; val z = zip("a/One-videos.csv" to "Video ID,T\nabcdefghijk,1\ngoneeeeeeee,1\n".toByteArray(), "a/Two.csv" to "Title,Artist\nX,Y\n".toByteArray())
        d.importer.file(Picked("t.zip") { z.inputStream() }); d.until(Bringing.Choose); d.importer.choose(1, false); d.importer.start(); val s = d.until(Bringing.Review)
        assertEquals("Title abcdefghijk", s.lists[0].rows[0].want.title); assertEquals(Fit.None, s.lists[0].rows[1].fit); assertEquals(Fit.Wait, s.lists[1].rows[0].fit); d.importer.save(); assertEquals(listOf("One"), d.library.data.value.playlists.map { it.name }); d.end()
    }
    @Test fun aNewImportIsNotTouchedByTheOldOne() = runBlocking {
        val d = Desk1 { delay(5); echo(it) }; d.importer.file(csv(1..400)); d.until(Bringing.Matching); delay(30); d.importer.file(csv(1..3, "Short.csv")); val s = d.until(Bringing.Review); assertEquals("Short", s.lists.single().name); assertEquals(3, s.lists[0].rows.size)
        d.importer.file(csv(1..400)); d.until(Bringing.Matching); d.importer.pause(); d.importer.start(); d.until(Bringing.Matching); d.importer.reset(); delay(100); assertEquals(ImportState(), d.importer.state.value); d.end()
    }

    // ---- from the phone to the television
    @Test fun theDoorOfTheTelevision() {
        val links = ArrayList<String>(); val files = ArrayList<Pair<String, String>>(); val dir = File("build/hand-${System.nanoTime()}")
        val h = Handoff(dir, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)) as Inet4Address, { links += it }, { f -> files += f.name to f.open().use { it.reader().readText() } }); assertTrue(h.open())
        val port = h.address!!.substringAfterLast(':').toInt()
        fun ask(head: String, body: String = "", host: String = "127.0.0.1:$port"): String = Socket("127.0.0.1", port).use { s -> s.getOutputStream().write("$head HTTP/1.1\r\nHost: $host\r\nContent-Length: ${body.length}\r\n".toByteArray()); s.getOutputStream().write("\r\n$body".toByteArray()); s.getInputStream().readBytes().decodeToString() }
        fun send(code: String, body: String, more: String = "") = ask("POST /send HTTP/1.1\r\nX-Code: $code$more\r\nX-Rest:", body)
        assertTrue("Send a playlist" in ask("GET /")); assertTrue("404" in ask("GET /../library.json")); assertTrue("403" in ask("GET /", host = "evil.example"))
        assertTrue("200 OK" in send(h.code, "https://www.deezer.com/playlist/1")); assertEquals(listOf("https://www.deezer.com/playlist/1"), links)
        assertTrue("200 OK" in send(h.code, "a,b", "\r\nX-Name: My%20list.csv")); assertEquals(listOf("My list.csv" to "a,b"), files)
        val no = if (h.code == "000000") "111111" else "000000"; repeat(8) { assertTrue("403" in send(no, "x")) }; Thread.sleep(100); assertTrue("shut after wrong codes", runCatching { send(h.code, "x") }.isFailure); assertEquals(1, links.size); h.close(); dir.deleteRecursively()
    }
}
