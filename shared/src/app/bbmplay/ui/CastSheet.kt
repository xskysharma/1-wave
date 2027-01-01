package app.bbmplay.ui

import app.bbmplay.data.tr
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.cast.CastDevice
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** A television is where music is sent to, not where it is sent from. */
internal val Bbm.casts get() = platform.form != Form.Tv
private val CastDevice.sign get() = if (group) Icons.Rounded.Speakers else if (screen) Icons.Rounded.Tv else Icons.Rounded.Speaker
private val Bbm.thisDevice get() = if (platform.form == Form.Desk) tr("This computer") else tr("This phone")
/** Where the music sounds, in a few words. */
internal val Bbm.sounding get() = cast.joining?.let { tr("Connecting…") } ?: cast.on?.name ?: thisDevice

/** The devices at home that can play the music, and the volume of the one that does. */
data object CastSheet : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val c = app.cast; val on = c.on; var late by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { c.look(true); onDispose { c.look(false) } }
    LaunchedEffect(Unit) { delay(7000); late = true }
    Column(Modifier.roll().padding(horizontal = 16.dp).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(tr("Play on"), Type.head, Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics { heading() })
        Spot(if (app.platform.form == Form.Desk) Icons.Rounded.Laptop else Icons.Rounded.Phone, app.thisDevice, if (on == null) tr("Playing here") else tr("Bring the music back"), on == null && c.joining == null, false) { if (on != null || c.joining != null) c.back(); close() }
        c.devices.forEach { d -> key(d.id) { val mine = on?.id == d.id; val busy = c.joining?.id == d.id || mine && c.lost
            Spot(d.sign, d.name, if (mine && c.lost) tr("Reconnecting…") else if (busy) tr("Connecting…") else if (mine) tr("Playing there") else if (d.group) tr("Speaker group") else d.model.ifBlank { "Google Cast" }, mine, busy) { if (!mine) c.connect(d) } } }
        if (c.devices.isEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { if (!late) { Turning(22.dp); Spacer(Modifier.width(16.dp)) }
            T(if (late) (if (app.platform.form == Form.Desk) tr("No device found yet. Chromecast, Google TV and Nest devices show up here when they are on and on the same Wi-Fi as this computer.") else tr("No device found yet. Chromecast, Google TV and Nest devices show up here when they are on and on the same Wi-Fi as this phone.")) else tr("Looking for devices on your Wi-Fi…"), Type.small, color = p.soft, lines = 4) }
        if (on != null) { val v = c.level
            if (c.fixed) T(tr("Set the volume on {0} itself.", on.name), Type.small, Modifier.padding(horizontal = 8.dp), p.soft, 2)
            else if (v != null) { val n = (v * 100).roundToInt(); FatSlide(v, tr("Volume of {0}", on.name), if (n == 0) tr("Muted") else "$n%", if (n == 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, Modifier.fillMaxWidth()) { app.player.volume(it) } }
            T(if (app.platform.form == Form.Desk) tr("The music goes there from this computer, so keep it on and on this Wi-Fi. Studio sound and crossfade work only here.") else tr("The music goes there from this phone, so keep it on and on this Wi-Fi. Studio sound and crossfade work only here."), Type.small, Modifier.padding(horizontal = 8.dp), p.soft, 4) }
    } } }

@Composable private fun Turning(size: Dp) { val still = LocalStill.current; val a = if (still) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "seek").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "seek")
    Ring(0.28f, size, paint.accent, Modifier.graphicsLayer { rotationZ = a.value }) }

@Composable private fun Spot(sign: ImageVector, name: String, about: String, on: Boolean, busy: Boolean, go: () -> Unit) { val p = paint; val sh = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().tap(sh, sink = 0.98f, label = name, onClick = go).semantics { selected = on; stateDescription = about }.softCard(sh, on).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(p.text.copy(0.10f)), contentAlignment = Alignment.Center) { Ic(sign, 22.dp) }; Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { T(name, Type.item); T(about, Type.small, color = p.soft) }
        if (busy) Turning(24.dp) else if (on) Ic(Icons.Rounded.Check, 22.dp, p.accent) } }

/** While another device plays: which one. A touch leads to the list. */
@Composable internal fun CastLine() { val app = LocalApp.current; val menu = LocalMenu.current; val c = app.cast; val d = c.on ?: c.joining ?: return; val white = Color.White.copy(0.85f)
    Row(Modifier.padding(horizontal = 4.dp).height(32.dp).widthIn(max = 220.dp).tap(CircleShape, label = tr("Playing on {0}", d.name)) { menu(CastSheet) }.clip(CircleShape).background(Color.Black.copy(0.34f)).background(Color.White.copy(0.10f)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Cast, 15.dp, white); Spacer(Modifier.width(6.dp)); T(if (c.lost) tr("Reconnecting…") else if (c.joining != null) tr("Connecting…") else d.name, Type.small.copy(fontSize = 12.sp), color = white) } }
