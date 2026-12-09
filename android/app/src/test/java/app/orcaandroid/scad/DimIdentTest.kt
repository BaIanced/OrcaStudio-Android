package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Test

/** [Dim.ident]: the case of a label is kept, and a taken name gets a numeric suffix. */
class DimIdentTest {
    @Test fun keepsTheCaseOfAFreeLabel() {
        assertEquals("W", Dim.ident("W") { false })
        assertEquals("Box_1_width", Dim.ident("Box 1 width") { false })
    }

    @Test fun aTakenNameGetsTheNextSuffix() {
        assertEquals("W_2", Dim.ident("W") { it == "W" })
        assertEquals("W_3", Dim.ident("W") { it == "W" || it == "W_2" })
    }

    @Test fun takenIsCaseSensitive() {
        assertEquals("w", Dim.ident("w") { it == "W" })
    }

    @Test fun badCharactersBecomeUnderscoresAndDigitsGetAPrefix() {
        assertEquals("Size", Dim.ident("  Size!  ") { false })
        assertEquals("d_1Top", Dim.ident("1Top") { false })
    }
}
