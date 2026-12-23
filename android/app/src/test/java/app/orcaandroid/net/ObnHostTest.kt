package app.orcaandroid.net

import org.junit.Assert.assertFalse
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
}
