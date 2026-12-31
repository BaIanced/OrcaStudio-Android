package app.orcaandroid.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingFilesTest {
    @Test fun aShareIsPendingUntilItIsOpen() = runBlocking {
        val files = PendingFiles("a")
        val opened = CompletableDeferred<Unit>()
        val first = PendingFiles.Batch(listOf("content://x/1", "content://x/2"))
        val other = PendingFiles.Batch(listOf("content://x/3"))
        val job = launch(start = CoroutineStart.UNDISPATCHED) { files.track(first) { opened.await() } }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { files.track(other) { CompletableDeferred<Unit>().await() } }
        val lost = PendingFiles("b").lost("a", files.save())
        assertEquals(listOf(first.uris, other.uris), lost.map { it.uris })
        assertEquals("the ids survive the restart", listOf(first.id, other.id), lost.map { it.id })
        opened.complete(Unit)
        job.join()
        assertEquals(listOf(other.uris), PendingFiles("b").lost("a", files.save()).map { it.uris })
        second.cancel()
        second.join()
        assertEquals(emptyList<String>(), files.save())
    }

    @Test fun aViewModelThatOutlivedTheActivityOpensThemItself() {
        val files = PendingFiles("a")
        assertTrue(files.lost("a", listOf("id\ncontent://x/1")).isEmpty())
        assertTrue(files.lost(null, null).isEmpty())
    }

    /** Imported in the background after the activity saved its state, then the process ended. */
    @Test fun onlyAShareInTheRestoredSessionCountsAsOpen() {
        val before = OpenedShares()
        val info = JSONObject()
        before.add("in the session")
        before.save(info)
        before.add("after the last save")
        val after = OpenedShares()
        after.restore(null)
        assertFalse("the session was not restored", "in the session" in after)
        after.restore(JSONObject("{}"))
        after.restore(JSONObject(info.toString()))
        assertTrue("in the session" in after)
        assertFalse("after the last save" in after)
        // A later save still names it: the activity's state can be older than several saves.
        val next = JSONObject()
        after.save(next)
        assertTrue("in the session" in OpenedShares().apply { restore(next) })
    }

    /** Only content: addresses are let in; one with a line break came back as two, the second of any kind. */
    @Test
    fun anAddressWithALineBreakStaysOneAddress() = runBlocking {
        val files = PendingFiles("a")
        val uri = "content://x/1\nfile:///data/private"
        files.track(PendingFiles.Batch(listOf(uri))) {
            assertEquals(listOf(listOf(uri)), PendingFiles("b").lost("a", files.save()).map { it.uris })
        }
    }

    /** The activity's state outlives an update of the app. */
    @Test fun whatAnOlderVersionSavedIsLeftOut() {
        assertTrue(PendingFiles("b").lost("a", listOf("id\ncontent://x/1", "[]")).isEmpty())
    }
}
