package app.orcaandroid.net

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * The loopback redirect target of Orca Cloud's browser sign-in (Google, GitHub, ...), like the
 * desktop's HttpServer::auth_handle_request: the browser ends on
 * http://localhost:<port>/callback?code=...&orca_state=..., and the code goes to [onCode].
 *
 * Listens only on the loopback addresses (IPv4 and, where available, IPv6, since "localhost" may
 * resolve to either), on the first free port of [OrcaCloud.LOOPBACK_PORT] .. +2.
 *
 * Every app and every open web page can reach that port, so only a code that comes with the state of the running
 * sign-in ([state]) counts; anything else leaves the sign-in alone. Requests are never logged: they carry the code.
 */
internal class OrcaCloudLoopback(
    private val appPackage: String,
    private val state: () -> String? = OrcaCloud::signInState,
    private val onCode: (code: String, state: String) -> Unit,
) : Closeable {
    private val sockets = mutableListOf<ServerSocket>()
    val port: Int

    init {
        var bound = 0
        for (p in OrcaCloud.LOOPBACK_PORT..OrcaCloud.LOOPBACK_PORT + 2) {
            val v4 = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), p)) } }.getOrNull()
                ?: continue
            sockets += v4
            runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByName("::1"), p)) } }
                .onSuccess { sockets += it }
            bound = p
            break
        }
        if (bound == 0) throw IOException("No free local port for the Orca Cloud sign-in")
        port = bound
        sockets.forEach { s -> thread(name = "OrcaCloudLoopback", isDaemon = true) { serve(s) } }
    }

    private fun serve(server: ServerSocket) {
        while (!server.isClosed) {
            val socket = runCatching { server.accept() }.getOrNull() ?: break
            runCatching { socket.use(::handle) }
        }
    }

    private fun handle(socket: Socket) {
        val head = readHead(socket) ?: return
        val out = socket.getOutputStream()
        val callback = orcaCallback(head)
        if (callback == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val ok = callback.code.isNotEmpty() && callback.state == state()
        // Back to the app: an intent link to the manifest's BROWSABLE "orcastudio-android://signed-in" filter, pinned to
        // this package so a debug build next to a release one doesn't ask which (the activity is singleTask).
        val back = "intent://signed-in#Intent;scheme=${OrcaCloud.RETURN_SCHEME};package=$appPackage;end"
        val html = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            |<style>body{font-family:sans-serif;margin:32px;}a{display:inline-block;padding:10px 16px;margin-top:12px;background:#009688;color:#fff;text-decoration:none;border-radius:6px;}</style>
            |</head><body><h2>${if (ok) "Authentication complete" else "Authentication failed"}</h2>
            |<p>${if (ok) "You can return to OrcaStudio-Android." else "Something went wrong. Please return to OrcaStudio-Android and try again."}</p>
            |<a href="$back">Return to OrcaStudio-Android</a></body></html>""".trimMargin()
        val body = html.toByteArray()
        // A browser that is gone before it has the page does not undo the sign-in.
        runCatching {
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
            out.write(body)
            out.flush()
        }
        if (ok) onCode(callback.code, callback.state)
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

    override fun close() {
        sockets.forEach { runCatching { it.close() } }
    }

    private companion object {
        const val MAX_HEAD = 32 * 1024
    }
}

/** What a request to the callback address carries, "" for what is missing. */
internal class OrcaCallback(val code: String, val state: String)

/** The callback in a browser request ([head]: request line and headers), or null when it asks for another address. */
internal fun orcaCallback(head: String): OrcaCallback? {
    val target = head.substringBefore("\r\n").split(' ').getOrNull(1)?.substringBefore('#') ?: return null
    if (target.substringBefore('?') != OrcaCloud.LOOPBACK_PATH) return null
    val query = target.substringAfter('?', "").split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }
    fun value(name: String) = query.firstOrNull { it.first == name }?.let { runCatching { URLDecoder.decode(it.second, "UTF-8") }.getOrNull() }
    return OrcaCallback(value("code").orEmpty(), value("orca_state") ?: value("state").orEmpty())
}
