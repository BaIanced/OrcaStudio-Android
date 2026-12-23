package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.security.MessageDigest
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

    @Test
    fun md5CoversTheWholeFile() {
        val file = File.createTempFile("orca", ".bin").apply { writeBytes(ByteArray(200_001) { (it * 31).toByte() }) }
        assertEquals(MessageDigest.getInstance("MD5").digest(file.readBytes()).joinToString("") { "%02x".format(it) }, md5Hex(file))
        file.delete()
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
