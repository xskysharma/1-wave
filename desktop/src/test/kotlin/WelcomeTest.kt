package app.bbmplay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The search says hello, never stands in the way of the typing, and comes to rest. CLIP=folder keeps every frame of it opening; COVERS=folder has the covers, LOOK a theme. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class WelcomeTest {
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "Slow Garden", "Amber Road", "Night Market", "Glass Hills", "Far Coast")
    private fun song(i: Int) = Track("https://example.org/$i.opus", names[i % 8], listOf(Ref(listOf("Asha Rao", "The Lanterns", "Kabir Sen")[i % 3], "UC$i")), null, covers.getOrNull(i % maxOf(1, covers.size)), 190, source = Source.Archive)
    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
    private class Room(val a: Bbm, val sc: ImageComposeScene) { var t = 0L; suspend fun pass(ms: Int, keep: ((Int, ByteArray) -> Unit)? = null) = repeat(ms / 40) { i -> t += 40_000_000; val img = sc.render(t); if (keep != null) keep(i, img.encodeToData()!!.bytes); img.close(); delay(if (keep != null) 40 else 8) } }
    private fun open(form: Form, w: Int, h: Int, den: Float = 1f, set: (Settings) -> Settings = { it }, test: suspend Room.() -> Unit) = runBlocking(Dispatchers.Main) { YtMusic.region = "IN"; YtMusic.language = "en"; val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(form, dir)); val songs = (0..7).map(::song)
        for (k in listOf("home:IN:en:null", "charts:IN:en", "explore:IN:en")) hold(k, Feed(listOf(Shelf("Quick picks", songs.map { Song(it) }), Shelf("New albums", (0..7).map { Tile(Card(Kind.Album, "a$it", names[7 - it], "Album", covers.getOrNull(it % maxOf(1, covers.size)))) })))); hold("moods:IN:en", Feed(emptyList()))
        a.library.settings { set(it.copy(welcomed = true, updates = false, look = System.getenv("LOOK")?.let(Look::valueOf) ?: Look.Dark)) }; songs.forEach { a.library.played(it) }
        val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(a, form) }
        try { Room(a, sc).run { pass(1200); test() } } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } }
    private fun Room.says(x: String) = sc.semanticsOwners.any { o -> all(o.unmergedRootSemanticsNode).any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == x } == true } }
    private fun Room.type(x: String) { val f = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.first { it.config.getOrNull(SemanticsActions.SetText) != null && it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Search") }; f.config[SemanticsActions.SetText].action!!(AnnotatedString(x)) }

    @Test fun saysHelloAndGivesWayToTheFirstLetter() { for ((form, w, h) in listOf(Triple(Form.Phone, 412, 915), Triple(Form.Desk, 1320, 860))) open(form, w, h) { a.nav.spot = true; pass(200); assertTrue("$form", says(Hello.WORDS))
        // The field takes the keys while the ring still moves.
        type("Pap"); pass(200); assertFalse("$form", says(Hello.WORDS)); assertTrue("$form", says("Paper Boats")) } }
    @Test fun onASmallCoverItOnlyPassesThroughTheField() = open(Form.Phone, 360, 374) { a.nav.spot = true; pass(200); assertTrue(says(Hello.WORDS)); pass(3400); assertFalse(says(Hello.WORDS)); assertTrue(says("Songs, artists, lyrics, links")) }
    @Test fun canBeSwitchedOff() { for (f in listOf(Form.Phone, Form.Tv)) open(f, if (f == Form.Tv) 960 else 412, if (f == Form.Tv) 540 else 915, set = { it.copy(kiss = false) }) { a.nav.spot = true; pass(300); assertFalse(says(Hello.WORDS)) } }
    @Test fun theRingComesToRest() = runBlocking(Dispatchers.Main) { val dir = kotlin.io.path.createTempDirectory().toFile(); val a = Bbm(Shots.Fake(Form.Phone, dir)); val s = Stir()
        val sc = ImageComposeScene(200, 200, Density(1f), coroutineContext = Dispatchers.Main) { CompositionLocalProvider(LocalApp provides a) { BbmTheme(a, Form.Phone, false, null) { WaveRing(60.dp, stir = s); LaunchedEffect(Unit) { s.hello(false) } } } }
        try { var t = 0L; var most = 0f; repeat(100) { t += 40_000_000; sc.render(t).close(); most = maxOf(most, s.swell.value); delay(2) }; assertTrue("$most", most > 0.9f); assertEquals(0f, s.swell.value); assertEquals(1f, s.grow.value); assertFalse("Nothing asks for another picture", sc.hasInvalidations()) } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } }

    @Test fun clip() { val out = File(System.getenv("CLIP") ?: return); for ((form, w, h) in listOf(Triple(Form.Phone, 412, 915), Triple(Form.Desk, 1320, 860), Triple(Form.Tv, 960, 540)).filter { System.getenv("SHOT")?.contains(it.first.name) != false }) open(form, w, h, if (form == Form.Desk) 1f else 1.5f) { val d = File(out, form.name).apply { mkdirs() }; pass(1500); var n = 0; val keep = { _: Int, b: ByteArray -> File(d, "%03d.png".format(n++)).writeBytes(b) }; pass(200, keep); a.nav.spot = true; pass(3400, keep) } }
}
