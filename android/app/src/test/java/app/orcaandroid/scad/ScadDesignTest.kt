package app.orcaandroid.scad

import app.orcaandroid.core.SceneObject
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** [ScadDesign]: the design kept with an object in the project file. What does not come back here is lost with the editor. */
class ScadDesignTest {
    private val root: File = Files.createTempDirectory("designs").toFile()

    @After fun cleanUp() { root.deleteRecursively() }

    private fun obj(module: String) = SceneObject(0, "part", 0, emptyMap(), emptyList(), emptyList(), emptyList(), false, module)

    @Test fun aDesignComesBackFromItsObject() {
        val d = ScadDesign("lid.scad", "// \"lid\"\nname = \"x\";\r\n\ttext(\"\\n ü %\");\n", mapOf("round" to true, "label" to "A, \"B\""),
            mapOf("lib/a.scad" to "module a() {}\n"), pieces = true)
        assertEquals(d, ScadDesign.of(obj(d.encode())))
        // The 3MF keeps it in an XML attribute, where a line break turns into a space.
        assertFalse(d.encode().any { it == '\n' || it == '\r' || it == '\t' })
        for (other in listOf("", "part", "openscad:{", "openscad")) assertNull(other, ScadDesign.of(obj(other)))
    }

    /** A design with every field set to something else than its default. */
    @Test fun everyFieldOfTheBuildersShapesComesBack() {
        val ring = Loop(listOf(P2(0.0, 0.0), P2(10.0, 0.0), P2(10.0, 8.0)), listOf(0.0, 0.5, -0.25), hole = true)
        val drawing = Sketch(listOf(ring, Loop(listOf(P2(20.0, 0.0), P2(30.0, 5.0)), open = true)),
            listOf(Con(Con.Kind.LENGTH, Side(0, 1), value = 12.5, dim = "W"), Con(Con.Kind.EQUAL, Side(0, 0), Side(0, 2)), Con(Con.Kind.PLUMB, Side(0, 1))))
        val full = Shape(4, Shape.Kind.SKETCH, "Lid", D3(1.0, 2.0, 3.0), D3(4.0, 5.0, 6.0), D3(7.0, 8.0, 9.0), hole = true, mirror = D3(1.0, 0.0, 0.0),
            extra = mapOf(Shape.EDGE to 0.4), text = "a", file = "/f/part.stl", repeat = Repeat(true, 4, D3(1.0, 2.0, 3.0), 180.0, D3(5.0, 0.0, 0.0)),
            sketch = drawing, top = Sketch(listOf(ring)), path = Sketch(listOf(ring.copy(open = true, hole = false))), bind = mapOf("size.x" to "W"),
            children = listOf(Shape(3, Shape.Kind.TUBE, "Tube", D3(9.0, 9.0, 1.0))), filament = 2,
            faces = listOf(FaceOp(D3(1.0, 1.0, 1.0), D3(1.0, 0.0, 0.0), D3(0.0, 1.0, 0.0), listOf(listOf(P2(0.0, 0.0), P2(1.0, 0.0), P2(0.0, 1.0))), -2.5)))
        val plain = Shape(0, Shape.Kind.BOX, "", D3())
        for (f in Shape::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.isSynthetic }) {
            f.isAccessible = true
            assertNotEquals("${f.name}: set it here too, so that it is checked", f.get(plain), f.get(full))
        }
        val design = ShapeDesign(listOf(full), listOf(Dim("W", 12.5, 1.0, 50.0, 0.5)), nextId = 9)
        assertEquals(design, ScadDesign.of(obj(ScadDesign("d", "cube(1);", emptyMap(), shapes = design).encode()))!!.shapes)
        for (kind in Shape.Kind.entries) assertEquals(kind, Shape.of(plain.copy(kind = kind).json()).kind)
    }

    /** scad_render's property tree reads every value as text, and vectors in OpenSCAD's own spelling. */
    @Test fun theValuesAsTheRendererReadsThem() {
        val o = JSONObject(ScadParam.encode(mapOf("n" to 25.0, "f" to 0.1, "neg" to -1e-3, "v" to listOf(1.0, 2.5), "b" to false, "s" to "a\"b")))
        assertEquals(mapOf("n" to "25", "f" to "0.1", "neg" to "-0.001", "v" to "[1, 2.5]", "b" to "false", "s" to "a\"b"), o.keys().asSequence().associateWith { o.get(it).toString() })
    }

    @Test fun theParametersOpenScadReports() {
        val params = ScadParam.parse(JSONObject("""{"parameters":[
            {"name":"w","type":"number","initial":25,"min":5,"max":100,"step":0.25,"caption":"Width","group":"Box"},
            {"name":"v","type":"number","initial":[1,2]},
            {"name":"on","type":"boolean","initial":true},
            {"name":"t","type":"string","initial":"hi","maxLength":8},
            {"name":"c","type":"number","initial":2,"options":[{"name":"small","value":1},{"name":"big","value":2}]},
            {"type":"number"}]}"""))
        assertEquals(ScadParam("w", "Width", "Box", ScadParam.Kind.NUMBER, 25.0, 5.0, 100.0, 0.25), params[0])
        assertEquals(ScadParam("v", "", "", ScadParam.Kind.VECTOR, listOf(1.0, 2.0)), params[1])
        assertEquals(ScadParam("on", "", "", ScadParam.Kind.BOOLEAN, true), params[2])
        assertEquals(ScadParam("t", "", "", ScadParam.Kind.STRING, "hi", maxLength = 8), params[3])
        assertEquals(ScadParam("c", "", "", ScadParam.Kind.CHOICE, 2.0, options = listOf("small" to 1.0, "big" to 2.0)), params[4])
        assertEquals("one without a name does not take the others along", 5, params.size)
    }

    private fun put(path: String, text: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    @Test fun theFilesADesignIncludesTravelWithIt() {
        val main = put("a/main.scad", "")
        put("a/lib/one.scad", "use <two.scad>\ninclude <../main2.scad>")
        put("a/lib/two.scad", "use <one.scad>")
        put("a/main2.scad", "x = 1;")
        put("shared/up.scad", "y = 1;")
        put("a/unused.scad", "")
        val source = "include <lib/one.scad>\nuse <../shared/up.scad>\n// use <unused.scad>\n/* include <unused.scad> */\nuse <MCAD/gears.scad>\n"
        val files = ScadDeps.collect(source, main.path)
        assertEquals(setOf("lib/one.scad", "lib/two.scad", "main2.scad", "../shared/up.scad"), files.keys)

        // Unpacked elsewhere, every path the source names leads to its file again.
        val copy = ScadDesign("main.scad", source, emptyMap(), files).unpack(File(root, "elsewhere/copy"))
        assertEquals(source, copy.readText())
        for ((path, text) in files) assertEquals(path, text, File(copy.parentFile, path).readText())
    }

    /** The files come out of a project someone else may have made. */
    @Test fun aDesignCannotWriteOutsideItsFolder() {
        val dir = File(root, "designs/one")
        put("designs/two/kept.scad", "kept")
        ScadDesign("../../evil.scad", "x", emptyMap(), mapOf("a/../../two/kept.scad" to "evil", "lib/../../../evil.scad" to "evil", "ok.scad" to "ok")).unpack(dir)
        assertEquals("kept", File(root, "designs/two/kept.scad").readText())
        assertTrue(root.walkTopDown().filter { it.isFile && it.name == "evil.scad" }.all { it.path.startsWith(dir.path + File.separator) })
        assertTrue(dir.walkTopDown().any { it.name == "ok.scad" })
    }
}
