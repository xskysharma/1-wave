package app.bbmplay

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LearnTest {
    /** The notes about the start stay while the app lies where they were made, and go when its folder was moved. */
    @Test fun notesGoWithTheFolder() { val was = System.getProperty("bbmplay.parts"); val a = kotlin.io.path.createTempDirectory().toFile(); try {
        fun live(d: File) { System.setProperty("bbmplay.parts", File(d, "parts").path); Learn.here() }
        val one = File(a, "one").apply { mkdirs() }; live(one); File(one, "start.jsa").writeText("x"); live(one); assertTrue(File(one, "start.jsa").exists())
        val two = File(a, "two"); assertTrue(one.renameTo(two)); live(two); assertFalse(File(two, "start.jsa").exists()); File(two, "start.jsa").writeText("y"); live(two); assertTrue(File(two, "start.jsa").exists())
    } finally { if (was == null) System.clearProperty("bbmplay.parts") else System.setProperty("bbmplay.parts", was); a.deleteRecursively() } }
}
