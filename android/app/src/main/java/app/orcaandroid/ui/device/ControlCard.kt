package app.orcaandroid.ui.device

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.orcaandroid.ui.components.KeyboardOnOk
import app.orcaandroid.ui.components.rowKeys
import app.orcaandroid.ui.components.sliderLabel
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import app.orcaandroid.R
import app.orcaandroid.net.PrinterControl
import app.orcaandroid.net.PrinterModel
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.TempLimits
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.prepare.SwitchRow
import app.orcaandroid.ui.theme.TouchTarget
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** The nozzle must be at least this hot (°C) before the extruder moves; the printer refuses colder moves. */
private const val EXTRUDE_MIN_TEMP = 170f

/** How long the note about a tapped speed stays: a printer that still prepares a print applies it only afterwards. */
private const val SPEED_HOLD_MS = 15 * 60_000L

/** How long a tapped switch keeps its new position before following the printer's report. */
private const val ASK_HOLD_MS = 5_000L

/** The longest the fan slider keeps the user's value while waiting for the printer to report it (the fan ramps over a few seconds). */
private const val FAN_HOLD_MS = 12_000L

/** A fan report this close (percent points) to the value just set counts as "the printer has it". */
private const val FAN_MATCH_PCT = 4

private enum class TempTarget { NOZZLE, BED }

/** Bambu: manual printer controls like the desktop's and Bambu Handy's Control page: temperatures, extruder, speed, light, fan, XYZ. */
@Composable
internal fun PrinterControlCard(status: PrinterStatus, serial: String, vm: AppViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<TempTarget?>(null) }
    val send: (PrinterControl) -> Unit = { vm.device.sendControl(it) }
    val limits by produceState(TempLimits.UNKNOWN, serial) { value = vm.device.tempLimits(serial) }
    PanelCard(stringResource(R.string.control_title)) {
        TabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { app.orcaandroid.ui.TabLabel(stringResource(R.string.control_tab_main)) })
            Tab(tab == 1, { tab = 1 }, text = { app.orcaandroid.ui.TabLabel(stringResource(R.string.control_tab_xyz)) })
        }
        if (tab == 0) MainControls(status, send) { editing = it } else MoveControls(status, serial, send)
    }
    editing?.let { target ->
        val (label, current) = when (target) {
            TempTarget.NOZZLE -> stringResource(R.string.device_nozzle) to status.nozzleTarget
            TempTarget.BED -> stringResource(R.string.device_bed) to status.bedTarget
        }
        TempDialog(label, current, if (target == TempTarget.NOZZLE) limits.nozzle else limits.bed, onDismiss = { editing = null }) { celsius ->
            editing = null
            send(if (target == TempTarget.NOZZLE) PrinterControl.nozzleTemp(celsius, limits) else PrinterControl.bedTemp(celsius, limits))
        }
    }
}

@Composable
private fun MainControls(status: PrinterStatus, send: (PrinterControl) -> Unit, edit: (TempTarget) -> Unit) {
    val canExtrude = !status.isActive && (status.nozzleTemp ?: 0f) >= EXTRUDE_MIN_TEMP
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TempTile(stringResource(R.string.device_nozzle), status.nozzleTemp, status.nozzleTarget, Modifier.weight(1f)) { edit(TempTarget.NOZZLE) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ send(PrinterControl.extrude(-10.0)) }, Modifier.weight(1f), enabled = canExtrude, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Icon(Icons.Filled.KeyboardArrowUp, null)
                Text(stringResource(R.string.control_retract))
            }
            OutlinedButton({ send(PrinterControl.extrude(10.0)) }, Modifier.weight(1f), enabled = canExtrude, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Icon(Icons.Filled.KeyboardArrowDown, null)
                Text(stringResource(R.string.control_extrude))
            }
        }
        if (!canExtrude) Text(
            stringResource(if (status.isActive) R.string.control_busy_print else R.string.control_cold_nozzle),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TempTile(stringResource(R.string.device_bed), status.bedTemp, status.bedTarget, Modifier.fillMaxWidth()) { edit(TempTarget.BED) }

        Text(stringResource(R.string.control_speed), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // The chips show the reported speed; a tapped one that the printer has not taken yet is named below them.
        var askedSpeed by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(status.speedLevel, status.isActive) { askedSpeed = null }
        LaunchedEffect(askedSpeed) { if (askedSpeed != null) { delay(SPEED_HOLD_MS); askedSpeed = null } }
        val speeds = listOf(
            PrinterControl.SPEED_SILENT to R.string.control_speed_silent,
            PrinterControl.SPEED_STANDARD to R.string.control_speed_standard,
            PrinterControl.SPEED_SPORT to R.string.control_speed_sport,
            PrinterControl.SPEED_LUDICROUS to R.string.control_speed_ludicrous,
        )
        // As many rows as the names need: in four equal columns a phone cut "Standard" and "Ludicrous" off.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            speeds.forEach { (level, label) ->
                FilterChip(
                    status.speedLevel == level,
                    { askedSpeed = level.takeIf { it != status.speedLevel }; send(PrinterControl.speed(level)) },
                    enabled = status.isActive,
                    label = { Text(stringResource(label)) },
                )
            }
        }
        speeds.firstOrNull { it.first == askedSpeed }?.let { (_, label) ->
            Text(
                stringResource(R.string.control_speed_waiting, stringResource(label)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        status.light?.let { on ->
            // Show the tap at once; the printer's report follows a few seconds later (it reverts after the hold if never confirmed).
            var asked by remember { mutableStateOf<Boolean?>(null) }
            LaunchedEffect(asked) { if (asked != null) { delay(ASK_HOLD_MS); asked = null } }
            LaunchedEffect(on) { if (on == asked) asked = null }
            SwitchRow(stringResource(R.string.control_light), asked ?: on) { asked = it; send(PrinterControl.light(it)) }
        }

        val reported = status.partFan
        var fan by remember { mutableFloatStateOf((reported ?: 0).toFloat()) }
        // After a set, keep the user's value until the printer reports about that value (or the hold runs out):
        // reports in between are the fan still ramping or answers to earlier sets, and made the slider jump.
        var dragging by remember { mutableStateOf(false) }
        var asked by remember { mutableStateOf<Pair<Int, Long>?>(null) }
        LaunchedEffect(asked) { if (asked != null) { delay(FAN_HOLD_MS); asked = null } }
        LaunchedEffect(reported) {
            val a = asked
            if (a != null && reported != null && abs(reported - a.first) <= FAN_MATCH_PCT) asked = null
        }
        LaunchedEffect(reported, asked, dragging) { if (!dragging && asked == null) fan = (reported ?: 0).toFloat() }
        val fanText = stringResource(R.string.control_part_fan, fan.roundToInt())
        Text(fanText, style = MaterialTheme.typography.bodyMedium)
        Slider(
            fan, { fan = it; dragging = true }, Modifier.sliderLabel(fanText), enabled = reported != null, valueRange = 0f..100f,
            onValueChangeFinished = {
                dragging = false
                val target = fan.roundToInt()
                send(PrinterControl.partFan(target))
                asked = target to System.currentTimeMillis()
            },
        )
    }
}

@Composable
private fun MoveControls(status: PrinterStatus, serial: String, send: (PrinterControl) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(10) }
    val coreXy = PrinterModel.isCoreXy(serial)
    val enabled = !status.isActive && coreXy != null
    // The values are the desktop's (StatusPanel.cpp on_axis_ctrl_*): Y up +, X left -, Z up -.
    fun jog(axis: Char, sign: Int): () -> Unit = { coreXy?.let { send(PrinterControl.jog(axis, sign * step.toDouble(), it)) } }
    val button = Modifier.width(88.dp)
    // The default side padding leaves "Home" no room once the text is a little larger.
    val tight = PaddingValues(horizontal = 4.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 10).forEach { mm ->
                FilterChip(step == mm, { step = mm }, label = { Text(stringResource(R.string.control_step, mm.toString())) })
            }
        }
        OutlinedButton(jog('Y', 1), button, enabled = enabled, contentPadding = tight) { Text("Y+") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(jog('X', -1), button, enabled = enabled, contentPadding = tight) { Text("X−") }
            OutlinedButton({ send(PrinterControl.home()) }, button, enabled = enabled, contentPadding = tight) { Text(stringResource(R.string.control_home)) }
            OutlinedButton(jog('X', 1), button, enabled = enabled, contentPadding = tight) { Text("X+") }
        }
        OutlinedButton(jog('Y', -1), button, enabled = enabled, contentPadding = tight) { Text("Y−") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(jog('Z', -1), button, enabled = enabled, contentPadding = tight) { Text("Z+") }
            OutlinedButton(jog('Z', 1), button, enabled = enabled, contentPadding = tight) { Text("Z−") }
        }
        val hint = when {
            status.isActive -> R.string.control_busy_print
            coreXy == null -> R.string.control_unknown_model
            else -> null
        }
        hint?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** "215° / 220°" (current / target); a tap opens the target-temperature dialog. */
@Composable
private fun TempTile(label: String, current: Float?, target: Float?, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = TouchTarget.MIN).clickable(onClickLabel = stringResource(R.string.control_set_temp, label), onClick = onClick)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text((current?.let { "%.0f°".format(Locale.ROOT, it) } ?: "—") +
            (target?.takeIf { it > 0f }?.let { " / %.0f°".format(Locale.ROOT, it) } ?: ""),
            style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun TempDialog(label: String, current: Float?, max: Int, onDismiss: () -> Unit, onSet: (Int) -> Unit) {
    var text by remember { mutableStateOf(current?.roundToInt()?.toString().orEmpty()) }
    val over = (text.toIntOrNull() ?: 0) > max
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.control_set_temp, label)) },
        text = {
            KeyboardOnOk { tv, _ ->
                OutlinedTextField(
                    text, { text = it.filter(Char::isDigit).take(3) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = tv.rowKeys(), isError = over,
                    supportingText = { Text(stringResource(if (over) R.string.control_temp_over else R.string.control_temp_max, max)) },
                )
            }
        },
        confirmButton = { TextButton({ text.toIntOrNull()?.let(onSet) }, enabled = text.isNotEmpty()) { Text(stringResource(android.R.string.ok)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
