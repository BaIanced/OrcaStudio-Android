package app.orcaandroid.ui.device

import app.orcaandroid.net.HttpStatusException
import app.orcaandroid.ui.accessRefused
import app.orcaandroid.ui.keepsLastStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException

/** One failed poll must not empty the Device tab's panel; a longer gap or a refused access shows the error. */
class KeepsLastStatusTest {
    private val gap = ConnectException("failed to connect to /192.0.2.7 (port 8883): connect failed: ECONNREFUSED (Connection refused)")

    @Test
    fun aShortGapKeepsTheStatus() {
        assertTrue(keepsLastStatus(gap, 1_000))
        assertTrue(keepsLastStatus(gap, 14_999))
    }

    @Test
    fun aLongerGapShowsTheError() = assertFalse(keepsLastStatus(gap, 15_000))

    @Test
    fun aPrinterThatNeverAnsweredShowsTheError() = assertFalse(keepsLastStatus(gap, null))

    @Test
    fun aRefusedAccessShowsAtOnce() {
        for (e in listOf(HttpStatusException(401, "HTTP 401"), HttpStatusException(403, "HTTP 403"),
            IOException("MQTT connection refused (access code?)"), IOException("Duet refused the connection (password?)"),
            IOException("Printer refused the connection: 5"), IOException("Printer refused the connection: Connection Refused: not authorised."))) {
            assertTrue(e.message, accessRefused(e))
            assertFalse(e.message, keepsLastStatus(e, 1_000))
        }
    }

    @Test
    fun otherFailuresAreNoRefusal() {
        for (e in listOf(gap, HttpStatusException(503, "HTTP 503"), IOException("Printer refused the connection: -1"),
            IOException("The printer did not answer on 192.0.2.5 (MQTT :8883)"))) assertFalse(e.message, accessRefused(e))
    }
}
