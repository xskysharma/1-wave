package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.*
import kotlinx.coroutines.*
import kotlin.math.*

/** A sheet that brings its own content. */
interface OwnSheet : Menu { @Composable fun ColumnScope.Body(close: () -> Unit) }

// ---- rows for the settings
@Composable private fun Way(name: String, about: String, i: ImageVector, go: () -> Unit) = Row(Modifier.fillMaxWidth().found(name).tap(RoundedCornerShape(16.dp), sink = 0.985f, onClick = go).padding(vertical = 14.dp, horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) { Lens(i, 36.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(name, Type.item, lines = 2); T(about, Type.small, color = paint.soft, lines = 3) }; Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, paint.faint) }
/** Which words are shown: those that are sung, those and their meaning, or the meaning alone. */
private val Tongues get() = listOf(tr("Original"), tr("Original and translation"), tr("Translation only"))
private fun tongue(s: Settings) = if (!s.translate) 0 else if (s.translateOnly) 2 else 1
private fun speak(app: Bbm, i: Int) = app.library.settings { it.copy(translate = i > 0, translateOnly = i == 2) }
@Composable fun LyricsRows() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val codes = Translate.Languages
    Choice(tr("Translate lyrics"), Tongues, tongue(s), tr("The original, its meaning under each line, or the translation alone. The words of the song are sent to Google Translate")) { i -> speak(app, i) }
    if (s.translate) Choice(tr("Translate into"), codes.map { it.second }, codes.indexOfFirst { it.first == Translate.target(s.translateTo, s.language ?: app.platform.language) }) { i -> app.library.settings { it.copy(translateTo = codes[i].first) } }
    if (LocalForm.current == Form.Phone) Toggle(tr("Keep the screen on"), tr("While lyrics are open and the song plays"), s.lyricsAwake) { app.library.settings { it.copy(lyricsAwake = !it.lyricsAwake) } } }
@Composable fun SkipRow() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings
    Toggle(tr("Skip talking in music videos"), tr("Jumps over intros, adverts and other parts without music that SponsorBlock volunteers have marked"), s.skipTalk) { app.library.settings { it.copy(skipTalk = !it.skipTalk) } } }
@Composable fun KeepLikedRow() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings
    Toggle(tr("Download liked songs"), tr("The ones you have and every song you like from now on"), s.keepLiked) { app.library.settings { it.copy(keepLiked = !it.keepLiked) } } }
@Composable fun DiaryRow() { val app = LocalApp.current; val menu = LocalMenu.current; val x = app.extras
    Way("ListenBrainz", x.trouble?.takeIf { x.diary != null } ?: x.diary?.let { tr("Connected as {0}", it) } ?: tr("Keep your listening history in an open diary"), Icons.Rounded.History) { menu(DiarySheet) } }
@Composable fun ProxyRow() { val app = LocalApp.current; val menu = LocalMenu.current; Way(tr("Proxy"), app.extras.proxy?.plain ?: tr("Off"), Icons.Rounded.TravelExplore) { menu(ProxySheet) } }

data object DiarySheet : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val x = app.extras; val sc = rememberCoroutineScope(); val s = app.library.data.value.settings
    var token by remember { mutableStateOf("") }; var host by remember { mutableStateOf(s.listenHost) }; var own by remember { mutableStateOf(s.listenHost.isNotEmpty()) }; var say by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }; var left by remember { mutableIntStateOf(0) }; LaunchedEffect(x.trouble) { left = x.listens.left() }
    Column(Modifier.roll().padding(horizontal = 24.dp).padding(bottom = 24.dp)) { T("ListenBrainz", Type.head, Modifier.padding(vertical = 8.dp))
        if (x.diary != null) { T(tr("Connected as {0}. Each song counts once you have heard half of it, or four minutes.", x.diary), Type.body, color = p.soft, lines = 4); if (left > 0) T(tr("{0} waiting to be sent", songCount(left)), Type.small, Modifier.padding(top = 10.dp), p.soft); x.trouble?.let { T(it, Type.small, Modifier.padding(top = 10.dp), p.accent, 3) }; Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Pill(tr("Disconnect"), big = true, modifier = Modifier.weight(1f)) { sc.launch { x.disconnect(); app.say(tr("Disconnected")); close() } }; Pill(tr("Done"), filled = true, big = true, modifier = Modifier.weight(1f)) { close() } } }
        else { T(tr("An open listening history from the MusicBrainz Foundation. While connected, the titles and singers of the songs you hear are sent there, and your profile is public. Your token is on listenbrainz.org under Settings and stays on this device."), Type.body, color = p.soft, lines = 9); Spacer(Modifier.height(14.dp))
            Field(token, tr("User token"), icon = Icons.Rounded.Key, secret = true, action = ImeAction.Done) { token = it }
            if (own) { Spacer(Modifier.height(10.dp)); Field(host, tr("Server address, empty for listenbrainz.org"), icon = Icons.Rounded.Dns, action = ImeAction.Done) { host = it } }
            say?.let { T(it, Type.small, Modifier.padding(top = 10.dp), p.accent, 3) }; Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (LocalForm.current != Form.Tv) Pill(tr("Get token"), big = true, modifier = Modifier.weight(1f)) { app.platform.open("https://listenbrainz.org/settings/") } else if (!own) Pill(tr("Other server"), big = true, modifier = Modifier.weight(1f)) { own = true }
                Pill(tr("Connect"), filled = true, big = true, modifier = Modifier.weight(1f)) { if (token.isBlank()) say = tr("Enter your token first") else if (!busy) { busy = true; say = tr("Connecting…"); sc.launch { try { x.connect(host, token); app.say(tr("Connected")); close() } catch (e: CancellationException) { throw e } catch (e: Exception) { say = if ((e as? HttpError)?.code == 401) tr("This token isn't valid") else plain(e) }; busy = false } } } }
            if (!own && LocalForm.current != Form.Tv) Box(Modifier.padding(top = 8.dp).tap(CircleShape) { own = true }.padding(horizontal = 10.dp, vertical = 8.dp)) { T(tr("Use another server"), Type.small, color = p.soft) } } } } }

data object ProxySheet : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val x = app.extras; var kind by remember { mutableIntStateOf(if (x.proxy?.socks == true) 1 else 0) }; var at by remember { mutableStateOf(x.proxy?.let { "${it.host}:${it.port}" }.orEmpty()) }; var user by remember { mutableStateOf(x.proxy?.user.orEmpty()) }; var pw by remember { mutableStateOf(x.proxy?.password.orEmpty()) }; var say by remember { mutableStateOf<String?>(null) }; val sc = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }
    Column(Modifier.roll().padding(horizontal = 24.dp).padding(bottom = 24.dp)) { T(tr("Proxy"), Type.head, Modifier.padding(vertical = 8.dp)); T(if (LocalForm.current == Form.Desk) tr("Searches, songs, covers and downloads go through it. Your home network is reached directly, and so is live radio with SOCKS5.") else tr("Searches, songs, covers and downloads go through it. Your home network is reached directly."), Type.body, color = p.soft, lines = 5); Spacer(Modifier.height(14.dp))
        Segments(listOf("HTTP", "SOCKS5"), kind, Modifier.fillMaxWidth()) { kind = it }; Spacer(Modifier.height(12.dp)); Field(at, tr("Such as 203.0.113.5:8080"), icon = Icons.Rounded.Dns, action = ImeAction.Next) { at = it }
        if (kind == 0) { Spacer(Modifier.height(10.dp)); Field(user, tr("User, if needed"), icon = Icons.Rounded.Person, action = ImeAction.Next) { user = it }; Spacer(Modifier.height(10.dp)); Field(pw, tr("Password, if needed"), icon = Icons.Rounded.Key, secret = true, action = ImeAction.Done) { pw = it } }
        say?.let { T(it, Type.small, Modifier.padding(top = 10.dp), p.accent, 3) }; Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (x.proxy != null) Pill(tr("Turn off"), big = true, modifier = Modifier.weight(1f)) { x.through(null); app.say(tr("Proxy off")); close() }
            Pill(tr("Connect"), filled = true, big = true, modifier = Modifier.weight(1f)) { val a = ProxyAddress.read((if (kind == 1) "socks5://" else "http://") + at.trim().substringAfter("://"))?.let { if (kind == 0 && user.isNotBlank()) it.copy(user = user.trim(), password = pw) else it }
                if (a == null) say = tr("Enter an address such as 203.0.113.5:8080") else if (!busy) { busy = true; say = tr("Trying it…"); val was = x.proxy; sc.launch { var fine = false
                    try { x.through(a); withTimeout(15_000) { Net.text("https://music.youtube.com/generate_204", tries = 1) }; fine = true; app.say(tr("Connected through the proxy")); close() } catch (e: TimeoutCancellationException) { say = tr("The proxy doesn't answer. Nothing was changed") } catch (e: CancellationException) { throw e } catch (e: Exception) { say = tr("The proxy doesn't work: {0}. Nothing was changed", plain(e)) } finally { if (!fine) x.through(was); busy = false } } } } } } } }

// ---- a part of a song again and again
data class LoopSheet(val t: Track) : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val l by app.player.loop.collectAsState(); val now = rememberPosition(200).value; val mine = l?.takeIf { it.id == t.id }; val a = mine?.a; val b = mine?.b
    @Composable fun Mark(name: String, at: Long?, set: () -> Unit, move: (Long) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(name, Type.item); T(at?.let { "%s.%d".format(java.util.Locale.ROOT, time(it), it / 100 % 10) } ?: tr("Not set"), Type.small, color = p.soft) }
        if (at != null) { Pill("−0.5", modifier = Modifier.semantics { contentDescription = tr("{0} half a second earlier", name) }) { move(at - 500) }; Spacer(Modifier.width(8.dp)); Pill("+0.5", modifier = Modifier.semantics { contentDescription = tr("{0} half a second later", name) }) { move(at + 500) }; Spacer(Modifier.width(8.dp)) }; Pill(tr("Now"), filled = at == null, onClick = set) }
    Column(Modifier.roll().padding(horizontal = 24.dp).padding(bottom = 24.dp)) { T(tr("Repeat a part"), Type.head, Modifier.padding(vertical = 8.dp)); T(if (b != null) tr("{0} to {1} plays again and again", time(a!!), time(b)) else tr("Mark where it starts and where it ends while the song plays"), Type.body, color = p.soft, lines = 3)
        T(time(now), Type.title, Modifier.padding(vertical = 12.dp).align(Alignment.CenterHorizontally))
        Mark(tr("Start"), a, { app.player.loop(app.player.positionMs, b) }) { app.player.loop(it, b) }; if (a != null) Mark(tr("End"), b, { app.player.loop(a, app.player.positionMs) }) { app.player.loop(a, it) }
        Spacer(Modifier.height(16.dp)); Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (mine != null) Pill(tr("Stop repeating"), big = true, modifier = Modifier.weight(1f)) { app.player.loop(null, null); close() }; Pill(tr("Done"), filled = true, big = true, modifier = Modifier.weight(1f)) { if (b == null) app.player.loop(null, null); close() } } } } }
/** Shows that a part is repeated, and ends it. */
@Composable fun LoopSign(modifier: Modifier = Modifier) { val app = LocalApp.current; val l by app.player.loop.collectAsState(); val q by app.player.queue.collectAsState(); val menu = LocalMenu.current; val x = l ?: return; val b = x.b ?: return; val t = q.current?.takeIf { it.id == x.id } ?: return
    Pill("${time(x.a)} – ${time(b)}", Icons.Rounded.Repeat, modifier = modifier.semantics { contentDescription = tr("Repeating a part") }) { menu(LoopSheet(t)) } }

// ---- lyrics
/** The lines in the listener's language, beside those of [l]; null when they aren't wanted or not here yet. */
@Composable fun rememberMeaning(l: Lyrics?): List<String>? { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val to = Translate.target(s.translateTo, s.language ?: app.platform.language); var r by remember(l, to) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(l, to, s.translate) { if (l != null && s.translate && r == null) try { r = withContext(Dispatchers.Default) { Translate.of(l, to) }.lines } catch (e: CancellationException) { throw e } catch (e: Exception) { app.say(Translate.why(e)) } }
    return r?.takeIf { s.translate && it.isNotEmpty() } }
@Composable fun Meaning(l: List<String>?, i: Int, own: String, zoom: Float) { val x = l?.getOrNull(i); if (!x.isNullOrBlank() && x != own) T(x, Type.item.copy(fontSize = (zoom * 0.54f).sp, lineHeight = (zoom * 0.72f).sp, fontWeight = FontWeight.Medium), Modifier.padding(top = 3.dp), Color.White.copy(0.80f), lines = 4) }
/** Translate and share, in the corner of the lyrics. On a television both would only be in the remote's way. */
@Composable fun BoxScope.LyricsCorner(t: Track, l: Lyrics, at: () -> Int) { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val menu = LocalMenu.current; if (LocalForm.current == Form.Tv) return
    Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.End) { LoopSign()
        RoundB(Icons.Rounded.Language, tr("Translation: {0}", Tongues[tongue(s)]), 42.dp, 22.dp, if (s.translate) Color.Black else Color.White, if (s.translate) Color.White.copy(0.92f) else Color.Black.copy(0.34f)) { menu(Menu.Pick(tr("Lyrics"), Tongues, tongue(s)) { i -> speak(app, i); if (i > 0 && !s.translate) app.say(tr("Translated by Google")) }) }
        RoundB(Icons.Rounded.IosShare, tr("Share a lyric card"), 42.dp, 21.dp, Color.White, Color.Black.copy(0.34f)) { menu(CardSheet(t, l, at())) } } }
/** The screen stays on while words run. */
@Composable fun Awake() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val play by app.player.state.collectAsState(); val on = s.lyricsAwake && play.playing && LocalForm.current == Form.Phone
    DisposableEffect(on) { app.platform.awake(on); onDispose { if (on) app.platform.awake(false) } } }

// ---- a verse as a picture
/** [lines] on a picture of 1080 by 1350 points, in the colours of the cover. */
fun lyricCard(lines: List<String>, title: String, artist: String, cover: Painter?, badge: ImageBitmap, tones: Tones?, measure: TextMeasurer, font: FontFamily): ImageBitmap { val w = 1080f; val h = 1350f; val out = ImageBitmap(w.toInt(), h.toInt()); val c = tones ?: Tones(Color(0xFF17171C), Color(0xFF6B4DE6), Color(0xFFC2479B), Color.White); val edge = 84f
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(out), Size(w, h)) {
        drawRect(Brush.linearGradient(listOf(calm(c.glow, 0.13f), calm(c.second, 0.07f), c.deep), Offset.Zero, Offset(w * 0.55f, h))); drawCircle(Brush.radialGradient(listOf(c.glow.copy(0.42f), Color.Transparent), Offset(w * 0.95f, 0f), w * 0.9f), w * 0.9f, Offset(w * 0.95f, 0f))
        fun text(s: String, big: Float, weight: Int, wide: Float, max: Int, high: Float = 1.24f): TextLayoutResult = measure.measure(AnnotatedString(s), TextStyle(Color.White, big.sp, FontWeight(weight), fontFamily = font, lineHeight = (big * high).sp, letterSpacing = (-big * 0.012f).sp), TextOverflow.Ellipsis, true, max, constraints = Constraints(maxWidth = wide.toInt()), layoutDirection = LayoutDirection.Ltr, density = Density(1f))
        val side = 148f; val names = if (cover != null) edge + side + 34f else edge
        if (cover != null) clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset(edge, edge), Size(side, side)), CornerRadius(30f))) }) { translate(edge, edge) { val z = cover.intrinsicSize; val k = if (z.isSpecified && z.minDimension > 0) side / z.minDimension else 1f; val fit = if (z.isSpecified) Size(z.width * k, z.height * k) else Size(side, side); translate((side - fit.width) / 2, (side - fit.height) / 2) { with(cover) { draw(fit) } } } }
        val a = text(title, 42f, 700, w - names - edge, 1); val b = text(artist, 34f, 500, w - names - edge, 1); val y = edge + (side - a.size.height - b.size.height - 6) / 2; drawText(a, topLeft = Offset(names, y)); drawText(b, Color.White.copy(0.78f), Offset(names, y + a.size.height + 6))
        // As large as the space allows: one short line fills the card, eight long ones still fit.
        val top = edge + side + 60; val foot = h - 170f; var big = 92f; fun set() = lines.map { text(it, big, 800, w - edge * 2, 12) }
        fun tall(l: List<TextLayoutResult>) = l.sumOf { it.size.height } + big * 0.36f * (l.size - 1)
        var body = set(); while (big > 34f && tall(body) > foot - top) { big -= 4f; body = set() }
        clipRect(0f, top - 10, w, foot + 14) { var at = top + ((foot - top - tall(body)) / 2).coerceAtLeast(0f); body.forEach { drawText(it, topLeft = Offset(edge, at)); at += it.size.height + big * 0.36f } }
        val m = 62; clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset(edge, h - edge - m), Size(m.toFloat(), m.toFloat())), CornerRadius(17f))) }) { drawImage(badge, dstOffset = IntOffset(edge.toInt(), (h - edge - m).toInt()), dstSize = IntSize(m, m), filterQuality = FilterQuality.High) }
        val name = text("1-wave", 34f, 700, 400f, 1); drawText(name, Color.White.copy(0.92f), Offset(edge + m + 20, h - edge - m + (m - name.size.height) / 2f)) }
    return out }

data class CardSheet(val t: Track, val l: Lyrics, val at: Int) : OwnSheet { @Composable override fun ColumnScope.Body(close: () -> Unit) { val app = LocalApp.current; val p = paint; val ctx = LocalPlatformContext.current; val all = remember(l) { l.lines.map { it.text.trim() }.filter { it.isNotEmpty() } }
    // The line being sung, and the one after it.
    val first = remember(l) { val x = l.lines.take(at.coerceAtLeast(0) + 1).count { it.text.isNotBlank() } - 1; x.coerceIn(0, (all.size - 1).coerceAtLeast(0)) }; var from by remember { mutableIntStateOf(first) }; var to by remember { mutableIntStateOf(min(first + 1, all.lastIndex)) }
    val tones = rememberTones(t.art); val measure = rememberTextMeasurer(); val font = appTypeface(app, app.library.data.value.settings.appFont); val cover by produceState<Painter?>(null, t.art) { value = resolveArt(app, t.art, 544)?.let { a -> (SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(a).size(544).let(app.platform::soft).build()) as? SuccessResult)?.image?.asPainter(ctx) } }
    val card = remember(from, to, tones, cover, font) { if (all.isEmpty()) null else runCatching { lyricCard(all.subList(from, to + 1), t.title, t.artist, cover, app.platform.badge(), tones, measure, font) }.getOrNull() }
    Column(Modifier.padding(bottom = 20.dp)) { T(tr("Share lyrics"), Type.head, Modifier.padding(horizontal = 24.dp, vertical = 6.dp)); if (card != null) Image(card, tr("The card: {0}", all.subList(from, to + 1).joinToString(", ")), Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp).weight(1.2f, false).heightIn(max = 300.dp).aspectRatio(0.8f, true).clip(RoundedCornerShape(18.dp)))
        T(tr("Choose up to eight lines in a row"), Type.small, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), p.soft)
        val st = rememberScrollState(); var place by remember { mutableIntStateOf(-1) }; LaunchedEffect(place) { if (place >= 0) st.scrollTo(place) }
        Column(Modifier.weight(1f, false).heightIn(max = 210.dp).verticalScroll(st).padding(horizontal = 14.dp)) { all.forEachIndexed { i, x -> val on = i in from..to
            Row(Modifier.fillMaxWidth().then(if (i == first) Modifier.placed { if (place < 0) place = (it - 40).coerceAtLeast(0) } else Modifier).tap(RoundedCornerShape(12.dp), sink = 0.99f) { when { from == to && i == from -> {}; i == from -> from++; i == to -> to--; i in from..to -> { from = i; to = i }; i < from && to - i < 8 -> from = i; i > to && i - from < 8 -> to = i; else -> { from = i; to = i } } }.semantics { selected = on }.background(if (on) p.text.copy(0.10f) else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { T(x, Type.body.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), Modifier.weight(1f), if (on) p.text else p.soft, 2); if (on) Ic(Icons.Rounded.Check, 18.dp, p.text) } } }
        val name = remember(t.id) { "1-wave " + t.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40).ifEmpty { "lyrics" } + ".png" }
        Row(Modifier.padding(horizontal = 24.dp).padding(top = 14.dp), Arrangement.spacedBy(12.dp)) { val desk = LocalForm.current == Form.Desk
            if (desk) Pill(tr("Copy"), big = true, modifier = Modifier.weight(1f)) { card?.let { app.say(if (app.platform.copyPicture(it)) tr("Picture copied") else tr("The picture couldn't be copied")) } }
            Pill(if (desk) tr("Save") else tr("Share"), if (desk) null else Icons.Rounded.IosShare, filled = true, big = true, modifier = Modifier.weight(1f)) { card?.let { c -> app.platform.sharePicture(name, c) { ok -> if (!ok) app.say(tr("The picture couldn't be shared")) else if (desk) app.say(tr("Picture saved")) }; close() } } } } } }
private fun Modifier.placed(at: (Int) -> Unit) = onGloballyPositioned { at(it.positionInParent().y.roundToInt()) }
