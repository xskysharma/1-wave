package app.bbmplay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** What goes on beside the music: talking that is skipped, liked songs that are fetched, and the listening diary. */
class Extras(private val app: Bbm) {
    val listens = Listens(app.platform.dir, { app.platform.secret("listenbrainz") }, { app.library.data.value.settings.listenHost }, app.platform.version)
    /** The name the diary belongs to, and what is wrong with it. */
    var diary by mutableStateOf(app.platform.secret("listenbrainz.name")); private set
    var trouble by mutableStateOf<String?>(null)

    init {
        app.scope.launch { app.player.queue.map { it.current }.distinctUntilChangedBy { it?.id }.combine(app.library.data.map { it.settings.skipTalk }.distinctUntilChanged()) { t, on -> t.takeIf { on } }.collectLatest { t -> if (t != null && t.video) skip(t) } }
        app.scope.launch { app.library.data.map { d -> d.liked.takeIf { d.settings.keepLiked } }.distinctUntilChanged { a, b -> a === b }.let { flow -> var before: Set<String>? = null; var first = true
            // At the start only what is new counts: a download that was deleted on purpose doesn't come back.
            flow.collect { l -> val had = before; before = l?.mapTo(HashSet()) { it.id }; val start = first; first = false; if (l != null && !start) fetch(if (had == null) l else l.filter { it.id !in had }) } } }
        app.scope.launch { diary() }
        app.scope.launch { delay(20_000); while (true) { flush(); delay(600_000) } }
    }

    private suspend fun skip(t: Track) { app.player.state.first { it.playing && !it.waiting }; if (app.player.state.value.stream?.from != null) return; val l = Skips.of(t, app.player.durationMs).toMutableList()
        while (l.isNotEmpty()) { val at = app.player.positionMs; if (!app.player.state.value.playing || app.player.state.value.waiting) { delay(300); continue }
            val s = l.firstOrNull { at >= it.from - 60 && at < it.to - 400 }
            // Each part is skipped once: whoever goes back into it wants to hear it.
            if (s != null) { l.remove(s); val end = app.player.durationMs; app.player.seek(if (end > 0) minOf(s.to, end - 300) else s.to); app.say("Skipped a part without music"); delay(400); continue }
            delay((l.filter { it.from > at }.minOfOrNull { it.from - at } ?: 500L).coerceIn(40, 500)) } }

    internal fun wanted(l: List<Track>) = l.filter { t -> !t.live && t.source != Source.File && !app.downloads.has(t.id) && app.downloads.jobs.none { it.track.id == t.id } }
    private fun fetch(l: List<Track>) { val new = wanted(l); if (new.isNotEmpty()) app.downloads.add(new) }

    private suspend fun diary() { var id: String? = null; var last = 0L; var sent = false; var told = false; var sentAt = 0L
        while (true) { delay(1000); if (diary == null) continue; val t = app.player.queue.value.current ?: continue; val h = app.player.heardMs
            if (t.id != id) { id = t.id; sent = false; told = false; sentAt = 0 } else if (h < last) { sent = false; told = false }; last = h
            if (!told && h in 3000..60_000) { told = true; app.scope.launch { listens.now(t) } }
            val length = app.player.durationMs
            // After a break in the network the same song counts from zero again, but it is still one listening.
            if (!sent && Listens.enough(h, length)) { sent = true; val now = System.currentTimeMillis(); if (now - sentAt > length / 2) { sentAt = now; app.scope.launch { listens.heard(t, (now - h) / 1000); flush() } } } } }
    private suspend fun flush() { if (diary != null) trouble = listens.send() }

    /** Connects the diary; throws when the token isn't valid. */
    suspend fun connect(host: String, token: String) { val name = Listens.check(host, token.trim()); app.library.settings { it.copy(listenHost = host.trim()) }
        app.platform.secret("listenbrainz", token.trim()); app.platform.secret("listenbrainz.name", name.ifEmpty { "Connected" }); diary = name.ifEmpty { "Connected" }; trouble = null; flush() }
    suspend fun disconnect() { app.platform.secret("listenbrainz", null); app.platform.secret("listenbrainz.name", null); diary = null; trouble = null; listens.forget() }

    var proxy by mutableStateOf(Net.proxy); private set
    fun through(p: ProxyAddress?) { app.platform.secret("proxy", p?.full); Net.configureProxy(p); proxy = p }
}
