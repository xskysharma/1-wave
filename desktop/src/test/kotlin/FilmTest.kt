package app.bbmplay

import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.*
import kotlin.math.*

/** The video of a song, from the list of what there is to the picture on the screen. Songs, videos and their server are made here. SHOTS=folder keeps the pictures. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class FilmTest {
    private val dir = kotlin.io.path.createTempDirectory("film").toFile()
    /** The one that travels with the app can be tried here too. */ private val tool = System.getenv("FILM_FFMPEG") ?: "ffmpeg"
    private fun ffmpeg(vararg a: String) { val p = ProcessBuilder(listOf("ffmpeg", "-y", "-loglevel", "error", "-nostdin") + a).redirectErrorStream(true).start(); val said = p.inputStream.readBytes().decodeToString(); assertEquals(said, 0, p.waitFor()) }

    // ---- choosing
    @Test fun theRightPictureIsChosen() { fun f(c: String, h: Int, fps: Int = 30, k: Int = 1000) = Streams.film("$c$h$fps", c, 0, h, fps, k)!!
        val l = listOf(f("vp09.00.40.08", 1080), f("avc1.640028", 1080), f("av01.0.08M.08", 1080), f("vp9", 720), f("vp9", 720, 60), f("avc1.4d401f", 360))
        assertEquals("vp972030", Streams.chooseFilm(l, 720, listOf("VP9", "H264"))!!.url); assertEquals("H264", Streams.chooseFilm(l, 1080, listOf("H264", "VP9"))!!.codec); assertEquals(360, Streams.chooseFilm(l, 360, listOf("H264"))!!.height); assertEquals("none larger", 1080, Streams.chooseFilm(l, 2160, listOf("VP9"))!!.height); assertNull(Streams.chooseFilm(l, 720, listOf("other")))
        assertNull("ten bits", Streams.film("u", "vp09.02.51.10", 0, 1080, 30, 1)); assertNull("a sheet of small pictures", Streams.film("u", "none", 0, 90, 1, 1)) }
    @Test fun theSecondReaderBringsBoth() { val l = parseReader("""noise
{"formats":[{"url":"https://a/1","protocol":"https","acodec":"opus","vcodec":"none","abr":128.4},{"url":"https://a/2","protocol":"https","acodec":"none","vcodec":"vp9","width":1920,"height":800,"fps":25,"vbr":900},{"url":"https://a/3","protocol":"https","acodec":"none","vcodec":"vp09.02.51","height":1080,"dynamic_range":"HDR10"},{"url":"https://a/4","protocol":"m3u8_native","acodec":"none","vcodec":"avc1","height":720}]}""")
        assertEquals(listOf("https://a/1", "https://a/2"), l.map { it.url }); assertEquals(listOf(0, 800), l.map { it.height }); assertEquals(1920, l[1].width); assertEquals(25, l[1].fps) }
    @Test fun theOfficialVideoComesFirst() { val t = Track("s", "Neon Rivers", listOf(Ref("The Lanterns")), seconds = 200); fun v(n: String, by: String = "The Lanterns", s: Int = 215, own: Boolean = false) = Track(n, n, listOf(Ref(by)), seconds = s) to own
        val l = Clips.rank(t, listOf(v("Neon Rivers (Lyrics)"), v("Neon Rivers live in Delhi"), v("Neon Rivers (Official Video)", own = true), v("Paper Boats"), v("Neon Rivers reaction", "Somebody"), v("Neon Rivers 1 hour", s = 3600)))
        assertEquals("Neon Rivers (Official Video)", l.first().id); assertTrue(l.none { it.id in listOf("Paper Boats", "Neon Rivers reaction", "Neon Rivers 1 hour") }) }

    // ---- showing
    /** Every picture of this film is as bright as its second says, so that a picture can be asked for its time. */
    private val ruler by lazy { File(dir, "ruler.webm").also { ffmpeg("-f", "lavfi", "-i", "color=c=black:s=160x90:r=30:d=40,geq=lum='16+5*floor(T)':cb=128:cr=128", "-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8", "-b:v", "300k", "-g", "60", it.path) } }
    private fun second(i: org.jetbrains.skia.Image) = org.jetbrains.skia.Bitmap.makeFromImage(i).use { ((it.getColor(80, 45) and 255) * 219 / 255f / 5).roundToInt() }
    private fun reel(laps: List<Lap>, at: () -> Long, on: () -> Boolean = { true }) = Projector(tool, { ruler.path }, laps, 160, 90, 30, at, on) { fail("it could not be shown") }
    @Test fun theFilmStaysWithTheSong() { ruler; val t0 = System.nanoTime(); var add = 3_500L; val at = { (System.nanoTime() - t0) / 1_000_000 + add }; val p = reel(listOf(Lap(0, 2_000), Lap(9_000, 12_000)), at); val off = ArrayList<Long>(); val got = ArrayList<Pair<Long, Int>>()
        try { fun watch(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { p.step(); p.image?.let { got += at() to second(it) }; Thread.sleep(8) } }
            watch(3_000); val jump = got.size; add += 700; watch(3_500) // Over the cut at nine seconds.
            assertTrue("pictures came", jump > 60 && got.size > jump + 60)
            fun wrong(l: List<Pair<Long, Int>>) = l.count { (a, s) -> val w = if (a >= 9_000) a + 12_000 else a + 2_000; abs(w - (s * 1000L + 500)) > 620 }
            // A moment after the start and after each jump is allowed to be spent on loading.
            val calm = got.take(jump).filter { it.first > got[0].first + 900 }; assertTrue("before: ${wrong(calm)} of $jump", calm.size > 40 && wrong(calm) == 0); val tail = got.drop(jump).filter { it.first > 9_150 }; assertTrue("${tail.filter { wrong(listOf(it)) > 0 }}", tail.size > 30 && wrong(tail) == 0) } finally { p.close() }; assertNull(p.image) }
    @Test fun pausedItShowsTheVeryPicture() { ruler; var at = 20_300L; val p = reel(listOf(Lap(0, 0)), { at }, { false }); fun wait(s: Int) { val end = System.nanoTime() + 6_000_000_000; while (System.nanoTime() < end && p.image?.let(::second) != s) { p.step(); Thread.sleep(10) }; assertEquals(s, p.image?.let(::second)) }
        try { wait(20); at = 5_400; wait(5); at = 33_500; wait(33); repeat(40) { p.step(); Thread.sleep(5) }; assertEquals(33, second(p.image!!)) } finally { p.close() } }
    @Test fun beforeItBeginsThereIsNothing() { ruler; var at = 1_000L; val p = reel(listOf(Lap(0, -4_000)), { at }); try { repeat(80) { p.step(); Thread.sleep(10) }; assertNull(p.image); at = 4_050; val end = System.nanoTime() + 5_000_000_000; while (p.image == null && System.nanoTime() < end) { p.step(); Thread.sleep(8) }; assertEquals(0, second(p.image!!)) } finally { p.close() } }

    // ---- the whole way
    private val rate = 11_025
    private fun music(seconds: Int, seed: Int): FloatArray { val r = java.util.Random(seed.toLong()); val o = FloatArray(seconds * rate); var i = 0
        while (i < o.size) { val n = (rate * (0.18 + r.nextDouble() * 0.3)).toInt(); val f = List(4) { 110.0 * 2.0.pow(r.nextInt(48) / 12.0) }; for (k in 0 until min(n, o.size - i)) { val t = k / rate.toDouble(); o[i + k] = (f.sumOf { 0.1 * sin(2 * PI * it * t) } * exp(-2.0 * t) + (r.nextDouble() - 0.5) * 0.25 * exp(-30.0 * t)).toFloat() }; i += n }
        return o }
    private fun sound(name: String, x: FloatArray) { val raw = File(dir, "$name.raw"); java.nio.ByteBuffer.allocate(x.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).also { b -> x.forEach(b::putFloat) }.let { raw.writeBytes(it.array()) }; ffmpeg("-f", "f32le", "-ar", "$rate", "-ac", "1", "-i", raw.path, "-c:a", "libopus", "-b:a", "64k", File(dir, "$name.opus").path); raw.delete() }
    private val server by lazy { HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply { executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }; createContext("/") { x -> val f = File(dir, x.requestURI.path.drop(1)); if (!f.isFile) { x.sendResponseHeaders(404, -1); x.close(); return@createContext }; val r = x.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.split('-'); val from = r?.get(0)?.toLongOrNull() ?: 0; val to = r?.getOrNull(1)?.toLongOrNull()?.coerceAtMost(f.length() - 1) ?: (f.length() - 1)
        x.responseHeaders.add("Accept-Ranges", "bytes"); if (r != null) x.responseHeaders.add("Content-Range", "bytes $from-$to/${f.length()}"); x.sendResponseHeaders(if (r != null) 206 else 200, to - from + 1); runCatching { x.responseBody.use { o -> java.io.RandomAccessFile(f, "r").use { it.seek(from); val b = ByteArray((to - from + 1).toInt()); it.readFully(b); o.write(b) } } } }; start() } }
    private val made by lazy { val song = music(100, 1); sound("song", song); sound("clip", music(14, 2) + song); sound("other", music(114, 7))
        ffmpeg("-f", "lavfi", "-i", "gradients=s=640x360:r=25:d=60:speed=0.03:c0=0x0b1026:c1=0x7a2cff:c2=0xff3d8b:c3=0xffb347:n=4:seed=4", "-vf", "drawbox=x='mod(t*60,700)-40':y=210:w=70:h=70:color=white@0.35:t=fill", "-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8", "-b:v", "700k", File(dir, "clip.webm").path)
        "http://127.0.0.1:${server.address.port}" }
    private inner class Player(form: Form, val base: Shots.Fake = Shots.Fake(form, File(dir, "app-${System.nanoTime()}"))) : Platform by base { lateinit var real: FfmpegEngine
        override val films = listOf("VP9", "H264"); override val picks get() = form != Form.Tv; val wideAt = ArrayList<Boolean>(); override fun wide(on: Boolean) { wideAt += on }
        override val reader: suspend (String) -> List<Stream> = { id -> val n = if (id == "song1") "song" else if (id == "clip1") "clip" else "other"; listOf(Stream("$made/$n.opus", "Opus", 64)) + if (id == "clip1") listOf(Streams.film("$made/clip.webm", "vp9", 640, 360, 25, 700)!!) else emptyList() }
        override fun engine(cache: SongCache, key: (Track) -> String): Engine { real = FfmpegEngine(tool, cache, key); val m = base.mute; return object : Engine by m { override fun whole(p: Playable) = real.whole(p) } }
        @Composable override fun Film(show: Cinema.Show, modifier: Modifier, ready: () -> Unit) = FilmScreen(tool, show, modifier, ready)
        override fun still(picture: ByteArray, side: Int) = stillOf(picture, side); @Composable override fun Moving(file: File, modifier: Modifier) = MovingPicture(file, modifier) }
    private fun cover(i: Int) = File(dir, "cover-$i.png").also { if (!it.exists()) ffmpeg("-f", "lavfi", "-i", "gradients=s=600x600:d=1:c0=0x${listOf("ff8a5c", "3d5afe", "1de9b6", "ffd54f")[i % 4]}:c1=0x${listOf("5b2a86", "0b132b", "004d40", "bf360c")[i % 4]}:seed=${i + 1}", "-frames:v", "1", it.path) }.toURI().toString()
    private val song = Track("song1", "Neon Rivers", listOf(Ref("The Lanterns", "UC1")), Ref("First Light"), seconds = 100, source = Source.YouTube)
    private fun app(form: Form, look: Look = Look.Dark): Bbm { made; YtMusic.region = "IN"; YtMusic.language = "en"; val a = Bbm(Player(form)); hold("home:IN:en:null", Feed(emptyList())); hold("explore:IN:en", Feed(emptyList())); a.library.settings { it.copy(welcomed = true, updates = false, look = look) }
        a.cinema.offered = true; a.cinema.seek = { listOf(Track("clip9", "Neon Rivers live", listOf(Ref("The Lanterns")), seconds = 114), Track("clip1", "Neon Rivers (Official Video)", listOf(Ref("The Lanterns")), seconds = 114)) }; return a }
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

    @Test fun fromTheSongToItsVideoAndBack() { for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("desk", Form.Desk, 1300 to 860))) scene(f, z.first, z.second) { val m = (app.platform as Player).base.mute; shot("video-$n-0-song"); press("Video"); assertTrue(app.cinema.on); if (n == "phone") shot("video-$n-1-looking")
        until("the video is found") { app.cinema.show != null }; val s = app.cinema.show!!; assertEquals("the live one was refused by its sound", "clip1", s.clip); assertTrue("${s.laps}", abs(s.laps.single().shift - 14_000) < 60)
        until("its picture is there") { app.cinema.films.size > 0 }; run(150); shot("video-$n-2-video"); assertEquals("the music went on where it was", 30_000, m.at); assertTrue(app.player.state.value.playing)
        press("Full screen"); assertTrue(app.cinema.full); run(100); assertEquals(true, (app.platform as Player).wideAt.last()); shot("video-$n-3-full"); assertTrue(named("Pause").isNotEmpty())
        assertTrue(app.nav.back()); run(); assertFalse("back leads out of the film", app.cinema.full); assertTrue("and not out of the player", app.nav.open); assertEquals(false, (app.platform as Player).wideAt.last())
        press("Song"); assertFalse(app.cinema.on); assertNull(app.cinema.show); assertEquals(30_000, m.at) } }
    @Test fun onItsSideAndOnATelevision() { scene(Form.Phone, 915, 412) { app.cinema.toggle(); app.library.settings { it.copy(letters = Letters.Both) }; until("found") { app.cinema.show != null }; run(120); shot("video-side-stage"); app.cinema.full = true; run(120); shot("video-side-full") }
        scene(Form.Tv, 960, 540) { shot("video-tv-0"); press("Video"); assertTrue(app.cinema.full); until("found") { app.cinema.show != null }; run(150); shot("video-tv-full"); assertTrue(app.nav.back()); run(100); shot("video-tv-stage"); press("Back to the song"); assertFalse(app.cinema.on) } }
    @Test fun aSongWithoutVideoSaysSo() = scene(Form.Phone, 412, 915, Look.Light) { app.cinema.seek = { emptyList() }; press("Video", 2); until("it says so") { text("No video found for this song") }; shot("video-phone-none"); assertTrue(app.player.state.value.playing); press("Song"); assertFalse(app.cinema.on) }

    /** Videos are not offered for now: no button, no line in the menu of the song, and nothing is looked for. */
    @Test fun withoutTheOfferThereIsNoTrace() { for ((n, f, z) in listOf(Triple("phone", Form.Phone, 412 to 915), Triple("side", Form.Phone, 915 to 412), Triple("desk", Form.Desk, 1300 to 860), Triple("tv", Form.Tv, 960 to 540))) { var asked = 0; runBlocking(Dispatchers.Main) { val a = app(f); a.cinema.offered = false; a.cinema.seek = { asked++; emptyList() }; a.start(); a.nav.show(); val s = Scene(a, f, z.first, z.second)
        try { s.run(40); s.shot("plain-$n"); for (x in listOf("Video", "Watch the video", "Full screen")) assertTrue("$n $x", s.named(x).isEmpty() && !s.text(x)); assertTrue(s.text("Neon Rivers")); a.cinema.toggle(); s.run(40); assertFalse(a.cinema.on); assertFalse(a.cinema.looking); assertFalse(s.text("Looking for the video"))
            if (n == "phone") { s.press("More"); assertFalse(s.text("Watch the video")); s.shot("plain-menu") } } finally { s.sc.close(); a.scope.cancel() } }; assertEquals("nothing is looked for", 0, asked) } }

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
        app.library.settings { it.copy(translateOnly = false) }; app.nav.side = "cover"; app.cinema.toggle(); until("found") { app.cinema.show != null }; app.cinema.full = true; run(60); assertTrue("under the film too", text(words.lines[0].text) && text(english[0])); shot("lyrics-$n-film") } }
}
