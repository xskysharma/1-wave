package app.bbmplay

import android.content.*
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.audio.*
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.bbmplay.audio.*
import app.bbmplay.data.*
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

/** Reads songs from the app's own cache, which fetches what is missing. */
@OptIn(UnstableApi::class)
private class SongSource(private val entry: (Uri) -> SongCache.Entry?) : BaseDataSource(true) {
    private var e: SongCache.Entry? = null; private var at = 0L; private var left = 0L; private var uri: Uri? = null
    override fun open(s: DataSpec): Long { transferInitializing(s); uri = s.uri; val x = entry(s.uri) ?: throw IOException("This song has gone"); x.hold(); e = x
        val size = try { x.size() } catch (_: InterruptedException) { x.drop(); e = null; throw InterruptedIOException() } catch (e: Exception) { x.drop(); e = null; throw e }
        if (s.position > size) { x.drop(); e = null; throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) }
        at = s.position; left = if (s.length != C.LENGTH_UNSET.toLong()) min(s.length, size - at) else size - at; transferStarted(s); return left }
    override fun read(b: ByteArray, off: Int, n: Int): Int { if (n == 0) return 0; if (left == 0L) return C.RESULT_END_OF_INPUT
        val k = try { e!!.read(at, b, off, min(n.toLong(), left).toInt()) } catch (_: InterruptedException) { throw InterruptedIOException() }
        if (k < 0) return C.RESULT_END_OF_INPUT; at += k; left -= k; bytesTransferred(k); return k }
    override fun getUri() = uri
    override fun close() { uri = null; e?.let { it.drop(); e = null; transferEnded() } }
}

/** Files of any kind, decoded by FFmpeg and read as one long WAV. */
@OptIn(UnstableApi::class)
private class AnySource(private val file: (String) -> Decoded) : BaseDataSource(false) {
    private var i: java.io.InputStream? = null; private var uri: Uri? = null
    override fun open(s: DataSpec): Long { transferInitializing(s); uri = s.uri; val d = file(Uri.decode(s.uri.encodedPath!!.trim('/'))); val n = try { d.length } catch (e: InterruptedException) { throw InterruptedIOException() }; if (s.position > n) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE); i = d.open(s.position); transferStarted(s); return n - s.position }
    override fun read(b: ByteArray, off: Int, n: Int): Int { if (n == 0) return 0; val k = i!!.read(b, off, n); if (k < 0) return C.RESULT_END_OF_INPUT; bytesTransferred(k); return k }
    override fun getUri() = uri
    override fun close() { uri = null; i?.let { it.close(); i = null; transferEnded() } }
    companion object { fun of(u: String): Uri = Uri.parse("any://x/" + Uri.encode(u)) }
}

/** The studio inside Media3's chain. Everything leaves in stereo. */
@OptIn(UnstableApi::class)
private class StudioProcessor(private val float: Boolean) : BaseAudioProcessor() {
    var dsp: Dsp? = null; private set
    @Volatile var sound = SoundSettings(); @Volatile var level = 1.0
    private var buf = FloatArray(0); private val rnd = java.util.Random()
    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT && f.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(f)
        if (f.channelCount > 2) return AudioProcessor.AudioFormat.NOT_SET
        return AudioProcessor.AudioFormat(f.sampleRate, 2, if (float) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT)
    }
    override fun onFlush() { if (inputAudioFormat.sampleRate > 0 && dsp?.rate != inputAudioFormat.sampleRate) dsp = Dsp(inputAudioFormat.sampleRate) else dsp?.clear(); set() }
    fun set() { dsp?.let { it.set(sound); it.level = level } }
    override fun queueInput(i: ByteBuffer) {
        val f = inputAudioFormat; val n = i.remaining() / f.bytesPerFrame; if (n == 0) return; if (buf.size != n * 2) buf = FloatArray(n * 2)
        for (k in 0 until n) { val l = if (f.encoding == C.ENCODING_PCM_FLOAT) i.float else i.short / 32768f; val r = if (f.channelCount == 1) l else if (f.encoding == C.ENCODING_PCM_FLOAT) i.float else i.short / 32768f; buf[2 * k] = l; buf[2 * k + 1] = r }
        dsp?.run(buf, n); app.bbmplay.audio.Meter.feed(buf, n, f.sampleRate); val o = replaceOutputBuffer(n * if (float) 8 else 4)
        if (float) for (x in buf) o.putFloat(x) else for (x in buf) { val v = x * 32768f; val r = Math.rint(v.toDouble()); o.putShort((if (abs(v - r) < 1e-4) r else Math.rint(v + rnd.nextDouble() - rnd.nextDouble())).toInt().coerceIn(-32768, 32767).toShort()) }
        o.flip()
    }
}

/** Plays with Android's decoders: gapless within one player, crossfades between two. */
@OptIn(UnstableApi::class)
class ExoEngine(private val c: Context, private val cache: SongCache, private val key: (Track) -> String, private val tv: Boolean, private val decoded: (String) -> Decoded = { throw IOException("This phone can't read this file") }) : Engine {
    override var listener: Engine.Listener? = null
    private val main = Handler(Looper.getMainLooper()); private val keys = ConcurrentHashMap<String, Pair<String, Stream>>(); private val levels = ConcurrentHashMap<String, Double>()
    private var sound = SoundSettings(); private var gain = 1f; private var duck = 1f
    private var now: Playable? = null; private var after: Playable? = null; private var want = false
    private var fadeFrom = 0L; private var fadeMs = 0L; /** Deadline (elapsedRealtime) while waiting for the spare deck to be ready; 0 when not waiting. */ private var fadeWaitUntil = 0L; /** Where the song stood when it failed. */ private var broke = 0L

    /** Files that Android turned out not to read by itself. */
    private val odd = java.util.Collections.synchronizedSet(HashSet<String>())
    /** Hands a file that Android can't read to FFmpeg, once. */
    private fun otherwise(p: Playable): Boolean { if (!p.stream.local || p.stream.url.startsWith("any:") || Formats.ending(p.stream.url) in Formats.foreign || !odd.add(p.stream.url)) return false; val at = positionMs; val on = want; val n = after; load(p, at, on); n?.let { next(it) }; return true }
    private fun uri(p: Playable): Uri = if (p.stream.local) (if (p.stream.url.startsWith("any:")) Uri.parse(p.stream.url) else if (p.stream.url in odd || Formats.ending(p.stream.url) in Formats.foreign) AnySource.of(p.stream.url) else if (p.stream.url.startsWith("content:") || p.stream.url.startsWith("file:")) Uri.parse(p.stream.url) else Uri.fromFile(java.io.File(p.stream.url)))
        else if (p.stream.hls || p.track.live) Uri.parse(p.stream.url) else { val k = key(p.track); val id = Integer.toHexString(k.hashCode()) + p.stream.url.hashCode().toString(16); if (keys.size > 60) keys.clear(); keys[id] = k to p.stream; Uri.parse("song://x/$id") }
    private val sources = DefaultMediaSourceFactory(DataSource.Factory { val base = DefaultDataSource(c, OkHttpDataSource.Factory(Net.media).setUserAgent(Net.APP).createDataSource())
        val any = AnySource(decoded); val songs = SongSource { u -> keys[u.lastPathSegment]?.let { (k, s) -> cache.get(k, s.url, s.headers) } }
        object : DataSource by base { private var use: DataSource = base; override fun open(s: DataSpec): Long { use = when (s.uri.scheme) { "song" -> songs; "any" -> any; else -> base }; return use.open(s) }; override fun read(b: ByteArray, o: Int, n: Int) = use.read(b, o, n); override fun getUri() = use.uri; override fun close() = use.close(); override fun getResponseHeaders() = use.responseHeaders } })

    private val am = c.getSystemService(AudioManager::class.java)
    private var deck = Deck(false); private var other: Deck? = null

    private val exact = ExactOutput(c); private var stale = false
    /** Past the phone's mixer only one song can play at a time: none fade into each other there. */
    private val fade get() = if (deck.pure && exact.to != null) 0 else sound.crossfade

    private inner class Deck(val pure: Boolean) : androidx.media3.common.Player.Listener {
        val studio = StudioProcessor(!tv); private val sonic = SonicAudioProcessor(); private val quiet = SilenceSkippingAudioProcessor(800_000L, 0.2f, 1_200_000L, 5, 250.toShort()); var mine: Playable? = null; var next: Playable? = null; var ended = false
        private val sink = DefaultAudioSink.Builder(c).apply { if (pure) setEnableFloatOutput(true).setAudioProcessors(emptyArray()).setAudioTrackProvider(exact) else setAudioProcessorChain(object : androidx.media3.common.audio.AudioProcessorChain {
            override fun getAudioProcessors() = arrayOf<AudioProcessor>(quiet, sonic, studio)
            override fun applyPlaybackParameters(p: PlaybackParameters): PlaybackParameters { sonic.setSpeed(p.speed); sonic.setPitch(p.pitch); return p }
            override fun applySkipSilenceEnabled(on: Boolean): Boolean { quiet.setEnabled(on); return on }
            override fun getMediaDuration(ms: Long) = if (sonic.isActive) sonic.getMediaDuration(ms) else ms
            override fun getSkippedOutputFrameCount() = quiet.skippedFrames }) }.build()
            // The session is settled here. ExoPlayer's own comes late, and would restart the output in the middle of a song.
            .apply { setAudioSessionId(am.generateAudioSessionId()) }
        val exo: ExoPlayer = ExoPlayer.Builder(c, object : DefaultRenderersFactory(c) {
            override fun buildAudioSink(x: Context, float: Boolean, params: Boolean): AudioSink = sink
            override fun buildAudioRenderers(x: Context, mode: Int, sel: MediaCodecSelector, fallback: Boolean, s: AudioSink, h: Handler, l: AudioRendererEventListener, out: ArrayList<Renderer>) {
                out += object : MediaCodecAudioRenderer(x, codecAdapterFactory, sel, true, h, l, s) {
                    // From here on the samples belong to the next song: its loudness, its measuring.
                    override fun handleMessage(what: Int, x: Any?) { if (what != Renderer.MSG_SET_AUDIO_SESSION_ID) super.handleMessage(what, x) }
                    override fun onProcessedStreamChange() { super.onProcessedStreamChange(); measure(mine); next?.let { studio.level = level(it.track); studio.set(); studio.dsp?.loudness?.clear() } }
                }
            }
        }.setEnableDecoderFallback(true), sources).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(30_000, 90_000, 250, 1200).build()).build()
        fun measure(p: Playable?) { val l = studio.dsp?.loudness ?: return; if (p != null && l.seconds > 45) l.value()?.let { v -> main.post { levels.putIfAbsent(p.track.id, v); listener?.measured(p.track, v) } } }
        init { exo.addListener(this); exo.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false); exo.setWakeMode(C.WAKE_MODE_NETWORK); shape() }
        fun shape() { if (!pure) { studio.sound = sound; studio.set(); exo.playbackParameters = if (mine?.track?.live == true) PlaybackParameters.DEFAULT else PlaybackParameters(sound.speed, sound.pitch); exo.skipSilenceEnabled = sound.skipSilence } }
        fun load(p: Playable, ms: Long, play: Boolean) { mine = p; next = null; ended = false; studio.level = level(p.track); shape(); exo.setMediaItem(item(p), if (p.track.live) C.TIME_UNSET else ms); exo.prepare(); exo.playWhenReady = play }
        fun follow(p: Playable?) { next = p; if (exo.mediaItemCount > exo.currentMediaItemIndex + 1) exo.removeMediaItems(exo.currentMediaItemIndex + 1, exo.mediaItemCount); if (p != null) exo.addMediaItem(item(p)) }
        override fun onMediaItemTransition(m: MediaItem?, why: Int) { if (this === deck && why == androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && next != null) { mine = next; now = next; next = null; after = null; if (exo.currentMediaItemIndex > 0) exo.removeMediaItems(0, exo.currentMediaItemIndex); listener?.advanced() } }
        override fun onPlaybackStateChanged(s: Int) { if (this !== deck) return; if (s == androidx.media3.common.Player.STATE_ENDED && !ended) { ended = true; measure(mine)
            // Keep the current song selected if a network source closes part-way through.
            val active = now ?: return
            val expected = active.track.expectedEnd(durationMs)
            if (active.track.interrupted(positionMs, expected)) {
                broke = positionMs
                now = null
                listener?.failed(active.track, "The stream ended early. Press play to reconnect.")
                return
            }
            finishFade()
            val spare = other
            if (after != null && spare != null && spare.mine === after &&
                spare.exo.playbackState != androidx.media3.common.Player.STATE_IDLE &&
                spare.exo.playbackState != androidx.media3.common.Player.STATE_ENDED) {
                if (spare.exo.playbackState == androidx.media3.common.Player.STATE_READY) { swap(0); tick(); return }
                // Spare deck still buffering: wait for it (bounded, handled by
                // tick) instead of cutting in with swap(0) or ending the queue.
                if (fadeWaitUntil == 0L) fadeWaitUntil = android.os.SystemClock.elapsedRealtime() + 2000
                if (android.os.SystemClock.elapsedRealtime() < fadeWaitUntil) { main.postDelayed(beat, 25); return }
                fadeWaitUntil = 0L
            }
             want = false; unfocus(); listener?.ended() } else listener?.changed() }
        override fun onTracksChanged(t: Tracks) { if (this === deck && !t.isEmpty && !t.isTypeSupported(C.TRACK_TYPE_AUDIO)) now?.let(::otherwise) }
        override fun onIsPlayingChanged(on: Boolean) { if (this === deck) listener?.changed() }
        override fun onPlayerError(e: PlaybackException) { if (this !== deck) return; val t = now?.track ?: return; if (now?.let(::otherwise) == true) return; val net = generateSequence<Throwable>(e) { it.cause }.firstNotNullOfOrNull { (it as? HttpError)?.code }; broke = positionMs; now = null; listener?.failed(t, when { net != null -> "YouTube stopped sending this song"; e.errorCode in 2000..2999 -> "The connection broke off"; else -> "This phone can't read this sound" }) }
        fun close() { exo.removeListener(this); exo.release() }
    }
    private fun item(p: Playable) = MediaItem.Builder().setUri(uri(p)).setMediaId(p.track.id).apply { if (p.stream.hls) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
    private fun level(t: Track): Double = if (!sound.on || !sound.even || sound.pure && t.lossless) 1.0 else levels[t.id]?.let { 10.0.pow((-14.0 - it).coerceIn(-14.0, 5.0) / 20) } ?: 1.0

    override val playing get() = want && now != null
    override val waiting get() = want && deck.exo.playbackState == androidx.media3.common.Player.STATE_BUFFERING
    override val positionMs get() = if (now == null) broke else deck.exo.currentPosition.coerceAtLeast(0)
    override val durationMs get() = deck.exo.duration.takeIf { it != C.TIME_UNSET && now?.track?.live != true } ?: 0
    override val bufferedMs get() = deck.exo.bufferedPosition
    override val format: String? get() { val f = deck.exo.audioFormat ?: return null; val kind = f.sampleMimeType.orEmpty().substringAfter('/').removePrefix("x-").let { when { "mp4a" in it -> "AAC"; it == "mpeg" -> "MP3"; else -> it.uppercase() } }
        val out = if (deck.pure) exact.to?.let { "exact to $it" } ?: "untouched" else if (sound.flat) "flat" else "studio on"; return listOfNotNull(kind, "${f.sampleRate / 1000.0} kHz".replace(".0 ", " "), now?.track?.quality?.let { Regex("\\d+-bit").find(it)?.value }, out).joinToString(" • ") }

    override fun load(p: Playable?, startMs: Long, play: Boolean) { ensureAlive()
        val same = p != null && deck.next?.let { it.track.id == p.track.id && it.stream == p.stream } == true
        other?.exo?.let { it.stop(); it.volume = 0f }; fadeMs = 0; fadeWaitUntil = 0L; after = null; now = p; broke = 0; deck.measure(deck.mine)
        if (p == null) { want = false; deck.exo.stop(); deck.exo.clearMediaItems(); deck.mine = null; unfocus(); listener?.changed(); return }
        val pure = sound.pure && p.track.lossless
        // The next song has been waiting in this player: chosen by hand, it starts at once.
        if (same && startMs == 0L && deck.pure == pure && deck.exo.currentMediaItemIndex + 1 < deck.exo.mediaItemCount) { want = play && focus(); volume(); deck.mine = p; deck.next = null; deck.ended = false; deck.studio.level = level(p.track); deck.shape(); deck.exo.seekToNextMediaItem(); deck.exo.removeMediaItems(0, deck.exo.currentMediaItemIndex); if (deck.exo.playbackState == androidx.media3.common.Player.STATE_IDLE) deck.exo.prepare(); deck.exo.playWhenReady = want; tick(); listener?.changed(); return }
        if (deck.pure != pure || stale) { stale = false; deck.close(); deck = Deck(pure) }
        want = play && focus(); volume(); deck.load(p, startMs, want); tick(); listener?.changed()
    }
    override fun next(p: Playable?) { ensureAlive()
        // Its first pieces come in while this one still plays.
        if (p != null && !p.stream.local && !p.stream.hls && !p.track.live) cache.get(key(p.track), p.stream.url, p.stream.headers)
        after = p
        // During A -> B the spare deck still belongs to A. Keep only the latest
        // queue choice until A has been retired, even if C is already cached.
        if (fadeMs == 0L) stageNext()
    }
    private fun stageNext() {
        val p = after
        val pure = p != null && sound.pure && p.track.lossless
        // Songs that fade into each other need the second player, all others follow without a gap in the first.
        if (p != null && pure != deck.pure && exact.to != null) { deck.follow(null); after = null; return } // it opens when this one has ended: the DAC takes one sound at a time
        if (p != null && (fade > 0 && now?.track?.live != true || pure != deck.pure)) { deck.follow(null); val o = other?.takeIf { it.pure == pure } ?: run { other?.close(); Deck(pure).also { other = it } }; o.exo.volume = 0f; o.load(p, 0, false) }
        // Gapless within the one player is not only for files on the device: a
        // remote stream is queued the same way (its song:// address is backed by
        // the cache, HLS/live excluded). The two-deck path above still owns
        // crossfades and the exact-DAC pure-mode switch.
        else deck.follow(if (p != null && now?.track?.live != true && !p.track.live) p else null)
    }
    private fun finishFade() {
        if (fadeMs == 0L) return
        fadeMs = 0
        volume()
        other?.let { old ->
            old.measure(old.mine)
            old.mine = null
            old.next = null
            old.exo.playWhenReady = false
            old.exo.stop()
            old.exo.clearMediaItems()
        }
        if (after != null) stageNext()
    }
    private fun swap(ms: Long) { val a = after ?: return; val o = other ?: return; fadeWaitUntil = 0L; val old = deck; deck = o; other = old; now = a; after = null; fadeMs = ms; fadeFrom = android.os.SystemClock.elapsedRealtime(); if (ms > 0) deck.exo.volume = 0f else volume(); deck.exo.playWhenReady = want; listener?.advanced() }
    private val beat = Runnable { tick() }
    private fun tick() {
        main.removeCallbacks(beat); if (!want) return
        val a = after; val o = other; val left = (now?.track?.expectedEnd(durationMs) ?: durationMs) - positionMs; val f = fade * 1000L
        if (fadeMs > 0 && o != null) { val x = ((android.os.SystemClock.elapsedRealtime() - fadeFrom).toFloat() / fadeMs).coerceIn(0f, 1f); deck.exo.volume = gain * duck * sin(x * PI.toFloat() / 2); o.exo.volume = gain * duck * cos(x * PI.toFloat() / 2); if (x >= 1f) finishFade() }
        else if (a != null && o != null && o.mine === a && fadeWaitUntil > 0L) {
            // The song has ended (or its fade window passed) while the spare deck
            // was still buffering: swap as soon as it is ready, with a short
            // fade-in, rather than an abrupt swap(0). Bounded by fadeWaitUntil.
            if (o.exo.playbackState == androidx.media3.common.Player.STATE_READY) { fadeWaitUntil = 0L; swap(200) }
            else if (android.os.SystemClock.elapsedRealtime() >= fadeWaitUntil) { fadeWaitUntil = 0L; want = false; unfocus(); listener?.ended() }
        }
        else if (a != null && o != null && o.mine === a && durationMs > 0) { val span = if (durationMs > f * 3) f else 0L
            if (want && deck.exo.isPlaying && left in 0L..max(span, 60)) {
                if (o.exo.playbackState == androidx.media3.common.Player.STATE_READY) swap(max(span, 40))
                else if (fadeWaitUntil == 0L) fadeWaitUntil = android.os.SystemClock.elapsedRealtime() + 2000
            } }
        main.postDelayed(beat, if (fadeMs > 0 || fadeWaitUntil > 0L || left < f + 1500) 25 else 300)
    }
    override fun play() { ensureAlive(); if (now == null) return; if (!focus()) return; want = true; if (deck.exo.playbackState == androidx.media3.common.Player.STATE_IDLE) deck.exo.prepare(); deck.exo.playWhenReady = true; if (fadeMs > 0) other?.exo?.playWhenReady = true; tick(); listener?.changed() }
    override fun pause() { ensureAlive(); want = false; paused = false; hold(); listener?.changed() }
    private fun hold() { deck.exo.playWhenReady = false; finishFade() }
    override fun seek(ms: Long) { ensureAlive(); deck.exo.seekTo(ms); finishFade(); tick() }
    private fun volume() { ensureAlive(); if (fadeMs == 0L) deck.exo.volume = gain * duck }
    override fun volume(v: Float) { gain = v.coerceIn(0f, 1f).let { it * it }; volume() }
    override fun sound(s: SoundSettings) { ensureAlive(); val old = sound; sound = s; exact.on = s.exact; if (old.exact != s.exact && deck.pure && s.pure) reopen(); now?.let { deck.studio.level = level(it.track) }; deck.shape(); other?.shape()
        val p = now ?: return; if ((s.pure && p.track.lossless) != deck.pure) { val at = positionMs; val on = want; val n = after; load(p, at, on); n?.let { next(it) } } else if (old.crossfade > 0 != s.crossfade > 0) after?.let { next(it) } }
    override fun level(track: Track, lufs: Double?) { if (lufs != null) levels[track.id] = lufs }
    /** The same song at the same place, on an output chosen anew. */
    private fun reopen() { val p = now ?: return; if (!deck.pure) return; val at = positionMs; val on = want; val n = after; stale = true; load(p, at, on); n?.let { next(it) } }
    private val plugged = object : android.media.AudioDeviceCallback() { override fun onAudioDevicesAdded(d: Array<out android.media.AudioDeviceInfo>) { if (sound.exact && deck.pure && exact.to == null && d.any { x -> ExactOutput.usb(am).any { it.id == x.id } }) reopen() } }
    init { if (android.os.Build.VERSION.SDK_INT >= 34) am.registerAudioDeviceCallback(plugged, main) }
    /** The engine was released (the service went away) but the process — and
     * the Player holding this engine — lives on: the next use builds fresh
     * players instead of throwing on released ones. Releasing is therefore
     * not terminal; it only frees the players and the receivers until then. */
    private var released = false
    private fun ensureAlive() {
        if (!released) return
        released = false; deck = Deck(false); other = null; now = null; after = null; want = false; fadeMs = 0; fadeWaitUntil = 0L; broke = 0L
        if (android.os.Build.VERSION.SDK_INT >= 34) am.registerAudioDeviceCallback(plugged, main)
        androidx.core.content.ContextCompat.registerReceiver(c, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun release() { if (released) return; released = true; runCatching { c.unregisterReceiver(unplugged) }; if (android.os.Build.VERSION.SDK_INT >= 34) am.unregisterAudioDeviceCallback(plugged); main.removeCallbacks(beat); deck.close(); other?.close(); now = null; after = null; want = false; fadeMs = 0; fadeWaitUntil = 0L; unfocus() }

    // ---- calls, navigation and other apps
    private var paused = false; private var has = false
    private val ask = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()).setOnAudioFocusChangeListener({ x -> when (x) {
        AudioManager.AUDIOFOCUS_GAIN -> { has = true; duck = 1f; volume(); if (paused) { paused = false; play() } }
        AudioManager.AUDIOFOCUS_LOSS -> { has = false; if (want) pause() }
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (want) { want = false; hold(); paused = true; listener?.changed() } else has = false // a call while the song is still on its way: it has to ask again before it sounds
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { duck = 0.3f; volume() } } }, main).build()
    private fun focus(): Boolean { if (has) return true; has = am.requestAudioFocus(ask) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED; return has }
    private fun unfocus() { if (has) { am.abandonAudioFocusRequest(ask); has = false } }
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (want) pause() } }
    init { androidx.core.content.ContextCompat.registerReceiver(c, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
}
