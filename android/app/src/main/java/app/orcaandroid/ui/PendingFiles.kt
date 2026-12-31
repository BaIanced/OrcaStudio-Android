package app.orcaandroid.ui

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Files other apps shared that are not open yet (the engine still starts, or a question is up). The activity saves them
 * with its state, so they are opened after Android ended the activity or the process meanwhile. [owner] tells whether the
 * view model outlived the activity: then it still opens them itself. Main thread only; no Android types.
 */
class PendingFiles(val owner: String = UUID.randomUUID().toString()) {
    /** One share: files shared together open together. [id] stays the same when it is opened again after a restart. */
    class Batch(val uris: List<String>, val id: String = UUID.randomUUID().toString())
    private val batches = mutableListOf<Batch>()

    /** Runs [open], which returns once the files of [batch] are open or given up; they count as pending until then. */
    suspend fun track(batch: Batch, open: suspend () -> Unit) {
        batches += batch
        try {
            open()
        } finally {
            batches -= batch
        }
    }

    /** One entry per share: its id, then its files. As JSON: an address from another app can hold any character. */
    fun save(): List<String> = batches.map { JSONArray(listOf(it.id) + it.uris).toString() }

    /** The shares in [saved] by [savedOwner] that nobody opens any more. */
    fun lost(savedOwner: String?, saved: List<String>?): List<Batch> =
        if (savedOwner == null || savedOwner == owner) emptyList()
        else saved.orEmpty().mapNotNull { s ->
            // An app version before this one saved plain lines: after an update those are left out.
            runCatching { JSONArray(s).let { a -> List(a.length()) { a.getString(it) } } }.getOrNull()?.takeIf { it.isNotEmpty() }
        }.map { Batch(it.drop(1), it.first()) }
}

/**
 * The shares whose files are all on the plate. The activity's saved state is older than an import that ended in the
 * background, so the session names the shares it holds: those are not opened a second time after a restart. A share
 * that is missing here is only opened twice, one that is here wrongly would be lost: when in doubt, leave it out.
 */
class OpenedShares {
    private val ids = LinkedHashSet<String>()

    @Synchronized fun add(id: String) { ids += id }

    @Synchronized operator fun contains(id: String) = id in ids

    /** Call before the scene of the session is taken, so that it holds every share named. Only the newest ones matter. */
    @Synchronized fun save(info: JSONObject) { info.put(KEY, JSONArray(ids.toList().takeLast(20))) }

    /** Call only once the session with this [info] is on the plate. */
    @Synchronized fun restore(info: JSONObject?) {
        val saved = info?.optJSONArray(KEY) ?: return
        for (i in 0 until saved.length()) ids += saved.getString(i)
    }

    private companion object { const val KEY = "openedShares" }
}
