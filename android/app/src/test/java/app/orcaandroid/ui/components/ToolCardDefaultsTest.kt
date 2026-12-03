package app.orcaandroid.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolCardDefaultsTest {
    @Test fun narrowPortraitViewKeepsMostOfItFree() =
        assertEquals(0.45f * 700, ToolCardDefaults.floatingMaxHeight(360.dp, 700.dp).value, 0.01f)

    @Test fun wideLandscapeViewUsesTheHeightAboveTheBar() =
        assertEquals(328f, ToolCardDefaults.floatingMaxHeight(900.dp, 400.dp).value, 0.01f)

    @Test fun neverSmallerThanAHeaderAndARow() =
        assertEquals(96f, ToolCardDefaults.floatingMaxHeight(300.dp, 120.dp).value, 0.01f)
}
