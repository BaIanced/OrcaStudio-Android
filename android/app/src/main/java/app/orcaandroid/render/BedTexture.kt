package app.orcaandroid.render

import java.io.File

/**
 * A printer's own bed texture (the machine model's `bed_texture`, an SVG or PNG in the vendor folder, e.g. Bambu's
 * bbl-3dp-logo.svg): which file, and how big to rasterise it. Desktop Prusa/Orca map it over the printable area's box.
 */
object BedTexture {
    /** Longest side of the uploaded texture (px). */
    const val MAX_SIDE = 1024
    /** Files above this are ignored (the largest vendor SVG is 23 KB). */
    const val MAX_FILE_BYTES = 512 * 1024L

    /** The `bed_texture` file of [model], or null when none is named, it is not .svg/.png, is missing or too large. */
    fun resolve(systemDir: File, vendor: String, model: String): File? {
        val f = BedModel.resolveFile(systemDir, vendor, model, "bed_texture") ?: return null
        val ext = f.extension.lowercase()
        return f.takeIf { (ext == "svg" || ext == "png") && it.length() in 1..MAX_FILE_BYTES }
    }

    /** Pixel size (w, h) for a source of [w] x [h] units: aspect kept, longest side [maxSide], at least 1 px. */
    fun rasterSize(w: Float, h: Float, maxSide: Int = MAX_SIDE): IntArray {
        if (!(w > 0f) || !(h > 0f) || w.isInfinite() || h.isInfinite()) return intArrayOf(maxSide, maxSide)
        val k = maxSide / maxOf(w, h)
        return intArrayOf(maxOf(1, Math.round(w * k)), maxOf(1, Math.round(h * k)))
    }

    /** BitmapFactory inSampleSize (a power of two) that keeps a [w] x [h] PNG within [maxSide] on its longest side. */
    fun sampleSize(w: Int, h: Int, maxSide: Int = MAX_SIDE): Int {
        var s = 1
        while (maxOf(w, h) / (s * 2) >= maxSide) s *= 2
        return s
    }

    /** Subtle on the dark plate: how strongly the texture is drawn (0..1). */
    const val STRENGTH = 0.55f
}
