package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** When an upload may fall back to a clear data channel, against a fake implicit-TLS FTP server. */
class FtpsClientTest {
    /** [protReply] answers PROT P; [dropWith] closes a protected data channel and sends that reply; [storReply] refuses STOR. */
    private class FakeFtps(
        private val passReply: String = "230 ok",
        private val protReply: String = "200 ok",
        private val dropWith: String? = null,
        private val storReply: String? = null,
    ) : AutoCloseable {
        private val local = InetAddress.getByName("127.0.0.1")
        private val server = FakeBambuPrinter.context.serverSocketFactory.createServerSocket(0, 5, local)
        val port get() = server.localPort
        val sessions = AtomicInteger()
        val clientClosed = CountDownLatch(1)
        val commands = CopyOnWriteArrayList<String>()
        @Volatile var received = ""
        @Volatile var receivedProtected = false

        init {
            thread(isDaemon = true) {
                runCatching { while (true) (server.accept() as SSLSocket).let { s -> thread(isDaemon = true) { runCatching { serve(s) }; clientClosed.countDown() } } }
            }
        }

        private fun serve(s: SSLSocket) {
            sessions.incrementAndGet()
            val input = s.inputStream.bufferedReader()
            fun say(line: String) { s.outputStream.write("$line\r\n".toByteArray()); s.outputStream.flush() }
            var protected = false
            var data: ServerSocket? = null
            say("220 hello")
            while (true) {
                val line = input.readLine() ?: return
                commands += line
                when (line.substringBefore(' ')) {
                    "USER" -> say("331 password")
                    "PASS" -> say(passReply)
                    "PROT" -> { protected = line == "PROT P"; say(if (protected) protReply else "200 ok") }
                    "PASV" -> {
                        val d = ServerSocket(0, 1, local).also { data = it }
                        say("227 Entering Passive Mode (127,0,0,1,${d.localPort / 256},${d.localPort % 256})")
                    }
                    "STOR" -> data!!.use { d -> d.accept().use { store(it, protected, ::say) } }
                    "QUIT" -> return
                    else -> say("200 ok")
                }
            }
        }

        private fun store(plain: Socket, protected: Boolean, say: (String) -> Unit) {
            if (storReply != null) return say(storReply)
            say("150 send it")
            if (protected && dropWith != null) { plain.close(); return say(dropWith) }
            val s = if (protected) (FakeBambuPrinter.context.socketFactory.createSocket(plain, null, plain.port, true) as SSLSocket).apply { useClientMode = false } else plain
            received = s.inputStream.readBytes().decodeToString()
            receivedProtected = protected
            say("226 done")
        }

        override fun close() = server.close()
    }

    private fun file() = File.createTempFile("orca", ".3mf").apply { writeText("content"); deleteOnExit() }

    private fun FakeFtps.upload(onProgress: (Float) -> Unit = {}) = FtpsClient("127.0.0.1", "u", "p", port).upload(file(), "a.3mf", onProgress)

    private fun FakeFtps.uploadFails(onProgress: (Float) -> Unit = {}): String = try {
        upload(onProgress)
        fail("expected IOException")
        ""
    } catch (e: IOException) {
        e.message.orEmpty()
    }

    @Test
    fun uploadsOverAProtectedChannel() = FakeFtps().use { s ->
        s.upload()
        assertEquals("content", s.received)
        assertTrue(s.receivedProtected)
        assertEquals(1, s.sessions.get())
    }

    @Test
    fun aRefusedProtectionFallsBackToAClearChannel() {
        for (s in listOf(FakeFtps(protReply = "536 not supported"), FakeFtps(dropWith = "522 SSL connection failed; session reuse required"))) s.use {
            s.upload()
            assertEquals("content", s.received)
            assertEquals(false, s.receivedProtected)
            assertEquals(2, s.sessions.get())
        }
    }

    @Test
    fun otherFailuresAreNotRetriedInTheClear() {
        FakeFtps(storReply = "553 could not create file").use { s ->
            assertEquals("FTP: 553 could not create file", s.uploadFails())
            assertEquals(1, s.sessions.get())
        }
        FakeFtps(dropWith = "426 failure reading network stream").use { s ->
            assertEquals("FTP: 426 failure reading network stream", s.uploadFails())
            assertEquals(1, s.sessions.get())
        }
        FakeFtps().use { s ->
            assertEquals("Cancelled", s.uploadFails { throw IOException("Cancelled") })
            assertEquals(1, s.sessions.get())
        }
    }

    @Test
    fun aCancelledUploadIsNotRetried() = FakeFtps().use { s ->
        val cancel = UploadCancel()
        val client = FtpsClient("127.0.0.1", "u", "p", s.port, cancel)
        assertThrows(UploadCancelledException::class.java) { client.upload(file(), "a.3mf") { cancel.cancel() } }
        assertEquals(1, s.sessions.get())
        assertTrue(s.clientClosed.await(5, TimeUnit.SECONDS))
        assertThrows(UploadCancelledException::class.java) { client.upload(file(), "a.3mf") {} }
        assertEquals("no connection for an upload cancelled before", 1, s.sessions.get())
    }

    @Test
    fun aRefusedLoginClosesTheConnection() = FakeFtps(passReply = "530 no").use { s ->
        assertTrue(s.uploadFails().startsWith("Login refused"))
        assertEquals(1, s.sessions.get())
        assertTrue(s.clientClosed.await(5, TimeUnit.SECONDS))
    }

    /** The name can come from a downloaded model; after a line break it would be a command to the printer. */
    @Test
    fun aNameWithALineBreakIsNotSent() = FakeFtps().use { s ->
        assertThrows(IOException::class.java) { FtpsClient("127.0.0.1", "u", "p", s.port).upload(file(), "a\r\nDELE b.3mf") {} }
        assertEquals(emptyList<String>(), s.commands.filter { it.startsWith("STOR") || it.startsWith("DELE") })
    }
}
