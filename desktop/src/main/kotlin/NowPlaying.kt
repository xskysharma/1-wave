package app.bbmplay

import com.sun.jna.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/** The Mac's own media panel: the song, its cover, the buttons and the place in the song, in the menu bar, in Control Centre and on the lock screen. The keys on the keyboard and on headphones come this way too.
 *  It speaks to the MediaPlayer framework through the runtime of Objective-C, always on the Mac's main thread. */
internal class NowPlaying(private val app: Bbm) {
    private val objc = NativeLibrary.getInstance("/usr/lib/libobjc.A.dylib"); private val system = NativeLibrary.getInstance("/usr/lib/libSystem.B.dylib")
    private val media = NativeLibrary.getInstance("/System/Library/Frameworks/MediaPlayer.framework/MediaPlayer")

    // ---- Objective-C
    private val send = objc.getFunction("objc_msgSend"); private val names = ConcurrentHashMap<String, Pointer>()
    private fun sel(n: String): Pointer = names.getOrPut(n) { objc.getFunction("sel_registerName").invokePointer(arrayOf(n)) }
    private fun kind(n: String): Pointer = objc.getFunction("objc_getClass").invokePointer(arrayOf(n)) ?: throw IllegalStateException("There is no $n")
    private fun Pointer.ask(what: String, vararg a: Any?): Pointer? = send.invokePointer(arrayOf(this, sel(what), *a))
    private fun Pointer.tell(what: String, vararg a: Any?) { send.invokeVoid(arrayOf(this, sel(what), *a)) }
    private fun text(s: String): Pointer? { val b = s.toByteArray(); val m = Memory(b.size + 1L); m.write(0, b, 0, b.size); m.setByte(b.size.toLong(), 0); return kind("NSString").ask("stringWithUTF8String:", m) }
    private fun number(x: Double): Pointer? = kind("NSNumber").ask("numberWithDouble:", x)
    /** A name that the framework keeps as a constant. */
    private fun key(n: String): Pointer = media.getGlobalVariableAddress(n).getPointer(0)

    // ---- the main thread
    interface Work : Callback { fun call(context: Pointer?) }
    private val jobs = ConcurrentLinkedQueue<() -> Unit>(); private val queue = system.getGlobalVariableAddress("_dispatch_main_q")
    private val worker = object : Work { override fun call(context: Pointer?) { while (true) { val j = jobs.poll() ?: break; runCatching(j).onFailure { it.printStackTrace() } } } }
    private fun main(f: () -> Unit) { jobs += f; system.getFunction("dispatch_async_f").invokeVoid(arrayOf(queue, null, worker)) }

    // ---- the buttons
    interface Pressed : Callback { fun call(self: Pointer?, sel: Pointer?, event: Pointer?): Long }
    @Volatile private var buttons = emptyMap<Pointer, (Pointer) -> Unit>()
    private val pressed = object : Pressed { override fun call(self: Pointer?, sel: Pointer?, event: Pointer?): Long { val f = event?.ask("command")?.let { buttons[it] } ?: return 200L /* it failed */; runCatching { f(event) }; return 0L } }
    private fun act(f: () -> Unit): (Pointer) -> Unit = { app.scope.launch { f() } }
    private var place: Pointer? = null
    private fun listen() {
        val c = objc.getFunction("objc_allocateClassPair").invokePointer(arrayOf(kind("NSObject"), "OneWaveButtons", 0L))
        if (c != null) { objc.getFunction("class_addMethod").invokeInt(arrayOf(c, sel("pressed:"), pressed, "q@:@")); objc.getFunction("objc_registerClassPair").invokeVoid(arrayOf(c)) }
        val me = kind("OneWaveButtons").ask("alloc")!!.ask("init")!!; val centre = kind("MPRemoteCommandCenter").ask("sharedCommandCenter")!!
        val p = app.player; val all = HashMap<Pointer, (Pointer) -> Unit>()
        fun button(n: String, f: (Pointer) -> Unit): Pointer { val b = centre.ask(n)!!; all[b] = f; b.tell("addTarget:action:", me, sel("pressed:")); return b }
        button("playCommand", act { p.resume() }); button("pauseCommand", act { p.pause() }); button("stopCommand", act { p.pause() }); button("togglePlayPauseCommand", act { p.toggle() })
        button("nextTrackCommand", act { p.next() }); button("previousTrackCommand", act { p.previous() })
        place = button("changePlaybackPositionCommand") { e -> val s = send.invokeDouble(arrayOf(e, sel("positionTime"))); if (s.isFinite()) app.scope.launch { p.seek((s * 1000).toLong().coerceAtLeast(0)) } }
        buttons = all
    }

    // ---- the cover: the panel asks for it by calling a block, on a thread of its own
    interface Drawn : Callback { fun call(block: Pointer?, width: Double, height: Double): Pointer? }
    private var picture: Pointer? = null; private var whose: String? = null; private val old = ArrayDeque<Pointer>(); /** The newest cover there was: never nothing, as the panel may ask late. */ @Volatile private var last: Pointer? = null
    private val drawn = object : Drawn { override fun call(block: Pointer?, width: Double, height: Double): Pointer? = last }
    private val shape = Memory(16).apply { setLong(0, 0L); setLong(8, 32L) }
    /** A block as the compiler lays it down: its kind, a mark that it holds nothing, the function and its size. */
    private val block = Memory(32).apply { setPointer(0, system.getGlobalVariableAddress("_NSConcreteGlobalBlock")); setInt(8, 1 shl 28); setInt(12, 0); setPointer(16, CallbackReference.getFunctionPointer(drawn)); setPointer(24, shape) }
    private fun cover(id: String?, f: File?) {
        val n = f?.let { x -> text(x.path)?.let { kind("NSImage").ask("alloc")?.ask("initWithContentsOfFile:", it) } }
        // The panel may still be drawing the one before: only the one before that is let go.
        picture?.let { old.addLast(it) }; picture = n; whose = id; if (n != null) last = n; while (old.size > 2) old.removeFirst().tell("release")
    }

    // ---- the song
    private fun show() {
        val info = kind("MPNowPlayingInfoCenter").ask("defaultCenter") ?: return; val t = app.player.queue.value.current
        if (t == null) { info.tell("setNowPlayingInfo:", null); info.tell("setPlaybackState:", 3L); return }
        val on = app.player.state.value.playing; val d = kind("NSMutableDictionary").ask("dictionary") ?: return
        fun put(k: String, v: Pointer?) { if (v != null) d.tell("setObject:forKey:", v, key(k)) }
        put("MPMediaItemPropertyTitle", text(t.title)); put("MPMediaItemPropertyArtist", text(t.artist)); t.album?.let { put("MPMediaItemPropertyAlbumTitle", text(it.name)) }
        val length = app.player.durationMs
        if (t.live) put("MPNowPlayingInfoPropertyIsLiveStream", number(1.0)) else { if (length > 0) put("MPMediaItemPropertyPlaybackDuration", number(length / 1000.0)); put("MPNowPlayingInfoPropertyElapsedPlaybackTime", number(app.player.positionMs / 1000.0)) }
        put("MPNowPlayingInfoPropertyPlaybackRate", number(if (on) 1.0 else 0.0))
        if (picture != null && whose == t.id) kind("MPMediaItemArtwork").ask("alloc")?.ask("initWithBoundsSize:requestHandler:", 600.0, 600.0, block)?.let { a -> put("MPMediaItemPropertyArtwork", a); a.tell("release") }
        place?.tell("setEnabled:", if (t.live) 0 else 1)
        info.tell("setNowPlayingInfo:", d); info.tell("setPlaybackState:", if (on) 1L else 2L)
    }

    /** Follows the player from now on. [done] hears whether the panel took the buttons. */
    fun follow(done: (Throwable?) -> Unit) {
        main { runCatching { listen(); show() }.let { done(it.exceptionOrNull()) } }
        val player = app.player
        app.scope.launch(Dispatchers.IO) { combine(player.queue.map { it.current }, player.state.map { it.playing }) { t, on -> t to on }.distinctUntilChanged().collect { main(::show) } }
        app.scope.launch(Dispatchers.IO) { player.queue.map { it.current }.distinctUntilChangedBy { it?.id to it?.art }.collectLatest { t -> main { cover(null, null); show() }; val f = t?.let { Pictures.file(app, it) }; if (f != null) main { cover(t.id, f); show() } } }
        // The panel counts on by itself. It is told again only after a jump, and once the length is known.
        app.scope.launch(Dispatchers.IO) { var at = player.positionMs; var long = player.durationMs; var was = System.currentTimeMillis()
            while (true) { delay(500); val p = player.positionMs; val l = player.durationMs; val now = System.currentTimeMillis(); val due = at + if (player.state.value.playing) now - was else 0; if (kotlin.math.abs(p - due) > 1200 || l != long) main(::show); at = p; long = l; was = now } }
    }
}
