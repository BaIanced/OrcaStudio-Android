package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** [BambuHost] and [MqttClient] against a fake printer on localhost. */
class BambuHostTest {
    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!done()) {
            assertTrue(what, System.currentTimeMillis() < until)
            Thread.sleep(20)
        }
    }

    @Test
    fun statusReconnectsAfterADroppedConnection() {
        var state = "RUNNING"
        FakeBambuPrinter { if (it.has("pushing")) fullReport(state) }.use { printer ->
            val host = printer.host()
            assertEquals(PrinterStatus.State.PRINTING, host.status().state)
            state = "FINISH"
            printer.drop()
            waitFor("still reports the state from before the drop") { host.status().state == PrinterStatus.State.FINISHED }
            assertEquals(2, printer.connects.get())
            host.close()
        }
    }

    /** A model without tray data: its complete report ends the wait before a print. */
    @Test
    fun aCompleteReportWithoutTraysIsNotWaitedOn() {
        FakeBambuPrinter { if (it.has("pushing")) fullReport("IDLE") }.use { printer ->
            val host = printer.host()
            host.status()
            val start = System.nanoTime()
            assertTrue(host.fullStatus().complete)
            assertTrue("waited for trays that never come", System.nanoTime() - start < 3_000_000_000L)
            host.close()
        }
    }

    @Test
    fun aClosedHostDoesNotReconnect() {
        FakeBambuPrinter { if (it.has("pushing")) fullReport("RUNNING") }.use { printer ->
            val host = printer.host()
            host.status()
            host.close()
            assertThrows(IOException::class.java) { host.status() }
            assertEquals(1, printer.connects.get())
        }
    }

    @Test
    fun aRefusedPrintIsAnError() {
        val file = File.createTempFile("orca", ".gcode.3mf").apply { writeText("abc") }
        var result = "FAIL"
        FakeBambuPrinter {
            it.optJSONObject("print")?.let { p ->
                report("""{"print":{"command":"project_file","sequence_id":"${p.getString("sequence_id")}","result":"$result","reason":"no card"}}""")
            }
        }.use { printer ->
            val host = printer.host()
            val e = assertThrows(IOException::class.java) { host.startPrint(file, "a.gcode.3mf", null) }
            assertTrue(e.message, e.message!!.contains("no card"))
            result = "SUCCESS"
            host.startPrint(file, "a.gcode.3mf", null)
            host.close()
        }
        file.delete()
    }

    private fun printFile() = File.createTempFile("orca", ".gcode.3mf").apply { writeText("abc"); deleteOnExit() }

    @Test
    fun aCommandWithoutAnyEffectIsNotConfirmed() {
        FakeBambuPrinter { if (it.has("pushing")) fullReport("RUNNING", "other") }.use { printer ->
            val host = printer.host(replyMs = 200, confirmMs = 600)
            host.status()
            assertThrows(NotConfirmedException::class.java) { host.control(PrintHost.JobAction.PAUSE) }
            assertThrows(NotConfirmedException::class.java) { host.control(PrintHost.JobAction.CANCEL) }
            assertThrows("another print runs", NotConfirmedException::class.java) { host.startPrint(printFile(), "a.gcode.3mf", null) }
            assertEquals("manual controls may stay unanswered", null, host.command(JSONObject().put("command", "gcode_line")))
            host.close()
        }
    }

    /** A slow printer: no answer, but its state follows later. */
    @Test
    fun theStateConfirmsACommandWithoutAReply() {
        var state = "IDLE"
        FakeBambuPrinter {
            if (it.has("pushing")) {
                fullReport(state, "a")
                report("""{"print":{"command":"push_status","msg":1,"gcode_state":"PREPARE"}}""")
            }
        }.use { printer ->
            val host = printer.host(replyMs = 200, confirmMs = 5_000)
            host.startPrint(printFile(), "a.gcode.3mf", null)
            host.close()
        }
        state = "RUNNING"
        FakeBambuPrinter {
            if (it.has("pushing")) fullReport(state, "a")
            it.optJSONObject("print")?.let { p -> state = if (p.getString("command") == "pause") "PAUSE" else "FAILED" }
        }.use { printer ->
            val host = printer.host(replyMs = 200, confirmMs = 5_000)
            assertTrue(host.control(PrintHost.JobAction.PAUSE))
            assertTrue(host.control(PrintHost.JobAction.CANCEL))
            host.close()
        }
    }

    @Test
    fun aLateRefusalIsStillAnError() {
        var seq = ""
        FakeBambuPrinter {
            it.optJSONObject("print")?.let { p -> seq = p.getString("sequence_id") }
            if (it.has("pushing")) report("""{"print":{"command":"stop","sequence_id":"$seq","result":"FAIL","reason":"busy"}}""")
        }.use { printer ->
            val host = printer.host(replyMs = 200, confirmMs = 5_000)
            val e = assertThrows(IOException::class.java) { host.control(PrintHost.JobAction.CANCEL) }
            assertTrue(e.message, e.message!!.contains("busy"))
            host.close()
        }
    }

    @Test
    fun md5CoversTheWholeFile() {
        val file = File.createTempFile("orca", ".bin").apply { writeBytes(ByteArray(200_001) { (it * 31).toByte() }) }
        assertEquals(MessageDigest.getInstance("MD5").digest(file.readBytes()).joinToString("") { "%02x".format(it) }, md5Hex(file))
        file.delete()
    }

    @Test
    fun anOldAnswerToAnotherAppIsNotOurs() {
        FakeBambuPrinter {
            if (it.has("pushing")) {
                val next = BambuReport.nextSequence().toLong()
                for (seq in next..next + 5) report("""{"print":{"command":"pause","sequence_id":"$seq","result":"FAIL","reason":"other app"}}""")
                fullReport("RUNNING")
            }
            it.optJSONObject("print")?.let { p ->
                report("""{"print":{"command":"pause","sequence_id":"${p.getString("sequence_id")}","result":"SUCCESS"}}""")
            }
        }.use { printer ->
            val host = printer.host()
            host.status()
            assertEquals("SUCCESS", host.command(JSONObject().put("command", "pause"))!!.getString("result"))
            host.close()
        }
    }

    @Test
    fun aSilentConnectionCountsAsDropped() {
        FakeBambuPrinter().use { printer ->
            val client = MqttClient("127.0.0.1", printer.port, "test", "bblp", "x", idleTimeoutMs = 300) { _, _ -> }
            client.connect()
            waitFor("a connection without any packet still counts as connected") { !client.isConnected }
            assertFalse(client.isConnected)
            client.close()
        }
    }
}
