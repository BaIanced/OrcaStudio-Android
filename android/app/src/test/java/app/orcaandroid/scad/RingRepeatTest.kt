package app.orcaandroid.scad

import app.orcaandroid.ui.ShapeController
import org.junit.Assert.assertEquals
import org.junit.Test

/** A circular repeat turns about a point of its own: whatever puts the shape elsewhere has to take that point along. */
class RingRepeatTest {
    /** Four pegs 20 mm from (0, 0). */
    private val ring = Shape(1, Shape.Kind.CYLINDER, "Peg", D3(5.0, 5.0, 10.0), D3(20.0, 0.0, 0.0),
        repeat = Repeat(circular = true, count = 4, center = D3()))
    private val box = Shape(2, Shape.Kind.BOX, "B", D3(10.0, 10.0, 10.0), D3(50.0, 0.0, 0.0))

    private fun near(a: D3, b: D3) = (0..2).forEach { assertEquals(a[it], b[it], 1e-6) }
    private fun near(a: Bounds, b: Bounds) { near(a.min, b.min); near(a.max, b.max) }

    /** Where the middles of the copies are, in the design. */
    private fun middles(d: ShapeDesign, id: Int): List<D3> {
        val top = d.topOf(id)!!
        val frame = d.parentFrame(id)
        val s = d.find(id)!!
        val r = s.repeat!!
        val c = d.pos(s)
        return (0 until r.count).map { i ->
            val p = ShapeDesign.rotate(c - r.center, D3(0.0, 0.0, r.angleStep * i)) + r.center
            if (top.id == id) p else D3((0..2).sumOf { frame[it] * p[it] } + frame[3], (0..2).sumOf { frame[4 + it] * p[it] } + frame[7],
                (0..2).sumOf { frame[8 + it] * p[it] } + frame[11])
        }
    }

    @Test fun groupingLeavesTheCopiesWhereTheyWere() {
        val d = ShapeDesign(listOf(ring, box), nextId = 3)
        val origin = D3(15.0, 3.0, 0.0)
        val g = Shape(3, Shape.Kind.GROUP, "G", D3(), origin, children = listOf(ring, box).map { ShapeController.inGroup(d, it, origin) })
        val grouped = ShapeDesign(listOf(g), nextId = 4)
        middles(d, 1).zip(middles(grouped, 1)).forEach { (a, b) -> near(a, b) }
        near(d.bounds(ring).union(d.bounds(box)), grouped.bounds(g))
    }

    @Test fun aDuplicateIsTheSameRingElsewhere() {
        val d = ShapeDesign(listOf(ring), nextId = 2)
        val by = D3(10.0, 10.0, 0.0)
        val (next, ids) = d.duplicated(listOf(1), by)!!
        middles(d, 1).zip(middles(next, ids.single())).forEach { (a, b) -> near(a + by, b) }
    }

    @Test fun aligningMovesTheWholeRing() {
        val d = ShapeDesign(listOf(ring), nextId = 2)
        val by = D3(7.0, 0.0, 0.0)
        val b = d.bounds(ring)
        near(Bounds(b.min + by, b.max + by), d.bounds(ShapeController.movedWhole(d, ring, by)))
    }

    @Test fun aSavedPartKeepsItsRing() {
        val g = Shape(1, Shape.Kind.GROUP, "G", D3(), D3(25.0, 0.0, 0.0), children = listOf(box.copy(pos = D3())),
            repeat = Repeat(circular = true, count = 4, center = D3(-15.0, 0.0, 0.0)))
        // Its place set by hand, or by a slider (which it does not follow any more at the origin).
        for (s in listOf(g, g.copy(pos = D3(5.0, 0.0, 0.0), bind = mapOf("pos.x" to "x")))) {
            val d = ShapeDesign(listOf(s), listOf(Dim("x", 25.0, 0.0, 100.0)), nextId = 3)
            val saved = ShapeDesign.decode(SavedParts.encode(d, s))!!
            near(d.bounds(s).size, saved.bounds(saved.shapes.single()).size)
            assertEquals(emptyList<Dim>(), saved.dims)
            near(D3(), saved.pos(saved.shapes.single()))
        }
    }

    @Test fun aRowOnlyMoves() {
        val row = Repeat(count = 3, step = D3(12.0, 0.0, 0.0))
        assertEquals(row, row.moved(D3(5.0, 5.0, 0.0)))
    }
}
