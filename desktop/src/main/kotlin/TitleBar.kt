package app.bbmplay

import app.bbmplay.data.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import app.bbmplay.ui.Chrome

/** The app's own title bar. It wears the colours of the page below, whatever the theme. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
@Composable internal fun WindowScope.WaveTitle(state: WindowState, title: String, dark: Boolean, font: androidx.compose.ui.text.font.FontFamily? = null, lead: (@Composable (Color) -> Unit)? = null, close: () -> Unit) {
    val large = state.placement == WindowPlacement.Maximized; val toggle = { state.placement = if (state.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized }
    TitleRow(title, dark, LocalWindowInfo.current.isWindowFocused, large, { state.isMinimized = true }, toggle, close, font, lead) { name ->
        WindowDraggableArea(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().pointerInput(state) { awaitEachGesture { val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse && (currentEvent.awtEventOrNull as? java.awt.event.MouseEvent)?.let { it.button == java.awt.event.MouseEvent.BUTTON1 && it.clickCount == 2 } == true) toggle() } }, contentAlignment = Alignment.Center) { name() } } } }

/** The bar without its window. [middle] is what the window is dragged by. */
@Composable internal fun TitleRow(title: String, dark: Boolean, active: Boolean, large: Boolean, minimise: () -> Unit, resize: () -> Unit, close: () -> Unit, font: androidx.compose.ui.text.font.FontFamily? = null, /** Stands at the left, in the ink it is given. */ lead: (@Composable (Color) -> Unit)? = null, middle: @Composable (@Composable () -> Unit) -> Unit) {
    val page = Chrome.paint; val ground = page?.ground ?: if (dark) Color(0xFF0D0E11) else Color(0xFFEBEFF1); val ink = page?.text ?: if (dark) Color(0xFFF5F5F7) else Color(0xFF14161A)
    val word by animateFloatAsState(if (active) 0.86f else 0.45f, tween(160), label = "title")
    Row(Modifier.fillMaxWidth().height(40.dp).then(Chrome.wash?.takeIf { it.ground == ground }?.let { w -> Modifier.background(remember(w) { w.rim() }) } ?: Modifier.background(ground)), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.width(Keys).fillMaxHeight(), contentAlignment = Alignment.CenterStart) { lead?.invoke(ink) }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { middle { BasicText(title, style = TextStyle(color = ink.copy(word), fontSize = 13.sp, fontFamily = font, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        WindowKeys(ground, ink, active, large, minimise, resize, close) } }

private val Keys = 118.dp

/** Back and Forward, always at the same place above the sidebar. What leads nowhere at the moment is only a faint sign. */
@Composable internal fun Ways(nav: Nav, ink: Color) = Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Arrow(tr("Back"), false, nav.canBack, ink) { nav.back() }; Spacer(Modifier.width(2.dp)); Arrow(tr("Forward"), true, nav.canNext, ink) { nav.next() } }
@Composable private fun Arrow(label: String, right: Boolean, on: Boolean, ink: Color, go: () -> Unit) { val hand = remember { MutableInteractionSource() }; val over by hand.collectIsHoveredAsState(); var down by remember { mutableStateOf(false) }; val act by rememberUpdatedState(go)
    val c by animateColorAsState(ink.copy(if (on) 0.92f else 0.28f), tween(120), label = "arrow"); val pane by animateFloatAsState(if (!on) 0f else if (down) 0.18f else if (over) 0.10f else 0f, tween(110), label = "pane")
    // The keyboard has Alt with the arrows for this, and stays with the page.
    Box(Modifier.width(38.dp).fillMaxHeight().hoverable(hand).semantics { contentDescription = label; role = Role.Button; if (!on) disabled(); onClick { act(); true } }.pointerInput(on) { if (on) detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) { act() } }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(32.dp)) { drawCircle(ink.copy(pane)); val k = (if (right) 1f else -1f) * 1.dp.toPx(); val x = center.x; val y = center.y; val w = 1.9.dp.toPx()
            drawPath(Path().apply { moveTo(x + 1.5f * k, y - 5.5f * density); lineTo(x + 7f * k, y); lineTo(x + 1.5f * k, y + 5.5f * density) }, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawLine(c, Offset(x - 7f * k, y), Offset(x + 6.4f * k, y), w, StrokeCap.Round) } } }
private enum class Light(val face: Color, val rim: Color, val sign: Color) { Minimise(Color(0xFFFEBC2E), Color(0xFFDDA01F), Color(0xFF7A4B00)), Resize(Color(0xFF28C840), Color(0xFF1BA731), Color(0xFF0B5A17)), Close(Color(0xFFFF5F57), Color(0xFFE2463F), Color(0xFF7D0A06)) }

/** Three round lights at the top right, closing in the corner, with their signs always on them: nobody has to know what a colour means. Each answers on the whole height of the bar and halfway to its neighbour; the last one up to the rim of the screen. */
@Composable internal fun WindowKeys(ground: Color, ink: Color, active: Boolean, large: Boolean, minimise: () -> Unit, resize: () -> Unit, close: () -> Unit) {
    val hand = remember { MutableInteractionSource() }; val near by hand.collectIsHoveredAsState()
    Row(Modifier.width(Keys).fillMaxHeight().hoverable(hand)) {
        Key(Light.Minimise, tr("Minimise"), ground, ink, active, near, false, 0.dp, minimise)
        Key(Light.Resize, if (large) tr("Restore") else tr("Maximise"), ground, ink, active, near, large, 0.dp, resize)
        Key(Light.Close, tr("Close"), ground, ink, active, near, false, 13.dp, close) } }

@Composable private fun Key(light: Light, label: String, ground: Color, ink: Color, active: Boolean, near: Boolean, large: Boolean, rim: Dp, action: () -> Unit) {
    val source = remember { MutableInteractionSource() }; val over by source.collectIsHoveredAsState(); val down by source.collectIsPressedAsState(); val ways = LocalFocusManager.current
    var held by remember { mutableStateOf(false) }; var clicked by remember { mutableStateOf(false) }
    // With a click the keyboard stays with the page: Space goes on playing and pausing. Only Tab leaves the ring here.
    LaunchedEffect(held, clicked, down) { if (clicked && !down) { if (held) ways.clearFocus(); clicked = false } }
    val ring = held && !clicked; val lit = active || near || ring; val grey = lerp(ground, ink, 0.26f)
    val face by animateColorAsState(if (!lit) grey else if (down) lerp(light.face, Color.Black, 0.24f) else if (over) lerp(light.face, Color.White, 0.10f) else light.face, tween(110), label = "face"); val edge by animateColorAsState(if (lit) light.rim else lerp(ground, ink, 0.36f), tween(110), label = "edge")
    val sign by animateColorAsState(if (lit) light.sign else ink.copy(0.82f), tween(110), label = "sign")
    Box(Modifier.width(35.dp + rim).fillMaxHeight().onFocusChanged { held = it.isFocused }.semantics { contentDescription = label }.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); clicked = true } }.clickable(source, indication = null, role = Role.Button, onClick = action).padding(end = rim), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(28.dp)) { val r = 9.dp.toPx(); val line = 1.dp.toPx()
            if (ring) drawCircle(ink, r + 3.dp.toPx(), style = Stroke(1.75.dp.toPx()))
            drawCircle(face, r); drawCircle(edge, r - line * 0.4f, style = Stroke(line * 0.8f)); mark(light, large, sign) } } }

/** Drawn, not written: sharp at every scale of the screen and the same in every font. */
private fun DrawScope.mark(light: Light, large: Boolean, c: Color) { val u = 1.dp.toPx(); val w = 1.7f * u; val m = center
    when (light) { Light.Minimise -> drawLine(c, Offset(m.x - 4f * u, m.y), Offset(m.x + 4f * u, m.y), w, StrokeCap.Round)
        Light.Close -> { val d = 3.2f * u; drawLine(c, Offset(m.x - d, m.y - d), Offset(m.x + d, m.y + d), w, StrokeCap.Round); drawLine(c, Offset(m.x - d, m.y + d), Offset(m.x + d, m.y - d), w, StrokeCap.Round) }
        // A window, as every system draws it; two of them once it is large.
        Light.Resize -> { val line = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round); val round = androidx.compose.ui.geometry.CornerRadius(1.2f * u)
            if (!large) drawRoundRect(c, Offset(m.x - 3.5f * u, m.y - 3.5f * u), androidx.compose.ui.geometry.Size(7f * u, 7f * u), round, line)
            else { drawRoundRect(c, Offset(m.x - 4.2f * u, m.y - 1.8f * u), androidx.compose.ui.geometry.Size(6f * u, 6f * u), round, line); drawPath(Path().apply { moveTo(m.x - 1.8f * u, m.y - 4.2f * u); lineTo(m.x + 4.2f * u, m.y - 4.2f * u); lineTo(m.x + 4.2f * u, m.y + 1.8f * u) }, c, style = line) } } } }
