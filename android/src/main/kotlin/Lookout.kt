package app.bbmplay

import android.app.*
import android.app.job.*
import android.content.*
import android.content.pm.PackageInstaller
import android.os.*
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*

/** Looks for a new version twice a day while the app is closed, fetches it on Wi-Fi and says when it is ready. */
class Lookout : JobService() {
    private var work: Job? = null
    override fun onStartJob(p: JobParameters): Boolean { if (BuildConfig.FDROID) return false; val app = (application as BbmApplication).bbm; if (!app.library.data.value.settings.updates) return false
        work = app.scope.launch { try { app.updates.look(quiet = true); app.updates.join() } finally { runCatching { jobFinished(p, false) } } }; return true }
    /** What has come so far stays, and the next time goes on from there. */
    override fun onStopJob(p: JobParameters): Boolean { work?.cancel(); return !BuildConfig.FDROID }
    companion object { private const val ID = 61; private const val WAY = "versions"
        fun plan(c: Context) { if (BuildConfig.FDROID) return; val s = c.getSystemService(JobScheduler::class.java) ?: return; if (s.getPendingJob(ID) == null) s.schedule(JobInfo.Builder(ID, ComponentName(c, Lookout::class.java)).setPeriodic(12 * 3_600_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
        fun unplan(c: Context) { c.getSystemService(JobScheduler::class.java)?.cancel(ID); quiet(c) }
        fun tell(c: Context, title: String, text: String, update: Boolean) { if (BuildConfig.FDROID) return; val n = c.getSystemService(NotificationManager::class.java) ?: return; n.createNotificationChannel(NotificationChannel(WAY, "New versions", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, if (update) 8 else 9, Intent(c, MainActivity::class.java).putExtra("update", update), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = Notification.Builder(c, WAY).setSmallIcon(R.drawable.ic_load).setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).setColor(0xFF6A5CFF.toInt()); if (update) b.addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_load), "Install", open).build()); runCatching { n.notify(ID, b.build()) } }
        fun quiet(c: Context) { c.getSystemService(NotificationManager::class.java)?.cancel(ID) }
    }
}

/** Hands the checked file to Android's own installer. Once 1-wave has installed itself this way, Android 12 and later need not ask again. */
object Installer {
    fun start(c: Context, file: File) { if (BuildConfig.FDROID) return; val i = c.packageManager.packageInstaller; val s = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL); s.setAppPackageName(c.packageName); s.setSize(file.length()); if (Build.VERSION.SDK_INT >= 31) s.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        i.mySessions.forEach { runCatching { i.abandonSession(it.sessionId) } }; val id = i.createSession(s)
        try { i.openSession(id).use { x -> x.openWrite("1-wave", 0, file.length()).use { o -> file.inputStream().use { it.copyTo(o, 1 shl 16) }; runCatching { x.fsync(o) } }
            // The answer is written into this intent by the system, so it has to be open to change; it names its one receiver.
            x.commit(PendingIntent.getBroadcast(c, id, Intent(c, Installed::class.java).setAction(DONE).putExtra("file", file.path), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender) } } catch (e: Exception) { runCatching { i.abandonSession(id) }; throw e } }
    /** The older way: the system's window opens the file. */
    fun window(c: Context, file: File) = !BuildConfig.FDROID && runCatching { c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(c, "${c.packageName}.files", file), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    const val DONE = "app.bbmplay.INSTALLED"
}

/** What the system says about it: a question for the user, a refusal, or the new version itself waking up. */
class Installed : BroadcastReceiver() {
    @Suppress("DEPRECATION") override fun onReceive(c: Context, i: Intent) { if (BuildConfig.FDROID) return; val app = (c.applicationContext as BbmApplication).bbm; val droid = (c.applicationContext as BbmApplication).droid
        if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) return Lookout.tell(c, "1-wave is now ${BuildConfig.VERSION_NAME}", "Everything of yours is where it was. Touch to open", false)
        if (i.action != Installer.DONE) return; val file = i.getStringExtra("file")?.let(::File)
        when (val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> { val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT); app.updates.over(null); if (ask == null || runCatching { (droid.activity ?: c).startActivity(if (droid.activity == null) ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else ask) }.isFailure) file?.let { Installer.window(c, it) } }
            PackageInstaller.STATUS_SUCCESS -> app.updates.over(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> app.updates.over(null)
            PackageInstaller.STATUS_FAILURE_STORAGE -> app.updates.over("There isn't enough room for the new version")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INVALID, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> app.updates.over("Android refused this file (${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: s})")
            // Some makers block this way: then their own window opens.
            else -> { app.updates.over(null); file?.let { Installer.window(c, it) } } } }
}
