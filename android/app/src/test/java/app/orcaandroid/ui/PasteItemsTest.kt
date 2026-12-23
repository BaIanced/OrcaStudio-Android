package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Test

class PasteItemsTest {
    private val v = Vec3(0f, 0f, 0f)
    private fun obj(index: Int, name: String, tris: Int = 12, copies: Int = 1, settings: Map<String, String> = emptyMap()) = SceneObject(
        index, name, tris, settings, emptyList(), List(copies) { Instance(it, 0, v, v, v, v, v, v) }, emptyList(), false,
    )

    @Test fun anUnchangedPlatePastesTheSameObject() =
        assertEquals(listOf(1 to 0), pasteItems(listOf(obj(1, "b") to 0), listOf(obj(0, "a"), obj(1, "b"))))

    @Test fun aDeletedEarlierObjectDoesNotShiftThePaste() =
        assertEquals(listOf(0 to 0), pasteItems(listOf(obj(1, "b") to 0), listOf(obj(0, "b"), obj(1, "c"))))

    @Test fun anotherObjectAtThePlaceIsNotPasted() =
        assertEquals(emptyList<Pair<Int, Int>>(), pasteItems(listOf(obj(0, "a") to 0), listOf(obj(0, "b"))))

    @Test fun anEditedObjectIsFoundByName() {
        val edited = obj(0, "b", settings = mapOf("k" to "1"))
        assertEquals(listOf(0 to 0), pasteItems(listOf(obj(1, "b") to 0), listOf(edited, obj(1, "c"))))
        assertEquals(listOf(0 to 0), pasteItems(listOf(obj(1, "b") to 0), listOf(obj(0, "b", tris = 99))))
    }

    @Test fun aDeletedCopyIsLeftOut() =
        assertEquals(listOf(0 to 0), pasteItems(listOf(obj(0, "a", copies = 2) to 0, obj(0, "a", copies = 2) to 1), listOf(obj(0, "a"))))
}
