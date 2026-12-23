package app.orcaandroid.ui.scad

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberInputTest {
    @Test fun aTypedNumberIsKeptAsTyped() {
        assertEquals(0.1, 0.1f.typed(), 0.0)
        assertEquals(-12.35, (-12.35f).typed(), 0.0)
        assertEquals(1000000.0, 1000000f.typed(), 0.0)
    }

    @Test fun theSliderStaysInItsRange() {
        // 10 is 2.5 steps of 4 from 0: rounding gave 12.
        assertEquals(10.0, snap(10.0, 0.0, 10.0, 4.0), 0.0)
        assertEquals(4.0, snap(5.0, 0.0, 10.0, 4.0), 0.0)
        assertEquals(0.3, snap(0.31, 0.0, 1.0, 0.1), 0.0)
    }
}
