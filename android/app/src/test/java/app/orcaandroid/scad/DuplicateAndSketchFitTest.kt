package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Duplicate gets its own sliders; a sketch Done keeps a resized box's stretch. */
class DuplicateAndSketchFitTest {
    private fun box(id: Int, bind: Map<String, String> = emptyMap(), pos: D3 = D3()) =
        Shape(id, Shape.Kind.BOX, "Box $id", D3(20.0, 20.0, 20.0), pos, bind = bind)

    @Test fun duplicateGetsItsOwnSliders() {
        val d = ShapeDesign(listOf(box(1, mapOf("size.x" to "w"))), listOf(Dim("w", 20.0, 0.0, 100.0)), 2)
        val (n, ids) = d.duplicated(listOf(1), D3(10.0, 10.0, 0.0))!!
        assertEquals(listOf(2), ids)
        val copy = n.find(2)!!
        assertEquals("w", n.find(1)!!.bind["size.x"])
        assertNotEquals("w", copy.bind["size.x"])
        assertEquals(2, n.dims.size)
        // Moving the copy's slider leaves the original at 20.
        val moved = n.withDims(n.dims.map { if (it.name == copy.bind["size.x"]) it.copy(value = 55.0) else it })
        assertEquals(20.0, moved.size(moved.find(1)!!).x, 1e-9)
        assertEquals(55.0, moved.size(moved.find(2)!!).x, 1e-9)
        // ... and the other way round.
        val moved2 = n.withDims(n.dims.map { if (it.name == "w") it.copy(value = 33.0) else it })
        assertEquals(33.0, moved2.size(moved2.find(1)!!).x, 1e-9)
        assertEquals(20.0, moved2.size(moved2.find(2)!!).x, 1e-9)
    }

    @Test fun duplicateNamesCopiesWithUnderscoreSuffixAndKeepsValues() {
        val d = ShapeDesign(listOf(box(1, mapOf("size.x" to "W", "size.y" to "PI"))),
            listOf(Dim("W", 30.0, 5.0, 90.0, 2.0), Dim("PI", 7.0, 0.0, 10.0, 0.5)), 2)
        val (n, _) = d.duplicated(listOf(1), D3(10.0, 10.0, 0.0))!!
        val c = n.find(2)!!
        assertEquals("W_2", c.bind["size.x"])
        assertEquals("PI_2", c.bind["size.y"])
        assertEquals(Dim("W_2", 30.0, 5.0, 90.0, 2.0), n.dim("W_2"))
        assertEquals(Dim("PI_2", 7.0, 0.0, 10.0, 0.5), n.dim("PI_2"))
        // The original is untouched, and a change to one set leaves the other.
        assertEquals(mapOf("size.x" to "W", "size.y" to "PI"), n.find(1)!!.bind)
        val m = n.withDims(n.dims.map { if (it.name == "W_2") it.copy(value = 60.0) else it })
        assertEquals(30.0, m.size(m.find(1)!!).x, 1e-9)
        assertEquals(60.0, m.size(m.find(2)!!).x, 1e-9)
    }

    @Test fun duplicateOfDuplicateKeepsNamesUnique() {
        var d = ShapeDesign(listOf(box(1, mapOf("size.x" to "w"))), listOf(Dim("w", 20.0, 0.0, 100.0)), 2)
        repeat(3) { d = d.duplicated(listOf(d.shapes.last().id), D3(10.0, 0.0, 0.0))!!.first }
        assertEquals(4, d.dims.map { it.name }.toSet().size)
        assertEquals(4, d.shapes.map { it.bind["size.x"] }.toSet().size)
    }

    @Test fun duplicateCopiesChildrenAndSketchSliders() {
        val sk = Sketch.START.copy(cons = listOf(Con(Con.Kind.LENGTH, Side(0, 0), value = 20.0, dim = "len")))
        val g = Shape(1, Shape.Kind.GROUP, "G", D3(), children = listOf(
            Shape(2, Shape.Kind.SKETCH, "S", D3(20.0, 20.0, 10.0), sketch = sk),
            box(3, mapOf("size.z" to "h"))), bind = mapOf(Shape.SCALE to "k"))
        val d = ShapeDesign(listOf(g), listOf(Dim("len", 20.0, 0.0, 100.0), Dim("h", 20.0, 0.0, 100.0), Dim("k", 100.0, 10.0, 200.0)), 4)
        val (n, ids) = d.duplicated(listOf(1), D3(10.0, 0.0, 0.0))!!
        val c = n.find(ids[0])!!
        assertEquals(listOf(4, 5, 6), c.all().map { it.id }.toList())
        assertEquals(6, n.dims.size)
        val own = c.all().flatMap { it.bind.values + it.sketch?.cons?.mapNotNull { x -> x.dim }.orEmpty() }.toSet()
        assertEquals(3, own.size)
        assertEquals(emptySet<String>(), own.intersect(setOf("len", "h", "k")))
        assertEquals(own, n.dims.map { it.name }.toSet() - setOf("len", "h", "k"))
    }

    /** A 4 x 4 profile swept along a straight path whose length follows the slider "len". */
    private fun swept(): ShapeDesign {
        val profile = Sketch().plus(Loop.rect(P2(-2.0, 0.0), P2(2.0, 4.0)), rect = true)
        val path = Sketch(listOf(Loop(listOf(P2(0.0, 0.0), P2(30.0, 0.0)), open = true)),
            listOf(Con(Con.Kind.LENGTH, Side(0, 0), value = 30.0, dim = "len")))
        val s = ShapeDesign.fitSketch(Shape(1, Shape.Kind.SKETCH, "S", D3(1.0, 1.0, 1.0), sketch = profile, path = path), profile)
        return ShapeDesign(listOf(s), listOf(Dim("len", 30.0, 0.0, 100.0)), 2)
    }

    @Test fun aSliderInASweepPathMovesThePathAndTheBox() {
        val d = swept()
        assertEquals(30.0, d.find(1)!!.size.x, 1e-6)
        val s = d.withDims(listOf(d.dims[0].copy(value = 50.0))).find(1)!!
        assertEquals(50.0, s.path!!.loops[0].pts.let { it[0].dist(it[1]) }, 1e-6)
        assertEquals(50.0, s.size.x, 1e-5)
    }

    @Test fun aSliderInATopOutlineMovesTheTopOnly() {
        val top = Sketch.START.copy(cons = Sketch.START.cons + Con(Con.Kind.LENGTH, Side(0, 0), value = 20.0, dim = "len"))
        val s = Shape(1, Shape.Kind.SKETCH, "S", D3(20.0, 20.0, 10.0), D3(1.0, 2.0, 3.0), sketch = Sketch.START, top = top)
        val d = ShapeDesign(listOf(s), listOf(Dim("len", 20.0, 0.0, 100.0)), 2)
        val r = d.withDims(listOf(d.dims[0].copy(value = 12.0))).find(1)!!
        assertEquals(12.0, r.top!!.loops[0].pts.let { it[0].dist(it[1]) }, 1e-6)
        assertEquals(s, r.copy(top = top))
    }

    @Test fun duplicateCopiesThePathsSlider() {
        val (n, _) = swept().duplicated(listOf(1), D3(0.0, 10.0, 0.0))!!
        assertEquals("len", n.find(1)!!.path!!.cons.single().dim)
        assertEquals("len_2", n.find(2)!!.path!!.cons.single().dim)
        val m = n.withDims(n.dims.map { if (it.name == "len_2") it.copy(value = 50.0) else it })
        assertEquals(30.0, m.find(1)!!.size.x, 1e-5)
        assertEquals(50.0, m.find(2)!!.size.x, 1e-5)
    }

    @Test fun duplicateOfBoundPositionLeavesTheSliderAtItsMovedValue() {
        val d = ShapeDesign(listOf(box(1, mapOf("pos.x" to "x", "size.x" to "w"), D3(5.0, 0.0, 0.0))),
            listOf(Dim("x", 5.0, 0.0, 100.0), Dim("w", 20.0, 0.0, 100.0)), 2)
        val (n, _) = d.duplicated(listOf(1), D3(10.0, 10.0, 0.0))!!
        assertEquals(5.0, n.pos(n.find(1)!!).x, 1e-9)
        assertEquals(15.0, n.pos(n.find(2)!!).x, 1e-9)
        assertEquals(null, n.find(2)!!.bind["pos.x"])
        // Only the size slider was copied.
        assertEquals(3, n.dims.size)
    }

    @Test fun duplicateWithoutSlidersAddsNone() {
        val d = ShapeDesign(listOf(box(1)), emptyList(), 2)
        val (n, _) = d.duplicated(listOf(1), D3(10.0, 10.0, 0.0))!!
        assertEquals(emptyList<Dim>(), n.dims)
        assertEquals(D3(10.0, 10.0, 0.0), n.find(2)!!.pos)
        assertNull(d.duplicated(listOf(99), D3()))
    }

    @Test fun sketchDoneKeepsAResizedBox() {
        // A sketch shape drawn 20 x 20, then stretched to 40 x 30 x 10 in the builder.
        val s = Shape(1, Shape.Kind.SKETCH, "S", D3(40.0, 30.0, 10.0), sketch = Sketch.START)
        // Done without touching the drawing: the size stays.
        assertEquals(D3(40.0, 30.0, 10.0), ShapeDesign.fitSketch(s, Sketch.START, keepScale = true).size)
        // The old behaviour (1:1) put it back to the drawing's 20 x 20.
        assertEquals(D3(20.0, 20.0, 10.0), ShapeDesign.fitSketch(s, Sketch.START).size)
    }

    @Test fun sketchDoneKeepsTheScaleWhenTheDrawingIsEdited() {
        // Stretched to 40 x 30 (scale 2 x 1.5 to its 20 x 20 drawing), then the drawing is edited to 30 x 20 and Done.
        val s = Shape(1, Shape.Kind.SKETCH, "S", D3(40.0, 30.0, 10.0), sketch = Sketch.START)
        val edited = Sketch().plus(Loop.rect(P2(-10.0, -10.0), P2(20.0, 10.0)), rect = true)
        val r = ShapeDesign.fitSketch(s, edited, keepScale = true)
        assertEquals(D3(60.0, 30.0, 10.0), r.size)
        // A hair's difference in the re-solved drawing keeps the size (almost) as it was.
        val jitter = Sketch().plus(Loop.rect(P2(-10.0, -10.0), P2(10.0 + 1e-9, 10.0)), rect = true)
        val j = ShapeDesign.fitSketch(s, jitter, keepScale = true)
        assertEquals(40.0, j.size.x, 1e-6)
        assertEquals(30.0, j.size.y, 1e-6)
        // A fresh sketch (scale 1) still takes the drawing's size 1:1.
        val fresh = Shape(2, Shape.Kind.SKETCH, "F", D3(20.0, 20.0, 10.0), sketch = Sketch.START)
        assertEquals(D3(30.0, 20.0, 10.0), ShapeDesign.fitSketch(fresh, edited, keepScale = true).size)
    }

    @Test fun theUnchangedCornerStaysPutOnAMirroredOrTurnedSketch() {
        val edited = Sketch().plus(Loop.rect(P2(-10.0, -10.0), P2(20.0, 14.0)), rect = true)
        // Where the drawing's lower left corner (-10, -10), at the bottom of the extrusion, is in the design.
        fun corner(s: Shape): D3 {
            val m = ShapeDesign(listOf(s), nextId = 2).pieces().single().matrix
            val p = listOf(-s.size.x / 2, -s.size.y / 2, 0.0, 1.0)
            fun row(r: Int) = (0..3).sumOf { m[r * 4 + it] * p[it] }
            return D3(row(0), row(1), row(2))
        }
        for (mirror in listOf(D3(), D3(1.0, 0.0, 0.0), D3(1.0, 1.0, 0.0), D3(0.0, 1.0, 1.0)))
            for (rot in listOf(D3(), D3(0.0, 0.0, 30.0), D3(90.0, 0.0, 0.0), D3(20.0, 35.0, -50.0))) {
                val s = Shape(1, Shape.Kind.SKETCH, "S", D3(20.0, 20.0, 10.0), D3(3.0, 4.0, 5.0), rot, mirror = mirror, sketch = Sketch.START)
                val a = corner(s)
                val b = corner(ShapeDesign.fitSketch(s, edited, keepScale = true))
                for (i in 0..2) assertEquals("mirror $mirror rot $rot axis $i", a[i], b[i], 1e-6)
            }
    }

    @Test fun aSketchWhoseTurnFollowsASliderGrowsAlongItsPresentTurn() {
        // Drawn tilted (raw rot.x 90), then its turn's slider was put to 0: it lies flat now.
        // Its right side (half as long as the left one, at the bottom) is as long as slider "len" says.
        val sk = Sketch(listOf(Loop(listOf(P2(-10.0, -10.0), P2(10.0, -10.0), P2(10.0, 0.0), P2(-10.0, 10.0)))),
            listOf(Con(Con.Kind.LENGTH, Side(0, 1), value = 10.0, dim = "len")))
        val flat = Shape(1, Shape.Kind.SKETCH, "S", D3(20.0, 20.0, 10.0), D3(3.0, 4.0, 0.0), sketch = sk)
        val bound = flat.copy(rot = D3(90.0, 0.0, 0.0), bind = mapOf("rot.x" to "tilt"))
        val dims = listOf(Dim("len", 10.0, 0.0, 100.0), Dim("tilt", 0.0, 0.0, 360.0))
        val edited = Sketch().plus(Loop.rect(P2(-10.0, -10.0), P2(10.0, 20.0)), rect = true)
        val d = ShapeDesign(listOf(bound), dims, 2)
        assertEquals(D3(3.0, 9.0, 0.0), ShapeDesign.fitSketch(bound, edited, keepScale = true, rot = d.rot(bound)).pos)
        // A slider that drives a side: the same box as on a sketch that simply lies flat.
        val longer = dims.map { if (it.name == "len") it.copy(value = 50.0) else it }
        val a = ShapeDesign(listOf(flat), dims, 2).withDims(longer).find(1)!!
        val b = d.withDims(longer).find(1)!!
        assertEquals(50.0, a.size.y, 1e-5)
        assertEquals(flat.pos.y - 5.0, a.pos.y, 1e-5)
        assertEquals(a.size, b.size)
        assertEquals(a.pos, b.pos)
    }

    @Test fun revolveBoxKeepsItsScaleInTheSameMode() {
        // Revolved: box = diameter 2 * max x, height. START spans x 0..? use a drawing and stretch the box 2x.
        val drawing = Sketch().plus(Loop.rect(P2(0.0, 0.0), P2(10.0, 20.0)), rect = true)
        val base = Shape(1, Shape.Kind.SKETCH, "S", D3(20.0, 20.0, 20.0), sketch = drawing, extra = mapOf(Shape.REVOLVE to 1.0))
        val stretched = base.copy(size = D3(40.0, 40.0, 30.0))
        val edited = Sketch().plus(Loop.rect(P2(0.0, 0.0), P2(15.0, 20.0)), rect = true)
        val kept = ShapeDesign.fitSketch(stretched, edited, keepScale = true)
        assertEquals(D3(60.0, 60.0, 30.0), kept.size)
        // Same drawing, same mode: nothing changes.
        assertEquals(stretched.size, ShapeDesign.fitSketch(stretched, drawing, keepScale = true).size)
        // Without keepScale (a real mode switch) it fits 1:1.
        assertEquals(D3(20.0, 20.0, 20.0), ShapeDesign.fitSketch(stretched, drawing).size)
    }

    @Test fun withoutAPathTheBoxKeepsItsScale() {
        val drawing = Sketch().plus(Loop.rect(P2(-5.0, -5.0), P2(5.0, 5.0)), rect = true)
        val s = Shape(1, Shape.Kind.SKETCH, "S", D3(30.0, 30.0, 10.0), sketch = drawing)
        // No path: keepScale holds the box (a path would fit the sweep 1:1 instead).
        assertEquals(D3(30.0, 30.0, 10.0), ShapeDesign.fitSketch(s, drawing, keepScale = true).size)
    }
}
