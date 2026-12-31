package app.bbmplay

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.*
import java.awt.event.InputEvent
import javax.swing.SwingUtilities

/** The window's own keys are always on the screen, however small it is. */
class RoomTest {
    // Width and height that a laptop has left beside a taskbar of 48, after the scale of its system.
    private val laptops = listOf(1920 to 1032, 1536 to 816, 1366 to 720, 1280 to 672, 1093 to 566, 1097 to 569, 960 to 492, 911 to 464, 683 to 336)
    @Test fun opensInsideEveryScreen() { for ((w, h) in laptops) for ((a, b) in listOf(1320 to 860, 420 to 560, 4000 to 3000)) for ((x, y) in listOf(0 to 0, 0 to 48, -1920 to 200)) { val room = Rectangle(x, y, w, h); val o = Room.open(a, b, room)
            assertTrue("$a x $b in $room became $o", room.contains(o)); assertTrue(o.width <= a && o.height <= b); assertNull("it stays where it opened", Room.back(o, listOf(room))); val l = Room.least(room); assertTrue("$l in $room", l.width <= w && l.height <= h) }
        assertEquals("where there is room nothing changes", Rectangle(300, 86, 1320, 860), Room.open(1320, 860, Rectangle(0, 0, 1920, 1032))) }
    @Test fun opensWhereItWasClosed() { val one = Rectangle(0, 0, 1280, 672); val two = Rectangle(1280, 0, 1920, 1032); val both = listOf(one, two)
        assertEquals(Rectangle(1400, 60, 1000, 700), Room.again(1000, 700, 1400, 60, one, both)); val mid = Room.open(1000, 600, one)
        assertEquals("never opened before", mid, Room.again(1000, 600, Int.MIN_VALUE, 0, one, both)); assertEquals("the second screen is gone", mid, Room.again(1000, 600, 1400, 60, one, listOf(one))); assertEquals("minimised by Windows", mid, Room.again(1000, 600, -32000, -32000, one, both)); assertEquals("larger than the screen", Room.open(1400, 900, one), Room.again(1400, 900, 0, 0, one, listOf(one))) }
    @Test fun comesBack() { val one = Rectangle(0, 0, 1280, 672); val two = Rectangle(1280, 0, 1920, 1032)
        // As 2.0.22 opened: the bar above the rim.
        assertTrue(one.contains(Room.back(Rectangle(-20, -94, 1320, 860), listOf(one))!!))
        // The second screen is gone.
        val far = Rectangle(1500, 60, 1320, 860); assertNull(Room.back(far, listOf(one, two))); assertTrue(one.contains(Room.back(far, listOf(one))!!))
        // Pushed aside by hand: the bar can still be taken hold of.
        assertNull(Room.back(Rectangle(900, 300, 1200, 600), listOf(one))); assertNull(Room.back(Rectangle(-900, 300, 1200, 600), listOf(one))); assertNotNull(Room.back(Rectangle(1200, 300, 1200, 600), listOf(one))); assertNotNull(Room.back(Rectangle(100, 665, 900, 500), listOf(one)))
        assertNull(Room.back(far, emptyList())) }

    /** The real app on a real screen, small or scaled: WINDOWS=1 and a home of its own. */
    @Test fun keysOnARealScreen() { assumeTrue(System.getenv("WINDOWS") == "1" && !GraphicsEnvironment.isHeadless()); val hand = Robot(); val to = System.getenv("SHOTS")?.let { java.io.File(it).apply { mkdirs() } }
        fun until(what: String, f: () -> Boolean) { val t = System.nanoTime(); while (!f()) { if (System.nanoTime() - t > 20_000_000_000L) fail("waited in vain: $what, windows: ${Window.getWindows().map { it.bounds }}"); Thread.sleep(40) } }
        fun shot(n: String) { if (to != null) javax.imageio.ImageIO.write(hand.createScreenCapture(GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds), "png", java.io.File(to, "$n.png")) }
        Thread { main(emptyArray()) }.apply { isDaemon = true; start() }; until("the window") { Window.getWindows().any { it.isShowing && it is Frame } }; Thread.sleep(9000)
        val w = Window.getWindows().first { it.isShowing && it is Frame } as Frame; val room = Room.of(w.graphicsConfiguration); val start = w.bounds; println("ROOM $room of ${w.graphicsConfiguration.bounds}, window $start"); shot("real-open"); assertTrue("$start in $room", room.contains(start))
        fun press(right: Int) { hand.mouseMove(w.x + w.width - right, w.y + 20); Thread.sleep(300); hand.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(80); hand.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(1500) }
        press(66); println("ROOM large ${w.bounds}"); shot("real-large"); assertTrue("large", w.extendedState and Frame.MAXIMIZED_BOTH == Frame.MAXIMIZED_BOTH); assertTrue("the taskbar stays free: ${w.bounds} in $room", Rectangle(room.x - 1, room.y - 1, room.width + 2, room.height + 2).contains(w.bounds))
        press(66); println("ROOM again ${w.bounds}"); assertTrue("as before: ${w.bounds}", kotlin.math.abs(w.width - start.width) < 4 && kotlin.math.abs(w.y - start.y) < 4)
        press(101); until("the taskbar to have it") { w.extendedState and Frame.ICONIFIED != 0 }; shot("real-small"); SwingUtilities.invokeAndWait { w.extendedState = Frame.NORMAL; w.toFront() }; until("it to return") { w.extendedState and Frame.ICONIFIED == 0 }; Thread.sleep(800)
        // Lost above the rim, and called back from the taskbar.
        SwingUtilities.invokeAndWait { w.setLocation(-20, -94) }; Thread.sleep(700); println("ROOM lost ${w.bounds}"); SwingUtilities.invokeAndWait { w.extendedState = Frame.ICONIFIED }; Thread.sleep(1200); SwingUtilities.invokeAndWait { w.extendedState = Frame.NORMAL; w.toFront() }; until("the keys to be in sight: ${w.bounds}") { room.contains(Rectangle(w.x + w.width - 118, w.y, 118, 40)) }; println("ROOM back ${w.bounds}"); shot("real-back") }
}
