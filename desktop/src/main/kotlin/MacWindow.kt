package app.bbmplay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import app.bbmplay.ui.Chrome

/** What lies behind the Mac's own title bar: the colour of the page and the name of the song. The three lights, dragging and the double click are the system's. */
@Composable internal fun MacTitle(title: String, dark: Boolean, font: FontFamily?) {
    val page = Chrome.paint; val ground = page?.ground ?: if (dark) Color(0xFF0D0E11) else Color(0xFFEBEFF1); val ink = page?.text ?: if (dark) Color(0xFFF5F5F7) else Color(0xFF14161A)
    val wash = Chrome.wash?.takeIf { it.ground == ground }?.let { w -> remember(w) { w.rim() } }
    Box(Modifier.fillMaxWidth().height(28.dp).then(if (wash != null) Modifier.background(wash) else Modifier.background(ground)).padding(horizontal = 84.dp), contentAlignment = Alignment.Center) {
        BasicText(title, style = TextStyle(color = ink.copy(if (LocalWindowInfo.current.isWindowFocused) 0.86f else 0.45f), fontSize = 13.sp, fontFamily = font, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis) } }

/** The menus at the top of the screen. Keys that the page itself answers stand here without them, or they would count twice. */
@Composable internal fun FrameWindowScope.MacMenu(app: Bbm, playing: Boolean, close: () -> Unit, minimise: () -> Unit, small: () -> Unit) = MenuBar {
    Menu("Playback") { Item(if (playing) "Pause" else "Play") { app.player.toggle() }; Item("Next") { app.player.next() }; Item("Previous") { app.player.previous() } }
    Menu("Window") { Item("Minimize", shortcut = KeyShortcut(Key.M, meta = true)) { minimise() }; Item("Small window") { small() }; Separator(); Item("Close window", shortcut = KeyShortcut(Key.W, meta = true)) { close() } } }
