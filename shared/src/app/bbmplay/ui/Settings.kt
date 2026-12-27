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

/** One subject of the settings, with its sign. */
private class Subject(val id: String, val name: String, val icon: ImageVector, val now: String = "")

/** A sign on a small lens of clear glass, drawn with the same fine line as those of the bar. [on] is on the bright field of what is chosen. */
@Composable internal fun Lens(i: ImageVector, size: Dp = 38.dp, on: Boolean = false, turn: () -> Float = { 0f }) { val p = paint; val dark = p.dark && !on
    Box(Modifier.size(size).drawBehind { val r = this.size.minDimension / 2; val c = center
        for (k in 3 downTo 1) drawCircle(Color.Black.copy(if (dark) 0.10f else 0.035f), r - 0.5.dp.toPx() + k * 0.7.dp.toPx(), c + Offset(0f, k * 0.8.dp.toPx()))
        // The glass: denser at its head, clear in the middle, with light gathered at its foot.
        if (!dark) drawCircle(Color.White.copy(0.92f), r); drawCircle(Brush.verticalGradient(if (dark) if (p.pure) listOf(Color.White.copy(0.34f), Color.White.copy(0.17f), Color.White.copy(0.24f)) else listOf(Color.White.copy(0.26f), Color.White.copy(0.09f), Color.White.copy(0.15f)) else listOf(Color(0xFF1A2030).copy(0.035f), Color(0xFF1A2030).copy(0.115f), Color(0xFF1A2030).copy(0.03f))), r)
        drawCircle(Brush.radialGradient(listOf(lerp(Color.White, p.glow, 0.45f).copy(if (dark) 0.30f else 0.34f), Color.Transparent), Offset(c.x, c.y + r * 0.95f), r * 1.1f), r)
        drawOval(Brush.verticalGradient(listOf(Color.White.copy(if (dark) 0.30f else 0.95f), Color.White.copy(0f)), c.y - r * 0.92f, c.y - r * 0.1f), Offset(c.x - r * 0.68f, c.y - r * 0.92f), Size(r * 1.36f, r * 0.84f))
        val w = 1.1.dp.toPx(); drawCircle(Brush.linearGradient(listOf(Color.White.copy(if (dark) 0.75f else 1f), Color.White.copy(if (dark) 0.10f else 0.5f), Color.White.copy(if (dark) 0.42f else 1f)), Offset(c.x - r * 0.7f, c.y - r * 0.7f), Offset(c.x + r * 0.7f, c.y + r * 0.7f)), r - w / 2, style = Stroke(w)); if (!dark) drawCircle(Color(0xFF14161A).copy(0.09f), r, style = Stroke(0.6.dp.toPx()))
    }, contentAlignment = Alignment.Center) { Ic(i, size * 0.55f, if (on) Color(0xFF131418) else p.text, Modifier.graphicsLayer { rotationZ = turn() }) } }

/** A look, seen before it is chosen: a small screen with a page, its cards and its bar. */
@Composable private fun LookCard(kind: Int, name: String, on: Boolean, modifier: Modifier, pick: () -> Unit) { val p = paint; val sh = RoundedCornerShape(15.dp); val lead = p.accent
    Column(modifier.tap(RoundedCornerShape(18.dp), sink = 0.95f, role = Role.RadioButton, label = name, onClick = pick).semantics { selected = on }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.widthIn(max = 92.dp).fillMaxWidth().aspectRatio(0.66f).clip(sh).border(if (on) 2.5.dp else 1.dp, if (on) lead else p.line, sh)) { val w = size.width; val h = size.height
            fun page(dark: Boolean, black: Boolean) { val ground = if (black) Color.Black else if (dark) Color(0xFF17181F) else Color(0xFFF1F2F7); val ink = if (dark) Color.White else Color(0xFF14161A); drawRect(ground); if (!black) drawCircle(Brush.radialGradient(listOf(Color(0xFFB03AFB).copy(if (dark) 0.55f else 0.34f), Color.Transparent), Offset(w * 0.9f, h * 0.06f), w * 0.9f), w * 0.9f, Offset(w * 0.9f, h * 0.06f))
                drawRoundRect(ink.copy(0.85f), Offset(w * 0.12f, h * 0.12f), Size(w * 0.44f, h * 0.055f), CornerRadius(h)); val card = if (dark) Color.White.copy(if (black) 0.11f else 0.13f) else Color.White
                drawRoundRect(card, Offset(w * 0.12f, h * 0.24f), Size(w * 0.76f, h * 0.25f), CornerRadius(w * 0.09f)); for (k in 0..1) drawRoundRect(card, Offset(w * (0.12f + 0.40f * k), h * 0.53f), Size(w * 0.36f, h * 0.17f), CornerRadius(w * 0.08f)); drawCircle(Color(0xFFB03AFB), w * 0.075f, Offset(w * 0.25f, h * 0.365f)); drawRoundRect(ink.copy(0.35f), Offset(w * 0.38f, h * 0.345f), Size(w * 0.36f, h * 0.035f), CornerRadius(h))
                drawRoundRect(if (dark) Color(0xFF34363F) else Color.White, Offset(w * 0.12f, h * 0.82f), Size(w * 0.76f, h * 0.10f), CornerRadius(h)) }
            when (kind) { 0 -> { page(false, false); clipPath(Path().apply { moveTo(w, 0f); lineTo(w, h); lineTo(0f, h); close() }) { page(true, false) } }; 1 -> page(true, false); 2 -> page(true, true); else -> page(false, false) } }
        Spacer(Modifier.height(9.dp)); T(name, Type.small.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) p.text else p.soft); Spacer(Modifier.height(6.dp))
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (on) lead else Color.Transparent).border(1.5.dp, if (on) lead else p.faint.copy(0.6f), CircleShape), contentAlignment = Alignment.Center) { if (on) Ic(Icons.Rounded.Check, 14.dp, p.onAccent) } } }

/** The settings. On a phone a list of subjects, each with a page of its own; where there is room the subjects stay at the side. */
@Composable
fun SettingsView() { val app = LocalApp.current; val d by app.library.data.collectAsState(); val s = d.settings; val p = paint; val menu = LocalMenu.current; val form = LocalForm.current; val still = LocalStill.current; fun set(f: (Settings) -> Settings) = app.library.settings(f)
    val sc = rememberCoroutineScope(); val both = LocalWide.current
    val subjects = listOfNotNull(Subject("Look", "Appearance", Icons.Rounded.Contrast, Looks[s.look.ordinal]), Subject("Player", "Player and lyrics", Icons.Rounded.Lyrics, s.stage.name.let { if (it == "Vinyl") "Record" else it }), Subject("Sound", "Sound", Icons.Rounded.GraphicEq, s.quality.label),
        if (form == Form.Phone) Subject("Car", "In the car", Icons.Rounded.DirectionsCar, if (app.car) "Connected" else "") else null, Subject("Music", "Music", Icons.Rounded.MusicNote, Regions.firstOrNull { it.first == (s.region ?: app.platform.country) }?.second.orEmpty()), Subject("Downloads", "Downloads", Icons.Rounded.Download, s.downloads.label),
        Subject("Backup", "Backup and privacy", Icons.Rounded.SettingsBackupRestore), Subject("App", "Updates", Icons.Rounded.SystemUpdateAlt, app.updates.found?.let { "${it.version} is here" } ?: app.platform.version))
    var open by app.nav::part; val here = subjects.firstOrNull { it.id == open } ?: if (both) subjects[0] else null
    @Composable fun Group(title: String, foot: String? = null, body: @Composable () -> Unit) { Column(Modifier.widthIn(max = 720.dp + side() * 2).fillMaxWidth().padding(horizontal = side(), vertical = 10.dp)) { T(title, Type.small.copy(fontWeight = FontWeight.SemiBold), Modifier.padding(start = 18.dp, bottom = 8.dp).semantics { heading() }, p.soft); Grouped(radius = 24.dp) { body() }; if (foot != null) T(foot, Type.small, Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp), p.soft, 2) } }
    @Composable fun Go(name: String, about: String?, i: ImageVector, f: () -> Unit) = Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = 0.985f, onClick = f).padding(vertical = 14.dp, horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) { Lens(i, 36.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(name, Type.item); if (about != null) T(about, Type.small, color = p.soft, lines = 3) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint) }
    // One subject: nothing to wade through.
    @Composable fun Body(part: String) { key(part) {
            @Composable fun item(what: @Composable () -> Unit) = what()
            if (part == "Look") {
                item { Group("Theme") { Column(Modifier.padding(horizontal = 16.dp, vertical = 18.dp)) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf(0, 3, 1, 2).forEach { i -> LookCard(i, Looks[i], s.look.ordinal == i, Modifier.weight(1f)) { set { it.copy(look = Look.entries[i]) } } } }
                    if (s.look == Look.Black) T("Dark pixels are switched off on an AMOLED screen", Type.small, Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally), p.soft) } } }
                item { Group("Accent colour", if (s.accent == null) "The colours follow the cover of the song" else null) { BoxWithConstraints(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) { val n = if (maxWidth > 500.dp) 10 else 5; Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) { Accents.indices.chunked(n).forEach { r -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { r.forEach { i -> val c = Accents[i]; val on = s.accent == c; val z by animateDpAsState(if (on) 32.dp else 40.dp, spring(0.6f, 500f), label = "dot"); val ring = c?.let { Color(it) } ?: Color(0xFFB03AFB)
                    Box(Modifier.size(48.dp).tap(CircleShape, label = if (c == null) "From the cover" else "Colour $i") { set { it.copy(accent = c) } }.semantics { selected = on }.drawBehind { if (on) drawCircle(ring, size.minDimension / 2 - 2.5.dp.toPx(), style = Stroke(2.5.dp.toPx())) }, contentAlignment = Alignment.Center) { Box(Modifier.size(z).clip(CircleShape).background(if (c == null) Brush.sweepGradient(listOf(Color(0xFFFF7A45), Color(0xFFE0368C), Color(0xFF5B6CFF), Color(0xFF14B8A6), Color(0xFFFF7A45))) else Brush.verticalGradient(listOf(lerp(ring, Color.White, 0.18f), ring)))) } } } } } } } }
                item { Group("Effects") { if (form != Form.Tv) Toggle("Frosted glass", "Bars let the page shine through", s.glass) { set { it.copy(glass = !it.glass) } }; Toggle("3D touch", if (form == Form.Tv) "What the remote is on lifts and catches the light" else "Buttons, cards and covers tilt under your touch", s.touch3d) { set { it.copy(touch3d = !it.touch3d) } }; Toggle("A kiss for a like", "The little face comes out when you like a song", s.kiss) { set { it.copy(kiss = !it.kiss) } } } }
            }
            if (part == "Player") {
                item { Group("Player") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) { T("Player", Type.item); T("What stands in the middle while a song plays", Type.small, color = p.soft); Spacer(Modifier.height(10.dp)); Segments(listOf("Cover", "Record", "Orbit"), s.stage.ordinal, Modifier.fillMaxWidth()) { i -> set { it.copy(stage = Stage.entries[i]) } } }
                    if (form != Form.Tv) Toggle("Living background", "The cover's colours and a wave of sound move behind the player", s.motion) { set { it.copy(motion = !it.motion) } }
                    if (form == Form.Phone && app.platform.floats) Toggle("Small player when you leave", "A floating window appears while music plays", s.autoFloat) { set { it.copy(autoFloat = !it.autoFloat) } }
                    if (form == Form.Phone && app.platform.floats) Choice("Shape of the small player", listOf("Cover", "Wide", "Lyrics"), s.floatShape) { i -> set { it.copy(floatShape = i) } }
                } }
                if (app.platform.locks) item { Group("Lock screen") { Toggle("Full-screen player", "The cover fills the locked screen while music plays", s.lockPlayer) { set { it.copy(lockPlayer = !it.lockPlayer) }; if (!s.lockPlayer && !app.platform.lockAllowed) app.platform.allowLock() }; if (s.lockPlayer && !app.platform.lockAllowed) Go("Allow it to open", "Turn on Display over other apps for 1-wave", Icons.AutoMirrored.Rounded.OpenInNew) { app.platform.allowLock() } } }
                item { Group("Lyrics") { if (form != Form.Tv) Toggle("Line under the song", "The words being sung, on the player itself", s.playerLyrics) { set { it.copy(playerLyrics = !it.playerLyrics) } }; if (form != Form.Tv) Toggle("Words outside the app", "In the media controls and the notification", s.lockLyrics) { set { it.copy(lockLyrics = !it.lockLyrics) } }; Choice("Punjabi, Hindi and Urdu songs", listOf("Their own letters", "Hinglish", "Both"), s.letters.ordinal) { i -> set { it.copy(letters = Letters.entries[i]) } }; Knob("Size", "${(s.lyricsSize * 100).roundToInt()} %", s.lyricsSize, 0.7f..1.5f, step = 0.05f) { v -> set { it.copy(lyricsSize = round20(v)) } }; Knob("Timing", if (s.lyricsOffset == 0) "As written" else "${if (s.lyricsOffset > 0) "Earlier" else "Later"} by ${abs(s.lyricsOffset)} ms", s.lyricsOffset.toFloat(), -1500f..1500f, 0f, 50f) { v -> set { it.copy(lyricsOffset = (v / 50).roundToInt() * 50) } } } }
            }
            if (part == "Sound") {
                item { Group("Quality") { Go("Studio", app.soundNow()?.let { "Now: $it" } ?: "Your own sound", Icons.Rounded.Tune) { app.nav.go(Page.Studio) }; Choice(if (form == Form.Phone) "Streaming on Wi-Fi" else "Streaming", Quality.entries.map { it.label }, s.quality.ordinal, "Best takes the richest sound that YouTube Music has for a song") { i -> set { it.copy(quality = Quality.entries[i]) } }; if (form == Form.Phone) Choice("Streaming on mobile data", Quality.entries.map { it.label }, s.mobile.ordinal) { i -> set { it.copy(mobile = Quality.entries[i]) } } } }
            }
            if (part == "Car") {
                item { Group("Android Auto") { val names = listOf("As everywhere") + app.sounds(); Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(46.dp).clip(CircleShape).background(if (app.car) p.accent else p.text.copy(0.10f)), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.DirectionsCar, 23.dp, if (app.car) p.onAccent else p.text) }; Spacer(Modifier.width(15.dp)); Column { T(if (app.car) "On your car's screen" else "No car connected", Type.item); T("1-wave notices Android Auto by itself", Type.small, color = p.soft, lines = 2) } }
                    Choice("Sound in the car", names, if (s.carSound.isEmpty()) 0 else names.indexOf(s.carSound).coerceAtLeast(0), "Switches with the car, and back when you leave") { i -> set { it.copy(carSound = if (i == 0) "" else names[i]) } }
                    Toggle("Go on playing in the car", "Starts the last song when the car connects", s.carPlay) { set { it.copy(carPlay = !it.carPlay) } } } }
                item { Group("If 1-wave isn't on the car's screen") { Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { listOf("Open Android Auto in the phone's settings and touch Version ten times", "In its menu, open Developer settings and turn on Unknown sources", "Connect the car again, then choose 1-wave under Customise launcher").forEachIndexed { i, x -> Row { T("${i + 1}", Type.item, Modifier.width(24.dp), p.accent); T(x, Type.body, color = p.soft, lines = 3) } } } } }
            }
            if (part == "Music") {
                item { Group("Your music") { val r = s.region ?: app.platform.country; Choice("Country", Regions.map { it.second }, Regions.indexOfFirst { it.first == r }, "For charts, new releases and radio") { i -> set { it.copy(region = Regions[i].first) }; YtMusic.region = Regions[i].first; forgetPages() }; Toggle("Find missing covers", "Looks up the title of your own file when it has no picture or no singer", s.findCovers) { set { it.copy(findCovers = !it.findCovers) } }; Toggle("Learn what I love", "From what you play, finish, repeat, like and leave. It never leaves this device", s.learns) { set { it.copy(learns = !it.learns) } }; Toggle("Leave out explicit songs", "In stations and endless music", s.hideExplicit) { set { it.copy(hideExplicit = !it.hideExplicit) } }; Go("Your music server", if (s.serverHost.isEmpty()) "Navidrome and other Subsonic servers, lossless" else s.serverHost.substringAfter("://"), Icons.Rounded.Dns) { menu(Menu.ServerMenu) }; if (form != Form.Tv) Go("Bring playlists", "From Spotify, Apple Music, Deezer, Tidal, JioSaavn or a file", Icons.Rounded.FileDownload) { app.nav.go(Page.ImportPage()) } } }
            }
            if (part == "Downloads") {
                item { Group("Storage and quality") { Choice("Quality of downloads", Quality.entries.map { it.label }, s.downloads.ordinal) { i -> set { it.copy(downloads = Quality.entries[i]) } }; if (form == Form.Phone) Toggle("Only on Wi-Fi", "", s.downloadWifi) { set { it.copy(downloadWifi = !it.downloadWifi) } }; run { val menu = LocalMenu.current; val now by produceState("", s.downloadPlace) { value = withContext(Dispatchers.IO) { app.platform.placed(s.downloadPlace).name } }; Go("Where songs are kept", now, Icons.Rounded.Folder) { menu(Menu.Where) } }; Choice("Songs at the same time", listOf("1", "2", "3", "4"), s.downloadMany - 1, "More is quicker on a fast line") { i -> set { it.copy(downloadMany = i + 1) } }; val sizes = listOf(256, 512, 1024, 2048, 5120, 10240); Choice("Remember songs", sizes.map { if (it < 1024) "$it MB" else "${it / 1024} GB" }, sizes.indexOf(s.cacheMb), "Songs you heard play again without the network") { i -> set { it.copy(cacheMb = sizes[i]) } }; var used by remember { mutableStateOf<Long?>(null) }; LaunchedEffect(Unit) { used = withContext(Dispatchers.IO) { app.songs.size } }; Go("Empty the memory", used?.let { "${it shr 20} MB in use" }, Icons.Rounded.CleaningServices) { app.songs.clear(); used = 0; app.say("Emptied") } } }
            }
            if (part == "Backup") {
                item { Group("Your data") { Go("Forget my listening", "Stations and numbers start afresh. Likes and playlists stay", Icons.Rounded.History) { menu(Menu.Quick("Forget my listening?", "Likes and playlists stay", acts = listOf(QuickAct(Icons.Rounded.Close, "Keep it") { }, QuickAct(Icons.Rounded.DeleteOutline, "Forget it all") { app.library.clearHistory(); app.say("Forgotten") }))) }; if (form != Form.Tv) { Go("Save a backup", "Likes, playlists, listening and settings in one file", Icons.Rounded.Save) { app.platform.saveText("1-wave backup.json", app.library.export()) { ok -> app.say(if (ok) "Backup saved" else "The backup wasn't saved") } }; Go("Bring a backup back", "Adds to what is here and removes nothing", Icons.Rounded.SettingsBackupRestore) { app.platform.pickText { t -> runCatching { app.library.import(t) }.onSuccess { app.say("Done: $it added") }.onFailure { app.say("This isn't a 1-wave backup") } } } }  } }
            }
            if (part == "App") {
                item { val u = app.updates; Column(Modifier.widthIn(max = 720.dp + side() * 2).fillMaxWidth()) { if (u.found != null) UpdateRow(Modifier.padding(horizontal = side(), vertical = 8.dp))
                    Group("New versions", "Every file is checked before it is installed, and your library stays") { if (u.found == null) Go("Check now", u.note ?: "You have ${app.platform.version}", Icons.Rounded.SystemUpdateAlt) { sc.launch { u.look(false) } }
                        Toggle("Look for them by itself", if (form == Form.Desk) "At the start and every few hours" else "At the start and twice a day, also when the app is closed", s.updates) { set { it.copy(updates = !it.updates) } }
                        Toggle("Download in the background", if (form == Form.Phone) "On Wi-Fi. You only have to touch Install" else "You only have to choose Install", s.updateLoad) { set { it.copy(updateLoad = !it.updateLoad) } } } } }
            }
    } }
    @Composable fun Detail(x: Subject, modifier: Modifier) = key(x.id) { Rows(modifier, contentPadding = pads()) { item { PageTop(x.name, !both) }; item { Column { Body(x.id) } } } }
    // Not named: the seams between the rows leave out the signs.
    @Composable fun Row1(x: Subject, last: Boolean) = Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = 0.985f, label = x.name) { open = x.id }.height(60.dp).padding(start = 13.dp, end = 13.dp), verticalAlignment = Alignment.CenterVertically) { Lens(x.icon); Spacer(Modifier.width(14.dp))
        Row(Modifier.weight(1f).fillMaxHeight().drawBehind { if (!last) drawRect(p.line, Offset(0f, size.height - 1f), Size(size.width + 13.dp.toPx(), 1f)) }, verticalAlignment = Alignment.CenterVertically) { T(x.name, Type.item, Modifier.weight(1f)); if (x.now.isNotEmpty()) T(x.now, Type.body, Modifier.widthIn(max = 130.dp), p.soft); Spacer(Modifier.width(4.dp)); Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 21.dp, p.faint) } }
    val jump = remember { mutableStateOf<Pair<Int, Long>?>(null) }; val going = remember { mutableStateOf(false) }
    if (both) Row(Modifier.fillMaxSize()) { val edge = side(); val sh = CircleShape
        Column(Modifier.width(if (form == Form.Tv) 292.dp else 300.dp).fillMaxHeight().then(rememberScrollState().let { Modifier.grab(it).verticalScroll(it) }).padding(pads()).padding(start = edge)) { T("Settings", Type.title, Modifier.padding(vertical = 10.dp, horizontal = 4.dp).semantics { heading() }); if (app.updates.found != null) UpdateRow(Modifier.padding(bottom = 10.dp), slim = true); if (form != Form.Tv) AboutRow(Modifier.padding(bottom = 12.dp), slim = true) else Row(Modifier.fillMaxWidth().tap(sh, label = "About 1-wave") { app.nav.go(Page.About) }.padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) { Logo(30.dp); Spacer(Modifier.width(13.dp)); T("About 1-wave", Type.item) }
            Column(Modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) { subjects.forEach { x -> val on = x === here; val z by animateFloatAsState(if (on) 1f else 0f, spring(0.8f, 500f), label = "chosen"); Row(Modifier.fillMaxWidth().tap(sh, sink = 0.98f, role = Role.Tab, label = x.name) { open = x.id; jump.value = subjects.indexOf(x) to System.nanoTime() }.semantics { selected = on }.drawBehind { if (z > 0.01f) { val k = CornerRadius(size.height / 2); for (n in 3 downTo 1) drawRoundRect(Color.Black.copy(0.06f * z), Offset(0f, n * 1.2.dp.toPx()), size, k); drawRoundRect(Brush.verticalGradient(listOf(Color.White, if (p.dark) Color(0xFFE4E4EC) else Color(0xFFF6F7FA))), cornerRadius = k, alpha = z.coerceIn(0f, 1f)) } }.padding(horizontal = 9.dp, vertical = if (form == Form.Tv) 5.dp else 7.dp), verticalAlignment = Alignment.CenterVertically) { Lens(x.icon, 34.dp, on); Spacer(Modifier.width(13.dp)); T(x.name, Type.item, Modifier.weight(1f), if (on) Color(0xFF131418) else p.text) } } } }
        // With a mouse or a finger all of it is one page: whoever goes on moving comes to the next section, and the list at the side keeps up. A remote has one section at a time.
        if (form != Form.Tv) { val st = rememberLazyListState(subjects.indexOf(here).coerceAtLeast(0))
            // The section that has reached the upper third is the one that is read; at the very end it is the last.
            LaunchedEffect(st) { snapshotFlow { if (!st.isScrollInProgress) null else if (!st.canScrollForward) subjects.lastIndex else { val i = st.layoutInfo; val line = i.viewportStartOffset + (i.viewportEndOffset - i.viewportStartOffset) / 3; i.visibleItemsInfo.lastOrNull { it.offset <= line }?.index ?: 0 } }.collect { i -> if (i != null && !going.value) subjects.getOrNull(i)?.let { open = it.id } } }
            LaunchedEffect(jump.value) { val i = jump.value?.first ?: return@LaunchedEffect; going.value = true; try { if (still) st.scrollToItem(i) else st.animateScrollToItem(i) } finally { going.value = false } }
            Rows(Modifier.weight(1f).fillMaxHeight(), st, pads()) { items(subjects.size, key = { subjects[it].id }) { i -> Column(if (i == subjects.lastIndex) Modifier.fillParentMaxHeight(0.6f) else Modifier.padding(bottom = 18.dp)) { PageTop(subjects[i].name, false); Body(subjects[i].id) } } } }
        else AnimatedContent(here!!.id, Modifier.weight(1f).fillMaxHeight(), transitionSpec = { if (still) EnterTransition.None togetherWith ExitTransition.None else (fadeIn(tween(160)) + slideInVertically(spring(1f, 600f)) { it / 40 }) togetherWith fadeOut(tween(60)) }, label = "subject") { id -> Detail(subjects.first { it.id == id }, Modifier.fillMaxSize()) } }
    else { OnBack(here != null) { open = "" }; val list = rememberLazyListState()
        AnimatedContent(here?.id.orEmpty(), Modifier.fillMaxSize().sweep(steps = false) { w -> w < 0 && app.nav.back() }, transitionSpec = { if (still) EnterTransition.None togetherWith ExitTransition.None else { val w = if (targetState.isEmpty()) -1 else 1; (slideInHorizontally(spring(0.95f, 420f)) { (if (w > 0) it else it / 4) * w } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(spring(1f, 420f)) { -(if (w > 0) it / 4 else it) * w } + fadeOut(tween(180))) } }, label = "subject") { id -> val x = subjects.firstOrNull { it.id == id }
            if (x != null) Detail(x, Modifier.fillMaxSize()) else Rows(Modifier.fillMaxSize(), list, pads()) { item { PageTop("Settings") }; if (app.updates.found != null) item { UpdateRow(Modifier.padding(horizontal = side(), vertical = 6.dp)) }; item { AboutRow(Modifier.padding(horizontal = side(), vertical = 8.dp)) }
                val sets = listOf(listOf("Look", "Player", "Sound"), listOf("Car", "Music", "Downloads"), listOf("Backup", "App")).map { l -> subjects.filter { it.id in l } }
                items(sets.size) { i -> Column(Modifier.padding(horizontal = side(), vertical = 9.dp).fillMaxWidth().pane(RoundedCornerShape(24.dp))) { sets[i].forEachIndexed { k, y -> Row1(y, k == sets[i].lastIndex) } } } } } } }
