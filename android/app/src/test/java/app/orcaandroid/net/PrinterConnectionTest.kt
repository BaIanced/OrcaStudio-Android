package app.orcaandroid.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrinterConnectionTest {
    @Test
    fun onlyABambuPrinterWithAPageAddressHasBambuddy() {
        for (type in HostType.entries) {
            val bambu = type == HostType.BAMBU || type == HostType.BAMBU_SIGNED
            assertEquals(type.id, bambu, PrinterConnection(type, "printer.local", webUrl = "server.local:8000").hasBambuddy)
            assertFalse(type.id, PrinterConnection(type, "printer.local").hasBambuddy)
        }
    }

    @Test
    fun theBambuddyPageLeavesThePrintersAddressAlone() {
        val c = PrinterConnection(HostType.BAMBU, "printer.local", webUrl = "server.local:8000")
        assertEquals("http://server.local:8000", c.webUiUrl().trimEnd('/'))
        assertTrue(c.baseUrl().endsWith("printer.local"))
    }
}
