package app.bbmplay

import android.app.job.JobScheduler
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The same tests run in repository-managed and regular Android build variants. */
@RunWith(RobolectricTestRunner::class)
class StoreManagedUpdateTest {
    private val c = ApplicationProvider.getApplicationContext<BbmApplication>()

    @Suppress("DEPRECATION")
    @Test fun manifestMatchesDistributionPolicy() {
        val pkg = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS)
        val permissions = pkg.requestedPermissions.orEmpty().toSet()
        assertEquals(!BuildConfig.FDROID, "android.permission.REQUEST_INSTALL_PACKAGES" in permissions)
        assertEquals(!BuildConfig.FDROID, "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION" in permissions)
        assertEquals(!BuildConfig.FDROID, pkg.services.orEmpty().any { it.name == Lookout::class.java.name })
        assertEquals(!BuildConfig.FDROID, pkg.receivers.orEmpty().any { it.name == Installed::class.java.name })
        assertEquals(!BuildConfig.FDROID, c.droid.selfUpdates)
        val names = listOf("1-wave-2.0.15-Android.apk", "1-wave-2.0.15-Android-TV.apk")
        assertEquals(if (BuildConfig.FDROID) null else if (BuildConfig.TV) names[1] else names[0], c.droid.updateFile(names))
    }

    @Test fun readerOnlyUsesBundledExecutableCodeForFdroid() {
        val restricted = setOf("--ignore-config", "--no-plugin-dirs", "--no-remote-components", "--no-update")
        val normal = readerRequest("dQw4w9WgXcQ", false).buildCommand()
        val bundled = readerRequest("dQw4w9WgXcQ", true).buildCommand()
        assertTrue(restricted.none { it in normal })
        assertTrue(restricted.all { it in bundled })
        assertTrue(normal.all { it in bundled })
        assertEquals(BuildConfig.FDROID, restricted.all { it in readerRequest("dQw4w9WgXcQ").buildCommand() })
    }

    @Test fun storeManagedBuildCannotScheduleFetchOrInstall() {
        if (!BuildConfig.FDROID) return
        val app = c.bbm
        val u = app.updates
        Lookout.plan(c)
        assertNull(c.getSystemService(JobScheduler::class.java)?.getPendingJob(61))
        runBlocking { u.look(false) }
        assertEquals(Updates.STORE_MANAGED, u.note)
        assertNull(u.found)
        // Even a stale/injected descriptor and ready file cannot start an upgrade.
        val file = File(c.cacheDir, "fake-update.apk").apply { writeText("not an APK") }
        u.found = Updates.Release("999.0.0", "test", "fake-update.apk", "https://invalid.invalid/fake.apk", file.length(), "")
        u.fetch()
        assertNull(u.progress)
        assertNull(u.ready)
        u.ready = file
        u.install()
        assertFalse(u.installing)
        Installer.start(c, file)
        assertFalse(Installer.window(c, file))
        assertTrue(c.packageManager.packageInstaller.mySessions.isEmpty())
        file.delete()
    }
}
