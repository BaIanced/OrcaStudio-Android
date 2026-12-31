package app.orcaandroid.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class OrcaCloudLoopbackTest {
    private val codes = LinkedBlockingQueue<Pair<String, String>>()
    private var state: String? = "s1"
    private val server = OrcaCloudLoopback("app.test", { state }) { code, state -> codes.add(code to state) }

    @After
    fun stop() = server.close()

    private fun connect() = Socket(InetAddress.getByName("127.0.0.1"), server.port).apply { soTimeout = 10_000 }

    private fun ask(target: String): String = connect().use {
        it.getOutputStream().write("GET $target HTTP/1.1\r\nHost: localhost:${server.port}\r\n\r\n".toByteArray())
        it.getInputStream().readBytes().decodeToString()
    }

    @Test
    fun theCodeOfThisSignIn() {
        assertTrue(ask("/callback?code=a%2Bb&orca_state=s1").contains("Authentication complete"))
        assertEquals("a+b" to "s1", codes.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun anotherPagesRequestLeavesTheSignInAlone() {
        assertTrue(ask("/callback?code=x&orca_state=other").contains("Authentication failed"))
        assertTrue(ask("/callback?code=x").contains("Authentication failed"))
        assertTrue(ask("/callback?error=access_denied&orca_state=s1").contains("Authentication failed"))
        assertTrue(ask("/favicon.ico").startsWith("HTTP/1.1 404"))
        state = null
        assertTrue(ask("/callback?code=x").contains("Authentication failed"))
        assertTrue(codes.isEmpty())
    }

    @Test
    fun anIdleConnectionDoesNotHoldUpTheCode() {
        connect().use {
            Thread.sleep(200) // accepted first
            val start = System.nanoTime()
            ask("/callback?code=x&state=s1")
            assertTrue((System.nanoTime() - start) / 1_000_000 < 6_000)
            assertEquals("x" to "s1", codes.poll(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun aHeadWithoutAnEndIsCutOff() {
        connect().use { s ->
            val out = s.getOutputStream()
            val line = ByteArray(8192) { 'a'.code.toByte() }
            // Without a limit all of it would be kept in memory.
            val sent = runCatching { repeat(4096) { out.write(line) } }
            assertTrue(sent.isFailure)
        }
        ask("/callback?code=x&state=s1")
        assertEquals("x" to "s1", codes.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun callbackAddresses() {
        val c = orcaCallback("GET /callback?state=b&code=1&orca_state=a#x HTTP/1.1\r\nHost: h\r\n\r\n")!!
        assertEquals("1", c.code)
        assertEquals("a", c.state)
        assertEquals("", orcaCallback("GET /callback HTTP/1.1")!!.code)
        assertEquals("", orcaCallback("GET /callback?code=%zz HTTP/1.1")!!.code)
        assertNull(orcaCallback("GET /callback/x?code=1 HTTP/1.1"))
        assertNull(orcaCallback("nonsense"))
    }
}
