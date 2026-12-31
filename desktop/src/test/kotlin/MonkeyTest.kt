package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.*
import java.io.File
import kotlin.random.Random

/** Presses, holds, drags, turns, types and resizes at random, on every kind of screen, and tells what fell over. MONKEY=steps starts it, FORMS=desk,phone,side,fold,tv picks screens, SEED=number repeats a run. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MonkeyTest {
    private val names = listOf("Morning Light", "Paper Boats", "Neon Rivers", "तुम ही हो", "", "A very long name of a song that never seems to end, with (feat. Somebody) [Remastered 2019] and more")
    private fun song(i: Int, s: Source = Source.Archive) = Track("https://example.org/$i.opus", names[i % 6], listOf(Ref("Singer ${i % 4}", if (i % 3 == 0) null else "UC$i")), if (i % 2 == 0) Ref("First Light", "MPRE$i") else null, null, if (i % 7 == 0) 0 else 190 + i, source = s)
    private fun card(i: Int, k: Kind) = Card(k, "$k-$i", names[(i + 3) % 6].ifEmpty { "x" }, "Album • Singer", null)
    private val forms = mapOf("desk" to Triple(Form.Desk, 1320, 860), "phone" to Triple(Form.Phone, 412, 915), "side" to Triple(Form.Phone, 915, 412), "fold" to Triple(Form.Phone, 750, 830), "tv" to Triple(Form.Tv, 960, 540))

    @Test fun runs() { val steps = System.getenv("MONKEY")?.toInt(); Assume.assumeNotNull(steps); val bad = ArrayList<String>()
        for (f in System.getenv("FORMS")?.split(',') ?: forms.keys.toList()) for (seed in (System.getenv("SEED") ?: "1").split(',').map { it.toInt() }) one(f, seed, steps!!)?.let { bad += it }
        assertTrue(bad.joinToString("\n\n"), bad.isEmpty()) }

    private fun one(name: String, seed: Int, steps: Int): String? { val r = Random(seed); val (form, w, h) = forms[name]!!; val dir = kotlin.io.path.createTempDirectory().toFile(); val did = ArrayDeque<String>(); var fall: Throwable? = null; var slow = 0L; var slowest = ""
        val was = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { _, e -> if (fall == null) fall = e }
        try { runBlocking(Dispatchers.Main) { YtMusic.region = "IN"; YtMusic.language = "en"; val songs = (0..23).map { song(it) }
            val feed = Feed(listOf(Shelf("New albums", (0..9).map { Tile(card(it, Kind.Album)) }), Shelf("Quick picks", (4..19).map { Song(song(it)) }), Shelf("Similar artists", (0..7).map { Tile(card(it, Kind.Artist)) }), Shelf("Playlists", (2..9).map { Tile(card(it, Kind.Playlist)) }), Shelf("One", listOf(Tile(card(1, Kind.Podcast))))))
            for (k in listOf("home:IN:en:null", "charts:IN:en", "explore:IN:en")) hold(k, feed); hold("moods:IN:en", Feed(emptyList()))
            val a = Bbm(object : Shots.Base(form, dir) { override val floats get() = form == Form.Desk; override val picksPlace get() = true; override val reveals get() = true; override suspend fun ownMusic(folders: List<String>) = songs.take(8).map { it.copy(id = "/music/${it.id.hashCode()}.flac", source = Source.File) } })
            a.library.settings { it.copy(welcomed = true, updates = false) }; songs.take(9).forEach { a.library.like(it) }; songs.forEach { a.library.played(it); a.library.listened(it, 180) }; a.library.create("Road trip", songs.take(9)); a.library.create("Empty", emptyList()); a.library.create("Imported", songs, imported = true); a.library.editQueued { songs }
            a.player.play(songs, 2, "Road trip"); a.library.station(song(30, Source.Radio))
            val sc = ImageComposeScene(w, h, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, form) }; var t = 0L; var size = IntSize(w, h)
            suspend fun pass(n: Int) = repeat(n) { t += 40_000_000; val t0 = System.nanoTime(); sc.render(t).close(); val ms = (System.nanoTime() - t0) / 1_000_000; if (ms > slow) { slow = ms; slowest = did.lastOrNull().orEmpty() }; delay(1) }
            fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
            fun label(n: SemanticsNode): String = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: all(n).firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString { x -> x.text.take(30) } } ?: "?"
            fun keys(k: Key, alt: Boolean = false, ctrl: Boolean = false) { did += "key ${k.keyCode} $alt $ctrl"; sc.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isAltPressed = alt, isCtrlPressed = ctrl)); sc.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isAltPressed = alt, isCtrlPressed = ctrl)) }
            val kind = if (form == Form.Desk) PointerType.Mouse else PointerType.Touch
            suspend fun line(from: Offset, to: Offset, n: Int, wait: Int = 0) { sc.sendPointerEvent(PointerEventType.Press, from, timeMillis = t / 1_000_000, type = kind, button = PointerButton.Primary.takeIf { form == Form.Desk }); pass(1 + wait); for (i in 1..n) { sc.sendPointerEvent(PointerEventType.Move, from + (to - from) * (i / n.toFloat()), timeMillis = t / 1_000_000, type = kind); pass(1) }; sc.sendPointerEvent(PointerEventType.Release, to, timeMillis = t / 1_000_000, type = kind, button = PointerButton.Primary.takeIf { form == Form.Desk }) }
            try { pass(20)
                for (i in 0 until steps) { if (fall != null) break; while (did.size > 14) did.removeFirst(); val here = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
                    val ns = sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.let { b -> b.width > 1 && b.height > 1 && b.center in here } }
                    when (val x = r.nextInt(100)) { in 0..54 -> ns.randomOrNull(r)?.let { n -> did += "press ${label(n)}"; if (form == Form.Tv) n.config[SemanticsActions.OnClick].action?.invoke() else line(n.boundsInRoot.center, n.boundsInRoot.center, 1) }
                        in 55..61 -> ns.randomOrNull(r)?.let { n -> did += "hold ${label(n)}"; n.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke() ?: if (form != Form.Tv) line(n.boundsInRoot.center, n.boundsInRoot.center, 1, 16) else Unit }
                        in 62..75 -> if (form != Form.Tv) { val from = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height); val to = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height); did += "drag $from $to"; line(from, to, 6, if (r.nextInt(4) == 0) 16 else 0) } else repeat(4) { keys(listOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight).random(r)); pass(1) }
                        in 76..82 -> { did += "wheel"; sc.sendPointerEvent(PointerEventType.Scroll, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height), Offset(0f, r.nextInt(-9, 9).toFloat()), timeMillis = t / 1_000_000, type = PointerType.Mouse) }
                        in 83..93 -> keys(listOf(Key.Escape, Key.Tab, Key.Enter, Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight, Key.Spacebar, Key.L, Key.M, Key.Slash, Key.K, Key.DirectionCenter, Key.Back, Key.MediaNext, Key.PageDown, Key.MoveEnd, Key.Delete).random(r), r.nextInt(6) == 0, r.nextInt(6) == 0)
                        in 94..95 -> { did += "back"; a.nav.back() }
                        in 96..97 -> sc.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.filter { it.config.getOrNull(SemanticsActions.SetText) != null }.randomOrNull(r)?.let { n -> val s = listOf("", "a", "तुम", "https://youtu.be/abc", "\"(*", "99999999999999", " ").random(r); did += "type $s"; n.config[SemanticsActions.SetText].action?.invoke(androidx.compose.ui.text.AnnotatedString(s)) }
                        98 -> if (form != Form.Tv) { size = IntSize(r.nextInt(240, w + 1), r.nextInt(240, h + 1)); did += "size $size"; sc.constraints = Constraints.fixed(size.width, size.height) } else a.player.next()
                        else -> { did += "songs"; when (r.nextInt(5)) { 0 -> if (r.nextBoolean()) a.player.stop() else a.player.clearUpNext(); 1 -> a.player.play(songs, r.nextInt(24), "x"); 2 -> a.player.play(listOf(song(30, Source.Radio)), 0, "Radio"); 3 -> a.library.editQueued { emptyList() }; else -> a.library.settings { it.copy(look = Look.entries.random(r)) } } } }
                    pass(if (r.nextInt(5) == 0) 8 else 2) } }
            catch (e: Throwable) { if (fall == null) fall = e } finally { runCatching { sc.close() }; a.scope.cancel() } } } finally { Thread.setDefaultUncaughtExceptionHandler(was); dir.deleteRecursively() }
        println("MONKEY $name $seed: slowest picture $slow ms after $slowest"); return fall?.let { "$name $seed after ${did.toList()}\n${it.stackTraceToString().take(2500)}" } }
}
