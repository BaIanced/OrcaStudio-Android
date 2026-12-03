package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FitNotesTest {
    /** What ScadController.editMesh builds for a 20 mm cube whose origin is mid-height: its box spans z -10..10 in the design. */
    private fun midOriginWrap() = ShapeDesign(listOf(
        Shape(1, Shape.Kind.MESH, "Cube", D3(20.0, 20.0, 20.0), pos = D3(0.0, 0.0, -10.0), file = "/m.stl",
            extra = Shape.MESH_BOUNDS.zip(listOf(-10.0, -10.0, -10.0, 10.0, 10.0, 10.0)).toMap())), nextId = 2)

    @Test fun midHeightOriginIsNotBelowTheBed() {
        val note = FitNotes.of(midOriginWrap())
        assertFalse(note, note.contains("below"))
        assertTrue(note, note.contains("one connected piece"))
    }

    @Test fun liftedDesignIsNotAboveTheBed() {
        val d = midOriginWrap().update(1) { it.copy(pos = D3(0.0, 0.0, 15.0)) }
        assertFalse(FitNotes.of(d).contains("above"))
    }

    @Test fun separatePiecesAreStillReported() {
        val d = midOriginWrap()
        val far = Shape(2, Shape.Kind.BOX, "Far", D3(5.0, 5.0, 5.0), pos = D3(50.0, 0.0, 0.0))
        val note = FitNotes.of(d.copy(shapes = d.shapes + far, nextId = 3))
        assertTrue(note, note.contains("2 separate pieces"))
    }

    @Test fun emptyDesignSaysNothing() = assertEquals("", FitNotes.of(ShapeDesign()))
}
