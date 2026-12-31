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

    /** The print command's "ams_mapping" for each kind of unit, as DevMapping.cpp numbers them, and its pair of ids. */
    @Test
    fun trayIndexOfEachKindOfAms() {
        fun tray(id: Int) = """{"id":"$id","tray_type":"PLA"}"""
        val r = BambuReport()
        r.apply("""{"print":{"command":"push_status","msg":0,"ams":{"ams":[{"id":"0","info":"1001","tray":[${tray(3)}]},{"id":"1","tray":[${tray(2)}]},
            {"id":"128","info":"2004","tray":[${tray(0)}]},{"id":"2","info":"5","tray":[${tray(1)}]},{"id":"16","info":"6","tray":[${tray(8)}]},
            {"id":"17","info":"7","tray":[${tray(4)}]}]},"vir_slot":[{"id":"254","tray_type":"PLA"},{"id":"255","tray_type":"PLA"}]}}""")
        val trays = r.status().trays
        val m = AmsMapping(trays.size + 1, trays.withIndex().associate { it.index to it.value })
        assertEquals("[3,6,128,25,36,41,-1,-1,-1]", m.v0())
        val pairs = org.json.JSONArray(m.v1())
        assertEquals(listOf(0 to 3, 1 to 2, 128 to 0, 2 to 1, 16 to 8, 17 to 4, 254 to 0, 255 to 0, 255 to 255),
            List(pairs.length()) { i -> pairs.getJSONObject(i).let { it.getInt("ams_id") to it.getInt("slot_id") } })
        assertEquals(listOf("Ext-L", "Ext-R"), trays.takeLast(2).map { it.name })
    }
}
