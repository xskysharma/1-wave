package app.bbmplay

import app.bbmplay.data.PlaylistFiles
import app.bbmplay.data.Import
import app.bbmplay.data.json
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ImportReadTest {
    @Test fun folderScopesKeepVolumesAndSiblingsSeparate() {
        fun file(id: String, dir: String? = null) = app.bbmplay.data.Track(id, id, source = app.bbmplay.data.Source.File, localFolder = dir)
        val files = listOf(file("a", "SD/Live"), file("b", "SD/Live/2025"), file("c", "SD/Live2"),
            file("d", "Phone/Live"), file("D:\\Music\\Rock\\one.flac"), file("/home/me/Rock/two.flac"))
        fun at(path: String) = app.bbmplay.ui.folderContents(files, path, "")
        assertEquals(listOf("a"), at("SD/Live").direct.map { it.id })
        assertEquals(listOf("a", "b"), at("SD/Live").all.map { it.id })
        assertEquals("2025", at("SD/Live").children.single().first)
        assertEquals(1, at("D:/Music/Rock").direct.size)
        assertEquals(1, at("Filesystem/home/me/Rock").direct.size)
        assertEquals(6, at("").all.size)
        assertEquals(2, app.bbmplay.ui.folderContents(files, "", "rock").all.size)
    }

    @Test fun tenThousandEntriesRoundTripWithRepeatedSongs() = runBlocking {
        val rows = List(10_000) { i ->
            val key = i % 9999
            PlaylistFiles.Item("Track, \"$key\"", "Artist $key", 213, key.toString().padStart(11, '0'))
        }
        val doc = PlaylistFiles.Document("1-wave/1", "Mix", rows)
        assertEquals(doc, PlaylistFiles.read(PlaylistFiles.encode(doc)))
        val csv = Import.read(PlaylistFiles.csv(rows)).wanted
        assertEquals(rows, csv.map { PlaylistFiles.Item(it.title, it.artist, it.seconds, it.video) })
        val excess = Import.read(PlaylistFiles.csv(rows + rows.first()))
        assertEquals(10_000, excess.wanted.size)
        assertNotNull(excess.notice)
    }

    @Test fun spotifyAccountExportKeepsSeparateLists() {
        val row = """{"track":{"trackName":"Song","artistName":"Singer"}}"""
        val large = List(10_000) { row }.joinToString(",")
        val lists = Import.spotifyFile("""{"playlists":[{"name":"First","items":[$large]},{"name":"Other","items":[{"track":null},$row]}]}""")
        assertEquals(listOf("First", "Other"), lists.map { it.name })
        assertEquals(10_000, lists.first().wanted.size)
        assertEquals(Import.Wanted("Song", "Singer", 0), lists.last().wanted.single())
        assertNotNull(lists.last().notice)
    }

    @Test fun structuredCreditsKeepPublicSongsInOrder() {
        val html = """<script type="application/ld+json">{"@type":"MusicPlaylist","name":"Demo","track":{"itemListElement":[{"item":{"@type":"MusicRecording","name":"First","duration":"PT2M5S","byArtist":{"name":"Artist"}}},{"item":{"@type":"MusicRecording","name":"Second"}}]}}</script>"""
        val result = Import.publicCredits(html, "Gaana")
        assertEquals(listOf("First", "Second"), result.wanted.map { it.title })
        assertEquals("Artist", result.wanted.first().artist)
        assertEquals(125, result.wanted.first().seconds)
        assertNull(Import.service("https://gaana.com.example.org/song/track"))
        assertTrue(runCatching { Import.publicCredits("<html></html>", "Gaana") }.isFailure)
    }

    @Test fun validateHostsBeforeReadingMetadata() {
        assertNull(Import.service("https://open.spotify.com.attacker.example/playlist/foo"))
        assertNull(Import.service("https://open.spotify.com@localhost/playlist/foo"))
        assertNull(Import.service("https://open.spotify.com:8888/playlist/foo"))
        assertNull(Import.youtubeList("https://example.org/?list=PL1"))
        assertNull(Import.youtubeVideo("https://example.org/watch?v=01234567890"))
        assertEquals("https://open.spotify.com/playlist/foo", Import.service("Listen (https://OPEN.SPOTIFY.COM/playlist/foo)"))
    }

    @Test fun watchUrlWithListKeepsPlaylist() = runBlocking {
        val found = Import.read("https://music.youtube.com/watch?v=01234567890&list=PL123")
        assertEquals("VLPL123", found.card?.id)
    }

    @Test fun closedServicesAreNeverAsked() = runBlocking {
        for (x in listOf("https://open.spotify.com/playlist/foo", "https://spotify.link/abc", "https://music.apple.com/us/playlist/x/pl.1", "https://open.spotify.com/track/foo")) {
            assertNotNull(Import.service(x)); val e = runCatching { Import.read(x) }.exceptionOrNull()
            assertTrue("$e", e?.message.orEmpty().contains("doesn't allow other apps"))
        }
    }

    @Test fun shorterDeezerPagesAdvanceByActualRows() = runBlocking {
        val offsets = mutableListOf<Int>()
        val result = Import.deezerEntries(null) { index ->
            offsets.add(index)
            json.parseToJsonElement(if (index == 0)
                """{"total":3,"next":"https://example.org","data":[{"title":"B"},{"title":"A"}]}"""
                else """{"total":3,"data":[{"title":"B"}]}""")
        }
        assertEquals(listOf(0, 2), offsets)
        assertEquals(listOf("B", "A", "B"), result.map { it.title })
    }
}
