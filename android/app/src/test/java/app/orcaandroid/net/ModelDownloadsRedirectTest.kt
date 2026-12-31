package app.orcaandroid.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.Collections
import kotlin.concurrent.thread

class ModelDownloadsRedirectTest {
    /** A web server of its own port; [answer] gives the status line and headers for a path. */
    private class Site(val answer: (String) -> String) {
        val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}"
        val requests: MutableList<String> = Collections.synchronizedList(ArrayList())

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) runCatching {
                    socket.accept().use { s ->
                        val lines = s.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine()?.ifEmpty { null } }.toList() }
                        requests += lines.joinToString("\n")
                        s.getOutputStream().write("HTTP/1.1 ${answer(lines[0].split(" ")[1])}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
        }
    }

    private val sites = ArrayList<Site>()
    private fun site(answer: (String) -> String) = Site(answer).also { sites += it }
    private fun cookiesOf(request: String) = request.lines().filter { it.startsWith("Cookie:", true) }

    @After fun close() = sites.forEach { it.socket.close() }

    @Test fun cookiesStayWithTheirSite() {
        val files = site { "200 OK" }
        val shop = site { if (it == "/get") "302 Found\r\nLocation: /next" else "302 Found\r\nLocation: ${files.url}/a.3mf?key=1" }
        val c = ModelDownloads.connect("${shop.url}/get", "Orca") { url -> if (url.startsWith(shop.url)) "session=secret" else null }
        assertEquals(200, c.responseCode)
        assertEquals("/a.3mf", c.url.path)
        assertEquals(listOf(listOf("Cookie: session=secret"), listOf("Cookie: session=secret")), shop.requests.map(::cookiesOf))
        assertEquals(1, files.requests.size)
        assertEquals(emptyList<String>(), cookiesOf(files.requests[0]))
        assertTrue(files.requests[0], files.requests[0].contains("User-Agent: Orca"))
    }

    @Test fun answersThatLeadNowhereAreGivenBack() {
        val gone = site { if (it == "/gone") "404 Not Found" else "302 Found\r\nLocation: ftp://example.com/a.3mf" }
        assertEquals(404, ModelDownloads.connect("${gone.url}/gone", null) { null }.responseCode)
        assertEquals(302, ModelDownloads.connect("${gone.url}/ftp", null) { null }.responseCode)
    }

    @Test fun aRedirectInCirclesEnds() {
        val round = site { "302 Found\r\nLocation: $it" }
        assertThrows(IllegalStateException::class.java) { ModelDownloads.connect("${round.url}/a", null) { null } }
        assertEquals(URL(round.url).port, round.socket.localPort)
    }
}
