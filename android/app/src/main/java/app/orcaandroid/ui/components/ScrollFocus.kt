package app.orcaandroid.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Focus may not leave a scrolling panel upwards or downwards while there is more of the panel that way. */
internal fun holdsFocus(down: Boolean, canScrollBackward: Boolean, canScrollForward: Boolean): Boolean =
    if (down) canScrollForward else canScrollBackward

/**
 * Moves focus, scrolling a step at a time while there is no row to move to. [move] fails as long as the next row is
 * out of reach; [scroll] returns false at the end of the panel, after which [move] may leave it.
 */
internal suspend fun moveOrScroll(move: () -> Boolean, scroll: suspend () -> Boolean): Boolean {
    while (!move()) if (!scroll()) return false
    return true
}

/**
 * For a vertically scrolling column, before its verticalScroll: D-pad / arrow up and down go to the previous / next
 * row, scrolling as needed, and leave the column only from its end. Compose's 2D focus search alone picks something
 * outside (the tab bar) when the next row is scrolled out of view. Left, right and Tab are untouched; sliders and
 * text fields get the keys first.
 */
@Composable
internal fun Modifier.scrollingFocus(state: ScrollState): Modifier {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // Less than a row, so no row is scrolled past.
    val step = with(LocalDensity.current) { 48.dp.toPx() }
    val running = remember { arrayOfNulls<Job>(1) }
    // Set when onExit held focus back: moveFocus counts such a cancelled move as done.
    val held = remember { booleanArrayOf(false) }
    fun move(down: Boolean): Boolean {
        held[0] = false
        return focus.moveFocus(if (down) FocusDirection.Down else FocusDirection.Up) && !held[0]
    }
    // The next step down or up, unless one is under way: scroll until a row can take focus.
    fun seek(down: Boolean) {
        if (running[0]?.isActive == true) return
        running[0] = scope.launch {
            moveOrScroll({ move(down) }) {
                val moved = state.scrollBy(if (down) step else -step) != 0f
                // The rows' positions are those of the last layout.
                if (moved) withFrameNanos { }
                moved
            }
        }
    }
    return onKeyEvent { e ->
        val down = e.key == Key.DirectionDown
        if (e.type != KeyEventType.KeyDown || (!down && e.key != Key.DirectionUp) ||
            e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) return@onKeyEvent false
        when {
            running[0]?.isActive == true -> true
            move(down) -> true
            !holdsFocus(down, state.canScrollBackward, state.canScrollForward) -> false
            else -> { seek(down); true }
        }
    }.focusProperties {
        // A text field moves focus on the D-pad itself and doesn't pass the key on: the scroll starts here too.
        onExit = {
            val down = requestedFocusDirection == FocusDirection.Down
            if ((down || requestedFocusDirection == FocusDirection.Up) &&
                holdsFocus(down, state.canScrollBackward, state.canScrollForward)) {
                cancelFocusChange()
                held[0] = true
                seek(down)
            }
        }
    }.focusGroup()
}
