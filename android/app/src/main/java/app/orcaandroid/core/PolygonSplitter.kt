package app.orcaandroid.core

import kotlin.math.abs

/**
 * Divides polygons into triangles for the mesh readers. A fan from the first corner only fills a polygon without a
 * notch (else it lies over the notch too), so one with a notch is cut ear by ear, as the desktop's importer does.
 * One per file: its work is limited, and polygons after that get fans.
 */
internal class PolygonSplitter {
    private var xyz = DoubleArray(3 * 64)
    // The corners seen from the side the polygon faces most, counterclockwise.
    private var u = DoubleArray(64)
    private var v = DoubleArray(64)
    private var reach = 0.0
    private var steps = MAX_STEPS

    /**
     * Three places in [poly] for each of its size - 2 triangles, wound like the polygon; null when the fan
     * (0, i, i + 1) is right. [positions] holds x, y and z of each vertex.
     */
    fun split(poly: IntArray, positions: FloatArray): IntArray? {
        if (!room(poly.size)) return null
        for (i in poly.indices) for (k in 0 until 3) xyz[i * 3 + k] = positions[poly[i] * 3 + k].toDouble()
        return split(poly.size)
    }

    fun split(poly: IntArray, positions: DoubleArray): IntArray? {
        if (!room(poly.size)) return null
        for (i in poly.indices) for (k in 0 until 3) xyz[i * 3 + k] = positions[poly[i] * 3 + k]
        return split(poly.size)
    }

    private fun room(n: Int): Boolean {
        if (n < 4 || n > MAX_CORNERS || steps <= 0) return false
        if (u.size < n) { xyz = DoubleArray(n * 3); u = DoubleArray(n); v = DoubleArray(n) }
        return true
    }

    private fun split(n: Int): IntArray? {
        if (!flatten(n) || (0 until n).none { bend(if (it == 0) n - 1 else it - 1, it, if (it == n - 1) 0 else it + 1) < 0 }) return null
        val next = IntArray(n) { if (it == n - 1) 0 else it + 1 }
        val prev = IntArray(n) { if (it == 0) n - 1 else it - 1 }
        val out = IntArray((n - 2) * 3)
        var at = 0
        var left = n
        var i = 0
        var tried = 0
        while (left > 2) {
            val a = prev[i]
            val c = next[i]
            // After a round without an ear (the polygon crosses itself), or when the work is used up, any corner will do.
            if (left > 3 && tried < left && steps > 0 && !isEar(a, i, c, next, prev, left)) { tried++; i = c; continue }
            out[at++] = a; out[at++] = i; out[at++] = c
            next[a] = c
            prev[c] = a
            left--
            tried = 0
            i = next[c] // not the neighbour: that would make thin slices
        }
        return out
    }

    /** Fills [u] and [v] from the corners; false when they span no plane. */
    private fun flatten(n: Int): Boolean {
        var nx = 0.0; var ny = 0.0; var nz = 0.0
        reach = 0.0
        for (i in 0 until n) {
            val p = i * 3
            val q = if (i == n - 1) 0 else p + 3
            val px = xyz[p] - xyz[0]; val py = xyz[p + 1] - xyz[1]; val pz = xyz[p + 2] - xyz[2]
            val qx = xyz[q] - xyz[0]; val qy = xyz[q + 1] - xyz[1]; val qz = xyz[q + 2] - xyz[2]
            nx += py * qz - pz * qy
            ny += pz * qx - px * qz
            nz += px * qy - py * qx
            for (k in 0 until 3) reach = maxOf(reach, abs(xyz[p + k]))
        }
        val x = abs(nx); val y = abs(ny); val z = abs(nz)
        val most = maxOf(x, y, z)
        if (!(most > 0.0) || !most.isFinite()) return false
        val axis = if (z == most) 2 else if (y == most) 1 else 0
        val back = (if (axis == 2) nz else if (axis == 1) ny else nx) < 0
        val first = (axis + if (back) 2 else 1) % 3
        val second = (axis + if (back) 1 else 2) % 3
        for (i in 0 until n) { u[i] = xyz[i * 3 + first]; v[i] = xyz[i * 3 + second] }
        return true
    }

    /** Twice the area of a, b, c: positive when they turn left. */
    private fun area(a: Int, b: Int, c: Int) = (u[b] - u[a]) * (v[c] - v[a]) - (v[b] - v[a]) * (u[c] - u[a])

    /** 1 where the outline turns left at [b], -1 at a notch, 0 where it goes straight on as far as the numbers can tell. */
    private fun bend(a: Int, b: Int, c: Int): Int {
        val turn = area(a, b, c)
        val noise = 1e-6 * reach * (abs(u[b] - u[a]) + abs(v[b] - v[a]) + abs(u[c] - u[b]) + abs(v[c] - v[b]))
        return if (turn > noise) 1 else if (turn < -noise) -1 else 0
    }

    /** Whether the triangle at [b] can be cut off: it turns left there and no notch reaches into it. */
    private fun isEar(a: Int, b: Int, c: Int, next: IntArray, prev: IntArray, left: Int): Boolean {
        if (bend(a, b, c) <= 0) return false
        steps -= left
        var p = next[c]
        while (p != a) {
            if (area(a, b, p) >= 0 && area(b, c, p) >= 0 && area(c, a, p) >= 0 && !same(p, a) && !same(p, b) && !same(p, c) &&
                bend(prev[p], p, next[p]) <= 0) return false
            p = next[p]
        }
        return true
    }

    /** Two corners at one place: where a hole is joined to the outline by a cut. */
    private fun same(p: Int, q: Int) = u[p] == u[q] && v[p] == v[q]

    private companion object {
        const val MAX_CORNERS = 10_000
        const val MAX_STEPS = 100_000_000L
    }
}
