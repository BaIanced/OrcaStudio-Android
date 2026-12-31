package app.orcaandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class PolygonSplitterTest {
    companion object {
        private fun cross(v: FloatArray, t: Int): DoubleArray {
            val a = DoubleArray(9) { v[t * 9 + it].toDouble() }
            val ux = a[3] - a[0]; val uy = a[4] - a[1]; val uz = a[5] - a[2]
            val wx = a[6] - a[0]; val wy = a[7] - a[1]; val wz = a[8] - a[2]
            return doubleArrayOf(uy * wz - uz * wy, uz * wx - ux * wz, ux * wy - uy * wx)
        }

        /** The triangles (9 floats each) cover [area] once: none lies over another or faces the other way. */
        fun assertFills(triangles: FloatArray, area: Double) {
            val normals = (0 until triangles.size / 9).map { cross(triangles, it) }
            val sum = DoubleArray(3) { k -> normals.sumOf { it[k] } }
            fun length(n: DoubleArray) = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            assertEquals("area", area, length(sum) / 2, area * 1e-3)
            assertEquals("area without overlaps", area, normals.sumOf { length(it) } / 2, area * 1e-3)
        }
    }

    /** The triangles for flat corners [xy], tilted out of the axes so that no plane is special. */
    private fun triangles(vararg xy: Double): FloatArray {
        val n = xy.size / 2
        val v = FloatArray(n * 3)
        for (i in 0 until n) {
            val x = xy[i * 2]; val y = xy[i * 2 + 1]
            val x2 = x * cos(0.7) - y * sin(0.7); val y2 = x * sin(0.7) + y * cos(0.7)
            v[i * 3] = x2.toFloat(); v[i * 3 + 1] = (y2 * cos(1.1)).toFloat(); v[i * 3 + 2] = (y2 * sin(1.1)).toFloat()
        }
        val order = PolygonSplitter().split(IntArray(n) { it }, v) ?: IntArray((n - 2) * 3) { val t = it / 3; if (it % 3 == 0) 0 else t + it % 3 }
        assertEquals((n - 2) * 3, order.size)
        return FloatArray(order.size * 3) { v[order[it / 3] * 3 + it % 3] }
    }

    private fun area(xy: DoubleArray): Double {
        val n = xy.size / 2
        return abs((0 until n).sumOf { i -> val j = (i + 1) % n; xy[i * 2] * xy[j * 2 + 1] - xy[j * 2] * xy[i * 2 + 1] } / 2)
    }

    private fun check(vararg xy: Double) {
        val n = xy.size / 2
        // From every corner, both ways round.
        for (first in 0 until n) for (way in listOf(1, n - 1)) {
            val turned = DoubleArray(xy.size) { val c = (first + it / 2 * way) % n; xy[c * 2 + it % 2] }
            assertFills(triangles(*turned), area(xy))
        }
    }

    @Test fun convexPolygonsKeepTheirFan() {
        val square = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f)
        assertNull(PolygonSplitter().split(intArrayOf(0, 1, 2, 3), square))
        assertNull(PolygonSplitter().split(intArrayOf(3, 2, 1, 0), square))
        assertNull(PolygonSplitter().split(intArrayOf(0, 1, 2), square))
        // A point in the middle of a side.
        assertNull(PolygonSplitter().split(intArrayOf(0, 1, 2, 3, 4), floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 2f, 0f, 0f, 2f, 1f, 0f, 0f, 1f, 0f)))
    }

    @Test fun notchesStayOpen() {
        check(0.0, 0.0, 4.0, 0.0, 1.0, 1.0, 0.0, 4.0) // arrow head
        check(0.0, 0.0, 20.0, 0.0, 20.0, 10.0, 10.0, 10.0, 10.0, 20.0, 0.0, 20.0) // L
        check(0.0, 0.0, 30.0, 0.0, 30.0, 10.0, 10.0, 10.0, 10.0, 20.0, 30.0, 20.0, 30.0, 30.0, 0.0, 30.0) // C
        check(0.0, 0.0, 10.0, 0.0, 10.0, 10.0, 7.0, 10.0, 7.0, 3.0, 5.0, 3.0, 5.0, 10.0, 0.0, 10.0) // a slot
        // A square with a square hole, joined by a cut that is walked twice.
        check(0.0, 0.0, 30.0, 0.0, 30.0, 30.0, 0.0, 30.0, 0.0, 0.0, 10.0, 10.0, 10.0, 20.0, 20.0, 20.0, 20.0, 10.0, 10.0, 10.0)
    }

    @Test fun manyCornersStillFill() {
        val rnd = Random(5)
        repeat(200) {
            val n = 5 + rnd.nextInt(60)
            check(*DoubleArray(n * 2).also { p ->
                for (i in 0 until n) { val r = 10 + 90 * rnd.nextDouble(); val a = 2 * Math.PI * i / n; p[i * 2] = r * cos(a); p[i * 2 + 1] = r * sin(a) }
            })
        }
    }

    @Test fun hopelessInputsEndInAFan() {
        val nan = floatArrayOf(0f, 0f, 0f, Float.NaN, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f)
        assertNull(PolygonSplitter().split(intArrayOf(0, 1, 2, 3), nan))
        assertNull(PolygonSplitter().split(intArrayOf(0, 0, 0, 0), FloatArray(3)))
        // A figure of eight and random corners have no right answer, only the right number of triangles.
        val rnd = Random(9)
        repeat(300) {
            val n = 4 + rnd.nextInt(40)
            val v = FloatArray(n * 3) { rnd.nextInt(6).toFloat() }
            val order = PolygonSplitter().split(IntArray(n) { it }, v)
            assertTrue(order == null || order.size == (n - 2) * 3 && order.all { it in 0 until n })
        }
    }

    /** The work for one file is limited: what is left over after that gets fans. */
    @Test(timeout = 20_000) fun manyLargePolygonsEndInTime() {
        val n = 5_000
        val v = FloatArray(n * 3) { val i = it / 3; val r = if (i % 2 == 0) 100.0 else 99.0 - i % 7; when (it % 3) { 0 -> (r * cos(2 * Math.PI * i / n)).toFloat(); 1 -> (r * sin(2 * Math.PI * i / n)).toFloat(); else -> 0f } }
        val splitter = PolygonSplitter()
        val poly = IntArray(n) { it }
        repeat(1_000) { val order = splitter.split(poly, v); assertTrue(order == null || order.size == (n - 2) * 3) }
    }
}
