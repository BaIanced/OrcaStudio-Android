package app.orcaandroid.ui.preview

import app.orcaandroid.ui.PreviewUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerCardTest {
    private val tops = listOf(0.2f, 0.4f, 0.6f, 0.75f, 0.9f)

    @Test fun aTypedLayerOrHeight() {
        assertEquals(0, layerFor("1", tops))
        assertEquals(4, layerFor(" 5 ", tops))
        assertEquals(1, layerFor("0.4", tops))
        // Between two layers' tops: the layer that has it.
        assertEquals(3, layerFor("0,61", tops))
        assertEquals(3, layerFor("0.61 mm", tops))
        assertEquals(4, layerFor("0.9MM", tops))
        assertEquals(0, layerFor("0.0", tops))
        // With "mm" a whole number is a height too.
        assertEquals(3, layerFor("3mm", listOf(1f, 2f, 2.5f, 3f)))
    }

    @Test fun whatIsNoLayerOfThePrint() {
        for (text in listOf("", "0", "6", "0.91", "1 mm", "-1", "abc", "mm", ".", "1.2.3", "99999999999", "1e1", "٣.a")) assertNull(text, layerFor(text, tops))
    }

    @Test fun aSingleLayerMovesAlone() {
        val range = PreviewUi(layerLow = 3, layerHigh = 4, moveEnd = 7)
        assertEquals(PreviewUi(layerLow = 3, layerHigh = 3), range.stepLayer(-1, 9))
        // The range stops at its lower end.
        assertEquals(PreviewUi(layerLow = 3, layerHigh = 3), range.stepLayer(-1, 9).stepLayer(-1, 9))
        val one = range.withOnlyLayer(true)
        assertEquals(PreviewUi(layerLow = 4, layerHigh = 4, onlyLayer = true, moveEnd = 7), one)
        assertEquals(PreviewUi(layerLow = 5, layerHigh = 5, onlyLayer = true), one.stepLayer(1, 9))
        assertEquals(PreviewUi(layerLow = 2, layerHigh = 2, onlyLayer = true), one.stepLayer(-1, 9).stepLayer(-1, 9))
        assertEquals(PreviewUi(layerLow = 9, layerHigh = 9, onlyLayer = true), one.showLayer(12, 9))
        assertEquals(PreviewUi(layerLow = 0, layerHigh = 0, onlyLayer = true), one.showLayer(0, 9).stepLayer(-1, 9))
        // Off again: everything up to that layer.
        assertEquals(PreviewUi(layerLow = 0, layerHigh = 4, moveEnd = 7), one.withOnlyLayer(false))
    }

    /** A typed layer under the range's lower end takes that end along; numbers of a higher print are cut. */
    @Test fun aRangeGivesWay() {
        assertEquals(PreviewUi(layerLow = 1, layerHigh = 1), PreviewUi(layerLow = 5, layerHigh = 8).showLayer(1, 9))
        assertEquals(PreviewUi(layerLow = 5, layerHigh = 5), PreviewUi(layerLow = 40, layerHigh = 80).stepLayer(1, 5))
    }

    @Test fun theCardFollowsItsRoom() {
        fun plan(room: Float, low: Boolean = false, two: Float? = 100f) = layerCardPlan(room, low, oneLine = 190f, twoLines = two, numbers = 80f, words = 130f)
        assertEquals(LayerCardPlan(false, LayerLabel.ONE_LINE, true), plan(416f))
        assertEquals(LayerCardPlan(false, LayerLabel.TWO_LINES, true), plan(330f))
        assertEquals(LayerCardPlan(false, LayerLabel.TWO_LINES, false), plan(300f))
        assertEquals(LayerCardPlan(false, LayerLabel.ONE_LINE, false), plan(400f, two = null))
        assertEquals(LayerCardPlan(false, LayerLabel.NUMBERS, false), plan(300f, two = null))
        // Low: one row, unless the slider would be too short.
        assertEquals(LayerCardPlan(true, LayerLabel.NUMBERS, false), plan(400f, low = true))
        assertEquals(LayerCardPlan(false, LayerLabel.TWO_LINES, true), plan(330f, low = true))
    }
}
