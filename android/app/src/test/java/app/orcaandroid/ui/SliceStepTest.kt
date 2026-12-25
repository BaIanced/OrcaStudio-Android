package app.orcaandroid.ui

import app.orcaandroid.SliceProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SliceStepTest {
    @Test fun doneBetweenPlatesShowsPreparing() =
        assertEquals(SliceProgress(0, "Preparing…"), sliceStep(100, "Done", platesLeft = true, preparing = "Preparing…"))

    @Test fun doneOnTheLastOrOnlyPlateStays() =
        assertEquals(SliceProgress(100, "Done"), sliceStep(100, "Done", platesLeft = false, preparing = "Preparing…"))

    @Test fun onlyTheEngineDoneStepStartsThePreview() {
        assertTrue(isSliceDone(100, "Done"))
        assertFalse(isSliceDone(100, "Exporting G-code"))
        assertFalse(isSliceDone(90, "Done"))
    }

    @Test fun earlierStepsStay() =
        assertEquals(SliceProgress(40, "Infilling"), sliceStep(40, "Infilling", platesLeft = true, preparing = "Preparing…"))
}
