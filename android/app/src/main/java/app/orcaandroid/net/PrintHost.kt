package app.orcaandroid.net

import java.io.File
import org.json.JSONObject

/** The printer-host protocols the app can talk to. */
enum class HostType(val id: String, val label: String, val canUpload: Boolean, val hasWebUi: Boolean) {
    MOONRAKER("moonraker", "Klipper (Moonraker)", true, true),
    OCTOPRINT("octoprint", "OctoPrint", true, true),
    PRUSALINK("prusalink", "PrusaLink", true, true),
    DUET("duet", "Duet / RepRapFirmware", true, true),
    REPETIER("repetier", "Repetier-Server", true, true),
    ESP3D("esp3d", "ESP3D", true, true),
    MKS("mks", "MKS WiFi", true, false),
    BAMBU("bambu", "Bambu Lab (LAN)", true, false),
    BAMBU_SIGNED("bambu_signed", "Bambu Lab (signed, no LAN mode)", true, false),
    CREALITY("crealityprint", "Creality K1 / K2 (beta, not tried on a real printer)", true, true),
    ELEGOO("elegoolink", "Elegoo Centauri / Neptune (beta, not tried on a real printer)", true, true),
    OTHER("other", "Web UI only", false, true);

    companion object {
        /** Maps both our ids and the desktop's host_type values. */
        fun fromId(id: String?): HostType = entries.firstOrNull { it.id == id } ?: when (id) {
            null, "" -> MOONRAKER
            else -> OTHER
        }
    }
}

/**
 * Network access to a physical printer. For Bambu printers [url] is the IP address, [apiKey] the
 * LAN access code and [serial] the printer's serial number.
 */
data class PrinterConnection(
    val type: HostType = HostType.MOONRAKER,
    val url: String = "",
    val apiKey: String = "",
    /** Web UI to show in the device tab; empty = [url]. For Bambu printers a Bambuddy server's page, empty = none. */
    val webUrl: String = "",
    val serial: String = "",
) {
    val isConfigured get() = url.isNotBlank()

    /** A Bambu printer has no page of its own, but the user can add their Bambuddy server's next to the printer's controls. */
    val hasBambuddy get() = (type == HostType.BAMBU || type == HostType.BAMBU_SIGNED) && webUrl.isNotBlank()

    /** API address: the typed address without web UI fragment ("/#/"), query or trailing slash. */
    fun baseUrl(): String = normalizeUrl(url).substringBefore('#').substringBefore('?').trimEnd('/')
    fun webUiUrl(): String = normalizeUrl(webUrl.ifBlank { url })

    fun toJson(): String = JSONObject()
        .put("type", type.id).put("url", url).put("apiKey", apiKey).put("webUrl", webUrl).put("serial", serial).toString()

    companion object {
        fun fromJson(json: String): PrinterConnection = JSONObject(json).let {
            PrinterConnection(HostType.fromId(it.optString("type")), it.optString("url"), it.optString("apiKey"),
                it.optString("webUrl"), it.optString("serial"))
        }

        /** [url] with the port replaced by [port]; null if it already names a port explicitly. */
        fun withPort(url: String, port: Int): String? = runCatching {
            val u = java.net.URI(url)
            if (u.port != -1 || u.host == null) null
            else java.net.URI(u.scheme, null, u.host, port, u.path, null, null).toString().trimEnd('/')
        }.getOrNull()

        /** Adds "http://" when the user typed a bare host name or IP. */
        fun normalizeUrl(url: String): String {
            val u = url.trim().trimEnd('/')
            return if (u.isEmpty() || u.contains("://")) u else "http://$u"
        }
    }
}

/** A printer's current job state, for the device tab and the progress notification. */
data class PrinterStatus(
    val state: State,
    /** 0..1, or null when unknown. */
    val progress: Float? = null,
    val file: String? = null,
    val remainingSeconds: Long? = null,
    val nozzleTemp: Float? = null,
    val bedTemp: Float? = null,
    val message: String? = null,
    /** Bambu: what the printer currently shows (print error prompt, HMS items). */
    val alerts: List<PrinterAlert> = emptyList(),
    /** Bambu: loaded filaments (AMS slots, external spool). */
    val trays: List<PrinterTray> = emptyList(),
    val jobId: String? = null,
    val subtaskId: String? = null,
    /** Bambu: target temperatures and the current / total layer of the job. */
    val nozzleTarget: Float? = null,
    val bedTarget: Float? = null,
    val layer: Int? = null,
    val totalLayers: Int? = null,
    /** Bambu: diameter (mm) of the nozzle installed in the (first) toolhead, when reported. */
    val nozzleDiameter: Float? = null,
    /** Bambu: print speed level (1 silent .. 4 ludicrous), part fan in percent and chamber light, when reported. */
    val speedLevel: Int? = null,
    val partFan: Int? = null,
    val light: Boolean? = null,
    /** Bambu: how the camera's live view is served, when reported. */
    val camera: BambuCameraReport? = null,
    /** Bambu: a complete report has arrived, so what is missing here the printer does not have; else it may only not be known yet. */
    val complete: Boolean = false,
    /** Klipper: the labeled objects of the job; empty without its [exclude_object] module or without labels in the G-code. */
    val objects: List<PrintObject> = emptyList(),
) {
    enum class State { IDLE, PRINTING, PAUSED, FINISHED, STOPPED, ERROR, OFFLINE }

    val isActive get() = state == State.PRINTING || state == State.PAUSED

    /** Whether the list of objects to skip is offered: skipping the only object would be a cancel. */
    val offersSkip get() = isActive && objects.size >= 2

    /** Only one object is still being printed, so skipping it would be a cancel. */
    val oneObjectLeft get() = objects.count { !it.skipped } <= 1

    fun canSkip(o: PrintObject) = offersSkip && !oneObjectLeft && !o.skipped && o.hasSafeName
}

/** One object of a running job, as Klipper reports it. [x], [y]: its center on the bed (mm), when known. */
data class PrintObject(val name: String, val skipped: Boolean = false, val current: Boolean = false, val x: Float? = null, val y: Float? = null) {
    /**
     * Whether the name stays one parameter when it is sent as NAME="...". Klipper splits a script at newlines and reads the parameters
     * with shlex, where only a quote ends the text and only a backslash escapes in it (klippy/gcode.py, _process_commands and
     * _get_extended_params).
     */
    val hasSafeName get() = name.isNotBlank() && name.none { it == '"' || it == '\\' || it.isISOControl() }
}

/** One printer-host protocol. Implementations block; call them off the main thread. */
interface PrintHost {
    /** Checks that the host answers; returns a short description. */
    fun test(): String

    /** Uploads [file] as [remoteName]; with [startPrint] the host starts printing it right away. [ams]: Bambu tray per filament. */
    fun upload(file: File, remoteName: String, startPrint: Boolean, ams: AmsMapping? = null, onProgress: (Float) -> Unit)

    /**
     * Ends the [upload] that runs or is about to, which then throws [UploadCancelledException]. Once the printer has the job this
     * comes too late, and [upload] ends as usual. Not for the main thread; use the host for nothing else afterwards.
     */
    fun cancelUpload() {}

    /** Current job state, or null if the protocol cannot report it. */
    fun status(): PrinterStatus?

    /** After a [status] without an answer: the printer was reached and has no state to give, so waiting for one is no use. */
    val hasNoStatus: Boolean get() = false

    /** Pause/resume/cancel of the running job; false if unsupported. */
    fun control(action: JobAction): Boolean = false

    /** Klipper: leaves one object out of the rest of the running job, which can't be undone; false if unsupported or the name isn't safe to send. */
    fun skipObject(o: PrintObject): Boolean = false

    /** Starts a file already on the printer; false = not supported. */
    fun startUploaded(remoteName: String): Boolean = false

    /**
     * Bambu: sends one {"print": ...} command and returns the printer's reply (null if none came);
     * throws when the printer refuses it.
     */
    fun command(print: org.json.JSONObject): org.json.JSONObject? = throw UnsupportedOperationException("Not supported by this printer type")

    /** As [command], but without a reply the printer's state must show [done]; else throws [NotConfirmedException]. Never sends twice. */
    fun command(print: org.json.JSONObject, done: (PrinterStatus) -> Boolean): Unit = throw UnsupportedOperationException("Not supported by this printer type")

    /** Bambu: sends one {"system": ...} command (lights); throws when the printer refuses it. */
    fun systemCommand(system: org.json.JSONObject): Unit = throw UnsupportedOperationException("Not supported by this printer type")

    /** Bambu: the status right after a full report (pushall), with the loaded filaments. */
    fun fullStatus(): PrinterStatus? = status()

    /**
     * One still picture from the printer's camera; null = the host reports no camera, empty = no picture yet.
     */
    fun cameraSnapshot(): ByteArray? = null

    fun close() {}

    enum class JobAction { PAUSE, RESUME, CANCEL }

    companion object {
        fun create(c: PrinterConnection): PrintHost = when (c.type) {
            HostType.MOONRAKER -> MoonrakerHost(c)
            HostType.OCTOPRINT -> OctoPrintHost(c)
            HostType.PRUSALINK -> PrusaLinkHost(c)
            HostType.DUET -> DuetHost(c)
            HostType.REPETIER -> RepetierHost(c)
            HostType.ESP3D -> Esp3dHost(c)
            HostType.MKS -> MksHost(c)
            HostType.BAMBU -> BambuHost(c)
            HostType.BAMBU_SIGNED -> ObnHost(c)
            HostType.CREALITY -> CrealityHost(c)
            HostType.ELEGOO -> ElegooHost(c)
            HostType.OTHER -> WebOnlyHost(c)
        }
    }
}
