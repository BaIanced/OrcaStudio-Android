package app.orcaandroid.net

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * One RTSP session (RFC 2326) for a live H.264 track, with the pictures interleaved on the same connection.
 * [url] carries no user name or password. Works on plain streams, so it runs without Android.
 */
internal class RtspClient(
    input: InputStream,
    private val output: OutputStream,
    private val url: String,
    private val user: String,
    private val password: String,
    private val encrypted: Boolean = true,
) {
    /** The server answered a request with an error [status]; 401 = it refused the access code. */
    class StatusException(val status: Int) : IOException("RTSP status $status")

    private class Response(val status: Int, val headers: List<Pair<String, String>>, val body: String) {
        fun all(name: String) = headers.filter { it.first == name }.map { it.second }
        fun header(name: String) = all(name).firstOrNull()
    }

    private val input = BufferedInputStream(input, 64 * 1024)
    private val writeLock = Any()
    private var auth: RtspAuth? = null
    private var cseq = 0
    @Volatile private var session: String? = null
    @Volatile private var aggregate = url
    private var depacketizer: H264Depacketizer? = null

    /**
     * Starts the stream and passes on its pictures until the connection ends (always by an exception).
     * [onTrack] comes once, before any picture.
     */
    fun play(onTrack: (RtspTrack) -> Unit, onPicture: (AccessUnit) -> Unit): Nothing {
        val description = request("DESCRIBE", url, "Accept" to "application/sdp")
        val track = RtspTrack.parse(description.body) ?: throw IOException("No H.264 track")
        aggregate = description.header("content-base") ?: description.header("content-location") ?: url
        onTrack(track)
        depacketizer = H264Depacketizer(track.payloadType, track.clockRate, onPicture)

        val setup = request("SETUP", trackUrl(track.control), "Transport" to "RTP/AVP/TCP;unicast;interleaved=0-1")
        val id = setup.header("session") ?: throw IOException("No RTSP session")
        session = id.substringBefore(';').trim()
        val timeout = Regex("timeout\\s*=\\s*(\\d+)").find(id)?.groupValues?.get(1)?.toLongOrNull() ?: 60
        request("PLAY", aggregate, "Range" to "npt=0.000-")

        val interval = timeout.coerceIn(2, 120) * 1_000_000_000L / 2
        var next = System.nanoTime() + interval
        while (true) {
            val answer = read()
            // A new nonce for the requests that follow.
            if (answer?.status == 401) challenge(answer)?.let { auth = it }
            // Without a request now and then the server ends the session.
            if (System.nanoTime() - next >= 0) {
                send("OPTIONS", aggregate)
                next = System.nanoTime() + interval
            }
        }
    }

    /** Tells the server the session is over; safe from another thread, before the connection is closed. */
    fun teardown() {
        if (session != null) send("TEARDOWN", aggregate)
        session = null
    }

    private fun trackUrl(control: String): String = when {
        control.isEmpty() || control == "*" -> aggregate
        control.startsWith("rtsp://", true) || control.startsWith("rtsps://", true) -> control
        else -> aggregate.trimEnd('/') + "/" + control.trimStart('/')
    }

    /** Sends a request and returns its answer; one more try when the server asks for (new) credentials. */
    private fun request(method: String, uri: String, vararg headers: Pair<String, String>): Response {
        var answer = answerTo(send(method, uri, *headers))
        if (answer.status == 401) {
            auth = challenge(answer) ?: throw StatusException(401)
            answer = answerTo(send(method, uri, *headers))
        }
        if (answer.status !in 200..299) throw StatusException(answer.status)
        return answer
    }

    private fun answerTo(number: Int): Response {
        while (true) {
            val answer = read() ?: continue
            val cseq = answer.header("cseq")?.toIntOrNull()
            if (cseq == null || cseq == number) return answer
        }
    }

    private fun challenge(answer: Response) = RtspAuth.of(answer.all("www-authenticate"), user, password, encrypted)

    private fun send(method: String, uri: String, vararg headers: Pair<String, String>): Int = synchronized(writeLock) {
        val number = ++cseq
        val text = buildString {
            append("$method $uri RTSP/1.0\r\nCSeq: $number\r\nUser-Agent: OrcaStudio\r\n")
            auth?.let { append("Authorization: ${it.header(method, uri)}\r\n") }
            session?.let { append("Session: $it\r\n") }
            headers.forEach { (k, v) -> append("$k: $v\r\n") }
            append("\r\n")
        }
        output.write(text.toByteArray())
        output.flush()
        number
    }

    /** Reads one RTP or RTCP packet (null), or one answer. */
    private fun read(): Response? {
        var first = byte()
        while (first == '\r'.code || first == '\n'.code) first = byte()
        if (first == '$'.code) {
            val channel = byte()
            val high = byte()
            val packet = bytes((high shl 8) or byte())
            if (channel == 0) depacketizer?.packet(packet)
            return null
        }
        val status = line(first)
        val headers = ArrayList<Pair<String, String>>()
        while (true) {
            val l = line(byte())
            if (l.isEmpty()) break
            if (headers.size >= 100) throw IOException("Bad RTSP answer")
            headers += l.substringBefore(':').trim().lowercase() to l.substringAfter(':', "").trim()
        }
        val length = headers.firstOrNull { it.first == "content-length" }?.second?.toIntOrNull() ?: 0
        if (length !in 0..256 * 1024) throw IOException("Bad RTSP answer")
        val body = String(bytes(length))
        // Anything else is a request from the server, which nothing here depends on.
        if (!status.startsWith("RTSP/")) return null
        return Response(status.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Bad RTSP answer"), headers, body)
    }

    private fun byte(): Int = input.read().also { if (it < 0) throw EOFException() }

    private fun bytes(n: Int): ByteArray {
        val out = ByteArray(n)
        var at = 0
        while (at < n) {
            val r = input.read(out, at, n - at)
            if (r < 0) throw EOFException()
            at += r
        }
        return out
    }

    /** The rest of a line that starts with [first], without its line end. */
    private fun line(first: Int): String {
        val out = ByteArrayOutputStream()
        var c = first
        while (c != '\n'.code) {
            if (out.size() > 8192) throw IOException("Bad RTSP answer")
            out.write(c)
            c = byte()
        }
        return out.toString("UTF-8").trimEnd('\r')
    }
}
