package app.bbmplay

import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Taskbar
import java.io.File

/** What only a Mac has. Nothing here runs on another system. */
internal object Mac {
    private val user: String get() = System.getProperty("user.home")
    val home get() = File(user, "Library/Application Support/1-wave")
    val cache get() = File(user, "Library/Caches/1-wave")

    /** The app as it lies in the Applications folder; null when it runs from its source. */
    val bundle: File? by lazy { System.getProperty("bbmplay.parts")?.let(::File)?.let(::bundleOf) }
    internal fun bundleOf(parts: File): File? = generateSequence(parts) { it.parentFile }.firstOrNull { it.name.endsWith(".app") }

    /** Before the first window: the menus go to the top of the screen, and the title bar follows light and dark. */
    fun prepare() {
        System.setProperty("apple.laf.useScreenMenuBar", "true"); System.setProperty("apple.awt.application.name", "1-wave"); System.setProperty("apple.awt.application.appearance", "system")
        runCatching { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) }
    }

    /** A click on the app in the Dock, Command-Q or shutting down the Mac, and Command-comma. */
    fun answer(open: () -> Unit, settings: () -> Unit, leave: () -> Unit) {
        val d = runCatching { Desktop.getDesktop() }.getOrNull() ?: return
        runCatching { d.addAppEventListener(object : java.awt.desktop.AppReopenedListener { override fun appReopened(e: java.awt.desktop.AppReopenedEvent) = open() }) }
        runCatching { d.setPreferencesHandler { settings() } }
        runCatching { d.setQuitHandler { _, r -> runCatching(leave); r.performQuit() } }
    }

    /** Brings the app before the others. Raising its window alone does that only within the app itself. */
    fun front() { runCatching { Desktop.getDesktop().requestForeground(true) } }

    /** The page reaches up behind the title bar, so that both have one colour. */
    fun dress(w: javax.swing.RootPaneContainer) { for ((k, v) in listOf("apple.awt.fullWindowContent" to true, "apple.awt.transparentTitleBar" to true, "apple.awt.windowTitleVisible" to false)) w.rootPane.putClientProperty(k, v) }

    private fun run(vararg c: String) { runCatching { ProcessBuilder(*c).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() } }
    fun open(what: String) = run("/usr/bin/open", what)
    /** The Finder with the file marked, or with the folder open. */
    fun reveal(file: File?, folder: File) = if (file != null) run("/usr/bin/open", "-R", file.path) else open(folder.path)
    /** The words go in as arguments, never as part of the script: a title may hold anything. */
    fun say(title: String, text: String) = run("/usr/bin/osascript", "-e", "on run a", "-e", "display notification (item 2 of a) with title (item 1 of a)", "-e", "end run", title, text)

    /** The bar on the app's sign in the Dock; null takes it away. */
    fun progress(share: Float?) { runCatching { Taskbar.getTaskbar().setProgressValue(share?.let { (it * 100).toInt().coerceIn(0, 100) } ?: -1) } }

    /** The Mac's own window for choosing a folder. It must be asked for on the thread of the windows. */
    fun folder(owner: Frame?, title: String, from: File): File? {
        val key = "apple.awt.fileDialogForDirectories"; System.setProperty(key, "true")
        try { val d = FileDialog(owner, title, FileDialog.LOAD); d.directory = from.path; d.isVisible = true; return d.file?.let { File(d.directory, it) } } finally { System.clearProperty(key) }
    }

    /** Sticks and drives that are plugged in. The Mac's own disk stands among them as a link to "/". */
    fun drives(root: File = File("/Volumes")): List<File> = root.listFiles().orEmpty().filter { !it.name.startsWith(".") && !it.name.startsWith("com.apple.") && it.isDirectory && runCatching { it.canonicalPath != "/" }.getOrDefault(false) }.sortedBy { it.name }
    /** Folders that the Finder shows as one file, and that belong to Apple's own apps. Looking into them would only make the Mac ask for a permission. */
    fun closed(folder: File) = folder.extension.lowercase() in setOf("musiclibrary", "tvlibrary", "photoslibrary", "imovielibrary", "band", "logicx", "app")

    /** The file of a release for this Mac. */
    fun release(names: List<String>, arch: String = System.getProperty("os.arch")): String? = names.firstOrNull { it.endsWith(if (arch in listOf("aarch64", "arm64")) "-macOS-arm64.dmg" else "-macOS-x64.dmg") }

    /** Puts the new version in the place of this one and starts it. Where that isn't possible, the disk image opens, and the app is dragged over by hand. */
    fun install(image: File, app: File? = bundle, leave: () -> Unit) {
        // Opened straight from the disk image or the downloads, macOS runs a hidden copy that nobody can replace.
        val place = app?.takeIf { it.isDirectory && it.parentFile.canWrite() && "/AppTranslocation/" !in it.path }
        val ready = place != null && runCatching { script(FETCH, image.path, place.path).start().waitFor() == 0 }.getOrDefault(false)
        if (!ready) { open(image.path); return }
        if (runCatching { script(SWAP, ProcessHandle.current().pid().toString(), place.path, image.path).start() }.isSuccess) leave() else open(image.path)
    }
    internal fun script(text: String, vararg a: String): ProcessBuilder = ProcessBuilder(listOf("/bin/sh", "-c", text, "1-wave") + a).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectInput(File("/dev/null"))

    /** Image, app: lays the new version beside the old one and looks whether it is whole. An app signed by its maker takes only one signed by the same maker. */
    internal const val FETCH = $$"""image="$1"; app="$2"; new="$app.new"; at="$(mktemp -d "${TMPDIR:-/tmp}/1-wave.XXXXXX")" || exit 1
done_with() { hdiutil detach "$at" -force; rmdir "$at"; [ "$1" = 0 ] || rm -rf "$new"; exit "$1"; }
rm -rf "$new"
hdiutil attach "$image" -nobrowse -readonly -noautoopen -mountpoint "$at" || done_with 1
ditto "$at/1-wave.app" "$new" || done_with 1
codesign --verify --deep --strict "$new" || done_with 1
maker="$(codesign -d -r- "$app" 2>/dev/null | sed -n 's/^.*designated => //p')"
case "$maker" in *"anchor apple generic"*) codesign --verify -R="$maker" "$new" || done_with 1;; esac
done_with 0"""

    /** Process, app, image: waits until the app has gone, changes the two and starts the new one. The old one stays until the new one is in its place. */
    internal const val SWAP = $$"""app="$2"; n=0
while kill -0 "$1" 2>/dev/null && [ "$n" -lt 60 ]; do sleep 0.5; n=$((n + 1)); done
rm -rf "$app.old"
if mv "$app" "$app.old" && mv "$app.new" "$app"; then rm -rf "$app.old"; open "$app"
else [ -d "$app" ] || mv "$app.old" "$app"; rm -rf "$app.new"; open "$app"; open "$3"; fi"""
}
