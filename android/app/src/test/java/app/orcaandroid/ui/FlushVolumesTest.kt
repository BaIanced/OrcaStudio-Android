package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlushVolumesTest {
    /** [n] filaments; the volume from slot i to j is [base] + 10 i + j, and nothing from a slot to itself. */
    private fun volumes(n: Int, base: Int) = List(n * n) { c -> if (c / n == c % n) 0f else (base + 10 * (c / n) + c % n).toFloat() }

    @Test fun anotherColourGetsNewVolumesAndTheOthersKeepTheirs() {
        val now = flushFollow(volumes(3, 100), listOf("red", "white", "blue"), listOf("red", "black", "blue"), volumes(3, 500))
        assertEquals(listOf(0f, 501f, 102f, 510f, 0f, 512f, 120f, 521f, 0f), now)
    }

    @Test fun aRemovedSlotTakesItsVolumesAlong() {
        assertEquals(listOf(0f, 102f, 120f, 0f), flushFollow(volumes(3, 100), listOf("a", "b", "c"), listOf("a", "c"), volumes(2, 500)))
        assertEquals(listOf(0f, 101f, 110f, 0f), flushFollow(volumes(3, 100), listOf("a", "b", "c"), listOf("a", "b"), volumes(2, 500)))
        assertEquals(listOf(0f), flushFollow(volumes(2, 100), listOf("a", "b"), listOf("b"), volumes(1, 500)))
    }

    @Test fun anAddedSlotIsCalculatedForEveryNozzle() {
        val two = volumes(2, 100) + volumes(2, 200)
        assertEquals(listOf(0f, 101f, 502f, 110f, 0f, 512f, 520f, 521f, 0f) + listOf(0f, 201f, 502f, 210f, 0f, 512f, 520f, 521f, 0f),
            flushFollow(two, listOf("a", "b"), listOf("a", "b", "c"), volumes(3, 500)))
    }

    @Test fun volumesOfAnotherShapeAreCalculatedAgain() {
        assertEquals(volumes(2, 500), flushFollow(listOf(1f, 2f, 3f), listOf("a", "b"), listOf("a", "b"), volumes(2, 500)))
        assertEquals(volumes(2, 500), flushFollow(emptyList(), emptyList(), listOf("a", "b"), volumes(2, 500)))
        assertEquals(3, flushFilaments(volumes(3, 0), 1))
        assertEquals(3, flushFilaments(volumes(3, 0) + volumes(3, 0), 2))
        assertEquals(3, flushFilaments(volumes(3, 0), 2)) // one block for both nozzles
        assertEquals(0, flushFilaments(listOf(1f, 2f), 1))
    }

    @Test fun volumesOutliveTheProcessPreset() {
        val edits = mapOf(FLUSH_MATRIX to "0,90,60,0", "prime_volume_mode" to "Saving", "layer_height" to "0.3")
        val state = UiState().let { it.copy(device = it.device.copy(print = "A", filaments = listOf(FilamentSlot("PLA")), overrides = mapOf(PresetType.PRINT to edits))) }
        val other = state.withPrint("B")
        assertEquals(mapOf(FLUSH_MATRIX to "0,90,60,0", "prime_volume_mode" to "Saving"), other.device.overrides[PresetType.PRINT])
        assertTrue(other.workspace.projectDirty)
        // The process picked again, without edits of its own: nothing changed.
        val clean = other.copy(workspace = other.workspace.copy(projectDirty = false)).withPrint("B")
        assertFalse(clean.workspace.projectDirty)
        assertNull(state.copy(device = state.device.copy(overrides = mapOf(PresetType.PRINT to mapOf("layer_height" to "0.3")))).withPrint("B").device.overrides[PresetType.PRINT])
    }
}
