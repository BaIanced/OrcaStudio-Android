package app.orcaandroid.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orcaandroid.ui.Tool
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolCardFooterTest {
    @Test fun aLowViewHasNoFixedFooter() {
        fun fits(w: Dp, h: Dp) = ToolCardDefaults.footerFits(ToolCardDefaults.floatingMaxHeight(w, h))
        assertEquals(true, fits(344.dp, 500.dp))
        // The panel pulled up on a phone, a phone in landscape beside the side panel.
        assertEquals(false, fits(344.dp, 300.dp))
        assertEquals(false, fits(420.dp, 300.dp))
        assertEquals(true, fits(700.dp, 300.dp))
        // A phone in portrait at interface size 120 %: the Cut button was out of sight.
        assertEquals(true, fits(300.dp, 410.dp))
        // More of the body wanted.
        assertEquals(false, ToolCardDefaults.footerFits(225.dp, body = 120.dp))
        assertEquals(true, ToolCardDefaults.footerFits(Dp.Unspecified))
    }

    @Test fun theViewMakesRoomForACardButNotWithEachMeasuredPoint() {
        assertEquals(300, ToolCardDefaults.coveredBy(Tool.Cut(1f), 300, 600))
        assertEquals(300, ToolCardDefaults.coveredBy(Tool.LayOnFace, 300, 600))
        assertEquals(600, ToolCardDefaults.coveredBy(Tool.Measure, 300, 600))
        assertEquals(0, ToolCardDefaults.coveredBy(Tool.None, 300, 600))
    }

    @Test fun aCardWhoseOptionsLoadGrowsUp() {
        assertEquals(false, ToolCardDefaults.keepsTitle(moved = false, folding = false))
        assertEquals(true, ToolCardDefaults.keepsTitle(moved = false, folding = true))
        assertEquals(true, ToolCardDefaults.keepsTitle(moved = true, folding = false))
    }
}
