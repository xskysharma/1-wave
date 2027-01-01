package app.bbmplay.ui

import app.bbmplay.data.tr
import app.bbmplay.data.word
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

internal val AGAIN get() = tr("Try again")
/** How long to wait before a page is asked for again. It grows only while the line seems to be there and the page still doesn't come. */
private var patience = 4_000L
private suspend fun reachable() = withContext(Dispatchers.IO) { runCatching { java.net.InetAddress.getByName("music.youtube.com") }.isSuccess }

/** In the place of a page that needs the internet: what still plays, and the page itself as soon as the line is back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun Offline(modifier: Modifier, again: () -> Unit) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val retry by rememberUpdatedState(again); val awake = LocalAwake.current
    if (awake) LaunchedEffect(Unit) { while (true) { delay(patience); if (reachable()) { patience = (patience * 2).coerceAtMost(60_000); retry() } else patience = 4_000 } }
    Column(modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(p.high), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.CloudOff, 38.dp, p.accent) }
        T(tr("You're offline"), Type.head, Modifier.padding(top = 18.dp), align = TextAlign.Center)
        T(tr("This page opens by itself once you're back online."), Type.body, Modifier.padding(top = 6.dp).widthIn(max = 420.dp), p.soft, 3, align = TextAlign.Center)
        FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(10.dp)) {
            if (d.downloads.isNotEmpty()) Pill(tr("Play my downloads"), Icons.Rounded.PlayArrow, true) { app.player.play(app.library.data.value.downloads.values.sortedByDescending { it.at }.map { it.track }, 0, word("Downloads")) }
            Pill(AGAIN) { patience = 4_000; again() } } } }
