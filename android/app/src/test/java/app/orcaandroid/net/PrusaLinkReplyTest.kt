package app.orcaandroid.net

import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/**
 * Reply shapes read from the sources of PrusaLink (prusa3d/Prusa-Link, web/main.py), played back to the host.
 * Not tried against a real PrusaLink.
 */
class PrusaLinkReplyTest {
    /** The /api/v1/job reply; null = no job, answered with 204 and no body. */
    private var job: String? = null
    private var status = ""
    private val asked = mutableListOf<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked += "${ex.requestMethod} ${ex.requestURI.path}"
            val body = when (ex.requestURI.path) {
                "/api/v1/status" -> status
                "/api/v1/job" -> job
                else -> null
            }?.toByteArray()
            ex.sendResponseHeaders(if (body == null) 204 else 200, body?.size?.toLong() ?: -1)
            body?.let { ex.responseBody.write(it) }
            ex.close()
        }
        start()
    }
    private val host = PrintHost.create(PrinterConnection(HostType.PRUSALINK, "http://127.0.0.1:${server.address.port}"))

    @After
    fun stop() = server.stop(0)

    @Test
    fun theFileNameComesFromTheJobAndIsAskedOnce() {
        status = """{"printer":{"state":"PRINTING"},"job":{"id":7,"progress":12.0,"time_remaining":600,"time_printing":60}}"""
        job = """{"file":{"name":"WRFEL~1.GCO","display_name":"Würfel 1.gcode","path":"/PrusaLink gcodes/a.gcode"},"id":7,"state":"PRINTING","progress":12.0}"""
        repeat(2) { assertEquals("Würfel 1.gcode", host.status()!!.file) }
        assertEquals(1, asked.count { it == "GET /api/v1/job" })
    }

    @Test
    fun theTargetTemperaturesAreReported() {
        status = """{"printer":{"state":"IDLE","temp_nozzle":24.1,"temp_bed":23.0,"target_nozzle":215.0,"target_bed":60.0}}"""
        val s = host.status()!!
        assertEquals(215f, s.nozzleTarget)
        assertEquals(60f, s.bedTarget)
    }

    @Test
    fun pauseAndCancelWithoutAJobSayThatNoneRuns() {
        for (action in PrintHost.JobAction.entries) {
            try {
                host.control(action)
                fail("expected IOException")
            } catch (e: IOException) {
                assertEquals("No print job is running", e.message)
            }
        }
        assertEquals(List(3) { "GET /api/v1/job" }, asked)
    }

    @Test
    fun aMissingTemperatureIsNotReported() {
        status = """{"printer":{"state":"IDLE","temp_nozzle":24.1}}"""
        val s = host.status()!!
        assertEquals(24.1f, s.nozzleTemp)
        assertNull(s.bedTemp)
    }
}
