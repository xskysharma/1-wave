package app.bbmplay.ui

import app.bbmplay.data.kindless
import app.bbmplay.data.tr
import app.bbmplay.data.word
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.bbmplay.Form
import app.bbmplay.data.Card
import app.bbmplay.data.YtMusic
import kotlinx.coroutines.delay

/** The first letters of a name: "Dua Lipa" is DL, "Coldplay" is C. */
internal fun letters(name: String): String = name.split(' ', '-', '.', '&').mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }.let { l -> if (l.size > 1) "${l.first()}${l.last()}" else l.joinToString("") }.uppercase()

/** The address of a singer's own picture: the one that came along, or, where that is only the cover of a song, the one that is looked up. */
@Composable internal fun faceOf(c: Card): String? { val app = LocalApp.current; val here = c.art
    val own = remember(here, c.id) { here?.takeIf { it.isNotBlank() && !app.library.isCover(it) } }
    var found by remember(c.id, c.title) { mutableStateOf(app.faces.of(c.id, c.title)) }
    if (own == null && found == null && c.title.isNotBlank()) LaunchedEffect(c.id, c.title) {
        // Not for one who only runs past. Without a line it is tried again, less and less often.
        delay(350); var wait = 5_000L; repeat(5) { found = app.faces.find(c.id, c.title); if (found != null || app.faces.missing(c.id, c.title)) return@LaunchedEffect; delay(wait); wait *= 3 } }
    return (own ?: found)?.let(YtMusic::face) }

/** A singer, always round, cut around the face, and with their letters while there is no picture. [ring] is the thin line of the accent around the larger ones. */
@Composable fun Face(c: Card, modifier: Modifier = Modifier, px: Int = 544, ring: Dp = 0.dp) { val p = paint
    // Without an accent of one's own the line is a quiet grey.
    Art(faceOf(c), modifier.aspectRatio(1f).then(if (ring > 0.dp) Modifier.border(ring, p.accent.copy(if (p.accent == p.text) 0.34f else 1f), CircleShape).padding(ring - 0.5.dp) else Modifier), CircleShape, px, Icons.Rounded.Person, letters = letters(c.title)) }

/** A singer on a shelf: the round picture and the name below its middle. */
@Composable internal fun FaceTile(c: Card, w: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, below: (@Composable () -> Unit)? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val phone = LocalForm.current == Form.Phone
    Column(modifier.width(w).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().tap(CircleShape, grow = 1.05f, hold = { menu(Menu.ForCard(c)) }) { onClick?.invoke() ?: app.open(c) }.semantics { contentDescription = c.title }) { Face(c, Modifier.fillMaxWidth(), ring = 3.dp) }
        Spacer(Modifier.height(10.dp)); T(c.title, Type.item.copy(fontSize = if (phone) 15.5.sp else 14.sp), lines = 2, align = TextAlign.Center)
        val sub = kindless(c); if (sub.isNotEmpty()) T(sub, Type.small.copy(fontSize = if (phone) 13.5.sp else 12.5.sp), Modifier.padding(top = 1.dp), paint.soft, align = TextAlign.Center)
        below?.invoke()
    } }

/** Follows a singer from where they stand, without opening their page. */
@Composable internal fun FollowKey(c: Card) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val on = d.saved.any { it.id == c.id }
    Box(Modifier.height(48.dp).tap(CircleShape) { app.library.keep(c.copy(subtitle = word("Artist"))) }.clearAndSetSemantics { contentDescription = if (on) tr("Unfollow {0}", c.title) else tr("Follow {0}", c.title); role = Role.Button; onClick { app.library.keep(c.copy(subtitle = word("Artist"))); true } }, contentAlignment = Alignment.Center) {
        Box(Modifier.height(32.dp).background(if (on) p.text.copy(0.10f) else p.fill, CircleShape).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { T(if (on) tr("Following") else tr("Follow"), Type.item.copy(fontSize = 13.sp), color = if (on) p.soft else p.onFill) } } }
