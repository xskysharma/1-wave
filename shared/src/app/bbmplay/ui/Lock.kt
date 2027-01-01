package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.bbmplay.audio.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.*
import java.time.*
import java.time.format.*

/** The player over the locked screen: the cover as sharp as it comes, melting into its own colours, a clock of glass, and the few things one does without looking.
 *  Nothing here leads into the app or its library; a push upwards asks for the lock. */
@Composable fun LockView(app: Bbm, day: Boolean = true, unlock: () -> Unit) = CompositionLocalProvider(LocalApp provides app) { val q by app.player.queue.collectAsState(); val s by app.player.state.collectAsState(); val t = q.current; val tones = rememberTones(t?.art); val sc = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) { val side = maxWidth > maxHeight
        BbmTheme(app, Form.Phone, false, tones, large = fit(minOf(maxWidth, maxHeight).value)) { OnStage { val up = remember { Animatable(0f) }; val still = LocalStill.current || app.platform.weak || !app.library.data.collectAsState().value.settings.motion; val breath = if (still || !s.playing) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "breath").animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
            Fluid(tones); AnimatedContent(t?.art, transitionSpec = { fadeIn(tween(700)) togetherWith fadeOut(tween(700)) }, label = "wall") { art -> Wall(art, side) { breath.value } }
            // A little night above for the clock and below for the hand.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(0.42f), 0.24f to Color.Black.copy(0.10f), 0.55f to Color.Transparent, 1f to Color.Black.copy(0.62f))))
            Box(Modifier.fillMaxSize().pointerInput(Unit) { var y = 0f; detectVerticalDragGestures({ y = 0f }, { if (y < -90.dp.toPx()) unlock(); sc.launch { up.animateTo(0f, Springs.settle) } }, { sc.launch { up.animateTo(0f, Springs.settle) } }) { c, d -> c.consume(); y += d; sc.launch { up.snapTo((y * 0.55f).coerceAtMost(0f)) } } }.sweep { w -> if (w > 0) app.player.next() else app.player.previous(); true }.graphicsLayer { translationY = up.value; alpha = (1f + up.value / (size.height * 0.45f)).coerceIn(0.2f, 1f) }.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 22.dp)) {
                if (side) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.weight(1f)); Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Clock(day, 60); Spacer(Modifier.height(10.dp)); if (t != null) Deck(t, Modifier) } }
                else { Clock(day, 104, Modifier.align(Alignment.TopCenter).padding(top = 40.dp)); Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (t != null) Deck(t, Modifier); Spacer(Modifier.height(20.dp)); T(tr("Swipe up to unlock"), Type.small.copy(fontWeight = FontWeight.Medium), Modifier.tap(CircleShape, onClick = unlock).padding(horizontal = 16.dp, vertical = 6.dp), Color.White.copy(0.78f)) } } }
        } } } }

/** The picture from edge to edge at its full sharpness, and beyond its edges a soft copy of itself that fills the screen. */
@Composable private fun Wall(art: String?, side: Boolean, breath: () -> Float) { val app = LocalApp.current; if (art == null) return
    Box(Modifier.fillMaxSize()) { val soften = app.platform.blurs && !app.platform.weak
        Art(art, Modifier.fillMaxSize().graphicsLayer {
            scaleX = 1.16f; scaleY = 1.16f
            alpha = if (soften) 0.85f else 0.36f
        }.then(if (soften) Modifier.blur(50.dp) else Modifier), RectangleShape, if (soften) 360 else 720, soft = true)
        BoxWithConstraints(Modifier.fillMaxSize()) { val big = if (side) maxHeight else maxWidth; val m = if (side) Modifier.align(Alignment.CenterStart).fillMaxHeight().width(big) else Modifier.align(BiasAlignment(0f, -0.16f)).fillMaxWidth().height(big)
            Box(m.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; val z = 1f + 0.045f * breath(); scaleX = z; scaleY = z }.drawWithContent { drawContent(); drawRect(if (side) Brush.horizontalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent) else Brush.verticalGradient(0f to Color.Transparent, 0.16f to Color.Black, 0.80f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }) { Art(art, Modifier.fillMaxSize(), RectangleShape, if (app.platform.weak) 1080 else 2160) } } } }

@Composable private fun Clock(day: Boolean, size: Int, modifier: Modifier = Modifier) { var now by remember { mutableStateOf(LocalDateTime.now()) }; if (!LocalStill.current) LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(60_000L - System.currentTimeMillis() % 60_000L + 20) } }
    Column(modifier.semantics(true) { }, horizontalAlignment = Alignment.CenterHorizontally) { T(now.format(DateTimeFormatter.ofPattern(if (Words.speech == Speech.Chinese || Words.speech == Speech.Japanese) "M月d日 EEEE" else "EEEE, d MMMM", Words.locale)), Type.item.copy(fontSize = 18.sp), color = Color.White.copy(0.92f)); val st = Type.hero.copy(fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = FontWeight.Bold, letterSpacing = (-4).sp, fontFeatureSettings = "tnum", textAlign = TextAlign.Center)
        androidx.compose.foundation.text.BasicText(now.format(DateTimeFormatter.ofPattern(if (day) "HH:mm" else "h:mm")), style = LocalTextStyle.current.merge(st.copy(brush = Brush.verticalGradient(listOf(Color.White, Color.White.copy(0.66f))), shadow = Shadow(Color.Black.copy(0.28f), Offset(0f, 6f), 26f))), maxLines = 1) } }

/** Title, line and keys on one pane of clear glass. */
@Composable private fun Deck(t: Track, modifier: Modifier) { val app = LocalApp.current; val sh = RoundedCornerShape(34.dp)
    Column(modifier.widthIn(max = 520.dp).fillMaxWidth().clip(sh).background(Brush.verticalGradient(listOf(Color.White.copy(0.20f), Color.White.copy(0.10f)))).background(Color.Black.copy(0.34f)).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(0.55f), Color.White.copy(0.08f), Color.White.copy(0.22f))), sh).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(t.title, Type.head.copy(fontSize = 21.sp), Modifier.basicMarquee(iterations = if (LocalStill.current) 0 else 2)); Spacer(Modifier.height(2.dp)); T(t.artist, Type.item, color = Color.White.copy(0.86f)) }; Spacer(Modifier.width(10.dp)); if (!t.live) Heart(t, 46.dp) }
        Spacer(Modifier.height(8.dp)); WaveBar(tall = 38.dp); Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { SoftB(Icons.Rounded.SkipPrevious, tr("Previous"), 58.dp) { app.player.previous() }; GlowPlay(72.dp); SoftB(Icons.Rounded.SkipNext, tr("Next"), 58.dp) { app.player.next() } } } }
