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

    @Test fun aListKeepsItsEntries() {
        // As libslic3r writes it: simple names without quotes, so the entries can't be found by looking for ";".
        assertEquals("A;B", stringsValue(listOf("A", "B")))
        assertEquals("\"My plugin\";B", stringsValue(listOf("My plugin", "B")))
        val odd = listOf("a;b", "say \"hi\"", "back\\slash", "two\nlines", "")
        assertEquals(odd, parseStrings(stringsValue(odd)))
        assertEquals("", stringsValue(emptyList()))
    }

    @Test fun plainStringKeepsTabs() {
        assertEquals("a\\n\tb", codeValue("string", "", "a\n\tb"))
        assertEquals("a\n\tb", codeText("string", "a\\n\tb"))
    }
}
