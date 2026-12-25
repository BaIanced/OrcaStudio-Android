package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.net.URL
import org.json.JSONException
import org.json.JSONObject

/**
 * Creality's own protocol (K1, K2, Hi, SPARKX), after the desktop's CrealityPrint.cpp: the file goes over HTTP, the start command
 * over a WebSocket on port 9999. Without a filament mapping onto the CFS slots the print uses the spool holder, as on the desktop.
 */
internal class CrealityHost(c: PrinterConnection, private val ws: Ws = Ws()) : PrintHost {
    /** The desktop's port and time limits (CrealityPrint.hpp, WsSettings), in ms. */
    class Ws(val port: Int = 9999, val connect: Int = 5_000, val reply: Int = 10_000, val files: Int = 3_000, val filesRetry: Int = 500, val close: Int = 3_000)

    private val base = c.baseUrl()
    private val http = Http().apply { if (c.apiKey.isNotBlank()) bearer = c.apiKey }

    override fun test(): String {
        val model = model()
        return if (model.isEmpty()) "Creality" else "Creality · ${CFS_MODELS[model] ?: model}"
    }

    /** The "model" of /info: a board code (F008) or the plain name (K1C). Empty when the reply names none, which the desktop accepts too. */
    private fun model(): String {
        val url = "$base/info"
        val body = http.get(url)
        if (body.trimStart().startsWith("<")) throw IOException("No printer API at $url (got a web page instead of data)")
        return try { JSONObject(body).opt("model") as? String ?: "" } catch (_: JSONException) { "" }
    }

    override fun cancelUpload() = http.cancel.cancel()

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        val model = model()
        val folder = remoteName.substringBeforeLast('/', "")
        // The multipart header drops quotes, so the start must not name them either.
        val name = remoteName.substringAfterLast('/').replace(' ', '_').replace("\"", "")
        // Models that can have a CFS get no folder and keep the file right under gcodes.
        val multiColor = model in CFS_MODELS
        http.multipart("$base/upload/${Http.enc(name)}", file, name, if (multiColor) emptyMap() else mapOf("path" to folder), onProgress = onProgress)
        if (startPrint) start(model, if (multiColor || folder.isEmpty()) name else "$folder/$name")
    }

    private fun start(model: String, remotePath: String) {
        http.cancel.check()
        val path: String
        val s = try {
            path = listedPath(remotePath)
                ?: "${if (model in USR_DATA_MODELS) "/usr/data" else "/mnt/UDISK"}/printer_data/gcodes/${remotePath.substringAfterLast('/')}"
            connected { it }
        } catch (e: UploadCancelledException) {
            throw e
        } catch (_: IOException) {
            // Without the cause: the printer did answer, only not here, so this must not read as an unreachable printer.
            throw IOException("Uploaded, but the print did not start (no connection for the start command)")
        }
        try {
            http.cancel.check()
            val params = JSONObject().put("opGcodeFile", "printprt:$path")
            if (model in CFS_MODELS) params.put("enableSelfTest", 0)
            // From here on the printer may have the job.
            try { s.send(command("set", params)) } catch (_: IOException) { throw NotConfirmedException(UNCONFIRMED) }
            // The K1 closes the connection right after accepting, others send their status. Neither says whether the print starts.
            val answered = try { s.receive(WebSocketClient.deadline(ws.reply)) != null } catch (_: IOException) { true }
            if (!answered) throw NotConfirmedException(UNCONFIRMED)
        } finally {
            s.close(ws.close)
        }
    }

    /** Runs [block] with a new connection, which it hands on or closes; a cancel meanwhile breaks it off. */
    private fun <T> connected(block: (WebSocketClient) -> T): T {
        val s = WebSocketClient(URL(base).host, ws.port)
        return http.cancel.run(s::abort) {
            try {
                s.connect(ws.connect)
                block(s)
            } catch (e: Throwable) {
                s.abort()
                throw e
            }
        }
    }

    /**
     * The full path the printer lists the upload at, or null: the folder depends on the board, so the model only decides without it.
     * A connection of its own, since the K1 SE closes after a reply. Throws only when there is no connection at all.
     */
    private fun listedPath(remotePath: String): String? = connected { s ->
        try {
            val until = WebSocketClient.deadline(ws.files)
            while (true) {
                s.send(command("get", JSONObject().put("reqGcodeFile", 1)))
                val reply = await(s, "retGcodeFileInfo", until)
                if (reply == null) {
                    s.abort()
                    return@connected null
                }
                val path = listedIn(reply, remotePath)
                // Not listed yet: the printer may still be indexing the upload.
                if (path == "" && System.nanoTime() + ws.filesRetry * 1_000_000L < until) {
                    Thread.sleep(ws.filesRetry.toLong())
                    continue
                }
                s.close(ws.close)
                return@connected path?.ifEmpty { null }
            }
            @Suppress("UNREACHABLE_CODE") null
        } catch (_: IOException) {
            s.abort()
            http.cancel.check()
            null
        }
    }

    /** The next message with [key]; answers heartbeats, or the printer would close the connection. */
    private fun await(s: WebSocketClient, key: String, until: Long): String? {
        while (true) {
            val message = s.receive(until) ?: return null
            if (message.contains("heart_beat")) s.send("ok")
            else if (message.contains(key)) return message
        }
    }

    // The desktop reports no job state for this type either.
    override fun status(): PrinterStatus? = null

    companion object {
        private const val UNCONFIRMED = "The file is on the printer and the start command was sent, but the printer sent no reply. Check on the printer whether it prints."

        /** Models that can have a CFS, by their /info value (CrealityPrint.cpp, cfs_capable_models). */
        private val CFS_MODELS = mapOf("F008" to "K2 Plus", "F012" to "K2 Pro", "F016" to "K2 SE", "F021" to "K2", "F022" to "SPARKX i7") +
            listOf("K1", "K1 Max", "K1 Max_CFS-C", "K1 SE", "K1 SE_CFS-C", "K1C", "K1C_CFS-C", "K1_CFS-C").associateWith { it }

        /** Models that keep their files under /usr/data instead of /mnt/UDISK (CrealityPrint.cpp, stores_gcode_in_usr_data). */
        private val USR_DATA_MODELS = setOf("F001", "F002", "F003", "F004", "F005", "F016", "Ender-3 V2 Neo",
            "K1", "K1 Max", "K1 Max_CFS-C", "K1 SE", "K1 SE_CFS-C", "K1C", "K1C_CFS-C", "K1_CFS-C")

        /** With plain slashes as the desktop sends them; Android's JSON escapes them. */
        private fun command(method: String, params: JSONObject) =
            JSONObject().put("method", method).put("params", params).toString().replace("\\/", "/")

        /**
         * The path [reply] lists [remotePath] at, "" when it does not list it, null when it is no list known here. K2: files with their
         * path. K1: "folder:name:size:..." entries separated by ';'.
         */
        internal fun listedIn(reply: String, remotePath: String): String? {
            val json = try { JSONObject(reply) } catch (_: JSONException) { return null }
            val end = "/printer_data/gcodes/$remotePath"
            json.optJSONArray("retGcodeFileInfo2")?.let { files ->
                return (0 until files.length()).firstNotNullOfOrNull { i -> (files.optJSONObject(i)?.opt("path") as? String)?.takeIf { it.endsWith(end) } } ?: ""
            }
            val info = json.optJSONObject("retGcodeFileInfo")?.opt("fileInfo") as? String ?: return null
            // Finds the name between its folder and its size, so a name with ';' or ':' is found too.
            val name = remotePath.substringAfterLast('/')
            var at = info.indexOf(":$name:")
            while (at >= 0) {
                val path = info.substring(info.lastIndexOf(';', at) + 1, at) + "/" + name
                if (path.endsWith(end)) return path
                at = info.indexOf(":$name:", at + 1)
            }
            return ""
        }
    }
}
