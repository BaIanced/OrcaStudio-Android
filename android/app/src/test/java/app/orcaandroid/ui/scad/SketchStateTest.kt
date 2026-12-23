package app.orcaandroid.ui.scad

import app.orcaandroid.scad.Con
import app.orcaandroid.scad.Loop
import app.orcaandroid.scad.OpenDrawing
import app.orcaandroid.scad.P2
import app.orcaandroid.scad.Side
import app.orcaandroid.scad.Sketch
import app.orcaandroid.scad.SketchPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SketchStateTest {
    private val corners = listOf(P2(0.0, 0.0), P2(20.0, 0.0), P2(10.0, 15.0))

    @Test fun plumbReplacesLevelAndTheSideKeepsItsLength() {
        val st = SketchState(Sketch(listOf(Loop(corners))), emptyList())
        val side = Side(0, 0)
        st.constrain(Con(Con.Kind.LEVEL, side))
        st.constrain(Con(Con.Kind.PLUMB, side))
        assertEquals(listOf(Con(Con.Kind.PLUMB, side)), st.sketch.cons)
        val (a, b) = st.sketch.loops[0].pts
        assertEquals(a.x, b.x, 1e-6)
        assertEquals(20.0, a.dist(b), 1e-6)
    }

    @Test fun aResumedDrawingIsAChangeThatUndoTakesBack() {
        val st = SketchState(Sketch.START, emptyList())
        val drawn = Sketch(listOf(Loop(corners)))
        st.resume(OpenDrawing(1, SketchPart.SKETCH, false, drawn, emptyList(), corners.take(2)))
        assertTrue(st.changed)
        assertEquals(corners.take(2), st.draft)
        st.undo(); st.undo()
        assertEquals(drawn, st.sketch)
        st.undo()
        assertFalse(st.changed)
    }

    @Test fun backKeepsLinesBeingDrawn() {
        val st = SketchState(Sketch.START, emptyList())
        assertFalse(st.changed)
        assertFalse(st.back(false))
        st.draft = corners
        assertTrue(st.back(false))
        assertEquals(2, st.sketch.loops.size)
        assertTrue(st.changed)
        assertFalse(st.back(false))
        st.undo()
        assertFalse(st.changed)
    }

    @Test fun backspaceTakesTheLastCornerWhileDrawing() {
        val st = SketchState(Sketch.START, emptyList())
        st.pick = Pick(0, Pick.What.LOOP)
        st.draft = corners
        st.deleteKey()
        assertEquals(corners.dropLast(1), st.draft)
        assertEquals(1, st.sketch.loops.size)
        st.draft = emptyList()
        st.deleteKey()
        assertEquals(0, st.sketch.loops.size)
        assertNull(st.pick)
    }
}
