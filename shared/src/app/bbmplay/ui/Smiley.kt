package app.bbmplay.ui

import app.bbmplay.data.tr
import app.bbmplay.data.word
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import kotlinx.coroutines.*
import java.time.LocalTime
import kotlin.math.*

/** The part of the day by the device's own clock, which needs no network. It changes by itself while the page is open. */
enum class Daytime(private val said: String) { Morning(word("Good morning")), Afternoon(word("Good afternoon")), Evening(word("Good evening")), Night(word("Good night"));
    val words get() = tr(said)
    companion object { fun at(hour: Int) = when (hour) { in 5..11 -> Morning; in 12..16 -> Afternoon; in 17..20 -> Evening; else -> Night } } }
@Composable fun daytime(): Daytime { if (LocalStill.current) return Daytime.Evening; val t = remember { mutableStateOf(Daytime.at(LocalTime.now().hour)) }; LaunchedEffect(Unit) { while (true) { t.value = Daytime.at(LocalTime.now().hour); delay(15_000) } }; return t.value }

/** Where the face looks, and what it does. All of it moves on springs. */
private class Mien { val yaw = Animatable(0f); val pitch = Animatable(0f); val roll = Animatable(0f); val open = Animatable(0f); val tongue = Animatable(0f); val joy = Animatable(0f); val lid = Animatable(0f); val wink = Animatable(0f); val wide = Animatable(1f); val beam = Animatable(0f); val wag = Animatable(0f); val hop = Animatable(0f); val gear = Animatable(0f); val lift = Animatable(0f); val glint = Animatable(0f); val turn = Animatable(0f); val mug = Mug() }

private val Daytime?.prop get() = when (this) { Daytime.Morning -> Prop.Sun; Daytime.Afternoon -> Prop.Shades; Daytime.Evening -> Prop.Headphones; Daytime.Night -> Prop.Moon; null -> Prop.None }

/** A round, glossy little face that greets by the time of [day]: rosy with the sun behind it, in sunglasses, with headphones, or asleep under the moon. It blinks and looks about now and then, follows a finger or the mouse, and changes its mood with each touch. [pose]: 0 quiet, 1 tongue, 2 smile, and anything between for pictures. */
@Composable fun Smiley(size: Dp, modifier: Modifier = Modifier, day: Daytime? = null, pose: Float? = null) { val app = LocalApp.current; val still = LocalStill.current; val tv = LocalForm.current == Form.Tv; val m = remember { Mien() }; val restLid = if (day == Daytime.Night) 1f else 0f; val restJoy = if (day == Daytime.Morning) 1f else 0f; val sc = rememberCoroutineScope(); var turn by remember { mutableIntStateOf(0) }; var act by remember { mutableStateOf<Job?>(null) }
    // On a television the page's first button gets the remote, not the face; from there it is one step up.
    val spot = LocalSpot.current
    suspend fun look(x: Float, y: Float) = coroutineScope { launch { m.yaw.animateTo(x, spring(0.55f, 130f)) }; launch { m.pitch.animateTo(y, spring(0.55f, 130f)) } }
    // Three touches make a round: the tongue comes out and stays, then a beaming smile, then the face as it always is. A new touch takes over from wherever the last movement was.
    var mood by rememberSaveable { mutableIntStateOf(0) }; val names = listOf(tr("Quiet face"), tr("Tongue out"), tr("Big smile"))
    fun touch() { mood = (mood + 1) % 3; app.platform.tick(); val side = if (turn++ % 2 == 0) 1f else -1f; act?.cancel(); act = sc.launch { coroutineScope {
        // The ball gives under the finger and springs back.
        launch { m.wide.animateTo(if (mood == 1) 0.86f else 0.91f, tween(70)); m.wide.animateTo(1f, spring(0.26f, 380f)) }
        // Awake, with the sunglasses pushed up, for as long as it plays.
        if (mood > 0) { launch { m.lid.animateTo(0f, tween(120)) }; launch { m.lift.animateTo(1f, spring(0.55f, 260f)) } } else launch { m.lift.animateTo(0f, spring(0.6f, 260f)) }
        when (mood) {
            1 -> { launch { m.beam.animateTo(0f, tween(160)) }; launch { m.joy.animateTo(0.55f, spring(0.7f, 420f)) }; launch { m.open.animateTo(0.92f, spring(0.48f, 380f)) }; launch { look(0.22f * side, -0.06f) }; launch { m.wink.animateTo(1f, spring(0.7f, 420f)) }
                launch { delay(80); m.tongue.animateTo(1.12f, spring(0.40f, 240f)); m.tongue.animateTo(1f, spring(0.5f, 160f)) }; launch { delay(80); m.wag.animateTo(0.9f * side, spring(0.4f, 200f)); repeat(2) { m.wag.animateTo(-0.7f * side, spring(0.55f, 190f)); m.wag.animateTo(0.7f * side, spring(0.55f, 190f)) }; m.wag.animateTo(0.25f * side, spring(0.4f, 110f)) }
                m.roll.animateTo(12f * side, spring(0.35f, 170f)); m.roll.animateTo(7f * side, spring(0.5f, 90f)) }
            2 -> { launch { m.tongue.animateTo(0f, spring(1f, 420f)) }; launch { m.wag.animateTo(0f, tween(160)) }; launch { m.wink.animateTo(0f, tween(150)) }; launch { delay(70); m.beam.animateTo(1f, spring(0.42f, 260f)) }; launch { m.joy.animateTo(1f, spring(0.6f, 420f)) }; launch { delay(60); m.open.animateTo(0.60f, spring(0.45f, 300f)) }; launch { look(0f, -0.10f); look(0f, 0f) }
                launch { m.hop.animateTo(1f, tween(170, easing = FastOutSlowInEasing)); m.hop.animateTo(0f, spring(0.38f, 340f)) }; m.roll.animateTo(-5f * side, spring(0.5f, 200f)); m.roll.animateTo(0f, spring(0.35f, 130f)) }
            else -> { launch { m.tongue.animateTo(0f, spring(1f, 400f)) }; launch { m.wag.animateTo(0f, tween(160)) }; launch { m.wink.animateTo(0f, tween(180)) }; launch { m.beam.animateTo(0f, spring(1f, 260f)) }; launch { m.joy.animateTo(restJoy, tween(300)) }; launch { m.open.animateTo(0f, spring(0.85f, 200f)) }; launch { look(0f, 0f) }; launch { m.lid.animateTo(1f, tween(90)); m.lid.animateTo(restLid, tween(200)) }; m.roll.animateTo(0f, spring(0.45f, 130f)) } } } } }
    // Back on this page, the face is as it was left.
    LaunchedEffect(Unit) { if (mood > 0 && pose == null) { m.open.snapTo(if (mood == 1) 0.92f else 0.60f); m.tongue.snapTo(if (mood == 1) 1f else 0f); m.wink.snapTo(if (mood == 1) 1f else 0f); m.joy.snapTo(if (mood == 1) 0.55f else 1f); m.beam.snapTo(if (mood == 2) 1f else 0f); m.roll.snapTo(if (mood == 1) 7f else 0f); m.lift.snapTo(1f) } }
    if (pose != null) LaunchedEffect(pose, day) { val g = pose.coerceAtMost(1f); val s = (pose - 1f).coerceIn(0f, 1f); m.open.snapTo(0.92f * g - 0.32f * s); m.tongue.snapTo(g * (1 - s)); m.wink.snapTo(g * (1 - s)); m.joy.snapTo(if (g == 0f) restJoy else 0.55f * g + 0.45f * s); m.beam.snapTo(s); m.roll.snapTo(7f * g * (1 - s)); m.yaw.snapTo(0.2f * g * (1 - s)); m.lid.snapTo(if (g == 0f) restLid else 0f); m.lift.snapTo(g); m.gear.snapTo(1f) }
    else if (still) LaunchedEffect(day) { m.gear.snapTo(1f); if (mood == 0) { m.lid.snapTo(restLid); m.joy.snapTo(restJoy) } }
    else LaunchedEffect(day) { val asleep = day == Daytime.Night
        // What belongs to the hour comes in on a spring, and the face settles to it.
        launch { m.turn.snapTo(0f); m.gear.snapTo(0f); delay(180); launch { if (day == Daytime.Morning) m.turn.animateTo(90f, tween(1600, easing = FastOutSlowInEasing)) }; m.gear.animateTo(1f, spring(0.52f, 150f)) }
        if (mood == 0) { launch { m.lid.animateTo(restLid, tween(500)) }; if (day != null) launch { m.joy.animateTo(restJoy, tween(400)) } }
        delay(700); if (mood == 0 && act?.isActive != true) when (day) { Daytime.Afternoon -> { m.glint.snapTo(0f); m.glint.animateTo(1f, tween(800)) }; Daytime.Night, Daytime.Morning -> {}; else -> { m.joy.animateTo(1f, tween(160)); delay(600); if (mood == 0) m.joy.animateTo(0f, tween(260)) } }
        // Then something small every few seconds, never all the time.
        // On a television it greets and then rests: from the sofa nobody looks for it, and the remote has the chip to itself.
        if (tv) return@LaunchedEffect
        while (true) { delay((3200L..7200L).random()); if (act?.isActive == true) continue
            if (mood == 0) when (day) {
                Daytime.Night -> { m.turn.snapTo(0f); m.turn.animateTo(360f, tween(2600, easing = LinearEasing)); m.turn.snapTo(0f); continue }
                Daytime.Afternoon -> { m.glint.snapTo(0f); m.glint.animateTo(1f, tween(800)); continue }
                Daytime.Morning -> { m.joy.animateTo(0.2f, tween(160)); look((-22..22).random() / 100f, -0.06f); delay(700); if (act?.isActive != true) look(0f, 0f); if (mood == 0) m.joy.animateTo(1f, tween(180)); continue }
                Daytime.Evening -> if ((0..2).random() == 0) { repeat(2) { m.roll.animateTo(6f, tween(260)); m.roll.animateTo(-6f, tween(260)) }; if (act?.isActive != true) m.roll.animateTo(0f, tween(220)); continue }
                null -> {} }
            m.lid.animateTo(1f, tween(70)); m.lid.animateTo(if (asleep && mood == 0) 1f else 0f, tween(130)); if ((0..2).random() == 0) { look((-22..22).random() / 100f, (-10..12).random() / 100f); delay(900); if (act?.isActive != true) look(0f, 0f) } } }
    val watch = if (tv || still) Modifier else Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.firstOrNull() ?: continue; val away = e.type == PointerEventType.Exit || e.type == PointerEventType.Release; val x = if (away) 0f else ((c.position.x / this.size.width - 0.5f) * 0.7f).coerceIn(-0.4f, 0.4f); val y = if (away) 0f else ((c.position.y / this.size.height - 0.5f) * 0.6f).coerceIn(-0.35f, 0.35f); if (act?.isActive != true) sc.launch { look(x, y) } } } }
    Canvas(modifier.size(size).then(if (tv) Modifier.focusProperties { canFocus = spot?.value != null } else Modifier).then(watch).tap(CircleShape, sink = 0.92f, grow = 1.08f, label = tr("Change the face")) { touch() }.semantics { contentDescription = tr("Smiley"); stateDescription = names[mood] }) { val g = m.mug; g.yaw = m.yaw.value; g.pitch = m.pitch.value; g.roll = m.roll.value; g.wide = m.wide.value; g.hop = m.hop.value; g.lid = m.lid.value; g.wink = m.wink.value; g.open = m.open.value; g.beam = m.beam.value; g.tongue = m.tongue.value; g.wag = m.wag.value; g.turn = m.turn.value
        g.merry = ((m.joy.value - 0.6f) * 2.5f).coerceIn(0f, 1f); g.blush = 0.30f + 0.70f * m.joy.value; g.prop = day.prop; g.gear = m.gear.value; g.lift = m.lift.value; g.glint = m.glint.value
        val r = this.size.minDimension * 0.385f; emoji(g, Offset(this.size.width * 0.47f, this.size.height * 0.55f), r) } }
