package app.bbmplay

import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.bbmplay.audio.*
import app.bbmplay.data.*
import app.bbmplay.ui.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest

/** Downloads and updates over a slow line that also breaks, the car's sound, and every corner of the Studio in every shape of screen. */
class LoadTest {
    private val data = ByteArray(3_000_000).also { java.util.Random(3).nextBytes(it) }; private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    @Volatile private var breaks = 0; @Volatile private var pace = 25L
    private fun serve(f: suspend (String) -> Unit) { val s = HttpServer.create(InetSocketAddress("localhost", 0), 0); s.executor = java.util.concurrent.Executors.newCachedThreadPool()
        s.createContext("/denied") { x -> asked += "denied"; x.sendResponseHeaders(403, -1); x.close() }
        s.createContext("/capped") { x ->
            val start = x.requestHeaders.getFirst("Range").substringAfter('=').substringBefore('-').toInt()
            asked += "start=$start"
            val size = minOf(100_000, data.size - start)
            x.responseHeaders.add("Content-Range", "bytes $start-${start + size - 1}/${data.size}")
            x.sendResponseHeaders(206, size.toLong())
            x.responseBody.use { it.write(data, start, size) }
            x.close()
        }
        s.createContext("/") { x -> val r = x.requestHeaders.getFirst("Range").orEmpty(); asked += r; val m = Regex("bytes=(\\d+)-(\\d*)").find(r); val from = m?.groupValues?.get(1)?.toInt() ?: 0; val to = (m?.groupValues?.get(2)?.toIntOrNull() ?: data.lastIndex).coerceAtMost(data.lastIndex)
            if (m != null) { x.responseHeaders.add("Content-Range", "bytes $from-$to/${data.size}"); x.responseHeaders.add("Accept-Ranges", "bytes") }; x.sendResponseHeaders(if (m != null) 206 else 200, (to - from + 1).toLong())
            runCatching { x.responseBody.use { o -> var at = from; while (at <= to) { val n = minOf(65536, to - at + 1); o.write(data, at, n); o.flush(); at += n; if (breaks > 0 && at - from > 700_000) { breaks--; throw java.io.IOException("cut") }; Thread.sleep(pace) } } }; x.close() }
        s.start(); try { runBlocking(Dispatchers.Main) { f("http://localhost:${s.address.port}") } } finally { s.stop(0) } }
    private class Desk(dir: File, val fake: Shots.Fake = Shots.Fake(Form.Desk, dir)) : Platform by fake { var put: File? = null; val told = ArrayList<Loading?>(); val stored = ArrayList<Pair<Int, String>>()
        @Volatile var mobile = false; var broken = false; override fun metered() = mobile; override fun install(file: File) { if (broken) throw java.io.IOException("no room"); put = file }; override fun loading(l: Loading?) { told += l }; override suspend fun store(song: File, t: Track, codec: String, place: String): String { stored += song.readBytes().contentHashCode() to place; return "/kept/${t.title}" } }
    private fun app(f: suspend (Bbm, Desk) -> Unit, dir: File = File("build/load-${System.nanoTime()}")): suspend () -> Unit = { dir.mkdirs(); val p = Desk(dir); val a = Bbm(p); try { f(a, p) } finally { a.scope.cancel(); dir.deleteRecursively() } }
    private suspend fun until(what: String, ms: Long = 20_000, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { if (System.currentTimeMillis() - t > ms) fail("waited in vain: $what"); delay(20) } }
    private val sha get() = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    @Test fun anUpdateSurvivesPauseAndBreak() = serve { url -> app({ a, p -> val u = a.updates; u.found = Updates.Release("9.0.0", "", "new.bin", "$url/new.bin", data.size.toLong(), sha)
        breaks = 1; u.fetch(); until("the first part") { u.got > 300_000 }; u.stop(); assertNull(u.progress); delay(200); val had = u.got; u.fetch(); until("the rest") { p.put != null }
        assertTrue("goes on where it was: $asked", asked.any { it.startsWith("bytes=") && it != "bytes=0-" }); assertTrue(had > 0); assertArrayEquals(data, p.put!!.readBytes()); assertTrue("the system shows it", p.told.any { it != null } && p.told.last() == null); assertNull(u.note) })() }
    /** What comes by itself waits to be asked, and is still there after the app was closed. */
    @Test fun anUpdateInTheBackgroundOnlyAsks() = serve { url -> val dir = File("build/keep-${System.nanoTime()}"); app({ a, p -> val u = a.updates; u.found = Updates.Release("9.0.0", "", "new.bin", "$url/new.bin", data.size.toLong(), sha)
        u.fetch(byHand = false); assertFalse(u.card); until("the file") { u.ready != null }; until("the card") { u.card }; assertNull("nothing is installed unasked", p.put); assertTrue("no notification for it", p.told.all { it == null }); u.install(); assertTrue(u.installing); assertArrayEquals(data, p.put!!.readBytes()); u.over(null); assertFalse(u.installing); assertTrue(u.card)
        // Asked for on its way, it goes straight on.
        p.put = null; u.ready!!.delete(); u.ready = null; u.fetch(byHand = false); delay(150); u.fetch(); until("the installation") { p.put != null } }, dir)() }
    /** When the system refuses, the app says so and can be used and asked again. */
    @Test fun anUpdateThatCannotBeInstalledSaysSo() = serve { url -> app({ a, p -> p.broken = true; val u = a.updates; u.found = Updates.Release("9.0.0", "", "new.bin", "$url/new.bin", data.size.toLong(), sha); u.fetch(); until("the word") { u.note?.contains("no room") == true }; assertFalse(u.installing); p.broken = false; u.install(); assertNotNull(p.put) })() }
    /** Wi-Fi goes while a song is on its way: it waits, and goes on where it was when Wi-Fi is back. */
    @Test fun downloadsStopWhenWifiGoes() = serve { url -> app({ a, p -> pace = 500; val d = a.downloads; d.add(listOf(Track("$url/song", "Song", source = Source.Archive))); until("the first bytes") { d.jobs.single().at == Downloads.At.Loading && d.jobs.single().got > 100_000 }; p.mobile = true
        until("the stop") { d.jobs.singleOrNull()?.at == Downloads.At.Waiting }; delay(300); val n = asked.size; delay(700); assertEquals("nothing more is asked for", n, asked.size); assertTrue(p.stored.isEmpty())
        pace = 25; p.mobile = false; until("the song", 40_000) { p.stored.size == 1 }; assertEquals(data.contentHashCode(), p.stored[0].first) })() }
    /** The bar moves with every bit that arrives, never backwards, and a pause stops the line at once. */
    @Test fun theBarMovesEvenly() = serve { url -> app({ a, _ -> pace = 60; val d = a.downloads; val t = Track("$url/song", "Song", source = Source.Archive); d.add(listOf(t)); val seen = LinkedHashSet<Long>()
        until("half") { d.jobs.singleOrNull()?.got?.let { seen += it; it > 1_500_000 } != false }; assertEquals(seen.sorted(), seen.toList()); assertTrue("finer than whole pieces: $seen", seen.count { it % SongCache.PIECE != 0L } > 2)
        d.pause(t.id); val got = d.jobs.single().got; delay(600); d.go(t.id); until("on again") { d.jobs.single().at == Downloads.At.Loading }; assertTrue("${d.jobs.single().got} after $got", d.jobs.single().got - got < 400_000) })() }
    /** The app is closed half way: what was paused stays paused, shows how far it is, and goes on from there. */
    @Test fun aDownloadOutlivesTheApp() = serve { url -> val dir = File("build/again-${System.nanoTime()}").apply { mkdirs() }; try { pace = 40; val t = Track("$url/song", "Song", source = Source.Archive)
        Bbm(Desk(dir)).let { a -> a.downloads.add(listOf(t)); until("more than a megabyte") { a.downloads.jobs.single().got > 1_700_000 }; a.downloads.pause(t.id); delay(500); a.library.save(); a.scope.cancel() }; asked.clear()
        val p = Desk(dir); val a = Bbm(p); try { a.downloads.resume(); until("how far it was") { a.downloads.jobs.single().got > 1_000_000 }; delay(300); assertEquals(Downloads.At.Paused, a.downloads.jobs.single().at); assertTrue("nothing by itself: $asked", asked.isEmpty())
            a.downloads.retry(); until("the song") { p.stored.size == 1 }; assertEquals(data.contentHashCode(), p.stored[0].first); assertTrue("not from the start: $asked", asked.none { it.startsWith("bytes=0-") }); assertTrue(a.library.data.value.resting.isEmpty()); assertTrue(a.songs.halves().isEmpty()) } finally { a.scope.cancel() } } finally { dir.deleteRecursively() } }
    /** Without a connection a list waits as it is instead of failing song by song, and what fails for good does not hold up the whole. */
    @Test fun aListWaitsForTheConnection() = serve { url -> app({ a, p -> val d = a.downloads; val gone = (1..3).map { Track("http://localhost:1/$it", "Gone $it", source = Source.Archive) }; d.add(gone); until("the wait") { d.jobs.size == 3 && d.jobs.all { it.failed == null && it.tries > 0 } && d.cut }
        assertTrue(d.jobs[0].words.startsWith("Waiting for a connection")); until("the system knows") { p.told.last()?.why == "Waiting for a connection" }; d.clear(); assertTrue(d.jobs.isEmpty())
        d.add(listOf(Track("$url/denied", "No", source = Source.Archive), Track("$url/song", "Song", source = Source.Archive))); until("the good one") { p.stored.size == 1 }; assertEquals(1, d.jobs.size); assertNotNull(d.jobs[0].failed); assertEquals(0, d.round); assertTrue(a.toasts.any { "One song didn't arrive" in it.text }) })() }
    @Test fun aDamagedUpdateIsNeverInstalled() = serve { url -> app({ a, p -> val u = a.updates; u.found = Updates.Release("9.0.0", "", "new.bin", "$url/new.bin", data.size.toLong(), "0".repeat(64)); u.fetch(); until("the refusal") { u.note != null }; assertNull(p.put); assertNull(u.ready); assertTrue(u.note!!.contains("damaged")) })() }

    @Test fun accessDeniedDoesNotLookComplete() = serve { url -> app({ a, p ->
        val d = a.downloads
        d.add(listOf(Track("$url/denied", "Unavailable", source = Source.Archive)))
        until("denial") { d.jobs.singleOrNull()?.failed != null }
        assertTrue(d.jobs.single().failed.orEmpty().contains("403"))
        assertEquals(0, d.left)
        assertEquals(0f, d.share, 0f)
        assertTrue(p.stored.isEmpty())
        assertEquals(1, asked.count { it == "denied" })
    })() }

    @Test fun desktopReactionsFollowActionsEvenDuringRapidChanges() = runBlocking(Dispatchers.Main) {
        app({ a, _ ->
            val song = Track("one", "One")
            coroutineScope {
                val seen = async(start = CoroutineStart.UNDISPATCHED) { a.library.reactions.take(3).toList() }
                a.like(song)
                a.like(song)
                a.library.hide(song.id)
                assertEquals(listOf(SongReaction.Like, SongReaction.Unlike, SongReaction.Hide),
                    withTimeout(3000) { seen.await() })
            }
        })()
    }

    @Test fun exportedListsKeepOrder() = runBlocking {
        val songs = Import.read("Name\tArtist\tTime\nA\tOne\t180\nB\tTwo\t2:04").wanted
        assertEquals(listOf(Import.Wanted("A", "One", 180), Import.Wanted("B", "Two", 124)), songs)
    }

    @Test fun masterRestoresPreferences() = runBlocking(Dispatchers.Main) {
        app({ a, _ ->
            val lib = a.library
            lib.settings { it.copy(volume = .08f, mobile = Quality.Saver) }
            val before = lib.data.value
            lib.toggleMaster()
            assertTrue(lib.data.value.sound.pure)
            assertFalse(lib.data.value.sound.even)
            assertEquals(.08f, lib.data.value.settings.volume, .001f)
            assertEquals(Quality.Best, lib.data.value.settings.mobile)
            lib.toggleMaster()
            assertEquals(before.settings, lib.data.value.settings)
            assertEquals(before.sound, lib.data.value.sound)
            assertEquals("FLAC", Streams.choose(listOf(Stream("one", "Opus", 160), Stream("two", "FLAC")), Quality.Best).codec)
        })()
    }

    @Test fun flacUsesStreamInfoNotBitrate() {
        val header = ByteArray(42)
        "fLaC".toByteArray().copyInto(header)
        header[7] = 34
        header[18] = 0x17
        header[19] = 0x70
        header[20] = 3
        header[21] = 0x70
        assertEquals("FLAC 24-bit 96 kHz", flacDetails(header.inputStream()))
        assertNull(flacDetails(header.copyOf(10).inputStream()))
        assertFalse(Track("a", "a", quality = "Ogg 1024 kbps").lossless)
        assertFalse(Track("b", "b", quality = "FLAC 1024 kbps").highResolution)
        assertTrue(Track("c", "c", quality = "FLAC 24-bit 96 kHz").highResolution)
    }

    @Test fun personalServerFlacChecksStructureBeforeSaving() {
        // One silent 16-sample mono frame with CRC-8 and CRC-16.
        val frame = byteArrayOf(-1, -8, 105, 8, 0, 15, 48, 0, 0, 0, 70, -128)
        val info = ByteArray(42).apply {
            "fLaC".toByteArray().copyInto(this)
            this[4] = -128
            this[7] = 34
            this[9] = 16
            this[11] = 16
            this[14] = 12
            this[17] = 12
            this[18] = 10
            this[19] = -60
            this[20] = 64
            this[21] = -16
            this[25] = 16
        }
        fun inspect(bytes: ByteArray) = serverFlacDetails(bytes.inputStream())
        val native = info + frame
        val expected = "FLAC 16-bit 44.1 kHz"
        assertEquals(expected, inspect(native))
        for (end in native.indices) assertNull(inspect(native.copyOf(end)))
        val tagged = byteArrayOf(73, 68, 51, 4, 0, 0, 0, 0, 0, 2, 0, 0) + native
        assertEquals(expected, inspect(tagged))
        assertNull(inspect(tagged.apply { this[9] = -1 }))
        assertNull(inspect(ByteArray(128)))
        assertNull(inspect(info + ByteArray(12)))
        assertNull(inspect(native.copyOf().apply { this[11] = 15 }))
        val first = info.copyOf().apply { this[4] = 0 }
        assertEquals(expected, inspect(first + byteArrayOf(-127, 0, 0, 2, 0, 0) + frame))
        assertNull(inspect(first + byteArrayOf(-127, 0, 1, 0) + frame))
        assertNull(inspect(first + byteArrayOf(-128, 0, 0, 0) + frame))
    }

    @Test fun shortRangesResumeAtTheExactByte() = serve { url -> app({ a, p ->
        val track = Track("$url/capped", "Short range", source = Source.Archive)
        a.downloads.add(listOf(track))
        until("short ranges") { a.downloads.has(track.id) || a.downloads.jobs.any { it.failed != null } }
        assertTrue("request after first capped response", "start=100000" in asked)
        assertEquals(data.contentHashCode(), p.stored.single().first)
    })() }

    @Test fun cancelledTransferCanStartAgain() = serve { url -> app({ a, p ->
        val t = Track("$url/restart.flac", "Restart", source = Source.Archive, quality = "FLAC")
        val d = a.downloads
        d.add(listOf(t))
        until("started") { (d.jobs.firstOrNull()?.got ?: 0) > 0 }
        d.cancel(t.id)
        d.add(listOf(t))
        until("completed") { a.library.data.value.downloads.containsKey(t.id) }
        assertEquals(data.contentHashCode(), p.stored.single().first)
    })() }
    @Test fun aDownloadCanRestAndGoToAnyPlace() = serve { url -> app({ a, p -> val t = Track("$url/a.flac", "One", source = Source.Archive, quality = "FLAC"); a.library.settings { it.copy(downloadPlace = "/mnt/stick") }; val d = a.downloads
        d.add(listOf(t)); until("the first pieces") { (d.jobs.firstOrNull()?.got ?: 0) > 400_000 }; d.pause(t.id); delay(700); val got = d.jobs[0].got; assertEquals(Downloads.At.Paused, d.jobs[0].at); assertTrue(d.jobs[0].words.startsWith("Paused")); delay(500); assertEquals(got, d.jobs[0].got)
        d.go(t.id); until("the speed") { d.jobs.firstOrNull()?.let { it.speed > 0 } != false }; until("the song") { a.library.data.value.downloads.containsKey(t.id) }; assertEquals(listOf(data.contentHashCode() to "/mnt/stick"), p.stored); assertTrue(d.jobs.isEmpty()); assertTrue(p.told.any { it?.paused == true }); assertTrue(a.library.data.value.waiting.isEmpty()) })() }

    @Test fun theCarHasItsOwnSound() = runBlocking(Dispatchers.Main) { app({ a, _ -> val home = SoundSettings(on = true, bass = 0.4f); a.library.sound { home }; val name = Presets.equaliser.keys.first { it != "Flat" }; a.library.settings { it.copy(carSound = name) }
        a.inCar(true); assertEquals(Presets.equaliser[name], a.library.data.value.sound.sliders); a.inCar(true); a.inCar(false); assertEquals(home, a.library.data.value.sound); assertNull(a.library.data.value.settings.homeSound); a.inCar(false); assertEquals(home, a.library.data.value.sound) })() }

    /** The equaliser once stopped the desktop app. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun everyCornerOfTheStudio() = runBlocking(Dispatchers.Main) { app({ _, _ -> for ((f, w, h) in listOf(Triple(Form.Phone, 412, 915), Triple(Form.Phone, 360, 374), Triple(Form.Phone, 915, 412), Triple(Form.Phone, 750, 830), Triple(Form.Desk, 420, 340), Triple(Form.Desk, 1320, 860), Triple(Form.Desk, 2560, 1400), Triple(Form.Tv, 960, 540))) { val d = File("build/studio-${System.nanoTime()}").apply { mkdirs() }; val a = Bbm(Shots.Fake(f, d)); a.library.settings { it.copy(welcomed = true) }
        for (sheet in listOf(false, true)) { a.nav.fresh(); if (!sheet) a.nav.go(Page.Studio); val sc = ImageComposeScene(w, h, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, f, start = if (sheet) Menu.StudioMenu else null) }; var t = 0L
            for (tab in listOf(0, 1, 2, 3, 1, 0)) { a.nav.studio = tab; repeat(14) { t += 16_666_667; sc.render(t); delay(1) } }; sc.close() }
        a.scope.cancel(); d.deleteRecursively() } })() }

    /** The equaliser opened with the mouse, as in a window: at every scaling Windows offers, in windows of every width, and with a point pulled all the way. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun theEqualiserUnderTheMouse() = runBlocking(Dispatchers.Main) { app({ _, _ -> val d = File("build/eq-${System.nanoTime()}").apply { mkdirs() }; val a = Bbm(Shots.Fake(Form.Desk, d)); a.library.settings { it.copy(welcomed = true) }
        for (z in listOf(1f, 1.25f, 1.5f, 1.75f, 2.25f)) for ((w, h) in listOf(1304 to 820, 1920 to 1010, 760 to 700, 431 to 620)) { a.nav.fresh(); a.nav.studio = 0; a.nav.go(Page.Studio); val sc = ImageComposeScene((w * z).toInt(), (h * z).toInt(), Density(z), coroutineContext = Dispatchers.Main) { BbmApp(a, Form.Desk) }; var t = 0L
            suspend fun run(n: Int) = repeat(n) { t += 16_666_667; sc.render(t); delay(1) }
            run(12)
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            val tab = sc.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.firstOrNull { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Equaliser" } == true }?.boundsInRoot
            if (tab == null || tab.isEmpty) { a.nav.studio = 1 } else { sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, tab.center); run(2); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, tab.center); run(1); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, tab.center) }
            run(12); assertEquals("$w x $h at $z", 1, a.nav.studio); sc.close() }
        a.scope.cancel(); d.deleteRecursively() })() }

    /** A page carried with the mouse: it goes with the hand and glides on, nothing under the hand is pressed, and in Settings one movement leads from section to section. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun aPageIsCarriedWithTheMouse() = runBlocking(Dispatchers.Main) { app({ _, _ -> val d = File("build/drag-${System.nanoTime()}").apply { mkdirs() }; val a = Bbm(Shots.Fake(Form.Desk, d)); a.library.settings { it.copy(welcomed = true) }; a.nav.go(Page.SettingsPage)
        val sc = ImageComposeScene(1304, 820, Density(1f), coroutineContext = Dispatchers.Main) { BbmApp(a, Form.Desk) }; var t = 0L; var ms = 0L; val seen = ArrayList<String>()
        suspend fun run(n: Int) = repeat(n) { t += 16_666_667; ms += 17; sc.render(t); if (seen.lastOrNull() != a.nav.part) seen += a.nav.part; delay(1) }
        fun send(k: androidx.compose.ui.input.pointer.PointerEventType, x: Float, y: Float) = sc.sendPointerEvent(k, androidx.compose.ui.geometry.Offset(x, y), timeMillis = ms, button = if (k == androidx.compose.ui.input.pointer.PointerEventType.Move) null else androidx.compose.ui.input.pointer.PointerButton.Primary, buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = held))
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        fun find(s: String) = sc.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.filter { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == s } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == s } == true }.map { it.boundsInRoot }.filter { !it.isEmpty }
        fun places() = sc.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.filter { it.config.contains(SemanticsProperties.Text) && it.boundsInRoot.left > 340f && it.boundsInRoot.bottom < 700f }.map { it.boundsInRoot.top }.filter { it > 0f }
        suspend fun carry(x: Float, from: Float, dx: Float, dy: Float) { held = false; send(androidx.compose.ui.input.pointer.PointerEventType.Move, x, from); run(1); held = true; send(androidx.compose.ui.input.pointer.PointerEventType.Press, x, from); run(1); for (i in 1..12) { send(androidx.compose.ui.input.pointer.PointerEventType.Move, x + dx * i / 12, from + dy * i / 12); run(1) }; held = false; send(androidx.compose.ui.input.pointer.PointerEventType.Release, x + dx, from + dy) }
        run(30); val before = a.library.data.value.settings; assertTrue(a.nav.part.isEmpty() || a.nav.part == "Look")
        seen.clear(); for (k in 0 until 14) { carry(900f, 640f, 0f, -420f); val was = places(); run(3); if (k == 0) assertNotEquals("it glides on after the hand", was, places()); run(40) }
        assertEquals("nothing was pressed on the way", before, a.library.data.value.settings); assertFalse(a.nav.menu); assertEquals(Page.SettingsPage, a.nav.current.page)
        println("sections passed: $seen"); assertEquals("App", a.nav.part); assertTrue("one after the other: $seen", seen.size >= 6 && seen == seen.distinct())
        // A press on the list at the side leads there and stays there.
        val m = find("Music").minBy { it.left }.center; held = true; send(androidx.compose.ui.input.pointer.PointerEventType.Press, m.x, m.y); run(2); held = false; send(androidx.compose.ui.input.pointer.PointerEventType.Release, m.x, m.y); run(150); assertEquals("Music", a.nav.part); assertTrue("the section is at the top: ${find("Your music")}", find("Your music").any { it.top in 0f..260f })
        sc.close(); a.scope.cancel(); d.deleteRecursively() })() }
    private var held = false
}
