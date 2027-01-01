package app.bbmplay.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.bbmplay.Platform
import app.bbmplay.data.KeptCovers
import app.bbmplay.data.YtMusic
import coil3.*
import coil3.compose.asPainter
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.intercept.Interceptor
import coil3.key.Keyer
import coil3.map.Mapper
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.request.*
import coil3.size.Dimension
import okio.Path.Companion.toOkioPath
import java.io.File

/** Where covers are held. On the disk they stay after a restart, so that a page is there at once; in memory they have a fixed place that they never outgrow. [memory] in bytes, or a share that suits the device. */
fun pictures(p: Platform, memory: Long?, kept: KeptCovers? = null) = SingletonImageLoader.setSafe { c -> ImageLoader.Builder(c).components { add(Covers(p, kept)); add(OwnPicture.Map); add(OwnPicture.Key); add(OwnPicture.Open) }
    .memoryCache { MemoryCache.Builder().apply { if (memory != null) maxSizeBytes(memory) else if (p.weak) maxSizeBytes(24L shl 20) else maxSizePercent(c, 0.22) }.build() }
    .diskCache { DiskCache.Builder().directory(File(p.cache, "covers").toOkioPath()).maxSizeBytes((if (p.weak) 256L else 512L) shl 20).build() }.build() }
/** A picture that lies on this device. Coil reads the drive letter in "file:/C:/…" as part of the scheme and then finds nothing, so on Windows such addresses are opened here. */
private class OwnPicture(val file: File) {
    object Map : Mapper<String, OwnPicture> { override fun map(data: String, options: Options) = if (data.startsWith("file:")) runCatching { OwnPicture(File(java.net.URI(data))) }.getOrNull() else null }
    object Key : Keyer<OwnPicture> { override fun key(data: OwnPicture, options: Options) = data.file.toURI().toString() }
    object Open : Fetcher.Factory<OwnPicture> { override fun create(data: OwnPicture, options: Options, imageLoader: ImageLoader) = Fetcher { SourceFetchResult(ImageSource(data.file.toOkioPath(), options.fileSystem), null, DataSource.DISK) } }
}
/** Every cover comes in the size it is really shown at, on a watch-sized window as on an 8K screen, and the best one there is of it. What cannot be reached is replaced by the next best, and without a network by any copy that lies on the disk. */
class Covers(private val p: Platform, private val kept: KeptCovers? = null) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult { val url = chain.request.data as? String ?: return chain.proceed(); if (!url.startsWith("http")) return chain.proceed()
        val px = listOf(chain.size.width, chain.size.height).maxOf { (it as? Dimension.Pixels)?.px ?: 0 }; val step = if (px == 0) 1200 else step(px); val preferred = YtMusic.ways(url, step)
        // Some cover servers reject large sizes. Try a normal album cover before
        // falling back to a cached thumbnail. Do not upscale thumbnails on the wire.
        val ways = if (step > 544 && preferred.size == 1) (preferred + YtMusic.ways(url, 544)).distinct() else preferred
        var last: ImageResult? = null
        suspend fun ask(at: String, web: Boolean) = chain.withRequest(chain.request.newBuilder().data(at).apply { if (!web) networkCachePolicy(CachePolicy.DISABLED); if (YtMusic.square(at)) p.soft(this) }.build()).proceed()
        // The cover of a downloaded song is on this device: small places never wait for the network, large ones only take it when nothing better comes.
        val own = kept?.of(url)
        suspend fun mine(): ImageResult? { val f = own ?: return null; val at = f.toURI().toString(); val clip = "i.ytimg.com" in url
            val r = chain.withRequest(chain.request.newBuilder().data(at).apply { if (clip) p.soft(this) }.build()).proceed(); if (r !is SuccessResult) return null; if (clip) bars(r, url); held[name(url)] = at; return r }
        if (own != null && step <= KeptCovers.SIZE) mine()?.let { return it }
        for (w in ways) { val until = gone[w]; if (until != null) { if (System.nanoTime() - until < 0L) continue; gone.remove(w, until) }; val r = ask(w, true); if (r is SuccessResult) { if (YtMusic.square(w)) bars(r, url); held[name(url)] = w; return r }; last = r; when (((r as? ErrorResult)?.throwable as? HttpException)?.response?.code) {
                400, 404, 410 -> gone[w] = System.nanoTime() + 600_000_000_000L
                else -> { // The same picture stands on a second server. When that is silent too, it is the line, and nobody waits for both again for a while.
                    val m = YtMusic.mirror(w); if (m != null && System.nanoTime() - dark > 0L) { val x = ask(m, true); if (x is SuccessResult) { if (YtMusic.square(w)) bars(x, url); held[name(url)] = m; return x }; dark = System.nanoTime() + 30_000_000_000L }
                    break }
            } }
        val seen = mutableSetOf<String>()
        for (s in Steps.reversed()) for (w in YtMusic.ways(url, s)) {
            if (!seen.add(w)) continue
            val r = ask(w, false)
            if (r is SuccessResult) { held[name(url)] = w; return r }
        }
        return (if (step > KeptCovers.SIZE) mine() else null) ?: last ?: chain.proceed() }
    private fun bars(r: SuccessResult, url: String) { val k = name(url); if (barred.containsKey(k)) return; barred[k] = runCatching { val b = ImageBitmap(24, 36); CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(24f, 36f)) { with(r.image.asPainter(r.request.context)) { draw(size) } }; val m = b.toPixelMap()
        fun row(y: Int) = (0 until 24).maxOf { m[it, y].luminance() }
        listOf(0, 1, 2, 33, 34, 35).all { row(it) < 0.012f } && (6..29).any { row(it) > 0.03f } }.getOrDefault(false) }
    companion object { @Volatile private var dark = System.nanoTime(); private val Steps = listOf(120, 180, 240, 360, 544, 720, 900, 1200, 1600, 2160, 2880)
        fun step(px: Int) = Steps.firstOrNull { it * 1.02f >= px } ?: Steps.last()
        /** What the server has not got. */ private val gone = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private val held = java.util.concurrent.ConcurrentHashMap<String, String>(); private val barred = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        /** One name for a picture in all its sizes. */ private fun name(url: String) = KeptCovers.name(url)
        /** The copy that is already in memory: it stands there until the one that fits has come. */ fun held(url: String?) = url?.let { held[name(it)] }
        fun barred(url: String?) = url != null && barred[name(url)] == true } }
/** Covers that nobody looks at leave the memory. */
fun forgetPictures(c: PlatformContext) { SingletonImageLoader.get(c).memoryCache?.clear() }
