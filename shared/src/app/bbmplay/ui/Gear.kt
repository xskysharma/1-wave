package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlin.math.*

/** The way to the settings, the same in every place. It turns under the finger; held down, it offers the looks. */
@Composable fun GearB(size: Dp = 46.dp) { val app = LocalApp.current; val menu = LocalMenu.current; val d by app.library.data.collectAsState(); val still = LocalStill.current; val turn = remember { Animatable(0f) }; val sc = rememberCoroutineScope()
    // A quarter of a turn as the page comes in: it is seen, and then it rests.
    LaunchedEffect(Unit) { if (!still) { turn.snapTo(-90f); turn.animateTo(0f, spring(0.55f, 60f)) } }
    Box(Modifier.size(size).tap(CircleShape, sink = 0.86f, hold = { menu(Menu.Quick(tr("Settings"), acts = Looks.mapIndexed { i, n -> QuickAct(if (i >= 3) Icons.Rounded.LightMode else if (i == 0) Icons.Rounded.Contrast else Icons.Rounded.DarkMode, n, on = d.settings.look.ordinal == i) { app.library.settings { it.copy(look = Look.entries[i]) } } } + QuickAct(Icons.Rounded.Tune, tr("Studio")) { app.nav.go(Page.Studio) })) }) { sc.launch { if (!still) turn.animateTo(turn.targetValue + 90f, spring(0.5f, 160f)) }; app.nav.part = ""; app.nav.go(Page.SettingsPage) }.semantics { contentDescription = tr("Settings") }, contentAlignment = Alignment.Center) { Box(Modifier.size(size * .88f).then(if (softKeys()) Modifier.raised() else Modifier.background(paint.text.copy(alpha = .07f), CircleShape).border(1.dp, paint.text.copy(alpha = .14f), CircleShape)), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Settings, size * .55f, paint.text, Modifier.graphicsLayer { rotationZ = turn.value }) } } }

/** A new version waits: a small point of light where the way to it begins. */
@Composable fun Dot(modifier: Modifier = Modifier) { val p = paint; if (LocalApp.current.updates.found != null) Box(modifier.size(11.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(p.accent).border(1.5.dp, if (p.dark) Color(0xFF202127) else Color.White, CircleShape).semantics { contentDescription = tr("A new version is here") }) }

/** A page's sign in a bar or rail. The gear of the settings turns when they open, and carries a point of light while a new version waits. */
@Composable fun Sign(gear: Boolean, on: Boolean, size: Dp, color: Color, line: @Composable () -> Unit) { if (!gear) return line(); val still = LocalStill.current; val a = animateFloatAsState(if (on) 120f else 0f, if (still) snap() else spring(0.6f, 70f), label = "gear")
    Box { Ic(Icons.Rounded.Settings, size, color, Modifier.graphicsLayer { rotationZ = a.value }); Dot(Modifier.align(Alignment.TopEnd).offset(4.dp, (-3).dp)) } }
