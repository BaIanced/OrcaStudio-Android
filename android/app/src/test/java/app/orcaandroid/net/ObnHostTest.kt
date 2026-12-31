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

    @Test
    fun theEndOfASessionIsNotAConnection() {
        val s = ObnSession().apply { serial = "A" }
        s.events(connect(0), connect(0, dev = "B"), connect(0, "mqtt disconnect rc=ok"))
        assertFalse(s.connected)
    }
}
