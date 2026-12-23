package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenDrawingTest {
    private val sketch = Sketch(
        listOf(Loop.rect(P2(0.0, 0.0), P2(20.0, 10.5)), Loop.circle(P2(5.0, 5.0), 2.0).copy(hole = true)),
        listOf(Con(Con.Kind.LENGTH, Side(0, 0), value = 20.0, dim = "width")))
    private val drawing = OpenDrawing(3, SketchPart.TOP, true, sketch, listOf(Dim("width", 20.0, 1.0, 50.0, 0.5)), listOf(P2(1.0, 2.0), P2(-3.25, 4.0)))

    @Test
    fun everythingDrawnComesBack() {
        assertEquals(drawing, OpenDrawing.decode(drawing.encode("cube(1);"), "cube(1);"))
        val empty = OpenDrawing(1, SketchPart.PATH, false, Sketch(), emptyList())
        assertEquals(empty, OpenDrawing.decode(empty.encode(""), ""))
    }

    @Test
    fun aDrawingOfAnotherDesignOrABrokenFileIsLeftOut() {
        assertNull(OpenDrawing.decode(drawing.encode("cube(1);"), "cube(2);"))
        assertNull(OpenDrawing.decode(null, ""))
        assertNull(OpenDrawing.decode("{\"design\":0", ""))
        assertNull(OpenDrawing.decode("{\"design\":0}", ""))
    }
}
