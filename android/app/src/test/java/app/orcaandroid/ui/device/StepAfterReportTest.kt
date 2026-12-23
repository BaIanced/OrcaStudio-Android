package app.orcaandroid.ui.device

import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.PrinterTray
import app.orcaandroid.ui.TrayStep
import app.orcaandroid.ui.stepAfterReport
import org.junit.Assert.assertEquals
import org.junit.Test

/** A printer that leaves out progress and temperatures still prints once its complete report shows no trays. */
class StepAfterReportTest {
    private val a = PrinterConnection(HostType.BAMBU, "printer-a")
    private val b = PrinterConnection(HostType.BAMBU, "printer-b")
    private val bare = PrinterStatus(PrinterStatus.State.IDLE)
    private val tray = PrinterTray("0", "0", "A1", "GFA00", "PLA", "#FFFFFF", emptyList(), "0")

    @Test
    fun aCompleteReportWithoutTraysPrints() {
        assertEquals(TrayStep.SEND, stepAfterReport(bare.copy(complete = true), a, a))
    }

    @Test
    fun withoutACompleteReportItStillDoesNotPrint() {
        assertEquals(TrayStep.NO_ANSWER, stepAfterReport(bare, a, a))
        assertEquals(TrayStep.NO_ANSWER, stepAfterReport(null, a, a))
    }

    @Test
    fun loadedTraysAreStillAskedFor() {
        assertEquals(TrayStep.ASK, stepAfterReport(bare.copy(complete = true, trays = listOf(tray)), a, a))
        assertEquals(TrayStep.PRINTER_CHANGED, stepAfterReport(bare.copy(complete = true, trays = listOf(tray)), a, b))
    }
}
