package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The import's pages on a phone, a desktop and a television, walked through from the first look to the saved playlist. */
class BringPages {
    companion object {
        fun example(): ImportState {
            fun w(t: String, a: String, s: Int) = Import.Wanted(t, a, s)
            fun t(i: Int, n: String, a: String, s: Int) = Track("%011d".format(i), n, listOf(Ref(a)), seconds = s)
            return ImportState(Bringing.Review, listOf(BroughtList("Road trip", listOf(
                Brought(w("Yellow", "Coldplay", 266), Fit.Check, t(1, "Yellow (Live in Buenos Aires)", "Coldplay", 291), listOf(t(2, "Yellow", "Coldplay", 267))), Brought(w("Kesariya (From \"Brahmastra\")", "Pritam, Arijit Singh", 268), Fit.Sure, t(3, "Kesariya", "Arijit Singh", 268)),
                Brought(w("A demo from 1998", "The Neighbours", 184), Fit.None)) + (4..30).map { Brought(w("Song $it", "Band", 200), Fit.Sure, t(it, "Song $it", "Band", 200)) }, "spotify:road trip")))
        }
    }
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun fromTheFirstLookToThePlaylist() = runBlocking(Dispatchers.Main) {
        Handoff.where = { java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)) as java.net.Inet4Address }
        for ((form, name, size) in listOf(Triple(Form.Tv, "tv", Triple(960, 540, 2f)), Triple(Form.Phone, "phone", Triple(412, 915, 2f)), Triple(Form.Desk, "desk", Triple(1320, 860, 1f)))) {
            val d = File("build/bringpages-${System.nanoTime()}").apply { mkdirs() }; val a = Bbm(Shots.Fake(form, d)); a.library.settings { it.copy(welcomed = true, look = if (form == Form.Desk) Look.Light else Look.Dark) }; a.nav.go(Page.ImportPage())
            val (w, h, z) = size; val sc = ImageComposeScene((w * z).toInt(), (h * z).toInt(), Density(z), coroutineContext = Dispatchers.Main) { BbmApp(a, form, still = true) }; var t = 0L
            suspend fun run(n: Int = 40) = repeat(n) { t += 16_666_667; sc.render(t); delay(3) }
            fun snap(n: String) = File(Shots.out, "bring-$name-$n.png").writeBytes(sc.render(t).encodeToData()!!.bytes)
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            fun find(s: String) = sc.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.lastOrNull { n -> !n.boundsInRoot.isEmpty && (n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == s } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == s } == true) }
            suspend fun click(s: String) { val at = (find(s) ?: error("$name: no “$s”")).boundsInRoot.center; var n: SemanticsNode? = find(s); while (n != null && n.config.getOrNull(SemanticsActions.OnClick) == null) n = n.parent; assertNotNull(s, n); if (form == Form.Tv) n!!.config[SemanticsActions.OnClick].action!!() else { sc.sendPointerEvent(PointerEventType.Move, at); run(2); sc.sendPointerEvent(PointerEventType.Press, at); run(2); sc.sendPointerEvent(PointerEventType.Release, at) }; run() }
            suspend fun wait(s: String) { var n = 0; while (find(s) == null && n++ < 60) run(10); if (find(s) == null) snap("lost"); assertNotNull("$name: no “$s”", find(s)); run(10) }
            wait(if (form == Form.Tv) "Send it from your phone" else "Bring your music"); snap("start"); if (form != Form.Tv) { click("Spotify"); assertNotNull(find("Spotify's privacy page")); snap("spotify") }
            // A review with one of each: the list stands in the file, as after a restart.
            File(d, "import.json").writeText(json.encodeToString(ImportState.serializer(), example())); a.nav.back(); run(); val b = Importer(a.scope, File(d, "import.json"), a.library, { emptyList() }, { null }, { _, _ -> error("") }, { { null } }); b.restore(); delay(200)
            Bbm::class.java.getDeclaredField("importer").apply { isAccessible = true }.set(a, b); a.nav.go(Page.ImportPage()); wait("To check 1"); snap("review")
            click("Not found 1"); snap("missing"); click("A demo from 1998"); assertNotNull(find("Find the right song")); snap("song"); a.nav.back(); run()
            click("To check 1"); click("Yellow (Live in Buenos Aires)"); assertNotNull(find("Yellow")); click("Yellow"); assertEquals("00000000002", b.state.value.lists[0].rows[0].pick?.id); assertEquals(Page.ImportPage(), a.nav.current.page)
            click("Save 29 songs"); assertEquals(29, a.library.data.value.playlists.single().tracks.size); snap("saved"); click("Open the playlist"); assertTrue(a.nav.current.page is Page.OwnList)
            sc.close(); a.scope.cancel(); d.deleteRecursively()
        }
    }
}
