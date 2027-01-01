package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.draw.shadow as deepShadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*

/** The corners of the app. Buttons, chips and fields of one line are pills (CircleShape); everything else takes one of these. */
object Corner { val tiny = 8.dp; val small = 12.dp; val medium = 16.dp; val card = 24.dp; val sheet = 28.dp }

/** The corner of the set that lies nearest. Badges below 7 dp and shapes that grow with a window stay as they are. */
fun corner(asked: Dp): Dp = when { asked < 7.dp || asked > 36.dp || !asked.isSpecified -> asked; asked < 10.dp -> Corner.tiny; asked < 15.dp -> Corner.small; asked < 19.dp -> Corner.medium; asked < 27.dp -> Corner.card; else -> Corner.sheet }

/**
 * Within this package this stands in front of Compose's function of the same name, so that every corner in the app comes from the set above.
 * A file that wants another one imports androidx.compose.foundation.shape.RoundedCornerShape by its full name.
 */
fun RoundedCornerShape(size: Dp): RoundedCornerShape = RoundedCornerShape(CornerSize(corner(size)))

/** A card: one flat colour and a hairline. No shadow, no sheen; its colour and its line are measured against the page, so that it stands out in every theme. */
@Composable internal fun Modifier.raisedCard(shape: Shape): Modifier = softCard(shape)
/** A card that is a key. On a television the ring of the remote lies around it and is not cut off by it. */
@Composable internal fun Modifier.keyCard(shape: Shape, grow: Float = 1f, label: String? = null, go: () -> Unit): Modifier = if (LocalForm.current == app.bbmplay.Form.Tv) tap(shape, grow = grow, label = label, onClick = go).raisedCard(shape) else raisedCard(shape).tap(shape, grow = grow, label = label, onClick = go)

/** Depth, only where it says "press here": the button that starts the music. One soft shadow and light on its upper half; none on a slow device or on true black. */
@Composable internal fun Modifier.lifted(shape: Shape = CircleShape): Modifier = if (LocalApp.current.light || paint.pure) this else shadow(6.dp, shape, clip = false).drawWithCache {
    val o = shape.createOutline(size, layoutDirection, this); val light = Brush.verticalGradient(0f to Color.White.copy(0.22f), 0.55f to Color.Transparent); onDrawWithContent { drawContent(); drawOutline(o, light) } }

/** In front of Compose's function of the same name, too: where drawing has to be cheap, on every television, nothing casts a shadow. */
@Composable internal fun Modifier.shadow(elevation: Dp, shape: Shape = RectangleShape, clip: Boolean = elevation > 0.dp, ambientColor: Color = DefaultShadowColor, spotColor: Color = DefaultShadowColor): Modifier = if (LocalApp.current.light) (if (clip) clip(shape) else this) else deepShadow(elevation, shape, clip, ambientColor, spotColor)
