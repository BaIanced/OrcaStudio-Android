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
internal class BambuHost(
    private val c: PrinterConnection,
    private val mqttPort: Int = 8883,
    private val replyMs: Long = 5_000,
    confirmMs: Long = 15_000,
) : PrintHost {
    private val host = c.baseUrl().substringAfter("://").substringBefore(':').substringBefore('/')
    @Volatile private var mqtt: MqttClient? = null
    @Volatile private var connecting: MqttClient? = null
    @Volatile private var closed = false
    private val connectLock = Any()
    private val report = BambuReport()
    /** A pushall has refreshed the snapshot since the last (re)connect; the printer otherwise sends only what changed. */
    @Volatile private var synced = false
    /** The complete reports there were at the last (re)connect: only with a newer one the snapshot misses no change. */
    @Volatile private var fullAtConnect = 0
    private val cancel = UploadCancel()
    private val commands = BambuCommands(replyMs, confirmMs) { request(it); report }

    private fun ensureConnected(): MqttClient = synchronized(connectLock) {
        mqtt?.takeIf { it.isConnected }?.let { return it }
        if (closed) throw IOException("Not connected")
        if (c.serial.isBlank()) throw IOException("Enter the printer's serial number")
        val client = MqttClient(host, mqttPort, "orca-android-${System.currentTimeMillis()}", "bblp", c.apiKey) { _, payload ->
            report.apply(String(payload))
        }
        connecting = client
        try {
            // Closed before [connecting] was set: close() did not see it.
            if (closed) throw IOException("Not connected")
            client.connect()
        } finally {
            connecting = null
        }
        try {
            client.subscribe("device/${c.serial}/report")
        } catch (e: IOException) {
            client.close()
            throw e
        }
        synced = false
        fullAtConnect = report.fullCount
        mqtt = client
        // close() came after the connect had ended.
        if (closed) client.close()
        client
    }

    private fun request(payload: JSONObject) = ensureConnected().publish("device/${c.serial}/request", payload.toString())

    private fun pushAll() = request(BambuReport.pushAll())

    override fun test(): String {
        ensureConnected()
        pushAll()
        return "Bambu Lab · ${c.serial}"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        FtpsClient(host, "bblp", c.apiKey, cancel = cancel).upload(file, remoteName, onProgress)
        cancel.check()
        if (startPrint) startPrint(file, remoteName, ams)
    }

    override fun cancelUpload() = cancel.cancel()

    /** Prints the uploaded [file]; throws when the printer refuses, or [NotConfirmedException]. */
    internal fun startPrint(file: File, remoteName: String, ams: AmsMapping?) {
        val name = remoteName.removeSuffix(".gcode.3mf")
        // This host may just have connected and know nothing about the printer yet.
        val before = commands.freshStatus(report)
        cancel.check()
        commands.sendConfirmed(JSONObject()
            .put("command", BambuCommands.PRINT)
            .put("param", "Metadata/plate_1.gcode")
            .put("url", "file:///sdcard/$remoteName")
            .put("subtask_name", name)
            .put("md5", md5Hex(file))
            .put("bed_leveling", true)
            .put("flow_cali", false)
            .put("vibration_cali", false)
            .put("layer_inspect", false)
            .put("timelapse", false)
            .put("use_ams", ams?.useAms ?: false)
            .put("ams_mapping", JSONArray(ams?.v0() ?: "[]"))
            .put("ams_mapping2", JSONArray(ams?.v1() ?: "[]"))
            .put("profile_id", "0").put("project_id", "0").put("subtask_id", "0").put("task_id", "0"), report, BambuCommands.printStarted(name, before))
    }

    override fun status(): PrinterStatus {
        ensureConnected()
        if (!synced) {
            val before = report.fullCount
            pushAll()
            report.await(4_000) { closed || report.fullCount > before }
            synced = true
        }
        return report.status()
    }

    override fun fullStatus(): PrinterStatus? {
        val before = report.trayCount
        val full = report.fullCount
        pushAll()
        // A model without tray data sends none, also not in its complete report.
        val answered = report.await(replyMs) { report.trayCount > before || report.fullCount > full }
        // Without an answer the trays are only right when no change of them can have been missed.
        return if (answered || report.fullCount > fullAtConnect) report.status() else null
    }

    override fun command(print: JSONObject): JSONObject? = commands.send(print, report)

    override fun command(print: JSONObject, done: (PrinterStatus) -> Boolean) = commands.sendConfirmed(print, report, done)

    override fun systemCommand(system: JSONObject) {
        request(JSONObject().put("system", JSONObject(system.toString()).put("sequence_id", BambuReport.nextSequence())))
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        commands.sendConfirmed(BambuCommands.jobCommand(action), report) { BambuCommands.shows(action, it) }
        return true
    }

    override fun close() {
        closed = true
        connecting?.close()
        mqtt?.close()
        mqtt = null
    }
}
