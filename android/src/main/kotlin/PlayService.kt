package app.bbmplay

import android.app.PendingIntent
import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.*
import app.bbmplay.audio.Repeat
import app.bbmplay.data.*
import app.bbmplay.ui.*
import coil3.SingletonImageLoader
import coil3.request.*
import coil3.toBitmap
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Shows the app's player to Android: notification, lock screen, headsets, watches and cars. */
@OptIn(UnstableApi::class)
class SessionPlayer(private val app: Bbm, private val select: (List<MediaItem>) -> Unit = {}) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val ears = app.scope.launch { combine(app.player.queue, app.player.state, app.verse.line, androidx.compose.runtime.snapshotFlow { app.cast.on to app.cast.level }) { q, s, l, c -> listOf(q, s, l, c) }.collect { invalidateState() } }
    /** While another device plays, Android's volume keys and slider are those of that device. */
    private fun State.Builder.away(cmd: Player.Commands): State.Builder { val v = app.cast.level; if (app.cast.on == null || v == null) return setAvailableCommands(cmd)
        return setAvailableCommands(cmd.buildUpon().addAll(COMMAND_GET_DEVICE_VOLUME, COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS, COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS).build()).setDeviceInfo(DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMaxVolume(STEPS).build()).setDeviceVolume(Math.round(v * STEPS)).setIsDeviceMuted(v == 0f) }
    override fun handleSetDeviceVolume(v: Int, flags: Int) = done { app.player.volume(v / STEPS.toFloat()) }
    override fun handleIncreaseDeviceVolume(flags: Int) = done { app.player.volume((app.player.volume + 1f / STEPS).coerceAtMost(1f)) }
    override fun handleDecreaseDeviceVolume(flags: Int) = done { app.player.volume((app.player.volume - 1f / STEPS).coerceAtLeast(0f)) }
    override fun handleSetDeviceMuted(on: Boolean, flags: Int) = done { if (on != (app.player.volume == 0f)) app.player.mute() }
    override fun getState(): State {
        val q = app.player.queue.value; val s = app.player.state.value; val from = (q.index - 20).coerceAtLeast(0); val near = q.tracks.drop(from).take(80)
        val cmd = Player.Commands.Builder().addAll(COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SET_REPEAT_MODE, COMMAND_SET_SHUFFLE_MODE, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA, COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_RELEASE).build()
        val b = State.Builder().away(cmd).setPlayWhenReady(s.playing, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).setShuffleModeEnabled(q.shuffled).setRepeatMode(when (q.repeat) { Repeat.Off -> REPEAT_MODE_OFF; Repeat.All -> REPEAT_MODE_ALL; Repeat.One -> REPEAT_MODE_ONE })
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build())
        if (near.isEmpty()) return b.setPlaybackState(STATE_IDLE).build()
        val i = (q.index - from).coerceIn(near.indices)
        return b.setPlaylist(near.mapIndexed { k, t -> val dur = if (k == i) app.player.durationMs else t.seconds * 1000L; MediaItemData.Builder("${from + k}:${t.id}").setMediaItem(item(app, t, line = if (k == i) app.verse.line.value else null)).setDurationUs(if (dur > 0 && !t.live) dur * 1000 else C.TIME_UNSET).setIsSeekable(!t.live).build() })
            .setCurrentMediaItemIndex(i).setPlaybackState(if (s.waiting) STATE_BUFFERING else STATE_READY).setContentPositionMs(PositionSupplier { app.player.positionMs }).setContentBufferedPositionMs(PositionSupplier { app.player.bufferedMs }).build()
    }
    private fun done(f: () -> Unit): ListenableFuture<*> { f(); return Futures.immediateVoidFuture() }
    override fun handleSetPlayWhenReady(on: Boolean) = done { if (on) app.player.resume() else app.player.pause() }
    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) = done {
        val item = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: return@done
        if (item.mediaId == app.player.queue.value.current?.id && item.requestMetadata.searchQuery == null) {
            if (startPositionMs > 0) app.player.seek(startPositionMs)
        } else select(listOf(item))
    }
    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>) = done { select(mediaItems) }
    override fun handlePrepare() = done { }
    override fun handleStop() = done { app.player.pause() }
    override fun handleRelease() = done { ears.cancel() }
    override fun handleSetRepeatMode(m: Int) = done { val w = when (m) { REPEAT_MODE_ALL -> Repeat.All; REPEAT_MODE_ONE -> Repeat.One; else -> Repeat.Off }; repeat(3) { if (app.player.queue.value.repeat != w) app.player.cycleRepeat() } }
    override fun handleSetShuffleModeEnabled(on: Boolean) = done { if (on != app.player.queue.value.shuffled) app.player.toggleShuffle() }
    override fun handleSeek(i: Int, ms: Long, cmd: Int) = done { when (cmd) {
        COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> app.player.next(); COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> app.player.previous()
        else -> { val q = app.player.queue.value; val at = (q.index - 20).coerceAtLeast(0) + i; if (at != q.index && i != C.INDEX_UNSET) app.player.jump(at) else app.player.seek(if (ms == C.TIME_UNSET) 0 else ms) } } }
    companion object { private const val STEPS = 25; fun item(app: Bbm, t: Track, prefix: String = "", browse: Boolean = false, line: String? = null): MediaItem = MediaItem.Builder().setMediaId(prefix + t.id).setMediaMetadata(MediaMetadata.Builder().setTitle(if (line == null) t.title else "${t.title} • ${t.artist}").setArtist(line?.ifEmpty { null } ?: t.artist).setAlbumTitle(t.album?.name).setArtworkUri(resolveArt(app, t.art, 1000)?.let(Uri::parse)).setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()).build() }
}

/** The cover in full size for the lock screen and the notification, from the same place as in the app; the app's own mark when a song has none. */
@OptIn(UnstableApi::class)
private class Covers(private val c: Context, private val app: Bbm) : androidx.media3.common.util.BitmapLoader {
    private fun mark() = android.graphics.BitmapFactory.decodeResource(c.resources, R.drawable.ic_badge)
    override fun supportsMimeType(m: String) = m.startsWith("image/")
    override fun decodeBitmap(d: ByteArray): ListenableFuture<Bitmap> = Futures.immediateFuture(android.graphics.BitmapFactory.decodeByteArray(d, 0, d.size) ?: mark())
    override fun loadBitmap(u: Uri): ListenableFuture<Bitmap> { val f = SettableFuture.create<Bitmap>(); app.scope.launch { try { val b = (SingletonImageLoader.get(c).execute(ImageRequest.Builder(c).data(u.toString()).size(1000).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap(); f.set(b ?: mark()) } catch (e: Exception) { f.setException(e) } }; return f }
    /** Without a picture's address there is still something to show. */
    override fun loadBitmapFromMetadata(m: MediaMetadata): ListenableFuture<Bitmap>? = m.artworkUri?.let(::loadBitmap) ?: Futures.immediateFuture(mark())
}

@OptIn(UnstableApi::class)
class PlayService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val app get() = (application as BbmApplication).bbm
    override fun onCreate() {
        super.onCreate(); (application as BbmApplication).service = this; setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_note) }); begin() }
    private var buttons: Job? = null
    private fun begin() { if (session != null) return
        val tree = Tree()
        session = MediaLibrarySession.Builder(this, SessionPlayer(app, tree::start), tree).setBitmapLoader(CacheBitmapLoader(Covers(this, app))).setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("player", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        // Beside play and skip: like, shuffle, repeat, the sound, and more music like this. Android puts as many of them in the bar as fit, the rest behind the dots.
        buttons = app.scope.launch { combine(app.player.queue, app.library.data) { q, d -> listOf(q.current?.let { t -> d.liked.any { it.id == t.id } }, q.shuffled, q.repeat, app.soundNow(), q.current?.live) }.distinctUntilChanged().collect { (on, mix, again, sound, live) ->
            fun b(icon: Int, name: String, cmd: SessionCommand, pic: Int = 0) = CommandButton.Builder(icon).setDisplayName(name).setSessionCommand(cmd).apply { if (pic != 0) setCustomIconResId(pic) }.build()
            session?.setMediaButtonPreferences(ImmutableList.copyOf(listOfNotNull(b(if (on == true) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED, if (on == true) tr("Remove from liked songs") else tr("Like"), LIKE), if (live == true) null else b(CommandButton.ICON_RADIO, tr("More like this"), STATION),
                b(if (mix == true) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF, if (mix == true) tr("Shuffle is on") else tr("Shuffle"), MIX), b(when (again) { Repeat.One -> CommandButton.ICON_REPEAT_ONE; Repeat.All -> CommandButton.ICON_REPEAT_ALL; else -> CommandButton.ICON_REPEAT_OFF }, tr("Repeat"), AGAIN), b(CommandButton.ICON_UNDEFINED, tr("Sound: {0}", sound?.let { tr(it) } ?: tr("own")), SOUND, R.drawable.car_sound)))) } }
    }
    override fun onGetSession(c: MediaSession.ControllerInfo): MediaLibrarySession? { begin(); return session }
    /** A television doesn't call the service back by itself. */
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { begin(); if (i?.action == PRESS) pressed(i.getStringExtra("press")); val r = super.onStartCommand(i, f, id); return if (BuildConfig.TV) START_NOT_STICKY else r }
    /** A button outside the app that starts the music: the service stands in front before the first sound, as Android 17 wants, and steps back if none comes. */
    private fun pressed(what: String?) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID, getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID), android.app.NotificationManager.IMPORTANCE_LOW))
        val t = app.player.queue.value.current
        val note = androidx.core.app.NotificationCompat.Builder(this, DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID).setSmallIcon(R.drawable.ic_note).setContentTitle(t?.title ?: "1-wave").setContentText(t?.artist).setSilent(true).build()
        // Media3 uses the same number, so its own notification takes this one's place.
        val up = runCatching { androidx.core.app.ServiceCompat.startForeground(this, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, note, if (android.os.Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0) }.isSuccess
        // Two quick touches: the second one finds the music on and must not take it away.
        if (what != "play" || !app.player.state.value.playing) Widget.press(app, what)
        if (up) app.scope.launch { delay(1500); if (!app.player.state.value.playing) androidx.core.app.ServiceCompat.stopForeground(this@PlayService, androidx.core.app.ServiceCompat.STOP_FOREGROUND_DETACH) }
    }
    /** Taken out first, the session's notification goes with it and can't come back. */
    fun end() { buttons?.cancel(); if (carHosts.isNotEmpty()) { carHosts.clear(); (application as BbmApplication).car.controller(false) }; session?.let { session = null; if (isSessionAdded(it)) removeSession(it); it.player.release(); it.release() } }
    /** Swiped out of the recent apps: a phone plays on unless the user wants it to end. The lock screen is a task of its own and doesn't count, and a car that shows the app keeps its music. */
    override fun onTaskRemoved(i: Intent?) { val a = application as BbmApplication
        if (BuildConfig.TV) a.curtain.fall() else {
            if (app.library.data.value.settings.stopSwept && carHosts.isEmpty() && i?.component?.className != LockActivity::class.java.name) app.player.close()
            if (!app.player.state.value.playing) a.hush()
        }
        app.library.save() }
    override fun onDestroy() { end(); (application as BbmApplication).let { if (it.service === this) it.service = null }; super.onDestroy() }

    /** What a car's screen can browse, and what a voice can ask for. */
    private val carHosts = mutableSetOf<MediaSession.ControllerInfo>()
    private inner class Tree : MediaLibrarySession.Callback {
        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (!BuildConfig.TV && session.isAutoCompanionController(controller) && carHosts.add(controller)) {
                (application as BbmApplication).car.controller(true)
            }
        }
        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (carHosts.remove(controller) && carHosts.isEmpty()) (application as BbmApplication).car.controller(false)
        }
        private fun <T> List<T>.pageAt(number: Int, count: Int): List<T> {
            if (number < 0 || count <= 0) return emptyList()
            val offset = number.toLong() * count
            return if (offset >= size) emptyList() else drop(offset.toInt()).take(count)
        }
        private fun pic(id: Int) = Uri.parse("android.resource://$packageName/$id")
        /** How a car lays things out: covers in a grid or rows, and headings between them. */
        private fun look(group: String? = null, folders: Int = 0, songs: Int = 0) = Bundle().apply { group?.let { putString("android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT", it) }; if (folders > 0) putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", folders); if (songs > 0) putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", songs) }
        private fun folder(id: String, name: String, art: String? = null, icon: Int = 0, sub: String? = null, group: String? = null, folders: Int = 0, songs: Int = 0) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(name).setSubtitle(sub).setArtworkUri(resolveArt(app, art, 400)?.let(Uri::parse) ?: icon.takeIf { it != 0 }?.let(::pic)).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).setExtras(look(group, folders, songs)).build()).build()
        /** Something to touch that isn't a song. */
        private fun act(id: String, name: String, icon: Int, sub: String? = null, group: String? = null) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(name).setArtist(sub).setSubtitle(sub).setArtworkUri(pic(icon)).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setExtras(look(group)).build()).build()
        private fun song(t: Track, from: String, group: String? = null) = SessionPlayer.item(app, t, "$from\n").let { x -> if (group == null) x else x.buildUpon().setMediaMetadata(x.mediaMetadata.buildUpon().setExtras(look(group)).build()).build() }
        /** Four tabs, as many as every car shows; all rows large enough for the road. */
        private suspend fun list(id: String): List<MediaItem> { val d = app.library.data.value; return when (id) {
            "root" -> listOf(folder("home", tr("Home"), icon = R.drawable.car_home, folders = 2, songs = 2), folder("lists", tr("Library"), icon = R.drawable.car_library, folders = 2, songs = 1), folder("radio", tr("Radio"), icon = R.drawable.car_radio, songs = 1), folder("sound", tr("Sound"), icon = R.drawable.car_sound, songs = 1))
            "home" -> listOfNotNull(if (app.player.queue.value.current == null && d.recent.isEmpty()) null else act("do\nresume", tr("Resume playback"), R.drawable.car_station, tr("Continue listening"), tr("Start")), if (d.liked.isEmpty()) null else act("do\nliked", tr("Shuffle liked songs"), R.drawable.car_shuffle, tr("{0} songs", d.liked.size), tr("Start")), if (d.downloads.isEmpty()) null else act("do\ndownloads", tr("Shuffle downloads"), R.drawable.car_load, tr("Without a network"), tr("Start"))) +
                d.recent.take(12).map { song(it, "recent", tr("Play it again")) } + d.playlists.take(6).map { folder("pl:${it.id}", it.name, it.tracks.firstOrNull()?.art, R.drawable.car_list, tr("{0} songs", it.tracks.size), tr("Your playlists")) }
            "lists" -> listOf(folder("liked", tr("Liked songs"), icon = R.drawable.car_heart, sub = tr("{0} songs", d.liked.size), group = tr("Yours")), folder("downloads", tr("Downloads"), icon = R.drawable.car_load, sub = tr("{0} songs", d.downloads.size), group = tr("Yours")), folder("recent", tr("Play it again"), icon = R.drawable.car_recent, sub = tr("What you heard lately"), group = tr("Yours")), folder("own", tr("On this device"), icon = R.drawable.car_library, sub = tr("Your own files"), group = tr("Yours"))) +
                d.playlists.map { folder("pl:${it.id}", it.name, it.tracks.firstOrNull()?.art, R.drawable.car_list, tr("{0} songs", it.tracks.size), tr("Playlists")) } + d.saved.sortedBy { it.kind.ordinal }.map { folder("card:${it.id}", it.title, it.art, R.drawable.car_list, it.subtitle, if (it.kind == Kind.Artist) tr("Artists") else if (it.kind == Kind.Album) tr("Albums") else tr("Saved")) }
            "sound" -> { val now = app.soundNow(); app.sounds().map { n -> act("sound\n$n", if (n == now) "✓ ${tr(n)}" else tr(n), R.drawable.car_sound, if (n == now) tr("Playing now") else null, if (d.sounds.any { it.name == n }) tr("My sounds") else tr("Studio")) } }
            else -> songs(id).take(300).let { l -> (if (l.size > 3 && id != "radio") listOf(act("mix\n$id", tr("Shuffle all"), R.drawable.car_shuffle, tr("{0} songs", l.size))) else emptyList()) + l.map { song(it, id) } } } }
        private fun <T> later(f: suspend () -> T): ListenableFuture<T> { val s = SettableFuture.create<T>(); app.scope.launch { try { s.set(f()) } catch (e: Exception) { s.setException(e) } }; return s }
        private suspend fun songs(id: String): List<Track> { val d = app.library.data.value; return when { id == "liked" -> d.liked; id == "recent" -> d.recent; id == "downloads" -> d.downloads.values.sortedByDescending { it.at }.map { it.track }; id == "own" -> app.own ?: runCatching { app.platform.ownMusic(d.settings) }.getOrDefault(emptyList()); id == "radio" -> d.stations.ifEmpty { Radio.near(app.platform.country) }; id.startsWith("pl:") -> d.playlists.firstOrNull { it.id == id.drop(3) }?.tracks.orEmpty(); id.startsWith("card:") -> d.saved.firstOrNull { it.id == id.drop(5) }?.let { if (it.kind == Kind.Artist) YtMusic.artist(it.id).top else openCard(app, it).tracks }.orEmpty(); id.startsWith("find:") -> YtMusic.search(id.drop(5), SearchKind.Songs).entries.filterIsInstance<Song>().map { it.track }; else -> emptyList() } }
        /** The songs of a list, and the way to those that are not here yet. */
        private suspend fun opened(id: String): Pair<List<Track>, String?> { val c = if (id.startsWith("card:")) app.library.data.value.saved.firstOrNull { it.id == id.drop(5) && it.kind != Kind.Artist } else null; return if (c == null) songs(id) to null else openCard(app, c).let { it.tracks to it.next } }
        override fun onConnect(s: MediaSession, c: MediaSession.ControllerInfo) = MediaSession.ConnectionResult.AcceptedResultBuilder(s).setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(LIKE).add(STATION).add(MIX).add(AGAIN).add(SOUND).build()).build()
        override fun onCustomCommand(s: MediaSession, c: MediaSession.ControllerInfo, cmd: SessionCommand, a: Bundle): ListenableFuture<SessionResult> { when (cmd.customAction) { LIKE.customAction -> app.player.queue.value.current?.let { app.library.like(it) }; STATION.customAction -> app.player.queue.value.current?.let { app.player.playRadio(it, "Station: ${it.title}") }; MIX.customAction -> app.player.toggleShuffle(); AGAIN.customAction -> app.player.cycleRepeat()
            SOUND.customAction -> { val l = app.sounds(); val n = l[(l.indexOf(app.soundNow()) + 1) % l.size]; app.library.sound { app.sound(n, it) }; (s as? MediaLibrarySession)?.notifyChildrenChanged("sound", l.size, null) } }; return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS)) }
        override fun onGetLibraryRoot(s: MediaLibrarySession, c: MediaSession.ControllerInfo, p: LibraryParams?) = Futures.immediateFuture(LibraryResult.ofItem(folder("root", "1-wave", folders = 1, songs = 1), LibraryParams.Builder().setExtras(Bundle().apply { putBoolean("android.media.browse.SEARCH_SUPPORTED", true); putAll(look(null, 1, 1)) }).build()))
        override fun onGetItem(s: MediaLibrarySession, c: MediaSession.ControllerInfo, id: String) = Futures.immediateFuture(LibraryResult.ofItem(folder(id, "1-wave"), null))
        override fun onGetChildren(s: MediaLibrarySession, c: MediaSession.ControllerInfo, id: String, page: Int, size: Int, p: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = later { val l = list(id)
            LibraryResult.ofItemList(l.pageAt(page, size), p) }
        override fun onSearch(s: MediaLibrarySession, c: MediaSession.ControllerInfo, q: String, p: LibraryParams?) = later { s.notifySearchResultChanged(c, q, songs("find:$q").size, p); LibraryResult.ofVoid() }
        override fun onGetSearchResult(s: MediaLibrarySession, c: MediaSession.ControllerInfo, q: String, page: Int, size: Int, p: LibraryParams?) = later { LibraryResult.ofItemList(songs("find:$q").pageAt(page, size).map { SessionPlayer.item(app, it, "find:$q\n") }, p) }
        // The app's own player takes the songs; the session only mirrors it.
        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, l: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(l)
        override fun onSetMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, l: MutableList<MediaItem>, i: Int, ms: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(l, i, ms))
        fun start(l: List<MediaItem>) { val f = l.firstOrNull() ?: return; val q = f.requestMetadata.searchQuery; app.scope.launch { runCatching { if (q != null) { if (q.isBlank()) app.continueListening() else songs("find:$q").firstOrNull()?.let { app.player.playSong(it, "Search: $q") } } else { val from = f.mediaId.substringBefore('\n'); val id = f.mediaId.substringAfter('\n')
            when (from) { "sound" -> { app.library.sound { app.sound(id, it) }; session?.notifyChildrenChanged("sound", app.sounds().size, null); return@runCatching }
                "do" -> { if (id == "resume" || id == "station") app.continueListening() else songs(id).let { if (it.isNotEmpty()) app.player.play(it, 0, if (id == "liked") word("Liked songs") else word("Downloads"), shuffle = true) }; return@runCatching }; "mix" -> { opened(id).let { (l, next) -> if (l.isNotEmpty()) app.playAll("1-wave", l, next, shuffle = true) }; return@runCatching } }
            if (from == id) { app.player.jump(app.player.queue.value.tracks.indexOfFirst { it.id == id }); return@runCatching }
            val (t, next) = opened(from); val index = t.indexOfFirst { it.id == id }; if (index >= 0) app.playAll("1-wave", t, next, index) } } } }
        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> { val q = app.player.queue.value; val t = q.current ?: return Futures.immediateFailedFuture(UnsupportedOperationException()); app.player.resume(); return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(listOf(SessionPlayer.item(app, t)), 0, app.player.positionMs)) }
    }
    companion object { const val PRESS = "app.bbmplay.PRESS"; val LIKE = SessionCommand("app.bbmplay.LIKE", Bundle.EMPTY); val STATION = SessionCommand("app.bbmplay.STATION", Bundle.EMPTY); val MIX = SessionCommand("app.bbmplay.MIX", Bundle.EMPTY); val AGAIN = SessionCommand("app.bbmplay.AGAIN", Bundle.EMPTY); val SOUND = SessionCommand("app.bbmplay.SOUND", Bundle.EMPTY) }
}

/** Play on a headset wakes the app only when there is a song: a service called to the front that stays silent takes the app down. */
@OptIn(UnstableApi::class) class HeadsetKey : MediaButtonReceiver() { override fun shouldStartForegroundService(c: Context, i: Intent) = (c.applicationContext as BbmApplication).bbm.player.queue.value.current != null }
