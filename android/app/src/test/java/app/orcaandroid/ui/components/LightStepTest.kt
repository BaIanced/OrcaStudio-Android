package app.orcaandroid.ui.components

import androidx.compose.ui.input.key.Key
import app.orcaandroid.core.ViewDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LightStepTest {
    @Test fun arrowsMoveTheLight() {
        assertEquals(60f to 40f, lightStep(Key.DirectionLeft, 45f, 40f))
        assertEquals(30f to 40f, lightStep(Key.DirectionRight, 45f, 40f))
        assertEquals(-175f to 40f, lightStep(Key.DirectionLeft, 170f, 40f))
        assertEquals(45f to 45f, lightStep(Key.DirectionUp, 45f, 40f))
        assertNull(lightStep(Key.Enter, 45f, 40f))
    }

    /** At the ends up and down go on to the next control. */
    @Test fun theEndsLetTheFocusGo() {
        val range = ViewDefaults.LIGHT_ELEVATIONS
        assertNull(lightStep(Key.DirectionUp, 0f, range.endInclusive))
        assertNull(lightStep(Key.DirectionDown, 0f, range.start))
        assertEquals(range.start, lightStep(Key.DirectionDown, 0f, range.start + 1f)?.second)
    }
}
