package app.orcaandroid.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FootprintCentreTest {
    private val plate = Plate(0, 0f, 0f, "", 1, emptyList(), null)
    private val scene = Scene(plateWidth = 200f, plateDepth = 200f, plates = listOf(plate))
    private val zero = Vec3(0f, 0f, 0f)
    private val copy = Instance(0, 0, zero, zero, zero, zero, Vec3(20f, 10f, 5f), Vec3(-10f, -5f, 0f))

    @Test fun measuredFromTheFrontLeftCornerOfACentredBed() {
        val bed = floatArrayOf(-100f, -100f, 100f, -100f, 100f, 100f, -100f, 100f)
        assertEquals(100.0 to 100.0, scene.footprintCentre(copy, plate, bed))
    }

    /** A ray given in plate_describe's numbers (McpTools) has to come out over the copy, on any plate. */
    @Test fun cornerPlusFootprintCentreIsThePlaceInTheScene() {
        val bed = floatArrayOf(-100f, -100f, 100f, -100f, 100f, 100f, -100f, 100f)
        val second = Plate(1, 240f, 0f, "", 1, emptyList(), null)
        val there = copy.copy(min = Vec3(250f, 15f, 0f))
        val (x, y) = scene.footprintCentre(there, second, bed)
        val corner = scene.plateCorner(second, bed)
        assertEquals(120.0 to 120.0, x to y)
        assertEquals(260.0 to 20.0, (corner.x + x) to (corner.y + y))
    }

    @Test fun measuredFromTheOriginWithoutAnOutline() {
        assertEquals(0.0 to 0.0, scene.footprintCentre(copy, plate, null))
    }
}
