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

    @Test
    fun aTypedScaleOutsideTheLimitsIsRefusedNotClamped() {
        for (v in listOf(10150.0, 10000.01, 0.0, -50.0)) assertEquals(false, ShapeController.typedOk(Shape.SCALE, v))
        for (v in listOf(1.0, 101.5, 10000.0)) assertEquals(true, ShapeController.typedOk(Shape.SCALE, v))
        assertEquals(true, ShapeController.typedOk("size.x", 10150.0))
    }
}
