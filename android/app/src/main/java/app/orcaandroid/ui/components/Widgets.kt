package app.orcaandroid.ui.components

import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.ui.theme.TouchTarget
import java.util.Locale

/** Filament names end in "Flow Rate & Vol Calibrated"-style tags; the picker shows them as a small second line. */
private val CALIBRATED_SUFFIX = Regex("""^(.*?)\s+((?:Flow Rate\s*(?:&\s*Vol\w*\s*)?)?Calibrated)$""", RegexOption.IGNORE_CASE)
/**
 * An entry in a [PickerField]; [group] is shown as a section header (e.g. "Vendor presets"),
 * [subgroup] and [detail] as nested sections (e.g. the brand, then the material). When any item
 * is nested, sections become collapsible.
 */
data class PickerItem(val id: String, val label: String = id, val group: String = "", val subgroup: String = "", val detail: String = "", val color: String = "") {
    val path: List<String> get() = listOf(group, subgroup, detail).filter { it.isNotEmpty() }
}

/** A compact labelled field that opens a searchable single-choice dialog. */
@Composable
fun PickerField(
    label: String,
    selected: String?,
    items: List<PickerItem>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    modified: Boolean = false,
    openGroups: Set<String> = emptySet(),
) {
    var open by remember { mutableStateOf(false) }
    OutlinedCard(modifier = modifier.fillMaxWidth().clickable(enabled = enabled && items.isNotEmpty()) { open = true }) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
                if (modified) "$label · ${stringResource(R.string.modified)}" else label,
                style = MaterialTheme.typography.labelSmall,
                color = if (modified) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            )
            val current = items.firstOrNull { it.id == selected }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!current?.color.isNullOrEmpty()) Box(Modifier.padding(end = 8.dp)) { app.orcaandroid.ui.prepare.ColorDot(current!!.color, 16) }
                Text(
                    current?.label ?: selected ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (open) PickerDialog(label, selected, items, onDismiss = { open = false }, openGroups = openGroups) { open = false; onSelect(it) }
}

/**
 * Searchable single choice. With nested items, sections start collapsed except the top-level
 * [openGroups] and the ones holding the selection; while searching, every section with a match is open.
 */
@Composable
fun PickerDialog(
    title: String,
    selected: String?,
    items: List<PickerItem>,
    onDismiss: () -> Unit,
    openGroups: Set<String> = emptySet(),
    onPick: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, items) {
        val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        // LazyColumn keys must be unique.
        items.filter { item -> words.all { w -> (item.path + item.label).any { it.lowercase().contains(w) } } }
            .distinctBy { it.path to it.id }
    }
    val nested = remember(items) { items.any { it.path.size > 1 } }
    val current = remember(items, selected) { items.firstOrNull { it.id == selected } }
    val toggled = remember { mutableStateMapOf<String, Boolean>() }
    val searching = query.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (items.size > 8) {
                    KeyboardOnOk { tv, _ ->
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            placeholder = { Text(stringResource(R.string.search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().then(tv).rowKeys(),
                        )
                    }
                }
                LazyColumn(Modifier.heightIn(max = 460.dp).padding(top = 8.dp)) {
                    // One section per path element; callers' lists are not always sorted by group (synced
                    // user presets land between system ones), so each section gathers all its items, in
                    // the order of their first appearance.
                    fun androidx.compose.foundation.lazy.LazyListScope.level(prefix: List<String>, levelItems: List<PickerItem>) {
                        val depth = prefix.size
                        levelItems.groupBy { it.path.getOrNull(depth) }.forEach { (name, sectionItems) ->
                            if (name == null) {
                                sectionItems.forEach { item ->
                                    item(key = "i:${item.path.joinToString("/")}:${item.id}") {
                                        Row(Modifier.fillMaxWidth().radioRow(item.id == selected) { onPick(item.id) }.padding(start = (depth * 12).dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(selected = item.id == selected, onClick = null, Modifier.size(TouchTarget.MIN))
                                            if (item.color.isNotEmpty()) androidx.compose.foundation.layout.Box(Modifier.padding(end = 8.dp)) { app.orcaandroid.ui.prepare.ColorDot(item.color, 16) }
                                            val badge = CALIBRATED_SUFFIX.find(item.label)
                                            androidx.compose.foundation.layout.Column {
                                                Text(badge?.groupValues?.get(1) ?: item.label, style = MaterialTheme.typography.bodyMedium)
                                                if (badge != null) Text(badge.groupValues[2], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                                return@forEach
                            }
                            val path = prefix + name
                            val key = "g:" + path.joinToString("/")
                            val holdsSelection = current != null && current.path.take(path.size) == path
                            val open = !nested || searching || (toggled[key] ?: (holdsSelection || (depth == 0 && name in openGroups)))
                            item(key = key) {
                                SectionHeader(name, sectionItems.size, nested, open,
                                    if (depth == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                                    Modifier.padding(start = (depth * 12).dp)) { toggled[key] = !open }
                                if (depth == 0) HorizontalDivider()
                            }
                            if (open) level(path, sectionItems)
                        }
                    }
                    level(emptyList(), filtered)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * One choice of a list: the whole row is one radio button, named by the row's text. The circle inside passes a null onClick;
 * with one of its own it was a second stop for a D-pad and an unnamed one for a screen reader.
 */
fun Modifier.radioRow(selected: Boolean, onClick: () -> Unit): Modifier =
    heightIn(min = TouchTarget.MIN).selectable(selected, role = Role.RadioButton, onClick = onClick)

/**
 * For a slider whose [label] ("Name: value") is a text above it: a screen reader says that name and value, not a bare percentage, and up /
 * down go on to the next row, as with [sliderNamed].
 */
fun Modifier.sliderLabel(label: String): Modifier = rowKeys().semantics {
    contentDescription = label.substringBeforeLast(':')
    if (':' in label) stateDescription = label.substringAfterLast(':').trim()
}

/** A section title for a screen reader: a heading, and if it folds ([onToggle]) also whether it is open. */
private fun Modifier.foldTitle(open: Boolean, onToggle: (() -> Unit)?): Modifier = semantics {
    heading()
    if (onToggle != null) { if (open) collapse { onToggle(); true } else expand { onToggle(); true } }
}

/** A [PickerDialog] section title; collapsible ones show an arrow and their item count. */
@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    collapsible: Boolean,
    open: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().then(if (collapsible) Modifier.heightIn(min = TouchTarget.MIN) else Modifier)
            .clickable(enabled = collapsible, onClick = onToggle).foldTitle(open, onToggle.takeIf { collapsible }).padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (collapsible)
            Icon(if (open) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                tint = MaterialTheme.colorScheme.primary)
        Text(if (collapsible) "$title ($count)" else title, style = style, color = MaterialTheme.colorScheme.primary)
    }
}

/** A typed number, or null: "NaN", "Infinity" and absurd magnitudes parse as floats but break the engine calls behind the fields. */
internal fun parseNumber(text: String): Float? = text.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) <= 1_000_000f }

/** Numeric text field that commits on "done" or focus loss (so typing does not trigger work). */
@Composable
fun NumberField(
    value: Float,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    suffix: String? = null,
    decimals: Int = 2,
    live: Boolean = false,
    labelColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    /** Changes with every answer to a commit: one that left [value] as it was (a limit) then shows the value again. */
    answer: Any? = null,
) {
    val formatted = "%.${decimals}f".format(Locale.ROOT, value + 0f)
        .let { if (it.contains('.')) it.trimEnd('0').trimEnd('.') else it }
        .let { if (it == "-0") "0" else it }
    var text by remember { mutableStateOf(formatted) }
    // Follow outside changes of the value, but not the echo of an edit ("0." stays while typing "0.5").
    LaunchedEffect(value) { if (parseNumber(text) != value) text = formatted }
    var sent by remember { mutableStateOf(false) }
    LaunchedEffect(answer) { if (sent) { sent = false; if (parseNumber(text) != value) text = formatted } }
    var focused by remember { mutableStateOf(false) }
    // Only real edits count: the field shows a rounded value, which must not be written back.
    val commit = { if (text != formatted) parseNumber(text)?.let { if (it != value) { sent = true; onCommit(it) } } }
    // A tap on Slice does not take the focus: it asks for what is typed here (OpenField). Handed on once, not again when the focus leaves.
    var handed by remember { mutableStateOf<String?>(null) }
    val hand by androidx.compose.runtime.rememberUpdatedState { if (text != handed) { handed = text; commit() } }
    val field = remember { Any() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { app.orcaandroid.ui.settings.OpenField.closed(field) } }
    KeyboardOnOk { keyboardOnOk, done ->
        OutlinedTextField(
            value = text,
            // live: every valid edit is committed at once, for dialogs whose confirm button reads the
            // value (a tap on it does not reliably move the focus first).
            onValueChange = { text = it; handed = null; if (live) commit() },
            label = label?.let { { Text(it, maxLines = 1, color = labelColor) } },
            suffix = suffix?.let { { Text(it) } },
            singleLine = true,
            isError = parseNumber(text) == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit(); done() }),
            modifier = modifier.then(keyboardOnOk).rowKeys().onFocusChanged {
                if (focused && !it.isFocused) { app.orcaandroid.ui.settings.OpenField.closed(field); hand() }
                if (!focused && it.isFocused) { handed = null; app.orcaandroid.ui.settings.OpenField.opened(field) { hand() } }
                focused = it.isFocused
            },
        )
    }
}

/** Three numeric fields in a row (x / y / z). */
@Composable
fun Vec3Fields(
    label: String, x: Float, y: Float, z: Float, suffix: String, onCommit: (Float, Float, Float) -> Unit,
    decimals: Int = 2, live: Boolean = false, axisColours: Boolean = false,
) {
    // The unit goes in the row label: three narrow fields cut off values like "115.09" next to a suffix.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$label ($suffix)", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Axis names in the plate gizmo's colours (X red, Y green, Z blue).
            val unset = androidx.compose.ui.graphics.Color.Unspecified
            NumberField(x, { onCommit(it, y, z) }, Modifier.weight(1f), "X", null, decimals, live, if (axisColours) app.orcaandroid.ui.theme.AXIS_X else unset)
            NumberField(y, { onCommit(x, it, z) }, Modifier.weight(1f), "Y", null, decimals, live, if (axisColours) app.orcaandroid.ui.theme.AXIS_Y else unset)
            NumberField(z, { onCommit(x, y, it) }, Modifier.weight(1f), "Z", null, decimals, live, if (axisColours) app.orcaandroid.ui.theme.AXIS_Z else unset)
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, dismiss: String = stringResource(R.string.cancel), onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss) } },
    )
}

@Composable
fun TextInputDialog(title: String, initial: String, label: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            KeyboardOnOk { tv, _ ->
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text(label) }, singleLine = true,
                    modifier = tv.rowKeys())
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A faint underline under an unselected tab, so each one reads as a tab (the selected one has the row's indicator). */
@Composable
fun Modifier.inactiveTabLine(selected: Boolean): Modifier {
    if (selected) return this
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    return drawBehind {
        val y = size.height - 1.dp.toPx()
        val inset = 12.dp.toPx()
        drawLine(color, Offset(inset, y), Offset(size.width - inset, y), 2.dp.toPx(), StrokeCap.Round)
    }
}

/** Formats seconds as "2 h 5 min" / "5 min 3 s". */
fun formatDuration(seconds: Double): String {
    val s = seconds.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    return if (h > 0) "$h h $m min" else "$m min ${s % 60} s"
}

@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // The value is the long one: it wraps, instead of squeezing the label to one letter a line.
        Text(label, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/**
 * A section title that folds its section: [summary] shows next to it (collapsed: what the section holds,
 * e.g. the filament colours), the arrow at the end turns. [actions] are buttons before the arrow: beside the part that folds, not in it,
 * as a D-pad never gets to a button inside something it can focus itself.
 */
@Composable
fun CollapsibleTitle(text: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, actions: (@Composable () -> Unit)? = null,
                     summary: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    val arrow = @Composable {
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.graphicsLayer { rotationZ = if (open) 180f else 0f },
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.weight(1f).heightIn(min = TouchTarget.MIN).clickable(onClick = onToggle).foldTitle(open, onToggle).padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { summary() }
            if (actions == null) arrow()
        }
        if (actions != null) {
            actions()
            // For a finger or a mouse only: keys and a screen reader have the title.
            Box(Modifier.heightIn(min = TouchTarget.MIN).focusProperties { canFocus = false }.clickable(onClick = onToggle).clearAndSetSemantics { },
                contentAlignment = Alignment.Center) { arrow() }
        }
    }
}
