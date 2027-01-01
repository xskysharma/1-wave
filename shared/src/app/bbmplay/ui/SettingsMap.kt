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
internal enum class Subject(val id: String, private val named: String, val icon: ImageVector, private val kept: String, private val told: String, val words: String = "") {
    Look(word("Look"), word("Appearance"), Icons.Rounded.Contrast, word("Look and feel"), word("Theme, font, colours and effects"), "colour color style personalise"),
    Player(word("Player"), word("Player"), Icons.Rounded.PlayArrow, word("Look and feel"), word("Artwork and lock screen"), "now playing"),
    Lyrics(word("Lyrics"), word("Lyrics"), Icons.Rounded.Lyrics, word("Look and feel"), word("Script, size and timing"), "words"),
    Sound(word("Sound"), word("Sound"), Icons.Rounded.GraphicEq, word("Listening"), word("Volume, quality and Studio"), "audio"),
    Car(word("Car"), word("In the car"), Icons.Rounded.DirectionsCar, word("Listening"), word("Android Auto, Bluetooth and playback"), "driving vehicle"),
    Music(word("Music"), word("Music"), Icons.Rounded.MusicNote, word("Library"), word("Sources and discovery"), "songs library"),
    Downloads(word("Downloads"), word("Downloads"), Icons.Rounded.Download, word("Library"), word("Quality, location and storage"), "offline"),
    Network(word("Network"), word("Network"), Icons.Rounded.Dns, word("Privacy and system"), word("How 1-wave looks up addresses"), "internet connection"),
    Backup(word("Backup"), word("Backup and privacy"), Icons.Rounded.SettingsBackupRestore, word("Privacy and system"), word("Your listening history and data"), "safety"),
    App(word("App"), word("Updates"), Icons.Rounded.SystemUpdateAlt, word("Privacy and system"), word("Version and automatic updates"), "upgrade");

    val title get() = tr(named); val shelf get() = tr(kept); val about get() = tr(told)
    fun here(form: Form) = this != Car || form == Form.Phone
    /** What is chosen there now, in a word or two. */
    fun now(app: Bbm, s: Settings) = when (this) {
        Look -> Looks[s.look.ordinal]
        Player -> tr(s.stage.label)
        Sound -> tr(s.quality.label)
        Car -> if (app.car) tr("Connected") else ""
        Music -> regionName(s.region ?: app.platform.country)
        Downloads -> tr(s.downloads.label)
        Network -> (if (s.dns == DnsMode.System) tr(s.dns.label) else s.dns.name)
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
    fun studio(tab: Int, name: String, words: String = "", here: Boolean = true) { if (here) add(Setting(name, Subject.Sound, words + " studio", at = tr("Studio")) { it.nav.studio = tab; it.nav.go(Page.Studio) }) }

    put(Subject.Look, tr("App language"), "language translate translation " + Speech.entries.joinToString(" ") { it.label + " " + it.name })
    card(Subject.Look, tr("Theme"), "light dark black amoled system night mode look")
    card(Subject.Look, tr("Font"), "typeface typography letters text family figtree inter serif sans monospace")
    card(Subject.Look, tr("Accent colour"), "accent color tint monochrome")
    put(Subject.Look, tr("Keyboard shortcuts"), "keys hotkeys control space arrows", form == Form.Desk)
    put(Subject.Look, tr("Now playing panel"), "layout right side column queue window", form == Form.Desk)
    put(Subject.Look, tr("Compact sidebar"), "layout slim narrow icons menu", form == Form.Desk)
    put(Subject.Look, tr("Frosted glass"), "blur transparency panels sheets effects", !tv)
    put(Subject.Look, tr("Navigation glass"), "blur bottom bar tabs mini player transparency effects", !tv)
    put(Subject.Look, tr("3D touch"), "tilt depth motion effects", !tv)
    put(Subject.Look, tr("Animated reactions"), "like dislike face kiss smiley emoji effects search greeting ring wave")

    card(Subject.Player, tr("Player"), "style cover record orbit vinyl artwork stage")
    put(Subject.Player, tr("Living background"), "motion animation wave colours", !tv)
    put(Subject.Player, tr("Small player when you leave"), "floating window mini picture in picture pip", phone && on.floats)
    put(Subject.Player, tr("Shape of the small player"), "floating window mini picture in picture pip", phone && on.floats)
    put(Subject.Player, tr("Stop when swiped away"), "close recent apps recents end music playback background quit exit clear", phone)
    put(Subject.Player, tr("Full-screen player"), "lock screen cover art", on.locks)
    put(Subject.Player, tr("Optional display access"), "lock screen permission", on.locks && s.lockPlayer && !on.lockAllowed)

    put(Subject.Lyrics, tr("Show lyrics in Player"), "words", !tv)
    put(Subject.Lyrics, tr("Show lyrics in media controls"), "words notification lock screen", !tv)
    put(Subject.Lyrics, tr("Songs in other scripts"), "Hinglish Hindi Punjabi Urdu Korean Russian Greek Tamil script language latin letters transliteration")
    put(Subject.Lyrics, tr("Size"), "lyrics text larger smaller font")
    put(Subject.Lyrics, tr("Timing"), "lyrics sync delay offset earlier later")
    put(Subject.Lyrics, tr("Translate lyrics"), "translation language meaning google original bilingual both only")
    put(Subject.Lyrics, tr("Translate into"), "translation language", s.translate)
    put(Subject.Lyrics, tr("Keep the screen on"), "awake lyrics display sleep", phone)

    card(Subject.Sound, tr("Playback"), "app volume loudness mute speaker quiet")
    put(Subject.Sound, tr("Master preset"), "master mode best quality lossless")
    put(Subject.Sound, tr("Studio"), "equaliser equalizer eq effects sound")
    put(Subject.Sound, if (phone) tr("Streaming on Wi-Fi") else tr("Streaming"), "quality wifi wi-fi bitrate")
    put(Subject.Sound, tr("Streaming on mobile data"), "quality cellular bitrate data saver", phone)
    put(Subject.Sound, tr("Skip talking in music videos"), "sponsorblock intro adverts talk")
    studio(1, tr("Equaliser"), "equalizer eq bands presets treble")
    studio(0, tr("Bass, clarity and warmth"), "treble width room speakers crossfeed")
    studio(0, tr("Tune to my headphones"), "headphones earphones correction autoeq")
    studio(0, tr("Same loudness for every song"), "volume normalise normalize levelling lufs")
    studio(2, tr("Speed and pitch"), "tempo slowed nightcore faster")
    studio(2, tr("Sing along"), "karaoke vocals voice remover")
    studio(3, tr("Crossfade"), "gapless fade between songs")
    studio(3, tr("Skip silence"), "pauses gaps")
    studio(3, tr("Endless music"), "autoplay similar songs radio queue")
    if (s.autoplay) studio(3, tr("Endless after playlists too"), "autoplay similar songs added unwanted album list stop end only")
    studio(3, tr("Balance and mono"), "left right one earphone")
    studio(3, tr("Leave lossless untouched"), "flac pure bit perfect")
    studio(3, tr("Exact sound to a USB DAC"), "bit perfect exclusive flac hi-res", on.exact)

    val car = on as? CarOptions
    put(Subject.Car, tr("Detect Bluetooth car audio"), "automatic connect", car?.supportsCarAudio == true)
    put(Subject.Car, tr("Manual car mode"), "driving", car != null)
    put(Subject.Car, tr("Sound in the car"), "equaliser preset")
    put(Subject.Car, tr("Resume playback in the car"), "autoplay start connect")

    put(Subject.Music, tr("Your music server"), "navidrome subsonic self hosted lossless stream")
    put(Subject.Music, tr("Bring your music"), "import transfer playlists liked songs spotify apple music youtube deezer tidal jiosaavn file")
    put(Subject.Music, tr("Find missing covers"), "artwork album pictures own files tags")
    put(Subject.Music, tr("Country"), "region charts new releases radio location")
    put(Subject.Music, tr("Song languages"), "suggestions hindi punjabi english tamil bhojpuri telugu recommendations language filter")
    put(Subject.Music, tr("Learn what I love"), "recommendations taste personal privacy")
    put(Subject.Music, tr("Leave out explicit songs"), "clean parental filter")
    put(Subject.Music, tr("Voice search"), "speak microphone mic speech say voice pack remove", on.voice != null)
    put(Subject.Music, "ListenBrainz", "scrobble history diary last.fm")
    if (!tv) add(Setting(tr("Music folders"), Subject.Music, "local files device library scan own songs choose", at = tr("Library")) { it.nav.go(Page.Mine2("own")) })

    put(Subject.Downloads, tr("Quality of downloads"), "offline bitrate")
    put(Subject.Downloads, tr("Only on Wi-Fi"), "wifi mobile data offline", phone)
    put(Subject.Downloads, tr("Download location"), "folder storage sd card save where path")
    put(Subject.Downloads, tr("Simultaneous downloads"), "parallel speed how many")
    put(Subject.Downloads, tr("Download liked songs"), "automatic offline hearts favourites")
    put(Subject.Downloads, tr("Playback cache size"), "storage memory space offline")
    put(Subject.Downloads, tr("Clear playback cache"), "storage memory space free empty delete")

    put(Subject.Network, "DNS", "resolver https doh private hostname connection " + DnsMode.entries.joinToString(" ") { it.label })
    put(Subject.Network, tr("Proxy"), "socks http connection vpn")

    put(Subject.Backup, tr("Clear listening history"), "forget delete reset recommendations statistics privacy")
    put(Subject.Backup, tr("Save a backup"), "export file", !tv)
    put(Subject.Backup, tr("Restore a backup"), "import file", !tv)

    put(Subject.App, tr("Check now"), "update version new install", app.updates.found == null)
    put(Subject.App, tr("Check for updates automatically"), "version new")
    put(Subject.App, tr("Download in the background"), "update automatic install")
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
