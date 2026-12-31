package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** A non-2xx answer; [challenge] is the `WWW-Authenticate` header of a 401. */
internal class HttpStatusException(val code: Int, message: String, val challenge: String? = null) : IOException(message)

/**
 * Minimal blocking HTTP helper shared by the HTTP-based hosts. Redirects are never followed
 * automatically (the JDK would re-send our key header to any host); GET follows redirects that stay on
 * the same host and port. With [asksWhy], for servers that refuse an upload from its head alone, see [refusal].
 */
internal class Http(private val headers: Map<String, String> = emptyMap(), private val digest: DigestAuth? = null, private val asksWhy: Boolean = false) {
    /** JWT for `Authorization: Bearer`, set by the host after a login. */
    @Volatile var bearer: String? = null

    val cancel = UploadCancel()

    /** The whole request of the last [multipart] or [raw] went out, so the printer may have the file even if no answer came. */
    @Volatile private var sentWhole = false

    /** Runs [upload], whose request with [start] also starts the print: without an answer to all of it the print may run, which is no plain failure. */
    fun <T> starting(start: Boolean, upload: () -> T): T = try {
        upload()
    } catch (e: IOException) {
        if (!start || !sentWhole || e is HttpStatusException) throw e
        throw NotConfirmedException("The file was sent, but the printer's answer did not come. Check on the printer whether it prints before you send it again.")
    }

    fun open(url: String, method: String = "GET"): HttpURLConnection = (URL(url).openConnection() as? HttpURLConnection
        // ftp:, file: and the like, e.g. from a camera list or a redirect.
        ?: throw IOException("Not an http or https address")).apply {
        requestMethod = method
        connectTimeout = 8_000
        readTimeout = 120_000
        instanceFollowRedirects = false
        doOutput = method != "GET" && method != "DELETE"
        if (digest?.hasChallenge == false) probeDigest(url)
        logins(method, url).forEach { (k, v) -> setRequestProperty(k, v) }
    }

    /** The headers of a request to [url] that hold the login. */
    private fun logins(method: String, url: String): Map<String, String> = headers +
        bearer?.let { mapOf("Authorization" to "Bearer $it") }.orEmpty() +
        digest?.takeIf { it.hasChallenge }?.let { mapOf("Authorization" to it.header(method, url)) }.orEmpty()

    /** Asks for the Digest challenge once (an unauthenticated GET of the API root). */
    private fun probeDigest(url: String) {
        val u = URL(url)
        val c = URL("${u.protocol}://${u.authority}/api/version").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 15_000
            c.instanceFollowRedirects = false
            if (c.responseCode == 401) digest?.learn(c.getHeaderField("WWW-Authenticate"))
        } catch (e: IOException) {
            // Nobody answers: the real request would only wait as long again.
            if (e is SocketTimeoutException || nobodyThere(e)) throw e
        } finally {
            c.disconnect()
        }
    }

    // Without any credential there is nothing to leak, so public downloads may follow redirects anywhere.
    private val hasCredentials get() = headers.isNotEmpty() || digest != null || bearer != null

    private fun <T> guarded(block: () -> T): T {
        try {
            return try {
                block()
            } catch (e: HttpStatusException) {
                // Stale or first Digest nonce: answer the new challenge once.
                if (e.code == 401 && digest != null && digest.learn(e.challenge)) block() else throw e
            }
        } catch (e: SocketTimeoutException) {
            // A ConnectException, so callers report an unreachable printer and not a broken reply.
            throw ConnectException("The printer did not answer in time (timeout)").apply { initCause(e) }
        } catch (e: IOException) {
            throw badAddress(e) ?: brokenOff(e) ?: e
        }
    }

    fun get(url: String): String = guarded { finish(follow(url)) }

    /** GET of a binary reply of at most [limit] bytes. */
    fun getBytes(url: String, limit: Int = MAX_SNAPSHOT): ByteArray = guarded {
        val c = follow(url) { readTimeout = 10_000 }
        val code = c.responseCode
        // finish() turns an error status into the usual exception.
        if (code !in 200..299) finish(c)
        try {
            val deadline = System.nanoTime() + 20_000_000_000L
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            c.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > limit) throw IOException("The camera picture is too large")
                    if (System.nanoTime() > deadline) throw IOException("The camera picture took too long")
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    /** Opens a GET and follows the redirects that may carry our credentials. */
    private fun follow(url: String, setup: HttpURLConnection.() -> Unit = {}): HttpURLConnection {
        var u = url
        var hops = 0
        while (true) {
            val c = open(u).apply(setup)
            val code = c.responseCode
            val loc = if (code in 301..308 && hops < 3) c.getHeaderField("Location")?.let { resolve(u, it) } else null
            if (loc != null && (!hasCredentials || sameOrigin(u, loc))) {
                c.disconnect()
                hops++
                u = loc
                continue
            }
            return c
        }
    }

    fun getJson(url: String): JSONObject {
        val body = get(url)
        return try {
            JSONObject(body)
        } catch (e: org.json.JSONException) {
            // Typically a web UI page instead of the API (wrong port or path).
            throw IOException("No printer API at ${shown(url)} (got a web page instead of data)")
        }
    }

    fun send(url: String, method: String, body: String = "", contentType: String = "application/json"): String = guarded {
        val c = open(url, method)
        if (method != "GET" && method != "DELETE") {
            c.setRequestProperty("Content-Type", contentType)
            val bytes = body.toByteArray()
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
        }
        finish(c)
    }

    /** Streams [file] as a multipart field [fileField] after the plain [fields]. */
    fun multipart(url: String, file: File, remoteName: String, fields: Map<String, String>, fileField: String = "file", onProgress: (Float) -> Unit): String = guarded {
        sentWhole = false
        val boundary = "----OrcaAndroid" + UUID.randomUUID().toString().replace("-", "")
        val head = buildString {
            for ((k, v) in fields) append("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
            append("--$boundary\r\nContent-Disposition: form-data; name=\"$fileField\"; filename=\"${plainName(remoteName)}\"\r\n")
            append("Content-Type: application/octet-stream\r\n\r\n")
        }.toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        val c = open(url, "POST")
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        c.setFixedLengthStreamingMode(head.size + file.length() + tail.size)
        // Once the whole request is out the printer may have the job already, so its answer tells and not the cancel.
        explained(url, "POST", mapOf("Content-Type" to "multipart/form-data; boundary=$boundary", "Content-Length" to "${head.size + file.length() + tail.size}")) {
            cancel.run(c::disconnect) {
                c.outputStream.use { out ->
                    out.write(head)
                    copyWithProgress(file, out) { cancel.check(); onProgress(it) }
                    cancel.check()
                    out.write(tail)
                }
                sentWhole = true
            }
        }
        finish(c)
    }

    /** Sends [file] as the raw request body. */
    fun raw(url: String, method: String, file: File, contentType: String, extraHeaders: Map<String, String> = emptyMap(), onProgress: (Float) -> Unit): String = guarded {
        sentWhole = false
        val c = open(url, method)
        c.setRequestProperty("Content-Type", contentType)
        extraHeaders.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.setFixedLengthStreamingMode(file.length())
        explained(url, method, extraHeaders + mapOf("Content-Type" to contentType, "Content-Length" to "${file.length()}")) {
            cancel.run(c::disconnect) {
                // Not after the last piece, see [multipart].
                c.outputStream.use { out -> cancel.check(); copyWithProgress(file, out) { if (it < 1f) cancel.check(); onProgress(it) } }
                sentWhole = true
            }
        }
        finish(c)
    }

    /** Runs [send], the body of an upload; when the connection breaks in it, the error is the server's own reason if it tells one. */
    private fun explained(url: String, method: String, head: Map<String, String>, send: () -> Unit) = try {
        send()
    } catch (e: IOException) {
        val connected = e !is UploadCancelledException && e !is SocketTimeoutException && e !is ConnectException && !nobodyThere(e)
        throw (if (asksWhy && connected) refusal(url, method, head) else null) ?: e
    }

    /**
     * Why the server broke off an upload. One that refuses it from its head alone (storage full, file too large, busy) answers and
     * closes, and Android's client can't read an answer once a write has failed. So the same head goes out once more, without the
     * file and without the wish to print it. Null when the server has nothing against it, or doesn't say so at once.
     */
    private fun refusal(url: String, method: String, head: Map<String, String>): HttpStatusException? = Socket().use { plain ->
        try {
            cancel.run(plain::close) {
                val u = URL(url)
                val host = u.host.trim('[', ']')
                val port = if (u.port != -1) u.port else u.defaultPort
                plain.connect(InetSocketAddress(host, port), WHY_MS)
                plain.soTimeout = WHY_MS
                val s = if (u.protocol != "https") plain else {
                    val tls = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory().createSocket(plain, host, port, true) as javax.net.ssl.SSLSocket
                    tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                    tls
                }
                val all = linkedMapOf("Host" to u.authority.substringAfterLast('@')) + logins(method, url) + head.filterKeys { it != "Print-After-Upload" } + mapOf("Connection" to "close")
                s.getOutputStream().run {
                    write(("$method ${u.file.ifEmpty { "/" }} HTTP/1.1\r\n" + all.entries.joinToString("") { (k, v) -> "$k: $v\r\n" } + "\r\n").toByteArray())
                    flush()
                }
                readRefusal(s.getInputStream().buffered())
            }
        } catch (e: UploadCancelledException) {
            throw e
        } catch (_: IOException) {
            null
        }
    }

    /** The error of an HTTP answer, or null when it is none; "100 Continue" and the like are passed over. */
    private fun readRefusal(input: java.io.InputStream): HttpStatusException? {
        val until = System.nanoTime() + WHY_MS * 1_000_000L
        fun line(): String {
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0 && out.size() == 0) throw java.io.EOFException()
                if (b < 0 || b == '\n'.code) return out.toString("ISO-8859-1").trimEnd('\r')
                if (out.size() > 8192 || System.nanoTime() > until) throw IOException("No HTTP answer")
                out.write(b)
            }
        }
        while (true) {
            val code = Regex("""HTTP/1\.[01] (\d{3}).*""").matchEntire(line())?.groupValues?.get(1)?.toInt() ?: return null
            val fields = HashMap<String, String>()
            while (true) line().ifEmpty { null }?.let { fields[it.substringBefore(':').trim().lowercase()] = it.substringAfter(':').trim() } ?: break
            if (code < 200) continue
            if (code < 300) return null
            val body = java.io.ByteArrayOutputStream()
            var left = fields["content-length"]?.toLongOrNull()?.coerceAtMost(MAX_ERROR_TEXT.toLong()) ?: MAX_ERROR_TEXT.toLong()
            // The reason may be there though the rest never comes.
            runCatching {
                while (left > 0 && System.nanoTime() < until) {
                    val b = input.read()
                    if (b < 0) break
                    body.write(b)
                    left--
                }
            }
            val chunked = fields["transfer-encoding"]?.equals("chunked", ignoreCase = true) == true
            val text = body.toString("UTF-8").let { if (chunked) unchunked(it) else it }.trim()
            val plain = text.takeIf { fields["content-type"].orEmpty().startsWith("text/plain") && it.isNotEmpty() && '\n' !in it }?.take(200)
            return statusError(code, text, fields["www-authenticate"], plain)
        }
    }

    /** The text of a short chunked body: sizes and pieces take turns. */
    private fun unchunked(body: String): String {
        val out = StringBuilder()
        var at = 0
        while (true) {
            val end = body.indexOf("\r\n", at).takeIf { it > 0 } ?: return out.toString()
            val size = body.substring(at, end).substringBefore(';').trim().toIntOrNull(16)?.takeIf { it > 0 } ?: return out.toString()
            out.append(body, end + 2, (end + 2 + size).coerceAtMost(body.length))
            at = end + 2 + size + 2
            if (at >= body.length) return out.toString()
        }
    }

    private fun finish(c: HttpURLConnection): String {
        try {
            val code = c.responseCode
            val ok = code in 200..299
            // An error body is cut off rather than refused, so the status still gets reported.
            val body = (if (ok) c.inputStream else c.errorStream)?.use { readCapped(it, if (ok) MAX_TEXT else MAX_ERROR_TEXT, truncate = !ok) }.orEmpty()
            if (code !in 200..299) throw statusError(code, body, c.getHeaderField("WWW-Authenticate"))
            return body
        } finally {
            c.disconnect()
        }
    }

    private fun statusError(code: Int, body: String, challenge: String?, plain: String? = null): HttpStatusException {
        val hint = when (code) {
            401, 403 -> " – check the API key / password (Moonraker: or add this device to trusted_clients)"
            404 -> " – not found: check the address and printer type"
            409 -> " – the printer is busy"
            413 -> " – the file is too large for the printer's server"
            422 -> " – the printer rejected the data (checksum?)"
            503 -> " – the printer firmware is not ready (Klippy not connected or shut down)"
            507 -> " – the printer's storage is full"
            in 300..399 -> " – redirected to another address; update the printer address"
            else -> ""
        }
        val detail = (serverMessage(body) ?: plain)?.let { ": $it" }.orEmpty()
        return HttpStatusException(code, "HTTP $code$hint$detail", if (code == 401) challenge else null)
    }

    companion object {
        const val MAX_SNAPSHOT = 10 * 1024 * 1024
        const val MAX_TEXT = 16 * 1024 * 1024
        private const val MAX_ERROR_TEXT = 64 * 1024
        /** How long a server may take to say why it refused an upload. */
        private const val WHY_MS = 3_000
        const val BROKE_OFF = "The connection broke off before the answer came"
        private val BROKEN_TEXTS = listOf("reset", "broken pipe", "connection abort")

        private fun readCapped(input: java.io.InputStream, limit: Int, truncate: Boolean): String {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (out.size() + n > limit) {
                    if (!truncate) throw IOException("The reply is too large")
                    out.write(buf, 0, limit - out.size())
                    break
                }
                out.write(buf, 0, n)
            }
            return out.toString("UTF-8")
        }

        /** The connection broke while a request ran; the system's own texts for this name its internals. */
        fun brokenOff(e: IOException): IOException? {
            val text = e.message.orEmpty()
            return when {
                e is SocketException && e !is ConnectException && BROKEN_TEXTS.any { text.contains(it, ignoreCase = true) } -> SocketException(BROKE_OFF).apply { initCause(e) }
                text.startsWith("unexpected end of", ignoreCase = true) -> IOException(BROKE_OFF, e)
                else -> null
            }
        }

        /**
         * The address is none. Android's client then puts all of it into the error text, and with it the password or key that some
         * printers take there ("Invalid host: http://...?password=..."). The original error is not kept: the log would show it.
         */
        fun badAddress(e: IOException): IOException? {
            val text = e.message.orEmpty()
            return if (e is java.net.MalformedURLException || e is java.net.UnknownHostException && "://" in text)
                java.net.UnknownHostException("The printer's address is not a valid host name or IP address") else null
        }

        /** [url] for an error text: without what may be a login. */
        fun shown(url: String): String = url.substringBefore('?').replace(Regex("""://[^/]*@"""), "://")

        fun copyWithProgress(file: File, out: OutputStream, onProgress: (Float) -> Unit) {
            val total = file.length().coerceAtLeast(1)
            val buf = ByteArray(64 * 1024)
            var sent = 0L
            file.inputStream().use { input ->
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw IOException("Cancelled")
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    sent += n
                    onProgress(sent.toFloat() / total)
                }
            }
        }

        /** A file name as it can stand in a header or a command: a quote would end it there, and what follows a line break would be a line of its own. */
        fun plainName(name: String): String = name.filter { it != '"' }.map { if (it.isISOControl()) '_' else it }.joinToString("")

        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /** Nothing at the address answers at all (unlike a refused connection), so another port is not worth a try. */
        fun nobodyThere(e: IOException) =
            e.cause is SocketTimeoutException || e is java.net.NoRouteToHostException || e is java.net.UnknownHostException

        /** The `error.message` of a Moonraker/OctoPrint style JSON error body, if any; see [tracebackReason]. */
        fun serverMessage(body: String): String? = runCatching {
            val j = JSONObject(body)
            val e = j.opt("error")
            val message = (if (e is JSONObject) e.optString("message") else if (e is String) e else j.optString("message")).trim()
            val reason = if (e is JSONObject && message in BARE_REASONS) tracebackReason(e.optString("traceback")) else null
            (reason ?: message).take(200).ifBlank { null }
        }.getOrNull()

        // Current Moonraker sends only these as the message; its own text is the last line of the traceback.
        private val BARE_REASONS = setOf("Bad Request", "Unauthorized", "Forbidden", "Not Found", "Method Not Allowed", "Internal Server Error", "Service Unavailable")
        private val SERVER_PATH = Regex("""(^|[\s'"(\[=:])(~?/|[A-Za-z]:\\)[^\s/\\]""")

        /** What a `ServerError` on the last line says; nothing else of a traceback is for the user, nor is a path of the server. */
        private fun tracebackReason(traceback: String): String? = traceback.trim().substringAfterLast('\n')
            .substringAfter("ServerError: ", "").trim()
            .takeIf { it.isNotEmpty() && !it.startsWith("{") && !SERVER_PATH.containsMatchIn(it) }

        private fun resolve(base: String, location: String): String? = runCatching { URL(URL(base), location).toString() }.getOrNull()

        private fun sameOrigin(a: String, b: String): Boolean = runCatching {
            val x = URL(a)
            val y = URL(b)
            x.host.equals(y.host, ignoreCase = true) && x.protocol == y.protocol && x.port.let { if (it == -1) x.defaultPort else it } == y.port.let { if (it == -1) y.defaultPort else it }
        }.getOrDefault(false)
    }
}

/** The [answer] to an upload; a web page with HTTP 200 comes from another server or from a path the printer does not have, so nobody took the file. */
private fun taken(answer: String): String {
    if (answer.trimStart().startsWith("<")) throw IOException("The printer did not take the file (got a web page instead of an answer)")
    return answer
}

/** A temperature of a status reply; null when it is missing or null there, as for a heater the printer does not have. */
private fun JSONObject.temperature(name: String): Float? = optDouble(name).takeIf { !it.isNaN() }?.toFloat()

private fun keyHeaders(c: PrinterConnection) = if (c.apiKey.isBlank()) emptyMap() else mapOf("X-Api-Key" to c.apiKey)

// --- Klipper / Moonraker -------------------------------------------------------------------------------

/** The upload asked to print, and Moonraker has the job in its queue instead of starting it (print_queued). */
internal class PrintQueuedException : IOException("The printer queued the job; it has not started yet")

internal class MoonrakerHost(
    private val c: PrinterConnection,
    /** The request that tells whether Moonraker is at an address. */
    private val ask: (Http, String) -> Unit = { http, url -> http.getJson("$url/server/info") },
) : PrintHost {
    /** "user:password" in the key field logs in with a JWT; a plain key is sent as X-Api-Key. */
    private val login: Pair<String, String>? = c.apiKey.indexOf(':').takeIf { it > 0 }?.let { c.apiKey.substring(0, it) to c.apiKey.substring(it + 1) }
    private val http = Http(if (login != null) emptyMap() else keyHeaders(c), asksWhy = true)

    /**
     * Moonraker's API is usually proxied by the web UI's nginx on port 80 (Mainsail, Fluidd,
     * Qidi, Creality); if not, it listens on its own port 7125.
     */
    private val base: String get() = foundBase ?: findBase()

    /** Set only once Moonraker answered: a printer that is still off must not pin the wrong port. */
    @Volatile private var foundBase: String? = null

    private fun findBase(): String {
        val configured = c.baseUrl()
        var unreachable: IOException? = null
        val direct = PrinterConnection.withPort(configured, 7125)
        for (url in listOfNotNull(configured, direct)) {
            try {
                ask(http, url)
            } catch (e: IOException) {
                if (url == configured && (e is java.net.SocketException || e is java.net.UnknownHostException)) unreachable = e
                // A firewall may drop port 80 silently, so a short look at 7125 tells whether the printer is there at all.
                if (url == configured && Http.nobodyThere(e) && !(e.cause is SocketTimeoutException && direct != null && listens(direct))) throw e
                // A 401 still proves that Moonraker is there (only the credentials are missing).
                if ((e as? HttpStatusException)?.code != 401) continue
            }
            foundBase = url
            return url
        }
        // Something answered at the address, so the real request can report what is wrong.
        throw unreachable ?: return configured
    }

    /** Whether the port of [url] takes a connection, asked for a short time only. */
    private fun listens(url: String): Boolean = runCatching {
        val u = URL(url)
        Socket().use { it.connect(InetSocketAddress(u.host, u.port), 2_000) }
    }.isSuccess

    private fun jwtLogin() {
        val (user, pass) = login ?: return
        val body = try {
            http.send("$base/access/login", "POST", JSONObject().put("username", user).put("password", pass).toString())
        } catch (e: HttpStatusException) {
            // An unknown user or a wrong password is a 400 "Bad Request" there.
            if (e.code != 400 && e.code != 401) throw e
            throw HttpStatusException(e.code, "Moonraker did not accept the user name and password (HTTP ${e.code})")
        }
        val r = runCatching { JSONObject(body) }.getOrElse { throw IOException("Moonraker login got a web page instead of data") }
        http.bearer = r.optJSONObject("result")?.optString("token")?.ifBlank { null } ?: throw IOException("Moonraker login returned no token")
    }

    /** Runs [block] with a valid JWT when one is configured; logs in again once after a 401. */
    private fun <T> authed(block: () -> T): T {
        if (login == null) return block()
        if (http.bearer == null) jwtLogin()
        return try {
            block()
        } catch (e: HttpStatusException) {
            if (e.code != 401) throw e
            http.bearer = null
            jwtLogin()
            block()
        }
    }

    override fun test(): String = authed {
        val info = http.getJson("$base/server/info").optJSONObject("result")
        "Moonraker · Klipper: ${info?.optString("klippy_state") ?: "?"}"
    }

    override fun cameraSnapshot(): ByteArray? {
        val url = try {
            authed { http.getJson("$base/server/webcams/list") }
        } catch (e: HttpStatusException) {
            // Moonraker without the webcam API.
            if (e.code == 404) return null
            throw e
        }.optJSONObject("result")?.optJSONArray("webcams")?.let { cams ->
            (0 until cams.length()).mapNotNull { cams.optJSONObject(it) }
                .filter { it.optBoolean("enabled", true) && !it.isNull("snapshot_url") }
                .firstNotNullOfOrNull { it.optString("snapshot_url").trim().ifEmpty { null } }
        } ?: return null
        // A relative URL belongs to the web UI's server, which also serves the camera (not Moonraker's own port).
        var web = c.webUiUrl()
        if (c.webUrl.isBlank() && URL(web).port == 7125) web = web.replaceFirst(":7125", "")
        val target = URL(URL(web), url)
        val own = URL(base)
        // The login stays on the printer's own host, and never goes from https to plain http.
        return if (target.host.equals(own.host, ignoreCase = true) && (target.protocol == own.protocol || target.protocol == "https")) {
            authed { http.getBytes(target.toString()) }
        } else {
            Http().getBytes(target.toString())
        }
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val dir = remoteName.substringBeforeLast('/', "").trim('/')
        val name = remoteName.substringAfterLast('/')
        val fields = linkedMapOf("root" to "gcodes", "print" to startPrint.toString(), "checksum" to sha256(file))
        if (dir.isNotEmpty()) fields["path"] = dir
        val body = try {
            taken(authed { http.starting(startPrint) { http.multipart("$base/server/files/upload", file, name, fields, onProgress = onProgress) } })
        } catch (e: HttpStatusException) {
            // Moonraker answers 403 for the file that is printing, which is not about the key.
            if (e.code == 403 && isPrinting(remoteName.trim('/'))) throw IOException("The printer is printing a file with this name. Upload under another name.")
            throw e
        }
        val reply = runCatching { JSONObject(body) }.getOrNull()
        val started = reply?.opt("print_started")
        // As the desktop reads it: a queued job is Moonraker's to start (busy, or the printer is still being switched on).
        if (startPrint && started != true && reply?.opt("print_queued") == true) throw PrintQueuedException()
        if (startPrint && started == false) throw IOException("Uploaded, but the print did not start (printer busy or Klippy not ready)")
        // A server with Moonraker's API that ignores "print" says nothing about it; it takes a start of its own (Moonraker.cpp, upload).
        if (startPrint && started == null) try {
            startUploaded(reply?.optJSONObject("item")?.optString("path").orEmpty().ifEmpty { remoteName.trim('/') })
        } catch (e: HttpStatusException) {
            throw IOException("Uploaded, but the print did not start (${e.message})", e)
        }
    }

    private fun isPrinting(path: String): Boolean = runCatching { status() }.getOrNull()?.let { it.isActive && it.file == path } == true

    override fun startUploaded(remoteName: String): Boolean {
        authed { http.send("$base/printer/print/start?filename=${Http.enc(remoteName)}", "POST") }
        return true
    }

    override fun cancelUpload() = http.cancel.cancel()

    override fun status(): PrinterStatus {
        val r = authed {
            http.getJson("$base/printer/objects/query?print_stats&display_status&virtual_sdcard&extruder&heater_bed&webhooks&exclude_object")
        }.getJSONObject("result").getJSONObject("status")
        val ps = r.optJSONObject("print_stats")
        val progress = r.optJSONObject("virtual_sdcard")?.optDouble("progress")?.takeIf { !it.isNaN() }?.toFloat()
            ?: r.optJSONObject("display_status")?.optDouble("progress")?.takeIf { !it.isNaN() }?.toFloat()
        val duration = ps?.optDouble("print_duration") ?: 0.0
        val klippy = r.optJSONObject("webhooks")?.optString("state").orEmpty()
        val state = when {
            klippy.isNotEmpty() && klippy != "ready" && klippy != "startup" -> PrinterStatus.State.ERROR
            else -> when (ps?.optString("state")) {
                "printing" -> PrinterStatus.State.PRINTING
                "paused" -> PrinterStatus.State.PAUSED
                "complete" -> PrinterStatus.State.FINISHED
                "cancelled" -> PrinterStatus.State.STOPPED
                "error" -> PrinterStatus.State.ERROR
                else -> PrinterStatus.State.IDLE
            }
        }
        // Klipper counts print_duration from the first extrusion on: until then there is nothing to estimate from.
        val remaining = if (progress != null && progress > 0.01f && duration > 0) ((duration / progress) - duration).toLong() else null
        val info = ps?.optJSONObject("info")
        // A shut down Klippy still reports the last job's message, so its own reason comes first.
        val halted = klippy.isNotEmpty() && klippy != "ready" && klippy != "startup"
        val why = r.optJSONObject("webhooks")?.takeIf { state == PrinterStatus.State.ERROR }?.optString("state_message")?.trim()?.ifBlank { null }
        val message = why?.takeIf { halted } ?: ps?.optString("message")?.ifBlank { null } ?: why
        return PrinterStatus(
            state, progress, ps?.optString("filename")?.ifBlank { null }, remaining,
            r.optJSONObject("extruder")?.temperature("temperature"),
            r.optJSONObject("heater_bed")?.temperature("temperature"),
            message,
            nozzleTarget = r.optJSONObject("extruder")?.optDouble("target")?.takeIf { !it.isNaN() }?.toFloat(),
            bedTarget = r.optJSONObject("heater_bed")?.optDouble("target")?.takeIf { !it.isNaN() }?.toFloat(),
            layer = info?.optInt("current_layer", -1)?.takeIf { it >= 0 },
            totalLayers = info?.optInt("total_layer", -1)?.takeIf { it > 0 },
            objects = printObjects(r.optJSONObject("exclude_object")),
        )
    }

    /** The job's objects from Klipper's exclude_object status, which is {} on a printer without that module. */
    private fun printObjects(status: JSONObject?): List<PrintObject> {
        val listed = status?.optJSONArray("objects") ?: return emptyList()
        val skipped = status.optJSONArray("excluded_objects")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().toSet()
        val current = status.opt("current_object") as? String
        return (0 until listed.length()).mapNotNull { listed.optJSONObject(it) }.mapNotNull { o ->
            val name = o.opt("name") as? String ?: return@mapNotNull null
            val center = o.optJSONArray("center")
            fun mm(i: Int) = center?.optDouble(i)?.takeIf { it.isFinite() }?.toFloat()
            PrintObject(name, name in skipped, name == current, mm(0), mm(1))
        }.distinctBy { it.name } // Klipper lists an object that is defined twice two times.
    }

    override fun skipObject(o: PrintObject): Boolean {
        if (!o.hasSafeName) return false
        authed { http.send("$base/printer/gcode/script?script=${Http.enc("EXCLUDE_OBJECT NAME=\"${o.name}\"")}", "POST") }
        return true
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        val path = when (action) {
            PrintHost.JobAction.PAUSE -> "pause"
            PrintHost.JobAction.RESUME -> "resume"
            PrintHost.JobAction.CANCEL -> "cancel"
        }
        authed { http.send("$base/printer/print/$path", "POST") }
        return true
    }

    private fun sha256(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

// --- OctoPrint -----------------------------------------------------------------------------------------

internal class OctoPrintHost(private val c: PrinterConnection) : PrintHost {
    private val http = Http(keyHeaders(c), asksWhy = true)
    private val base = c.baseUrl()

    override fun test() = "OctoPrint ${http.getJson("$base/api/version").optString("server")}"

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val fields = mapOf("select" to startPrint.toString(), "print" to startPrint.toString())
        val body = taken(http.starting(startPrint) { http.multipart("$base/api/files/local", file, remoteName, fields, onProgress = onProgress) })
        // OctoPrint accepts the file but does not print it while it is printing or not connected to the printer, or
        // for a user who may upload and not print. The reply does not say which.
        val started = runCatching { JSONObject(body).opt("effectivePrint") }.getOrNull()
        if (startPrint && started == false) throw IOException("Uploaded, but the print did not start (printer busy or not connected, or this user may not print)")
    }

    override fun cancelUpload() = http.cancel.cancel()

    /** The file of the job this host saw running: a cancelled one is only "Operational" again afterwards, without any progress. */
    @Volatile private var ran: String? = null

    override fun status(): PrinterStatus {
        val job = http.getJson("$base/api/job")
        val stateText = job.optString("state")
        val p = job.optJSONObject("progress")
        val completion = p?.optDouble("completion")?.takeIf { !it.isNaN() }
        val file = job.optJSONObject("job")?.optJSONObject("file")
        val key = file?.optString("path", file.optString("name")).orEmpty()
        val state = when {
            ACTIVE.any { stateText.startsWith(it) } -> PrinterStatus.State.PRINTING
            stateText.startsWith("Paus") -> PrinterStatus.State.PAUSED
            stateText.startsWith("Error") -> PrinterStatus.State.ERROR
            stateText.startsWith("Offline") -> PrinterStatus.State.OFFLINE
            // OctoPrint has no state for an ended job: a finished one stays at 100 %, a cancelled one loses its progress.
            stateText == "Operational" && completion != null && completion >= 100 -> PrinterStatus.State.FINISHED
            stateText == "Operational" && ran == key -> PrinterStatus.State.STOPPED
            else -> PrinterStatus.State.IDLE
        }
        // Anything else ends the memory of that job: finished, disconnected, an error, or another file selected.
        if (state == PrinterStatus.State.PRINTING || state == PrinterStatus.State.PAUSED) ran = key
        else if (state != PrinterStatus.State.STOPPED) ran = null
        val temps = runCatching { http.getJson("$base/api/printer?exclude=sd,state").optJSONObject("temperature") }.getOrNull()
        val tool = temps?.optJSONObject("tool0")
        val bed = temps?.optJSONObject("bed")
        return PrinterStatus(
            state,
            completion?.let { (it / 100).toFloat() },
            file?.takeIf { !it.isNull("name") }?.optString("name"),
            p?.optLong("printTimeLeft")?.takeIf { it > 0 },
            tool?.temperature("actual"),
            bed?.temperature("actual"),
            nozzleTarget = tool?.optDouble("target")?.takeIf { !it.isNaN() }?.toFloat(),
            bedTarget = bed?.optDouble("target")?.takeIf { !it.isNaN() }?.toFloat(),
        )
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        val body = when (action) {
            PrintHost.JobAction.PAUSE -> """{"command":"pause","action":"pause"}"""
            PrintHost.JobAction.RESUME -> """{"command":"pause","action":"resume"}"""
            PrintHost.JobAction.CANCEL -> """{"command":"cancel"}"""
        }
        http.send("$base/api/job", "POST", body)
        return true
    }

    private companion object {
        /** State texts of a job that holds the printer (OctoPrint's comm.py getStateString); "Pausing" and "Paused" are apart. */
        val ACTIVE = listOf("Printing", "Starting", "Resuming", "Finishing", "Cancelling")
    }
}

// --- PrusaLink -----------------------------------------------------------------------------------------

internal class PrusaLinkHost(private val c: PrinterConnection) : PrintHost {
    // The official spec lists only Digest, but PrusaLink (and PrusaSlicer) still take X-Api-Key, so a plain
    // key keeps working; "user:password" in the key field answers the Digest challenge instead.
    private val digest = DigestAuth.fromCredential(c.apiKey)
    private val http = if (digest != null) Http(emptyMap(), digest, asksWhy = true) else Http(keyHeaders(c), asksWhy = true)
    private val base = c.baseUrl()

    override fun test() = "PrusaLink ${http.getJson("$base/api/version").optString("server")}"

    override fun cameraSnapshot(): ByteArray? {
        val list = try {
            http.get("$base/api/v1/cameras")
        } catch (e: HttpStatusException) {
            // Firmware without cameras.
            if (e.code == 404) return null
            throw e
        }
        // The server wraps the list in "camera_list"; its published spec says a bare array.
        val cams = runCatching { if (list.trimStart().startsWith("[")) JSONArray(list) else JSONObject(list).getJSONArray("camera_list") }
            .getOrElse { throw IOException("The printer sent no camera list") }
        val id = (0 until cams.length()).mapNotNull { cams.optJSONObject(it) }
            .filter { it.optBoolean("connected", true) }
            .firstNotNullOfOrNull { it.optString("camera_id").ifEmpty { null } } ?: return null
        return http.getBytes("$base/api/v1/cameras/${Http.enc(id)}/snap")
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val headers = mutableMapOf("Overwrite" to "?1")
        if (startPrint) headers["Print-After-Upload"] = "?1"
        val url = "$base/api/v1/files/${storage()}/${Http.enc(remoteName)}"
        taken(http.starting(startPrint) { http.raw(url, "PUT", file, "text/x.gcode", headers, onProgress) })
    }

    /** Where uploads go: the USB drive when it is usable, else the first other storage (PrusaLink on a Raspberry Pi has "local"). */
    private fun storage(): String {
        val list = try {
            JSONObject(http.get("$base/api/v1/storage")).getJSONArray("storage_list")
        } catch (e: HttpStatusException) {
            // Not every version has this call.
            return "usb"
        } catch (e: org.json.JSONException) {
            return "usb"
        }
        // Missing fields count as usable, as on the desktop (OctoPrint.cpp PrusaLink::get_storage).
        val usable = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { it.optBoolean("available", true) && !it.optBoolean("read_only", it.optBoolean("ro", false)) && it.optLong("free_space", 1) > 0 }
            .mapNotNull { it.optString("path").trim('/').ifEmpty { null } }
        val path = usable.firstOrNull { it == "usb" } ?: usable.firstOrNull()
            ?: throw IOException("The printer has no storage to upload to (is a USB drive inserted?)")
        return path.split('/').joinToString("/") { Http.enc(it) }
    }

    override fun cancelUpload() = http.cancel.cancel()

    /** Job id and file name, asked once per job. */
    @Volatile private var named: Pair<Int, String>? = null

    /** The status has no file name, the job itself does. */
    private fun fileName(id: Int): String? {
        named?.takeIf { it.first == id }?.let { return it.second }
        val info = runCatching { jobInfo() }.getOrNull()?.takeIf { it.optInt("id", -1) == id } ?: return null
        val file = info.optJSONObject("file") ?: return null
        val name = file.optString("display_name").ifEmpty { file.optString("name") }.ifEmpty { return null }
        named = id to name
        return name
    }

    override fun status(): PrinterStatus {
        val s = http.getJson("$base/api/v1/status")
        val printer = s.optJSONObject("printer")
        val job = s.optJSONObject("job")
        val state = when (printer?.optString("state")) {
            "PRINTING" -> PrinterStatus.State.PRINTING
            "PAUSED" -> PrinterStatus.State.PAUSED
            "FINISHED" -> PrinterStatus.State.FINISHED
            "STOPPED" -> PrinterStatus.State.STOPPED
            // The printer waits for the user (filament runout, a question); the print itself is still running.
            "ATTENTION" -> if (job != null) PrinterStatus.State.PAUSED else PrinterStatus.State.ERROR
            "ERROR" -> PrinterStatus.State.ERROR
            else -> PrinterStatus.State.IDLE
        }
        return PrinterStatus(
            state, job?.optDouble("progress")?.takeIf { !it.isNaN() }?.let { (it / 100).toFloat() }, job?.optInt("id", -1)?.takeIf { it >= 0 }?.let(::fileName),
            // Missing while the printer has no estimate yet.
            job?.optLong("time_remaining", -1)?.takeIf { it >= 0 },
            printer?.temperature("temp_nozzle"), printer?.temperature("temp_bed"),
            nozzleTarget = printer?.optDouble("target_nozzle")?.takeIf { !it.isNaN() }?.toFloat(),
            bedTarget = printer?.optDouble("target_bed")?.takeIf { !it.isNaN() }?.toFloat(),
        )
    }

    /** The current job; null while there is none, which PrusaLink answers with 204 and no body. */
    private fun jobInfo(): JSONObject? {
        val url = "$base/api/v1/job"
        val body = http.get(url)
        if (body.isBlank()) return null
        return runCatching { JSONObject(body) }.getOrElse { throw IOException("No printer API at ${Http.shown(url)} (got a web page instead of data)") }
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        // Not false, which reads as "this printer cannot do that".
        val id = (jobInfo() ?: throw IOException("No print job is running")).optInt("id", -1)
        if (id < 0) return false
        when (action) {
            PrintHost.JobAction.PAUSE -> http.send("$base/api/v1/job/$id/pause", "PUT")
            PrintHost.JobAction.RESUME -> http.send("$base/api/v1/job/$id/resume", "PUT")
            PrintHost.JobAction.CANCEL -> http.send("$base/api/v1/job/$id", "DELETE")
        }
        return true
    }
}

// --- Duet / RepRapFirmware (standalone HTTP API) --------------------------------------------------------

internal class DuetHost(
    private val c: PrinterConnection,
    /** How long a print may go on after M25, and how long its pause (or a resume before it) may take: pause.g may move, wait and cool. */
    private val pauseTimeoutMs: Long = 30_000,
    private val pausingTimeoutMs: Long = 180_000,
) : PrintHost {
    private val http = Http()
    private val base = c.baseUrl()

    private fun connect() {
        // A Duet without a clock sets its own from this, only in this form (HttpResponder.cpp).
        val time = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.ROOT))
        val r = http.getJson("$base/rr_connect?password=${Http.enc(c.apiKey)}&time=$time")
        if (r.optInt("err", 0) != 0) throw IOException("Duet refused the connection (password?)")
    }

    private fun gcode(code: String) = http.get("$base/rr_gcode?gcode=${Http.enc(code)}")

    /** The state as its rr_status letter. */
    private fun letter() = http.getJson("$base/rr_status?type=1").optString("status")

    override fun test(): String {
        connect()
        return "RepRapFirmware ${http.getJson("$base/rr_status?type=2").optString("firmwareVersion")}"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        connect()
        val path = "0:/gcodes/$remoteName"
        val r = JSONObject(http.raw("$base/rr_upload?name=${Http.enc(path)}", "POST", file, "application/octet-stream", onProgress = onProgress))
        if (r.optInt("err", 0) != 0) throw IOException("Upload rejected by the printer")
        http.cancel.check()
        // M32 is refused then (GCodes2.cpp, case 32), and the answer to rr_gcode does not say so.
        if (startPrint && letter() in NO_START) throw IOException("Uploaded, but the print did not start (the printer is busy or halted)")
        // In a quoted name RepRapFirmware reads 'x as a lower-case x and '' as one quote (StringParser.cpp, InternalGetQuotedString).
        if (startPrint) gcode("M32 \"${path.replace("'", "''")}\"")
    }

    override fun cancelUpload() = http.cancel.cancel()

    override fun status(): PrinterStatus {
        connect()
        val s = http.getJson("$base/rr_status?type=3")
        val state = when (s.optString("status")) {
            in PRINTING -> PrinterStatus.State.PRINTING
            "S", "D", "A" -> PrinterStatus.State.PAUSED
            "H" -> PrinterStatus.State.ERROR
            else -> PrinterStatus.State.IDLE
        }
        val temps = s.optJSONObject("temps")
        return PrinterStatus(
            state, s.optDouble("fractionPrinted", Double.NaN).takeIf { !it.isNaN() }?.let { (it / 100).toFloat() }, null,
            s.optJSONObject("timesLeft")?.optLong("file")?.takeIf { it > 0 },
            temps?.optJSONArray("current")?.optDouble(1)?.takeIf { !it.isNaN() }?.toFloat(), temps?.optJSONObject("bed")?.temperature("current"),
        )
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        connect()
        when (action) {
            PrintHost.JobAction.PAUSE -> gcode("M25")
            PrintHost.JobAction.RESUME -> gcode("M24")
            PrintHost.JobAction.CANCEL -> cancel()
        }
        return true
    }

    /** RepRapFirmware refuses M0 while it prints ("Pause the print before attempting to cancel it"), so this pauses first. M25 is lost while a resume still runs. */
    private fun cancel() {
        var s = letter()
        var asked = false
        val start = System.nanoTime()
        var printing = start
        while (s in PRINTING || s == "D") {
            val now = System.nanoTime()
            if (s == "D" || s == "R") printing = now
            if (now - printing > pauseTimeoutMs * 1_000_000) throw IOException("The printer did not pause, so the print was not cancelled")
            if (now - start > pausingTimeoutMs * 1_000_000) throw IOException("The printer is still pausing, so the print was not cancelled. Cancel again when it is paused.")
            if (s == "R") {
                asked = false
            } else if (s != "D" && !asked) {
                gcode("M25")
                asked = true
            }
            Thread.sleep(500)
            s = letter()
        }
        gcode("M0")
    }

    private companion object {
        /** rr_status letters of a running job: printing, resuming, simulating. */
        val PRINTING = setOf("P", "R", "M")

        /** With a job (also pausing, paused or being cancelled) or halted. */
        val NO_START = PRINTING + setOf("D", "S", "A", "H")
    }
}

// --- Repetier-Server -------------------------------------------------------------------------------------

internal class RepetierHost(private val c: PrinterConnection) : PrintHost {
    private val http = Http(asksWhy = true)
    private val base = c.baseUrl()
    private fun key() = if (c.apiKey.isBlank()) "" else "apikey=${Http.enc(c.apiKey)}"

    /** The printers of this server. /printer/list answers {"data":[...]} (Repetier.cpp get_printers); a bare array is taken too. */
    private fun printers(): JSONArray {
        val url = "$base/printer/list"
        val body = http.get("$url?${key()}")
        return runCatching { JSONArray(body) }.getOrNull() ?: checked(body)?.optJSONArray("data")
            ?: throw IOException("No printer API at ${Http.shown(url)} (got no printer list)")
    }

    /** The reply as JSON, null if it is none; a refusal ({"error":...} or {"ok":false}) throws, with any HTTP status. */
    private fun checked(body: String): JSONObject? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val error = json.optString("error")
        if (error.isNotEmpty() || !json.optBoolean("ok", true)) throw IOException("Repetier-Server: ${error.ifEmpty { "request refused" }}")
        return json
    }

    private fun slug(): String {
        val list = printers()
        if (list.length() == 0) throw IOException("No printer configured in Repetier-Server")
        return list.getJSONObject(0).getString("slug")
    }

    override fun test() = "Repetier-Server · ${slug()}"

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        // "job" uploads go into the print queue, "model" uploads are stored only.
        val kind = if (startPrint) "job" else "model"
        val fields = linkedMapOf("name" to remoteName.substringBeforeLast('.'))
        // Without it newer servers only queue the job (Repetier.cpp upload).
        if (startPrint) fields["autostart"] = "true"
        val url = "$base/printer/$kind/${slug()}?a=upload&${key()}"
        checked(http.starting(startPrint) { http.multipart(url, file, remoteName, fields, fileField = "filename", onProgress = onProgress) })
    }

    override fun cancelUpload() = http.cancel.cancel()

    override fun status(): PrinterStatus {
        val p = printers().optJSONObject(0) ?: return PrinterStatus(PrinterStatus.State.OFFLINE)
        val job = p.optString("job").takeIf { it.isNotBlank() && it != "none" }
        val state = when {
            p.optInt("online", 1) == 0 -> PrinterStatus.State.OFFLINE
            job != null && p.optBoolean("paused") -> PrinterStatus.State.PAUSED
            job != null -> PrinterStatus.State.PRINTING
            else -> PrinterStatus.State.IDLE
        }
        return PrinterStatus(state, p.optDouble("done", Double.NaN).takeIf { !it.isNaN() }?.let { (it / 100).toFloat() }, job)
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        // The API has no pause action: pausing is the server command @pause, sent like G-code (Repetier-Server manual).
        val query = when (action) {
            PrintHost.JobAction.PAUSE -> "a=send&data=${Http.enc("""{"cmd":"@pause"}""")}"
            PrintHost.JobAction.RESUME -> "a=continueJob"
            PrintHost.JobAction.CANCEL -> "a=stopJob"
        }
        checked(http.get("$base/printer/api/${slug()}?$query&${key()}"))
        return true
    }
}

/** ESP3D and MKS boards ignore G-code right after an upload; the desktop waits this long too (ESP3D.cpp, MKS.cpp). */
private const val START_DELAY_MS = 1_500L

// --- ESP3D ---------------------------------------------------------------------------------------------------

internal class Esp3dHost(private val c: PrinterConnection) : PrintHost {
    private val http = Http()
    private val base = c.baseUrl()

    private fun command(cmd: String) = http.get("$base/command?plain=${Http.enc(cmd)}")

    override fun test(): String {
        command("[ESP800]")
        return "ESP3D"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val serial = overSerial()
        val name = if (serial) shortName(remoteName) else "/${Http.plainName(remoteName)}"
        val answer = taken(if (serial) http.multipart("$base/upload_serial", file, name, emptyMap(), onProgress = onProgress)
        else http.multipart("$base/upload", file, remoteName, mapOf("path" to "/", "${name}S" to file.length().toString()), fileField = "myfile[]", onProgress = onProgress))
        // {"status":"Upload failed"} comes with HTTP 200 too. Only the status counts: the answer may also list files, whose names can hold "fail".
        val result = runCatching { JSONObject(answer).optString("status") }.getOrDefault(answer)
        if (result.contains("fail", ignoreCase = true)) throw IOException("The printer did not take the file")
        if (startPrint) {
            Thread.sleep(START_DELAY_MS)
            http.cancel.check()
            command("M23 $name")
            command("M24")
        }
    }

    /**
     * Whether files go through the printer's serial line, the only way on most boards and the desktop's (ESP3D.cpp). ESP3D 3 on an MKS
     * board has /upload instead and answers 404 here; ESP3D 2 answers a path it does not have with a web page.
     */
    private fun overSerial(): Boolean = try {
        JSONObject(http.get("$base/upload_serial")).has("status")
    } catch (e: HttpStatusException) {
        if (e.code != 404) throw e
        false
    } catch (_: org.json.JSONException) {
        false
    }

    /** The printer's firmware takes only 8.3 names there and can crash over others (ESP3D.cpp, get_short_name). */
    private fun shortName(name: String): String {
        val plain = name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return plain.substringBeforeLast('.').replace('.', '_').take(8) + "." + plain.substringAfterLast('.', "gco").take(3)
    }

    override fun cancelUpload() = http.cancel.cancel()

    override fun status(): PrinterStatus? = null
}

// --- MKS WiFi --------------------------------------------------------------------------------------------------

internal class MksHost(private val c: PrinterConnection, private val replyMs: Long = 3_000) : PrintHost {
    private val http = Http()
    private val host = c.baseUrl().substringAfter("://").substringBefore(':').substringBefore('/')

    /**
     * MKS boards take G-code commands on a raw TCP port. All of [cmds] go over one connection, each after the answer to the one before, as
     * on the desktop (TCPConsole.cpp): the board takes one client, so a second connection ends the first or is turned away.
     */
    private fun send(vararg cmds: String) {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, 8080), 5_000)
            val reader = s.getInputStream().bufferedReader()
            for (cmd in cmds) {
                s.getOutputStream().write("$cmd\n".toByteArray())
                awaitOk(s, reader)
            }
        }
    }

    /** Reads up to the board's "ok", which not every version may send: then the next command goes out after a short wait. */
    private fun awaitOk(s: Socket, reader: java.io.BufferedReader) {
        val until = System.nanoTime() + replyMs * 1_000_000
        try {
            while (true) {
                val left = (until - System.nanoTime()) / 1_000_000
                if (left <= 0) return
                s.soTimeout = left.toInt()
                if (reader.readLine()?.trim()?.startsWith("ok", ignoreCase = true) != false) return
            }
        } catch (_: IOException) {
            // No answer, or the board closed the connection: the next write tells.
        }
    }

    override fun test(): String {
        send("M115")
        return "MKS WiFi"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val name = Http.plainName(remoteName)
        val body = http.raw("http://${c.baseUrl().substringAfter("://").substringBefore('/')}/upload?X-Filename=${Http.enc(name)}", "POST", file, "application/octet-stream", onProgress = onProgress)
        // A failed upload is also answered with HTTP 200 (MKS.cpp).
        taken(body)
        val err = runCatching { JSONObject(body).optInt("err", 0) }.getOrDefault(0)
        if (err != 0) throw IOException("Upload rejected by the printer (error $err)")
        if (startPrint) {
            Thread.sleep(START_DELAY_MS)
            http.cancel.check()
            send("M23 $name", "M24")
        }
    }

    override fun cancelUpload() = http.cancel.cancel()

    override fun status(): PrinterStatus? = null

    override fun control(action: PrintHost.JobAction): Boolean {
        send(when (action) { PrintHost.JobAction.PAUSE -> "M25"; PrintHost.JobAction.RESUME -> "M24"; PrintHost.JobAction.CANCEL -> "M26" })
        return true
    }
}

// --- Web UI only -------------------------------------------------------------------------------------------------

internal class WebOnlyHost(private val c: PrinterConnection) : PrintHost {
    override fun test(): String {
        Http().get(c.webUiUrl())
        return "Web UI reachable"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) =
        throw IOException("This printer type does not support uploads from the app")

    override fun status(): PrinterStatus? = null
}
