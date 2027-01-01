package app.bbmplay

import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Pictures of their own for playlists, lyrics with their meaning, and no trace of videos. Everything is made here. SHOTS=folder keeps the pictures. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class OwnCoverTest {
    private val dir = kotlin.io.path.createTempDirectory("covers").toFile()
    private fun ffmpeg(vararg a: String) { val p = ProcessBuilder(listOf("ffmpeg", "-y", "-loglevel", "error", "-nostdin") + a).redirectErrorStream(true).start(); val said = p.inputStream.readBytes().decodeToString(); assertEquals(said, 0, p.waitFor()) }

    private inner class Player(form: Form, val base: Shots.Fake = Shots.Fake(form, File(dir, "app-${System.nanoTime()}"))) : Platform by base { override val picks get() = form != Form.Tv
        override fun still(picture: ByteArray, side: Int) = stillOf(picture, side); @Composable override fun Moving(file: File, modifier: Modifier) = MovingPicture(file, modifier) }
    private fun cover(i: Int) = File(dir, "cover-$i.png").also { if (!it.exists()) ffmpeg("-f", "lavfi", "-i", "gradients=s=600x600:d=1:c0=0x${listOf("ff8a5c", "3d5afe", "1de9b6", "ffd54f")[i % 4]}:c1=0x${listOf("5b2a86", "0b132b", "004d40", "bf360c")[i % 4]}:seed=${i + 1}", "-frames:v", "1", it.path) }.toURI().toString()
    private val song = Track("song1", "Neon Rivers", listOf(Ref("The Lanterns", "UC1")), Ref("First Light"), seconds = 100, source = Source.YouTube)
    private fun app(form: Form, look: Look = Look.Dark): Bbm { YtMusic.region = "IN"; YtMusic.language = "en"; val a = Bbm(Player(form)); hold("home:IN:en:null", Feed(emptyList())); hold("explore:IN:en", Feed(emptyList())); a.library.settings { it.copy(welcomed = true, updates = false, look = look) }; return a }
    private val words = Lyrics(listOf("कागज़ की कश्ती" to 28_000L, "बारिश का पानी" to 33_000L, "चलो घर चलें" to 38_000L, "रात अभी बाकी है" to 44_000L).map { (x, s) -> Line(s, s + 4500, x) }, true, false, "test")
    private suspend fun Bbm.start() { val m = (platform as Player).base.mute; hold("lyrics:song1", java.util.Optional.of(words)); player.play(listOf(song.copy(art = cover(0)), song.copy(id = "song2", title = "Paper Boats", art = cover(1))), 0, "Road trip"); delay(300); m.at = 30_000 }
    private inner class Scene(val app: Bbm, form: Form, w: Int, h: Int, val den: Float = if (System.getenv("SHOTS") == null) 1f else 2f) { val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form, still = true) }; var t = 0L
        suspend fun run(n: Int = 40) { repeat(n) { t += 32_000_000; sc.render(t).close(); delay(8) } }
        suspend fun until(what: String, most: Int = 20_000, f: () -> Boolean) { val end = System.nanoTime() + most * 1_000_000L; while (!f()) { assertTrue(what, System.nanoTime() < end); run(3) } }
        private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        fun nodes() = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }
        fun named(x: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d == x } == true && it.config.getOrNull(SemanticsActions.OnClick) != null || it.config.getOrNull(SemanticsActions.OnClick)?.label == x }
        fun text(x: String) = nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == x } == true }
        suspend fun press(x: String, n: Int = 30) { val l = named(x); assertTrue("$x is there", l.isNotEmpty()); l.last().config[SemanticsActions.OnClick].action!!.invoke(); run(n) }
        fun shot(n: String) { System.getenv("SHOTS")?.let { File(it).mkdirs(); File(it, "$n.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } } }
    private fun scene(form: Form, w: Int, h: Int, look: Look = Look.Dark, f: suspend Scene.() -> Unit) = runBlocking(Dispatchers.Main) { val a = app(form, look); a.start(); a.nav.show(); val s = Scene(a, form, w, h); try { s.run(30); s.f() } finally { s.sc.close(); a.scope.cancel() } }

    /** This is an app for songs: no button, no line in the menu of the song, no section and no setting speaks of videos. */
    @Test fun nothingSpeaksOfVideos() { for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("side", Form.Phone, 915 to 412), Triple("desk", Form.Desk, 1300 to 860), Triple("tv", Form.Tv, 960 to 540))) scene(f, z.first, z.second) { shot("plain-$n"); assertTrue(text("Neon Rivers"))
        fun none(where: String) { val l = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } + it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.filter { "video" in it.lowercase() }; assertTrue("$n $where: $l", l.isEmpty()) }
        none("player"); if (n == "phone") { press("More"); none("menu"); app.nav.back(); run(20) }; app.nav.open = false; app.nav.part = "Sound"; app.nav.go(Page.SettingsPage); run(50); none("sound settings"); shot("plain-$n-settings"); app.nav.part = ""; app.nav.go(Page.Home); app.nav.spot = true; run(40); none("search") }
        assertTrue(SearchKind.entries.none { "video" in it.label.lowercase() }); for (f in Form.entries) assertTrue("$f", allSettings(Bbm(Shots.Fake(f, File(dir, "s-$f"))), f).none { "video" in (it.name + it.words).lowercase() })
        for ((x, y) in listOf("Blinding Lights (Official Video)" to "Blinding Lights", "Kesariya [Full Video Song] (Live)" to "Kesariya (Live)", "Official Music Video" to "Official Music Video", "(Official Video)" to "(Official Video)", "Video Games" to "Video Games", "Videotape (Remix)" to "Videotape (Remix)")) assertEquals(y, YtMusic.plain(x))
        val disc = Tile(Card(Kind.Album, "a", "Videos")); fun list(x: String) = Tile(Card(Kind.Playlist, x, x))
        for (x in listOf("Videos", "Top music videos", "Vidéos", "Vídeos musicales", "म्यूज़िक वीडियो", "ミュージック ビデオ", "Музыкальные видео")) { assertNull(x, Shelf(x, listOf(disc)).songs()); assertEquals(listOf(disc, list("Top 50")), Shelf("Charts", listOf(disc, list(x), list("Top 50"))).songs()!!.entries) }; for (x in listOf("Video game music", "Live performances", "Albums", "Covers and remixes", "")) assertNotNull(x, Shelf(x, listOf(disc)).songs()) }

    // ---- covers and words
    private fun gif() = File(dir, "move.gif").also { if (!it.exists()) ffmpeg("-f", "lavfi", "-i", "mandelbrot=s=480x480:r=12:start_scale=0.6:end_scale=0.2:end_pts=24", "-t", "2", it.path) }
    @Test fun aPictureThatMovesIsKeptTwice() { val b = gif().readBytes(); assertTrue(OwnCovers.moves(b)); ffmpeg("-i", gif().path, "-frames:v", "1", File(dir, "one.gif").path); assertFalse(OwnCovers.moves(File(dir, "one.gif").readBytes())); ffmpeg("-i", gif().path, "-t", "1", File(dir, "m.webp").path); assertTrue(OwnCovers.moves(File(dir, "m.webp").readBytes())); assertFalse(OwnCovers.moves(byteArrayOf(1, 2, 3)))
        val at = File(dir, "playlist-covers"); val art = OwnCovers.keep(at, gif().inputStream(), ::stillOf); assertTrue(OwnCovers.file(art)!!.isFile); assertNotNull(OwnCovers.moving(art)); OwnCovers.drop(art); assertEquals(0, at.list()!!.size)
        assertEquals("This file isn't a picture", assertThrows(java.io.IOException::class.java) { OwnCovers.keep(at, "words".byteInputStream(), ::stillOf) }.message); val mine = File(dir, "mine.jpg").apply { writeText("x") }; OwnCovers.drop(mine.toURI().toString()); assertTrue("only its own files are deleted", mine.exists())
        Flip(b).use { f -> assertEquals(24, f.count); val a = f.next().use { it.encodeToData()!!.bytes }; assertTrue(f.ms in 70..100); repeat(12) { f.next().close() }; val c = f.next().use { it.encodeToData()!!.bytes }; assertFalse(a.contentEquals(c)); repeat(10) { f.next().close() }; assertArrayEquals("round again", a, f.next().use { it.encodeToData()!!.bytes }) } }
    @Test fun aPlaylistWearsIt() = runBlocking(Dispatchers.Main) { for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("desk", Form.Desk, 1300 to 860), Triple("tv", Form.Tv, 960 to 540))) { val a = app(f); val l = (0..7).map { song.copy(id = "l$it", title = listOf("Paper Boats", "Slow Garden", "Amber Road", "Night Market")[it % 4], art = cover(it)) }; val p = a.library.create("Night drive", l); a.library.create("Morning", l.drop(2))
        val art = OwnCovers.keep(File(a.platform.dir, OwnCovers.DIR), gif().inputStream(), a.platform::still); a.library.picture(p.id, art); a.nav.go(Page.OwnList(p.id)); val s = Scene(a, f, z.first, z.second)
        try { s.run(80); s.shot("cover-$n-open"); a.nav.go(Page.Mine); s.run(60); s.shot("cover-$n-library"); val back = Bbm(Player(f)); back.library.import(a.library.export()); assertEquals("the file is still here", art, back.library.data.value.playlists.first { it.name == "Night drive" }.art); val was = a.library.data.value; a.library.delete(p.id); a.library.undelete(was, setOf(p.id)); delay(UNDO + 2500); assertTrue("taken back with its picture", OwnCovers.file(art)!!.exists())
            a.library.delete(p.id); withTimeout(UNDO + 6000) { while (OwnCovers.file(art)!!.exists()) delay(20) }
            back.scope.cancel() } finally { s.sc.close(); a.scope.cancel() } } }
    @Test fun theWordsAndTheirMeaning() { val english = listOf("A boat of paper", "Water of the rain", "Come, let us go home", "The night is still young"); for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("tv", Form.Tv, 960 to 540))) scene(f, z.first, z.second) {
        withContext(Dispatchers.IO) { Translate.of(words, "en") { q, _ -> val l = q.lines(); "[[" + l.joinToString(",") { x -> "[\"" + english[words.lines.indexOfFirst { it.text == x }] + "\\n\"]" } + "],null,\"hi\"]" } }
        suspend fun says(own: Boolean, means: Boolean, shot: String) { run(50); assertEquals("$n $shot", own, text(words.lines[1].text)); assertEquals("$n $shot", means, text(english[1])); shot("lyrics-$n-$shot") }
        app.nav.side = "lyrics"; says(true, false, "original"); if (n == "phone") { press("Translation: Original"); assertTrue(text("Original and translation")); assertTrue(text("Translation only")); app.nav.back() }
        app.library.settings { it.copy(translate = true, translateTo = "en") }; says(true, true, "both"); app.library.settings { it.copy(translateOnly = true) }; says(false, true, "translation")
        app.library.settings { it.copy(translateOnly = false) } } }
}
