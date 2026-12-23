package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageBarKeyTest {
    @Test fun tabReachesTheActionOnce() {
        assertTrue(tabReachesMessage(plainTabDown = true, hasAction = true, offered = false, editingText = false))
        // A second Tab moves on from the action instead of jumping back to it.
        assertFalse(tabReachesMessage(plainTabDown = true, hasAction = true, offered = true, editingText = false))
    }

    @Test fun focusReturnsToThe3dView() {
        assertEquals("plate", tabReturnTarget("plate", nothingFocused = false, plate = "other"))
        assertEquals("plate", tabReturnTarget(null, nothingFocused = true, plate = "plate"))
        // Taken from a button or a list: that isn't the 3D view's to take back.
        assertNull(tabReturnTarget(null, nothingFocused = false, plate = "plate"))
        assertNull(tabReturnTarget<String>(null, nothingFocused = true, plate = null))
    }

    @Test fun tabStaysWhereItWas() {
        assertFalse(tabReachesMessage(plainTabDown = true, hasAction = false, offered = false, editingText = false))
        assertFalse(tabReachesMessage(plainTabDown = true, hasAction = true, offered = false, editingText = true))
        assertFalse(tabReachesMessage(plainTabDown = false, hasAction = true, offered = false, editingText = false))
    }
}
