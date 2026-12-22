package app.orcaandroid.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScadDraftTest {
    private val none = ScadParam.encode(emptyMap())
    private fun draft(source: String, saved: Int? = null, values: String = none) =
        ScadDraft("a.scad", "", source, values, saved = saved)

    @Test fun editedCodeIsKept() = assertTrue(draft("cube(5);", saved = draftKey("cube(1);", none)).lostBy("sphere(1);", none))

    @Test fun codeThatExistsElsewhereIsNot() {
        assertFalse(draft("cube(5);", saved = draftKey("cube(5);", none)).lostBy("sphere(1);", none))
        assertFalse(draft("cube(5);").lostBy("sphere(1);", none) { it == draftKey("cube(5);", none) })
        assertFalse(draft("cube(5);").lostBy("cube(5);", none))
        assertFalse(draft(ScadExamples.BOX.source).lostBy("sphere(1);", none))
        assertFalse(draft("  \n").lostBy("sphere(1);", none))
    }

    @Test fun roundTripAndAtomicWrite() {
        val f = File.createTempFile("draft", ".json")
        try {
            val d = ScadDraft("a.scad", "/x.scad", "cube(2);\n", none, "a.scad", 7)
            writeAtomic(f, "old")
            writeAtomic(f, d.encode())
            val back = ScadDraft.decode(f.readText())!!
            assertEquals(d.source, back.source)
            assertEquals(d.saved, back.saved)
            assertEquals(d.onPlate, back.onPlate)
            assertFalse(File(f.path + ".tmp").exists())
        } finally {
            f.delete()
        }
    }
}
