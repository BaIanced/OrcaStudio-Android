package app.orcaandroid.net

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Answers recorded from a real Moonraker (43264ce) with a real Klipper (57330fa), replayed. */
class MoonrakerReplyTest {
    private var server: HttpServer? = null

    @After
    fun stop() {
        server?.stop(0)
    }

    private fun host(vararg routes: Pair<String, Pair<Int, String>>, key: String = ""): PrintHost {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        for ((path, reply) in routes) s.createContext(path) { ex ->
            ex.requestBody.readBytes()
            val b = reply.second.toByteArray()
            ex.sendResponseHeaders(reply.first, b.size.toLong())
            ex.responseBody.write(b)
            ex.close()
        }
        s.start()
        server = s
        return PrintHost.create(PrinterConnection(HostType.MOONRAKER, "http://127.0.0.1:${s.address.port}", key))
    }

    private val info = "/server/info" to (200 to """{"result":{"klippy_connected":true,"klippy_state":"ready"}}""")

    private fun status(reply: String) = host(info, "/printer/objects/query" to (200 to reply)).status()!!

    @Test
    fun noRemainingTimeBeforeTheFirstExtrusion() {
        val s = status(
            """{"result":{"eventtime":131.357,"status":{"print_stats":{"filename":"second.gcode","total_duration":4.115,"print_duration":0.0,"filament_used":0.0,"state":"paused","message":"","info":{"total_layer":3,"current_layer":2}},"display_status":{"progress":0.7263681592039801,"message":null},"virtual_sdcard":{"progress":0.7263681592039801,"is_active":false,"file_position":146,"file_size":201},"extruder":{"temperature":25.02,"target":205.0},"heater_bed":{"temperature":25.02,"target":60.0},"webhooks":{"state":"ready","state_message":"Printer is ready"}}}}""",
        )
        assertEquals(PrinterStatus.State.PAUSED, s.state)
        assertNull(s.remainingSeconds)
        assertEquals(2, s.layer)
        assertEquals(3, s.totalLayers)
        assertEquals(60f, s.bedTarget!!, 0f)
    }

    @Test
    fun shutdownMessageWinsOverTheLastJobsError() {
        val s = status(
            """{"result":{"eventtime":156.669,"status":{"print_stats":{"filename":"e.gcode","print_duration":0.0,"state":"error","message":"Requested temperature (9999.0) out of range (0.0:300.0)","info":{"total_layer":null,"current_layer":null}},"webhooks":{"state":"shutdown","state_message":"Shutdown due to webhooks request\nPrinter is shutdown\n"},"virtual_sdcard":{"progress":0.296}}}}""",
        )
        assertEquals(PrinterStatus.State.ERROR, s.state)
        assertTrue(s.message, s.message!!.startsWith("Shutdown due to webhooks request"))
        assertNull(s.layer)
    }

    @Test
    fun objectsOfTheJobAndWhichCanBeSkipped() {
        val s = status(
            """{"result":{"eventtime":102.527,"status":{"print_stats":{"filename":"skiprec.gcode","print_duration":2.061,"state":"printing","message":"","info":{"total_layer":null,"current_layer":null}},"virtual_sdcard":{"progress":0.853},"webhooks":{"state":"ready","state_message":"Printer is ready"},"exclude_object":{"objects":[{"name":"CUBE.STL_ID_0_COPY_0","center":[60,80.5],"polygon":[[50,70],[70,70],[70,91],[50,91]]},{"name":"CUBE.STL_ID_0_COPY_0"},{"name":"CUBE.STL_ID_1_COPY_0","center":[120,80.5],"polygon":[[110,70],[130,70],[130,91],[110,91]]},{"name":"PLAIN"}],"excluded_objects":["CUBE.STL_ID_1_COPY_0"],"current_object":"CUBE.STL_ID_0_COPY_0"}}}}""",
        )
        assertEquals(
            listOf(
                PrintObject("CUBE.STL_ID_0_COPY_0", current = true, x = 60f, y = 80.5f), // defined twice in the G-code
                PrintObject("CUBE.STL_ID_1_COPY_0", skipped = true, x = 120f, y = 80.5f),
                PrintObject("PLAIN"),
            ),
            s.objects,
        )
        assertEquals(listOf(true, false, true), s.objects.map(s::canSkip))
    }

    /** Klipper answers {} for a module it doesn't have, and null for the current object between two of them. */
    @Test
    fun noObjectsWithoutTheModuleOrLabels() {
        fun objects(module: String) =
            status("""{"result":{"status":{"print_stats":{"state":"printing","filename":"a.gcode"}$module}}}""").also { server!!.stop(0) }
        for (module in listOf("", ""","exclude_object":{}""", ""","exclude_object":{"objects":[],"excluded_objects":[],"current_object":null}""")) {
            val s = objects(module)
            assertEquals(PrinterStatus.State.PRINTING, s.state)
            assertEquals(emptyList<PrintObject>(), s.objects)
            assertFalse(s.offersSkip)
        }
        val s = objects(""","exclude_object":{"objects":[{"name":"NULL"},{"center":[1,2]},{"name":"B","center":[]}],"excluded_objects":[],"current_object":null}""")
        assertEquals(listOf(PrintObject("NULL"), PrintObject("B")), s.objects)
    }

    @Test
    fun skipIsOfferedOnlyInARunningJobWithAnotherObjectLeft() {
        val a = PrintObject("A")
        val b = PrintObject("B")
        val gone = PrintObject("C", skipped = true)
        for (state in PrinterStatus.State.entries) {
            val active = state == PrinterStatus.State.PRINTING || state == PrinterStatus.State.PAUSED
            assertEquals(state.name, active, PrinterStatus(state, objects = listOf(a, b)).offersSkip)
            assertEquals(state.name, active, PrinterStatus(state, objects = listOf(a, b)).canSkip(a))
        }
        val printing = PrinterStatus(PrinterStatus.State.PRINTING)
        assertFalse(printing.copy(objects = listOf(a)).offersSkip)
        val last = printing.copy(objects = listOf(a, gone))
        assertTrue(last.offersSkip && last.oneObjectLeft)
        assertFalse(last.canSkip(a) || last.canSkip(gone))
        val odd = PrintObject("A\"B")
        assertFalse(printing.copy(objects = listOf(odd, a, b)).canSkip(odd))
    }

    @Test
    fun namesThatCouldEndTheParameterAreNotSent() {
        for (name in listOf("CUBE.STL_ID_0_COPY_0", "GRÖSSE-2 (1)", "A=B RESET=1", "A;B#C'D*9", "<C>/%&+"))
            assertTrue(name, PrintObject(name).hasSafeName)
        var sent: String? = null
        val h = host("/printer/gcode/script" to (200 to """{"result":"ok"}"""))
        server!!.removeContext("/printer/gcode/script")
        server!!.createContext("/printer/gcode/script") { ex ->
            sent = ex.requestURI.query
            ex.sendResponseHeaders(200, -1)
            ex.close()
        }
        for (name in listOf("", " ", "A\"B", "A\\", "A\nM112", "A\rB", "A\tB", "A\u0000", "A\u007f")) {
            assertFalse(name, PrintObject(name).hasSafeName)
            assertFalse(name, h.skipObject(PrintObject(name)))
        }
        assertNull(sent)
        assertTrue(h.skipObject(PrintObject("A&B=1;Ö")))
        assertEquals("script=EXCLUDE_OBJECT NAME=\"A&B=1;Ö\"", sent)
    }

    @Test
    fun theReasonComesFromTheTracebacksLastLine() {
        val busy = """{"error":{"code":400,"message":"Bad Request","traceback":"Traceback (most recent call last):\n\n  File \"/home/u/moonraker/moonraker/components/klippy_apis.py\", line 147, in start_print\n    ret = await self.run_gcode(script)\n\nmoonraker.utils.exceptions.ServerError: SD busy\n"}}"""
        try {
            host(info, "/printer/print/start" to (400 to busy)).startUploaded("a.gcode")
            fail("expected a refusal")
        } catch (e: HttpStatusException) {
            assertEquals("HTTP 400: SD busy", e.message)
        }
        fun body(last: String) = JSONObject().put("error", JSONObject().put("message", "Bad Request").put("traceback", "Traceback:\n  File \"/srv/x.py\"\n$last\n")).toString()
        for (last in listOf(
            "KeyError: 'nope.gcode'",
            "moonraker.utils.exceptions.ServerError: Unable to open /home/u/gcodes/a.gcode",
            "moonraker.utils.exceptions.ServerError: No such file: '/home/u/a'",
            "moonraker.utils.exceptions.ServerError: ",
        )) assertEquals(last, "Bad Request", Http.serverMessage(body(last)))
        assertEquals("Move out of range: 1/2", Http.serverMessage(body("x.ServerError: Move out of range: 1/2")))
    }

    /** OctoPrint sends `error` as a string, PrusaLink `message` at the top. */
    @Test
    fun otherHostsErrorBodiesReadAsBefore() {
        assertEquals("Printer is not operational", Http.serverMessage("""{"error":"Printer is not operational"}"""))
        assertEquals("Bad Request", Http.serverMessage("""{"error":"Bad Request"}"""))
        assertEquals("File already exists", Http.serverMessage("""{"title":"Conflict","message":"File already exists"}"""))
        assertEquals("Not Found", Http.serverMessage("""{"error":{"message":"Not Found"}}"""))
        assertNull(Http.serverMessage("<html>Bad Request</html>"))
    }

    @Test
    fun wrongPasswordIsNamed() {
        val h = host(
            info,
            "/access/login" to (400 to """{"error":{"code":400,"message":"Bad Request","traceback":"Traceback (most recent call last):\n\nmoonraker.utils.exceptions.ServerError: Invalid Password\n"}}"""),
            key = "nobody:wrong",
        )
        try {
            h.test()
            fail("expected a refusal")
        } catch (e: HttpStatusException) {
            assertTrue(e.message, e.message!!.contains("user name and password"))
        }
    }

    @Test
    fun uploadOverThePrintingFileIsNotAKeyProblem() {
        val h = host(
            info,
            "/server/files/upload" to (403 to """{"error":{"code":403,"message":"Forbidden","traceback":"Traceback (most recent call last):\n\nmoonraker.utils.exceptions.ServerError: File is loaded, upload not permitted\n"}}"""),
            "/printer/objects/query" to (200 to """{"result":{"status":{"print_stats":{"filename":"job.gcode","state":"printing","message":""},"webhooks":{"state":"ready"}}}}"""),
        )
        val f = File.createTempFile("orca", ".gcode").apply { writeText("G28\n"); deleteOnExit() }
        try {
            h.upload(f, "job.gcode", false) {}
            fail("expected a refusal")
        } catch (e: IOException) {
            assertTrue(e.message, e.message!!.contains("another name") && !e.message!!.contains("API key"))
        }
        // Another name is not the loaded file: the server's refusal stays as it is.
        try {
            h.upload(f, "other.gcode", false) {}
            fail("expected a refusal")
        } catch (e: HttpStatusException) {
            assertEquals(403, e.code)
        }
    }
}

/**
 * The same host class against a real Moonraker and Klipper; skipped unless ORCA_MOONRAKER_URL is set.
 * android/scripts/hosttest/moonraker.sh starts them (ORCA_MOONRAKER_CTL: the command that runs it).
 */
class MoonrakerRealServerTest {
    private val url = System.getenv("ORCA_MOONRAKER_URL").orEmpty().trimEnd('/')
    private val ctl = System.getenv("ORCA_MOONRAKER_CTL").orEmpty()
    private val servers = mutableListOf<HttpServer>()

    private fun host(key: String = "", address: String = url, web: String = "") =
        PrintHost.create(PrinterConnection(HostType.MOONRAKER, address, key, web))

    // The server's own view, asked past the class under test.
    private fun raw(path: String, method: String = "GET", body: String? = null, key: String = ""): String {
        val c = URL(url + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        if (key.isNotEmpty()) c.setRequestProperty("X-Api-Key", key)
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val stream = if (c.responseCode < 400) c.inputStream else c.errorStream
        return stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
    }

    private fun result(path: String) = JSONObject(raw(path)).getJSONObject("result")

    private fun objects() = result("/printer/objects/query?print_stats&virtual_sdcard&extruder&heater_bed&webhooks").getJSONObject("status")

    private fun serverState() = objects().getJSONObject("print_stats").getString("state")

    private fun klippyState() = result("/server/info").getString("klippy_state")

    private fun waitFor(what: String, seconds: Int = 30, done: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) {
            if (runCatching(done).getOrDefault(false)) return
            Thread.sleep(200)
        }
        fail("timed out waiting for $what")
    }

    private fun gcode(text: String) = File.createTempFile("orca", ".gcode").apply { writeText(text); deleteOnExit() }

    /** Three layers with dwells, extruding from the first one. */
    private fun printJob(dwellMs: Int = 2000) = gcode(
        buildString {
            append("SET_PRINT_STATS_INFO TOTAL_LAYER=3\nM104 S205\nM140 S60\nM83\n")
            for (layer in 1..3) {
                append("SET_PRINT_STATS_INFO CURRENT_LAYER=$layer\nG1 E1 F600\n")
                repeat(3) { append("G4 P$dwellMs\nG1 E0.2 F600\n") }
            }
        },
    )

    private fun ctl(command: String) {
        val p = ProcessBuilder(ctl.split(' ') + command).redirectErrorStream(true).start()
        p.inputStream.use { it.readBytes() }
        assertEquals("$command failed", 0, p.waitFor())
    }

    @Before
    fun idlePrinter() {
        assumeTrue("ORCA_MOONRAKER_URL not set", url.isNotEmpty())
        waitFor("Moonraker") { klippyState().isNotEmpty() }
        if (klippyState() != "ready") {
            raw("/printer/firmware_restart", "POST")
            waitFor("Klippy ready") { klippyState() == "ready" }
        }
        raw("/server/job_queue/job?all=true", "DELETE")
        if (serverState() in listOf("printing", "paused")) raw("/printer/print/cancel", "POST")
        raw("/printer/gcode/script?script=SDCARD_RESET_FILE", "POST")
        raw("/printer/gcode/script?script=TURN_OFF_HEATERS", "POST")
        waitFor("standby") { serverState() == "standby" }
    }

    @After
    fun stop() = servers.forEach { it.stop(0) }

    @Test
    fun connectionTestAndWrongAddress() {
        assertEquals("Moonraker · Klipper: ready", host().test())
        // Without a port, Moonraker's own one is found.
        if (url.endsWith(":7125")) assertEquals("Moonraker · Klipper: ready", host(address = url.removeSuffix(":7125")).test())
        try {
            host(address = "http://127.0.0.1:1").test()
            fail("expected no connection")
        } catch (e: ConnectException) {
            println("wrong port: ${e.message}")
        }
        try {
            host(address = "$url/nothing").test()
            fail("expected an HTTP error")
        } catch (e: HttpStatusException) {
            assertEquals(404, e.code)
        }
    }

    @Test
    fun uploadKeepsSpacesSymbolsAndNonAsciiNames() {
        val f = gcode("G4 P100\n")
        for (name in listOf("plain.gcode", "a b Würfel ü 試 (1) #2; 100% & x+y='z'.gcode", "sub dir/Ünter ordner.gcode")) {
            host().upload(f, name, false) {}
            val listed = JSONObject(raw("/server/files/list?root=gcodes")).getJSONArray("result")
            val paths = (0 until listed.length()).map { listed.getJSONObject(it).getString("path") }
            assertTrue("$name not in $paths", name in paths)
            assertEquals("standby", serverState())
            assertTrue(host().startUploaded(name))
            waitFor("$name to finish") { serverState() == "complete" }
            val s = host().status()!!
            assertEquals(PrinterStatus.State.FINISHED, s.state)
            assertEquals(name, s.file)
            assertEquals(1f, s.progress!!, 0f)
            raw("/printer/gcode/script?script=SDCARD_RESET_FILE", "POST")
        }
    }

    @Test
    fun progressLayersTemperaturesPauseResumeAndCancel() {
        val h = host()
        var sent = 0f
        h.upload(printJob(), "Job ü 1.gcode", true) { sent = it }
        assertEquals(1f, sent, 0f)
        waitFor("layer 2") { objects().getJSONObject("print_stats").getJSONObject("info").optInt("current_layer") == 2 }
        assertEquals(PrinterStatus.State.PRINTING, h.status()!!.state)
        assertTrue(h.control(PrintHost.JobAction.PAUSE))
        waitFor("paused") { serverState() == "paused" }

        val o = objects()
        val ps = o.getJSONObject("print_stats")
        val s = h.status()!!
        assertEquals(PrinterStatus.State.PAUSED, s.state)
        assertEquals("Job ü 1.gcode", s.file)
        assertEquals(o.getJSONObject("virtual_sdcard").getDouble("progress").toFloat(), s.progress!!, 0.0001f)
        assertEquals(ps.getJSONObject("info").getInt("current_layer"), s.layer)
        assertEquals(3, s.totalLayers)
        assertEquals(o.getJSONObject("extruder").getDouble("temperature").toFloat(), s.nozzleTemp!!, 1f)
        assertEquals(o.getJSONObject("heater_bed").getDouble("temperature").toFloat(), s.bedTemp!!, 1f)
        assertEquals(205f, s.nozzleTarget!!, 0f)
        assertEquals(60f, s.bedTarget!!, 0f)
        val duration = ps.getDouble("print_duration")
        assertTrue("print_duration $duration", duration > 0)
        assertEquals((duration / s.progress!! - duration).toLong(), s.remainingSeconds!!)
        assertNull(s.message)

        assertTrue(h.control(PrintHost.JobAction.RESUME))
        waitFor("resumed") { serverState() == "printing" }
        assertEquals(PrinterStatus.State.PRINTING, h.status()!!.state)
        assertTrue(h.control(PrintHost.JobAction.CANCEL))
        waitFor("cancelled") { serverState() == "cancelled" }
        assertEquals(PrinterStatus.State.STOPPED, h.status()!!.state)
    }

    /** The second name would clear the skipped list (RESET=1) if any part of it were read as a parameter of its own. */
    @Test
    fun skipsOneObjectOfTheRunningJob() {
        val odd = "PART 2 RESET=1;#'(É)*9"
        val h = host()
        h.upload(
            gcode(
                buildString {
                    append("EXCLUDE_OBJECT_DEFINE NAME=Cube.stl_id_0_copy_0 CENTER=60,80.5\n")
                    append("EXCLUDE_OBJECT_DEFINE NAME=\"$odd\" CENTER=120,80.5\n")
                    append("EXCLUDE_OBJECT_DEFINE NAME=Cube.stl_id_2_copy_0\nM83\n")
                    append("EXCLUDE_OBJECT_START NAME=Cube.stl_id_0_copy_0\nG1 E1 F600\n")
                    repeat(20) { append("G4 P500\nG1 E0.2 F600\n") }
                    append("EXCLUDE_OBJECT_END NAME=Cube.stl_id_0_copy_0\n")
                },
            ),
            "objects.gcode", true,
        ) {}
        waitFor("first object") { h.status()!!.objects.any { it.current } }
        // Klipper sorts them by name.
        val (first, second, third) = h.status()!!.also { assertTrue(it.offersSkip) }.objects
        assertEquals(PrintObject("CUBE.STL_ID_0_COPY_0", current = true, x = 60f, y = 80.5f), first)
        assertEquals(PrintObject("CUBE.STL_ID_2_COPY_0"), second)
        assertEquals(PrintObject(odd, x = 120f, y = 80.5f), third)
        fun excluded() = result("/printer/objects/query?exclude_object").getJSONObject("status").getJSONObject("exclude_object")
            .getJSONArray("excluded_objects").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }

        assertTrue(h.skipObject(second))
        assertTrue(h.skipObject(third))
        assertEquals(setOf(second.name, odd), excluded())
        val s = h.status()!!
        assertEquals(listOf(false, true, true), s.objects.map { it.skipped })
        assertTrue(s.oneObjectLeft)
        assertEquals(listOf(false, false, false), s.objects.map(s::canSkip))
        // What could end the quotes or the line is never sent.
        assertFalse(h.skipObject(PrintObject("X\" RESET=1 NAME=\"Y")))
        assertFalse(h.skipObject(PrintObject("X\nEXCLUDE_OBJECT RESET=1")))
        assertEquals(setOf(second.name, odd), excluded())
        assertEquals("printing", serverState())
    }

    @Test
    fun aFailingJobReportsKlippersReason() {
        val h = host()
        h.upload(gcode("G4 P300\nM104 S9999\nG4 P300\n"), "fails.gcode", true) {}
        waitFor("error") { serverState() == "error" }
        val s = h.status()!!
        assertEquals(PrinterStatus.State.ERROR, s.state)
        assertEquals(objects().getJSONObject("print_stats").getString("message"), s.message)
    }

    @Test
    fun aSecondJobIsQueuedAndTheLoadedFileCannotBeReplaced() {
        val h = host()
        h.upload(printJob(), "first.gcode", true) {}
        waitFor("printing") { serverState() == "printing" }
        try {
            h.upload(printJob(), "second.gcode", true) {}
            fail("expected a queued job")
        } catch (_: PrintQueuedException) {
        }
        val queue = result("/server/job_queue/status").getJSONArray("queued_jobs")
        assertEquals("second.gcode", queue.getJSONObject(0).getString("filename"))
        try {
            h.upload(printJob(), "first.gcode", false) {}
            fail("expected a refusal")
        } catch (e: IOException) {
            assertTrue(e.message, e.message!!.contains("another name"))
        }
        // Klipper refuses the start itself.
        try {
            h.startUploaded("second.gcode")
            fail("expected a refusal")
        } catch (e: HttpStatusException) {
            assertEquals(400, e.code)
            println("start while busy: ${e.message}")
        }
    }

    @Test
    fun startingAMissingFileIsRefused() {
        try {
            host().startUploaded("not there.gcode")
            fail("expected a refusal")
        } catch (e: HttpStatusException) {
            assertEquals(400, e.code)
            println("missing file: ${e.message}")
        }
    }

    @Test
    fun klippyShutDownIsAnErrorWithItsReason() {
        val h = host()
        raw("/printer/emergency_stop", "POST")
        waitFor("shutdown") { klippyState() == "shutdown" }
        assertEquals("Moonraker · Klipper: shutdown", h.test())
        val s = h.status()!!
        assertEquals(PrinterStatus.State.ERROR, s.state)
        assertTrue(s.message, s.message!!.startsWith("Shutdown"))
        // Moonraker keeps the job for later.
        try {
            h.upload(printJob(), "while shut down.gcode", true) {}
            fail("expected a queued job")
        } catch (_: PrintQueuedException) {
        }
    }

    @Test
    fun klipperStoppedWhileMoonrakerRuns() {
        assumeTrue("ORCA_MOONRAKER_CTL not set", ctl.isNotEmpty())
        val h = host()
        ctl("klippy-stop")
        try {
            waitFor("disconnected") { klippyState() == "disconnected" }
            assertEquals("Moonraker · Klipper: disconnected", h.test())
            try {
                h.status()
                fail("expected 503")
            } catch (e: HttpStatusException) {
                assertEquals(503, e.code)
                println("status without Klipper: ${e.message}")
            }
            try {
                h.upload(printJob(), "no klipper.gcode", true) {}
                fail("expected no start")
            } catch (e: IOException) {
                println("upload and print without Klipper: ${e.javaClass.simpleName}: ${e.message}")
            }
        } finally {
            ctl("klippy-start")
            waitFor("Klippy ready", 60) { klippyState() == "ready" }
        }
    }

    @Test
    fun webcamSnapshot() {
        val picture = byteArrayOf(-1, -40, 1, 2, 3, -1, -39)
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/webcam/") { ex ->
            ex.sendResponseHeaders(200, picture.size.toLong())
            ex.responseBody.write(picture)
            ex.close()
        }
        s.start()
        servers += s
        val web = "http://127.0.0.1:${s.address.port}"
        assertNull(host().cameraSnapshot())
        try {
            // Relative, as Mainsail and Fluidd store it: it belongs to the web UI's address. Then absolute.
            for ((snapshot, ui) in listOf("/webcam/?action=snapshot" to web, "$web/webcam/?action=snapshot" to "")) {
                raw("/server/webcams/item", "POST", JSONObject().put("name", "cam").put("snapshot_url", snapshot).put("stream_url", "/webcam/?action=stream").toString())
                assertEquals(1, result("/server/webcams/list").getJSONArray("webcams").length())
                assertArrayEquals(picture, host(web = ui).cameraSnapshot())
            }
        } finally {
            raw("/server/webcams/item?name=cam", "DELETE")
        }
    }

    @Test
    fun apiKeyAndLoginWhenNotATrustedClient() {
        assumeTrue("ORCA_MOONRAKER_CTL not set", ctl.isNotEmpty())
        val key = JSONObject(raw("/access/api_key")).getString("result")
        ctl("auth-on")
        try {
            waitFor("Moonraker refusing") { "\"code\":401" in raw("/server/info").replace(" ", "") }
            waitFor("Klippy ready") { JSONObject(raw("/server/info", key = key)).getJSONObject("result").getString("klippy_state") == "ready" }
            for (wrong in listOf("", "0123456789abcdef0123456789abcdef", "nobody:wrong")) {
                try {
                    host(wrong).test()
                    fail("expected a refusal for '$wrong'")
                } catch (e: HttpStatusException) {
                    println("key '$wrong': ${e.message}")
                    assertEquals(if (':' in wrong) 400 else 401, e.code)
                }
            }
            val h = host(key)
            assertEquals("Moonraker · Klipper: ready", h.test())
            h.upload(gcode("G4 P100\n"), "with key.gcode", false) {}
            assertEquals(PrinterStatus.State.IDLE, h.status()!!.state)
            raw("/access/user", "POST", """{"username":"orcatest","password":"secret:with colon"}""", key)
            try {
                val login = host("orcatest:secret:with colon")
                assertEquals("Moonraker · Klipper: ready", login.test())
                login.upload(gcode("G4 P100\n"), "with login.gcode", false) {}
                assertEquals(PrinterStatus.State.IDLE, login.status()!!.state)
            } finally {
                raw("/access/user", "DELETE", """{"username":"orcatest"}""", key)
            }
        } finally {
            ctl("auth-off")
            waitFor("Klippy ready", 60) { klippyState() == "ready" }
        }
    }
}
