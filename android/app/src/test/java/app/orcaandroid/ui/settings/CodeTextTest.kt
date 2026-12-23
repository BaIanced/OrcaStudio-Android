package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CodeTextTest {
    private val gcode = "; filament start\nM117 \"hi\"\tok"
    private val entry = "\"; filament start\\nM117 \\\"hi\\\"\tok\""

    @Test fun filamentGcodeStaysOneQuotedEntry() {
        assertEquals(gcode, codeText("strings", entry))
        assertEquals(entry, codeValue("strings", entry, gcode))
        assertEquals(listOf(gcode), parseStrings(codeValue("strings", "\"\"", gcode)))
        assertEquals("\"\"", codeValue("strings", entry, ""))
    }

    @Test fun unquotedEntryIsLiteral() {
        assertEquals("a\\nb", codeText("strings", "a\\nb"))
        assertEquals("M106", codeValue("strings", "M106", "M106"))
    }

    @Test fun severalEntriesAreRaw() {
        val two = "\"a b\";c"
        assertEquals(two, codeText("strings", two))
        assertEquals(two, codeValue("strings", two, two))
    }

    @Test fun plainStringKeepsTabs() {
        assertEquals("a\\n\tb", codeValue("string", "", "a\n\tb"))
        assertEquals("a\n\tb", codeText("string", "a\\n\tb"))
    }
}
