package app.orcaandroid.render

/** Pure geometry for non-rectangular beds and bed_exclude_area (x,y pairs in mm). */
object BedShape {
    /** Most outline points the grid/plate shader tests (a uniform array). */
    const val MAX_CLIP = 64

    /** True when [p] is an axis-aligned rectangle (4 points, or 5 with the first repeated). */
    fun isRect(p: FloatArray): Boolean {
        var n = p.size / 2
        if (n == 5 && p[0] == p[8] && p[1] == p[9]) n = 4
        if (n != 4) return false
        val e = 1e-3f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val dx = Math.abs(p[2 * i] - p[2 * j]); val dy = Math.abs(p[2 * i + 1] - p[2 * j + 1])
            if (dx > e && dy > e) return false
        }
        return true
    }

    /** The outline for the shader clip: empty for a rectangle, else at most [MAX_CLIP] evenly picked points. */
    fun clipPolygon(outline: FloatArray): FloatArray {
        val n = outline.size / 2
        if (n < 3 || isRect(outline)) return FloatArray(0)
        val m = minOf(n, MAX_CLIP)
        return FloatArray(m * 2) { k -> outline[(k / 2) * n / m * 2 + k % 2] }
    }

    /** Whether (x, y) is on the bed [outline]: its box for a rectangle (edges included), else the real shape (a round bed has no corners). */
    fun onBed(outline: FloatArray, x: Float, y: Float): Boolean {
        val n = outline.size / 2
        if (n < 2) return false
        if (n >= 3 && !isRect(outline)) return contains(outline, x, y)
        var x0 = outline[0]; var x1 = x0; var y0 = outline[1]; var y1 = y0
        for (i in 1 until n) {
            x0 = minOf(x0, outline[2 * i]); x1 = maxOf(x1, outline[2 * i])
            y0 = minOf(y0, outline[2 * i + 1]); y1 = maxOf(y1, outline[2 * i + 1])
        }
        return x in x0..x1 && y in y0..y1
    }

    /** Even-odd point-in-polygon. */
    fun contains(poly: FloatArray, x: Float, y: Float): Boolean {
        val n = poly.size / 2
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val yi = poly[2 * i + 1]; val yj = poly[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (poly[2 * j] - poly[2 * i]) * (y - yi) / (yj - yi) + poly[2 * i]) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * 45 degree hatch lines filling [poly] (even-odd, so bridged inner rings stay empty), as x0,y0,x1,y1 per segment.
     * Uses the half-open crossing rule, so repeated or touching points do not leave stray segments.
     */
    fun hatch(poly: FloatArray, spacing: Float = 4f): FloatArray {
        val n = poly.size / 2
        if (n < 3) return FloatArray(0)
        // Lines x - y = c; walk along u = x + y: an edge crosses the line where (x - y) - c changes sign.
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (i in 0 until n) { val d = poly[2 * i] - poly[2 * i + 1]; lo = minOf(lo, d); hi = maxOf(hi, d) }
        val out = ArrayList<Float>()
        var c = Math.floor((lo / spacing).toDouble()).toFloat() * spacing + spacing / 2
        val hits = ArrayList<Float>()
        while (c < hi) {
            hits.clear()
            var j = n - 1
            for (i in 0 until n) {
                val di = poly[2 * i] - poly[2 * i + 1] - c; val dj = poly[2 * j] - poly[2 * j + 1] - c
                if ((di > 0) != (dj > 0)) {
                    val t = di / (di - dj)
                    // t runs from point i to point j; keep x + y as the position along the line.
                    val x = poly[2 * i] + (poly[2 * j] - poly[2 * i]) * t
                    val y = poly[2 * i + 1] + (poly[2 * j + 1] - poly[2 * i + 1]) * t
                    hits += x + y
                }
                j = i
            }
            hits.sort()
            var k = 0
            while (k + 1 < hits.size) {
                // On x - y = c: x = (u + c) / 2, y = (u - c) / 2.
                val a = hits[k]; val b = hits[k + 1]
                if (b - a > 1e-3f) { out += (a + c) / 2; out += (a - c) / 2; out += (b + c) / 2; out += (b - c) / 2 }
                k += 2
            }
            c += spacing
        }
        return out.toFloatArray()
    }

    /** The outline as segments x0,y0,x1,y1 (closing edge included, zero-length edges dropped). */
    fun outlineSegments(poly: FloatArray): FloatArray {
        val n = poly.size / 2
        val out = ArrayList<Float>()
        for (i in 0 until n) {
            val j = (i + 1) % n
            if (poly[2 * i] == poly[2 * j] && poly[2 * i + 1] == poly[2 * j + 1]) continue
            out += poly[2 * i]; out += poly[2 * i + 1]; out += poly[2 * j]; out += poly[2 * j + 1]
        }
        return out.toFloatArray()
    }
}
