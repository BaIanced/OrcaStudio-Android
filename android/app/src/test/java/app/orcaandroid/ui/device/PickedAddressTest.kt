package app.orcaandroid.ui.device

import app.orcaandroid.net.DiscoveredPrinter
import app.orcaandroid.net.HostType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The address in the connection dialog after a printer of the Bambu account is picked. */
class PickedAddressTest {
    private val found = listOf(DiscoveredPrinter("Printer A", HostType.BAMBU, "192.0.2.7", "serial-a"), DiscoveredPrinter("Klipper", HostType.MOONRAKER, "192.0.2.8"))

    @Test
    fun onlyThePickedPrintersOwnAddressCounts() {
        assertEquals("192.0.2.7", addressOf("serial-a", found))
        assertEquals(null, addressOf("serial-b", found))
        assertEquals(null, addressOf(null, found))
        // A printer found without a serial number is no match for a missing one.
        assertEquals(null, addressOf("", found))
    }

    @Test
    fun anotherPrintersAddressGoes() {
        assertFalse(keepsAddress("serial-a", "serial-b", typed = false))
        assertFalse(keepsAddress("serial-a", "serial-b", typed = true))
        assertFalse(keepsAddress("", "serial-b", typed = false))
    }

    @Test
    fun theSamePrintersOrATypedAddressStays() {
        assertTrue(keepsAddress("serial-a", "serial-a", typed = false))
        assertTrue(keepsAddress("", "serial-b", typed = true))
    }
}
