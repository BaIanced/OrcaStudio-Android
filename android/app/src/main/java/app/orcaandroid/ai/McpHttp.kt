package app.orcaandroid.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/*
 * The parts of [McpServer] that run before a caller is known: reading a request in two steps (head, then
 * body only once path, Origin and token passed), a deadline for receiving it, and a connection limit.
 */

/** Request line and headers (names lower-cased). */
internal class McpHead(val method: String, val path: String, val headers: Map<String, String>)

/** Reads up to the empty line after the headers, and nothing of the body; null when malformed or too big. */
internal fun readHead(input: InputStream): McpHead? {
    val start = line(input) ?: return null
    val parts = start.split(' ')
    if (parts.size < 3) return null
    val headers = HashMap<String, String>()
    var lines = 0
    while (true) {
        val l = line(input) ?: return null
        if (l.isEmpty()) break
        if (++lines > 100) return null
        val colon = l.indexOf(':')
        if (colon > 0) headers[l.substring(0, colon).trim().lowercase()] = l.substring(colon + 1).trim()
    }
    return McpHead(parts[0].uppercase(), parts[1], headers)
}

/** Why a request is refused on its head alone, as an HTTP status. */
internal enum class McpRefusal(val code: Int) {
    NOT_FOUND(404), BROWSER(403), TOKEN(401), METHOD(405), SESSION(404)
}

internal fun refusal(head: McpHead, token: () -> String, knownSession: (String) -> Boolean): McpRefusal? {
    if (head.path.substringBefore('?') != "/mcp") return McpRefusal.NOT_FOUND
    if (head.headers.containsKey("origin")) return McpRefusal.BROWSER
    val auth = head.headers["authorization"].orEmpty()
    val given = auth.removePrefix("Bearer ").trim()
    if (!auth.startsWith("Bearer ") || !MessageDigest.isEqual(given.toByteArray(), token().toByteArray())) return McpRefusal.TOKEN
    if (head.method != "POST") return McpRefusal.METHOD
    val session = head.headers["mcp-session-id"]
    if (session != null && !knownSession(session)) return McpRefusal.SESSION
    return null
}

/** The body the head announces, in bytes; null when it doesn't say or is malformed. */
private fun McpHead.length(): Long? = headers["content-length"]?.toLongOrNull()

/** The announced body is over [max]: worth its own answer, as the caller can send less. */
internal fun tooLong(head: McpHead, max: Int): Boolean = (head.length() ?: 0) > max

/** The Content-Length body; null when chunked, too long or cut short. */
internal fun readBody(input: InputStream, head: McpHead, max: Int): ByteArray? {
    if (head.headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) return null
    val length = head.headers["content-length"]?.toIntOrNull() ?: 0
    if (length !in 0..max) return null
    val body = ByteArray(length)
    var off = 0
    while (off < length) {
        val n = input.read(body, off, length - off)
        if (n < 0) return null
        off += n
    }
    return body
}

/** Throws away what a refused caller sent (up to [max]), so closing the socket doesn't reset the reply. */
internal fun drainBody(input: InputStream, head: McpHead, max: Int = 64 shl 10) {
    var left = (head.length() ?: 0).coerceIn(0L, max.toLong()).toInt()
    val buf = ByteArray(4096)
    while (left > 0) {
        val n = input.read(buf, 0, minOf(left, buf.size))
        if (n < 0) return
        left -= n
    }
}

private fun line(input: InputStream): String? {
    val out = ByteArrayOutputStream()
    while (true) {
        val b = input.read()
        if (b < 0) return if (out.size() == 0) null else out.toString(Charsets.ISO_8859_1.name())
        if (b == '\n'.code) return out.toString(Charsets.ISO_8859_1.name()).trimEnd('\r')
        if (out.size() > 8192) return null
        out.write(b)
    }
}

/**
 * Fails reads once [millis] have passed since creation, however steadily the bytes trickle in. A read that
 * is already blocked ends with the socket's own timeout. Only receiving goes through this, not tool calls.
 */
internal class DeadlineInputStream(
    private val input: InputStream, millis: Long, private val now: () -> Long = System::nanoTime,
) : InputStream() {
    private val end = now() + millis * 1_000_000

    private fun check() {
        if (now() - end > 0) throw IOException("Request took too long")
    }

    override fun read(): Int {
        check()
        return input.read()
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        check()
        return input.read(b, off, len)
    }
}

/** The last [max] sessions that were used; a client whose id was dropped gets 404 and initializes again. */
internal class SessionIds(private val max: Int) {
    private val ids = object : LinkedHashMap<String, Unit>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>) = size > max
    }

    @Synchronized fun add(id: String) { ids[id] = Unit }

    /** Also counts as a use of [id] (containsKey would not). */
    @Synchronized operator fun contains(id: String): Boolean = ids[id] != null

    @Synchronized fun clear() = ids.clear()
}

/** Runs at most [active] connections at once; up to [waiting] more wait their turn, the rest are closed. */
internal class ConnectionGate(active: Int, private val waiting: Int) {
    private val permits = Semaphore(active)
    private val open = AtomicInteger()
    private val limit = active + waiting

    /** Never blocks the caller (the accept loop, which [McpServer.stop] has to be able to wake). */
    fun submit(scope: CoroutineScope, close: () -> Unit, serve: suspend () -> Unit) {
        if (open.incrementAndGet() > limit) {
            open.decrementAndGet()
            close()
            return
        }
        scope.launch { permits.withPermit { serve() } }.invokeOnCompletion {
            open.decrementAndGet()
            close()
        }
    }
}
