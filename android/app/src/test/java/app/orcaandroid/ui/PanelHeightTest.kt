package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelHeightTest {
    @Test fun `without a tool the panel has its own height`() {
        assertEquals(PANEL_LOW, panelHeight(0f, 0f, tool = false), 0f)
        assertEquals(400f, panelHeight(400f, 0f, tool = false), 0f)
    }

    @Test fun `an open tool lowers the panel and closing it brings the height back`() {
        assertEquals(PANEL_LOW, panelHeight(400f, 0f, tool = true), 0f)
        assertEquals(400f, panelHeight(400f, 0f, tool = false), 0f)
    }

    @Test fun `a panel that is lower already stays`() = assertEquals(60f, panelHeight(60f, 0f, tool = true), 0f)

    @Test fun `a height dragged to while the tool is open wins`() = assertEquals(300f, panelHeight(300f, 300f, tool = true), 0f)
}
