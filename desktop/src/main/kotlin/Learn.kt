package app.bbmplay

import androidx.compose.runtime.withFrameNanos
import app.bbmplay.data.*
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import java.io.File

/**
 * How the app comes up in half the time. When the package is made, the app is started once, walks through its own pages with songs that are only made up, and ends; Java writes down everything it had to read and check for that (packaging/learn.sh).
 * On a listener's computer that is all there from the first moment, instead of being put together piece by piece out of many files.
 */
internal object Learn {
    val on = !System.getenv("ONEWAVE_LEARN").isNullOrBlank()

    /** To be called before the first picture, so that no page asks the network. */
    fun fill(app: Bbm) { YtMusic.region = "IN"; YtMusic.language = "en"
        val songs = (0 until 60).map { i -> Track("https://example.org/$i.opus", "Song number $i", listOf(Ref("Singer ${i % 9}", "UC$i")), Ref("Album ${i % 12}"), null, 190 + i, source = Source.Archive) }
        fun cards(k: Kind) = (0..11).map { Card(k, "$k-$it", "$k number $it", if (k == Kind.Artist) "" else "Album • Singer ${it % 9}", null) }
        val feed = Feed(listOf(Shelf("New albums", cards(Kind.Album).map(::Tile)), Shelf("Quick picks", songs.take(16).map(::Song)), Shelf("Artists", cards(Kind.Artist).map(::Tile)), Shelf("Playlists", cards(Kind.Playlist).map(::Tile))))
        for (k in listOf("home:IN:en:null", "charts:IN:en", "explore:IN:en")) hold(k, feed); hold("moods:IN:en", Feed(emptyList()))
        app.library.settings { it.copy(welcomed = true, updates = false) }; songs.forEach { app.library.like(it) }; songs.take(24).forEach { app.library.played(it); app.library.listened(it, 180) }; app.library.create("Road trip", songs) }

    /** The way through the app, and out of it. */
    suspend fun walk(app: Bbm): Nothing { val list = app.library.data.value.playlists.first().id; suspend fun rest(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) withFrameNanos { } }
        rest(3000); val pages = listOf(Page.Mine2("liked"), Page.OwnList(list), Page.Explore, Page.Mine, Page.RadioPage, Page.Studio, Page.SettingsPage, Page.Home)
        for (p in pages) { app.nav.go(p); rest(900) }; app.nav.spot = true; rest(900); app.nav.spot = false; rest(300)
        app.player.play(app.library.data.value.playlists.first().tracks, 0, "Road trip"); for (part in listOf("lyrics", "queue")) { app.nav.show(part); rest(1200); app.nav.close(); rest(300) }
        kotlin.system.exitProcess(0) }

    /** What Java wrote down holds only in the folder where that happened, and it does not write anew by itself. When the folder was moved, the old notes go, and the next start and end bring new ones. */
    fun here() { val dir = System.getProperty("bbmplay.parts")?.let { File(it).absoluteFile.parentFile } ?: return; val notes = File(dir, "start.jsa"); val place = File(dir, "start.txt")
        runCatching { if (!dir.canWrite() || place.exists() && place.readText() == dir.path) return; if (place.exists()) notes.delete(); place.writeText(dir.path) } }
}
