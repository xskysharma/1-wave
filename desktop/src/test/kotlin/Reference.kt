package app.bbmplay

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import dev.chrisbanes.haze.*

/** Two columns of covers with their titles, and the bar where it lies in the reference picture. */
@Composable internal fun Reference(app: Bbm, covers: List<String>, plain: Boolean = false, ground: Color? = null, photo: String? = null) = CompositionLocalProvider(LocalApp provides app) { BbmTheme(app, Form.Phone, false, null, false) { val p = if (ground != null) paint.copy(ground = ground) else paint; val haze = remember { HazeState() }
    CompositionLocalProvider(LocalHaze provides haze, LocalMenu provides {}, LocalPaint provides p) { Box(Modifier.fillMaxSize()) {
        if (photo != null) Art(photo, Modifier.fillMaxSize().hazeSource(haze), androidx.compose.ui.graphics.RectangleShape)
        else if (plain) Column(Modifier.fillMaxSize().hazeSource(haze).background(p.ground).padding(horizontal = 24.dp, vertical = 14.dp), Arrangement.spacedBy(13.dp)) { for (x in listOf("Clear listening history", "Reset recommendations and statistics", "Save a backup", "Likes, playlists and settings in one file", "Restore a backup", "Adds to what is here")) T(x, Type.item) }
        else Column(Modifier.requiredHeight(420.dp).offset(y = (-76).dp).hazeSource(haze).background(p.ground)) { for (r in 0..1) { Row { for (c in 0..1) Column(Modifier.weight(1f)) { Art(covers[r * 2 + c], Modifier.fillMaxWidth().height(if (r == 0) 122.dp else 200.dp), androidx.compose.ui.graphics.RectangleShape)
            Column(Modifier.padding(horizontal = 9.dp)) { T(listOf("Islam Makhachev's", "the audacity to complain")[c], Type.item, color = p.text); T(listOf("EMOTIONAL Comeback", "when he wasn't ready for...")[c], Type.item, color = p.text) } } } } }
        Box(Modifier.align(Alignment.TopCenter).offset(y = 26.dp)) { FootBar(app, remember { Fold(1f, true) }, tabs, Modifier.fillMaxWidth(0.9f)) { k, _ -> MiniPlayer(app, k) } } } } } }

@Composable internal fun Pills(app: Bbm, cover: String) = CompositionLocalProvider(LocalApp provides app) { BbmTheme(app, Form.Phone, false, null, false) { val haze = remember { HazeState() }
    CompositionLocalProvider(LocalHaze provides haze, LocalMenu provides {}) { Box(Modifier.fillMaxSize()) { Art(cover, Modifier.fillMaxSize().hazeSource(haze), androidx.compose.ui.graphics.RectangleShape)
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { Smoked(Modifier.size(170.dp, 130.dp), words = true, corner = 26.dp) { T("A card") }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Smoked(Modifier.size(180.dp, 48.dp), words = true) { T("A pill with words") }; Smoked(Modifier.size(64.dp)) { Ic(Icons.Rounded.PlayArrow, 30.dp) } } } } } } }
