package app.orcaandroid.ui.prepare

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Volume
import app.orcaandroid.core.VolumeType
import app.orcaandroid.ui.SceneState
import app.orcaandroid.ui.Selection
import app.orcaandroid.ui.Tool
import org.junit.Assert.assertEquals
import org.junit.Test

class FilamentRowTest {
    private val o = Vec3(0f, 0f, 0f)
    private fun obj(index: Int, own: String?, vararg parts: Pair<VolumeType, String?>) = SceneObject(index, "o$index", 12, listOfNotNull(own?.let { "extruder" to it }).toMap(),
        parts.mapIndexed { i, (type, e) -> Volume(i, "p$i", type, listOfNotNull(e?.let { "extruder" to it }).toMap(), o, o) }, emptyList<Instance>(), emptyList(), false)

    @Test fun thePartsOwnFilamentCounts() {
        assertEquals(setOf(1), filamentsOf(listOf(obj(0, null, VolumeType.PART to null))))
        assertEquals(setOf(3), filamentsOf(listOf(obj(0, "3", VolumeType.PART to null, VolumeType.PART to "0"))))
        assertEquals(setOf(2, 3), filamentsOf(listOf(obj(0, "3", VolumeType.PART to null, VolumeType.PART to "2"))))
        // A blocker prints nothing, and the object's own is no part's here.
        assertEquals(setOf(2), filamentsOf(listOf(obj(0, "1", VolumeType.PART to "2", VolumeType.SUPPORT_BLOCKER to "4"))))
        assertEquals(setOf(1, 2), filamentsOf(listOf(obj(0, "2", VolumeType.PART to null), obj(1, null, VolumeType.PART to null))))
    }

    @Test fun shownWithASelectionAndAChoice() {
        val scene = Scene(objects = listOf(obj(0, null), obj(1, null)))
        val one = SceneState(scene = scene, selection = Selection(1))
        fun rows(s: SceneState, filaments: Int = 2, waiting: Boolean = false) = filamentRowObjects(s, filaments, waiting).map { it.index }
        assertEquals(listOf(1), rows(one))
        assertEquals(listOf(0, 1), rows(SceneState(scene = scene, multiSelection = listOf(Selection(0), Selection(0, 1), Selection(1)))))
        assertEquals(emptyList<Int>(), rows(one, filaments = 1))
        assertEquals(emptyList<Int>(), rows(one, waiting = true))
        assertEquals(emptyList<Int>(), rows(one.copy(selection = null)))
        assertEquals(emptyList<Int>(), rows(one.copy(selection = Selection(1, 0, 0))))
        assertEquals(emptyList<Int>(), rows(one.copy(tool = Tool.LayOnFace)))
        // The selection of a scene that has shrunk meanwhile.
        assertEquals(emptyList<Int>(), rows(one.copy(selection = Selection(7))))
    }
}
