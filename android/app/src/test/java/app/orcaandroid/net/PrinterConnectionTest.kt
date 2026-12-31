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

    /** The search can find a printer at an IPv6 address; without brackets its last group reads as the port. */
    @Test
    fun aFoundIpv6AddressIsAnAddressToConnectTo() {
        assertEquals("192.0.2.7:7125", hostAndPort("192.0.2.7", 7125))
        assertEquals("192.0.2.7", hostAndPort("192.0.2.7", 80))
        val url = java.net.URL(PrinterConnection(HostType.MOONRAKER, hostAndPort("2001:db8:0:0:0:0:0:7", 7125)).baseUrl())
        assertEquals("[2001:db8:0:0:0:0:0:7]", url.host)
        assertEquals(7125, url.port)
    }
}
