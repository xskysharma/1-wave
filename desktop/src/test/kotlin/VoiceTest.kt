package app.bbmplay

import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Asking for a song aloud. SHOTS=folder keeps pictures, COVERS=folder has covers. PACK=folder with the voice pack and WAVS=folder with a list.json of sentences try the real engine. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class VoiceTest {
    private fun song(id: String, title: String, by: String, art: String? = null) = Track(id, title, listOf(Ref(by)), null, art, 200)

    @Test fun namesThatSoundAlikeAreAlike() { assertEquals(SoundsLike.key("Tum Hi Ho"), SoundsLike.key("Tum Hee Ho")); assertTrue(SoundsLike.near(SoundsLike.key("तुम ही हो"), SoundsLike.key("Tum Hi Ho")) > 0.8f); assertEquals(SoundsLike.key("Kesariya (From \"Brahmastra\")"), SoundsLike.key("Kesariya")); assertEquals("Do you know", SoundsLike.clean("Do you know.")); assertEquals(0f, SoundsLike.near("", "abc")) }
    @Test fun theSongThatWasMeantComesFirst() = runBlocking { val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        val l = SoundsLike.find(listOf("तुम ही हमारी जीत सिंह.", "तुम ही हो अरिजीत सिंह.")) { q -> asked += q; if (q.startsWith("तुम ही हमारी")) listOf(song("x", "Shiv Ka Naam Lo", "Sonu Nigam")) else listOf(song("y", "Meri Aashiqui", "Arijit Singh"), song("a", "Tum Hi Ho", "Arijit Singh")) }
        assertEquals("a", l.first().id); assertTrue("Also in Latin letters: $asked", asked.any { q -> q.all { it.code < 128 } }); assertEquals(l.size, l.distinctBy { it.id }.size) }
    @Test fun ownSongsAreFoundWithoutANetwork() = runBlocking { val l = SoundsLike.find(listOf("Blinding lights by the weekend."), listOf(song("o", "Blinding Lights", "The Weeknd"), song("p", "Yellow", "Coldplay"))) { throw java.io.IOException("no network") }; assertEquals(listOf("o"), l.map { it.id }) }
    @Test fun silenceFindsNothing() = runBlocking { assertTrue(SoundsLike.find(listOf(" ", "?")) { error("must not ask") }.isEmpty()) }

    private class Said(var here: Boolean, val words: List<String>, val deaf: Boolean = false) : Voice { override val ready get() = here; override val size = 33_782_460L; var opened = 0; var rested = 0; @Volatile var stop = false; var hold = CompletableDeferred<Unit>()
        override suspend fun fetch(part: (Float) -> Unit) { part(0.42f); hold.await(); hold = CompletableDeferred(); here = true }
        override fun forget() { here = false }; override fun enough() { stop = true }; override fun rest() { rested++ }
        override suspend fun hear(draft: (String) -> Unit, loud: (Float) -> Unit): List<String> { if (deaf) throw Voice.Deaf("none"); opened++; stop = false; loud(0.8f); draft(words.firstOrNull().orEmpty()); while (!stop) delay(5); return words } }
    private class Room(val a: Bbm, val sc: ImageComposeScene, val mute: Shots.Mute) { var t = 0L
        suspend fun pass(ms: Int) = repeat(ms / 40) { t += 40_000_000; sc.render(t).close(); delay(4) }
        private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        fun nodes() = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }
        fun says(x: String) = nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(x) } == true }
        fun press(x: String) { val n = nodes().first { it.config.getOrNull(SemanticsActions.OnClick) != null && (it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(x) == true || it.config[SemanticsActions.OnClick].label == x || it.children.any { c -> c.config.getOrNull(SemanticsProperties.Text)?.any { it.text == x } == true }) }; n.config[SemanticsActions.OnClick].action!!() }
        fun key(k: Key) { sc.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown)); sc.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp)) }
        fun shot(n: String) { File(System.getenv("SHOTS") ?: return).mkdirs(); val i = sc.render(t); File(System.getenv("SHOTS"), "$n.png").writeBytes(i.encodeToData()!!.bytes); i.close() } }
    private val covers = System.getenv("COVERS")?.let { File(it).listFiles()?.sorted()?.map { f -> f.toURI().toString() } }.orEmpty()
    private fun open(v: Voice?, look: Look = Look.Dark, w: Int = 1320, h: Int = 860, test: suspend Room.() -> Unit) = runBlocking(Dispatchers.Main) { YtMusic.region = "IN"; YtMusic.language = "en"; val dir = kotlin.io.path.createTempDirectory().toFile(); val mute = Shots.Mute()
        val a = Bbm(object : Shots.Base(Form.Desk, dir, mute) { override val voice get() = v }); val names = listOf("Blinding Lights" to "The Weeknd", "Paper Boats" to "The Lanterns", "Neon Rivers" to "Asha Rao", "Slow Garden" to "Kabir Sen")
        val songs = names.mapIndexed { i, (n, b) -> Track("https://example.org/$i.opus", n, listOf(Ref(b)), null, covers.getOrNull(i % maxOf(1, covers.size)), 190, source = Source.Archive) }
        for (k in listOf("home:IN:en:null", "charts:IN:en", "explore:IN:en")) hold(k, Feed(listOf(Shelf("Quick picks", songs.map { Song(it) })))); hold("moods:IN:en", Feed(emptyList()))
        a.library.settings { it.copy(welcomed = true, updates = false, look = look) }; songs.forEach { a.library.played(it) }
        val den = if (System.getenv("SHOTS") != null) 2f else 1f; val sc = ImageComposeScene((w * den).toInt(), (h * den).toInt(), Density(den), coroutineContext = Dispatchers.Main) { BbmApp(a, Form.Desk) }
        try { Room(a, sc, mute).run { pass(1200); a.nav.spot = true; pass(1600); test() } } finally { sc.close(); a.scope.cancel(); dir.deleteRecursively() } }

    @Test fun fromTheRingToTheSong() { val v = Said(false, listOf("Blinding lights by the weekend.")); open(v) { assertTrue(says(Hello.SAYS)); shot("1-welcome")
        press("Speak"); pass(400); assertTrue(says("Say it instead")); assertEquals("Nothing listens before the pack is wanted", 0, v.opened); shot("2-offer")
        press("Get it, 32 MB"); pass(200); assertTrue(says("42 %")); shot("3-fetch"); v.hold.complete(Unit); pass(600); assertEquals(1, v.opened); assertTrue(says("Blinding lights by the weekend")); shot("4-listening")
        press("Done speaking"); repeat(60) { if (!says("Sounds like")) pass(200) }; pass(400); assertTrue(says("Sounds like")); assertTrue(says("Blinding Lights")); shot("5-found") }; assertTrue(v.rested > 0) }
    @Test fun escapeAndTypingEndIt() { val v = Said(true, listOf("Yellow.")); open(v) { a.player.play(a.library.data.value.recent.take(1), 0, "Test"); pass(300); assertTrue(a.player.state.value.playing)
        press("Speak"); pass(300); assertEquals(1, v.opened); assertFalse("The song waits", a.player.state.value.playing); key(Key.Escape); pass(300); assertTrue(v.stop); assertTrue("The search stays open", a.nav.spot); assertFalse(says("Tap the ring when")); assertTrue("The song goes on", a.player.state.value.playing) } }
    @Test fun saysSoWithoutAMicrophone() = open(Said(true, emptyList(), deaf = true)) { press("Speak"); pass(300); assertTrue(says("can't hear a microphone")); shot("6-no-microphone") }
    @Test fun withoutAnEngineNothingChanges() = open(null) { assertTrue(says(Hello.ASKS)); assertFalse(nodes().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Speak") == true }) }
    @Test fun looks() { if (System.getenv("SHOTS") == null) return; for (l in Look.entries) open(Said(true, listOf("Blinding lights by the weekend."))) { a.library.settings { it.copy(look = l) }; press("Speak"); pass(700); shot("theme-$l") } }

    private class Wav(f: File) : Mic { private val b = f.readBytes().let { it.copyOfRange(44, it.size) }; private var at = 0; private var quiet = 0
        override fun read(): FloatArray? { if (at >= b.size) return if (quiet++ > 75) null else FloatArray(640) { if (it % 2 == 0) 1e-4f else -1e-4f }; val n = minOf(640, (b.size - at) / 2); val o = FloatArray(n) { i -> ((b[at + 2 * i + 1].toInt() shl 8) or (b[at + 2 * i].toInt() and 255)).toShort() / 32768f }; at += maxOf(2, n * 2); return if (n == 0) read() else o }
        override fun close() {} }
    @Test fun theEngineIsInThisBuild() { if (System.getenv("PATH").split(File.pathSeparator).any { File(it, "rustc").isFile || File(it, "rustc.exe").isFile }) assertNotNull(Ear.library); val d = kotlin.io.path.createTempDirectory().toFile(); assertFalse(Ear(d) { error("no") }.ready); d.deleteRecursively() }
    @Test fun realPack() = runBlocking { val pack = File(System.getenv("PACK") ?: return@runBlocking); var f: File? = null; val ear = Ear(pack) { Wav(f!!) }; if (!ear.ready) { var last = 0f; ear.fetch { last = it }; assertEquals(1f, last) }; assertTrue(ear.ready); System.getenv("HTTPS_PROXY")?.let { ProxyAddress.read(it) }?.let(Net::configureProxy); YtMusic.region = "IN"; YtMusic.language = "en"
        val list = json.parseToJsonElement(File(System.getenv("WAVS") ?: return@runBlocking, "list.json").readText()).let { it as kotlinx.serialization.json.JsonArray }.map { it as kotlinx.serialization.json.JsonObject }; fun kotlinx.serialization.json.JsonObject.s(k: String) = (get(k) as kotlinx.serialization.json.JsonPrimitive).content
        val tally = sortedMapOf<String, IntArray>(); var slow = 0L
        for (x in list) { f = File(x.s("file")); val t0 = System.nanoTime(); val said = ear.hear({}, {}); slow = maxOf(slow, (System.nanoTime() - t0) / 1_000_000); val got = SoundsLike.find(said); val at = got.indexOfFirst { t -> Regex(x.s("title")).containsMatchIn(t.title.lowercase()) && x.s("artist") in t.artist.lowercase() }
            val n = tally.getOrPut(x.s("group") + " " + x.s("cond")) { IntArray(3) }; n[0]++; if (at == 0) n[1]++; if (at in 0..4) n[2]++ else println("miss ${x.s("said")} => $said => ${got.take(2).map { it.title }}") }
        ear.rest(); tally.forEach { (k, n) -> println("RESULT $k: ${n[0]} asked, ${n[1]} first, ${n[2]} in the top 5") }; println("RESULT slowest ${slow} ms") }
}
