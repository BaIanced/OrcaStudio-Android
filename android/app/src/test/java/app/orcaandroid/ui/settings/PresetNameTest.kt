package app.orcaandroid.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetNameTest {
    @Test fun namesThatCanBeAFile() {
        for (n in listOf("PLA - Custom", " 0.20mm Standard ", "PETG @BBL A1", "Größe 0.4", "a.b")) assertTrue(n, isPresetName(n))
    }

    @Test fun namesTheDesktopRefuses() {
        for (n in listOf("", "  ", "PLA 0.4/0.6", "a\\b", "a:b", "what?", "[x]", "a|b", "\"q\"", "tab\there", "two\nlines")) assertFalse(n, isPresetName(n))
    }
}
