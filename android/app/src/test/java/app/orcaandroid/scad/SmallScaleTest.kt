package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Numbers under 1 keep enough digits in the code: 0.001 steps are a few percent of a tiny model or a small scale. */
class SmallScaleTest {
    private fun mesh(b: List<Double>, size: D3) = ShapeDesign(listOf(Shape(1, Shape.Kind.MESH, "M", size, file = "/m.stl",
        extra = Shape.MESH_BOUNDS.zip(b).toMap())), nextId = 2).pieces().single().scad

    /** How wide the model comes out along X: its [ext] mm times the factor in the code. */
    private fun width(code: String, ext: Double): Double {
        val (w, by) = Regex("scale\\(\\[([\\d.]+) / ([\\d.]+),").find(code)!!.destructured
        return ext * w.toDouble() / by.toDouble()
    }

    @Test fun aModelInInchesOrMetresGetsTheSizeAskedFor() {
        // One inch modelled in metres, made 25.4 mm wide.
        val b = listOf(0.0, 0.0, 0.0, 0.0254, 0.0127, 0.0127)
        val code = mesh(b, D3(25.4, 12.7, 12.7))
        assertEquals(code, 25.4, width(code, 0.0254), 1e-3)
        assertTrue(code, "translate([-0.0127, -0.00635, 0])" in code)
    }

    @Test fun anOrdinaryModelKeepsItsCode() {
        val code = mesh(listOf(0.0, 0.0, 0.0, 62.49996, 20.0, 10.0), D3(62.5, 20.0, 10.0))
        assertTrue(code, "scale([62.5 / 62.5, 20 / 20, 10 / 10]) translate([-31.25, -10, 0])" in code)
    }

    @Test fun aSmallGroupScaleIsExact() {
        val g = Shape(10, Shape.Kind.GROUP, "G", D3(), extra = mapOf(Shape.SCALE to 1.25), children = listOf(ShapeDesign.create(Shape.Kind.BOX, 1, "B")))
        val d = ShapeDesign(listOf(g), nextId = 11)
        assertTrue(d.toScad(), "scale(0.0125)" in d.toScad())
        assertTrue(d.pieces().single().scad, "scale(0.0125)" in d.pieces().single().scad)
        val big = d.copy(shapes = listOf(g.copy(extra = mapOf(Shape.SCALE to 133.3333)))).pieces().single().scad
        assertTrue(big, "scale(1.333)" in big)
    }
}
