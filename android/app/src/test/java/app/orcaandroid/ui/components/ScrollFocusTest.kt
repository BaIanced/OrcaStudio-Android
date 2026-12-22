package app.orcaandroid.ui.components

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollFocusTest {
    @Test fun focusStaysWhileThePanelCanScrollThatWay() {
        assertTrue(holdsFocus(down = true, canScrollBackward = false, canScrollForward = true))
        assertTrue(holdsFocus(down = false, canScrollBackward = true, canScrollForward = false))
        assertFalse(holdsFocus(down = true, canScrollBackward = true, canScrollForward = false))
        assertFalse(holdsFocus(down = false, canScrollBackward = false, canScrollForward = true))
    }

    @Test fun scrollsUntilTheNextRowTakesFocus() = runBlocking {
        var at = 0
        assertTrue(moveOrScroll({ at >= 3 }) { at++; true })
        assertEquals(3, at)
    }

    @Test fun givesUpAtTheEndAfterALastTry() = runBlocking {
        var at = 0
        var tries = 0
        assertFalse(moveOrScroll({ tries++; false }) { if (at < 2) { at++; true } else false })
        assertEquals(3, tries)
    }
}
