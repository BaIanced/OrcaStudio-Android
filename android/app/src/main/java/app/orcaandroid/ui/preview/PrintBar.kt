package app.orcaandroid.ui.preview

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.orcaandroid.R
import app.orcaandroid.core.SliceResult
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.LocalSliceSavers
import app.orcaandroid.ui.Screen
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.UploadState
import app.orcaandroid.ui.components.formatDuration
import app.orcaandroid.ui.prepare.Tip
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the bar says about the print: "1 h 23 min · 34.5 g", the same on two lines, only the time, or nothing (the summary below has it). */
enum class BarInfo { ONE_LINE, TWO_LINES, TIME, NONE }

/** [secondText]: the second button has its word, else only its icon. */
data class PrintBarPlan(val info: BarInfo, val secondText: Boolean)

/**
 * What fits beside the main button, in the order of what helps most: the time and weight, then the second button's word. [room] is what the
 * main button, the menu and the gaps leave; the widths are those of the texts, [twoLinesFit]: two lines are not higher than the bar.
 */
fun printBarPlan(room: Int, oneLine: Int, twoLines: Int, time: Int, secondText: Int, secondIcon: Int, twoLinesFit: Boolean): PrintBarPlan {
    val infos = listOf(BarInfo.ONE_LINE to oneLine, BarInfo.TWO_LINES to twoLines.takeIf { twoLinesFit }, BarInfo.TIME to time, BarInfo.NONE to 0)
    for (same in listOf(infos.take(2), infos.subList(2, 3), infos.takeLast(1))) for (word in listOf(true, false)) for ((info, width) in same)
        if (width != null && width + (if (word) secondText else secondIcon) <= room) return PrintBarPlan(info, word)
    return PrintBarPlan(BarInfo.NONE, false)
}

/** The bar's height: the portrait panel's smallest, so Print is there with the panel pulled down to its grip. */
internal val PRINT_BAR_HEIGHT = 56.dp
private val BUTTON_PAD = PaddingValues(horizontal = 12.dp)

/**
 * Time, weight, Print and Send (without a printer: Connect and the G-code), and a menu with the rest. Doesn't scroll.
 * [onTimeShown]: whether the bar has room for the time, else the summary says it.
 */
@Composable
internal fun PrintBar(state: UiState, vm: AppViewModel, r: SliceResult, onTimeShown: (Boolean) -> Unit) {
    val connection = state.device.connection
    val upload = state.device.upload
    val canSend = upload !is UploadState.Running && r.blockers.isEmpty()
    val printer = connection?.isConfigured == true && connection.type.canUpload
    val savers = LocalSliceSavers.current
    val saveGcode = { savers.gcode(vm.files.gcodeFileName()) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(PRINT_BAR_HEIGHT).padding(start = 12.dp, end = 4.dp), contentAlignment = Alignment.CenterStart) {
        val time = formatDuration(r.printTimeSeconds)
        val weight = "%.1f g".format(Locale.ROOT, r.filamentGrams)
        val main = stringResource(if (printer) R.string.print else if (connection?.isConfigured == true) R.string.change_connection else R.string.connect_printer_short)
        val second = if (printer) stringResource(R.string.send) else "G-code"
        val big = MaterialTheme.typography.titleSmall
        val small = MaterialTheme.typography.bodySmall
        val measure = rememberTextMeasurer()
        val plan = with(LocalDensity.current) {
            fun width(text: String, style: TextStyle) = measure.measure(text, style, maxLines = 1, softWrap = false).size.width
            val label = MaterialTheme.typography.labelLarge
            val button = (24 + ICON + 6).dp.roundToPx()
            printBarPlan(
                room = constraints.maxWidth - width(main, label) - button - (48 + 8 * 3).dp.roundToPx(),
                oneLine = width("$time · $weight", big), twoLines = maxOf(width(time, big), width(weight, small)), time = width(time, big),
                secondText = width(second, label) + button, secondIcon = 48.dp.roundToPx(),
                twoLinesFit = (big.lineHeight.toPx() + small.lineHeight.toPx()) <= PRINT_BAR_HEIGHT.toPx(),
            )
        }
        // Very large text on a narrow phone: the word gives way, not the buttons beside it.
        val mainMax = maxWidth - (48 * 2 + 8 * 2).dp
        val timeShown = upload !is UploadState.Running && plan.info != BarInfo.NONE
        SideEffect { onTimeShown(timeShown) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // A send takes the bar: its progress and Cancel are what matters now.
            if (upload is UploadState.Running) Box(Modifier.weight(1f)) { SendRunning(upload, vm) }
            else {
                if (plan.info == BarInfo.NONE) Spacer(Modifier.weight(1f)) else Column(Modifier.weight(1f)) {
                    when (plan.info) {
                        BarInfo.ONE_LINE -> Text("$time · $weight", style = big, maxLines = 1)
                        BarInfo.TWO_LINES -> { Text(time, style = big, maxLines = 1); Text(weight, style = small, maxLines = 1) }
                        BarInfo.TIME -> Text(time, style = big, maxLines = 1)
                        BarInfo.NONE -> {}
                    }
                }
                Button(onClick = {
                    if (printer) vm.device.upload(true) else { vm.device.connectionDialogRequested = true; vm.setScreen(Screen.DEVICE) }
                }, Modifier.widthIn(max = mainMax), enabled = !printer || canSend, contentPadding = BUTTON_PAD) {
                    if (printer) Icon(Icons.Default.PlayArrow, null, Modifier.size(ICON.dp))
                    Text(main, Modifier.padding(start = if (printer) 6.dp else 0.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SecondButton(second, if (printer) stringResource(R.string.send) else stringResource(R.string.save_gcode),
                    if (printer) Icons.AutoMirrored.Filled.Send else Icons.Default.Save, plan.secondText, !printer || canSend) {
                    if (printer) vm.device.upload(false) else saveGcode()
                }
            }
            PrintMenu(state, vm, r, saveGcode.takeIf { printer })
        }
    }
    state.device.amsPrompt?.let { AmsMappingDialog(it, vm) }
    state.device.mismatchPrompt?.let { MismatchDialog(it, vm) }
}

private const val ICON = 18

@Composable
private fun SecondButton(word: String, name: String, icon: ImageVector, text: Boolean, enabled: Boolean, onClick: () -> Unit) {
    if (text) FilledTonalButton(onClick, enabled = enabled, contentPadding = BUTTON_PAD) {
        Icon(icon, null, Modifier.size(ICON.dp)); Text(word, Modifier.padding(start = 6.dp), maxLines = 1)
    } else Tip(name) { FilledTonalIconButton(onClick, Modifier.size(48.dp), enabled = enabled) { Icon(icon, name, Modifier.size(20.dp)) } }
}

/** The rest of what can be done with the sliced plate. [saveGcode] is null when the bar has that button. */
@Composable
private fun PrintMenu(state: UiState, vm: AppViewModel, r: SliceResult, saveGcode: (() -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savers = LocalSliceSavers.current
    var menu by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    Box {
        Tip(stringResource(R.string.more)) { IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) } }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (saveGcode != null) DropdownMenuItem(text = { Text(stringResource(R.string.save_gcode)) }, onClick = { menu = false; saveGcode() })
            if (!r.external) DropdownMenuItem(text = { Text(stringResource(R.string.save_gcode_3mf)) },
                onClick = { menu = false; savers.archive(vm.files.gcodeFileName().removeSuffix(".gcode") + ".gcode.3mf") })
            // One at a time: each share empties the folder first.
            DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, enabled = !sharing, onClick = {
                menu = false
                sharing = true
                scope.launch { try { shareGcode(context, vm) } finally { sharing = false } }
            })
            val shown = state.slicing.preview.showGcode
            DropdownMenuItem(text = { Text(stringResource(R.string.show_gcode)) }, trailingIcon = { Checkbox(shown, null) },
                onClick = { menu = false; vm.slicing.updatePreview { it.copy(showGcode = !it.showGcode) } })
            DropdownMenuItem(text = { Text(stringResource(R.string.fp_log_print)) }, onClick = { menu = false; vm.files.logPrintToFilamentProfiles() })
            if (!r.external && state.workspace.scene.plates.size > 1)
                DropdownMenuItem(text = { Text(stringResource(R.string.slice_all)) }, onClick = { menu = false; vm.slicing.sliceAll() })
            if (r.external) DropdownMenuItem(text = { Text(stringResource(R.string.close)) }, onClick = { menu = false; vm.slicing.closeExternal() })
        }
    }
}

/** Shares the shown G-code with another app. */
private suspend fun shareGcode(context: Context, vm: AppViewModel) {
    val name = vm.files.gcodeFileName()
    // Receivers show the file's own name, so share a copy named like "Save G-code" would.
    val file = try {
        val exported = vm.files.exportedGcode("File", name) ?: return
        withContext(Dispatchers.IO) {
            File(context.cacheDir, "out/share").let { dir ->
                dir.deleteRecursively(); dir.mkdirs()
                exported.copyTo(File(dir, name), overwrite = true)
            }
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        vm.showError(e.message ?: e.toString())
        return
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TITLE, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}
