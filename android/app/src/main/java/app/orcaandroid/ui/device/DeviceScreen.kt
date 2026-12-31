package app.orcaandroid.ui.device

import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.orcaandroid.net.ObnCredentials
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import app.orcaandroid.ui.components.KeyboardOnOk
import app.orcaandroid.ui.components.rowKeys
import app.orcaandroid.ui.components.verticalFocusScroll
import app.orcaandroid.ui.components.verticalTextScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.orcaandroid.R
import app.orcaandroid.net.BambuReport
import app.orcaandroid.net.DiscoveredPrinter
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrintObject
import app.orcaandroid.net.PrinterAlert
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.WIDE_LAYOUT
import app.orcaandroid.ui.components.ConfirmDialog
import app.orcaandroid.ui.components.PickerField
import app.orcaandroid.ui.components.PickerItem
import app.orcaandroid.ui.components.formatDuration
import app.orcaandroid.ui.theme.TouchTarget
import app.orcaandroid.ui.prepare.ColorDot
import app.orcaandroid.ui.prepare.SwitchRow
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.orcaandroid.ui.prepare.Tip
import app.orcaandroid.ui.preview.AmsMappingDialog
import app.orcaandroid.ui.preview.MismatchDialog

/** Device tab: printer status and job control, plus the printer's own web UI (Mainsail, Fluidd, ...). */
@Composable
fun DeviceScreen(state: UiState, vm: AppViewModel) {
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(vm.device.connectionDialogRequested) {
        if (vm.device.connectionDialogRequested) {
            vm.device.connectionDialogRequested = false
            editing = true
        }
    }
    val connection = state.device.connection
    val owner = LocalLifecycleOwner.current
    if (connection == null || !connection.isConfigured) {
        NotConnected(state, vm) { editing = true }
    } else {
        LaunchedEffect(connection, owner) {
            // The print monitor service follows a running print in the background.
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.device.pollStatus() }
        }
        // A slim bar above the web UI, so Mainsail/Fluidd keep the full width.
        Column(Modifier.fillMaxSize()) {
            StatusBar(state, vm, connection) { editing = true }
            // These hosts show their web UI, so their camera sits above it.
            if (connection.type == HostType.MOONRAKER || connection.type == HostType.PRUSALINK) CameraCard(connection)
            // A page (and its load error) per address: another printer must not keep the page of the one before.
            val bambuddyTab = vm.device.bambuddyTab
            if (connection.hasBambuddy) TabRow(selectedTabIndex = if (bambuddyTab) 1 else 0) {
                Tab(!bambuddyTab, { vm.device.bambuddyTab = false }, text = { app.orcaandroid.ui.TabLabel(stringResource(R.string.printer)) })
                Tab(bambuddyTab, { vm.device.bambuddyTab = true }, text = { app.orcaandroid.ui.TabLabel(stringResource(R.string.bambuddy)) })
            }
            if (connection.type.hasWebUi || connection.hasBambuddy && bambuddyTab)
                key(connection.webUiUrl()) { WebUi(connection, vm::toast, Modifier.weight(1f).fillMaxWidth()) }
            else PrinterPanel(state, vm, Modifier.weight(1f).fillMaxWidth())
        }
    }
    if (editing) ConnectionDialog(state, vm) { editing = false }
    // A reprint asks for its trays and warns about another printer model here; the Preview tab shows the same questions for the sliced plate.
    state.device.amsPrompt?.let { AmsMappingDialog(it, vm) }
    state.device.mismatchPrompt?.let { MismatchDialog(it, vm) }
}

@Composable
private fun NotConnected(state: UiState, vm: AppViewModel, onSetup: () -> Unit) {
    // Scrolls: in landscape with large text the button below the text had no room left.
    Column(Modifier.fillMaxSize().verticalFocusScroll().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.no_connection_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.no_connection_text, state.device.printer.orEmpty()), style = MaterialTheme.typography.bodyMedium)
        // Without a host the suggestion only carries the preset's host type, for the dialog.
        state.device.suggestedConnection?.takeIf { it.isConfigured }?.let { s ->
            Button(onClick = { vm.device.setConnection(s) }) { Text(stringResource(R.string.use_preset_host, s.url)) }
        }
        OutlinedButton(onClick = onSetup) { Text(stringResource(R.string.set_up_connection)) }
    }
}

/** The closed prompt's code while the printer still shows it. A missed poll (no [status]) says nothing about it, so the prompt must not pop up again. */
internal fun keptDismissal(dismissed: String?, status: PrinterStatus?): String? =
    if (status == null || status.alerts.firstOrNull { it.isPrintError }?.code == dismissed) dismissed else null

/** Whether [PrintHost.status] can tell anything about this host type: without it there is nothing to refresh. */
internal val HostType.reportsStatus get() = this != HostType.ESP3D && this != HostType.MKS && this != HostType.CREALITY && this != HostType.OTHER

/** Printer, state, temperatures and progress in one line; job controls and settings on the right. */
@Composable
private fun StatusBar(state: UiState, vm: AppViewModel, connection: PrinterConnection, onEdit: () -> Unit) {
    val status = state.device.printerStatus
    val error = state.device.printerStatusError
    // Per connection: a "Cancel print?" asked about one printer must not cancel the next one's job.
    var confirmCancel by remember(connection) { mutableStateOf(false) }
    var showObjects by remember(connection) { mutableStateOf(false) }
    var skipName by remember(connection) { mutableStateOf<String?>(null) }
    var showAlerts by remember(connection) { mutableStateOf(false) }
    var dismissedPrompt by rememberSaveable(connection) { mutableStateOf<String?>(null) }
    // What the flame and the plate in the line stand for, for a screen reader.
    val nozzle = stringResource(R.string.device_nozzle)
    val bed = stringResource(R.string.device_bed)
    val reports = connection.type.reportsStatus && !state.device.printerNoStatus
    val line = when {
        connection.type.canUpload && !reports -> stringResource(R.string.status_not_reported)
        !connection.type.canUpload -> stringResource(R.string.web_ui_only_short)
        status != null -> listOfNotNull(
            stateLabel(status.state),
            status.nozzleTemp?.let { "🔥 %.0f°".format(Locale.ROOT, it) },
            status.bedTemp?.let { "▭ %.0f°".format(Locale.ROOT, it) },
            status.progress?.takeIf { status.isActive }?.let { p ->
                "${(p * 100).toInt()} %" + (status.remainingSeconds?.let { " · " + formatDuration(it.toDouble()) } ?: "")
            },
            status.file?.takeIf { status.isActive },
        ).joinToString("  ·  ")
        error != null -> stringResource(R.string.status_failed, error)
        else -> stringResource(R.string.status_unknown)
    }
    // The job buttons leave a phone no room for temperatures and progress: a line of their own then.
    val lineBelow = status?.isActive == true && LocalConfiguration.current.screenWidthDp < 600
    @Composable
    fun StatusLine(modifier: Modifier = Modifier) =
        Text(line, modifier.semantics { contentDescription = line.replace("🔥", nozzle).replace("▭", bed) }, style = MaterialTheme.typography.bodyMedium, maxLines = if (lineBelow) 2 else 1, overflow = TextOverflow.Ellipsis,
            color = if (status == null && error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    Surface(tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text("${state.device.printer.orEmpty()}  ·  ${connection.url}", style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!lineBelow) StatusLine()
                }
                if (status?.isActive == true) {
                    if (status.state == PrinterStatus.State.PAUSED)
                        Tip(stringResource(R.string.resume)) { IconButton(onClick = { vm.device.controlJob(PrintHost.JobAction.RESUME) }) { Icon(Icons.Default.PlayArrow, stringResource(R.string.resume)) } }
                    else
                        Tip(stringResource(R.string.pause)) { IconButton(onClick = { vm.device.controlJob(PrintHost.JobAction.PAUSE) }) { Icon(Icons.Default.Pause, stringResource(R.string.pause)) } }
                    if (status.offersSkip)
                        Tip(stringResource(R.string.skip_object)) { IconButton(onClick = { showObjects = true }) { Icon(Icons.Default.PlaylistRemove, stringResource(R.string.skip_object)) } }
                    Tip(stringResource(R.string.cancel_print)) { IconButton(onClick = { confirmCancel = true }) { Icon(Icons.Default.Cancel, stringResource(R.string.cancel_print)) } }
                    Tip(stringResource(R.string.notify_progress)) { IconButton(onClick = vm.device::monitorPrinter) { Icon(Icons.Default.Notifications, stringResource(R.string.notify_progress)) } }
                }
                if (reports)
                    Tip(stringResource(R.string.refresh)) { IconButton(onClick = vm.device::refreshStatus) { Icon(Icons.Default.Refresh, stringResource(R.string.refresh)) } }
                Tip(stringResource(R.string.connection)) { IconButton(onClick = onEdit) { Icon(Icons.Default.Settings, stringResource(R.string.connection)) } }
            }
            if (lineBelow) StatusLine(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
            status?.progress?.takeIf { status.isActive }?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()) }
            status?.alerts?.firstOrNull()?.let { first ->
                Row(Modifier.fillMaxWidth().heightIn(min = TouchTarget.MIN).clickable { showAlerts = true }.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Text(alertText(first) + if (status.alerts.size > 1) "  (+${status.alerts.size - 1})" else "",
                        Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    // The printer's prompt pops up like the desktop's error dialog, once per error until it changes.
    val prompt = status?.alerts?.firstOrNull { it.isPrintError }
    LaunchedEffect(status == null, prompt?.code, status?.alerts?.isEmpty()) {
        dismissedPrompt = keptDismissal(dismissedPrompt, status)
        if (status?.alerts?.isEmpty() == true) showAlerts = false
    }
    if (prompt != null && prompt.code != dismissedPrompt) AlertPrompt(prompt, vm) { dismissedPrompt = prompt.code }
    if (showAlerts && status != null) AlertList(status.alerts, { showAlerts = false }) { dismissedPrompt = null; showAlerts = false }
    if (confirmCancel) ConfirmDialog(stringResource(R.string.cancel_print), stringResource(R.string.cancel_print_text), stringResource(R.string.cancel_print),
        { vm.device.controlJob(PrintHost.JobAction.CANCEL) }, dismiss = stringResource(R.string.keep_printing)) { confirmCancel = false }
    // The list must not come back by itself with the next job's objects; a missed poll (no status) only hides it for a moment.
    LaunchedEffect(status?.offersSkip) { if (status?.offersSkip == false) { showObjects = false; skipName = null } }
    if (status?.offersSkip == true) {
        if (showObjects) ObjectList(status, { showObjects = false }) { skipName = it.name }
        // Looked up in the latest status: the object may be skipped, or be the last one, by now.
        status.objects.firstOrNull { it.name == skipName }?.takeIf(status::canSkip)?.let { o ->
            ConfirmDialog(stringResource(R.string.skip_object), stringResource(R.string.skip_object_confirm, o.name), stringResource(R.string.skip_object),
                { vm.device.skipObject(o) }) { skipName = null }
        }
    }
}

/** The objects of the running Klipper job. It stays open after a skip, so the object is seen to change to "Skipped". */
@Composable
private fun ObjectList(status: PrinterStatus, onClose: () -> Unit, onSkip: (PrintObject) -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.skip_object)) },
        text = {
            Column(Modifier.verticalFocusScroll()) {
                Text(stringResource(if (status.oneObjectLeft) R.string.skip_object_last else R.string.skip_object_hint),
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall)
                status.objects.forEach { o ->
                    val notes = listOfNotNull(
                        stringResource(R.string.skip_object_skipped).takeIf { o.skipped },
                        stringResource(R.string.skip_object_current).takeIf { o.current && !o.skipped },
                        if (o.x != null && o.y != null) stringResource(R.string.skip_object_center, "%.0f".format(Locale.ROOT, o.x), "%.0f".format(Locale.ROOT, o.y)) else null,
                        stringResource(R.string.skip_object_bad_name).takeIf { !o.skipped && !o.hasSafeName },
                    )
                    Column(Modifier.fillMaxWidth().heightIn(min = TouchTarget.MIN).clickable(enabled = status.canSkip(o)) { onSkip(o) }.padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center) {
                        Text(o.name, style = MaterialTheme.typography.bodyMedium,
                            color = if (status.canSkip(o)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (notes.isNotEmpty()) Text(notes.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall,
                            color = if (o.current && !o.skipped) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun alertText(a: PrinterAlert) = a.text ?: stringResource(R.string.printer_error_code, a.display)

/** A print error the printer waits on, with the desktop's buttons for it (DeviceErrorDialog). */
@Composable
private fun AlertPrompt(alert: PrinterAlert, vm: AppViewModel, onClose: () -> Unit) {
    val buttons = alert.buttons.filter { it in BambuReport.SUPPORTED_BUTTONS }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.printer_message)) },
        text = {
            Column(Modifier.verticalTextScroll(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(alertText(alert))
                Text("[${alert.display}]", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (alert.buttons.any { it !in BambuReport.SUPPORTED_BUTTONS })
                    Text(stringResource(R.string.printer_message_unsupported), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                buttons.forEach { b ->
                    TextButton(onClick = {
                        if (b != BambuReport.ALERT_CANCEL) vm.device.answerAlert(alert, b)
                        // "Not Extruded Yet, Retry" keeps the prompt open, as in the desktop app.
                        if (b != BambuReport.ALERT_RETRY_EXTRUDED) onClose()
                    }) { Text(alertButtonLabel(b)) }
                }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

/** Everything the printer currently reports; a print error can be answered from here again. */
@Composable
private fun AlertList(alerts: List<PrinterAlert>, onClose: () -> Unit, onAnswer: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.printer_messages)) },
        text = {
            Column(Modifier.verticalFocusScroll(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                alerts.forEach { a ->
                    Column(Modifier.fillMaxWidth().then(if (a.isPrintError) Modifier.clickable(onClick = onAnswer) else Modifier)) {
                        Text(alertText(a), style = MaterialTheme.typography.bodyMedium)
                        Text("[${a.display}]", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun alertButtonLabel(id: Int) = stringResource(
    when (id) {
        2 -> R.string.alert_btn_resume_printing
        3 -> R.string.alert_btn_resume_defects
        4 -> R.string.alert_btn_resume_solved
        5 -> R.string.alert_btn_stop
        7 -> R.string.alert_btn_extruded
        8 -> R.string.alert_btn_retry_extruded
        9 -> R.string.alert_btn_finished_continue
        11 -> R.string.ok
        12 -> R.string.alert_btn_loaded_resume
        23 -> R.string.alert_btn_no_reminder
        25 -> R.string.alert_btn_ignore_no_reminder
        27 -> R.string.alert_btn_ignore_resume
        28 -> R.string.alert_btn_solved_resume
        29 -> R.string.alert_btn_fire_alarm
        34 -> R.string.alert_btn_retry_solved
        35 -> R.string.alert_btn_stop_drying
        51 -> R.string.alert_btn_abort
        else -> R.string.cancel
    }
)

@Composable
private fun stateLabel(s: PrinterStatus.State) = stringResource(
    when (s) {
        PrinterStatus.State.IDLE -> R.string.state_idle
        PrinterStatus.State.PRINTING -> R.string.state_printing
        PrinterStatus.State.PAUSED -> R.string.state_paused
        PrinterStatus.State.FINISHED -> R.string.state_finished
        PrinterStatus.State.STOPPED -> R.string.state_stopped
        PrinterStatus.State.ERROR -> R.string.state_error
        PrinterStatus.State.OFFLINE -> R.string.state_offline
    }
)

/** The printer at a glance for hosts without a web UI (Bambu): job, temperatures, loaded filaments, messages. */
@Composable
private fun PrinterPanel(state: UiState, vm: AppViewModel, modifier: Modifier) {
    val status = state.device.printerStatus
    if (status == null) {
        val error = state.device.printerStatusError
        if (error == null) {
            Column(modifier.verticalFocusScroll().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Hosts without a status (MKS) have nothing to wait for.
                if (state.device.connection?.type?.reportsStatus == false) PanelCard(stringResource(R.string.device_status)) {
                    Text(stringResource(R.string.status_not_reported_text), style = MaterialTheme.typography.bodyMedium)
                } else Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                PrintHistoryCard(state, vm, canReprint = true)
            }
        } else {
            // The error wraps and scrolls instead of being cut off, and the rest of the page stays usable.
            Column(modifier.verticalFocusScroll().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PanelCard(stringResource(R.string.device_status)) {
                    Text(stringResource(R.string.status_failed, error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = vm.device::refreshStatus) { Text(stringResource(R.string.retry)) }
                }
                val bambu = state.device.connection?.type.let { it == HostType.BAMBU || it == HostType.BAMBU_SIGNED }
                if (bambu) state.device.connection?.let { CameraCard(it) }
                PrintHistoryCard(state, vm, canReprint = true)
            }
        }
        return
    }
    val jobAndTemps: @Composable () -> Unit = {
        PanelCard(stringResource(R.string.device_job)) {
            Text(stateLabel(status.state), style = MaterialTheme.typography.titleMedium)
            status.file?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (status.isActive) {
                status.progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()) }
                val layer = status.layer
                val total = status.totalLayers
                Text(listOfNotNull(
                    status.progress?.let { "${(it * 100).toInt()} %" },
                    if (layer != null && total != null) stringResource(R.string.layer_of, layer, total) else null,
                    status.remainingSeconds?.let { stringResource(R.string.remaining_fmt, formatDuration(it.toDouble())) },
                ).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall)
            }
        }
        val bambuHost = state.device.connection?.takeIf { it.type == HostType.BAMBU || it.type == HostType.BAMBU_SIGNED }
        PrintHistoryCard(state, vm, canReprint = !status.isActive)
        if (bambuHost != null) PrinterControlCard(status, bambuHost.serial, vm) else PanelCard(stringResource(R.string.device_temperatures)) {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Temperature(stringResource(R.string.device_nozzle), status.nozzleTemp, status.nozzleTarget)
                Temperature(stringResource(R.string.device_bed), status.bedTemp, status.bedTarget)
            }
        }
    }
    val traysAndAlerts: @Composable () -> Unit = {
        val bambu = state.device.connection?.type.let { it == HostType.BAMBU || it == HostType.BAMBU_SIGNED }
        if (bambu) state.device.connection?.let { CameraCard(it, status.camera) }
        if (bambu || status.trays.isNotEmpty()) {
            PanelCard(stringResource(R.string.loaded_filaments)) {
                if (status.trays.isEmpty())
                    Text(stringResource(R.string.no_filaments_reported), style = MaterialTheme.typography.bodySmall)
                status.trays.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ColorDot(t.color, 22)
                        Text(t.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(36.dp))
                        Text(t.subBrand.ifEmpty { t.type }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (status.trays.isNotEmpty())
                    OutlinedButton(onClick = vm.presets::syncFilamentsFromPrinter) { Text(stringResource(R.string.sync_filaments)) }
            }
        }
        if (status.alerts.isNotEmpty()) {
            PanelCard(stringResource(R.string.printer_messages)) {
                status.alerts.forEach { a ->
                    Text(alertText(a), style = MaterialTheme.typography.bodyMedium)
                    Text("[${a.display}]", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    // Wide screens: two columns, so the cards don't stretch across the whole window.
    BoxWithConstraints(modifier) {
        val scroll = Modifier.fillMaxWidth().verticalFocusScroll().padding(16.dp)
        val gap = Arrangement.spacedBy(12.dp)
        if (maxWidth >= WIDE_LAYOUT) Row(scroll, horizontalArrangement = gap) {
            Column(Modifier.weight(1f), verticalArrangement = gap) { jobAndTemps() }
            Column(Modifier.weight(1f), verticalArrangement = gap) { traysAndAlerts() }
        } else Column(scroll, verticalArrangement = gap) { jobAndTemps(); traysAndAlerts() }
    }
}

@Composable
internal fun PanelCard(title: String, content: @Composable () -> Unit) {
    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** "215° / 220°" (current / target); the target is left out while it is off. */
@Composable
private fun Temperature(label: String, current: Float?, target: Float?) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text((current?.let { "%.0f°".format(Locale.ROOT, it) } ?: "—") +
            (target?.takeIf { it > 0f }?.let { " / %.0f°".format(Locale.ROOT, it) } ?: ""),
            style = MaterialTheme.typography.titleLarge)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebUi(connection: PrinterConnection, say: (String) -> Unit, modifier: Modifier) {
    if (!connection.type.hasWebUi && !connection.hasBambuddy) {
        Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_web_ui), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val url = connection.webUiUrl()
    var web by remember { mutableStateOf<WebView?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // Android's back button goes back in the page history first, as in the Models tab.
    var canGoBack by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = canGoBack) { web?.goBack() }
    val files = app.orcaandroid.ui.components.rememberPageFiles(say)
    val end = remember { app.orcaandroid.ui.components.PageEnd() }
    Surface(modifier) {
        Box {
            val dark = app.orcaandroid.ui.components.appIsDark()
            app.orcaandroid.ui.components.PageOrRetry(end) { AndroidView(
                factory = { ctx ->
                    app.orcaandroid.ui.components.themedWebView(ctx, dark).apply {
                        // AndroidView's default WRAP_CONTENT makes WebView lay pages out with height 0 (CSS 100vh = 0).
                        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        // Also makes the page's own "Are you sure?" dialogs show; without a chrome client they count as "no".
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
                                files.ask(callback, params)
                        }
                        webViewClient = object : app.orcaandroid.net.AdBlock.Client() {
                            override fun onPageStarted(view: WebView, pageUrl: String?, favicon: android.graphics.Bitmap?) {
                                super.onPageStarted(view, pageUrl, favicon)
                                files.leave()
                            }
                            override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                                if (request.isForMainFrame) loadError = "${error.description} (${error.errorCode})"
                            }
                            override fun onPageFinished(view: WebView, pageUrl: String?) {
                                super.onPageFinished(view, pageUrl)
                                if (loadError != null && view.progress == 100 && view.title?.isNotBlank() == true) loadError = null
                            }
                            override fun doUpdateVisitedHistory(view: WebView, pageUrl: String?, isReload: Boolean) {
                                canGoBack = view.canGoBack()
                            }
                        }.apply {
                            onGone = {
                                files.leave()
                                web = null
                                loadError = null
                                canGoBack = false
                                end.ended(it)
                            }
                        }
                        loadUrl(url)
                        web = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) }
            // Its own surface: it covers the web view's error page.
            loadError?.let { err ->
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.web_ui_error, url), style = MaterialTheme.typography.titleMedium)
                        Text(err, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { loadError = null; web?.loadUrl(url) }) { Text(stringResource(R.string.retry)) }
                    }
                }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            files.leave()
            web?.destroy()
        }
    }
}

/** The address at which the search found the printer with this [serial] number; null: not found (yet). */
internal fun addressOf(serial: String?, discovered: List<DiscoveredPrinter>): String? =
    if (serial.isNullOrBlank()) null else discovered.firstOrNull { it.serial == serial }?.address

/**
 * Whether the connection dialog keeps its address when an account printer the search has not found is picked: the address
 * belongs to the printer with the serial number [before], or, without one, was [typed] for the printer about to be picked.
 */
internal fun keepsAddress(before: String, picked: String, typed: Boolean): Boolean =
    if (before.isEmpty()) typed else before == picked

@Composable
private fun ConnectionDialog(state: UiState, vm: AppViewModel, onDismiss: () -> Unit) {
    // A Bambu Lab printer is only offered its own connection types (and discovered Bambu printers).
    val bambuPrinter = state.device.printerInfo?.isBambu == true
    val types = if (bambuPrinter) listOf(HostType.BAMBU, HostType.BAMBU_SIGNED) else HostType.entries
    val initial = state.device.connection ?: state.device.suggestedConnection ?: PrinterConnection()
    var type by remember { mutableStateOf(initial.type.takeIf { it in types } ?: types.first()) }
    var url by remember { mutableStateOf(initial.url) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var webUrl by remember { mutableStateOf(initial.webUrl) }
    var serial by remember { mutableStateOf(initial.serial) }
    // Typed here since the last pick; and the serial number of a picked printer whose address the search may still find.
    var urlTyped by remember { mutableStateOf(false) }
    var awaited by remember { mutableStateOf<String?>(null) }
    // With the connection it belongs to: an edit during or after the test drops it.
    var testResult by remember { mutableStateOf<Pair<PrinterConnection, String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = PrinterConnection(type, url.trim(), apiKey.trim(), webUrl.trim(), serial.trim())
    val permissionHint = stringResource(R.string.local_network_hint)

    // A printer list that loads for a while must not pick with the search results of its start.
    val discovered by rememberUpdatedState(state.device.discovered)

    // The search runs from the moment the dialog opens (it ends by itself after a while) and never without it.
    DisposableEffect(Unit) {
        vm.device.startDiscovery()
        onDispose { vm.device.stopDiscovery() }
    }
    LaunchedEffect(state.device.discovered, awaited) {
        val found = addressOf(awaited, state.device.discovered) ?: return@LaunchedEffect
        if (!urlTyped && serial.trim() == awaited) url = found
        awaited = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.connection)) },
        text = {
            Column(Modifier.verticalFocusScroll(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerField(stringResource(R.string.host_type), type.id, types.map { PickerItem(it.id, it.label) },
                    { type = HostType.fromId(it) })
                val bambu = type == HostType.BAMBU || type == HostType.BAMBU_SIGNED
                KeyboardOnOk { tv, _ ->
                    OutlinedTextField(url, { url = it; urlTyped = it.isNotBlank() }, label = { Text(stringResource(if (bambu) R.string.ip_address else R.string.host_url)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().then(tv).rowKeys())
                }
                // These three send no key or password.
                if (type != HostType.OTHER && type != HostType.MKS && type != HostType.ESP3D) {
                    KeyboardOnOk { tv, _ ->
                        OutlinedTextField(apiKey, { apiKey = it }, label = { Text(stringResource(if (bambu) R.string.access_code else R.string.api_key)) },
                            supportingText = { if (!bambu) Text(stringResource(R.string.api_key_hint)) },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().then(tv).rowKeys())
                    }
                }
                if (bambu) KeyboardOnOk { tv, _ ->
                    OutlinedTextField(serial, { serial = it }, label = { Text(stringResource(R.string.serial_number)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().then(tv).rowKeys())
                }
                if (type.hasWebUi) KeyboardOnOk { tv, _ ->
                    OutlinedTextField(webUrl, { webUrl = it }, label = { Text(stringResource(R.string.web_ui_url)) },
                        placeholder = { Text(url) }, singleLine = true, modifier = Modifier.fillMaxWidth().then(tv).rowKeys())
                }
                if (type == HostType.BAMBU) Text(stringResource(R.string.bambu_lan_hint), style = MaterialTheme.typography.bodySmall)
                if (type == HostType.BAMBU_SIGNED) { ObnCredentialsSection(); CloudSection() }
                if (bambu) KeyboardOnOk { tv, _ ->
                    OutlinedTextField(webUrl, { webUrl = it }, label = { Text(stringResource(R.string.bambuddy_url)) },
                        supportingText = { Text(stringResource(R.string.bambuddy_hint)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().then(tv).rowKeys())
                }
                if (bambu) BambuAccountSection { p ->
                    // A cloud-bound printer prints only with signed commands; the IP comes from discovery when found.
                    type = HostType.BAMBU_SIGNED
                    val found = addressOf(p.serial, discovered)
                    if (found != null) { url = found; urlTyped = false }
                    else if (!keepsAddress(serial.trim(), p.serial, urlTyped)) { url = ""; urlTyped = false }
                    // Without a code from the account, another printer's code must not go to this one.
                    if (p.accessCode.isNotEmpty() || serial.isNotBlank() && serial.trim() != p.serial) apiKey = p.accessCode
                    serial = p.serial
                    awaited = p.serial.takeIf { found == null }
                    if (found == null) vm.device.startDiscovery()
                }

                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.discovered_printers), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    if (state.device.discovering) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else TextButton(onClick = vm.device::startDiscovery) { Text(stringResource(R.string.search)) }
                }
                state.device.discovered.filter { !bambuPrinter || it.type == HostType.BAMBU }.forEach { d ->
                    Text("${d.name} · ${d.type.label}\n${d.address}", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().heightIn(min = TouchTarget.MIN).clickable {
                            // A discovered Bambu printer keeps the signed mode if the user chose it.
                            type = if (d.type == HostType.BAMBU && type == HostType.BAMBU_SIGNED) type else d.type; url = d.address; urlTyped = false; awaited = null
                            if (d.serial.isNotEmpty()) serial = d.serial
                        }.padding(vertical = 6.dp))
                }
                testResult?.takeIf { it.first == current.copy(webUrl = "") }?.let { (_, text) ->
                    // It comes below everything else in the dialog: scroll to it, or Test seems to do nothing.
                    val reveal = remember { BringIntoViewRequester() }
                    LaunchedEffect(text) { delay(50); reveal.bringIntoView() }
                    Text(text, Modifier.bringIntoViewRequester(reveal), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        val text = runCatching { vm.device.testConnection(current) }.fold({ "✓ $it" }, { e ->
                            val msg = e.message ?: e.toString()
                            // Blocked local network access (Android 17 permission, work profile, VPN rules).
                            if (msg.contains("EPERM") || msg.contains("not permitted", true)) "✗ $msg\n$permissionHint" else "✗ $msg"
                        })
                        testResult = current.copy(webUrl = "") to text
                        testing = false
                    }
                }, enabled = current.isConfigured && !testing) { Text(stringResource(if (testing) R.string.checking else R.string.test)) }
                TextButton(onClick = { onDismiss(); vm.device.setConnection(current) }, enabled = current.isConfigured) { Text(stringResource(R.string.save)) }
            }
        },
        dismissButton = {
            Row {
                if (state.device.connection != null) TextButton(onClick = { confirmRemove = true }) { Text(stringResource(R.string.remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
    if (confirmRemove) ConfirmDialog(stringResource(R.string.remove_connection), stringResource(R.string.remove_connection_text, state.device.printer.orEmpty()),
        stringResource(R.string.remove), { onDismiss(); vm.device.setConnection(null) }) { confirmRemove = false }
}

/**
 * The user's opt-in to the Bambu cloud for [HostType.BAMBU_SIGNED] (kept in obn.conf, both off by
 * default): status, prompts and filament sync through the account when the LAN does not reach the
 * printer, and printing through Bambu's cloud in that case.
 */
@Composable
private fun CloudSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<ObnCredentials.CloudSettings?>(null) }
    LaunchedEffect(Unit) { settings = withContext(Dispatchers.IO) { runCatching { ObnCredentials.cloudSettings(context) }.getOrNull() } }
    val current = settings ?: return
    fun save(new: ObnCredentials.CloudSettings) {
        settings = new
        scope.launch(Dispatchers.IO) { runCatching { ObnCredentials.setCloudSettings(context, new) } }
    }
    Text(stringResource(R.string.bambu_cloud_hint), style = MaterialTheme.typography.bodySmall)
    SwitchRow(stringResource(R.string.bambu_cloud), current.cloud) { on -> save(current.copy(cloud = on, cloudPrint = on && current.cloudPrint)) }
    SwitchRow(stringResource(R.string.bambu_cloud_print), current.cloudPrint, enabled = current.cloud) { on -> save(current.copy(cloudPrint = on)) }
}

/** Import of the user's own slicer credentials for [HostType.BAMBU_SIGNED] (open-bamboo-networking). */
@Composable
private fun ObnCredentialsSection() {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(ObnCredentials.missing(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        message = runCatching { ObnCredentials.import(context, uris) }.fold(
            { context.getString(R.string.obn_imported, it.joinToString()) },
            { "✗ ${it.message}" })
        missing = ObnCredentials.missing(context)
    }
    Text(stringResource(R.string.obn_hint), style = MaterialTheme.typography.bodySmall)
    Text(
        if (missing.isEmpty()) stringResource(R.string.obn_credentials_ok)
        else stringResource(R.string.obn_credentials_missing, missing.joinToString()),
        style = MaterialTheme.typography.bodySmall,
    )
    // Own rows: side by side in the narrow dialog, "Remove" wrapped letter by letter.
    OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.obn_import)) }
    // The dialog has a second "Remove" (the whole connection), and the files can't be had back from the app: named, and asked first.
    var confirmRemove by remember { mutableStateOf(false) }
    if (missing.size < 3) TextButton(onClick = { confirmRemove = true }) { Text(stringResource(R.string.obn_remove)) }
    if (confirmRemove) ConfirmDialog(stringResource(R.string.obn_remove_title), stringResource(R.string.obn_remove_text), stringResource(R.string.remove), {
        ObnCredentials.clear(context)
        missing = ObnCredentials.missing(context)
        message = null
    }) { confirmRemove = false }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

/** Files sent from this app, newest first, each with a one-tap reprint (not while the printer is busy). */
@Composable
private fun PrintHistoryCard(state: UiState, vm: AppViewModel, canReprint: Boolean) {
    if (state.device.printHistory.isEmpty()) return
    var removing by remember { mutableStateOf<app.orcaandroid.core.PrintHistoryEntry?>(null) }
    PanelCard(stringResource(R.string.print_history)) {
        val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
        state.device.printHistory.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val thumb = remember(e.id) { vm.device.historyThumbnail(e)?.let { android.graphics.BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
                if (thumb != null) androidx.compose.foundation.Image(thumb, null, Modifier.size(48.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(
                        fmt.format(java.util.Date(e.time)), formatDuration(e.seconds), "%.0f g".format(e.grams),
                        e.cost.takeIf { it > 0 }?.let { "%.2f".format(it) },
                    ).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { vm.device.reprint(e) }, enabled = canReprint) { Text(stringResource(R.string.reprint)) }
                androidx.compose.material3.IconButton(onClick = { removing = e }) {
                    androidx.compose.material3.Icon(Icons.Filled.Cancel, stringResource(R.string.history_remove))
                }
            }
        }
    }
    // The entry holds the only copy of the sent file.
    removing?.let { e ->
        ConfirmDialog(stringResource(R.string.history_remove), stringResource(R.string.delete_preset_text, e.name), stringResource(R.string.delete),
            { vm.device.removeHistory(e) }) { removing = null }
    }
}
