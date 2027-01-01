package app.bbmplay

import app.bbmplay.data.tr
import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.graphics.*
import android.os.*
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import app.bbmplay.audio.Repeat
import app.bbmplay.ui.*
import androidx.compose.ui.graphics.toArgb
import coil3.SingletonImageLoader
import coil3.request.*
import coil3.toBitmap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The song on the home screen, in a shape for every size it can be drawn to. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = later(c)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, options: Bundle) = later(c)
    /** Android may freeze the app once a broadcast is answered: the answer waits until the widget is drawn. */
    private fun later(c: Context) {
        val app = (c.applicationContext as BbmApplication).bbm
        val answer: PendingResult? = goAsync()
        app.scope.launch { try { withTimeoutOrNull(8000) { draw(c.applicationContext, app) } } finally { answer?.finish() } }
    }
    override fun onReceive(c: Context, i: Intent) {
        val a = c.applicationContext as BbmApplication
        when (val what = i.action) {
            "play", "next", "prev" -> if (a.bbm.player.state.value.playing || !wake(a, what)) press(a.bbm, what)
            "back", "ahead", "like", "mix", "again" -> press(a.bbm, what)
            else -> { super.onReceive(c, i); return }
        }
        later(c)
    }

    /** What the widget shows. */
    internal data class Face(
        val title: String, val artist: String, val then: String? = null, val song: Boolean = true, val live: Boolean = false,
        val playing: Boolean = false, val waiting: Boolean = false, val liked: Boolean = false, val mix: Boolean = false, val again: Repeat = Repeat.Off,
        val at: Long = 0, val length: Long = 0,
        /** There is another one to skip to. A station usually plays on its own. */
        val more: Boolean = true,
        /** The accent chosen in the settings. Without one, buttons glow from purple to pink. */
        val accent: Long? = null,
    )
    /** A cover, the same cover as a dark soft light to lie behind the words, and what fills the narrow sizes, where the words lie on the cover itself. */
    internal class Cover(val key: String, val picture: Bitmap, val glow: Bitmap, val under: Bitmap = picture) {
        /** With round corners of its own, for Android 11 and older. */
        val round: Bitmap by lazy { Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888).also { b ->
            val r = b.width * 0.14f; Canvas(b).drawRoundRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), r, r, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }) } }
    }

    companion object {
        private val drawing = Mutex()
        private var cover: Cover? = null
        private var missing: Pair<String, Long>? = null

        /** Follows the player for as long as the app lives. */
        fun follow(c: Context, app: Bbm) = app.scope.launch {
            combine(app.player.queue, app.player.state, app.library.data.map { Triple(it.liked, it.stations, it.settings.accent) }.distinctUntilChanged()) { q, s, (liked, stations, accent) ->
                listOf(q.current, q.upNext.firstOrNull()?.id, q.shuffled, q.repeat, s.playing, s.waiting, s.error, (if (q.current?.live == true) stations else liked).any { it.id == q.current?.id }, q.tracks.size > 1, accent)
            }.distinctUntilChanged().collectLatest {
                draw(c, app)
                // The clock runs by itself in the launcher; only the line needs a push now and then.
                val power = c.getSystemService(PowerManager::class.java)
                while (app.player.state.value.playing && ids(c).isNotEmpty()) { delay(5000); if (power?.isInteractive != false) draw(c, app) }
            }
        }
        private fun ids(c: Context): IntArray = runCatching { AppWidgetManager.getInstance(c)?.getAppWidgetIds(ComponentName(c, Widget::class.java)) }.getOrNull() ?: IntArray(0)

        fun press(app: Bbm, what: String?) {
            val p = app.player; val song = p.queue.value.current
            when (what) {
                "play" -> if (song == null) app.continueListening() else p.toggle()
                "next" -> p.next()
                "prev" -> p.previous()
                "back", "ahead" -> if (song?.live == false) jumpTarget(p.positionMs, p.durationMs, what == "ahead")?.let(p::seek)
                "like" -> song?.let { if (it.live) app.library.station(it) else app.like(it) }
                "mix" -> p.toggleShuffle()
                "again" -> p.cycleRepeat()
            }
        }
        /** Android 17 gives an app in the background neither sound nor focus unless a foreground service is up already, so music that starts here starts in the service. */
        private fun wake(a: BbmApplication, what: String): Boolean {
            if (BuildConfig.TV || a.bbm.player.queue.value.current == null && a.bbm.library.data.value.recent.isEmpty()) return false
            return runCatching { a.startForegroundService(Intent(a, PlayService::class.java).setAction(PlayService.PRESS).putExtra("press", what)) }.getOrNull() != null
        }

        suspend fun draw(c: Context, app: Bbm) = drawing.withLock {
            val ids = ids(c); if (ids.isEmpty()) return@withLock
            val song = app.player.queue.value.current; val name = song?.takeIf { it.live }?.title; val art = song?.art ?: name?.let { "station:$it" }
            if (art == null) cover = null
            // The words change at once. The last cover stays for the moment the next one takes, instead of an empty square in between.
            // One that can't be had, without a network for instance, is asked for again after a minute and not at every stroke of the clock.
            if (art != null && cover?.key != art && (missing?.first != art || SystemClock.elapsedRealtime() - missing!!.second > 60_000)) {
                show(c, app, ids); cover = withTimeoutOrNull(6000) { song?.art?.let { load(c, app, it, name) } } ?: name?.let { station(art, it, null) }
                missing = if (cover == null) art to SystemClock.elapsedRealtime() else null
            }
            show(c, app, ids)
        }
        private fun show(c: Context, app: Bbm, ids: IntArray) {
            val m = AppWidgetManager.getInstance(c) ?: return; val face = face(app)
            for (id in ids) runCatching { m.updateAppWidget(id, views(c, m.getAppWidgetOptions(id), face, cover)) }.onFailure { android.util.Log.w("Widget", "Not drawn", it) }
        }
        private fun face(app: Bbm): Face {
            val q = app.player.queue.value; val s = app.player.state.value; val d = app.library.data.value
            val t = q.current ?: return Face("1-wave", if (d.recent.isEmpty()) tr("Your music, one tap away") else tr("Tap to continue"), song = false, accent = d.settings.accent)
            val length = app.player.durationMs.takeIf { it > 0 } ?: (t.seconds * 1000L)
            return Face(t.title, s.error ?: t.artist, q.upNext.firstOrNull()?.title, live = t.live, playing = s.playing, waiting = s.waiting, liked = (if (t.live) d.stations else d.liked).any { it.id == t.id }, more = !t.live || q.tracks.size > 1, accent = d.settings.accent,
                mix = q.shuffled, again = q.repeat, at = app.player.positionMs.coerceIn(0, length.coerceAtLeast(0)), length = length)
        }

        private suspend fun load(c: Context, app: Bbm, art: String, station: String?): Cover? = try {
            val b = (SingletonImageLoader.get(c).execute(ImageRequest.Builder(c).data(resolveArt(app, art, 480)).size(420).precision(coil3.size.Precision.INEXACT).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()
            b?.let { withContext(Dispatchers.Default) { if (station != null) station(art, station, it) else cover(art, it) } }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

        /** A station's picture is often a tiny mark, or missing: a small one lies on a coloured tile, and without one the tile carries the first letters of the name. */
        internal fun station(key: String, name: String, mark: Bitmap?): Cover {
            if (mark != null && minOf(mark.width, mark.height) >= 200 && !mark.hasAlpha()) return cover(key, mark)
            val n = 420f; val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            // From green over blue to pink: brown and olive look like dirt through glass.
            val hue = 165f + Math.floorMod(name.hashCode(), 180)
            ink.shader = LinearGradient(0f, 0f, n, n, Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.78f)), Color.HSVToColor(floatArrayOf((hue + 30) % 360, 0.75f, 0.42f)), Shader.TileMode.CLAMP)
            val plain = Bitmap.createBitmap(n.toInt(), n.toInt(), Bitmap.Config.ARGB_8888).also { Canvas(it).drawPaint(ink) }; ink.shader = null
            val tile = plain.copy(Bitmap.Config.ARGB_8888, true); val k = Canvas(tile)
            if (mark != null) {
                val side = n * 0.56f; val by = side / maxOf(mark.width, mark.height); val w = mark.width * by / 2; val h = mark.height * by / 2
                // A white mark on nothing gets a dark plate.
                val dot = IntArray(256).also { Bitmap.createScaledBitmap(mark, 16, 16, true).getPixels(it, 0, 16, 0, 0, 16, 16) }.filter { Color.alpha(it) > 128 }; val pale = dot.isNotEmpty() && dot.map { Color.luminance(it) }.average() > 0.7
                ink.color = if (pale) 0xFF17181B.toInt() else Color.WHITE; k.drawRoundRect(n * 0.16f, n * 0.16f, n * 0.84f, n * 0.84f, n * 0.12f, n * 0.12f, ink); k.drawBitmap(mark, null, RectF(n / 2 - w, n / 2 - h, n / 2 + w, n / 2 + h), ink)
            } else {
                val words = name.split(' ', '-', '.', '_').filter { it.firstOrNull()?.isLetterOrDigit() == true }
                fun first(s: String) = String(Character.toChars(s.codePointAt(0)))
                val text = (if (words.size > 1) first(words[0]) + first(words[1]) else words.firstOrNull()?.let(::first) ?: "♪").uppercase()
                ink.color = Color.WHITE; ink.textAlign = android.graphics.Paint.Align.CENTER; ink.typeface = Typeface.DEFAULT_BOLD; ink.textSize = n * 0.4f; k.drawText(text, n / 2, n / 2 - (ink.ascent() + ink.descent()) / 2, ink)
            }
            return Cover(key, shared(tile), shared(glow(plain)), shared(plain))
        }
        internal fun cover(key: String, b: Bitmap): Cover {
            val side = minOf(b.width, b.height); val size = side.coerceAtMost(420)
            val square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            Canvas(square).drawBitmap(b, Rect((b.width - side) / 2, (b.height - side) / 2, (b.width + side) / 2, (b.height + side) / 2), Rect(0, 0, size, size), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            return Cover(key, shared(square), shared(glow(square)))
        }
        /** Shared memory: the same picture goes to the launcher many times and is copied once. */
        private fun shared(b: Bitmap) = if (Build.VERSION.SDK_INT >= 31) runCatching { b.asShared() }.getOrDefault(b) else b

        /** How much of the wallpaper the glass keeps out. */
        internal const val GLASS = 0.74f
        /** The cover without its shapes, as dark glass: clear enough to see the wallpaper, dark enough for white words, over a white one too. */
        internal fun glow(b: Bitmap): Bitmap {
            val n = 24; val small = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, n * 4, n * 4, true), n, n, true)
            var px = IntArray(n * n).also { small.getPixels(it, 0, n, 0, 0, n, n) }
            repeat(3) { for (flat in booleanArrayOf(true, false)) { val from = px; px = IntArray(n * n) { i ->
                val x = i % n; val y = i / n; var r = 0; var g = 0; var l = 0
                for (k in -4..4) { val p = if (flat) from[y * n + (x + k).coerceIn(0, n - 1)] else from[(y + k).coerceIn(0, n - 1) * n + x]; r += Color.red(p); g += Color.green(p); l += Color.blue(p) }
                Color.rgb(r / 9, g / 9, l / 9) } } }
            val hsv = FloatArray(3)
            for (i in px.indices) { Color.colorToHSV(px[i], hsv); hsv[1] = (hsv[1] * 1.25f).coerceAtMost(0.8f); hsv[2] = 0.09f + hsv[2] * 0.27f
                while (Color.luminance(Color.HSVToColor(hsv)) > 0.024f) hsv[2] -= 0.01f
                px[i] = Color.HSVToColor(hsv)
            }
            return Bitmap.createScaledBitmap(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), n * 5, n * 5, true)
        }

        /** The app's own glow, as it looks on a dark page: the glass is dark under every theme. */
        internal fun glowing(accent: Long?): Triple<Int, Int, Int> = glowFor(accent, themePaint(app.bbmplay.data.Look.Dark, true, false, accent)).let { Triple(it.from.toArgb(), it.to.toArgb(), it.ink.toArgb()) }
        private val lights = HashMap<List<Any?>, Bitmap>()
        /** A round button in the accent. The one that plays has a dark collar and glows past its edge, so its picture is a third larger than the button. */
        private fun lit(c: Context, accent: Long?, icon: Int, disc: Int, glow: Boolean): Bitmap = synchronized(lights) { val d = c.resources.displayMetrics.density; if (lights.size > 24) lights.clear(); lights.getOrPut(listOf(accent, icon, disc, glow, d)) {
            val side = (if (glow) Math.round(disc * 1.32f / 2) * 2 else disc) * d; val b = Bitmap.createBitmap(side.toInt(), side.toInt(), Bitmap.Config.ARGB_8888); b.density = c.resources.displayMetrics.densityDpi
            val k = Canvas(b); val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); val m = side / 2; var r = disc * d / 2; val (from, to, on) = glowing(accent)
            fun soft(x: Int, a: Int) = x and 0xFFFFFF or (a shl 24)
            if (glow) {
                ink.shader = RadialGradient(m, m, m, intArrayOf(soft(to, 128), soft(to, 128), soft(to, 45), soft(to, 0)), floatArrayOf(0f, r / m, (1 + r / m) / 2, 1f), Shader.TileMode.CLAMP); k.drawCircle(m, m, m, ink)
                ink.shader = LinearGradient(0f, m - r, 0f, m + r, 0xFF8A8D96.toInt(), 0xFF45474F.toInt(), Shader.TileMode.CLAMP); k.drawCircle(m, m, r, ink)
                r -= d; ink.shader = null; ink.color = 0xFF2B2D33.toInt(); k.drawCircle(m, m, r, ink); r -= 1.5f * d
            }
            ink.shader = LinearGradient(m - r * 0.7f, m - r * 0.9f, m + r * 0.5f, m + r * 0.9f, from, to, Shader.TileMode.CLAMP); k.drawCircle(m, m, r, ink)
            // Light from above, and a bright rim.
            ink.shader = LinearGradient(0f, m - r, 0f, m + r * 0.2f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); k.drawCircle(m, m, r, ink)
            ink.shader = LinearGradient(0f, m - r, 0f, m + r, 0x80FFFFFF.toInt(), 0x14FFFFFF, Shader.TileMode.CLAMP); ink.style = android.graphics.Paint.Style.STROKE; ink.strokeWidth = d; k.drawCircle(m, m, r - d / 2, ink)
            val half = (if (glow) disc * 0.21f else 10f) * d
            c.getDrawable(icon)!!.mutate().apply { setTint(on); setBounds((m - half).toInt(), (m - half).toInt(), (m + half).toInt(), (m + half).toInt()); draw(k) }
            shared(b)
        } }
        private val gleams = HashMap<Triple<Int, Int, Int>, Bitmap>()
        /** Light along the rim that starts in a corner and fades out: upper left, and turned round for lower right. */
        private fun gleam(c: Context, w: Float, h: Float): Bitmap {
            val d = c.resources.displayMetrics.density; val reach = (minOf(96f, w / 2, h / 2) * d).toInt().coerceAtLeast(1); val round = minOf(c.resources.getDimension(R.dimen.widget_round), minOf(w, h) * d / 2)
            return synchronized(gleams) { if (gleams.size > 24) gleams.clear(); gleams.getOrPut(Triple(reach, round.toInt(), d.toInt())) { shared(Bitmap.createBitmap(reach, reach, Bitmap.Config.ARGB_8888).also { b ->
                b.density = c.resources.displayMetrics.densityDpi; val line = 1.2f * d
                Canvas(b).drawRoundRect(line / 2, line / 2, reach * 3f, reach * 3f, round, round, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = line
                    shader = LinearGradient(0f, 0f, reach / 2f, reach / 2f, 0xB3FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP) })
            }) } }
        }

        /** The sizes the launcher shows it in, in dp: upright, on its side, folded and unfolded. */
        internal fun sizes(o: Bundle?): List<SizeF> {
            @Suppress("DEPRECATION") val told = if (Build.VERSION.SDK_INT >= 31) o?.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().filter { it.width > 0 && it.height > 0 }.distinct().take(16) else emptyList()
            if (told.isNotEmpty()) return told
            fun of(k: String) = (o?.getInt(k) ?: 0).toFloat()
            val w = of(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val wide = of(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH); val h = of(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT); val high = of(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            return if (w <= 0 || h <= 0) listOf(SizeF(320f, 180f)) else listOf(SizeF(w, maxOf(h, high)), SizeF(maxOf(w, wide), h)).distinct()
        }
        internal fun views(c: Context, o: Bundle?, f: Face, cover: Cover?): RemoteViews {
            val all = sizes(o)
            if (all.size == 1) return views(c, all[0], f, cover)
            if (Build.VERSION.SDK_INT >= 31) return RemoteViews(all.associateWith { views(c, it, f, cover) })
            return RemoteViews(views(c, all[1], f, cover), views(c, all[0], f, cover))
        }

        internal fun layout(w: Float, h: Float, text: Float = 1f) = when {
            w < 110 && h < 108 -> R.layout.widget_dot
            h < 68 + 40 * text -> R.layout.widget_bar
            w < 230 -> R.layout.widget_square
            w - h >= 136 && h < 190 + 40 * (text - 1) -> R.layout.widget_card
            h < 166 + 50 * (text - 1) -> R.layout.widget_square
            h > w && h - 185 - 42 * text >= w * 0.5f -> R.layout.widget_tall
            else -> R.layout.widget
        }
        /** One size of the widget. Every control has the same name in every layout, and Android passes over the ones a layout doesn't have. */
        internal fun views(c: Context, size: SizeF, f: Face, cover: Cover?): RemoteViews {
            val w = size.width; val h = size.height; val text = c.resources.configuration.fontScale.coerceAtLeast(1f); val kind = layout(w, h, text)
            val v = RemoteViews(c.packageName, kind)
            fun see(id: Int, on: Boolean) = v.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
            fun act(id: Int, what: String) = v.setOnClickPendingIntent(id, PendingIntent.getBroadcast(c, what.hashCode(), Intent(c, Widget::class.java).setAction(what).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            v.setTextViewText(R.id.w_title, f.title); v.setTextViewText(R.id.w_artist, f.artist)
            if (cover != null) v.setImageViewBitmap(R.id.w_art, if (kind == R.layout.widget_square || kind == R.layout.widget_dot) cover.under else if (Build.VERSION.SDK_INT >= 31) cover.picture else cover.round) else v.setImageViewResource(R.id.w_art, R.drawable.ic_badge)
            // The app's own mark has its frame already, and is no picture to write on.
            if (kind == R.layout.widget_square || kind == R.layout.widget_dot) see(R.id.w_art, cover != null) else v.setInt(R.id.w_art, "setBackgroundResource", if (cover == null) 0 else R.drawable.widget_art)
            // Before Android 12 a picture can't be cut to the round corners, so there the ground takes one colour of the cover.
            if (cover == null) v.setImageViewResource(R.id.w_glow, R.drawable.widget_back) else if (Build.VERSION.SDK_INT >= 31) v.setImageViewBitmap(R.id.w_glow, cover.glow) else { v.setImageViewResource(R.id.w_glow, R.drawable.widget_back); v.setInt(R.id.w_glow, "setColorFilter", cover.glow.getPixel(cover.glow.width / 2, cover.glow.height / 2) or 0xFF000000.toInt()) }
            v.setInt(R.id.w_glow, "setImageAlpha", if (cover != null && Build.VERSION.SDK_INT >= 31) (GLASS * 255).toInt() else 255)
            // Low, the words lie near the top of the cover, where the shade is thin otherwise.
            v.setImageViewResource(R.id.w_shade, if (h < 130 && kind == R.layout.widget_square) R.drawable.widget_shade_low else R.drawable.widget_shade)
            see(R.id.w_shade, cover != null)
            see(R.id.w_mark, cover == null && h >= 136 + 34 * text) // The app's mark, where a cover would leave no emptiness.
            val gleam = gleam(c, w, h); v.setImageViewBitmap(R.id.w_gleam, gleam); v.setImageViewBitmap(R.id.w_gleam_end, gleam)
            val disc = when (kind) { R.layout.widget_bar -> 40; R.layout.widget -> 52; R.layout.widget_tall -> 56; else -> 44 }
            v.setImageViewBitmap(R.id.w_play, lit(c, f.accent, if (f.playing) R.drawable.widget_pause else R.drawable.widget_go, disc, true)); v.setContentDescription(R.id.w_play, if (f.playing) tr("Pause") else tr("Play"))
            if (f.live) { v.setImageViewResource(R.id.w_like, if (f.liked) R.drawable.widget_starred else R.drawable.widget_star); v.setContentDescription(R.id.w_like, if (f.liked) tr("Remove from your stations") else tr("Keep this station")) }
            else { v.setImageViewResource(R.id.w_like, if (f.liked) R.drawable.widget_liked else R.drawable.ic_heart); v.setContentDescription(R.id.w_like, if (f.liked) tr("Remove from liked songs") else tr("Like")) }
            if (f.mix) v.setImageViewBitmap(R.id.w_mix, lit(c, f.accent, R.drawable.car_shuffle, 36, false)) else v.setImageViewResource(R.id.w_mix, R.drawable.car_shuffle)
            v.setContentDescription(R.id.w_mix, if (f.mix) tr("Shuffle is on") else tr("Shuffle"))
            if (f.again == Repeat.Off) v.setImageViewResource(R.id.w_again, R.drawable.car_repeat) else v.setImageViewBitmap(R.id.w_again, lit(c, f.accent, if (f.again == Repeat.One) R.drawable.widget_repeat_one else R.drawable.car_repeat, 36, false))
            if (Build.VERSION.SDK_INT >= 31) v.setColorStateList(R.id.w_progress, "setProgressTintList", f.accent?.let { android.content.res.ColorStateList.valueOf(glowing(it).second) })
            v.setContentDescription(R.id.w_again, when (f.again) { Repeat.Off -> tr("Repeat"); Repeat.All -> tr("Repeating all"); Repeat.One -> tr("Repeating one song") })

            // What fits.
            val timed = f.song && !f.live && f.length > 0; val bar = kind == R.layout.widget_bar; val card = kind == R.layout.widget_card
            val beside = w - h // room next to a square cover
            see(R.id.w_like, f.song && (if (bar) w >= if (f.more) 390 else 250 else !card || beside >= 170))
            see(R.id.w_prev, f.song && f.more && if (bar) w >= 270 else w >= 140)
            see(R.id.w_next, f.song && f.more && (!bar || w >= 140))
            see(R.id.w_back, timed && (!card || beside >= 220)); see(R.id.w_ahead, timed && (!card || beside >= 220))
            if (bar) { see(R.id.w_words, w >= 190); see(R.id.w_artist, h >= 28 + 20 * text); v.setInt(R.id.w_row, "setGravity", if (w >= 190) Gravity.CENTER_VERTICAL else Gravity.CENTER) }
            if (kind == R.layout.widget_square) see(R.id.w_artist, h >= 130)
            see(R.id.w_time, timed && (!card || h >= 79 + 40 * text)); see(R.id.w_times, !card || h >= 79 + 60 * text)
            see(R.id.w_mix, f.song && !f.live); see(R.id.w_again, f.song && !f.live)
            // The usual size: what is left for the cover and the words, once there is a row for shuffle and repeat or none.
            val usual = kind == R.layout.widget; val room = if (timed) h - 108 - 15 * text else if (f.live) h - 126 else h - 86; val more = usual && f.song && !f.live && room >= 162; val head = if (more) room - 52 else room
            // A station says that it is on the air, where there is a line to say it on; elsewhere the word goes before the place it comes from.
            val air = f.live && when (kind) { R.layout.widget_card -> h >= 84 + 49 * text; R.layout.widget_square -> h >= 128 + 40 * text; R.layout.widget -> head >= 14 + 66 * text; R.layout.widget_tall -> true; else -> false }
            see(R.id.w_live, air); v.setTextViewText(R.id.w_live, if (f.playing) tr("ON AIR") else tr("LIVE"))
            if (f.live && !air) v.setTextViewText(R.id.w_artist, if (f.artist.isBlank()) tr("Live") else tr("Live • {0}", f.artist))
            // A dial, where a song has its progress.
            see(R.id.w_dial, f.live && (if (card) h >= 110 + 49 * text else true)); if (usual) v.setInt(R.id.w_artist, "setMaxLines", if (f.live && head >= 48 + 66 * text) 2 else 1)
            if (usual) see(R.id.w_more, more)
            // The cover is a square and never takes more than its share of the width.
            val side = if (usual) minOf(head, w * 0.42f) else if (bar) minOf(h - 10, w * 0.26f) else 0f
            if (side > 0) { if (Build.VERSION.SDK_INT >= 31) v.setViewLayoutHeight(R.id.w_art, side, android.util.TypedValue.COMPLEX_UNIT_DIP); v.setInt(R.id.w_art, "setMaxWidth", (side * c.resources.displayMetrics.density).toInt()) }
            if (usual) v.setInt(R.id.w_title, "setMaxLines", if (head >= 72 * text + if (air) 24 + 12 * text else 0f) 2 else 1)
            val then = f.then?.takeIf { f.song && (!usual || more || head >= 94 * text) }
            val next = then?.takeIf { !f.live }?.let { tr("Next: {0}", it) }.orEmpty()
            if (kind == R.layout.widget_tall) see(R.id.w_more, f.song && !f.live)
            v.setTextViewText(if (more) R.id.w_after else R.id.w_then, next); if (usual) see(R.id.w_then, !more && next.isNotEmpty())

            if (timed) {
                v.setProgressBar(R.id.w_progress, 1000, (f.at * 1000 / f.length).toInt(), false); v.setTextViewText(R.id.w_total, android.text.format.DateUtils.formatElapsedTime(f.length / 1000))
                v.setChronometer(R.id.w_elapsed, SystemClock.elapsedRealtime() - f.at, null, f.playing && !f.waiting)
            }
            for ((id, what) in listOf(R.id.w_play to "play", R.id.w_next to "next", R.id.w_prev to "prev", R.id.w_back to "back", R.id.w_ahead to "ahead", R.id.w_like to "like", R.id.w_mix to "mix", R.id.w_again to "again")) act(id, what)
            v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 907, Intent(c, MainActivity::class.java).putExtra("player", f.song), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return v
        }
    }
}
