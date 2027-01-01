package app.bbmplay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

/** Songs whose language nothing tells. */
private const val UNKNOWN = "?"

/** The songs of [l] in the language with this code; all of them without one. */
internal fun inTongue(l: List<Track>, code: String, d: LibraryData): List<Track> = if (code.isEmpty()) l else l.filter { (Tongues.of(it, d)?.tongue?.code ?: UNKNOWN) == code }

/** The languages in a list of one's own, the most frequent first. There is nothing to choose while they are all the same. */
@Composable internal fun TongueChips(l: List<Track>, chosen: String, modifier: Modifier = Modifier, pick: (String) -> Unit) {
    val d by LocalApp.current.library.data.collectAsState()
    val n by produceState(emptyList<Pair<String, Int>>(), l, d.tongues, d.sung) { value = withContext(Dispatchers.Default) { l.groupingBy { Tongues.of(it, d)?.tongue?.code ?: UNKNOWN }.eachCount().toList().sortedWith(compareBy({ it.first == UNKNOWN }, { -it.second })) } }
    // The last song of the chosen language went, or was given another one.
    LaunchedEffect(n, chosen) { if (chosen.isNotEmpty() && n.isNotEmpty() && n.none { it.first == chosen }) pick("") }
    if (n.size < 2 && chosen.isEmpty()) return
    Chips(listOf(tr("All languages")) + n.map { (c, k) -> tr(Tongue.of(c)?.label ?: word("Not known")) + " · $k" }, n.indexOfFirst { it.first == chosen } + 1, modifier) { i -> pick(n.getOrNull(i - 1)?.first.orEmpty()) }
}

internal fun tongueNames(s: Settings): String { val l = Tongues.chosen(s).map { tr(it.label) }; return if (l.isEmpty()) tr("All languages are suggested") else if (l.size <= 3) tr("Suggested: {0}", l.joinToString()) else tr("Suggested: {0} and {1} more", l.take(2).joinToString(), l.size - 2) }

/** Which languages suggested songs may be in. */
data object TonguesSheet : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val s = app.library.data.collectAsState().value.settings; val on = Tongues.chosen(s)
    Column(Modifier.roll().padding(bottom = 14.dp)) {
        T(tr("Song languages"), Type.head, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        T(tr("Songs in other languages stay out of the suggestions on Home, stations and endless music. Your own lists, search and charts stay complete."), Type.body, Modifier.padding(horizontal = 24.dp), p.soft, 6)
        T(tr("YouTube Music doesn't say what language a song is in. 1-wave reads it from titles, singers and lyrics, so a few can be wrong, and songs it can't tell still appear. You can set the language in the menu of any song."), Type.small, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), p.soft, 8)
        Column(Modifier.padding(horizontal = 24.dp)) { Toggle(word("All languages"), "", on.isEmpty()) { app.library.settings { it.copy(tongues = emptyList()) } }
            /* What is chosen stands first; it keeps its place while the sheet is open. */ remember { Tongue.entries.sortedBy { it !in on } }.forEach { x -> Toggle(tr(x.label), "", x in on) { app.library.settings { it.copy(tongues = if (x.code in it.tongues) it.tongues - x.code else it.tongues + x.code) } } } } } } }

/** Sets the language of a song, and if wanted of everything its singer sings. */
internal fun tongueMenu(app: Bbm, t: Track, open: (Menu?) -> Unit): Menu { val now = app.tongue(t)?.tongue; val who = t.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() }
    val own = app.library.data.value.tongues.let { d -> t.id in d || t.artists.any { Tongues.singer(it.name) in d } }
    val l = Tongue.entries.map { tr(it.label) } + if (own) listOf(tr("Let 1-wave find out")) else emptyList()
    fun set(x: Tongue?, all: Boolean) { if (all && who != null) app.library.setTongue(Tongues.singer(who), x); if (!all || x == null) app.library.setTongue(t.id, x) else app.library.setTongue(t.id, null) }
    return Menu.Pick(tr("Language of {0}", t.title), l, now?.ordinal ?: -1) { i -> val x = Tongue.entries.getOrNull(i)
        if (x == null) { set(null, true); app.say(tr("1-wave finds out by itself again")) }
        else { set(x, false); app.say(tr("Language set to {0}", tr(x.label))); if (who != null) app.scope.launch { delay(280); open(Menu.Quick(tr("All songs by {0}?", who), acts = listOf(QuickAct(Icons.Rounded.Person, tr("All songs by {0}", who), tr("All count as {0}", tr(x.label))) { set(x, true); app.say(tr("Songs by {0} count as {1}", who, tr(x.label))) }, QuickAct(Icons.Rounded.MusicNote, tr("Only this song")) {}))) } } } }
