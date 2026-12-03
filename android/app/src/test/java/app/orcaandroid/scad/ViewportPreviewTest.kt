package app.orcaandroid.scad

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Vec3
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Build gizmos offer only what the commit takes: no handle or ring whose change [BuildTransform] would refuse or misplace. */
class ViewportPreviewTest {
    private fun box(id: Int, repeat: Repeat? = null) =
        Shape(id, Shape.Kind.BOX, "S$id", D3(4.0, 4.0, 8.0), D3(10.0, 0.0, 0.0), D3(), false, D3(), repeat = repeat)

    private fun copy(rot: Vec3) =
        Instance(0, 0, Vec3(100f, 50f, 3f), rot, Vec3(1f, 1f, 1f), Vec3(1f, 1f, 1f), Vec3(0f, 0f, 0f), Vec3(0f, 0f, 0f))

    private val ring = Repeat(circular = true, count = 6, center = D3(2.0, 3.0, 0.0))

    @Test fun aRingRepeatScalesByCornersOnly() {
        val s = box(1, ring)
        assertEquals(false, BuildTransform.axesFree(ShapeDesign(listOf(s)), copy(Vec3(0f, 0f, 0f)), listOf(s)))
    }

    @Test fun otherRepeatsKeepTheAxisHandles() {
        val line = box(1, Repeat(count = 3, step = D3(10.0, 0.0, 0.0)))
        val single = box(2, ring.copy(count = 1))
        val plain = box(3)
        for (s in listOf(line, single, plain))
            assertEquals(s.name, true, BuildTransform.axesFree(ShapeDesign(listOf(s)), copy(Vec3(0f, 0f, 0f)), listOf(s)))
    }

    @Test fun aRingRepeatTurnsAboutItsOwnZOnly() {
        val s = box(1, ring)
        val d = ShapeDesign(listOf(s))
        assertArrayEquals(booleanArrayOf(false, false, true), BuildTransform.turnAxes(d, copy(Vec3(0f, 0f, 0f)), listOf(s)))
        assertArrayEquals(booleanArrayOf(false, false, true), BuildTransform.turnAxes(d, copy(Vec3(0f, 0f, 30f)), listOf(s)))
        // A copy stood up about X: the design's Z lies along the plate's Y.
        assertArrayEquals(booleanArrayOf(false, true, false), BuildTransform.turnAxes(d, copy(Vec3(90f, 0f, 0f)), listOf(s)))
        // A copy tilted off the axes: no ring keeps the repeat's axis.
        assertArrayEquals(booleanArrayOf(false, false, false), BuildTransform.turnAxes(d, copy(Vec3(30f, 0f, 0f)), listOf(s)))
    }

    @Test fun shapesWithoutARingTurnAboutAnyAxis() {
        val line = box(1, Repeat(count = 3, step = D3(10.0, 0.0, 0.0)))
        val plain = box(2)
        val d = ShapeDesign(listOf(line, plain))
        assertArrayEquals(booleanArrayOf(true, true, true), BuildTransform.turnAxes(d, copy(Vec3(30f, 0f, 0f)), listOf(line, plain)))
    }
}
