package app.orcaandroid.ui

import app.orcaandroid.SliceProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class SliceStepTest {
    @Test fun doneBetweenPlatesShowsPreparing() =
        assertEquals(SliceProgress(0, "Preparing…"), sliceStep(100, "Done", platesLeft = true, preparing = "Preparing…"))

    @Test fun doneOnTheLastOrOnlyPlateStays() =
        assertEquals(SliceProgress(100, "Done"), sliceStep(100, "Done", platesLeft = false, preparing = "Preparing…"))

    @Test fun earlierStepsStay() =
        assertEquals(SliceProgress(40, "Infilling"), sliceStep(40, "Infilling", platesLeft = true, preparing = "Preparing…"))
}
