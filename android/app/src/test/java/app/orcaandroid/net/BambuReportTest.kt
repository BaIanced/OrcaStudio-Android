package app.orcaandroid.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BambuReportTest {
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
}
