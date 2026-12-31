package app.orcaandroid.net

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which tray each filament of a print comes from, from the sliced file and the printer's report to the command that starts the print. */
class PrintTrayTest {
    private fun tray(ams: String, slot: String) = PrinterTray(ams, slot, "", "", "PLA", "#FF0000", emptyList(), "0")

    private fun archive(vararg entries: Pair<String, String>) = File.createTempFile("orca", ".gcode.3mf").apply {
        deleteOnExit()
        ZipOutputStream(outputStream()).use { z -> entries.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()) } }
    }

    /** As bbs_3mf.cpp writes it, with a mixed filament, which is not a spool of its own. */
    private val sliceInfo = """<?xml version="1.0" encoding="UTF-8"?>
<config>
  <header>
    <header_item key="X-BBL-Client-Type" value="slicer"/>
  </header>
  <plate>
    <metadata key="index" value="1"/>
    <metadata key="filament_maps" value="1 1 1 1"/>
    <object identify_id="78" name="cube" skipped="false" />
    <filament id="2" tray_info_idx="GFA00" type="PLA" color="#00FF00" used_m="1.24" used_g="3.70" group_id="0" nozzle_diameter="0.4" used_for_object="true" used_for_support="false" total_load_time="0"/>
    <filament id="4" tray_info_idx="GFG99" type="PETG" color="#FF0000" used_m="0.10" used_g="0.30" group_id="0" nozzle_diameter="0.4" used_for_object="false" used_for_support="true" total_load_time="0"/>
    <mixed_filament id="5" type="PLA" color="#808000" components="2,4"/>
    <warning msg="bed_temperature_too_high_than_filament" level="1" error_code ="1000C001"  />
  </plate>
</config>
"""

    @Test fun theUsedFilamentsOfASlicedFile() {
        // The file counts from 1, the project slots from 0.
        assertEquals(listOf(UsedFilament(1, "PLA", "#00FF00"), UsedFilament(3, "PETG", "#FF0000")),
            AmsMapping.usedFilaments(archive("Metadata/slice_info.config" to sliceInfo)))
        assertEquals(emptyList<UsedFilament>(), AmsMapping.usedFilaments(archive("Metadata/plate_1.gcode" to "G1")))
    }

    /** SelectMachineDialog::get_ams_mapping_result: one entry per project slot, also for the ones the plate does not use. */
    @Test fun theMappingCountsTraysOverAllUnits() {
        val m = AmsMapping(5, mapOf(1 to tray("0", "2"), 2 to tray("1", "3"), 4 to tray("128", "0")))
        assertEquals("[-1,2,7,-1,128]", m.v0())
        val v1 = JSONArray(m.v1())
        assertEquals(listOf(255 to 255, 0 to 2, 1 to 3, 255 to 255, 128 to 0), List(v1.length()) { v1.getJSONObject(it).let { o -> o.getInt("ams_id") to o.getInt("slot_id") } })
        assertTrue(m.useAms)
    }

    @Test fun theExternalSpoolIsNoAmsTray() {
        for (id in listOf("254", "255")) {
            val m = AmsMapping(2, mapOf(1 to tray(id, "0")))
            assertEquals("[-1,-1]", m.v0())
            // Not {255, 255}, which means that the filament is not used.
            assertEquals(id.toInt() to 0, JSONArray(m.v1()).getJSONObject(1).let { it.getInt("ams_id") to it.getInt("slot_id") })
            assertFalse(m.useAms)
        }
        assertTrue("one spool in the AMS is enough", AmsMapping(2, mapOf(0 to tray("255", "0"), 1 to tray("0", "0"))).useAms)
    }

    /** The printer's report, the automatic choice and the mapping together: empty slots are left out, and must not shift the ones behind them. */
    @Test fun theChosenTraysAreTheOnesThePrinterNamed() {
        val report = BambuReport().apply {
            apply("""{"print":{"command":"push_status","msg":0,"ams":{"ams":[
                {"id":"0","tray":[{"id":"0","tray_type":"PLA","tray_info_idx":"GFA00","tray_color":"FFFFFFFF"},{"id":"1"}]},
                {"id":"1","tray":[{"id":"1","tray_type":"PETG","tray_info_idx":"GFG99","tray_color":"E00000FF"},{"id":"3","tray_type":"PLA","tray_info_idx":"GFA00","tray_color":"00F000FF"}]}]},
                "vt_tray":{"id":"254","tray_type":"ABS","tray_info_idx":"GFB99","tray_color":"FF0000FF"}}}""")
        }
        val trays = report.status().trays
        assertEquals(listOf("0/0", "1/1", "1/3", "255/0"), trays.map { "${it.amsId}/${it.slotId}" })
        val used = AmsMapping.usedFilaments(archive("Metadata/slice_info.config" to sliceInfo))
        val m = AmsMapping(4, AmsMapping.auto(used, trays))
        assertEquals("[-1,7,-1,5]", m.v0())
        assertTrue(m.useAms)
    }

    private fun printCommand(ams: AmsMapping?): JSONObject {
        var sent: JSONObject? = null
        val file = File.createTempFile("orca", ".gcode.3mf").apply { writeText("abc"); deleteOnExit() }
        FakeBambuPrinter {
            if (it.has("pushing")) fullReport("IDLE")
            it.optJSONObject("print")?.let { p ->
                sent = p
                report("""{"print":{"command":"project_file","sequence_id":"${p.getString("sequence_id")}","result":"success"}}""")
            }
        }.use { printer -> printer.host().run { startPrint(file, "Part 1.gcode.3mf", ams); close() } }
        return sent!!
    }

    @Test fun theStartCommandNamesTheFileAndItsTrays() {
        val p = printCommand(AmsMapping(3, mapOf(2 to tray("0", "1"))))
        assertEquals("project_file", p.getString("command"))
        assertEquals("Metadata/plate_1.gcode", p.getString("param"))
        // The folder FtpsClient uploads into.
        assertEquals("file:///sdcard/Part 1.gcode.3mf", p.getString("url"))
        assertEquals("Part 1", p.getString("subtask_name"))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", p.getString("md5"))
        assertTrue(p.getBoolean("use_ams"))
        assertEquals("[-1,-1,1]", p.getJSONArray("ams_mapping").toString())
        assertEquals(1, p.getJSONArray("ams_mapping2").getJSONObject(2).getInt("slot_id"))
    }

    @Test fun withoutATrayChoiceTheAmsStaysOff() {
        val p = printCommand(null)
        assertFalse(p.getBoolean("use_ams"))
        assertEquals("[]", p.getJSONArray("ams_mapping").toString())
        assertEquals("[]", p.getJSONArray("ams_mapping2").toString())
    }
}
