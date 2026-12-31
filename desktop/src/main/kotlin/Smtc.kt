package app.bbmplay

import app.bbmplay.audio.Repeat
import com.sun.jna.*
import com.sun.jna.Function as JFunction
import com.sun.jna.platform.win32.*
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

/** Windows' own media panel: the song, its cover, the buttons and the place in the song, on the lock screen, above the volume and in the notification centre. It speaks to Windows directly, by the numbers of its published interfaces. */
internal class Smtc(private val app: Bbm, window: java.awt.Window) {
    private val com = NativeLibrary.getInstance("combase"); private val keep = ArrayList<Any>()
    private fun id(s: String) = Memory(16).also { m -> val u = UUID.fromString(s); m.setInt(0, (u.mostSignificantBits ushr 32).toInt()); m.setShort(4, (u.mostSignificantBits ushr 16).toShort()); m.setShort(6, u.mostSignificantBits.toShort()); for (i in 0..7) m.setByte(8L + i, (u.leastSignificantBits ushr (56 - 8 * i)).toByte()) }
    private fun ok(h: Int, what: String) { if (h < 0) throw IllegalStateException("$what: ${"%08x".format(h)}") }
    private fun Pointer.call(n: Int, vararg a: Any?): Int = JFunction.getFunction(getPointer(0).getPointer(n * 8L)).invokeInt(arrayOf(this, *a))
    private fun Pointer.get(n: Int, vararg a: Any?): Pointer { val r = PointerByReference(); ok(call(n, *a, r), "call $n"); return r.value ?: throw IllegalStateException("nothing from $n") }
    private fun Pointer.cast(i: String) = get(0, id(i))
    private fun Pointer.free() { call(2) }
    private inline fun <T> text(s: String, f: (Pointer?) -> T): T { val r = PointerByReference(); ok(com.getFunction("WindowsCreateString").invokeInt(arrayOf(WString(s), s.length, r)), "text"); try { return f(r.value) } finally { com.getFunction("WindowsDeleteString").invokeInt(arrayOf(r.value)) } }
    private fun factory(name: String, i: String): Pointer = text(name) { n -> val r = PointerByReference(); ok(com.getFunction("RoGetActivationFactory").invokeInt(arrayOf(n, id(i), r)), name); r.value }

    // ---- what Windows calls when a button is pressed
    interface Query : Callback { fun call(self: Pointer, i: Pointer, out: Pointer): Int }
    interface Count : Callback { fun call(self: Pointer): Int }
    interface Heard : Callback { fun call(self: Pointer, from: Pointer?, args: Pointer?): Int }
    private fun handler(i: String, f: (Pointer) -> Unit): Pointer { val me = Memory(8); val table = Memory(32); val own = listOf(i, "00000000-0000-0000-c000-000000000046", "94ea2b94-e9cc-49e0-c0ff-ee64ca8f5b90").map { id(it).getByteArray(0, 16) }
        val q = object : Query { override fun call(self: Pointer, i: Pointer, out: Pointer): Int { val fine = i.getByteArray(0, 16).let { x -> own.any { it.contentEquals(x) } }; out.setPointer(0, if (fine) self else null); return if (fine) 0 else 0x80004002.toInt() } }
        val c = object : Count { override fun call(self: Pointer) = 2 }; val h = object : Heard { override fun call(self: Pointer, from: Pointer?, args: Pointer?): Int { runCatching { args?.let(f) }; return 0 } }
        table.setPointer(0, CallbackReference.getFunctionPointer(q)); table.setPointer(8, CallbackReference.getFunctionPointer(c)); table.setPointer(16, CallbackReference.getFunctionPointer(c)); table.setPointer(24, CallbackReference.getFunctionPointer(h)); me.setPointer(0, table); keep.addAll(listOf(me, table, q, c, h)); return me }

    private val panel: Pointer; private val more: Pointer; private val face: Pointer; private val music: Pointer; private val album: Pointer
    init {
        com.getFunction("RoInitialize").invokeInt(arrayOf(1)); val f = factory("Windows.Media.SystemMediaTransportControls", "ddb0472d-c911-4a1f-86d9-dc3d71a95f5a")
        panel = f.get(6, WinDef.HWND(Native.getComponentPointer(window)), id("99fa3ff4-1742-42a6-902e-087d41f965ec")); f.free()
        more = panel.cast("ea98d2f6-7f3c-4af2-a586-72889808efb1"); face = panel.get(8); face.call(7, 1); music = face.get(12); album = music.cast("00368462-97d3-44b9-b00f-008afcefaf18")
        for (n in listOf(11, 13, 17, 25, 27)) ok(panel.call(n, 1.toByte()), "button $n")
        val token = Memory(8)
        ok(panel.call(32, handler("0557e996-7b23-5bae-aa81-ea0d671143a4") { a -> val b = Memory(4); a.call(6, b); val k = b.getInt(0); app.scope.launch { when (k) { 0 -> app.player.resume(); 1, 2 -> app.player.pause(); 6 -> app.player.next(); 7 -> app.player.previous() } } }, token), "buttons")
        more.call(13, handler("44e34f15-bdc0-50a7-ace4-39e91fb753f1") { a -> val t = Memory(8); a.call(6, t); val ms = t.getLong(0) / 10_000; app.scope.launch { app.player.seek(ms); delay(150); withContext(Dispatchers.IO) { runCatching { place() } } } }, token)
    }
    private fun names(title: String, artist: String, record: String) { text(title) { music.call(7, it) }; text(artist) { music.call(11, it) }; text(record) { album.call(7, it) }; face.call(17) }
    private fun cover(f: java.io.File?) { if (f == null) face.call(11, Pointer.NULL) else { val r = PointerByReference(); ok(NativeLibrary.getInstance("shcore").getFunction("CreateRandomAccessStreamOnFile").invokeInt(arrayOf(WString(f.path), 0, id("905a0fe1-bc53-11df-8c49-001e4fc686da"), r)), "cover"); val s = factory("Windows.Storage.Streams.RandomAccessStreamReference", "857309dc-3fbf-4e7d-986f-ef3b1a07a964"); val ref = s.get(8, r.value); face.call(11, ref); ref.free(); s.free(); r.value.free() }; face.call(17) }
    @Synchronized fun place() { val r = PointerByReference(); text("Windows.Media.SystemMediaTransportControlsTimelineProperties") { n -> ok(com.getFunction("RoActivateInstance").invokeInt(arrayOf(n, r)), "time") }; val t = r.value.cast("5125316a-c3a2-475b-8507-93534dc88f15"); r.value.free(); val end = app.player.durationMs * 10_000; t.call(7, 0L); t.call(11, 0L); t.call(9, end); t.call(13, end); t.call(15, (app.player.positionMs * 10_000).coerceIn(0, maxOf(end, 0L))); more.call(12, t); t.free() }

    private var following: Job? = null
    /** The window it belonged to is gone. */
    fun leave() { following?.cancel() }
    /** Follows the player on a thread that belongs to it alone. */
    fun follow() { val own = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "windows-media").apply { isDaemon = true } }.asCoroutineDispatcher()
        following = app.scope.launch(own) { com.getFunction("RoInitialize").invokeInt(arrayOf(1)); runCatching { place() }
            launch { combine(app.player.state, app.player.queue) { s, q -> Triple(if (q.current == null) 0 else if (s.playing) 3 else 4, q.shuffled, q.repeat) }.distinctUntilChanged().collect { (s, x, r) -> panel.call(7, s); more.call(9, (if (x) 1 else 0).toByte()); more.call(7, when (r) { Repeat.Off -> 0; Repeat.One -> 1; Repeat.All -> 2 }); runCatching { place() } } }
            launch { combine(app.player.queue.map { it.current }.distinctUntilChanged(), app.verse.line) { t, l -> t to l }.distinctUntilChanged().collect { (t, l) -> if (t != null) runCatching { if (l == null) names(t.title, t.artist, t.album?.name.orEmpty()) else names("${t.title} • ${t.artist}", l.ifEmpty { t.artist }, t.album?.name.orEmpty()) } } }
            launch { app.player.queue.map { it.current }.distinctUntilChangedBy { it?.id to it?.art }.collectLatest { t -> val f = t?.let { Pictures.file(app, it) }; runCatching { cover(f) } } }
            while (true) { delay(4000); if (app.player.state.value.playing) runCatching { place() } } } }
}
