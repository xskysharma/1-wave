package app.bbmplay

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.*
import javax.swing.SwingUtilities

/** The real app in real windows. It needs a screen: WINDOWS=1 and a home of its own. */
class WindowTest {
    private fun wins() = Window.getWindows().filter { it.isShowing && it is Frame }
    private fun until(what: String, f: () -> Boolean) { val t = System.nanoTime(); while (!f()) { if (System.nanoTime() - t > 20_000_000_000L) fail("waited in vain: $what, windows: ${wins().map { "${it.bounds} ${(it as Frame).title}" }}"); Thread.sleep(40) } }
    @Test fun largeAndSmall() { assumeTrue(System.getenv("WINDOWS") == "1" && !GraphicsEnvironment.isHeadless()); Thread { main(emptyArray()) }.apply { isDaemon = true; start() }
        until("the window") { wins().size == 1 }; Thread.sleep(2500); val desk = main!!; val big = wins()[0]
        System.getenv("SHOTS")?.let { to -> java.io.File(to).mkdirs(); fun shot(n: String) = javax.imageio.ImageIO.write(Robot().createScreenCapture(big.bounds), "png", java.io.File(to, "$n.png"))
            val hand = Robot(); val r = big.bounds; hand.mouseMove(r.x + r.width - 31, r.y + 20); Thread.sleep(600); shot("real-hover")
            // The middle light makes the window large, and a second press brings back what it was.
            fun press() { hand.mouseMove(big.x + big.width - 66, big.y + 20); Thread.sleep(200); hand.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(60); hand.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(1200) }
            press(); shot("real-large"); println("window ${r} then ${big.bounds}"); press(); println("and ${big.bounds}") }
        SwingUtilities.invokeAndWait { desk.float() }; until("the small one") { wins().any { it !== big && it.isAlwaysOnTop } }; val small = wins().first { it.isAlwaysOnTop }; Thread.sleep(800)
        for ((w, h) in listOf(260 to 90, 640 to 330, 360 to 680, 200 to 80, 1200 to 800, 400 to 96)) { SwingUtilities.invokeAndWait { small.setSize(w, h) }; Thread.sleep(450); assertTrue("$w x $h became ${small.size}", kotlin.math.abs(small.width - w) < 4 && kotlin.math.abs(small.height - h) < 4) }
        SwingUtilities.invokeAndWait { small.dispatchEvent(java.awt.event.WindowEvent(small, java.awt.event.WindowEvent.WINDOW_CLOSING)) }; until("the small one to go") { wins().none { it.isAlwaysOnTop } }; assertFalse(java.io.File(desk.dir, "faults.txt").exists()) }
}
