package app.orcaandroid.net

import app.orcaandroid.ui.models.nameKey
import app.orcaandroid.ui.models.pageFileName
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelDownloadsTypeTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun typed(name: String, content: ByteArray): String =
        ModelDownloads.typed(File(folder.newFolder(), name).apply { writeBytes(content) }).name

    private fun typed(name: String, text: String) = typed(name, text.toByteArray())

    private fun binaryStl(triangles: Int, declared: Int = triangles) = ByteArray(84 + 50 * triangles).also {
        ByteBuffer.wrap(it, 80, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(declared)
    }

    private fun zip(vararg names: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> names.forEach { z.putNextEntry(ZipEntry(it)); z.write(1); z.closeEntry() } }
        return out.toByteArray()
    }

    private val asciiStl = "solid cube\n facet normal 0 0 1\n"

    @Test
    fun aNameTheAppOpensStays() {
        assertEquals("a.stl", typed("a.stl", "anything"))
        assertEquals("a.GCODE", typed("a.GCODE", "G28\n"))
        assertEquals("p.orca_filament", typed("p.orca_filament", zip("a.json")))
    }

    @Test
    fun contentDecidesWithoutAUsableName() {
        assertEquals("Benchy.3mf", typed("Benchy", zip("[Content_Types].xml", "3D/3dmodel.model")))
        assertEquals("Benchy v1.2.stl", typed("Benchy v1.2", binaryStl(3)))
        assertEquals("x.stl", typed("x.bin", binaryStl(3, declared = 0)))
        assertEquals("x.stl", typed("x.bin", asciiStl))
        assertEquals("x.json", typed("x.bin", "{\"type\": \"filament\"}"))
        assertEquals("x.gltf", typed("x", "{\"asset\":{\"version\":\"2.0\"},\"meshes\":[]}"))
        assertEquals("x.glb", typed("x", "glTF\u0002"))
        assertEquals("x.fbx", typed("x.bin", "Kaydara FBX Binary  \u0000\u001a\u0000"))
        assertEquals("x.dae", typed("x", "<?xml version=\"1.0\"?>\n<COLLADA version=\"1.4.1\"/>"))
        assertEquals("x.step", typed("x.php", "ISO-10303-21;\nHEADER;"))
        assertEquals("x.obj", typed("x", "# Blender\nmtllib a.mtl\no Cube\nv 1.0 -1.0 1.0\n"))
        assertEquals("x.scad", typed("x", "// box\nmodule box() { cube(10); }"))
        assertEquals("x.gcode", typed("x.bin", "; HEADER_BLOCK_START\n"))
        assertEquals("x.svg", typed("x", "<?xml version=\"1.0\"?>\n<!-- <html> -->\n<svg xmlns=\"a\"/>"))
        assertEquals("x.zip", typed("x.bin", zip("part.stl")))
        assertEquals("x.3mf", typed("x.zip", zip("3D/3dmodel.model")))
    }

    @Test
    fun aModelUnderAWrongExtensionIsStillFound() {
        assertEquals("part.stl", typed("part.txt", asciiStl))
        assertEquals("part.stl", typed("part.txt", binaryStl(2)))
        assertEquals("preset.json", typed("preset.txt", " {\"type\": \"filament\"}"))
        assertEquals("Dragon.3mf", typed("Dragon.v2", zip("3D/3dmodel.model")))
    }

    @Test
    fun otherFilesKeepTheirExtension() {
        assertEquals("a.bgcode", typed("a.bgcode", "GCDE\u0001\u0000\u0000\u0000"))
        assertEquals("a.bgcode", typed("a.bin", "GCDE\u0001\u0000"))
        assertEquals("notes.txt", typed("notes.txt", "Print it with 3 walls."))
        assertEquals("script.txt", typed("script.txt", "function go() {}"))
        assertEquals("doc.docx", typed("doc.docx", zip("word/document.xml")))
        // A size that only happens to fit 50-byte steps doesn't make a picture an STL.
        assertEquals("p.png", typed("p.png", binaryStl(4, declared = 999)))
        assertEquals("login", typed("login", "<!DOCTYPE html><html><svg/></html>"))
        assertEquals("x.bin", typed("x.bin", ByteArray(500)))
        for (name in listOf("a.bgcode", "notes.txt", "login", "x.bin")) assertFalse(ModelDownloads.isOpenable(name))
        for (name in listOf("a.bgcode", "notes.txt", "login", "x.bin", "a.zip")) assertFalse(ModelDownloads.isModel(name))
        for (name in listOf("a.STL", "a.gcode", "a.gcode.3mf", "a.drc", "a.scad")) assertTrue(name, ModelDownloads.isModel(name))
    }

    @Test
    fun aRenameDoesNotOverwrite() {
        val dir = folder.newFolder()
        File(dir, "x.stl").writeText("old")
        val file = File(dir, "x.bin").apply { writeText(asciiStl) }
        assertEquals("x-1.stl", ModelDownloads.typed(file).name)
        assertEquals("old", File(dir, "x.stl").readText())
    }

    @Test
    fun theNameThatSaysMostWins() {
        assertEquals("b.3mf", ModelDownloads.pickName(listOf("x.bin", "b.3mf", "c.stl")))
        assertEquals("plate.bgcode", ModelDownloads.pickName(listOf("download", "plate.bgcode", "get.php")))
        assertEquals("Benchy", ModelDownloads.pickName(listOf("", null, "Benchy", "get.php")))
    }

    @Test
    fun longNamesKeepTheirExtension() {
        val name = ModelDownloads.safeName("a".repeat(200) + ".3mf")
        assertEquals(120, name.length)
        assertTrue(name.endsWith(".3mf"))
        assertEquals("", ModelDownloads.extensionOf("Benchy v1.2"))
    }

    @Test
    fun pageFilesShowTheirLinkNameOrNone() {
        assertEquals("vase.stl" to "vase.stl", pageFileName("vase.stl", "other.stl", "1a2b.bin"))
        assertEquals("other.stl" to "other.stl", pageFileName("", "other.stl", "1a2b.bin"))
        val (save, shown) = pageFileName("", null, "0f8e6a1c-1111-2222-3333-444455556666.json")
        assertEquals("model.json", save)
        assertNull(shown)
        assertEquals("", pageFileName(null, null, "0f8e6a1c.txt").first)
        assertEquals("blob:https://a/1", nameKey("blob:https://a/1"))
        assertEquals("data:79:" + "A".repeat(64), nameKey("data:x;base64," + "A".repeat(65)))
    }
}
