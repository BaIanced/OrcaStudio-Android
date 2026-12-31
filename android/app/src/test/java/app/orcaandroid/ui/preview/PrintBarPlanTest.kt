package app.orcaandroid.ui.preview

import org.junit.Assert.assertEquals
import org.junit.Test

class PrintBarPlanTest {
    private fun plan(room: Int, twoLinesFit: Boolean = true) =
        printBarPlan(room, oneLine = 130, twoLines = 75, time = 70, secondText = 80, secondIcon = 48, twoLinesFit = twoLinesFit)

    @Test fun theWordsGoOneByOneAsTheRoomShrinks() {
        assertEquals(PrintBarPlan(BarInfo.ONE_LINE, true), plan(210))
        assertEquals(PrintBarPlan(BarInfo.TWO_LINES, true), plan(209))
        // Time and weight before the second button's word.
        assertEquals(PrintBarPlan(BarInfo.TWO_LINES, false), plan(154))
        assertEquals(PrintBarPlan(BarInfo.TIME, false), plan(122))
        assertEquals(PrintBarPlan(BarInfo.NONE, true), plan(117))
        assertEquals(PrintBarPlan(BarInfo.NONE, false), plan(60))
        assertEquals(PrintBarPlan(BarInfo.NONE, false), plan(-40))
    }

    /** Large text: two lines would be cut by the bar's height. */
    @Test fun twoLinesOnlyWhereTheyFitTheHeight() {
        assertEquals(PrintBarPlan(BarInfo.ONE_LINE, false), plan(209, twoLinesFit = false))
        assertEquals(PrintBarPlan(BarInfo.TIME, true), plan(170, twoLinesFit = false))
        assertEquals(PrintBarPlan(BarInfo.TIME, false), plan(122, twoLinesFit = false))
    }
}
