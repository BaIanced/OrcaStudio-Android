package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.ObjectIds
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

    /** The engine's ids decide where a scene has them: [ids] per object as "object:copies:parts". */
    private fun known(vararg ids: String) = scene(*Array(ids.size) { O("cube") }).copy(ids = ids.map { s ->
        val (o, copies, parts) = s.split(":").map { part -> part.split(",").map { it.toLong() } }
        ObjectIds(o.single(), copies, parts)
    })
    private val three = known("1:11:21", "2:12,13,14:22,23,24", "3:15:25")

    @Test fun idsTellTwinsApart() {
        assertEquals(1, objectNow(2, three, known("1:11:21", "3:15:25")))
        assertNull(objectNow(1, three, known("1:11:21", "3:15:25")))
        // One went and one came: as many objects as before, but not the same.
        assertNull(objectNow(1, three, known("1:11:21", "3:15:25", "4:16:26")))
        assertEquals(1, objectNow(2, three, known("1:11:21", "3:15:25", "4:16:26")))
        // Made anew in its place.
        assertEquals(1, objectNow(1, three, known("1:11:21", "9:12:22", "3:15:25")))
    }

    /** An AI client's edit that waited behind a delete. */
    @Test fun aCopyNamedBeforeADeleteIsFoundOrGone() {
        val fewer = known("2:12,14:23,24", "3:15:25")
        assertEquals(1 to 0, copyNow(2, 0, three, fewer))
        assertEquals(0 to 1, copyNow(1, 2, three, fewer))
        assertNull(copyNow(1, 1, three, fewer))
        assertNull(copyNow(0, 0, three, fewer))
        assertEquals(1 to 2, copyNow(1, 2, three, three))
    }

    @Test fun theSelectedCopyAndPartMoveUp() {
        val fewer = known("2:12,14:23,24", "3:15:25")
        assertEquals(Selection(0, 1), Selection(1, 2).after(three, fewer))
        assertEquals(Selection(0, 0, 0), Selection(1, 0, 1).after(three, fewer))
        // Gone: the number stays, the selection then takes one that exists.
        assertEquals(Selection(0, 1), Selection(1, 1).after(three, fewer))
        assertEquals(Selection(1), Selection(2).after(three, fewer))
        assertNull(Selection(0).after(three, fewer))
        // Without ids as before.
        assertEquals(Selection(0, 2, 1), Selection(1, 2, 1).after(scene(O("A"), O("B")), scene(O("B"))))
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
