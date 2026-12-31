package app.orcaandroid.net

import app.orcaandroid.service.PrintMonitorRules
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Replies of a real OctoPrint 2.0.3 with its Virtual Printer (unused fields left out), played back to the host. */
class OctoPrintHostTest {
    private var job = ""
    private var temps = """{"temperature":{"bed":{"actual":56.47,"offset":0,"target":60.0},"tool0":{"actual":206.47,"offset":0,"target":210.0}}}"""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.readBytes()
            val upload = ex.requestURI.path == "/api/files/local"
            val body = when {
                upload -> """{"done":true,"effectivePrint":false,"effectiveSelect":false,"files":{"local":{"name":"a.gcode"}},"folder":null}"""
                ex.requestURI.path == "/api/job" -> job
                else -> temps
            }.toByteArray()
            ex.sendResponseHeaders(if (upload) 201 else 200, body.size.toLong())
            ex.responseBody.write(body)
            ex.close()
        }
        start()
    }
    private val host = PrintHost.create(PrinterConnection(HostType.OCTOPRINT, "http://127.0.0.1:${server.address.port}"))

    @After
    fun stop() = server.stop(0)

    private fun job(state: String, completion: String, file: String = "\"short.gcode\"") {
        job = """{"error":null,"job":{"file":{"name":$file,"origin":"local"},"user":null},""" +
            """"progress":{"completion":$completion,"printTime":null,"printTimeLeft":null},"state":"$state"}"""
    }

    @Test
    fun aFinishedJobStaysAtAHundredPercent() {
        job("Operational", "100.0")
        val s = host.status()!!
        assertEquals(PrinterStatus.State.FINISHED, s.state)
        assertEquals(1f, s.progress)
        assertEquals(210f, s.nozzleTarget)
        assertEquals(60f, s.bedTarget)
        assertEquals(206.47f, s.nozzleTemp)
    }

    @Test
    fun aCancelledJobIsStoppedForTheHostThatSawItRun() {
        job("Operational", "null")
        assertEquals(PrinterStatus.State.IDLE, host.status()!!.state)
        job("Printing", "6.53")
        assertEquals(PrinterStatus.State.PRINTING, host.status()!!.state)
        job("Operational", "null")
        repeat(3) { assertEquals(PrinterStatus.State.STOPPED, host.status()!!.state) }
        // The next job takes over.
        job("Printing", "1.0")
        assertEquals(PrinterStatus.State.PRINTING, host.status()!!.state)
    }

    private fun state() = host.status()!!.state

    @Test
    fun anotherFileAfterAFinishedOrCancelledJobIsIdle() {
        job("Printing", "50.0")
        state()
        job("Operational", "100.0")
        assertEquals(PrinterStatus.State.FINISHED, state())
        job("Operational", "null", "\"other.gcode\"")
        assertEquals(PrinterStatus.State.IDLE, state())
        job("Printing", "1.0")
        state()
        job("Operational", "null")
        assertEquals(PrinterStatus.State.STOPPED, state())
        job("Operational", "null", "\"other.gcode\"")
        assertEquals(PrinterStatus.State.IDLE, state())
        // Selected again, the cancelled one stays forgotten.
        job("Operational", "null")
        assertEquals(PrinterStatus.State.IDLE, state())
    }

    @Test
    fun aDisconnectOrAnErrorForgetsTheJob() {
        for (gone in listOf("Offline", "Error: Printer halted")) {
            job("Printing", "50.0")
            state()
            job(gone, "null")
            state()
            job("Operational", "null")
            assertEquals(gone, PrinterStatus.State.IDLE, state())
        }
    }

    @Test
    fun aJobThatWasAlreadyFinishedIsNotAnnounced() {
        job("Operational", "100.0")
        for (awaitStart in listOf(true, false)) {
            val rules = PrintMonitorRules(awaitStart)
            while (rules.next(host.status())) Unit
            assertNull(rules.result)
        }
    }

    @Test
    fun aDisconnectedPrinterIsOffline() {
        job("Offline", "null", "null")
        temps = """{"error":"Printer is not operational"}"""
        val s = host.status()!!
        assertEquals(PrinterStatus.State.OFFLINE, s.state)
        assertNull(s.file)
        assertNull(s.nozzleTemp)
        assertNull(s.nozzleTarget)
    }

    @Test
    fun aPrintThatDidNotStartNamesThePermissionToo() {
        val f = File.createTempFile("orca", ".gcode").apply { writeText("G28\n"); deleteOnExit() }
        try {
            host.upload(f, "a.gcode", true) {}
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.contains("may not print"))
        }
    }

    /** OctoPrint sends null for a heater the printer does not have or has not reported yet. */
    @Test
    fun aMissingTemperatureIsNotReported() {
        job("Operational", "null")
        temps = """{"temperature":{"bed":{"actual":null,"offset":0,"target":null},"tool0":{"actual":21.5,"offset":0,"target":0.0}}}"""
        val s = host.status()!!
        assertEquals(21.5f, s.nozzleTemp)
        assertNull(s.bedTemp)
    }
}
