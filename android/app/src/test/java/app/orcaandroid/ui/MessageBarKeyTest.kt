package app.orcaandroid.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageBarKeyTest {
    @Test fun tabReachesTheActionOnce() {
        assertTrue(tabReachesMessage(plainTabDown = true, hasAction = true, offered = false, editingText = false))
        // A second Tab moves on from the action instead of jumping back to it.
        assertFalse(tabReachesMessage(plainTabDown = true, hasAction = true, offered = true, editingText = false))
    }

    @Test fun tabStaysWhereItWas() {
        assertFalse(tabReachesMessage(plainTabDown = true, hasAction = false, offered = false, editingText = false))
        assertFalse(tabReachesMessage(plainTabDown = true, hasAction = true, offered = false, editingText = true))
        assertFalse(tabReachesMessage(plainTabDown = false, hasAction = true, offered = false, editingText = false))
    }
}
