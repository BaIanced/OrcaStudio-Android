package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Plate
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether Done may throw a focus room visit away that left the mesh a plain wrap ([onlyWrapped]). */
class RoomOnlyWrappedTest {
    private val zero = Vec3(0f, 0f, 0f)
    private val one = Vec3(1f, 1f, 1f)
    private fun obj(index: Int, x: Float = 0f, triangles: Int = 12, settings: Map<String, String> = emptyMap(), copies: Int = 1) = SceneObject(
        index, "o$index", triangles, settings, emptyList(), List(copies) { Instance(it, 0, Vec3(x, 0f, 0f), zero, one, one, one, zero) }, emptyList(), false,
    )
    private fun scene(vararg objects: SceneObject, canUndo: Boolean = true) =
        Scene(objects = objects.toList(), plates = listOf(Plate(0, 0f, 0f, "", 1, emptyList(), null)), canUndo = canUndo)
    private val wrapped = scene(obj(0), obj(1), canUndo = false)

    @Test fun aVisitWithoutAStepIsOnlyTheWrap() = assertTrue(scene(obj(0), obj(1), canUndo = false).onlyWrapped(wrapped, 0))

    @Test fun shapesAddedAndTakenBackAreNothing() =
        assertTrue(scene(obj(0, x = 0.0001f, triangles = 24), obj(1)).onlyWrapped(wrapped, 0))

    @Test fun aModelThatCameInMeanwhileStays() = assertFalse(scene(obj(0), obj(1), obj(2)).onlyWrapped(wrapped, 0))

    @Test fun editsBesideTheShapesStay() {
        assertFalse(scene(obj(0), obj(1, x = 5f)).onlyWrapped(wrapped, 0))
        assertFalse(scene(obj(0, x = 5f), obj(1)).onlyWrapped(wrapped, 0))
        assertFalse(scene(obj(0, copies = 2), obj(1)).onlyWrapped(wrapped, 0))
        assertFalse(scene(obj(0, settings = mapOf("wall_loops" to "4")), obj(1)).onlyWrapped(wrapped, 0))
        assertFalse(scene(obj(0), obj(1)).copy(paintVersion = 1).onlyWrapped(wrapped, 0))
    }
}
