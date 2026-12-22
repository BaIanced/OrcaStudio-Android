package app.orcaandroid.ui

import app.orcaandroid.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportUnitsTest {
    private fun cube(edge: Float) = Vec3(edge, edge, edge)

    @Test fun normalSmallPartsStayAsTheyAre() {
        // 2 mm cube (exactly the 8 mm3 limit), a thin washer, an M3 nut, a pin, a single-layer shim.
        val parts = listOf(cube(2f), Vec3(7f, 7f, 0.5f), Vec3(6.4f, 5.5f, 2.4f), Vec3(2f, 2f, 10f), Vec3(10f, 10f, 0.2f))
        assertNull(unitFix(parts))
        assertNull(unitFix(emptyList()))
    }

    @Test fun inches() {
        // A 1 x 0.5 x 0.25 inch block read as mm.
        assertEquals(UnitFix(25.4f, listOf(0)), unitFix(listOf(Vec3(1f, 0.5f, 0.25f))))
    }

    @Test fun metres() {
        // A 50 mm part saved in metres.
        assertEquals(UnitFix(1000f, listOf(0)), unitFix(listOf(cube(0.05f))))
    }

    @Test fun onlyTheSmallObjectsAreScaled() {
        assertEquals(UnitFix(25.4f, listOf(1)), unitFix(listOf(cube(20f), cube(1f))))
        // Metres wins, and then only the objects under its own limit.
        assertEquals(UnitFix(1000f, listOf(2)), unitFix(listOf(cube(20f), cube(1f), cube(0.1f))))
    }

    @Test fun flatObjectsAreIgnored() {
        assertNull(unitFix(listOf(Vec3(20f, 20f, 0f))))
    }
}
