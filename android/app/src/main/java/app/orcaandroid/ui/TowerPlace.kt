package app.orcaandroid.ui

import app.orcaandroid.render.BedShape

/**
 * Prime tower positions asked for by hand (the tower's lower left corner). They are in the printer's own coordinates, as
 * in the preset's printable_area: on a delta or another bed with its origin in the centre, 0,0 is the middle.
 * The engine puts a tower that prints on the bed with its real size, brim and cone (OrcaScene.cpp tower_box); this
 * covers what it leaves as asked: a plate that prints no tower yet, and far-off values that would be saved.
 */
internal object TowerPlace {
    /** Room kept for a tower whose size isn't known yet, mm (the default prime_tower_width). */
    private const val NOMINAL = 60f

    /** Where "Set position" starts: at the tower as shown (x, y, width, depth, ...), else near the bed's left edge. */
    fun start(tower: FloatArray?, bed: FloatArray): Pair<Float, Float> {
        if (tower != null) return tower[0] to tower[1]
        val b = box(bed) ?: return 15f to 150f
        return onBed(b[0] + 15f, b[1] + 150f, NOMINAL, bed)
    }

    /** The position to store for the asked [pos] on a plate with the shown [tower] (null = it prints none). */
    fun asked(pos: Pair<Float, Float>, tower: FloatArray?, bed: FloatArray): Pair<Float, Float> {
        if (tower == null) return onBed(pos.first, pos.second, 0f, bed)
        // Only into the bed's box, as the engine does first: from there it finds the nearest spot on a round bed.
        val b = box(bed) ?: return pos
        return fit(pos.first, b[0], b[2], tower[2]) to fit(pos.second, b[1], b[3], tower[3])
    }

    private fun fit(v: Float, lo: Float, hi: Float, size: Float) = v.coerceIn(lo, maxOf(lo, hi - size))

    /** A [size] mm square's corner moved into the bed's box and, on a round or cut bed, towards the middle until it fits. */
    private fun onBed(x: Float, y: Float, size: Float, bed: FloatArray): Pair<Float, Float> {
        val b = box(bed) ?: return x to y
        val x0 = fit(x, b[0], b[2], size)
        val y0 = fit(y, b[1], b[3], size)
        if (BedShape.isRect(bed)) return x0 to y0
        val cx = (b[0] + b[2] - size) / 2
        val cy = (b[1] + b[3] - size) / 2
        for (i in 0..100) {
            val px = x0 + (cx - x0) * i / 100
            val py = y0 + (cy - y0) * i / 100
            if (BedShape.contains(bed, px, py) && BedShape.contains(bed, px + size, py) &&
                BedShape.contains(bed, px, py + size) && BedShape.contains(bed, px + size, py + size)) return px to py
        }
        return cx to cy
    }

    /** The bed outline's box (x0, y0, x1, y1), or null without an outline. */
    private fun box(bed: FloatArray): FloatArray? {
        if (bed.size < 6) return null
        val xs = bed.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = bed.filterIndexed { i, _ -> i % 2 == 1 }
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }
}
