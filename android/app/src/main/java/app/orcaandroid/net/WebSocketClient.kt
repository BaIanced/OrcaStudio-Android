package app.orcaandroid.net

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Minimal blocking WebSocket client (RFC 6455) over plain TCP for short exchanges with a printer in the LAN: text messages out,
 * messages of at most [maxMessage] bytes in. One thread uses it; [abort] may come from another.
 */
internal class WebSocketClient(private val host: String, private val port: Int, private val maxMessage: Int = 4 * 1024 * 1024) {
    private val socket = Socket()
    private val random = SecureRandom()
    private lateinit var input: InputStream
    private var closeSent = false

    /** Opens the connection to [path]; the TCP connect and the handshake get [timeoutMs] each. */
    fun connect(timeoutMs: Int, path: String = "/") {
        try {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.tcpNoDelay = true
            input = socket.getInputStream().buffered()
            val key = Base64.getEncoder().encodeToString(ByteArray(16).also(random::nextBytes))
            socket.getOutputStream().write(
                ("GET $path HTTP/1.1\r\nHost: $host:$port\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                    "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
            val lines = readHead(deadline(timeoutMs)).split("\r\n")
            if (lines[0].split(' ').getOrNull(1) != "101") throw IOException("No WebSocket at this address (${lines[0].take(80)})")
            val accept = lines.firstOrNull { it.startsWith("Sec-WebSocket-Accept:", ignoreCase = true) }?.substringAfter(':')?.trim()
            if (accept != acceptFor(key)) throw IOException("Wrong WebSocket handshake reply")
        } catch (e: Throwable) {
            abort()
            throw e
        }
    }

    fun send(text: String) = write(TEXT, text.toByteArray())

    /**
     * The next message, or null when [deadline] ([System.nanoTime]) passes first; the connection is then only good for [abort] or
     * [close], since part of a message may have been read. Throws [EOFException] once the printer closed the connection.
     */
    fun receive(deadline: Long): String? = try {
        nextMessage(deadline)
    } catch (_: SocketTimeoutException) {
        null
    }

    /** Says goodbye, waits at most [timeoutMs] for the printer's answer and closes. Never throws. */
    fun close(timeoutMs: Int) {
        try {
            if (!closeSent) writeClose()
            val until = deadline(timeoutMs)
            while (receive(until) != null) Unit
        } catch (_: IOException) {
            // Closed already.
        } finally {
            abort()
        }
    }

    /** Closes the connection at once; a blocked call on another thread then throws. */
    fun abort() { runCatching { socket.close() } }

    private fun nextMessage(deadline: Long): String {
        val message = ByteArrayOutputStream()
        var started = false
        while (true) {
            val head = readFully(2, deadline)
            val first = head[0].toInt()
            val opcode = first and 0x0F
            val fin = first and 0x80 != 0
            if (first and 0x70 != 0 || head[1].toInt() and 0x80 != 0) throw IOException("Invalid WebSocket frame")
            var length = (head[1].toInt() and 0x7F).toLong()
            if (length == 126L) length = number(readFully(2, deadline))
            else if (length == 127L) length = number(readFully(8, deadline))
            if (opcode >= CLOSE) {
                if (length > 125 || !fin) throw IOException("Invalid WebSocket frame")
                val body = readFully(length.toInt(), deadline)
                when (opcode) {
                    PING -> write(PONG, body)
                    CLOSE -> {
                        if (!closeSent) runCatching { writeClose() }
                        throw EOFException("The printer closed the connection")
                    }
                }
                continue
            }
            if (opcode > BINARY || (opcode == CONTINUATION) != started) throw IOException("Invalid WebSocket frame")
            // A negative length: the top bit of the 64-bit form is set.
            if (length < 0 || length > maxMessage - message.size()) throw IOException("The printer's message is too large")
            message.write(readFully(length.toInt(), deadline))
            started = true
            if (fin) return message.toString("UTF-8")
        }
    }

    private fun writeClose() {
        closeSent = true
        write(CLOSE, byteArrayOf((NORMAL_CLOSURE shr 8).toByte(), NORMAL_CLOSURE.toByte()))
    }

    /** One final frame, masked as a client has to. */
    private fun write(opcode: Int, body: ByteArray) {
        val mask = ByteArray(4).also(random::nextBytes)
        val frame = ByteArrayOutputStream(body.size + 14)
        frame.write(0x80 or opcode)
        when {
            body.size < 126 -> frame.write(0x80 or body.size)
            body.size < 65536 -> { frame.write(0x80 or 126); for (s in 8 downTo 0 step 8) frame.write(body.size shr s) }
            else -> { frame.write(0x80 or 127); for (s in 56 downTo 0 step 8) frame.write((body.size.toLong() shr s).toInt()) }
        }
        frame.write(mask)
        body.forEachIndexed { i, b -> frame.write(b.toInt() xor mask[i % 4].toInt()) }
        // In one write, so a printer that reads once per message gets all of it.
        socket.getOutputStream().write(frame.toByteArray())
    }

    private fun readHead(deadline: Long): String {
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            if (head.length >= MAX_HEAD) throw IOException("Wrong WebSocket handshake reply")
            head.append((readFully(1, deadline)[0].toInt() and 0xFF).toChar())
        }
        return head.toString()
    }

    private fun readFully(count: Int, deadline: Long): ByteArray {
        val out = ByteArray(count)
        var have = 0
        while (have < count) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) throw SocketTimeoutException("timeout")
            socket.soTimeout = left.toInt()
            val n = input.read(out, have, count - have)
            if (n < 0) throw EOFException("The printer closed the connection")
            have += n
        }
        return out
    }

    private fun number(b: ByteArray) = b.fold(0L) { n, x -> (n shl 8) or (x.toLong() and 0xFF) }

    companion object {
        private const val CONTINUATION = 0
        private const val TEXT = 1
        private const val BINARY = 2
        private const val CLOSE = 8
        private const val PING = 9
        private const val PONG = 10
        private const val NORMAL_CLOSURE = 1000
        private const val MAX_HEAD = 16 * 1024

        fun deadline(ms: Int) = System.nanoTime() + ms * 1_000_000L

        fun acceptFor(key: String): String =
            Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
    }
}
