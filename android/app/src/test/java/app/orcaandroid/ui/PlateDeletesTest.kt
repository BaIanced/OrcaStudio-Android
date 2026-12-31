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
}
