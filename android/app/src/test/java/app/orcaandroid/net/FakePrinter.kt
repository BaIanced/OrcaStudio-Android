package app.orcaandroid.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.After

/** HTTP and WebSocket servers on localhost for the tests of the printer protocols. */
abstract class FakePrinter {
    private val open = mutableListOf<AutoCloseable>()

    @After
    fun stop() = open.forEach { runCatching { it.close() } }

    protected class Peer(private val socket: Socket) {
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
    protected fun webSocket(serve: Peer.(connection: Int) -> Unit): Int {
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

    protected fun HttpExchange.reply(code: Int, body: String) {
        val b = body.toByteArray()
        sendResponseHeaders(code, b.size.toLong())
        responseBody.write(b)
    }

    protected fun http(vararg routes: Pair<String, (HttpExchange) -> Unit>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.executor = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        routes.forEach { (path, h) -> s.createContext(path) { ex -> try { h(ex) } finally { ex.close() } } }
        s.start()
        open += AutoCloseable { s.stop(0) }
        return "http://127.0.0.1:${s.address.port}"
    }

    protected fun closedPort(): Int = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

    protected fun tempGcode(): File = File.createTempFile("orca", ".gcode").apply { writeText("G28\n"); deleteOnExit() }

    protected fun failure(block: () -> Unit): Throwable = runCatching(block).exceptionOrNull() ?: throw AssertionError("expected an error")
}
