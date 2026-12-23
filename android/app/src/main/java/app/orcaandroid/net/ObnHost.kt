package app.orcaandroid.net

import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bambu Lab printers WITHOUT "LAN Only" / Developer Mode, through open-bamboo-networking (obn).
 *
 * Current firmware rejects unsigned print commands from third-party slicers unless Developer Mode
 * is on. obn signs them with the user's own slicer credentials (imported via [ObnCredentials]),
 * installs that certificate on the printer, and encrypts the print URL with the certificate the
 * printer sends back. Upload (FTPS :990) and status (MQTT :8883) stay on the LAN, like [BambuHost].
 *
 * Connection fields: url = printer IP, apiKey = LAN access code, serial = printer serial number.
 *
 * obn keeps one LAN session per process, so every ObnHost shares it ([Session]): the device tab's
 * status polls and the print notification no longer disconnect each other, and the session closes
 * when the last host does.
 *
 * With the user's opt-in to the Bambu cloud ([ObnCredentials.CloudSettings]), a printer the LAN
 * does not reach is followed through the account instead: obn's cloud MQTT carries the same
 * reports and (signed) commands, and printing can go through Bambu's cloud.
 */
internal class ObnHost(private val c: PrinterConnection) : PrintHost {
    private val host = c.baseUrl().substringAfter("://").substringBefore(':').substringBefore('/')
    private var joined = false
    @Volatile private var closed = false

    /** The process-wide LAN session and the printer state its reports build up. */
    private object Session {
        var serial: String? = null
        var connected = false
        /** The snapshot has been refreshed by a pushall since the last (re)connect; the printer sends only changes otherwise. */
        var synced = false
        var lastError: String? = null
        /** Counts the (re)connects, so a caller that waited can tell whether the session is still the one it asked. */
        var epoch = 0
        var users = 0
        var report = BambuReport()
        /** Connected through the cloud channel rather than the LAN. */
        var cloud = false
    }

    /** Connects if needed; returns this printer's report (another host may move [Session] to its own printer at any time). */
    private fun ensureConnected(): BambuReport {
        if (c.serial.isBlank()) throw IOException("Enter the printer's serial number")
        val ctx = ObnCredentials.appContext()
        ObnCredentials.startAgent(ctx)
        synchronized(Session) {
            // A poll still running after a printer switch must not take the session back from the new printer.
            if (closed) throw IOException("The connection was closed")
            if (!joined) { Session.users++; joined = true }
            drain()
            if (Session.connected && Session.serial == c.serial) return Session.report
            if (Session.serial != c.serial) Session.report = BambuReport()
            val cloud = ObnCredentials.cloudSettings(ctx).cloud
            val lanError = if (host.isBlank() || c.apiKey.isBlank()) IOException("Enter the printer's IP address and access code")
            else runCatching { connectLan(ctx, if (cloud) LAN_TRY_MS else CONNECT_TIMEOUT_MS) }.exceptionOrNull()
            if (lanError == null) return Session.report
            if (!cloud || closed) throw lanError
            connectCloud(lanError)
            return Session.report
        }
    }

    /** The LAN session (MQTT :8883). Called with [Session] locked. */
    private fun connectLan(ctx: android.content.Context, timeoutMs: Long) {
        // Close a dropped session first: an immediate disconnect clears obn's per-session
        // certificate latch (see ObnCredentials.writeDefaultConf), so the new one installs again.
        if (Session.serial != null && !Session.cloud) ObnNative.disconnect()
        Session.epoch++
        Session.serial = c.serial
        Session.cloud = false
        Session.connected = false
        Session.synced = false
        Session.lastError = null
        val rc = ObnNative.connect(c.serial, host, c.apiKey)
        if (rc != 0) {
            // obn logs the reason (TLS setup, MQTT connect error) in obn.log.
            val reason = ObnCredentials.lastLogLine(ctx, "LanSession", "mqtt connect")?.let { "\n$it" }.orEmpty()
            throw IOException("Connection to the printer failed (obn $rc)$reason")
        }
        // obn connects asynchronously and reports the result as a "connect" event.
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!Session.connected && System.currentTimeMillis() < deadline) {
            drain()
            Session.lastError?.let { throw IOException(it) }
            if (closed) {
                ObnNative.disconnect()
                throw IOException("The connection was closed")
            }
            if (!Session.connected) Thread.sleep(200)
        }
        if (!Session.connected) throw IOException("The printer did not answer on $host (MQTT :8883)")
    }

    /** The printer through the Bambu account (cloud MQTT), when the LAN failed with [lanError]. Called with [Session] locked. */
    private fun connectCloud(lanError: Throwable) {
        if (BambuAccount.userName(ObnCredentials.appContext()) == null)
            throw IOException("${lanError.message}\nSign in to your Bambu account to reach the printer through the cloud.")
        val rc = ObnNative.cloudConnect(c.serial, CLOUD_TIMEOUT_MS)
        if (rc != 0) throw IOException("${lanError.message}\nThe Bambu cloud connection failed too (obn $rc).")
        Session.epoch++
        Session.serial = c.serial
        Session.cloud = true
        Session.connected = true
        Session.synced = false
        Session.lastError = null
    }

    /** Applies queued obn events: connection changes and printer reports. */
    private fun drain() {
        // Polled under the lock, so two hosts cannot apply their events in the wrong order.
        synchronized(Session) {
            val events = runCatching { JSONArray(ObnNative.poll()) }.getOrNull() ?: return
            for (i in 0 until events.length()) {
                val e = events.optJSONObject(i) ?: continue
                if (e.optString("dev").let { it.isNotEmpty() && it != Session.serial }) continue
                when (e.optString("kind")) {
                    "connect" -> if (!Session.cloud) when (e.optInt("status")) {
                        0 -> { Session.connected = true; Session.lastError = null }
                        1 -> { Session.connected = false; Session.lastError = "Printer refused the connection: ${e.optString("text")}" }
                        else -> Session.connected = false
                    }
                    "message" -> Session.report.apply(e.optString("text"))
                }
            }
        }
    }

    /** Sends [payload]; returns the report the answer arrives in. Locked, so the session stays on this printer until it is sent. */
    private fun request(payload: JSONObject): BambuReport = synchronized(Session) {
        var report = ensureConnected()
        var rc = ObnNative.send(c.serial, payload.toString())
        if (rc != 0) {
            // The session may have dropped since the last report; connect again once.
            Session.connected = false
            report = ensureConnected()
            rc = ObnNative.send(c.serial, payload.toString())
        }
        if (rc != 0) throw IOException("Sending to the printer failed (obn $rc)")
        report
    }

    private fun pushAll() = request(JSONObject().put("pushing", JSONObject().put("sequence_id", BambuReport.nextSequence()).put("command", "pushall")))

    private fun requireCredentials() {
        val missing = ObnCredentials.missing(ObnCredentials.appContext())
        if (missing.isNotEmpty()) throw IOException("Import your slicer credentials first (missing: ${missing.joinToString()})")
    }

    override fun test(): String {
        requireCredentials()
        ensureConnected()
        pushAll()
        // The certificate exchange is a LAN step; through the cloud obn signs with the account's session.
        if (Session.cloud) return "Bambu Lab · ${c.serial} · connected through the Bambu cloud (LAN not reachable)"
        val certified = ObnNative.installCert(c.serial, CERT_TIMEOUT_MS)
        return "Bambu Lab · ${c.serial} · " + if (certified) "signed printing ready" else "connected, certificate exchange pending"
    }

    override fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping?, onProgress: (Float) -> Unit) {
        if (!startPrint) {
            // Plain file transfer needs no signature.
            FtpsClient(host, "bblp", c.apiKey).upload(file, remoteName, onProgress)
            return
        }
        requireCredentials()
        ensureConnected()
        // Opted in to cloud printing: obn's start_print uploads over the LAN when the printer is
        // reachable there, else through Bambu's cloud. Otherwise the signed LAN print as before.
        val cloudPrint = ObnCredentials.cloudSettings(ObnCredentials.appContext()).cloudPrint
        if (!cloudPrint && !ObnNative.installCert(c.serial, CERT_TIMEOUT_MS)) {
            throw IOException("The printer did not complete the certificate exchange; check the slicer credentials")
        }
        var failure: String? = null
        val rc = ObnNative.print(
            c.serial, host, c.apiKey, file.path, remoteName.removeSuffix(".gcode.3mf"),
            // The tray per filament (AmsMapping); without one, use_ams stays off.
            1, ams?.useAms ?: false, ams?.v0().orEmpty(), ams?.v1().orEmpty(), cloudPrint,
        ) { stage, code, message ->
            when (stage) {
                ObnNative.STAGE_UPLOAD -> onProgress((code.coerceIn(0, 100)) / 100f)
                ObnNative.STAGE_ERROR -> failure = message.ifBlank { "error $code" }
            }
        }
        if (rc != 0) throw IOException("Print failed (obn $rc${failure?.let { ": $it" } ?: ""})")
        onProgress(1f)
    }

    override fun status(): PrinterStatus {
        var report = BambuReport()
        var before = 0
        var epoch = 0
        val refresh = synchronized(Session) {
            report = ensureConnected()
            if (Session.synced) return@synchronized false
            before = report.fullCount
            report = pushAll()
            epoch = Session.epoch
            true
        }
        if (refresh) {
            report.await(4_000, ::drain) { report.fullCount > before }
            synchronized(Session) { if (Session.epoch == epoch) Session.synced = true }
        }
        drain()
        return report.status()
    }

    override fun fullStatus(): PrinterStatus {
        val old = ensureConnected()
        val before = old.trayCount
        val full = old.fullCount
        val report = pushAll()
        // A model without tray data sends none, also not in its complete report.
        report.await(5_000, ::drain) { report.trayCount > before || report.fullCount > full }
        return report.status()
    }

    override fun command(print: JSONObject): JSONObject? {
        val seq = BambuReport.nextSequence()
        val name = print.optString("command")
        // Another app's command (the desktop counts from 20000 too) may have left an answer under this number,
        // also one still queued in obn: ensureConnected() reads the queue first.
        ensureConnected().reply(seq, name)
        val report = request(JSONObject().put("print", JSONObject(print.toString()).put("sequence_id", seq)))
        var reply: JSONObject? = null
        report.await(REPLY_TIMEOUT_MS, ::drain) { report.reply(seq, name)?.also { reply = it } != null }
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
        // obn signs every {"print": ...} payload it sends.
        command(JSONObject().put("command", command).put("param", ""))
        return true
    }

    override fun close() {
        // Before the lock: a connect still waiting for this printer gives up and frees it.
        closed = true
        synchronized(Session) {
            if (!joined) return
            joined = false
            // The cloud channel stays subscribed; it is cheap and obn reconnects it itself.
            if (--Session.users == 0 && Session.connected && !Session.cloud) {
                ObnNative.disconnect()
                Session.connected = false
            }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val CERT_TIMEOUT_MS = 15_000
        const val REPLY_TIMEOUT_MS = 5_000L
        /** With the cloud as fallback, a printer the LAN does not reach is given up on sooner. */
        const val LAN_TRY_MS = 6_000L
        const val CLOUD_TIMEOUT_MS = 15_000
    }
}
