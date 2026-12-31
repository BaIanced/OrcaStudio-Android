package app.orcaandroid.core

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import kotlin.math.cos
import kotlin.math.sin

/**
 * Minimal binary FBX reader: converts a binary FBX scene's static mesh
 * geometry to the app's neutral mesh form - millimetres, Z up, right-handed,
 * one diffuse colour per triangle (0xRRGGBB, -1 = none).
 *
 * Binary FBX only: the "Kaydara FBX Binary" header is checked and ASCII
 * files throw IllegalArgumentException("ascii fbx"). Both node-record
 * layouts are read (32-bit offsets for version < 7500, 64-bit for >= 7500).
 * Node properties cover the scalar types (C B Z Y I L F D), strings/raw (S R)
 * and the typed arrays (f d l i b c, raw or zlib-compressed).
 *
 * Modelled on Assimp's FBX importer (FBXParser / FBXDocument /
 * FBXConverter, master, read 2026-11-09): object nodes carry
 * [id (L), name (S, "Name\u0000\u0001Subclass"), class tag (S)] as their
 * first three properties; Properties70 values start at property index 4;
 * connections are [type (S), source id (L), destination id (L)]; a Model's
 * local matrix is
 *   T x Roff x Rpiv x PreR x R x PostR^-1 x RpivInv x Soff x Spiv x S x SpivInv
 * with Euler angles in degrees under the model's RotationOrder (for order
 * ABC the matrix is Rc x Rb x Ra), and GeometricTranslation/Rotation/
 * Scaling from the same Model apply to its geometry alone, never to child
 * models. World = parent world x local.
 *
 * Materials: a Geometry's LayerElementMaterial (ByPolygon or AllSame,
 * IndexToDirect) indexes the Materials in the order they are connected to
 * the owning Model; the colour is the material's DiffuseColor property
 * (Diffuse as a fallback, then the default in Definitions). Unit scale is GlobalSettings UnitScaleFactor
 * (cm per file unit) x 10 to mm. Axis conversion uses GlobalSettings
 * CoordAxis/Sign as +X and UpAxis/Sign as +Z, with +Y derived as Z x X so
 * the result is always right-handed (see UNVERIFIED notes in the task log).
 *
 * Throws IllegalArgumentException on anything malformed or unsupported.
 */
object FbxReader {

    // ---------- parsed node tree ----------

    private class Node(
        val name: String,
        val props: List<Any>,
        val children: List<Node>,
    ) {
        fun child(name: String): Node? = children.firstOrNull { it.name == name }
        fun childNodes(name: String): List<Node> = children.filter { it.name == name }
    }

    /** A typed array property, still packed: only the arrays the mesh needs are ever unpacked. */
    private class Packed(val type: Char, val length: Int, val zipped: Boolean, val data: ByteArray)

    private class Cursor(val bytes: ByteArray) {
        var pos: Int = 0
        fun remaining(): Int = bytes.size - pos
        fun need(n: Int, what: String) {
            if (n < 0 || n > remaining()) fail("truncated $what")
        }
        fun u8(what: String): Int {
            need(1, what)
            return bytes[pos++].toInt() and 0xFF
        }
        fun take(n: Int, what: String): ByteArray {
            need(n, what)
            val out = bytes.copyOfRange(pos, pos + n)
            pos += n
            return out
        }
        fun u32(what: String): Long {
            need(4, what)
            var v = 0L
            for (i in 0 until 4) v = v or ((bytes[pos + i].toLong() and 0xFF) shl (8 * i))
            pos += 4
            return v
        }
        fun u64(what: String): Long {
            need(8, what)
            var v = 0L
            for (i in 0 until 8) v = v or ((bytes[pos + i].toLong() and 0xFF) shl (8 * i))
            pos += 8
            return v
        }
    }

    private fun fail(msg: String): Nothing = throw IllegalArgumentException("fbx: $msg")

    // ---------- binary node parsing ----------

    private fun parseNodes(cur: Cursor, endLimit: Int, wide: Boolean, depth: Int): List<Node> {
        if (depth > 64) fail("node nesting too deep")
        val nodes = ArrayList<Node>()
        val headerSize = if (wide) 25 else 13
        val nullSize = headerSize
        val offSize = if (wide) 8 else 4
        while (cur.pos < endLimit) {
            val remaining = endLimit - cur.pos
            // A NULL record terminates this level's node list; like Assimp's
            // tokenizer, treat a zero end-offset word as the terminator
            // (this also stops the root level before the file footer).
            if (remaining >= offSize) {
                var off = 0L
                for (i in 0 until offSize) {
                    off = off or ((cur.bytes[cur.pos + i].toLong() and 0xFF) shl (8 * i))
                }
                if (off == 0L) {
                    cur.pos += minOf(nullSize, remaining)
                    break
                }
            }
            if (remaining < nullSize) fail("ragged node area ($remaining bytes)")
            nodes.add(parseNode(cur, wide, depth))
            if (cur.pos > endLimit) fail("node overruns its parent")
        }
        return nodes
    }

    private fun parseNode(cur: Cursor, wide: Boolean, depth: Int): Node {
        val start = cur.pos
        val endOffset: Long
        val numProps: Long
        val propLen: Long
        if (wide) {
            endOffset = cur.u64("node header")
            numProps = cur.u64("node header")
            propLen = cur.u64("node header")
        } else {
            endOffset = cur.u32("node header")
            numProps = cur.u32("node header")
            propLen = cur.u32("node header")
        }
        if (endOffset <= start || endOffset > cur.bytes.size) {
            fail("node end offset $endOffset outside file")
        }
        if (numProps < 0 || numProps > 1_000_000) fail("implausible property count $numProps")
        val nameLen = cur.u8("node name")
        val name = String(cur.take(nameLen, "node name"), Charsets.UTF_8)
        val propStart = cur.pos
        val props = ArrayList<Any>()
        for (i in 0 until numProps) props.add(parseProperty(cur))
        if (cur.pos - propStart.toLong() != propLen) {
            fail("property list length mismatch in node $name")
        }
        val children = parseNodes(cur, endOffset.toInt(), wide, depth + 1)
        if (cur.pos != endOffset.toInt()) fail("node $name does not end at its end offset")
        return Node(name, props, children)
    }

    private fun parseProperty(cur: Cursor): Any {
        return when (val type = cur.u8("property type").toChar()) {
            'Y' -> {
                cur.need(2, "int16 property")
                val b = ByteBuffer.wrap(cur.take(2, "int16 property")).order(ByteOrder.LITTLE_ENDIAN)
                b.short.toInt()
            }
            'C', 'B' -> cur.u8("bool property") != 0
            'Z' -> cur.u8("int8 property").toByte().toInt()
            'I' -> {
                val b = ByteBuffer.wrap(cur.take(4, "int32 property")).order(ByteOrder.LITTLE_ENDIAN)
                b.int
            }
            'F' -> {
                val b = ByteBuffer.wrap(cur.take(4, "float property")).order(ByteOrder.LITTLE_ENDIAN)
                b.float
            }
            'D' -> {
                val b = ByteBuffer.wrap(cur.take(8, "double property")).order(ByteOrder.LITTLE_ENDIAN)
                b.double
            }
            'L' -> cur.u64("int64 property")
            'S' -> {
                val len = cur.u32("string property")
                if (len > cur.remaining()) fail("string property overruns file")
                String(cur.take(len.toInt(), "string property"), Charsets.UTF_8)
            }
            'R' -> {
                val len = cur.u32("raw property")
                if (len > cur.remaining()) fail("raw property overruns file")
                cur.take(len.toInt(), "raw property")
            }
            'f', 'd', 'i', 'l', 'b', 'c' -> parseArray(cur, type)
            else -> fail("unknown property type '$type'")
        }
    }

    private fun parseArray(cur: Cursor, type: Char): Any {
        val length = cur.u32("array header")
        val encoding = cur.u32("array header")
        val compressedLen = cur.u32("array header")
        val elemSize = when (type) {
            'f', 'i' -> 4
            'd', 'l' -> 8
            else -> 1 // 'b', 'c'
        }
        if (length > MAX_ARRAY_ELEMENTS) fail("array length $length too large")
        val rawLen = length * elemSize
        return when (encoding) {
            0L -> {
                if (compressedLen != rawLen) fail("raw array length mismatch")
                Packed(type, length.toInt(), false, cur.take(rawLen.toInt(), "array data"))
            }
            1L -> {
                if (compressedLen > cur.remaining()) fail("compressed array overruns file")
                Packed(type, length.toInt(), true, cur.take(compressedLen.toInt(), "array data"))
            }
            else -> fail("unknown array encoding $encoding")
        }
    }

    /** Unpacks the arrays of one file. What zlib may produce in total is capped: a few KB can declare gigabytes. */
    private class Unpacker {
        private var inflated = 0L

        operator fun invoke(prop: Any?): Any? {
            if (prop !is Packed) return prop
            val data = if (!prop.zipped) prop.data else {
                val size = prop.length.toLong() * when (prop.type) { 'f', 'i' -> 4; 'd', 'l' -> 8; else -> 1 }
                inflated += size
                if (inflated > MAX_INFLATED_BYTES) throw MeshConvert.ModelDataTooLargeException()
                // zlib packs at most 1032 to 1: a damaged length is refused before its array is allocated.
                if (size > prop.data.size * 1032L) fail("array length ${prop.length} does not fit its data")
                inflate(prop.data, size.toInt())
            }
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            return when (prop.type) {
                'f' -> FloatArray(prop.length) { buf.getFloat(it * 4) }
                'd' -> DoubleArray(prop.length) { buf.getDouble(it * 8) }
                'i' -> IntArray(prop.length) { buf.getInt(it * 4) }
                'l' -> LongArray(prop.length) { buf.getLong(it * 8) }
                else -> BooleanArray(prop.length) { data[it].toInt() != 0 }
            }
        }
    }

    private fun inflate(comp: ByteArray, expected: Int): ByteArray {
        val inflater = Inflater()
        inflater.setInput(comp)
        val out = ByteArray(expected)
        var done = 0
        try {
            while (done < expected) {
                val n = inflater.inflate(out, done, expected - done)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.finished()) break
                    fail("zlib stream stalls")
                }
                done += n
            }
        } catch (e: java.util.zip.DataFormatException) {
            throw IllegalArgumentException("fbx: corrupt zlib array", e)
        } finally {
            inflater.end()
        }
        if (done != expected) fail("zlib array inflated to $done of $expected bytes")
        return out
    }

    private const val MAX_ARRAY_ELEMENTS = 100_000_000L
    private const val MAX_INFLATED_BYTES = 192L * 1024 * 1024 // a welded mesh at the triangle cap needs about 120 MB, an unwelded one far more
    private const val MAX_MODEL_DEPTH = 1000

    // ---------- Properties70 ----------

    /** A Properties70 node as name -> value properties (index 4 onwards). */
    private fun properties70(node: Node?): Map<String, List<Any>> {
        val p70 = node?.child("Properties70") ?: return emptyMap()
        val out = HashMap<String, List<Any>>()
        for (p in p70.childNodes("P")) {
            if (p.props.size < 5) continue
            val name = p.props[0] as? String ?: continue
            out[name] = p.props.subList(4, p.props.size)
        }
        return out
    }

    private fun propVec3(props: Map<String, List<Any>>, name: String, default: DoubleArray): DoubleArray {
        val values = props[name] ?: return default
        if (values.size < 3) return default
        val out = DoubleArray(3)
        for (i in 0 until 3) {
            out[i] = when (val v = values[i]) {
                is Double -> v
                is Float -> v.toDouble()
                is Int -> v.toDouble()
                is Long -> v.toDouble()
                else -> return default
            }
        }
        return out
    }

    private fun propDouble(props: Map<String, List<Any>>, name: String, default: Double): Double {
        val values = props[name] ?: return default
        return when (val v = values.firstOrNull()) {
            is Double -> v
            is Float -> v.toDouble()
            is Int -> v.toDouble()
            is Long -> v.toDouble()
            else -> default
        }
    }

    private fun propInt(props: Map<String, List<Any>>, name: String, default: Int): Int {
        val values = props[name] ?: return default
        return when (val v = values.firstOrNull()) {
            is Int -> v
            is Long -> v.toInt()
            is Double -> v.toInt()
            else -> default
        }
    }

    // ---------- 4x4 matrices (row-major, column-vector, Double) ----------

    private fun identity(): DoubleArray = doubleArrayOf(
        1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)

    private fun mul(a: DoubleArray, b: DoubleArray): DoubleArray {
        val out = DoubleArray(16)
        for (r in 0 until 4) for (c in 0 until 4) {
            var s = 0.0
            for (k in 0 until 4) s += a[r * 4 + k] * b[k * 4 + c]
            out[r * 4 + c] = s
        }
        return out
    }

    private fun transposed(m: DoubleArray): DoubleArray = DoubleArray(16) { m[it % 4 * 4 + it / 4] }

    private fun translation(v: DoubleArray): DoubleArray =
        identity().also { it[3] = v[0]; it[7] = v[1]; it[11] = v[2] }

    private fun scaling(v: DoubleArray): DoubleArray =
        identity().also { it[0] = v[0]; it[5] = v[1]; it[10] = v[2] }

    private fun rotX(deg: Double): DoubleArray {
        val r = Math.toRadians(deg); val c = cos(r); val s = sin(r)
        return doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, c, -s, 0.0, 0.0, s, c, 0.0, 0.0, 0.0, 0.0, 1.0)
    }

    private fun rotY(deg: Double): DoubleArray {
        val r = Math.toRadians(deg); val c = cos(r); val s = sin(r)
        return doubleArrayOf(c, 0.0, s, 0.0, 0.0, 1.0, 0.0, 0.0, -s, 0.0, c, 0.0, 0.0, 0.0, 0.0, 1.0)
    }

    private fun rotZ(deg: Double): DoubleArray {
        val r = Math.toRadians(deg); val c = cos(r); val s = sin(r)
        return doubleArrayOf(c, -s, 0.0, 0.0, s, c, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)
    }

    /** Euler rotation like Assimp's GetRotationMatrix: for order ABC, M = Rc x Rb x Ra. */
    private fun euler(order: Int, e: DoubleArray): DoubleArray {
        val axes = when (order) {
            1 -> intArrayOf(0, 2, 1) // XZY
            2 -> intArrayOf(1, 2, 0) // YZX
            3 -> intArrayOf(1, 0, 2) // YXZ
            4 -> intArrayOf(2, 0, 1) // ZXY
            5 -> intArrayOf(2, 1, 0) // ZYX
            else -> intArrayOf(0, 1, 2) // XYZ (and SphericXYZ fallback)
        }
        fun axisMatrix(axis: Int): DoubleArray = when (axis) {
            0 -> rotX(e[0])
            1 -> rotY(e[1])
            else -> rotZ(e[2])
        }
        return mul(mul(axisMatrix(axes[2]), axisMatrix(axes[1])), axisMatrix(axes[0]))
    }

    /**
     * FBX local matrix per the Assimp chain:
     * T x Roff x Rpiv x PreR x R x PostR^-1 x RpivInv x Soff x Spiv x S x SpivInv.
     * RotationOrder, PreR and PostR count only while the model's RotationActive is set (FbxNode::SetRotationActive).
     */
    private fun localMatrix(props: Map<String, List<Any>>, rotationActive: Boolean): DoubleArray {
        val zero = doubleArrayOf(0.0, 0.0, 0.0)
        val ones = doubleArrayOf(1.0, 1.0, 1.0)
        val order = if (rotationActive) propInt(props, "RotationOrder", 0) else 0
        val t = translation(propVec3(props, "Lcl Translation", zero))
        val rOff = translation(propVec3(props, "RotationOffset", zero))
        val rPiv = propVec3(props, "RotationPivot", zero)
        val preR = if (rotationActive) euler(0, propVec3(props, "PreRotation", zero)) else identity()
        val r = euler(order, propVec3(props, "Lcl Rotation", zero))
        val postR = if (rotationActive) transposed(euler(0, propVec3(props, "PostRotation", zero))) else identity() // a rotation's inverse
        val sOff = translation(propVec3(props, "ScalingOffset", zero))
        val sPiv = propVec3(props, "ScalingPivot", zero)
        val s = scaling(propVec3(props, "Lcl Scaling", ones))
        var m = t
        m = mul(m, rOff)
        m = mul(m, translation(rPiv))
        m = mul(m, preR)
        m = mul(m, r)
        m = mul(m, postR)
        m = mul(m, translation(doubleArrayOf(-rPiv[0], -rPiv[1], -rPiv[2])))
        m = mul(m, sOff)
        m = mul(m, translation(sPiv))
        m = mul(m, s)
        m = mul(m, translation(doubleArrayOf(-sPiv[0], -sPiv[1], -sPiv[2])))
        return m
    }

    /** Geometric transform of a Model: applies to its geometry alone. */
    private fun geometricMatrix(props: Map<String, List<Any>>): DoubleArray {
        val zero = doubleArrayOf(0.0, 0.0, 0.0)
        val ones = doubleArrayOf(1.0, 1.0, 1.0)
        val gt = translation(propVec3(props, "GeometricTranslation", zero))
        val gr = euler(0, propVec3(props, "GeometricRotation", zero))
        val gs = scaling(propVec3(props, "GeometricScaling", ones))
        return mul(mul(gt, gr), gs)
    }

    // ---------- geometry / materials ----------

    private class MeshData(
        val positions: DoubleArray,
        val polygons: List<IntArray>,
        val materialForPolygon: IntArray?, // material index per polygon, or null
    )

    /** Null for a geometry without faces: a blend shape, a curve or an empty mesh. */
    private fun parseGeometry(node: Node, unpack: Unpacker): MeshData? {
        val pviNode = node.child("PolygonVertexIndex") ?: return null
        val verticesNode = node.child("Vertices") ?: fail("geometry without Vertices")
        val rawVerts = unpack(verticesNode.props.firstOrNull())
        val positions: DoubleArray = when (rawVerts) {
            is DoubleArray -> rawVerts
            is FloatArray -> DoubleArray(rawVerts.size) { rawVerts[it].toDouble() }
            else -> fail("Vertices is not a float array")
        }
        if (positions.size % 3 != 0) fail("Vertices length ${positions.size} not a multiple of 3")
        val vcount = positions.size / 3

        val pvi: IntArray = when (val raw = unpack(pviNode.props.firstOrNull())) {
            is IntArray -> raw
            is LongArray -> IntArray(raw.size) {
                val v = raw[it]
                if (v < Int.MIN_VALUE || v > Int.MAX_VALUE) fail("polygon index overflow")
                v.toInt()
            }
            else -> fail("PolygonVertexIndex is not an int array")
        }
        // Refused before the per-polygon arrays are built.
        var fanned = 0L
        var corners = 0
        var faces = 0
        for (entry in pvi) {
            corners++
            if (entry < 0) {
                fanned += maxOf(0, corners - 2)
                if (corners > 2) faces++
                corners = 0
            }
        }
        if (fanned > MeshConvert.MAX_TRIANGLES) throw MeshConvert.TooManyTrianglesException(fanned)
        // Split into polygons: a negative entry ends a polygon (index = ~entry). Blender writes a loose edge as a 2-corner
        // polygon: not kept, but counted, as materials are per polygon in the file ([places]).
        val polygons = ArrayList<IntArray>()
        val places = IntArray(faces)
        var seen = 0
        var start = 0
        for (i in pvi.indices) {
            val entry = pvi[i]
            val idx = if (entry < 0) entry.inv() else entry
            if (idx >= vcount) fail("vertex index $idx out of range (0..<$vcount)")
            if (entry >= 0) continue
            if (i - start >= 2) {
                places[polygons.size] = seen
                val first = start
                polygons.add(IntArray(i - start + 1) { k -> pvi[first + k].let { if (it < 0) it.inv() else it } })
            }
            seen++
            start = i + 1
        }
        if (start < pvi.size) fail("polygon vertex index list ends mid-polygon")
        if (polygons.isEmpty()) return null

        // LayerElementMaterial (direct child, or nested in a Layer element).
        val lem = node.child("LayerElementMaterial")
            ?: node.childNodes("Layer").firstNotNullOfOrNull { it.child("LayerElementMaterial") }
        var materialForPolygon: IntArray? = null
        if (lem != null) {
            // As in other readers, a layer that can't be used costs the colours, not the model.
            val mapping = lem.child("MappingInformationType")?.props?.firstOrNull()
            val indices = when (val raw = unpack(lem.child("Materials")?.props?.firstOrNull())) {
                is IntArray -> raw
                is LongArray -> IntArray(raw.size) { raw[it].toInt() }
                else -> IntArray(0)
            }
            materialForPolygon = when {
                mapping == "AllSame" && indices.isNotEmpty() -> IntArray(polygons.size) { indices[0] }
                mapping == "ByPolygon" && indices.size == seen -> IntArray(polygons.size) { indices[places[it]] }
                else -> null
            }
        }
        return MeshData(positions, polygons, materialForPolygon)
    }

    private fun materialColour(props: Map<String, List<Any>>): Int? {
        val rgb = if (props.containsKey("DiffuseColor")) {
            propVec3(props, "DiffuseColor", doubleArrayOf(0.0, 0.0, 0.0))
        } else if (props.containsKey("Diffuse")) {
            propVec3(props, "Diffuse", doubleArrayOf(0.0, 0.0, 0.0))
        } else {
            return null
        }
        fun ch(v: Double) = (v.coerceIn(0.0, 1.0) * 255.0).toInt()
        return (ch(rgb[0]) shl 16) or (ch(rgb[1]) shl 8) or ch(rgb[2])
    }

    // ---------- main entry ----------

    fun read(file: File, limit: Long = MeshConvert.MAX_TRIANGLES): Pair<FloatArray, IntArray> {
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            throw IllegalArgumentException("fbx: cannot read file", e)
        }
        // Header: "Kaydara FBX Binary  \0" (21 bytes) + 0x1A 0x00 + version u32.
        val magic = "Kaydara FBX Binary  "
        if (bytes.size < 27) {
            throw IllegalArgumentException(
                if (looksLikeText(bytes)) "ascii fbx" else "fbx: file too small")
        }
        val headOk = magic.indices.all { bytes[it] == magic[it].code.toByte() } &&
            bytes[20] == 0.toByte() && bytes[21] == 0x1A.toByte() && bytes[22] == 0.toByte()
        if (!headOk) {
            throw IllegalArgumentException(
                if (looksLikeText(bytes)) "ascii fbx" else "fbx: bad header")
        }
        val version = ByteBuffer.wrap(bytes, 23, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val wide = version >= 7500

        val cur = Cursor(bytes)
        cur.pos = 27
        val roots = parseNodes(cur, bytes.size, wide, 0)

        // GlobalSettings
        var unitScaleCm = 1.0
        var coordAxis = 0; var coordSign = 1
        var upAxis = 1; var upSign = 1
        for (root in roots) {
            if (root.name == "GlobalSettings") {
                val props = properties70(root)
                unitScaleCm = propDouble(props, "UnitScaleFactor", 1.0)
                coordAxis = propInt(props, "CoordAxis", 0)
                coordSign = propInt(props, "CoordAxisSign", 1)
                upAxis = propInt(props, "UpAxis", 1)
                upSign = propInt(props, "UpAxisSign", 1)
            }
        }
        val mmPerUnit = unitScaleCm * 10.0

        // Axis conversion basis, in FBX component space: X = signed coord
        // axis, Z = signed up axis, Y = Z x X (right-handed by construction).
        fun axisVec(axis: Int, sign: Int): DoubleArray {
            val v = DoubleArray(3)
            if (axis in 0..2) v[axis] = sign.toDouble()
            return v
        }
        val bx = axisVec(coordAxis, coordSign)
        val bz = axisVec(upAxis, upSign)
        val by = doubleArrayOf(
            bz[1] * bx[2] - bz[2] * bx[1],
            bz[2] * bx[0] - bz[0] * bx[2],
            bz[0] * bx[1] - bz[1] * bx[0],
        )
        if (by.all { it == 0.0 }) fail("degenerate axis settings")

        // An object leaves out what equals the default its type has here.
        val defaults = HashMap<String, Map<String, List<Any>>>()
        roots.firstOrNull { it.name == "Definitions" }?.childNodes("ObjectType")?.forEach { type ->
            (type.props.firstOrNull() as? String)?.let { defaults[it] = properties70(type.child("PropertyTemplate")) }
        }

        // Objects
        val objectsNode = roots.firstOrNull { it.name == "Objects" } ?: fail("no Objects node")
        val geometries = HashMap<Long, MeshData>()
        val models = HashMap<Long, Node>()
        val modelProps = HashMap<Long, Map<String, List<Any>>>()
        val materialColours = HashMap<Long, Int>()
        val plainMaterials = HashSet<Long>() // without a colour of their own
        val unpack = Unpacker()
        for (obj in objectsNode.children) {
            if (obj.props.size < 3) continue
            val id = obj.props[0] as? Long ?: continue
            when (obj.name) {
                "Geometry" -> parseGeometry(obj, unpack)?.let { geometries[id] = it }
                "Model" -> {
                    models[id] = obj
                    modelProps[id] = properties70(obj)
                }
                "Material" -> materialColours[id] = materialColour(properties70(obj)) ?: run { plainMaterials += id; -1 }
            }
        }
        if (geometries.isEmpty()) fail("no mesh geometry")

        // Connections: geometry -> model, material -> model (in file order),
        // model -> parent model (or 0).
        // A mesh shared by several models (linked duplicates) is connected to each of them.
        val geomModels = HashMap<Long, LinkedHashSet<Long>>()
        val modelMaterials = HashMap<Long, MutableList<Long>>()
        val modelParent = HashMap<Long, Long>()
        val connections = roots.firstOrNull { it.name == "Connections" }
        if (connections != null) {
            for (c in connections.childNodes("C")) {
                if (c.props.size < 3) continue
                val type = c.props[0] as? String ?: continue
                // A texture gives the colour, not the default.
                if (type == "OP" && c.props.getOrNull(3) == "DiffuseColor") (c.props[2] as? Long)?.let { plainMaterials.remove(it) }
                if (type != "OO") continue
                val src = c.props[1] as? Long ?: continue
                val dst = c.props[2] as? Long ?: continue
                when {
                    geometries.containsKey(src) && models.containsKey(dst) ->
                        geomModels.getOrPut(src) { LinkedHashSet() }.add(dst)
                    materialColours.containsKey(src) && models.containsKey(dst) ->
                        modelMaterials.getOrPut(dst) { ArrayList() }.add(src)
                    models.containsKey(src) && (dst == 0L || models.containsKey(dst)) ->
                        modelParent[src] = dst
                }
            }
        }

        materialColour(defaults["Material"].orEmpty())?.let { colour -> plainMaterials.forEach { materialColours[it] = colour } }

        // World matrices, parents first.
        val rotationActive = propInt(defaults["Model"].orEmpty(), "RotationActive", 1)
        val worldCache = HashMap<Long, DoubleArray>()
        fun worldOf(modelId: Long, seen: MutableSet<Long>): DoubleArray {
            worldCache[modelId]?.let { return it }
            if (!seen.add(modelId)) fail("model hierarchy cycle")
            if (seen.size > MAX_MODEL_DEPTH) fail("model hierarchy too deep")
            val props = modelProps[modelId] ?: emptyMap()
            val local = localMatrix(props, propInt(props, "RotationActive", rotationActive) != 0)
            val parent = modelParent[modelId]
            val world = if (parent == null || parent == 0L) local else mul(worldOf(parent, seen), local)
            worldCache[modelId] = world
            return world
        }

        // Counted before the output is allocated; geometry not connected to a model is not in the scene.
        var count = 0L
        val instances = geometries.flatMap { (geomId, mesh) -> geomModels[geomId].orEmpty().map { mesh to it } }
        for ((mesh, models) in geometries.map { (id, mesh) -> mesh to geomModels[id].orEmpty().size }) {
            count += models * mesh.polygons.sumOf { maxOf(0L, it.size - 2L) }
        }
        if (count == 0L) fail("no geometry connected to a model")
        if (count > limit) throw MeshConvert.TooManyTrianglesException(count)
        val triangles = FloatArray(count.toInt() * 9)
        val colours = IntArray(count.toInt())
        var at = 0
        var tri = 0
        val splitter = PolygonSplitter()
        for ((mesh, modelId) in instances) {
            val world = worldOf(modelId, HashSet())
            val geo = geometricMatrix(modelProps[modelId] ?: emptyMap())
            val total = mul(world, geo)
            // A mirrored model turns its faces inside out: swap two corners back.
            val mirrored = MeshConvert.mirrors(total)
            val materials = modelMaterials[modelId] ?: emptyList()
            for (p in mesh.polygons.indices) {
                val poly = mesh.polygons[p]
                val matIndex = mesh.materialForPolygon?.get(p) ?: -1
                val colour = if (matIndex in materials.indices) {
                    materialColours[materials[matIndex]] ?: -1
                } else {
                    -1
                }
                val split = splitter.split(poly, mesh.positions)
                for (i in 1 until poly.size - 1) {
                    val a = if (split == null) poly[0] else poly[split[i * 3 - 3]]
                    val b = if (split == null) poly[i] else poly[split[i * 3 - 2]]
                    val c = if (split == null) poly[i + 1] else poly[split[i * 3 - 1]]
                    for (corner in intArrayOf(a, if (mirrored) c else b, if (mirrored) b else c)) {
                        val x = mesh.positions[corner * 3]
                        val y = mesh.positions[corner * 3 + 1]
                        val z = mesh.positions[corner * 3 + 2]
                        val wx = total[0] * x + total[1] * y + total[2] * z + total[3]
                        val wy = total[4] * x + total[5] * y + total[6] * z + total[7]
                        val wz = total[8] * x + total[9] * y + total[10] * z + total[11]
                        // Re-express in the (coord, front, up) basis, then scale.
                        val ox = wx * bx[0] + wy * bx[1] + wz * bx[2]
                        val oy = wx * by[0] + wy * by[1] + wz * by[2]
                        val oz = wx * bz[0] + wy * bz[1] + wz * bz[2]
                        triangles[at++] = (ox * mmPerUnit).toFloat()
                        triangles[at++] = (oy * mmPerUnit).toFloat()
                        triangles[at++] = (oz * mmPerUnit).toFloat()
                    }
                    colours[tri++] = colour
                }
            }
        }

        return Pair(triangles, colours)
    }

    private fun looksLikeText(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        var printable = 0
        val n = minOf(bytes.size, 64)
        for (i in 0 until n) {
            val b = bytes[i].toInt() and 0xFF
            if (b in 0x09..0x0D || b in 0x20..0x7E) printable++
        }
        return printable == n
    }
}
