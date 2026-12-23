package app.orcaandroid.ui.device

import app.orcaandroid.net.AmsMapping
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Device tab's open connection: kept between polls, also across an edit, and closed with the tab. */
class LiveHostTest {
    private val a = PrinterConnection(HostType.BAMBU, "printer-a")
    private val b = PrinterConnection(HostType.BAMBU, "printer-b")
    private val opened = ArrayList<String>()
    private val closed = ArrayList<String>()

    private inner class Host(private val name: String) : PrintHost {
        override fun test() = name
        override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) = Unit
        override fun status(): PrinterStatus? = null
        override fun close() { closed += name }
    }

    private val hosts = LiveHost { c -> opened += c.url; Host(c.url) }

    @Test
    fun anEditedConnectionStaysOpenBetweenPolls() = runBlocking {
        val polled = CompletableDeferred<Unit>()
        val old = launch { hosts.hold { hosts.use(a) {}; polled.complete(Unit); awaitCancellation() } }
        polled.await()
        // As a LaunchedEffect with a new key: the next poll starts before the cancelled one has cleaned up.
        old.cancel()
        val next = launch(start = CoroutineStart.UNDISPATCHED) { hosts.hold { awaitCancellation() } }
        old.join()
        repeat(3) { hosts.use(b) {} }
        assertEquals(listOf("printer-a", "printer-b"), opened)
        assertEquals(listOf("printer-a"), closed)
        next.cancel()
        next.join()
        assertEquals(listOf("printer-a", "printer-b"), closed)
    }

    @Test
    fun withoutAHoldEachUseClosesItsHost() = runBlocking {
        repeat(2) { hosts.use(a) {} }
        assertEquals(2, opened.size)
        assertEquals(2, closed.size)
    }
}
