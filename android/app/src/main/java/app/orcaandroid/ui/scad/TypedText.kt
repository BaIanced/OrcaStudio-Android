package app.orcaandroid.ui.scad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The text of a field whose every edit goes to the store and comes back a frame or more later. Shown straight from the
 * store, a late echo put an older text back under fast typing. Here the field owns its text: echoes of its own edits are
 * passed over, any other value (Reset, another design) replaces it.
 */
internal class TypedText(initial: String) {
    var text by mutableStateOf(initial)
        private set
    private var seen = initial
    /** Edits whose echo has not come yet, oldest first. */
    private val sent = ArrayDeque<String>()

    /** The user made it [t]; false when that changes nothing. */
    fun type(t: String): Boolean {
        if (t == text) return false
        text = t
        sent.addLast(t)
        return true
    }

    /** The store's value is [value] now. */
    fun follow(value: String) {
        if (value == seen) { if (value == text) sent.clear(); return }
        seen = value
        // The store may skip values: the echo of an edit stands for the ones before it too.
        val i = sent.indexOf(value)
        if (i >= 0) repeat(i + 1) { sent.removeFirst() }
        else { sent.clear(); text = value }
    }
}
