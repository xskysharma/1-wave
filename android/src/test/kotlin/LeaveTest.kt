package app.bbmplay

import android.content.*
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.bbmplay.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.*

/** Closed on a television, the music ends and keeps its place; a phone plays on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-xhdpi")
@Suppress("DEPRECATION")
class LeaveTest {
    init { Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val a get() = ApplicationProvider.getApplicationContext<BbmApplication>(); private val app get() = a.bbm; private val tv = BuildConfig.TV
    private fun pass(ms: Long) { rule.mainClock.autoAdvance = false; shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)) }
    private fun tell(what: String, why: String? = null) { a.sendBroadcast(Intent(what).apply { why?.let { putExtra("reason", it) } }); pass(50) }
    private fun to(s: Lifecycle.State) { rule.activityRule.scenario.moveToState(s); pass(50) }
    private fun silence(name: String, sec: Int = 120): File { val n = sec * 16000; val b = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n); return File(a.cacheDir, name).apply { writeBytes(b.array()) } }
    /** Three silent songs in a round, the second one half a minute in. The simulator has no real services to connect to. */
    private fun play(sec: Int = 120): PlayService { shadowOf(a).declareComponentUnbindable(ComponentName(a, PlayService::class.java)); pass(500); val s = Robolectric.buildService(PlayService::class.java).create().get().also { made += it }; val l = (0..2).map { silence("still$it.wav", sec) }.map { Track(it.path, it.name, listOf(Ref("Nobody")), seconds = sec, source = Source.File) }
        rule.runOnUiThread { app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true, findCovers = false, updates = false) }; app.player.play(l, 1); app.player.cycleRepeat(); app.player.seek(30_000) }; pass(100); assertTrue(app.player.state.value.playing); return s }
    private val made = ArrayList<PlayService>(); @After fun clear() = made.forEach { it.end() }
    private fun session(s: PlayService) = PlayService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(s)
    private fun quiet(s: PlayService) { assertFalse("no sound", app.player.state.value.playing); assertFalse(app.engine.playing); assertNull("no session", session(s)); assertTrue("no service", shadowOf(s).isStoppedBySelf) }

    /** Android's floating window: with room for three buttons the heart is among them, and it works from there. */
    // The simulator's loudspeaker swallows sound at once, so the song leaps ahead by half a minute at a time: a short one could end between two presses.
    @Test @Config(sdk = [36]) fun theHeartInTheFloatingWindow() { Assume.assumeFalse(tv); play(1200); val m = rule.activity; pass(200)
        fun names(n: Int) = m.shape(n).actions.map { it.title.toString() }
        assertEquals(listOf("Like", "Pause", "Next"), names(3)); assertEquals(listOf("Previous", "Pause", "Next", "Like"), names(5)); assertEquals("still1.wav", m.shape(3).title); assertEquals("Nobody", m.shape(3).subtitle)
        // The simulator plays far faster than real time: a song that runs could end between two looks.
        rule.runOnUiThread { app.player.pause() }; pass(100); assertFalse(app.player.state.value.playing)
        val t = app.player.queue.value.current!!
        fun pressHeart(expected: Boolean) {
            m.shape(3).actions[0].actionIntent.send()
            // PendingIntent delivery crosses the broadcast queue. Wait for that exact
            // song to change, independent of how busy the simulator is.
            rule.waitUntil(timeoutMillis = 5000) {
                pass(50)
                app.library.data.value.liked.any { it.id == t.id } == expected
            }
            assertEquals(t.id, app.player.queue.value.current?.id)
        }
        pressHeart(true); assertTrue("liked", app.library.data.value.liked.any { it.id == t.id }); assertEquals("Remove from liked songs", names(3)[0])
        pressHeart(false); assertTrue("taken back", app.library.data.value.liked.none { it.id == t.id })
        rule.runOnUiThread { app.player.play(listOf(Track("live", "A station", listOf(Ref("Radio")), source = Source.Radio))) }; pass(100); assertEquals("a station", listOf("Previous", "Next"), names(3).filter { it == "Previous" || it == "Next" || it == "Like" }) }

    @Test fun homeEndsTheMusicAndKeepsThePlace() { val s = play(); tell(Intent.ACTION_CLOSE_SYSTEM_DIALOGS, "homekey"); val at = app.player.positionMs; to(Lifecycle.State.CREATED); pass(3000)
        if (!tv) { assertTrue("a phone plays on", app.player.state.value.playing); assertNotNull(session(s)); return }
        quiet(s); assertEquals(1, app.player.queue.value.index); assertTrue("$at", at in 30_000L..60_000L); assertEquals(at, app.player.positionMs)
        val f = File(app.platform.dir, "library.json"); fun kept() = runCatching { f.readText() }.getOrDefault("").let { t -> "\"queueIndex\":1" in t && Regex("\"queuePosition\":(\\d+)").find(t)?.groupValues?.get(1)?.toLong() == at }
        val t0 = System.nanoTime(); while (!kept() && System.nanoTime() - t0 < 8_000_000_000L) { pass(20); Thread.sleep(20) }; assertTrue("saved", kept())
        // Whatever still asks for music behind the curtain gets none.
        rule.runOnUiThread { app.player.resume() }; pass(300); assertFalse(app.player.state.value.playing); assertFalse(app.engine.playing)
        to(Lifecycle.State.RESUMED); assertFalse("opens paused", app.player.state.value.playing); assertEquals(1, app.player.queue.value.index); assertTrue(app.player.positionMs >= 30_000)
        rule.runOnUiThread { app.player.resume() }; pass(300); assertTrue("and goes on", app.player.state.value.playing); tell(Intent.ACTION_SCREEN_OFF); assertFalse("standby", app.player.state.value.playing) }

    @Test fun theLastBackEndsTheMusic() { val s = play(); var n = 0; while (app.nav.canBack && n++ < 30) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(300) }; assertTrue("not yet", app.player.state.value.playing)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(50); if (tv) quiet(s) else assertTrue(app.player.state.value.playing) }

    @Test fun aScreenSaverIsNoFarewell() { Assume.assumeTrue(tv); val s = play(); tell(Intent.ACTION_DREAMING_STARTED); to(Lifecycle.State.CREATED); pass(5000); assertTrue("plays under the screen saver", app.player.state.value.playing)
        tell(Intent.ACTION_DREAMING_STOPPED); to(Lifecycle.State.RESUMED); pass(4000); assertTrue("and after it", app.player.state.value.playing)
        tell(Intent.ACTION_DREAMING_STARTED); to(Lifecycle.State.CREATED); tell(Intent.ACTION_DREAMING_STOPPED); pass(4000); quiet(s) }

    @Test fun anotherAppEndsTheMusic() { Assume.assumeTrue(tv); val s = play(); to(Lifecycle.State.CREATED); pass(1200); quiet(s) }

    @Test fun sweptAway() { val s = play(); s.onTaskRemoved(null); pass(50); if (tv) return quiet(s)
        assertTrue(app.player.state.value.playing); assertNotNull(session(s)); rule.runOnUiThread { app.player.pause() }; pass(50); s.onTaskRemoved(null); quiet(s) }

    /** What the app would find if it were started anew. */
    private fun kept(): LibraryData { val sc = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Job()); return Library(app.platform.dir, sc).data.value.also { sc.coroutineContext[kotlinx.coroutines.Job]!!.cancel() } }
    /** With the switch on, the song ends and keeps its place, and the next touch on Play brings it back. */
    @Test fun sweptAwayAndSilent() { Assume.assumeFalse(tv); assertFalse("off unless asked for", Settings().stopSwept); val s = play(); app.library.settings { it.copy(stopSwept = true) }
        s.onTaskRemoved(Intent(a, LockActivity::class.java)); pass(50); assertTrue("the lock screen is not the app", app.player.state.value.playing); assertNotNull(session(s))
        val at = app.player.positionMs; s.onTaskRemoved(Intent(a, MainActivity::class.java)); pass(50); quiet(s)
        val d = kept(); assertEquals(3, d.queue.size); assertEquals(1, d.queueIndex); assertTrue("$at, ${d.queuePosition}", d.queuePosition >= at && d.queuePosition >= 30_000); assertTrue(d.settings.stopSwept)
        pass(3000); assertFalse("stays silent", app.engine.playing); rule.runOnUiThread { app.player.resume() }; pass(300); assertTrue("and goes on", app.player.state.value.playing); assertEquals(1, app.player.queue.value.index) }
    /** A station has no place to keep, but it is still the one that Play brings back. */
    @Test fun aStationSweptAway() { Assume.assumeFalse(tv); val s = play(); app.library.settings { it.copy(stopSwept = true) }; val f = silence("air.wav")
        rule.runOnUiThread { app.player.play(listOf(Track(f.path, "A station", listOf(Ref("Radio")), source = Source.Radio))) }; pass(300); assertTrue(app.player.state.value.playing)
        s.onTaskRemoved(null); pass(50); quiet(s); assertEquals("A station", kept().queue.single().title); pass(20_000); assertFalse("no new try in the background", app.player.state.value.playing); assertFalse(app.engine.playing) }

    /** A download that ends before its service stands is not stopped from outside: Android would end the app for it. */
    @Test fun aVeryShortDownload() { LoadService.show(a, Loading(1, "Song", 0f, 0, false)); LoadService.show(a, null); assertNull(shadowOf(a).nextStoppedService)
        val s = Robolectric.buildService(LoadService::class.java).create().startCommand(0, 1).get(); assertTrue(shadowOf(s).isForegroundStopped); assertTrue(shadowOf(s).isStoppedBySelf) }
}
