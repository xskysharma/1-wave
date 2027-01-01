package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

/** The window carries Back and Forward in its title bar: the pages then need no arrow of their own. */
val LocalWays = staticCompositionLocalOf { false }

/** While something is being written here, letters and Space belong to it and not to the player. */
@Composable internal fun Modifier.writes(): Modifier { if (LocalForm.current != Form.Desk) return this; val nav = LocalApp.current.nav; val me = remember { Any() }
    DisposableEffect(Unit) { onDispose { if (nav.writer === me) nav.writer = null } }
    return onFocusChanged { if (it.isFocused) nav.writer = me else if (nav.writer === me) nav.writer = null } }

/** Up and down, left and right between all that can be pressed. Where nothing lies further on, the page itself moves. */
internal class Walk(private val nav: Nav, private val ways: FocusManager) { private var down = false
    /** Whether anything in the window has the keys. */ var any = false
    fun arrow(e: KeyEvent): Boolean { if (e.type != KeyEventType.KeyDown || e.isCtrlPressed || e.isMetaPressed || e.isAltPressed || e.isShiftPressed) return false
        val way = when (e.key) { Key.DirectionUp -> FocusDirection.Up; Key.DirectionDown -> FocusDirection.Down; Key.DirectionLeft -> FocusDirection.Left; Key.DirectionRight -> FocusDirection.Right; else -> return false }
        val upright = way == FocusDirection.Up || way == FocusDirection.Down; if (nav.writer != null && !upright) return false
        if (!any) return false
        return ways.moveFocus(way) || upright && !nav.menu && !nav.open && nav.turn?.invoke(if (way == FocusDirection.Down) Turn.On else Turn.Back) == true }
    /** Space plays and pauses once, however long it is held. */
    fun space(e: KeyEvent, act: () -> Unit) { if (e.type == KeyEventType.KeyUp) down = false else if (e.type == KeyEventType.KeyDown && !down) { down = true; act() } } }
/** How far a key moves the page. */
enum class Turn { Back, On, PageBack, PageOn, First, Last }

/** The name of a key without words, once the mouse has rested on it for a moment. */
class Named(val text: String, val at: LayoutCoordinates)
@Composable internal fun Modifier.named(text: String): Modifier { if (LocalForm.current != Form.Desk || text.isEmpty()) return this; val nav = LocalApp.current.nav; val scope = rememberCoroutineScope(); val at = remember { arrayOfNulls<LayoutCoordinates>(1) }; val say by rememberUpdatedState(text)
    DisposableEffect(Unit) { onDispose { if (nav.named?.at === at[0]) nav.named = null } }
    return onPlaced { at[0] = it }.pointerInput(Unit) { var wait: Job? = null; awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.changes.firstOrNull()?.type != PointerType.Mouse) continue
        when (e.type) { PointerEventType.Enter -> { wait?.cancel(); wait = scope.launch { delay(520); at[0]?.takeIf { it.isAttached }?.let { nav.named = Named(say, it) } } }
            PointerEventType.Exit, PointerEventType.Press, PointerEventType.Scroll -> { wait?.cancel(); if (nav.named?.at === at[0]) nav.named = null } } } } } }
/** Where such a name is drawn: over everything, above its key or below it, and never beyond the rim. */
@Composable internal fun NamedBubble(app: Bbm) { if (LocalForm.current != Form.Desk) return; val n = app.nav.named; var last by remember { mutableStateOf<Named?>(null) }; if (n != null) last = n; val here = remember { arrayOfNulls<LayoutCoordinates>(1) }; val p = paint
    Box(Modifier.fillMaxSize().onPlaced { here[0] = it }.clearAndSetSemantics { }) { val x = last ?: return@Box
        AnimatedVisibility(n != null, Modifier.layout { m, c -> val v = m.measure(c.copy(minWidth = 0, minHeight = 0)); layout(c.maxWidth, c.maxHeight) { val h = here[0]; if (h != null && h.isAttached && x.at.isAttached) { val r = h.localBoundingBoxOf(x.at, false); val gap = 6.dp.roundToPx(); val up = r.top.toInt() - gap - v.height
            v.place((r.center.x.toInt() - v.width / 2).coerceIn(gap, (c.maxWidth - v.width - gap).coerceAtLeast(gap)), if (up >= gap) up else r.bottom.toInt() + gap) } } }, fadeIn(tween(90)), fadeOut(tween(70))) {
            val sh = RoundedCornerShape(9.dp); Box(Modifier.clip(sh).background(p.text).padding(horizontal = 10.dp, vertical = 5.dp)) { T(x.text, Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold), color = p.ground) } } } }

/** The album of a song in a column of its own; a click opens it. */
@Composable internal fun AlbumCell(t: Track, modifier: Modifier) { val app = LocalApp.current; val a = t.album; Box(modifier) { if (a != null && a.name.isNotBlank()) { val id = a.id
    if (id.isNullOrBlank() || t.live) T(a.name, Type.small, color = paint.soft)
    else T(a.name, Type.small, Modifier.tap(RoundedCornerShape(6.dp), label = tr("Open album {0}", a.name)) { app.open(Card(if (t.source == Source.Archive) Kind.Concert else Kind.Album, id, a.name, t.artist, t.art)) }, paint.soft) } } }

/** What the keyboard can do. */
data object KeysSheet : OwnSheet { private val all get() = listOf(tr("Play or pause") to tr("Space"), tr("Next or previous song") to tr("Ctrl  →  ←"), tr("Louder or quieter") to tr("Ctrl  ↑  ↓"), tr("Shuffle") to tr("Ctrl  S"), tr("Repeat") to tr("Ctrl  R"), tr("Lyrics") to tr("Ctrl  L"), tr("Up next") to tr("Ctrl  U"),
        tr("Search") to tr("Ctrl  F"), tr("Go back") to tr("Alt  ←"), tr("Go forward") to tr("Alt  →"), tr("Move around the page") to "↑  ↓  ←  →", tr("Turn a page") to tr("Page ↑  ↓"), tr("Home to Settings") to tr("Ctrl  1 – 6"), tr("Compact sidebar") to tr("Ctrl  B"), tr("Take back a removal") to tr("Ctrl  Z"), tr("This list") to tr("Ctrl  /"))
    @Composable override fun ColumnScope.Body(close: () -> Unit) { val p = paint
        Column(Modifier.weight(1f, false).roll().padding(horizontal = 24.dp).padding(bottom = 22.dp)) { T(tr("Keyboard shortcuts"), Type.head, Modifier.padding(top = 8.dp, bottom = 10.dp))
            all.forEach { (what, keys) -> Row(Modifier.fillMaxWidth().height(38.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) { T(what, Type.item.copy(fontWeight = FontWeight.Medium), Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { keys.split("  ").forEach { k -> Box(Modifier.widthIn(min = 26.dp).height(26.dp).clip(RoundedCornerShape(7.dp)).background(p.text.copy(.08f)).border(1.dp, p.edge, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp), contentAlignment = Alignment.Center) { T(k, Type.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)) } } } } } } } }
