package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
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
            assertTrue(host.fullStatus()!!.complete)
            assertTrue("waited for trays that never come", System.nanoTime() - start < 3_000_000_000L)
            host.close()
        }
    }

    private fun FakeBambuPrinter.trays(vararg types: String) = report(JSONObject().put("print", JSONObject().put("command", "push_status").put("msg", 0)
        .put("ams", JSONObject().put("ams", org.json.JSONArray().put(JSONObject().put("id", "0").put("tray", org.json.JSONArray(types.mapIndexed { i, t ->
            JSONObject().put("id", "$i").put("tray_type", t).put("tray_color", "FF0000FF") }))))) ).toString())

    /** The printer was away and a spool was changed: without its answer the list from before is not shown as the loaded one. */
    @Test
    fun traysFromBeforeAReconnectAreNotCurrent() {
        var answers = true
        FakeBambuPrinter { if (it.has("pushing") && answers) trays("PLA", "PETG") }.use { printer ->
            val host = printer.host(replyMs = 400)
            assertEquals(listOf("PLA", "PETG"), host.fullStatus()?.trays?.map { it.type })
            answers = false
            // The connection is the same: a change would have come, so the list is right without an answer too.
            assertEquals(listOf("PLA", "PETG"), host.fullStatus()?.trays?.map { it.type })
            printer.drop()
            // Until the client has noticed the drop, sending fails (the app asks again at its next poll).
            waitFor("no new connection") { try { host.fullStatus() == null } catch (e: IOException) { false } }
            assertEquals(2, printer.connects.get())
            answers = true
            assertEquals(2, host.fullStatus()?.trays?.size)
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

    @Test
    fun aManualCommandIsSentOnceAndItsMissingReplyIsReported() {
        val sent = java.util.concurrent.atomic.AtomicInteger()
        var speed = 2
        FakeBambuPrinter {
            it.optJSONObject("print")?.let { p ->
                sent.incrementAndGet()
                if (p.getString("command") == "print_speed") speed = p.getString("param").toInt()
            }
            if (it.has("pushing")) {
                report("""{"print":{"command":"push_status","msg":1,"spd_lvl":$speed}}""")
                fullReport("RUNNING", "a")
            }
        }.use { printer ->
            val host = printer.host(replyMs = 200, confirmMs = 1_500)
            fun send(c: PrinterControl) = host.command(c.print!!) { BambuCommands.shows(c.print, it) }
            host.status()
            assertThrows(NotConfirmedException::class.java) { send(PrinterControl.home()) }
            assertEquals(1, sent.get())
            assertEquals(2, host.status().speedLevel)
            // No reply, but the status shows it.
            send(PrinterControl.speed(3))
            assertEquals(2, sent.get())
            host.close()
        }
    }

    @Test
    fun theStatusShowsAManualCommand() {
        val s = PrinterStatus(PrinterStatus.State.IDLE, nozzleTarget = 220f, bedTarget = 60f, speedLevel = 2, partFan = 53)
        fun shown(c: PrinterControl) = BambuCommands.shows(c.print!!, s)
        assertTrue(shown(PrinterControl.nozzleTemp(220, TempLimits.UNKNOWN)) && shown(PrinterControl.bedTemp(60, TempLimits.UNKNOWN)) && shown(PrinterControl.speed(2)) && shown(PrinterControl.partFan(50)))
        assertFalse(shown(PrinterControl.nozzleTemp(60, TempLimits.UNKNOWN)) || shown(PrinterControl.bedTemp(220, TempLimits.UNKNOWN)) || shown(PrinterControl.speed(3)) || shown(PrinterControl.partFan(100)))
        assertFalse(shown(PrinterControl.home()) || shown(PrinterControl.jog('X', 10.0, true)) || shown(PrinterControl.extrude(5.0)))
        assertFalse(BambuCommands.shows(PrinterControl.speed(2).print!!, PrinterStatus(PrinterStatus.State.IDLE)))
    }

    @Test
    fun theStatusShowsAnAnsweredAlert() {
        val alert = PrinterAlert("03008001", 0x03008001)
        val paused = PrinterStatus(PrinterStatus.State.PAUSED, alerts = listOf(alert))
        fun answered(button: Int, after: PrinterStatus, before: PrinterStatus = paused) =
            BambuCommands.answered(BambuReport.alertCommand(button, alert, before)!!, alert, before)(after)
        val running = paused.copy(state = PrinterStatus.State.PRINTING)
        assertTrue(answered(2, running))
        assertFalse(answered(2, paused))
        assertFalse("it ran before", answered(2, running, running))
        assertTrue(answered(5, paused.copy(state = PrinterStatus.State.ERROR)))
        assertFalse(answered(5, running))
        assertTrue(answered(11, paused.copy(alerts = emptyList())))
        assertFalse(answered(11, paused))
        assertFalse(answered(11, PrinterStatus(PrinterStatus.State.OFFLINE)))
    }

    /** The host is new for each send, so it has to ask what the printer does before it sends the print. */
    @Test
    fun aPrintOfTheSameNameThatRanBeforeDoesNotConfirmANewOne() {
        val prints = AtomicInteger()
        FakeBambuPrinter {
            if (it.has("pushing")) fullReport("RUNNING", "a")
            if (it.has("print")) prints.incrementAndGet()
        }.use { printer ->
            val host = printer.host(replyMs = 1_000, confirmMs = 1_000)
            assertThrows(NotConfirmedException::class.java) { host.startPrint(printFile(), "a.gcode.3mf", null) }
            assertEquals(1, prints.get())
            host.close()
        }
    }

    /** A printer that sends no complete report still gets the print, once; only its answer can confirm it. */
    @Test
    fun aPrinterWithoutACompleteReportStillPrints() {
        for (answers in listOf(true, false)) {
            val prints = AtomicInteger()
            FakeBambuPrinter {
                it.optJSONObject("print")?.let { p ->
                    prints.incrementAndGet()
                    if (answers) report("""{"print":{"command":"project_file","sequence_id":"${p.getString("sequence_id")}","result":"SUCCESS"}}""")
                }
            }.use { printer ->
                val host = printer.host(replyMs = 1_000, confirmMs = 500)
                if (answers) host.startPrint(printFile(), "a.gcode.3mf", null)
                else assertThrows(NotConfirmedException::class.java) { host.startPrint(printFile(), "a.gcode.3mf", null) }
                assertEquals(1, prints.get())
                host.close()
            }
        }
    }

    /** Cancelled while the host still asks for the printer's state: the print is not sent. */
    @Test
    fun aCancelBeforeThePrintCommandStopsIt() {
        val prints = AtomicInteger()
        lateinit var host: BambuHost
        FakeBambuPrinter {
            if (it.has("pushing")) { host.cancelUpload(); fullReport("IDLE") }
            if (it.has("print")) prints.incrementAndGet()
        }.use { printer ->
            host = printer.host(replyMs = 1_000, confirmMs = 500)
            assertThrows(UploadCancelledException::class.java) { host.startPrint(printFile(), "a.gcode.3mf", null) }
            Thread.sleep(200)
            assertEquals(0, prints.get())
            host.close()
        }
    }

    /** A slow printer: no answer, but its state follows later. */
    @Test
    fun theStateConfirmsACommandWithoutAReply() {
        var state = "IDLE"
        var sent = false
        FakeBambuPrinter {
            if (it.has("print")) sent = true
            if (it.has("pushing")) {
                fullReport(state, "a")
                if (sent) report("""{"print":{"command":"push_status","msg":1,"gcode_state":"PREPARE"}}""")
            }
        }.use { printer ->
            val host = printer.host(replyMs = 1_000, confirmMs = 5_000)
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

    /** A printer that is off or takes no TLS: a switch to another one closes the host, which ends the connect of up to 15 s. */
    @Test
    fun aCloseEndsAConnectOnItsWay() {
        java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")).use { silent ->
            val host = BambuHost(PrinterConnection(HostType.BAMBU, "127.0.0.1", "x", serial = "TEST"), silent.localPort)
            val error = java.util.concurrent.CompletableFuture<Throwable?>()
            kotlin.concurrent.thread(isDaemon = true) { error.complete(runCatching { host.status() }.exceptionOrNull()) }
            silent.accept().use {
                Thread.sleep(200)
                assertFalse(error.isDone)
                host.close()
                assertTrue(error.get(2, java.util.concurrent.TimeUnit.SECONDS) is IOException)
            }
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
