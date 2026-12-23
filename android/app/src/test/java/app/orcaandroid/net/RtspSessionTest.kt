package app.orcaandroid.net

import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Whole sessions of [RtspCamera] against a small RTSP server in this test, not against a printer. */
class RtspSessionTest {
    private val servers = ArrayList<FakeServer>()

    @After fun close() = servers.forEach { it.close() }

    private fun server(tls: Boolean = false, status: String? = null, dropAfter: Int? = null, timeout: Int = 60) =
        FakeServer(tls, status, dropAfter, timeout).also { servers += it }

    private fun transport(s: FakeServer) = CameraTransport.Rtsp(tls = s.tls, port = s.port)

    /** Streams until two pictures have come; returns them. */
    private fun twoPictures(s: FakeServer): List<AccessUnit> = runBlocking {
        val pictures = Collections.synchronizedList(ArrayList<AccessUnit>())
        val enough = CompletableDeferred<Unit>()
        var track: RtspTrack? = null
        val job = launch(Dispatchers.IO) {
            RtspCamera.stream("127.0.0.1", CODE, transport(s), { track = it }) {
                pictures += it
                if (pictures.size >= 2) enough.complete(Unit)
            }
        }
        withTimeout(10_000) { enough.await() }
        assertEquals(96, track!!.payloadType)
        // Stopping must not wait for the 15 s read timeout.
        withTimeout(3_000) { job.cancelAndJoin() }
        assertTrue("connection still open", s.closed.await(3, TimeUnit.SECONDS))
        pictures.toList()
    }

    private fun failure(s: FakeServer, code: String = CODE): BambuCamera.CameraException = runBlocking {
        withTimeout(10_000) {
            // Off this thread, so the timeout can fire.
            async(Dispatchers.IO) {
                try {
                    RtspCamera.stream("127.0.0.1", code, transport(s), {}, {})
                    null
                } catch (e: BambuCamera.CameraException) {
                    e
                }
            }.await()
        } ?: throw AssertionError("no failure")
    }

    @Test fun logsInAndPlays() {
        val s = server()
        val pictures = twoPictures(s)
        assertTrue(pictures[0].isKey)
        assertArrayEquals(FakeServer.IDR, pictures[0].nal(NAL_IDR))
        // The TEARDOWN after these can get lost, as the client closes the connection right behind it.
        assertEquals(listOf("DESCRIBE", "DESCRIBE", "SETUP", "PLAY"), s.methods.take(4))
        assertTrue(s.uris[2], s.uris[2].endsWith("/streaming/live/1/track1"))
        assertFalse(s.uris.any { CODE in it })
    }

    @Test fun playsOverTlsWithASelfSignedCertificate() {
        assertTrue(twoPictures(server(tls = true))[0].isKey)
    }

    @Test fun keepsTheSessionAlive() {
        val s = server(timeout = 2)
        runBlocking {
            val job = launch(Dispatchers.IO) { RtspCamera.stream("127.0.0.1", CODE, transport(s), {}, {}) }
            assertTrue("no request within the session timeout", s.keptAlive.await(5, TimeUnit.SECONDS))
            job.cancelAndJoin()
        }
    }

    @Test fun wrongCodeIsRejectedAndNotInTheError() {
        val e = failure(server(), "wrong-code")
        assertEquals(BambuCamera.CameraException.Kind.REJECTED, e.kind)
        assertFalse(e.stackTraceToString().contains("wrong-code"))
    }

    @Test fun closedPortMeansLiveviewOff() {
        val s = server().also { it.close() }
        assertEquals(BambuCamera.CameraException.Kind.LIVEVIEW_OFF, failure(s).kind)
    }

    @Test fun otherErrorsAndDropsAreBroken() {
        assertEquals(BambuCamera.CameraException.Kind.BROKEN, failure(server(status = "500 Internal Server Error")).kind)
        assertEquals(BambuCamera.CameraException.Kind.BROKEN, failure(server(dropAfter = 3)).kind)
    }

    private companion object {
        const val CODE = "test-code"
    }

    /** One client at a time: Digest login, one H.264 track, pictures interleaved on the connection. */
    private class FakeServer(val tls: Boolean, private val status: String?, private val dropAfter: Int?, private val timeout: Int) {
        private val socket: ServerSocket = if (tls) tlsContext().serverSocketFactory.createServerSocket(0) else ServerSocket(0)
        val port = socket.localPort
        val methods: MutableList<String> = Collections.synchronizedList(ArrayList())
        val uris: MutableList<String> = Collections.synchronizedList(ArrayList())
        val closed = CountDownLatch(1)
        val keptAlive = CountDownLatch(1)
        @Volatile private var client: Socket? = null

        init {
            Thread { runCatching { socket.accept().also { client = it }.use(::serve) }; closed.countDown() }.apply { isDaemon = true }.start()
        }

        fun close() {
            runCatching { client?.close() }
            socket.close()
        }

        private fun serve(s: Socket) {
            val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val out = s.getOutputStream()
            while (true) {
                val (method, uri) = input.readLine()?.split(' ') ?: return
                val headers = generateSequence { input.readLine().ifEmpty { null } }.associate { it.substringBefore(':') to it.substringAfter(": ") }
                methods += method
                uris += uri
                if (method == "OPTIONS") keptAlive.countDown()
                fun answer(status: String, extra: String = "", body: String = "") = synchronized(out) {
                    out.write("RTSP/1.0 $status\r\nCSeq: ${headers["CSeq"]}\r\n$extra${if (body.isEmpty()) "" else "Content-Length: ${body.length}\r\n"}\r\n$body".toByteArray())
                    out.flush()
                }
                when {
                    status != null -> answer(status)
                    !authorized(method, uri, headers["Authorization"]) ->
                        answer("401 Unauthorized", "WWW-Authenticate: Digest realm=\"$REALM\", nonce=\"$NONCE\"\r\n")
                    method == "DESCRIBE" -> answer("200 OK", "Content-Base: $uri/\r\nContent-Type: application/sdp\r\n",
                        "v=0\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\na=fmtp:96 sprop-parameter-sets=Z2QAKA==,aO4=\r\na=control:track1\r\n")
                    method == "SETUP" -> answer("200 OK", "Transport: ${headers["Transport"]}\r\nSession: 1234;timeout=$timeout\r\n")
                    headers["Session"] != "1234" -> answer("454 Session Not Found")
                    method == "PLAY" -> {
                        answer("200 OK")
                        Thread { runCatching { pictures(s, out) } }.apply { isDaemon = true }.start()
                    }
                    else -> answer("200 OK")
                }
            }
        }

        private fun pictures(s: Socket, out: java.io.OutputStream) {
            var seq = 0
            fun send(channel: Int, p: ByteArray) = synchronized(out) {
                out.write(byteArrayOf('$'.code.toByte(), channel.toByte(), (p.size shr 8).toByte(), p.size.toByte()) + p)
                out.flush()
            }
            var n = 0
            while (dropAfter == null || n < dropAfter) {
                val stamp = n * 3000L
                send(1, ByteArray(28))
                val parts = if (n % 10 == 0) Rtp.fuA(IDR, 900) else listOf(byteArrayOf(0x41, n.toByte()))
                parts.forEachIndexed { i, p -> send(0, Rtp.packet(seq++, stamp, i == parts.size - 1, p)) }
                n++
                Thread.sleep(33)
            }
            s.close()
        }

        private fun authorized(method: String, uri: String, header: String?): Boolean {
            fun md5(t: String) = MessageDigest.getInstance("MD5").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
            return header != null && "response=\"${md5("${md5("bblp:$REALM:$CODE")}:$NONCE:${md5("$method:$uri")}")}\"" in header
        }

        companion object {
            const val REALM = "LIVE555 Streaming Media"
            const val NONCE = "abc123"
            val IDR = ByteArray(2500) { (it * 7).toByte() }.also { it[0] = 0x65 }

            /** A throw-away certificate from the JDK's own keytool. */
            private fun tlsContext(): SSLContext {
                val file = File.createTempFile("rtsp", ".p12").also { it.delete() }
                try {
                    val exit = ProcessBuilder(File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "t", "-keyalg", "RSA",
                        "-dname", "CN=test", "-storetype", "PKCS12", "-storepass", "throwaway", "-keystore", file.path).redirectErrorStream(true).start()
                        .also { it.inputStream.readBytes() }.waitFor()
                    if (exit != 0) fail("keytool $exit")
                    val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, "throwaway".toCharArray()) } }
                    val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, "throwaway".toCharArray()) }
                    return SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
                } finally {
                    file.delete()
                }
            }
        }
    }
}
