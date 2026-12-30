package app.bbmplay

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import app.bbmplay.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** A file from the system's own picker becomes a playlist, on a phone and on a television. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class BringWalk {
    init { Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(16)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = (rule.activity.application as BbmApplication).bbm
    private fun pass(ms: Long) { rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(ms); Thread.sleep(60); shadowOf(android.os.Looper.getMainLooper()).idle() }

    @Test fun aPickedFileBecomesAPlaylist() {
        app.library.settings { it.copy(glass = false, navigationGlass = false, welcomed = true) }; pass(1200); rule.runOnUiThread { app.nav.go(Page.ImportPage()) }; pass(1200)
        rule.onAllNodesWithText("Choose a file", useUnmergedTree = true)[0].assertExists(); rule.runOnUiThread { app.platform.pickFile { app.importer.file(it) } }; pass(300)
        val asked = shadowOf(rule.activity).nextStartedActivityForResult; assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.intent.action); val u = Uri.parse("content://files/1")
        shadowOf(rule.activity.contentResolver).registerInputStreamSupplier(u) { "Track Name,Artist Name,YouTube Music URL\nHello,Adele,https://music.youtube.com/watch?v=abcdefghijk\nHello,Adele,https://music.youtube.com/watch?v=abcdefghijk\nYellow,Coldplay,https://music.youtube.com/watch?v=ABCDEFGHIJK\n".byteInputStream() }
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(u)) }
        var n = 0; while (app.importer.state.value.at != Bringing.Review && n++ < 80) pass(100); assertEquals("${app.importer.state.value}", Bringing.Review, app.importer.state.value.at); pass(900)
        val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(System.getProperty("java.io.tmpdir"), "bbm-android-bring-${app.platform.form}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithText("Save 2 songs").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); pass(600)
        assertEquals(listOf("abcdefghijk", "ABCDEFGHIJK"), app.library.data.value.playlists.single().tracks.map { it.id }); assertEquals(1, app.importer.state.value.skipped)
    }
}
