package app.orcaandroid.render

import app.orcaandroid.core.Vec3

/** When a running arrow drag ends because its arrow changed. */
class FaceArrowSwapTest {
    private fun arrow(x: Float = 0f, endsOnSwap: Boolean = true) = PlateView.FaceArrow(Vec3(x, 0f, 0f), Vec3(0f, 0f, 1f), 0f, endsOnSwap)

    @org.junit.Test fun pushPull_endsWhenGoneOrMoved() {
        org.junit.Assert.assertTrue(PlateView.FaceArrow.swapEndsDrag(arrow(), null))
        org.junit.Assert.assertTrue(PlateView.FaceArrow.swapEndsDrag(arrow(), arrow(1f)))
        org.junit.Assert.assertFalse(PlateView.FaceArrow.swapEndsDrag(arrow(), arrow()))
    }

    @org.junit.Test fun meshEdit_extrudeKeepsTheDragWhenTheSelectionIsReplaced() {
        org.junit.Assert.assertFalse(PlateView.FaceArrow.swapEndsDrag(arrow(endsOnSwap = false), null))
        org.junit.Assert.assertFalse(PlateView.FaceArrow.swapEndsDrag(arrow(endsOnSwap = false), arrow(1f, endsOnSwap = false)))
    }
}
