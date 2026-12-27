package app.orcaandroid.net

import java.io.File
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The OctoPrint host against a real OctoPrint with its Virtual Printer (android/scripts/hosttest/octoprint.sh).
 * Skipped unless OCTOPRINT_TEST_URL and OCTOPRINT_TEST_KEY are set; OCTOPRINT_TEST_RO_KEY is the key of a user
 * who may upload but not print. Prints what the app reports next to what the server says.
 */
class OctoPrintLiveTest {
    private val url = System.getenv("OCTOPRINT_TEST_URL").orEmpty()
    private val key = System.getenv("OCTOPRINT_TEST_KEY").orEmpty()
    private val roKey = System.getenv("OCTOPRINT_TEST_RO_KEY").orEmpty()

    private fun host(k: String = key, u: String = url) = PrintHost.create(PrinterConnection(HostType.OCTOPRINT, u, k))
    private val admin by lazy { Http(mapOf("X-Api-Key" to key)) }

    private fun gcode(dwells: Int): File = File.createTempFile("orca", ".gcode").apply {
        writeText("M104 S210\nM140 S60\nG28\n" + (0 until dwells).joinToString("") { "G4 P500\nG1 X${it % 50}\n" })
        deleteOnExit()
    }

    private fun log(what: String, block: () -> Any?) {
        val r = runCatching(block)
        println("LIVE $what => " + r.fold({ it.toString() }, { "${it.javaClass.simpleName}: ${it.message}" }))
    }

    private fun server() = admin.get("$url/api/job").replace(Regex("\\s+"), " ")

    private fun until(h: PrintHost, seconds: Int = 40, done: (PrinterStatus) -> Boolean): PrinterStatus {
        val end = System.currentTimeMillis() + seconds * 1000
        while (true) {
            val s = h.status()!!
            if (done(s) || System.currentTimeMillis() > end) return s
            Thread.sleep(300)
        }
    }

    private fun untilServer(state: String) {
        val end = System.currentTimeMillis() + 20_000
        while (JSONObject(server()).optString("state") != state && System.currentTimeMillis() < end) Thread.sleep(300)
    }

    private fun report(what: String, h: PrintHost) {
        log("$what app") { h.status() }
        log("$what server") { server() }
    }

    private fun connection(command: String) {
        admin.send("$url/api/connection", "POST", JSONObject().put("command", command).toString())
    }

    @Test
    fun live() {
        assumeTrue("no OctoPrint given", url.isNotEmpty() && key.isNotEmpty())
        val h = host()
        val name = "Würfel Ä ü 立方 (1) #2.gcode"
        log("test") { h.test() }
        log("test web UI path") { host(u = "$url/nothing").test() }
        log("test refused port") { host(u = "http://127.0.0.1:1").test() }
        log("test wrong key") { host("wrong").test() }
        log("test missing key") { host("").test() }
        log("status wrong key") { host("wrong").status() }
        log("test no-print user") { host(roKey).test() }

        log("upload only") { h.upload(gcode(2), "only.gcode", false) {}; "ok" }
        log("upload non-ASCII and print") { h.upload(gcode(60), name, true) {}; "ok" }
        until(h) { it.state == PrinterStatus.State.PRINTING && (it.progress ?: 0f) > 0.05f }
        report("printing", h)
        log("temps server") { admin.get("$url/api/printer?exclude=sd,state").replace(Regex("\\s+"), " ") }
        log("start while printing") { h.upload(gcode(2), "other.gcode", true) {}; "ok" }
        log("overwrite the printing file") { h.upload(gcode(2), name, true) {}; "ok" }
        log("pause") { h.control(PrintHost.JobAction.PAUSE) }
        untilServer("Paused")
        report("paused", h)
        log("start while paused") { h.upload(gcode(2), "other2.gcode", true) {}; "ok" }
        log("resume") { h.control(PrintHost.JobAction.RESUME) }
        until(h) { it.state == PrinterStatus.State.PRINTING }
        report("resumed", h)
        log("cancel") { h.control(PrintHost.JobAction.CANCEL) }
        until(h) { !it.isActive }
        Thread.sleep(2000)
        report("cancelled", h)
        log("cancelled, new host") { host().status() }
        log("pause when idle") { h.control(PrintHost.JobAction.PAUSE) }

        log("short upload and print") { h.upload(gcode(6), "short.gcode", true) {}; "ok" }
        until(h) { it.state == PrinterStatus.State.PRINTING }
        until(h) { !it.isActive }
        report("finished", h)
        log("finished, new host") { host().status() }

        log("no-print user upload and print") { host(roKey).upload(gcode(2), "ro-${System.currentTimeMillis()}.gcode", true) {}; "ok" }
        log("no-print user status") { host(roKey).status() }
        log("no-print user overwrite") { host(roKey).upload(gcode(2), "short.gcode", false) {}; "ok" }

        try {
            connection("disconnect")
            Thread.sleep(2000)
            report("disconnected", h)
            log("disconnected start") { h.upload(gcode(2), "off.gcode", true) {}; "ok" }
            log("disconnected pause") { h.control(PrintHost.JobAction.PAUSE) }
        } finally {
            connection("connect")
        }
        until(h) { it.state != PrinterStatus.State.OFFLINE && it.nozzleTemp != null }
        report("reconnected", h)
        // The time left needs OctoPrint's analysis of the file (or a long print): upload, wait, then start.
        h.upload(gcode(200), "timed.gcode", false) {}
        Thread.sleep(15_000)
        admin.send("$url/api/files/local/timed.gcode", "POST", """{"command":"select","print":true}""")
        until(h, 60) { it.remainingSeconds != null }
        report("time left", h)
        h.control(PrintHost.JobAction.CANCEL)
        log("camera") { h.cameraSnapshot()?.size }
    }
}
