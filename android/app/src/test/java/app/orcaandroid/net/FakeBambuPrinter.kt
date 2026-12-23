package app.orcaandroid.net

import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.nio.file.Files
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import org.json.JSONObject

/** A Bambu printer's MQTT broker on localhost, with a certificate made for the test run. */
internal class FakeBambuPrinter(private val onRequest: FakeBambuPrinter.(JSONObject) -> Unit = {}) : AutoCloseable {
    private val server = context.serverSocketFactory.createServerSocket(0, 5, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
    private val clients = CopyOnWriteArrayList<SSLSocket>()
    val port get() = server.localPort
    val connects = AtomicInteger()

    init {
        thread(isDaemon = true) {
            runCatching { while (true) (server.accept() as SSLSocket).let { s -> thread(isDaemon = true) { runCatching { serve(s) } } } }
        }
    }

    private fun serve(s: SSLSocket) {
        val input = DataInputStream(s.inputStream)
        while (true) {
            val type = input.readUnsignedByte() and 0xF0
            var length = 0
            var shift = 0
            while (true) {
                val b = input.readUnsignedByte()
                length = length or ((b and 0x7F) shl shift)
                shift += 7
                if (b and 0x80 == 0) break
            }
            val body = ByteArray(length).also { input.readFully(it) }
            when (type) {
                0x10 -> { connects.incrementAndGet(); clients += s; write(s.outputStream, byteArrayOf(0x20, 2, 0, 0)) }
                0x80 -> write(s.outputStream, byteArrayOf(0x90.toByte(), 3, body[0], body[1], 0))
                0xC0 -> write(s.outputStream, byteArrayOf(0xD0.toByte(), 0))
                0x30 -> {
                    val topic = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                    onRequest(JSONObject(String(body, 2 + topic, body.size - 2 - topic)))
                }
            }
        }
    }

    private fun write(out: OutputStream, b: ByteArray) = synchronized(this) { out.write(b); out.flush() }

    /** Publishes one report to every connected client. */
    fun report(json: String) {
        val topic = "device/TEST/report".toByteArray()
        val body = byteArrayOf(0, topic.size.toByte()) + topic + json.toByteArray()
        val len = ArrayList<Byte>()
        var x = body.size
        do { val d = x % 128; x /= 128; len += (if (x > 0) d or 0x80 else d).toByte() } while (x > 0)
        clients.forEach { c -> runCatching { write(c.outputStream, byteArrayOf(0x30) + len.toByteArray() + body) } }
    }

    /** The answer to "pushall": a report with enough keys to count as a full one. */
    fun fullReport(state: String, file: String = "") =
        report(JSONObject().put("print", JSONObject().put("command", "push_status").put("gcode_state", state).put("subtask_name", file).apply { repeat(25) { put("k$it", it) } }).toString())

    /** Drops every connection, as a printer restart or a Wi-Fi change does. */
    fun drop() { clients.forEach { runCatching { it.close() } }; clients.clear() }

    fun host(replyMs: Long = 5_000, confirmMs: Long = 15_000) =
        BambuHost(PrinterConnection(HostType.BAMBU, "127.0.0.1", "x", serial = "TEST"), port, replyMs, confirmMs)

    override fun close() { runCatching { server.close() }; drop() }

    companion object {
        /** Also used by [FtpsClientTest]. */
        val context: SSLContext by lazy {
            val dir = Files.createTempDirectory("orca-tls").toFile()
            val store = File(dir, "test.p12")
            val pass = "for-tests"
            val log = File(dir, "keytool.log")
            val rc = ProcessBuilder(File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "t", "-keyalg", "RSA",
                "-dname", "CN=test", "-storetype", "PKCS12", "-keystore", store.path, "-storepass", pass)
                .redirectErrorStream(true).redirectOutput(log).start().waitFor()
            check(rc == 0) { log.readText() }
            val ks = KeyStore.getInstance("PKCS12").apply { store.inputStream().use { load(it, pass.toCharArray()) } }
            dir.deleteRecursively()
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, pass.toCharArray()) }
            SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
        }
    }
}
