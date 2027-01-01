package app.bbmplay

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.*
import app.bbmplay.data.*

/** Keeps downloads running while the app is out of sight, and shows them the way Android shows everything on its way: one line with a bar, on Android 16 also beside the clock. */
class LoadService : Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { val app = (application as BbmApplication).bbm
        when (i?.action) { "pause" -> { app.downloads.pauseAll(); app.updates.stop() }; "go" -> app.downloads.retry(); "stop" -> { app.downloads.clear(); app.updates.stop() } }
        val l = last; runCatching { val n = picture(this, l ?: Loading(1, "1-wave", 0f, 0, false)); if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, n); live = true }
        if (l == null) { @Suppress("DEPRECATION") stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(id) }
        return START_NOT_STICKY }
    /** Android gives such work some hours a day; what is left goes on when the app is open. */
    override fun onDestroy() { live = false; super.onDestroy() }
    override fun onTimeout(id: Int, type: Int) { up = false; @Suppress("DEPRECATION") stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    companion object { private const val ID = 77; private const val WAY = "downloads"; private const val DONE = "arrived"; @Volatile private var last: Loading? = null; private var up = false; /** In the foreground; before that it must not be stopped from outside. */ private var live = false
        private fun news(c: Context) = c.getSystemService(NotificationManager::class.java)
        private fun ways(c: Context) { if (Build.VERSION.SDK_INT >= 26) news(c)?.createNotificationChannels(listOf(NotificationChannel(WAY, tr("Downloads on their way"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }, NotificationChannel(DONE, tr("Finished downloads"), NotificationManager.IMPORTANCE_LOW))) }
        private fun open(c: Context) = PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java).putExtra("downloads", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        private fun builder(c: Context, way: String) = @Suppress("DEPRECATION") (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, way) else Notification.Builder(c)).setSmallIcon(R.drawable.ic_load).setContentIntent(open(c)).setColor(0xFF6A5CFF.toInt())
        private fun picture(c: Context, l: Loading): Notification { ways(c)
            fun act(a: String, name: String, icon: Int) = Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, icon), name, PendingIntent.getService(c, a.hashCode(), Intent(c, LoadService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)).build()
            val share = (l.share * 100).toInt().coerceIn(0, 100)
            val b = builder(c, WAY).apply {
                if (l.update) setContentIntent(PendingIntent.getActivity(c, 108, Intent(c, MainActivity::class.java).putExtra("update", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }.setContentTitle(if (l.paused) tr("Downloads are paused") else if (l.left > 1) tr("{0} songs on their way", l.left) else l.name).setContentText(listOfNotNull(if (l.left > 1) l.name else null, "$share%", if (l.speed > 0) "${Downloads.mb(l.speed)}/s" else null).joinToString(" • ")).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_PROGRESS).addAction(if (l.paused) act("go", tr("Resume"), R.drawable.ic_play) else act("pause", tr("Pause"), R.drawable.ic_pause)).addAction(act("stop", tr("Stop all"), R.drawable.ic_load))
            if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            if (Build.VERSION.SDK_INT >= 36) { b.setStyle(Notification.ProgressStyle().setProgress(share)).setShortCriticalText("$share%"); b.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) }) } else b.setProgress(100, share, false)
            return b.build() }
        fun show(c: Context, l: Loading?) { val n = l?.takeIf { it.left > 0 || it.paused }; last = n; if (n == null) { if (up) { up = false; if (live) runCatching { c.stopService(Intent(c, LoadService::class.java)) } }; return }
            if (!up) { up = runCatching { val i = Intent(c, LoadService::class.java); if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i) }.isSuccess } else runCatching { news(c)?.notify(ID, picture(c, n)) } }
        fun arrived(c: Context, t: Track, n: Int) { ways(c); runCatching { news(c)?.notify(ID + 1, builder(c, DONE).setContentTitle(if (n > 1) tr("{0} songs are on this device", n) else t.title).setContentText(if (n > 1) tr("{0} and others play without a network", t.title) else tr("{0} • plays without a network", t.artist)).setAutoCancel(true).build()) } }
    }
}
