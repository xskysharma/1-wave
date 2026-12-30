package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.bbmplay.audio.*
import app.bbmplay.cast.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The screens for casting, with a made-up device that really is connected. SHOTS=folder keeps pictures; SHOT=start,start picks some. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CastScreens {
    private class S(val name: String, val form: Form, val w: Int, val h: Int, val den: Float = 2f)
    private val sizes = listOf(S("phone", Form.Phone, 412, 915), S("small", Form.Phone, 360, 740), S("tiny", Form.Phone, 320, 640), S("flip", Form.Phone, 360, 374), S("fold", Form.Phone, 750, 830), S("side", Form.Phone, 915, 412), S("desk", Form.Desk, 1320, 860, 1f), S("slim", Form.Desk, 760, 700, 1f))
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private fun nodes(o: SemanticsOwner) = ArrayList<SemanticsNode>().also { l -> fun go(n: SemanticsNode) { l += n; n.children.forEach(::go) }; go(o.unmergedRootSemanticsNode) }
    private fun words(sc: ImageComposeScene) = sc.semanticsOwners.flatMap(::nodes).flatMap { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    @Test fun all() = runBlocking(Dispatchers.Main) { YtMusic.region = "IN"; YtMusic.language = "en"; val out = System.getenv("SHOTS")?.let { File(it).apply { mkdirs() } }; val want = System.getenv("SHOT")?.split(',')
        val f = CastTest.sound("long.flac", secs = 60)
        for (z in sizes) for (page in listOf("player", "sheet", "home", "find")) for (look in Look.entries) { val name = "${z.name}-$page-${look.name}"
            if (want?.none { name.startsWith(it) } == true || want == null && look != Look.Dark && z.name != "phone") continue
            val box = CastTest.Box(); val dir = File(CastTest.dir, "s-$name"); val more = listOf(CastDevice("b", "Kitchen speaker", "Google Nest Mini", "127.0.0.2", 1, false), CastDevice("c", "Whole home", "Google Cast Group", "127.0.0.3", 1, false))
            val pf = object : Shots.Base(z.form, dir) { override val floats = true; override fun findCast(found: (CastDevice) -> Unit): AutoCloseable? { found(box.device); more.forEach(found); return AutoCloseable {} } }
            val a = Bbm(pf); hold("home:IN:en:null", Feed(emptyList()))
            a.library.settings { it.copy(welcomed = true, updates = false, look = look) }; val t = Track(f.path, "Paper Boats", listOf(Ref("Asha Rao")), Ref("First Light"), covers.firstOrNull(), 60, source = Source.File, quality = "FLAC 16-bit 44.1 kHz")
            a.player.play(listOf(t, t.copy(id = f.path + "?2", title = "Neon Rivers"))); var there = page != "find"
            if (there) { delay(100); a.cast.connect(box.device); withTimeout(10_000) { while (box.state != "PLAYING" || a.cast.level == null) delay(20) } }
            if (page != "home") a.nav.open = true
            val sc = ImageComposeScene((z.w * z.den).toInt(), (z.h * z.den).toInt(), Density(z.den), coroutineContext = Dispatchers.Main) { BbmApp(a, z.form, still = true, start = if (page == "sheet" || page == "find") CastSheet else null) }
            try { var c = 0L; repeat(40) { c += 33_000_000; sc.render(c).close(); delay(4) }; out?.let { File(it, "$name.png").writeBytes(sc.render(c).encodeToData()!!.bytes) }; val w = words(sc)
                if (page == "sheet") { assertTrue("$name: $w", "Living Room" in w && "Volume of Living Room" in w && "Kitchen speaker" in w) }
                if (page == "player") assertTrue("$name: $w", w.any { it == "Playing on Living Room" || it == "Play on another device" || it == "Play on" })
            } finally { sc.close(); a.cast.release(); a.scope.cancel(); box.close() } } }
}
