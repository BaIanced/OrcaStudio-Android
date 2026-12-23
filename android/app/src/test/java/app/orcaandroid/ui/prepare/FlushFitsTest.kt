package app.orcaandroid.ui.prepare

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlushFitsTest {
    @Test fun oneBlockOrOnePerNozzle() {
        assertTrue(flushFits(List(4) { 1f }, 2, 1))
        assertTrue(flushFits(List(8) { 1f }, 2, 2))
        assertFalse(flushFits(List(4) { 1f }, 3, 1))
        assertFalse(flushFits(List(16) { 1f }, 2, 2))
        assertFalse(flushFits(emptyList(), 2, 1))
    }
}
