package app.orcaandroid.ui

import app.orcaandroid.core.PresetType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PrinterEditsTest {
    private val preset = mapOf("printable_height" to "256", "machine_start_gcode" to "G28", "print_host" to "")
    private fun state(edits: Map<String, String>, printer: String = "A") = UiState().device
        .copy(printer = printer, presetValues = mapOf(PresetType.PRINTER to preset), overrides = if (edits.isEmpty()) emptyMap() else mapOf(PresetType.PRINTER to edits))

    /** The note as the session file brings it back. */
    private fun DeviceState.note() = JSONObject(JSONObject().also { writePrinterEdits(it) }.toString())

    @Test fun printerEditsSurviveARestart() {
        val edits = mapOf("printable_height" to "200", "machine_start_gcode" to "G28\\nM400 ; \"wait\"")
        val process = mapOf(PresetType.PRINT to mapOf("layer_height" to "0.3"))
        val back = state(emptyMap()).copy(overrides = process).withPrinterEdits(state(edits).note())
        assertEquals(process + (PresetType.PRINTER to edits), back.overrides)
    }

    @Test fun onlyForThePrinterTheyWereMadeOn() {
        val note = state(mapOf("printable_height" to "200")).note()
        assertNull(state(emptyMap(), "B").withPrinterEdits(note).overrides[PresetType.PRINTER])
        assertNull(state(emptyMap()).withPrinterEdits(null).overrides[PresetType.PRINTER])
        assertNull(state(emptyMap()).withPrinterEdits(JSONObject()).overrides[PresetType.PRINTER])
    }

    @Test fun whatThePresetLacksOrAlreadyHasStaysOut() {
        val note = state(mapOf("printable_height" to "256", "gone_setting" to "1")).note()
        assertNull(state(emptyMap()).withPrinterEdits(note).overrides[PresetType.PRINTER])
    }

    @Test fun noAddressOrLoginIsWritten() {
        val note = state(mapOf("print_host" to "printer.local", "printhost_password" to "secret")).note()
        assertFalse(note.toString().contains("local") || note.toString().contains("secret"))
        assertEquals(0, note.length())
    }
}
