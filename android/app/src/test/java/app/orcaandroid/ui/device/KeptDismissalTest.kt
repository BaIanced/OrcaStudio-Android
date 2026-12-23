package app.orcaandroid.ui.device

import app.orcaandroid.net.PrinterAlert
import app.orcaandroid.net.PrinterStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** A printer prompt the user closed stays closed until the printer drops it or shows another one. */
class KeptDismissalTest {
    private fun showing(vararg codes: String) = PrinterStatus(PrinterStatus.State.PAUSED, alerts = codes.map { PrinterAlert(it) })

    @Test
    fun aMissedPollKeepsThePromptClosed() = assertEquals("07FF8007", keptDismissal("07FF8007", null))

    @Test
    fun theSamePromptStaysClosed() = assertEquals("07FF8007", keptDismissal("07FF8007", showing("0300020000010008", "07FF8007")))

    @Test
    fun anotherOrNoPromptEndsIt() {
        assertEquals(null, keptDismissal("07FF8007", showing("03008004")))
        assertEquals(null, keptDismissal("07FF8007", showing()))
    }
}
