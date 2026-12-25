package app.orcaandroid.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Creality protocol against a fake printer on localhost; the cases follow the desktop's test_creality_print.cpp. */
class CrealityHostTest {
    private val open = mutableListOf<AutoCloseable>()

    @After
    fun stop() = open.forEach { runCatching { it.close() } }

    // --- Fake printer ----------------------------------------------------------------------------------------------

    private class Peer(private val socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        val out: OutputStream = socket.getOutputStream()

        fun handshake(): String {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(input.readUnsignedByte().toChar())
            val key = Regex("Sec-WebSocket-Key: (.*)\r\n").find(head)!!.groupValues[1]
            out.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${WebSocketClient.acceptFor(key)}\r\n\r\n".toByteArray())
            return head.toString()
        }

        /** Opcode and text of the client's next frame, which has to be masked. */
        fun read(): Pair<Int, String> {
            val first = input.readUnsignedByte()
            val second = input.readUnsignedByte()
            check(second and 0x80 != 0) { "unmasked" }
            val length = when (val n = second and 0x7F) { 126 -> input.readUnsignedShort(); 127 -> input.readLong().toInt(); else -> n }
            val mask = ByteArray(4).also(input::readFully)
            val body = ByteArray(length).also(input::readFully)
            return (first and 0x0F) to String(ByteArray(length) { (body[it].toInt() xor mask[it % 4].toInt()).toByte() })
        }

        fun frame(first: Int, body: ByteArray) {
            out.write(first)
            when {
                body.size < 126 -> out.write(body.size)
                body.size < 65536 -> { out.write(126); out.write(body.size shr 8); out.write(body.size) }
                else -> { out.write(127); out.write(ByteArray(4)); for (s in 24 downTo 0 step 8) out.write(body.size shr s) }
            }
            out.write(body)
        }

        fun text(s: String) = frame(0x81, s.toByteArray())
    }

    /** Every connection to the fake WebSocket port runs [serve]. */
    private fun webSocket(serve: Peer.(connection: Int) -> Unit): Int {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { open += it }
        thread(isDaemon = true) {
            var n = 0
            while (true) {
                val s = try { server.accept() } catch (_: IOException) { break }
                val i = n++
                thread(isDaemon = true) { s.use { runCatching { Peer(it).serve(i) } } }
            }
        }
        return server.localPort
    }

    private fun HttpExchange.reply(code: Int, body: String) {
        val b = body.toByteArray()
        sendResponseHeaders(code, b.size.toLong())
        responseBody.write(b)
    }

    private fun http(vararg routes: Pair<String, (HttpExchange) -> Unit>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.executor = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        routes.forEach { (path, h) -> s.createContext(path) { ex -> try { h(ex) } finally { ex.close() } } }
        s.start()
        open += AutoCloseable { s.stop(0) }
        return "http://127.0.0.1:${s.address.port}"
    }

    private fun info(model: String): Pair<String, (HttpExchange) -> Unit> = "/info" to { ex -> ex.reply(200, JSONObject().put("model", model).toString()) }

    private var uploadPath = ""
    private var uploadBody = ""
    private val upload: Pair<String, (HttpExchange) -> Unit> = "/upload/" to { ex ->
        uploadPath = ex.requestURI.rawPath
        uploadBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
        ex.reply(200, "{}")
    }

    /** What the client sent over the WebSocket, without its close frames. */
    private val sent: MutableList<String> = Collections.synchronizedList(ArrayList())

    /** Answers the file list query with the next of [lists] (the last one again after that); [onStart] answers the start command. */
    private fun printer(vararg lists: String, onStart: Peer.() -> Unit = { text("""{"state":1}""") }): Int {
        var asked = 0
        return webSocket {
            handshake()
            while (true) {
                val (opcode, text) = read()
                if (opcode == 8) { frame(0x88, byteArrayOf(3, 0xE8.toByte())); break }
                assertEquals("text frames only", 1, opcode)
                sent += text
                if ("reqGcodeFile" in text) { if (lists.isNotEmpty()) text(lists[minOf(asked++, lists.size - 1)]) }
                else if ("opGcodeFile" in text) onStart()
            }
        }
    }

    private fun host(url: String, wsPort: Int, key: String = "", reply: Int = 3_000, files: Int = 400) =
        CrealityHost(PrinterConnection(HostType.CREALITY, url, key), CrealityHost.Ws(wsPort, 2_000, reply, files, 50, 1_000))

    private fun tempGcode(): File = File.createTempFile("orca", ".gcode").apply { writeText("G28\n"); deleteOnExit() }

    private fun starts() = sent.filter { "opGcodeFile" in it }

    private fun failure(block: () -> Unit): Throwable = runCatching(block).exceptionOrNull() ?: throw AssertionError("expected an error")

    /** The file the start command names, after an upload with [model] to a printer that answers with [lists]. */
    private fun startedPath(model: String, name: String, vararg lists: String): String {
        sent.clear()
        host(http(info(model), upload), printer(*lists)).upload(tempGcode(), name, true) {}
        return JSONObject(starts().single()).getJSONObject("params").getString("opGcodeFile")
    }

    // --- Type and info ---------------------------------------------------------------------------------------------

    @Test
    fun thePresetValueSelectsTheType() {
        assertEquals(HostType.CREALITY, HostType.fromId("crealityprint"))
        assertTrue(HostType.CREALITY.canUpload)
        assertTrue(PrintHost.create(PrinterConnection(HostType.CREALITY, "127.0.0.1")) is CrealityHost)
    }

    @Test
    fun infoNamesTheModel() {
        var key: String? = null
        val url = http("/info" to { ex -> key = ex.requestHeaders.getFirst("Authorization"); ex.reply(200, """{"model":"F008"}""") })
        assertEquals("Creality · K2 Plus", host(url, 1, "abc").test())
        assertEquals("Bearer abc", key)
        assertEquals("Creality · F001", host(http(info("F001")), 1).test())
        assertEquals("Creality", host(http("/info" to { ex -> ex.reply(200, "ok") }), 1).test())
    }

    @Test
    fun aWrongAddressIsAnErrorBeforeAnythingIsSent() {
        var uploads = 0
        val count: Pair<String, (HttpExchange) -> Unit> = "/upload/" to { ex -> uploads++; ex.reply(200, "") }
        val page = host(http("/info" to { ex -> ex.reply(200, "<!doctype html><html></html>") }, count), 1)
        assertTrue(failure { page.test() }.message!!.contains("No printer API"))
        assertTrue(failure { page.upload(tempGcode(), "a.gcode", true) {} }.message!!.contains("No printer API"))
        val missing = host(http(count), 1)
        assertTrue(failure { missing.upload(tempGcode(), "a.gcode", true) {} }.message!!.startsWith("HTTP 404"))
        val closed = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        assertTrue(failure { host("127.0.0.1:$closed", 1).upload(tempGcode(), "a.gcode", true) {} } is java.net.ConnectException)
        assertEquals(0, uploads)
    }

    // --- Upload ----------------------------------------------------------------------------------------------------

    @Test
    fun uploadWithoutAStartOnlySendsTheFile() {
        val port = printer()
        var progress = 0f
        host(http(info("K1C"), upload), port).upload(tempGcode(), "my part ä.gcode", false) { progress = it }
        assertEquals("/upload/my_part_%C3%A4.gcode", uploadPath)
        assertTrue(uploadBody, uploadBody.contains("name=\"file\"; filename=\"my_part_ä.gcode\"") && uploadBody.contains("G28\n"))
        assertFalse("a model with CFS gets no folder", uploadBody.contains("name=\"path\""))
        assertEquals(1f, progress, 0.001f)
        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun aModelWithoutCfsGetsTheFolder() {
        val h = host(http(info("F018"), upload), printer())
        h.upload(tempGcode(), "a.gcode", false) {}
        assertTrue(uploadBody.contains("name=\"path\"\r\n\r\n\r\n"))
        h.upload(tempGcode(), "parts/a.gcode", false) {}
        assertTrue(uploadBody.contains("name=\"path\"\r\n\r\nparts\r\n"))
        assertEquals("/upload/a.gcode", uploadPath)
    }

    @Test
    fun aBusyPrinterThatRefusesTheFileGetsNoStart() {
        val url = http(info("K1"), "/upload/" to { ex -> ex.requestBody.readBytes(); ex.reply(409, "printing") })
        val e = failure { host(url, printer()).upload(tempGcode(), "a.gcode", true) {} }
        assertTrue(e.message!!, e.message!!.contains("the printer is busy"))
        assertEquals(emptyList<String>(), sent)
    }

    // --- Start -----------------------------------------------------------------------------------------------------

    @Test
    fun theStartNamesTheFileByModelWhenThePrinterListsNothing() {
        assertEquals("printprt:/mnt/UDISK/printer_data/gcodes/test.gcode", startedPath("F008", "test.gcode"))
        val command = JSONObject(starts().single())
        assertEquals("set", command.getString("method"))
        assertEquals(setOf("opGcodeFile", "enableSelfTest"), command.getJSONObject("params").keys().asSequence().toSet())
        assertEquals(0, command.getJSONObject("params").getInt("enableSelfTest"))
        assertEquals("printprt:/usr/data/printer_data/gcodes/test.gcode", startedPath("K1C", "test.gcode"))
        assertEquals("printprt:/usr/data/printer_data/gcodes/test.gcode", startedPath("F005", "test.gcode"))
        assertFalse("no self test without CFS", "enableSelfTest" in starts().single())
        assertEquals("printprt:/mnt/UDISK/printer_data/gcodes/test.gcode", startedPath("F018", "test.gcode"))
        assertFalse("plain slashes, as the desktop sends them", "\\/" in starts().single())
    }

    @Test
    fun theStartUsesThePathThePrinterLists() {
        val k1 = """{"retGcodeFileInfo":{"totalNum":1,"fileInfo":"\/usr\/data\/printer_data\/gcodes:test.gcode:63301:0.24:1794188820:109:\/tmp\/test.png;"}}"""
        val k1Other = """{"retGcodeFileInfo":{"totalNum":1,"fileInfo":"/usr/data/printer_data/gcodes:other.gcode:63301:0.24:1794188820:109:/tmp/other.png;"}}"""
        val k1Semicolon = """{"retGcodeFileInfo":{"fileInfo":"/usr/data/printer_data/gcodes:other.gcode:1:0.2:3:4:/tmp/o.png;/usr/data/printer_data/gcodes:a;b.gcode:1:0.2:3:4:/tmp/a;b.png;"}}"""
        val k1Folder = """{"retGcodeFileInfo":{"fileInfo":"/usr/data/printer_data/gcodes:test.gcode:1:0.2:3:4:/tmp/t.png;/usr/data/printer_data/gcodes/parts:test.gcode:1:0.2:3:4:/tmp/t.png;"}}"""
        val k2 = """{"retGcodeFileInfo2":[{"name":"other.gcode","path":"/usr/data/printer_data/gcodes/other.gcode"},{"name":"test.gcode","path":"/mnt/UDISK/printer_data/gcodes/test.gcode","type":8}]}"""
        assertEquals("printprt:/usr/data/printer_data/gcodes/test.gcode", startedPath("F099", "test.gcode", k1))
        assertEquals("printprt:/mnt/UDISK/printer_data/gcodes/test.gcode", startedPath("F018", "test.gcode", k1Other))
        assertEquals("printprt:/usr/data/printer_data/gcodes/a;b.gcode", startedPath("F018", "a;b.gcode", k1Semicolon))
        assertEquals("printprt:/usr/data/printer_data/gcodes/parts/test.gcode", startedPath("F018", "parts/test.gcode", k1Folder))
        assertEquals("printprt:/mnt/UDISK/printer_data/gcodes/test.gcode", startedPath("K1C", "test.gcode", k2))
    }

    @Test
    fun aListWithoutTheUploadIsAskedForAgainAndAnUnknownFormatIsNot() {
        val k2 = """{"retGcodeFileInfo2":[{"name":"test.gcode","path":"/mnt/UDISK/printer_data/gcodes/test.gcode"}]}"""
        assertEquals("printprt:/mnt/UDISK/printer_data/gcodes/test.gcode", startedPath("K1C", "test.gcode", """{"retGcodeFileInfo2":[]}""", k2))
        assertEquals(2, sent.count { "reqGcodeFile" in it })
        startedPath("F018", "test.gcode", """{"retGcodeFileInfo3":{"fileInfo":"test.gcode:63301;"}}""")
        assertEquals(1, sent.count { "reqGcodeFile" in it })
    }

    @Test
    fun heartbeatsAreAnswered() {
        val port = webSocket { connection ->
            handshake()
            sent += read().second
            if (connection == 0) {
                text("""{"ModeCode":"heart_beat"}""")
                sent += read().second
                text("""{"nozzleTemp":"25.0"}""")
                text("""{"retGcodeFileInfo2":[{"path":"/x/printer_data/gcodes/a.gcode"}]}""")
            } else text("{}")
            read()
        }
        host(http(info("K1"), upload), port, files = 3_000).upload(tempGcode(), "a.gcode", true) {}
        assertEquals("ok", sent[1])
        assertTrue(sent[2], "printprt:/x/printer_data/gcodes/a.gcode" in sent[2])
    }

    /** The K1 closes the connection right after accepting the start. */
    @Test
    fun aCloseRightAfterTheStartIsNoError() {
        val port = printer { throw EOFException() }
        host(http(info("K1"), upload), port).upload(tempGcode(), "a.gcode", true) {}
        assertEquals(1, starts().size)
    }

    @Test
    fun noReplyToTheStartIsReportedAsNotConfirmed() {
        val port = printer { }
        val e = failure { host(http(info("K1"), upload), port, reply = 300).upload(tempGcode(), "a.gcode", true) {} }
        assertTrue("$e", e is NotConfirmedException)
        assertEquals("never sent twice", 1, starts().size)
    }

    @Test
    fun withoutAWebSocketTheUploadedFileDoesNotStart() {
        val closed = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val silent = webSocket { Thread.sleep(5_000) }
        val page = webSocket { out.write("HTTP/1.1 404 Not Found\r\n\r\n".toByteArray()) }
        val badAccept = webSocket { out.write("HTTP/1.1 101 Switching Protocols\r\nSec-WebSocket-Accept: x\r\n\r\n".toByteArray()) }
        for (port in listOf(closed, silent, page, badAccept)) {
            val h = CrealityHost(PrinterConnection(HostType.CREALITY, http(info("K1"), upload)), CrealityHost.Ws(port, 500, 500, 300, 50, 300))
            val e = failure { h.upload(tempGcode(), "a.gcode", true) {} }
            assertTrue("$e", e.message!!.startsWith("Uploaded, but the print did not start") && e !is NotConfirmedException)
        }
    }

    // --- Cancel ----------------------------------------------------------------------------------------------------

    /** The printer stops reading, so only closing the connection ends the upload. */
    @Test
    fun aStalledUploadCanBeCancelled() {
        val stalled = CountDownLatch(1)
        val over = CountDownLatch(1)
        val h = host(http(info("K1"), "/upload/" to { ex -> ex.requestBody.read(); stalled.countDown(); over.await(20, TimeUnit.SECONDS) }), printer())
        val big = File.createTempFile("orca", ".gcode").apply { deleteOnExit(); java.io.RandomAccessFile(this, "rw").use { it.setLength(64L * 1024 * 1024) } }
        var error: Throwable? = null
        val t = thread { error = runCatching { h.upload(big, "a.gcode", true) {} }.exceptionOrNull() }
        assertTrue(stalled.await(10, TimeUnit.SECONDS))
        Thread.sleep(300)
        h.cancelUpload()
        t.join(10_000)
        over.countDown()
        assertFalse("the upload still hangs", t.isAlive)
        assertTrue("$error", error is UploadCancelledException)
        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun aCancelWhileTheFileListIsReadSendsNoStart() {
        val asked = CountDownLatch(1)
        val port = webSocket { handshake(); sent += read().second; asked.countDown(); read() }
        val h = host(http(info("K1"), upload), port, files = 20_000)
        var error: Throwable? = null
        val t = thread { error = runCatching { h.upload(tempGcode(), "a.gcode", true) {} }.exceptionOrNull() }
        assertTrue(asked.await(10, TimeUnit.SECONDS))
        h.cancelUpload()
        t.join(5_000)
        assertFalse("still waiting for the list", t.isAlive)
        assertTrue("$error", error is UploadCancelledException)
        assertEquals(emptyList<String>(), starts())
    }

    // --- WebSocket -------------------------------------------------------------------------------------------------

    private fun <T> client(maxMessage: Int = 1024, serve: Peer.() -> Unit, block: (WebSocketClient) -> T): T {
        val c = WebSocketClient("127.0.0.1", webSocket { handshake(); serve() }, maxMessage)
        c.connect(2_000)
        return try { block(c) } finally { c.abort() }
    }

    @Test
    fun framesInPiecesPingsAndLongMessages() {
        val pong = Collections.synchronizedList(ArrayList<Pair<Int, String>>())
        client(100_000, {
            frame(0x01, "he".toByteArray()); frame(0x89, "p".toByteArray()); frame(0x80, "llo".toByteArray())
            pong += read()
            text("x".repeat(300)); text("y".repeat(70_000))
            pong += read()
            pong += read()
        }) { c ->
            val until = WebSocketClient.deadline(5_000)
            assertEquals("hello", c.receive(until))
            assertEquals(300, c.receive(until)!!.length)
            assertEquals(70_000, c.receive(until)!!.length)
            c.send("z".repeat(500))
            c.close(1_000)
        }
        assertEquals(listOf(10 to "p", 1 to "z".repeat(500)), pong.take(2))
        assertEquals("a close frame at the end", 8, pong[2].first)
    }

    @Test
    fun oversizedAndInvalidFramesAreErrors() {
        fun error(serve: Peer.() -> Unit) = client(1024, serve) { c -> failure { c.receive(WebSocketClient.deadline(2_000)) } }
        assertTrue(error { out.write(byteArrayOf(0x81.toByte(), 126, 0x04, 0x01)); read() }.message!!.contains("too large"))
        assertTrue(error { out.write(byteArrayOf(0x81.toByte(), 127) + ByteArray(8) { -1 }); read() }.message!!.contains("too large"))
        assertTrue("in pieces", error { frame(0x01, ByteArray(1000)); frame(0x80, ByteArray(100)); read() }.message!!.contains("too large"))
        assertTrue("masked by the server", error { out.write(byteArrayOf(0x81.toByte(), 0x81.toByte(), 0, 0, 0, 0, 65)); read() }.message!!.contains("Invalid"))
        assertTrue(error { frame(0x88, ByteArray(0)); read() } is EOFException)
    }

    /** A printer that sends without a pause or byte by byte must not hold the call beyond its deadline. */
    @Test
    fun theDeadlineHoldsForATricklingPeer() {
        client(1024, { out.write(byteArrayOf(0x81.toByte(), 100)); while (true) { out.write(65); Thread.sleep(50) } }) { c ->
            val t = System.nanoTime()
            assertNull(c.receive(WebSocketClient.deadline(300)))
            assertTrue((System.nanoTime() - t) / 1_000_000 < 1_500)
        }
        client(1024, { while (true) { text("{}"); Thread.sleep(20) } }) { c ->
            val t = System.nanoTime()
            c.close(300)
            assertTrue((System.nanoTime() - t) / 1_000_000 < 1_500)
        }
    }

    // --- Search ----------------------------------------------------------------------------------------------------

    @Test
    fun aCrealityAnswerToTheServiceSearchIsRecognised() {
        fun label(s: String) = byteArrayOf(s.length.toByte()) + s.toByteArray()
        fun answer(type: String): ByteArray {
            val question = CrealityMdns.query()
            val data = label(type) + label("_udp") + label("local") + byteArrayOf(0)
            // One question and one answer whose name points at the question's.
            return byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 1, 0, 1, 0, 0, 0, 0) + question.drop(12).toByteArray() +
                byteArrayOf(0xC0.toByte(), 12, 0, 12, 0, 1, 0, 0, 0, 10, 0, data.size.toByte()) + data
        }
        val good = answer("_Creality-543324280CDB19")
        assertEquals("Creality DB19", CrealityMdns.printerIn(good, good.size))
        assertNull(answer("_moonraker").let { CrealityMdns.printerIn(it, it.size) })
        assertNull("the question itself", CrealityMdns.query().let { CrealityMdns.printerIn(it, it.size) })
        for (n in 0 until good.size) assertNull(CrealityMdns.printerIn(good, n))
        val loop = good.copyOf().also { it[12] = 0xC0.toByte(); it[13] = 12 }
        assertNull(CrealityMdns.printerIn(loop, loop.size))
    }
}
