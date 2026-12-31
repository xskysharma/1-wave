package app.bbmplay

import android.graphics.*
import android.graphics.drawable.*
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/** A GIF or a moving WebP. Android reads it on a thread of its own, and only as large as it is shown. Before Android 9 it stays still. */
@Composable internal fun MovingPicture(file: File, modifier: Modifier) { if (Build.VERSION.SDK_INT < 28) return
    val picture by produceState<AnimatedImageDrawable?>(null, file) { value = withContext(Dispatchers.IO) { read(file) } }
    val p = picture ?: return; DisposableEffect(p) { p.start(); onDispose { p.stop() } }
    AndroidView({ ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } }, modifier) { it.setImageDrawable(p) } }
@RequiresApi(28) private fun read(f: File) = runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { d, i, _ -> val s = i.size; val k = 640f / minOf(s.width, s.height); if (k < 1f) d.setTargetSize((s.width * k).toInt().coerceAtLeast(1), (s.height * k).toInt().coerceAtLeast(1)) } as? AnimatedImageDrawable }.getOrNull()?.apply { repeatCount = AnimatedImageDrawable.REPEAT_INFINITE }

internal fun stillOf(b: ByteArray, side: Int): ByteArray? = runCatching {
    val i = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(b))) { d, x, _ -> val k = side.toFloat() / maxOf(x.size.width, x.size.height); if (k < 1f) d.setTargetSize((x.size.width * k).toInt().coerceAtLeast(1), (x.size.height * k).toInt().coerceAtLeast(1)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        else { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o); var n = 1; while (maxOf(o.outWidth, o.outHeight) / (n * 2) >= side) n *= 2; BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = n }) } ?: return null
    val out = Bitmap.createBitmap(i.width, i.height, Bitmap.Config.ARGB_8888); Canvas(out).apply { drawColor(0xFF1B1C1F.toInt()); drawBitmap(i, 0f, 0f, null) }
    ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }.getOrNull()
