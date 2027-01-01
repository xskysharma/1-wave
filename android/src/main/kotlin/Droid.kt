package app.bbmplay

import android.Manifest
import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.speech.RecognizerIntent
import android.util.Base64
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.FileProvider
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import coil3.request.allowHardware
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class BbmApplication : Application() {
    val car by lazy { Car(this) }; val droid by lazy { Droid(this) }; val bbm by lazy { Bbm(droid) }; val curtain by lazy { Curtain(this) }; var service: PlayService? = null
    override fun onCreate() { super.onCreate(); if (packageName != getProcessName2()) return
        // The service comes to life with the first song, and the widget follows along.
        bbm.scope.launch { bbm.player.state.map { it.playing }.distinctUntilChanged().filter { it }.collect { if (curtain.down) launch(Dispatchers.Main) { if (curtain.down) bbm.player.close() } else { runCatching { startService(Intent(this@BbmApplication, PlayService::class.java)) }; link() } } }
        app.bbmplay.ui.pictures(bbm.platform, null, bbm.covers); car.start(bbm); runCatching { Lookout.plan(this) }; curtain.start(); if (!BuildConfig.TV) runCatching { LockActivity.watch(this) }; if (!BuildConfig.TV) bbm.scope.launch(Dispatchers.IO) { runCatching { shortcuts() } }
        if (!BuildConfig.TV) Widget.follow(this, bbm)
    }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) app.bbmplay.ui.forgetPages(12) else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level < android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) app.bbmplay.ui.forgetPages(20) }
    /** What the app's own icon offers when it is held. */
    private fun shortcuts() { val m = getSystemService(android.content.pm.ShortcutManager::class.java) ?: return
        fun one(id: String, name: String, icon: Int, put: Intent.() -> Unit) = android.content.pm.ShortcutInfo.Builder(this, id).setShortLabel(name).setIcon(android.graphics.drawable.Icon.createWithResource(this, icon)).setIntent(Intent(Intent.ACTION_MAIN, null, this, MainActivity::class.java).apply(put)).build()
        m.dynamicShortcuts = listOf(one("search", tr("Search"), R.drawable.short_search) { putExtra("go", "search") }, one("resume", tr("Resume playback"), R.drawable.short_station) { putExtra("go", "resume") }, one("liked", tr("Liked songs"), R.drawable.short_heart) { putExtra("go", "liked") }, one("downloads", tr("Downloads"), R.drawable.short_load) { putExtra("downloads", true) }).take(m.maxShortcutCountPerActivity) }
    private fun getProcessName2() = if (Build.VERSION.SDK_INT >= 28) getProcessName() else packageName
    private var controller: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>? = null
    /** Session, notification and service go, in this order: otherwise Media3 calls a service to the front that is just leaving, and Android ends the app for it. */
    fun hush() { controller?.let { androidx.media3.session.MediaController.releaseFuture(it) }; controller = null; service?.apply { end(); stopSelf() }; runCatching { stopService(Intent(this, PlayService::class.java)) } }
    /** A connected controller keeps the service's notification in step from the first second. */
    private fun link() { if (controller != null) return; controller = androidx.media3.session.MediaController.Builder(this, androidx.media3.session.SessionToken(this, ComponentName(this, PlayService::class.java))).buildAsync() }
}

class MainActivity : ComponentActivity() {
    private val app get() = (application as BbmApplication).bbm; private val droid get() = (application as BbmApplication).droid
    private var textDone: ((String) -> Unit)? = null; private var saving: Pair<String, (Boolean) -> Unit>? = null; private var heard: ((String) -> Unit)? = null; private var allowed: CompletableDeferred<Boolean>? = null
    private var fileDone: ((Picked) -> Unit)? = null
    private val pickAny = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        val f = fileDone; fileDone = null
        if (u != null && f != null) app.scope.launch {
            val from = applicationContext.contentResolver
            val name = withContext(Dispatchers.IO) { runCatching { from.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() }
            f(Picked(name ?: tr("Imported songs")) { from.openInputStream(u) ?: throw java.io.IOException(tr("This file can't be opened")) })
        }
    }
    /** A film lies on its side and has the screen to itself. A tablet, a fold and a television stay as they are held. */
    fun wide(on: Boolean) { if (BuildConfig.TV) return; val narrow = resources.configuration.smallestScreenWidthDp < 600
        requestedOrientation = if (on && narrow) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply { systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars(); if (on) hide(bars) else show(bars) } }
    fun openFile(kinds: Array<String> = arrayOf("*/*"), f: (Picked) -> Unit) { fileDone = f; runCatching { pickAny.launch(kinds) }.onFailure { fileDone = null; app.say(tr("No file picker on this device")) } }
    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        val f = textDone
        textDone = null
        if (u != null && f != null) app.scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching {
                contentResolver.openInputStream(u)!!.bufferedReader().use { reader ->
                    val buffer = CharArray(8192)
                    val out = StringBuilder()
                    while (true) {
                        val n = reader.read(buffer)
                        if (n < 0) break
                        require(out.length + n <= 32 * 1024 * 1024)
                        out.append(buffer, 0, n)
                    }
                    out.toString()
                }
            }.getOrNull() }
            if (text != null) f(text) else app.say(tr("Could not open this file. Check the size and format."))
        }
    }
    private val save = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val s = saving
        saving = null
        val u = result.data?.data
        if (s != null && u != null && result.resultCode == android.app.Activity.RESULT_OK) app.scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching {
                contentResolver.openOutputStream(u, "wt")!!.bufferedWriter().use { it.write(s.first) }
            }.isSuccess }
            s.second(ok)
        }
    }
    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { heard?.invoke(it) } }
    private val permit = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> allowed?.complete(r.values.any { it }) }
    private val tree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null) { runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }.onFailure { runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }; folder?.invoke(u.toString()) } }
    private var folder: ((String) -> Unit)? = null
    fun folder(f: (String) -> Unit) { folder = f; runCatching { tree.launch(null) }.onFailure { app.say(tr("No file picker on this device")) } }
    /** The small floating window: Android draws the frame and its buttons, the app the picture. */
    private var small by androidx.compose.runtime.mutableStateOf(false)
    internal fun shape(room: Int = maxNumPictureInPictureActions): android.app.PictureInPictureParams { val on = app.player.state.value.playing; val t = app.player.queue.value.current; val loved = t != null && app.library.data.value.liked.any { it.id == t.id }
        fun act(a: String, icon: Int, name: String) = android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), name, name, android.app.PendingIntent.getBroadcast(this, 40 + a.hashCode() % 7, Intent(this, Widget::class.java).setAction(a).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
        // Most phones have room for three buttons and drop the rest: there the heart stands where the way back would be. A radio station has nothing to like.
        val back = act("prev", R.drawable.ic_prev, tr("Previous")); val heart = act("like", if (loved) R.drawable.car_heart else R.drawable.ic_heart, if (loved) tr("Remove from liked songs") else tr("Like")); val hands = listOf(act("play", if (on) R.drawable.ic_pause else R.drawable.ic_play, if (on) tr("Pause") else tr("Play")), act("next", R.drawable.ic_next, tr("Next"))); val acts = if (t == null || t.live) listOf(back) + hands else if (room > 3) listOf(back) + hands + heart else listOf(heart) + hands
        return android.app.PictureInPictureParams.Builder().setAspectRatio(when (app.library.data.value.settings.floatShape) { 1 -> android.util.Rational(16, 9); 2 -> android.util.Rational(3, 4); else -> android.util.Rational(1, 1) }).setSourceRectHint(app.coverAt?.takeIf { app.nav.open && app.library.data.value.settings.floatShape == 0 && app.nav.side != "lyrics" && app.nav.side != "queue" }?.let { android.graphics.Rect(it[0], it[1], it[2], it[3]) }).setActions(acts)
            .apply { if (Build.VERSION.SDK_INT >= 31) { setAutoEnterEnabled(on && app.library.data.value.settings.autoFloat); /* Only the plain cover may be stretched; words fade over instead. */ setSeamlessResizeEnabled(app.library.data.value.settings.floatShape == 0) }; if (Build.VERSION.SDK_INT >= 33 && t != null) { setTitle(t.title); setSubtitle(t.artist) } }.build() }
    fun float(asked: Boolean = true) { runCatching { enterPictureInPictureMode(shape()) }.onSuccess { if (!it && asked) { app.say(tr("Allow picture in picture for 1-wave in Android's settings"))
        @Suppress("DEPRECATION") runCatching { if (getSystemService(android.app.AppOpsManager::class.java).checkOpNoThrow(android.app.AppOpsManager.OPSTR_PICTURE_IN_PICTURE, applicationInfo.uid, packageName) != android.app.AppOpsManager.MODE_ALLOWED) startActivity(Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", android.net.Uri.parse("package:$packageName"))) } } }.onFailure { if (asked) app.say(tr("This device has no floating windows")) } }
    /** A file picker of our own is no farewell: the player doesn't float over it. */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION") override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) { intent.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION); super.startActivityForResult(intent, requestCode, options) }
    override fun onPictureInPictureModeChanged(on: Boolean, c: android.content.res.Configuration) { super.onPictureInPictureModeChanged(on, c)
        // Drawn large again, the song itself is there and not the page behind it. Closed with the cross, the activity has stopped already and stays where it was.
        if (!on && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && app.player.queue.value.current != null) { app.nav.shut?.takeIf { app.nav.menu }?.invoke(); app.nav.spot = false; app.nav.open = true }; small = on }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (Build.VERSION.SDK_INT < 31 && droid.floats && app.library.data.value.settings.autoFloat && app.player.state.value.playing) float(false) }
    private val connectCar = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        (application as BbmApplication).car.bluetoothMode(granted)
        if (!granted) app.say(tr("Bluetooth access declined. You can use manual car mode."))
    }
    fun enableCarAudio() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            connectCar.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else (application as BbmApplication).car.bluetoothMode(true)
    }
    override fun onResume() {
        super.onResume()
        (application as BbmApplication).car.look()
    }

    private val notes = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    override fun onCreate(b: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        super.onCreate(b); droid.activity = this; droid.light(); val curtain = (application as BbmApplication).curtain; curtain.rise()
        // The last Back closes the app on a television; the pages register later and come first.
        if (BuildConfig.TV) onBackPressedDispatcher.addCallback(this) { if (!app.nav.back()) { curtain.fall(); finishAndRemoveTask() } }
        // Before Android 12 the logo of the start is the window's own ground: it must not lie behind the pages.
        if (Build.VERSION.SDK_INT < 31) window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF0B090B.toInt()))
        // The mark of the start picture grows towards the eye and the app stands behind it.
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { v -> v.iconView?.animate()?.scaleX(1.7f)?.scaleY(1.7f)?.alpha(0f)?.setDuration(300)?.start(); v.animate().alpha(0f).setDuration(340).withEndAction { v.remove() }.start() }
        setContent {
            val d = app.library.data.collectAsStateIn(); val queue by app.player.queue.collectAsState(); val light = !d.settings.look.night(androidx.compose.foundation.isSystemInDarkTheme()) && (!app.nav.open || /* The receiver wears the page's own colours. */ queue.current?.live == true) && !app.nav.bare
            androidx.compose.runtime.SideEffect { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).let { it.isAppearanceLightStatusBars = light; it.isAppearanceLightNavigationBars = light } }
            // The page or the player follows the finger; let go early, it springs back.
            val clock = androidx.compose.runtime.rememberCoroutineScope()
            // On Home the first swipe only says what the next one does: the edge is easily touched on the way to another section. The next one is Android's own again, with its picture of the home screen.
            val leaves = app.nav.leaves; androidx.compose.runtime.LaunchedEffect(leaves) { if (leaves) { delay(2600); app.nav.leaves = false } }
            androidx.activity.compose.PredictiveBackHandler(app.nav.canBack || !BuildConfig.TV && !small && !leaves) { way -> val nav = app.nav; nav.peels = nav.peeled(); try { way.collect { nav.peel = it.progress }; if (!nav.back()) { nav.leaves = true; app.say(tr("Go back once more to close 1-wave")) } } finally { clock.launch { val from = nav.peel; androidx.compose.animation.core.animate(from, 0f, animationSpec = androidx.compose.animation.core.tween(200)) { v, _ -> nav.peel = v } } } }
            val keep = androidx.compose.runtime.saveable.rememberSaveableStateHolder(); if (small) FloatingPicture(app) else keep.SaveableStateProvider("app") { BbmApp(app) }
        }
        if (b == null) read(intent)
        // The colour behind the start is covered from then on; a television need not paint it under every picture.
        swift(); if (BuildConfig.TV) window.decorView.postDelayed({ window.setBackgroundDrawable(null) }, 3_000)
        if (droid.floats) app.scope.launch { kotlinx.coroutines.flow.combine(app.player.state.map { it.playing }.distinctUntilChanged(), app.library.data.map { it.settings.autoFloat to it.settings.floatShape }.distinctUntilChanged(), androidx.compose.runtime.snapshotFlow { app.nav.open to app.nav.side }, app.player.queue.map { it.current?.id }.distinctUntilChanged(), app.library.data.map { it.liked }.distinctUntilChanged { a, b -> a === b }) { a, f, o, t, l -> listOf(a, f, o, t, l.any { it.id == t }) }.distinctUntilChanged().takeWhile { !isDestroyed }.collect { runCatching { setPictureInPictureParams(shape()) } } }
        // Once the cover has come to rest, Android learns where it stands: the home gesture grows the small window out of it.
        if (droid.floats) app.scope.launch { androidx.compose.runtime.snapshotFlow { app.coverAt?.toList() }.distinctUntilChanged().takeWhile { !isDestroyed }.collectLatest { delay(250); if (!isDestroyed && !small) runCatching { setPictureInPictureParams(shape()) } } }
        if (!BuildConfig.TV) app.scope.launch { runCatching { androidx.window.layout.WindowInfoTracker.getOrCreate(this@MainActivity).windowLayoutInfo(this@MainActivity).takeWhile { !isDestroyed }.collect { i -> val f = i.displayFeatures.filterIsInstance<androidx.window.layout.FoldingFeature>().firstOrNull { it.state == androidx.window.layout.FoldingFeature.State.HALF_OPENED || it.isSeparating }
            app.fold = f?.let { val level = it.orientation == androidx.window.layout.FoldingFeature.Orientation.HORIZONTAL; if (level) Fold(true, it.bounds.top, it.bounds.bottom) else Fold(false, it.bounds.left, it.bounds.right) } } } }
        if (Build.VERSION.SDK_INT >= 33 && !BuildConfig.TV) lifecycle.addObserver(androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) app.scope.launch { app.player.state.first { it.playing }; if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !asked) { asked = true; runCatching { notes.launch(Manifest.permission.POST_NOTIFICATIONS) } } } })
    }
    private var asked = false
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); read(i) }
    /** As smooth as the screen can be, at the size it has now; asked again when the app moves to another screen or is unfolded. */
    @Suppress("DEPRECATION") private fun swift() { runCatching { val d = windowManager.defaultDisplay; val m = d.mode; d.supportedModes.filter { it.physicalWidth == m.physicalWidth && it.physicalHeight == m.physicalHeight }.maxByOrNull { it.refreshRate }?.takeIf { !BuildConfig.TV && it.refreshRate > m.refreshRate + 1 }?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } } } }
    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); swift(); app.market() }
    private fun read(i: Intent?) { i ?: return; if (i.getBooleanExtra("player", false)) app.nav.show(); if (i.getBooleanExtra("update", false)) { i.removeExtra("update"); Lookout.quiet(this); app.nav.open = false; app.nav.spot = false; app.scope.launch { app.updates.look(false); if (app.updates.found == null) app.updates.note?.let(app::say) } }; if (i.getBooleanExtra("downloads", false)) app.nav.go(Page.Mine2("downloads"))
        when (i.getStringExtra("go")) { "search" -> { app.nav.open = false; app.nav.spot = true }; "station", "resume" -> app.continueListening(); "liked" -> app.nav.go(Page.Mine2("liked")) }; i.removeExtra("go")
        val t = if (i.action == Intent.ACTION_VIEW) i.dataString else if (i.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT) else null; if (t != null && !app.link(t)) app.say(tr("This link can't be opened here"))
        if (i.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) { val q = i.getStringExtra(SearchManagerQuery).orEmpty(); app.scope.launch { runCatching { if (q.isBlank()) app.continueListening() else YtMusic.search(q, SearchKind.Songs).entries.filterIsInstance<Song>().firstOrNull()?.let { app.player.playSong(it.track, "Search: $q") } } } } }
    override fun onStart() { super.onStart(); (application as BbmApplication).curtain.open() }
    override fun onUserInteraction() { super.onUserInteraction(); (application as BbmApplication).curtain.rise() }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) (application as BbmApplication).curtain.let { if (isFinishing) it.fall() else it.gone() }; app.scope.launch(Dispatchers.IO) { app.library.save() }; /* A place found in the app while paused shows on the home screen too. */ if (!BuildConfig.TV) app.scope.launch { Widget.draw(applicationContext, app) } }
    override fun onDestroy() { allowed?.complete(false); if (droid.activity === this) droid.activity = null; super.onDestroy() }
    fun open(f: (String) -> Unit) { textDone = f; runCatching { pick.launch(arrayOf("*/*")) }.onFailure { app.say(tr("No file picker on this device")) } }
    fun write(name: String, text: String, f: (Boolean) -> Unit) { saving = text to f; runCatching { val type = when (name.substringAfterLast(".")) { "csv" -> "text/csv"; "txt" -> "text/plain"; else -> "application/json" }; save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE,name)) }.onFailure { app.say(tr("No file picker on this device")) } }
    fun hear(f: (String) -> Unit) { heard = f; runCatching { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH).putExtra(RecognizerIntent.EXTRA_PROMPT, tr("A song, an artist or a line you remember"))) }.onFailure { app.say(tr("This device has no speech recognition")) } }
    suspend fun allow(vararg p: String): Boolean { if (p.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) return true; return asking.withLock { val d = CompletableDeferred<Boolean>(); allowed = d; try { permit.launch(arrayOf(*p)); d.await() } catch (e: CancellationException) { throw e } catch (_: IllegalStateException) { false } finally { allowed = null } } }
    /** One question at a time: the answer to one must not be waited for by another. */
    private val asking = Mutex()
    private companion object { const val SearchManagerQuery = "query" }
}
@androidx.compose.runtime.Composable private fun StateFlow<LibraryData>.collectAsStateIn(): LibraryData { val s = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(value) }; androidx.compose.runtime.LaunchedEffect(this) { collect { s.value = it } }; return s.value }

/** Phones, tablets and televisions. */
class Droid(private val c: Context) : Platform, CarOptions {
    private val carMode get() = (c.applicationContext as BbmApplication).car
    override val carStatus get() = carMode.status
    override val manualCar get() = carMode.manual
    override val bluetoothCar get() = carMode.bluetooth
    override val supportsCarAudio get() = Build.VERSION.SDK_INT >= 28 &&
        c.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
    override fun useManualCar(on: Boolean) = carMode.manualMode(on)
    override fun useBluetoothCar(on: Boolean) {
        if (on) activity?.enableCarAudio() else carMode.bluetoothMode(false)
    }
    var activity: MainActivity? = null
    override val form = if (BuildConfig.TV) Form.Tv else Form.Phone
    override val version: String = BuildConfig.VERSION_NAME
    override val dir = File(c.filesDir, "library"); override val cache: File = c.cacheDir
    override val country: String get() = (c.getSystemService(android.telephony.TelephonyManager::class.java)?.networkCountryIso?.uppercase()?.ifEmpty { null } ?: java.util.Locale.getDefault().country).ifEmpty { "US" }
    override val language: String get() = java.util.Locale.getDefault().language
    override val blurs = Build.VERSION.SDK_INT >= 31
    // A phone with little memory keeps the plain blur.
    override fun lens(): app.bbmplay.ui.GlassLens? = if (Build.VERSION.SDK_INT < 33 || c.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true) null else runCatching { Bend() }.getOrNull()
    @androidx.annotation.RequiresApi(33) private class Bend : app.bbmplay.ui.GlassLens { private val program = android.graphics.RuntimeShader(app.bbmplay.ui.Smoke.LENS)
        override fun of(width: Float, height: Float, edge: Float, depth: Float, through: Float, corner: Float, bright: Float, base: Float): androidx.compose.ui.graphics.RenderEffect { program.setFloatUniform("size", width, height); program.setFloatUniform("edge", edge); program.setFloatUniform("depth", depth); program.setFloatUniform("through", through); program.setFloatUniform("corner", corner); program.setFloatUniform("bright", bright); program.setFloatUniform("base", base); return android.graphics.RenderEffect.createRuntimeShaderEffect(program, "content").asComposeRenderEffect() } }
    private val memory by lazy { c.getSystemService(android.app.ActivityManager::class.java)?.let { m -> if (m.isLowRamDevice) 0L else android.app.ActivityManager.MemoryInfo().also { m.getMemoryInfo(it) }.totalMem } ?: Long.MAX_VALUE }
    override val weak by lazy { BuildConfig.TV && memory < 1_700_000_000L }
    override val hasVoice get() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(c.packageManager) != null
    // Named one by one: the shrinker drops what it does not see used.
    private fun faces(weight: FontWeight, vararg ids: Int) = Font(ids[(weight.weight / 100 - 4).coerceIn(0, 4)], weight)
    override fun face(family: app.bbmplay.data.AppFont, weight: FontWeight) = when (family) {
        app.bbmplay.data.AppFont.Jakarta -> faces(weight, R.font.plusjakartasans_400, R.font.plusjakartasans_500, R.font.plusjakartasans_600, R.font.plusjakartasans_700, R.font.plusjakartasans_800)
        app.bbmplay.data.AppFont.Manrope -> faces(weight, R.font.manrope_400, R.font.manrope_500, R.font.manrope_600, R.font.manrope_700, R.font.manrope_800)
        app.bbmplay.data.AppFont.DmSans -> faces(weight, R.font.dmsans_400, R.font.dmsans_500, R.font.dmsans_600, R.font.dmsans_700, R.font.dmsans_800)
        app.bbmplay.data.AppFont.Outfit -> faces(weight, R.font.outfit_400, R.font.outfit_500, R.font.outfit_600, R.font.outfit_700, R.font.outfit_800)
        app.bbmplay.data.AppFont.Poppins -> faces(weight, R.font.poppins_400, R.font.poppins_500, R.font.poppins_600, R.font.poppins_700, R.font.poppins_800)
        app.bbmplay.data.AppFont.Serif -> faces(weight, R.font.literata_400, R.font.literata_500, R.font.literata_600, R.font.literata_700, R.font.literata_800)
        app.bbmplay.data.AppFont.Mono -> faces(weight, R.font.jetbrainsmono_400, R.font.jetbrainsmono_500, R.font.jetbrainsmono_600, R.font.jetbrainsmono_700, R.font.jetbrainsmono_800)
        app.bbmplay.data.AppFont.Inter -> Font(R.font.inter, weight, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(weight.weight)))
        else -> font(weight)
    }
    override fun font(weight: FontWeight) = Font(when (weight.weight) { 400 -> R.font.figtree_400; 500 -> R.font.figtree_500; 600 -> R.font.figtree_600; 700 -> R.font.figtree_700; else -> R.font.figtree_800 }, weight)
    override val exact get() = android.os.Build.VERSION.SDK_INT >= 34
    override fun engine(cache: SongCache, key: (Track) -> String): Engine = ExoEngine(c, cache, key, BuildConfig.TV, ::decoded)
    override val films = listOf("H264", "VP9")
    @androidx.compose.runtime.Composable override fun Film(show: Cinema.Show, modifier: androidx.compose.ui.Modifier, ready: () -> Unit) = FilmScreen(show, modifier, ready)
    override fun wide(on: Boolean) { activity?.wide(on) }
    override fun metered() = c.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
    private fun go(i: Intent) = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    /** A television often has no browser: then the address itself is shown. */
    override fun open(url: String) { if (!go(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) android.widget.Toast.makeText(c, url.removePrefix("https://"), android.widget.Toast.LENGTH_LONG).show() }
    override fun share(title: String, text: String) { go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title)) }
    private var lit = false
    override fun awake(on: Boolean) { lit = on; light() }
    /** A turned screen brings a new window, which has to be told again. */
    fun light() { activity?.window?.let { if (lit) it.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else it.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    override fun sharePicture(name: String, picture: androidx.compose.ui.graphics.ImageBitmap, done: (Boolean) -> Unit) = done(runCatching { val d = File(c.cacheDir, "share").apply { mkdirs() }; d.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000L) it.delete() }
        val f = File(d, name); f.outputStream().use { picture.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
        go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newUri(c.contentResolver, name, u) }, tr("Share lyrics"))) }.getOrDefault(false))
    override fun copy(text: String) { c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("1-wave", text)) }
    override fun pickText(done: (String) -> Unit) { activity?.open(done) }
    override val picks = !BuildConfig.TV
    override fun pickPicture(done: (Picked) -> Unit) { activity?.openFile(arrayOf("image/*"), done) }
    override fun still(picture: ByteArray, side: Int) = stillOf(picture, side)
    @androidx.compose.runtime.Composable override fun Moving(file: File, modifier: androidx.compose.ui.Modifier) = MovingPicture(file, modifier)
    override fun pickFile(done: (Picked) -> Unit) { activity?.openFile(f = done) }
    override fun saveText(name: String, text: String, done: (Boolean) -> Unit) { activity?.write(name, text, done) }
    override fun pickFolder(done: (String) -> Unit) { activity?.folder(done) }
    override val floats = !BuildConfig.TV && c.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    override fun float() { activity?.float() }
    override val locks = !BuildConfig.TV; override val lockAllowed get() = BuildConfig.TV || android.provider.Settings.canDrawOverlays(c)
    override fun allowLock() { if (!go(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))) && !go(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))) (c as BbmApplication).bbm.say(tr("Open Android's settings, 1-wave, Display over other apps")) }
    override fun stations(): java.io.InputStream = c.resources.openRawResource(R.raw.stations)
    override fun badge() = android.graphics.BitmapFactory.decodeResource(c.resources, R.raw.badge).apply { setHasMipMap(true) }.asImageBitmap()
    override fun hasArt(t: Track): Boolean { val a = t.art ?: return false; if (!a.startsWith("content:")) return true; return runCatching { if (Build.VERSION.SDK_INT >= 29) c.contentResolver.loadThumbnail(Uri.parse(a), android.util.Size(64, 64), null).recycle() else c.contentResolver.openInputStream(Uri.parse(a))!!.close() }.isSuccess }
    override fun listen(done: (String) -> Unit) { activity?.hear(done) }
    override fun tick() { activity?.window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK) }
    override fun soft(b: coil3.request.ImageRequest.Builder) = b.allowHardware(false)

    // ---- own files: what Android lists, and every folder the user adds
    private val tool: Tool = { a, _ -> runBlocking { ready() }; start(a) }
    /** Files reach FFmpeg through a door inside the phone: most of them have no path that it could open. */
    private fun way(u: String): String = if (!u.startsWith("content:")) Uri.parse(u).let { if (it.scheme == "file") it.path!! else u } else Door.address(Door.Room(names[u] ?: "x") { ParcelFileDescriptor.AutoCloseInputStream(c.contentResolver.openFileDescriptor(Uri.parse(u), "r") ?: throw java.io.IOException(tr("The file has gone"))).channel })
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lately = object : LinkedHashMap<String, Decoded>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Decoded>?) = size > 6 }
    private fun decoded(u: String): Decoded = synchronized(lately) { lately.getOrPut(u) { Decoded(tool, { null }, way(u)) } }
    override fun decoded(address: String, most: Int) = Decoded(tool, { null }, way(address), most)
    override fun channel(id: String): java.nio.channels.FileChannel? = if (id.startsWith("content:")) c.contentResolver.openFileDescriptor(Uri.parse(id), "r")?.let { ParcelFileDescriptor.AutoCloseInputStream(it).channel } else super.channel(id)
    // Android's own search for devices, one address after the other as it wants it.
    override fun findCast(found: (app.bbmplay.cast.CastDevice) -> Unit): AutoCloseable? { val nsd = c.getSystemService(android.net.nsd.NsdManager::class.java) ?: return null; val main = Handler(Looper.getMainLooper()); val line = ArrayDeque<android.net.nsd.NsdServiceInfo>(); var busy = false; var over = false
        fun step() { if (busy || over) return; val s = line.removeFirstOrNull() ?: return; busy = true
            fun done(ok: android.net.nsd.NsdServiceInfo?) { main.post { busy = false; @Suppress("DEPRECATION") val h = ok?.host?.hostAddress; if (ok != null && h != null && !over) found(app.bbmplay.cast.CastDevice.of(ok.serviceName, ok.attributes.mapValues { (_, v) -> v?.decodeToString().orEmpty() }, h, ok.port)); step() } }
            @Suppress("DEPRECATION") runCatching { nsd.resolveService(s, object : android.net.nsd.NsdManager.ResolveListener { override fun onServiceResolved(i: android.net.nsd.NsdServiceInfo) = done(i); override fun onResolveFailed(i: android.net.nsd.NsdServiceInfo?, e: Int) = done(null) }) }.onFailure { done(null) } }
        val ear = object : android.net.nsd.NsdManager.DiscoveryListener { override fun onServiceFound(i: android.net.nsd.NsdServiceInfo) { main.post { line += i; step() } }; override fun onServiceLost(i: android.net.nsd.NsdServiceInfo?) {}; override fun onDiscoveryStarted(t: String?) {}; override fun onDiscoveryStopped(t: String?) {}; override fun onStartDiscoveryFailed(t: String?, e: Int) {}; override fun onStopDiscoveryFailed(t: String?, e: Int) {} }
        nsd.discoverServices(app.bbmplay.cast.CastDevice.SERVICE, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, ear); return AutoCloseable { over = true; runCatching { nsd.stopServiceDiscovery(ear) } } }
    private val wake by lazy { c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "1-wave:cast").apply { setReferenceCounted(false) } }
    @Suppress("DEPRECATION") private val wifi by lazy { c.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "1-wave:cast")?.apply { setReferenceCounted(false) } }
    @android.annotation.SuppressLint("WakelockTimeout") override fun carry(on: Boolean) { runCatching { if (on) { wake.acquire(); wifi?.acquire() } else { if (wake.isHeld) wake.release(); wifi?.takeIf { it.isHeld }?.release() } } }
    private val files = OwnFiles(File(c.filesDir, "own"), tool)
    private fun any(u: String) = "any://x/" + Uri.encode(u)
    private fun reading(u: String): () -> java.io.InputStream = { c.contentResolver.openInputStream(Uri.parse(u)) ?: throw java.io.IOException(tr("The file has gone")) }
    override fun openOwn(id: String): java.io.InputStream? = if (id.startsWith("content:")) c.contentResolver.openInputStream(Uri.parse(id)) else super.openOwn(id)

    override suspend fun ownMusic(folders: List<String>): List<Track> = scanMusic(folders, true)
    override suspend fun scanMusic(folders: List<String>, includeDefault: Boolean): List<Track> {
        // Without a window, in Android Auto for instance, what was allowed before still counts.
        val key = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE; val may = includeDefault && (c.checkSelfPermission(key) == PackageManager.PERMISSION_GRANTED || activity?.allow(key) == true)
        return withContext(Dispatchers.IO) { val out = ArrayList<Track>(); val paths = HashSet<String>(); val rest = ArrayList<OwnFiles.Found>(); val dirs = HashMap<String, String>(); val changed = HashMap<String, Long>(); if (may) runCatching { listed(out, paths, rest, dirs, changed) }
            for (f in folders) if (f.startsWith("content:")) runCatching { walk(Uri.parse(f), paths, rest, dirs) }
            // Kinds that Android knows nothing about get their names and covers from FFmpeg, once.
            // FLAC files too: Android says neither how fine they are nor how many artists they name.
            val listed = out.filter { it.flac }.map { t -> OwnFiles.Found(t.id, names[t.id] ?: "x.flac", changed[t.id] ?: 0, { way(t.id) }, t.art, open = reading(t.id), otherwise = t) }
            val ids = listed.mapTo(HashSet()) { it.id }; val read = files.read(rest.distinctBy { it.id } + listed, "own.json"); val better = read.filter { it.id in ids }.associateBy { it.id }
            read.filter { it.id !in ids }.map { it.copy(localFolder = dirs[it.id]) } + out.map { t -> better[t.id]?.let { b -> b.copy(localFolder = t.localFolder, seconds = b.seconds.takeIf { it > 0 } ?: t.seconds) } ?: t } }
    }
    private fun listed(out: ArrayList<Track>, paths: HashSet<String>, rest: ArrayList<OwnFiles.Found>, dirs: MutableMap<String, String>, changed: MutableMap<String, Long>) { val m = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        @Suppress("DEPRECATION") c.contentResolver.query(m, arrayOf("_id", "title", "artist", "album", "album_id", "duration", "mime_type", "_size", "year", "_data", "_display_name", "date_modified", "track") + (if (Build.VERSION.SDK_INT >= 29) arrayOf("relative_path", "volume_name") else emptyArray<String>()), "is_music != 0 AND (duration > 20000 OR duration IS NULL OR duration = 0)", null, "date_added DESC")?.use { q -> while (q.moveToNext()) { val id = q.getLong(0); val u = ContentUris.withAppendedId(m, id).toString(); val name = q.getString(10).orEmpty(); q.getString(9)?.let { paths += it }; val ms = q.getLong(5)
            val folder = if (Build.VERSION.SDK_INT >= 29 && q.getString(13) != null) {
                val volume = q.getString(14)?.takeUnless { it == "external_primary" } ?: tr("Internal storage")
                (volume + "/" + q.getString(13)).trimEnd('/')
            } else q.getString(9)?.substringBeforeLast('/')?.removePrefix("/storage/")?.replaceFirst("emulated/0/", tr("Internal storage") + "/")
            if (ms <= 0 || Formats.ending(name) in Formats.foreign) { if (folder != null) dirs[any(u)] = folder; names[u] = name; rest += OwnFiles.Found(any(u), name, q.getLong(11), { way(u) }); continue }
            val sec = (ms / 1000).toInt(); val kind = q.getString(6).orEmpty().substringAfter('/').removePrefix("x-"); val kb = (q.getLong(7) * 8 / 1000 / sec.coerceAtLeast(1)).toInt()
            val codec = when { "flac" in kind -> "FLAC"; "wav" in kind -> "WAV"; "alac" in kind -> "ALAC"; "mpeg" in kind -> "MP3"; "mp4" in kind || "aac" in kind || "m4a" in kind -> if ("mp4" in kind || "m4a" in kind) "M4A" else "AAC"; "opus" in kind || name.endsWith(".opus", true) -> "Opus"; "ogg" in kind || "vorbis" in kind -> "Ogg"; else -> kind.uppercase() }
            if (codec == "FLAC") { names[u] = name; changed[u] = q.getLong(11) }
            out += Track(u, q.getString(1).orEmpty(), listOfNotNull(q.getString(2)?.takeIf { it != "<unknown>" }?.let { Ref(it) }), q.getString(3)?.let { Ref(it) }, if (Build.VERSION.SDK_INT >= 29) "content://media/external/audio/albums/${q.getLong(4)}" else "content://media/external/audio/albumart/${q.getLong(4)}", sec, source = Source.File, quality = codec + if (kb > 0) " $kb kbps" else "", year = q.getInt(8).takeIf { it > 0 }?.toString(), localFolder = folder, number = q.getInt(12).let { if (it in 1001..1999) it - 1000 else it }.coerceAtLeast(0)) } } }
    private fun walk(tree: Uri, paths: Set<String>, rest: ArrayList<OwnFiles.Found>, dirs: MutableMap<String, String>) { val plain = tree.authority == "com.android.externalstorage.documents"
        val root = android.provider.DocumentsContract.getTreeDocumentId(tree)
        val base = if (plain) (if (root.startsWith("primary:")) tr("Internal storage") else root.substringBefore(':') ) + "/" + root.substringAfter(':', "")
            else tree.authority.orEmpty() + "/" + root.substringAfterLast('/')
        val todo = ArrayDeque(listOf(Triple(root, 0, base.trimEnd('/'))))
        val seen = HashSet<String>()
        while (todo.isNotEmpty() && rest.size < 50_000) { val (d, deep, folder) = todo.removeFirst(); if (!seen.add(d)) continue; runCatching { c.contentResolver.query(android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, d), arrayOf("document_id", "_display_name", "mime_type", "last_modified"), null, null, null)?.use { q -> while (q.moveToNext()) { val id = q.getString(0); val name = q.getString(1).orEmpty(); if (name.startsWith(".")) continue
            if (q.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) { if (deep < 64) todo += Triple(id, deep + 1, folder + "/" + name); continue }; val e = Formats.ending(name); if (e !in Formats.all) continue
            // What Android has listed already is not shown twice.
            if (plain && (if (id.startsWith("primary:")) Environment.getExternalStorageDirectory().path + "/" + id.substringAfter(':') else "/storage/" + id.replaceFirst(':', '/')) in paths) continue
            val u = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(); names[u] = name; val key = if (e in Formats.foreign) any(u) else u; dirs[key] = folder; rest += OwnFiles.Found(key, name, q.getLong(3), { way(u) }, open = reading(u)) } } } } }

    // ---- yt-dlp and a small FFmpeg of our own (packaging/sound.sh) travel with the app
    private val once = Mutex(); private var ready = false
    private suspend fun ready() = once.withLock { if (!ready) { withContext(Dispatchers.IO) { YoutubeDL.init(c) }; ready = true } }
    private val renewing = Mutex()
    /** The reader that is here is asked at once. A newer one is fetched afterwards, or right away when this one finds nothing. */
    override suspend fun second(id: String): List<Stream> { ready(); val p = c.getSharedPreferences("reader", 0)
        val due = System.currentTimeMillis() - p.getLong("at", 0) > 3 * 86_400_000L
        fun renew() = (c as BbmApplication).bbm.scope.async(Dispatchers.IO) { renewing.withLock { runCatching { YoutubeDL.updateYoutubeDL(c, YoutubeDL.UpdateChannel.STABLE) }.onSuccess { p.edit().putLong("at", System.currentTimeMillis()).apply() } }; Unit }
        val got = try { ask(id) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (!due) throw e; emptyList() }
        if (!due) return got
        val job = renew(); if (got.isNotEmpty()) return got
        withTimeoutOrNull(25_000) { job.await() }; return ask(id) }
    private suspend fun ask(id: String): List<Stream> { val run = java.util.UUID.randomUUID().toString()
        return try { renewing.withLock { runInterruptible(Dispatchers.IO) { parseReader(YoutubeDL.execute(YoutubeDLRequest("https://www.youtube.com/watch?v=$id").addOption("--dump-single-json").addOption("--no-playlist").addOption("--no-warnings").addOption("--socket-timeout", "10").apply { Net.proxy?.let { x -> addOption("--proxy", x.full) } }, run, null).out) } } } finally { YoutubeDL.destroyProcessById(run) } }
    private fun start(a: List<String>, joined: Boolean = false): java.lang.Process { val p = ProcessBuilder(listOf(File(c.applicationInfo.nativeLibraryDir, "libffmpeg.so").path, "-nostdin") + a).redirectErrorStream(joined); p.environment()["TMPDIR"] = c.cacheDir.path; return p.start() }
    private fun ffmpeg(a: List<String>): Boolean { val x = start(a, true); x.inputStream.readBytes(); return x.waitFor() == 0 }
    // ---- where songs are kept: the music folder, cards and USB sticks by name, or any folder the user points at
    private val disks get() = c.getSystemService(android.os.storage.StorageManager::class.java)
    override fun places(): List<Place> = buildList { add(Place("", "Music/1-wave", if (BuildConfig.TV) tr("This television") else tr("This device"), room(Environment.getExternalStorageDirectory())))
        if (Build.VERSION.SDK_INT >= 30) { val there = runCatching { MediaStore.getExternalVolumeNames(c) }.getOrDefault(emptySet()); disks?.storageVolumes?.forEach { v -> val n = v.mediaStoreVolumeName; if (!v.isPrimary && n != null && n in there && v.state == Environment.MEDIA_MOUNTED) add(Place("vol:$n", v.getDescription(c) ?: tr("Card"), "Music/1-wave", v.directory?.let(::room) ?: -1)) } } }
    private fun room(f: File) = runCatching { android.os.StatFs(f.path).availableBytes }.getOrDefault(-1L)
    override fun placed(id: String): Place = places().firstOrNull { it.id == id } ?: if (id.startsWith("vol:")) Place(id, tr("Card or stick that is not here"), tr("Put it in again, or choose another place")) else runCatching { val d = android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(id)); Place(id, d.substringAfter(':').ifEmpty { tr("The whole card") }, if (d.startsWith("primary:")) tr("This device") else tr("Card or cloud"), if (d.startsWith("primary:")) room(Environment.getExternalStorageDirectory()) else -1) }.getOrDefault(Place(id, tr("A folder of yours")))
    override val picksPlace get() = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).resolveActivity(c.packageManager) != null
    override val reveals get() = !BuildConfig.TV
    override fun reveal(file: String?, place: String) { val dir = if (place.startsWith("content:")) runCatching { val u = Uri.parse(place); android.provider.DocumentsContract.buildDocumentUriUsingTree(u, android.provider.DocumentsContract.getTreeDocumentId(u)) }.getOrNull() else android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music/1-wave")
        val seen = dir != null && go(Intent(Intent.ACTION_VIEW).setDataAndType(dir, "vnd.android.document/directory").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); if (!seen) android.widget.Toast.makeText(c, tr("Look in {0}", placed(place).name), android.widget.Toast.LENGTH_LONG).show() }
    override fun loading(l: Loading?) { if (l != null && Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; activity?.let { a -> (c as BbmApplication).bbm.scope.launch { a.allow(Manifest.permission.POST_NOTIFICATIONS) } } }; LoadService.show(c, l) }
    private var asked = false
    override fun loaded(last: Track, count: Int) { if (activity?.hasWindowFocus() != true) LoadService.arrived(c, last, count) }
    private fun into(tree: Uri, name: String, mime: String, from: File): String { val r = c.contentResolver; val root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree)); val u = runCatching { android.provider.DocumentsContract.createDocument(r, root, mime, name) }.getOrNull() ?: throw java.io.IOException(tr("The chosen folder can't be written to. Choose another one in Downloads"))
        try { r.openOutputStream(u)!!.use { o -> from.inputStream().use { it.copyTo(o) } } } catch (e: Exception) { runCatching { android.provider.DocumentsContract.deleteDocument(r, u) }; throw e }; return u.toString() }
    override fun localFlac(path: String): String? = if (path.startsWith("content://"))
        c.contentResolver.openInputStream(android.net.Uri.parse(path))?.use { flacDetails(it) }
        else java.io.File(path).takeIf { it.isAbsolute && it.isFile }?.inputStream()?.use { flacDetails(it) }
    override suspend fun store(song: File, t: Track, codec: String, place: String): String { val lyrics = withTimeoutOrNull(8000) { runCatching { LyricsFinder.find(t) }.getOrNull() }; val tags = runCatching { ready() }.isSuccess
        if (Build.VERSION.SDK_INT < 29) activity?.allow(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        return withContext(Dispatchers.IO) { val ext = Tagger.extension(codec); val work = File(c.cacheDir, "tags-${System.nanoTime()}").apply { mkdirs() }; val out = File(work, "song.$ext")
            val cover = t.art?.takeIf { it.startsWith("http") }?.let { runCatching { YtMusic.ways(it, 1200).firstNotNullOfOrNull { w -> Net.media.newCall(Net.request(w)).execute().use { r -> if (r.isSuccessful) r.body.bytes() else null } } }.getOrNull() }?.takeIf { it.size > 3 && it[0] == 0xFF.toByte() && it[1] == 0xD8.toByte() }
            try { val put = run { val done = tags && (runCatching { Tagger.write(song, out, t, codec, cover, lyrics, work, ::ffmpeg) }.getOrDefault(false)); val from = if (done) out else song
                val mime = when (ext) { "opus" -> if (done) "audio/ogg" else "audio/webm"; "m4a" -> "audio/mp4"; "flac" -> "audio/flac"; "mp3" -> "audio/mpeg"; else -> "audio/x-matroska" }
                if (place.startsWith("content:")) into(Uri.parse(place), "${Tagger.name(t)}.$ext", mime, from)
                else if (Build.VERSION.SDK_INT >= 29) { val volume = place.removePrefix("vol:").ifEmpty { MediaStore.VOLUME_EXTERNAL_PRIMARY }; if (volume !in MediaStore.getExternalVolumeNames(c)) throw java.io.IOException(tr("The card or stick isn't here. Put it in, or choose another place")); val r = c.contentResolver; val u = r.insert(MediaStore.Audio.Media.getContentUri(volume), ContentValues().apply { put("_display_name", "${Tagger.name(t)}.$ext"); put("mime_type", mime); put("relative_path", "Music/1-wave"); put("is_pending", 1); put("title", t.title); put("artist", t.artist) }) ?: throw java.io.IOException(tr("No room in the music folder"))
                    try { r.openOutputStream(u)!!.use { o -> from.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put("is_pending", 0) }, null, null) } catch (e: Exception) { r.delete(u, null, null); throw e }; u.toString() }
                else { @Suppress("DEPRECATION") val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "1-wave").apply { mkdirs() }; var f = File(d, "${Tagger.name(t)}.$ext"); var n = 2; while (!f.createNewFile()) f = File(d, "${Tagger.name(t)} (${n++}).$ext"); try { from.copyTo(f, true) } catch (e: Exception) { f.delete(); throw e }; android.media.MediaScannerConnection.scanFile(c, arrayOf(f.path), null, null); f.path } }
                // Stopped at the last moment: then the file must not stay behind unseen.
                if (!isActive) { remove(put); ensureActive() }; put } finally { work.deleteRecursively() } } }
    override fun remove(file: String) { runCatching { if (file.startsWith("content:") && android.provider.DocumentsContract.isDocumentUri(c, Uri.parse(file))) android.provider.DocumentsContract.deleteDocument(c.contentResolver, Uri.parse(file)) else if (file.startsWith("content:")) c.contentResolver.delete(Uri.parse(file), null, null) else File(file).takeIf { it.parentFile?.name in listOf("1-wave", "BBM-play") }?.delete() } }

    // ---- the server's password, locked with a key that never leaves the phone's safe
    private val box = c.getSharedPreferences("private", 0)
    private fun key(): SecretKey { val k = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (k.getKey("bbm", null) as? SecretKey)?.let { return it }; return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("bbm", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build()) }.generateKey() }
    private val open = HashMap<String, String?>()
    override fun secret(key: String): String? = open.getOrPut(key) { box.getString(key, null)?.let { s -> runCatching { val b = Base64.decode(s, 0); Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)); String(doFinal(b, 12, b.size - 12)) } }.getOrNull() } }
    override fun secret(key: String, value: String?) { open[key] = value; if (value == null) box.edit().remove(key).apply() else { val x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.ENCRYPT_MODE, key()); box.edit().putString(key, Base64.encodeToString(x.iv + x.doFinal(value.toByteArray()), Base64.NO_WRAP)).apply() } }

    override fun updateFile(names: List<String>) = names.firstOrNull { it.endsWith(".apk") && ("Android-TV" in it) == BuildConfig.TV }
    override fun install(file: File) { Lookout.quiet(c); val app = (c as BbmApplication).bbm; app.scope.launch { if (withContext(Dispatchers.IO) { runCatching { Installer.start(c, file) } }.isFailure) { app.updates.over(null); if (!Installer.window(c, file)) app.updates.over(tr("Android's installer didn't open")) } } }
    override val front get() = activity?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true
    override fun updateReady(version: String) = Lookout.tell(c, tr("1-wave {0} is ready", version), tr("Downloaded and checked. Touch to install"), true)
    override fun licences() = runCatching { c.assets.open("LICENCES.txt").use { it.readBytes().decodeToString() } }.getOrDefault("")
}
