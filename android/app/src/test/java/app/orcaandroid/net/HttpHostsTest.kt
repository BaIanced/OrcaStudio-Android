package app.orcaandroid.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Moonraker, PrusaLink Digest and redirect handling against fake servers on the JDK HttpServer. */
class HttpHostsTest {
    private val servers = mutableListOf<HttpServer>()
    private val open = mutableListOf<ServerSocket>()

    @After
    fun stop() {
        servers.forEach { it.stop(0) }
        open.forEach { it.close() }
    }

    private fun server(vararg routes: Pair<String, (HttpExchange) -> Unit>): HttpServer {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        routes.forEach { (path, h) -> s.createContext(path) { ex -> try { h(ex) } finally { ex.close() } } }
        s.start()
        servers += s
        return s
    }

    private fun url(s: HttpServer) = "http://127.0.0.1:${s.address.port}"

    private fun HttpExchange.reply(code: Int, body: String = "", vararg headers: Pair<String, String>) {
        headers.forEach { (k, v) -> responseHeaders.add(k, v) }
        val b = body.toByteArray()
        sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong())
        if (b.isNotEmpty()) responseBody.write(b)
    }

    private fun moonraker(s: HttpServer, key: String = "") =
        PrintHost.create(PrinterConnection(HostType.MOONRAKER, url(s), key))

    private fun tempGcode(text: String = "G28\n"): File = File.createTempFile("orca", ".gcode").apply { writeText(text); deleteOnExit() }

    @Test
    fun moonrakerSendsApiKeyAndReportsKlippy() {
        var key: String? = null
        val s = server("/server/info" to { ex ->
            key = ex.requestHeaders.getFirst("X-Api-Key")
            ex.reply(200, """{"result":{"klippy_state":"ready"}}""")
        })
        assertEquals("Moonraker · Klipper: ready", moonraker(s, "abc123").test())
        assertEquals("abc123", key)
    }

    @Test
    fun moonrakerUploadSendsChecksumPathAndRoot() {
        var body = ""
        val s = server("/server/files/upload" to { ex ->
            body = ex.requestBody.readBytes().toString(Charsets.ISO_8859_1)
            ex.reply(201, """{"item":{"path":"a/b.gcode"},"print_started":true}""")
        })
        val f = tempGcode("G1 X1\n")
        moonraker(s).upload(f, "sub/dir/b.gcode", true) {}
        val sum = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        assertTrue(body.contains("name=\"checksum\"\r\n\r\n$sum"))
        assertTrue(body.contains("name=\"root\"\r\n\r\ngcodes"))
        assertTrue(body.contains("name=\"path\"\r\n\r\nsub/dir"))
        assertTrue(body.contains("name=\"print\"\r\n\r\ntrue"))
        assertTrue(body.contains("filename=\"b.gcode\""))
    }

    @Test
    fun moonrakerUploadWithoutSubfolderOmitsPath() {
        var body = ""
        val s = server("/server/files/upload" to { ex ->
            body = ex.requestBody.readBytes().toString(Charsets.ISO_8859_1)
            ex.reply(201, """{"print_started":false}""")
        })
        moonraker(s).upload(tempGcode(), "plain.gcode", false) {}
        assertFalse(body.contains("name=\"path\""))
    }

    @Test
    fun moonrakerQueuedPrintIsNotAFailedOne() {
        val s = server("/server/files/upload" to { ex ->
            ex.requestBody.readBytes()
            ex.reply(201, """{"item":{"path":"x.gcode"},"print_started":false,"print_queued":true}""")
        })
        try {
            moonraker(s).upload(tempGcode(), "x.gcode", true) {}
            fail("expected PrintQueuedException")
        } catch (_: PrintQueuedException) {
        }
        // An upload that was not asked to print has nothing to report.
        moonraker(s).upload(tempGcode(), "x.gcode", false) {}
    }

    @Test
    fun moonrakerPrintNotStartedIsAnError() {
        val s = server("/server/files/upload" to { ex ->
            ex.requestBody.readBytes()
            ex.reply(201, """{"print_started":false,"print_queued":false}""")
        })
        try {
            moonraker(s).upload(tempGcode(), "x.gcode", true) {}
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("did not start"))
        }
    }

    @Test
    fun moonrakerErrorsCarryServerMessage() {
        val s = server("/server/files/upload" to { ex ->
            ex.requestBody.readBytes()
            ex.reply(503, """{"error":{"code":503,"message":"Klippy Host not connected"}}""")
        })
        try {
            moonraker(s).upload(tempGcode(), "x.gcode", true) {}
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.contains("not ready") && e.message!!.contains("Klippy Host not connected"))
        }
    }

    @Test
    fun moonraker401And404HaveClearMessages() {
        val s = server(
            "/server/info" to { ex -> ex.reply(401, """{"error":{"message":"Unauthorized"}}""") },
            "/printer/print/start" to { ex -> ex.reply(404, """{"error":{"message":"File not found"}}""") },
        )
        try {
            moonraker(s).test()
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.startsWith("HTTP 401") && e.message!!.contains("trusted_clients"))
        }
        try {
            moonraker(s).startUploaded("missing.gcode")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.startsWith("HTTP 404") && e.message!!.contains("File not found"))
        }
    }

    @Test
    fun moonrakerStartEncodesFilename() {
        var query: String? = null
        var method: String? = null
        val s = server("/printer/print/start" to { ex ->
            query = ex.requestURI.rawQuery
            method = ex.requestMethod
            ex.reply(200, """{"result":"ok"}""")
        })
        assertTrue(moonraker(s).startUploaded("my dir/a b.gcode"))
        assertEquals("POST", method)
        assertEquals("filename=my%20dir%2Fa%20b.gcode", query)
    }

    @Test
    fun moonrakerControlHitsPauseResumeCancel() {
        val hits = mutableListOf<String>()
        val s = server("/printer/print/" to { ex -> hits += ex.requestMethod + " " + ex.requestURI.path; ex.reply(200, """{"result":"ok"}""") })
        val host = moonraker(s)
        PrintHost.JobAction.entries.forEach { assertTrue(host.control(it)) }
        assertEquals(listOf("POST /printer/print/pause", "POST /printer/print/resume", "POST /printer/print/cancel"), hits)
    }

    private fun statusServer(printStats: String, webhooks: String = """{"state":"ready","state_message":"Printer is ready"}"""): HttpServer =
        server("/printer/objects/query" to { ex ->
            ex.reply(200, """{"result":{"status":{"print_stats":$printStats,"display_status":{"progress":0.4},
                "virtual_sdcard":{"progress":0.5},"extruder":{"temperature":210.5,"target":215},
                "heater_bed":{"temperature":60.0,"target":60},"webhooks":$webhooks}}}""")
        })

    @Test
    fun moonrakerStateMapping() {
        fun state(s: String) = moonraker(statusServer("""{"state":"$s","filename":"x.gcode","print_duration":100,"message":""}""")).status()!!.state
        assertEquals(PrinterStatus.State.PRINTING, state("printing"))
        assertEquals(PrinterStatus.State.PAUSED, state("paused"))
        assertEquals(PrinterStatus.State.FINISHED, state("complete"))
        assertEquals(PrinterStatus.State.STOPPED, state("cancelled"))
        assertEquals(PrinterStatus.State.ERROR, state("error"))
        assertEquals(PrinterStatus.State.IDLE, state("standby"))
    }

    @Test
    fun moonrakerStatusFields() {
        val st = moonraker(statusServer("""{"state":"printing","filename":"x.gcode","print_duration":100,"message":"","info":{"current_layer":3,"total_layer":10}}""")).status()!!
        assertEquals(0.5f, st.progress!!, 0.001f)
        assertEquals("x.gcode", st.file)
        assertEquals(100L, st.remainingSeconds)
        assertEquals(210.5f, st.nozzleTemp!!, 0.001f)
        assertEquals(215f, st.nozzleTarget!!, 0.001f)
        assertEquals(60f, st.bedTarget!!, 0.001f)
        assertEquals(3, st.layer)
        assertEquals(10, st.totalLayers)
        assertNull(st.message)
    }

    @Test
    fun moonrakerKlippyShutdownIsErrorWithMessage() {
        val st = moonraker(statusServer("""{"state":"standby"}""", """{"state":"shutdown","state_message":"MCU shutdown"}""")).status()!!
        assertEquals(PrinterStatus.State.ERROR, st.state)
        assertEquals("MCU shutdown", st.message)
    }

    @Test
    fun moonrakerJwtLoginThenBearerAndRelogin() {
        var logins = 0
        var auth: String? = null
        val s = server(
            "/access/login" to { ex ->
                ex.requestBody.readBytes()
                logins++
                ex.reply(200, """{"result":{"token":"tok$logins"}}""")
            },
            "/server/info" to { ex ->
                auth = ex.requestHeaders.getFirst("Authorization")
                if (auth == "Bearer tok1") {
                    // First token is rejected as expired.
                    ex.reply(401, """{"error":{"message":"expired"}}""")
                } else ex.reply(200, """{"result":{"klippy_state":"ready"}}""")
            },
        )
        assertEquals("Moonraker · Klipper: ready", moonraker(s, "user:secret").test())
        assertEquals(2, logins)
        assertEquals("Bearer tok2", auth)
    }

    @Test
    fun redirectToOtherHostIsNotFollowedAndKeyNotLeaked() {
        var leaked: String? = "untouched"
        val other = server("/" to { ex -> leaked = ex.requestHeaders.getFirst("X-Api-Key"); ex.reply(200, "{}") })
        val first = server("/server/info" to { ex -> ex.reply(302, "", "Location" to "http://localhost:${other.address.port}/server/info") })
        try {
            Http(mapOf("X-Api-Key" to "secret")).get("${url(first)}/server/info")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.startsWith("HTTP 302"))
        }
        assertEquals("untouched", leaked)
    }

    @Test
    fun sameHostRedirectIsFollowed() {
        var key: String? = null
        val s = server(
            "/old" to { ex -> ex.reply(301, "", "Location" to "/new") },
            "/new" to { ex -> key = ex.requestHeaders.getFirst("X-Api-Key"); ex.reply(200, "ok") },
        )
        assertEquals("ok", Http(mapOf("X-Api-Key" to "k")).get("${url(s)}/old"))
        assertEquals("k", key)
    }

    @Test
    fun anonymousDownloadFollowsRedirectToOtherHost() {
        val other = server("/f" to { ex -> ex.reply(200, "data") })
        val first = server("/f" to { ex -> ex.reply(302, "", "Location" to "http://localhost:${other.address.port}/f") })
        assertEquals("data", Http().get("${url(first)}/f"))
    }

    @Test
    fun oversizedTextReplyIsAnError() {
        val s = server("/big" to { ex -> runCatching { ex.reply(200, "a".repeat(Http.MAX_TEXT + 1)) } })
        try {
            Http().get("${url(s)}/big")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.contains("too large"))
        }
    }

    @Test
    fun oversizedErrorBodyIsCutOffAndKeepsTheStatus() {
        val body = """{"pad":"${"a".repeat(1024 * 1024)}","error":{"message":"past the cap"}}"""
        val s = server("/big" to { ex -> runCatching { ex.reply(500, body) } })
        try {
            Http().get("${url(s)}/big")
            fail("expected IOException")
        } catch (e: IOException) {
            assertEquals("HTTP 500", e.message)
        }
    }

    /** Waits out the 10 s read timeout of getBytes. */
    @Test
    fun timeoutIsReportedAsUnreachable() {
        val done = CountDownLatch(1)
        val s = server("/slow" to { done.await(20, TimeUnit.SECONDS) })
        try {
            Http().getBytes("${url(s)}/slow")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.toString(), e is ConnectException)
            assertTrue(Http.nobodyThere(e))
        } finally {
            done.countDown()
        }
    }

    /** The texts Android gave when a connection broke during an upload. */
    @Test
    fun aBrokenConnectionIsNamedInPlainWords() {
        val reset = Http.brokenOff(java.net.SocketException("Connection reset"))
        assertEquals(Http.BROKE_OFF, reset?.message)
        assertTrue(reset is java.net.SocketException)
        assertEquals(Http.BROKE_OFF, Http.brokenOff(java.net.SocketException("sendto failed: EPIPE (Broken pipe)"))?.message)
        assertEquals(Http.BROKE_OFF, Http.brokenOff(IOException("unexpected end of stream on com.android.okhttp.Address@1"))?.message)
        assertNull(Http.brokenOff(ConnectException("Connection refused")))
        assertNull(Http.brokenOff(java.net.SocketException("Socket closed")))
        assertNull(Http.brokenOff(HttpStatusException(500, "HTTP 500", null)))
        assertNull(Http.brokenOff(UploadCancelledException()))
    }

    @Test
    fun onlyASilentAddressEndsTheSearchForMoonraker() {
        assertTrue(Http.nobodyThere(NoRouteToHostException("Host unreachable")))
        assertFalse(Http.nobodyThere(ConnectException("Connection refused")))
        assertFalse(Http.nobodyThere(HttpStatusException(404, "HTTP 404", null)))
    }

    /** Uses its own loopback address, so that the fixed port 7125 is free. */
    @Test
    fun moonrakerFoundOnItsOwnPortAfterThePrinterWasOff() {
        val host = PrintHost.create(PrinterConnection(HostType.MOONRAKER, "http://127.0.0.77"))
        try {
            host.status()
            fail("expected IOException")
        } catch (_: IOException) {
        }
        val s = HttpServer.create(InetSocketAddress("127.0.0.77", 7125), 0)
        s.createContext("/server/info") { ex -> ex.reply(200, """{"result":{"klippy_state":"ready"}}"""); ex.close() }
        s.createContext("/printer/objects/query") { ex -> ex.reply(200, """{"result":{"status":{"print_stats":{"state":"printing"}}}}"""); ex.close() }
        s.start()
        servers += s
        assertEquals(PrinterStatus.State.PRINTING, host.status()!!.state)
    }

    /** Port 80 that drops packets looks like a printer that is off, but 7125 answers. */
    @Test
    fun moonrakerFoundOnItsOwnPortWhenPort80IsSilent() {
        val asked = mutableListOf<String>()
        fun host() = MoonrakerHost(PrinterConnection(HostType.MOONRAKER, "http://127.0.0.78")) { http, url ->
            asked += url
            if (!url.endsWith(":7125")) throw ConnectException("silent").apply { initCause(java.net.SocketTimeoutException()) }
            http.getJson("$url/server/info")
        }
        try {
            host().status()
            fail("expected IOException")
        } catch (e: IOException) {
            assertEquals("silent", e.message)
        }
        assertEquals("nothing listens on 7125 either", listOf("http://127.0.0.78"), asked)
        val s = HttpServer.create(InetSocketAddress("127.0.0.78", 7125), 0)
        s.createContext("/server/info") { ex -> ex.reply(200, """{"result":{"klippy_state":"ready"}}"""); ex.close() }
        s.createContext("/printer/objects/query") { ex -> ex.reply(200, """{"result":{"status":{"print_stats":{"state":"printing"}}}}"""); ex.close() }
        s.start()
        servers += s
        assertEquals(PrinterStatus.State.PRINTING, host().status()!!.state)
    }

    /** The printer stops reading, so only closing the connection ends the upload. */
    @Test
    fun aStalledUploadCanBeCancelled() {
        val stalled = CountDownLatch(1)
        val over = CountDownLatch(1)
        val s = server(
            "/server/info" to { ex -> ex.reply(200, """{"result":{}}""") },
            "/server/files/upload" to { ex -> ex.requestBody.read(); stalled.countDown(); over.await(20, TimeUnit.SECONDS) },
        )
        val host = moonraker(s)
        val big = File.createTempFile("orca", ".gcode").apply { deleteOnExit(); java.io.RandomAccessFile(this, "rw").use { it.setLength(64L * 1024 * 1024) } }
        var error: Throwable? = null
        val t = kotlin.concurrent.thread { error = runCatching { host.upload(big, "a.gcode", true) {} }.exceptionOrNull() }
        assertTrue(stalled.await(10, TimeUnit.SECONDS))
        Thread.sleep(300)
        host.cancelUpload()
        t.join(10_000)
        assertFalse("the upload still hangs", t.isAlive)
        assertTrue("$error", error is UploadCancelledException)
        over.countDown()
    }

    /** The last byte is out, but the cancel still closes the connection before the answer: with a start the print may run. */
    @Test
    fun aCancelInTheLastMomentIsNoFailure() {
        val big = File.createTempFile("orca", ".gcode").apply { deleteOnExit(); writeBytes(ByteArray(256 * 1024)) }
        val s = server("/" to { ex -> ex.requestBody.readBytes(); Thread.sleep(200); runCatching { ex.reply(201) } })
        fun error(start: Boolean): Throwable? {
            val host = prusa(s)
            return runCatching { host.upload(big, "a.gcode", start) { if (it == 1f) host.cancelUpload() } }.exceptionOrNull()
        }
        assertTrue("${error(false)}", error(false) is UploadCancelledException)
        assertTrue("${error(true)}", error(true) is NotConfirmedException)
    }

    /** The printer has the whole job: its answer counts, not the cancel. */
    @Test
    fun aCancelAfterTheWholeUploadComesTooLate() {
        lateinit var host: PrintHost
        val s = server(
            "/server/info" to { ex -> ex.reply(200, """{"result":{}}""") },
            "/server/files/upload" to { ex -> ex.requestBody.readBytes(); Thread.sleep(200); host.cancelUpload(); ex.reply(201, """{"print_started":true}""") },
        )
        host = moonraker(s)
        host.upload(tempGcode(), "a.gcode", true) {}
    }

    /** A server with Moonraker's API that does not know "print" says nothing about it; the desktop then starts the file itself (Moonraker.cpp, upload). */
    @Test
    fun moonrakerThatIgnoresPrintGetsAStart() {
        val started = mutableListOf<String?>()
        val s = server(
            "/server/files/upload" to { ex -> ex.requestBody.readBytes(); ex.reply(201, """{"item":{"path":"dir/x.gcode","root":"gcodes"},"action":"create_file"}""") },
            "/printer/print/start" to { ex -> started += ex.requestURI.query; ex.reply(200, """{"result":"ok"}""") },
        )
        moonraker(s).upload(tempGcode(), "dir/x.gcode", false) {}
        assertEquals(emptyList<String>(), started)
        moonraker(s).upload(tempGcode(), "dir/x.gcode", true) {}
        assertEquals(listOf("filename=dir/x.gcode"), started)
    }

    /** The printer got the whole file with the order to print it, and the connection broke before its answer. */
    @Test
    fun aLostAnswerToAPrintIsNotAFailedOne() {
        val got = mutableListOf<String>()
        fun lost(ex: HttpExchange) { ex.requestBody.readBytes(); got += ex.requestURI.path }
        for ((type, path) in listOf(HostType.MOONRAKER to "/server/files/upload", HostType.OCTOPRINT to "/api/files/local", HostType.PRUSALINK to "/api/v1/files", HostType.REPETIER to "/printer/")) {
            val s = server(
                "/server/info" to { ex -> ex.reply(200, """{"result":{}}""") },
                "/printer/list" to { ex -> ex.reply(200, """{"data":[{"slug":"a"}]}""") },
                path to ::lost,
            )
            fun error(start: Boolean) = runCatching { PrintHost.create(PrinterConnection(type, url(s))).upload(tempGcode(), "a.gcode", start) {} }.exceptionOrNull()
            assertTrue("$type ${error(true)}", error(true) is NotConfirmedException)
            // Only a file: sending it again does no harm.
            assertTrue("$type ${error(false)}", error(false) is IOException && error(false) !is NotConfirmedException)
        }
        assertTrue("$got", got.size >= 8)
    }

    /** A router or another server at the address, which answers any request with its page and HTTP 200. */
    @Test
    fun aWebPageDoesNotTakeAnUpload() {
        for (type in listOf(HostType.MOONRAKER, HostType.OCTOPRINT, HostType.PRUSALINK, HostType.MKS, HostType.ESP3D)) {
            val s = server("/" to { ex -> ex.requestBody.readBytes(); ex.reply(200, "<!DOCTYPE html><html></html>") })
            val e = runCatching { PrintHost.create(PrinterConnection(type, url(s))).upload(tempGcode(), "a.gcode", false) {} }.exceptionOrNull()
            assertTrue("$type $e", e is IOException && e.message!!.contains("did not take the file"))
        }
    }

    /** Klipper answers {} for an object the printer does not have (webhooks.py, _handle_query). */
    @Test
    fun moonrakerWithoutAHeatedBedHasNoBedTemperature() {
        val s = server("/printer/objects/query" to { ex -> ex.reply(200, """{"result":{"status":{"print_stats":{"state":"standby"},"extruder":{"temperature":21.5,"target":0},"heater_bed":{}}}}""") })
        val st = moonraker(s).status()!!
        assertEquals(21.5f, st.nozzleTemp)
        assertNull(st.bedTemp)
    }

    @Test
    fun aLineBreakInANameStartsNoHeader() {
        var body = ""
        val s = server("/server/files/upload" to { ex -> body = ex.requestBody.readBytes().toString(Charsets.UTF_8); ex.reply(201, """{"print_started":false}""") })
        moonraker(s).upload(tempGcode(), "a\r\nX-Other: \"b\".gcode", false) {}
        assertTrue(body, body.contains("filename=\"a__X-Other: b.gcode\"\r\n"))
    }

    // --- OctoPrint --------------------------------------------------------------------------------

    private fun octoprint(s: HttpServer) = PrintHost.create(PrinterConnection(HostType.OCTOPRINT, url(s)))

    @Test
    fun octoprintPrintNotStartedIsAnError() {
        var started = false
        val s = server("/api/files/local" to { ex ->
            ex.requestBody.readBytes()
            ex.reply(201, """{"done":true,"effectiveSelect":$started,"effectivePrint":$started}""")
        })
        try {
            octoprint(s).upload(tempGcode(), "a.gcode", true) {}
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.contains("did not start"))
        }
        octoprint(s).upload(tempGcode(), "a.gcode", false) {}
        started = true
        octoprint(s).upload(tempGcode(), "a.gcode", true) {}
    }

    @Test
    fun octoprintWithoutAJobHasNoFileName() {
        val s = server("/api/job" to { ex ->
            ex.reply(200, """{"job":{"file":{"name":null}},"progress":{"completion":null,"printTimeLeft":null},"state":"Operational"}""")
        })
        val st = octoprint(s).status()!!
        assertEquals(PrinterStatus.State.IDLE, st.state)
        assertNull(st.file)
        assertNull(st.progress)
    }

    @Test
    fun octoprintStartingAndCancellingAreActive() {
        var text = ""
        val s = server("/api/job" to { ex -> ex.reply(200, """{"state":"$text"}""") })
        fun state(t: String): PrinterStatus.State { text = t; return octoprint(s).status()!!.state }
        for (t in listOf("Printing", "Printing from SD", "Starting", "Resuming", "Finishing", "Cancelling")) assertEquals(t, PrinterStatus.State.PRINTING, state(t))
        for (t in listOf("Pausing", "Paused")) assertEquals(t, PrinterStatus.State.PAUSED, state(t))
        assertEquals(PrinterStatus.State.IDLE, state("Operational"))
        assertEquals(PrinterStatus.State.OFFLINE, state("Offline after error"))
    }

    // --- ESP3D, MKS -------------------------------------------------------------------------------

    @Test
    fun mksUploadErrorIsAnError() {
        var err = 1
        val s = server("/upload" to { ex -> ex.requestBody.readBytes(); ex.reply(200, """{"err":$err}""") })
        val mks = PrintHost.create(PrinterConnection(HostType.MKS, url(s)))
        try {
            mks.upload(tempGcode(), "a.gcode", false) {}
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.contains("rejected"))
        }
        err = 0
        mks.upload(tempGcode(), "a.gcode", false) {}
    }

    @Test
    fun esp3dWaitsBeforeStartingThePrint() {
        var uploaded = 0L
        var started = 0L
        val sent = mutableListOf<String>()
        val s = server(
            "/upload" to { ex -> ex.requestBody.readBytes(); uploaded = System.nanoTime(); ex.reply(200, "ok") },
            "/command" to { ex -> if (sent.isEmpty()) started = System.nanoTime(); sent += ex.requestURI.query; ex.reply(200, "ok") },
        )
        PrintHost.create(PrinterConnection(HostType.ESP3D, url(s))).upload(tempGcode(), "a.gco", true) {}
        assertEquals(listOf("plain=M23 /a.gco", "plain=M24"), sent)
        assertTrue("no wait after the upload", started - uploaded >= 1_400_000_000L)
    }

    /** ESP3D 2.1 on a printer's serial line: only /upload_serial takes files, and any unknown path gets a web page with HTTP 200 (syncwebserver.cpp, handle_not_found). */
    private fun esp3d(sent: MutableList<String>, result: String = "Ok", serial: Boolean = true) = server(
        "/" to { ex -> ex.requestBody.readBytes(); ex.reply(200, "<html><title>Page not found!</title></html>") },
        "/command" to { ex -> sent += ex.requestURI.query; ex.reply(200, "ok") },
        *(if (!serial) emptyArray() else arrayOf<Pair<String, (HttpExchange) -> Unit>>("/upload_serial" to { ex ->
            val name = Regex("filename=\"(.*)\"").find(ex.requestBody.readBytes().toString(Charsets.UTF_8))?.groupValues?.get(1)
            if (name != null) sent += name
            ex.reply(200, """{"status":"${if (name != null) result else "Ok"}"}""")
        })),
    )

    private fun esp3dUpload(s: HttpServer, name: String) =
        PrintHost.create(PrinterConnection(HostType.ESP3D, url(s))).upload(tempGcode(), name, true) {}

    @Test
    fun esp3dSendsOverTheSerialLineUnderAShortName() {
        val sent = mutableListOf<String>()
        esp3dUpload(esp3d(sent), "Würfel mit Loch.gcode")
        assertEquals(listOf("W_rfel_m.gco", "plain=M23 W_rfel_m.gco", "plain=M24"), sent)
    }

    @Test
    fun esp3dUploadThatFailedIsNotStarted() {
        for (s in listOf<(MutableList<String>) -> HttpServer>({ esp3d(it, result = "Upload failed") }, { esp3d(it, serial = false) })) {
            val sent = mutableListOf<String>()
            try {
                esp3dUpload(s(sent), "a.gcode")
                fail("expected IOException")
            } catch (e: IOException) {
                assertTrue(e.message!!, e.message!!.contains("did not take the file"))
            }
            assertTrue("$sent", sent.none { "M2" in it })
        }
    }

    @Test
    fun esp3dFileListWithFailInANameIsNoFailure() {
        val sent = mutableListOf<String>()
        esp3dUpload(server(
            "/upload" to { ex -> ex.requestBody.readBytes(); ex.reply(200, """{"files":[{"name":"failsafe.gcode"}],"status":"ok"}""") },
            "/upload_serial" to { ex -> ex.requestBody.readBytes(); ex.reply(404) },
            "/command" to { ex -> sent += ex.requestURI.query; ex.reply(200, "ok") },
        ), "a.gcode")
        assertEquals(listOf("plain=M23 /a.gcode", "plain=M24"), sent)
    }

    /** ESP3D 3 on an MKS board, which has /upload and answers 404 to a path it does not have (http_server.cpp). */
    @Test
    fun esp3dNameWithALineBreakIsNoCommand() {
        val sent = mutableListOf<String>()
        esp3dUpload(server(
            "/upload" to { ex -> ex.requestBody.readBytes(); ex.reply(200, """{"status":"ok"}""") },
            "/upload_serial" to { ex -> ex.requestBody.readBytes(); ex.reply(404) },
            "/command" to { ex -> sent += ex.requestURI.query; ex.reply(200, "ok") },
        ), "a\nM112.gcode")
        assertEquals(listOf("plain=M23 /a_M112.gcode", "plain=M24"), sent)
    }

    /** The console of the MKS firmware (MksWifi.ino, loop) at [address]: it takes one client, and turns a second one away that waits at the same time. */
    private fun mksConsole(address: String, got: MutableList<String>, answers: Boolean = true) {
        val console = ServerSocket(8080, 5, InetAddress.getByName(address)).apply { soTimeout = 20 }
        open += console
        fun waiting() = try { console.accept() } catch (_: SocketTimeoutException) { null }
        thread(isDaemon = true) {
            var client: Socket? = null
            runCatching {
                while (true) {
                    Thread.sleep(200) // What else its loop does.
                    waiting()?.let { client?.close(); client = it; waiting()?.close() }
                    val c = client ?: continue
                    val n = c.getInputStream().available()
                    if (n == 0) continue
                    got += String(c.getInputStream().readNBytes(n)).trimEnd('\n').split('\n')
                    if (answers) c.getOutputStream().write("ok\r\n".toByteArray())
                }
            }
        }
    }

    private fun mksStart(address: String, name: String): List<String> {
        val got = CopyOnWriteArrayList<String>()
        mksConsole(address, got)
        val s = HttpServer.create(InetSocketAddress(address, 0), 0)
        s.createContext("/upload") { ex -> ex.requestBody.readBytes(); got += ex.requestURI.query; ex.reply(200, """{"err":0}"""); ex.close() }
        s.start()
        servers += s
        PrintHost.create(PrinterConnection(HostType.MKS, "$address:${s.address.port}")).upload(tempGcode(), name, true) {}
        Thread.sleep(600)
        return got
    }

    /** Uses a loopback address of its own, so that the fixed port 8080 is free. */
    @Test
    fun mksGetsTheFileAndTheStartOnOneConnection() {
        assertEquals(listOf("X-Filename=a.gcode", "M23 a.gcode", "M24"), mksStart("127.0.0.79", "a.gcode"))
    }

    /** Not every version may answer, so a command goes out without an answer to the one before too. */
    @Test
    fun mksWithoutAnAnswerStillGetsTheCommand() {
        val got = CopyOnWriteArrayList<String>()
        mksConsole("127.0.0.81", got, answers = false)
        assertTrue(MksHost(PrinterConnection(HostType.MKS, "127.0.0.81"), replyMs = 500).control(PrintHost.JobAction.PAUSE))
        assertEquals(listOf("M25"), got)
    }

    @Test
    fun mksNameWithALineBreakIsNoCommand() {
        assertEquals(listOf("X-Filename=a_M112.gcode", "M23 a_M112.gcode", "M24"), mksStart("127.0.0.80", "a\nM112.gcode"))
    }

    // --- Duet -------------------------------------------------------------------------------------

    /** A RepRapFirmware that takes two status polls to pause (never with [stuck]) and, like the real one, refuses M0 before that. */
    private fun duet(sent: MutableList<String>, state: Array<String>, stuck: Boolean = false, pausePolls: Int = 2, deaf: Boolean = false): HttpServer {
        var polls = 0
        var resuming = 0
        return server(
            "/rr_connect" to { ex -> ex.reply(200, """{"err":0}""") },
            "/rr_status" to { ex ->
                if (state[0] == "D" && !stuck && ++polls >= pausePolls) state[0] = "S"
                if (state[0] == "R" && ++resuming >= 2) state[0] = "P"
                ex.reply(200, """{"status":"${state[0]}"}""")
            },
            "/rr_gcode" to { ex ->
                val code = ex.requestURI.query.substringAfter("gcode=")
                sent += code
                if (code == "M25" && state[0] != "R" && !deaf) state[0] = "D"
                if (code == "M0" && state[0] == "S") state[0] = "I"
                ex.reply(200, """{"buff":200}""")
            },
        )
    }

    @Test
    fun duetCancelPausesARunningPrintFirst() {
        val sent = mutableListOf<String>()
        val state = arrayOf("P")
        val s = duet(sent, state)
        DuetHost(PrinterConnection(HostType.DUET, url(s))).control(PrintHost.JobAction.CANCEL)
        assertEquals(listOf("M25", "M0"), sent)
        assertEquals("I", state[0])
        sent.clear()
        state[0] = "S"
        DuetHost(PrinterConnection(HostType.DUET, url(s))).control(PrintHost.JobAction.CANCEL)
        assertEquals(listOf("M0"), sent)
    }

    @Test
    fun duetCancelDuringAResumePausesOnceItPrints() {
        val sent = mutableListOf<String>()
        val state = arrayOf("R")
        DuetHost(PrinterConnection(HostType.DUET, url(duet(sent, state)))).control(PrintHost.JobAction.CANCEL)
        assertEquals(listOf("M25", "M0"), sent)
        assertEquals("I", state[0])
    }

    @Test
    fun duetSimulationIsActive() {
        fun state(s: String) = DuetHost(PrinterConnection(HostType.DUET, url(duet(mutableListOf(), arrayOf(s))))).status()!!.state
        for (s in listOf("P", "R", "M")) assertEquals(s, PrinterStatus.State.PRINTING, state(s))
        assertEquals(PrinterStatus.State.PAUSED, state("S"))
        assertEquals(PrinterStatus.State.IDLE, state("I"))
    }

    @Test
    fun duetCancelThatCannotPauseIsAnError() {
        // A pause that never ends, and a print that goes on.
        for (deaf in listOf(false, true)) {
            val sent = mutableListOf<String>()
            val s = duet(sent, arrayOf("P"), stuck = true, deaf = deaf)
            val start = System.nanoTime()
            try {
                DuetHost(PrinterConnection(HostType.DUET, url(s)), pauseTimeoutMs = 600, pausingTimeoutMs = if (deaf) 60_000 else 1_200).control(PrintHost.JobAction.CANCEL)
                fail("expected IOException")
            } catch (e: IOException) {
                assertTrue(e.message!!, e.message!!.contains("not cancelled"))
            }
            assertEquals(listOf("M25"), sent)
            assertTrue(System.nanoTime() - start < 10_000_000_000L)
        }
    }

    @Test
    fun duetCancelWaitsForASlowPause() {
        val sent = mutableListOf<String>()
        val state = arrayOf("P")
        DuetHost(PrinterConnection(HostType.DUET, url(duet(sent, state, pausePolls = 4))), pauseTimeoutMs = 600).control(PrintHost.JobAction.CANCEL)
        assertEquals(listOf("M25", "M0"), sent)
        assertEquals("I", state[0])
    }

    /** What the Duet in [state] gets for an upload with a start: the time it was told, then the G-code. */
    private fun duetStart(name: String, state: String = "I", sent: MutableList<String> = mutableListOf()): List<String> {
        val s = server(
            "/rr_connect" to { ex -> sent += ex.requestURI.query.substringAfter("time="); ex.reply(200, """{"err":0}""") },
            "/rr_upload" to { ex -> ex.requestBody.readBytes(); ex.reply(200, """{"err":0}""") },
            "/rr_status" to { ex -> ex.reply(200, """{"status":"$state"}""") },
            "/rr_gcode" to { ex -> sent += ex.requestURI.query.substringAfter("gcode="); ex.reply(200, """{"buff":200}""") },
        )
        DuetHost(PrinterConnection(HostType.DUET, url(s))).upload(tempGcode(), name, true) {}
        return sent
    }

    /** RepRapFirmware reads 'x in a quoted name as a lower-case x and '' as one quote (StringParser.cpp, InternalGetQuotedString). */
    @Test
    fun duetStartDoublesTheQuoteInAName() {
        assertEquals("M32 \"0:/gcodes/Tom''s part.gcode\"", duetStart("Tom's part.gcode").last())
    }

    /** It refuses M32 while a job runs or is paused (GCodes2.cpp, case 32), and the answer to rr_gcode does not say so. */
    @Test
    fun duetWithAJobDoesNotStartAnother() {
        for (state in listOf("P", "S", "D", "R", "M", "H")) {
            val sent = mutableListOf<String>()
            try {
                duetStart("a.gcode", state, sent)
                fail("expected IOException in state $state")
            } catch (e: IOException) {
                assertTrue(e.message!!, e.message!!.contains("did not start"))
            }
            assertTrue("$sent", sent.none { "M32" in it })
        }
    }

    /** The only form its clock takes (HttpResponder.cpp, rr_connect). */
    @Test
    fun duetIsToldTheTime() {
        val time = duetStart("a.gcode").first()
        assertTrue(time, Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d""").matches(time))
    }

    @Test
    fun duetWithoutHeatersHasNoTemperatures() {
        val s = server(
            "/rr_connect" to { ex -> ex.reply(200, """{"err":0}""") },
            "/rr_status" to { ex -> ex.reply(200, """{"status":"I","temps":{"bed":{},"current":[]}}""") },
        )
        val st = DuetHost(PrinterConnection(HostType.DUET, url(s))).status()!!
        assertNull(st.nozzleTemp)
        assertNull(st.bedTemp)
    }

    // --- PrusaLink --------------------------------------------------------------------------------

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private val challenge = "Digest realm=\"Printer API\", nonce=\"abc123nonce\", qop=\"auth\", opaque=\"op\", algorithm=MD5"

    /** Digest-protected fake: verifies the response hash the way a server would. */
    private fun digestServer(user: String, pass: String, onOk: (HttpExchange) -> Unit): HttpServer =
        server("/" to { ex ->
            val h = ex.requestHeaders.getFirst("Authorization")
            val p = h?.takeIf { it.startsWith("Digest ") }?.substring(7)
                ?.let { Regex("""(\w+)=(?:"([^"]*)"|([^,\s]*))""").findAll(it).associate { m -> m.groupValues[1] to m.groupValues[2].ifEmpty { m.groupValues[3] } } }
            val ok = p != null && p["username"] == user && run {
                val ha1 = md5("$user:${p["realm"]}:$pass")
                val ha2 = md5("${ex.requestMethod}:${p["uri"]}")
                p["uri"] == ex.requestURI.toString() && p["response"] == md5("$ha1:${p["nonce"]}:${p["nc"]}:${p["cnonce"]}:${p["qop"]}:$ha2")
            }
            if (ok) onOk(ex) else ex.reply(401, "", "WWW-Authenticate" to challenge)
        })

    @Test
    fun prusaLinkAnswersDigestChallenge() {
        var apiKeyHeader: String? = "untouched"
        val s = digestServer("maker", "pw") { ex ->
            apiKeyHeader = ex.requestHeaders.getFirst("X-Api-Key")
            ex.reply(200, """{"server":"1.2.3"}""")
        }
        val host = PrintHost.create(PrinterConnection(HostType.PRUSALINK, url(s), "maker:pw"))
        assertEquals("PrusaLink 1.2.3", host.test())
        assertNull(apiKeyHeader)
    }

    @Test
    fun prusaLinkDigestWrongPasswordFails() {
        val s = digestServer("maker", "pw") { ex -> ex.reply(200, "{}") }
        try {
            PrintHost.create(PrinterConnection(HostType.PRUSALINK, url(s), "maker:wrong")).test()
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.startsWith("HTTP 401"))
        }
    }

    @Test
    fun prusaLinkDigestUploadSendsHeaders() {
        var headers = ""
        var path = ""
        val s = digestServer("maker", "pw") { ex ->
            ex.requestBody.readBytes()
            headers = "${ex.requestHeaders.getFirst("Print-After-Upload")}|${ex.requestHeaders.getFirst("Overwrite")}"
            path = ex.requestURI.path
            ex.reply(201)
        }
        PrintHost.create(PrinterConnection(HostType.PRUSALINK, url(s), "maker:pw")).upload(tempGcode(), "a b.gcode", true) {}
        assertEquals("?1|?1", headers)
        assertEquals("/api/v1/files/usb/a b.gcode", path)
    }

    /** Waits out the 15 s read timeout of the request for the challenge; the real request would then wait as long again. */
    @Test
    fun prusaLinkThatDoesNotAnswerIsAskedOnce() {
        val asked = CopyOnWriteArrayList<String>()
        val done = CountDownLatch(1)
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.executor = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        s.createContext("/") { ex -> asked += ex.requestURI.path; ex.reply(200, "[]"); ex.close() }
        s.createContext("/api/version") { ex -> asked += ex.requestURI.path; done.await(30, TimeUnit.SECONDS); ex.close() }
        s.start()
        servers += s
        try {
            prusa(s, "maker:pw").cameraSnapshot()
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.toString(), e is ConnectException)
            assertEquals(listOf("/api/version"), asked)
        } finally {
            done.countDown()
        }
    }

    @Test
    fun prusaLinkPlainKeyStillUsesXApiKey() {
        var key: String? = null
        var auth: String? = "untouched"
        val s = server("/api/version" to { ex ->
            key = ex.requestHeaders.getFirst("X-Api-Key")
            auth = ex.requestHeaders.getFirst("Authorization")
            ex.reply(200, """{"server":"1.0"}""")
        })
        assertEquals("PrusaLink 1.0", PrintHost.create(PrinterConnection(HostType.PRUSALINK, url(s), "plainkey")).test())
        assertEquals("plainkey", key)
        assertNull(auth)
    }

    private fun prusa(s: HttpServer, key: String = "") = PrintHost.create(PrinterConnection(HostType.PRUSALINK, url(s), key))

    @Test
    fun prusaLinkStoppedPrintAndMissingEstimates() {
        var reply = """{"printer":{"state":"STOPPED"}}"""
        val s = server("/api/v1/status" to { ex -> ex.reply(200, reply) })
        assertEquals(PrinterStatus.State.STOPPED, prusa(s).status()!!.state)
        reply = """{"printer":{"state":"PRINTING"},"job":{"id":3}}"""
        val st = prusa(s).status()!!
        assertNull(st.progress)
        assertNull(st.remainingSeconds)
        reply = """{"printer":{"state":"PRINTING"},"job":{"id":3,"progress":50,"time_remaining":60}}"""
        assertEquals(60L, prusa(s).status()!!.remainingSeconds)
    }

    @Test
    fun prusaLinkAttentionDuringAPrintKeepsItActive() {
        var reply = """{"printer":{"state":"ATTENTION"},"job":{"id":3,"progress":50}}"""
        val s = server("/api/v1/status" to { ex -> ex.reply(200, reply) })
        assertEquals(PrinterStatus.State.PAUSED, prusa(s).status()!!.state)
        assertTrue(prusa(s).status()!!.isActive)
        reply = """{"printer":{"state":"ATTENTION"}}"""
        assertEquals(PrinterStatus.State.ERROR, prusa(s).status()!!.state)
    }

    /** The path an upload went to, for a printer that lists [storages] (null: it has no storage call). */
    private fun prusaUploadPath(storages: String?): String {
        var path = ""
        val s = server(
            "/api/v1/storage" to { ex -> if (storages == null) ex.reply(404) else ex.reply(200, """{"storage_list":[$storages]}""") },
            "/api/v1/files" to { ex -> ex.requestBody.readBytes(); path = ex.requestURI.path; ex.reply(201) },
        )
        prusa(s).upload(tempGcode(), "a.gcode", false) {}
        return path
    }

    @Test
    fun prusaLinkUploadsToAUsableStorage() {
        val local = """{"path":"/local","name":"local","read_only":false,"available":true,"free_space":1000}"""
        assertEquals("/api/v1/files/usb/a.gcode", prusaUploadPath(null))
        assertEquals("/api/v1/files/usb/a.gcode", prusaUploadPath("""$local,{"path":"/usb/","available":true}"""))
        assertEquals("/api/v1/files/local/a.gcode", prusaUploadPath(local))
        assertEquals("/api/v1/files/local/a.gcode", prusaUploadPath("""{"path":"/usb","available":false},$local"""))
        assertEquals("/api/v1/files/local/a.gcode", prusaUploadPath("""{"path":"/sdcard","ro":true},$local"""))
        try {
            prusaUploadPath("""{"path":"/usb","available":false}""")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!, e.message!!.contains("no storage"))
        }
    }

    private fun webcams(snapshot: String) = """{"result":{"webcams":[{"name":"off","snapshot_url":""},{"name":"example","snapshot_url":"$snapshot"}]}}"""

    @Test
    fun moonrakerSnapshotResolvesARelativeUrlAndSendsTheKey() {
        var key: String? = null
        var query: String? = null
        val s = server(
            "/server/webcams/list" to { ex -> ex.reply(200, webcams("/webcam/?action=snapshot")) },
            "/webcam/" to { ex ->
                key = ex.requestHeaders.getFirst("X-Api-Key")
                query = ex.requestURI.query
                ex.reply(200, "JPEG")
            },
        )
        assertEquals("JPEG", moonraker(s, "abc123").cameraSnapshot()?.toString(Charsets.ISO_8859_1))
        assertEquals("abc123", key)
        assertEquals("action=snapshot", query)
    }

    @Test
    fun moonrakerSnapshotKeepsTheKeyFromOtherHosts() {
        var key: String? = "unset"
        val other = server("/snap" to { ex ->
            key = ex.requestHeaders.getFirst("X-Api-Key")
            ex.reply(200, "JPEG")
        })
        // "localhost" is another host name than the printer's 127.0.0.1.
        val s = server("/server/webcams/list" to { ex -> ex.reply(200, webcams("http://localhost:${other.address.port}/snap")) })
        assertEquals(4, moonraker(s, "abc123").cameraSnapshot()?.size)
        assertNull(key)
    }

    @Test
    fun moonrakerWithoutACameraReturnsNull() {
        assertNull(moonraker(server("/server/webcams/list" to { ex -> ex.reply(200, """{"result":{"webcams":[]}}""") })).cameraSnapshot())
        assertNull(moonraker(server("/server/webcams/list" to { ex -> ex.reply(404) })).cameraSnapshot())
    }

    @Test(expected = IOException::class)
    fun moonrakerMissingSnapshotIsAnError() {
        moonraker(server(
            "/server/webcams/list" to { ex -> ex.reply(200, webcams("/gone")) },
            "/gone" to { ex -> ex.reply(404) },
        )).cameraSnapshot()
    }

    private fun prusaCamera(list: String) = server(
        "/api/v1/cameras" to { ex ->
            if (ex.requestURI.path.endsWith("/cam1/snap")) ex.reply(200, "PNG")
            else ex.reply(200, list)
        },
    )

    @Test
    fun prusaLinkSnapshotAsksForTheListedCamera() {
        val s = prusaCamera("""{"camera_list":[{"camera_id":"cam1","connected":true}]}""")
        assertEquals("PNG", prusa(s).cameraSnapshot()?.toString(Charsets.ISO_8859_1))
    }

    @Test
    fun prusaLinkSnapshotAcceptsABareCameraArray() {
        val s = prusaCamera("""[{"camera_id":"cam1","connected":true}]""")
        assertEquals("PNG", prusa(s).cameraSnapshot()?.toString(Charsets.ISO_8859_1))
    }

    @Test
    fun prusaLinkWithoutACameraReturnsNull() {
        assertNull(prusa(prusaCamera("[]")).cameraSnapshot())
        assertNull(prusa(prusaCamera("""{"camera_list":[]}""")).cameraSnapshot())
        assertNull(prusa(server("/api/v1/cameras" to { ex -> ex.reply(404) })).cameraSnapshot())
    }

    @Test(expected = IOException::class)
    fun prusaLinkReplyWithoutACameraListIsAnError() {
        prusa(prusaCamera("""{"message":"no"}""")).cameraSnapshot()
    }

    @Test(expected = IOException::class)
    fun moonrakerFtpSnapshotUrlIsAnError() {
        moonraker(server("/server/webcams/list" to { ex -> ex.reply(200, webcams("ftp://127.0.0.1/snap")) })).cameraSnapshot()
    }

    @Test(expected = IOException::class)
    fun moonrakerFileSnapshotUrlIsAnError() {
        moonraker(server("/server/webcams/list" to { ex -> ex.reply(200, webcams("file:///snap")) })).cameraSnapshot()
    }

    @Test(expected = IOException::class)
    fun moonrakerNonJsonLoginReplyIsAnError() {
        moonraker(server(
            "/server/info" to { ex -> ex.reply(200, """{"result":{}}""") },
            "/access/login" to { ex ->
                ex.requestBody.readBytes()
                ex.reply(200, "<html>proxy</html>")
            },
        ), "user:password").cameraSnapshot()
    }

    /** What the app shows and logs of an error: its text and those of its causes. */
    private fun texts(e: Throwable) = generateSequence(e) { it.cause }.joinToString("\n") { it.toString() }

    /** Duet and Repetier take the password or key in the address, and Android's client puts an address it can't read into the error. */
    @Test
    fun anInvalidHostNameShowsNoLogin() {
        for (host in listOf("http://my printer", "http://user:secret@a..b", "http://[::1", "my printer")) for (type in listOf(HostType.DUET, HostType.REPETIER, HostType.MOONRAKER)) {
            val e = runCatching { PrintHost.create(PrinterConnection(type, host, "secret")).test() }.exceptionOrNull()!!
            assertFalse("$type $host: ${texts(e)}", "secret" in texts(e))
        }
        // As Android 15 writes it.
        val android = Http.badAddress(java.net.UnknownHostException("Invalid host: http://my printer/rr_connect?password=secret&time=1"))!!
        assertTrue(android is java.net.UnknownHostException)
        assertEquals("java.net.UnknownHostException: The printer's address is not a valid host name or IP address", texts(android))
        assertNull(Http.badAddress(java.net.UnknownHostException("printer.local")))
        assertNull(Http.badAddress(HttpStatusException(400, "HTTP 400: see http://help?page=1")))
    }

    /** A Duet address that is another server, which answers with its page. */
    @Test
    fun aWebPageInsteadOfTheApiShowsNoLogin() {
        val s = server("/" to { ex -> ex.reply(200, "<html>router</html>") })
        for (type in listOf(HostType.DUET, HostType.REPETIER)) {
            val e = runCatching { PrintHost.create(PrinterConnection(type, url(s), "secret")).test() }.exceptionOrNull()!!
            assertTrue(texts(e), "No printer API at ${url(s)}" in texts(e))
            assertFalse(texts(e), "secret" in texts(e))
        }
        assertEquals("http://host:80/rr_connect", Http.shown("http://user:pass@host:80/rr_connect?password=secret"))
    }

    /**
     * A server that answers each upload from its head alone with [answer] and closes, most of the file unread; other requests get "{}".
     * [heads]: what it was sent up to the blank line, [bodies]: how many bytes of a second upload's body came.
     */
    private fun refusing(answer: String, heads: MutableList<String>, bodies: java.util.Queue<Int> = java.util.concurrent.LinkedBlockingQueue()): String {
        val s = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).also { open += it }
        thread(isDaemon = true) {
            while (true) {
                val k = runCatching { s.accept() }.getOrNull() ?: break
                runCatching {
                    k.use {
                        val input = k.getInputStream()
                        val head = StringBuilder()
                        while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { b -> if (b < 0) error("closed") }.toChar())
                        val upload = head.startsWith("PUT") || head.startsWith("POST")
                        if (upload) heads += head.toString()
                        k.getOutputStream().write((if (upload) answer else "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}").toByteArray())
                        k.getOutputStream().flush()
                        if (upload && heads.size > 1) { k.soTimeout = 300; bodies += runCatching { input.read() }.getOrDefault(-1) }
                    }
                }
            }
        }
        return "http://127.0.0.1:${s.localPort}"
    }

    /** Larger than what the system buffers of a connection nobody reads. */
    private fun bigGcode(): File = File.createTempFile("orca", ".gcode").apply { java.io.RandomAccessFile(this, "rw").use { it.setLength(64L shl 20) }; deleteOnExit() }

    private fun answer(status: String, body: String, type: String = "application/json") =
        "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"

    private fun failedUpload(type: HostType, url: String, key: String = "", start: Boolean = true, file: File = bigGcode()) =
        runCatching { PrintHost.create(PrinterConnection(type, url, key)).upload(file, "part 1.gcode", start) {} }.exceptionOrNull()!!

    @Test
    fun anUploadRefusedEarlyTellsWhy() {
        val heads = CopyOnWriteArrayList<String>()
        val bodies = java.util.concurrent.LinkedBlockingQueue<Int>()
        val e = failedUpload(HostType.PRUSALINK, refusing(answer("507 Insufficient Storage", """{"title":"No space","message":"Not enough space on the USB drive"}"""), heads, bodies), "key")
        assertEquals("HTTP 507 – the printer's storage is full: Not enough space on the USB drive", e.message)
        assertEquals(2, heads.size)
        assertTrue(heads[0], heads[0].contains("Print-After-Upload: ?1", ignoreCase = true))
        // The question why can't start a print, holds none of the file, and logs in like the upload.
        assertFalse(heads[1], heads[1].contains("Print-After-Upload", ignoreCase = true))
        assertTrue(heads[1], heads[1].startsWith("PUT /api/v1/files/usb/part%201.gcode HTTP/1.1\r\n") && "X-Api-Key: key\r\n" in heads[1] && "Content-Length: ${64L shl 20}\r\n" in heads[1])
        assertEquals(-1, bodies.poll(5, java.util.concurrent.TimeUnit.SECONDS)) // the server reads on after its answer
        assertEquals("HTTP 413 – the file is too large for the printer's server", failedUpload(HostType.MOONRAKER, refusing(answer("413 Request Entity Too Large", "<html>nginx</html>", "text/html"), CopyOnWriteArrayList())).message)
        assertEquals("HTTP 409 – the printer is busy: Another transfer is running", failedUpload(HostType.OCTOPRINT, refusing(answer("409 Conflict", "Another transfer is running", "text/plain"), CopyOnWriteArrayList())).message)
        val chunked = "HTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 507 X\r\nTransfer-Encoding: chunked\r\n\r\n12\r\n{\"message\":\"Drive \r\n6\r\nfull\"}\r\n0\r\n\r\n"
        assertEquals("HTTP 507 – the printer's storage is full: Drive full", failedUpload(HostType.PRUSALINK, refusing(chunked, CopyOnWriteArrayList())).message)
    }

    @Test
    fun anUploadBrokenOffWithoutAReasonSaysSo() {
        // Nothing to read, no HTTP, or a yes: the connection broke for another reason.
        for (nothing in listOf("", "hello\r\n", "HTTP/1.1 201 Created\r\n\r\n")) {
            val e = failedUpload(HostType.PRUSALINK, refusing(nothing, CopyOnWriteArrayList()))
            assertFalse("$nothing: $e", e is HttpStatusException)
        }
    }

    /** Boards whose firmware opens the file with the request are not asked again. */
    @Test
    fun aBoardIsAskedOnce() {
        val heads = CopyOnWriteArrayList<String>()
        failedUpload(HostType.MKS, refusing(answer("507 Insufficient Storage", "{}"), heads), start = false)
        assertEquals(1, heads.size)
    }
}
