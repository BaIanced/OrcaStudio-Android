package app.orcaandroid.ui.settings

/**
 * The settings field being typed in. It hands its value on when it loses the focus, and a tap on Slice does not take the focus:
 * what has to use the settings as they stand on the screen calls [commit] first. Main thread only.
 */
internal object OpenField {
    private var field: Pair<Any, () -> Unit>? = null

    fun opened(owner: Any, commit: () -> Unit) { field = owner to commit }

    fun closed(owner: Any) { if (field?.first === owner) field = null }

    private var asked = false

    /** The value handed on waits for the answer to a question (a risky one). */
    fun asks() { asked = true }

    /** Hands on what is typed. False: a question about it is open now, so the settings aren't yet what the screen says. */
    fun commit(): Boolean {
        asked = false
        field?.second?.invoke()
        return !asked
    }
}
