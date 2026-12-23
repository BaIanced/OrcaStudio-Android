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

    @Test fun measuredFromTheOriginWithoutAnOutline() {
        assertEquals(0.0 to 0.0, scene.footprintCentre(copy, plate, null))
    }
}
