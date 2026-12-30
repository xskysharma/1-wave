package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** Skipped talking, repeated parts, translation, scripts, the listening diary, the proxy and Automix. */
class ExtrasTest {
    private fun folder() = kotlin.io.path.createTempDirectory("extras").toFile().apply { deleteOnExit() }

    @Test fun marksOfOtherVideosAndCutsAreIgnored() { fun seg(a: Double, b: Double, d: Double) = """{"segment":[$a,$b],"videoDuration":$d,"category":"music_offtopic"}"""
        val text = """[{"videoID":"other","segments":[${seg(0.0, 90.0, 0.0)}]},{"videoID":"mine","segments":[${seg(180.0, 200.0, 200.4)},${seg(0.0, 12.5, 0.0)},${seg(12.6, 15.0, 200.0)},${seg(50.0, 60.0, 260.0)},${seg(70.0, 70.2, 200.0)}]}]"""
        assertEquals(listOf(Span(0, 15_000), Span(180_000, 200_000)), Skips.read(text, "mine", 200_000)); assertEquals(emptyList<Span>(), Skips.read(text, "nobody", 200_000))
        assertEquals("a prank", emptyList<Span>(), Skips.read("""[{"videoID":"mine","segments":[${seg(0.0, 195.0, 0.0)}]}]""", "mine", 200_000)); assertEquals(64, Skips.scrambled("dQw4w9WgXcQ").length) }

    @Test fun manyScriptsInLatinLetters() { val l = listOf("한국어" to "Hangugeo", "사랑해" to "Saranghae", "신라" to "Silla", "독립" to "Dongnip", "좋다" to "Jota", "같이" to "Gachi", "입니다" to "Imnida", "없어" to "Eopseo", "읽어" to "Ilgeo", "보고 싶다" to "Bogo sipda", "강남" to "Gangnam", "음악" to "Eumak",
        "Привет, мир" to "Privet, mir", "Я тебя люблю" to "Ya tebya lyublyu", "ещё" to "Yeshchyo", "гетьман і пісня" to "Hetman i pisnya", "Σ' αγαπώ" to "S' agapo", "μπορώ" to "Boro", "ευχαριστώ" to "Efcharisto", "ουρανός" to "Ouranos",
        "ありがとう" to "Arigatou", "きょうしつ" to "Kyoushitsu", "ずっと" to "Zutto", "ラーメン" to "Raamen", "しゃしん" to "Shashin", "まっちゃ" to "Matcha",
        "தமிழ்" to "Thamizh", "பாட்டு" to "Paattu", "காதல்" to "Kaadhal", "வணக்கம்" to "Vanakkam", "తెలుగు" to "Telugu", "ప్రేమ" to "Prema", "ಕನ್ನಡ" to "Kannada", "ಪ್ರೀತಿ" to "Preethi", "മലയാളം" to "Malayaalam", "പാട്ട്" to "Paatt", "ગુજરાતી" to "Gujrati", "પ્રેમ" to "Prem")
        assertEquals(l.joinToString("\n") { "${it.first} ${it.second}" }, l.joinToString("\n") { "${it.first} ${Scripts.of(it.first)}" }) }
    @Test fun everyPlaceInALineKeepsItsTime() { for (s in listOf("보고 싶다 baby", "ευχαριστώ", "きょうしつ", "பாட்டு", "ગુજરાતી", "Привет", "사랑")) { val (t, at) = Scripts.trace(s); assertEquals(s.length + 1, at.size); assertEquals(t.length, at.last()); for (i in 1 until at.size) assertTrue(s, at[i] >= at[i - 1]) }
        val l = Line(0, 2000, "사랑 해요", listOf(Word(0, 1000, "사랑 "), Word(1000, 2000, "해요"))); val x = Latin.of(l); assertEquals("Sarang haeyo", x.text); assertEquals(listOf("Sarang ", "haeyo"), x.words.map { it.text }); assertEquals(l.words.map { it.start }, x.words.map { it.start })
        fun song(vararg t: String) = Lyrics(t.map { Line(0, 0, it) }, false, false, "")
        assertTrue(Latin.reads(song("hello", "사랑해"))); assertEquals("Latin", Latin.said(song("사랑해"))); assertEquals("Hinglish", Latin.said(song("तेरे"))); assertFalse(Latin.reads(song("hello Ω"))); assertFalse("kanji can't be read by rules", Latin.reads(song("夜に駆ける"))); assertFalse(Latin.reads(song("été über"))) }

    @Test fun translationKeepsLinesApart() = runBlocking<Unit> { val was = Net.cacheDir; Net.cacheDir = folder(); try { fun answer(q: String, from: String) = "[[" + q.split('\n').let { l -> l.mapIndexed { i, s -> "[\"<$s>${if (i < l.lastIndex) "\\n" else ""}\",\"$s\"]" } }.joinToString(",") + "],null,\"$from\"]"
        val l = Lyrics(listOf("uno", "", "dos", "uno", "♪").map { Line(0, 0, it) }, false, false, ""); var asked = 0
        val r = Translate.of(l, "en") { q, _ -> asked++; answer(q, "es") }; assertEquals(listOf("<uno>", "", "<dos>", "<uno>", ""), r.lines); assertEquals(1, asked)
        assertEquals("kept", r, Translate.of(l, "en") { _, _ -> error("asked again") })
        assertEquals("same language", emptyList<String>(), Translate.of(l, "es") { q, _ -> answer(q, "es") }.lines)
        // Joined lines are asked for one by one.
        assertEquals(listOf("<uno>", "", "<dos>", "<uno>", ""), Translate.of(l, "fr") { q, _ -> if ('\n' in q) "[[[\"all in one\",\"\"]],null,\"es\"]" else answer(q, "es") }.lines)
        assertTrue(Translate.batches(List(300) { "x".repeat(60) }).all { b -> b.sumOf { it.length + 1 } <= 1801 }); assertEquals("pa", Translate.target("", "pa")); assertEquals("en", Translate.target("", "xx")) } finally { Net.cacheDir = was } }

    @Test fun theDiaryWaitsAndLosesNothing() = runBlocking<Unit> { val dir = folder(); var token: String? = null; val sent = ArrayList<String>(); var fail: Exception? = null; var bad = ""
        fun make() = Listens(dir, { token }, { "" }, "1") { u, h, b -> assertEquals("https://api.listenbrainz.org/1/submit-listens", u); assertEquals("Token t", h["Authorization"]); fail?.let { throw it }; if (bad.isNotEmpty() && bad in b) throw HttpError(400, u); sent += b }
        val l = make(); val t = Track("v", "Song", listOf(Ref("Singer")), Ref("Record"), seconds = 200); l.heard(t, 5); assertEquals("without a token nothing is even kept", 0, l.left()); token = "t"; fail = java.io.IOException("off"); l.heard(t, 5); l.heard(t.copy(title = "Bad"), 6); l.heard(t.copy(title = "Last"), 7); assertEquals(3, l.left())
        fail = HttpError(401, "x//y/"); assertEquals("The token was not accepted", make().send()); fail = null; bad = "\"Bad\""; assertNull(make().send()); assertEquals(0, make().left())
        assertEquals(2, sent.size); assertTrue(sent[0].contains("\"listened_at\":5") && sent[0].contains("\"release_name\":\"Record\"") && sent[0].contains("\"duration_ms\":200000")); assertTrue("Last" in sent[1])
        assertTrue(Listens.enough(100_000, 200_000)); assertFalse(Listens.enough(99_000, 200_000)); assertTrue(Listens.enough(240_000, 900_000)); assertFalse(Listens.enough(29_000, 29_000)); assertEquals("https://my.host/1/", Listens.root("my.host/")); assertEquals("https://my.host/x/1/", Listens.root("https://my.host/x/1")) }

    @Test fun proxiesAreReadAndUsed() { assertEquals(ProxyAddress(false, "1.2.3.4", 8080), ProxyAddress.read("1.2.3.4")); assertEquals(ProxyAddress(false, "p.org", 3128, "me", "a:b@c"), ProxyAddress.read("http://me:a%3Ab%40c@p.org:3128")); assertEquals(ProxyAddress.read("http://me:a%3Ab%40c@p.org:3128"), ProxyAddress.read(ProxyAddress.read("http://me:a%3Ab%40c@p.org:3128")!!.full)); assertEquals(1080, ProxyAddress.read("socks5://h.org")!!.port); assertNull(ProxyAddress.read("ftp://x")); assertNull(ProxyAddress.read("not an address"))
        val s = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")); val seen = LinkedBlockingQueue<String>(); val th = Thread { runCatching { while (true) s.accept().use { c -> c.soTimeout = 5000; val i = c.getInputStream().bufferedReader(); val head = generateSequence { i.readLine()?.takeIf { it.isNotEmpty() } }.toList(); seen += head.first() + " " + head.any { it.startsWith("Proxy-Authorization") }
            c.getOutputStream().write((if (head.any { it == "Proxy-Authorization: " + okhttp3.Credentials.basic("me", "pw") }) "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nhi" else "HTTP/1.1 407 No\r\nProxy-Authenticate: Basic realm=\"x\"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray()) } } }.apply { isDaemon = true; start() }
        val home = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/") { x -> x.sendResponseHeaders(200, 4); x.responseBody.use { it.write("home".toByteArray()) } }; start() }
        try { Net.configureProxy(ProxyAddress(false, "127.0.0.1", s.localPort, "me", "pw")); runBlocking { assertEquals("hi", Net.text("http://music.example.com/x", tries = 1)); assertEquals("home", Net.text("http://127.0.0.1:${home.address.port}/", tries = 1)) }
            assertEquals("GET http://music.example.com/x HTTP/1.1 false", seen.poll(5, TimeUnit.SECONDS)); assertEquals("GET http://music.example.com/x HTTP/1.1 true", seen.poll(5, TimeUnit.SECONDS)); assertNull(seen.poll())
        } finally { Net.configureProxy(null); s.close(); home.stop(0); th.interrupt() }
        // SOCKS: the name goes to the proxy as it is, so that nobody else is asked for it.
        val k = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")); val name = LinkedBlockingQueue<String>(); Thread { runCatching { k.accept().use { c -> val i = java.io.DataInputStream(c.getInputStream()); val o = c.getOutputStream(); i.readByte(); i.readFully(ByteArray(i.readByte().toInt())); o.write(byteArrayOf(5, 0)); i.readFully(ByteArray(3)); if (i.readByte().toInt() == 3) { val b = ByteArray(i.readByte().toInt()); i.readFully(b); name += String(b) } else name += "address"; i.readShort(); o.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)); val r = i.bufferedReader(); while (r.readLine().isNotEmpty()) { /* the question */ }; o.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray()) } } }.apply { isDaemon = true; start() }
        try { Net.configureProxy(ProxyAddress(true, "127.0.0.1", k.localPort)); assertEquals("ok", runBlocking { Net.text("http://music.example.com/x", tries = 1) }); assertEquals("music.example.com", name.poll(5, TimeUnit.SECONDS)) } finally { Net.configureProxy(null); k.close() } }

    // ---- Automix
    /** A drum on every beat over a soft tone; silence before [from] and after [to], and a fade of [sink] ms before the end. */
    private fun song(bpm: Double, ms: Int, from: Int = 0, to: Int = ms, sink: Int = 0, rate: Int = 11025): FloatArray { val beat = 60_000 / bpm; val rnd = java.util.Random(1); return FloatArray((ms.toLong() * rate / 1000).toInt()) { i -> val t = i * 1000.0 / rate; if (t < from || t >= to) 0f else { val x = (t - from) % beat; val drum = exp(-x / 45) * sin(2 * PI * 70 * x / 1000) * 0.6 + exp(-x / 12) * rnd.nextGaussian() * 0.12; val g = if (sink > 0 && t > to - sink) 10.0.pow(-(t - (to - sink)) / sink * 1.8) else 1.0; ((drum + 0.05 * sin(2 * PI * 330 * t / 1000)) * g).toFloat() } } }
    private fun edge(f: FloatArray, at: Long = 0) = Automix.edge(Automix.Pcm(f, 11025), at)
    @Test fun findsPaceAndBeats() { for (bpm in listOf(84.0, 100.0, 120.0, 128.0, 145.0)) { val e = edge(song(bpm, 30_000, 700)); assertEquals("$bpm", 60_000 / bpm, e.beatMs, 60_000 / bpm * 0.006); assertEquals(700.0, e.from.toDouble(), 40.0); val off = e.beats.map { val x = (it - 700) % (60_000 / bpm); min(x, 60_000 / bpm - x) }; assertTrue("$bpm ${off.max()}", off.max() < 45) }
        assertEquals("a held tone has no beat", 0.0, edge(FloatArray(300_000) { (0.3 * sin(it * 0.1)).toFloat() }).beatMs, 0.0) }
    @Test fun joinsBeatOnBeat() { val a = edge(song(120.0, 32_000, 0, 30_000), 168_000); val b = edge(song(120.8, 24_000, 1200)); val m = Automix.join(a, b, 200_000)!!; assertTrue(m.beat); assertEquals(1170.0, m.inMs.toDouble(), 40.0); assertTrue("$m", m.outMs in 193_000..195_500 && m.fadeMs in 3000..4600)
        // Where the first beat of B is heard, one of A's beats is heard too.
        val at = m.outMs + (1200 - m.inMs) - 168_000; val off = at % 500; assertTrue("$m off $off", min(off, 500 - off) < 50) }
    @Test fun otherPacesFadesAndHiddenTracks() { val a = edge(song(120.0, 32_000, 0, 31_000), 168_000); val slow = edge(song(90.0, 24_000, 0)); val m = Automix.join(a, slow, 200_000)!!; assertFalse(m.beat); assertEquals(2500, m.fadeMs)
        val sinks = edge(song(120.0, 32_000, 0, 31_500, 7000), 168_000); assertNotNull(sinks.sinks); val n = Automix.join(sinks, slow, 200_000)!!; assertTrue("$n", n.outMs in 191_500..196_500 && !n.beat)
        assertNull("a long silence stays", Automix.join(edge(song(120.0, 32_000, 0, 3000), 168_000), slow, 200_000)); assertNull(Automix.join(a, edge(song(90.0, 24_000, 14_000)), 200_000))
        val x = Track("1", "A", listOf(Ref("S")), Ref("Record", "r")); assertTrue(Automix.together(x, x.copy(id = "2"))); assertFalse(Automix.together(x, x.copy(id = "2", album = Ref("Other", "o")))); assertFalse(Automix.together(x.copy(album = null), x.copy(album = null))) }

    private class Tape : FfmpegEngine.Output { val l = ArrayList<Float>(); override val bits = 32; override val delayFrames = 0; override fun write(b: FloatArray, frames: Int) { synchronized(l) { for (i in 0 until frames) l += b[2 * i] }; Thread.sleep(0, 200_000) }; override fun hold(on: Boolean) {}; override fun flush() {}; override fun close() {} }
    private fun wav(f: File, x: FloatArray): File { val b = java.nio.ByteBuffer.allocate(44 + x.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(11025).putInt(22050).putShort(2).putShort(16).put("data".toByteArray()).putInt(x.size * 2); x.forEach { b.putShort((it * 32767).roundToInt().coerceIn(-32768, 32767).toShort()) }; f.writeBytes(b.array()); return f }
    /** From files on the disk to the loudspeakers: the plan is found, the silence between the songs is gone, and the player goes on. */
    @Test fun mixesTwoRealFiles() { val d = folder(); val fa = wav(File(d, "a.wav"), song(120.0, 70_000, 0, 66_000)); val fb = wav(File(d, "b.wav"), song(120.0, 65_000, 2000)); val tape = Tape(); val said = LinkedBlockingQueue<String>(); val scope = CoroutineScope(Dispatchers.IO); val e = FfmpegEngine("ffmpeg", SongCache(File(d, "c"), scope, { 1L shl 20 }), { it.id }, { _, _ -> tape })
        e.listener = object : Engine.Listener { override fun advanced() { said += "advanced" }; override fun ended() { said += "ended" }; override fun failed(track: Track, message: String) { said += message }; override fun changed() {}; override fun measured(track: Track, lufs: Double) {} }
        fun play(f: File, s: Int, m: Mix? = null) = Playable(Track(f.path, f.name, seconds = s, source = Source.File), Stream(f.path, "WAV"), m)
        val a = play(fa, 70); val b = play(fb, 65)
        val m = Automix.plan(a.track, b.track, e.whole(a)!!, e.whole(b)!!)!!; assertTrue("$m", m.beat && m.outMs in 61_000..63_500 && m.inMs in 1900..2050)
        e.sound(SoundSettings(automix = true)); e.load(a, 55_000, true); e.next(play(fb, 65, m)); assertEquals("advanced", said.poll(20, TimeUnit.SECONDS)); assertEquals("ended", said.poll(40, TimeUnit.SECONDS)); e.release(); scope.cancel()
        assertEquals((m.outMs - 55_000 + 65_000 - m.inMs) / 1000.0, tape.l.size / 48_000.0, 0.15)
        // No gap: every half second around the change has a drum in it.
        val at = ((m.outMs - 55_000) * 48).toInt(); for (k in -4..12) { val from = at + k * 24_000; assertTrue("half second $k", (from until from + 24_000).maxOf { abs(tape.l[it]) } > 0.2f) } }

    // ---- the player
    private class Deaf : Engine { override var listener: Engine.Listener? = null; @Volatile var at = 0L; @Volatile var on = false; val jumps = ArrayList<Long>(); val loads = ArrayList<Long>(); var after: Playable? = null; var length = 200_000L
        override val playing get() = on; override val waiting = false; override val positionMs get() = at; override val durationMs get() = length; override val bufferedMs = 90_000L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { if (p != null) loads += startMs; at = startMs; on = play && p != null }; override fun next(p: Playable?) { after = p }; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { jumps += ms; at = ms }; override fun volume(v: Float) {}; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {} }
    @Test fun aPartIsRepeatedUntilItIsLetGo() = runBlocking<Unit> { val s = CoroutineScope(coroutineContext + Job()); val e = Deaf(); val p = Player(e, s, Library(folder(), CoroutineScope(Dispatchers.IO)), { t, _ -> Stream("/x/${t.id}", "FLAC") }); val l = List(2) { Track("$it", "T$it", seconds = 200, source = Source.File) }
        p.play(l); delay(60); e.at = 20_000; p.loop(10_000, null); assertNull(p.loop.value!!.b); p.loop(10_000, 10_500); assertNull("too short", p.loop.value!!.b); p.loop(10_000, 30_000); delay(300); assertTrue(e.jumps.isEmpty()); assertNull("the next song waits", e.after)
        e.at = 30_010; delay(300); assertEquals(listOf(10_000L), e.jumps); p.pause(); e.at = 31_000; delay(300); assertEquals("not while it rests", 1, e.jumps.size); p.resume(); delay(300); assertEquals(2, e.jumps.size)
        // Even at the very end of the song it begins again and doesn't go on.
        p.loop(190_000, 199_900); e.at = 200_000; e.on = false; p.ended(); delay(80); assertEquals(190_000L, e.loads.last()); assertEquals(0, p.queue.value.index)
        p.loop(null, null); assertNull(p.loop.value); e.at = 100_000; p.next(); delay(80); assertEquals(1, p.queue.value.index); p.loop(1000, 5000); p.previous(); delay(400); assertNull("another song", p.loop.value.takeIf { p.queue.value.index == 0 }); s.cancel() }

    @Test fun onlyNewLikesAreFetched() = runBlocking(Dispatchers.Main) { val d = folder(); File(d, "library.json").writeText(json.encodeToString(LibraryData.serializer(), LibraryData(liked = listOf(Track("old", "Old")), settings = Settings(keepLiked = true)))); val a = Bbm(Shots.Fake(Form.Desk, d)); delay(300); assertTrue("what was deleted stays away", a.downloads.jobs.isEmpty())
        a.downloads.jobs += Downloads.Job(Track("busy", "Busy"), Downloads.At.Paused); assertEquals(listOf("new"), a.extras.wanted(listOf(Track("busy", "Busy"), Track("new", "New"), Track("/f", "Mine", source = Source.File))).map { it.id }); a.library.like(Track("new", "New")); delay(200); assertTrue(a.downloads.jobs.any { it.track.id == "new" }); assertTrue(a.downloads.jobs.none { it.track.id == "old" })
        a.library.settings { it.copy(keepLiked = false) }; delay(100); a.library.like(Track("late", "Late")); delay(100); assertTrue(a.downloads.jobs.none { it.track.id == "late" }); a.library.settings { it.copy(keepLiked = true) }; delay(200); assertTrue(a.downloads.jobs.map { it.track.id }.containsAll(listOf("old", "late"))); a.downloads.clear(); a.scope.cancel() }
}
