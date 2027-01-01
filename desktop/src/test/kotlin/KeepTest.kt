package app.bbmplay

import app.bbmplay.data.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64

/** A download from the first byte to the finished file: with the real FFmpeg, the real folder and the names in it. Short tones made for this test. */
class KeepTest {
    private val songs = mapOf(
        "FLAC" to "ZkxhQ4AAACISABIAAAKqAAKqC7gA8AAACWAFg1jvdTGYpGdJWKbWslQG//h6CAAJX+BOAAAA6wHWAsADpwSKBWsGRuaqphF79RN/l9L/jB95g/gAE8mk8JknyQzJCkzPhOZJyTcJ5J5MzOT5ySk4fJmcKSfJkzM5MmTJnMklJ5mUpknmSc5yTnMNJIXmTMmZQk5DkmZM5JmSkKYfknyU5Pk8zOZyk5nJklkmTJww0kmZnJJSSZknkyU8k5TOE+SfDzk8kzDkmeSclJKSTkyZDJkOTPPJMnJKTM5MknnMnJUkkph5JmTmSZmTzJJnITySZmkkp5DwyZJyHJLPJJ0zoczJJZM8nkJLJPJOZmTkkyeHJSSczJQ8knOZmTnOcyZ8OSZmGGeSZ5MmTyZMpD0JJnM5mFyaTzOZPM4aGUkk8knDJySckzMmZMOTMnPCec5KUh8zMnw+Z5JzhknkwzJZJPJJSTJyTzKTzJPJw8Pk5zTmk5kmSecnhzMnPkmTOThD8MpJ5nJnmZyTPmTZJ8zIfDJNJKc8mk8JknyQzJCkzPhOZJyTcJ5J5MzOT5ySk4fJmcKSfJkzM5MmTJnMklJ5mUpknmSc5yTnMNJIXmTMmZQk5DkmZM5JmSkKYfknyU5Pk8zOZyk5nJklkmTJww0kmZnJJSSZknkyU8k5TOE+SfDzk8kzDkmeSclJKSTkyZDJkOTPPJMnJKTM5MknnMnJUkkph5JmTmSZmTzJJnITySZmkkp5DwyZJyHJLPJJ0zoczJJZM8nkJLJPJOZmTkkyeHJSSczJQ8knOZmTnOcyZ8OSZmGGeSZ5MmTyZMpD0JJnM5mFyaTzOZPM4aGUkk8knDJySckzMmZMOTMnPCec5KUh8zMnw+Z5JzhknkwzJZJPJJSTJyTzKTzJPJw8Pk5zTmk5kmSecnhzMnPkmTOThD8MpJ5nJnmZyTPmTZJ8zIfDJICGDw==",
        "AAC" to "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",
        "Opus" to "T2dnUwACAAAAAAAAAAAAAAAAAAAAAAIotXIBE09wdXNIZWFkAQE4AYC7AAAAAABPZ2dTAAAAAAAAAAAAAAAAAAABAAAASZW+VAEuT3B1c1RhZ3MGAAAAZmZtcGVnAQAAABQAAABlbmNvZGVyPUxhdmMgbGlib3B1c09nZ1MABHg5AAAAAAAAAAAAAAIAAAByKDvzEBcXERAQExQWExISExQRFBEIguI0RUVYmrfgiUNkSggw4yMgEAlOzgijQOgDPDSiQpPquoDMwDWc9AlMtL0ZCJ14XY0Q9eCvAjM85HjNL08InV+wdzKqVz4L5oa9/7ykCJ1fsHcyqlxPk8DThTePHAidX7B3MqpeqeObGYwKFFsxOoAInV+u/AEniMe0tlRIEbUlA+SoEAidApaty/qI9BfRMODSjIf9tAj63iAInJAr405aehwbW6x1bVH3PeHGCJyQK+NOWnr6/G81/QPH/ceoCJyXeOCHVnzKAytX1GVoJp7mCJyQK+NOWnoFOgIYJ1y70cpcRAickCvjTlp64sXbwsZ0pFEuWVFICJyQK+NOWnommbgjFrifQ1oInJAr405aeuSOlQSuSfqWVH+FsAgGJurCN68EqluYJQJwUfgQ").mapValues { Base64.getDecoder().decode(it.value) }
    private val cover = Base64.getDecoder().decode("/9j/4AAQSkZJRgABAgAAAQABAAD//gAQTGF2YzYwLjMxLjEwMgD/2wBDAAgoKC8oLzc3Nzc3N0E8QUNDQ0FBQUFDQ0NISEhVVVVISEhDQ0hIUFBVVVxfXFdXVVdfX2RkZHh4c3OMjJGsrM//xABMAAEBAAAAAAAAAAAAAAAAAAAABgEBAQAAAAAAAAAAAAAAAAAABgcQAQAAAAAAAAAAAAAAAAAAAAARAQAAAAAAAAAAAAAAAAAAAAD/wAARCAAQABADASIAAhEAAxEA/9oADAMBAAIRAxEAPwCLAFF/f//Z")

    @Test fun aSongArrivesInItsFolderWithItsNames() {
        val s = HttpServer.create(InetSocketAddress("localhost", 0), 0); val at = "http://localhost:${s.address.port}"
        fun give(path: String, b: ByteArray) = s.createContext(path) { x ->
            val m = Regex("bytes=(\\d+)-(\\d*)").find(x.requestHeaders.getFirst("Range").orEmpty()); val from = m?.groupValues?.get(1)?.toInt() ?: 0; val to = (m?.groupValues?.get(2)?.toIntOrNull() ?: b.lastIndex).coerceAtMost(b.lastIndex)
            if (m != null) x.responseHeaders.add("Content-Range", "bytes $from-$to/${b.size}")
            x.sendResponseHeaders(if (m != null) 206 else 200, (to - from + 1).toLong()); x.responseBody.use { it.write(b, from, to - from + 1) } }
        songs.forEach { (k, b) -> give("/$k", b) }; give("/cover.jpg", cover); s.start()
        val dir = Files.createTempDirectory("keep").toFile(); val place = File(dir, "Músic & more/1-wave"); val real = Desk(File(dir, "home"), File(dir, "cache").apply { mkdirs() })
        val fake = Shots.Fake(Form.Desk, File(dir, "app").apply { mkdirs() })
        val app = runBlocking(Dispatchers.Main) { Bbm(object : Platform by fake { override suspend fun store(song: File, t: Track, codec: String, place: String) = real.store(song, t, codec, place) }) }
        try { runBlocking(Dispatchers.Main) {
            app.library.settings { it.copy(downloadPlace = place.path) }
            // The last one has the name of the first and must not take its place.
            val wanted = songs.keys.map { k -> Track("$at/$k", "Tone: $k", listOf(Ref("Nobody Zxqv")), Ref("Test tones"), "$at/cover.jpg", source = Source.Archive, quality = k) } + Track("$at/FLAC?again", "Tone: FLAC", listOf(Ref("Nobody Zxqv")), Ref("Test tones"), source = Source.Archive, quality = "FLAC")
            for (some in listOf(wanted.dropLast(1), wanted.takeLast(1))) { app.downloads.add(some); val end = System.currentTimeMillis() + 60_000; while (app.downloads.jobs.isNotEmpty()) { assertNull(app.downloads.jobs.firstNotNullOfOrNull { it.failed }); assertTrue("still loading: ${app.downloads.jobs.map { it.at }}", System.currentTimeMillis() < end); delay(50) } }
            val name = "Nobody Zxqv - Tone_ "; assertEquals(setOf("${name}FLAC.flac", "${name}FLAC (2).flac", "${name}AAC.m4a", "${name}Opus.opus"), place.list()!!.toSet())
            for (t in wanted) { val f = File(app.library.data.value.downloads[t.id]!!.file); assertEquals(place.path, f.parent); val r = withContext(Dispatchers.IO) { real.read(f) }
                assertEquals(t.title, r.title); assertEquals("Nobody Zxqv", r.artist); assertEquals("Test tones", r.album?.name)
                val p = ProcessBuilder(Desk.ffmpeg, "-nostdin", "-loglevel", "error", "-i", f.path, "-map", "0:a:0", "-f", "s16le", "-").redirectError(ProcessBuilder.Redirect.INHERIT).start(); val sound = p.inputStream.readBytes().size; assertEquals(0, p.waitFor()); assertTrue("$f plays $sound bytes", sound > 2000) }
            assertTrue("nothing is left behind", File(dir, "cache").list()!!.none { it.startsWith("tags-") })
        } } finally { app.scope.cancel(); s.stop(0); dir.deleteRecursively() }
    }
    @Test fun theUsualFolderIsMusic() { val d = Files.createTempDirectory("keep").toFile(); try { val p = Desk(d, d).places().first(); assertEquals("", p.id); if (Desk.mac || Desk.windows) assertEquals(File(System.getProperty("user.home"), "Music/1-wave").path, p.about) else assertTrue(p.about.endsWith("1-wave")) } finally { d.deleteRecursively() } }
}
