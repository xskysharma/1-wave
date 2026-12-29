package app.bbmplay

import android.content.*
import android.os.*
import kotlinx.coroutines.*

/** A television plays only what is on its screen: Home, Back, another app and standby end the music, a screen saver over the player doesn't. On phones this does nothing. */
class Curtain(private val a: BbmApplication) {
    /** The app is closed: nothing may begin to sound until it is opened again. */
    var down = BuildConfig.TV; private set
    private var seen = false; private var dream = false; private val main = Handler(Looper.getMainLooper()); private val late = Runnable { if (!seen && !dream) fall() }
    private val ear = object : BroadcastReceiver() { @Suppress("DEPRECATION") override fun onReceive(c: Context, i: Intent) { when (i.action) {
        Intent.ACTION_SCREEN_OFF -> fall()
        Intent.ACTION_DREAMING_STARTED -> dream = true
        Intent.ACTION_DREAMING_STOPPED -> { dream = false; if (!seen) ask(3000) }
        Intent.ACTION_CLOSE_SYSTEM_DIALOGS -> if (i.getStringExtra("reason") == "homekey") fall() } } }
    @Suppress("DEPRECATION") fun start() { if (!BuildConfig.TV) return; val f = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_DREAMING_STARTED); addAction(Intent.ACTION_DREAMING_STOPPED); addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS) }
        if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(ear, f, Context.RECEIVER_NOT_EXPORTED) else a.registerReceiver(ear, f) }
    private fun ask(ms: Long) { main.removeCallbacks(late); main.postDelayed(late, ms) }
    fun open() { dream = false; rise() }
    /** Somebody has the remote in the app. */
    fun rise() { main.removeCallbacks(late); seen = true; down = false }
    /** Out of sight, and nobody said why: a screen saver announces itself within the moment. */
    fun gone() { seen = false; if (BuildConfig.TV && !dream) ask(1000) }
    fun fall() { if (!BuildConfig.TV || down) return; down = true; main.removeCallbacks(late); runCatching { a.hush() }; a.bbm.player.close(); a.bbm.scope.launch(Dispatchers.IO) { runCatching { a.bbm.library.save() }.onFailure { it.printStackTrace() } } }
}
