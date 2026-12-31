package app.orcaandroid.ui

import android.view.KeyEvent
import app.orcaandroid.scad.D3

/** The open design is what the 3D view shows and edits: a design of shapes, or code in the design view of its own. */
internal val UiState.editsDesign: Boolean get() = chrome.screen == Screen.PREPARE && !design.scadHidden &&
    design.scad?.let { it.shapes != null || !design.scadOnPlate } == true

/** The plate's own editing keys: with a design open they would change objects behind it, unseen. Esc only closes and deselects. */
internal fun UiState.plateTakesKey(keyCode: Int): Boolean = !editsDesign || keyCode == KeyEvent.KEYCODE_ESCAPE

/** What a hardware key does to the shapes of the open design. */
internal sealed interface DesignKey {
    data object Delete : DesignKey
    data object Duplicate : DesignKey
    data object Group : DesignKey
    data object Ungroup : DesignKey
    data object Undo : DesignKey
    data object Redo : DesignKey
    data object SelectAll : DesignKey
    data class Hole(val on: Boolean) : DesignKey
    data class Move(val by: D3) : DesignKey
}

/**
 * The shape builder's keys (ShapesTab), for when the 3D view has the focus: a tap or a hovering mouse gives it to the view. There they
 * would reach the plate, where Delete removes the whole object and Ctrl+D every one. Null: not one of them.
 */
internal fun designKey(keyCode: Int, ctrl: Boolean, shift: Boolean): DesignKey? {
    val step = if (shift) 10.0 else 1.0
    return if (ctrl) when (keyCode) {
        KeyEvent.KEYCODE_D -> DesignKey.Duplicate
        KeyEvent.KEYCODE_G -> if (shift) DesignKey.Ungroup else DesignKey.Group
        KeyEvent.KEYCODE_Z -> if (shift) DesignKey.Redo else DesignKey.Undo
        KeyEvent.KEYCODE_Y -> DesignKey.Redo
        KeyEvent.KEYCODE_A -> DesignKey.SelectAll
        else -> null
    } else when (keyCode) {
        KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DEL -> DesignKey.Delete
        KeyEvent.KEYCODE_H -> DesignKey.Hole(true)
        KeyEvent.KEYCODE_S -> DesignKey.Hole(false)
        KeyEvent.KEYCODE_DPAD_LEFT -> DesignKey.Move(D3(-step, 0.0, 0.0))
        KeyEvent.KEYCODE_DPAD_RIGHT -> DesignKey.Move(D3(step, 0.0, 0.0))
        KeyEvent.KEYCODE_DPAD_UP -> DesignKey.Move(D3(0.0, step, 0.0))
        KeyEvent.KEYCODE_DPAD_DOWN -> DesignKey.Move(D3(0.0, -step, 0.0))
        KeyEvent.KEYCODE_PAGE_UP -> DesignKey.Move(D3(0.0, 0.0, step))
        KeyEvent.KEYCODE_PAGE_DOWN -> DesignKey.Move(D3(0.0, 0.0, -step))
        else -> null
    }
}

internal fun ShapeController.press(key: DesignKey) {
    when (key) {
        DesignKey.Delete -> delete()
        DesignKey.Duplicate -> duplicate()
        DesignKey.Group -> group()
        DesignKey.Ungroup -> ungroup()
        DesignKey.Undo -> undo()
        DesignKey.Redo -> redo()
        DesignKey.SelectAll -> selectAll()
        is DesignKey.Hole -> setHole(key.on)
        is DesignKey.Move -> move(key.by)
    }
}
