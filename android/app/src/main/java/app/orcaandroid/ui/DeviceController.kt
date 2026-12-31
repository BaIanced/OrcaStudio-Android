package app.orcaandroid.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.orcaandroid.R
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrintHistoryEntry
import app.orcaandroid.core.SessionFiles
import app.orcaandroid.net.AmsMapping
import app.orcaandroid.net.BambuCommands
import app.orcaandroid.net.BambuReport
import app.orcaandroid.net.Discovery
import app.orcaandroid.net.HmsCatalog
import app.orcaandroid.net.HostType
import app.orcaandroid.net.HttpStatusException
import app.orcaandroid.net.NotConfirmedException
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrintObject
import app.orcaandroid.net.PrintQueuedException
import app.orcaandroid.net.PrinterAlert
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterControl
import app.orcaandroid.net.PrinterModel
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.PrinterTray
import app.orcaandroid.net.TempLimits
import app.orcaandroid.net.UploadCancelledException
import app.orcaandroid.service.PrintMonitorRules
import app.orcaandroid.service.PrintMonitorService
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The connection to the physical printer: setup, discovery, upload, job status and control. */
class DeviceController(private val store: Store) {
    private val settings = store.settings
    private val container = store.container

    init {
        // A send belongs to the app, not to the window that started it: each window shows it and what became of it.
        store.scope.launch {
            container.upload.collect { upload ->
                val ended = store.value.device.upload is UploadState.Running && upload !is UploadState.Running
                store.update { it.copy(device = it.device.copy(upload = upload)) }
                if (ended) {
                    val all = withContext(Dispatchers.IO) { store.printHistory.load() }
                    store.update { it.copy(device = it.device.copy(printHistory = all)) }
                }
            }
        }
        store.scope.launch {
            container.sendProblem.filterNotNull().collect {
                container.sendProblem.value = null
                store.showError(it)
            }
        }
    }

    /** Set by the view model; builds the file name and the .gcode.3mf for uploads. */
    lateinit var files: FileController

    /** "Connect a printer" was tapped outside the Device tab: that tab opens the connection dialog and clears this. */
    var connectionDialogRequested by mutableStateOf(false)

    /** The Device tab shows the Bambuddy page instead of the printer. Kept here, as the tab forgets its state when another one opens. */
    var bambuddyTab by mutableStateOf(false)

    fun setConnection(connection: PrinterConnection?) {
        val printer = store.value.device.printer ?: return
        settings.setConnection(printer, connection)
        leaveConnection(connection)
        store.update { it.copy(device = it.device.copy(connection = connection)) }
    }

    /** Before [next] replaces the connection: drops what belongs to the old one, its status and the questions about a print on it. */
    private fun leaveConnection(next: PrinterConnection?) {
        if (store.value.device.connection == next) return
        store.container.printerStatus.value = null
        answeredAt = null
        val asked = store.value.device.amsPrompt != null
        pendingPrint = null
        sendAnyway = null
        store.update { it.copy(device = it.device.copy(printerStatus = null, printerStatusError = null, printerNoStatus = false, amsPrompt = null, mismatchPrompt = null)) }
        if (asked) store.toast(store.str(R.string.print_printer_changed))
    }

    /** Loads the saved connection of the printer and the print host its preset names, if any. */
    fun refreshConnection() {
        val connection = store.value.device.printer?.let(settings::connection)
        leaveConnection(connection)
        val suggested = presetConnection(store.value.device.presetValues[PresetType.PRINTER].orEmpty())
        store.update { it.copy(device = it.device.copy(connection = connection, suggestedConnection = suggested)) }
    }

    suspend fun testConnection(connection: PrinterConnection): String = withHost(connection) { it.test() }

    private var discoveryJob: Job? = null

    fun startDiscovery() {
        if (discoveryJob?.isActive == true) return
        store.update { it.copy(device = it.device.copy(discovered = emptyList(), discovering = true)) }
        discoveryJob = store.scope.launch {
            withTimeoutOrNull(DISCOVERY_MS) {
                Discovery(store.app).scan().collect { p -> store.update { it.copy(device = it.device.copy(discovered = it.device.discovered + p)) } }
            }
            store.update { it.copy(device = it.device.copy(discovering = false)) }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        store.update { it.copy(device = it.device.copy(discovering = false)) }
    }

    /**
     * Sends the shown G-code to the connected printer, optionally starting the print. A Bambu print
     * with an AMS first asks which tray each used filament prints from ([UiState.amsPrompt]), as the
     * desktop's print dialog does; [confirmPrint] then starts it.
     */
    fun upload(startPrint: Boolean): Job {
        // The state of the tap for the whole send: another plate may be shown before the file is made.
        val s = store.value
        val slicedAt = s.slicing.shownResult?.let { File(it.gcodeFile).lastModified() } ?: 0
        return upload(s, slicedAt, startPrint, confirmed = false)
    }

    private fun upload(s: UiState, slicedAt: Long, startPrint: Boolean, confirmed: Boolean): Job = store.launch {
        val result = s.slicing.shownResult ?: return@launch
        val target = target() ?: return@launch
        val connection = target.connection
        when (sendStep(result, s.device.printer, connection, container.upload.value is UploadState.Running, confirmed)) {
            SendStep.NOTHING -> return@launch
            SendStep.BLOCKED -> return@launch store.showError(ErrorText(store.str(R.string.print_blocked), details = result.blockers.joinToString("\n")))
            SendStep.ASK_MODEL -> {
                asksForModel(s.device.printer, connection, startPrint) { upload(s, slicedAt, startPrint, confirmed = true) }
                return@launch
            }
            SendStep.SEND -> Unit
        }
        inApp(target, startPrint) {
            val bambu = sendsArchive(connection.type, s.slicing.shownGcode!!)
            val gcodeName = files.gcodeFileName(s.slicing.previewPlate)
            val name = if (bambu) archiveName(gcodeName) else gcodeName
            val log = if (result.external) null else historyEntry(s.device, result, gcodeName.removeSuffix(".gcode"), name, startPrint)
            // Under the lock a window opened meanwhile waits for, before it gives the engine other presets.
            val file = SessionFiles.lock.withLock {
                // Slicing the plate again since the tap replaced the file that was checked and shown.
                check(withContext(Dispatchers.IO) { File(result.gcodeFile).lastModified() } == slicedAt) { store.str(R.string.gcode_3mf_resliced) }
                if (bambu) files.exportGcode3mf(connection.type.name, s)!! else files.exportedGcode(connection.type.name, gcodeName, s)!!
            }
            dispatch(Outgoing(target, file, name, log, s.device.filaments.size), startPrint, bambu)
        }
    }

    /** Runs the send [work] so that closing the window does not end it. It has set [endSend] when it returns. */
    private suspend fun inApp(target: PrintTarget, startPrint: Boolean, work: suspend () -> Unit) {
        // Another window may have started one since the caller looked.
        if (container.upload.value is UploadState.Running) return
        container.sendCancelled = false
        container.sendProblem.value = null
        container.upload.value = UploadState.Running(0f, startPrint, target.printer)
        store.update { it.copy(device = it.device.copy(amsPrompt = null)) }
        PrintMonitorService.startSend(store.app, target.printer)
        container.appScope.launch(Dispatchers.Main.immediate) {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("OrcaStore", "send failed", e)
                endSend(target, null, store.errorText(e))
            } catch (e: OutOfMemoryError) {
                android.util.Log.w("OrcaStore", "send ran out of memory", e)
                endSend(target, null, ErrorText(store.str(R.string.out_of_memory)))
            } finally {
                if (container.upload.value is UploadState.Running) container.upload.value = null
            }
        }.join()
    }

    /** Ends the send with [result] or [problem]. A notification says so (or says [notice]) when no window is on the screen. */
    private fun endSend(target: PrintTarget, result: UploadState.Done?, problem: ErrorText? = null, notice: String? = null) {
        container.upload.value = result
        if (problem != null) container.sendProblem.value = problem
        val text = notice ?: problem?.let { listOfNotNull(it.error, it.hint).joinToString("\n") } ?: return
        PrintMonitorService.notifyIfHidden(store.app, target.printer, text)
    }

    /** A file on its way to [target]. [log]: its entry for the print history (null: not logged, as a reprint); [filamentCount]: the project's slots. */
    private class Outgoing(val target: PrintTarget, val file: File, val name: String, val log: PrintHistoryEntry?, val filamentCount: Int)

    /** The selected printer with its own connection ([DeviceState.connection] follows a moment after a switch). */
    private fun target(): PrintTarget? {
        val printer = store.value.device.printer ?: return null
        return PrintTarget(printer, settings.connection(printer) ?: return null)
    }

    /** Sends [out] (a Bambu print first asks for the trays, see [confirmPrint]). Returns after the send or the tray prompt. */
    private suspend fun dispatch(out: Outgoing, startPrint: Boolean, bambu: Boolean) {
        val connection = out.target.connection
        val used = if (startPrint && bambu) withContext(Dispatchers.IO) { AmsMapping.usedFilaments(out.file) } else emptyList()
        if (used.isNotEmpty()) {
            val status = try { withHost(connection) { it.fullStatus() } } catch (e: IOException) {
                if (container.sendCancelled) return sendEnded(out)
                throw PrinterFailure(e)
            }
            if (container.sendCancelled) return sendEnded(out)
            when (stepAfterReport(status, connection, store.value.device.connection)) {
                TrayStep.SEND -> {}
                TrayStep.NO_ANSWER -> throw noTrays()
                TrayStep.PRINTER_CHANGED -> {
                    val text = store.str(R.string.print_printer_changed)
                    // Without a window of its own any more, as an error the next one shows.
                    if (!store.scope.isActive) return endSend(out.target, null, ErrorText(text))
                    endSend(out.target, null, notice = text)
                    return store.toast(text)
                }
                TrayStep.ASK -> {
                    if (!store.scope.isActive) return endSend(out.target, null, ErrorText(store.str(R.string.send_trays_closed)))
                    val trays = status?.trays.orEmpty()
                    pendingPrint = out
                    val count = maxOf(out.filamentCount, used.maxOf { it.id } + 1)
                    store.update { it.copy(device = it.device.copy(amsPrompt = AmsPrompt(used, trays, AmsMapping.auto(used, trays), count))) }
                    endSend(out.target, null, notice = store.str(R.string.send_trays_waiting))
                    return
                }
            }
        }
        send(out, startPrint, null)
    }

    /** Sends a file of the print history again and starts it; asks first when it was sliced for another printer model, as [upload] does. */
    fun reprint(entry: PrintHistoryEntry, confirmed: Boolean = false): Job = store.launch {
        val target = target() ?: return@launch
        if (container.upload.value is UploadState.Running) return@launch
        val file = store.printHistory.file(entry) ?: return@launch store.toast(store.str(R.string.history_file_missing))
        if (!confirmed && asksForModel(entry.printer, target.connection, true) { reprint(entry, confirmed = true) }) return@launch
        inApp(target, true) {
            dispatch(Outgoing(target, file, entry.sentName, null, entry.filaments.size), true, entry.sentName.endsWith(".3mf"))
        }
    }

    fun historyThumbnail(entry: PrintHistoryEntry): File? = store.printHistory.thumbnail(entry)

    fun removeHistory(entry: PrintHistoryEntry) = store.launch {
        val all = withContext(Dispatchers.IO) { store.printHistory.remove(entry) }
        store.update { it.copy(device = it.device.copy(printHistory = all)) }
    }

    /** Logs what was just sent, with the sent file for a reprint (reprints themselves are not logged again). */
    private suspend fun logSent(out: Outgoing) {
        val now = System.currentTimeMillis()
        val entry = out.log?.copy(id = now.toString(), time = now) ?: return
        withContext(Dispatchers.IO) { runCatching { store.printHistory.add(entry, out.file) } }
    }

    /** What the model warning ([DeviceState.mismatchPrompt]) holds back: an upload or a reprint. */
    private var sendAnyway: (() -> Unit)? = null

    /** Shows the model warning and keeps [send] for its answer when the preset [slicedFor] and the printer of [connection] are known to differ. */
    private fun asksForModel(slicedFor: String?, connection: PrinterConnection, startPrint: Boolean, send: () -> Unit): Boolean {
        val (sliced, connected) = PrinterModel.mismatch(slicedFor, connection.serial) ?: return false
        sendAnyway = send
        store.update { it.copy(device = it.device.copy(mismatchPrompt = MismatchPrompt(sliced, connected, startPrint))) }
        return true
    }

    fun dismissMismatch() {
        sendAnyway = null
        store.update { it.copy(device = it.device.copy(mismatchPrompt = null)) }
    }

    /** Sends anyway after the user confirmed the model warning. */
    fun confirmMismatch() {
        val send = sendAnyway ?: return
        dismissMismatch()
        send()
    }

    /** The exported archive waiting for the user's tray choice, with the printer whose trays the question lists. */
    private var pendingPrint: Outgoing? = null

    /** Starts the print waiting in [UiState.amsPrompt] with [choice] (filament slot → tray). */
    fun confirmPrint(choice: Map<Int, PrinterTray>) = store.launch {
        val prompt = store.value.device.amsPrompt ?: return@launch
        val out = pendingPrint ?: return@launch
        // Another window's send; the question stays.
        if (container.upload.value is UploadState.Running) return@launch
        if (store.value.device.connection != out.target.connection) {
            cancelPrint()
            return@launch store.toast(store.str(R.string.print_printer_changed))
        }
        pendingPrint = null
        inApp(out.target, true) { send(out, true, AmsMapping(prompt.filamentCount, choice)) }
    }

    fun cancelPrint() {
        pendingPrint = null
        store.update { it.copy(device = it.device.copy(amsPrompt = null)) }
    }

    fun cancelUpload() = container.cancelSend()

    private suspend fun send(out: Outgoing, startPrint: Boolean, ams: AmsMapping?) {
        var unconfirmed: String? = null
        var queued = false
        try {
            if (container.sendCancelled) throw UploadCancelledException()
            container.liveHost.upload(out.target.connection) { host ->
                host.upload(out.file, out.name, startPrint, ams) { p -> container.upload.value = UploadState.Running(p, startPrint, out.target.printer) }
            }
        } catch (_: UploadCancelledException) {
            return sendEnded(out)
        } catch (e: NotConfirmedException) {
            // The file is there and the print may be running: logged and watched like a confirmed one.
            unconfirmed = e.message
        } catch (_: PrintQueuedException) {
            // Sent, but no print to watch yet.
            queued = true
        } catch (e: IOException) {
            throw PrinterFailure(e)
        }
        logSent(out)
        if (!store.value.chrome.guideDone) { store.settings.guideDone = true; store.update { it.copy(chrome = it.chrome.copy(guideDone = true)) } }
        // Before the end of the send, after which the service would stop.
        if (startPrint && !queued) PrintMonitorService.startAfterSend(store.app, out.target.printer)
        if (unconfirmed != null) endSend(out.target, null, ErrorText(unconfirmed))
        else {
            val message = store.str(if (queued) R.string.print_queued else if (startPrint) R.string.print_started else R.string.sent_to_printer)
            // A started print has the monitor's notification.
            endSend(out.target, UploadState.Done(message), notice = message.takeIf { queued || !startPrint })
        }
    }

    /** The user cancelled the send. */
    private fun sendEnded(out: Outgoing) {
        endSend(out.target, null)
        store.toast(store.str(R.string.send_cancelled))
    }

    /** Shows the print progress as a notification (foreground service). */
    fun monitorPrinter() = store.value.device.printer?.let { runCatching { PrintMonitorService.start(store.app, it, awaitStart = false) } }

    fun controlJob(action: PrintHost.JobAction) = store.launch {
        val connection = store.value.device.connection ?: return@launch
        withHost(connection) { it.control(action) }
        refreshStatus()
    }

    /** Klipper: leaves [o] out of the rest of the print; the status poll then shows it as skipped. */
    fun skipObject(o: PrintObject) = store.launch {
        val connection = store.value.device.connection ?: return@launch
        withHost(connection) { it.skipObject(o) }
        refreshStatus()
    }

    /** Sends a manual control (temperature, speed, fan, light, jog); the status poll shows the printer's report of it. */
    /** The hottest targets the printer with [serial] takes, from the desktop's file about its model. */
    suspend fun tempLimits(serial: String): TempLimits = withContext(Dispatchers.IO) {
        TempLimits.read(File(store.resources.resourcesDir, "printers"), serial)
    }

    fun sendControl(control: PrinterControl) = store.launch {
        val connection = store.value.device.connection ?: return@launch
        try {
            withHost(connection) { host ->
                control.print?.let { print -> host.command(print) { BambuCommands.shows(print, it) } }
                // The light's command gets no reply; the status shows it.
                control.system?.let { host.systemCommand(it) }
            }
        } catch (e: IOException) {
            if (store.value.device.connection != connection) return@launch
            if (e is NotConfirmedException) return@launch showUnconfirmed()
            // As an error of its own: the status poll clears printerStatusError, and the panel shows that only without a status.
            throw PrinterFailure(e)
        }
    }

    /** Answers the printer's prompt for [alert] with one of its buttons, as the desktop's error dialog does. */
    fun answerAlert(alert: PrinterAlert, button: Int) = store.launch {
        val connection = store.value.device.connection ?: return@launch
        val status = store.value.device.printerStatus ?: return@launch
        val command = BambuReport.alertCommand(button, alert, status) ?: return@launch
        try {
            withHost(connection) { it.command(command, BambuCommands.answered(command, alert, status)) }
        } catch (_: NotConfirmedException) {
            if (store.value.device.connection != connection) return@launch
            showUnconfirmed()
        }
        refreshStatus()
    }

    /** A command was sent once, but the printer neither answered it nor showed its effect: the user has to look. */
    private fun showUnconfirmed() = store.update { it.copy(chrome = it.chrome.copy(error = store.str(R.string.printer_command_unconfirmed))) }

    /** Refreshes the printer status once (device tab). */
    fun refreshStatus() = store.launch { refreshNow() }

    /**
     * Polls the status while the Device tab shows its printer. One host stays open meanwhile, so the controls
     * and the polls reuse its connection instead of connecting (TLS + MQTT) for each, and the printer's
     * changes are not missed between polls.
     */
    suspend fun pollStatus() {
        container.liveHost.hold {
            var misses = 0
            while (true) {
                misses = if (refreshNow()) 0 else misses + 1
                delay(pollDelayMs(misses))
            }
        }
    }

    /** When the shown printer last answered a status poll ([SystemClock.elapsedRealtime]). */
    private var answeredAt: Long? = null

    /** False when the printer did not answer. */
    private suspend fun refreshNow(): Boolean {
        val connection = store.value.device.connection ?: return true
        var noStatus = false
        val result = container.liveHost.poll(connection) { host -> runCatching { host.status().also { noStatus = it == null && host.hasNoStatus }?.let { HmsCatalog.describe(store.app, connection.serial, it) } } }
            // Broken off by a call for another printer (a switch, a test in the connection dialog).
            ?: return true
        // A late answer of the printer shown before: its state and job buttons must not appear under this one.
        if (!PrintMonitorRules.showsInDeviceTab(connection, store.value.device.connection)) return true
        val now = SystemClock.elapsedRealtime()
        val error = result.exceptionOrNull()
        // Display only: a print reads its own full report (see dispatch).
        if (error != null && store.container.printerStatus.value != null && keepsLastStatus(error, answeredAt?.let { now - it })) return false
        if (error == null) answeredAt = now
        store.container.printerStatus.value = result.getOrNull()
        store.update { it.copy(device = it.device.copy(printerStatusError = error?.let { e -> e.message ?: e.toString() }, printerNoStatus = noStatus)) }
        return error == null
    }

    /** The filaments loaded in the connected printer (AMS slots, external spool), from a full report. */
    suspend fun loadedFilaments(): List<PrinterTray> {
        val connection = store.value.device.connection?.takeIf { it.type.isBambu }
            ?: throw IOException(store.str(R.string.sync_filaments_no_bambu))
        return (withHost(connection) { it.fullStatus() } ?: throw noTrays()).trays
    }

    private fun noTrays() = PrinterFailure(SocketTimeoutException("The printer did not answer with its loaded filaments"))

    private suspend fun <T> withHost(connection: PrinterConnection, block: (PrintHost) -> T): T = container.liveHost.use(connection, block)

    private companion object {
        const val DISCOVERY_MS = 20_000L
    }
}

/**
 * What a printer preset with [values] says about its connection, for a printer without a saved one (a saved one, and so the
 * type the user picked, goes first). Without a print_host only the host type, which the connection dialog then starts with;
 * null: the preset says nothing. "octoprint" is the slicer's default, which every preset without a host type has, so without
 * a host it names no protocol. A type the app does not know is left alone there too (some of those printers answer as Moonraker).
 */
internal fun presetConnection(values: Map<String, String>): PrinterConnection? {
    val host = values["print_host"].orEmpty().trim('"')
    val id = values["host_type"]
    val type = HostType.fromId(id)
    if (host.isBlank()) return if (id == HostType.OCTOPRINT.id || type == HostType.OTHER) null else PrinterConnection(type)
    return PrinterConnection(
        type = type,
        url = host,
        apiKey = values["printhost_apikey"].orEmpty().trim('"'),
        webUrl = values["print_host_webui"].orEmpty().trim('"'),
    )
}

/**
 * Whether the Device tab keeps the last status after a poll that failed with [error], [sinceAnswerMs] after the printer last
 * answered (null: never): a short gap in the Wi-Fi must not empty the panel. A refused access shows at once.
 */
internal fun keepsLastStatus(error: Throwable, sinceAnswerMs: Long?): Boolean =
    sinceAnswerMs != null && sinceAnswerMs < STATUS_KEPT_MS && !accessRefused(error)

private const val STATUS_KEPT_MS = 15_000L

/** The wait before the next status poll after [misses] failed ones in a row: without a connection each is a whole login, also with a refused access code. */
internal fun pollDelayMs(misses: Int): Long = if (misses < 3) 1_000 else 5_000

/** Whether [e] says that the printer answered and refused the access code, password or API key. */
internal fun accessRefused(e: Throwable): Boolean =
    e is HttpStatusException && (e.code == 401 || e.code == 403) || ACCESS_REFUSED.containsMatchIn(e.message.orEmpty())

// The last one is the MQTT code in the signed connection's event: 4 = bad user name or password, 5 = not authorized (the desktop reads 5 so too).
private val ACCESS_REFUSED = Regex("access code|password|not authori[sz]ed|refused the connection: [45]\\b", RegexOption.IGNORE_CASE)

/** [trayStep], but a complete report without trays prints whatever else it leaves out: some models never report progress, nozzle or bed. */
internal fun stepAfterReport(status: PrinterStatus?, readFrom: PrinterConnection, shown: PrinterConnection?): TrayStep =
    if (status?.complete == true && status.trays.isEmpty()) TrayStep.SEND else trayStep(status, readFrom, shown)

/**
 * A print / send that failed. [unreachable]: the printer could not be reached at all (off, on another network), so the UI
 * shows "The printer did not answer" and the Wi-Fi hint. Any other cause keeps its own sentence (a refused access code, a
 * missing serial number), unless that holds raw text ([hasRawNetworkText]): then a plain sentence, the text under "Details".
 */
class PrinterFailure(cause: IOException) : Exception(cause.message ?: cause.toString(), cause) {
    val unreachable = printerUnreachable(cause)
}

/** Whether [e] (or what caused it) says that nothing answered at the printer's address: no route, refused, timed out. */
internal fun printerUnreachable(e: Throwable): Boolean {
    var t: Throwable? = e
    repeat(5) {
        val x = t ?: return false
        if (x is java.net.ConnectException || x is java.net.NoRouteToHostException || x is java.net.SocketTimeoutException ||
            x is java.net.UnknownHostException || x is java.net.PortUnreachableException) return true
        val m = x.message.orEmpty()
        if (UNREACHABLE_MARKS.any { m.contains(it, ignoreCase = true) }) return true
        t = x.cause
    }
    return false
}

private val UNREACHABLE_MARKS = listOf("did not answer", "EHOSTUNREACH", "ENETUNREACH", "ECONNREFUSED", "ETIMEDOUT", "failed to connect", "timed out")

/** Text that belongs under "Details", not in a sentence: an address, a URL, a port, an errno name, a library or protocol code. */
internal fun hasRawNetworkText(text: String) = RAW_NETWORK_TEXT.containsMatchIn(text)

private val RAW_NETWORK_TEXT = Regex("""\d+\.\d+\.\d+|://|:\d{2,5}\b|\bE[A-Z]{5,}\b|\(obn |\bFTP: |\bHTTP \d""")
