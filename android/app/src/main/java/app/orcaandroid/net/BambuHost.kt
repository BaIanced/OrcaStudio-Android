package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** MD5 of [file], read in pieces: a big print does not fit in the app's memory. */
internal fun md5Hex(file: File): String {
    val md = MessageDigest.getInstance("MD5")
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

/**
 * Bambu Lab printers in LAN mode: FTPS (port 990) for uploads, MQTT over TLS (port 8883) for
 * status and print commands. User "bblp", password = the LAN access code shown on the printer.
 *
 * Uploads must be ".gcode.3mf" files (see Engine.exportGcode3mf); the print command references
 * the plate G-code inside the archive.
 */
internal class BambuHost(private val c: PrinterConnection, private val mqttPort: Int = 8883) : PrintHost {
    private val host = c.baseUrl().substringAfter("://").substringBefore(':').substringBefore('/')
    @Volatile private var mqtt: MqttClient? = null
    @Volatile private var closed = false
    private val connectLock = Any()
    private val report = BambuReport()
    /** A pushall has refreshed the snapshot since the last (re)connect; the printer otherwise sends only what changed. */
    @Volatile private var synced = false

    private fun ensureConnected(): MqttClient = synchronized(connectLock) {
        mqtt?.takeIf { it.isConnected }?.let { return it }
        if (closed) throw IOException("Not connected")
        if (c.serial.isBlank()) throw IOException("Enter the printer's serial number")
        val client = MqttClient(host, mqttPort, "orca-android-${System.currentTimeMillis()}", "bblp", c.apiKey) { _, payload ->
            report.apply(String(payload))
        }
        client.connect()
        try {
            client.subscribe("device/${c.serial}/report")
        } catch (e: IOException) {
            client.close()
            throw e
        }
        synced = false
        mqtt = client
        // close() does not wait for a connect in progress.
        if (closed) client.close()
        client
    }

    private fun request(payload: JSONObject) = ensureConnected().publish("device/${c.serial}/request", payload.toString())

    private fun pushAll() = request(JSONObject().put("pushing", JSONObject().put("sequence_id", "0").put("command", "pushall")))

    override fun test(): String {
        ensureConnected()
        pushAll()
        return "Bambu Lab · ${c.serial}"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        FtpsClient(host, "bblp", c.apiKey).upload(file, remoteName, onProgress)
        if (startPrint) startPrint(file, remoteName, ams)
    }

    /** Prints the uploaded [file]; throws when the printer refuses. */
    internal fun startPrint(file: File, remoteName: String, ams: AmsMapping?) {
        // Through command(), so a refused print ("result": "FAIL") is an error and not "print started".
        command(JSONObject()
            .put("command", "project_file")
            .put("param", "Metadata/plate_1.gcode")
            .put("url", "file:///sdcard/$remoteName")
            .put("subtask_name", remoteName.removeSuffix(".gcode.3mf"))
            .put("md5", md5Hex(file))
            .put("bed_leveling", true)
            .put("flow_cali", false)
            .put("vibration_cali", false)
            .put("layer_inspect", false)
            .put("timelapse", false)
            .put("use_ams", ams?.useAms ?: false)
            .put("ams_mapping", JSONArray(ams?.v0() ?: "[]"))
            .put("ams_mapping2", JSONArray(ams?.v1() ?: "[]"))
            .put("profile_id", "0").put("project_id", "0").put("subtask_id", "0").put("task_id", "0"))
    }

    override fun status(): PrinterStatus {
        ensureConnected()
        if (!synced) {
            val before = report.fullCount
            pushAll()
            report.await(4_000) { report.fullCount > before }
            synced = true
        }
        return report.status()
    }

    override fun fullStatus(): PrinterStatus {
        val before = report.trayCount
        val full = report.fullCount
        pushAll()
        // A model without tray data sends none, also not in its complete report.
        report.await(5_000) { report.trayCount > before || report.fullCount > full }
        return report.status()
    }

    override fun command(print: JSONObject): JSONObject? {
        val seq = BambuReport.nextSequence()
        val name = print.optString("command")
        // Another app's command (the desktop counts from 20000 too) may have left an answer under this number.
        report.reply(seq, name)
        request(JSONObject().put("print", JSONObject(print.toString()).put("sequence_id", seq)))
        var reply: JSONObject? = null
        report.await(5_000) { report.reply(seq, name)?.also { reply = it } != null }
        reply?.takeIf { BambuReport.refused(it) }?.let { r ->
            val reason = r.optString("reason").ifBlank { r.optString("err_code") }
            throw IOException("The printer refused \"$name\"" + if (reason.isNotBlank()) ": $reason" else "")
        }
        return reply
    }

    override fun systemCommand(system: JSONObject) {
        request(JSONObject().put("system", JSONObject(system.toString()).put("sequence_id", BambuReport.nextSequence())))
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        val command = when (action) {
            PrintHost.JobAction.PAUSE -> "pause"
            PrintHost.JobAction.RESUME -> "resume"
            PrintHost.JobAction.CANCEL -> "stop"
        }
        command(JSONObject().put("command", command).put("param", ""))
        return true
    }

    override fun close() {
        closed = true
        mqtt?.close()
        mqtt = null
    }
}
