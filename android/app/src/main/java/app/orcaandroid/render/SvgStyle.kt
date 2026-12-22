package app.orcaandroid.render

/** The pure text parts of the small SVG reader ([SvgRaster]): style attributes, colours and transforms. */
object SvgStyle {
    /** `fill:#fff;stroke:none` into a map; later entries win. */
    fun parseStyle(style: String?): Map<String, String> {
        if (style.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (decl in style.split(';')) {
            val i = decl.indexOf(':')
            if (i > 0) out[decl.substring(0, i).trim()] = decl.substring(i + 1).trim()
        }
        return out
    }

    /** `#rgb`, `#rrggbb`, `rgb(r,g,b)` or a few named colours as 0xAARRGGBB; null for none / url() / unknown. */
    fun parseColor(value: String?): Int? {
        val v = value?.trim()?.lowercase() ?: return null
        if (v.isEmpty() || v == "none" || v == "transparent" || v.startsWith("url(")) return null
        if (v.startsWith("#")) {
            val h = v.substring(1)
            return when (h.length) {
                3 -> h.toIntOrNull(16)?.let { n ->
                    val r = (n shr 8) and 15; val g = (n shr 4) and 15; val b = n and 15
                    0xFF000000.toInt() or (r * 17 shl 16) or (g * 17 shl 8) or (b * 17)
                }
                6 -> h.toIntOrNull(16)?.let { 0xFF000000.toInt() or it }
                else -> null
            }
        }
        if (v.startsWith("rgb(")) {
            val p = v.substring(4).substringBefore(')').split(',').map { it.trim().removeSuffix("%").toFloatOrNull() ?: return null }
            if (p.size != 3) return null
            val pct = v.contains('%')
            val c = p.map { (if (pct) it * 2.55f else it).toInt().coerceIn(0, 255) }
            return 0xFF000000.toInt() or (c[0] shl 16) or (c[1] shl 8) or c[2]
        }
        return when (v) {
            "black" -> 0xFF000000.toInt(); "white" -> 0xFFFFFFFF.toInt(); "red" -> 0xFFFF0000.toInt()
            "gray", "grey" -> 0xFF808080.toInt(); else -> null
        }
    }

    /** An SVG length / number with an optional unit ("12px", "3.5"); null when it is not one (percentages included). */
    fun parseLength(value: String?): Float? =
        value?.trim()?.removeSuffix("px")?.toFloatOrNull()

    /** The numbers in [s] (separated by space, comma or sign), e.g. a viewBox or a points list. */
    fun numbers(s: String?): List<Float> =
        Regex("[-+]?(?:\\d*\\.\\d+|\\d+\\.?)(?:[eE][-+]?\\d+)?").findAll(s.orEmpty()).mapNotNull { it.value.toFloatOrNull() }.toList()

    /** A transform list as a 3x2 affine [a, b, c, d, e, f] (x' = a x + c y + e); identity when empty, null when unreadable. */
    fun parseTransform(s: String?): FloatArray? {
        var m = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        if (s.isNullOrBlank()) return m
        val re = Regex("(matrix|translate|scale|rotate)\\s*\\(([^)]*)\\)")
        var found = 0
        for (t in re.findAll(s)) {
            found++
            val n = numbers(t.groupValues[2])
            val op = when (t.groupValues[1]) {
                "matrix" -> if (n.size == 6) n.toFloatArray() else return null
                "translate" -> floatArrayOf(1f, 0f, 0f, 1f, n.getOrNull(0) ?: return null, n.getOrElse(1) { 0f })
                "scale" -> { val sx = n.getOrNull(0) ?: return null; floatArrayOf(sx, 0f, 0f, n.getOrElse(1) { sx }, 0f, 0f) }
                else -> {
                    val a = Math.toRadians((n.getOrNull(0) ?: return null).toDouble())
                    val c = Math.cos(a).toFloat(); val sn = Math.sin(a).toFloat()
                    val cx = n.getOrElse(1) { 0f }; val cy = n.getOrElse(2) { 0f }
                    floatArrayOf(c, sn, -sn, c, cx - c * cx + sn * cy, cy - sn * cx - c * cy)
                }
            }
            m = multiply(m, op)
        }
        return if (found == 0) null else m
    }

    /** [p] then [q] applied inside it: p * q. */
    fun multiply(p: FloatArray, q: FloatArray) = floatArrayOf(
        p[0] * q[0] + p[2] * q[1], p[1] * q[0] + p[3] * q[1],
        p[0] * q[2] + p[2] * q[3], p[1] * q[2] + p[3] * q[3],
        p[0] * q[4] + p[2] * q[5] + p[4], p[1] * q[4] + p[3] * q[5] + p[5],
    )
}
