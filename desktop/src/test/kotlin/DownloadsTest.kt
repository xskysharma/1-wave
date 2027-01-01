package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The Downloads page, its panel and the round sign, in every state a download can be in. SHOTS=folder keeps the pictures, LOOK=Cream,Dark picks themes, COVERS=folder gives pictures to the songs. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DownloadsTest {
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "Slow Garden", "Amber Road", "Night Market", "Glass Hills", "Far Coast")
    private val stars = listOf("Asha Rao", "The Lanterns", "Kabir Sen", "Mira & June")
    private fun song(i: Int) = Track("https://example.org/$i.opus", names[i % 8] + if (i > 7) " ${i / 8 + 1}" else "", listOf(Ref(stars[i % 4], "UC${i % 4}")), Ref("Album ${i % 3}"), covers.getOrNull(i % maxOf(1, covers.size)), 150 + i * 37 % 200, source = Source.Archive)
    private val some = listOf(Downloads.Job(song(20), Downloads.At.Loading, 3_400_000, 8_800_000, 1_260_000), Downloads.Job(song(21), Downloads.At.Finding), Downloads.Job(song(22), Downloads.At.Paused, 5_000_000, 7_700_000), Downloads.Job(song(23), Downloads.At.Failed, why = "No connection"), Downloads.Job(song(24)), Downloads.Job(song(25)))
    private val forms = listOf(Triple("phone", Form.Phone, 412 to 915), Triple("desk", Form.Desk, 1320 to 860), Triple("tv", Form.Tv, 960 to 540), Triple("flip", Form.Phone, 360 to 374), Triple("passport", Form.Phone, 440 to 610), Triple("fold", Form.Phone, 750 to 830))
    private fun draw(form: Form, w: Int, h: Int, look: Look, jobs: List<Downloads.Job>, menu: Menu? = null, kept: Int = 9, set: (Bbm) -> Unit, f: (Bbm, List<String>, () -> ByteArray) -> Unit) = runBlocking(Dispatchers.Main) {
        val dir = kotlin.io.path.createTempDirectory().toFile(); val app = Bbm(Shots.Fake(form, dir)); app.library.settings { it.copy(welcomed = true, look = look, updates = false) }
        (0 until kept).forEach { i -> app.library.downloaded(Downloaded(song(i).let { if (i % 4 == 1) it.copy(quality = "FLAC 24-bit 96 kHz") else it }, "/nowhere/$i", 4_000_000L + i * 300_000, if (i % 4 == 1) "FLAC 24-bit 96 kHz" else "Opus", if (i % 4 == 1) 0 else 160, 1000L + i)) }
        app.downloads.jobs += jobs; set(app); val den = if (form == Form.Desk) 1f else 2f
        val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form, still = true, start = menu) }
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::all)
        try { var t = 0L; repeat(60) { t += 16_000_000; sc.render(t).close(); delay(4) }; val said = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            f(app, said) { sc.render(t).encodeToData()!!.bytes } } finally { sc.close(); app.scope.cancel(); dir.deleteRecursively() } }
    private fun keep(name: String, b: () -> ByteArray) { System.getenv("SHOTS")?.let { d -> File(d).mkdirs(); File(d, "$name.png").writeBytes(b()) } }

    /** What the head says and which key it offers, for everything that can be going on. */
    @Test fun theHeadSaysWhatHappens() { val s = song(20); fun of(vararg at: Downloads.At) = at.mapIndexed { i, x -> Downloads.Job(song(20 + i), x, if (x == Downloads.At.Loading) 2_000_000 else 0, if (x == Downloads.At.Loading) 8_000_000 else 0, if (x == Downloads.At.Loading) 1_000_000 else 0, if (x == Downloads.At.Failed) "It didn't arrive. Try again" else null) }
        for ((n, jobs, head, key) in listOf(listOf("one", of(Downloads.At.Loading), "Downloading 1 song", "Pause all"), listOf("paused", of(Downloads.At.Paused, Downloads.At.Failed), "Downloads are paused", "Resume all"), listOf("failed", of(Downloads.At.Failed, Downloads.At.Failed), "2 songs didn't arrive", "Try again"), listOf("cut", listOf(Downloads.Job(s, tries = 2), Downloads.Job(song(21))), "Waiting for a connection", "Pause all")).map { it }) @Suppress("UNCHECKED_CAST")
            draw(Form.Phone, 412, 915, Look.Light, jobs as List<Downloads.Job>, set = { it.nav.go(Page.Mine2("downloads")) }) { _, said, b -> keep("head-$n", b); assertTrue("$n $said", head in said && key in said) }
        // A long list shows its first songs, and one that failed is never among the hidden ones.
        draw(Form.Phone, 412, 915, Look.Dark, listOf(Downloads.Job(song(20), Downloads.At.Loading, 1, 9, 1)) + (21..40).map { Downloads.Job(song(it)) } + Downloads.Job(song(41), Downloads.At.Failed, why = "Gone"), set = { it.nav.go(Page.Mine2("downloads")) }) { _, said, _ -> assertTrue("$said", "Show all 22" in said && "Gone" in said && song(25).title !in said) } }
    @Test fun pictures() { val looks = System.getenv("LOOK")?.split(',')?.map { Look.valueOf(it) } ?: listOf(Look.Black, Look.Cream); val only = System.getenv("FORMS")?.split(',')
        for ((n, form, z) in forms) if (only == null || n in only) for (look in looks) { val (w, h) = z
            draw(form, w, h, look, some, set = { it.nav.go(Page.Mine2("downloads")) }) { _, said, b -> assertTrue("$n $look $said", "Downloads" in said && song(20).title in said); keep("$n-$look-page", b) }
            if (n in listOf("phone", "desk", "tv")) { draw(form, w, h, look, some, Menu.Loads, set = {}) { _, _, b -> keep("$n-$look-panel", b) }
                draw(form, w, h, look, emptyList(), set = { it.nav.go(Page.Mine2("downloads")) }) { _, _, b -> keep("$n-$look-quiet", b) } } } }
}
