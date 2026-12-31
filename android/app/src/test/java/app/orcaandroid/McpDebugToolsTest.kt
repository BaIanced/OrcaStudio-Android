package app.orcaandroid

import app.orcaandroid.ai.LogMask
import app.orcaandroid.ai.LogTail
import app.orcaandroid.render.FrameStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the MCP debug tools: log_tail's masking and line-count clamping, and perf's frame statistics. */
class McpDebugToolsTest {
    @Test fun logTailLineCountClamps() {
        // The tool schema promises 1..500 lines with a default of 100 (McpTools' log_tail entry);
        // the constants are what the tool reads its default from, and every count is clamped.
        assertEquals(100, LogTail.DEFAULT_LINES)
        assertEquals(500, LogTail.MAX_LINES)
        assertEquals(100, LogTail.lineCount(100))
        assertEquals(1, LogTail.lineCount(1))
        assertEquals(500, LogTail.lineCount(500))
        assertEquals(1, LogTail.lineCount(0))
        assertEquals(1, LogTail.lineCount(-5))
        assertEquals(500, LogTail.lineCount(501))
        assertEquals(500, LogTail.lineCount(100_000))
    }
    @Test fun masksSecretValues() {
        assertEquals("I/Obn: pin_code=*** host ok", LogMask.mask("I/Obn: pin_code=xy host ok"))
        assertEquals("{\"token\": \"***\", \"user\": \"x\"}", LogMask.mask("{\"token\": \"abc.def\", \"user\": \"x\"}"))
        assertEquals("Authorization: Bearer ***", LogMask.mask("Authorization: Bearer xyz.1"))
        assertEquals("cookie=***; path=/", LogMask.mask("cookie=a1b2; path=/"))
        assertEquals("source: https://example.com/sign-in?ticket=***&to=x (1)", LogMask.mask("source: https://example.com/sign-in?ticket=abc-1&to=x (1)"))
    }

    @Test fun masksOtherSchemesEscapedJsonAndSpaces() {
        assertEquals("Authorization: Basic ***", LogMask.mask("Authorization: Basic dXNlcjpwdw=="))
        assertEquals("Authorization: Digest ***", LogMask.mask("Authorization: Digest username=\"u\", response=\"abc\""))
        assertEquals("""body {\"token\":\"***\",\"n\":1}""", LogMask.mask("""body {\"token\":\"abc\",\"n\":1}"""))
        assertEquals("""{"password": "***", "n": 1}""", LogMask.mask("""{"password": "two words", "n": 1}"""))
        assertEquals("""{"password":"***","n":1}""", LogMask.mask("""{"password":"a\"b","n":1}"""))
    }

    @Test fun leavesPlainLinesAlone() {
        val line = "D/OrcaInput: 2f PAN shift 80 gap 12"
        assertEquals(line, LogMask.mask(line))
    }

    @Test fun frameStatsNeedTwoFrames() {
        val s = FrameStats()
        assertTrue(s.report().startsWith("No frames"))
        s.record(0, 1_000_000)
        assertTrue(s.report().startsWith("No frames"))
    }

    @Test fun frameStatsAt60Fps() {
        val s = FrameStats()
        val gap = 16_666_667L
        for (i in 0 until 300) s.record(i * gap, i * gap + 4_000_000)
        val r = s.report()
        assertTrue(r, r.startsWith("Last 240 frames"))
        assertTrue(r, r.contains("60.0 fps"))
        assertTrue(r, r.contains("median 16.7"))
        assertTrue(r, r.contains("0 gaps over 33 ms"))
        assertTrue(r, r.contains("draw ms median 4.0"))
    }

    @Test fun frameStatsCountLongGaps() {
        val s = FrameStats()
        var t = 0L
        for (i in 0 until 100) { t += if (i % 10 == 9) 50_000_000L else 16_666_667L; s.record(t, t + 1_000_000) }
        val r = s.report()
        assertTrue(r, r.contains("; 10 gaps over 33 ms"))
        assertTrue(r, r.contains("worst 50.0"))
    }
}

/** export_gcode's file name check: plain names only, never a path out of files/out. */
class McpExportNameTest {
    @Test fun acceptsPlainNames() {
        assertEquals("cube.gcode", app.orcaandroid.ai.McpExport.safeGcodeName("cube"))
        assertEquals("a b.GCODE", app.orcaandroid.ai.McpExport.safeGcodeName(" a b.GCODE "))
    }

    @Test fun refusesPaths() {
        for (bad in listOf("", "  ", "..", "../x", "a/b", "a\\b", "/etc/x", "C:x", ".hidden", ".gcode", "x\u0000y"))
            assertEquals(bad, null, app.orcaandroid.ai.McpExport.safeGcodeName(bad))
    }

    @Test fun theDefaultNameIsAlwaysAccepted() {
        val e = app.orcaandroid.ai.McpExport
        assertEquals("cube_plate2.gcode", e.defaultGcodeName("cube_plate2.gcode"))
        assertEquals("1_2 inch.gcode", e.defaultGcodeName("1/2 inch.gcode"))
        assertEquals("plate.gcode", e.defaultGcodeName("..gcode"))
        val long = e.defaultGcodeName("x".repeat(200) + "_plate12.gcode")
        assertEquals(true, long.endsWith("_plate12.gcode"))
        for (raw in listOf("a/b\\c:d.gcode", "../x.gcode", ".hidden.gcode", " .gcode", "x\u0000y.gcode", ". .gcode", long))
            e.defaultGcodeName(raw).let { assertEquals(raw, it, e.safeGcodeName(it)) }
    }
}
