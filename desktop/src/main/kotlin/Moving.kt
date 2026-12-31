package app.bbmplay

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.*
import org.jetbrains.skia.*
import java.io.File
import kotlin.math.max

/** Reads one picture after the other of a GIF or a WebP, made as small as it is shown. */
internal class Flip(bytes: ByteArray, private val side: Int = 640) : AutoCloseable {
    private val data = Data.makeFromBytes(bytes); private val codec = Codec.makeFromData(data); private val whole = Bitmap().apply { allocPixels(ImageInfo(codec.width, codec.height, ColorType.N32, ColorAlphaType.PREMUL)) }; private val infos = codec.framesInfo; private var at = -1
    val count get() = infos.size; /** How long the present one stays. Browsers read very short times as a tenth of a second, and so do we. */ val ms get() = infos[at].duration.let { if (it <= 10) 100 else it }
    fun next(): Image { val n = (at + 1) % infos.size; val prior = if (n > 0 && infos[n - 1].disposalMethod != AnimationDisposalMode.RESTORE_PREVIOUS && infos[n].requiredFrame >= 0) n - 1 else -1; if (prior < 0) whole.erase(0); codec.readPixels(whole, n, prior); at = n
        val k = (side.toFloat() / max(1, minOf(whole.width, whole.height))).coerceAtMost(1f); return Image.makeFromBitmap(whole).use { full -> Surface.makeRasterN32Premul(max(1, (whole.width * k).toInt()), max(1, (whole.height * k).toInt())).use { s -> s.canvas.drawImageRect(full, Rect.makeWH(full.width.toFloat(), full.height.toFloat()), Rect.makeWH(s.width.toFloat(), s.height.toFloat()), SamplingMode.LINEAR, null, true); s.makeImageSnapshot() } } }
    override fun close() { whole.close(); codec.close(); data.close() }
}
@Composable internal fun MovingPicture(file: File, modifier: Modifier) { var image by remember(file) { mutableStateOf<Image?>(null) }
    LaunchedEffect(file) { withContext(Dispatchers.IO) { runCatching { Flip(file.readBytes()).use { f -> if (f.count < 2) return@use; var due = System.nanoTime(); while (true) { val i = f.next(); due += f.ms * 1_000_000L; val left = (due - System.nanoTime()) / 1_000_000
        // One that comes too late is not shown: the picture keeps its pace.
        ensureActive(); if (left > -20) { /* Each picture is a few megabytes outside of what Java counts, so it is given back at once. */ withContext(Dispatchers.Main) { val old = image; image = i; old?.close() }; delay(left.coerceAtLeast(16)) } else { i.close(); if (left < -1000) due = System.nanoTime(); yield() } } } }.onFailure { if (it is CancellationException) throw it } } }
    Canvas(modifier) { val i = image ?: return@Canvas; val k = max(size.width / i.width, size.height / i.height); val w = size.width / k; val h = size.height / k; drawIntoCanvas { it.nativeCanvas.drawImageRect(i, Rect.makeXYWH((i.width - w) / 2, (i.height - h) / 2, w, h), Rect.makeWH(size.width, size.height), SamplingMode.LINEAR, null, true) } } }
internal fun stillOf(b: ByteArray, side: Int): ByteArray? = runCatching { Image.makeFromEncoded(b).use { i -> val k = (side.toFloat() / max(i.width, i.height)).coerceAtMost(1f); Surface.makeRasterN32Premul(max(1, (i.width * k).toInt()), max(1, (i.height * k).toInt())).use { s -> s.canvas.clear(0xFF1B1C1F.toInt()); s.canvas.drawImageRect(i, Rect.makeWH(i.width.toFloat(), i.height.toFloat()), Rect.makeWH(s.width.toFloat(), s.height.toFloat()), SamplingMode.MITCHELL, null, true); s.makeImageSnapshot().use { it.encodeToData(EncodedImageFormat.JPEG, 90)?.bytes } } } }.getOrNull()
