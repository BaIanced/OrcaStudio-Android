package app.orcaandroid.ui

import app.orcaandroid.scad.D3
import app.orcaandroid.scad.Dim
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shape builder's pure helpers: the size lock, field clamps, slider-aware moves, extra defaults, scaled groups. */
class ShapeControllerTest {
    private fun near(a: D3, b: D3) = (0..2).forEach { assertEquals(a[it], b[it], 1e-9) }

    @Test fun lockKeepsTheStartProportionsThroughTheFloor() {
        val start = D3(100.0, 100.0, 5.0)
        // H would go to 0.005: W stops where H reaches the 0.01 floor.
        near(D3(0.2, 0.2, 0.01), ShapeController.lockedSizes(start, 0, 0.1))
        // Back to 100 from the same start: the box is as it was, not 100 x 100 x 10.
        near(start, ShapeController.lockedSizes(start, 0, 100.0))
        near(D3(50.0, 50.0, 2.5), ShapeController.lockedSizes(start, 1, 50.0))
    }

    @Test fun aGroupAndItsOwnChildMoveOnce() {
        fun box(id: Int) = Shape(id, Shape.Kind.BOX, "B", D3(10.0, 10.0, 10.0))
        val inner = Shape(3, Shape.Kind.GROUP, "I", D3(), children = listOf(box(4)))
        val d = ShapeDesign(listOf(Shape(1, Shape.Kind.GROUP, "G", D3(), children = listOf(box(2), inner)), box(5)), nextId = 6)
        assertEquals(listOf(1, 5), ShapeController.outermost(d, listOf(2, 1, 4, 5)))
        assertEquals(listOf(2, 4), ShapeController.outermost(d, listOf(2, 4)))
    }

    @Test fun boundAndOwnFieldsClampAlike() {
        assertEquals(0.01, ShapeController.clampField("size.x", -5.0), 0.0)
        assertEquals(0.01, ShapeController.clampField("size.z", 0.0), 0.0)
        assertEquals(1.0, ShapeController.clampField(Shape.SCALE, 0.0), 0.0)
        assertEquals(-5.0, ShapeController.clampField("pos.x", -5.0), 0.0)
        assertEquals(12.0, ShapeController.clampField("size.y", 12.0), 0.0)
    }

    @Test fun extraDefaultsMatchTheCode() {
        val sketch = ShapeDesign.create(Shape.Kind.SKETCH, 1, "S")
        val cone = Shape(2, Shape.Kind.CONE, "C", D3(10.0, 10.0, 10.0))
        assertEquals(360.0, ShapeController.extraDefault(sketch, Shape.ANGLE), 0.0)
        assertEquals(1.0, ShapeController.extraDefault(sketch, Shape.TOP), 0.0)
        assertEquals(0.0, ShapeController.extraDefault(cone, Shape.TOP), 0.0)
        assertEquals(100.0, ShapeController.extraDefault(cone, Shape.SCALE), 0.0)
        assertEquals(0.0, ShapeController.extraDefault(cone, Shape.PITCH), 0.0)
    }

    @Test fun aHoleTurnedByASliderIsNotUpright() {
        val s = Shape(1, Shape.Kind.CYLINDER, "C", D3(4.0, 4.0, 10.0), hole = true, bind = mapOf("rot.x" to "tilt"))
        fun d(tilt: Double) = ShapeDesign(listOf(s), listOf(Dim("tilt", tilt, 0.0, 360.0)), nextId = 2)
        assertTrue(ShapeController.upright(d(0.0), s))
        assertFalse(ShapeController.upright(d(90.0), s))
        // Drawn lying, turned upright by its slider since.
        assertTrue(ShapeController.upright(d(0.0), s.copy(rot = D3(90.0, 0.0, 0.0))))
    }

    @Test fun movingABoundAxisLeavesItsSlider() {
        val s = Shape(1, Shape.Kind.BOX, "B", D3(10.0, 10.0, 10.0), D3(0.0, 4.0, 0.0), bind = mapOf("pos.x" to "w", "pos.y" to "w"))
        val d = ShapeDesign(listOf(s), listOf(Dim("w", 30.0, 0.0, 100.0)), nextId = 2)
        val moved = ShapeController.shiftedShape(d, s, D3(5.0, 0.0, 0.0))
        assertEquals(35.0, moved.pos.x, 1e-9)
        assertEquals(mapOf("pos.y" to "w"), moved.bind)
        // The axis that did not move still follows the slider.
        assertEquals(30.0, d.copy(shapes = listOf(moved)).pos(moved).y, 1e-9)
        assertEquals(s, ShapeController.shiftedShape(d, s, D3()))
    }

    @Test fun scaledGroupsCountInWorldBoundsAndHandles() {
        val child = Shape(2, Shape.Kind.BOX, "B", D3(10.0, 10.0, 10.0))
        val g = Shape(1, Shape.Kind.GROUP, "G", D3(), D3(50.0, 0.0, 0.0), extra = mapOf(Shape.SCALE to 200.0), children = listOf(child))
        val d = ShapeDesign(listOf(g), nextId = 3)
        val b = ShapeController.worldBounds(d, 2)!!
        near(D3(40.0, -10.0, 0.0), b.min)
        near(D3(60.0, 10.0, 20.0), b.max)
        val (own, pivot) = ShapeController.handles(d, 2)
        assertFalse(own)
        assertNull(pivot)
        assertTrue(ShapeController.handles(d.update(1) { it.copy(extra = emptyMap()) }, 2).first)
    }
}
