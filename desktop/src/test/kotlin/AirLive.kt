package app.bbmplay

import app.bbmplay.audio.*
import app.bbmplay.cast.*
import app.bbmplay.data.*
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Against a real AirPlay speaker at home, very quietly. Only when asked for: AIR_LIVE="name of the speaker". */
class AirLive {
    private suspend fun till(what: String, secs: Int = 15, ok: () -> Boolean) { val t = System.nanoTime(); while (!ok()) { if (System.nanoTime() - t > secs * 1e9) fail("never: $what"); delay(20) }; println("ok: $what after ${(System.nanoTime() - t) / 1_000_000} ms") }
    @Test fun plays() = runBlocking { val name = System.getenv("AIR_LIVE"); assumeTrue(name != null)
        val s = CoroutineScope(coroutineContext + SupervisorJob()); val home = File(CastTest.dir, "air").apply { mkdirs() }; val said = ArrayList<String>()
        fun tone(n: String, hz: Int) = File(home, "$n.flac").also { assertEquals(0, ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=$hz:duration=12", "-af", "volume=-26dB", "-ac", "2", it.path).inheritIO().start().waitFor()) }
        fun track(f: File, n: String) = Track(f.path, n, listOf(Ref("1-wave")), Ref("Test"), null, 12, source = Source.File, quality = "FLAC")
        val pf = object : Shots.Base(Form.Desk, home) { override fun decoded(address: String, most: Int) = Decoded({ a, _ -> ProcessBuilder(listOf("ffmpeg") + a).start() }, { null }, address, most) }
        val cast = Cast(Shots.Mute(), pf, SongCache(File(home, "songs"), s) { 1L shl 30 }, { it.id }, s) { it.art }; cast.say = { println("said: $it"); said += it }
        val p = Player(cast, s, Library(home, s), { t, _ -> Stream(t.id, t.quality.orEmpty()) }); cast.mover = p::move
        try { cast.look(true); till("found") { cast.devices.any { it.name == name } }; cast.devices.forEach { println(it) }; val d = cast.devices.first { it.name == name }
            cast.connect(d); till("connected") { cast.on != null || said.isNotEmpty() }; assertEquals(emptyList<String>(), said); println("volume there: ${cast.level}")
            p.play(listOf(track(tone("a", 440), "Low"), track(tone("b", 660), "High"))); till("heard") { cast.playing && !cast.waiting }
            delay(4000); println("at ${p.positionMs}"); assertEquals(4000.0, p.positionMs.toDouble(), 400.0)
            p.pause(); val at = p.positionMs; delay(2500); assertEquals(at.toDouble(), p.positionMs.toDouble(), 5.0); p.resume(); till("on again") { cast.playing && !cast.waiting }; p.seek(9000); till("jumped") { cast.playing && !cast.waiting }
            till("the second song") { p.queue.value.index == 1 }; println("at ${p.positionMs}"); delay(3000); p.seek(10_000); till("the end") { !p.state.value.playing }; assertEquals(emptyList<String>(), said)
        } finally { cast.release(); delay(1500); s.cancel() } }
}
