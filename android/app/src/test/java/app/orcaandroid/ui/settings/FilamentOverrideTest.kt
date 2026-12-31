package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilamentOverrideTest {
    @Test fun onlyOptionsThatReplaceAnotherOneHaveOne() {
        assertEquals("retraction_length", overriddenKey("filament_retraction_length"))
        assertEquals("ironing_speed", overriddenKey("filament_ironing_speed"))
        assertNull(overriddenKey("filament_flow_ratio"))
        assertNull(overriddenKey("retraction_length"))
    }

    @Test fun nilForEveryNozzleIsNoValue() {
        assertTrue(isUnset("nil"))
        assertTrue(isUnset("nil, nil"))
        assertFalse(isUnset("nil,0.8"))
        assertFalse(isUnset("0"))
    }

    @Test fun theTickKeepsTheNumberOfEntries() {
        assertEquals("0.8,0.8", entriesLike("nil,nil", "0.8,1.2"))
        assertEquals("nil", entriesLike("0.4", "nil"))
    }
}
