package app.bbmplay

import app.bbmplay.audio.Repeat
import app.bbmplay.data.LyricsFinder
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusMemberName
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.Variant

/** The keys on keyboards and headsets: play, pause, next, previous. */
object MediaKeys {
    /** Set by the window: brings it to the front. */
    var raise: () -> Unit = {}; var quit: () -> Unit = {}
    /** Held here, as macOS calls into it for as long as the app runs. */
    private var playing: NowPlaying? = null
    /** Windows and macOS: the system's own media panel once there is a window; on Windows the plain keys only where that fails. */
    fun panel(app: Bbm, w: java.awt.Window) { if (Desk.mac && playing == null) runCatching { NowPlaying(app).also { playing = it }.follow { note(app, it?.stackTraceToString() ?: "on") } }.onFailure { note(app, it.stackTraceToString()) }
        if (Desk.windows) Thread({ synchronized(this) { shown?.leave(); shown = null }; runCatching { val s = Smtc(app, w); s.follow(); synchronized(this) { shown = s }; note(app, "on") }.onFailure { note(app, it.stackTraceToString()); if (!plain) { plain = true; runCatching { windows(app) } } } }, "media-panel").apply { isDaemon = true; start() } }
    /** It hangs on its window: a window that is drawn anew after a fault needs one of its own. */ private var shown: Smtc? = null; @Volatile private var plain = false
    private fun note(app: Bbm, t: String) { runCatching { java.io.File(app.platform.dir, "panel.txt").writeText(t) } }
    fun start(app: Bbm) { Thread({ runCatching { if (!Desk.windows && !Desk.mac) linux(app) } }, "media-keys").apply { isDaemon = true; start() } }
    private fun on(app: Bbm, f: () -> Unit) { app.scope.launch { f() } }

    private fun windows(app: Bbm) {
        val u = User32.INSTANCE; val keys = listOf(0xB3 to { app.player.toggle() }, 0xB0 to { app.player.next() }, 0xB1 to { app.player.previous() }, 0xB2 to { app.player.pause() })
        keys.forEachIndexed { i, (k, _) -> u.RegisterHotKey(null, i + 1, 0x4000, k) }
        val m = WinUser.MSG(); while (u.GetMessage(m, null, 0, 0) > 0) if (m.message == 0x0312) keys.getOrNull(m.wParam.toInt() - 1)?.let { on(app, it.second) }
    }

    /** Linux desktops show the song and its cover in their own controls through this. */
    @DBusInterfaceName("org.mpris.MediaPlayer2") interface Root : DBusInterface { @DBusMemberName("Raise") fun raise(); @DBusMemberName("Quit") fun quit() }
    @Suppress("FunctionName") @DBusInterfaceName("org.mpris.MediaPlayer2.Player") interface Play : DBusInterface { fun Next(); fun Previous(); fun Pause(); fun PlayPause(); fun Stop(); fun Play(); fun Seek(x: Long); fun OpenUri(u: String); fun SetPosition(o: org.freedesktop.dbus.DBusPath, x: Long)
        class Seeked(path: String, val at: Long) : org.freedesktop.dbus.messages.DBusSignal(path, at) }
    /** The bar and the number on the app's sign in the docks of GNOME, KDE and others. */
    @DBusInterfaceName("com.canonical.Unity.LauncherEntry") interface Dock : DBusInterface { class Update(path: String, val uri: String, val what: Map<String, Variant<*>>) : org.freedesktop.dbus.messages.DBusSignal(path, uri, what) }
    class Mpris(private val app: Bbm) : Root, Play, Properties {
        override fun getObjectPath() = "/org/mpris/MediaPlayer2"; override fun isRemote() = false
        override fun raise() = on(app) { MediaKeys.raise() }; override fun quit() = on(app) { MediaKeys.quit() }
        override fun SetPosition(o: org.freedesktop.dbus.DBusPath, x: Long) = on(app) { if (o.path.endsWith("/${app.player.queue.value.index}")) app.player.seek(x / 1000) }
        /** Panels that know lyrics take them from here. */
        @Volatile var words: Pair<String, String>? = null; @Volatile var cover: Pair<String, String>? = null
        override fun Next() = on(app) { app.player.next() }; override fun Previous() = on(app) { app.player.previous() }; override fun Pause() = on(app) { app.player.pause() }; override fun PlayPause() = on(app) { app.player.toggle() }; override fun Stop() = on(app) { app.player.pause() }; override fun Play() = on(app) { app.player.resume() }
        override fun Seek(x: Long) = on(app) { app.player.seek((app.player.positionMs + x / 1000).coerceAtLeast(0)) }; override fun OpenUri(u: String) = on(app) { app.link(u) }
        fun values(i: String): Map<String, Variant<*>> = if (i.endsWith(".Player")) { val q = app.player.queue.value; val s = app.player.state.value; val t = q.current
            mapOf("PlaybackStatus" to Variant(if (t == null) "Stopped" else if (s.playing) "Playing" else "Paused"), "LoopStatus" to Variant(when (q.repeat) { Repeat.Off -> "None"; Repeat.All -> "Playlist"; Repeat.One -> "Track" }), "Shuffle" to Variant(q.shuffled), "Rate" to Variant(1.0), "MinimumRate" to Variant(1.0), "MaximumRate" to Variant(1.0), "Volume" to Variant(app.player.volume.toDouble()), "Position" to Variant(app.player.positionMs * 1000),
                "CanGoNext" to Variant(true), "CanGoPrevious" to Variant(true), "CanPlay" to Variant(t != null), "CanPause" to Variant(true), "CanSeek" to Variant(true), "CanControl" to Variant(true),
                "Metadata" to Variant(if (t == null) emptyMap() else buildMap<String, Variant<*>> { put("mpris:trackid", Variant(org.freedesktop.dbus.DBusPath("/app/onewave/track/${q.index}"))); put("xesam:title", Variant(t.title)); put("xesam:artist", Variant(t.artists.map { it.name }, "as")); t.album?.let { put("xesam:album", Variant(it.name)) }; put("mpris:length", Variant(app.player.durationMs * 1000)); cover?.takeIf { it.first == t.id }?.let { put("mpris:artUrl", Variant(it.second)) }; words?.takeIf { it.first == t.id }?.let { put("xesam:asText", Variant(it.second)) } }, "a{sv}")) }
            else mapOf("CanQuit" to Variant(true), "CanRaise" to Variant(true), "HasTrackList" to Variant(false), "Identity" to Variant("1-wave"), "DesktopEntry" to Variant("1-wave"), "SupportedUriSchemes" to Variant(listOf("https"), "as"), "SupportedMimeTypes" to Variant(emptyList<String>(), "as"))
        @Suppress("UNCHECKED_CAST") override fun <A : Any?> Get(i: String, n: String): A = values(i)[n]!! as A
        override fun <A : Any?> Set(i: String, n: String, v: A) { val x = (v as? Variant<*>)?.value ?: v; when (n) { "Volume" -> on(app) { app.player.volume((x as Double).toFloat().coerceIn(0f, 1f)) }; "Shuffle" -> on(app) { if (x != app.player.queue.value.shuffled) app.player.toggleShuffle() }; "LoopStatus" -> on(app) { val w = when (x) { "Playlist" -> Repeat.All; "Track" -> Repeat.One; else -> Repeat.Off }; repeat(3) { if (app.player.queue.value.repeat != w) app.player.cycleRepeat() } } } }
        override fun GetAll(i: String) = values(i)
    }
    private fun linux(app: Bbm) {
        val c = DBusConnectionBuilder.forSessionBus().build(); val m = Mpris(app); c.exportObject("/org/mpris/MediaPlayer2", m); c.requestBusName("org.mpris.MediaPlayer2.onewave")
        val news = MutableStateFlow(0)
        (app.platform as? Desk)?.dock = { l -> app.scope.launch(Dispatchers.IO) { runCatching { c.sendMessage(Dock.Update("/com/canonical/unity/launcherentry/1", "application://1-wave.desktop", mapOf("progress" to Variant((l?.share ?: 0f).toDouble()), "progress-visible" to Variant(l != null && (l.left > 0 || l.paused)), "count" to Variant((l?.left ?: 0).toLong()), "count-visible" to Variant((l?.left ?: 0) > 1)))) } } }
        app.scope.launch(Dispatchers.IO) { app.player.queue.map { it.current }.distinctUntilChangedBy { it?.id to it?.art }.collectLatest { t -> if (t == null) return@collectLatest; coroutineScope { launch { Pictures.file(app, t)?.let { m.cover = t.id to "file://" + it.toURI().rawPath; news.value++ } }; launch { app.player.state.first { it.playing }; runCatching { LyricsFinder.find(t) }.getOrNull()?.let { l -> m.words = t.id to l.lines.joinToString("\n") { if (l.synced) "[%02d:%05.2f]%s".format(java.util.Locale.ROOT, it.start / 60_000, it.start % 60_000 / 1000.0, it.text) else it.text }; news.value++ } } } } }
        // A jump in the song is told at once, so that every panel's bar stands where the music is.
        app.scope.launch(Dispatchers.IO) { var at = app.player.positionMs; var on = System.currentTimeMillis(); while (true) { delay(500); val p = app.player.positionMs; val now = System.currentTimeMillis(); val due = at + if (app.player.state.value.playing) now - on else 0; if (kotlin.math.abs(p - due) > 1200) runCatching { c.sendMessage(Play.Seeked("/org/mpris/MediaPlayer2", p * 1000)) }; at = p; on = now } }
        app.scope.launch(Dispatchers.IO) { combine(app.player.queue, app.player.state, news) { q, s, n -> listOf(q.current, s.playing, q.shuffled to q.repeat, n) }.distinctUntilChanged().collect { runCatching { c.sendMessage(Properties.PropertiesChanged("/org/mpris/MediaPlayer2", "org.mpris.MediaPlayer2.Player", m.values("org.mpris.MediaPlayer2.Player") - "Position", emptyList())) } } }
    }
}
