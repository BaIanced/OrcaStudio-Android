package app.orcaandroid.ui.components

/**
 * A change that has to wait while something else is held: the selection of the 3D view while a released move still shows by its
 * offset, which goes with whatever is selected. Only the last one counts. Main thread only.
 */
internal class HeldChange {
    private var next: (() -> Unit)? = null
    private var held = false
    val waiting get() = next != null

    fun hold() { held = true }

    /** Runs [change] now, or at [release]. */
    fun run(change: () -> Unit) { if (held) next = change else change() }

    fun release() {
        held = false
        next?.also { next = null }?.invoke()
    }
}
