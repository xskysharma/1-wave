package app.bbmplay

import app.bbmplay.data.Latin
import org.junit.Assert.*
import org.junit.Test

class MixedScriptTest {
    @Test fun hindiNasalVowelsKeepTheirSoundBesidePunjabi() {
        val input = "यादें ਪੰਜਾਬ"
        val (output, offsets) = Latin.trace(input)
        assertEquals("Yaadein punjab", output)
        assertEquals(input.length + 1, offsets.size)
        assertEquals(output.length, offsets.last())
        assertTrue(offsets.asList().zipWithNext().all { (a, b) -> a <= b })
        assertEquals("Punjab yaadein", Latin.of("ਪੰਜਾਬ यादें"))
    }

    @Test fun bengaliKeepsItsOwnSoundBesideHindi() {
        val input = "আমার মন मेरा दिल"
        val (output, offsets) = Latin.trace(input)
        assertEquals("Amar mon mera dil", output)
        assertEquals(input.length + 1, offsets.size)
        assertEquals(output.length, offsets.last())
        assertTrue(offsets.asList().zipWithNext().all { (a, b) -> a <= b })
        assertTrue(Latin.reads("বাংলা"))
    }

    @Test fun precomposedLettersEnableTransliteration() {
        assertTrue(Latin.reads("\u095E"))
        assertTrue(Latin.reads("\u0A5E"))
        assertFalse(Latin.reads("English"))
    }
}
