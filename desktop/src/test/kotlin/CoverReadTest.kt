package app.bbmplay

import app.bbmplay.data.*
import app.bbmplay.ui.*
import coil3.*
import coil3.request.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The covers of songs on this device. By its name this also runs on real Windows, where the addresses of files look different. */
class CoverReadTest {
    private fun picture(f: File, rgb: Int) = f.apply { parentFile.mkdirs(); javax.imageio.ImageIO.write(java.awt.image.BufferedImage(90, 90, java.awt.image.BufferedImage.TYPE_INT_RGB).apply { for (x in 0 until 90) for (y in 0 until 90) setRGB(x, y, rgb) }, "jpg", this) }
    private fun loaded(d: File, kept: KeptCovers? = null, f: suspend (ImageLoader) -> Unit) = runBlocking { SingletonImageLoader.reset(); pictures(Shots.Fake(Form.Desk, d), 64L shl 20, kept); try { f(SingletonImageLoader.get(PlatformContext.INSTANCE)) } finally { SingletonImageLoader.reset(); d.deleteRecursively() } }
    private suspend fun ImageLoader.ask(url: String, px: Int = 300) = execute(ImageRequest.Builder(PlatformContext.INSTANCE).data(url).size(px).build())
    private fun folder() = File(System.getProperty("java.io.tmpdir"), "covers${System.nanoTime()}")
    /** On Windows every file has a colon in its address ("file:/C:/Users/…"), and none of the covers in the user's own and downloaded files was shown. */
    @Test fun coversOnADriveAreShown() { val d = folder(); val windows = File.separatorChar == '\\'
        loaded(d) { l -> assertEquals(emptyList<String>(), listOf("a.jpg", "Ünal – 100% #1.jpg", if (windows) "b.jpg" else "C:/Users/b.jpg").filter { l.ask(picture(File(d, it), 0x3080C0).toURI().toString()) !is SuccessResult }) } }
    @Test fun aDownloadedSongKeepsItsCoverWithoutANetwork() { val d = folder(); val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("localhost", 0), 0); val b = picture(File(d, "x.jpg"), 0x20A040).readBytes()
        s.createContext("/") { x -> x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }; s.start(); val at = "http://localhost:${s.address.port}/song.jpg"; val kept = KeptCovers(File(d, "kept"))
        try { runBlocking { assertTrue(kept.keep("$at?v=1")) } } finally { s.stop(0) }
        val again = KeptCovers(File(d, "kept")); runBlocking { again.open() }
        loaded(d, again) { l -> for (px in listOf(100, 1200)) assertTrue("$px", l.ask(at, px) is SuccessResult); assertTrue(l.ask(at.replace("song", "other")) is ErrorResult)
            val t = Track("a", "A", art = at); again.drop(at, listOf(t)); assertNotNull(again.of(at)); again.drop(at, emptyList()); assertNull(again.of(at)); assertEquals(0, File(d, "kept").list()!!.size) } }
}
