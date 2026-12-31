package app.orcaandroid.net

import org.json.JSONArray
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a signed Bambu host leaves the one obn session to another printer's host. The session itself needs the native library. */
class ObnHostTest {
    @Test
    fun onlyAnotherPrintersOpenHostKeepsTheSession() {
        assertTrue(ObnHost.readsBeside("B", "A", listOf("B")))
        assertFalse("no session yet", ObnHost.readsBeside(null, "A", listOf("B")))
        assertFalse("the session is ours", ObnHost.readsBeside("A", "A", listOf("B")))
        assertFalse("the other host was closed", ObnHost.readsBeside("B", "A", emptyList()))
        assertFalse("the other host is of a third printer", ObnHost.readsBeside("B", "A", listOf("C")))
    }

    private fun connect(status: Int, text: String = "", dev: String = "A") = """{"kind":"connect","dev":"$dev","status":$status,"text":"$text"}"""

    private fun ObnSession.events(vararg e: String) = apply(JSONArray(e.joinToString(",", "[", "]")))

    /** obn connects again by itself a second after a drop, so one poll can find both. The printer sends only changes, and those of the gap are lost. */
    @Test
    fun aReconnectObnMadeItselfAsksForACompleteReportAgain() {
        val s = ObnSession().apply { serial = "A" }
        s.events(connect(0))
        assertTrue(s.connected)
        s.synced = true
        val epoch = s.epoch
        s.events(connect(2, "mqtt disconnect rc=timeout"), connect(0))
        assertTrue(s.connected)
        assertFalse("keeps the state from before the drop", s.synced)
        assertNotEquals("a refresh still waiting would count as done", epoch, s.epoch)
    }

    private fun full() = """{"kind":"message","dev":"A","text":"{\"print\":{\"msg\":0,\"gcode_state\":\"IDLE\"}}"}"""

    /** Which trays may be shown when the printer does not answer: not those from before a drop. */
    @Test
    fun onlyACompleteReportSinceTheConnectIsCurrent() {
        val s = ObnSession().apply { serial = "A" }
        s.events(connect(0))
        assertFalse(s.current)
        s.events(full())
        assertTrue(s.current)
        // Waited for in vain once: still nothing missed.
        s.synced = true
        assertTrue(s.current)
        s.events(connect(2, "mqtt disconnect rc=timeout"), connect(0))
        assertFalse(s.current)
        s.events(full())
        assertTrue(s.current)
    }

    @Test
    fun theEndOfASessionIsNotAConnection() {
        val s = ObnSession().apply { serial = "A" }
        s.events(connect(0), connect(0, dev = "B"), connect(0, "mqtt disconnect rc=ok"))
        assertFalse(s.connected)
    }

    /** Also when the printer never answered: obn tries again every second until it is told to stop. */
    @Test
    fun theLastHostEndsTheLanSessionInAnyCase() {
        val s = ObnSession().apply { serial = "A" }
        val tab = ObnHost(PrinterConnection(HostType.BAMBU_SIGNED, serial = "A"))
        val monitor = ObnHost(PrinterConnection(HostType.BAMBU_SIGNED, serial = "A"))
        s.hosts += listOf(tab, monitor)
        assertFalse("the other host still uses it", s.leave(tab))
        assertFalse(s.connected)
        assertTrue(s.leave(monitor))
    }

    /** The cloud channel goes on without a host, but nobody reads its reports. */
    @Test
    fun aCloudSessionPickedUpAgainAsksForACompleteReport() {
        val s = ObnSession().apply { serial = "A"; cloud = true; connected = true; synced = true }
        val host = ObnHost(PrinterConnection(HostType.BAMBU_SIGNED, serial = "A"))
        s.hosts += host
        assertTrue(s.leave(host))
        assertTrue(s.connected)
        assertFalse(s.synced)
    }

    @Test
    fun aCloudChannelThatCameBackAsksForACompleteReport() {
        val s = ObnSession().apply { serial = "A"; cloud = true; connected = true; synced = true }
        s.events("""{"kind":"server","dev":"","status":0,"text":""}""")
        assertTrue(s.connected)
        assertFalse(s.synced)
        // On the LAN the cloud channel does not matter.
        val lan = ObnSession().apply { serial = "A"; connected = true; synced = true }
        lan.events("""{"kind":"server","dev":"","status":0,"text":""}""")
        assertTrue(lan.synced)
    }
}
