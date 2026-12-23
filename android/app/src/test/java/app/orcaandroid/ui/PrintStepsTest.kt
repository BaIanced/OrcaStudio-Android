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
}
