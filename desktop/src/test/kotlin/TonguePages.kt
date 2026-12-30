package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Test
import java.io.File

/** The language buttons above one's own songs, the choice in the settings, and the head of the queue. Pictures are kept in the folder of [Shots.out]. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class TonguePages {
    private val art = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private val names = listOf("Tum Hi Ho" to "Arijit Singh", "Lover" to "Diljit Dosanjh", "Vaathi Coming (Tamil)" to "Anirudh Ravichander", "Softly" to "Karan Aujla", "Lahanga Lucknowa" to "Pawan Singh", "Shape of You" to "Ed Sheeran", "Khairiyat" to "Arijit Singh", "Husn" to "Anuv Jain", "Quiet Rain" to "Kestrel Row", "Winning Speech" to "Karan Aujla")
    private fun song(i: Int) = names[i % names.size].let { (n, a) -> Track("s$i", n, listOf(Ref(a)), Ref(n), art.getOrNull(i % maxOf(1, art.size)), 180 + i % 90, source = Source.File) }
    private fun page(name: String, form: Form, w: Int, h: Int, look: Look, set: (Bbm) -> Unit, menu: Menu? = null) = runBlocking(Dispatchers.Main) {
        val dir = kotlin.io.path.createTempDirectory().toFile(); val app = Bbm(Shots.Fake(form, dir)); app.library.settings { it.copy(welcomed = true, look = look, updates = false) }; set(app)
        val den = if (form == Form.Desk) 1.25f else 2f; val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(app, form, still = true, start = menu) }
        try { var t = 0L; repeat(110) { t += 16_000_000; sc.render(t); delay(4) }; File(Shots.out, "tongue-$name.png").writeBytes(sc.render(t).encodeToData()!!.bytes) } finally { sc.close(); app.scope.cancel(); dir.deleteRecursively() }; Unit }
    private fun liked(a: Bbm) { (9 downTo 0).forEach { a.library.like(song(it)) }; a.nav.go(Page.Mine); a.nav.go(Page.Mine2("liked")) }
    private fun list(a: Bbm) { val l = a.library.create("Road trip", (0..9).map(::song)); a.nav.go(Page.Mine); a.nav.go(Page.OwnList(l.id)) }
    @Test fun phone() { page("liked-black", Form.Phone, 412, 915, Look.Black, ::liked); page("liked-cream", Form.Phone, 412, 915, Look.Cream, ::liked); page("list-dark", Form.Phone, 412, 915, Look.Dark, ::list) }
    @Test fun others() { page("liked-desk", Form.Desk, 1320, 860, Look.Dark, ::liked); page("liked-tv", Form.Tv, 960, 540, Look.Dark, ::liked) }
    @Test fun sheets() { for ((n, look) in listOf("black" to Look.Black, "light" to Look.Light)) page("sheet-$n", Form.Phone, 412, 915, look, { a -> a.library.settings { it.copy(tongues = listOf("hi", "pa")) }; a.nav.go(Page.SettingsPage) }, TonguesSheet)
        page("song-menu", Form.Phone, 412, 915, Look.Dark, ::liked, Menu.ForSong(song(4))); page("studio", Form.Phone, 412, 915, Look.Dark, { }, Menu.Controls) }
}
