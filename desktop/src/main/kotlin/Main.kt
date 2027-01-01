package app.bbmplay

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.compose.foundation.window.WindowDraggableArea
import app.bbmplay.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import app.bbmplay.data.Look
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import java.io.File
import java.io.RandomAccessFile

/** The badge, smooth at every size. */
val Badge: androidx.compose.ui.graphics.ImageBitmap by lazy { org.jetbrains.skia.Image.makeFromEncoded(Desk::class.java.getResourceAsStream("/raw/badge.webp")!!.use { it.readBytes() }).toComposeImageBitmap() }
object Mark : Painter() { override val intrinsicSize = Size(256f, 256f); override fun DrawScope.onDraw() = drawImage(Badge, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.High) }

/** Rows that are about to come into sight are made ready between two pictures. Compose leaves this place empty on a computer, and a whole shelf would be built within the picture that first shows it. */
@OptIn(InternalComposeUiApi::class)
internal object Ahead : androidx.compose.ui.platform.PlatformPrefetchScheduler, Runnable {
    private val near = ArrayDeque<androidx.compose.ui.platform.PlatformPrefetchRequest>(); private val far = ArrayDeque<androidx.compose.ui.platform.PlatformPrefetchRequest>(); private var on = false; private var tries = 0; var done = 0
    override fun scheduleHighPriorityPrefetch(request: androidx.compose.ui.platform.PlatformPrefetchRequest) { near.addLast(request); go() }
    override fun scheduleLowPriorityPrefetch(request: androidx.compose.ui.platform.PlatformPrefetchRequest) { far.addLast(request); go() }
    // A prefetch can enqueue more work while executing. Keep the gate closed
    // until the queue is empty, including the delay between batches.
    private val nextBatch: javax.swing.Timer by lazy {
        javax.swing.Timer(6) { this@Ahead.run() }.apply { isRepeats = false }
    }
    private fun go() { if (!on) { on = true; java.awt.EventQueue.invokeLater(this) } }
    override fun run() {
        val end = System.nanoTime() + 3_000_000L
        val time = object : androidx.compose.ui.platform.PlatformPrefetchRequestScope {
            override fun availableTimeNanos() =
                (end - System.nanoTime() + (tries - 3).coerceAtLeast(0) * 1_000_000L).coerceAtLeast(0L)
        }
        try {
            while (System.nanoTime() < end) {
                val queue = if (near.isNotEmpty()) near else far
                val request = queue.removeFirstOrNull() ?: break
                if (with(request) { time.execute() }) {
                    queue.addFirst(request)
                    tries++
                    break
                }
                tries = 0
                done++
            }
        } finally {
            if (near.isEmpty() && far.isEmpty()) on = false else nextBatch.restart()
        }
    }
}
/** Keep a working renderer across upgrades. Native faults may bypass JVM handlers. */
private val Roads = listOf("ANGLE", "DIRECT3D", "SOFTWARE_FAST")
private val driverFrame = Regex("skiko|libEGL|libGLES|d3d|dxgi|nvwgf|nvoglv|nvgpu|igd|igc|igxe|amdx|atidx|atiu|qcdx", RegexOption.IGNORE_CASE)
private fun road(desk: Desk): File? {
    if (!System.getenv("SKIKO_RENDER_API").isNullOrBlank() || !System.getProperty("skiko.renderApi").isNullOrBlank()) return null
    val saved = File(desk.dir, "road.txt")
    val pending = File(desk.dir, "renderer-starting")
    val index = runCatching { saved.readText().trim().substringAfterLast(' ').toInt() }.getOrDefault(0).coerceIn(Roads.indices)
    var failed = runCatching { pending.readText() == Roads[index] }.getOrDefault(false)
    val crashes = System.getProperty("bbmplay.parts")?.let { File(it).parentFile?.parentFile }
        ?.listFiles { f -> f.isFile && f.name.startsWith("crash-") && f.extension == "txt" }.orEmpty()
    for (report in crashes.sortedBy { it.lastModified() }) runCatching {
        val frame = report.useLines { lines -> lines.take(40).joinToString("\n") }.substringAfter("Problematic frame", "").take(300)
        if (driverFrame.containsMatchIn(frame)) failed = true
        report.copyTo(File(desk.dir, "crash.txt"), overwrite = true)
        report.delete()
    }
    val next = if (failed) (index + 1).coerceAtMost(Roads.lastIndex) else index
    System.setProperty("skiko.rendering.angle.enabled", (next == 0).toString())
    System.setProperty("skiko.renderApi", Roads[next])
    runCatching { saved.writeText(desk.version + " " + next) }
    return pending
}

/** What a second start hands to the app that runs already: a link, or only the wish to see the window. Each has a file of its own and appears whole, so that nothing is read half and nothing is lost when two come together. */
internal class Handed(private val dir: File) {
    fun give(words: String) { val f = File(dir, "open-%020d-%s.txt".format(java.util.Locale.ROOT, System.currentTimeMillis(), java.util.UUID.randomUUID())); val n = File(f.path + ".new"); n.writeText(words); java.nio.file.Files.move(n.toPath(), f.toPath()) }
    fun take(): List<String> = dir.listFiles { f -> f.name == "open.txt" || f.name.startsWith("open-") && f.name.endsWith(".txt") }.orEmpty().sortedBy { it.name }.map { f -> runCatching { f.readText() }.getOrDefault("").also { f.delete() } }
}

// Keep single-instance ownership reachable until process exit.
private var instanceLock: java.nio.channels.FileLock? = null
/** The app that runs. */
internal var main: Desk? = null
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
fun main(args: Array<String>) {
    System.setProperty("skiko.vsync.enabled", "true"); /* Room for a whole page of covers on the graphics chip: with less it lets go of pictures that are still in sight and sends them again and again. */ /* A chip without memory of its own takes it from the computer: half on a small one. */ val ram = if (Desk.windows) runCatching { com.sun.jna.platform.win32.WinBase.MEMORYSTATUSEX().also { com.sun.jna.platform.win32.Kernel32.INSTANCE.GlobalMemoryStatusEx(it) }.ullTotalPhys.toLong() }.getOrDefault(0L) else 0L; System.setProperty("skiko.gpu.resourceCacheLimit", "${(if (ram in 1..(10L shl 30)) 256L else 512L) shl 20}"); System.setProperty("awt.application.name", "1-wave"); System.setProperty("sun.awt.X11.XWMClass", "1-wave")
    runCatching { val f = Class.forName("sun.awt.X11.XToolkit").getDeclaredField("awtAppClassName"); f.isAccessible = true; f.set(null, "1-wave") }
    val desk = Desk(); desk.dir.mkdirs(); val words = Handed(desk.dir)
    // A second start hands its link over and leaves.
    Thread.setDefaultUncaughtExceptionHandler { _, e -> fault(desk, e) }
    val channel = RandomAccessFile(File(desk.dir, "running"), "rw").channel
    instanceLock = channel.tryLock()
    if (instanceLock == null) {
        channel.close()
        words.give(args.joinToString(" "))
        return
    }
    val starting = if (Desk.windows) road(desk) else null
    words.take(); if (args.isNotEmpty()) words.give(args.joinToString(" "))
    desk.empty(20_000); main = desk; val app = runBlocking(Dispatchers.Main) { Bbm(desk) }; desk.said = { app.say(it) }; if (Learn.on) runBlocking(Dispatchers.Main) { Learn.fill(app) }
    Runtime.getRuntime().addShutdownHook(Thread { app.library.save() })
    if (Desk.windows) runCatching { com.sun.jna.NativeLibrary.getInstance("shell32").getFunction("SetCurrentProcessExplicitAppUserModelID").invokeInt(arrayOf(com.sun.jna.WString("xskysharma.1wave"))) }
    if (ram in 1..(10L shl 30) || System.getProperty("skiko.renderApi") == "SOFTWARE_FAST") app.light = true
    pictures(desk, (if (app.light) 96L else 160L) shl 20, app.covers); MediaKeys.start(app); if (Desk.windows) lines = { (it.awtEventOrNull as? java.awt.event.MouseWheelEvent)?.let { e -> if (e.scrollType == java.awt.event.MouseWheelEvent.WHEEL_BLOCK_SCROLL) 20f else e.scrollAmount.toFloat() } ?: 3f }
    // Arm only after data and audio initialization. A second launch cannot reset this marker.
    starting?.let { marker ->
        runCatching { marker.writeText(System.getProperty("skiko.renderApi")) }
        Runtime.getRuntime().addShutdownHook(Thread { marker.delete() })
    }
    watch(desk)
    // The guard below sees only what goes wrong inside a window. Anything beside it would end the pictures and leave the rest running unseen, so that a click on the icon does nothing: then the windows are opened anew.
    var ends = 0; while (true) try { application(exitProcessOnExit = false) {
        val box = remember { java.util.prefs.Preferences.userRoot().node("1-wave") }; val st = remember { val w = box.getInt("mw", 1320).coerceIn(420, 4000); val h = box.getInt("mh", 860).coerceIn(320, 3000); val r = Room.first()?.let { Room.again(w, h, box.getInt("mx", Int.MIN_VALUE), box.getInt("my", 0), it, Room.all()) }
            WindowState(size = DpSize((r?.width ?: w).dp, (r?.height ?: h).dp), position = r?.let { WindowPosition(it.x.dp, it.y.dp) } ?: WindowPosition(Alignment.Center)) }; var shown by remember { mutableStateOf(true) }; var small by desk::small; val q by app.player.queue.collectAsState(); val playing by remember(app) {
            app.player.state.map { it.playing }.distinctUntilChanged()
        }.collectAsState(app.player.state.value.playing)
        val tray = rememberTrayState()
        val title = q.current?.takeIf { playing }?.let { "${it.title} • ${it.artist}" } ?: "1-wave"; var life by remember { mutableIntStateOf(0) }; val falls = remember { ArrayDeque<Long>() }
        fun quit() { runCatching { app.player.pause() }; runCatching { app.library.save() }; exitApplication() }; fun front() { shown = true; small = false; st.isMinimized = false; desk.window?.toFront() }
        LaunchedEffect(Unit) { desk.notes = { a, b -> tray.sendNotification(Notification(a, b)) }; snapshotFlow { Triple(st.size, st.placement, st.position) }.collectLatest { (z, p, o) -> delay(600); if (st.isMinimized) return@collectLatest; if (p != WindowPlacement.Fullscreen) box.putBoolean("max", p == WindowPlacement.Maximized); if (p == WindowPlacement.Floating && z.isSpecified) { box.putInt("mw", z.width.value.toInt()); box.putInt("mh", z.height.value.toInt()); if (o.isSpecified) { box.putInt("mx", o.x.value.toInt()); box.putInt("my", o.y.value.toInt()) } } } }
        // The large window makes room for the small one, and waits in the taskbar.
        
        // Hidden for a while, the app hands back the memory of its pictures; they are read from the disk again when it returns.
        LaunchedEffect(shown) { if (shown) app.leaving = false else { delay(20_000); forgetPictures(coil3.PlatformContext.INSTANCE) } }
        LaunchedEffect(small) { if (small && shown) st.isMinimized = true }
        // A fault in one picture must never end the music: it is written down, and the window is drawn anew from the start page.
        val guard = remember { WindowExceptionHandlerFactory { w -> WindowExceptionHandler { e -> fault(desk, e); val now = System.currentTimeMillis(); falls.addLast(now); while (falls.isNotEmpty() && now - falls.first() > 20_000) falls.removeFirst(); if (falls.size > 4) { app.library.save(); kotlin.system.exitProcess(1) }; app.nav.studio = 0; app.light = true; app.nav.fresh(); life++ } } }
        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides guard) { key(life) {
            val closeWindow: () -> Unit = { quit() }
        val custom = remember { life == 0 && System.getenv("ONEWAVE_NATIVE_FRAME") != "1" && !System.getProperty("os.name").startsWith("Mac") }
        Window(closeWindow, st, shown, title, Mark, undecorated = custom, onKeyEvent = { app.nav.keys?.invoke(it) == true }) {
                val look by remember { app.library.data.map { it.settings.look }.distinctUntilChanged() }.collectAsState(app.library.data.value.settings.look); val night = look.night(androidx.compose.foundation.isSystemInDarkTheme()); val frame = remember(look, night) { themePaint(look, night, false, null) }
                if (!custom) LaunchedEffect(night) { bar(window, night) }
                LaunchedEffect(Unit) {
                    if (starting != null) {
                        repeat(3) { withFrameNanos { } }
                        withContext(Dispatchers.IO) { starting.delete() }
                    }
                }
                LaunchedEffect(Unit) { desk.window = window; var was = st.placement; desk.wider = { on -> if (on) { if (st.placement != WindowPlacement.Fullscreen) { was = st.placement; st.placement = WindowPlacement.Fullscreen } } else if (st.placement == WindowPlacement.Fullscreen) st.placement = was }; MediaKeys.raise = { front() }; MediaKeys.quit = { quit() }; MediaKeys.panel(app, window); window.minimumSize = Room.least(Room.first()); while (true) { val t = withContext(Dispatchers.IO) { words.take() }; if (t.isNotEmpty()) { front(); t.filter { it.isNotBlank() }.forEach { app.link(it) } }; delay(700) } }
                // It opens as it was left, also when it filled the screen.
                val large = remember { life == 0 && ends == 0 && box.getBoolean("max", false) }; LaunchedEffect(Unit) { if (large) { withFrameNanos { }; st.placement = WindowPlacement.Maximized } }
                // A second screen that is unplugged, or another scale, must not leave the keys where nobody sees them.
                if (custom) DisposableEffect(Unit) { fun look() { if (Desk.windows) Room.large(window); if (st.placement == WindowPlacement.Floating && window.extendedState == java.awt.Frame.NORMAL && window.isShowing) Room.back(window.bounds, Room.all())?.let { window.bounds = it } }
                    /* The window itself is asked, and only once it has settled: on Windows the word that it is back comes before it is. */ fun soon() = java.awt.EventQueue.invokeLater { look() }
                    val seen = object : java.awt.event.WindowAdapter() { override fun windowActivated(e: java.awt.event.WindowEvent) = soon(); override fun windowDeiconified(e: java.awt.event.WindowEvent) = soon() }; val moved = java.beans.PropertyChangeListener { soon() }
                    window.addWindowListener(seen); window.addPropertyChangeListener("graphicsConfiguration", moved)
                    val grown = java.awt.event.WindowStateListener { java.awt.EventQueue.invokeLater { if (Desk.windows && st.placement == WindowPlacement.Maximized) Room.settle(window) else look() } }; window.addWindowStateListener(grown); look(); onDispose { window.removeWindowStateListener(grown); window.removeWindowListener(seen); window.removePropertyChangeListener("graphicsConfiguration", moved) } }
                // As on a phone: where pictures keep coming too late while the player is open, only what lies behind is painted more simply.
                LaunchedEffect(Unit) { snapshotFlow { shown && app.nav.open && playing && !st.isMinimized }.collectLatest { on -> if (on && !app.light) { delay(1500); var last = withFrameNanos { it }; var n = 0; var late = 0; while (!app.light) withFrameNanos { t -> n++; if (t - last > 34_000_000) late++; last = t; if (n >= 180) { if (late >= 45) app.light = true; n = 0; late = 0 } } } } }
                CompositionLocalProvider(androidx.compose.ui.platform.LocalPlatformPrefetchScheduler provides Ahead, LocalAwake provides (shown && !st.isMinimized), LocalPaint provides frame) {
                Column(Modifier.fillMaxSize()) {
                    if (custom && st.placement != WindowPlacement.Fullscreen) WaveTitle(st, title, night, appTypeface(app, app.library.data.collectAsState().value.settings.appFont), { Ways(app.nav, it) }, closeWindow)
                    Box(Modifier.fillMaxWidth().weight(1f)) { CompositionLocalProvider(LocalWays provides (custom && st.placement != WindowPlacement.Fullscreen)) { BbmApp(app) }; Opening(app) }
                }
            }
                if (Learn.on) LaunchedEffect(Unit) { Learn.walk(app) }
                if (System.getenv("BBMPLAY_TRY") != null) LaunchedEffect(Unit) { pace(File(desk.dir, "pace.txt"), window, app) }
            }
            if (small) Floating(app, title, { small = false; if (!shown && !isTraySupported) front() }) { front(); if (q.current != null) app.nav.show() } } }
        if (isTraySupported) Tray(Mark, tray, title, onAction = { front() }) { Item("Open") { front() }; Item("Small window") { small = true }; Separator(); Item(if (playing) "Pause" else "Play") { app.player.toggle() }; Item("Next") { app.player.next() }; Item("Previous") { app.player.previous() }; Separator(); Item("Quit") { quit() } }
    }; break } catch (e: Throwable) { fault(desk, e); if (++ends > 3) break; runCatching { java.awt.EventQueue.invokeAndWait { java.awt.Window.getWindows().forEach { w -> runCatching { w.dispose() } }; runCatching { java.awt.SystemTray.getSystemTray().let { t -> t.trayIcons.forEach(t::remove) } }; desk.small = false; app.nav.fresh() } } }
    runCatching { app.library.save() }; kotlin.system.exitProcess(if (ends > 3) 1 else 0)
}
/** Whatever goes wrong is written down beside the library. */
@Synchronized private fun fault(desk: Desk, e: Throwable) { runCatching { File(desk.dir, "faults.txt").let { f -> if (f.length() > 200_000) f.delete(); f.appendText("${java.time.Instant.now()} ${desk.version} ${Thread.currentThread().name} ${System.getProperty("skiko.renderApi", "auto")}\n${e.stackTraceToString()}\n") } }; e.printStackTrace() }

/** A window that no longer answers throws nothing that could be written down. So it is asked now and then, and when it stays silent, what every thread was doing goes beside the library. After a sleep of the computer the count begins anew. */
private fun watch(desk: Desk) = Thread({ val heard = java.util.concurrent.atomic.AtomicLong(); var asked = 0L; var since = 0L; var told = false; var last = System.nanoTime()
    while (true) { Thread.sleep(3000); val now = System.nanoTime(); val slept = now - last > 9_000_000_000L; last = now
        if (heard.get() == asked || slept) { asked++; since = now; told = false; val n = asked; java.awt.EventQueue.invokeLater { heard.set(n) } }
        else if (!told && now - since > 14_000_000_000L) { told = true; fault(desk, Silence(Thread.getAllStackTraces())) } } }, "watch").apply { isDaemon = true; start() }
/** What all threads were doing while the window was silent. */
internal class Silence(all: Map<Thread, Array<StackTraceElement>>) : Exception("The window did not answer for 14 seconds\n" + all.entries.sortedBy { !it.key.name.startsWith("AWT-Event") }.joinToString("\n") { (t, s) -> "${t.name} ${t.state}\n" + s.take(24).joinToString("\n") { "    $it" } }, null, false, false)

/** Only while the app is tried out: writes down how evenly the pictures come and how long the memory's housekeeping held things up. */
private suspend fun pace(to: File, w: androidx.compose.ui.awt.ComposeWindow, app: Bbm) { delay(9000); val gc = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans(); val g0 = gc.sumOf { it.collectionTime }; val l = ArrayList<Float>(); var last = withFrameNanos { it }; val end = last + 8_000_000_000L; var unheld: Throwable? = null; val hand = runCatching { java.awt.Robot().also { r -> val c = w.locationOnScreen; r.mouseMove(c.x + w.width / 2, c.y + w.height / 2) } }.onFailure { unheld = it }.getOrNull(); while (last < end) { val n = withFrameNanos { it }; l += (n - last) / 1e6f; last = n; if (l.size % 8 == 0) runCatching { hand?.mouseWheel(if (l.size / 160 % 2 == 0) 1 else -1) } }; val s = l.sorted()
    to.writeText("drawn by ${w.renderApi}, ${Ahead.done} rows made ready, ${s.size} pictures in 8 s, gap: middle %.1f ms, slowest hundredth %.1f ms, longest %.1f ms, over 50 ms: ${s.count { it > 50 }}, memory housekeeping ${gc.sumOf { it.collectionTime } - g0} ms (${gc.joinToString { it.name }})".format(s[s.size / 2], s[s.size * 99 / 100], s.last()))
    // The player is opened again and again: every time all of it must be there. A picture with fewer light points than its siblings has lost a part.
    if (hand == null) { to.appendText("\nno hand on the mouse: $unheld"); return }; w.isAlwaysOnTop = true; val lit = ArrayList<Int>(); val c = w.locationOnScreen; val i = w.insets; val area = java.awt.Rectangle(c.x + i.left, c.y + i.top, w.width - i.left - i.right, w.height - i.top - i.bottom); var worst: java.awt.image.BufferedImage? = null
    repeat(24) { app.nav.show("queue"); delay(1500); val b = withContext(Dispatchers.IO) { hand.createScreenCapture(area) }; var n = 0; for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) { val p = b.getRGB(x, y); if ((p shr 16 and 255) > 200 && (p shr 8 and 255) > 200 && (p and 255) > 200) n++ }; if (worst == null || n < lit.min()) worst = b; lit += n; to.appendText(if (lit.size == 1) "\nopened 1" else " ${lit.size}"); app.nav.close(); delay(700) }
    val mid = lit.sorted()[lit.size / 2]; to.appendText("\nplayer opened ${lit.size} times, light points: middle $mid, fewest ${lit.min()}, torn: ${lit.count { it < mid * 0.8 }}\ndone"); runCatching { javax.imageio.ImageIO.write(worst, "png", File(to.parentFile, "worst.png")) } }

/** The small player's own window: always on top, any size, taken by any edge. It clings to the rims of the screen and remembers its place, size and pin. */
@Composable private fun Floating(app: Bbm, title: String, close: () -> Unit, large: () -> Unit) { val box = remember { java.util.prefs.Preferences.userRoot().node("1-wave") }; val shapes = listOf(DpSize(380.dp, 84.dp), DpSize(440.dp, 96.dp), DpSize(470.dp, 206.dp), DpSize(340.dp, 340.dp), DpSize(360.dp, 680.dp)); var pin by remember { mutableStateOf(box.getBoolean("pin", true)) }
    val st = rememberWindowState(size = DpSize(box.getInt("w", 380).coerceIn(200, 1600).dp, box.getInt("h", 84).coerceIn(80, 1400).dp), position = box.getInt("x", Int.MIN_VALUE).let { if (it == Int.MIN_VALUE) WindowPosition(Alignment.TopCenter) else WindowPosition(it.dp, box.getInt("y", 0).dp) })
    Window(close, st, title = title, icon = Mark, undecorated = true, transparent = true, alwaysOnTop = pin, resizable = true, onPreviewKeyEvent = { keys(app, it, close, large) }) {
        fun bounds(): java.awt.Rectangle { val g = window.graphicsConfiguration; val i = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(g); return g.bounds.let { java.awt.Rectangle(it.x + i.left, it.y + i.top, it.width - i.left - i.right, it.height - i.top - i.bottom) } }
        // Close to a rim it slides against it; beyond the screen it comes back.
        fun keep() { val b = bounds(); val w = minOf(window.width, b.width); val h = minOf(window.height, b.height); if (w != window.width || h != window.height) st.size = DpSize(w.dp, h.dp); val near = 26; var x = window.x; var y = window.y; if (x < b.x + near) x = b.x; if (x + w > b.x + b.width - near) x = maxOf(b.x, b.x + b.width - w); if (y < b.y + near) y = b.y; if (y + h > b.y + b.height - near) y = maxOf(b.y, b.y + b.height - h); if (x != window.x || y != window.y) st.position = WindowPosition(x.dp, y.dp); box.putInt("x", x); box.putInt("y", y); box.putInt("w", w); box.putInt("h", h) }
        val held = remember { booleanArrayOf(false) }; LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(200, 80); snapshotFlow { st.position to st.size }.collectLatest { delay(280); var n = 0; while (held[0] && n++ < 80) delay(50); keep() } }
        // It clings to a rim only once it is let go.
        DisposableEffect(Unit) { val l = java.awt.event.AWTEventListener { e -> if (e.id == java.awt.event.MouseEvent.MOUSE_PRESSED) held[0] = true else if (e.id == java.awt.event.MouseEvent.MOUSE_RELEASED) held[0] = false }; val k = java.awt.Toolkit.getDefaultToolkit(); k.addAWTEventListener(l, java.awt.AWTEvent.MOUSE_EVENT_MASK); onDispose { k.removeAWTEventListener(l) } }
        val sc = rememberCoroutineScope()
        /** The next shape, growing towards the middle of the screen. */
        fun turn() { val b = bounds(); /* No shape is larger than the screen: at 150 percent the tall one would lose its keys. */ val fit = shapes.map { DpSize(minOf(it.width, b.width.dp), minOf(it.height, b.height.dp)) }; val now = fit.indices.minByOrNull { kotlin.math.abs(fit[it].width.value - window.width) + kotlin.math.abs(fit[it].height.value - window.height) } ?: 0; val to = fit[(now + 1) % fit.size]; val w0 = window.width; val h0 = window.height; val x0 = window.x; val y0 = window.y; val right = x0 + w0 / 2 > b.x + b.width / 2; val low = y0 + h0 / 2 > b.y + b.height / 2
            sc.launch { androidx.compose.animation.core.animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(240)) { k, _ -> val w = (w0 + (to.width.value - w0) * k).toInt(); val h = (h0 + (to.height.value - h0) * k).toInt(); window.setBounds(if (right) x0 + w0 - w else x0, if (low) y0 + h0 - h else y0, w, h) } } }
        // The mark in the corner pulls the window larger. The mouse is read from the screen, as the window changes under it.
        val grip = Modifier.pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.SE_RESIZE_CURSOR))).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); val m = java.awt.MouseInfo.getPointerInfo()?.location ?: return@awaitEachGesture; val w0 = window.width; val h0 = window.height
            do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; java.awt.MouseInfo.getPointerInfo()?.location?.let { window.setSize((w0 + it.x - m.x).coerceAtLeast(200), (h0 + it.y - m.y).coerceAtLeast(80)) } } while (e.changes.any { it.pressed }) } }
        WindowDraggableArea(Modifier.fillMaxSize()) { SmallPlayer(app, pin, { pin = !pin; box.putBoolean("pin", pin) }, { turn() }, close, grip, large) } } }

/** The keys of the small window: space, arrows for ten seconds and for the volume, Ctrl with arrows for the songs, L likes, M mutes, F leads to the large window, Escape closes. */
private var loud = 1f
private fun keys(app: Bbm, e: KeyEvent, close: () -> Unit, large: () -> Unit): Boolean { val pl = app.player; val cmd = e.isCtrlPressed || e.isMetaPressed; val v = app.player.volume; val t = app.player.queue.value.current
    // Space acts when it is let go: held down it would start and stop over and over.
    if (e.key == Key.Spacebar) { if (e.type == KeyEventType.KeyUp) pl.toggle(); return true }; if (e.type != KeyEventType.KeyDown || e.isAltPressed) return false
    when (e.key) { Key.DirectionRight -> if (cmd) pl.next() else if (t?.live != true) pl.seek(pl.positionMs + 10_000); Key.DirectionLeft -> if (cmd) pl.previous() else if (t?.live != true) pl.seek((pl.positionMs - 10_000).coerceAtLeast(0))
        Key.DirectionUp -> pl.volume((v + 0.05f).coerceAtMost(1f)); Key.DirectionDown -> pl.volume((v - 0.05f).coerceAtLeast(0f)); Key.M -> if (v > 0f) { loud = v; pl.volume(0f) } else pl.volume(loud)
        Key.L -> if (!cmd && t != null && !t.live) app.like(t) else return false; Key.F -> if (!cmd) large() else return false; Key.Escape -> close(); else -> return false }
    return true }

/** The title bar of Windows 10 and 11, light or dark like the page. */
private fun bar(w: java.awt.Window, night: Boolean) { if (!Desk.windows) return
    runCatching { val on = com.sun.jna.ptr.IntByReference(if (night) 1 else 0); val h = com.sun.jna.platform.win32.WinDef.HWND(com.sun.jna.Native.getComponentPointer(w)); com.sun.jna.NativeLibrary.getInstance("dwmapi").getFunction("DwmSetWindowAttribute").invokeInt(arrayOf(h, 20, on.pointer, 4)) } }

