package app.orcaandroid.core

import app.orcaandroid.render.FloatData
import app.orcaandroid.render.HoleFinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

/** The guided first part's bracket (docs/design/GUIDED-FIRST-PART.md section 1): closed, wound outward, one 3 mm hole. */
class GuideSampleTest {
    private val tri = GuideSample.triangles()
    private val count = tri.size / 9

    private fun key(i: Int) = Triple(tri[i * 3].toRawBits(), tri[i * 3 + 1].toRawBits(), tri[i * 3 + 2].toRawBits())

    @Test fun hasOneHundredAndSixtyTriangles() {
        assertEquals(160, count)
    }

    @Test fun everyEdgeIsUsedByTwoTrianglesInOppositeDirections() {
        val directed = HashMap<Pair<Triple<Int, Int, Int>, Triple<Int, Int, Int>>, Int>()
        for (t in 0 until count) for (e in 0..2) {
            val a = key(t * 3 + e); val b = key(t * 3 + (e + 1) % 3)
            directed.merge(a to b, 1, Int::plus)
        }
        for ((edge, n) in directed) {
            assertEquals("edge used twice the same way: $edge", 1, n)
            assertEquals("edge without its opposite: $edge", 1, directed[edge.second to edge.first])
        }
        assertEquals(count * 3, directed.size)
    }

    @Test fun volumeIsTheBracketsAndPositive() {
        var v = 0.0
        for (t in 0 until count) {
            val b = t * 9
            fun p(i: Int) = doubleArrayOf(tri[b + i * 3].toDouble(), tri[b + i * 3 + 1].toDouble(), tri[b + i * 3 + 2].toDouble())
            val a = p(0); val bb = p(1); val c = p(2)
            v += (a[0] * (bb[1] * c[2] - bb[2] * c[1]) - a[1] * (bb[0] * c[2] - bb[2] * c[0]) + a[2] * (bb[0] * c[1] - bb[1] * c[0])) / 6
        }
        val lArea = 40.0 * 12 + 28.0 * 12
        val holeArea = 0.5 * GuideSample.SEGMENTS * 1.5 * 1.5 * sin(2 * Math.PI / GuideSample.SEGMENTS)
        assertTrue(v > 0)
        assertEquals((lArea - holeArea) * 4, v, 0.01)
    }

    @Test fun stlIsEightThousandAndEightyFourBytes() {
        val stl = GuideSample.stl()
        assertEquals(8084, stl.size)
        assertEquals(160, ByteBuffer.wrap(stl).order(ByteOrder.LITTLE_ENDIAN).getInt(80))
    }

    private fun wallVertices(): FloatArray {
        // Triangles 80 until 144 are the hole's wall (top and bottom triangles alternate for the first 40 plan triangles).
        val seen = LinkedHashSet<Triple<Int, Int, Int>>()
        for (i in 80 * 3 until 144 * 3) seen += key(i)
        assertEquals(64, seen.size)
        return seen.flatMap { listOf(Float.fromBits(it.first), Float.fromBits(it.second), Float.fromBits(it.third)) }.toFloatArray()
    }

    @Test fun wallIsARoundWallAboutZOfThreeMillimetres() {
        val w = HoleFinder.roundWall(wallVertices())!!
        assertEquals(2, w.axis)
        assertEquals(3.0, w.diameter.toDouble(), 0.001)
        assertEquals(6.0, w.centre.x.toDouble(), 0.001); assertEquals(6.0, w.centre.y.toDouble(), 0.001)
    }

    @Test fun roundWallMatrixMakesItThreePointFour() {
        val verts = wallVertices()
        val w = HoleFinder.roundWall(verts)!!
        val n = verts.size / 3
        val c = Vec3(verts.indices.filter { it % 3 == 0 }.sumOf { verts[it].toDouble() }.toFloat() / n,
            verts.indices.filter { it % 3 == 1 }.sumOf { verts[it].toDouble() }.toFloat() / n,
            verts.indices.filter { it % 3 == 2 }.sumOf { verts[it].toDouble() }.toFloat() / n)
        val m = roundWallMatrix(w, c, GuideSample.TARGET)
        val moved = FloatArray(verts.size)
        for (i in 0 until n) for (r in 0..2) {
            moved[i * 3 + r] = (m[r * 4] * (verts[i * 3] - c.x) + m[r * 4 + 1] * (verts[i * 3 + 1] - c.y) + m[r * 4 + 2] * (verts[i * 3 + 2] - c.z) +
                listOf(c.x, c.y, c.z)[r] + m[r * 4 + 3]).toFloat()
        }
        assertEquals(3.4, HoleFinder.roundWall(moved)!!.diameter.toDouble(), 0.001)
    }

    private fun mesh(id: Float): FloatData {
        val buf = FloatData.directFloats(count * 3 * 8)
        for (t in 0 until count) {
            val b = t * 9
            val e1 = FloatArray(3) { tri[b + 3 + it] - tri[b + it] }; val e2 = FloatArray(3) { tri[b + 6 + it] - tri[b + it] }
            val nx = e1[1] * e2[2] - e1[2] * e2[1]; val ny = e1[2] * e2[0] - e1[0] * e2[2]; val nz = e1[0] * e2[1] - e1[1] * e2[0]
            val l = Math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat()
            for (v in 0..2) {
                buf.put(tri[b + v * 3]); buf.put(tri[b + v * 3 + 1]); buf.put(tri[b + v * 3 + 2])
                buf.put(nx / l); buf.put(ny / l); buf.put(nz / l); buf.put(id); buf.put(100f)
            }
        }
        buf.flip()
        return FloatData(buf, 8)
    }

    @Test fun holeFinderFindsOneRoundHoleAlongZ() {
        val holes = HoleFinder.find(mesh(0f), setOf(0))!!.holes
        assertEquals(holes.toString(), 1, holes.size)
        assertEquals(3.0, holes[0].diameter.toDouble(), 0.01)
        assertEquals(2, holes[0].axis)
        assertTrue(abs(holes[0].dir.z) > 0.999f)
        assertFalse(holes[0].isSlot)
    }

    /** In the focus room the engine writes the object's volumes with ids -1000 - volume (OrcaScene.cpp:594): the plain id finds nothing. */
    @Test fun holeIsFoundOnTheRoomsBuildIdsOnly() {
        val room = mesh(-1000f)
        assertTrue(HoleFinder.find(room, app.orcaandroid.ui.guideSelectionIds(0, 1, false)) == null)
        val holes = HoleFinder.find(room, app.orcaandroid.ui.guideSelectionIds(0, 1, true))!!.holes
        assertEquals(1, holes.size)
        assertEquals(3.0, holes[0].diameter.toDouble(), 0.01)
        assertEquals(setOf(-1000, -1001), app.orcaandroid.ui.guideSelectionIds(3, 2, true))
        assertEquals(setOf(3 * 4096), app.orcaandroid.ui.guideSelectionIds(3, 2, false))
    }

    @Test fun nameMatchesWithOrWithoutExtension() {
        assertTrue(GuideSample.isSample("Guide bracket"))
        assertTrue(GuideSample.isSample("Guide bracket.stl"))
        assertFalse(GuideSample.isSample("Guide bracket 2.stl"))
        assertFalse(GuideSample.isSample("Cube.stl"))
    }
}
