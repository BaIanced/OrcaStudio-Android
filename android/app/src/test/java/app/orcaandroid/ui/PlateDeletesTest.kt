package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which plate is active after a plate delete, its undo and its redo ([PlateDeletes]). */
class PlateDeletesTest {
    private val deletes = PlateDeletes()

    /** Plate 2 of 3 is active, plate 1 is deleted: it is plate 1 now. Undo and redo stay on it. */
    @Test fun theActivePlateStaysTheSamePlate() {
        assertEquals(0, deletes.deleted(listOf(0), 3, 1))
        assertEquals(1, deletes.undone(2, 3))
        assertEquals(0, deletes.redone(3, 2, 1))
        assertEquals(1, deletes.undone(2, 3))
    }

    @Test fun anotherPlateWasPickedBeforeTheRedo() {
        deletes.deleted(listOf(0), 3, 1)
        deletes.undone(2, 3)
        assertEquals(1, deletes.redone(3, 2, 2))
        assertEquals(2, deletes.undone(2, 3))
    }

    @Test fun theActivePlateItselfWent() {
        assertEquals(1, deletes.deleted(listOf(1), 3, 1))
        assertEquals(1, deletes.undone(2, 3))
        assertEquals(1, deletes.redone(3, 2, 1))
        // The last one: the one before it.
        assertEquals(0, deletes.deleted(listOf(1), 2, 1))
    }

    @Test fun severalAtOnceAndSeveralInARow() {
        assertEquals(1, deletes.deleted(listOf(3, 0, 1), 6, 4))
        assertEquals(0, deletes.deleted(listOf(0), 3, 1))
        assertEquals(1, deletes.undone(2, 3))
        assertEquals(4, deletes.undone(3, 6))
        assertEquals(1, deletes.redone(6, 3, 4))
        assertEquals(0, deletes.redone(3, 2, 1))
    }

    @Test fun anEditThatWaitedFindsItsPlateAgain() {
        val before = deletes.moment
        deletes.deleted(listOf(1, 3), 6, 0)
        assertEquals(listOf(0, null, 1, null, 2, 3), (0..5).map { deletes.now(it, before) })
        val after = deletes.moment
        // Picked after the delete: the number is right already.
        assertEquals(3, deletes.now(3, after))
        deletes.undone(4, 6)
        assertEquals(listOf(0, 2, 4, 5), (0..3).map { deletes.now(it, after) })
        val undone = deletes.moment
        deletes.redone(6, 4, 0)
        assertEquals(1, deletes.now(2, undone))
        assertNull(deletes.now(3, undone))
        // A plate added after the delete stands behind those the undo brings back.
        assertEquals(4, deletes.now(4, after))
    }

    @Test fun otherStepsAreNoPlateDeletes() {
        assertNull(deletes.undone(2, 2))
        deletes.deleted(listOf(0), 3, 1)
        // A plate added afterwards, its undo and its redo.
        assertNull(deletes.undone(3, 2))
        assertNull(deletes.redone(2, 3, 0))
        assertEquals(1, deletes.undone(2, 3))
        // A new delete drops the redo.
        assertEquals(0, deletes.deleted(listOf(2), 3, 0))
        assertEquals(0, deletes.undone(2, 3))
        assertEquals(0, deletes.redone(3, 2, 0))
        assertNull(deletes.redone(3, 2, 0))
    }

    @Test fun aSecondDeleteFindsItsPlatesAgain() {
        val tapped = deletes.moment
        deletes.deleted(listOf(1), 4, 0)
        // Plates 1 and 3 were ticked before plate 1 went.
        assertEquals(listOf(2), listOf(1, 3).mapNotNull { deletes.now(it, tapped) })
        assertEquals(0, deletes.deleted(listOf(2), 3, 0))
        assertEquals(listOf(0, null, 1, null), (0..3).map { deletes.now(it, tapped) })
        deletes.undone(2, 3)
        deletes.undone(3, 4)
        assertEquals(listOf(0, 1, 2, 3), (0..3).map { deletes.now(it, tapped) })
    }
}
