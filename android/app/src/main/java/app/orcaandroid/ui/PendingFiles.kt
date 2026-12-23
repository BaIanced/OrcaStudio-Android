package app.orcaandroid.ui

import java.util.UUID

/**
 * Files other apps shared that are not open yet (the engine still starts, or a question is up). The activity saves them
 * with its state, so they are opened after Android ended the activity or the process meanwhile. [owner] tells whether the
 * view model outlived the activity: then it still opens them itself. Main thread only; no Android types.
 */
class PendingFiles(val owner: String = UUID.randomUUID().toString()) {
    private class Batch(val uris: List<String>)
    private val batches = mutableListOf<Batch>()

    /** Runs [open], which returns once [uris] are open or given up; they count as pending until then. */
    suspend fun track(uris: List<String>, open: suspend () -> Unit) {
        val batch = Batch(uris)
        batches += batch
        try {
            open()
        } finally {
            batches -= batch
        }
    }

    /** One entry per share: files shared together open together. */
    fun save(): List<String> = batches.map { it.uris.joinToString("\n") }

    /** The shares in [saved] by [savedOwner] that nobody opens any more. */
    fun lost(savedOwner: String?, saved: List<String>?): List<List<String>> =
        if (savedOwner == null || savedOwner == owner) emptyList() else saved.orEmpty().map { it.split("\n") }
}
