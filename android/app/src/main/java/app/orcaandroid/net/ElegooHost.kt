package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.URL
import java.net.UnknownHostException
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject

/**
 * Elegoo printers, after the desktop's ElegooLink.cpp. The desktop tells the three protocols apart by the preset's printer model,
 * which a [PrinterConnection] does not have, so the desktop's connection tests decide here.
 */
internal class ElegooHost(c: PrinterConnection, private val ws: Ws = Ws()) : PrintHost {
    /** The desktop's port and time limits (ElegooLink.cpp, loopUpload, checkResult and print), in ms; [connect] and [close] are ours. */
    class Ws(val port: Int = 3030, val connect: Int = 8_000, val pause: Int = 1_000, val check: Int = 60_000, val reply: Int = 30_000, val close: Int = 2_000)

    private enum class Kind {
        /** Centauri, Centauri Carbon: file over HTTP, start over a WebSocket (SDCP). */
        SDCP,
        /** Centauri 2, Centauri Carbon 2: upload only. */
        CC2,
        /** Neptune, OrangeStorm. */
        OCTOPRINT,
    }

    private val base = c.baseUrl()
    private val http = Http(if (c.apiKey.isBlank()) emptyMap() else mapOf("X-Api-Key" to c.apiKey))
    private val token = c.apiKey.ifEmpty { CC2_DEFAULT_TOKEN }
    private val cc2 = Http(mapOf("X-Token" to token, "Accept" to "application/json"))
    private val octoPrint = OctoPrintHost(c)
    @Volatile private var known: Kind? = null

    override fun test(): String = when (detect()) {
        Kind.SDCP -> "Elegoo Centauri"
        Kind.CC2 -> "Elegoo Centauri 2"
        Kind.OCTOPRINT -> octoPrint.test()
    }

    private fun detect(): Kind = probe().also { known = it }

    private fun probe(): Kind {
        val (infoCode, info) = page(cc2, "$base/system/info?X-Token=${Http.enc(token)}")
        json(info)?.takeIf { it.has("error_code") }?.let { reply ->
            checkCc2(reply)
            val system = reply.optJSONObject("system_info") ?: throw IOException("Missing system_info in response")
            if (system.optString("sn").isEmpty()) throw IOException("Missing printer serial number in response")
            return Kind.CC2
        }
        val (apiCode, api) = page(http, "$base/api/version")
        if (json(api)?.has("api") == true) return Kind.OCTOPRINT
        if (denied(infoCode)) throw IOException(INVALID_CODE)
        if (page(http, "$base/").second.contains("ELEGOO", ignoreCase = true)) return Kind.SDCP
        if (denied(apiCode)) throw IOException("HTTP $apiCode – check the API key")
        throw IOException("No Elegoo printer at $base (ElegooLink not detected)")
    }

    /** Status and body of a GET, body empty on an error; throws only when there is no connection. */
    private fun page(http: Http, url: String): Pair<Int, String> = try {
        200 to http.getBytes(url).toString(Charsets.UTF_8)
    } catch (e: HttpStatusException) {
        e.code to ""
    } catch (e: IOException) {
        if (e is ConnectException || e is NoRouteToHostException || e is UnknownHostException) throw e
        0 to ""
    }

    override fun cancelUpload() {
        http.cancel.cancel()
        cc2.cancel.cancel()
        octoPrint.cancelUpload()
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val kind = detect()
        if (kind == Kind.OCTOPRINT) return octoPrint.upload(file, remoteName, startPrint, ams, onProgress)
        if (file.length() == 0L) throw IOException("The file is empty or could not be read.")
        // The multipart header drops quotes, so the start must not name them either.
        val name = remoteName.substringAfterLast('/').replace("\"", "")
        if (kind == Kind.CC2) {
            uploadCc2(file, name, onProgress)
            // As on the desktop, which offers no start for these.
            if (startPrint) throw IOException("Uploaded, but the print did not start: this model can only be started on its own screen")
        } else {
            uploadSdcp(file, name, onProgress)
            if (startPrint) start(name)
        }
    }

    // --- Upload ----------------------------------------------------------------------------------------------------

    private fun uploadSdcp(file: File, name: String, onProgress: (Float) -> Unit) {
        val fields = mapOf("Check" to "1", "S-File-MD5" to md5Hex(file).uppercase())
        val uuid = UUID.randomUUID().toString()
        inPieces(http, file, onProgress) { piece, offset, progress ->
            val body = http.multipart("$base/uploadFile/upload", piece, name,
                fields + mapOf("Offset" to "$offset", "Uuid" to uuid, "TotalSize" to "${file.length()}"), "File", progress)
            val reply = json(body)
            val code = reply?.optString("code").orEmpty()
            if (reply == null || code.isEmpty()) throw IOException("Error parsing response")
            if (code != "000000") {
                val messages = reply.optJSONArray("messages")
                val details = (0 until (messages?.length() ?: 0)).mapNotNull { messages?.optJSONObject(it) }
                    .joinToString("") { "\n${it.optString("field")}: ${it.optString("message")}" }
                throw IOException("Upload failed. Error code: $code$details")
            }
        }
    }

    private fun uploadCc2(file: File, name: String, onProgress: (Float) -> Unit) {
        val total = file.length()
        // HttpURLConnection takes only ASCII in a header; the desktop sends UTF-8.
        val headers = mapOf("X-File-Name" to name.replace(Regex("[^ -~]"), "_"), "X-File-MD5" to md5Hex(file))
        inPieces(cc2, file, onProgress) { piece, offset, progress ->
            val body = try {
                cc2.raw("$base/upload", "PUT", piece, "application/octet-stream",
                    headers + ("Content-Range" to "bytes $offset-${offset + piece.length() - 1}/$total"), progress)
            } catch (e: HttpStatusException) {
                throw if (denied(e.code)) IOException(INVALID_CODE) else e
            }
            checkCc2(json(body) ?: throw IOException("Error parsing response"))
        }
    }

    /** Hands [file] to [send] in pieces of [PIECE] bytes, each as a file of its own with its offset. */
    private fun inPieces(http: Http, file: File, onProgress: (Float) -> Unit, send: (piece: File, offset: Long, progress: (Float) -> Unit) -> Unit) {
        val total = file.length()
        val piece = File.createTempFile("elegoo", ".part")
        try {
            file.inputStream().use { input ->
                val buf = ByteArray(PIECE)
                var offset = 0L
                while (offset < total) {
                    http.cancel.check()
                    var have = 0
                    while (have < buf.size) {
                        val n = input.read(buf, have, buf.size - have)
                        if (n < 0) break
                        have += n
                    }
                    if (have == 0) throw IOException("The file is empty or could not be read.")
                    piece.outputStream().use { it.write(buf, 0, have) }
                    val at = offset
                    send(piece, at) { onProgress((at + it * have) / total) }
                    offset += have
                }
            }
        } finally {
            piece.delete()
        }
    }

    // --- Start -----------------------------------------------------------------------------------------------------

    private fun start(name: String) {
        val s = WebSocketClient(URL(base).host, ws.port)
        try {
            http.cancel.run(s::abort) {
                try {
                    s.connect(ws.connect, "/websocket")
                } catch (_: IOException) {
                    // Without the cause: the printer did answer, only not here, so this must not read as an unreachable printer.
                    throw IOException("Uploaded, but the print did not start (no connection for the start command)")
                }
                Thread.sleep(ws.pause.toLong())
                try { awaitFileCheck(s) } catch (_: IOException) {
                    throw IOException("Uploaded, but the print did not start (the printer did not report that it is done checking the file)")
                }
                Thread.sleep(ws.pause.toLong())
            }
            http.cancel.check()
            // From here on the printer may have the job.
            val ack = try {
                s.send(command(START, JSONObject().put("Filename", "/local/$name").put("StartLayer", 0)
                    .put("Calibration_switch", 0).put("PrintPlatformType", 0).put("Tlp_Switch", 0)))
                startAck(s)
            } catch (_: IOException) { null } ?: throw NotConfirmedException(UNCONFIRMED)
            if (ack != 0) throw IOException("Uploaded, but the print did not start: ${ACKS[ack] ?: "unknown error"} (error code $ack)")
        } finally {
            s.close(ws.close)
        }
    }

    /** Waits until the printer's status no longer says that it checks the uploaded file. */
    private fun awaitFileCheck(s: WebSocketClient) {
        val until = WebSocketClient.deadline(ws.check)
        s.send(command(GET_STATUS, JSONObject()))
        while (true) {
            val status = json(s.receive(until) ?: throw IOException("timeout"))?.optJSONObject("Status") ?: continue
            val current = status.optJSONArray("CurrentStatus") ?: return
            if ((0 until current.length()).none { current.optInt(it, -1) == CHECKING_FILE }) return
            Thread.sleep(ws.pause.toLong())
            s.send(command(GET_STATUS, JSONObject()))
        }
    }

    /** The printer's answer to the start command; null when none comes or it has no code. */
    private fun startAck(s: WebSocketClient): Int? {
        val until = WebSocketClient.deadline(ws.reply)
        while (true) {
            val data = json(s.receive(until) ?: return null)?.optJSONObject("Data") ?: continue
            if (data.optInt("Cmd", -1) == START) return (data.optJSONObject("Data")?.opt("Ack") as? Number)?.toInt()
        }
    }

    // --- State -----------------------------------------------------------------------------------------------------

    // The desktop reads no job state from the Centauri models, so only the OctoPrint kind has one.
    override fun status(): PrinterStatus? = if ((known ?: detect()) == Kind.OCTOPRINT) octoPrint.status() else null

    override val hasNoStatus get() = known.let { it != null && it != Kind.OCTOPRINT }

    override fun control(action: PrintHost.JobAction): Boolean = (known ?: detect()) == Kind.OCTOPRINT && octoPrint.control(action)

    private companion object {
        /** The desktop's access code for a Centauri 2 without one (ELEGOO_CC2_DEFAULT_TOKEN). */
        const val CC2_DEFAULT_TOKEN = "123456"
        const val PIECE = 1024 * 1024
        const val GET_STATUS = 0
        const val START = 128
        const val CHECKING_FILE = 8
        const val INVALID_CODE = "Invalid access code"
        const val UNCONFIRMED = "The file is on the printer and the start command was sent, but the printer did not confirm it. Check on the printer whether it prints."

        val ACKS = mapOf(
            1 to "the printer is busy",
            2 to "the printer does not find the file",
            3 to "the file is corrupted",
            4 to "transmission error",
            5 to "transmission error",
            6 to "transmission error",
            7 to "the file does not match the printer",
        )

        fun denied(code: Int) = code == 401 || code == 403

        fun json(body: String): JSONObject? = try { JSONObject(body) } catch (_: JSONException) { null }

        /** Throws the error of a Centauri 2 reply, if it has one. */
        fun checkCc2(reply: JSONObject) {
            val code = reply.optInt("error_code", -1)
            if (code != 0) throw IOException("${reply.optString("message").ifEmpty { "Printer returned an error" }} ($code)")
        }

        /** With plain slashes as the desktop sends them; Android's JSON escapes them. */
        fun command(cmd: Int, data: JSONObject): String = JSONObject().put("Id", "").put("Data", JSONObject()
            .put("Cmd", cmd).put("Data", data).put("RequestID", UUID.randomUUID().toString()).put("MainboardID", "")
            .put("TimeStamp", System.currentTimeMillis()).put("From", 1)).toString().replace("\\/", "/")
    }
}
