package app.bbmplay

import android.graphics.*
import android.os.Bundle
import android.util.SizeF
import android.view.*
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import app.bbmplay.audio.Repeat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The home screen widget in every size a launcher can give it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class WidgetTest {
    private val c = ApplicationProvider.getApplicationContext<BbmApplication>()
    private val density get() = c.resources.displayMetrics.density
    /** A loud cover: were it not darkened, white words on it could not be read. */
    private val picture = Bitmap.createBitmap(600, 420, Bitmap.Config.ARGB_8888).also { b -> val k = Canvas(b); k.drawColor(0xFFFFE94D.toInt()); val p = android.graphics.Paint(); p.color = 0xFFFF5A36.toInt(); k.drawCircle(420f, 130f, 150f, p); p.color = 0xFF1E63FF.toInt(); k.drawRect(90f, 230f, 330f, 420f, p); p.color = Color.WHITE; k.drawCircle(260f, 150f, 60f, p) }
    private val cover = Widget.cover("a", picture)
    private val song = Widget.Face("Tera Mera Viah", "Jass Manak", "Prada", playing = true, liked = true, mix = true, again = Repeat.One, at = 170_000, length = 197_000)
    private val long = song.copy(title = "A very long name of a song that no home screen has the room to show in full (Remastered)", artist = "One Artist, Another Artist, A Third One & The Whole Orchestra", liked = false, playing = false)
    private val station = Widget.Face("Radio Mirchi", "India • Kannada • Jazz", live = true, playing = true, more = false)
    private val idle = Widget.Face("1-wave", "Tap to continue", song = false)

    private fun show(w: Int, h: Int, f: Widget.Face, k: Widget.Cover? = cover): View {
        val px = { d: Int -> (d * density).toInt() }; val room = FrameLayout(c); val v = Widget.views(c, SizeF(w.toFloat(), h.toFloat()), f, k).apply(c, room); room.addView(v)
        room.measure(View.MeasureSpec.makeMeasureSpec(px(w), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(px(h), View.MeasureSpec.EXACTLY)); room.layout(0, 0, px(w), px(h)); return room
    }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun shown(v: View): Boolean = v.visibility == View.VISIBLE && (v.parent as? View)?.let(::shown) != false

    private val sizes = listOf(57 to 50, 80 to 90, 120 to 50, 170 to 80, 250 to 56, 360 to 90, 130 to 120, 170 to 190, 180 to 400, 250 to 110, 300 to 130, 356 to 160, 420 to 120, 230 to 130, 240 to 150, 250 to 180, 340 to 200, 356 to 244, 600 to 260, 356 to 340, 356 to 480, 700 to 500)

    private fun fits() { val wrong = ArrayList<String>(); fun assertTrue(what: String, ok: Boolean) { if (!ok) wrong += what }
        for ((name, face) in listOf("song" to song, "long" to long, "idle" to idle, "live" to song.copy(live = true, length = 0), "station" to station, "long station" to station.copy(title = long.title, artist = long.artist, more = true))) for ((w, h) in sizes) {
            val v = show(w, h, face, if (face.song) cover else null)
            val at = Rect(); val room = Rect(0, 0, v.width, v.height)
            for (x in all(v).filter { shown(it) && it.id != View.NO_ID }) {
                val what = "$name $w x $h ${runCatching { c.resources.getResourceEntryName(x.id) }.getOrDefault("?")}"
                at.set(0, 0, x.width, x.height); (v as ViewGroup).offsetDescendantRectToMyCoords(x, at); if (x.id == R.id.w_play) at.inset(x.width / 9, x.width / 9) // its glow may be cut, the button not
                assertTrue("$what lies at $at in $room", room.contains(at)); assertTrue("$what has no room: $at", !at.isEmpty || x is TextView && x.text.isEmpty())
                if (x is ImageButton) assertTrue("$what is too small to touch: ${x.width / density} x ${x.height / density}", x.width / density >= 31 && x.height / density >= 34)
                if (x is TextView && x.text.isNotEmpty()) assertTrue("$what is cut: ${x.height} of ${x.layout.height}", x.height >= x.layout.height)
                val p = x.parent as View; if (p !== v) if (x.id != R.id.w_play /* it glows past its row */) assertTrue("$what leaves its row: ${x.top}..${x.bottom} of ${p.height}", x.top >= 0 && x.bottom <= p.height && x.left >= 0 && x.right <= p.width)
            }
            assertTrue("play is always there", shown(v.findViewById(R.id.w_play)))
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }
    @Test fun everythingFitsInEverySize() = fits()
    @Test @Config(fontScale = 1.3f) fun everythingFitsWithLargeText() = fits()

    /** The widget of 2.0.17 was a small strip in the middle of an empty card. */
    @Test fun aLargerWidgetHasALargerCover() {
        fun cover(w: Int, h: Int) = show(w, h, song).findViewById<View>(R.id.w_art).let { it.height / density }
        assertTrue("${cover(356, 244)}", cover(356, 244) >= 95); assertTrue(cover(356, 270) > cover(356, 244) + 15); assertTrue(cover(356, 480) > 200)
    }
    /** The glass lets the wallpaper through, so it counts too. Small words are a little fainter than white. */
    @Test fun wordsCanBeReadOnAnyCoverAndAnyWallpaper() {
        fun over(top: Int, by: Float, under: Int) = Color.rgb((Color.red(top) * by + Color.red(under) * (1 - by)).toInt(), (Color.green(top) * by + Color.green(under) * (1 - by)).toInt(), (Color.blue(top) * by + Color.blue(under) * (1 - by)).toInt())
        fun apart(a: Int, b: Int) = (Color.luminance(a) + 0.05) / (Color.luminance(b) + 0.05)
        val covers = listOf(Color.WHITE, Color.YELLOW, Color.CYAN, Color.MAGENTA, Color.GREEN, Color.RED, Color.BLUE, Color.BLACK).map { k -> Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888).apply { eraseColor(k) } } + picture + Widget.station("s", "Radio Mirchi", null).picture
        for (g in covers.map(Widget::glow)) for (x in 0 until g.width step 7) for (y in 0 until g.height step 7) for (wall in listOf(Color.WHITE, Color.GRAY, Color.BLACK)) {
            val glass = over(g.getPixel(x, y), Widget.GLASS, wall); assertTrue("${apart(over(Color.WHITE, 0.85f, glass), glass)}", apart(over(Color.WHITE, 0.85f, glass), glass) >= 4.5)
        }
    }
    @Test fun aStationHasAPictureStarAndNoTime() {
        val tiny = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        for (mark in listOf(null, tiny, picture)) for (name in listOf("Radio Mirchi", "नमस्ते रेडियो", "📻", "")) assertEquals(420, Widget.station("s", name, mark).picture.width)
        val v = show(356, 244, station, Widget.station("s", "Radio Mirchi", null)); fun on(id: Int) = v.findViewById<View>(id)?.let(::shown) == true
        assertTrue(on(R.id.w_live) && on(R.id.w_dial) && on(R.id.w_like)); assertFalse(on(R.id.w_time) || on(R.id.w_next) || on(R.id.w_mix) || on(R.id.w_ahead)); assertEquals("ON AIR", v.findViewById<TextView>(R.id.w_live).text.toString())
        assertEquals("Keep this station", v.findViewById<View>(R.id.w_like).contentDescription); assertEquals("Remove from your stations", show(356, 244, station.copy(liked = true)).findViewById<View>(R.id.w_like).contentDescription)
        assertEquals("LIVE", show(356, 244, station.copy(playing = false)).findViewById<TextView>(R.id.w_live).text.toString()); assertTrue(show(356, 244, station.copy(more = true)).findViewById<View>(R.id.w_next).let(::shown))
        assertEquals("Live • India • Kannada • Jazz", show(250, 56, station).findViewById<TextView>(R.id.w_artist).text.toString())
        assertFalse(show(356, 244, song).let { it.findViewById<View>(R.id.w_live).let(::shown) || it.findViewById<View>(R.id.w_dial).let(::shown) })
    }
    /** The play button wears the accent of the settings, and its sign can be seen on both ends of the colour. */
    @Test fun theButtonGlowsInTheAccent() {
        for (a in app.bbmplay.ui.Accents.map { it.key } + listOf(null, app.bbmplay.ui.MONO, 0xFF00FFFF, 0xFF101010)) {
            val (from, to, ink) = Widget.glowing(a); for (k in listOf(from, to)) { val l = listOf(Color.luminance(k), Color.luminance(ink)).sorted(); assertTrue("$a ${(l[1] + 0.05) / (l[0] + 0.05)}", (l[1] + 0.05) / (l[0] + 0.05) >= 3) }
        }
        fun middle(a: Long?) = (show(356, 244, song.copy(accent = a)).findViewById<ImageButton>(R.id.w_play).drawable as android.graphics.drawable.BitmapDrawable).bitmap.let { it.copy(Bitmap.Config.ARGB_8888, false).getPixel(it.width / 2, it.height * 3 / 4) }
        assertNotEquals(middle(null), middle(0xFF0B79D0)); assertTrue(Color.blue(middle(0xFF0B79D0)) > Color.red(middle(0xFF0B79D0))); assertTrue(Color.red(middle(null)) > Color.green(middle(null)))
    }
    @Test fun knowsItsSizes() {
        val o = Bundle(); assertEquals(1, Widget.sizes(o).size); assertEquals(1, Widget.sizes(null).size)
        o.putInt("appWidgetMinWidth", 300); o.putInt("appWidgetMaxWidth", 620); o.putInt("appWidgetMinHeight", 110); o.putInt("appWidgetMaxHeight", 244)
        assertEquals(listOf(SizeF(300f, 244f), SizeF(620f, 110f)), Widget.sizes(o))
        o.putParcelableArrayList("appWidgetSizes", arrayListOf(SizeF(356f, 244f), SizeF(340f, 200f), SizeF(356f, 244f))); assertEquals(listOf(SizeF(356f, 244f), SizeF(340f, 200f)), Widget.sizes(o))
        Widget.views(c, o, song, cover).apply(c, FrameLayout(c))
    }
    @Test fun buttonsSayWhatTheyDo() {
        val v = show(356, 480, song); fun says(id: Int) = v.findViewById<View>(id).contentDescription
        assertEquals("Pause", says(R.id.w_play)); assertEquals("Remove from liked songs", says(R.id.w_like)); assertEquals("Repeating one song", says(R.id.w_again))
        for (id in listOf(R.id.w_play, R.id.w_prev, R.id.w_next, R.id.w_back, R.id.w_ahead, R.id.w_like, R.id.w_mix, R.id.w_again)) assertTrue(v.findViewById<View>(id).hasOnClickListeners())
        assertEquals("Play", show(356, 244, idle, null).findViewById<View>(R.id.w_play).contentDescription)
    }
}
