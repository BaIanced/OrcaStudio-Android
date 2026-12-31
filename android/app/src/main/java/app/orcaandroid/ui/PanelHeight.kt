package app.orcaandroid.ui

/** Height (dp) of the portrait panel until it is dragged, and the most it takes when a tool opens. */
internal const val PANEL_LOW = 132f

/**
 * Height (dp) of the portrait panel: [stored] (0 = never set), but at most [PANEL_LOW] while a [tool] is open, so the
 * tool's card has room above it. A height given to it since the tool was opened ([inTool], 0 = none) wins.
 */
internal fun panelHeight(stored: Float, inTool: Float, tool: Boolean): Float {
    val own = if (stored > 0f) stored else PANEL_LOW
    return if (!tool) own else if (inTool > 0f) inTool else minOf(own, PANEL_LOW)
}
