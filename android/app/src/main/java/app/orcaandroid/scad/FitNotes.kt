package app.orcaandroid.scad

import kotlin.math.sqrt

/**
 * Text check for parts that float apart, from the top-level solids' bounding boxes (holes ignored).
 * Boxes of rotated shapes are larger than the shape, so "touching" can be a false positive; "apart" never is.
 *
 * Nothing is said about height above or below the design's z = 0: the design frame is the object's own (a wrapped
 * mesh keeps its volume where it sat, so its origin can be mid-height), and the engine drops the object onto the
 * bed by its lowest point every time the design is placed (`OrcaEngine::set_volumes`), so the frame's z = 0 is not the bed.
 */
object FitNotes {
    fun of(d: ShapeDesign): String {
        val solids = d.shapes.filter { !it.hole }
        if (solids.isEmpty()) return ""
        val boxes = solids.map { d.bounds(it) }
        fun gap(a: Bounds, b: Bounds): Double {
            fun g(amin: Double, amax: Double, bmin: Double, bmax: Double) = maxOf(amin - bmax, bmin - amax, 0.0)
            val x = g(a.min.x, a.max.x, b.min.x, b.max.x)
            val y = g(a.min.y, a.max.y, b.min.y, b.max.y)
            val z = g(a.min.z, a.max.z, b.min.z, b.max.z)
            return sqrt(x * x + y * y + z * z)
        }
        val group = IntArray(solids.size) { it }
        fun root(i: Int): Int { var r = i; while (group[r] != r) r = group[r]; return r }
        for (i in solids.indices) for (j in i + 1 until solids.size) if (gap(boxes[i], boxes[j]) <= 0.05) group[root(j)] = root(i)
        val pieces = solids.indices.groupBy { root(it) }.values.toList()
        if (pieces.size <= 1) return "Fit check: one connected piece on the bed (bounding boxes)."
        val names = pieces.joinToString("; ") { p -> p.joinToString(", ") { "#${solids[it].id}" } }
        val nearest = pieces.indices.flatMap { a -> (a + 1 until pieces.size).map { b ->
            pieces[a].minOf { i -> pieces[b].minOf { j -> gap(boxes[i], boxes[j]) } } } }.minOrNull() ?: 0.0
        return "Fit check: ${pieces.size} separate pieces, not touching (bounding boxes): $names; closest gap ${ShapeDesign.n(nearest)} mm"
    }
}
