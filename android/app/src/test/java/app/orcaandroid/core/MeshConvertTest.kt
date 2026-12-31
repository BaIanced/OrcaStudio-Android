package app.orcaandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MeshConvertTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun fixture(): java.io.File {
        val dir = tmp.newFolder("model")
        java.io.File(dir, "m.gltf").writeText("""{"asset":{"version":"2.0"},"buffers":[{"uri":"../secret.bin","byteLength":1}]}""")
        java.io.File(dir, "m.bin").writeBytes(byteArrayOf(1))
        java.io.File(dir.parentFile, "secret.bin").writeBytes(byteArrayOf(2))
        return java.io.File(dir, "m.gltf")
    }

    @Test fun parentTraversalIsRefused() {
        val f = fixture()
        assertThrows(IllegalArgumentException::class.java) { MeshConvert.resolveSibling(f, "../secret.bin") }
        assertThrows(IllegalArgumentException::class.java) { MeshConvert.resolveSibling(f, "..%2Fsecret.bin") }
    }

    @Test fun absoluteAndSchemeUrisAreRefused() {
        val f = fixture()
        for (u in listOf("/etc/passwd", "file:///etc/passwd", "http://x/y.bin", "C:/x.bin")) {
            assertThrows(u, IllegalArgumentException::class.java) { MeshConvert.resolveSibling(f, u) }
        }
    }

    @Test fun siblingBinIsAccepted() {
        val f = fixture()
        val r = MeshConvert.resolveSibling(f, "m.bin")
        assertEquals(f.parentFile.canonicalFile, r.parentFile)
        assertEquals(1, r.readBytes().size)
    }

    @Test fun loneSlotExtruderIsOnTheObject() {
        val obj = java.io.File(tmp.newFolder(), "m.ply").apply {
            writeText("ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n" +
                "property uchar red\nproperty uchar green\nproperty uchar blue\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n" +
                "0 0 0 0 0 255\n10 0 0 0 0 255\n0 10 0 0 0 255\n3 0 1 2\n")
        }
        val out = MeshConvert.convert(obj, listOf(0xFF0000, 0x0000FF))!!
        val cfg = java.util.zip.ZipFile(out).use { z -> z.getInputStream(z.getEntry("Metadata/model_settings.config")).readBytes().toString(Charsets.UTF_8) }
        assertTrue(cfg, cfg.substringBefore("<part").contains("<metadata key=\"extruder\" value=\"2\"/>"))
    }

    private fun modelXml(gltf: java.io.File): String? {
        val out = MeshConvert.convert(gltf, listOf(0xFFFFFF)) ?: return null
        return java.util.zip.ZipFile(out).use { z -> z.getInputStream(z.getEntry("3D/3dmodel.model")).readBytes().toString(Charsets.UTF_8) }
    }

    private fun gltf(bin: ByteArray, body: String): java.io.File {
        val dir = tmp.newFolder()
        java.io.File(dir, "m.bin").writeBytes(bin)
        return java.io.File(dir, "m.gltf").apply { writeText("""{"asset":{"version":"2.0"},"meshes":[{"primitives":[$body}""") }
    }

    @Test fun signedNormalizedPositionsAreScaled() {
        // KHR_mesh_quantization: 127 and 32767 are 1.0, and -128 / -32768 clamp to -1.0.
        for ((type, max) in listOf(5120 to 127, 5122 to 32767)) {
            val size = if (type == 5120) 1 else 2
            val values = intArrayOf(-max - 1, 0, 0, max, 0, 0, 0, max, 0)
            val bin = java.nio.ByteBuffer.allocate(values.size * size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (v in values) if (size == 1) bin.put(v.toByte()) else bin.putShort(v.toShort())
            val xml = modelXml(gltf(bin.array(), """{"attributes":{"POSITION":0}}]}],
                "accessors":[{"bufferView":0,"componentType":$type,"normalized":true,"count":3,"type":"VEC3"}],
                "bufferViews":[{"buffer":0,"byteLength":${bin.array().size}}],
                "buffers":[{"uri":"m.bin","byteLength":${bin.array().size}}]"""))!!
            // Y up -> Z up: (x, y, z) -> (x, -z, y).
            assertEquals(listOf("-1.0,0.0,0.0", "1.0,0.0,0.0", "0.0,0.0,1.0"),
                Regex("<vertex x=\"([^\"]*)\" y=\"([^\"]*)\" z=\"([^\"]*)\"/>").findAll(xml).map { "${it.groupValues[1]},${it.groupValues[2]},${it.groupValues[3]}" }.toList())
        }
    }

    /** A version 0 vertex stream with every byte stored literally: deltas from an all-zero seed vertex. */
    private fun packVertices(data: ByteArray, stride: Int): ByteArray {
        val count = data.size / stride
        require(count <= 16)
        val out = java.io.ByteArrayOutputStream()
        out.write(0xA0)
        for (k in 0 until stride) {
            out.write(3) // one group, 8 bits per byte
            var prev = 0
            val plane = ByteArray(16)
            for (i in 0 until count) {
                val v = data[i * stride + k].toInt() and 255
                val d = (v - prev).toByte().toInt()
                plane[i] = (if (d < 0) -2 * d - 1 else 2 * d).toByte()
                prev = v
            }
            out.write(plane)
        }
        out.write(ByteArray(maxOf(stride, 32)))
        return out.toByteArray()
    }

    /** An index sequence of small ascending indices. */
    private fun packIndices(vararg idx: Int): ByteArray {
        var last = 0
        val codes = idx.map { i -> val d = i - last; last = i; ((if (d < 0) -2 * d - 1 else 2 * d) shl 1).toByte() }
        return byteArrayOf(0xD1.toByte()) + codes.toByteArray() + ByteArray(4)
    }

    private fun packed(filter: String): java.io.File {
        val raw = java.nio.ByteBuffer.allocate(36).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (v in floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f, 0f, 10f, 0f)) raw.putFloat(v)
        val pos = packVertices(raw.array(), 12)
        val idx = packIndices(0, 1, 2)
        fun ext(at: Int, len: Int, stride: Int, mode: String, f: String) =
            """"extensions":{"EXT_meshopt_compression":{"buffer":0,"byteOffset":$at,"byteLength":$len,"byteStride":$stride,"count":3,"mode":"$mode","filter":"$f"}}"""
        return gltf(pos + idx, """{"attributes":{"POSITION":0},"indices":1}]}],
            "extensionsRequired":["EXT_meshopt_compression"],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"},{"bufferView":1,"componentType":5123,"count":3,"type":"SCALAR"}],
            "bufferViews":[{"buffer":1,"byteLength":36,"byteStride":12,${ext(0, pos.size, 12, "ATTRIBUTES", filter)}},
              {"buffer":1,"byteOffset":36,"byteLength":6,${ext(pos.size, idx.size, 2, "INDICES", "NONE")}}],
            "buffers":[{"uri":"m.bin","byteLength":${pos.size + idx.size}},{"byteLength":42}]""")
    }

    @Test fun meshoptViewsAreDecoded() {
        val xml = modelXml(packed("NONE"))!!
        assertTrue(xml.contains("<vertex x=\"10.0\" y=\"0.0\" z=\"0.0\"/>"))
        assertTrue(xml.contains("<vertex x=\"0.0\" y=\"0.0\" z=\"10.0\"/>"))
        assertTrue(xml.contains("<triangle v1=\"0\" v2=\"1\" v3=\"2\"/>"))
    }

    @Test fun unknownMeshoptFilterIsRefused() {
        assertNull(modelXml(packed("COLOR")))
    }

    /** The glTF next to it stays the same; the compressed data and the numbers in the JSON get damaged. */
    @Test(timeout = 120_000) fun damagedMeshoptFilesEndCleanly() {
        val f = packed("NONE")
        val good = f.readText()
        ReaderFuzz.checkText(f.parentFile!!, f.name, good)
        f.writeText(good)
        val bin = java.io.File(f.parentFile, "m.bin")
        val data = bin.readBytes()
        val rnd = java.util.Random(17)
        repeat(1500) { round ->
            bin.writeBytes(data.copyOf().also { b -> repeat(1 + rnd.nextInt(3)) { b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte() } })
            ReaderFuzz.guard("m.bin, round $round") { MeshConvert.convert(f, listOf(0xFFFFFF)) }
        }
    }

    /** A .gltf with one triangle [size] wide in "scene.bin" and a picture in a folder. */
    private fun picked(dir: java.io.File, size: Float) = listOf(
        java.io.File(dir, "scene.bin").apply { writeBytes(floats(0f, 0f, 0f, size, 0f, 0f, 0f, size, 0f)) },
        java.io.File(dir, "scene.gltf").apply { writeText("""{"asset":{"version":"2.0"},"buffers":[{"uri":"scene.bin","byteLength":36}],
            "images":[{"uri":"textures/base%20color.png"}],"bufferViews":[{"buffer":0,"byteLength":36}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}""") },
        java.io.File(dir, "base color.png").apply { writeText("png") },
        java.io.File(dir, "readme.txt").apply { writeText("") },
        java.io.File(dir, "other.stl").apply { writeText("") },
    )

    @Test fun aGltfPickedWithItsPartsIsOneModel() {
        val dir = tmp.newFolder()
        val openable = app.orcaandroid.net.ModelDownloads::isOpenable
        val (bin, gltf, picture, text, stl) = MeshConvert.gatherGltf(picked(dir, 7f), openable)
        assertEquals(listOf(null, null, null), listOf(bin, picture, text))
        assertEquals("other.stl", stl!!.name)
        assertTrue(java.io.File(gltf!!.parentFile, "textures/base color.png").isFile)
        assertTrue(modelXml(gltf)!!.contains("x=\"7.0\""))
        // The next model has parts of the same name; picked without them it must not get the first one's shape.
        val alone = picked(dir, 9f)[1]
        assertNull(MeshConvert.convert(MeshConvert.gatherGltf(listOf(alone), openable).single()!!, emptyList()))
        assertTrue(modelXml(MeshConvert.gatherGltf(picked(dir, 9f), openable)[1]!!)!!.contains("x=\"9.0\""))
        // Without a .gltf nothing changes, whatever the files are.
        assertEquals(listOf(java.io.File(dir, "scene.bin")), MeshConvert.gatherGltf(listOf(java.io.File(dir, "scene.bin")), openable))
    }

    @Test fun aPlusInAFileNameIsNotASpace() {
        val f = fixture()
        assertEquals("lid+base 2.bin", MeshConvert.resolveSibling(f, "lid+base%202.bin").name)
        assertEquals("a+b.bin", MeshConvert.resolveSibling(f, "a%2Bb.bin").name)
    }

    @Test fun aBigEndianPlyReadsLikeALittleEndianOne() {
        fun ply(order: java.nio.ByteOrder) = java.io.File(tmp.newFolder(), "m.ply").apply {
            val body = java.nio.ByteBuffer.allocate(4 * 14 + 11).order(order)
            for (p in listOf(listOf(0, 0, 0), listOf(300, 0, 0), listOf(0, 300, 0), listOf(0, 0, 300))) {
                body.putDouble(p[0] / 10.0).putFloat(p[1] / 10f).putShort(p[2].toShort())
            }
            body.putInt(7).put(3).putShort(0).putShort(1).putShort(2)
            writeBytes(("ply\nformat binary_${if (order == java.nio.ByteOrder.BIG_ENDIAN) "big" else "little"}_endian 1.0\nelement vertex 4\nproperty double x\n" +
                "property float y\nproperty short z\nelement face 1\nproperty int flags\nproperty list uchar short vertex_indices\nend_header\n").toByteArray() + body.array())
        }
        val little = modelXml(ply(java.nio.ByteOrder.LITTLE_ENDIAN))
        assertTrue(little!!.contains("x=\"30.0\""))
        assertEquals(little, modelXml(ply(java.nio.ByteOrder.BIG_ENDIAN)))
    }

    /** Extruder slot of each part, by its first vertex: the slots are red, green, blue. */
    private fun plySlots(vertexProps: String, vertexColor: String, faceProps: String, vararg faces: String): String {
        val f = java.io.File(tmp.newFolder(), "m.ply")
        f.writeText("ply\nformat ascii 1.0\nelement vertex 5\nproperty float x\nproperty float y\nproperty float z\n${vertexProps}element face ${faces.size}\n" +
            "property list uchar int vertex_indices\n${faceProps}end_header\n" +
            listOf("0 0 0", "10 0 0", "10 10 0", "0 10 0", "0 0 10").joinToString("\n") { "$it $vertexColor" } + "\n" + faces.joinToString("\n") + "\n")
        val out = MeshConvert.convert(f, listOf(0xFF0000, 0x00FF00, 0x0000FF))!!
        val cfg = java.util.zip.ZipFile(out).use { z -> z.getInputStream(z.getEntry("Metadata/model_settings.config")).readBytes().toString(Charsets.UTF_8) }
        return Regex("""key="extruder" value="(\d)"/></part>""").findAll(cfg).joinToString(",") { it.groupValues[1] }
    }

    @Test fun plyFacesKeepTheirColours() {
        val whole = "property uchar red\nproperty uchar green\nproperty uchar blue\n"
        // The square is cut into two triangles, both green.
        assertEquals("2,3", plySlots("", "", whole, "4 0 1 2 3 0 250 0", "3 0 1 4 10 0 240"))
        assertEquals("2,3", plySlots("", "", whole.replace("uchar", "float"), "4 0 1 2 3 0 0.9 0", "3 0 1 4 0 0 1"))
        // Colours on corners and faces: the faces win, unless they are all the same.
        assertEquals("2,3", plySlots(whole, "255 0 0", whole, "4 0 1 2 3 0 250 0", "3 0 1 4 10 0 240"))
        assertEquals("1", plySlots(whole, "255 0 0", whole, "4 0 1 2 3 0 0 255", "3 0 1 4 0 0 255"))
        assertEquals("1", plySlots(whole, "255 0 0", "", "4 0 1 2 3", "3 0 1 4"))
    }

    private fun floats(vararg v: Float) =
        java.nio.ByteBuffer.allocate(v.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putFloat(it) } }.array()

    @Test fun aMissingTextureCostsOnlyTheColours() {
        val xml = modelXml(gltf(floats(0f, 0f, 0f, 10f, 0f, 0f, 0f, 10f, 0f), """{"attributes":{"POSITION":0},"material":0}]}],
            "materials":[{"pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}],"textures":[{"source":0}],"images":[{"uri":"textures/gone.png"}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"}],
            "bufferViews":[{"buffer":0,"byteLength":36}],"buffers":[{"uri":"m.bin","byteLength":36}]"""))
        assertEquals(1, Regex("<triangle ").findAll(xml!!).count())
    }

    /** A mesh is read again for every node: 30,000 nodes with a million empty corners each took minutes. */
    @Test(timeout = 60_000) fun aSmallFileCannotAskForEndlessReading() {
        fun scene(prims: String) = java.io.File(tmp.newFolder(), "m.gltf").apply {
            writeText("""{"asset":{"version":"2.0"},"meshes":[{"primitives":[$prims]}],"nodes":[${List(30_000) { """{"mesh":0}""" }.joinToString(",")}],
                "accessors":[{"componentType":5126,"count":1000000,"type":"VEC3"}]}""")
        }
        val corners = scene("""{"attributes":{"POSITION":0}}""")
        assertThrows(MeshConvert.ModelDataTooLargeException::class.java) { MeshConvert.convert(corners, listOf(0xFFFFFF)) }
        val points = scene(List(20_000) { """{"mode":0,"attributes":{}}""" }.joinToString(","))
        assertThrows(MeshConvert.ModelDataTooLargeException::class.java) { MeshConvert.convert(points, listOf(0xFFFFFF)) }
    }
}
