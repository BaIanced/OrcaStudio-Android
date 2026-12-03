package app.orcaandroid.scad

/** Where a new object goes on a plate, and what it is called: pure, so the rules can be tested without the engine. */
object PlateSpot {
    /** An object's footprint on the plate: lower-left corner and size, mm. */
    data class Box(val x: Float, val y: Float, val w: Float, val d: Float)

    /**
     * The lower-left corner for a [w] x [d] object on the plate whose lower-left corner is ([originX], [originY]) and
     * size [plateW] x [plateD]: the plate centre if that is clear of [others] (plus [gap]), else the clear spot nearest
     * the centre on a [grid] mm raster; null when it fits nowhere. The loader's own position is not an input: an
     * object it dropped at the plate's edge must still come to the centre.
     */
    fun nearestCentre(w: Float, d: Float, originX: Float, originY: Float, plateW: Float, plateD: Float,
                      others: List<Box>, gap: Float = 5f, grid: Float = 5f): Pair<Float, Float>? {
        if (w > plateW || d > plateD) return null
        fun free(x: Float, y: Float) = others.none { o ->
            x < o.x + o.w + gap && x + w + gap > o.x && y < o.y + o.d + gap && y + d + gap > o.y
        }
        val cx = originX + (plateW - w) / 2
        val cy = originY + (plateD - d) / 2
        if (free(cx, cy)) return cx to cy
        var best: Pair<Float, Float>? = null
        var bestDist = Float.MAX_VALUE
        var x = originX
        while (x + w <= originX + plateW) {
            var y = originY
            while (y + d <= originY + plateD) {
                val dist = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                if (dist < bestDist && free(x, y)) { bestDist = dist; best = x to y }
                y += grid
            }
            x += grid
        }
        return best
    }

    /**
     * The name (without extension) of the object a design is placed as: the design's own name, or, while that is
     * still the untouched default [defaultName], the name of its one solid top-level shape ([soloShape], null when
     * there is not exactly one).
     */
    fun objectStem(designName: String, defaultName: String, soloShape: String?): String {
        val stem = designName.substringBeforeLast('.').trim().ifEmpty { "openscad" }
        return if (stem == defaultName.trim() && !soloShape.isNullOrBlank()) soloShape.trim() else stem
    }
}
