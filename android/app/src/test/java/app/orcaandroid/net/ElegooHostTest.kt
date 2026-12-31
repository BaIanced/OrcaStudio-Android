package app.orcaandroid.net

import com.sun.net.httpserver.HttpExchange
import java.io.EOFException
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Elegoo protocols against a fake printer on localhost; replies as the desktop's ElegooLink.cpp reads them. */
class ElegooHostTest : FakePrinter() {
    /** One uploaded piece: its headers and its body with one char per byte. */
    private class Piece(val headers: Map<String, String>, val body: String) {
        /** A plain multipart field. */
        fun field(name: String) = Regex("name=\"$name\"\r\n\r\n(.*)\r\n").find(body)?.groupValues?.get(1)
        val content get() = body.substringAfter("application/octet-stream\r\n\r\n").substringBeforeLast("\r\n--")
    }

    private val pieces: MutableList<Piece> = Collections.synchronizedList(ArrayList())
    private val sent: MutableList<JSONObject> = Collections.synchronizedList(ArrayList())

    private fun received(ex: HttpExchange) {
        pieces += Piece(ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.first() }, ex.requestBody.readBytes().toString(Charsets.ISO_8859_1))
    }

    /** The root page; like a printer's web UI it also answers every unknown path. */
    private val page: Pair<String, (HttpExchange) -> Unit> = "/" to { ex -> ex.reply(200, "<html><title>Elegoo Centauri Carbon</title></html>") }

    private fun sdcpUpload(reply: String = """{"code":"000000","messages":null,"data":{},"success":true}"""): Pair<String, (HttpExchange) -> Unit> =
        "/uploadFile/upload" to { ex -> received(ex); ex.reply(200, reply) }

    private fun cc2Info(reply: String = """{"error_code":0,"system_info":{"sn":"X1"}}""", code: Int = 200): Pair<String, (HttpExchange) -> Unit> =
        "/system/info" to { ex -> ex.reply(code, reply) }

    /** Answers the status queries with the next of [states] (then always idle) and the start command with [onStart]. */
    private fun printer(vararg states: String, onStart: Peer.() -> Unit = { ack(0) }): Int {
        var asked = 0
        return webSocket {
            assertTrue(handshake().startsWith("GET /websocket HTTP/1.1\r\n"))
            while (true) {
                val (opcode, text) = read()
                if (opcode == 8) { frame(0x88, byteArrayOf(3, 0xE8.toByte())); break }
                val message = JSONObject(text).also { sent += it }
                if (message.getJSONObject("Data").getInt("Cmd") == 0) {
                    // The answer to the query itself comes first and has no status.
                    text("""{"Id":"","Data":{"Cmd":0,"Data":{"Ack":0}},"Topic":"sdcp/response/x"}""")
                    text("""{"Status":{"CurrentStatus":[${states.getOrElse(asked++) { "0" }}]},"Topic":"sdcp/status/x"}""")
                } else onStart()
            }
        }
    }

    private fun Peer.ack(code: Int) = text("""{"Id":"1","Data":{"Cmd":128,"Data":{"Ack":$code},"RequestID":"2","TimeStamp":1735032553},"Topic":"sdcp/response/x"}""")

    private fun host(url: String, port: Int = 1, key: String = "", check: Int = 3_000, reply: Int = 3_000) =
        ElegooHost(PrinterConnection(HostType.ELEGOO, url, key), ElegooHost.Ws(port, 1_000, 20, check, reply, 500))

    private fun commands() = sent.map { it.getJSONObject("Data").getInt("Cmd") }

    private fun gcode(size: Int): File = tempGcode().apply { writeBytes(ByteArray(size) { (it % 251).toByte() }) }

    private fun uploadFailure(h: ElegooHost, start: Boolean = true) = failure { h.upload(tempGcode(), "a.gcode", start) {} }

    // --- Type and info ---------------------------------------------------------------------------------------------

    @Test
    fun thePresetValueSelectsTheType() {
        assertEquals(HostType.ELEGOO, HostType.fromId("elegoolink"))
        assertTrue(HostType.ELEGOO.canUpload)
        assertTrue(HostType.ELEGOO.label.contains("beta, not tried on a real printer"))
        assertTrue(PrintHost.create(PrinterConnection(HostType.ELEGOO, "127.0.0.1")) is ElegooHost)
    }

    @Test
    fun infoTellsTheProtocolsApart() {
        assertEquals("Elegoo Centauri", host(http(page)).test())
        assertEquals("Elegoo Centauri 2", host(http(page, cc2Info())).test())
        val octoPrint: Pair<String, (HttpExchange) -> Unit> = "/api/version" to { ex -> ex.reply(200, """{"api":"0.1","server":"1.9.0","text":"OctoPrint"}""") }
        assertEquals("OctoPrint 1.9.0", host(http(page, octoPrint)).test())
    }

    @Test
    fun theAccessCodeGoesWithTheInfoQuery() {
        val seen = ArrayList<String?>()
        val url = http("/system/info" to { ex -> seen += ex.requestURI.rawQuery; seen += ex.requestHeaders.getFirst("X-Token"); ex.reply(200, """{"error_code":0,"system_info":{"sn":"X1"}}""") })
        host(url, key = "a b").test()
        host(url).test()
        assertEquals(listOf("X-Token=a%20b", "a b", "X-Token=123456", "123456"), seen)
    }

    @Test
    fun aWrongAddressOrCodeIsAnErrorBeforeAnythingIsSent() {
        val upload = sdcpUpload()
        fun error(vararg routes: Pair<String, (HttpExchange) -> Unit>) = uploadFailure(host(http(upload, *routes))).message!!
        assertTrue(error("/" to { ex -> ex.reply(200, "<html>Router</html>") }).contains("ElegooLink not detected"))
        assertTrue(error().contains("ElegooLink not detected"))
        assertTrue(error("/api/version" to { ex -> ex.reply(403, "") }).contains("API key"))
        assertEquals("Invalid access code", error(page, cc2Info("", 401)))
        assertEquals("Token error (7)", error(page, cc2Info("""{"error_code":7,"message":"Token error"}""")))
        assertEquals("Missing system_info in response", error(page, cc2Info("""{"error_code":0}""")))
        assertTrue(uploadFailure(host("127.0.0.1:${closedPort()}")) is java.net.ConnectException)
        assertEquals(0, pieces.size)
    }

    // --- Centauri: upload ------------------------------------------------------------------------------------------

    @Test
    fun aBigFileGoesInPiecesAndIsNotStarted() {
        val file = gcode(2 * 1024 * 1024 + 5)
        val shown = ArrayList<Float>()
        host(http(page, sdcpUpload()), printer()).upload(file, "dir/my part.gcode", false) { shown += it }
        assertEquals(listOf("0", "1048576", "2097152"), pieces.map { it.field("Offset") })
        assertEquals("one id for the whole file", 1, pieces.map { it.field("Uuid") }.toSet().size)
        for (p in pieces) {
            assertEquals("1", p.field("Check"))
            assertEquals("2097157", p.field("TotalSize"))
            assertEquals(md5Hex(file).uppercase(), p.field("S-File-MD5"))
            assertTrue(p.body.contains("name=\"File\"; filename=\"my part.gcode\""))
        }
        assertEquals(file.readBytes().toString(Charsets.ISO_8859_1), pieces.joinToString("") { it.content })
        assertEquals(shown.sorted(), shown)
        assertEquals(1f, shown.last(), 0.0001f)
        assertEquals(emptyList<Int>(), commands())
    }

    @Test
    fun aRefusedPieceEndsTheUpload() {
        val h = host(http(page, sdcpUpload("""{"code":"000111","messages":[{"field":"File","message":"no space"}]}""")), printer())
        val e = failure { h.upload(gcode(1024 * 1024 + 1), "a.gcode", true) {} }
        assertEquals("Upload failed. Error code: 000111\nFile: no space", e.message)
        assertEquals(1, pieces.size)
        assertEquals("Error parsing response", uploadFailure(host(http(page, sdcpUpload("ok")))).message)
        assertTrue(uploadFailure(host(http(page, "/uploadFile/upload" to { ex -> received(ex); ex.reply(500, "") }))).message!!.startsWith("HTTP 500"))
        assertTrue(failure { h.upload(gcode(0), "a.gcode", true) {} }.message!!.contains("empty"))
        assertEquals(emptyList<Int>(), commands())
    }

    // --- Centauri: start -------------------------------------------------------------------------------------------

    @Test
    fun theStartNamesTheUploadedFile() {
        host(http(page, sdcpUpload()), printer()).upload(tempGcode(), "dir/teil \"ä\".gcode", true) {}
        assertEquals(listOf(0, 128), commands())
        val message = sent.last()
        assertEquals("", message.getString("Id"))
        val envelope = message.getJSONObject("Data")
        assertEquals(setOf("Cmd", "Data", "RequestID", "MainboardID", "TimeStamp", "From"), envelope.keys().asSequence().toSet())
        assertEquals("", envelope.getString("MainboardID"))
        assertEquals(1, envelope.getInt("From"))
        val data = envelope.getJSONObject("Data")
        assertEquals("/local/teil ä.gcode", data.getString("Filename"))
        for (k in listOf("StartLayer", "Calibration_switch", "PrintPlatformType", "Tlp_Switch")) assertEquals(k, 0, data.getInt(k))
        assertEquals(5, data.length())
    }

    @Test
    fun theStartWaitsUntilTheFileIsChecked() {
        host(http(page, sdcpUpload()), printer("8", "1,8", "0")).upload(tempGcode(), "a.gcode", true) {}
        assertEquals(listOf(0, 0, 0, 128), commands())
    }

    @Test
    fun withoutAnEndOfTheFileCheckNothingStarts() {
        val busy = printer(*Array(1000) { "8" })
        val silent = webSocket { handshake(); read(); Thread.sleep(5_000) }
        val gone = webSocket { handshake(); read() }
        for (port in listOf(busy, silent, gone)) {
            val e = uploadFailure(host(http(page, sdcpUpload()), port, check = 300))
            assertTrue("$e", e.message!!.startsWith("Uploaded, but the print did not start") && e !is NotConfirmedException)
        }
        assertFalse(128 in commands())
    }

    @Test
    fun aRefusedStartNamesTheReason() {
        val reasons = mapOf(1 to "busy", 2 to "does not find the file", 3 to "corrupted", 4 to "transmission", 5 to "transmission",
            6 to "transmission", 7 to "does not match the printer", 9 to "unknown error")
        for ((code, reason) in reasons) {
            // A status that comes before the answer is not the answer.
            val port = printer { text("""{"Status":{"CurrentStatus":[1]}}"""); text("no json"); ack(code) }
            val e = uploadFailure(host(http(page, sdcpUpload()), port))
            assertTrue("$e", e.message!!.startsWith("Uploaded, but the print did not start") && reason in e.message!! && "code $code" in e.message!!)
        }
        assertEquals("one start each", reasons.size, commands().count { it == 128 })
    }

    @Test
    fun aStartWithoutAnAnswerIsReportedAsNotConfirmed() {
        val ports = listOf(printer { }, printer { throw EOFException() }, printer { text("""{"Data":{"Cmd":128,"Data":{}}}""") })
        for (port in ports) {
            val e = uploadFailure(host(http(page, sdcpUpload()), port, reply = 300))
            assertTrue("$e", e is NotConfirmedException)
        }
        assertEquals("never sent twice", ports.size, commands().count { it == 128 })
    }

    @Test
    fun withoutAWebSocketTheUploadedFileDoesNotStart() {
        val declined = webSocket { out.write("HTTP/1.1 503 Service Unavailable\r\n\r\n".toByteArray()) }
        for (port in listOf(closedPort(), declined)) {
            val e = uploadFailure(host(http(page, sdcpUpload()), port))
            assertTrue("$e", e.message!!.startsWith("Uploaded, but the print did not start"))
        }
    }

    // --- Centauri 2 ------------------------------------------------------------------------------------------------

    private fun cc2Upload(code: Int = 200, reply: String = """{"error_code":0}"""): Pair<String, (HttpExchange) -> Unit> = "/upload" to { ex ->
        assertEquals("PUT", ex.requestMethod)
        received(ex)
        ex.reply(code, reply)
    }

    @Test
    fun aCentauri2GetsRangesAndIsNeverStarted() {
        val file = gcode(1024 * 1024 + 5)
        val h = host(http(page, cc2Info(), cc2Upload()), printer(), "abc")
        h.upload(file, "teil ä.gcode", false) {}
        assertEquals(listOf("bytes 0-1048575/1048581", "bytes 1048576-1048580/1048581"), pieces.map { it.headers["content-range"] })
        for (p in pieces) {
            assertEquals("abc", p.headers["x-token"])
            assertEquals("teil _.gcode", p.headers["x-file-name"])
            assertEquals(md5Hex(file), p.headers["x-file-md5"])
            assertEquals("application/octet-stream", p.headers["content-type"])
            assertEquals("application/json", p.headers["accept"])
        }
        assertEquals(file.readBytes().toString(Charsets.ISO_8859_1), pieces.joinToString("") { it.body })
        val e = failure { h.upload(file, "a.gcode", true) {} }
        assertTrue("$e", e.message!!.startsWith("Uploaded, but the print did not start"))
        assertEquals(4, pieces.size)
        assertEquals(emptyList<Int>(), commands())
    }

    @Test
    fun aCentauri2RefusalIsReported() {
        assertEquals("Printer is busy (1009)", uploadFailure(host(http(cc2Info(), cc2Upload(reply = """{"error_code":1009,"message":"Printer is busy"}""")))).message)
        assertEquals("Printer returned an error (3)", uploadFailure(host(http(cc2Info(), cc2Upload(reply = """{"error_code":3}""")))).message)
        assertEquals("Invalid access code", uploadFailure(host(http(cc2Info(), cc2Upload(403, "")))).message)
        assertEquals("Error parsing response", uploadFailure(host(http(cc2Info(), cc2Upload(reply = "")))).message)
    }

    // --- Neptune / OrangeStorm -------------------------------------------------------------------------------------

    @Test
    fun anOctoPrintServerGetsTheOctoPrintUpload() {
        val url = http(page, sdcpUpload(), "/api/version" to { ex -> ex.reply(200, """{"api":"0.1","server":"1"}""") },
            "/api/files/local" to { ex -> received(ex); ex.reply(201, """{"effectivePrint":true}""") },
            "/api/job" to { ex -> ex.reply(200, """{"state":"Printing","progress":{"completion":50}}""") })
        val h = host(url, key = "k")
        h.upload(tempGcode(), "a.gcode", true) {}
        assertEquals("true", pieces.single().field("print"))
        assertEquals("k", pieces.single().headers["x-api-key"])
        assertEquals(PrinterStatus.State.PRINTING, h.status()!!.state)
        assertFalse(h.hasNoStatus)
    }

    @Test
    fun aCentauriHasNoStatusAndNoJobButtons() {
        for (url in listOf(http(page), http(cc2Info()))) {
            val h = host(url)
            assertFalse("not known before the printer was asked", h.hasNoStatus)
            assertNull(h.status())
            assertTrue(h.hasNoStatus)
            assertFalse(host(url).control(PrintHost.JobAction.PAUSE))
        }
    }

    // --- Cancel ----------------------------------------------------------------------------------------------------

    /** Cancels an upload with start once [reached] is counted down, then counts down [cancelled]; returns its error. */
    private fun cancelled(h: ElegooHost, file: File, reached: CountDownLatch, cancelled: CountDownLatch = CountDownLatch(1)): Throwable? {
        var error: Throwable? = null
        val t = thread { error = runCatching { h.upload(file, "a.gcode", true) {} }.exceptionOrNull() }
        assertTrue(reached.await(10, TimeUnit.SECONDS))
        h.cancelUpload()
        cancelled.countDown()
        t.join(5_000)
        assertFalse("the upload still hangs", t.isAlive)
        return error
    }

    @Test
    fun aCancelEndsTheUploadBeforeTheNextPiece() {
        fun route(path: String, reached: CountDownLatch, over: CountDownLatch, reply: String): Pair<String, (HttpExchange) -> Unit> = path to { ex ->
            received(ex); reached.countDown(); over.await(5, TimeUnit.SECONDS); ex.reply(200, reply)
        }
        for (cc2 in listOf(false, true)) {
            pieces.clear()
            val reached = CountDownLatch(1)
            val over = CountDownLatch(1)
            val url = if (cc2) http(cc2Info(), route("/upload", reached, over, """{"error_code":0}"""))
                else http(page, route("/uploadFile/upload", reached, over, """{"code":"000000"}"""))
            val error = cancelled(host(url, printer()), gcode(3 * 1024 * 1024), reached, over)
            assertTrue("$error", error is UploadCancelledException)
            assertEquals(1, pieces.size)
        }
        assertEquals(emptyList<Int>(), commands())
    }

    @Test
    fun aCancelWhileTheFileIsCheckedSendsNoStart() {
        val asked = CountDownLatch(1)
        val port = webSocket { handshake(); sent += JSONObject(read().second); asked.countDown(); read() }
        val error = cancelled(host(http(page, sdcpUpload()), port, check = 20_000), tempGcode(), asked)
        assertTrue("$error", error is UploadCancelledException)
        assertEquals(listOf(0), commands())
    }

    /** The start names the file as the upload did, also when the model's name has a quote or a line break. */
    @Test
    fun theStartNamesTheFileAsItWasSent() {
        host(http(page, sdcpUpload()), printer()).upload(tempGcode(), "a\n\"b\".gcode", true) {}
        assertTrue(pieces.single().body, pieces.single().body.contains("filename=\"a_b.gcode\"\r\n"))
        assertEquals("/local/a_b.gcode", sent.last().getJSONObject("Data").getJSONObject("Data").getString("Filename"))
    }
}
