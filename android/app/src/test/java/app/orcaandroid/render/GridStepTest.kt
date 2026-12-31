package app.orcaandroid.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The builder preview's grid spacing: as ever for printable sizes, and a bounded number of lines for any other. */
class GridStepTest {
    @Test fun printableSizes() {
        assertEquals(10f, gridStep(0f), 0f)
        assertEquals(10f, gridStep(400f), 0f)
        assertEquals(50f, gridStep(401f), 0f)
        assertEquals(50f, gridStep(25_000f), 0f)
    }

    @Test fun neverMoreThanAFewHundredLines() {
        for (size in listOf(25_001f, 1e6f, 1e8f, 3e9f, 1e20f, Float.MAX_VALUE)) {
            val lines = size / gridStep(size)
            assertTrue("$size: $lines lines", lines <= 500f)
        }
    }
}
