package app.bbmplay

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.font.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.awt.*
import java.awt.datatransfer.StringSelection
import java.io.File
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Windows, macOS and Linux. */
class Desk(override val dir: File = home(), override val cache: File = cacheHome()) : Platform {
    companion object {
        val windows = System.getProperty("os.name").startsWith("Windows"); val mac = System.getProperty("os.name").startsWith("Mac")
        private val user = System.getProperty("user.home")
        /** What the app kept under its first name comes along. */
        private fun moved(to: File, old: String): File { val was = File(to.parentFile, old); if (!to.exists() && was.isDirectory) { to.parentFile.mkdirs(); was.renameTo(to) }; return to }
        fun home() = if (mac) Mac.home else if (windows) File(System.getenv("APPDATA") ?: user, "1-wave").let { moved(it, "BBM-play") } else File(System.getenv("XDG_DATA_HOME")?.ifEmpty { null } ?: "$user/.local/share", "1-wave").let { moved(it, "bbm-play") }
        fun cacheHome() = if (mac) Mac.cache else if (windows) File(System.getenv("LOCALAPPDATA") ?: user, "1-wave/cache") else File(System.getenv("XDG_CACHE_HOME")?.ifEmpty { null } ?: "$user/.cache", "1-wave")
        /** Files that travel with the app. */
        val parts: File? = System.getProperty("bbmplay.parts")?.let(::File)?.takeIf { it.isDirectory }
        val ffmpeg: String = parts?.let { File(it, if (windows) "ffmpeg.exe" else "ffmpeg") }?.takeIf { it.exists() }?.path ?: "ffmpeg"
    }
    override val form get() = Form.Desk
    override val voice: Voice? by lazy { if (Ear.library == null) null else Ear(File(dir, "voice")) }
    override fun lens() = bend()
    override fun settled(b: androidx.compose.ui.graphics.ImageBitmap) = b.also { it.asSkiaBitmap().setImmutable() }
    override val version: String = System.getProperty("bbmplay.version") ?: "2.0.11"
    override val country: String get() = java.util.Locale.getDefault().country.ifEmpty { "US" }
    override val language: String get() = java.util.Locale.getDefault().language.ifEmpty { "en" }
    var window: Frame? = null
    override fun face(family: app.bbmplay.data.AppFont, weight: FontWeight) = family.file?.let { Font("font/${it}_${weight.weight}.ttf", weight) }
        ?: Font("font/inter.ttf", weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    override fun font(weight: FontWeight) = Font("font/figtree_${weight.weight}.ttf", weight)
    override fun engine(cache: SongCache, key: (Track) -> String): Engine = FfmpegEngine(ffmpeg, cache, key)
    override fun decoded(address: String, most: Int) = Decoded({ a, _ -> ProcessBuilder(listOf(ffmpeg) + a).start() }, { null }, address, most)
    /** Set by the window: a film gets the whole screen, and the window comes back as it was. */
    var wider: ((Boolean) -> Unit)? = null
    override fun wide(on: Boolean) { wider?.invoke(on) }
    override val films = listOf("VP9", "H264")
    @androidx.compose.runtime.Composable override fun Film(show: Cinema.Show, modifier: androidx.compose.ui.Modifier, ready: () -> Unit) = FilmScreen(ffmpeg, show, modifier, ready)
    override fun open(url: String) { if (mac) return Mac.open(url); runCatching { if (windows) ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start() else ProcessBuilder("xdg-open", url).start() } }
    override val floats get() = true
    var small by androidx.compose.runtime.mutableStateOf(false)
    override fun float() { small = true }
    override fun hasArt(t: Track) = t.art != null && (!t.art!!.startsWith("file:") || runCatching { File(java.net.URI(t.art!!)).exists() }.getOrDefault(false))
    override fun stations(): java.io.InputStream? = Desk::class.java.getResourceAsStream("/raw/stations.bin")
    override fun badge() = Badge
    override fun share(title: String, text: String) { copy(text.lines().last()); said?.invoke("Link copied") }
    var said: ((String) -> Unit)? = null
    private fun png(b: androidx.compose.ui.graphics.ImageBitmap) = org.jetbrains.skia.Image.makeFromBitmap(b.asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
    override fun sharePicture(name: String, picture: androidx.compose.ui.graphics.ImageBitmap, done: (Boolean) -> Unit) { val f = ask("Save", FileDialog.SAVE, name) ?: return; done(runCatching { f.writeBytes(png(picture)) }.isSuccess) }
    override fun copyPicture(picture: androidx.compose.ui.graphics.ImageBitmap) = runCatching { val i = javax.imageio.ImageIO.read(png(picture).inputStream()); Toolkit.getDefaultToolkit().systemClipboard.setContents(object : java.awt.datatransfer.Transferable { override fun getTransferDataFlavors() = arrayOf(java.awt.datatransfer.DataFlavor.imageFlavor); override fun isDataFlavorSupported(f: java.awt.datatransfer.DataFlavor) = f == java.awt.datatransfer.DataFlavor.imageFlavor; override fun getTransferData(f: java.awt.datatransfer.DataFlavor): Any = if (isDataFlavorSupported(f)) i else throw java.awt.datatransfer.UnsupportedFlavorException(f) }, null) }.isSuccess
    override fun copy(text: String) { runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) } }
    private fun ask(title: String, mode: Int, name: String? = null): File? { val d = FileDialog(window, title, mode); d.file = name; d.isVisible = true; return d.file?.let { File(d.directory, it) } }
    override fun pickText(done: (String) -> Unit) { ask("Open", FileDialog.LOAD)?.let { f -> if (f.length() < 64 shl 20) runCatching { f.readText() }.onSuccess(done) } }
    override fun pickFile(done: (Picked) -> Unit) { ask("Open", FileDialog.LOAD)?.let { f -> done(Picked(f.name) { f.inputStream() }) } }
    override val picks = true
    override fun pickPicture(done: (Picked) -> Unit) { val d = FileDialog(window, "Choose a picture", FileDialog.LOAD); val kinds = listOf("jpg", "jpeg", "png", "gif", "webp", "bmp"); if (System.getProperty("os.name").startsWith("Windows")) d.file = kinds.joinToString(";") { "*.$it" } else d.setFilenameFilter { _, n -> n.substringAfterLast('.').lowercase() in kinds }
        d.isVisible = true; val f = d.file?.let { File(d.directory, it) }?.takeIf { it.isFile } ?: return; done(Picked(f.name) { f.inputStream() }) }
    override fun still(picture: ByteArray, side: Int) = stillOf(picture, side)
    @androidx.compose.runtime.Composable override fun Moving(file: File, modifier: androidx.compose.ui.Modifier) = MovingPicture(file, modifier)
    override fun saveText(name: String, text: String, done: (Boolean) -> Unit) { val f = ask("Save", FileDialog.SAVE, name) ?: return; done(runCatching { f.writeText(text) }.isSuccess) }
    /** The system's own window for choosing a folder; the plain one of Java only where there is no other. */
    override fun pickFolder(done: (String) -> Unit) { val w = window; if (mac) { javax.swing.SwingUtilities.invokeLater { Mac.folder(w, "Choose a folder", music())?.let { done(it.path) } }; return }; val hand = if (windows && w != null) com.sun.jna.Native.getComponentPointer(w) else null
        Thread({ val got: File? = runCatching { if (windows) FolderPick.ask(hand, "Choose a folder") else zenity() }.getOrElse { null.also { _ -> javax.swing.SwingUtilities.invokeLater { val c = javax.swing.JFileChooser(music()).apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Choose a folder" }; if (c.showOpenDialog(w) == javax.swing.JFileChooser.APPROVE_OPTION) done(c.selectedFile.path) } } }
            if (got != null) javax.swing.SwingUtilities.invokeLater { done(got.path) } }, "folder").apply { isDaemon = true; start() } }
    private fun zenity(): File? { for (c in listOf(listOf("zenity", "--file-selection", "--directory", "--title=Choose a folder", "--filename=${music().path}/"), listOf("kdialog", "--getexistingdirectory", music().path, "--title", "Choose a folder"))) { val p = try { ProcessBuilder(c).redirectError(ProcessBuilder.Redirect.DISCARD).start() } catch (_: java.io.IOException) { continue }; val s = p.inputStream.bufferedReader().readText().trim(); return if (p.waitFor() == 0 && s.isNotEmpty()) File(s) else null }; throw java.io.IOException("No folder window") }
    private fun music(): File { if (!windows && !mac) runCatching { ProcessBuilder("xdg-user-dir", "MUSIC").start().inputStream.bufferedReader().readText().trim().ifEmpty { null }?.let { val f = File(it); if (f.path != user) return f } }; return File(user, "Music") }

    // ---- own files
    override fun orderKeys(keys: List<String>): IntArray? = LocalOrder.sort(keys)
    private val files = OwnFiles(cache) { a, f -> ProcessBuilder(listOf(ffmpeg) + a).apply { f?.let { redirectInput(it) } }.start() }
    override suspend fun ownMusic(folders: List<String>): List<Track> = scanMusic(folders, true)
    override suspend fun scanMusic(folders: List<String>, includeDefault: Boolean): List<Track> { val l = withContext(Dispatchers.IO) { beside.clear(); ((if (includeDefault) listOf(music()) else emptyList()) + folders.map(::File)).distinct().filter { it.isDirectory }.flatMap { r -> r.walkTopDown().maxDepth(12).onEnter { !it.name.startsWith(".") && !(mac && Mac.closed(it)) }.filter { it.isFile && it.extension.lowercase() in Formats.all }.take(50_000).toList() }.distinctBy { it.path }.map(::found) }; return files.read(l, "own.json") }
    private val beside = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun found(f: File) = OwnFiles.Found(f.path, f.name, f.lastModified(), { f.path }, beside.getOrPut(f.parent) { f.parentFile.listFiles { x -> x.extension.lowercase() in listOf("jpg", "jpeg", "png") }?.minByOrNull { if (Regex("cover|folder|front", RegexOption.IGNORE_CASE).containsMatchIn(it.name)) 0 else 1 }?.toURI()?.toString().orEmpty() }.ifEmpty { null }, open = { f.inputStream() })
    internal fun read(f: File): Track = files.one(found(f))

    private fun place(id: String) = if (id.isEmpty()) File(music(), "1-wave") else File(id)
    override fun places(): List<Place> { val l = mutableListOf(Place("", "Music/1-wave", place("").path, room(place("")))); File(user, "Downloads").takeIf { it.isDirectory }?.let { val f = File(it, "1-wave"); l += Place(f.path, "Downloads/1-wave", f.path, room(f)) }
        val drives = if (mac) Mac.drives() else if (windows) File.listRoots().filter { !it.path.startsWith(System.getenv("SystemDrive") ?: "C:", true) } else listOf("/media/${System.getProperty("user.name")}", "/run/media/${System.getProperty("user.name")}").flatMap { File(it).listFiles()?.toList().orEmpty() }
        drives.filter { it.isDirectory && it.totalSpace > 0 && it.canWrite() }.forEach { val f = File(it, "1-wave"); l += Place(f.path, if (windows) "Drive ${it.path.take(2)}" else it.name, f.path, it.usableSpace) }; return l }
    private fun room(f: File): Long { var x: File? = f; while (x != null && !x.exists()) x = x.parentFile; return x?.usableSpace ?: -1 }
    override fun placed(id: String) = places().firstOrNull { it.id == id } ?: File(id).let { Place(id, it.name.ifEmpty { id }, it.path, room(it)) }
    override val picksPlace get() = true; override val reveals get() = true
    override fun reveal(file: String?, place: String) { val f = file?.let(::File)?.takeIf { it.exists() }; val d = f?.parentFile ?: place(place).apply { mkdirs() }; if (mac) return Mac.reveal(f, d); Thread { runCatching { if (windows) (if (f != null) ProcessBuilder("explorer.exe", "/select,${f.path}") else ProcessBuilder("explorer.exe", d.path)).start()
        else if (f == null || ProcessBuilder("dbus-send", "--session", "--print-reply", "--dest=org.freedesktop.FileManager1", "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems", "array:string:${f.toURI().toString().replaceFirst("file:/", "file:///").replace(",", "%2C")}", "string:").redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() } != 0) ProcessBuilder("xdg-open", d.path).start() } }.start() }
    /** The bar on the app's button in the taskbar or the dock, and a word when all has arrived. */
    var dock: ((Loading?) -> Unit)? = null; var notes: ((String, String) -> Unit)? = null; private val bar by lazy { runCatching { java.awt.Taskbar.getTaskbar().takeIf { it.isSupported(java.awt.Taskbar.Feature.PROGRESS_VALUE_WINDOW) } }.getOrNull() }
    override fun loading(l: Loading?) { if (mac) return Mac.progress(l?.takeIf { it.left > 0 || it.paused }?.share); val w = window; if (w != null) bar?.let { b -> runCatching { if (l == null || l.left == 0 && !l.paused) b.setWindowProgressState(w, java.awt.Taskbar.State.OFF) else { b.setWindowProgressState(w, if (l.paused) java.awt.Taskbar.State.PAUSED else java.awt.Taskbar.State.NORMAL); b.setWindowProgressValue(w, (l.share * 100).toInt().coerceIn(0, 100)) } } }; dock?.invoke(l) }
    override fun loaded(last: Track, count: Int) { if (window?.isActive == true) return; val s = if (count > 1) "$count songs are on this computer" else "“${last.title}” is on this computer"
        if (mac) Mac.say("Downloads", s) else if (windows) notes?.invoke("Downloads", s) else Thread { runCatching { ProcessBuilder("notify-send", "-a", "1-wave", "-i", "1-wave", "Downloads", s).start() } }.start() }

    override suspend fun store(song: File, t: Track, codec: String, place: String): String {
        val lyrics = withTimeoutOrNull(8000) { runCatching { LyricsFinder.find(t) }.getOrNull() }
        return withContext(Dispatchers.IO) {
            val to = place(place).apply { mkdirs() }; if (!to.isDirectory || !to.canWrite()) throw java.io.IOException("The folder ${to.path} can't be written to"); var out = File(to, "${Tagger.name(t)}.${Tagger.extension(codec)}"); var n = 2; /* Taken at once: two songs of one name may arrive together. */ synchronized(waste) { while (!out.createNewFile()) out = File(to, "${Tagger.name(t)} (${n++}).${Tagger.extension(codec)}"); /* A name that is free again belongs to the new song. */ if (waste.exists()) wasted(wasted() - out.path) }
            val cover = t.art?.takeIf { it.startsWith("http") }?.let { runCatching { YtMusic.ways(it, 1200).firstNotNullOfOrNull { w -> Net.media.newCall(Net.request(w)).execute().use { r -> if (r.isSuccessful) r.body.bytes() else null } } }.getOrNull() }?.takeIf { it.size > 3 && it[0] == 0xFF.toByte() && it[1] == 0xD8.toByte() }
            fun run(a: List<String>) = ProcessBuilder(listOf(ffmpeg, "-nostdin") + a).redirectErrorStream(true).start().let { p -> p.inputStream.readBytes(); p.waitFor() == 0 }
            // Other songs may be written at the same moment, so only its own folder is cleared away. What was stopped or failed leaves nothing behind.
            val work = File(cache, "tags-${java.util.UUID.randomUUID()}")
            try { if (!Tagger.write(song, out, t, codec, cover, lyrics, work, ::run) && !Tagger.write(song, out, t, codec, null, null, work, ::run)) throw java.io.IOException("The file couldn't be written"); ensureActive(); out.path }
            catch (e: Exception) { out.delete(); throw e } finally { work.deleteRecursively() }
        }
    }
    /** Windows deletes no file that is being read, as that of the song that plays. Such a one is written down and goes as soon as it can, at the latest when the app is opened again. */
    private val waste = File(dir, "waste.txt"); private var emptying: Job? = null; internal var erase: (File) -> Boolean = { it.delete() }
    private fun wasted() = runCatching { waste.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
    private fun wasted(l: List<String>) { runCatching { if (l.isEmpty()) waste.delete() else waste.writeText(l.joinToString("\n")) } }
    override fun remove(file: String) { val f = File(file); if (!f.isAbsolute || !f.isFile || f.extension.lowercase() !in Formats.all) return
        synchronized(waste) { if (erase(f) || !f.exists()) return; wasted(wasted() - f.path + f.path) }; empty(4000) }
    /** Tries what is written down until all of it is gone. */
    internal fun empty(pause: Long) { synchronized(waste) { if (emptying?.isActive == true || !waste.exists()) return; emptying = CoroutineScope(Dispatchers.IO).launch { while (true) { if (synchronized(waste) { wasted(wasted().filter { val f = File(it); f.exists() && !erase(f) }); if (waste.exists()) false else { emptying = null; true } }) break; delay(pause) } } } }

    // ---- the second reader
    private val once = Mutex()
    override suspend fun second(id: String): List<Stream> = withContext(Dispatchers.IO) {
        val exe = once.withLock { reader() } ?: return@withContext emptyList()
        val p = ProcessBuilder(exe.path, "--dump-single-json", "--no-playlist", "--no-warnings", "--socket-timeout", "10", "https://www.youtube.com/watch?v=$id").redirectError(ProcessBuilder.Redirect.DISCARD).apply { Net.proxy?.let { x -> listOf("http_proxy", "https_proxy").forEach { k -> environment()[k] = x.full } } }.start()
        parseReader(said(p))
    }
    /** What a program says. A read from it can't be interrupted, so giving up ends the program, with all that it has started. */
    internal suspend fun said(p: Process): String = withContext(Dispatchers.IO) { suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { runCatching { p.descendants().forEach { it.destroyForcibly() } }; p.destroyForcibly() }
        c.resumeWith(runCatching { p.inputStream.bufferedReader().use { it.readText() } })
    } }
    private var renewing: Job? = null
    /** The reader that is here is used at once; a newer one is fetched beside it, for the next time. */
    private fun reader(): File? {
        val f = File(dir, "reader/" + if (windows) "yt-dlp.exe" else "yt-dlp")
        if (!f.exists()) return fetchReader(f)
        if (System.currentTimeMillis() - f.lastModified() >= 7 * 86_400_000L && renewing?.isActive != true) renewing = CoroutineScope(Dispatchers.IO).launch { delay(20_000); once.withLock { fetchReader(f) } }
        return f
    }
    private fun fetchReader(f: File): File? {
        val arm = System.getProperty("os.arch") in listOf("aarch64", "arm64"); val name = if (windows) (if (arm) "yt-dlp_arm64.exe" else "yt-dlp.exe") else if (mac) "yt-dlp_macos" else if (arm) "yt-dlp_linux_aarch64" else "yt-dlp_linux"; val at = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/"
        return runCatching {
            fun get(u: String) = Net.media.newCall(Net.request(u)).execute().use { r -> if (!r.isSuccessful) throw HttpError(r.code, u); r.body.bytes() }
            val want = String(get(at + "SHA2-256SUMS")).lines().first { it.endsWith("  $name") }.substringBefore(' '); val b = get(at + name)
            if (java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) } != want) throw java.io.IOException("damaged")
            f.parentFile.mkdirs(); val n = File(f.path + ".new"); n.writeBytes(b); n.setExecutable(true); f.delete(); n.renameTo(f); f
        }.getOrElse { f.takeIf { it.exists() } }
    }

    private val secrets = File(dir, "private.json")
    private fun all() = runCatching { json.decodeFromString<Map<String, String>>(secrets.readText()) }.getOrDefault(emptyMap())
    override fun secret(key: String) = all()[key]
    override fun secret(key: String, value: String?) { dir.mkdirs(); if (!secrets.exists()) { secrets.createNewFile(); secrets.setReadable(false, false); secrets.setReadable(true, true); secrets.setWritable(false, false); secrets.setWritable(true, true) }; secrets.writeText(json.encodeToString(if (value == null) all() - key else all() + (key to value))) }

    // ---- updates
    private val image = System.getenv("APPIMAGE")
    override fun updateFile(names: List<String>): String? { if (mac) return Mac.release(names); val arm = System.getProperty("os.arch") in listOf("aarch64", "arm64")
        return names.firstOrNull { n -> when { windows -> n.endsWith("-Setup.exe") && ("ARM64" in n) == arm; image != null -> n.endsWith(".AppImage"); else -> n.endsWith(".deb") } } }
    override fun install(file: File) {
        when {
            mac -> Thread({ Mac.install(file) { kotlin.system.exitProcess(0) } }, "update").start()
            windows -> { ProcessBuilder(file.path, "/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/RELAUNCH=1").start(); kotlin.system.exitProcess(0) }
            image != null -> { val t = File(image); val n = File("$image.new"); try { file.copyTo(n, true); n.setExecutable(true); if (!n.renameTo(t)) throw java.io.IOException("${t.parent} can't be written to") } catch (e: Exception) { n.delete(); throw e }; ProcessBuilder(t.path).start(); kotlin.system.exitProcess(0) }
            else -> Thread({ val ok = runCatching { ProcessBuilder("pkexec", "apt-get", "install", "-y", file.path).inheritIO().start().waitFor() == 0 }.getOrDefault(false); if (ok) { ProcessBuilder("/opt/1-wave/bin/1-wave").start(); kotlin.system.exitProcess(0) } else open(file.parent) }, "update").start()
        }
    }
    override fun licences() = (parts?.let { File(it, "LICENCES.txt") }?.takeIf { it.exists() } ?: File("licences/LICENCES.txt")).let { runCatching { it.readText() }.getOrDefault("The texts are in the folder of the app.") }
}

internal interface SortLibrary : com.sun.jna.Library {
    fun wave_sort(data: ShortArray, length: Int, offsets: IntArray, count: Int, output: IntArray): Int
}

internal object LocalOrder {
    private val library by lazy {
        runCatching {
            val name = System.mapLibraryName("wave_sort")
            // On a Mac it lies signed inside the app: a copy unpacked elsewhere could be turned away.
            System.getProperty("bbmplay.native")?.let { File(it, name) }?.takeIf { it.isFile }?.let { return@runCatching com.sun.jna.Native.load(it.path, SortLibrary::class.java) }
            val stream = LocalOrder::class.java.getResourceAsStream("/native/$name") ?: return@runCatching null
            val file = stream.use { src ->
                val path = kotlin.io.path.createTempFile("wave-sort-", "-" + name).toFile()
                path.deleteOnExit()
                path.outputStream().use { src.copyTo(it) }
                path
            }
            com.sun.jna.Native.load(file.absolutePath, SortLibrary::class.java)
        }.getOrNull()
    }

    fun sort(keys: List<String>): IntArray? {
        val lib = library ?: return null
        val length = keys.sumOf { it.length.toLong() }
        if (length !in 1L..16_000_000L || keys.size > 1_000_000) return null
        val data = ShortArray(length.toInt())
        val offsets = IntArray(keys.size + 1)
        var pos = 0
        keys.forEachIndexed { i, s ->
            for (unit in s) data[pos++] = unit.code.toShort()
            offsets[i + 1] = pos
        }
        val out = IntArray(keys.size)
        return runCatching {
            if (lib.wave_sort(data, data.size, offsets, keys.size, out) == 1) out else null
        }.getOrNull()
    }
}

/** The lens of the smoked glass, as a program for Skia. */
internal fun bend(): app.bbmplay.ui.GlassLens? = runCatching { org.jetbrains.skia.RuntimeEffect.makeForShader(app.bbmplay.ui.Smoke.LENS) }.getOrNull()?.let { program ->
    app.bbmplay.ui.GlassLens { w, h, edge, depth, through, corner, bright, base -> val b = org.jetbrains.skia.RuntimeShaderBuilder(program); b.uniform("size", w, h); b.uniform("edge", edge); b.uniform("depth", depth); b.uniform("through", through); b.uniform("corner", corner); b.uniform("bright", bright); b.uniform("base", base)
        org.jetbrains.skia.ImageFilter.makeRuntimeShader(b, "content", null).asComposeRenderEffect() } }
