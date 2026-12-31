package app.orcaandroid.core

import app.orcaandroid.render.HoleFinder
import app.orcaandroid.scad.BuildTransform
import app.orcaandroid.scad.D3
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** The matrices the app hands to the engine and the triangles it takes back. Expected numbers are worked out by hand. */
class TransformMathTest {
    /** [m], a row-major 4 x 4, applied to a point. */
    private fun at(m: List<Double>, x: Double, y: Double, z: Double) = DoubleArray(3) { m[it * 4] * x + m[it * 4 + 1] * y + m[it * 4 + 2] * z + m[it * 4 + 3] }

    private fun check(m: List<Double>, from: Triple<Double, Double, Double>, vararg to: Double) =
        assertArrayEquals(to, at(m, from.first, from.second, from.third), 1e-6)

    private val p = Triple(1.0, 2.0, 3.0)

    @Test fun aMeshEditMovesInMillimetresTurnsInDegreesAndScalesInPercent() {
        check(meshEditMatrix(null, null, null), p, 1.0, 2.0, 3.0)
        check(meshEditMatrix(D3(10.0, 20.0, 30.0), null, null), p, 11.0, 22.0, 33.0)
        check(meshEditMatrix(null, D3(200.0, 50.0, 100.0), null), p, 2.0, 1.0, 3.0)
        check(meshEditMatrix(null, null, D3(90.0, 0.0, 0.0)), p, 1.0, -3.0, 2.0)
        check(meshEditMatrix(null, null, D3(0.0, 90.0, 0.0)), p, 3.0, 2.0, -1.0)
        check(meshEditMatrix(null, null, D3(0.0, 0.0, 90.0)), p, -2.0, 1.0, 3.0)
        assertEquals(listOf(0.0, 0.0, 0.0, 1.0), meshEditMatrix(D3(1.0, 1.0, 1.0), null, null).takeLast(4))
    }

    /** Scale first, then X, Y and Z turns in this order, then the move. */
    @Test fun aMeshEditKeepsTheOrderOfItsSteps() {
        check(meshEditMatrix(null, null, D3(90.0, 0.0, 90.0)), p, 3.0, 1.0, 2.0)
        check(meshEditMatrix(null, null, D3(90.0, 90.0, 0.0)), p, 2.0, -3.0, -1.0)
        check(meshEditMatrix(D3(10.0, 0.0, 0.0), D3(200.0, 100.0, 100.0), D3(0.0, 0.0, 90.0)), p, 8.0, 2.0, 3.0)
    }

    /** The matrix acts about the selection's middle, which for a part of a wall is not on the wall's axis. */
    @Test fun aRoundWallGrowsAboutItsOwnAxis() {
        val middle = Vec3(13f, 20f, 5f)
        fun moved(wall: HoleFinder.RoundWall, to: Float, q: Vec3) =
            at(roundWallMatrix(wall, middle, to), (q.x - middle.x).toDouble(), (q.y - middle.y).toDouble(), (q.z - middle.z).toDouble())
                .let { doubleArrayOf(it[0] + middle.x, it[1] + middle.y, it[2] + middle.z) }
        val upright = HoleFinder.RoundWall(2, Vec3(10f, 20f, 0f), 8f)
        assertArrayEquals("on the axis: stays", doubleArrayOf(10.0, 20.0, 9.0), moved(upright, 12f, Vec3(10f, 20f, 9f)), 1e-5)
        assertArrayEquals("4 mm from it: 6 mm, the height stays", doubleArrayOf(16.0, 20.0, 9.0), moved(upright, 12f, Vec3(14f, 20f, 9f)), 1e-5)
        assertArrayEquals("a wall along X", doubleArrayOf(50.0, 20.0, 7.0), moved(HoleFinder.RoundWall(0, Vec3(0f, 20f, 5f), 8f), 4f, Vec3(50f, 20f, 9f)), 1e-5)
    }

    /** As the engine places a copy: mirror, scale, X, Y, Z turn, move. */
    @Test fun aDesignPointLandsWhereTheEngineDrawsIt() {
        val one = Vec3(1f, 1f, 1f)
        fun copy(rotation: Vec3, scale: Vec3 = one, mirror: Vec3 = one) = Instance(0, 0, Vec3(100f, 50f, 0f), rotation, scale, mirror, one, one)
        fun check(inst: Instance, x: Float, y: Float, z: Float) {
            val got = BuildTransform.toPlate(inst, D3(1.0, 2.0, 3.0))
            assertArrayEquals(floatArrayOf(x, y, z), floatArrayOf(got.x, got.y, got.z), 1e-4f)
            val back = BuildTransform.toDesign(inst, got)
            assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0), doubleArrayOf(back.x, back.y, back.z), 1e-4)
        }
        check(copy(Vec3.ZERO), 101f, 52f, 3f)
        check(copy(Vec3(90f, 0f, 90f)), 103f, 51f, 2f)
        check(copy(Vec3(0f, 0f, 90f), scale = Vec3(2f, 1f, 1f)), 98f, 52f, 3f)
        check(copy(Vec3(0f, 0f, 90f), mirror = Vec3(-1f, 1f, 1f)), 98f, 49f, 3f)
    }

    /** OrcaSculpt.cpp, sculpt_patch: run count, then per run the first triangle, the count and 24 floats per triangle. */
    @Test fun aSculptPatchReplacesTheTrianglesItNames() {
        val file = File.createTempFile("mesh", ".patch").apply { deleteOnExit() }
        val runs = listOf(7 to 1, 40 to 2)
        val b = ByteBuffer.allocate(4 + runs.sumOf { 8 + it.second * 96 }).order(ByteOrder.nativeOrder()).putInt(runs.size)
        var next = 0f
        for ((first, count) in runs) { b.putInt(first).putInt(count); repeat(count * 24) { b.putFloat(next++) } }
        file.writeBytes(b.array())
        val patch = MeshPatch.load(file.path, 5)
        assertEquals(5, patch.version)
        assertArrayEquals(intArrayOf(7, 40), patch.firsts)
        assertArrayEquals(intArrayOf(1, 2), patch.counts)
        assertArrayEquals(FloatArray(72) { it.toFloat() }, FloatArray(patch.data.remaining()).also(patch.data::get), 0f)
    }
}
