package app.orcaandroid.render

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the shader sources and the arrays the app hands them have to agree on. */
class ShadersTest {
    /** The size a shader declares for the uniform array [name]. */
    private fun declared(src: String, name: String) = Regex("""uniform \w+ $name\[(\d+)]""").find(src)!!.groupValues[1].toInt()

    @Test fun everyPaintableFilamentHasItsOwnColour() {
        // With 16 slots, filaments 17 to 32 were drawn in the colour of filament 16.
        val colors = List(20) { floatArrayOf(it / 20f, 1f - it / 20f, 0.5f) }
        val sent = Shaders.filamentColors(colors)
        for (i in colors.indices) assertArrayEquals("filament ${i + 1}", colors[i], sent.copyOfRange(i * 3, i * 3 + 3), 0f)
        assertArrayEquals(floatArrayOf(0.8f, 0.8f, 0.8f), sent.copyOfRange(60, 63), 0f)
        val slots = sent.size / 3
        assertEquals(slots, declared(Shaders.PATH_VS, "uFilamentColors"))
        for (name in listOf("uFilamentColors", "uMatA", "uMatB", "uMatP")) assertEquals(name, slots, declared(Shaders.MESH_FS, name))
        // Every index into them stops at the last one.
        val clamps = Regex("""clamp\((?:type - 100?|int\(aValue \+ 0\.5\)), 0, (\d+) - 1\)""").findAll(Shaders.MESH_FS + Shaders.PATH_VS).map { it.groupValues[1].toInt() }.toList()
        assertEquals(List(5) { slots }, clamps)
    }

    @Test fun meshShaderFitsTheSmallestUniformSpace() {
        // ES 3.0 promises 224 fragment uniform vectors; each scalar or vector counts as one here.
        val used = Regex("""uniform (?:\w+ )?(\w+) \w+(?:\[(\d+)])?;""").findAll(Shaders.MESH_FS).sumOf { it.groupValues[2].ifEmpty { "1" }.toInt() }
        assertTrue("$used vectors", used in 128..224)
    }
}
