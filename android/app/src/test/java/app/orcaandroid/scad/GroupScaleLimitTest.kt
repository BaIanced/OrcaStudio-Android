package app.orcaandroid.scad

import app.orcaandroid.ui.ShapeController
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupScaleLimitTest {
    @Test
    fun groupScaleIsKeptBetweenOneAndTheObjectLimit() {
        fun clamp(v: Double) = ShapeController.clampField(Shape.SCALE, v)
        assertEquals(10000.0, clamp(10150.0), 0.0)
        assertEquals(10000.0, clamp(1e9), 0.0)
        assertEquals(150.0, clamp(150.0), 0.0)
        assertEquals(1.0, clamp(0.0), 0.0)
    }
}
