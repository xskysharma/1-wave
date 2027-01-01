package app.bbmplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

/** Asking for a song aloud: from the tap on the ring to the songs that sound like it. The microphone is open only in [Step.Hear], and only after a tap. */
@Stable internal class Talk(private val app: Bbm, private val voice: Voice, private val scope: CoroutineScope) {
    enum class Step { Rest, Offer, Fetch, Hear, Look, Miss }
    var step by mutableStateOf(Step.Rest); private set
    var draft by mutableStateOf(""); private set
    var loud by mutableFloatStateOf(0f); private set
    var part by mutableFloatStateOf(0f); private set
    var why by mutableStateOf(""); private set
    /** What was understood, and the songs that sound like it. */
    var heard by mutableStateOf(""); private set
    var found by mutableStateOf<List<Track>>(emptyList()); private set
    val size get() = tr("{0} MB", (voice.size + (1L shl 19)) shr 20)
    val on get() = step != Step.Rest
    private var job: Job? = null; private var paused = false

    fun tap() { when (step) { Step.Hear -> voice.enough(); Step.Fetch, Step.Look -> {}; Step.Offer -> stop(); else -> if (voice.ready) hear() else { heard = ""; found = emptyList(); step = Step.Offer } } }
    fun get() { step = Step.Fetch; part = 0f; job = scope.launch { try { voice.fetch { part = it }; hear() } catch (e: CancellationException) { throw e } catch (_: Exception) { miss(tr("The voice pack didn't arrive. Check your connection and try again.")) } } }
    private fun miss(s: String) { why = s; step = Step.Miss }
    private fun hear() { job?.cancel(); draft = ""; heard = ""; found = emptyList(); loud = 0f; step = Step.Hear
        // The song that plays would be heard as well.
        if (app.player.state.value.playing) { paused = true; app.player.pause() }
        job = scope.launch { try { val said = try { voice.hear({ draft = it }, { loud = it }) } finally { back() }
            if (said.isEmpty()) { miss(tr("I didn't hear a name. Tap the ring and try again.")); return@launch }
            step = Step.Look; val d = app.library.data.value
            val songs = SoundsLike.find(said, d.recent + d.liked + d.downloads.values.map { it.track } + d.playlists.flatMap { it.tracks } + app.own.orEmpty())
            found = songs; heard = SoundsLike.clean(said.first()); step = Step.Rest
        } catch (e: CancellationException) { throw e } catch (_: Voice.Deaf) { miss(tr("I can't hear a microphone. Check that one is connected, and allowed in your system's settings.")) } catch (_: Exception) { miss(tr("The voice search stopped. Tap the ring to try again.")) } } }
    private fun back() { loud = 0f; if (paused) { paused = false; app.player.resume() } }
    fun stop() { voice.enough(); job?.cancel(); job = null; back(); step = Step.Rest }
    fun leave() { stop(); voice.rest() }
}

/** Null where the app can't listen by itself. */
@Composable internal fun rememberTalk(app: Bbm): Talk? { val v = app.platform.voice ?: return null; val sc = rememberCoroutineScope(); val t = remember(v) { Talk(app, v, sc) }; DisposableEffect(t) { onDispose { t.leave() } }; return t }

/** Lets the ring follow the voice, and lets it rest again afterwards. */
@Composable internal fun Follow(t: Talk, stir: Stir) { val still = LocalStill.current; val hears = t.step == Talk.Step.Hear
    LaunchedEffect(hears) { if (still) return@LaunchedEffect; if (hears) { val from = withFrameNanos { it }; var high = 0f; while (true) { val now = withFrameNanos { it }; high += (0.22f + 0.78f * t.loud - high) * 0.16f; stir.swell.snapTo(high); stir.turn.snapTo((now - from) / 2.6e9f) } } else if (stir.swell.value > 0f) stir.swell.animateTo(0f) } }

/** What stands under the field while one speaks. */
@Composable internal fun TalkPane(t: Talk, stir: Stir, modifier: Modifier = Modifier) { val p = paint; val s = t.step
    val (big, small) = when (s) { Talk.Step.Offer -> tr("Say it instead of typing it") to tr("A voice pack of {0} is needed once. It knows song names in English, Hindi and Punjabi, English best. What you say stays on this computer.", t.size)
        Talk.Step.Fetch -> tr("Getting the voice pack") to tr("{0} % of {1}", (t.part * 100).toInt(), t.size)
        Talk.Step.Look -> tr("Looking for it") to t.draft
        Talk.Step.Miss -> tr("Let's try that again") to t.why
        else -> t.draft.ifEmpty { tr("I'm listening") } to if (t.draft.isEmpty()) tr("Say a song, a singer, or both") else tr("Tap the ring when you are done") }
    Column(modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 26.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(104.dp).tap(CircleShape, label = when (s) { Talk.Step.Hear -> tr("Done speaking"); Talk.Step.Miss -> tr("Speak again"); else -> tr("Voice search") }) { t.tap() }, contentAlignment = Alignment.Center) { WaveRing(88.dp, stir = stir) }
        Spacer(Modifier.height(18.dp)); T(big, Type.head.copy(fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center), lines = 2)
        Spacer(Modifier.height(6.dp)); T(small, Type.small.copy(textAlign = TextAlign.Center), Modifier.widthIn(max = 430.dp), p.soft, 4)
        if (s == Talk.Step.Fetch) { Spacer(Modifier.height(16.dp)); Box(Modifier.width(260.dp).height(5.dp).clip(CircleShape).background(p.text.copy(0.14f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(t.part.coerceIn(0f, 1f)).background(p.fill, CircleShape)) } }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { when (s) {
            Talk.Step.Offer -> { Pill(tr("Get it, {0}", t.size), Icons.Rounded.Download, filled = true) { t.get() }; Pill(tr("Not now")) { t.stop() } }
            Talk.Step.Hear -> { Pill(tr("Done"), Icons.Rounded.Check, filled = true) { t.tap() }; Pill(tr("Cancel")) { t.stop() } }
            Talk.Step.Miss -> { Pill(tr("Speak again"), Icons.Rounded.Mic, filled = true) { t.tap() }; Pill(tr("Type instead")) { t.stop() } }
            else -> Pill(tr("Cancel")) { t.stop() } } } } }
