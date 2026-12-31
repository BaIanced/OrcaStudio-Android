package app.orcaandroid.ui.settings

/**
 * The settings field being typed in. It hands its value on when it loses the focus, and a tap on Slice does not take the focus:
 * what has to use the settings as they stand on the screen calls [commit] first. Main thread only.
 */
internal object OpenField {
    private var field: Pair<Any, () -> Unit>? = null

    fun opened(owner: Any, commit: () -> Unit) { field = owner to commit }

    fun closed(owner: Any) { if (field?.first === owner) field = null }

    fun commit() { field?.second?.invoke() }
}
