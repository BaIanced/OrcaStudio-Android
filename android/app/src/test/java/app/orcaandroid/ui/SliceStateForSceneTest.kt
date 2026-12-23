package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SliceStateForSceneTest {
    private val state = SliceState(previewPlate = 2, sliceError = 2 to "failed")

    @Test fun thePreviewLeavesADeletedPlate() {
        assertEquals(1, state.forScene(plates = 2, before = 3).previewPlate)
        assertEquals(0, state.forScene(plates = 0, before = 3).previewPlate)
    }

    @Test fun theErrorGoesWithADeletedPlate() = assertNull(state.forScene(plates = 2, before = 3).sliceError)

    @Test fun anEditOrANewPlateKeepsBoth() {
        for (plates in 3..4) {
            val next = state.forScene(plates, before = 3)
            assertEquals(2, next.previewPlate)
            assertEquals(2 to "failed", next.sliceError)
        }
    }
}
