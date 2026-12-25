package app.orcaandroid.ui.device

import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterConnection
import org.junit.Assert.assertNull
import org.junit.Test

class HostControlsTest {
    /** The Device tab hides Refresh for these; their status() answers without the network. */
    @Test
    fun hostsWithoutRefreshReportNoStatus() {
        HostType.entries.filterNot { it.reportsStatus }.forEach {
            assertNull(it.id, PrintHost.create(PrinterConnection(it, "http://127.0.0.1:1")).status())
        }
    }
}
