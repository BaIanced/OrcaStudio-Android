package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Add a slider": the variable it writes has a name OpenSCAD takes. */
class AddParameterTest {
    private fun add(text: String, label: String) = ScadSnippets.addParameter(text, label, mm = true, value = 2.0, min = 0.5, max = 10.0, step = 0.5)

    @Test fun aKeywordIsNoName() {
        for (label in listOf("Module", "for", "Use", "Function", "true", "Each"))
            assertEquals("v_" + label.lowercase(), add("cube(1);\n", label).third)
        val (text, _, name) = add("cube(1);\n", "Module")
        assertTrue(text, text.startsWith("// Module (mm)\n$name = 2; // [0.5:0.5:10]\n"))
    }

    @Test fun ordinaryNamesStay() {
        assertEquals("wall_thickness", ScadSnippets.identifier("Wall thickness"))
        assertEquals("module_size", ScadSnippets.identifier("Module size"))
        assertEquals("v_2nd_hole", ScadSnippets.identifier("2nd hole"))
        assertEquals("width_2", add("width = 5;\ncube(width);\n", "Width").third)
    }
}
