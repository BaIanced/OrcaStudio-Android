package app.orcaandroid.scad

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** Constraints on sides a sketch doesn't have, and the push / pull prism's frame precision. */
class SketchPushPullTest {
    private val square = """{"pts": [[0, 0], [10, 0], [10, 10], [0, 10]]}"""

    @Test
    fun constraintsOnMissingSidesAreDropped() {
        val s = Sketch.of(JSONObject("""{"loops": [$square, {"pts": [[0, 20], [10, 20], [10, 30]], "open": true}], "cons": [
            {"kind": "level", "a": [0, 0]},
            {"kind": "level", "a": [0, 9]},
            {"kind": "plumb", "a": [0, -1]},
            {"kind": "length", "a": [5, 0], "value": 3},
            {"kind": "equal", "a": [0, 1], "b": [0, 4]},
            {"kind": "parallel", "a": [0, 1], "b": [0, 3]},
            {"kind": "level", "a": [1, 1]},
            {"kind": "level", "a": [1, 2]}
        ]}"""))!!
        assertEquals(listOf(Con(Con.Kind.LEVEL, Side(0, 0)), Con(Con.Kind.PARALLEL, Side(0, 1), Side(0, 3)), Con(Con.Kind.LEVEL, Side(1, 1))), s.cons)
        assertTrue(s.valid(Side(0, 3)))
        assertFalse(s.valid(Side(0, 4)))
        // The open loop has no side from its last corner back to the first.
        assertFalse(s.valid(Side(1, 2)))
        // A drawing with only good constraints comes back as it is.
        assertSame(Sketch.START, Sketch.START.pruned())
        assertEquals(Sketch.START, Sketch.of(Sketch.START.json()))
    }

    @Test
    fun fineNumbers() {
        assertEquals("3", FaceOps.fine(3.0))
        assertEquals("0", FaceOps.fine(-0.0))
        assertEquals("-12.5", FaceOps.fine(-12.5))
        assertEquals("0.8660254", FaceOps.fine(sqrt(3.0) / 2))
        assertEquals("0.00001", FaceOps.fine(1e-5))
    }

    /** A slanted face's frame keeps 8 decimals, so its prism stays on the face far from the origin. */
    @Test
    fun slantedFrameKeepsItsPrecision() {
        val n = FaceOp.unit(D3(0.123, -0.456, 0.789))
        val u = FaceOp.unit(FaceOp.cross(D3(0.0, 0.0, 1.0), n))
        val op = FaceOp(D3(1.0, 2.0, 3.0), n, u, listOf(listOf(P2(0.0, 0.0), P2(80.0, 0.0), P2(80.0, 40.0))), 2.0)
        val code = FaceOps.scad("cube(1);", listOf(op))
        assertTrue(code, FaceOps.fine(n.x) in code && FaceOps.fine(op.v.z) in code)
        assertTrue(code, FaceOps.fine(n.x).length > 6)
    }
}
