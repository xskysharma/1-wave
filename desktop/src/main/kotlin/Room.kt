package app.bbmplay

import androidx.compose.ui.unit.*
import java.awt.*

/** Where the large window may stand. Its keys are in its own title bar, so that bar must never lie outside the screen: a laptop at 150 percent has room for 1280 x 672, less than the window would like. */
internal object Room {
    /** What is left of a screen beside the taskbar and panels. */
    fun of(g: GraphicsConfiguration): Rectangle { val b = g.bounds; val i = runCatching { Toolkit.getDefaultToolkit().getScreenInsets(g) }.getOrDefault(Insets(0, 0, 0, 0)); return Rectangle(b.x + i.left, b.y + i.top, b.width - i.left - i.right, b.height - i.top - i.bottom) }
    private val env get() = GraphicsEnvironment.getLocalGraphicsEnvironment()
    /** The room on the first screen, or nothing where that can't be told. */
    fun first(): Rectangle? = runCatching { of(env.defaultScreenDevice.defaultConfiguration) }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }
    fun all(): List<Rectangle> = runCatching { env.screenDevices.map { of(it.defaultConfiguration) } }.getOrDefault(emptyList()).filter { it.width > 0 && it.height > 0 }

    /** The window of the wished size in the middle of [room]. Where that is too large, a rim of the desktop stays in sight, so that it reads as a window. */
    fun open(w: Int, h: Int, room: Rectangle): Rectangle { val a = fit(w, room.width); val b = fit(h, room.height); return Rectangle(room.x + (room.width - a) / 2, room.y + (room.height - b) / 2, a, b) }
    private fun fit(want: Int, has: Int) = if (want <= has - 2 * Rim) want else has - 2 * Rim

    /** Where [w] has to go so that its keys can be reached, or null while they can. A window that was pushed aside by hand stays there as long as its bar can still be taken hold of. */
    fun back(w: Rectangle, rooms: List<Rectangle>): Rectangle? { if (rooms.isEmpty() || w.width <= 0 || w.height <= 0) return null
        val bar = Rectangle(w.x, w.y, w.width, Bar); if (rooms.any { r -> val x = bar.intersection(r); x.width >= Hold && x.height >= Bar / 2 }) return null
        val near = rooms.maxBy { r -> val x = w.intersection(r); if (x.isEmpty) -kotlin.math.hypot(w.centerX - r.centerX, w.centerY - r.centerY) else x.width.toDouble() * x.height }
        return open(w.width, w.height, near) }

    /** Where it stood when it was closed, if that is still a place to stand; else the middle of [room]. */
    fun again(w: Int, h: Int, x: Int, y: Int, room: Rectangle, rooms: List<Rectangle>): Rectangle { val mid = open(w, h, room); if (x == Int.MIN_VALUE) return mid; val was = Rectangle(x, y, w, h); val on = rooms.firstOrNull { it.contains(was.centerX, was.centerY) } ?: return mid
        return if (w <= on.width && h <= on.height && back(was, rooms) == null) was else mid }

    /** No smaller than this by hand; a very small screen has less. */
    fun least(room: Rectangle?) = Dimension(minOf(420, room?.width ?: 420), minOf(560, (room?.height ?: 560) - 2 * Rim).coerceAtLeast(320))

    /** Windows lays a large window without its own frame over the taskbar as well, as if it were full screen. It gets the room beside it. */
    fun large(w: Frame) { val r = of(w.graphicsConfiguration); if (r.width > 0 && r.height > 0 && w.maximizedBounds != r) w.maximizedBounds = r }
    /** On a second screen Windows may count from another corner: then the window is laid where it belongs. */
    fun settle(w: Frame) { if (w.extendedState and Frame.MAXIMIZED_BOTH != Frame.MAXIMIZED_BOTH) return; val r = of(w.graphicsConfiguration); val b = w.bounds
        if (r.width > 0 && r.height > 0 && listOf(b.x - r.x, b.y - r.y, b.width - r.width, b.height - r.height).any { kotlin.math.abs(it) > 2 }) w.bounds = r }

    private const val Rim = 16
    const val Bar = 40
    private const val Hold = 160
}
