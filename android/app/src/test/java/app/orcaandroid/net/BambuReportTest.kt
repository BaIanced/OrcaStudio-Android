package app.orcaandroid.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BambuReportTest {
    @Test
    fun onlyAWholeReportMakesTheStatusComplete() {
        val r = BambuReport()
        val many = (1..25).joinToString(",") { "\"k$it\":$it" }
        assertFalse(r.status().complete)
        r.apply("""{"print":{"command":"push_status","msg":1,"gcode_state":"IDLE"}}""")
        assertFalse(r.status().complete)
        r.apply("""{"print":{"command":"push_status","msg":1,$many}}""")
        assertFalse("a long report of changes counts as a whole one", r.status().complete)
        assertEquals(0, r.fullCount)
        r.apply("""{"print":{"command":"push_status","msg":0,"gcode_state":"IDLE",$many}}""")
        assertTrue(r.status().complete)
        r.apply("""{"print":{"command":"push_status","msg":1,"gcode_state":"RUNNING"}}""")
        assertTrue(r.status().complete)
    }

    /** A printer with few fields still marks its complete report with "msg" 0. */
    @Test
    fun aShortReportMarkedAsCompleteIsOne() {
        val r = BambuReport()
        r.apply("""{"print":{"command":"push_status","msg":0,"gcode_state":"IDLE"}}""")
        assertTrue(r.status().complete)
        assertEquals(1, r.fullCount)
    }

    @Test
    fun aPartialObjectKeepsTheRestOfTheSnapshot() {
        val r = BambuReport()
        r.apply("""{"print":{"command":"push_status","gcode_state":"IDLE",
            "ams":{"humidity":"4","ams":[{"id":"0","tray":[{"id":"0","tray_type":"PLA","tray_color":"FF0000FF","tray_info_idx":"GFA00"}]}]},
            "device":{"nozzle":{"info":[{"id":0,"diameter":0.6}]}}}}""")
        assertEquals(1, r.status().trays.size)
        assertEquals(0.6f, r.status().nozzleDiameter)
        r.apply("""{"print":{"command":"push_status","msg":1,"ams":{"humidity":"3"},"device":{"bed_temp":60}}}""")
        assertEquals("the AMS slots are gone", 1, r.status().trays.size)
        assertEquals("the nozzle is gone", 0.6f, r.status().nozzleDiameter)
        // Arrays are replaced whole.
        r.apply("""{"print":{"command":"push_status","msg":1,"ams":{"ams":[]}}}""")
        assertEquals(0, r.status().trays.size)
    }

    @Test
    fun anAnswerToAnotherAppsCommandWithTheSameNumberIsNotOurs() {
        val r = BambuReport()
        r.apply("""{"print":{"command":"resume","sequence_id":"20000","result":"FAIL"}}""")
        assertNull(r.reply("20000", "pause"))
        r.apply("""{"print":{"command":"pause","sequence_id":"20000","result":"SUCCESS"}}""")
        assertEquals("SUCCESS", r.reply("20000", "pause")!!.getString("result"))
        assertNull(r.reply("20000", "pause"))
    }

    /** A user's stop comes with its own code; an HMS item such as a door or humidity notice can stand beside it. */
    @Test
    fun aStoppedPrintIsNotAFailedOneBecauseOfAnotherMessage() {
        fun state(error: Int, hms: String) = BambuReport().apply {
            apply("""{"print":{"command":"push_status","msg":0,"gcode_state":"FAILED","print_error":$error,"hms":[$hms]}}""")
        }.status().state
        val notice = """{"attr":50331904,"code":65543}"""
        assertEquals(PrinterStatus.State.STOPPED, state(0x0300400C, notice))
        assertEquals(PrinterStatus.State.STOPPED, state(0x0300400C, ""))
        assertEquals(PrinterStatus.State.ERROR, state(0x03008001, ""))
        assertEquals(PrinterStatus.State.ERROR, state(0, notice))
    }

    /** A print waits for the first report with trays; a change of the active tray or the humidity has none. */
    @Test
    fun onlyAReportWithSlotsCountsAsTrayData() {
        val r = BambuReport()
        r.apply("""{"print":{"command":"push_status","msg":1,"ams":{"tray_now":"1","humidity":"3"}}}""")
        assertEquals(0, r.trayCount)
        r.apply("""{"print":{"command":"push_status","msg":1,"ams":{"ams":[{"id":"0","tray":[{"id":"0","tray_type":"PLA"}]}]}}}""")
        assertEquals(1, r.trayCount)
        r.apply("""{"print":{"command":"push_status","msg":1,"vt_tray":{"id":"254","tray_type":"PLA"}}}""")
        assertEquals(2, r.trayCount)
    }
}
