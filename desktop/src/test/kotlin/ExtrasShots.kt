package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import app.bbmplay.ui.Menu
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File

/** Pictures of the new sheets, the lyrics and the settings, without a network: SHOTS names the folder, SHOT the ones that are wanted. */
class ExtrasShots {
    private val song = listOf("City lights are calling me home", "Every window tells a story", "", "I'm running through the silver rain", "Holding on to what we know", "And the night begins to sing", "We are only getting started", "Keep the engine running slow")
    private val hindi = listOf("तेरे बिना जिया जाए ना", "दिल ये मेरा गाए ना", "रात की बाहों में", "तू है मेरी राहों में")
    private fun track(d: File, name: String, by: String, lines: List<String>): Track { d.mkdirs(); val f = File(d, "$name.flac").apply { writeText("x") }; File(d, "$name.lrc").writeText(lines.mapIndexed { i, s -> "[00:%02d.00]%s".format(i * 5, s) }.joinToString("\n"))
        val c = File(d, "$name.png"); val b = BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB); b.createGraphics().apply { setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); paint = GradientPaint(0f, 0f, Color(0xF2, 0x5C, 0x54), 600f, 600f, Color(0x3D, 0x2C, 0x8D)); fillRect(0, 0, 600, 600); color = Color(255, 220, 160, 210); fillOval(330, 90, 170, 170); color = Color(20, 12, 50, 180); for (i in 0..7) fillRect(i * 80, 420 - (i * 53 % 140), 66, 300) }; javax.imageio.ImageIO.write(b, "png", c)
        return Track(f.path, name, listOf(Ref(by)), null, c.toURI().toString(), 200, source = Source.File) }
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    private suspend fun shoot(name: String, app: Bbm, form: Form, menu: Menu?, w: Int, h: Int, den: Float, out: File) { val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form, still = true, start = menu) }
        val t0 = System.nanoTime(); while (System.nanoTime() - t0 < 2_500_000_000L) { sc.render(System.nanoTime() - t0); delay(25) }; File(out, "$name.png").writeBytes(sc.render(System.nanoTime() - t0).encodeToData()!!.bytes); sc.close() }

    @Test fun all() = runBlocking(Dispatchers.Main) { Assume.assumeTrue("Set SHOTS to a folder", System.getenv("SHOTS") != null); val out = File(System.getenv("SHOTS")).apply { mkdirs() }; val want = System.getenv("SHOT")?.split(',').orEmpty(); val d = kotlin.io.path.createTempDirectory("shots").toFile()
        val english = track(File(d, "m"), "Silver Rain", "The Night Trams", song); val desi = track(File(d, "m"), "Tere Bina", "Meher", hindi)
        // What Google would answer, laid where answers are kept.
        Net.cacheDir = File(d, "net"); val meaning = mapOf(hindi[0] to "I can't live without you", hindi[1] to "This heart of mine won't sing", hindi[2] to "In the arms of the night", hindi[3] to "You are on my way")
        for ((f, n, z) in listOf(Triple(Form.Phone, "phone", Triple(412, 915, 2f)), Triple(Form.Desk, "desk", Triple(1320, 860, 1.25f)), Triple(Form.Tv, "tv", Triple(960, 540, 2f)))) {
            suspend fun go(k: String, t: Track = english, menu: Menu? = null, set: suspend (Bbm) -> Unit = {}) { val name = "$n-$k"; if (want.isNotEmpty() && want.none { name.startsWith(it) || k == it }) return
                val a = Bbm(Shots.Fake(f, File(d, name))); Net.cacheDir = File(d, "net"); a.library.settings { it.copy(welcomed = true) }; val fake = a.platform as Shots.Fake; fake.mute.at = 16_000; a.player.play(listOf(t), 0, "Road trip"); delay(200); fake.mute.at = 16_000; fake.mute.load(Playable(t, Stream("x", "FLAC")), 16_000, true); set(a); shoot(name, a, f, menu, z.first, z.second, z.third, out); a.player.pause(); a.scope.cancel() }
            go("lyrics", desi) { a -> val l = LyricsFinder.find(desi)!!; Translate.of(l, "en") { q, _ -> "[[" + q.split('\n').let { x -> x.mapIndexed { i, s -> "[\"${meaning[s]}${if (i < x.lastIndex) "\\n" else ""}\",\"\"]" } }.joinToString(",") + "],null,\"hi\"]" }; a.library.settings { it.copy(translate = true, letters = Letters.Both) }; a.player.loop(10_000, 30_000); a.nav.show("lyrics") }
            if (f != Form.Tv) go("card", menu = CardSheet(english, LyricsFinder.find(english)!!, 3)) { it.nav.show("lyrics") }
            go("repeat", menu = LoopSheet(english)) { a -> a.player.loop(10_000, 30_000); a.nav.show() }
            go("diary", menu = DiarySheet); go("proxy", menu = ProxySheet)
            for (p in listOf("Lyrics", "Sound", "Music", "Downloads", "Network")) go("settings-$p") { a -> a.nav.part = p; a.nav.go(Page.SettingsPage) } }
        d.deleteRecursively(); Unit }
}
