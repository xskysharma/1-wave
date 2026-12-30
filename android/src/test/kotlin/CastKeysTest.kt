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
    private fun set(c: Cast, name: String, v: Any?) = Cast::class.java.declaredMethods.first { it.name == "set" + name.replaceFirstChar(Char::uppercase) }.apply { isAccessible = true }.invoke(c, v)
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    @Test fun theVolumeKeysAreForTheDevice() { val a = ApplicationProvider.getApplicationContext<BbmApplication>(); shadowOf(a).declareComponentUnbindable(android.content.ComponentName(a, PlayService::class.java)); val app = ApplicationProvider.getApplicationContext<BbmApplication>().bbm; val p = SessionPlayer(app); val t = Track("s", "Song", listOf(Ref("Singer")), seconds = 100); app.player.play(listOf(t)); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, p.deviceInfo.playbackType); assertFalse(p.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS))
        set(app.cast, "level", 0.4f); set(app.cast, "on", CastDevice("x", "Living Room", "Chromecast", "127.0.0.1", 1)); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, p.deviceInfo.playbackType); assertEquals(25, p.deviceInfo.maxVolume); assertEquals(10, p.deviceVolume)
        assertTrue(p.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)); p.increaseDeviceVolume(0); idle(); p.setDeviceVolume(3, 0); idle(); assertEquals("the volume of the app stays", 1f, app.library.data.value.settings.volume)
        set(app.cast, "on", null); set(app.cast, "level", null); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); idle(); assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, p.deviceInfo.playbackType); p.release() }
}
