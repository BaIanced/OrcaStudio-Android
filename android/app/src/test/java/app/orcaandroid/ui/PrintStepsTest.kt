package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.SliceResult
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.PrinterTray
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a print does after the printer was asked for its trays, and which printer the history names. */
class PrintStepsTest {
    private val a = PrinterConnection(HostType.BAMBU, "printer-a")
    private val b = PrinterConnection(HostType.BAMBU, "printer-b")
    private val tray = PrinterTray("0", "0", "A1", "GFA00", "PLA", "#FFFFFF", emptyList(), "0")
    private val full = PrinterStatus(PrinterStatus.State.IDLE, progress = 0f, nozzleTemp = 25f, bedTemp = 25f)

    @Test
    fun loadedTraysAreAskedForOnlyWhileTheirPrinterIsShown() {
        assertEquals(TrayStep.ASK, trayStep(full.copy(trays = listOf(tray)), a, a))
        assertEquals(TrayStep.PRINTER_CHANGED, trayStep(full.copy(trays = listOf(tray)), a, b))
        assertEquals(TrayStep.PRINTER_CHANGED, trayStep(full.copy(trays = listOf(tray)), a, null))
    }

    @Test
    fun aMissingReportDoesNotStartThePrintWithoutTheAms() {
        assertEquals(TrayStep.NO_ANSWER, trayStep(null, a, a))
        assertEquals(TrayStep.NO_ANSWER, trayStep(PrinterStatus(PrinterStatus.State.OFFLINE), a, a))
        // Only a report of changes came in.
        assertEquals(TrayStep.NO_ANSWER, trayStep(PrinterStatus(PrinterStatus.State.IDLE, nozzleTemp = 25f), a, a))
    }

    @Test
    fun aFullReportWithoutTraysPrints() {
        assertEquals(TrayStep.SEND, trayStep(full, a, a))
        // To the printer it was tapped for, whichever is shown by now.
        assertEquals(TrayStep.SEND, trayStep(full, a, b))
    }

    @Test
    fun aPrinterWithoutTraysIsNotHeldBack() {
        val klipper = PrinterConnection(HostType.MOONRAKER, "printer-c")
        assertEquals(TrayStep.SEND, trayStep(null, klipper, klipper))
    }

    @Test
    fun theHistoryNamesThePrinterOfTheUpload() {
        val result = SliceResult("a.gcode", "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())
        val entry = historyEntry(DeviceState(printer = "A", filaments = listOf(FilamentSlot("PLA"))), result, "cube", "cube.gcode.3mf", true)
        assertEquals("A", entry.printer)
        assertEquals(listOf("PLA"), entry.filaments)
        assertEquals("cube.gcode.3mf", entry.sentName)
        assertEquals(2.0, entry.grams, 0.0)
    }

    private fun slice(file: String, blockers: List<String> = emptyList(), external: Boolean = false) =
        SliceResult(file, "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList(), external = external, blockers = blockers)

    @Test
    fun theFileThatIsSavedAndSent() {
        val s = SliceState(results = mapOf(0 to slice("one"), 2 to slice("three")), previewPlate = 2)
        assertEquals(ShownGcode(2, "three", false), s.shownGcode)
        assertEquals("not another plate's", null, s.copy(previewPlate = 1).shownGcode)
        assertEquals(ShownGcode(2, "mine.gcode", true), s.copy(external = slice("mine.gcode", external = true)).shownGcode)
    }

    @Test
    fun onlyASliceForABambuPrinterIsPacked() {
        val sliced = ShownGcode(0, "one", false)
        val opened = ShownGcode(0, "mine.gcode", true)
        for (type in HostType.entries) {
            assertEquals("$type", type == HostType.BAMBU || type == HostType.BAMBU_SIGNED, sendsArchive(type, sliced))
            assertEquals("$type, an opened file", false, sendsArchive(type, opened))
        }
        assertEquals("cube.gcode.3mf", archiveName("cube.gcode"))
        assertEquals("cube.v2.gcode.3mf", archiveName("cube.v2"))
    }

    @Test
    fun whatIsCheckedBeforeASend() {
        // Serial 01P... is a P1S, 030... an A1 mini.
        val p1s = a.copy(serial = "01P-TEST")
        val good = slice("one")
        fun step(r: SliceResult? = good, preset: String? = "Bambu Lab P1S 0.4 nozzle", c: PrinterConnection? = p1s, sending: Boolean = false, confirmed: Boolean = false) =
            sendStep(r, preset, c, sending, confirmed)
        assertEquals(SendStep.SEND, step())
        assertEquals(SendStep.NOTHING, step(r = null))
        assertEquals(SendStep.NOTHING, step(c = null))
        assertEquals("one send at a time", SendStep.NOTHING, step(sending = true))
        assertEquals(SendStep.ASK_MODEL, step(preset = "Bambu Lab A1 mini 0.4 nozzle"))
        assertEquals("answered", SendStep.SEND, step(preset = "Bambu Lab A1 mini 0.4 nozzle", confirmed = true))
        assertEquals("nobody knows its printer", SendStep.SEND, step(slice("mine.gcode", external = true), preset = "Bambu Lab A1 mini 0.4 nozzle"))
        assertEquals("an own preset of an unknown name", SendStep.SEND, step(preset = "Workshop"))
        // No answer about the model lets a plate through that must not print.
        val blocked = slice("one", blockers = listOf("beyond the plate"))
        assertEquals(SendStep.BLOCKED, step(blocked))
        assertEquals(SendStep.BLOCKED, step(blocked, preset = "Bambu Lab A1 mini 0.4 nozzle", confirmed = true))
    }
}
