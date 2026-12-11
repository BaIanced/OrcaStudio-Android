package app.orcaandroid.core

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The guided first part's bracket (docs/design/GUIDED-FIRST-PART.md section 1), made at run time so no model file is
 * committed: a flat L corner bracket, 4 mm thick, lying on Z = 0, with one 3.0 mm through hole along Z.
 *
 * Plan view (mm): corner tile [0,12] x [0,12], arm X [12,40] x [0,12], arm Y [0,12] x [12,40]. The hole is a 32-gon
 * (vertex circle radius 1.5, centre (6, 6), first vertex at half a step so none sits on the tile's diagonal). 160 triangles:
 * top 40, bottom 40, hole wall 64, outer wall 16; binary STL of 8,084 bytes. The mesh is closed and consistently wound
 * (counter-clockwise seen from outside), with no T-junctions.
 */
object GuideSample {
    /** The object's name without the file extension; the engine names an object after its file ("Guide bracket.stl"), see [isSample]. */
    const val NAME = "Guide bracket"
    /** The hole's diameter (mm, the vertex circle) and the guide's target. */
    const val HOLE = 3.0f
    const val TARGET = 3.4f
    const val THICKNESS = 4f
    const val HOLE_CX = 6f
    const val HOLE_CY = 6f
    const val SEGMENTS = 32

    /** [name] is the bracket's name on the plate: [NAME], with or without the file extension the engine adds. */
    fun isSample(name: String) = name == NAME || name.equals("$NAME.stl", ignoreCase = true)

    private class P(val x: Float, val y: Float, val z: Float)

    /** Triangles of the bracket: 9 floats each (three corners, x y z), counter-clockwise seen from outside. */
    fun triangles(): FloatArray {
        val out = ArrayList<P>()
        fun add(a: P, b: P, c: P) { out += a; out += b; out += c }
        val h = THICKNESS
        // Hole vertices, first at half a step; the same floats serve the faces and the wall, so they weld exactly.
        val ring = List(SEGMENTS) { k ->
            val t = 2.0 * PI * (k + 0.5) / SEGMENTS
            Pair((HOLE_CX + 1.5 * cos(t)).toFloat(), (HOLE_CY + 1.5 * sin(t)).toFloat())
        }
        // Top face triangles in plan view (x, y pairs); each is wound counter-clockwise by [up].
        val plan = ArrayList<List<Pair<Float, Float>>>()
        fun flat(a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>) {
            val cross = (b.first - a.first) * (c.second - a.second) - (b.second - a.second) * (c.first - a.first)
            plan += if (cross > 0f) listOf(a, b, c) else listOf(a, c, b)
        }
        // The tile: corners counter-clockwise, side i faces the wedge of hole vertices 8i + 20 .. 8i + 27 (mod 32).
        val corners = listOf(0f to 0f, 12f to 0f, 12f to 12f, 0f to 12f)
        for (side in 0..3) {
            val a = corners[side]; val b = corners[(side + 1) % 4]
            val v = List(8) { ring[(8 * side + 20 + it) % SEGMENTS] }
            val next = ring[(8 * side + 28) % SEGMENTS]
            for (i in 0..3) flat(a, v[i], v[i + 1])
            flat(a, b, v[4])
            for (i in 4..6) flat(b, v[i], v[i + 1])
            flat(b, v[7], next)
        }
        // The arms, two triangles each.
        flat(12f to 0f, 40f to 0f, 40f to 12f); flat(12f to 0f, 40f to 12f, 12f to 12f)
        flat(0f to 12f, 12f to 12f, 12f to 40f); flat(0f to 12f, 12f to 40f, 0f to 40f)
        for (t in plan) {
            add(P(t[0].first, t[0].second, h), P(t[1].first, t[1].second, h), P(t[2].first, t[2].second, h))
            // The bottom is the top mirrored, with the winding reversed.
            add(P(t[0].first, t[0].second, 0f), P(t[2].first, t[2].second, 0f), P(t[1].first, t[1].second, 0f))
        }
        // The hole wall: normals point at the axis.
        for (k in 0 until SEGMENTS) {
            val (x0, y0) = ring[k]; val (x1, y1) = ring[(k + 1) % SEGMENTS]
            val b0 = P(x0, y0, 0f); val b1 = P(x1, y1, 0f); val t0 = P(x0, y0, h); val t1 = P(x1, y1, h)
            add(b0, t1, b1); add(b0, t0, t1)
        }
        // The outer wall: one quad per edge of the L, split at (12, 0) and (0, 12) where the tile ends.
        val outline = listOf(0f to 0f, 12f to 0f, 40f to 0f, 40f to 12f, 12f to 12f, 12f to 40f, 0f to 40f, 0f to 12f)
        for (i in outline.indices) {
            val (ax, ay) = outline[i]; val (bx, by) = outline[(i + 1) % outline.size]
            val ba = P(ax, ay, 0f); val bb = P(bx, by, 0f); val tb = P(bx, by, h); val ta = P(ax, ay, h)
            add(ba, bb, tb); add(ba, tb, ta)
        }
        return FloatArray(out.size * 3).also { f -> out.forEachIndexed { i, p -> f[i * 3] = p.x; f[i * 3 + 1] = p.y; f[i * 3 + 2] = p.z } }
    }

    /** The bracket as a binary STL (80 byte header, count, 50 bytes per triangle with its normal). */
    fun stl(): ByteArray {
        val tri = triangles()
        val n = tri.size / 9
        val buf = ByteBuffer.allocate(84 + 50 * n).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(80)
        buf.putInt(n)
        for (t in 0 until n) {
            val b = t * 9
            val e1 = FloatArray(3) { tri[b + 3 + it] - tri[b + it] }
            val e2 = FloatArray(3) { tri[b + 6 + it] - tri[b + it] }
            val nx = e1[1] * e2[2] - e1[2] * e2[1]; val ny = e1[2] * e2[0] - e1[0] * e2[2]; val nz = e1[0] * e2[1] - e1[1] * e2[0]
            val len = Math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat().takeIf { it > 0f } ?: 1f
            buf.putFloat(nx / len); buf.putFloat(ny / len); buf.putFloat(nz / len)
            for (i in 0 until 9) buf.putFloat(tri[b + i])
            buf.putShort(0)
        }
        return buf.array()
    }

    /** Writes `[dir]/Guide bracket.stl` and returns it. */
    fun write(dir: File): File {
        dir.mkdirs()
        return File(dir, "$NAME.stl").also { it.writeBytes(stl()) }
    }
}
