package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which object the selection is on after a step that shifts the object numbers ([objectNow]). */
class ObjectNowTest {
    private val v = Vec3(0f, 0f, 0f)
    private data class O(val name: String, val x: Float = 0f)
    private fun scene(vararg objects: O) = Scene(objects = objects.mapIndexed { i, o ->
        SceneObject(i, o.name, 12, emptyMap(), emptyList(), listOf(Instance(0, 0, Vec3(o.x, 0f, 0f), v, v, v, v, v)), emptyList(), false)
    })

    /** A is deleted, B selected, then Undo brings A back in front of it. */
    @Test fun anUndoneDeleteKeepsTheSelectedObject() {
        assertEquals(1, objectNow(0, scene(O("B"), O("C")), scene(O("A"), O("B"), O("C"))))
        assertEquals(1, objectNow(0, scene(O("cube", 1f), O("cube", 2f)), scene(O("cube", 0f), O("cube", 1f), O("cube", 2f))))
    }

    @Test fun aDeleteBeforeItShiftsItDown() = assertEquals(0, objectNow(1, scene(O("A"), O("B"), O("C")), scene(O("B"), O("C"))))

    @Test fun anObjectThatIsGoneIsNotSelected() = assertNull(objectNow(1, scene(O("A"), O("B"), O("C")), scene(O("A"), O("C"))))

    @Test fun anEditOfTheObjectKeepsItsNumber() = assertEquals(1, objectNow(1, scene(O("A"), O("B")), scene(O("A"), O("B", 9f))))

    @Test fun aMovedObjectIsFoundByItsName() {
        assertEquals(0, objectNow(1, scene(O("A"), O("B")), scene(O("B", 9f))))
        // Two of a kind that both moved: the one with its number.
        assertEquals(0, objectNow(0, scene(O("cube", 1f), O("cube", 2f), O("C")), scene(O("cube", 11f), O("cube", 12f))))
    }

    /** An AI tool's scene that arrives after the one of a later edit must not bring the older plate back. */
    @Test fun aSceneTheEngineMadeEarlierIsOlder() {
        val now = Scene(meshVersion = 8, paintVersion = 3)
        assertTrue(Scene(meshVersion = 7, paintVersion = 3).olderThan(now))
        assertTrue(Scene(meshVersion = 8, paintVersion = 2).olderThan(now))
        assertFalse(now.copy(canUndo = true).olderThan(now))
        assertFalse(Scene(meshVersion = 9, paintVersion = 3).olderThan(now))
        assertFalse(now.olderThan(Scene()))
    }
}
