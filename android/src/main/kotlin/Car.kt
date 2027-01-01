package app.bbmplay

import app.bbmplay.data.word
import android.Manifest
import android.app.UiModeManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** All state transitions are applied on main, including Media3 callbacks. */
class Car(private val c: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = c.getSharedPreferences("car-mode", Context.MODE_PRIVATE)
    private var owner: Bbm? = null
    private var probe: Job? = null
    private var screen = 0
    private var attached = false
    private var radio = false
    private var initial = true
    val on = MutableStateFlow(0)
    var manual by mutableStateOf(false)
        private set
    var bluetooth by mutableStateOf(false)
        private set
    var status by mutableStateOf(word("No car detected"))
        private set

    private fun allowed() = Build.VERSION.SDK_INT < 31 ||
        c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun controller(connected: Boolean) {
        main.post {
            attached = connected
            applyMode()
            look()
        }
    }

    fun manualMode(enable: Boolean) {
        manual = enable
        applyMode()
    }

    fun bluetoothMode(enable: Boolean) {
        bluetooth = enable && allowed()
        prefs.edit().putBoolean("bluetooth", bluetooth).apply()
        if (!bluetooth) { radio = false; applyMode() }
        look()
    }

    private fun applyMode() {
        val mode = when {
            screen == 1 -> 1
            attached || screen == 2 -> 2
            radio && bluetooth -> 3
            manual -> 4
            else -> 0
        }
        status = when (mode) {
            1 -> word("Car display")
            2 -> word("Android Auto connected")
            3 -> word("Bluetooth car audio")
            4 -> word("Manual car mode")
            else -> word("No car detected")
        }
        val app = owner ?: return
        val changed = (on.value > 0) != (mode > 0)
        on.value = mode
        // Never restart paused music when two signals describe the same trip.
        if (initial || changed) {
            initial = false
            app.inCar(mode > 0)
        }
    }

    private val ear = object : BroadcastReceiver() {
        override fun onReceive(x: Context, i: Intent) = look()
    }
    private val routes = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { if (bluetooth) look() }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) { if (bluetooth) look() }
    }

    fun start(app: Bbm) {
        owner = app
        if (BuildConfig.TV) return
        val f = IntentFilter("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED").apply {
            addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
            addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
        }
        // Broadcasts only trigger a fresh query. Never trust extras as connection state.
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(ear, f, Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") c.registerReceiver(ear, f)
        }
        runCatching { c.getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(routes, main) }
        look()
    }

    fun look() {
        val app = owner ?: return
        if (BuildConfig.TV) return
        bluetooth = prefs.getBoolean("bluetooth", false) && allowed()
        val checkRadio = bluetooth
        probe?.cancel()
        probe = app.scope.launch {
            delay(200)
            val result = withContext(Dispatchers.IO) {
                val projected = runCatching {
                    if (c.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) 1
                    else if (c.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_CAR) 2
                    else c.contentResolver.query(Uri.parse("content://androidx.car.app.connection"),
                        arrayOf("CarConnectionState"), null, null, null)?.use { q ->
                        val i = q.getColumnIndex("CarConnectionState")
                        if (i >= 0 && q.moveToFirst()) q.getInt(i) else 0
                    } ?: 0
                }.getOrDefault(0)
                projected to (checkRadio && runCatching { carAudio() }.getOrDefault(false))
            }
            screen = result.first
            radio = result.second
            applyMode()
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun carAudio(): Boolean {
        if (Build.VERSION.SDK_INT < 28 || !allowed()) return false
        val audio = c.getSystemService(AudioManager::class.java) ?: return false
        val adapter = c.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        // Only a connected A2DP car kit qualifies. No scanning, device names or paired-device list.
        return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { route ->
            route.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
                android.bluetooth.BluetoothAdapter.checkBluetoothAddress(route.address) &&
                adapter.getRemoteDevice(route.address).bluetoothClass?.deviceClass ==
                    BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
        }
    }
}

