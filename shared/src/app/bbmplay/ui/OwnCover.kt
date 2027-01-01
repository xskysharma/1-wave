package app.bbmplay.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.*

/** The user's own picture at the head of an opened playlist. Only here does it move, and only while it is seen: a page full of moving pictures would cost battery and smoothness. */
@Composable internal fun OwnCover(art: String, size: Dp) { val app = LocalApp.current; val tv = LocalForm.current == Form.Tv; val r = RoundedCornerShape(26.dp); val motion = app.library.data.collectAsState().value.settings.motion
    val file by produceState<java.io.File?>(null, art) { value = withContext(Dispatchers.IO) { OwnCovers.moving(art) } }
    Box(Modifier.size(size).then(if (tv || app.light) Modifier else Modifier.shadow(26.dp, r, spotColor = Color.Black))) { Art(art, Modifier.fillMaxSize(), r, 900)
        val f = file; if (f != null && motion && !tv && !app.light && !LocalStill.current && LocalAwake.current) app.platform.Moving(f, Modifier.fillMaxSize().clip(r).border(1.dp, Color.White.copy(0.12f), r)) } }

internal fun choosePicture(app: Bbm, id: String) = app.platform.pickPicture { p -> app.scope.launch { try { val art = withContext(Dispatchers.IO) { p.open().use { OwnCovers.keep(java.io.File(app.platform.dir, OwnCovers.DIR), it, app.platform::still) } }; app.library.picture(id, art) }
    catch (e: CancellationException) { throw e } catch (e: java.io.IOException) { app.say(e.message ?: tr("The picture can't be opened")) } catch (e: Exception) { app.say(tr("The picture can't be opened")) } } }
