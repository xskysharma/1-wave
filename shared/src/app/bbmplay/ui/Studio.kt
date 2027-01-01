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
import kotlinx.coroutines.*

/** A plain pane; [lit] fills it with the page's light where something is switched on. */
fun Modifier.pane(shape: Shape, lit: Float = 0f): Modifier = composed { val p = paint; raisedCard(shape).then(if (lit > 0f) Modifier.background(p.glow.copy(0.20f * lit)).border(1.dp, lerp(p.edge, p.glow, lit * 0.6f), shape) else Modifier) }

// Older backups may contain a partial or oversized bank. Never index it directly.
internal fun SoundSettings.studioSafe(): SoundSettings {
    if (sliders.size == SoundSettings.HZ.size && sliders.all { it in -12f..12f }) return this
    return copy(sliders = SoundSettings.HZ.indices.map { i ->
        sliders.getOrNull(i)?.takeIf { it.isFinite() }?.coerceIn(-12f, 12f) ?: 0f
    })
}

/** The sound studio. The music runs through the curve at the top; its points are taken by hand, and every change is heard at once. */
@Composable
fun StudioView(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(), close: (() -> Unit)? = null) = CompositionLocalProvider(LocalPaint provides paint.let { it.copy(glow = it.fill, second = it.fill) }) { StudioDesk(modifier, padding, close) }

/** Curve, dials and bars are drawn in the accent here: the page's own glow is white on a light page and would not be seen. */
@Composable private fun StudioDesk(modifier: Modifier, padding: PaddingValues, close: (() -> Unit)?) {
    val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val form = LocalForm.current; val tv = form == Form.Tv; val scope = rememberCoroutineScope()
    // While a finger moves something the studio follows here and is saved a few times a second: the rest of the app has nothing to do.
    var live by remember { mutableStateOf<SoundSettings?>(null) }; val s = live ?: remember(d.sound) { d.sound.studioSafe() }; val back = remember { mutableStateListOf<SoundSettings>() }; val ahead = remember { mutableStateListOf<SoundSettings>() }
    LaunchedEffect(Unit) { snapshotFlow { live }.collect { x -> if (x != null) { app.library.sound { x }; delay(45) } } }
    fun note(old: SoundSettings) { if (back.lastOrNull() != old) back += old; if (back.size > 40) back.removeAt(0); ahead.clear() }
    fun set(f: (SoundSettings) -> SoundSettings) { val old = live ?: app.library.data.value.sound.studioSafe(); val n = f(old).studioSafe(); if (n == old) return; note(old); live = null; app.library.sound { n } }
    fun slide(f: (SoundSettings) -> SoundSettings) { val old = live ?: app.library.data.value.sound.studioSafe().also(::note); live = f(old) }
    fun done() { live?.let { x -> app.library.sound { x } }; live = null }
    val nav = LocalApp.current.nav; var tab by nav::studio
    BoxWithConstraints(modifier.fillMaxWidth()) { val wide = maxWidth >= 760.dp; val side = if (maxWidth < 420.dp) 18.dp else 24.dp; val tall = maxHeight
        val head = @Composable { Row(Modifier.fillMaxWidth().padding(start = side, end = if (close != null) 14.dp else side, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (close == null && !tv && !LocalWide.current) { RoundB(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"), 44.dp, 23.dp, fill = p.high.part(0.8f)) { nav.back() }; Spacer(Modifier.width(12.dp)) }; Column(Modifier.weight(1f)) { T(tr("Studio"), Type.title.copy(fontSize = 28.sp), Modifier.semantics { heading() }); T(app.player.format?.ifEmpty { null } ?: tr("Shape the sound of everything you play"), Type.small, color = p.soft) }
            Stands { RoundB(Icons.AutoMirrored.Rounded.Undo, tr("Undo"), 40.dp, 20.dp, if (back.isEmpty()) p.faint else p.text) { back.removeLastOrNull()?.let { o -> ahead += d.sound.studioSafe(); live = null; app.library.sound { o } } }
            RoundB(Icons.AutoMirrored.Rounded.Redo, tr("Redo"), 40.dp, 20.dp, if (ahead.isEmpty()) p.faint else p.text) { ahead.removeLastOrNull()?.let { o -> back += d.sound.studioSafe(); live = null; app.library.sound { o } } } }
            Spacer(Modifier.width(6.dp)); Box(Modifier.tap(CircleShape, role = Role.Switch, label = if (s.on) tr("Turn the studio off") else tr("Turn the studio on")) { app.library.sound { it.copy(on = !it.on) } }.padding(6.dp)) { Switch(s.on) }
            if (close != null && !tv) { Spacer(Modifier.width(8.dp)); RoundB(Icons.Rounded.Close, tr("Close"), 42.dp, 22.dp, fill = p.text.copy(0.10f), onClick = close) } } }
        val scope1 = @Composable { h: Dp, edit: Boolean -> Scope(s, h, edit, { i, v -> slide { it.copy(sliders = it.sliders.toMutableList().also { l -> l[i] = v }) } }, { i, b -> slide { it.copy(parametric = it.parametric.toMutableList().also { l -> if (i in l.indices) l[i] = b }) } }, ::done) }
        val eq = @Composable { val own = d.sounds; Column(Modifier.fillMaxWidth()) {
            Curves(s, side) { l -> set { it.copy(sliders = l) } }
            // The user's own sounds: everything the studio does, under one name.
            Column(Modifier.padding(horizontal = side)) { Label(tr("My sounds")); val at = own.indexOfFirst { it.sound.copy(on = true) == s.copy(on = true) }
                @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    own.forEachIndexed { i, x -> Chip(x.name, i == at, if (i == at) Icons.Rounded.Close else null, if (i == at) tr("Delete {0}", x.name) else null) { if (i == at) app.library.dropSound(x.name) else set { x.sound.copy(on = true) } } }
                    if (at < 0) Chip(tr("Keep this sound"), false, Icons.Rounded.Add) { var n = own.size + 1; while (own.any { it.name == "My sound $n" }) n++; app.library.keepSound(tr("My sound {0}", n), s); app.say(tr("Kept as My sound {0}", n)) } } } } }
        val bands = @Composable { Column(Modifier.padding(horizontal = side)) { if (!tv) Faders(s, { i, v -> slide { it.copy(sliders = it.sliders.toMutableList().also { l -> l[i] = v }) } }, ::done) { set { it.copy(sliders = Presets.equaliser.getValue(tr("Flat"))) } }; Row(verticalAlignment = Alignment.CenterVertically) { Label(tr("Fine bands"), Modifier.weight(1f)); if (s.parametric.size < 12) Pill(tr("Add"), Icons.Rounded.Add) { set { it.copy(parametric = it.parametric + EqBand(BandType.Peak, 1000f, 3f, 1f)) } } }
            if (s.parametric.isEmpty()) T(if (tv) tr("One exact correction at a frequency of your choice") else tr("One exact correction at a frequency of your choice. Each gets a ring on the curve that you can drag."), Type.small, Modifier.padding(vertical = 6.dp), p.soft, 3)
            s.parametric.forEachIndexed { i, b -> BandView(b, { n -> slide { it.copy(parametric = it.parametric.toMutableList().also { l -> if (i in l.indices) l[i] = n }) } }, ::done) { set { it.copy(parametric = it.parametric.filterIndexed { k, _ -> k != i }) } } }
            Column(Modifier.padding(vertical = 10.dp).pane(RoundedCornerShape(28.dp))) { CompositionLocalProvider(LocalInset provides 20.dp) { Toggle(tr("Clean headroom"), tr("Turns everything down by as much as the curve goes up, so that loud songs stay clean"), s.headroom) { set { it.copy(headroom = !it.headroom) } } } }
            if (!tv) Pill(tr("Load a curve from a file"), Icons.Rounded.FileOpen) { app.platform.pickText { x -> runCatching { AutoEq.parse(x, "My curve") }.onSuccess { c -> set { it.copy(headphones = c) } }.onFailure { app.say(tr("No equaliser in this file")) } } } } }
        val body = @Composable { Box(Modifier.fillMaxWidth()) { AnimatedContent(tab, transitionSpec = { (fadeIn(tween(160), 0.3f) + slideInHorizontally(spring(1f, 700f)) { (if (targetState > initialState) 1 else -1) * it / 16 }) togetherWith fadeOut(tween(70)) using SizeTransform(false) { _, _ -> spring(1f, 500f) } }, label = "studio") { v -> Column(Modifier.fillMaxWidth()) { when (v) {
            0 -> SoundTab(s, side, ::set, ::slide, ::done)
            1 -> { if (!wide) { eq(); Spacer(Modifier.height(14.dp)) }; bands() }
            2 -> MoodTab(s, side, ::set, ::slide, ::done)
            else -> PlayTab(s, side, ::set, ::slide, ::done) } } } } }
        val foot = @Composable { Row(Modifier.fillMaxWidth().padding(20.dp), Arrangement.Center, Alignment.CenterVertically) { if (!tv) { Compare(s.on) { app.library.sound { x -> x.copy(on = it) } }; Spacer(Modifier.width(10.dp)) }; Pill(tr("Reset everything"), Icons.Rounded.RestartAlt) { set { SoundSettings() } } } }
        val tabs = @Composable { Segments(listOf(tr("Sound"), tr("Equaliser"), tr("Moods"), tr("Playback")), tab, Modifier.padding(horizontal = side, vertical = 10.dp).fillMaxWidth(), 44.dp) { tab = it } }
        if (wide) Column(Modifier.padding(top = padding.calculateTopPadding())) { head(); Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1.12f).roll().padding(bottom = padding.calculateBottomPadding())) { Box(Modifier.padding(start = side, end = 4.dp, top = 4.dp)) { scope1(if (tall < 640.dp) 210.dp else 290.dp, true) }; eq(); foot() }
            Column(Modifier.weight(1f).roll().padding(bottom = padding.calculateBottomPadding())) { tabs(); body(); Spacer(Modifier.height(20.dp)) } } }
        else Column(Modifier.sweep { w -> val n = tab + w; if (n in 0..3) { tab = n; true } else n < 0 && close == null && nav.back() }.roll().padding(padding)) { head(); Box(Modifier.padding(horizontal = side)) { val h by animateDpAsState(if (tab == 1) 250.dp else 168.dp, spring(0.9f, 400f), label = "scope"); scope1(h, tab == 1) }; tabs(); body(); foot() }
    }
}
@Composable private fun Label(text: String, modifier: Modifier = Modifier) = T(text, Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), modifier.padding(vertical = 9.dp))
@Composable private fun Chip(text: String, on: Boolean, icon: ImageVector?, says: String? = null, go: () -> Unit) { val p = paint; Row(Modifier.height(38.dp).tap(CircleShape, label = says, onClick = go).pane(CircleShape, if (on) 1f else 0f).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { if (icon != null && says == null) { Ic(icon, 18.dp, p.text); Spacer(Modifier.width(7.dp)) }; T(text, Type.item.copy(fontSize = 13.5.sp)); if (icon != null && says != null) { Spacer(Modifier.width(7.dp)); Ic(icon, 16.dp, p.soft) } } }
/** The original for as long as this is held. */
@Composable private fun Compare(on: Boolean, set: (Boolean) -> Unit) { val p = paint; val now by rememberUpdatedState(set); val was by rememberUpdatedState(on); var held by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (held) now(true) } }
    Row(Modifier.height(38.dp).clip(CircleShape).background(p.text.copy(if (held) 0.24f else 0.10f)).semantics { contentDescription = tr("Hold to hear the original") }.pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); if (was) { held = true; now(false); try { while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; if (e.changes.none { it.pressed }) break } } finally { held = false; now(true) } } } }.padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Hearing, 18.dp); Spacer(Modifier.width(8.dp)); T(if (held) tr("The original") else tr("Hold to compare"), Type.item.copy(fontSize = 13.5.sp)) } }

@Composable private fun SoundTab(s: SoundSettings, side: Dp, set: ((SoundSettings) -> SoundSettings) -> Unit, slide: ((SoundSettings) -> SoundSettings) -> Unit, done: () -> Unit) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint
    Column(Modifier.padding(horizontal = side), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        class D(val name: String, val about: String, val v: Float, val from: Float, val put: (SoundSettings, Float) -> SoundSettings)
        val l = listOf(D(tr("Bass"), tr("Deep and round, never muddy"), s.bass, 0f) { x, v -> x.copy(bass = v) }, D(tr("Clarity"), tr("Voices and strings step forward"), s.clarity, 0f) { x, v -> x.copy(clarity = v) }, D(tr("Warmth"), tr("The soft glow of a valve amplifier"), s.warmth, 0f) { x, v -> x.copy(warmth = v) },
            D(tr("Width"), tr("How far apart left and right stand"), s.width, -1f) { x, v -> x.copy(width = v) }, D(tr("Speakers"), tr("Lets each ear hear a little of the other side. For headphones"), s.crossfeed, 0f) { x, v -> x.copy(crossfeed = v) }, D(tr("Room"), tr("From dry to a concert hall"), s.room, 0f) { x, v -> x.copy(room = v) })
        if (LocalForm.current == Form.Tv) Grouped { l.forEach { x -> Knob(x.name, x.about, x.v, x.from..1f, 0f) { v -> set { x.put(it, v) } } } }
        else Column(Modifier.fillMaxWidth().pane(RoundedCornerShape(28.dp)).padding(vertical = 14.dp, horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { l.chunked(3).forEach { r -> Row { r.forEach { x -> Dial(x.name, x.about, x.v, x.from, Modifier.weight(1f), done) { v -> slide { x.put(it, v) } } } } } }
        val h = s.headphones
        Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(28.dp), sink = 0.98f) { menu(Menu.Headphones) }.pane(RoundedCornerShape(28.dp), if (h != null) 0.7f else 0f).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(p.warm), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Headphones, 25.dp, p.onFill) }; Spacer(Modifier.width(15.dp))
            Column(Modifier.weight(1f)) { T(h?.name ?: tr("Tune to my headphones"), Type.item.copy(fontSize = 16.sp)); T(if (h != null) tr("Corrected from measurements") else tr("Made for 8,800 models"), Type.small, color = p.soft) }
            if (h != null) RoundB(Icons.Rounded.Close, tr("Remove the correction"), 40.dp, 20.dp, p.soft) { set { it.copy(headphones = null) } } else Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 24.dp, p.faint) }
        Glassed {
            Toggle(tr("Same loudness for every song"), tr("Quiet songs come up, loud ones go down, at -14 LUFS"), s.even) { set { it.copy(even = !it.even) } } }
    } }
@Composable private fun Glassed(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().pane(RoundedCornerShape(28.dp)).padding(vertical = 4.dp)) { CompositionLocalProvider(LocalInset provides 20.dp, content) }
private fun face(name: String) = when (name) { "Original" -> Icons.Rounded.GraphicEq; "Slowed" -> Icons.Rounded.NightsStay; "Nightcore" -> Icons.Rounded.Bolt; "8D" -> Icons.Rounded.Headphones; "Sing" -> Icons.Rounded.Mic; "Concert" -> Icons.Rounded.Stadium; "Vinyl" -> Icons.Rounded.Album; else -> Icons.Rounded.Speaker }

@Composable private fun MoodTab(s: SoundSettings, side: Dp, set: ((SoundSettings) -> SoundSettings) -> Unit, slide: ((SoundSettings) -> SoundSettings) -> Unit, done: () -> Unit) { val p = paint
    Column(Modifier.padding(horizontal = side), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Presets.remixes.chunked(2).forEach { row -> Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { r -> val on = r.change(s) == s; val lit = animateFloatAsState(if (on) 1f else 0f, tween(220), label = "mood"); val sh = RoundedCornerShape(28.dp)
            Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 82.dp).tap(sh, role = Role.RadioButton) { set(r.change) }.semantics { selected = on }.pane(sh, lit.value).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.warm else SolidColor(p.text.copy(0.09f))), contentAlignment = Alignment.Center) { Ic(face(r.name), 23.dp, if (on) p.onFill else p.text) }; Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { T(tr(r.name), Type.item.copy(fontSize = 15.5.sp)); T(tr(r.about), Type.small.copy(fontSize = 12.sp, lineHeight = 15.sp), color = p.soft, lines = 3) } } }; if (row.size == 1) Spacer(Modifier.weight(1f)) } }
        Glassed { Knob(tr("Speed"), "%.2f x".format(s.speed), s.speed, 0.5f..2f, 1f, 0.05f) { v -> set { it.copy(speed = round2(v)) } }
            val half = 12 * ln(s.pitch) / ln(2f)
            Knob(tr("Pitch"), if (abs(half) < 0.05f) tr("As recorded") else "%+.1f semitones".format(half), half, -6f..6f, 0f, 0.5f) { v -> set { it.copy(pitch = 2f.pow((v * 2).roundToInt() / 24f)) } }
            Toggle(tr("Around your head"), tr("The music circles slowly. For headphones"), s.orbit) { set { it.copy(orbit = !it.orbit) } }
            Toggle(tr("Sing along"), tr("Turns down voices in the middle of the mix. Works well on most studio songs"), s.sing) { set { it.copy(sing = !it.sing) } } }
    } }
@Composable private fun PlayTab(s: SoundSettings, side: Dp, set: ((SoundSettings) -> SoundSettings) -> Unit, slide: ((SoundSettings) -> SoundSettings) -> Unit, done: () -> Unit) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val q = d.settings
    Column(Modifier.padding(horizontal = side), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(tr("Between songs")) ; Glassed {
        Knob(tr("Crossfade"), if (s.crossfade == 0) tr("Off: albums play without gaps") else tr("{0} seconds", s.crossfade), s.crossfade.toFloat(), 0f..12f, step = 1f) { v -> set { it.copy(crossfade = v.roundToInt()) } }
        Toggle(tr("Automix"), tr("Listens ahead, leaves out silence and joins songs beat on beat where they fit. Albums stay as they are"), s.automix) { set { it.copy(automix = !it.automix) } }
        Toggle(tr("Skip silence"), tr("Cuts long pauses inside songs"), s.skipSilence) { set { it.copy(skipSilence = !it.skipSilence) } }
        Toggle(tr("Endless music"), tr("Similar songs follow a song you pick by itself"), q.autoplay) { val on = !q.autoplay; app.library.settings { it.copy(autoplay = on) }; if (!on) app.player.goOn(false) }
        if (q.autoplay) Toggle(tr("Endless after playlists too"), if (q.listsGoOn) tr("Similar songs also follow playlists, albums and other lists") else tr("Playlists, albums and other lists play only their own songs, then stop"), q.listsGoOn) { val on = !q.listsGoOn; app.library.settings { it.copy(listsGoOn = on) }; if (!on) app.player.goOn(false) }
        }; Label(tr("Output")); Glassed {
            Knob(tr("Balance"), if (abs(s.balance) < 0.01f) tr("In the middle") else if (s.balance < 0) tr("{0}% to the left", (-s.balance * 100).roundToInt()) else tr("{0}% to the right", (s.balance * 100).roundToInt()), s.balance, -1f..1f, 0f) { v -> set { it.copy(balance = v) } }
            Toggle(tr("Mono"), tr("Both sides on both ears. For one earphone or a single speaker"), s.mono) { set { it.copy(mono = !it.mono) } }
            Toggle(tr("Leave lossless untouched"), tr("FLAC goes to the output as it is, without studio or volume matching"), s.pure) { set { it.copy(pure = !it.pure, exact = false) } }
            if (app.platform.exact) Toggle(tr("Exact sound to a USB DAC"), tr("Lossless songs skip the phone's mixer and keep their own rate. The volume keys may do nothing then, so turn your DAC or amplifier down first"), s.exact) { set { it.copy(exact = !it.exact, pure = it.pure || !it.exact) } }
        }; Label(tr("Streaming")); Glassed {
        Choice(tr("Streaming on Wi-Fi"), Quality.entries.map { tr(it.label) }, q.quality.ordinal) { i -> app.library.settings { it.copy(quality = Quality.entries[i]) } }
        if (LocalForm.current == Form.Phone) Choice(tr("Streaming on mobile data"), Quality.entries.map { tr(it.label) }, q.mobile.ordinal) { i -> app.library.settings { it.copy(mobile = Quality.entries[i]) } } } } }
private fun round2(v: Float) = (v * 20).roundToInt() / 20f

@Composable
fun Knob(name: String, about: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, middle: Float? = null, step: Float = (range.endInclusive - range.start) / 20, change: (Float) -> Unit) {
    var hold by remember { mutableStateOf<Float?>(null) }; val v = hold ?: value
    Column(Modifier.found(name).padding(vertical = 10.dp, horizontal = inset())) {
        Row(verticalAlignment = Alignment.CenterVertically) { T(name, Type.item, Modifier.weight(1f)); if (range.endInclusive == 1f) T("${(v * 100).roundToInt()} %", Type.small, color = if (v == (middle ?: range.start)) paint.faint else paint.accent) }
        T(about, Type.small, color = paint.soft, lines = 2)
        // Near its middle or start a slider snaps there, so that "off" is easy to find.
        Slide(v, range, name, step = step, middle = middle, onDone = { hold?.let(change); hold = null }) { x -> val rest = middle ?: range.start; val n = if (abs(x - rest) < (range.endInclusive - range.start) * 0.025f) rest else x; hold = n }
    }
}
@Composable
fun Toggle(name: String, about: String, on: Boolean, change: () -> Unit) = Row(Modifier.fillMaxWidth().found(name).tap(RoundedCornerShape(16.dp), sink = 0.985f, role = Role.Switch, onClick = change).semantics { toggleableState = if (on) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }.padding(vertical = 13.dp, horizontal = inset()), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { T(name, Type.item, lines = 2); if (about.isNotEmpty()) T(about, Type.small, color = paint.soft, lines = 3) }; Spacer(Modifier.width(16.dp)); Switch(on)
}
@Composable
fun Choice(name: String, options: List<String>, chosen: Int, about: String? = null, also: List<List<String>> = emptyList(), pick: (Int) -> Unit) {
    val menu = LocalMenu.current
    Row(Modifier.fillMaxWidth().found(name).tap(RoundedCornerShape(16.dp), sink = 0.985f) { menu(Menu.Pick(name, options, chosen, also, pick)) }.padding(vertical = 14.dp, horizontal = inset()), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(name, Type.item, lines = 2); if (about != null) T(about, Type.small, color = paint.soft, lines = 3) }; Spacer(Modifier.width(12.dp)); T(options.getOrElse(chosen) { "" }, Type.item, color = paint.accent); Ic(Icons.Rounded.UnfoldMore, 20.dp, paint.faint)
    }
}

/** The music itself, live, behind the curve that shapes it. Ten points for the ten sliders, a ring for each fine band. */
@Composable
private fun Scope(s: SoundSettings, height: Dp, edit: Boolean, band: (Int, Float) -> Unit, fine: (Int, EqBand) -> Unit, done: () -> Unit) {
    val p = paint; val app = LocalApp.current; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val play by app.player.state.collectAsState(); val r = remember(s) { (if (s.on) s else SoundSettings()).response(160) }
    // The curve glides from one sound to the next instead of jumping.
    val shown = remember { r.copyOf() }; val bars = remember { FloatArray(64) }; val soft = remember { FloatArray(64) { if (still) 0.75f - it * 0.006f + 0.14f * sin(it * 0.9f) else 0f } }; val tick = remember { mutableIntStateOf(0) }; val aim by rememberUpdatedState(r)
    var hold by remember { mutableIntStateOf(-1) }; var focus by remember { mutableIntStateOf(-1) }; var grip by remember { mutableStateOf(false) }; if (tv) { OnBack(grip) { grip = false }; LaunchedEffect(focus) { if (focus < 0) grip = false } }; val now by rememberUpdatedState(s); val set by rememberUpdatedState(band); val put by rememberUpdatedState(fine); val end by rememberUpdatedState(done)
    if (still) SideEffect { r.copyInto(shown) } else { DisposableEffect(Unit) { Meter.watchers.incrementAndGet(); onDispose { Meter.watchers.decrementAndGet() } }
        LaunchedEffect(play.playing, r) { var last = withFrameMillis { it }; while (true) { if (tv || app.light) delay(30) else delay(16); var move = play.playing; withFrameMillis { t -> val dt = (t - last).coerceIn(1, 60) / 1000f; last = t; if (play.playing) Meter.bars(bars) else bars.fill(0f)
            for (i in soft.indices) { val e = bars[i] - soft[i]; soft[i] += e * (1 - exp(-dt * if (e > 0) 22f else 7f)); if (soft[i] > 0.004f) move = true }
            val k = 1 - exp(-dt * if (hold >= 0) 60f else 14f); for (i in shown.indices) { val e = aim[i] - shown[i]; if (abs(e) > 0.01f) { shown[i] += e * k; move = true } else shown[i] = aim[i] }; tick.intValue++ }; if (!move) break } } }
    val sh = RoundedCornerShape(26.dp); val path = remember { Path() }; val fill = remember { Path() }
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(height).clip(sh).background(if (p.dark) Brush.verticalGradient(listOf(Color.Black.copy(0.34f), Color.Black.copy(0.20f))) else Brush.verticalGradient(listOf(p.text.copy(0.055f), p.text.copy(0.025f)))).border(1.dp, Brush.verticalGradient(listOf(Color.Black.copy(if (p.dark) 0.4f else 0.06f), Color.White.copy(if (p.dark) 0.16f else 0.9f))), sh)) { val wide = maxWidth
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = tr("The curve of the sound") }.then(if (!edit || tv) Modifier else Modifier.pointerInput(Unit) {
                fun gain(y: Float) = ((size.height / 2 - y) / (size.height / 2 / 15f)).coerceIn(-12f, 12f).let { if (abs(it) < 0.5f) 0f else (it * 10).roundToInt() / 10f }
    fun hz(x: Float) = 20f * 1000f.pow((x / size.width).coerceIn(0f, 1f))
                awaitEachGesture { val f = awaitFirstDown(); val o = f.position; val mid = size.height / 2f; val db = mid / 15f; val ring = now.parametric.indices.filter { now.parametric[it].type.ordinal < 3 }.minByOrNull { val b = now.parametric[it]; (Offset(size.width * log10(b.hz / 20f) / 3f, mid - b.gain * db) - o).getDistance() }?.takeIf { val b = now.parametric[it]; (Offset(size.width * log10(b.hz / 20f) / 3f, mid - b.gain * db) - o).getDistance() < 24.dp.toPx() }
                    val col = SoundSettings.HZ.indices.minBy { abs(size.width * log10(SoundSettings.HZ[it] / 20f) / 3f - o.x) }
                    fun move(q: Offset) { if (ring != null) now.parametric.getOrNull(ring)?.let { put(ring, it.copy(hz = hz(q.x), gain = gain(q.y))) } else set(col, gain(q.y)) }
                    // A finger that only wants to scroll past is let go; a mouse takes hold at once.
                    if (f.type == PointerType.Mouse) { f.consume(); hold = ring?.plus(10) ?: col; move(o) } else { val c = awaitTouchSlopOrCancellation(f.id) { c, _ -> c.consume() }; if (c == null) { if (currentEvent.changes.none { it.pressed }) { move(o); end() }; return@awaitEachGesture }; hold = ring?.plus(10) ?: col; app.platform.tick(); move(c.position) }
                    try { drag(f.id) { c -> c.consume(); move(c.position) } } finally { hold = -1; end() } } }.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll) { val c = e.changes.first(); if (c.isConsumed || !e.keyboardModifiers.isCtrlPressed) continue; val i = SoundSettings.HZ.indices.minBy { abs(size.width * log10(SoundSettings.HZ[it] / 20f) / 3f - c.position.x) }; c.consume(); set(i, (now.sliders[i] - c.scrollDelta.y.sign * 0.5f).coerceIn(-12f, 12f)); end() } } } })) {
                tick.intValue; val mid = size.height / 2; val db = mid / 15f; val on = if (s.on) 1f else 0.35f
                for (g in -10..10 step 5) drawLine(p.text.copy(if (g == 0) 0.17f else 0.055f), Offset(0f, mid - g * db), Offset(size.width, mid - g * db)); for (h in SoundSettings.HZ) { val x = size.width * log10(h / 20f) / 3f; drawLine(p.text.copy(0.045f), Offset(x, 0f), Offset(x, size.height)) }
                // The bars run from 40 to 14 000 Hz, on the same scale as the curve.
                val step = size.width * log10(350f) / (3f * soft.size)
                val start = size.width * log10(2f) / 3f
                val spectrum = Brush.verticalGradient(listOf(p.glow.copy(0.68f * on), p.second.copy(0.18f)))
                for (i in soft.indices) {
                    val v = soft[i] * size.height * 0.80f
                    if (!v.isFinite() || v < 1f) continue
                    drawRoundRect(spectrum, Offset(start + i * step, size.height - v), Size(step * 0.62f, v), CornerRadius(step * 0.31f))
                }
                path.reset(); shown.forEachIndexed { i, v -> val x = size.width * i / (shown.size - 1); val y = mid - v.coerceIn(-14f, 14f) * db; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                fill.reset(); fill.addPath(path); fill.lineTo(size.width, mid); fill.lineTo(0f, mid); fill.close(); drawPath(fill, Brush.horizontalGradient(listOf(p.glow.copy(0.30f * on), p.second.copy(0.30f * on))))
                drawPath(path, Brush.horizontalGradient(listOf(p.glow.copy(0.28f * on), p.second.copy(0.28f * on))), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round)); drawPath(path, if (p.dark) Brush.horizontalGradient(listOf(lerp(p.glow, Color.White, 0.45f), lerp(p.second, Color.White, 0.45f))) else p.warm, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round), alpha = on)
                if (edit) { s.sliders.forEachIndexed { i, g -> val c = Offset(size.width * log10(SoundSettings.HZ[i] / 20f) / 3f, mid - g * db); val big = hold == i || focus == i; if (big) { drawCircle(p.glow.copy(0.30f), 19.dp.toPx(), c); drawLine(p.text.copy(0.35f), Offset(c.x, 0f), Offset(c.x, size.height)) }; val q = (if (big) 8.5f else 6f).dp.toPx(); drawCircle(Color.Black.copy(0.22f), q + 1.dp.toPx(), c + Offset(0f, 1.5.dp.toPx())); drawCircle(Color.White, q, c); drawCircle(p.warm, q * 0.5f, c) }
                    s.parametric.forEachIndexed { i, b -> if (b.type.ordinal < 3) { val c = Offset(size.width * log10(b.hz / 20f) / 3f, mid - b.gain * db); drawCircle(Color.White, (if (hold == i + 10) 11 else 9).dp.toPx(), c, style = Stroke(2.5.dp.toPx())); drawCircle(p.accent, 3.dp.toPx(), c) } } }
            }
            // The remote and the keyboard go from point to point; up and down lift and lower.
            if (edit) SoundSettings.HZ.forEachIndexed { i, h -> val g = s.sliders[i]; val w = wide * 0.1003f; Box(Modifier.padding(start = (wide * (log10(h / 20f) / 3f) - w / 2).coerceIn(0.dp, wide - w)).width(w).fillMaxHeight().onFocusChanged { if (it.isFocused) focus = i else if (focus == i) focus = -1 }.onPreviewKeyEvent { e -> val v = when (e.key) { Key.PageUp, Key.Equals, Key.ChannelUp -> 1f; Key.PageDown, Key.Minus, Key.ChannelDown -> -1f; Key.DirectionUp -> if ((!tv || grip) && now.sliders[i] < 12f) 1f else 0f; Key.DirectionDown -> if ((!tv || grip) && now.sliders[i] > -12f) -1f else 0f; else -> 0f }
                // A remote only passes by until OK takes hold of a point.
                if (tv && (e.key == Key.DirectionCenter || e.key == Key.Enter)) { if (e.type == KeyEventType.KeyUp) grip = !grip; true } else if (tv && grip && v == 0f && (e.key == Key.DirectionUp || e.key == Key.DirectionDown)) true else if (v != 0f) { if (e.type == KeyEventType.KeyDown) { set(i, (now.sliders[i] + v).coerceIn(-12f, 12f)); end() }; true } else false }.spotted().focusable()
                .semantics { contentDescription = tr("{0} hertz", tone(h)); progressBarRangeInfo = ProgressBarRangeInfo(g, -12f..12f); setProgress { set(i, it); end(); true } }) }
            val at = if (hold >= 0) hold else focus; if (at >= 0) { val b = s.parametric.getOrNull(at - 10); val hz = b?.hz ?: SoundSettings.HZ[at.coerceAtMost(9)]; val g = b?.gain ?: s.sliders[at.coerceAtMost(9)]; Box(Modifier.align(Alignment.TopCenter).padding(9.dp).clip(CircleShape).background(Color.Black.copy(0.62f)).padding(horizontal = 13.dp, vertical = 6.dp)) { T("${tone(hz)} Hz   %+.1f dB".format(g) + (if (!tv) "" else "   " + if (grip) tr("OK: done") else tr("OK, then up and down")), Type.item.copy(fontSize = 13.sp, fontFeatureSettings = "tnum"), color = Color.White) } }
        }
        Layout({ SoundSettings.HZ.forEach { T(tone(it), Type.tag.copy(letterSpacing = 0.sp), color = p.faint) } }, Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { }) { l, c -> val x = l.map { it.measure(Constraints()) }; layout(c.maxWidth, x.maxOf { it.height }) { x.forEachIndexed { i, q -> q.place((c.maxWidth * log10(SoundSettings.HZ[i] / 20f) / 3f - q.width / 2f).roundToInt().coerceIn(0, (c.maxWidth - q.width).coerceAtLeast(0)), 0) } } }
    }
}

/** The ready-made curves, each with its own drawing: what one does is seen before it is heard. */
@Composable private fun Curves(s: SoundSettings, side: Dp, pick: (List<Float>) -> Unit) { val p = paint; val l = Presets.equaliser.entries.toList(); val at = l.indexOfFirst { it.value == s.sliders }; val st = rememberLazyListState(); val sh = RoundedCornerShape(22.dp)
    LaunchedEffect(at) { if (at >= 0 && st.layoutInfo.visibleItemsInfo.let { v -> v.isNotEmpty() && v.none { it.index == at && it.offset >= 0 && it.offset + it.size <= st.layoutInfo.viewportEndOffset } }) st.animateScrollToItem(at) }
    LazyRow(Modifier.padding(vertical = 10.dp).focusGroup().grab(st, true), st, PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(9.dp)) { items(l.size) { i -> val on = i == at; val lit = animateFloatAsState(if (on) 1f else 0f, tween(220), label = "curve"); val v = l[i].value
        Column(Modifier.width(104.dp).tap(sh, role = Role.RadioButton, label = tr(l[i].key)) { pick(v) }.semantics { selected = on }.pane(sh, lit.value).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Canvas(Modifier.fillMaxWidth().height(34.dp)) { val mid = size.height / 2; val k = mid / 7f
                fun x(n: Int) = size.width * n / (v.size - 1)
                fun y(n: Int) = mid - v[n].coerceIn(-6.5f, 6.5f) * k
                val a = Path().apply { moveTo(0f, y(0)); for (n in 1 until v.size) { val h = (x(n) + x(n - 1)) / 2; cubicTo(h, y(n - 1), h, y(n), x(n), y(n)) } }
                val f = Path().apply { addPath(a); lineTo(size.width, mid); lineTo(0f, mid); close() }; drawLine(p.text.copy(0.14f), Offset(0f, mid), Offset(size.width, mid)); drawPath(f, Brush.horizontalGradient(listOf(p.glow.copy(0.34f), p.second.copy(0.34f)))); drawPath(a, if (on) SolidColor(p.text) else SolidColor(p.text.copy(0.62f)), style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            Spacer(Modifier.height(7.dp)); T(tr(l[i].key), Type.item.copy(fontSize = 13.5.sp)) } } } }

/** Ten faders of glass. A hand may sweep across all of them in one movement and draws the curve as it goes. */
@Composable private fun Faders(s: SoundSettings, change: (Int, Float) -> Unit, done: () -> Unit, flat: () -> Unit) { val p = paint; val app = LocalApp.current; val n = SoundSettings.HZ.size; val set by rememberUpdatedState(change); val end by rememberUpdatedState(done); var hold by remember { mutableIntStateOf(-1) }; var over by remember { mutableIntStateOf(-1) }
    val v = s.sliders.mapIndexed { i, g -> animateFloatAsState(g, if (hold >= 0) spring(1f, 5000f) else spring(0.78f, 380f), label = "fader") }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).pane(RoundedCornerShape(28.dp)).padding(horizontal = 10.dp, vertical = 14.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { T(tr("10-band EQ"), Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), Modifier.weight(1f)); if (s.sliders.any { it != 0f }) Pill(tr("Flat"), Icons.Rounded.RestartAlt, onClick = flat) else Spacer(Modifier.height(36.dp)) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics { }) { s.sliders.forEachIndexed { i, g -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { T(if (g == 0f) "0" else "%+.0f".format(g), Type.small.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"), color = if (i == hold) p.text else if (g == 0f) p.faint else p.accent) } } }
        Canvas(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(176.dp).semantics { contentDescription = tr("Ten faders") }.pointerInput(Unit) {
            val pad = 13.dp.toPx()
            fun at(x: Float) = (x / size.width * n).toInt().coerceIn(0, n - 1)
            fun gain(y: Float) = ((size.height / 2f - y) / (size.height / 2f - pad).coerceAtLeast(1f) * 12f).coerceIn(-12f, 12f).let { if (abs(it) < 0.6f) 0f else (it * 2).roundToInt() / 2f }
            awaitEachGesture { val f = awaitFirstDown(); f.consume(); var i = at(f.position.x); hold = i; app.platform.tick(); set(i, gain(f.position.y))
                try { drag(f.id) { c -> c.consume(); val to = at(c.position.x); val g = gain(c.position.y); val w = if (to >= i) 1 else -1; while (i != to) { i += w; set(i, g) }; hold = i; set(i, g) } } finally { hold = -1; end() } } }
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); over = if (e.type == PointerEventType.Exit || e.changes.first().type != PointerType.Mouse) -1 else (e.changes.first().position.x / size.width * n).toInt().coerceIn(0, n - 1) } } }) {
            val cell = size.width / n; val w = min(cell * 0.56f, 30.dp.toPx()); val pad = 13.dp.toPx(); val mid = size.height / 2; val r = CornerRadius(w / 2); val on = if (s.on) 1f else 0.4f
            for (i in 0 until n) { val x = cell * (i + 0.5f); val big = i == hold; val y = mid - v[i].value.coerceIn(-12f, 12f) / 12f * (mid - pad); val c = lerp(p.glow, p.second, i / (n - 1f)); val o = Offset(x - w / 2, 0f)
                drawRoundRect(p.text.copy(if (i == over || big) 0.15f else 0.085f), o, Size(w, size.height), r); drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) 0.20f else 0.8f), Color.Transparent, Color.White.copy(if (p.dark) 0.08f else 0.4f))), o, Size(w, size.height), r, style = Stroke(1.dp.toPx()))
                val span = abs(y - mid)
                if (span >= 0.5f && w > 0f) drawRoundRect(
                    Brush.verticalGradient(listOf(lerp(c, Color.White, if (p.dark) 0.25f else 0f).copy(0.95f * on), c.copy(0.55f * on)), min(y, mid), max(y, mid) + 1f),
                    Offset(o.x, min(y, mid)), Size(w, span), CornerRadius(min(w, span) / 2f)
                )
                drawLine(p.text.copy(0.22f), Offset(x - w * 0.22f, mid), Offset(x + w * 0.22f, mid), 1.5.dp.toPx(), StrokeCap.Round)
                val tw = w + (if (big) 9 else 5).dp.toPx(); val th = (if (big) 17 else 14).dp.toPx(); val q = Offset(x - tw / 2, y - th / 2); for (k in 3 downTo 1) drawRoundRect(Color.Black.copy(0.07f), q + Offset(0f, k * 1.1.dp.toPx()), Size(tw, th), CornerRadius(th / 2)); drawRoundRect(Brush.verticalGradient(listOf(Color.White, if (p.dark) Color(0xFFE6E8EF) else lerp(p.card, p.text, .09f)), q.y, q.y + th), q, Size(tw, th), CornerRadius(th / 2)); drawLine(Color(0xFF14161A).copy(0.35f), Offset(x - tw * 0.18f, y), Offset(x + tw * 0.18f, y), 1.6.dp.toPx(), StrokeCap.Round) } }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) { SoundSettings.HZ.forEach { h -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { T(tone(h), Type.tag.copy(letterSpacing = 0.sp), color = p.soft) } } }
    } }
private fun tone(hz: Float) = if (hz >= 1000) "%.1fk".format(java.util.Locale.ROOT, hz / 1000).replace(".0k", "k") else "${hz.roundToInt()}"

/** A dial of dark or bright metal in a ring of light. Turned with a finger or the mouse, sideways or upwards; two quick touches bring it back. */
@Composable
private fun Dial(name: String, about: String, value: Float, from: Float, modifier: Modifier, done: () -> Unit, change: (Float) -> Unit) { val p = paint; val app = LocalApp.current; val now by rememberUpdatedState(value); val set by rememberUpdatedState(change); val end by rememberUpdatedState(done); var hold by remember { mutableStateOf(false) }; var focus by remember { mutableStateOf(false) }
    val v = animateFloatAsState(value, if (hold) spring(1f, 6000f) else spring(0.8f, 420f), label = "dial"); val lit = animateFloatAsState(if (hold || focus) 1f else 0f, tween(180), label = "dial2"); fun snapped(x: Float) = x.coerceIn(from, 1f).let { if (abs(it) < 0.025f) 0f else it }
    Column(modifier.semantics(true) { contentDescription = "$name. $about"; progressBarRangeInfo = ProgressBarRangeInfo(value, from..1f); setProgress { set(it.coerceIn(from, 1f)); end(); true } }.onFocusChanged { focus = it.isFocused }.onPreviewKeyEvent { e -> val k = when (e.key) { Key.DirectionLeft, Key.Minus -> -0.05f; Key.DirectionRight, Key.Equals -> 0.05f; else -> 0f }; if (k != 0f) { if (e.type == KeyEventType.KeyDown) { set(snapped(now + k)); end() }; true } else false }.spotted().focusable()
        .pointerInput(Unit) { var last = 0L; awaitEachGesture { val f = awaitFirstDown(); var raw = now; val whole = 190.dp.toPx() / (1f - from)
            if (f.type == PointerType.Mouse) f.consume(); val c = if (f.type == PointerType.Mouse) awaitTouchSlopOrCancellation(f.id) { c, _ -> c.consume() } else awaitHorizontalTouchSlopOrCancellation(f.id) { c, _ -> c.consume() }
            if (c == null) { if (currentEvent.changes.none { it.pressed || it.isConsumed }) { if (f.uptimeMillis - last < 420) { app.platform.tick(); set(0f); end(); last = 0 } else last = f.uptimeMillis }; return@awaitEachGesture }
            hold = true; try { drag(f.id) { x -> val m = x.positionChange(); x.consume(); val was = snapped(raw); raw = (raw + (m.x - m.y) / whole).coerceIn(from, 1f); val n = snapped(raw); if (n == 0f && was != 0f) app.platform.tick(); set(n) } } finally { hold = false; end() } } }
        .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll && (focus || e.keyboardModifiers.isCtrlPressed)) { val c = e.changes.first(); c.consume(); set(snapped(now - c.scrollDelta.y.sign * 0.04f)); end() } } } }.padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(86.dp)) { val w = 5.dp.toPx(); val r = size.width / 2 - w; val c = center; val x = v.value.coerceIn(from, 1f); val rect = Offset(c.x - r, c.y - r); val z = Size(r * 2, r * 2); val zero = if (from < 0) 135f else 0f; val share = (x - from) / (1f - from) * 270f
            drawArc(p.text.copy(0.12f), 135f, 270f, false, rect, z, style = Stroke(w, cap = StrokeCap.Round)); val a = min(zero, share); val l = abs(share - zero)
            if (l > 0.5f) { drawArc(p.glow.copy(0.22f + 0.2f * lit.value), 135f + a, l, false, rect, z, style = Stroke(w * 2.4f, cap = StrokeCap.Round)); drawArc(if (p.dark) Brush.linearGradient(listOf(lerp(p.glow, Color.White, 0.35f), lerp(p.second, Color.White, 0.35f))) else p.warm, 135f + a, l, false, rect, z, style = Stroke(w, cap = StrokeCap.Round)) }
            val k = r * 0.70f; drawCircle(Brush.radialGradient(listOf(Color.Black.copy(if (p.dark) 0.55f else 0.22f), Color.Transparent), c + Offset(0f, 5.dp.toPx()), k * 1.28f), k * 1.28f, c + Offset(0f, 5.dp.toPx()))
            val top = if (p.dark) Color(0xFF4B4A53) else p.card; val low = if (p.dark) Color(0xFF17161B) else lerp(p.card, p.text, .16f); drawCircle(Brush.linearGradient(listOf(top, low), Offset(c.x - k * 0.5f, c.y - k), Offset(c.x + k * 0.5f, c.y + k)), k, c); drawCircle(Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) 0.42f else 1f), Color.Black.copy(if (p.dark) 0.35f else 0.10f)), c.y - k, c.y + k), k - 0.5.dp.toPx(), c, style = Stroke(1.dp.toPx())); drawCircle(Brush.linearGradient(listOf(low, top), Offset(c.x, c.y - k), Offset(c.x, c.y + k)), k * 0.80f, c, alpha = 0.55f)
            val g = (135f + share) * PI.toFloat() / 180; val dir = Offset(cos(g), sin(g)); drawLine(if (p.dark) Color.White else p.accent, c + dir * (k * 0.48f), c + dir * (k * 0.86f), 3.2.dp.toPx(), StrokeCap.Round); if (focus) drawCircle(p.text, k + 2.dp.toPx(), c, style = Stroke(1.5.dp.toPx())) }
        T(name, Type.item.copy(fontSize = 14.sp)); T(if (from < 0 && value != 0f) "%+d %%".format((value * 100).roundToInt()) else if (value == 0f) tr("Off") else "${(value * 100).roundToInt()} %", Type.small.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"), color = if (value == 0f) p.faint else p.accent) } }

@Composable
private fun BandView(b: EqBand, move: (EqBand) -> Unit, done: () -> Unit, remove: () -> Unit) { val change = { x: EqBand -> move(x); done() }
    val menu = LocalMenu.current; val names = listOf(tr("Bell"), tr("Low shelf"), tr("High shelf"), tr("Low pass"), tr("High pass"))
    Column(Modifier.padding(vertical = 6.dp).pane(RoundedCornerShape(28.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Pill(names[b.type.ordinal], Icons.Rounded.UnfoldMore) { menu(Menu.Pick(tr("Shape"), names, b.type.ordinal) { change(b.copy(type = BandType.entries[it])) }) }; Spacer(Modifier.weight(1f)); RoundB(Icons.Rounded.Close, tr("Remove the band"), 40.dp, 20.dp, paint.soft, onClick = remove) }
        Knob(tr("Frequency"), tr("{0} Hz", b.hz.roundToInt()), log10(b.hz), log10(20f)..log10(20_000f), step = 0.05f) { change(b.copy(hz = 10f.pow(it))) }
        if (b.type.ordinal < 3) Knob(tr("Gain"), "%+.1f dB".format(b.gain), b.gain, -15f..15f, 0f, 0.5f) { change(b.copy(gain = it)) }
        Knob("Q", "%.2f".format(b.q), b.q, 0.2f..8f, step = 0.1f) { change(b.copy(q = it)) }
    }
}

@Composable
fun HeadphonePicker(close: () -> Unit) {
    val app = LocalApp.current; var q by remember { mutableStateOf("") }; val all = load("autoeq", 24 * 60) { AutoEq.all() }; val sc = rememberCoroutineScope(); var busy by remember { mutableStateOf<String?>(null) }; val p = paint
    Column(Modifier.fillMaxHeight()) {
        Column(Modifier.padding(horizontal = 24.dp)) { T(tr("Your headphones"), Type.head, Modifier.padding(vertical = 8.dp)); Field(q, tr("Brand or model"), Modifier.fillMaxWidth()) { q = it }; Spacer(Modifier.height(10.dp)) }
        when (val s = all.state.value) {
            Load.Busy -> Busy(); is Load.Failed -> Sorry(s.why) { all.again() }
            is Load.Done -> { val words = q.lowercase().split(' ').filter { it.isNotEmpty() }; val hits = remember(q, s.v) { s.v.asSequence().filter { x -> val n = x.name.lowercase(); words.all { it in n } }.take(80).toList() }
                Rows(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) { items(hits.size) { i -> val h = hits[i]
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).tap(RoundedCornerShape(14.dp), sink = 0.98f) { busy = h.path; sc.launch { runCatching { AutoEq.load(h) }.also { ensureActive() }.onSuccess { c -> app.library.sound { it.copy(headphones = c, on = true) }; app.library.keepCurve(c); app.say(tr("Tuned to {0}", h.name)); close() }.onFailure { app.say(tr("That didn't load")); busy = null } } }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(h.name, Type.item); T(tr("Measured by {0}", h.by), Type.small, color = p.soft) }; if (busy == h.path) CircularProgressIndicator(Modifier.size(20.dp), p.accent, strokeWidth = 2.dp) } }
                    if (hits.isEmpty()) item { Sorry(tr("Nobody has measured these yet"), Icons.Rounded.HeadsetOff, null) } } }
        }
    }
}

/** Rows on a card keep their distance from its edge themselves, so that the lit field of the remote fills the whole row. */
val LocalInset = staticCompositionLocalOf { 2.dp }
@Composable private fun inset() = LocalInset.current
