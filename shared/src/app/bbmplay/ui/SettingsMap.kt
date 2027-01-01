package app.bbmplay.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.bbmplay.*
import app.bbmplay.data.*
import kotlinx.coroutines.delay

/*
 * Where every setting lives, and how the search finds it.
 *
 * A new row in a category:
 *   1. put a Toggle, Choice, Knob or Go into the category's block in Settings.kt;
 *   2. add one line with the same name to [allSettings] below.
 * SettingsTest fails and names the row when the second step is forgotten.
 */

/** The categories, in the order of the list. The ids are what [Nav.part] holds. */
internal enum class Subject(val id: String, val title: String, val icon: ImageVector, val shelf: String, val about: String, val words: String = "") {
    Look("Look", "Appearance", Icons.Rounded.Contrast, "Look and feel", "Theme, font, colours and effects", "colour color style personalise"),
    Player("Player", "Player", Icons.Rounded.PlayArrow, "Look and feel", "Artwork and lock screen", "now playing"),
    Lyrics("Lyrics", "Lyrics", Icons.Rounded.Lyrics, "Look and feel", "Script, size and timing", "words"),
    Sound("Sound", "Sound", Icons.Rounded.GraphicEq, "Listening", "Volume, quality and Studio", "audio"),
    Car("Car", "In the car", Icons.Rounded.DirectionsCar, "Listening", "Android Auto, Bluetooth and playback", "driving vehicle"),
    Music("Music", "Music", Icons.Rounded.MusicNote, "Library", "Sources and discovery", "songs library"),
    Downloads("Downloads", "Downloads", Icons.Rounded.Download, "Library", "Quality, location and storage", "offline"),
    Network("Network", "Network", Icons.Rounded.Dns, "Privacy and system", "How 1-wave looks up addresses", "internet connection"),
    Backup("Backup", "Backup and privacy", Icons.Rounded.SettingsBackupRestore, "Privacy and system", "Your listening history and data", "safety"),
    App("App", "Updates", Icons.Rounded.SystemUpdateAlt, "Privacy and system", "Version and automatic updates", "upgrade");

    fun here(form: Form) = this != Car || form == Form.Phone
    /** What is chosen there now, in a word or two. */
    fun now(app: Bbm, s: Settings) = when (this) {
        Look -> Looks[s.look.ordinal]
        Player -> if (s.stage == Stage.Vinyl) "Record" else s.stage.name
        Sound -> s.quality.label
        Car -> if (app.car) "Connected" else ""
        Music -> regionName(s.region ?: app.platform.country)
        Downloads -> s.downloads.label
        Network -> s.dns.name
        App -> app.updates.found?.version ?: app.platform.version
        else -> ""
    }
}

/** One setting the search can find. [group]: a whole card, found by how its title begins. [go]: it lives on another page. */
internal class Setting(val name: String, val subject: Subject, val words: String = "", val group: Boolean = false, val at: String = "", val go: ((Bbm) -> Unit)? = null)

/** Every setting there is on this device. */
internal fun allSettings(app: Bbm, form: Form): List<Setting> = buildList {
    val tv = form == Form.Tv; val phone = form == Form.Phone; val on = app.platform; val s = app.library.data.value.settings
    fun put(subject: Subject, name: String, words: String = "", here: Boolean = true) { if (here && subject.here(form)) add(Setting(name, subject, words)) }
    fun card(subject: Subject, name: String, words: String = "") { add(Setting(name, subject, words, group = true)) }
    fun studio(tab: Int, name: String, words: String = "", here: Boolean = true) { if (here) add(Setting(name, Subject.Sound, words + " studio", at = "Studio") { it.nav.studio = tab; it.nav.go(Page.Studio) }) }

    card(Subject.Look, "Theme", "light dark black amoled system night mode look")
    card(Subject.Look, "Font", "typeface typography letters text family figtree inter serif sans monospace")
    card(Subject.Look, "Accent colour", "accent color tint monochrome")
    put(Subject.Look, "Keyboard shortcuts", "keys hotkeys control space arrows", form == Form.Desk)
    put(Subject.Look, "Now playing panel", "layout right side column queue window", form == Form.Desk)
    put(Subject.Look, "Compact sidebar", "layout slim narrow icons menu", form == Form.Desk)
    put(Subject.Look, "Frosted glass", "blur transparency panels sheets effects", !tv)
    put(Subject.Look, "Navigation glass", "blur bottom bar tabs mini player transparency effects", !tv)
    put(Subject.Look, "3D touch", "tilt depth motion effects", !tv)
    put(Subject.Look, "Animated reactions", "like dislike face kiss smiley emoji effects search greeting ring wave")

    card(Subject.Player, "Player", "style cover record orbit vinyl artwork stage")
    put(Subject.Player, "Living background", "motion animation wave colours", !tv)
    put(Subject.Player, "Small player when you leave", "floating window mini picture in picture pip", phone && on.floats)
    put(Subject.Player, "Shape of the small player", "floating window mini picture in picture pip", phone && on.floats)
    put(Subject.Player, "Stop when swiped away", "close recent apps recents end music playback background quit exit clear", phone)
    put(Subject.Player, "Full-screen player", "lock screen cover art", on.locks)
    put(Subject.Player, "Optional display access", "lock screen permission", on.locks && s.lockPlayer && !on.lockAllowed)

    put(Subject.Lyrics, "Show lyrics in Player", "words", !tv)
    put(Subject.Lyrics, "Show lyrics in media controls", "words notification lock screen", !tv)
    put(Subject.Lyrics, "Songs in other scripts", "Hinglish Hindi Punjabi Urdu Korean Russian Greek Tamil script language latin letters transliteration")
    put(Subject.Lyrics, "Size", "lyrics text larger smaller font")
    put(Subject.Lyrics, "Timing", "lyrics sync delay offset earlier later")
    put(Subject.Lyrics, "Translate lyrics", "translation language meaning google original bilingual both only")
    put(Subject.Lyrics, "Translate into", "translation language", s.translate)
    put(Subject.Lyrics, "Keep the screen on", "awake lyrics display sleep", phone)

    card(Subject.Sound, "Playback", "app volume loudness mute speaker quiet")
    put(Subject.Sound, "Master preset", "master mode best quality lossless")
    put(Subject.Sound, "Studio", "equaliser equalizer eq effects sound")
    put(Subject.Sound, if (phone) "Streaming on Wi-Fi" else "Streaming", "quality wifi wi-fi bitrate")
    put(Subject.Sound, "Streaming on mobile data", "quality cellular bitrate data saver", phone)
    put(Subject.Sound, "Play through other sounds", "pause stops interrupted notification message game focus duck", phone)
    put(Subject.Sound, "Skip talking in songs", "sponsorblock intro adverts talk")
    studio(1, "Equaliser", "equalizer eq bands presets treble")
    studio(0, "Bass, clarity and warmth", "treble width room speakers crossfeed")
    studio(0, "Tune to my headphones", "headphones earphones correction autoeq")
    studio(0, "Same loudness for every song", "volume normalise normalize levelling lufs")
    studio(2, "Speed and pitch", "tempo slowed nightcore faster")
    studio(2, "Sing along", "karaoke vocals voice remover")
    studio(3, "Crossfade", "gapless fade between songs")
    studio(3, "Skip silence", "pauses gaps")
    studio(3, "Endless music", "autoplay similar songs radio queue")
    if (s.autoplay) studio(3, "Endless after playlists too", "autoplay similar songs added unwanted album list stop end only")
    studio(3, "Balance and mono", "left right one earphone")
    studio(3, "Leave lossless untouched", "flac pure bit perfect")
    studio(3, "Exact sound to a USB DAC", "bit perfect exclusive flac hi-res", on.exact)

    val car = on as? CarOptions
    put(Subject.Car, "Detect Bluetooth car audio", "automatic connect", car?.supportsCarAudio == true)
    put(Subject.Car, "Manual car mode", "driving", car != null)
    put(Subject.Car, "Sound in the car", "equaliser preset")
    put(Subject.Car, "Resume playback in the car", "autoplay start connect")

    put(Subject.Music, "Your music server", "navidrome subsonic self hosted lossless stream")
    put(Subject.Music, "Bring your music", "import transfer playlists liked songs spotify apple music youtube deezer tidal jiosaavn file")
    put(Subject.Music, "Find missing covers", "artwork album pictures own files tags")
    put(Subject.Music, "Country", "region charts new releases radio location")
    put(Subject.Music, "Languages", "suggestions hindi punjabi english tamil bhojpuri telugu recommendations language filter")
    put(Subject.Music, "Learn what I love", "recommendations taste personal privacy")
    put(Subject.Music, "Leave out explicit songs", "clean parental filter")
    put(Subject.Music, "Voice search", "speak microphone mic speech say voice pack remove", on.voice != null)
    put(Subject.Music, "ListenBrainz", "scrobble history diary last.fm")
    if (!tv) add(Setting("Music folders", Subject.Music, "local files device library scan own songs choose", at = "Library") { it.nav.go(Page.Mine2("own")) })

    put(Subject.Downloads, "Quality of downloads", "offline bitrate")
    put(Subject.Downloads, "Only on Wi-Fi", "wifi mobile data offline", phone)
    put(Subject.Downloads, "Download location", "folder storage sd card save where path")
    put(Subject.Downloads, "Simultaneous downloads", "parallel speed how many")
    put(Subject.Downloads, "Download liked songs", "automatic offline hearts favourites")
    put(Subject.Downloads, "Playback cache size", "storage memory space offline")
    put(Subject.Downloads, "Clear playback cache", "storage memory space free empty delete")

    put(Subject.Network, "DNS", "resolver https doh private hostname connection " + DnsMode.entries.joinToString(" ") { it.label })
    put(Subject.Network, "Proxy", "socks http connection vpn")

    put(Subject.Backup, "Clear listening history", "forget delete reset recommendations statistics privacy")
    put(Subject.Backup, "Save a backup", "export file", !tv)
    put(Subject.Backup, "Restore a backup", "import file", !tv)

    put(Subject.App, "Check now", "update version new install", app.updates.found == null)
    put(Subject.App, "Check for updates automatically", "version new")
    put(Subject.App, "Download in the background", "update automatic install")
}

/** What a search finds: single settings first, the best named on top, and a category when its name was typed or nothing inside it fits. */
internal class Found(val subject: Subject, val place: Setting? = null) { val name get() = place?.name ?: subject.title; val key get() = subject.id + "/" + place?.at.orEmpty() + "/" + place?.name.orEmpty() }
internal fun seekSettings(asked: String, subjects: List<Subject>, allSettings: List<Setting>): List<Found> {
    val terms = asked.trim().split(' ').filter { it.isNotBlank() }; if (terms.isEmpty()) return emptyList()
    fun String.fits() = terms.all { contains(it, true) }
    fun rank(name: String): Int { val t = asked.trim(); return if (name.equals(t, true)) 0 else if (name.startsWith(t, true)) 1 else if (name.fits()) 2 else 3 }
    val rows = allSettings.filter { "${it.name} ${it.words} ${it.subject.title}".fits() && !(it.subject.title.fits() && !"${it.name} ${it.words}".fits()) }
    val pages = subjects.filter { x -> x.title.fits() || rows.none { it.subject == x } && "${x.title} ${x.about} ${x.words} ${x.shelf}".fits() }
    return (pages.map { Found(it) } + rows.map { Found(it.subject, it) }).sortedBy { rank(it.name) }
}

/** The setting someone is looking for: its row comes into view, takes the keys and lights up once. */
internal class Seek { var wanted by mutableStateOf<Setting?>(null)
    /** The rows that were drawn: the tests compare them with [allSettings]. */ val seen = mutableSetOf<String>() }
internal val LocalSeek = staticCompositionLocalOf<Seek?> { null }

/** Lets the search of the settings lead to this row. Outside the settings it does nothing. */
@Composable internal fun Modifier.found(name: String, group: Boolean = false): Modifier {
    val seek = LocalSeek.current ?: return this
    if (!group) SideEffect { seek.seen += name }
    val view = remember { BringIntoViewRequester() }; val hand = remember { FocusRequester() }; val glow = remember { Animatable(0f) }; val still = LocalStill.current; val p = paint
    val keys = LocalKeys.current.value || LocalForm.current == Form.Tv
    val mine = seek.wanted?.let { it.go == null && it.group == group && if (group) name.startsWith(it.name.substringBefore(' '), true) else it.name == name } == true
    LaunchedEffect(mine) { if (!mine) { glow.snapTo(0f); return@LaunchedEffect }
        // The page slides in first.
        delay(if (still) 60 else 320); if (keys) runCatching { hand.requestFocus() }; runCatching { view.bringIntoView() }
        glow.animateTo(1f, tween(180)); delay(900); glow.animateTo(0f, tween(600)); seek.wanted = null }
    return this.bringIntoViewRequester(view).focusRequester(hand).drawWithContent { val g = glow.value
        if (g > 0f) { val e = if (group) 0f else 5.dp.toPx(); drawRoundRect(p.text.copy(alpha = 0.13f * g), Offset(e, e), Size(size.width - 2 * e, size.height - 2 * e), CornerRadius(18.dp.toPx())) }; drawContent() }
        // The card cuts off what reaches over its edge: the ring around the row that has the keys, which a television also lifts, needs room inside.
        .then(if (group) Modifier else when (LocalForm.current) { Form.Tv -> Modifier.padding(horizontal = 9.dp, vertical = 5.dp); Form.Desk -> Modifier.padding(3.dp); else -> Modifier })
}
