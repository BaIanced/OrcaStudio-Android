package app.orcaandroid.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.DeflaterOutputStream

/** Malformed or hostile downloads must end in "could not read" (or the triangle cap), never a crash or a hang. */
class ReaderHardeningTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(name: String, bytes: ByteArray) = File(tmp.newFolder(), name).apply { writeBytes(bytes) }
    private fun convert(name: String, bytes: ByteArray) = MeshConvert.convert(file(name, bytes), listOf(0xFFFFFF))
    private fun le(vararg v: Int) = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putInt(it) } }.array()

    // ---------- OFF / PLY ----------

    @Test fun offVertexCountBeyondTheFile() {
        assertNull(convert("a.off", "OFF 200000000 1 0".toByteArray()))
    }

    @Test fun offCornerCountBeyondTheFile() {
        assertNull(convert("a.off", "OFF 3 1 0 0 0 0 1 0 0 0 1 0 500000000 0 1 2".toByteArray()))
    }

    @Test fun plyVertexCountBeyondTheFile() {
        assertNull(convert("a.ply", "ply\nformat ascii 1.0\nelement vertex 200000000\nproperty float x\nend_header\n".toByteArray()))
    }

    // ---------- glTF ----------

    @Test fun glbChunkLongerThanTheFile() {
        assertNull(convert("a.glb", "glTF".toByteArray() + le(2, 28) + le(2_000_000_000, 0x004E4942) + le(0, 0)))
    }

    /** One triangle in a GLB whose BIN chunk claims [binLength] of its 36 bytes, with [tail] after it. */
    private fun glb(binLength: Int = 36, tail: ByteArray = ByteArray(0)): ByteArray {
        val json = ("""{"asset":{"version":"2.0"},"buffers":[{"byteLength":36}],"bufferViews":[{"buffer":0}],""" +
            """"accessors":[{"bufferView":0,"componentType":5126,"type":"VEC3","count":3}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}""")
            .let { it + " ".repeat((4 - it.length % 4) % 4) }.toByteArray()
        val bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f, 0f, 10f, 0f).forEach { bin.putFloat(it) }
        return "glTF".toByteArray() + le(2, 12 + 8 + json.size + 8 + 36) + le(json.size, 0x4E4F534A) + json + le(binLength, 0x004E4942) + bin.array() + tail
    }

    @Test fun glbStrayBytesAfterTheLastChunkAreIgnored() {
        assertNotNull(convert("a.glb", glb()))
        assertNotNull(convert("a.glb", glb(tail = "trailing junk".toByteArray())))
    }

    @Test fun glbCutOffBinChunkStillFails() {
        assertNull(convert("a.glb", glb(binLength = 400)))
    }

    private fun gltf(body: String) = """{"asset":{"version":"2.0"},$body}""".toByteArray()

    @Test(timeout = 10_000) fun glbNegativeChunkLengthDoesNotLoop() {
        assertNull(convert("a.glb", "glTF".toByteArray() + le(2, 28) + le(-8, 0) + le(0, 0)))
    }

    @Test fun gltfNodeCycle() {
        assertNull(convert("a.gltf", gltf(""""scenes":[{"nodes":[0]}],"nodes":[{"children":[0]}]""")))
    }

    @Test(timeout = 10_000) fun gltfNodesInstancedExponentially() {
        val nodes = (0 until 40).joinToString(",") { """{"children":[${it + 1},${it + 1}]}""" } + ",{}"
        assertNull(convert("a.gltf", gltf(""""scenes":[{"nodes":[0]}],"nodes":[$nodes]""")))
    }

    @Test fun gltfVeryDeepNodeChain() {
        val nodes = (0 until 50_000).joinToString(",") { """{"children":[${it + 1}]}""" } + ",{}"
        assertNull(convert("a.gltf", gltf(""""scenes":[{"nodes":[0]}],"nodes":[$nodes]""")))
    }

    @Test fun gltfDeeplyNestedJson() {
        assertNull(convert("a.gltf", gltf(""""extras":${"[".repeat(200_000)}${"]".repeat(200_000)}""")))
    }

    /** A glTF next to its m.bin (android.util.Base64 is a stub on the JVM, so no data: URIs). */
    private fun withBin(bin: ByteArray, body: String): String? {
        val dir = tmp.newFolder()
        File(dir, "m.bin").writeBytes(bin)
        return MeshConvert.convert(File(dir, "m.gltf").apply { writeBytes(gltf(body)) }, listOf(0xFFFFFF))?.path
    }

    private fun accessorModel(accessor: String) = (
        """"buffers":[{"uri":"m.bin"}],"bufferViews":[{"buffer":0}],""" +
            """"accessors":[$accessor],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]""")

    @Test fun gltfAccessorCountBeyondItsData() {
        assertNull(withBin(ByteArray(12), accessorModel("""{"bufferView":0,"componentType":5126,"type":"VEC3","count":200000000}""")))
    }

    @Test fun gltfAccessorCountWithoutData() {
        assertNull(withBin(ByteArray(12), accessorModel("""{"componentType":5126,"type":"VEC3","count":200000000}""")))
    }

    @Test fun gltfWithoutAScenesListStillReadsChildNodes() {
        val tri = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f, 0f, 10f, 0f).forEach { tri.putFloat(it) }
        assertNotNull(withBin(tri.array(), accessorModel("""{"bufferView":0,"componentType":5126,"type":"VEC3","count":3}""") +
            ""","nodes":[{"mesh":0},{"children":[0]}]"""))
    }

    /** A version 1 vertex stream in which every byte plane is "all zero": a few bytes per thousand decoded. */
    private fun zeroStream(count: Int, stride: Int): ByteArray {
        val block = minOf(8192 / stride and 15.inv(), 256)
        val control = ByteArray((count + block - 1) / block * (stride / 4)) { 0xAA.toByte() }
        return byteArrayOf(0xA1.toByte()) + control + ByteArray(maxOf(stride + stride / 4, 24))
    }

    @Test fun gltfMeshoptViewsShareOneBudget() {
        val count = 750_000; val stride = 256 // 192 MB each
        val data = zeroStream(count, stride)
        val len = data.size
        val view = """{"buffer":0,"byteStride":$stride,"extensions":{"EXT_meshopt_compression":{"buffer":0,"byteLength":$len,"byteStride":$stride,"count":$count,"mode":"ATTRIBUTES"}}}"""
        val acc = { v: Int -> """{"bufferView":$v,"componentType":5126,"type":"VEC3","count":3}""" }
        assertNull(withBin(data, """"buffers":[{"uri":"m.bin"}],"bufferViews":[$view,$view],""" +
            """"accessors":[${acc(0)},${acc(1)}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}},{"attributes":{"POSITION":1}}]}]"""))
    }

    @Test fun meshoptTinyStreamForHugeCountIsRefusedBeforeAllocating() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            MeshoptDecoder.decodeVertexBuffer(byteArrayOf(0xA1.toByte()) + ByteArray(400), 1_000_000, 256)
        }
        assertTrue(e.message, e.message!!.contains("vertex count"))
    }

    @Test fun hugeTexturesAreDownsampled() {
        assertEquals(2, MeshConvert.textureSampleSize(4096, 4096))
        assertEquals(16, MeshConvert.textureSampleSize(30_000, 30_000))
    }

    // ---------- FBX (32-bit layout) ----------

    private class N(val name: String, val props: List<ByteArray>, val children: List<N> = emptyList())

    private fun write(n: N, at: Int): ByteArray {
        val name = n.name.toByteArray()
        val props = ByteArrayOutputStream().also { o -> n.props.forEach(o::write) }.toByteArray()
        val kids = ByteArrayOutputStream()
        var pos = at + 13 + name.size + props.size
        for (c in n.children) { val b = write(c, pos); kids.write(b); pos += b.size }
        if (n.children.isNotEmpty()) { kids.write(ByteArray(13)); pos += 13 }
        return le(pos, n.props.size, props.size) + byteArrayOf(name.size.toByte()) + name + props + kids.toByteArray()
    }

    private fun fbx(vararg roots: N): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("Kaydara FBX Binary  ".toByteArray()); out.write(byteArrayOf(0, 0x1A, 0)); out.write(le(7400))
        for (r in roots) out.write(write(r, out.size()))
        out.write(ByteArray(13))
        return out.toByteArray()
    }

    private fun long(v: Long) = byteArrayOf('L'.code.toByte()) + le(v.toInt(), (v shr 32).toInt())
    private fun str(s: String) = byteArrayOf('S'.code.toByte()) + le(s.length) + s.toByteArray()
    private fun array(type: Char, length: Int, zipped: Boolean, data: ByteArray) =
        byteArrayOf(type.code.toByte()) + le(length, if (zipped) 1 else 0, data.size) + data
    private fun zipped(write: (OutputStream) -> Unit): ByteArray =
        ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use(write) }.toByteArray()
    private fun zeros(type: Char, length: Int, elem: Int) = array(type, length, true, zipped { o ->
        val chunk = ByteArray(1 shl 16)
        var left = length.toLong() * elem
        while (left > 0) { val n = minOf(left, chunk.size.toLong()).toInt(); o.write(chunk, 0, n); left -= n }
    })

    private val triVerts = array('d', 9, false, ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN)
        .also { b -> listOf(0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0).forEach { b.putDouble(it) } }.array())
    private val triIndices = array('i', 3, false, le(0, 1, -3))

    private fun obj(name: String, id: Long, children: List<N> = emptyList()) = N(name, listOf(long(id), str("x"), str("Mesh")), children)
    private fun link(src: Long, dst: Long) = N("C", listOf(str("OO"), long(src), long(dst)))
    private fun scene(geometry: List<N>, models: Int = 1, links: List<N> = listOf(link(1, 100))) = fbx(
        N("Objects", emptyList(), listOf(obj("Geometry", 1, geometry)) + (0 until models).map { obj("Model", 100L + it) }),
        N("Connections", emptyList(), links))

    @Test fun fbxUnusedCompressedArraysAreNotInflated() {
        val extra = (0 until 4).map { N("Normals", listOf(zeros('d', 25_000_000, 8))) }
        val f = file("a.fbx", scene(listOf(N("Vertices", listOf(triVerts)), N("PolygonVertexIndex", listOf(triIndices))) + extra))
        assertEquals(1, FbxReader.read(f).second.size)
    }

    @Test fun fbxVertexBomb() {
        val f = file("a.fbx", scene(listOf(N("Vertices", listOf(zeros('d', 27_000_000, 8))), N("PolygonVertexIndex", listOf(triIndices)))))
        assertThrows(IllegalArgumentException::class.java) { FbxReader.read(f) }
    }

    @Test fun fbxPolygonBombHitsTheTriangleCap() {
        val polys = 8_000_000
        val pattern = le(0, 1, -3)
        val block = ByteArray(pattern.size * 4000) { pattern[it % pattern.size] }
        val pvi = array('i', polys * 3, true, zipped { o -> repeat(polys / 4000) { o.write(block) } })
        val f = file("a.fbx", scene(listOf(N("Vertices", listOf(triVerts)), N("PolygonVertexIndex", listOf(pvi)))))
        assertThrows(MeshConvert.TooManyTrianglesException::class.java) { FbxReader.read(f) }
    }

    @Test(timeout = 60_000) fun fbxVeryDeepModelChain() {
        val n = 100_000
        val links = listOf(link(1, 100)) + (0 until n - 1).map { link(100L + it, 101L + it) }
        assertNull(convert("a.fbx", scene(listOf(N("Vertices", listOf(triVerts)), N("PolygonVertexIndex", listOf(triIndices))), n, links)))
    }

    // ---------- 3DS ----------

    private fun chunk(id: Int, vararg parts: ByteArray): ByteArray {
        val body = parts.fold(ByteArray(0)) { a, b -> a + b }
        return byteArrayOf(id.toByte(), (id shr 8).toByte()) + le(body.size + 6) + body
    }

    @Test fun max3dsRepeatedFaceListsAreRefused() {
        // Each extra list copied all earlier faces again: quadratic time.
        val verts = chunk(0x4110, byteArrayOf(3, 0), ByteArray(36))
        val faces = chunk(0x4120, byteArrayOf(1, 0, 0, 0, 1, 0, 2, 0, 0, 0))
        val f = file("a.3ds", chunk(0x4D4D, chunk(0x3D3D, chunk(0x4000, byteArrayOf('a'.code.toByte(), 0), chunk(0x4100, verts, faces, faces)))))
        assertThrows(IllegalArgumentException::class.java) { Max3dsReader.read(f) }
    }

    // ---------- Collada ----------

    private fun source(floats: String, count: Int, accessor: String) =
        """<source id="p"><float_array count="$count">$floats</float_array><technique_common>$accessor</technique_common></source>"""

    private val triangle = """<triangles count="1"><input semantic="VERTEX" source="#v" offset="0"/><p>0 1 2</p></triangles>"""

    private fun dae(source: String = source("0 0 0 1 0 0 0 1 0", 9, """<accessor count="3" stride="3"/>"""),
                    prims: String = triangle, scene: String = "", prolog: String = "") =
        """<?xml version="1.0"?>$prolog<COLLADA><library_geometries><geometry id="g"><mesh>$source
           <vertices id="v"><input semantic="POSITION" source="#p"/></vertices>$prims</mesh></geometry></library_geometries>$scene</COLLADA>"""

    @Test fun daeDeeplyNestedElements() {
        val deep = "<node>".repeat(100_000) + "</node>".repeat(100_000)
        assertNull(convert("a.dae", dae(scene = "<library_visual_scenes><visual_scene>$deep</visual_scene></library_visual_scenes>").toByteArray()))
    }

    @Test fun daeAccessorCountThatOverflows() {
        // 67108864 * 64 wraps to 0.
        assertNull(convert("a.dae", dae(source = source("0 0 0", 3, """<accessor count="67108864" stride="64"/>""")).toByteArray()))
    }

    @Test(timeout = 20_000) fun daeNodesInstancedExponentially() {
        val nodes = (0 until 30).joinToString("") { """<node id="n$it"><instance_node url="#n${it + 1}"/><instance_node url="#n${it + 1}"/></node>""" }
        val scene = """<library_nodes/><library_visual_scenes>$nodes<node id="n30"/><visual_scene><node><instance_node url="#n0"/></node></visual_scene></library_visual_scenes>"""
        assertNull(convert("a.dae", dae(scene = scene).toByteArray()))
    }

    @Test(timeout = 20_000) fun daeManyPrimitivesParseTheirSourceOnce() {
        val n = 150_000
        val src = source("1 ".repeat(n), n, """<accessor count="${n / 3}" stride="3"/>""")
        val f = file("a.dae", dae(source = src, prims = triangle.repeat(2000)).toByteArray())
        assertEquals(2000, ColladaReader.read(f).second.size)
    }

    private val entity = """<!DOCTYPE COLLADA [<!ENTITY a "aaaa">]>"""

    @Test fun daeEntityBehindACommentIsRefused() {
        val f = file("a.dae", dae(prolog = "<!-- <COLLADA -->$entity").toByteArray())
        assertThrows(IllegalArgumentException::class.java) { ColladaReader.read(f) }
    }

    @Test fun daeEntityInUtf16IsRefused() {
        val f = file("a.dae", dae(prolog = entity).replace("?>", " encoding=\"UTF-16\"?>").toByteArray(Charsets.UTF_16))
        assertThrows(IllegalArgumentException::class.java) { ColladaReader.read(f) }
    }

    private fun entry(f: File, path: String) = java.util.zip.ZipFile(f).use { z -> z.getInputStream(z.getEntry(path)).reader().readText() }
    private fun model(f: File) = entry(f, "3D/3dmodel.model")

    @Test fun mirroredGltfNodeKeepsItsFacesOutward() {
        val bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f, 0f, 10f, 0f).forEach { bin.putFloat(it) }
        val out = File(withBin(bin.array(), """"buffers":[{"byteLength":36,"uri":"m.bin"}],"bufferViews":[{"buffer":0}],""" +
            """"accessors":[{"bufferView":0,"componentType":5126,"type":"VEC3","count":3}],""" +
            """"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],"nodes":[{"mesh":0,"scale":[-1,1,1]}]""")!!)
        // Corners 0, 2, 1 of the mirrored triangle (Y up -> Z up).
        val xs = Regex("""<vertex x="([^"]+)"""").findAll(model(out)).map { it.groupValues[1].toFloat() }.toList()
        assertEquals(listOf(0f, 0f, -10f), xs.map { it + 0f })
    }

    private fun counts(xml: String) = Regex("<vertex ").findAll(xml).count() to Regex("<triangle ").findAll(xml).count()

    @Test fun offFaceColorsDontShiftTheNextFace() {
        val off = "OFF\n4 2 0\n0 0 0\n10 0 0\n0 10 0\n0 0 10\n3 0 1 2 255 0 0\n3 0 1 3 0 0 255\n"
        val out = MeshConvert.convert(file("a.off", off.toByteArray()), listOf(0xFF0000, 0x0000FF))!!
        assertEquals(6 to 2, counts(model(out)))
        assertTrue(entry(out, "Metadata/model_settings.config").contains("""<metadata key="extruder" value="2"/>"""))
    }

    @Test fun offVertexColorsAndHeaderOnOneLine() {
        val out = convert("a.off", "COFF 3 1 0\n0 0 0 255 0 0 255\n10 0 0 255 0 0 255\n0 10 0 255 0 0 255\n3 0 1 2\n".toByteArray())!!
        assertTrue(model(out).contains("""<vertex x="10.0" y="0.0" z="0.0"/>"""))
        assertEquals(3 to 1, counts(model(out)))
    }

    @Test fun offOnASingleLineStillLoads() {
        assertNotNull(convert("a.off", "OFF 3 1 0 0 0 0 1 0 0 0 1 0 3 0 1 2".toByteArray()))
    }

    @Test fun offFacesAndVerticesWrappedOverLinesStillLoad() {
        val face = convert("a.off", "OFF\n4 1 0\n0 0 0\n10 0 0\n10 10 0\n0 10 0\n4 0 1\n2 3\n".toByteArray())!!
        assertEquals(4 to 2, counts(model(face)))
        val vertices = convert("b.off", "OFF\n3 1 0\n0\n0\n0\n10\n0\n0\n0\n10\n0\n3 0 1 2\n".toByteArray())!!
        assertEquals(3 to 1, counts(model(vertices)))
    }

    @Test fun plyDecimalColorsAreScaled() {
        val ply = "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n" +
            "property float red\nproperty float green\nproperty float blue\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n" +
            "0 0 0 1 1 1\n10 0 0 1 1 1\n0 10 0 1 1 1\n3 0 1 2\n"
        val out = MeshConvert.convert(file("a.ply", ply.toByteArray()), listOf(0x000000, 0xFFFFFF))!!
        assertTrue(entry(out, "Metadata/model_settings.config").contains("""<metadata key="extruder" value="2"/>"""))
    }

    @Test fun gltfInMetresAwayFromTheOriginIsScaledToMillimetres() {
        val bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(2f, 0f, 0f, 2.25f, 0f, 0f, 2f, 0.25f, 0f).forEach { bin.putFloat(it) }
        val out = File(withBin(bin.array(), """"buffers":[{"byteLength":36,"uri":"m.bin"}],"bufferViews":[{"buffer":0}],""" +
            """"accessors":[{"bufferView":0,"componentType":5126,"type":"VEC3","count":3}],""" +
            """"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],"nodes":[{"mesh":0}]""")!!)
        assertTrue(model(out).contains("""x="2250.0""""))
    }

    @Test fun gltfInMetresWithABrokenVertexIsScaledToMillimetres() {
        for (broken in listOf(Float.NaN, Float.POSITIVE_INFINITY)) {
            val bin = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN)
            floatArrayOf(0f, 0f, 0f, 0.25f, 0f, 0f, 0f, 0.25f, 0f, broken, broken, broken, 0.25f, 0f, 0f, 0f, 0.25f, 0f).forEach { bin.putFloat(it) }
            val out = File(withBin(bin.array(), accessorModel("""{"bufferView":0,"componentType":5126,"type":"VEC3","count":6}""") + ""","nodes":[{"mesh":0}]""")!!)
            assertTrue(model(out).contains("""x="250.0""""))
            assertEquals(3 to 1, counts(model(out)))
        }
    }

    @Test fun negativeZeroIsTheSameVertex() {
        val out = convert("a.off", "OFF\n5 2 0\n0 0 0\n10 0 0\n0 10 0\n-0.0 -0.0 0\n0 0 10\n3 0 1 2\n3 3 1 4\n".toByteArray())!!
        assertEquals(4 to 2, counts(model(out)))
    }

    @Test fun nonFiniteAndCollapsedTrianglesAreNotWritten() {
        assertNull(convert("a.off", "OFF\n3 2 0\nNaN 0 0\n10 0 0\n0 10 0\n3 0 1 2\n3 1 1 2\n".toByteArray()))
    }

    @Test fun sameNameInTwoFormatsKeepsBothAndTheUsersOwn3mf() {
        val dir = tmp.newFolder()
        val own = File(dir, "a.3mf").apply { writeText("mine") }
        val off = File(dir, "a.off").apply { writeText("OFF\n3 1 0\n0 0 0\n10 0 0\n0 10 0\n3 0 1 2\n") }
        val glb = File(dir, "a.glb").apply { writeBytes(glb()) }
        val out = listOf(off, glb).map { MeshConvert.convert(it, listOf(0xFFFFFF))!! }
        assertEquals(2, out.map { it.canonicalPath }.toSet().size)
        assertEquals("a.3mf", out[0].name)
        assertEquals("mine", own.readText())
    }

    // ---------- Damaged copies of good files ----------

    @Test(timeout = 120_000) fun damagedGlbEndsCleanly() = ReaderFuzz.check(tmp.newFolder(), "a.glb", glb())

    @Test(timeout = 120_000) fun damagedOffEndsCleanly() =
        ReaderFuzz.checkText(tmp.newFolder(), "a.off", "OFF\n4 2 0\n0 0 0\n10 0 0\n10 10 0\n0 10 0\n3 0 1 2 255 0 0\n4 0 1 2 3 0.5 0.5 0.5\n")

    @Test(timeout = 120_000) fun damagedPlyEndsCleanly() {
        val header = "element vertex 3\nproperty float x\nproperty float y\nproperty float z\nproperty uchar red\nproperty uchar green\n" +
            "property uchar blue\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n"
        ReaderFuzz.checkText(tmp.newFolder(), "a.ply",
            "ply\nformat ascii 1.0\n$header" + "0 0 0 255 0 0\n10 0 0 255 0 0\n0 10 0 255 0 0\n3 0 1 2\n")
        val body = ByteBuffer.allocate(3 * 15 + 13).order(ByteOrder.LITTLE_ENDIAN)
        for ((x, y) in listOf(0f to 0f, 10f to 0f, 0f to 10f)) {
            body.putFloat(x).putFloat(y).putFloat(0f)
            repeat(3) { body.put(127) }
        }
        body.put(3).putInt(0).putInt(1).putInt(2)
        ReaderFuzz.check(tmp.newFolder(), "b.ply", ("ply\nformat binary_little_endian 1.0\n$header").toByteArray() + body.array())
    }

    /** Polygons of one corner (loose points) pack to nothing; each one became two lists. */
    @Test fun fbxLoosePointsCostNothing() {
        val n = 3_000_000
        val pvi = array('i', n + 3, true, zipped { o -> o.write(le(0, 1, -3)); o.write(ByteArray(n * 4) { -1 }) })
        val f = file("a.fbx", scene(listOf(N("Vertices", listOf(triVerts)), N("PolygonVertexIndex", listOf(pvi)))))
        ReaderFuzz.guard("loose points") { assertEquals(1, FbxReader.read(f).second.size) }
    }

    @Test fun aNotchInAPolygonStaysOpen() {
        val corners = "20 0 0\n20 10 0\n10 10 0\n10 20 0\n0 20 0\n0 0 0\n6 0 1 2 3 4 5\n"
        val ply = "ply\nformat ascii 1.0\nelement vertex 6\nproperty float x\nproperty float y\nproperty float z\n" +
            "element face 1\nproperty list uchar int vertex_indices\nend_header\n"
        for ((name, text) in listOf("a.off" to "OFF\n6 1 0\n$corners", "a.ply" to ply + corners)) {
            val xml = model(convert(name, text.toByteArray())!!)
            fun rows(tag: String) = Regex("<$tag \\w+=\"([^\"]+)\" \\w+=\"([^\"]+)\" \\w+=\"([^\"]+)\"").findAll(xml).map { m -> m.groupValues.drop(1).map { it.toFloat() } }.toList()
            val at = rows("vertex")
            PolygonSplitterTest.assertFills(rows("triangle").flatten().flatMap { at[it.toInt()] }.toFloatArray(), 300.0)
        }
    }

    /** Each element is checked against the file's size; together they asked for far more. */
    @Test fun plyElementsShareTheFilesSize() {
        val ply = "ply\nformat ascii 1.0\n" + "element vertex 1000000\n".repeat(40) + "end_header\n" + "0 ".repeat(500_000)
        val f = file("a.ply", ply.toByteArray())
        ReaderFuzz.guard("40 empty elements") { assertNull(MeshConvert.convert(f, listOf(0xFFFFFF))) }
    }

    @Test fun plyWithOldMacLineEndsKeepsItsFirstCharacter() {
        val ply = "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n" +
            "element face 1\nproperty list uchar int vertex_indices\nend_header\n-5 0 0\n10 0 0\n0 10 0\n3 0 1 2\n"
        for (end in listOf("\r", "\r\n", "\n")) {
            val xml = model(convert("a.ply", ply.replace("\n", end).toByteArray())!!)
            assertTrue(xml, xml.contains("""<vertex x="-5.0" y="0.0" z="0.0"/>"""))
        }
    }

    /** Exporters print a normal they could not work out as nan, -nan(ind) or inf. */
    @Test fun plyWithNanNormalsOpens() {
        for (nan in listOf("nan", "-nan", "-nan(ind)", "inf", "-1.#IND")) {
            val ply = "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\nproperty float nx\n" +
                "element face 1\nproperty list uchar int vertex_indices\nend_header\n0 0 0 1\n10 0 0 $nan\n0 10 0 1\n3 0 1 2\n"
            assertEquals(nan, 3 to 1, counts(model(convert("a.ply", ply.toByteArray())!!)))
        }
        assertNull(convert("b.ply", ("ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n" +
            "element face 1\nproperty list uchar int vertex_indices\nend_header\n0 0 0\n10 0 zero\n0 10 0\n3 0 1 2\n").toByteArray()))
    }

    @Test fun plyListOfAVertexIsReadPast() {
        val body = ByteBuffer.allocate(3 * 12 + 1 + 2 + 3 * 1 + 13).order(ByteOrder.LITTLE_ENDIAN)
        body.putFloat(0f).putFloat(0f).putFloat(0f).put(2).put(7).put(7)
        body.putFloat(10f).putFloat(0f).putFloat(0f).put(0)
        body.putFloat(0f).putFloat(10f).putFloat(0f).put(0)
        body.put(3).putInt(0).putInt(1).putInt(2)
        val header = "ply\nformat binary_little_endian 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n" +
            "property list uchar uchar groups\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n"
        val xml = model(convert("a.ply", header.toByteArray() + body.array().copyOf(body.position()))!!)
        assertTrue(xml, xml.contains("""<vertex x="0.0" y="10.0" z="0.0"/>"""))
    }

    /** 1431655766 * 3 wraps to 2, which looked like a corner in the middle of the list. */
    @Test fun faceIndexThatOverflowsIsRefused() {
        assertNull(convert("a.off", "OFF\n3 1 0\n0 0 0\n10 0 0\n0 10 5\n3 0 1 1431655766\n".toByteArray()))
    }
}
