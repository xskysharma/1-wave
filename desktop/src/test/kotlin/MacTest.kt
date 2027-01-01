package app.bbmplay

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The parts for the Mac that any Unix can try. The Mac's own tools are played by small scripts, so that nothing real is changed. */
class MacTest {
    private fun folder() = Files.createTempDirectory("mac").toFile().also { it.deleteOnExit() }
    private fun unix() = assumeTrue(File.separatorChar == '/')

    @Test fun theAppIsFoundAroundItsParts() {
        assertEquals("/Applications/1-wave.app", Mac.bundleOf(File("/Applications/1-wave.app/Contents/app/parts"))?.path?.replace('\\', '/'))
        assertNull(Mac.bundleOf(File("/home/me/1-wave/parts")))
    }
    @Test fun theRightFileOfARelease() {
        val all = listOf("1-wave-2.0.23-Android.apk", "1-wave-2.0.23-Windows-ARM64-Setup.exe", "1-wave-2.0.23-Linux-x86_64.deb", "1-wave-2.0.23-macOS-arm64.dmg")
        assertEquals("1-wave-2.0.23-macOS-arm64.dmg", Mac.release(all, "aarch64")); assertNull(Mac.release(all, "x86_64")); assertNull(Mac.release(all.dropLast(1), "aarch64"))
    }
    @Test fun theMacsOwnDiskIsNoPlaceOfItsOwn() { unix(); val d = folder(); File(d, "Stick").mkdir(); File(d, ".hidden").mkdir(); File(d, "com.apple.TimeMachine.localsnapshots").mkdir(); Files.createSymbolicLink(File(d, "Macintosh HD").toPath(), File("/").toPath())
        assertEquals(listOf("Stick"), Mac.drives(d).map { it.name }) }
    @Test fun applesLibrariesStayShut() { assertTrue(Mac.closed(File("/Users/me/Music/Music/Music Library.musiclibrary"))); assertFalse(Mac.closed(File("/Users/me/Music/1-wave"))); assertFalse(Mac.closed(File("/Users/me/Music/Vol. 2"))) }

    /** A folder with an app of version 1, an "image" with version 2, and tools that write down what they were asked. */
    private inner class Stage(name: String = "1-wave.app") { val at = folder(); val app = File(at, "My Apps/$name").apply { mkdirs(); File(this, "v").writeText("1") }; val image = File(at, "new image.dmg").apply { writeText("") }; val log = File(at, "log").apply { writeText("") }
        private val next = File(at, "next/1-wave.app").apply { mkdirs(); File(this, "v").writeText("2") }.parentFile; private val tools = File(at, "tools").apply { mkdirs() }
        fun tool(n: String, text: String) { File(tools, n).apply { writeText("#!/bin/sh\necho \"$n $*\" >> '${log.path}'\n$text\n"); setExecutable(true) } }
        init { tool("hdiutil", "[ \"$1\" = attach ] && { while [ \"$1\" != -mountpoint ]; do shift; done; cp -R '${next.path}/.' \"$2\"; }; [ \"$1\" = detach ] && rm -rf \"$2\"/1-wave.app; exit 0"); tool("ditto", "cp -R \"$1\" \"$2\""); tool("codesign", "exit 0"); tool("open", "") }
        fun run(text: String, vararg a: String) = Mac.script(text, *a).apply { environment()["PATH"] = tools.path + ":" + environment()["PATH"] }.start()
        val version get() = File(app, "v").readText(); val beside get() = app.parentFile.list()!!.sorted() }

    @Test fun anUpdateTakesThePlaceOfTheOldApp() { unix(); val s = Stage()
        assertEquals(0, s.run(Mac.FETCH, s.image.path, s.app.path).waitFor()); assertEquals("1", s.version); assertEquals(listOf("1-wave.app", "1-wave.app.new"), s.beside)
        val old = ProcessBuilder("sleep", "2").start(); val swap = s.run(Mac.SWAP, old.pid().toString(), s.app.path, s.image.path); Thread.sleep(700); assertEquals("the old app still runs", "1", s.version)
        old.waitFor(); assertEquals(0, swap.waitFor()); assertEquals("2", s.version); assertEquals(listOf("1-wave.app"), s.beside); assertTrue(s.log.readText().trim().endsWith("open ${s.app.path}")) }
    @Test fun aDamagedUpdateIsNotTaken() { unix(); val s = Stage(); s.tool("codesign", "[ \"$1\" = --verify ] && exit 1; exit 0")
        assertNotEquals(0, s.run(Mac.FETCH, s.image.path, s.app.path).waitFor()); assertEquals("1", s.version); assertEquals(listOf("1-wave.app"), s.beside); assertTrue("the image is let go", "hdiutil detach" in s.log.readText()) }
    @Test fun anUpdateFromAnotherMakerIsNotTaken() { unix(); val s = Stage(); s.tool("codesign", "case \"$*\" in *-d*-r-*) echo 'designated => identifier x and anchor apple generic and certificate leaf[subject.OU] = ME';; *-R=*) exit 3;; esac; exit 0")
        assertNotEquals(0, s.run(Mac.FETCH, s.image.path, s.app.path).waitFor()); assertEquals(listOf("1-wave.app"), s.beside); assertTrue("-R=identifier x and anchor apple generic and certificate leaf[subject.OU] = ME" in s.log.readText()) }
    @Test fun anAppThatCantBeMovedStays() { unix(); val s = Stage(); s.run(Mac.FETCH, s.image.path, s.app.path).waitFor(); s.tool("mv", "exit 1")
        s.run(Mac.SWAP, "999999", s.app.path, s.image.path).waitFor(); assertEquals("1", s.version); assertEquals(listOf("1-wave.app"), s.beside); assertTrue(s.log.readText().trim().endsWith("open ${s.image.path}")) }
}
