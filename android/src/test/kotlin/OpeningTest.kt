package app.bbmplay

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

/** The start picture of Android: the logo with its name, whole and in its colours. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class OpeningTest {
    private val c get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun drawn(id: Int, w: Int, h: Int, name: String): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> c.getDrawable(id)!!.apply { setBounds(0, 0, w, h); draw(Canvas(b)) }; File(System.getProperty("java.io.tmpdir"), "bbm-android-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun Bitmap.count(f: (Int) -> Boolean): Int { val p = IntArray(width * height); getPixels(p, 0, width, 0, 0, width, height); return p.count(f) }
    private fun violet(p: Int) = Color.alpha(p) > 200 && Color.red(p) > 150 && Color.blue(p) > 230 && Color.green(p) < 160
    private fun white(p: Int) = p == Color.WHITE

    @Test fun theSignStandsInTheMiddle() { val b = drawn(R.drawable.opening, 822, 1782, "opening"); assertTrue(b.count(::violet) > 5000); assertTrue(b.count(::white) > 2000); assertEquals(0xFF0B090B.toInt(), b.getPixel(4, 4)); assertEquals(0xFF0B090B.toInt(), b.getPixel(411, 1700)) }
    @Test fun theWordsStandBelowTheMark() { val b = drawn(R.drawable.opening_words, 400, 160, "opening-words"); assertTrue(b.count(::white) > 1000); assertEquals(0, Color.alpha(b.getPixel(2, 2))) }
    @Test fun theSystemShowsTheWords() { val v = c.obtainStyledAttributes(R.style.App, intArrayOf(android.R.attr.windowSplashScreenBrandingImage)); assertEquals(R.drawable.opening_words, v.getResourceId(0, 0)); v.recycle() }
}
