package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.*
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*
import kotlin.math.*

const val MAKER = "Aakash Sharma"
const val HANDLE = "xskysharma"
const val GITHUB = "xskysharma"

/** The first row of the settings: what this is and who made it. */
@Composable fun AboutRow(modifier: Modifier = Modifier, slim: Boolean = false) { val app = LocalApp.current; val p = paint; val sh = RoundedCornerShape(26.dp)
    Row(modifier.fillMaxWidth().tap(sh, sink = 0.985f, grow = 1.01f, label = "About 1-wave") { app.nav.go(Page.About) }.clip(sh).background(Brush.linearGradient(listOf(Color(0xFFB03AFB).copy(if (p.dark) 0.26f else 0.20f), p.panel.part(if (p.dark) 0.72f else 0.92f)), Offset.Zero, Offset(900f, 260f))).border(1.dp, p.edge, sh).padding(if (slim) 12.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(if (slim) 48.dp else 58.dp); Spacer(Modifier.width(if (slim) 13.dp else 16.dp))
        Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { Wordmark(15.5.dp); if (!slim) { Spacer(Modifier.width(9.dp)); Premium(size = 11f) } }; Spacer(Modifier.height(3.dp)); T(if (slim) MAKER else "Made by $MAKER", Type.small, color = p.soft) }
        Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 24.dp, p.faint) } }

/** Soft lights in the logo's colours that wander behind the glass. */
@Composable private fun Lights(modifier: Modifier) { val p = paint; val still = LocalStill.current || LocalForm.current == Form.Tv
    val t = if (still) remember { mutableFloatStateOf(0.8f) } else rememberInfiniteTransition(label = "lights").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "lights")
    Canvas(modifier) { drawRect(p.ground); val r = max(size.width, size.height * 0.7f) * 0.52f
        fun light(c: Color, x: Float, y: Float, a: Float, k: Float) { val o = Offset(size.width * x, min(size.height, size.width * 1.7f) * y); drawCircle(Brush.radialGradient(0f to c.copy(a), 0.5f to c.copy(a * 0.55f), 1f to c.copy(0f), center = o, radius = r * k), r * k, o) }
        val v = t.value; val a = if (p.dark) 0.62f else 0.46f
        light(Color(0xFFB03AFB), 0.26f + 0.12f * cos(v), 0.20f + 0.05f * sin(v), a, 1f); light(Color(0xFF5B4BFF), 0.80f + 0.10f * sin(v), 0.34f + 0.08f * cos(v), a * 0.85f, 0.92f); light(Color(0xFFFF6BC1), 0.42f + 0.16f * sin(v + 1.4f), 0.62f + 0.06f * cos(v + 0.6f), a * 0.55f, 0.85f) } }

/** The sign of X. */
@Composable private fun XMark(size: Dp, color: Color) = Spacer(Modifier.size(size).drawWithCache { val m = PathParser().parsePathString("M18.244 2.25h3.308l-7.227 8.26 8.502 11.24H16.17l-5.214-6.817L4.99 21.75H1.68l7.73-8.835L1.254 2.25H8.08l4.713 6.231zm-1.161 17.52h1.833L7.084 4.126H5.117z").toPath().apply { transform(Matrix().apply { scale(this@drawWithCache.size.width / 24f, this@drawWithCache.size.width / 24f) }) }; onDrawBehind { drawPath(m, color) } })

/** The sign of GitHub. */
@Composable private fun GitMark(size: Dp, color: Color) = Spacer(Modifier.size(size).drawWithCache { val m = PathParser().parsePathString("M8 0c4.42 0 8 3.58 8 8a8.013 8.013 0 0 1-5.45 7.59c-.4.08-.55-.17-.55-.38 0-.27.01-1.13.01-2.2 0-.75-.25-1.23-.54-1.48 1.78-.2 3.65-.88 3.65-3.95 0-.88-.31-1.59-.82-2.15.08-.2.36-1.02-.08-2.12 0 0-.67-.22-2.2.82-.64-.18-1.32-.27-2-.27-.68 0-1.36.09-2 .27-1.53-1.03-2.2-.82-2.2-.82-.44 1.1-.16 1.92-.08 2.12-.51.56-.82 1.28-.82 2.15 0 3.06 1.86 3.75 3.64 3.95-.23.2-.44.55-.51 1.07-.46.21-1.61.55-2.33-.66-.15-.24-.6-.83-1.23-.82-.67.01-.27.38.01.53.34.19.73.9.82 1.13.16.45.68 1.31 2.69.94 0 .67.01 1.3.01 1.49 0 .21-.15.45-.55.38A7.995 7.995 0 0 1 0 8c0-4.42 3.58-8 8-8Z").toPath().apply { transform(Matrix().apply { scale(this@drawWithCache.size.width / 16f, this@drawWithCache.size.width / 16f) }) }; onDrawBehind { drawPath(m, color) } })

@Composable
fun AboutView() { val app = LocalApp.current; val p = paint; val haze = rememberHazeState(); val still = LocalStill.current; val u = app.updates; val sc = rememberCoroutineScope(); val low = LocalLow.current; val first = remember { androidx.compose.ui.focus.FocusRequester() }; var been by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // The remote begins on the button that matters here.
    if (LocalForm.current == Form.Tv) LaunchedEffect(Unit) { if (!been) repeat(40) { delay(60); if (!app.nav.waits && runCatching { first.requestFocus() }.getOrDefault(false)) { been = true; return@LaunchedEffect } } }
    // Each part rises into place, one after the other.
    val rise = remember { List(4) { Animatable(if (still) 1f else 0f) } }; LaunchedEffect(Unit) { rise.forEachIndexed { i, a -> launch { delay(70L * i); a.animateTo(1f, spring(0.82f, 190f)) } } }
    fun Modifier.rises(i: Int) = graphicsLayer { val v = rise[i].value; alpha = v.coerceIn(0f, 1f); translationY = (1 - v) * 46.dp.toPx(); val s = 0.965f + 0.035f * v; scaleX = s; scaleY = s }
    Box(Modifier.fillMaxSize()) { /* A television keeps the ground that runs on under its menu: a second one would end there in a hard edge. */ if (LocalForm.current != Form.Tv) Lights(Modifier.fillMaxSize().hazeSource(haze))
        CompositionLocalProvider(LocalHaze provides haze) {
            val tv = LocalForm.current == Form.Tv; val wide = Modifier.padding(horizontal = side()).widthIn(max = 560.dp).fillMaxWidth()
            @Composable fun sign(outer: Modifier) { val sh = RoundedCornerShape(34.dp); val m = outer.rises(0).glass(sh)
                    @Composable fun mark(s: Dp) = Box(contentAlignment = Alignment.Center) { Canvas(Modifier.size(s)) { val r = size.width * 0.86f; drawCircle(Brush.radialGradient(0.35f to Color(0xFFB03AFB).copy(0.42f), 1f to Color.Transparent, radius = r), r) }; Logo(s) }
                    val words = "Version ${app.platform.version}\nNo ads and no account.\nWhat you hear is counted on this device only."
                    // Lying down where there is little height, as on a television.
                    if (low) Row(m.padding(22.dp), verticalAlignment = Alignment.CenterVertically) { mark(96.dp); Spacer(Modifier.width(24.dp)); Column(Modifier.weight(1f)) { Wordmark(25.dp); Spacer(Modifier.height(9.dp)); Premium(size = 13f); Spacer(Modifier.height(11.dp)); T(words, Type.small, color = p.soft, lines = 5) } }
                    else Column(m.padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) { LogoSign(if (tv) 128.dp else 168.dp) { mark(it) }; Spacer(Modifier.height(20.dp)); T(words, Type.small, color = p.soft, lines = 5, align = TextAlign.Center) } }
            @Composable fun maker(outer: Modifier) { Column(outer.rises(1).glass(RoundedCornerShape(34.dp)).padding(18.dp)) {
                    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFB03AFB), Color(0xFF6A4BFF)))).border(1.dp, Color.White.copy(0.5f), CircleShape), contentAlignment = Alignment.Center) { T("AS", Type.head, color = Color.White) }
                        Spacer(Modifier.width(16.dp)); Column(Modifier.weight(1f)) { T("Designed and developed by", Type.small, color = p.soft); T(MAKER, Type.title.copy(fontSize = 23.sp, lineHeight = 29.sp)) } }
                    Spacer(Modifier.height(16.dp)); val sh = RoundedCornerShape(22.dp); val ink = if (p.dark) Color(0xFF101014) else Color.White
                    @Composable fun card(m: Modifier, name: String, site: String, handle: String, back: Brush, ink: Color, mark: @Composable () -> Unit) = Column(m.tap(sh, out = true, sink = 0.95f, grow = 1.03f, label = "Open $MAKER on $name, $site/$handle") { app.platform.open("https://$site/$handle") }.clip(sh).background(back).border(1.dp, Color.White.copy(if (p.dark) 0.16f else 0.10f), sh).padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { mark(); Spacer(Modifier.weight(1f)); Ic(Icons.AutoMirrored.Rounded.OpenInNew, 17.dp, ink.copy(0.62f)) }
                        Spacer(Modifier.height(if (tv) 12.dp else 22.dp)); T(name, Type.item.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), color = ink); T("@$handle", Type.small, color = ink.copy(0.76f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        card(Modifier.weight(1f).focusRequester(first), "GitHub", "github.com", GITHUB, Brush.linearGradient(listOf(Color(0xFF7A3BF0), Color(0xFF3A2A78), Color(0xFF1C1B2E))), Color.White) { GitMark(30.dp, Color.White) }
                        card(Modifier.weight(1f), "X", "x.com", HANDLE, SolidColor(if (p.dark) Color(0xFFF7F5FA) else Color(0xFF101014)), ink) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { XMark(25.dp, ink) } } } } }
            @Composable fun links(outer: Modifier) { val sh = RoundedCornerShape(28.dp); Column(outer.rises(2).glass(sh).padding(vertical = 7.dp)) {
                    @Composable fun row(name: String, sub: String, i: androidx.compose.ui.graphics.vector.ImageVector, f: () -> Unit) = Row(Modifier.padding(horizontal = 7.dp).fillMaxWidth().tap(RoundedCornerShape(21.dp), sink = 0.985f, onClick = f).padding(horizontal = 13.dp, vertical = if (tv) 9.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) { Ic(i, 23.dp, p.accent); Spacer(Modifier.width(16.dp)); Column(Modifier.weight(1f)) { T(name, Type.item); T(sub, Type.small, color = p.soft, lines = 2) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint) }
                    row("Look for a new version", u.note ?: "You have ${app.platform.version}", Icons.Rounded.SystemUpdateAlt) { sc.launch { u.look(false) } }
                    Box(Modifier.padding(start = 59.dp, end = 20.dp).fillMaxWidth().height(1.dp).background(p.line))
                    row("Open-source licences", "For the building blocks of the app", Icons.Rounded.Description) { app.nav.go(Page.Licences) } } }
            Rows(Modifier.fillMaxSize(), contentPadding = /* All of it fits on one television screen. */ if (tv) PaddingValues(top = LocalHead.current + 4.dp, bottom = 4.dp) else pads(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { PageTop("About") }
                // On a television everything stands on one screen, side by side.
                if (tv) item { Row(Modifier.padding(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { sign(Modifier.weight(1f)); Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(14.dp)) { maker(Modifier.fillMaxWidth()); links(Modifier.fillMaxWidth()) } } }
                else { item { sign(wide) }; item { maker(wide) }; item { links(wide) } }
                if (!tv) item { T("© 2026 $MAKER", Type.small, Modifier.rises(3).padding(8.dp), p.soft) }
            } } } }
