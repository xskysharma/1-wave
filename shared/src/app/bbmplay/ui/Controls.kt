package app.bbmplay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlin.math.*

internal val Speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
/** "1×", "1.5×", "1.25×": no zeros that say nothing. */
internal fun speedText(v: Float): String { val n = (v * 100).roundToInt(); return "${n / 100}" + (if (n % 100 == 0) "" else "." + "%02d".format(java.util.Locale.ROOT, n % 100).trimEnd('0')) + "×" }
internal fun Bbm.normalSpeed() { library.sound { it.copy(speed = 1f) }; platform.tick() }

/** A slider as tall as a finger is wide. The sign and the words in it change colour where the filling has reached them. */
@Composable
internal fun FatSlide(value: Float, label: String, words: String, icon: ImageVector, modifier: Modifier = Modifier, step: Float = 0.01f, onChange: (Float) -> Unit) {
    val p = paint; val glow = if (softKeys()) rememberGlow(true) else null; val sh = RoundedCornerShape(if (glow != null) 26.dp else 20.dp); val now by rememberUpdatedState(value); val change by rememberUpdatedState(onChange); var focus by remember { mutableStateOf(false) }
    // A remote uses the keys beside it: here left and right would hold it fast, with no way back to the list.
    val tv = LocalForm.current == Form.Tv
    val content = @Composable { c: Color -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Ic(icon, 22.dp, c); Spacer(Modifier.weight(1f)); T(words, Type.item, color = c) } }
    Box(modifier.height(52.dp).onFocusChanged { focus = it.isFocused }.then(if (tv) Modifier else Modifier.onPreviewKeyEvent { e -> val d = when (e.key) { Key.DirectionLeft -> -step; Key.DirectionRight -> step; else -> 0f }; if (d != 0f) { if (e.type == KeyEventType.KeyDown) change((now + d).coerceIn(0f, 1f)); true } else false }.focusable())
        .border(if (focus) 2.5.dp else 0.dp, if (focus) p.accent else Color.Transparent, sh)
        .clearAndSetSemantics { contentDescription = label; stateDescription = words; progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f); setProgress { change(it.coerceIn(0f, 1f)); true } }
        .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); change((c.position.x / size.width).coerceIn(0f, 1f)) } }
        .clip(sh).background(p.text.copy(0.10f))) {
        content(p.text)
        Box(Modifier.fillMaxSize().drawWithContent { clipRect(right = size.width * value.coerceIn(0f, 1f)) { if (glow != null) drawRect(Brush.linearGradient(listOf(glow.from, glow.to))) else drawRect(p.accent); this@drawWithContent.drawContent() } }) { content(glow?.ink ?: p.onAccent) }
    }
}

/** Equal places side by side for the values one takes most often. */
@Composable
private fun Presets(items: List<Pair<String, Boolean>>, pick: (Int) -> Unit) { val p = paint; val glow = if (softKeys()) rememberGlow(true) else null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items.forEachIndexed { i, (name, on) -> val c by animateColorAsState(if (on) p.text else p.text.copy(0.08f), tween(180), label = "preset"); val sh = if (glow != null) CircleShape else RoundedCornerShape(14.dp)
        Box(Modifier.weight(1f).height(40.dp).tap(sh, role = Role.RadioButton, label = name) { pick(i) }.semantics { selected = on }.then(if (glow == null) Modifier.clip(sh).background(c) else if (on) Modifier.glowing(glow, true) else Modifier.raised()), contentAlignment = Alignment.Center) { T(name, Type.item.copy(fontSize = 13.5.sp), Modifier.padding(horizontal = 4.dp), if (on) glow?.ink ?: p.ground else p.text) } } } }

/** Adjust the app's saved player gain without changing the system or Bluetooth volume. */
@Composable
internal fun AppVolume(modifier: Modifier = Modifier) {
    val app = LocalApp.current; val data by app.library.data.collectAsState(); val p = paint
    val away = app.cast.on; val v = (app.cast.level ?: data.settings.volume).coerceIn(0f, 1f); val percent = (v * 100).roundToInt()
    fun set(n: Int) { val next = n.coerceIn(0, 100) / 100f; if (next != app.player.volume) app.player.volume(next) }
    val soft = softKeys()
    @Composable fun Key(symbol: String, label: String, by: Int) = Box(Modifier.size(48.dp).tap(CircleShape, label = label) { set((app.player.volume * 100).roundToInt() + by) }.semantics { contentDescription = label }.then(if (soft) Modifier.raised() else Modifier.clip(CircleShape).background(p.text.copy(0.08f))), contentAlignment = Alignment.Center) { T(symbol, Type.title.copy(fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = 0.sp), Modifier.clearAndSetSemantics { }) }
    val by = if (LocalForm.current == Form.Tv) 5 else 1; val much = by
    val device = when (LocalForm.current) { Form.Tv -> tr("TV"); Form.Desk -> "computer"; else -> "device" }
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column { T(tr("Volume"), Type.item)
            T(if (away != null) (if (app.cast.fixed) tr("Set the volume on {0} itself.", away.name) else tr("The volume of {0}.", away.name)) else if (data.sound.exact) tr("Exact USB output is on. Set the volume on your DAC.") else when (LocalForm.current) { Form.Tv -> tr("Changes 1-wave only. Your TV volume stays the same."); Form.Desk -> tr("Changes 1-wave only. Your computer volume stays the same."); else -> tr("Changes 1-wave only. Your phone volume stays the same.") }, Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp), color = p.soft, lines = 3) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("−", tr("Volume down {0} percent", much), -by)
            FatSlide(v, tr("1-wave volume"), if (percent == 0) tr("Muted") else "$percent%", if (percent == 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, Modifier.weight(1f)) { set((it * 100).roundToInt()) }
            Key("+", tr("Volume up {0} percent", much), by)
        }
        if (!data.sound.exact || away != null) Presets(listOf((if (percent == 0) tr("Unmute") else tr("Mute")) to (percent == 0), tr("Night") to (percent == 5), tr("Half") to (percent == 50), tr("Full") to (percent == 100))) { when (it) { 0 -> app.player.mute(); 1 -> set(5); 2 -> set(50); else -> set(100) } }
    }
}

/** How fast the song plays, and the way back to normal. */
@Composable
private fun SpeedCard(modifier: Modifier) { val app = LocalApp.current; val data by app.library.data.collectAsState(); val q by app.player.queue.collectAsState(); val p = paint; val v = data.sound.speed; val live = q.current?.live == true
    fun set(x: Float) { if (x != app.library.data.value.sound.speed) app.library.sound { it.copy(speed = x) } }
    val steps = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            T(tr("Playback speed"), Type.item, Modifier.weight(1f))
            if (v != 1f) Row(Modifier.height(36.dp).tap(CircleShape, label = tr("Reset to normal speed")) { app.normalSpeed() }.then(if (softKeys()) Modifier.raised() else Modifier.clip(CircleShape).background(p.text.copy(0.12f))).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.RestartAlt, 15.dp); Spacer(Modifier.width(6.dp)); T(tr("Reset"), Type.item.copy(fontSize = 13.5.sp)) }
            Spacer(Modifier.width(12.dp)); T(if (v == 1f) tr("Normal") else speedText(v), Type.item, color = if (v == 1f) p.soft else p.accent)
        }
        if (live) T(tr("Live radio always plays at normal speed."), Type.small, color = p.soft, lines = 2)
        else { // Close to normal it rests there.
            Slide(v, 0.5f..2f, tr("Playback speed"), step = 0.05f, middle = 1f, thick = 8.dp) { x -> val n = (x * 20).roundToInt() / 20f; set(if (abs(x - 1f) < 0.04f) 1f else n) }
            Presets(steps.map { speedText(it) to (it == v) }) { set(steps[it]) } }
    } }

/** What one reaches for while listening, on one pane. The volume lies lowest, next to the thumb; where the pane has to be rolled it comes first. */
@Composable internal fun Controls(modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val open = LocalMenu.current; val d by app.library.data.collectAsState(); val s by app.player.state.collectAsState(); val q by app.player.queue.collectAsState(); val p = paint; val form = LocalForm.current; val t = q.current
    @Composable fun Tile(i: ImageVector, name: String, now: String, on: Boolean, m: Modifier, f: () -> Unit) { val sh = RoundedCornerShape(22.dp); val c by animateColorAsState(if (on) p.fill else p.text.copy(0.09f), tween(220), label = "tile"); val ic by animateColorAsState(if (on) p.onFill else p.text, tween(220), label = "tile")
        Column(m.fillMaxHeight().heightIn(min = 92.dp).raisedCard(sh).tap(sh, sink = 0.95f, label = name, onClick = f).semantics { stateDescription = now }.padding(11.dp)) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) { Ic(i, 20.dp, ic) }; Spacer(Modifier.weight(1f).heightIn(min = 8.dp)); T(name, Type.item.copy(fontSize = 13.5.sp, lineHeight = 17.sp), lines = 2); T(now, Type.small.copy(fontSize = 12.sp, lineHeight = 15.sp), color = p.soft, lines = 2) } }
    val left = s.sleepAt?.let { tr("{0} min left", ((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1)) } ?: if (s.sleepAfterSong) tr("After this song") else tr("Off")
    val l = buildList<@Composable (Modifier) -> Unit> {
        if (app.casts) add { m -> Tile(Icons.Rounded.Cast, tr("Play on"), app.sounding, app.cast.on != null, m) { open(CastSheet) } }
        add { m -> Tile(Icons.Rounded.Bedtime, tr("Sleep timer"), left, left != tr("Off"), m) { open(Menu.Sleep) } }
        add { m -> Tile(Icons.Rounded.AllInclusive, tr("Endless"), if (q.open) tr("Similar songs follow") else tr("Stops at the end"), q.open, m) { app.player.goOn(!q.open); app.say(if (q.open) tr("Only these songs, then it stops") else tr("Similar songs follow this time")) } }
        add { m -> Tile(Icons.Rounded.Tune, tr("Studio"), if (d.sound.flat) tr("As recorded") else tr("Your sound"), !d.sound.flat, m) { open(Menu.StudioMenu) } }
        add { m -> val n = listOf(tr("Cover"), tr("Record"), tr("Orbit")); Tile(Icons.Rounded.Album, tr("View"), n[d.settings.stage.ordinal], false, m) { app.library.settings { it.copy(stage = Stage.entries[(it.stage.ordinal + 1) % Stage.entries.size]) } } }
        if (t?.source == Source.YouTube) add { m -> Tile(Icons.Rounded.Sensors, tr("Station"), tr("Like this song"), false, m) { close(); app.player.playRadio(t, "Station: ${t.title}") } }
        if (app.platform.floats) add { m -> Tile(Icons.Rounded.PictureInPictureAlt, tr("Small player"), tr("Over other apps"), false, m) { close(); app.platform.float() } }
    }
    val room = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }; val first = room < 740.dp || LocalDensity.current.fontScale > 1.2f
    val card = Modifier.raisedCard(RoundedCornerShape(24.dp)).padding(vertical = 12.dp)
    Column(modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(tr("Controls"), Type.head, Modifier.padding(horizontal = 6.dp, vertical = 2.dp).semantics { heading() })
        if (first) { AppVolume(card); SpeedCard(card) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f && maxWidth < 440.dp) 2 else 3
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { l.chunked(count).forEach { group -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { group.forEach { it(Modifier.weight(1f)) }; repeat(count - group.size) { Spacer(Modifier.weight(1f)) } } } }
        }
        if (!first) { SpeedCard(card); AppVolume(card) }
    } }
