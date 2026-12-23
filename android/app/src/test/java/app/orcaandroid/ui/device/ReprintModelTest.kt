package app.orcaandroid.ui.device

import app.orcaandroid.core.SliceResult
import app.orcaandroid.net.PrinterModel
import app.orcaandroid.ui.DeviceState
import app.orcaandroid.ui.historyEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A reprint is compared by the printer its history entry was sliced for, not by the one selected now. */
class ReprintModelTest {
    private val result = SliceResult("a.gcode", "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())
    private fun sentFor(preset: String) = historyEntry(DeviceState(printer = preset), result, "cube", "cube.gcode.3mf", true).printer

    @Test
    fun theHistoryEntryTellsTheSlicedModel() {
        // Only the model prefix of a serial number.
        assertEquals("P1S" to "A1 mini", PrinterModel.mismatch(sentFor("Bambu Lab P1S 0.4 nozzle"), "030"))
        assertNull(PrinterModel.mismatch(sentFor("Bambu Lab A1 mini 0.4 nozzle"), "030"))
        // An entry without a known model is sent without a question, as from the Preview tab.
        assertNull(PrinterModel.mismatch(sentFor("My printer"), "030"))
    }
}
