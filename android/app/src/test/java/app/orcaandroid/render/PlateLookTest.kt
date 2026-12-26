package app.orcaandroid.render

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlateLookTest {
    @Test fun `lettering replaces the vendor texture only where it is drawn`() {
        assertTrue(PlateLook.of("Textured PEI Plate").drawnOn(256f))
        assertFalse(PlateLook.of("Textured PEI Plate").drawnOn(350f)) // H2D: no lettering, keeps the maker's logo
        assertFalse(PlateLook.of(null).drawnOn(256f))
    }
}
