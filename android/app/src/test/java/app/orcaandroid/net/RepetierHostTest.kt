package app.orcaandroid.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Repetier-Server against a fake server on the JDK HttpServer. */
class RepetierHostTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }

    /** "path?query" of every request, and the body of the last upload. */
    private val requests = mutableListOf<String>()
    private var uploaded = ""

    private var list = listReply("none")
    private var answer = "{}"

    init {
        server.createContext("/printer") { ex ->
            val path = ex.requestURI.path
            requests += path + "?" + ex.requestURI.query.orEmpty()
            val body = ex.requestBody.readBytes().toString(Charsets.ISO_8859_1)
            if (ex.requestMethod == "POST") uploaded = body
            ex.reply(if (path == "/printer/list") list else answer)
        }
    }

    @After
    fun stop() = server.stop(0)

    private fun HttpExchange.reply(body: String) {
        val b = body.toByteArray()
        sendResponseHeaders(200, b.size.toLong())
        responseBody.write(b)
        close()
    }

    private fun listReply(job: String, paused: Boolean = false, online: Int = 1) =
        """{"data":[{"slug":"mk3","job":"$job","online":$online,"paused":$paused,"done":42.5}]}"""

    private fun host() = PrintHost.create(PrinterConnection(HostType.REPETIER, "http://127.0.0.1:${server.address.port}", "secret"))

    private fun gcode(): File = File.createTempFile("orca", ".gcode").apply { writeText("G28\n"); deleteOnExit() }

    private fun refused(block: () -> Unit): String {
        try {
            block()
        } catch (e: IOException) {
            return e.message!!
        }
        fail("expected IOException")
        return ""
    }

    @Test
    fun testsTheConnectionWithTheKey() {
        assertEquals("Repetier-Server · mk3", host().test())
        assertEquals(listOf("/printer/list?apikey=secret"), requests)
    }

    @Test
    fun takesABarePrinterList() {
        list = """[{"slug":"delta","job":"none","online":1}]"""
        assertEquals("Repetier-Server · delta", host().test())
    }

    @Test
    fun refusalsAndWebPagesAreErrors() {
        list = """{"error":"Authorization required"}"""
        assertTrue(refused { host().test() }.contains("Authorization required"))
        assertTrue(refused { host().status() }.contains("Authorization required"))
        list = "<html></html>"
        assertTrue(refused { host().test() }.contains("No printer API"))
        list = """{"data":[]}"""
        assertTrue(refused { host().test() }.contains("No printer configured"))
    }

    @Test
    fun uploadStoresTheModel() {
        host().upload(gcode(), "part.gcode", false) {}
        assertEquals("/printer/model/mk3?a=upload&apikey=secret", requests.last())
        assertTrue(uploaded.contains("name=\"name\"\r\n\r\npart\r\n"))
        assertTrue(uploaded.contains("name=\"filename\"; filename=\"part.gcode\""))
        assertFalse(uploaded.contains("autostart"))
    }

    @Test
    fun startingUploadsAJobWithAutostart() {
        host().upload(gcode(), "part.gcode", true) {}
        assertEquals("/printer/job/mk3?a=upload&apikey=secret", requests.last())
        assertTrue(uploaded.contains("name=\"autostart\"\r\n\r\ntrue\r\n"))
    }

    @Test
    fun refusedUploadIsAnError() {
        answer = """{"ok":false,"error":"Not enough free disk space."}"""
        assertTrue(refused { host().upload(gcode(), "part.gcode", true) {} }.contains("disk space"))
    }

    @Test
    fun reportsTheJob() {
        list = listReply("part")
        val printing = host().status()!!
        assertEquals(PrinterStatus.State.PRINTING, printing.state)
        assertEquals("part", printing.file)
        assertEquals(0.425f, printing.progress!!, 0.001f)
        list = listReply("part", paused = true)
        assertEquals(PrinterStatus.State.PAUSED, host().status()!!.state)
        list = listReply("none")
        val idle = host().status()!!
        assertEquals(PrinterStatus.State.IDLE, idle.state)
        assertNull(idle.file)
        list = listReply("none", online = 0)
        assertEquals(PrinterStatus.State.OFFLINE, host().status()!!.state)
    }

    @Test
    fun pausesWithTheServerCommand() {
        assertTrue(host().control(PrintHost.JobAction.PAUSE))
        // The fake server's query is decoded.
        assertEquals("/printer/api/mk3?a=send&data={\"cmd\":\"@pause\"}&apikey=secret", requests.last())
    }

    @Test
    fun resumesTheJob() {
        assertTrue(host().control(PrintHost.JobAction.RESUME))
        assertEquals("/printer/api/mk3?a=continueJob&apikey=secret", requests.last())
    }

    @Test
    fun refusedControlIsAnError() {
        answer = """{"ok":false,"error":"Permission denied."}"""
        PrintHost.JobAction.entries.forEach { a -> assertTrue(refused { host().control(a) }.contains("Permission denied")) }
    }

    @Test
    fun cancelStopsTheJob() {
        assertTrue(host().control(PrintHost.JobAction.CANCEL))
        assertEquals("/printer/api/mk3?a=stopJob&apikey=secret", requests.last())
    }
}
