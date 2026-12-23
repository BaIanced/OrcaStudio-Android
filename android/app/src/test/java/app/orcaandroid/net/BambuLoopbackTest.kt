package app.orcaandroid.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class BambuLoopbackTest {
    private val tickets = LinkedBlockingQueue<String>()
    private val timeouts = LinkedBlockingQueue<Unit>()
    private var server: BambuLoopback? = null

    private fun isBambu(url: String) = url.startsWith("https://bambulab.com/")

    private fun start(timeoutMs: Long = 60_000) = BambuLoopback(::isBambu, { if (it) "good" else "bad" }, timeoutMs, { tickets.add(it) }, { timeouts.add(Unit) })
        .also { server = it }

    @After
    fun stop() {
        server?.close()
    }

    private fun head(target: String, host: String = "localhost:4711", method: String = "GET", more: String = "") =
        "$method $target HTTP/1.1\r\nHost: $host\r\n$more\r\n"

    private fun ticket(head: String) = bambuTicket(head, 4711, ::isBambu)

    private fun ask(port: Int, target: String): String = Socket(InetAddress.getByName("127.0.0.1"), port).use {
        it.soTimeout = 10_000
        it.getOutputStream().write(head(target, "localhost:$port").toByteArray())
        it.getInputStream().readBytes().decodeToString()
    }

    private val result = "redirect_url=https%3A%2F%2Fbambulab.com%2Fen%2Fsign-in%2Fstudio-callback"

    @Test
    fun theTicketOfBambusCallback() {
        assertEquals("a+b/c", ticket(head("/?ticket=a%2Bb%2Fc&$result")))
        assertEquals("t1", ticket(head("/?ticket=t1&$result", host = "127.0.0.1:4711", more = "Sec-Fetch-Mode: navigate\r\nSec-Fetch-Dest: document\r\n")))
    }

    @Test
    fun otherRequestsHaveNoTicket() {
        assertNull(ticket(head("/?$result")))
        assertNull(ticket(head("/?ticket=&$result")))
        assertNull(ticket(head("/?ticket=t1")))
        assertNull(ticket(head("/?ticket=t1&redirect_url=https%3A%2F%2Fevil.example%2F")))
        assertNull(ticket(head("/?ticket=t1&ticket=t2&$result")))
        assertNull(ticket(head("/?ticket=t%0A1&$result")))
        assertNull(ticket(head("/?ticket=%zz&$result")))
        assertNull(ticket(head("/other?ticket=t1&$result")))
        assertNull(ticket(head("/?ticket=t1&$result", method = "POST")))
        assertNull(ticket(head("/?ticket=t1&$result", host = "evil.example:4711")))
        assertNull(ticket(head("/?ticket=t1&$result", host = "localhost:1")))
        assertNull(ticket(head("/?ticket=t1&$result", more = "Sec-Fetch-Mode: no-cors\r\n")))
        assertNull(ticket(head("/?ticket=t1&$result", more = "Sec-Fetch-Mode: navigate\r\nSec-Fetch-Dest: iframe\r\n")))
        assertNull(ticket("nonsense"))
    }

    @Test
    fun oneTicketThenTheServerIsClosed() {
        val s = start()
        assertTrue(ask(s.port, "/favicon.ico").startsWith("HTTP/1.1 404"))
        assertTrue(s.isOpen)
        val answer = ask(s.port, "/?ticket=t1&$result")
        assertTrue(answer.startsWith("HTTP/1.1 200"))
        assertTrue(answer.endsWith("good"))
        assertEquals("t1", tickets.poll(5, TimeUnit.SECONDS))
        assertFalse(s.isOpen)
        assertTrue(runCatching { ask(s.port, "/?ticket=t2&$result") }.isFailure)
        assertTrue(tickets.isEmpty())
        assertTrue(timeouts.isEmpty())
    }

    @Test
    fun anIdleConnectionDoesNotBlockTheResult() {
        val s = start()
        Socket(InetAddress.getByName("127.0.0.1"), s.port).use {
            ask(s.port, "/?ticket=t1&$result")
            assertEquals("t1", tickets.poll(10, TimeUnit.SECONDS))
        }
    }

    @Test
    fun closingEndsTheWaitWithoutAResult() {
        val s = start()
        s.close()
        assertFalse(s.isOpen)
        assertTrue(runCatching { ask(s.port, "/?ticket=t1&$result") }.isFailure)
        assertNull(timeouts.poll(300, TimeUnit.MILLISECONDS))
        assertTrue(tickets.isEmpty())
    }

    @Test
    fun theWaitEndsByItself() {
        val s = start(200)
        assertEquals(Unit, timeouts.poll(5, TimeUnit.SECONDS))
        assertFalse(s.isOpen)
        assertTrue(runCatching { ask(s.port, "/?ticket=t1&$result") }.isFailure)
    }
}
