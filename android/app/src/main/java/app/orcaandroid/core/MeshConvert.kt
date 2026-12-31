package app.orcaandroid.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Converts mesh formats the slicer core doesn't read (glTF / GLB, PLY, OFF, 3DS, FBX, Collada) to a 3MF it does. Colors (material
 * colors, textures sampled at each triangle's center, vertex colors) are snapped to the nearest filament slot and
 * written as one part per slot with an extruder, so a colored model opens as a multi-material object.
 */
object MeshConvert {
    val EXTENSIONS = setOf("glb", "gltf", "ply", "off", "3ds", "fbx", "dae")

    /** Triangles as 9 floats each (mm, Z up) and a per-triangle 0xRRGGBB color, or -1 when the file has none. */
    class Tris(val xyz: FloatArray, val rgb: IntArray)

    const val MAX_TRIANGLES = 5_000_000L

    /** More than [MAX_TRIANGLES] triangles; [triangles] is the model's real count. */
    class TooManyTrianglesException(val triangles: Long) : Exception("Too many triangles: $triangles")

    /** The file's data unpacks to more than a reader holds in memory, whatever its triangle count. */
    class ModelDataTooLargeException : IllegalArgumentException("Model data too large")

    /** Growable primitive arrays (doubling) for the triangles read from a file, with the triangle cap. */
    internal class TriBuilder(private val limit: Long = MAX_TRIANGLES) {
        private var xyz = FloatArray(128 * 9)
        private var rgb = IntArray(128)
        private var stored = 0
        /** Triangles seen, including those past the cap that are counted but not kept. */
        var count = 0L
            private set
        /** True once the cap is reached: further triangles are only counted, so callers can skip their work. */
        val over get() = count >= limit

        fun add(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, color: Int) {
            if (++count > limit) return
            if (stored == rgb.size) { rgb = rgb.copyOf(rgb.size * 2); xyz = xyz.copyOf(xyz.size * 2) }
            val o = stored * 9
            xyz[o] = x0; xyz[o + 1] = y0; xyz[o + 2] = z0
            xyz[o + 3] = x1; xyz[o + 4] = y1; xyz[o + 5] = z1
            xyz[o + 6] = x2; xyz[o + 7] = y2; xyz[o + 8] = z2
            rgb[stored++] = color
        }

        /** Counts a triangle without keeping it (only valid once [over]). */
        fun skip() { count++ }

        fun finish(): Tris {
            if (count > limit) throw TooManyTrianglesException(count)
            return Tris(xyz.copyOf(stored * 9), rgb.copyOf(stored))
        }
    }

    /** A growable IntArray (doubling). */
    private class IntBuf {
        var a = IntArray(256)
        var size = 0
        fun add(v: Int) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v }
    }

    /**
     * The converted 3MF in a folder next to [file], or null when it can't be read (compressed glTF, a broken file).
     * Throws [TooManyTrianglesException] past the triangle cap, [ModelDataTooLargeException] past a reader's memory cap; an OutOfMemoryError is not swallowed either.
     */
    fun convert(file: File, slotColors: List<Int?>): File? {
        val tris = try {
            when (file.extension.lowercase()) {
                "glb", "gltf" -> Gltf(file).read()
                "ply" -> readPly(file)
                "off" -> readOff(file)
                "3ds" -> Max3dsReader.read(file).let { Tris(it.first, it.second) }
                "fbx" -> FbxReader.read(file).let { Tris(it.first, it.second) }
                "dae" -> ColladaReader.read(file).let { Tris(it.first, it.second) }
                else -> null
            }
        } catch (e: ModelDataTooLargeException) {
            throw e
        } catch (e: TooManyTrianglesException) {
            throw e
        } catch (e: Exception) {
            null
        }?.takeIf { it.rgb.isNotEmpty() } ?: return null
        return try {
            // A folder per format: a.glb, a.ply and the user's own a.3mf are often opened together.
            val dir = File(file.parentFile, "converted-" + file.extension.lowercase()).apply { mkdirs() }
            write3mf(File(dir, file.nameWithoutExtension + ".3mf"), file.nameWithoutExtension, tris, slotColors)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Files picked together, each .gltf with the ones it names (its .bin, its pictures) in a new folder of its own, laid out as it asks
     * for them: picked files arrive without their folders, and a .bin left there by another model must not be taken. One entry per
     * file, null for a part. Beside a .gltf, a file the app can't open ([openable]) is no model either.
     */
    fun gatherGltf(files: List<File>, openable: (String) -> Boolean): List<File?> {
        val models = files.filter { it.extension.equals("gltf", true) }.toSet()
        if (models.isEmpty()) return files
        val parts = HashSet<File>()
        val own = models.associateWith { model ->
            val folder = File(model.parentFile, model.name + "_files").apply { deleteRecursively(); mkdirs() }
            val copy = model.copyTo(File(folder, model.name))
            for (uri in runCatching { Gltf(copy).fileUris() }.getOrDefault(emptyList())) {
                val to = runCatching { resolveSibling(copy, uri) }.getOrNull() ?: continue
                val from = files.firstOrNull { it !in models && it.name == to.name } ?: continue
                parts += from
                if (to.exists()) continue
                to.parentFile?.mkdirs()
                from.copyTo(to)
            }
            copy
        }
        return files.map { f -> own[f] ?: f.takeIf { it !in parts && openable(it.name) } }
    }

    /**
     * A glTF `uri` as a file in the model's folder. Refuses absolute paths, URI schemes (other than the `data:` the
     * callers handle first) and anything that resolves outside the model's parent folder.
     */
    internal fun resolveSibling(model: File, uri: String): File {
        val decoded = java.net.URLDecoder.decode(uri.replace("+", "%2B"), "UTF-8") // made for forms, where + is a space
        require(!decoded.startsWith("/") && !decoded.startsWith("\\") && !Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(decoded)) { "Bad glTF uri" }
        val root = (model.absoluteFile.parentFile ?: error("no parent")).canonicalFile
        val out = File(root, decoded).canonicalFile
        require(out.path.startsWith(root.path + File.separator)) { "glTF uri outside the model folder" }
        return out
    }

    /** Whether a 4x4 transform (row or column major) mirrors, which turns faces inside out unless two corners are swapped. */
    internal fun mirrors(m: DoubleArray): Boolean =
        m[0] * (m[5] * m[10] - m[6] * m[9]) - m[1] * (m[4] * m[10] - m[6] * m[8]) + m[2] * (m[4] * m[9] - m[5] * m[8]) < 0

    internal fun mirrors(m: FloatArray): Boolean = mirrors(DoubleArray(m.size) { m[it].toDouble() })

    fun parseColor(c: String?): Int? = c?.trim()?.removePrefix("#")?.takeIf { it.length >= 6 }?.take(6)?.toIntOrNull(16)

    // ---- 3MF writer

    private fun slotOf(rgb: Int, slots: List<Int?>): Int {
        if (rgb < 0) return 1
        var best = 1
        var bestD = Long.MAX_VALUE
        slots.forEachIndexed { i, c ->
            if (c == null) return@forEachIndexed
            val dr = ((rgb shr 16) and 255) - ((c shr 16) and 255)
            val dg = ((rgb shr 8) and 255) - ((c shr 8) and 255)
            val db = (rgb and 255) - (c and 255)
            val d = (dr * dr * 2 + dg * dg * 4 + db * db * 3).toLong() // weighted: the eye is most sensitive to green
            if (d < bestD) { bestD = d; best = i + 1 }
        }
        return best
    }

    private fun write3mf(out: File, name: String, t: Tris, slots: List<Int?>): File? {
        val n = t.rgb.size
        val colored = slots.count { it != null } > 1 && t.rgb.any { it >= 0 }
        val slotFor = IntArray(n) { if (colored) slotOf(t.rgb[it], slots) else 1 }
        // Triangles by slot, in file order within a slot (a stable counting sort, no boxed list).
        val maxSlot = slotFor.maxOrNull() ?: 1
        val start = IntArray(maxSlot + 2)
        for (s in slotFor) start[s + 1]++
        for (s in 1..maxSlot + 1) start[s] += start[s - 1]
        val order = IntArray(n)
        for (i in 0 until n) order[start[slotFor[i]]++] = i
        val vertIndex = HashMap<Pair<Int, Triple<Int, Int, Int>>, Int>() // (slot, position) -> index within that slot's mesh
        val verts = LinkedHashMap<Int, StringBuilder>()
        val faces = LinkedHashMap<Int, StringBuilder>()
        val vcount = HashMap<Int, Int>()
        for (tri in order) {
            if ((0 until 9).any { !t.xyz[tri * 9 + it].isFinite() }) continue
            val slot = slotFor[tri]
            val vb = verts.getOrPut(slot) { StringBuilder() }
            val ids = IntArray(3)
            for (k in 0 until 3) {
                // + 0f turns -0 into 0, which would be another vertex and leave an open edge.
                val x = t.xyz[tri * 9 + k * 3] + 0f; val y = t.xyz[tri * 9 + k * 3 + 1] + 0f; val z = t.xyz[tri * 9 + k * 3 + 2] + 0f
                val key = Pair(slot, Triple(x.toBits(), y.toBits(), z.toBits()))
                ids[k] = vertIndex.getOrPut(key) { vb.append("<vertex x=\"$x\" y=\"$y\" z=\"$z\"/>"); vcount.merge(slot, 1, Int::plus)!! - 1 }
            }
            if (ids[0] == ids[1] || ids[1] == ids[2] || ids[0] == ids[2]) continue
            faces.getOrPut(slot) { StringBuilder() }.append("<triangle v1=\"${ids[0]}\" v2=\"${ids[1]}\" v3=\"${ids[2]}\"/>")
        }
        if (faces.isEmpty()) return null
        val safe = name.replace(Regex("[^A-Za-z0-9 _.-]"), "_")
        // One mesh object per filament slot (ids 1..n) and an assembly object whose components are the parts. Native
        // (bbs_3mf.cpp) only builds volumes and extruders this way, and only for 3MFs tagged as made by Orca (m_is_bbl_3mf).
        val used = faces.keys.toList()
        val asm = used.size + 1
        val res = StringBuilder()
        used.forEachIndexed { i, slot -> res.append("<object id=\"${i + 1}\" type=\"model\"><mesh><vertices>${verts[slot]}</vertices><triangles>${faces[slot]}</triangles></mesh></object>") }
        res.append("<object id=\"$asm\" type=\"model\"><components>")
        used.indices.forEach { res.append("<component objectid=\"${it + 1}\"/>") }
        res.append("</components></object>")
        val model = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><model unit=\"millimeter\" xml:lang=\"en-US\" xmlns=\"http://schemas.microsoft.com/3dmanufacturing/core/2015/02\">" +
            "<metadata name=\"Application\">OrcaSlicer-2.3.2</metadata>" +
            "<resources>$res</resources><build><item objectid=\"$asm\"/></build></model>"
        val cfg = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><config><object id=\"$asm\"><metadata key=\"name\" value=\"$safe\"/>")
        // The loader drops a lone part's extruder and uses the object's (bbs_3mf.cpp).
        used.singleOrNull()?.let { cfg.append("<metadata key=\"extruder\" value=\"$it\"/>") }
        used.forEachIndexed { i, slot ->
            cfg.append("<part id=\"${i + 1}\" subtype=\"normal_part\"><metadata key=\"name\" value=\"$safe $slot\"/>")
            cfg.append("<metadata key=\"extruder\" value=\"$slot\"/></part>")
        }
        cfg.append("</object></config>")
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            fun put(path: String, text: String) { z.putNextEntry(ZipEntry(path)); z.write(text.toByteArray()); z.closeEntry() }
            put("[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"model\" ContentType=\"application/vnd.ms-package.3dmanufacturing-3dmodel+xml\"/></Types>")
            put("_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Target=\"/3D/3dmodel.model\" Id=\"rel0\" Type=\"http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel\"/></Relationships>")
            put("3D/3dmodel.model", model)
            put("Metadata/model_settings.config", cfg.toString())
        }
        return out
    }

    /** Subsampling that keeps a texture (only sampled for triangle colours) within 2048 pixels a side. */
    internal fun textureSampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > 2048) sample *= 2
        return sample
    }

    // ---- OFF / PLY

    private fun readOff(file: File): Tris {
        val space = Regex("\\s+")
        val lines = file.readText().lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.map { it.split(space) }.toList()
        var head = lines[0]
        var at = 1
        if (head[0].endsWith("OFF")) { head = head.drop(1); if (head.isEmpty()) head = lines[at++] }
        // One vertex or face per line, as nearly every file has it: extra values on a line (normals, colors) are then no trouble.
        if (head.size in 2..3) {
            val nv = head[0].toInt(); val nf = head[1].toInt()
            // A vertex or face wrapped over several lines leaves a line too short: the token reader below takes those files.
            val perLine = nv >= 0 && nf >= 0 && nv.toLong() + nf <= lines.size - at &&
                (at until at + nv).all { lines[it].size >= 3 } &&
                (at + nv until at + nv + nf).all { i -> lines[i][0].toIntOrNull().let { it != null && it < lines[i].size } }
            if (perLine) {
                val v = FloatArray(nv * 3) { lines[at + it / 3][it % 3].toFloat() }
                val out = TriBuilder()
                val splitter = PolygonSplitter()
                for (i in 0 until nf) {
                    val l = lines[at + nv + i]
                    val k = l[0].toInt()
                    require(k >= 0) { "OFF face" }
                    polygon(v, IntArray(k) { l[it + 1].toInt() }, splitter, out, offColor(l.drop(k + 1)))
                }
                return out.finish()
            }
        }
        val tokens = lines.flatten()
        var p = 0
        if (tokens[p].endsWith("OFF")) p++
        val nv = tokens[p++].toInt(); val nf = tokens[p++].toInt(); p++
        // Every count in the file is checked against the file's size before anything is allocated for it.
        require(nv >= 0 && nv <= tokens.size / 3 && nf >= 0 && nf <= tokens.size) { "OFF counts" }
        val v = FloatArray(nv * 3) { tokens[p++].toFloat() }
        val out = TriBuilder()
        val splitter = PolygonSplitter()
        repeat(nf) {
            val k = tokens[p++].toInt()
            require(k >= 0 && k <= tokens.size - p) { "OFF face" }
            val idx = IntArray(k) { tokens[p++].toInt() }
            polygon(v, idx, splitter, out, -1)
        }
        return out.finish()
    }

    /** A face's optional color: 3 or 4 (alpha) values, whole ones 0..255 or decimals 0..1. A color map index is ignored. */
    private fun offColor(rest: List<String>): Int {
        if (rest.size !in 3..4) return -1
        val scale = if (rest.any { '.' in it }) 255f else 1f
        val c = rest.take(3).map { ((it.toFloatOrNull() ?: return -1) * scale).toInt().coerceIn(0, 255) }
        return (c[0] shl 16) or (c[1] shl 8) or c[2]
    }

    private fun polygon(v: FloatArray, idx: IntArray, splitter: PolygonSplitter, out: TriBuilder, color: Int, vcol: IntArray? = null) {
        // Before anything is multiplied: 1431655766 * 3 wraps to 2.
        require(idx.size < 3 || idx.all { it in 0 until v.size / 3 }) { "face index" }
        val split = if (out.over) null else splitter.split(idx, v)
        for (i in 1 until idx.size - 1) {
            val p = idx[if (split != null) split[i * 3 - 3] else 0]
            val q = idx[if (split != null) split[i * 3 - 2] else i]
            val r = idx[if (split != null) split[i * 3 - 1] else i + 1]
            val a = p * 3; val b = q * 3; val c = r * 3
            out.add(v[a], v[a + 1], v[a + 2], v[b], v[b + 1], v[b + 2], v[c], v[c + 1], v[c + 2],
                if (vcol != null) avg(vcol[p], vcol[q], vcol[r]) else color)
        }
    }

    private fun avg(a: Int, b: Int, c: Int): Int {
        if (a < 0 || b < 0 || c < 0) return -1
        fun ch(s: Int) = (((a shr s) and 255) + ((b shr s) and 255) + ((c shr s) and 255)) / 3
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun indexOf(bytes: ByteArray, needle: ByteArray): Int {
        var i = 0
        while (i <= bytes.size - needle.size) {
            var k = 0
            while (k < needle.size && bytes[i + k] == needle[k]) k++
            if (k == needle.size) return i
            i++
        }
        return -1
    }

    /** How C and C++ print a number that is none, on Linux and on Windows. */
    private val PRINTED_NAN = Regex("^[+-]?(nan|inf|1\\.#)", RegexOption.IGNORE_CASE)

    private fun isSpace(b: Byte) = b == ' '.code.toByte() || (b >= 9 && b <= 13)

    private fun readPly(file: File): Tris {
        val bytes = file.readBytes()
        val end = indexOf(bytes, "end_header".toByteArray(Charsets.ISO_8859_1))
        require(end > 0)
        // The header's last line ends with LF, CR LF or, in files from old Macs, CR.
        var body = end + "end_header".length
        body += if (bytes[body] == '\r'.code.toByte() && bytes.getOrNull(body + 1) == '\n'.code.toByte()) 2 else 1
        val header = String(bytes, 0, end, Charsets.ISO_8859_1).lines().map { it.trim().split(Regex("\\s+")) }
        val format = header.first { it[0] == "format" }[1]
        class Elem(val name: String, val count: Int, val props: MutableList<List<String>> = mutableListOf())
        val elems = mutableListOf<Elem>()
        for (h in header) when (h[0]) { "element" -> elems += Elem(h[1], h[2].toInt()); "property" -> elems.last().props += h }
        val ascii = format == "ascii"
        require(ascii || format == "binary_little_endian" || format == "binary_big_endian") { "PLY format" }
        val buf = ByteBuffer.wrap(bytes).order(if (format == "binary_big_endian") ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN).also { it.position(body) }
        var wp = body // ASCII body: tokens are read in place instead of splitting the whole text into strings
        fun word(): String {
            while (wp < bytes.size && isSpace(bytes[wp])) wp++
            require(wp < bytes.size) { "PLY ended early" }
            val s = wp
            while (wp < bytes.size && !isSpace(bytes[wp])) wp++
            return String(bytes, s, wp - s, Charsets.ISO_8859_1)
        }
        fun size(t: String) = when (t) { "char", "uchar", "int8", "uint8" -> 1; "short", "ushort", "int16", "uint16" -> 2; "double", "float64" -> 8; else -> 4 }
        fun read(t: String): Double {
            if (ascii) return word().let { it.toDoubleOrNull() ?: if (PRINTED_NAN.containsMatchIn(it)) Double.NaN else error("PLY number") }
            return when (t) {
                "char", "int8" -> buf.get().toDouble(); "uchar", "uint8" -> (buf.get().toInt() and 255).toDouble()
                "short", "int16" -> buf.short.toDouble(); "ushort", "uint16" -> (buf.short.toInt() and 0xffff).toDouble()
                "int", "int32" -> buf.int.toDouble(); "uint", "uint32" -> (buf.int.toLong() and 0xffffffffL).toDouble()
                "double", "float64" -> buf.double; else -> buf.float.toDouble()
            }
        }
        var v = FloatArray(0); var vcol: IntArray? = null
        val faceColor = IntBuf() // per triangle
        // Decimal colors run 0..1, whole ones 0..255.
        fun channel(t: String, x: Double) = (if (t.startsWith("float") || t.startsWith("double")) x * 255 else x).toInt().coerceIn(0, 255)
        var values = 0L // each takes a byte or more
        val out = TriBuilder()
        val splitter = PolygonSplitter()
        for (e in elems) {
            values += e.count.toLong() * maxOf(1, e.props.size)
            require(e.count >= 0 && values <= bytes.size) { "PLY element count" }
            if (e.name == "vertex") {
                v = FloatArray(e.count * 3)
                val hasColor = e.props.any { it.last() == "red" }
                if (hasColor) vcol = IntArray(e.count) { -1 }
                for (i in 0 until e.count) {
                    var r = 0; var g = 0; var b = 0
                    for (p in e.props) {
                        if (p[1] == "list") { repeat(read(p[2]).toInt()) { read(p[3]) }; continue }
                        val x = read(p[1])
                        when (p.last()) {
                            "x" -> v[i * 3] = x.toFloat(); "y" -> v[i * 3 + 1] = x.toFloat(); "z" -> v[i * 3 + 2] = x.toFloat()
                            "red" -> r = channel(p[1], x); "green" -> g = channel(p[1], x); "blue" -> b = channel(p[1], x)
                        }
                    }
                    vcol?.set(i, (r shl 16) or (g shl 8) or b)
                }
            } else if (e.name == "face") {
                val hasColor = e.props.any { it.last() == "red" }
                for (i in 0 until e.count) {
                    var idx = IntArray(0)
                    var r = 0; var g = 0; var b = 0
                    for (p in e.props) {
                        if (p[1] == "list") {
                            val k = read(p[2]).toInt()
                            require(k >= 0 && k <= bytes.size) { "PLY list" }
                            val list = IntArray(k) { read(p[3]).toInt() }
                            if (p.last() == "vertex_indices" || p.last() == "vertex_index") idx = list
                        } else {
                            val x = read(p[1])
                            when (p.last()) { "red" -> r = channel(p[1], x); "green" -> g = channel(p[1], x); "blue" -> b = channel(p[1], x) }
                        }
                    }
                    if (idx.size < 3) continue
                    if (hasColor && !out.over) repeat(idx.size - 2) { faceColor.add((r shl 16) or (g shl 8) or b) }
                    polygon(v, idx, splitter, out, -1, vcol)
                }
            } else {
                for (i in 0 until e.count) for (p in e.props) if (p[1] == "list") { val k = read(p[2]).toInt(); require(k <= bytes.size) { "PLY list" }; repeat(k) { read(p[3]) } } else read(p[1])
            }
        }
        val tris = out.finish()
        // With both, one color for all faces is a program's default: the corners say more then.
        val painted = faceColor.size == tris.rgb.size && (vcol == null || (1 until faceColor.size).any { faceColor.a[it] != faceColor.a[0] })
        return if (painted) Tris(tris.xyz, faceColor.a.copyOf(faceColor.size)) else tris
    }

    // ---- glTF / GLB

    private class Gltf(val file: File) {
        lateinit var json: JSONObject
        var glbBin: ByteArray? = null
        val buffers = HashMap<Int, ByteArray>()
        val images = HashMap<Int, Bitmap?>()

        fun read(): Tris {
            val raw = file.readBytes()
            if (raw.size > 12 && raw[0] == 'g'.code.toByte() && raw[1] == 'l'.code.toByte()) {
                val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                var p = 12
                var text: String? = null
                while (p + 8 <= raw.size) {
                    val len = b.getInt(p); val type = b.getInt(p + 4)
                    if (len < 0 || len > raw.size - p - 8) {
                        // Stray bytes after the chunks some exporters leave. A needed chunk that is cut off stays
                        // missing and fails below (no JSON) or in buffer() (no BIN).
                        require(text != null) { "GLB chunk length" }
                        break
                    }
                    if (type == 0x4E4F534A) text = String(raw, p + 8, len) else if (type == 0x004E4942 && glbBin == null) glbBin = raw.copyOfRange(p + 8, p + 8 + len)
                    p += 8 + len
                }
                json = parseJson(text ?: error("no JSON chunk"))
            } else json = parseJson(String(raw))
            val used = (json.optJSONArray("extensionsRequired") ?: JSONArray()).let { a -> (0 until a.length()).map { a.getString(it) } }
            require(used.none { it.contains("draco") || (it.contains("meshopt") && it != MESHOPT) }) { "compressed glTF" }
            val out = TriBuilder()
            val nodes = json.optJSONArray("nodes") ?: JSONArray()
            val scenes = json.optJSONArray("scenes")
            val roots = scenes?.optJSONObject(json.optInt("scene", 0))?.optJSONArray("nodes")?.let { a -> (0 until a.length()).map { a.getInt(it) } }
                ?: rootNodes(nodes)
            // The spec makes the nodes a tree: a second visit is a cycle, or sharing that multiplies without bound.
            val visited = HashSet<Int>()
            fun walk(i: Int, parent: FloatArray, depth: Int) {
                require(depth <= MAX_NODE_DEPTH) { "node tree too deep" }
                if (!visited.add(i)) return
                val node = nodes.getJSONObject(i)
                val m = mul(parent, local(node))
                if (node.has("mesh")) mesh(json.getJSONArray("meshes").getJSONObject(node.getInt("mesh")), m, out)
                node.optJSONArray("children")?.let { c -> for (k in 0 until c.length()) walk(c.getInt(k), m, depth + 1) }
            }
            roots.forEach { walk(it, IDENTITY, 0) }
            if (nodes.length() == 0) json.optJSONArray("meshes")?.let { ms -> for (i in 0 until ms.length()) mesh(ms.getJSONObject(i), IDENTITY, out) }
            // glTF is Y up in meters: Y up -> Z up, and a model under 1 unit tall is taken as meters (-> mm).
            val tris = out.finish()
            val a = tris.xyz
            var i = 0
            while (i < a.size) { val y = a[i + 1]; val z = a[i + 2]; a[i + 1] = -z; a[i + 2] = y; i += 3 }
            // Per axis: a small model far from the origin is still small. A broken (NaN, infinite) corner says nothing about the size.
            val size = (0..2).maxOf { axis ->
                var min = Float.MAX_VALUE; var max = -Float.MAX_VALUE
                for (k in axis until a.size step 3) if (a[k].isFinite()) { min = minOf(min, a[k]); max = maxOf(max, a[k]) }
                max - min
            }
            val scale = if (a.isNotEmpty() && size < 1f) 1000f else 1f
            if (scale != 1f) for (k in a.indices) a[k] *= scale
            return tris
        }

        /** The other files this one names: buffers and pictures. */
        fun fileUris(): List<String> {
            json = parseJson(file.readText())
            return listOf("buffers", "images").mapNotNull { json.optJSONArray(it) }
                .flatMap { a -> (0 until a.length()).map { a.optJSONObject(it)?.optString("uri").orEmpty() } }
                .filter { it.isNotEmpty() && !it.startsWith("data:") }
        }

        /** Without a scene, start at the nodes that are nobody's child. */
        fun rootNodes(nodes: JSONArray): List<Int> {
            val children = HashSet<Int>()
            for (i in 0 until nodes.length()) nodes.getJSONObject(i).optJSONArray("children")?.let { c -> for (k in 0 until c.length()) children.add(c.getInt(k)) }
            return (0 until nodes.length()).filter { it !in children }
        }

        /** org.json parses recursively, so nesting is bounded before it sees the text. */
        fun parseJson(text: String): JSONObject {
            var depth = 0
            var i = 0
            while (i < text.length) {
                when (val c = text[i]) {
                    '{', '[' -> require(++depth <= MAX_JSON_DEPTH) { "JSON nested too deeply" }
                    '}', ']' -> depth--
                    '"', '\'' -> { i++; while (i < text.length && text[i] != c) i += if (text[i] == '\\') 2 else 1 }
                    // Comments, which Android's org.json accepts and which may hold stray quotes.
                    '/' -> if (text.startsWith("/*", i)) i = text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 1 }
                        else if (text.startsWith("//", i)) i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    '#' -> i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                }
                i++
            }
            return JSONObject(text)
        }

        fun local(node: JSONObject): FloatArray {
            node.optJSONArray("matrix")?.let { a -> return FloatArray(16) { a.getDouble(it).toFloat() } }
            val t = node.optJSONArray("translation")?.let { a -> floatArrayOf(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat()) } ?: floatArrayOf(0f, 0f, 0f)
            val q = node.optJSONArray("rotation")?.let { a -> FloatArray(4) { a.getDouble(it).toFloat() } } ?: floatArrayOf(0f, 0f, 0f, 1f)
            val s = node.optJSONArray("scale")?.let { a -> floatArrayOf(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat()) } ?: floatArrayOf(1f, 1f, 1f)
            val (x, y, z, w) = q.toList()
            // Column-major, M = T * R * S.
            return floatArrayOf(
                (1 - 2 * (y * y + z * z)) * s[0], (2 * (x * y + z * w)) * s[0], (2 * (x * z - y * w)) * s[0], 0f,
                (2 * (x * y - z * w)) * s[1], (1 - 2 * (x * x + z * z)) * s[1], (2 * (y * z + x * w)) * s[1], 0f,
                (2 * (x * z + y * w)) * s[2], (2 * (y * z - x * w)) * s[2], (1 - 2 * (x * x + y * y)) * s[2], 0f,
                t[0], t[1], t[2], 1f)
        }

        fun mul(a: FloatArray, b: FloatArray): FloatArray {
            val r = FloatArray(16)
            for (c in 0 until 4) for (row in 0 until 4) { var s = 0f; for (k in 0 until 4) s += a[k * 4 + row] * b[c * 4 + k]; r[c * 4 + row] = s }
            return r
        }

        fun buffer(i: Int): ByteArray = buffers.getOrPut(i) {
            val b = json.getJSONArray("buffers").getJSONObject(i)
            val uri = b.optString("uri")
            when {
                uri.isEmpty() -> glbBin ?: error("no buffer")
                uri.startsWith("data:") -> Base64.decode(uri.substringAfter(','), Base64.DEFAULT)
                else -> resolveSibling(file, uri).readBytes()
            }
        }

        fun viewBytes(view: Int): Triple<ByteArray, Int, Int> {
            val v = json.getJSONArray("bufferViews").getJSONObject(view)
            val packed = v.optJSONObject("extensions")?.optJSONObject(MESHOPT)
                ?: return Triple(buffer(v.getInt("buffer")), v.optInt("byteOffset", 0), v.optInt("byteStride", 0))
            return Triple(decoded.getOrPut(view) { unpack(packed) }, 0, v.optInt("byteStride", 0))
        }

        val decoded = HashMap<Int, ByteArray>()

        var unpacked = 0L

        /** An EXT_meshopt_compression buffer view, decompressed (the view's own buffer is only a fallback). */
        fun unpack(e: JSONObject): ByteArray {
            val count = e.getInt("count"); val stride = e.getInt("byteStride")
            require(count >= 0 && stride in 1..256 && count.toLong() * stride <= 256L * 1024 * 1024) { "meshopt view size" }
            unpacked += count.toLong() * stride
            require(unpacked <= 256L * 1024 * 1024) { "meshopt data too large" }
            val from = e.optInt("byteOffset", 0)
            val src = buffer(e.getInt("buffer"))
            val len = e.getInt("byteLength")
            require(from >= 0 && len >= 0 && from.toLong() + len <= src.size) { "meshopt view range" }
            val data = src.copyOfRange(from, from + len)
            val mode = e.getString("mode"); val filter = e.optString("filter", "NONE")
            if (mode == "ATTRIBUTES") {
                val out = MeshoptDecoder.decodeVertexBuffer(data, count, stride)
                when (filter) {
                    "NONE" -> {}
                    "OCTAHEDRAL" -> MeshoptDecoder.filterOctahedral(out, count, stride)
                    "QUATERNION" -> MeshoptDecoder.filterQuaternion(out, count, stride)
                    "EXPONENTIAL" -> MeshoptDecoder.filterExponential(out)
                    else -> error("meshopt filter $filter")
                }
                return out
            }
            require(filter == "NONE") { "meshopt filter on indices" }
            val idx = when (mode) {
                "TRIANGLES" -> MeshoptDecoder.decodeIndexBuffer(data, count, stride)
                "INDICES" -> MeshoptDecoder.decodeIndexSequence(data, count, stride)
                else -> error("meshopt mode $mode")
            }
            val out = ByteBuffer.allocate(count * stride).order(ByteOrder.LITTLE_ENDIAN)
            for (i in idx) if (stride == 2) out.putShort(i.toShort()) else out.putInt(i)
            return out.array()
        }

        private var spent = 0L

        /** Counts what is read: every node reads its mesh again, so a small file could ask for hours of it. */
        fun spend(n: Long) {
            spent += n
            if (spent > MAX_NUMBERS_READ) throw ModelDataTooLargeException()
        }

        /** An accessor as floats (count x components); integer types are read as their value. */
        fun accessor(i: Int): Pair<FloatArray, Int> {
            val a = json.getJSONArray("accessors").getJSONObject(i)
            require(!a.has("sparse")) { "sparse accessor" }
            val comps = when (a.getString("type")) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; else -> error("accessor type") }
            val count = a.getInt("count"); val ct = a.getInt("componentType"); val norm = a.optBoolean("normalized")
            require(count >= 0) { "accessor count" }
            if (!a.has("bufferView")) {
                require(count <= MAX_ZERO_ACCESSOR) { "accessor count" }
                spend(count.toLong() * comps)
                return FloatArray(count * comps) to comps
            }
            val (data, off, stride0) = viewBytes(a.getInt("bufferView"))
            val csize = when (ct) { 5120, 5121 -> 1; 5122, 5123 -> 2; else -> 4 }
            val stride = if (stride0 > 0) stride0 else csize * comps
            val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val base = off + a.optInt("byteOffset", 0)
            require(count == 0 || (base >= 0 && base + (count - 1L) * stride + comps * csize <= data.size)) { "accessor outside its buffer" }
            spend(count.toLong() * comps)
            val out = FloatArray(count * comps)
            for (e in 0 until count) for (c in 0 until comps) {
                val p = base + e * stride + c * csize
                out[e * comps + c] = when (ct) {
                    5126 -> bb.getFloat(p)
                    5121 -> (bb.get(p).toInt() and 255).let { if (norm) it / 255f else it.toFloat() }
                    5123 -> (bb.getShort(p).toInt() and 0xffff).let { if (norm) it / 65535f else it.toFloat() }
                    5125 -> (bb.getInt(p).toLong() and 0xffffffffL).toFloat()
                    // KHR_mesh_quantization: signed normalized is max(c / 127, -1) or max(c / 32767, -1).
                    5120 -> bb.get(p).toFloat().let { if (norm) maxOf(it / 127f, -1f) else it }
                    5122 -> bb.getShort(p).toFloat().let { if (norm) maxOf(it / 32767f, -1f) else it }
                    else -> error("component type")
                }
            }
            return out to comps
        }

        fun image(i: Int): Bitmap? = images.getOrPut(i) {
            val im = json.getJSONArray("images").getJSONObject(i)
            val bytes = when {
                im.has("bufferView") -> viewBytes(im.getInt("bufferView")).let { (d, o, _) ->
                    val v = json.getJSONArray("bufferViews").getJSONObject(im.getInt("bufferView")); d.copyOfRange(o, o + v.getInt("byteLength")) }
                im.optString("uri").startsWith("data:") -> Base64.decode(im.getString("uri").substringAfter(','), Base64.DEFAULT)
                // Opened without its pictures, a model is still a model.
                im.has("uri") -> try { resolveSibling(file, im.getString("uri")).readBytes() } catch (e: java.io.IOException) { return@getOrPut null }
                else -> return@getOrPut null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = textureSampleSize(bounds.outWidth, bounds.outHeight) })
        }

        fun mesh(mesh: JSONObject, m: FloatArray, out: TriBuilder) {
            val prims = mesh.getJSONArray("primitives")
            for (pi in 0 until prims.length()) {
                spend(100)
                val p = prims.getJSONObject(pi)
                val mode = p.optInt("mode", 4)
                if (mode !in 4..6) continue
                val attrs = p.getJSONObject("attributes")
                val (pos, _) = accessor(attrs.getInt("POSITION"))
                val nv = pos.size / 3
                val idx: IntArray = if (p.has("indices")) accessor(p.getInt("indices")).first.let { f -> IntArray(f.size) { f[it].toInt() } } else IntArray(nv) { it }
                val tri = IntBuf()
                when (mode) {
                    4 -> for (i in 0 until idx.size / 3 * 3) tri.add(idx[i])
                    5 -> for (i in 0 until idx.size - 2) { if (i % 2 == 0) { tri.add(idx[i]); tri.add(idx[i + 1]); tri.add(idx[i + 2]) } else { tri.add(idx[i + 1]); tri.add(idx[i]); tri.add(idx[i + 2]) } }
                    6 -> for (i in 1 until idx.size - 1) { tri.add(idx[0]); tri.add(idx[i]); tri.add(idx[i + 1]) }
                }
                val mat = if (p.has("material")) json.getJSONArray("materials").getJSONObject(p.getInt("material")) else null
                val pbr = mat?.optJSONObject("pbrMetallicRoughness")
                val factor = pbr?.optJSONArray("baseColorFactor")?.let { a -> DoubleArray(3) { a.getDouble(it) } } ?: doubleArrayOf(1.0, 1.0, 1.0)
                val texInfo = pbr?.optJSONObject("baseColorTexture")
                val bmp = texInfo?.let { t ->
                    val src = json.optJSONArray("textures")?.optJSONObject(t.getInt("index"))?.optInt("source", -1) ?: -1
                    if (src >= 0) image(src) else null
                }
                // Quantized UVs (gltfpack) are scaled back by KHR_texture_transform.
                val xf = texInfo?.optJSONObject("extensions")?.optJSONObject("KHR_texture_transform")
                val set = xf?.optInt("texCoord", texInfo.optInt("texCoord", 0)) ?: texInfo?.optInt("texCoord", 0) ?: 0
                val uv = if (bmp != null) attrs.optInt("TEXCOORD_$set", -1).takeIf { it >= 0 }?.let { a ->
                    accessor(a).first.also { if (xf != null) transformUv(it, xf) }
                } else null
                val vcolor = if (attrs.has("COLOR_0")) accessor(attrs.getInt("COLOR_0")) else null
                val pv = FloatArray(9)
                val b1 = if (mirrors(m)) 2 else 1
                for (t in 0 until tri.size / 3) {
                    val vs = intArrayOf(tri.a[t * 3], tri.a[t * 3 + b1], tri.a[t * 3 + 3 - b1])
                    if (vs.any { it >= nv }) continue
                    // Past the cap triangles are only counted (the file's real size goes into the message).
                    if (out.over) { out.skip(); continue }
                    for ((k, v) in vs.withIndex()) {
                        val x = pos[v * 3]; val y = pos[v * 3 + 1]; val z = pos[v * 3 + 2]
                        pv[k * 3] = m[0] * x + m[4] * y + m[8] * z + m[12]; pv[k * 3 + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]; pv[k * 3 + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
                    }
                    var r = factor[0]; var g = factor[1]; var b = factor[2]
                    if (vcolor != null) {
                        val (c, n) = vcolor
                        r *= vs.sumOf { c[it * n].toDouble() } / 3; g *= vs.sumOf { c[it * n + 1].toDouble() } / 3; b *= vs.sumOf { c[it * n + 2].toDouble() } / 3
                    }
                    if (bmp != null && uv != null) {
                        val u = vs.sumOf { uv[it * 2].toDouble() } / 3; val w = vs.sumOf { uv[it * 2 + 1].toDouble() } / 3
                        val px = bmp.getPixel(((u - Math.floor(u)) * bmp.width).toInt().coerceIn(0, bmp.width - 1), ((w - Math.floor(w)) * bmp.height).toInt().coerceIn(0, bmp.height - 1))
                        r *= srgbToLinear(android.graphics.Color.red(px)); g *= srgbToLinear(android.graphics.Color.green(px)); b *= srgbToLinear(android.graphics.Color.blue(px))
                    }
                    // glTF factors are linear: back to sRGB, which is what the filament colors are.
                    fun enc(x: Double) = (linearToSrgb(x.coerceIn(0.0, 1.0)) * 255 + 0.5).toInt()
                    out.add(pv[0], pv[1], pv[2], pv[3], pv[4], pv[5], pv[6], pv[7], pv[8], (enc(r) shl 16) or (enc(g) shl 8) or enc(b))
                }
            }
        }

        /** KHR_texture_transform on a VEC2 array: offset + rotation * (scale * uv). */
        fun transformUv(uv: FloatArray, xf: JSONObject) {
            fun pair(key: String, i: Int, def: Double) = xf.optJSONArray(key)?.getDouble(i) ?: def
            val ox = pair("offset", 0, 0.0); val oy = pair("offset", 1, 0.0)
            val sx = pair("scale", 0, 1.0); val sy = pair("scale", 1, 1.0)
            val r = xf.optDouble("rotation", 0.0); val c = Math.cos(r); val s = Math.sin(r)
            for (i in 0 until uv.size / 2) {
                val x = uv[i * 2] * sx; val y = uv[i * 2 + 1] * sy
                uv[i * 2] = (ox + c * x + s * y).toFloat()
                uv[i * 2 + 1] = (oy - s * x + c * y).toFloat()
            }
        }

        fun srgbToLinear(c: Int): Double = (c / 255.0).let { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        fun linearToSrgb(x: Double): Double = if (x <= 0.0031308) x * 12.92 else 1.055 * Math.pow(x, 1 / 2.4) - 0.055

        companion object {
            const val MESHOPT = "EXT_meshopt_compression"
            const val MAX_NODE_DEPTH = 1000
            const val MAX_JSON_DEPTH = 256
            const val MAX_ZERO_ACCESSOR = 1_000_000
            const val MAX_NUMBERS_READ = 400_000_000L // a model at the triangle cap, colored and textured, needs 150 million
            val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        }
    }
}
