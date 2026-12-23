package app.orcaandroid.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingFilesTest {
    @Test fun aShareIsPendingUntilItIsOpen() = runBlocking {
        val files = PendingFiles("a")
        val opened = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { files.track(listOf("content://x/1", "content://x/2")) { opened.await() } }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { files.track(listOf("content://x/3")) { CompletableDeferred<Unit>().await() } }
        val saved = files.save()
        assertEquals(listOf(listOf("content://x/1", "content://x/2"), listOf("content://x/3")), PendingFiles("b").lost("a", saved))
        opened.complete(Unit)
        job.join()
        assertEquals(listOf("content://x/3"), files.save())
        second.cancel()
        second.join()
        assertEquals(emptyList<String>(), files.save())
    }

    @Test fun aViewModelThatOutlivedTheActivityOpensThemItself() {
        val files = PendingFiles("a")
        assertEquals(emptyList<List<String>>(), files.lost("a", listOf("content://x/1")))
        assertEquals(emptyList<List<String>>(), files.lost(null, null))
    }
}
