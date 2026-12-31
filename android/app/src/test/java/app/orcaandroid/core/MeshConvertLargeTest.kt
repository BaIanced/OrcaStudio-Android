package app.orcaandroid.core

import app.orcaandroid.net.ArchiveTooLargeException
import app.orcaandroid.net.ModelDownloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MeshConvertLargeTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A binary little-endian PLY with [triangles] triangles on [triangles] + 2 shared vertices (a strip). */
    private fun plyBytes(triangles: Int): ByteArray {
        val verts = triangles + 2
        val header = "ply\nformat binary_little_endian 1.0\nelement vertex $verts\nproperty float x\nproperty float y\nproperty float z\n" +
            "element face $triangles\nproperty list uchar int vertex_indices\nend_header\n"
        val buf = ByteBuffer.allocate(header.length + verts * 12 + triangles * 13).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(header.toByteArray(Charsets.ISO_8859_1))
        for (i in 0 until verts) { buf.putFloat((i / 2).toFloat()); buf.putFloat((i % 2).toFloat()); buf.putFloat((i % 7).toFloat()) }
        for (t in 0 until triangles) { buf.put(3); buf.putInt(t); buf.putInt(t + 1); buf.putInt(t + 2) }
        return buf.array()
    }

    @Test fun twoHundredThousandTrianglesConvertAtDefaultHeap() {
        val ply = tmp.newFile("big.ply").apply { writeBytes(plyBytes(200_000)) }
        val out = MeshConvert.convert(ply, listOf(0xFFFFFF))
        assertTrue(out != null && out.exists() && out.length() > 0)
        val xml = java.util.zip.ZipFile(out!!).use { z -> z.getInputStream(z.getEntry("3D/3dmodel.model")).readBytes().toString(Charsets.UTF_8) }
        // Degenerate-free strip: every triangle is kept.
        assertEquals(200_000, Regex("<triangle ").findAll(xml).count())
    }

    @Test fun smallAsciiPlyConvertsToExpectedMesh() {
        val ply = tmp.newFile("tri.ply").apply {
            writeText("ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n" +
                "element face 1\nproperty list uchar int vertex_indices\nend_header\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2\n")
        }
        val out = MeshConvert.convert(ply, listOf(0xFFFFFF))!!
        val xml = java.util.zip.ZipFile(out).use { z -> z.getInputStream(z.getEntry("3D/3dmodel.model")).readBytes().toString(Charsets.UTF_8) }
        assertTrue(xml.contains("<vertex x=\"1.0\" y=\"0.0\" z=\"0.0\"/>"))
        assertTrue(xml.contains("<triangle v1=\"0\" v2=\"1\" v3=\"2\"/>"))
    }

    @Test fun trianglesOverTheCapAreRefusedWithTheRealCount() {
        // A 5 million triangle file is too big for a unit test; the cap is checked through the builder the readers use.
        val b = MeshConvert.TriBuilder(limit = 1000)
        repeat(1000) { b.add(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, -1) }
        assertTrue(b.over)
        repeat(1_500_000) { b.skip() }
        val e = assertThrows(MeshConvert.TooManyTrianglesException::class.java) { b.finish() }
        assertEquals(1_501_000L, e.triangles)
    }

    @Test fun archiveLimits() {
        ModelDownloads.checkArchiveLimits(10_000, 2L * 1024 * 1024 * 1024)
        assertThrows(ArchiveTooLargeException::class.java) { ModelDownloads.checkArchiveLimits(10_001, 0) }
        assertThrows(ArchiveTooLargeException::class.java) { ModelDownloads.checkArchiveLimits(1, 2L * 1024 * 1024 * 1024 + 1) }
    }

    @Test fun zipWithTooManyEntriesIsRefused() {
        val zip = tmp.newFile("many.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            for (i in 0..10_000) { z.putNextEntry(ZipEntry("f$i.txt")); z.closeEntry() }
        }
        assertThrows(ArchiveTooLargeException::class.java) { ModelDownloads.modelFiles(zip) }
    }

    /** Printables' "all model files" zips have 8-byte sizes behind each file without a zip64 extra field. */
    @Test fun zipWithLongDataDescriptorsIsUnpacked() {
        val content = ByteArray(5000) { (it % 251).toByte() }
        val plain = java.io.ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("part.stl")); z.write(content); z.closeEntry() }
        }.toByteArray()
        fun find(vararg sig: Int) = (0..plain.size - 4).last { i -> sig.indices.all { plain[i + it] == sig[it].toByte() } }
        val d = find(0x50, 0x4b, 7, 8)
        val end = find(0x50, 0x4b, 5, 6)
        val dir = java.nio.ByteBuffer.wrap(plain).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        dir.putInt(end + 16, dir.getInt(end + 16) + 8)
        val pad = ByteArray(4)
        val zip = tmp.newFile("long.zip")
        zip.writeBytes(plain.copyOfRange(0, d + 12) + pad + plain.copyOfRange(d + 12, d + 16) + pad +
            plain.copyOfRange(d + 16, plain.size))
        val files = ModelDownloads.modelFiles(zip)
        assertEquals(1, files.size)
        assertTrue(content.contentEquals(files[0].readBytes()))
    }

    /** Printables cuts long names, so two parts can end up with the same one; Android's ZipFile refuses such a zip. */
    @Test fun zipWithTwoFilesOfOneNameKeepsBoth() {
        val bytes = java.io.ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                for ((name, text) in listOf("hull_a.stl" to "one", "hull_b.stl" to "two", "notes.txt" to "x")) {
                    z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry()
                }
            }
        }.toByteArray()
        val zip = tmp.newFile("same.zip")
        zip.writeBytes(String(bytes, Charsets.ISO_8859_1).replace("hull_b", "hull_a").toByteArray(Charsets.ISO_8859_1))
        val files = ModelDownloads.modelFiles(zip)
        assertEquals(listOf("hull_a.stl", "hull_a (2).stl"), files.map { it.name })
        assertEquals(listOf("one", "two"), files.map { it.readText() })
    }

    @Test fun zipWithStoredFileAndBytesInFrontIsUnpacked() {
        val zip = tmp.newFile("front.zip")
        zip.outputStream().use { out ->
            out.write(ByteArray(100))
            val z = ZipOutputStream(out)
            val data = "solid".toByteArray()
            z.putNextEntry(ZipEntry("a.stl").apply {
                method = ZipEntry.STORED; size = 5; compressedSize = 5
                crc = java.util.zip.CRC32().apply { update(data) }.value
            })
            z.write(data); z.closeEntry(); z.close()
        }
        assertEquals(listOf("solid"), ModelDownloads.modelFiles(zip).map { it.readText() })
    }

    /** Set ORCA_TEST_ZIPS to a folder to compare every zip in it with java's own reader. */
    @Test fun realZips() {
        val zips = System.getenv("ORCA_TEST_ZIPS")?.let { java.io.File(it).listFiles { f -> f.extension == "zip" } } ?: return
        for (z in zips) java.util.zip.ZipFile(z).use { ref ->
            val copy = z.copyTo(java.io.File(tmp.root, z.name))
            val want = ref.entries().asSequence().filter { it.name.endsWith(".stl") }.toList()
            val got = ModelDownloads.modelFiles(copy)
            assertEquals(want.map { it.size }, got.map { it.length() })
            assertEquals(got.size, got.map { it.path }.toSet().size)
            for ((e, f) in want.zip(got)) assertEquals(e.crc, java.util.zip.CRC32().apply { update(f.readBytes()) }.value)
        }
    }

    private fun zip(name: String, vararg files: Pair<String, ByteArray>): java.io.File {
        val zip = java.io.File(tmp.newFolder(), name)
        ZipOutputStream(zip.outputStream()).use { z -> for ((path, data) in files) { z.putNextEntry(ZipEntry(path)); z.write(data); z.closeEntry() } }
        return zip
    }

    /** Sketchfab's glTF downloads: the shape is in scene.bin, which the model only names. */
    @Test fun zipWithAGltfKeepsTheFilesItNames() {
        val bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f, 0f, 10f, 0f).forEach { bin.putFloat(it) }
        val gltf = """{"asset":{"version":"2.0"},"buffers":[{"uri":"data/scene.bin","byteLength":36}],"bufferViews":[{"buffer":0,"byteLength":36}],
            "accessors":[{"bufferView":0,"componentType":5126,"type":"VEC3","count":3}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}"""
        val files = ModelDownloads.modelFiles(zip("a.zip", "x/scene.gltf" to gltf.toByteArray(), "x/data/scene.bin" to bin.array(), "license.txt" to ByteArray(3), "../../out.bin" to ByteArray(3)))
        assertEquals(listOf("scene.gltf"), files.map { it.name })
        assertTrue(MeshConvert.convert(files[0], listOf(0xFFFFFF))!!.exists())
        assertTrue(tmp.root.walk().none { it.name == "out.bin" })
    }

    /** Android's file systems take names of up to 255 bytes; a Chinese letter has 3. */
    @Test fun zipWithALongChineseNameIsUnpacked() {
        val files = ModelDownloads.modelFiles(zip("a.zip", "\u6A21".repeat(110) + ".stl" to ByteArray(5)))
        assertEquals(listOf(5L), files.map { it.length() })
        assertTrue(files[0].name.endsWith("\u6A21.stl"))
        assertEquals("\u6A21".repeat(78) + ".stl", ModelDownloads.safeName("\u6A21".repeat(110) + ".stl"))
        assertEquals("a".repeat(116) + ".stl", ModelDownloads.safeName("a".repeat(200) + ".stl"))
    }

    /** Cut and altered zips: files, or an error the app shows; never anything outside the zip's own folder. */
    @Test(timeout = 120_000) fun damagedZipsEndCleanly() {
        val good = zip("good.zip", "part.stl" to "solid ".repeat(40).toByteArray(), "x/part.stl" to ByteArray(300) { it.toByte() }, "notes.txt" to ByteArray(9)).readBytes()
        val dir = tmp.newFolder("damaged")
        ReaderFuzz.damage(good, 3000) { what, bytes ->
            val f = java.io.File(dir, "a.zip").apply { writeBytes(bytes) }
            ReaderFuzz.guard(what) {
                try {
                    for (m in ModelDownloads.modelFiles(f)) assertTrue(what, m.isFile && m.canonicalPath.startsWith(java.io.File(dir, "a_files").canonicalPath + java.io.File.separator))
                } catch (_: java.io.IOException) {
                } catch (_: ArchiveTooLargeException) {
                }
            }
            assertEquals(what, emptyList<String>(), dir.list()!!.toList() - listOf("a.zip", "a_files"))
        }
    }
}
