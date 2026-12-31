package app.orcaandroid.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.InspectorInfo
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
 * text fields other than [rowKeys] ones get the keys first.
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
    return then(RowKeysElement { down ->
        when {
            running[0]?.isActive == true -> true
            move(down) -> true
            !holdsFocus(down, state.canScrollBackward, state.canScrollForward) -> false
            else -> { seek(down); true }
        }
    }).focusProperties {
        // Focus moves that don't come through the keys above (Compose's own D-pad handling) start the scroll here.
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

/**
 * For a single-line text field: up and down go to the previous / next row instead of moving the cursor, which would
 * keep a D-pad in the field. In a [scrollingFocus] column that includes the scrolling.
 */
internal fun Modifier.rowKeys(): Modifier = this then FieldKeysElement

/** The row a plain up or down press asks for: true for the next one, null for any other key. */
private fun KeyEvent.rowDown(): Boolean? = when {
    type != KeyEventType.KeyDown || isCtrlPressed || isAltPressed || isMetaPressed -> null
    key == Key.DirectionDown -> true
    key == Key.DirectionUp -> false
    else -> null
}

/** The column's up / down handling. A node, so that a field finds it in its own window only, not from a dialog. */
private data class RowKeysElement(val onRow: (down: Boolean) -> Boolean) : ModifierNodeElement<RowKeysNode>() {
    override fun create() = RowKeysNode(onRow)
    override fun update(node: RowKeysNode) { node.onRow = onRow }
    override fun InspectorInfo.inspectableProperties() { name = "scrollingFocus" }
}

private class RowKeysNode(var onRow: (Boolean) -> Boolean) : Modifier.Node(), KeyInputModifierNode, TraversableNode {
    override val traverseKey: Any get() = RowKeysNode::class
    override fun onPreKeyEvent(event: KeyEvent) = false
    override fun onKeyEvent(event: KeyEvent) = event.rowDown()?.let(onRow) ?: false
}

private object FieldKeysElement : ModifierNodeElement<FieldKeysNode>() {
    override fun create() = FieldKeysNode()
    override fun update(node: FieldKeysNode) {}
    override fun InspectorInfo.inspectableProperties() { name = "rowKeys" }
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}

private class FieldKeysNode : Modifier.Node(), KeyInputModifierNode, CompositionLocalConsumerModifierNode {
    // Before the field: it consumes up and down as cursor keys.
    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        val down = event.rowDown() ?: return false
        val column = findNearestAncestor(RowKeysNode::class) as? RowKeysNode
        return column?.onRow?.invoke(down)
            ?: currentValueOf(LocalFocusManager).moveFocus(if (down) FocusDirection.Down else FocusDirection.Up)
    }
    override fun onKeyEvent(event: KeyEvent) = false
}

/** verticalScroll whose rows a D-pad reaches one by one ([scrollingFocus]). */
@Composable
internal fun Modifier.verticalFocusScroll(state: ScrollState = rememberScrollState()): Modifier =
    scrollingFocus(state).verticalScroll(state)

/**
 * verticalScroll for plain text, which has no rows to focus: the text itself takes focus while it is longer than its
 * place, and a D-pad's up and down scroll it. At an end the keys leave it for the buttons.
 */
@Composable
internal fun Modifier.verticalTextScroll(state: ScrollState = rememberScrollState()): Modifier {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 96.dp.toPx() }
    return onKeyEvent {
        val down = it.rowDown()
        if (down == null || !holdsFocus(down, state.canScrollBackward, state.canScrollForward)) false
        else { scope.launch { state.animateScrollBy(if (down) step else -step) }; true }
    }.focusable(state.canScrollBackward || state.canScrollForward).verticalScroll(state)
}
