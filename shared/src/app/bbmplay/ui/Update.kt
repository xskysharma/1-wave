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

/** The app's mark with a ring that fills while the new version comes in. */
@Composable private fun Coming(size: Dp) { val u = LocalApp.current.updates; val p = paint; val pr = u.progress; if (pr != null) Ring(pr, size, p.accent, thick = 3.dp) { Logo(size * 0.62f) } else Box(Modifier.size(size), contentAlignment = Alignment.Center) { Logo(size * 0.92f); if (u.ready != null) Box(Modifier.align(Alignment.BottomEnd).size(size * 0.38f).clip(CircleShape).background(p.accent).border(1.5.dp, if (p.dark) Color(0xFF24252B) else Color.White, CircleShape), contentAlignment = Alignment.Center) { Tick(size * 0.24f, p.onAccent) } } }
private fun Updates.head() = found?.let { if (installing) tr("Installing {0}", it.version) else if (ready != null) tr("{0} is ready", it.version) else if (progress != null) tr("{0} is downloading", it.version) else tr("{0} is available", it.version) }.orEmpty()
private fun Updates.line() = note ?: if (installing) tr("Installing the verified update…") else if (ready != null) tr("Verified · Ready to install") else progress?.let { x -> listOfNotNull("${(x * 100).toInt()}% · ${Downloads.mb(got)}", if (speed > 0) "${Downloads.mb(speed)}/s" else null, left?.let { if (it < 60) "$it s" else tr("{0} min", it / 60 + 1) }).joinToString(" • ") } ?: found?.let { tr("{0} • keep your library", Downloads.mb(it.size)) }.orEmpty()

/** The one thing to do next, in the same place all the way: fetch, pause, install. */
@Composable internal fun NextStep(modifier: Modifier = Modifier, big: Boolean = false) { val u = LocalApp.current.updates
    if (u.installing) Box(modifier.height(if (big) 48.dp else 38.dp), contentAlignment = Alignment.Center) { LoadMark(22.dp, paint.accent) } else if (u.progress != null) Pill(tr("Pause"), Icons.Rounded.Pause, big = big, modifier = modifier) { u.stop() } else if (u.ready != null) Pill(tr("Install"), if (big) Icons.Rounded.Check else null, true, big, modifier) { u.install() } else Pill(if (u.got > 0) tr("Resume") else tr("Download"), if (big) Icons.Rounded.SystemUpdateAlt else null, true, big, modifier) { u.fetch() } }

/** A new version at the head of the settings. */
@Composable fun UpdateRow(modifier: Modifier = Modifier, slim: Boolean = false) { val u = LocalApp.current.updates; val p = paint; val menu = LocalMenu.current; val sh = RoundedCornerShape(24.dp)
    Column(modifier.fillMaxWidth().tap(sh, sink = 0.985f, label = "1-wave ${u.head()}") { menu(Menu.Update) }.pane(sh, 0.55f).padding(12.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Coming(if (slim) 44.dp else 50.dp); Spacer(Modifier.width(13.dp)); Column(Modifier.weight(1f)) { T(u.head(), Type.item.copy(fontSize = 15.5.sp)); T(u.line(), Type.small.copy(fontFeatureSettings = "tnum"), color = p.soft, lines = 2) }; if (!slim) { Spacer(Modifier.width(10.dp)); NextStep() } else Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 21.dp, p.faint) } } }

/** A new version floats over the page and stops nothing. A touch tells what is new, a push downwards puts it aside. */
@Composable fun BoxScope.UpdateCard(app: Bbm, foot: Dp, free: Boolean) { val u = app.updates; val p = paint; val menu = LocalMenu.current; val sc = rememberCoroutineScope(); val y = remember { Animatable(0f) }; val sh = RoundedCornerShape(30.dp); val wide = LocalWide.current; val on = u.card && u.found != null && free
    LaunchedEffect(on) { if (on) y.snapTo(0f) }
    AnimatedVisibility(on, Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start = 14.dp, end = if (wide) 22.dp else 14.dp, bottom = foot + 10.dp), enter = fadeIn(tween(160)) + slideInVertically(spring(0.74f, 300f)) { it } + scaleIn(spring(0.74f, 300f), 0.9f), exit = fadeOut(tween(160)) + slideOutVertically(tween(220)) { it / 2 }) {
        Column(Modifier.offset { IntOffset(0, y.value.roundToInt()) }.widthIn(max = 420.dp).fillMaxWidth().pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (y.value > 46.dp.toPx()) u.card = false else sc.launch { y.animateTo(0f, Springs.settle) } }, onDragCancel = { sc.launch { y.animateTo(0f, Springs.settle) } }) { c, d -> c.consume(); sc.launch { y.snapTo((y.value + d).coerceAtLeast(-8.dp.toPx())) } } }
            .shadow(26.dp, sh, spotColor = Color.Black.copy(0.4f), ambientColor = Color.Black.copy(0.25f)).tap(sh, sink = 0.985f, label = tr("1-wave {0}. What is new", u.head())) { menu(Menu.Update) }.glass(sh, strong = true).padding(18.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp).size(38.dp, 4.dp).clip(CircleShape).background(p.text.copy(.20f)))
            Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(52.dp).raisedCard(CircleShape), contentAlignment = Alignment.Center) { Coming(38.dp) }; Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { T(tr("SOFTWARE UPDATE"), Type.tag, color = p.soft); T("1-wave ${u.head()}", Type.item.copy(fontSize = 18.sp), lines = 2); T(u.line(), Type.small.copy(fontFeatureSettings = "tnum"), color = p.soft, lines = 2) }; RoundB(Icons.Rounded.Close, tr("Later"), 42.dp, 20.dp, p.soft, p.text.copy(0.09f)) { u.card = false } }
            u.progress?.let { fraction ->
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(p.text.copy(alpha = 0.12f)).semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
                    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(p.text))
                }
            }
            Spacer(Modifier.height(12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Pill(tr("What's new"), modifier = Modifier.weight(1f)) { menu(Menu.Update) }; NextStep(Modifier.weight(1.25f)) } } } }
