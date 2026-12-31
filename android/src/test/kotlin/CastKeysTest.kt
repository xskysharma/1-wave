package app.bbmplay

import android.os.Looper
import androidx.media3.common.*
import androidx.test.core.app.ApplicationProvider
import app.bbmplay.cast.*
import app.bbmplay.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What Android is told while a Cast device plays: that the volume keys are for that device. */
@RunWith(RobolectricTestRunner::class)
class CastKeysTest {
    private fun set(c: Any, name: String, v: Any?) = c.javaClass.declaredMethods.first { it.name == "set" + name.replaceFirstChar(Char::uppercase) }.apply { isAccessible = true }.invoke(c, v)
    /** A visit to a device, as if it had just been connected to and had said how loud it is. */
    private fun visit(c: Cast, d: CastDevice, level: Float): Any = Class.forName(Cast::class.java.name + "\$Far").declaredConstructors.first { it.parameterCount == 2 }.apply { isAccessible = true }.newInstance(c, d).also { set(it, "loud", level) }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    @Test fun theVolumeKeysAreForTheDevice() { val a = ApplicationProvider.getApplicationContext<BbmApplication>(); shadowOf(a).declareComponentUnbindable(android.content.ComponentName(a, PlayService::class.java)); val app = ApplicationProvider.getApplicationContext<BbmApplication>().bbm; val p = SessionPlayer(app); val t = Track("s", "Song", listOf(Ref("Singer")), seconds = 100); app.player.play(listOf(t)); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, p.deviceInfo.playbackType); assertFalse(p.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS))
        val d = CastDevice("x", "Living Room", "Chromecast", "127.0.0.1", 1); set(app.cast, "far", visit(app.cast, d, 0.4f)); set(app.cast, "on", d); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, p.deviceInfo.playbackType); assertEquals(25, p.deviceInfo.maxVolume); assertEquals(10, p.deviceVolume)
        assertTrue(p.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)); p.increaseDeviceVolume(0); idle(); p.setDeviceVolume(3, 0); idle(); assertEquals("the volume of the app stays", 1f, app.library.data.value.settings.volume)
        set(app.cast, "on", null); set(app.cast, "far", null); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); idle(); assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, p.deviceInfo.playbackType); p.release() }
}
