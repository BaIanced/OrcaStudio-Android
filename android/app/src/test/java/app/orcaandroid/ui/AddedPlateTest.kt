package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Plate
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddedPlateTest {
    private val v = Vec3(0f, 0f, 0f)

    /** A project with one object per entry of [on], standing on that plate. */
    private fun scene(plates: Int, vararg on: Int, undo: Boolean = true, redo: Boolean = false) = Scene(
        canUndo = undo, canRedo = redo,
        plates = List(plates) { Plate(it, 0f, 0f, "", on.count { p -> p == it }, emptyList(), null) },
        objects = on.mapIndexed { i, p -> SceneObject(i, "o$i", 12, emptyMap(), emptyList(), listOf(Instance(0, p, v, v, v, v, v, v)), emptyList(), false) },
    )

    private val added = AddedPlate(1, 0, scene(2, 0))

    @Test fun undoingThePlacementTakesThePlateToo() {
        assertTrue(added.placementUndone(scene(2, 0, 1), scene(2, 0, redo = true)))
        assertTrue(added.isGone(scene(1, 0, redo = true)))
    }

    @Test fun otherUndosLeaveThePlate() {
        assertFalse("still on the plate", added.placementUndone(scene(2, 0, 1), scene(2, 0, 1)))
        assertFalse("nothing was placed", added.placementUndone(scene(2, 0), scene(2, 0)))
        assertFalse("another object went too", added.placementUndone(scene(2, 0, 1), scene(2)))
        assertFalse("the user has more plates", added.placementUndone(scene(3, 0, 1), scene(3, 0)))
        assertFalse("nothing left to undo", added.placementUndone(scene(2, 0, 1), scene(2, 0, undo = false)))
        assertFalse("the step before was not the add", added.isGone(scene(3, 0)))
    }

    @Test fun redoBringsThePlacementWithThePlate() {
        assertFalse("not undone", added.plateRedone(scene(2, 0, redo = true)))
        added.undone = true
        assertTrue(added.plateRedone(scene(2, 0, redo = true)))
        assertFalse("nothing left to redo", added.plateRedone(scene(2, 0)))
    }

    @Test fun aPlateOfTheUserInItsPlaceIsNotTheAddedOne() {
        assertTrue(added.lives(scene(2, 0, 1)))
        assertFalse("deleted", added.lives(scene(1, 0)))
        added.undone = true
        assertTrue(added.lives(scene(1, 0, redo = true)))
        assertFalse("a new step", added.lives(scene(1, 0)))
        assertFalse("the user's plate", added.lives(scene(2, 0)))
    }
}
