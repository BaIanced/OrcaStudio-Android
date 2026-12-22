package app.orcaandroid.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Xml
import androidx.core.graphics.PathParser
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * Draws a vendor's bed texture file into a transparent ARGB bitmap, off the GL thread. SVG: the shapes the vendor files use
 * (path, rect, polygon, polyline, line, circle, g with transforms; flat fill / stroke from attributes or style). Gradients,
 * text and clip paths are skipped (they are drawn as nothing), so a file can come out partial but never breaks the bed.
 */
object SvgRaster {
    /** The bitmap (longest side <= [BedTexture.MAX_SIDE]) or null when the file cannot be read or draws nothing. */
    fun load(file: File): Bitmap? = runCatching {
        if (file.extension.equals("png", true)) loadPng(file) else loadSvg(file)
    }.getOrNull()

    private fun loadPng(file: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        if (o.outWidth <= 0) return null
        val d = BitmapFactory.Options().apply { inSampleSize = BedTexture.sampleSize(o.outWidth, o.outHeight) }
        return BitmapFactory.decodeFile(file.path, d)
    }

    private class State(val m: FloatArray, val fill: String?, val stroke: String?, val strokeW: Float, val opacity: Float)

    private fun loadSvg(file: File): Bitmap? {
        val p = Xml.newPullParser()
        file.inputStream().use { input ->
            p.setInput(input, null)
            var vb: List<Float> = emptyList()
            val shapes = ArrayList<Triple<Path, State, Boolean>>() // path, style, evenOdd (already in svg units)
            val stack = ArrayList<State>()
            stack += State(floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f), "#000000", null, 1f, 1f)
            var skip = 0
            var svgW: Float? = null; var svgH: Float? = null
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.END_TAG) {
                    if (skip > 0) skip-- else if (stack.size > 1) stack.removeAt(stack.size - 1)
                    continue
                }
                if (p.eventType != XmlPullParser.START_TAG) continue
                val name = p.name
                if (skip > 0 || name in SKIPPED) { skip++; continue }
                val a = HashMap<String, String>()
                for (i in 0 until p.attributeCount) a[p.getAttributeName(i)] = p.getAttributeValue(i)
                a.putAll(SvgStyle.parseStyle(a["style"]))
                val parent = stack.last()
                if (name == "svg") {
                    vb = SvgStyle.numbers(a["viewBox"]).takeIf { it.size == 4 } ?: emptyList()
                    svgW = SvgStyle.parseLength(a["width"]); svgH = SvgStyle.parseLength(a["height"])
                }
                val t = SvgStyle.parseTransform(a["transform"]) ?: floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
                val st = State(
                    SvgStyle.multiply(parent.m, t), a["fill"] ?: parent.fill, a["stroke"] ?: parent.stroke,
                    SvgStyle.parseLength(a["stroke-width"]) ?: parent.strokeW,
                    parent.opacity * (a["opacity"]?.toFloatOrNull() ?: 1f) * (a["fill-opacity"]?.toFloatOrNull() ?: 1f),
                )
                stack += st
                val path = shape(name, a) ?: continue
                val eo = a["fill-rule"] == "evenodd"
                shapes += Triple(path, st, eo)
            }
            val box = if (vb.size == 4) vb else listOf(0f, 0f, svgW ?: return null, svgH ?: return null)
            val size = BedTexture.rasterSize(box[2], box[3])
            val bmp = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val k = size[0] / box[2]
            canvas.scale(k, size[1] / box[3])
            canvas.translate(-box[0], -box[1])
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for ((path, st, eo) in shapes) {
                val mx = Matrix().apply { setValues(floatArrayOf(st.m[0], st.m[2], st.m[4], st.m[1], st.m[3], st.m[5], 0f, 0f, 1f)) }
                val out = Path(path).apply { transform(mx); fillType = if (eo) Path.FillType.EVEN_ODD else Path.FillType.WINDING }
                SvgStyle.parseColor(st.fill)?.let {
                    paint.style = Paint.Style.FILL; paint.color = it; paint.alpha = (255 * st.opacity).toInt().coerceIn(0, 255)
                    canvas.drawPath(out, paint)
                }
                SvgStyle.parseColor(st.stroke)?.let {
                    paint.style = Paint.Style.STROKE; paint.color = it; paint.alpha = (255 * st.opacity).toInt().coerceIn(0, 255)
                    paint.strokeWidth = st.strokeW * Math.sqrt(Math.abs((st.m[0] * st.m[3] - st.m[1] * st.m[2]).toDouble())).toFloat()
                    canvas.drawPath(out, paint)
                }
            }
            return bmp
        }
    }

    private val SKIPPED = setOf("defs", "clipPath", "linearGradient", "radialGradient", "mask", "text", "style", "metadata", "title")

    private fun shape(name: String, a: Map<String, String>): Path? {
        fun f(k: String) = SvgStyle.parseLength(a[k]) ?: 0f
        return when (name) {
            "path" -> a["d"]?.let { runCatching { PathParser.createPathFromPathData(it) }.getOrNull() }
            "rect" -> Path().apply {
                val rx = SvgStyle.parseLength(a["rx"]) ?: SvgStyle.parseLength(a["ry"]) ?: 0f
                val ry = SvgStyle.parseLength(a["ry"]) ?: rx
                addRoundRect(RectF(f("x"), f("y"), f("x") + f("width"), f("y") + f("height")), rx, ry, Path.Direction.CW)
            }
            "circle" -> Path().apply { addCircle(f("cx"), f("cy"), f("r"), Path.Direction.CW) }
            "line" -> Path().apply { moveTo(f("x1"), f("y1")); lineTo(f("x2"), f("y2")) }
            "polygon", "polyline" -> {
                val n = SvgStyle.numbers(a["points"])
                if (n.size < 4) null else Path().apply {
                    moveTo(n[0], n[1])
                    for (i in 1 until n.size / 2) lineTo(n[i * 2], n[i * 2 + 1])
                    if (name == "polygon") close()
                }
            }
            else -> null
        }
    }
}
