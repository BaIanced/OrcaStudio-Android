package app.orcaandroid.ai

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID

/**
 * A small MCP server (Streamable HTTP, JSON replies only, no SSE) for AI clients: one endpoint
 * `POST /mcp` carrying JSON-RPC 2.0. It listens on TCP 127.0.0.1 (all interfaces when opted in, for
 * Wi-Fi) and on the abstract socket [SOCKET_NAME] for `adb forward tcp:8765 localabstract:...` (a TCP
 * forward loops on WSA, which routes Android's loopback to Windows). Every request needs `Authorization: Bearer
 * <token>`; requests from a browser (with an `Origin` header) are refused. See `docs/mcp-tool-layer.md`.
 */
class McpServer(private val port: Int, private val token: () -> String, private val tools: McpTools) {
    private var socket: ServerSocket? = null
    private var local: LocalServerSocket? = null
    private var job: Job? = null
    /** Sessions issued by `initialize`; a request naming another one gets 404 so the client starts over. */
    private val sessions = SessionIds(MAX_SESSIONS)

    val running get() = socket?.isClosed == false

    /** Starts listening (on all interfaces with [lan]); throws when the port can't be bound. */
    @Synchronized
    fun start(scope: CoroutineScope, lan: Boolean) {
        if (running) return
        val s = ServerSocket().apply {
            reuseAddress = true
            bind(if (lan) java.net.InetSocketAddress(port) else java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 8)
        }
        socket = s
        val tcpGate = ConnectionGate(MAX_CONNECTIONS, MAX_WAITING)
        val adbGate = ConnectionGate(MAX_CONNECTIONS, MAX_WAITING)
        val l = runCatching { LocalServerSocket(SOCKET_NAME) }.onFailure { Log.w(TAG, "no abstract socket", it) }.getOrNull()
        local = l
        socketFailed.value = l == null
        job = scope.launch(Dispatchers.IO) {
            launch {
                while (isActive && !s.isClosed) {
                    val client = runCatching { s.accept() }.getOrElse { e ->
                        if (!s.isClosed) { Log.w(TAG, "accept failed", e); delay(ACCEPT_RETRY) }
                        null
                    } ?: continue
                    tcpGate.submit(this, { runCatching { client.close() } }) {
                        runCatching { client.soTimeout = TIMEOUT; handle(client.getInputStream(), client.getOutputStream(), client.inetAddress.hostAddress.orEmpty()) }
                            .onFailure { Log.w(TAG, "request failed", it) }
                    }
                }
            }
            if (l != null) launch {
                while (isActive && local === l) {
                    val client = runCatching { l.accept() }.getOrElse { e ->
                        if (local === l) { Log.w(TAG, "adb accept failed", e); delay(ACCEPT_RETRY) }
                        null
                    } ?: continue
                    if (local !== l) { runCatching { client.close() }; break }
                    if (!allowedPeer(client)) {
                        Log.w(TAG, "refused an adb socket connection")
                        runCatching { client.close() }
                        continue
                    }
                    adbGate.submit(this, { runCatching { client.close() } }) {
                        runCatching { client.soTimeout = TIMEOUT; handle(client.inputStream, client.outputStream, "adb") }
                            .onFailure { Log.w(TAG, "request failed", it) }
                    }
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        // Closing doesn't wake a blocked LocalServerSocket.accept(): connect once so the loop sees it's stopped.
        local?.let { l ->
            local = null
            runCatching { LocalSocket().use { it.connect(LocalSocketAddress(SOCKET_NAME)) } }
            runCatching { l.close() }
        }
        job?.cancel()
        job = null
        sessions.clear()
        socketFailed.value = false
    }

    /** The abstract socket is open to every app: only adbd (root or shell) and this app may use it. */
    private fun allowedPeer(client: LocalSocket): Boolean = runCatching {
        val uid = client.peerCredentials.uid
        uid == 0 || uid == android.os.Process.SHELL_UID || uid == android.os.Process.myUid()
    }.getOrDefault(false)

    // --- HTTP ---------------------------------------------------------------------------------------

    private class Reply(val code: Int, val body: String = "", val headers: Map<String, String> = emptyMap())

    private suspend fun handle(socketInput: InputStream, output: OutputStream, peer: String) {
        val input = DeadlineInputStream(socketInput, RECEIVE_TIMEOUT)
        val head = readHead(input) ?: return write(output, badRequest())
        // Path, Origin and token are settled before any of the body is read.
        val refused = refusal(head, token) { it in sessions }
        if (refused == null && tooLong(head, MAX_BODY)) {
            write(output, Reply(413, error(null, -32600, "Request over ${MAX_BODY shr 20} MB; send less at once (mesh_add: split the model into smaller meshes)")))
            // Closing with the rest unread would reset the connection before the caller has read why.
            return drainBody(input, head, MAX_DRAIN)
        }
        val body = if (refused == null) readBody(input, head, MAX_BODY) ?: return write(output, badRequest()) else null
        val reply = if (body != null) route(body) else reply(refused!!)
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "${head.method} ${head.path} from $peer -> ${reply.code}")
        write(output, reply)
        if (refused != null) drainBody(input, head)
    }

    private fun badRequest() = Reply(400, error(null, -32700, "Bad HTTP request"))

    private fun reply(refused: McpRefusal) = Reply(refused.code, when (refused) {
        McpRefusal.BROWSER -> error(null, -32600, "Browser requests are not allowed")
        McpRefusal.TOKEN -> error(null, -32600, "Missing or wrong bearer token (see the app's Settings > AI tools)")
        McpRefusal.SESSION -> error(null, -32001, "Unknown session; initialize again")
        McpRefusal.NOT_FOUND, McpRefusal.METHOD -> ""
    }, when (refused) {
        McpRefusal.TOKEN -> mapOf("WWW-Authenticate" to "Bearer")
        McpRefusal.METHOD -> mapOf("Allow" to "POST")
        else -> emptyMap()
    })

    private suspend fun route(body: ByteArray): Reply {
        val msg = runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrNull()
            ?: return Reply(400, error(null, -32700, "Parse error"))
        // Notifications and responses from the client get no reply.
        if (!msg.has("id") || !msg.has("method")) return Reply(202)
        val id = msg.get("id")
        val method = msg.optString("method")
        val params = msg.optJSONObject("params") ?: JSONObject()
        return when (method) {
            "initialize" -> {
                val sid = UUID.randomUUID().toString()
                sessions.add(sid)
                Reply(200, result(id, initialize(params)), mapOf("Mcp-Session-Id" to sid))
            }
            "ping" -> Reply(200, result(id, JSONObject()))
            "tools/list" -> Reply(200, result(id, JSONObject().put("tools", tools.list())))
            "tools/call" -> Reply(200, result(id, tools.call(params.optString("name"), params.optJSONObject("arguments") ?: JSONObject())))
            else -> Reply(200, error(id, -32601, "Method not found: $method"))
        }
    }

    private fun initialize(params: JSONObject): JSONObject {
        val asked = params.optString("protocolVersion")
        return JSONObject()
            .put("protocolVersion", if (asked in VERSIONS) asked else VERSIONS.first())
            .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
            .put("serverInfo", JSONObject().put("name", "orcastudio-android").put("version", app.orcaandroid.BuildConfig.VERSION_NAME))
            .put("instructions", McpTools.INSTRUCTIONS)
    }

    private fun result(id: Any, result: JSONObject) = JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString()

    private fun error(id: Any?, code: Int, message: String) = JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL)
        .put("error", JSONObject().put("code", code).put("message", message)).toString()

    private fun write(output: OutputStream, reply: Reply) {
        val body = reply.body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ${reply.code} ${REASONS[reply.code] ?: "Status"}\r\n")
            if (body.isNotEmpty()) append("Content-Type: application/json\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n")
            reply.headers.forEach { (k, v) -> append("$k: $v\r\n") }
            append("\r\n")
        }
        output.apply {
            write(head.toByteArray(Charsets.ISO_8859_1))
            write(body)
            flush()
        }
    }

    companion object {
        /** The running server has no [SOCKET_NAME] socket: another app may hold the name (shown in Settings). */
        val socketFailed = MutableStateFlow(false)
        private const val TAG = "OrcaMcp"
        /** Abstract unix socket for `adb forward tcp:8765 localabstract:orcastudio_mcp`. */
        const val SOCKET_NAME = "orcastudio_mcp"
        private const val TIMEOUT = 15_000
        /** Pause after a failed accept (out of file handles, say) before listening goes on. */
        private const val ACCEPT_RETRY = 500L
        private const val MAX_BODY = 4 shl 20
        /** How much of a too long request is still taken in after the reply. */
        private const val MAX_DRAIN = 64 shl 20
        /** For receiving one whole request; tool calls and replies are not timed. */
        private const val RECEIVE_TIMEOUT = 30_000L
        /** Per listener (TCP, adb socket). */
        private const val MAX_CONNECTIONS = 8
        private const val MAX_WAITING = 24
        /** Clients that never said goodbye are forgotten beyond this; one of them then initializes again. */
        private const val MAX_SESSIONS = 64
        /** Newest first; an older client gets its own version back when we know it. */
        private val VERSIONS = listOf("2025-06-18", "2025-03-26", "2024-11-05")
        private val REASONS = mapOf(200 to "OK", 202 to "Accepted", 400 to "Bad Request", 401 to "Unauthorized",
            403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed", 413 to "Content Too Large")
    }
}
