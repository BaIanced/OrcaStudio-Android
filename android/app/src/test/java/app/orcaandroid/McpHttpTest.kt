package app.orcaandroid

import app.orcaandroid.ai.ConnectionGate
import app.orcaandroid.ai.DeadlineInputStream
import app.orcaandroid.ai.McpRefusal
import app.orcaandroid.ai.SessionIds
import app.orcaandroid.ai.readBody
import app.orcaandroid.ai.readHead
import app.orcaandroid.ai.refusal
import app.orcaandroid.ai.drainBody
import app.orcaandroid.ai.tooLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class McpHttpTest {
    private val body = "{\"a\":1}"

    private fun request(vararg headers: String, line: String = "POST /mcp HTTP/1.1") = ByteArrayInputStream(
        (listOf(line, *headers, "Content-Length: ${body.length}").joinToString("\r\n") + "\r\n\r\n" + body).toByteArray())

    private fun check(input: ByteArrayInputStream) = refusal(readHead(input)!!, { "secret" }) { it == "s1" }

    @Test fun theLeastRecentlyUsedSessionIsDropped() {
        val ids = SessionIds(2)
        ids.add("a")
        ids.add("b")
        assertEquals(true, "a" in ids)
        ids.add("c")
        assertEquals(listOf(true, false, true), listOf("a", "b", "c").map { it in ids })
    }

    @Test fun refusalsLeaveTheBodyUnread() {
        val cases = listOf(
            request() to McpRefusal.TOKEN,
            request("Authorization: Bearer nope") to McpRefusal.TOKEN,
            request("Authorization: Bearer secret", "Origin: http://x") to McpRefusal.BROWSER,
            request(line = "POST /other HTTP/1.1") to McpRefusal.NOT_FOUND,
            request("Authorization: Bearer secret", line = "GET /mcp HTTP/1.1") to McpRefusal.METHOD,
            request("Authorization: Bearer secret", "Mcp-Session-Id: s2") to McpRefusal.SESSION,
        )
        for ((input, expected) in cases) {
            assertEquals(expected, check(input))
            assertEquals(body.length, input.available())
        }
    }

    @Test fun goodRequestReadsItsBody() {
        val input = request("Authorization: Bearer secret", "Mcp-Session-Id: s1")
        val head = readHead(input)!!
        assertNull(refusal(head, { "secret" }) { it == "s1" })
        assertEquals(body, String(readBody(input, head, 100)!!))
        assertNull(readBody(input, head, 3))
    }

    @Test fun tooLongBodiesAreToldApart() {
        fun head(length: String) = readHead(ByteArrayInputStream("POST /mcp HTTP/1.1\r\nContent-Length: $length\r\n\r\n".toByteArray()))!!
        assertEquals(false, tooLong(head("100"), 100))
        assertEquals(true, tooLong(head("101"), 100))
        assertEquals(true, tooLong(head("5000000000"), 100))
        assertEquals(false, tooLong(head("x"), 100))
    }

    @Test fun drainTakesTheBodyUpToItsLimit() {
        val all = request()
        drainBody(all, readHead(all)!!)
        assertEquals(0, all.available())
        val some = request()
        drainBody(some, readHead(some)!!, 3)
        assertEquals(body.length - 3, some.available())
    }

    @Test fun repeatedHeadersAreLimited() {
        assertNull(readHead(request(*Array(101) { "X: y" })))
    }

    @Test(expected = IOException::class) fun slowRequestHitsTheDeadline() {
        var time = 0L
        val input = DeadlineInputStream(request(), 10, { time })
        input.read()
        time = 11_000_000
        input.read()
    }

    @Test fun gateLimitsActiveAndWaiting() = runBlocking {
        val gate = ConnectionGate(2, 1)
        val release = CompletableDeferred<Unit>()
        var running = 0
        var served = 0
        var closed = 0
        repeat(5) { gate.submit(this, { closed++ }) { running++; release.await(); served++ } }
        repeat(5) { yield() }
        assertEquals(2, running)
        assertEquals(2, closed)
        release.complete(Unit)
        repeat(10) { yield() }
        assertEquals(3, served)
        assertEquals(5, closed)
    }
}
