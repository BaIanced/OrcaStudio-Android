package app.orcaandroid.scad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The shape builder's OpenSCAD code: well formed for every kind and option, and the fixes that keep it right. */
class ScadGenTest {
    private fun make(kind: Shape.Kind, id: Int = 1) = ShapeDesign.create(kind, id, "S$id")

    /** [code] without comments and strings: brackets balance and no module call is left without a child or a ";". */
    private fun assertWellFormed(code: String) {
        val bare = code.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\n]*"), "")
            .replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")
        val open = ArrayDeque<Char>()
        for (c in bare) when (c) {
            '(', '[', '{' -> open.addLast(c)
            ')', ']', '}' -> {
                val want = when (c) { ')' -> '('; ']' -> '['; else -> '{' }
                if (open.removeLastOrNull() != want) fail("Unbalanced '$c' in:\n$code")
            }
        }
        assertTrue("Unclosed brackets in:\n$code", open.isEmpty())
        assertFalse("A transform with no child in:\n$code", Regex("\\)\\s*(\\}|$)").containsMatchIn(bare))
    }

    private fun assertDesign(d: ShapeDesign) {
        assertWellFormed(d.toScad())
        d.pieces().filter { !it.scad.startsWith(ShapeDesign.BLEND_TAG) }.forEach { assertWellFormed(it.scad) }
    }

    private val options = listOf(
        emptyMap(),
        mapOf(Shape.EDGE to 2.0),
        mapOf(Shape.EDGE to 2.0, Shape.CHAMFER to 1.0),
        mapOf(Shape.SHELL to 2.0),
        mapOf(Shape.SHELL to 2.0, Shape.OPEN to 1.0),
        mapOf(Shape.EDGE to 2.0, Shape.SHELL to 2.0, Shape.OPEN to 1.0),
        mapOf(Shape.EDGE to 2.0, Shape.CHAMFER to 1.0, Shape.SHELL to 2.0),
    )

    /** Every kind at its default size, plus the ones whose code is only a placeholder. */
    private fun variants(): List<Shape> = Shape.Kind.entries.map { make(it) } + listOf(
        make(Shape.Kind.TEXT).copy(text = ""),
        make(Shape.Kind.TEXT).copy(text = "   "),
        make(Shape.Kind.SKETCH).copy(sketch = null),
        make(Shape.Kind.SKETCH).copy(sketch = Sketch()),
        make(Shape.Kind.SKETCH).copy(extra = mapOf(Shape.REVOLVE to 1.0, Shape.ANGLE to 180.0)),
    )

    @Test fun everyKindAndOptionMakesWellFormedCode() {
        for (base in variants()) for (o in options) {
            val s = base.copy(extra = base.extra + o)
            assertDesign(ShapeDesign(listOf(s), nextId = 2))
            // Inside a group, first and last: a placeholder must not take the next shape or the closing brace.
            val box = make(Shape.Kind.BOX, 3)
            assertDesign(ShapeDesign(listOf(Shape(10, Shape.Kind.GROUP, "G", D3(), children = listOf(s, box))), nextId = 11))
            assertDesign(ShapeDesign(listOf(Shape(10, Shape.Kind.GROUP, "G", D3(), children = listOf(box, s))), nextId = 11))
        }
    }

    @Test fun placeholdersAreEmptyStatements() {
        val code = ShapeDesign(listOf(make(Shape.Kind.TEXT).copy(text = ""), make(Shape.Kind.BOX, 2)), nextId = 3).toScad()
        assertTrue(code, code.contains("; // (no text)"))
        // A hollow empty sketch: the placeholder sits inside a one-line difference() and must not hide its brace.
        val hollow = make(Shape.Kind.SKETCH).copy(sketch = Sketch(), extra = mapOf(Shape.SHELL to 2.0))
        assertTrue(ShapeDesign(listOf(hollow), nextId = 2).toScad().contains("difference() { ; /* (empty sketch) */ "))
    }

    @Test fun aBoundAngleTurnsAPlainRevolve() {
        val ring = Sketch().plus(Loop.rect(P2(5.0, 0.0), P2(7.0, 2.0)), rect = true)
        val s = Shape(1, Shape.Kind.SKETCH, "S", D3(14.0, 14.0, 2.0), extra = mapOf(Shape.REVOLVE to 1.0, Shape.ANGLE to 180.0),
            sketch = ring, bind = mapOf(Shape.ANGLE to "turn"))
        val code = ShapeDesign(listOf(s), listOf(Dim("turn", 90.0, 0.0, 360.0)), nextId = 2).toScad()
        assertTrue(code, code.contains("rotate_extrude(angle = 90, "))
    }

    @Test fun holesAreCutFromALoft() {
        val base = Sketch.START.plus(Loop.circle(P2(0.0, 0.0), 3.0).copy(hole = true))
        val s = Shape(1, Shape.Kind.SKETCH, "S", D3(20.0, 20.0, 10.0), sketch = base, top = Sketch().plus(Loop.circle(P2(0.0, 0.0), 5.0)))
        val code = ShapeDesign(listOf(s), nextId = 2).toScad()
        assertTrue(code, code.contains("difference() { loft("))
        assertTrue(code, code.contains("translate([0, 0, -0.01]) linear_extrude(10 + 0.02) scale([20 / 20, 20 / 20]) polygon("))
        assertWellFormed(code)
    }

    @Test fun anEdgeIsKeptWithinHalfTheSmallestSide() {
        val code = ShapeDesign(listOf(make(Shape.Kind.BOX).copy(extra = mapOf(Shape.EDGE to 15.0))), nextId = 2).toScad()
        assertTrue(code, code.contains("cube([0.02, 0.02, 0.02])"))
        assertTrue(code, code.contains("sphere(r = 9.99"))
        // A small edge is written as it is.
        assertTrue(ShapeDesign(listOf(make(Shape.Kind.BOX).copy(extra = mapOf(Shape.EDGE to 2.0))), nextId = 2).toScad().contains("sphere(r = 2,"))
    }

    @Test fun openTopsOpenRoundAndPointedShapes() {
        fun open(kind: Shape.Kind) = ShapeDesign(listOf(make(kind).let { it.copy(extra = it.extra + mapOf(Shape.SHELL to 2.0, Shape.OPEN to 1.0)) }),
            nextId = 2).toScad()
        assertTrue(open(Shape.Kind.SPHERE).contains("translate([0, 0, 8]) scale([16, 16, 1]) cylinder(h = 20, d = 1"))
        assertTrue(open(Shape.Kind.CONE).contains("translate([0, 0, 8]) scale([8, 8, 1]) cylinder(h = 20, d = 1"))
        assertTrue(open(Shape.Kind.PYRAMID).contains("translate([-4, -4, 8]) cube([8, 8, 20]);"))
        // A rounded box's cavity reaches past the top by its radius: no lip.
        assertTrue(open(Shape.Kind.ROUNDED_BOX).contains("rounded_box([16, 16, 21.01], 3);"))
        // A flat top keeps the plain cavity.
        assertFalse(open(Shape.Kind.BOX).contains("union()"))
    }

    @Test fun anUnscaledGroupWritesNoScale() {
        val g = Shape(10, Shape.Kind.GROUP, "G", D3(), rot = D3(0.0, 30.0, 0.0), children = listOf(make(Shape.Kind.BOX)))
        val code = ShapeDesign(listOf(g), nextId = 11).toScad()
        assertFalse(code, code.contains("100 / 100"))
        assertFalse(code, code.contains("scale("))
        val half = ShapeDesign(listOf(g.copy(extra = mapOf(Shape.SCALE to 50.0))), nextId = 11).toScad()
        assertTrue(half, half.contains("scale(0.5)"))
    }
}
