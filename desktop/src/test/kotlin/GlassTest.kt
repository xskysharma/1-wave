package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File

/** The bar of clear glass: the same in every theme, with what lies behind it in sight, on every page and in every size. SHOTS=folder draws the pictures of every state as well. */
class GlassTest {
    private class Glass(form: Form, dir: File) : Shots.Base(form, dir) { override fun lens() = bend() }
    private val keep = System.getenv("SHOTS")?.let { File(it).apply { mkdirs() } }
    private val dir = File("build/glass${System.nanoTime()}").apply { mkdirs() }
    /** Covers in loud colours, with words on them. */
    private fun cover(i: Int): String { val b = BufferedImage(544, 544, BufferedImage.TYPE_INT_RGB); val g = b.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.paint = GradientPaint(0f, 0f, Color.getHSBColor(i * 0.17f, 0.85f, 0.95f), 544f, 544f, Color.getHSBColor(i * 0.17f + 0.25f, 0.9f, 0.55f)); g.fillRect(0, 0, 544, 544); g.color = Color.WHITE; g.fillOval(300, 60 + 30 * (i % 4), 180, 180); g.font = Font(Font.SANS_SERIF, Font.BOLD, 90); g.drawString("COVER $i", 30, 440); g.dispose()
        return File(dir, "c$i.png").also { javax.imageio.ImageIO.write(b, "png", it) }.toURI().toString() }
    private class Stage(val app: Bbm, val scene: ImageComposeScene, val density: Float) { var t = 0L
        suspend fun run(n: Int) = repeat(n) { t += 16_666_667; scene.render(t).close(); delay(3) }
        suspend fun drag(a: Offset, b: Offset, n: Int = 14, release: Boolean = true) { scene.sendPointerEvent(PointerEventType.Press, a, type = PointerType.Touch); run(1); for (i in 1..n) { scene.sendPointerEvent(PointerEventType.Move, a + (b - a) * (i / n.toFloat()), type = PointerType.Touch); run(1) }; if (release) lift(b) }
        fun lift(b: Offset) = scene.sendPointerEvent(PointerEventType.Release, b, type = PointerType.Touch) }
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    private fun on(w: Int, h: Int, density: Float, form: Form = Form.Phone, look: Look = Look.Dark, plays: Boolean = true, set: (Settings) -> Settings = { it }, f: suspend (Stage) -> Unit) = runBlocking(Dispatchers.Main) {
        val app = Bbm(Glass(form, File(dir, "a${System.nanoTime()}"))); val l = List(24) { Track("s$it", listOf("Midnight Drive", "Golden Hour", "Paper Planes", "Neon Rain")[it % 4], listOf(Ref("Singer ${it + 1}")), null, cover(it % 6), 200) }
        app.library.settings { set(it.copy(welcomed = true, updates = false, look = look)) }; l.reversed().forEach { app.library.like(it) }; if (plays) app.player.play(l, 1, "Try")
        val sc = ImageComposeScene((w * density).toInt(), (h * density).toInt(), Density(density), coroutineContext = Dispatchers.Main) { BbmApp(app, form) }
        val s = Stage(app, sc, density); try { s.run(30); f(s) } finally { sc.close(); app.scope.cancel() }; Unit }
    private fun Stage.shot(name: String) = scene.render(t).let { i -> keep?.let { File(it, "$name.png").writeBytes(i.encodeToData()!!.bytes) }; i.toComposeImageBitmap().toPixelMap().also { _ -> i.close() } }
    private suspend fun Stage.liked() { app.nav.go(Page.Mine2("liked")); run(60); delay(300); run(20) }

    /** The bar over covers and titles, cut as the picture it was made after. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun asInThePicture() = runBlocking(Dispatchers.Main) { org.junit.Assume.assumeNotNull(keep); val app = Bbm(Glass(Form.Phone, File(dir, "p"))); val sc = ImageComposeScene(736, 204, Density(736 / 412f), coroutineContext = Dispatchers.Main) { Reference(app, List(4) { cover(it + 1) }, photo = System.getenv("SCENE")?.let { File(it).toURI().toString() }) }
        val s = Stage(app, sc, 736 / 412f); s.run(30); delay(600); s.run(20); s.shot("reference"); sc.close(); app.scope.cancel(); Unit }
    private val Grounds = listOf(Triple("Light", Look.Light, null), Triple("Cream", Look.Light, androidx.compose.ui.graphics.Color(0xFFF4ECDC)), Triple("Mist", Look.Light, androidx.compose.ui.graphics.Color(0xFFE4ECF7)), Triple("Dark", Look.Dark, null), Triple("Black", Look.Black, null))
    /** On nothing but the page's own colour, the brightest there is included: signs, also in the lit capsule, and words. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun readableOverAnyPage() = runBlocking(Dispatchers.Main) { for ((name, look, ground) in Grounds + Triple("White", Look.Light, androidx.compose.ui.graphics.Color.White)) { val app = Bbm(Glass(Form.Phone, File(dir, "r$name"))); app.library.settings { it.copy(look = look) }; app.player.play(List(2) { Track("r$it", "A", listOf(Ref("B")), null, null, 200) }, 0)
        val sc = ImageComposeScene(824, 340, Density(2f), coroutineContext = Dispatchers.Main) { Reference(app, emptyList(), true, ground) }; val s = Stage(app, sc, 2f); s.run(45); val m = s.shot("plain-$name"); fun against(x: Int, y: Int) = readable(light(m[x, y]), look == Look.Light)
        // Lowest over small patches: a letter of the page that shines through may stand anywhere.
        fun least(xs: IntRange, y: Int) = xs.step(3).minOf { against(it, y) }
        val capsule = least(65..90, 214); val sign = least(400..450, 214); val words = least(380..440, 102); println("CONTRAST $name capsule $capsule sign $sign words $words"); assertTrue("$name capsule $capsule", capsule >= 3f); assertTrue("$name sign $sign", sign >= 3f); assertTrue("$name words $words", words >= 4.5f); sc.close(); app.scope.cancel() } }
    /** The same glass for others to use: a pill with words, a round button, a card with corners. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun pillsButtonsAndCards() = runBlocking(Dispatchers.Main) { val app = Bbm(Glass(Form.Phone, File(dir, "k"))); app.library.settings { it.copy(look = Look.Light) }; val sc = ImageComposeScene(824, 340, Density(2f), coroutineContext = Dispatchers.Main) { Pills(app, cover(3)) }
        val s = Stage(app, sc, 2f); s.run(20); delay(400); s.run(40); val m = s.shot("pills"); assertTrue("a round corner lets the page be", kotlin.math.abs(light(m[33, 33]) - light(m[60, 60])) > 0.02f); val words = (140..270).flatMap { x -> (145..185).map { y -> light(m[x, y]) } }; assertTrue("words stand out", readable(words.min(), false) / readable(words.max(), false) >= 4.5f); sc.close(); app.scope.cancel(); Unit }
    /** The signs go by what is behind them, not by the theme: white over a dark picture in the light theme, black over a white one in the dark theme. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun signsGoByWhatIsBehind() = runBlocking(Dispatchers.Main) { for ((look, shade) in listOf(Look.Light to 24, Look.Dark to 250, Look.Light to 250, Look.Dark to 24)) { val f = File(dir, "f$shade.png"); val b = BufferedImage(736, 204, BufferedImage.TYPE_INT_RGB); b.createGraphics().apply { color = Color(shade, shade, shade); fillRect(0, 0, 736, 204) }; javax.imageio.ImageIO.write(b, "png", f)
        val app = Bbm(Glass(Form.Phone, File(dir, "i${System.nanoTime()}"))); app.library.settings { it.copy(look = look) }; app.player.play(List(2) { Track("r$it", "A", listOf(Ref("B")), null, null, 200) }, 0); val sc = ImageComposeScene(824, 340, Density(2f), coroutineContext = Dispatchers.Main) { Reference(app, emptyList(), photo = f.toURI().toString()) }
        val s = Stage(app, sc, 2f); s.run(40); delay(1100); s.run(40); val m = s.shot("ink-$look-$shade"); val bar = (420..780).flatMap { x -> (185..245).map { y -> light(m[x, y]) } }; println("INK $look $shade ${bar.min()} ${bar.max()}")
        if (shade > 128) { assertTrue("black signs", bar.min() < 0.05f); assertTrue("clear glass", bar.sorted()[bar.size / 2] > 0.7f) } else { assertTrue("white signs", bar.max() > 0.8f); assertTrue("dark glass", bar.sorted()[bar.size / 2] < 0.05f) }; sc.close(); app.scope.cancel() } }
    /** Mixed covers run past behind the bar: the signs stay as they are. A page that is light or dark all over changes them once. */
    @Test fun noFlickerOverMixedCovers() { val i = Ink(true); var ms = 0L; var turns = 0; var was = i.bright; fun see(l: Float) { ms += 220; i.see(l, ms); if (i.bright != was) { turns++; was = i.bright } }
        val r = java.util.Random(4); repeat(400) { see(0.27f + 0.30f * r.nextFloat()) }; assertEquals(0, turns); repeat(20) { see(0.03f) }; assertEquals(1, turns); repeat(400) { see(0.26f + 0.30f * r.nextFloat()) }; assertEquals(1, turns); repeat(20) { see(0.9f) }; assertEquals(2, turns)
        // Black and white in turn, the worst there is: never twice within half a second.
        var last = -1000L; repeat(200) { n -> val b = i.bright; ms += 50; i.see(if (n / 3 % 2 == 0) 0f else 1f, ms); if (b != i.bright) { assertTrue(ms - last >= 500); last = ms } } }
    /** The bar in every theme, over covers and over a plain page. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun gallery() = runBlocking(Dispatchers.Main) { org.junit.Assume.assumeNotNull(keep); for ((name, look, ground) in Grounds) for (plain in listOf(false, true)) { val app = Bbm(Glass(Form.Phone, File(dir, "g$name$plain"))); app.library.settings { it.copy(look = look) }; app.player.play(List(4) { Track("g$it", "Golden Hour", listOf(Ref("Singer")), null, cover(1), 200) }, 0)
        val sc = ImageComposeScene(824, 340, Density(2f), coroutineContext = Dispatchers.Main) { Reference(app, List(4) { cover(it + 1) }, plain, ground) }; val s = Stage(app, sc, 2f); s.run(40); delay(300); s.run(10); s.shot("gallery-$name-${if (plain) "plain" else "art"}"); sc.close(); app.scope.cancel() } }
    @Test fun looks() { org.junit.Assume.assumeNotNull(keep); for (look in listOf(Look.Light, Look.Dark, Look.Black)) on(412, 915, 2f, look = look) { s -> s.liked(); s.drag(Offset(400f, 1300f), Offset(400f, 1240f)); s.run(60); s.shot("phone-$look"); s.drag(Offset(400f, 1100f), Offset(400f, 1300f)); s.run(60); s.shot("open-$look") } }

    @Test fun states() { org.junit.Assume.assumeNotNull(keep); on(412, 915, 2f) { s -> s.liked(); val y = 1830 - 2 * 32f
            s.drag(Offset(100f, y), Offset(480f, y), release = false); s.shot("dragged"); s.lift(Offset(480f, y)); s.run(40); s.app.nav.go(Page.SettingsPage); s.app.nav.part = "Look"; s.run(50); s.shot("settings")
            s.app.nav.go(Page.Mine2("liked")); s.run(40); s.scene.sendPointerEvent(PointerEventType.Press, Offset(400f, 1200f), type = PointerType.Touch); for (i in 1..12) { s.scene.sendPointerEvent(PointerEventType.Move, Offset(400f, 1200f - i * 9), type = PointerType.Touch); s.run(1) }; for (i in 0..7) { s.shot("fold-$i"); s.run(3) } }
        on(412, 915, 2f, look = Look.Light, set = { it.copy(navigationGlass = false) }) { s -> s.liked(); s.shot("solid") }
        on(412, 915, 2f, look = Look.Light, set = { it.copy(glass = false) }) { s -> s.app.light = true; s.liked(); s.shot("clear") } }
    @Test fun sizes() { org.junit.Assume.assumeNotNull(keep); on(1280, 800, 1.25f) { s -> s.liked(); s.shot("tablet") }; on(750, 830, 1.5f) { s -> s.liked(); s.shot("fold") }; on(915, 412, 1.5f) { s -> s.liked(); s.shot("side") }; on(360, 374, 2f) { s -> s.liked(); s.shot("flip") }
        on(1320, 860, 1.25f, Form.Desk, Look.Light) { s -> s.liked(); s.shot("desk") }; on(800, 720, 1.25f, Form.Desk) { s -> s.liked(); s.shot("slim") }; on(412, 915, 2f, plays = false) { s -> s.liked(); s.shot("silent") }; on(412, 915, 2f, Form.Phone, Look.Light) { s -> s.app.nav.show(); s.run(80); s.shot("player") } }

    /** Of the signs against this: they are black where it is [bright] behind them. */
    private fun readable(l: Float, bright: Boolean) = if (bright) (l + 0.05f) / 0.055f else 1.05f / (l + 0.05f)
    private fun light(c: androidx.compose.ui.graphics.Color) = c.luminance()
    /** Behind the free end of the bar, between two signs. */
    private fun androidx.compose.ui.graphics.PixelMap.behind() = (0 until 6).map { this[130 + it * 8, 1766] }
    @Test fun signsStayReadableAndThePageStaysInSight() { val seen = HashMap<Look, List<Float>>()
        for (look in listOf(Look.Light, Look.Black)) on(412, 915, 2f, look = look, set = { it.copy(glass = false) }) { s -> s.liked(); s.app.nav.go(Page.Mine2("liked")); val m = s.shot("read-$look"); val l = (40..780 step 6).map { light(m[it, 1744]) }.sorted(); seen[look] = l
            // The darkest of the lighter part is what signs have to stand out against.
            val ground = l[l.size / 2]; val c = readable(ground, look == Look.Light); assertTrue("$look: $c", c >= 3f) }
        assertTrue("the light page shines through", seen.getValue(Look.Light)[60] > seen.getValue(Look.Black)[60] + 0.03f) }
    @Test fun theCapsuleFollowsTheFinger() = on(412, 915, 2f) { s -> s.liked(); val y = 1766f; val bare = s.shot("x"); s.drag(Offset(130f, y), Offset(500f, y), release = false); val m = s.shot("dragged")
        // It is under the finger while the finger still moves, and gone from where it was.
        assertTrue("${light(m[470, 1790])} ${light(bare[470, 1790])}", kotlin.math.abs(light(m[470, 1790]) - light(bare[470, 1790])) > 0.02f); assertEquals(Page.Mine2("liked"), s.app.nav.current.page); s.lift(Offset(500f, y)); s.run(30); assertEquals(Page.Mine, s.app.nav.current.page) }
    @Test fun aSweepPastTheArtistsOpensTheSearch() = on(412, 915, 2f) { s -> s.app.nav.go(Page.Mine); s.run(40); suspend fun sweep(right: Boolean, y: Float = 1000f) { val a = Offset(600f, y); val b = Offset(180f, y); if (right) { s.drag(b, a); s.lift(a) } else s.drag(a, b); s.run(30) }
        repeat(2) { sweep(false); assertFalse(s.app.nav.spot) }; s.shot("artists"); sweep(false); assertTrue("the search", s.app.nav.spot); s.shot("search"); s.app.nav.spot = false; s.run(20); assertEquals(Page.Mine, s.app.nav.current.page) }
    @Test fun playbackGoesOnWhileTheBarMoves() = on(412, 915, 2f) { s -> s.liked(); val q = s.app.player.queue.value; s.drag(Offset(400f, 1300f), Offset(400f, 900f)); s.run(40); s.drag(Offset(400f, 900f), Offset(400f, 1300f)); s.run(40); assertEquals(q.current, s.app.player.queue.value.current); assertEquals(q.index, s.app.player.queue.value.index) }
}
