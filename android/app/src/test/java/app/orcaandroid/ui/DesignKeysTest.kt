package app.orcaandroid.ui

import android.view.KeyEvent
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.ShapeDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The keys of the 3D view while a design is open ([designKey], [editsDesign]). */
class DesignKeysTest {
    private fun state(shapes: Boolean, onPlate: Boolean, hidden: Boolean = false, screen: Screen = Screen.PREPARE) = UiState(
        design = DesignState(scad = ScadEditorState("d.scad", "", "", shapes = if (shapes) ShapeDesign() else null), scadOnPlate = onPlate, scadHidden = hidden),
        chrome = ChromeState(screen = screen))

    @Test fun thePlatesDestructiveKeysAreTheBuildersWhileItIsOpen() {
        assertEquals(DesignKey.Delete, designKey(KeyEvent.KEYCODE_FORWARD_DEL, ctrl = false, shift = false))
        assertEquals(DesignKey.Delete, designKey(KeyEvent.KEYCODE_DEL, ctrl = false, shift = false))
        // On the plate it deletes every object.
        assertEquals(DesignKey.Duplicate, designKey(KeyEvent.KEYCODE_D, ctrl = true, shift = false))
        assertEquals(DesignKey.Undo, designKey(KeyEvent.KEYCODE_Z, ctrl = true, shift = false))
        assertEquals(DesignKey.Redo, designKey(KeyEvent.KEYCODE_Z, ctrl = true, shift = true))
        assertEquals(DesignKey.Move(D3(0.0, 10.0, 0.0)), designKey(KeyEvent.KEYCODE_DPAD_UP, ctrl = false, shift = true))
    }

    @Test fun otherKeysStayThePlates() {
        assertNull(designKey(KeyEvent.KEYCODE_R, ctrl = true, shift = false))
        assertNull(designKey(KeyEvent.KEYCODE_D, ctrl = false, shift = false))
        assertNull(designKey(KeyEvent.KEYCODE_ESCAPE, ctrl = false, shift = false))
    }

    @Test fun thePlatesKeysRestWhileADesignIsOpen() {
        for (key in listOf(KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_PLUS)) {
            assertFalse(state(shapes = false, onPlate = false).plateTakesKey(key))
            assertFalse(state(shapes = true, onPlate = true).plateTakesKey(key))
            assertTrue(state(shapes = false, onPlate = true).plateTakesKey(key))
            assertTrue(state(shapes = false, onPlate = false, hidden = true).plateTakesKey(key))
            assertTrue(UiState().plateTakesKey(key))
        }
        assertTrue(state(shapes = false, onPlate = false).plateTakesKey(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test fun theBuilderHasThemOnlyWhileTheViewShowsIt() {
        assertTrue(state(shapes = true, onPlate = true).editsDesign)
        assertTrue(state(shapes = false, onPlate = false).editsDesign)
        assertFalse(state(shapes = false, onPlate = true).editsDesign)
        assertFalse(state(shapes = true, onPlate = true, hidden = true).editsDesign)
        assertFalse(state(shapes = true, onPlate = true, screen = Screen.PREVIEW).editsDesign)
        assertFalse(UiState().editsDesign)
    }
}
