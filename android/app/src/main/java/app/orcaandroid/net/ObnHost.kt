package app.orcaandroid.net

import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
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
 * when the last host does. Two open hosts of different printers: see [beside].
 *
 * With the user's opt-in to the Bambu cloud ([ObnCredentials.CloudSettings]), a printer the LAN
 * does not reach is followed through the account instead: obn's cloud MQTT carries the same
 * reports and (signed) commands, and printing can go through Bambu's cloud.
 */
internal class ObnHost(private val c: PrinterConnection) : PrintHost {
    private val host = c.baseUrl().substringAfter("://").substringBefore(':').substringBefore('/')
    private var joined = false
    @Volatile private var closed = false
    /** Reads the printer's state while another printer's host has the obn session. */
    private var reader: BambuHost? = null
    private val cancel = UploadCancel()
    private val commands = BambuCommands(REPLY_TIMEOUT_MS, CONFIRM_TIMEOUT_MS, ::drain) { request(it) }

    /** Connects if needed; returns this printer's report (another host may move [Session] to its own printer at any time). */
    private fun ensureConnected(): BambuReport {
        if (c.serial.isBlank()) throw IOException("Enter the printer's serial number")
        val ctx = ObnCredentials.appContext()
        ObnCredentials.startAgent(ctx)
        synchronized(Session) {
            // A poll still running after a printer switch must not take the session back from the new printer.
            if (closed) throw IOException("The connection was closed")
            if (!joined) { Session.hosts += this; joined = true }
            drain()
            if (Session.connected && Session.serial == c.serial) return Session.report
            if (Session.serial != c.serial) Session.report = BambuReport()
            val cloud = ObnCredentials.cloudSettings(ctx).cloud
            val lanError = if (host.isBlank() || c.apiKey.isBlank()) IOException("Enter the printer's IP address and access code")
            else runCatching { connectLan(ctx, cloud) }.exceptionOrNull()
            if (lanError == null) return Session.report
            if (!cloud || closed) throw lanError
            connectCloud(lanError)
            return Session.report
        }
    }

    /** The LAN session (MQTT :8883); [cloud]: the cloud may take over when it fails. Called with [Session] locked. */
    private fun connectLan(ctx: android.content.Context, cloud: Boolean) {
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
        val deadline = System.currentTimeMillis() + if (cloud) LAN_TRY_MS else CONNECT_TIMEOUT_MS
        try {
            while (!Session.connected && System.currentTimeMillis() < deadline) {
                drain()
                Session.lastError?.let { throw IOException(it) }
                if (closed) throw IOException("The connection was closed")
                if (!Session.connected) Thread.sleep(200)
            }
            if (!Session.connected) throw IOException("The printer did not answer on $host (MQTT :8883)")
        } catch (e: IOException) {
            // Until it is told to stop, obn tries again every second. Beside the cloud that is the way back to the LAN, but not with a refused code.
            if (!cloud || closed || Session.lastError != null) ObnNative.disconnect()
            throw e
        }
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
            Session.apply(events)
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

    private fun pushAll() = request(BambuReport.pushAll())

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
            FtpsClient(host, "bblp", c.apiKey, cancel = cancel).upload(file, remoteName, onProgress)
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
        val name = remoteName.removeSuffix(".gcode.3mf")
        // After a (re)connect the report may be empty or old. A cloud print is not confirmed below.
        val before = if (cloudPrint) null else commands.freshStatus(ensureConnected())
        val report = ensureConnected()
        report.anyReply(BambuCommands.PRINT)
        val started = BambuCommands.printStarted(name, before)
        var failure: String? = null
        // ObnNative.print() forgets an earlier cancel when it starts, so its progress calls repeat it.
        val rc = cancel.run(ObnNative::cancelPrint, resultTells = true) {
            ObnNative.print(
                c.serial, host, c.apiKey, file.path, name,
                // The tray per filament (AmsMapping); without one, use_ams stays off.
                1, ams?.useAms ?: false, ams?.v0().orEmpty(), ams?.v1().orEmpty(), cloudPrint,
            ) { stage, code, message ->
                if (cancel.isCancelled) ObnNative.cancelPrint()
                when (stage) {
                    ObnNative.STAGE_UPLOAD -> onProgress((code.coerceIn(0, 100)) / 100f)
                    ObnNative.STAGE_ERROR -> failure = message.ifBlank { "error $code" }
                }
            }
        }
        // With 0 the printer has the job, also when the cancel came meanwhile.
        if (rc != 0) cancel.check()
        if (rc != 0) throw IOException("Print failed (obn $rc${failure?.let { ": $it" } ?: ""})")
        onProgress(1f)
        // obn only knows that the command was sent. A cloud print shows up in the report much later.
        if (!cloudPrint) commands.confirm(BambuCommands.PRINT, report, { it.anyReply(BambuCommands.PRINT) }, started)
    }

    /**
     * [read] over an own, unsigned connection while the session serves another open host's printer: taking it
     * for each poll would make two printers disconnect each other all the time. Only commands and prints take it.
     * Null = read through the session.
     */
    private fun beside(read: (BambuHost) -> PrinterStatus?): PrinterStatus? {
        val own = synchronized(Session) {
            if (closed) throw IOException("The connection was closed")
            val others = Session.hosts.filter { it !== this && !it.closed }.map { it.c.serial }
            if (host.isBlank() || c.apiKey.isBlank() || !readsBeside(Session.serial, c.serial, others)) {
                reader?.close()
                reader = null
                return null
            }
            reader ?: BambuHost(c).also { reader = it }
        }
        return try {
            read(own)
        } catch (e: IOException) {
            if (closed || !ObnCredentials.cloudSettings(ObnCredentials.appContext()).cloud) throw e
            // Only the cloud reaches this printer, and that needs the session.
            null
        }
    }

    override fun cancelUpload() = cancel.cancel()

    override fun status(): PrinterStatus {
        beside { it.status() }?.let { return it }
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
            report.await(4_000, ::drain) { closed || report.fullCount > before }
            synchronized(Session) { if (Session.epoch == epoch) Session.synced = true }
        }
        drain()
        return report.status()
    }

    override fun fullStatus(): PrinterStatus? {
        var read = false
        beside { host -> host.fullStatus().also { read = true } }.let { if (read) return it }
        val old = ensureConnected()
        var before = old.trayCount
        var full = old.fullCount
        val report = pushAll()
        // The session served another printer meanwhile: a new report, which counts from the start.
        if (report !== old) { before = 0; full = 0 }
        // A model without tray data sends none, also not in its complete report.
        val answered = report.await(5_000, ::drain) { report.trayCount > before || report.fullCount > full }
        // Without an answer the trays are only right when no change of them can have been missed.
        return report.takeIf { answered || synchronized(Session) { Session.report === it && Session.current } }?.status()
    }

    // ensureConnected() reads obn's queue first, so an old answer still in it is found too.
    override fun command(print: JSONObject): JSONObject? = commands.send(print, ensureConnected())

    override fun command(print: JSONObject, done: (PrinterStatus) -> Boolean) = commands.sendConfirmed(print, ensureConnected(), done)

    override fun systemCommand(system: JSONObject) {
        request(JSONObject().put("system", JSONObject(system.toString()).put("sequence_id", BambuReport.nextSequence())))
    }

    override fun control(action: PrintHost.JobAction): Boolean {
        // obn signs every {"print": ...} payload it sends.
        commands.sendConfirmed(BambuCommands.jobCommand(action), ensureConnected()) { BambuCommands.shows(action, it) }
        return true
    }

    override fun close() {
        // Before the lock: a connect still waiting for this printer gives up and frees it.
        closed = true
        // Another printer's connect can hold the lock for many seconds, and the print notification closes its host on the main thread.
        thread(name = "obn-close") {
            synchronized(Session) {
                reader?.close()
                reader = null
                if (joined && Session.leave(this)) ObnNative.disconnect()
                joined = false
            }
        }
    }

    companion object {
        private val Session = ObnSession()

        /** Whether the printer [own] is read beside the session: that is on the printer [session] of one of the [others], the other open hosts. */
        internal fun readsBeside(session: String?, own: String, others: List<String>) = session != null && session != own && session in others

        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val CERT_TIMEOUT_MS = 15_000
        private const val REPLY_TIMEOUT_MS = 5_000L
        private const val CONFIRM_TIMEOUT_MS = 15_000L
        /** With the cloud as fallback, a printer the LAN does not reach is given up on sooner. */
        private const val LAN_TRY_MS = 6_000L
        private const val CLOUD_TIMEOUT_MS = 15_000
    }
}

/** The process-wide obn session and the printer state its reports build up. It makes no call to obn itself; guarded by its own lock. */
internal class ObnSession {
    var serial: String? = null
    var connected = false
    /** The snapshot has been refreshed by a pushall since the last (re)connect; the printer sends only changes otherwise. */
    var synced = false
        set(value) {
            field = value
            if (!value) fullBefore = report.fullCount
        }
    /** The complete reports there were when changes may have been missed. */
    private var fullBefore = 0
    /** A complete report came since the last (re)connect: the snapshot misses no change. */
    val current get() = report.fullCount > fullBefore
    var lastError: String? = null
    /** Counts the (re)connects, so a caller that waited can tell whether the session is still the one it asked. */
    var epoch = 0
    /** The open hosts that took the session, now or before. */
    val hosts = ArrayList<ObnHost>()
    var report = BambuReport()
    /** Connected through the cloud channel rather than the LAN. */
    var cloud = false

    /** Applies events of [ObnNative.poll]. */
    fun apply(events: JSONArray) {
        for (i in 0 until events.length()) {
            val e = events.optJSONObject(i) ?: continue
            if (e.optString("dev").let { it.isNotEmpty() && it != serial }) continue
            when (e.optString("kind")) {
                "connect" -> if (!cloud) when (e.optInt("status")) {
                    // obn reports its own end of a session as status 0 too (LanSession: "mqtt disconnect rc=...").
                    0 -> if (e.optString("text").startsWith("mqtt disconnect")) connected = false else up()
                    1 -> { connected = false; lastError = "Printer refused the connection: ${e.optString("text")}" }
                    else -> connected = false
                }
                "server" -> if (cloud) up()
                "message" -> report.apply(e.optString("text"))
            }
        }
    }

    /**
     * The open [host] was closed. True when it was the last, and obn is to end its LAN session: also one that never
     * came up, as obn tries again every second until it is told to stop.
     */
    fun leave(host: ObnHost): Boolean {
        hosts -= host
        if (hosts.isNotEmpty()) return false
        // The cloud channel stays subscribed, it is cheap and obn reconnects it itself. But its reports overflow the queue while nobody reads it.
        synced = false
        if (!cloud) connected = false
        return true
    }

    /** A new connection, also one obn made by itself after a drop: what changed in between is not known. */
    private fun up() {
        connected = true
        synced = false
        epoch++
        lastError = null
    }
}
