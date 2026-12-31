package app.orcaandroid.ui.device

import app.orcaandroid.net.AmsMapping
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.UploadCancelledException
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Device tab's open connection: kept between polls, also across an edit, and closed with the tab. */
class LiveHostTest {
    private val a = PrinterConnection(HostType.BAMBU, "printer-a")
    private val b = PrinterConnection(HostType.BAMBU, "printer-b")
    private val opened = java.util.Collections.synchronizedList(ArrayList<String>())
    private val closed = java.util.Collections.synchronizedList(ArrayList<String>())

    private inner class Host(private val name: String) : PrintHost {
        override fun test() = name
        override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) = Unit
        override fun status(): PrinterStatus? = null
        override fun close() { closed += name }
        val cancelled = CountDownLatch(1)
        override fun cancelUpload() = cancelled.countDown()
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

    /** Printer a is off and its poll hangs in a connect that does not even notice the close: b does not wait for it. */
    @Test
    fun aSwitchDoesNotWaitForTheOldPrintersPoll() = runBlocking {
        val hangs = CompletableDeferred<Unit>()
        val end = CountDownLatch(1)
        var late: String? = "not back yet"
        val old = launch { hosts.hold { late = hosts.poll(a) { hangs.complete(Unit); end.await(5, TimeUnit.SECONDS); "a" } } }
        hangs.await()
        old.cancel()
        val next = launch(start = CoroutineStart.UNDISPATCHED) { hosts.hold { awaitCancellation() } }
        assertEquals("b", withTimeout(2_000) { hosts.poll(b) { "b" } })
        assertEquals(listOf("printer-a"), closed)
        end.countDown()
        old.join()
        // Its host is not closed again, and b's stays open for the next poll.
        assertEquals("b", hosts.poll(b) { "b" })
        assertEquals(listOf("printer-a", "printer-b"), opened)
        assertEquals(listOf("printer-a"), closed)
        next.cancel()
        next.join()
        assertEquals(listOf("printer-a", "printer-b"), closed)
        assertEquals("not back yet", late)
    }

    /** A test in the connection dialog while the tab polls: the poll says nothing, the next one connects again. */
    @Test
    fun aPollThatWasBrokenOffHasNoAnswer() = runBlocking {
        hosts.hold {
            val hangs = CompletableDeferred<Unit>()
            val end = CountDownLatch(1)
            val poll = async(start = CoroutineStart.UNDISPATCHED) { hosts.poll(a) { hangs.complete(Unit); end.await(5, TimeUnit.SECONDS); "a" } }
            hangs.await()
            assertEquals("b", hosts.use(b) { "b" })
            end.countDown()
            assertEquals(null, poll.await())
            assertEquals("a", hosts.poll(a) { "a" })
        }
        assertEquals(listOf("printer-a", "printer-b", "printer-a"), opened)
        assertEquals(opened, closed)
    }

    /** Pause was tapped while the poll hung, then the printer switched: the command still goes out, before anything for the other one. */
    @Test
    fun aCommandBehindThePollIsNotBrokenOff() = runBlocking {
        val order = java.util.Collections.synchronizedList(ArrayList<String>())
        hosts.hold {
            val hangs = CompletableDeferred<Unit>()
            val end = CountDownLatch(1)
            val poll = async(start = CoroutineStart.UNDISPATCHED) { hosts.poll(a) { hangs.complete(Unit); end.await(5, TimeUnit.SECONDS) } }
            hangs.await()
            val command = async(start = CoroutineStart.UNDISPATCHED) { hosts.use(a) { order += "pause a" } }
            while (command.isActive && hosts.waiting < 2) delay(5)
            val other = async(start = CoroutineStart.UNDISPATCHED) { hosts.use(b) { order += "b" } }
            while (closed.isEmpty()) delay(5)
            end.countDown()
            command.await(); other.await(); poll.await()
        }
        assertEquals(listOf("pause a", "b"), order)
        assertEquals(listOf("printer-a", "printer-a", "printer-b"), opened)
        assertEquals(opened, closed)
    }

    /** A running command is waited for, and its connection is left alone. */
    @Test
    fun aRunningCommandIsWaitedFor() = runBlocking {
        hosts.hold {
            val runs = CompletableDeferred<Unit>()
            val end = CountDownLatch(1)
            val command = async(start = CoroutineStart.UNDISPATCHED) { hosts.use(a) { runs.complete(Unit); end.await(5, TimeUnit.SECONDS); closed.size } }
            runs.await()
            val other = async(start = CoroutineStart.UNDISPATCHED) { hosts.poll(b) { "b" } }
            assertEquals(null, withTimeoutOrNull(200) { other.join() })
            end.countDown()
            assertEquals(0, command.await())
            assertEquals("b", other.await())
        }
        assertEquals(listOf("printer-a", "printer-b"), closed)
    }

    @Test
    fun withoutAHoldEachUseClosesItsHost() = runBlocking {
        repeat(2) { hosts.use(a) {} }
        assertEquals(2, opened.size)
        assertEquals(2, closed.size)
    }

    @Test
    fun aRunningUploadIsCancelledThroughItsHost() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val upload = launch {
            hosts.upload(a) { started.complete(Unit); assertTrue((it as Host).cancelled.await(5, TimeUnit.SECONDS)) }
        }
        started.await()
        hosts.cancelUpload()
        upload.join()
        assertEquals(listOf("printer-a"), closed)
        // The next one starts fresh.
        assertEquals(7, hosts.upload(a) { 7 })
    }

    /** Cancelled while it still waits for a poll: it never starts. */
    @Test
    fun aWaitingUploadIsCancelledToo() = runBlocking {
        val polling = CompletableDeferred<Unit>()
        val pollEnds = CountDownLatch(1)
        val tab = launch { hosts.hold { hosts.use(a) { polling.complete(Unit); pollEnds.await(5, TimeUnit.SECONDS) }; awaitCancellation() } }
        polling.await()
        var ran = false
        val upload = async(start = CoroutineStart.UNDISPATCHED) { runCatching { hosts.upload(a) { ran = true } } }
        hosts.cancelUpload()
        pollEnds.countDown()
        assertTrue(upload.await().exceptionOrNull() is UploadCancelledException)
        assertEquals(false, ran)
        tab.cancel()
        tab.join()
    }
}
