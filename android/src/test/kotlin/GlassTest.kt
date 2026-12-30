package app.bbmplay

import android.graphics.Bitmap
import android.view.PixelCopy
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.bbmplay.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The smoked bar as Android's own renderer draws it, blur and lens included. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class GlassTest {
    init { System.setProperty("robolectric.pixelCopyRenderMode", "hardware"); Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm
    private fun pass(ms: Long) { rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(60) }
    private fun cover(i: Int): String { val b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.HSVToColor(floatArrayOf(i * 60f, 0.85f, 0.95f))); c.drawCircle(280f, 130f, 70f, android.graphics.Paint().apply { color = -1 }); return File(rule.activity.cacheDir, "c$i.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }.let { "file://" + it.path } }
    private fun snap(n: String): Bitmap { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); var got = -1; PixelCopy.request(rule.activity.window, b, { got = it }, android.os.Handler(android.os.Looper.getMainLooper())); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals(PixelCopy.SUCCESS, got); File(System.getProperty("java.io.tmpdir"), "bbm-glass-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }; return b }
    @Test fun inEveryTheme() { Assume.assumeTrue(app.platform.form == Form.Phone); org.robolectric.Shadows.shadowOf(rule.activity.application).declareComponentUnbindable(android.content.ComponentName(rule.activity, PlayService::class.java))
        assertNotNull("the lens compiles", app.platform.lens()); val l = List(24) { Track("s$it", "Golden Hour $it", listOf(Ref("Singer $it")), null, cover(it % 6), 200) }; app.library.settings { it.copy(welcomed = true, updates = false, glass = false) }
        rule.runOnUiThread { l.reversed().forEach { app.library.like(it) }; app.player.play(l, 1); app.nav.go(Page.Mine2("liked")) }; pass(2500)
        for (look in listOf(Look.Light, Look.Dark, Look.Black)) { app.library.settings { it.copy(look = look) }; pass(1500); val b = snap("$look"); val y = b.height - 2 * 32; val s = (60 until b.width - 60 step 5).map { android.graphics.Color.luminance(b.getPixel(it, y - 22)) }.sorted(); assertTrue("$look: signs stay readable, ${s[s.size / 2]}", (if (look == Look.Light) (s[s.size / 2] + 0.05f) / 0.055f else 1.05f / (s[s.size / 2] + 0.05f)) >= 3f); assertTrue("$look: the page shines through", s.last() - s.first() > 0.01f) } }
}
