package app.bbmplay

import app.bbmplay.data.YtMusic
import app.bbmplay.ui.*
import coil3.*
import coil3.request.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Covers are as sharp as the place they are shown in, whatever the server has. */
class CoverTest {
    private val cover = "https://yt3.googleusercontent.com/xe9bE6n-eibnXPIlc-UEemlqsMMcz-S100IjrclFeaKrw1ATP9rbPrNy9jLA1zA02Zc-3YAFROuNEFKA=w544-h544-l90-rj"
    private fun clip(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg?sqp=x"
    @Test fun stepsNeverFallShort() { for (px in 1..2880) assertTrue("$px", Covers.step(px) * 1.02f >= px); assertEquals(2880, Covers.step(5000)) }
    @Test fun theWideFormOfAVideoComesFirst() { assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", YtMusic.ways(clip("dQw4w9WgXcQ"), 1200).first()); assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", YtMusic.ways(clip("dQw4w9WgXcQ"), 1200).last()); assertTrue(YtMusic.ways(cover, 1200).single().contains("=w1200-h1200-l95")) }
    private fun picture(f: File, rgb: Int) = f.apply { parentFile.mkdirs(); javax.imageio.ImageIO.write(java.awt.image.BufferedImage(90, 90, java.awt.image.BufferedImage.TYPE_INT_RGB).apply { for (x in 0 until 90) for (y in 0 until 90) setRGB(x, y, rgb) }, "jpg", this) }
    private fun folder() = File(System.getProperty("java.io.tmpdir"), "covers${System.nanoTime()}")
    @Test fun aClearedCoverIsTakenOutOfItsFileAgain() { val d = folder(); val jpg = picture(File(d, "in/x.jpg"), 0xA04020); val song = File(d, "in/song.mp3")
        assertEquals(0, ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error", "-f", "lavfi", "-i", "sine=d=1", "-i", jpg.path, "-map", "0:a", "-map", "1:v", "-c:v", "copy", song.path).inheritIO().start().waitFor())
        val own = app.bbmplay.audio.OwnFiles(File(d, "cache")) { a, _ -> ProcessBuilder(listOf("ffmpeg") + a).start() }; val f = app.bbmplay.audio.OwnFiles.Found(song.path, song.name, song.lastModified(), { song.path })
        fun pic(t: app.bbmplay.data.Track) = File(java.net.URI(t.art!!))
        try { runBlocking { val first = pic(own.read(listOf(f), "own.json").single()); assertTrue(first.delete()); assertTrue(pic(own.read(listOf(f), "own.json").single()).length() > 0) } } finally { d.deleteRecursively() } }
    /** Needs the network. */
    @Test fun whatArrivesIsSharp() = runBlocking<Unit> { val d = File(System.getProperty("java.io.tmpdir"), "covers${System.nanoTime()}"); val p = Shots.Fake(Form.Desk, d); val c = PlatformContext.INSTANCE; pictures(p, 64L shl 20); val l = SingletonImageLoader.get(c)
        suspend fun size(url: String, px: Int): Pair<Int, Int> { val r = l.execute(ImageRequest.Builder(c).data(url).size(px).scale(coil3.size.Scale.FILL).build()); assertTrue("$url: ${(r as? ErrorResult)?.throwable}", r is SuccessResult); val i = r.image!!; println("asked $px, got ${i.width} x ${i.height}"); return i.width to i.height }
        for (px in listOf(56, 500, 1100, 2000)) size(cover, px).let { assertTrue("$px: $it", it.first >= px && it.second >= px) }
        size(clip("dQw4w9WgXcQ"), 700).let { assertTrue("$it", minOf(it.first, it.second) >= 700) } // was 360 with black bars
        size(clip("jNQXAC9IVRw"), 1000).let { assertTrue("$it", it.second >= 360) } // an old one that exists only small; and it has no bars
        assertFalse(Covers.barred(clip("jNQXAC9IVRw"))); assertNotNull(Covers.held(cover)); d.deleteRecursively() }
}
