package app.bbmplay

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.bbmplay.audio.Lips
import app.bbmplay.ui.LocalApp
import app.bbmplay.ui.LocalAwake
import kotlinx.coroutines.delay
import kotlin.math.abs

/** The video of a song in a player of its own, silent and always a follower: it hurries or waits a little until it is in step with the song, and nobody sees that. */
@OptIn(UnstableApi::class)
@Composable internal fun FilmScreen(show: Cinema.Show, modifier: Modifier, ready: () -> Unit) { val app = LocalApp.current; val c = LocalContext.current; val told by rememberUpdatedState(ready); if (!LocalAwake.current) return
    val exo = remember(show) { ExoPlayer.Builder(c).setRenderersFactory(DefaultRenderersFactory(c).setEnableDecoderFallback(true)).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 12_000, 250, 500).build()).build().apply {
        trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build(); setSeekParameters(SeekParameters.EXACT); volume = 0f
        val item = MediaItem.fromUri(if (show.film.local) show.film.url else "film://x/video"); val from = DataSource.Factory { if (show.film.local) androidx.media3.datasource.DefaultDataSource(c, false) else SongSource { show.entry } }
        setMediaSource(ProgressiveMediaSource.Factory(from).createMediaSource(item), show.place().coerceAtLeast(0)) } }
    val seen = remember(show) { mutableStateOf(false) }
    DisposableEffect(exo) { val l = object : Player.Listener { override fun onRenderedFirstFrame() { seen.value = true; told() }; override fun onPlayerError(e: PlaybackException) = show.failed() }; exo.addListener(l); exo.prepare(); onDispose { exo.removeListener(l); exo.release() } }
    LaunchedEffect(exo) { var jumped = 0L; var lead = 350L
        while (true) { val s = app.player.state.value; val on = s.playing && !s.waiting; val want = show.place(); val speed = app.library.data.value.sound.speed
            val end = exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE; val off = want - exo.currentPosition; val now = android.os.SystemClock.elapsedRealtime()
            // Before its beginning and after its end the video stands still.
            val runs = on && want >= 0 && want < end - 100
            if (want in 0 until end) { val pace = Lips.pace(off, speed)
                if (!on) { if (abs(off) > 60 && now - jumped > 400) { exo.seekTo(want); jumped = now } }
                else if (pace == null) { if (now - jumped > 1500) { /* The jump itself takes time: it aims a little further. */ if (now - jumped < 5000) lead = (lead * 3 / 2).coerceAtMost(3000); exo.seekTo((want + (lead * speed).toLong()).coerceAtMost(end - 1)); jumped = now } }
                else if (abs(exo.playbackParameters.speed - pace) > 0.004f) exo.playbackParameters = PlaybackParameters(pace) }
            else if (want < 0 && exo.currentPosition > 60 && now - jumped > 400) { exo.seekTo(0); jumped = now }
            if (exo.playWhenReady != runs) exo.playWhenReady = runs
            delay(if (on) 120 else 250) } }
    AndroidView({ TextureView(it).apply { isOpaque = false; isFocusable = false } }, modifier, update = { exo.setVideoTextureView(it) }) }
