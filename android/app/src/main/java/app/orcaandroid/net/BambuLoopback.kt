package app.orcaandroid.net

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Where the system browser ends a Bambu sign-in (Google, Apple, Facebook, ...), like the desktop's
 * HttpServer::auth_handle_request: http://localhost:<port>/?ticket=...&redirect_url=<Bambu's result page>.
 * One ticket goes to [onTicket], then the server closes; it also closes after [timeoutMs] ([onTimeout]) and
 * on [close]. Both callbacks come on the server's thread. Requests are never logged: they carry the ticket.
 *
 * Bambu's page accepts only a bare "http://localhost:<port>" as the target, so the request cannot carry a state value
 * of ours. What ties it to this sign-in is a random port that is open only while the sign-in runs, and [bambuTicket]'s
 * checks. Another app on this device that finds the port could still hand in a ticket of its own account.
 */
internal class BambuLoopback(
    private val isBambu: (url: String) -> Boolean,
    private val page: (ok: Boolean) -> String,
    private val timeoutMs: Long = 10 * 60_000L,
    private val onTicket: (String) -> Unit,
    private val onTimeout: () -> Unit,
) : Closeable {
    private val server = ServerSocket()
    private val finished = AtomicBoolean()
    @Volatile private var deadline = 0L
    val port: Int

    init {
        try {
            server.bind(InetSocketAddress(InetAddress.getByAddress("localhost", byteArrayOf(127, 0, 0, 1)), 0))
        } catch (e: IOException) {
            server.close()
            throw e
        }
        port = server.localPort
        extend()
        thread(name = "BambuLoopback", isDaemon = true) { serve() }
    }

    val isOpen get() = !finished.get()

    /** The full wait again, for another try in the same sign-in. */
    fun extend() {
        deadline = System.nanoTime() + timeoutMs * 1_000_000
    }

    private fun serve() {
        while (isOpen) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) {
                if (finish()) onTimeout()
                return
            }
            val socket = try {
                server.soTimeout = left.coerceIn(1, 60_000).toInt()
                server.accept()
            } catch (e: SocketTimeoutException) {
                continue
            } catch (e: IOException) {
                finish()
                return
            }
            val ticket = runCatching { socket.use(::handle) }.getOrNull() ?: continue
            if (finish()) onTicket(ticket)
            return
        }
    }

    /** Answers one request; its ticket if it was the sign-in's result. */
    private fun handle(socket: Socket): String? {
        val ticket = readHead(socket)?.let { bambuTicket(it, port, isBambu) }
        val body = page(ticket != null).toByteArray()
        // A browser that is gone before it has the page does not undo the sign-in.
        runCatching {
            socket.getOutputStream().apply {
                write(("HTTP/1.1 ${if (ticket != null) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
                    "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").toByteArray())
                write(body)
                flush()
            }
        }
        return ticket
    }

    /** The request line and headers; null if they are too long or too slow (a browser's idle spare connection). */
    private fun readHead(socket: Socket): String? {
        val end = System.nanoTime() + 5_000_000_000
        socket.soTimeout = 2_000
        val input = socket.getInputStream().buffered()
        val head = StringBuilder()
        while (head.length < MAX_HEAD && System.nanoTime() < end) {
            val c = input.read()
            if (c < 0) return null
            head.append(c.toChar())
            if (c == '\n'.code && head.endsWith("\r\n\r\n")) return head.toString()
        }
        return null
    }

    /** True for the one caller that ends the wait. */
    private fun finish(): Boolean {
        val first = finished.compareAndSet(false, true)
        runCatching { server.close() }
        return first
    }

    override fun close() {
        finish()
    }

    private companion object {
        const val MAX_HEAD = 32 * 1024
    }
}

/**
 * The ticket in a browser request ([head]: request line and headers) to the loopback server on [port]; null unless it
 * is what Bambu's callback page sends: a page navigation to "/" on this very address with one ticket and a result page
 * of Bambu's own ([isBambu]).
 */
internal fun bambuTicket(head: String, port: Int, isBambu: (url: String) -> Boolean): String? {
    val lines = head.split("\r\n")
    val request = lines[0].split(' ')
    if (request.size != 3 || request[0] != "GET") return null
    val headers = lines.drop(1).filter { ':' in it }.map { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
    fun header(name: String) = headers.filter { it.first == name }.map { it.second }
    if (header("host").singleOrNull()?.lowercase() !in listOf("localhost:$port", "127.0.0.1:$port")) return null
    // Sent by current browsers: keeps out images, scripts, fetches and (hidden) frames of any other open page.
    if (header("sec-fetch-mode").any { it != "navigate" }) return null
    if (header("sec-fetch-dest").any { it != "document" }) return null
    val target = request[1]
    if (target.substringBefore('?') != "/") return null
    val query = target.substringAfter('?', "").split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }
    fun value(name: String) = query.filter { it.first == name }.singleOrNull()
        ?.let { runCatching { URLDecoder.decode(it.second, "UTF-8") }.getOrNull() }
    if (value("redirect_url")?.let(isBambu) != true) return null
    return value("ticket")?.takeIf { t -> t.isNotBlank() && t.length <= 8192 && t.none { it.isISOControl() } }
}

/** The page the browser shows at the end, with a link [back] to the app. */
internal fun bambuReturnPage(title: String, text: String, link: String, back: String): String =
    """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    |<style>body{font-family:sans-serif;margin:32px;}a{display:inline-block;padding:10px 16px;margin-top:12px;background:#009688;color:#fff;text-decoration:none;border-radius:6px;}</style>
    |</head><body><h2>$title</h2><p>$text</p><a href="$back">$link</a></body></html>""".trimMargin()
