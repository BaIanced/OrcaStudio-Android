package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CreateNamedDocumentTest {
    private val known = mapOf("stl" to "application/vnd.ms-pki.stl", "json" to "application/json")

    /** The name of a second file, as android.os.FileUtils.splitFileName and buildUniqueFile make it (Android 10 to 15). */
    private fun second(name: String, type: String, types: Map<String, String>): String {
        val ext = name.substringAfterLast('.')
        val typeFromExt = types[ext.lowercase()] ?: "application/octet-stream"
        val extFromType = types.entries.firstOrNull { it.value == type }?.key
        return if (type == typeFromExt || ext == extFromType) "${name.substringBeforeLast('.')} (1).$ext"
        else "$name (1)" + (extFromType?.let { ".$it" } ?: "")
    }

    @Test
    fun secondFileKeepsItsExtension() {
        // A device that knows few extensions, and one that knows 3MF too.
        for (types in listOf(known, known + ("3mf" to "model/3mf")))
            for (name in listOf("x.gcode", "x.3mf", "x.gcode.3mf", "x.stl", "x.STL", "x.json", "x.scad", "x.osbk"))
                assertEquals(
                    "${name.substringBeforeLast('.')} (1).${name.substringAfterLast('.')}",
                    second(name, documentType(name, types::get), types),
                )
    }

    @Test
    fun theOldTypeLostTheExtension() = assertEquals("x.gcode (1)", second("x.gcode", "text/x.gcode", known))

    @Test
    fun nameWithoutExtension() = assertEquals("application/octet-stream", documentType("plate", known::get))
}
