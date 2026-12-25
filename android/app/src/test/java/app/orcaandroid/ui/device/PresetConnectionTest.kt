package app.orcaandroid.ui.device

import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.ui.presetConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The connection a printer preset suggests. */
class PresetConnectionTest {
    private fun preset(type: String?, host: String = "") =
        presetConnection(listOfNotNull(type?.let { "host_type" to it }, "print_host" to host).toMap())

    @Test
    fun aPresetWithoutAHostKeepsItsHostType() {
        assertEquals(PrinterConnection(HostType.PRUSALINK), preset("prusalink"))
        assertEquals(PrinterConnection(HostType.DUET), preset("duet"))
        assertEquals(PrinterConnection(HostType.ESP3D), preset("esp3d"))
        assertEquals(PrinterConnection(HostType.MKS), preset("mks"))
    }

    @Test
    fun theSlicersDefaultAndUnknownTypesSuggestNothingWithoutAHost() {
        assertNull(preset("octoprint"))
        assertNull(preset("simplyprint"))
        assertNull(preset("prusaconnect"))
    }

    @Test
    fun aPresetWithAHostSuggestsItsWholeConnection() {
        assertEquals(PrinterConnection(HostType.OCTOPRINT, "printer.local"), preset("octoprint", "printer.local"))
        assertEquals(PrinterConnection(HostType.OTHER, "printer.local"), preset("simplyprint", "printer.local"))
        assertEquals(PrinterConnection(HostType.DUET, "duet.local", "key", "duet.local/ui"),
            presetConnection(mapOf("host_type" to "duet", "print_host" to "\"duet.local\"",
                "printhost_apikey" to "key", "print_host_webui" to "duet.local/ui")))
    }
}
