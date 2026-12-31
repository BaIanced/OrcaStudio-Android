package app.orcaandroid.ui.prepare

import app.orcaandroid.ui.FLUSH_KEYS
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import app.orcaandroid.ui.components.hexToRgb
import app.orcaandroid.ui.components.sliderNamed
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import app.orcaandroid.R
import app.orcaandroid.core.LayerRange
import app.orcaandroid.core.Mix
import app.orcaandroid.core.overrides
import app.orcaandroid.render.FilamentMaterial
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Volume
import app.orcaandroid.core.VolumeType
import app.orcaandroid.net.HostType
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.Feature
import app.orcaandroid.ui.shows
import app.orcaandroid.ui.EditorTarget
import app.orcaandroid.ui.Selection
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.components.NumberField
import app.orcaandroid.ui.components.PickerField
import app.orcaandroid.ui.components.PickerItem
import app.orcaandroid.ui.components.SectionTitle
import app.orcaandroid.ui.components.Vec3Fields
import app.orcaandroid.ui.components.scrollingFocus
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics

/** A setup problem that will make slicing fail: filament slot [slot] holds [have] where the printer's tray [synced] holds [tray]. */
internal data class SetupProblem(val slot: Int, val have: String, val tray: String, val synced: String)

/**
 * The one list behind the red badge on the 3D view and the red outline on the slot: a slot that came from an AMS
 * sync but now holds another material type (not just other settings for the same filament).
 */
internal fun UiState.setupProblems(): List<SetupProblem> {
    val types = device.setup?.filaments.orEmpty().associate { it.name to it.type }
    return device.filaments.mapIndexedNotNull { i, slot ->
        val synced = slot.source?.synced ?: return@mapIndexedNotNull null
        if (synced != slot.preset && types[synced].orEmpty().isNotEmpty() && !types[synced].equals(types[slot.preset], true))
            SetupProblem(i, types[slot.preset].orEmpty(), types[synced].orEmpty(), synced) else null
    }
}

/** The badge asks the panel to show a problem: [tick] changes per tap, [slot] is the slot to scroll to. */
internal object ProblemFocus {
    var tick by mutableIntStateOf(0)
    var slot by mutableIntStateOf(0)
    fun show(slot: Int) { this.slot = slot; tick++ }
}

/** Side panel (tablet) / bottom sheet (phone) of the Prepare screen. */
@Composable
fun PreparePanel(state: UiState, vm: AppViewModel, wide: Boolean) {
    // The print settings, or the details page of the selection (Details... in the 3D view's menu) in their place.
    // The object list lives in the plate chip's popup (PrepareOverlay.kt).
    val ws = state.workspace
    val multi = ws.multiSelection.isNotEmpty()
    val obj = if (multi) null else ws.selection?.let { ws.scene.objects.getOrNull(it.obj) }
    val page = ws.detailsOpen && (multi || obj != null)
    // The page closes by itself once the selection is gone; a problem badge tap goes back to the print settings it points at.
    androidx.compose.runtime.LaunchedEffect(ws.detailsOpen, page) { if (ws.detailsOpen && !page) vm.scene.closeDetails() }
    val seenTick = remember { ProblemFocus.tick }
    androidx.compose.runtime.LaunchedEffect(ProblemFocus.tick) { if (ProblemFocus.tick != seenTick) vm.scene.closeDetails() }
    androidx.activity.compose.BackHandler(enabled = page) { vm.scene.closeDetails() }
    val title = if (multi) stringResource(R.string.n_selected, ws.selectedItems.size) else obj?.name.orEmpty()
    val paneName = if (page) title else stringResource(R.string.tab_print_settings)
    val landing = remember { androidx.compose.ui.focus.FocusRequester() }
    if (page) FocusFromView(landing)
    Column(Modifier.fillMaxSize()) {
        if (page) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Tip(stringResource(R.string.back)) { IconButton(onClick = vm.scene::closeDetails) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }
            Text(title, Modifier.weight(1f).focusRequester(landing).focusable(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        }
        // Keyed: the settings and the page don't share a scroll position.
        androidx.compose.runtime.key(page) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxSize().semantics { paneTitle = paneName }.scrollingFocus(scroll).verticalScroll(scroll).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!page) PresetsTab(state, vm) else if (multi) MultiSelectionCard(state, vm) else ObjectDetails(state, vm, ws.selection!!.obj)
            }
        }
    }
}

/**
 * While this is shown, keys belong to the panel: focus goes from the 3D view, whose arrows move the objects, to
 * [landing], and back to the view afterwards. Focus that is somewhere else stays there.
 */
@Composable
private fun FocusFromView(landing: androidx.compose.ui.focus.FocusRequester) {
    val root = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        fun view() = app.orcaandroid.render.PlateView.active?.get()?.takeIf { it.isAttachedToWindow }
        val took = view()?.hasFocus() == true && runCatching { landing.requestFocus() }.isSuccess
        onDispose {
            // Posted: moving the focus between views while Compose applies its changes is not safe.
            if (took) root.post { if (root.rootView.findFocus()?.onCheckIsTextEditor() != true) view()?.requestFocus() }
        }
    }
}

// --- Presets -------------------------------------------------------------------------------------

/**
 * Preset picker entries: the user's presets first in one group (open by default), then every
 * system preset inside one vendor group, nested by [sections] (vendor, or brand then material).
 */
internal fun <T> presetItems(
    presets: List<T>, userGroup: String, vendorGroup: String,
    name: (T) -> String, system: (T) -> Boolean, color: (T) -> String = { "" }, sections: (T) -> List<String>,
): List<PickerItem> {
    val (sys, user) = presets.partition(system)
    return user.sortedBy { name(it).lowercase() }.map { PickerItem(name(it), name(it), userGroup, color = color(it)) } +
        sys.map { it to sections(it) }
            .sortedWith(compareBy<Pair<T, List<String>>>({ it.second.getOrNull(0)?.lowercase() }, { it.second.getOrNull(1)?.lowercase() }, { name(it.first).lowercase() }))
            .map { (p, s) -> PickerItem(name(p), name(p), vendorGroup, s.getOrElse(0) { "" }, s.getOrElse(1) { "" }, color(p)) }
}

@Composable
private fun PresetsTab(state: UiState, vm: AppViewModel) {
    val setup = state.device.setup
    val userGroup = vm.translator.tr("User presets")
    val vendorGroup = stringResource(R.string.vendor_presets)
    SectionTitle(stringResource(R.string.printer))
    Row(verticalAlignment = Alignment.CenterVertically) {
        PickerField(stringResource(R.string.printer), state.device.printer,
            presetItems(state.device.visiblePrinters, userGroup, vendorGroup, { it.name }, { it.system }) { listOf(it.vendor) },
            vm.presets::selectPrinter, Modifier.weight(1f), modified = state.device.overrides[PresetType.PRINTER].orEmpty().isNotEmpty(),
            openGroups = setOf(userGroup))
        Tip(stringResource(R.string.edit)) { IconButton(onClick = { vm.presets.openEditor(EditorTarget.Preset(PresetType.PRINTER)) }) { Icon(Icons.Default.Edit, stringResource(R.string.edit)) } }
    }
    TextButton(onClick = vm.presets::openPrinterSetup) { Text(stringResource(R.string.manage_printers)) }
    // Like the desktop's nozzle check: the connected printer reported another nozzle than this preset's.
    val installed = state.device.nozzleMismatch
    if (installed != null && state.device.matchNozzle) {
        val model = state.device.printerInfo?.model
        val match = state.device.visiblePrinters.firstOrNull { it.model == model && it.name != state.device.printer && state.device.nozzleFits(it) }
        Text(stringResource(R.string.nozzle_mismatch, "%.1f".format(installed)), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        match?.let { m -> TextButton(onClick = { vm.presets.selectPrinter(m.name) }) { Text(stringResource(R.string.use_printer, m.name)) } }
    }
    if (state.device.supportsBedTypes) {
        val current = state.bedTypeOf(state.workspace.activePlate)
        PickerField(stringResource(R.string.plate_type), current,
            state.device.bedTypeChoices(current).map { PickerItem(it, vm.translator.plate(it)) }, { vm.scene.setPlateBedType(state.workspace.activePlate, it) })
    }

    var filamentsOpen by rememberSaveable { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(ProblemFocus.tick) { if (ProblemFocus.tick > 0) filamentsOpen = true }
    val tilesButton = @Composable {
        val label = stringResource(if (state.device.filamentTiles) R.string.filament_view_list else R.string.filament_view_tiles)
        Tip(label) { IconButton(onClick = { vm.presets.setFilamentTiles(!state.device.filamentTiles) }, modifier = Modifier.size(48.dp)) {
            Icon(if (state.device.filamentTiles) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView, label, Modifier.size(20.dp))
        } }
    }
    app.orcaandroid.ui.components.CollapsibleTitle(stringResource(R.string.filaments), filamentsOpen, { filamentsOpen = !filamentsOpen },
        actions = tilesButton.takeIf { filamentsOpen }) {
        if (!filamentsOpen) state.device.filaments.forEach { ColorDot(it.color, 16) }
    }
    if (filamentsOpen) FilamentSlots(state, vm, userGroup, vendorGroup)

    SectionTitle(stringResource(R.string.process))
    Row(verticalAlignment = Alignment.CenterVertically) {
        PickerField(stringResource(R.string.process), state.device.print,
            presetItems(setup?.prints.orEmpty(), userGroup, vendorGroup, { it.name }, { it.system }) { listOf(it.vendor.ifEmpty { "System" }) },
            vm.presets::selectPrint, Modifier.weight(1f), modified = (state.device.overrides[PresetType.PRINT].orEmpty() - FLUSH_KEYS).isNotEmpty(),
            openGroups = setOf(userGroup))
        Tip(stringResource(R.string.edit)) { IconButton(onClick = { vm.presets.openEditor(EditorTarget.Preset(PresetType.PRINT)) }) { Icon(Icons.Default.Tune, stringResource(R.string.edit)) } }
    }
    QuickSettings(state, vm)
    app.orcaandroid.ui.settings.PinnedSettings(state, vm)
}

/** The filament slots with their pickers, colours and the flushing / sync / prime tower controls. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilamentSlots(state: UiState, vm: AppViewModel, userGroup: String, vendorGroup: String) {
    val setup = state.device.setup
    val problems = state.setupProblems().associateBy { it.slot }
    // Bulk edit: long press (touch) or Shift/Ctrl+click (mouse) on a slot row multi-selects; then one profile goes to all of them.
    var picked by remember { mutableStateOf(setOf<Int>()) }
    val sel = picked.filter { it < state.device.filaments.size }.toSet()
    if (sel.isNotEmpty()) {
        androidx.compose.material3.Card(Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.n_selected, sel.size), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { picked = state.device.filaments.indices.toSet() }) { Text(stringResource(R.string.select_all)) }
                    TextButton(onClick = { picked = emptySet() }) { Text(stringResource(R.string.cancel)) }
                }
                val all = setup?.filaments.orEmpty().filter { it.system.not() || it.brandName !in state.device.hiddenFilamentVendors || sel.any { s -> state.device.filaments[s].preset == it.name } }
                val common = sel.map { state.device.filaments[it].preset }.distinct().singleOrNull() ?: ""
                PickerField(stringResource(R.string.filament), common,
                    presetItems(all, userGroup, vendorGroup, { it.name }, { it.system }, { it.color }) { listOf(it.brandName, it.type.ifEmpty { "?" }) },
                    { vm.presets.setFilaments(sel, it); picked = emptySet() }, Modifier.fillMaxWidth(), openGroups = setOf(userGroup))
            }
        }
    }
    if (state.device.filamentTiles) FilamentTiles(state, vm, userGroup, vendorGroup, problems, sel) { i -> picked = if (i in sel) sel - i else sel + i }
    else state.device.filaments.forEachIndexed { i, slot ->
        var colorDialog by remember { mutableStateOf(false) }
        val problem = problems[i]
        val reveal = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        androidx.compose.runtime.LaunchedEffect(ProblemFocus.tick) {
            if (ProblemFocus.tick > 0 && ProblemFocus.slot == i) { kotlinx.coroutines.delay(350); reveal.bringIntoView() }
        }
        Row(Modifier.bringIntoViewRequester(reveal).then(if (problem != null) Modifier.border(1.dp, Color.Red, RoundedCornerShape(8.dp)) else Modifier)
            .then(if (i in sel) Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp)) else Modifier)
            .slotSelectGesture(sel.isNotEmpty()) { picked = if (i in sel) sel - i else sel + i },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val colorName = stringResource(R.string.color) + " ${i + 1}"
            IconButton(onClick = { colorDialog = true }, modifier = Modifier.size(48.dp).semantics { contentDescription = colorName }) { ColorDot(slot.color, 22) }
            val filaments = setup?.filaments.orEmpty().filter { it.system.not() || it.brandName !in state.device.hiddenFilamentVendors || it.name == slot.preset }
            val items = presetItems(filaments, userGroup, vendorGroup, { it.name }, { it.system }, { it.color }) { listOf(it.brandName, it.type.ifEmpty { "?" }) }
            PickerField("${i + 1}", slot.preset, items,
                { vm.presets.setFilament(i, it) }, Modifier.weight(1f), modified = slot.overrides.isNotEmpty(), openGroups = setOf(userGroup))
            // A type mismatch with the AMS sync (see setupProblems): slicing is going to fail, so offer the way back.
            if (problem != null) {
                Icon(Icons.Default.PriorityHigh, null, tint = Color.Red, modifier = Modifier.size(16.dp))
                Tip(stringResource(R.string.filament_reset_to_ams, problem.synced)) { IconButton(onClick = { vm.presets.setFilament(i, problem.synced) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Refresh, stringResource(R.string.filament_reset_to_ams, problem.synced))
                } }
            }
            var lookMenu by remember { mutableStateOf(false) }
            Box {
                Tip(stringResource(R.string.filament_look)) { IconButton(onClick = { lookMenu = true }) {
                    Icon(Icons.Default.Texture, stringResource(R.string.filament_look), tint = if (slot.look != null) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                } }
                DropdownMenu(lookMenu, { lookMenu = false }) {
                    val auto = FilamentMaterial.of(slot.preset, slot.overrides["filament_type"])
                    DropdownMenuItem(text = { Text(stringResource(R.string.filament_look_auto, auto.name.lowercase())) },
                        onClick = { vm.presets.setFilamentLook(i, null); lookMenu = false })
                    FilamentMaterial.entries.forEach { m ->
                        DropdownMenuItem(text = { Text(m.name.lowercase()) }, onClick = { vm.presets.setFilamentLook(i, m.name); lookMenu = false })
                    }
                }
            }
            // New mixes come from the "+ Mix" button; a row only edits the mix it already is.
            var mixDialog by remember { mutableStateOf(false) }
            if (Mix.isMixed(slot)) Tip(stringResource(R.string.mix_title, i + 1)) { IconButton(onClick = { mixDialog = true }) {
                Icon(Icons.Default.Palette, stringResource(R.string.mix_title, i + 1), tint = MaterialTheme.colorScheme.primary)
            } }
            if (mixDialog) MixDialog(state.device.filaments, i, state.device.value(PresetType.PRINT, "enable_mixed_color_sublayer") == "1",
                { parts, sub -> vm.presets.setMix(i, parts, sub) }) { mixDialog = false }
            Tip(stringResource(R.string.edit)) { IconButton(onClick = { vm.presets.setActiveFilament(i); vm.presets.openEditor(EditorTarget.Preset(PresetType.FILAMENT)) }) {
                Icon(Icons.Default.Edit, stringResource(R.string.edit))
            } }
            if (state.device.filaments.size > 1) Tip(stringResource(R.string.delete)) { IconButton(onClick = { vm.presets.removeFilament(i) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) } }
        }
        if (Mix.isGradient(slot)) Text(stringResource(R.string.mix_gradient), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (problem != null) Text(stringResource(R.string.filament_type_mismatch, problem.have, problem.tray),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (colorDialog) ColorDialog(slot.color, { vm.presets.setFilamentColor(i, it) }, { colorDialog = false },
            state.device.filaments.filterIndexed { j, _ -> j != i }.mapNotNull { it.color })
    }
    var flushDialog by remember { mutableStateOf(false) }
    var newMix by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = vm.presets::addFilament) { Icon(Icons.Default.Add, null); Text(stringResource(R.string.add_filament)) }
        if (state.shows(Feature.FILAMENT_MIX) && state.device.filaments.count { !Mix.isMixed(it) } >= 2) OutlinedButton(onClick = { newMix = true }) { Icon(Icons.Default.Add, null); Text(stringResource(R.string.add_mix)) }
        if (state.shows(Feature.MULTI_FILAMENT) && state.device.filaments.size > 1) TextButton(onClick = { flushDialog = true }) { Text(stringResource(R.string.flushing_volumes)) }
    }
    if (flushDialog) FlushDialog(state, vm) { flushDialog = false }
    if (newMix) MixDialog(state.device.filaments, state.device.filaments.size, state.device.value(PresetType.PRINT, "enable_mixed_color_sublayer") == "1",
        { parts, sub -> if (parts != null) vm.presets.addMix(parts, sub) }) { newMix = false }
    // Like the desktop's filament sync: take the slots from what the connected Bambu printer has loaded.
    if (state.device.connection?.type == HostType.BAMBU || state.device.connection?.type == HostType.BAMBU_SIGNED) {
        OutlinedButton(onClick = vm.presets::syncFilamentsFromPrinter) { Icon(Icons.Default.Sync, null); Text(stringResource(R.string.sync_filaments)) }
    }
    // A prime tower position already set on the plate is project data: it stays at every level.
    val plate = state.workspace.scene.plates.getOrNull(state.workspace.activePlate)
    val towerSet = plate?.wipeTower != null
    // Clumping detection prints a tower with one filament too.
    if ((state.device.filaments.size > 1 || plate?.tower != null) && (towerSet || state.shows(Feature.MULTI_FILAMENT))) WipeTowerRow(state, vm)
}

/** "Bambu PLA Basic @BBL A1M" -> "PLA Basic": the brand word and the printer suffix are noise on a narrow tile. */
internal fun shortFilamentName(preset: String, brand: String): String {
    val base = preset.substringBefore(" @").trim()
    val first = brand.substringBefore(' ')
    val short = if (first.isNotEmpty() && base.startsWith("$first ", ignoreCase = true)) base.substring(first.length + 1).trim() else base
    return short.ifEmpty { preset }
}

/**
 * The slots as AMS lite-style tiles, two per line: the chip is the slot number inside the filament colour (tap = colour,
 * surface look, mix, edit, delete), the rest of the tile opens the profile picker. Selection rings the chip.
 */
@Composable
private fun FilamentTiles(state: UiState, vm: AppViewModel, userGroup: String, vendorGroup: String, problems: Map<Int, SetupProblem>,
                          sel: Set<Int>, toggle: (Int) -> Unit) {
    state.device.filaments.indices.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pair.forEach { i -> FilamentTile(state, vm, i, userGroup, vendorGroup, problems[i], i in sel, sel.isNotEmpty(), toggle, Modifier.weight(1f)) }
            if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        }
    }
    problems.forEach { (i, p) ->
        Text("${i + 1}: " + stringResource(R.string.filament_type_mismatch, p.have, p.tray), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun FilamentTile(state: UiState, vm: AppViewModel, i: Int, userGroup: String, vendorGroup: String, problem: SetupProblem?,
                         selected: Boolean, selecting: Boolean, toggle: (Int) -> Unit, modifier: Modifier) {
    val slot = state.device.filaments[i]
    val filaments = state.device.setup?.filaments.orEmpty().filter { it.system.not() || it.brandName !in state.device.hiddenFilamentVendors || it.name == slot.preset }
    val ref = filaments.firstOrNull { it.name == slot.preset }
    var picker by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var lookMenu by remember { mutableStateOf(false) }
    var colorDialog by remember { mutableStateOf(false) }
    var mixDialog by remember { mutableStateOf(false) }
    val reveal = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(ProblemFocus.tick) {
        if (ProblemFocus.tick > 0 && ProblemFocus.slot == i) { kotlinx.coroutines.delay(350); reveal.bringIntoView() }
    }
    val shape = RoundedCornerShape(10.dp)
    val outline = when { problem != null -> Color.Red; selected -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.outlineVariant }
    Row(modifier.bringIntoViewRequester(reveal).heightIn(min = 52.dp)
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface, shape)
        .border(if (selected || problem != null) 2.dp else 1.dp, outline, shape)
        .slotSelectGesture(selecting) { toggle(i) }
        .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            val rgb = hexToRgb(slot.color ?: "#FF7F27")
            val fill = Color(rgb[0], rgb[1], rgb[2])
            val ink = if (0.299f * rgb[0] + 0.587f * rgb[1] + 0.114f * rgb[2] > 0.6f) Color.Black else Color.White
            val chip = stringResource(R.string.filament) + " ${i + 1}"
            Box(Modifier.size(48.dp).clickable(role = Role.Button) { menu = true }.clearAndSetSemantics { contentDescription = chip }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(34.dp)
                    .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp) else Modifier)
                    .background(fill, CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = ink, style = MaterialTheme.typography.labelLarge)
                }
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.color)) }, leadingIcon = { ColorDot(slot.color, 18) },
                    onClick = { menu = false; colorDialog = true })
                DropdownMenuItem(text = { Text(stringResource(R.string.filament_look)) },
                    leadingIcon = { Icon(Icons.Default.Texture, null, tint = if (slot.look != null) MaterialTheme.colorScheme.primary else LocalContentColor.current) },
                    onClick = { menu = false; lookMenu = true })
                if (Mix.isMixed(slot)) DropdownMenuItem(text = {
                    Column {
                        Text(stringResource(R.string.mix_title, i + 1))
                        if (Mix.isGradient(slot)) Text(stringResource(R.string.mix_gradient), style = MaterialTheme.typography.bodySmall)
                    }
                },
                    leadingIcon = { Icon(Icons.Default.Palette, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { menu = false; mixDialog = true })
                DropdownMenuItem(text = { Text(stringResource(R.string.edit)) }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                    onClick = { menu = false; vm.presets.setActiveFilament(i); vm.presets.openEditor(EditorTarget.Preset(PresetType.FILAMENT)) })
                if (problem != null) DropdownMenuItem(text = { Text(stringResource(R.string.filament_reset_to_ams, problem.synced)) },
                    leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { menu = false; vm.presets.setFilament(i, problem.synced) })
                if (state.device.filaments.size > 1) DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                    onClick = { menu = false; vm.presets.removeFilament(i) })
            }
            DropdownMenu(lookMenu, { lookMenu = false }) {
                val auto = FilamentMaterial.of(slot.preset, slot.overrides["filament_type"])
                DropdownMenuItem(text = { Text(stringResource(R.string.filament_look_auto, auto.name.lowercase())) },
                    onClick = { vm.presets.setFilamentLook(i, null); lookMenu = false })
                FilamentMaterial.entries.forEach { m ->
                    DropdownMenuItem(text = { Text(m.name.lowercase()) }, onClick = { vm.presets.setFilamentLook(i, m.name); lookMenu = false })
                }
            }
        }
        // The name part opens the picker, not the whole tile: a D-pad never gets to a chip inside something it can focus itself.
        Row(Modifier.weight(1f).heightIn(min = 52.dp).clickable { picker = true }.padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(shortFilamentName(slot.preset, ref?.brandName.orEmpty()), style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // The brand line only earns its space when the slots differ (every tile saying "Bambu Lab" is noise).
            val brands = state.device.filaments.mapNotNull { s -> state.device.setup?.filaments?.firstOrNull { it.name == s.preset }?.takeIf { it.system }?.brandName }.toSet()
            val sub = (ref?.let { if (it.system) it.brandName.takeIf { brands.size > 1 } ?: "" else userGroup } ?: "") +
                (if (slot.overrides.isNotEmpty()) " · " + stringResource(R.string.modified) else "")
            if (sub.isNotBlank()) Text(sub.removePrefix(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = if (slot.overrides.isNotEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (problem != null) Icon(Icons.Default.PriorityHigh, null, tint = Color.Red, modifier = Modifier.size(16.dp))
        }
    }
    if (picker) app.orcaandroid.ui.components.PickerDialog("${i + 1}", slot.preset,
        presetItems(filaments, userGroup, vendorGroup, { it.name }, { it.system }, { it.color }) { listOf(it.brandName, it.type.ifEmpty { "?" }) },
        onDismiss = { picker = false }, openGroups = setOf(userGroup)) { picker = false; vm.presets.setFilament(i, it) }
    if (colorDialog) ColorDialog(slot.color, { vm.presets.setFilamentColor(i, it) }, { colorDialog = false },
        state.device.filaments.filterIndexed { j, _ -> j != i }.mapNotNull { it.color })
    if (mixDialog) MixDialog(state.device.filaments, i, state.device.value(PresetType.PRINT, "enable_mixed_color_sublayer") == "1",
        { parts, sub -> vm.presets.setMix(i, parts, sub) }) { mixDialog = false }
}

/**
 * Slot-row selection without eating normal taps: Shift/Ctrl+click toggles, a long press toggles, and once something is
 * selected ([selecting]) every tap toggles. Watches the Initial pass so the buttons inside the row never see those gestures.
 */
private fun Modifier.slotSelectGesture(selecting: Boolean, toggle: () -> Unit): Modifier = composed {
    // Stable pointerInput key: toggling the selection must not restart the gesture loop mid-press (it would cancel the release swallow).
    val selectingNow by rememberUpdatedState(selecting)
    val toggleNow by rememberUpdatedState(toggle)
    pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val ev = currentEvent
        val key = down.type == PointerType.Mouse && (ev.keyboardModifiers.isCtrlPressed || ev.keyboardModifiers.isShiftPressed)
        if (key || selectingNow) {
            down.consume()
            waitForUpOrCancellation(PointerEventPass.Initial)?.let { it.consume(); toggleNow() }
        } else {
            val held = try { withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation(PointerEventPass.Initial) }; false }
            catch (_: PointerEventTimeoutCancellationException) { true }
            if (held) {
                toggleNow()
                // Swallow the rest of the press so the release does not click a button.
                do {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
            }
        }
    }
    }
}

/** The handful of process options people change all the time, one tap away. */
@Composable
private fun QuickSettings(state: UiState, vm: AppViewModel) {
    val t = PresetType.PRINT
    fun num(key: String) = state.device.value(t, key)?.removeSuffix("%")?.toFloatOrNull()
    val fields = listOfNotNull<@Composable (Modifier) -> Unit>(
        num("layer_height")?.let { v -> { m ->
            NumberField(v, { vm.presets.setOption(t, "layer_height", it.toString()) }, m, vm.translator.tr("Layer height"), "mm", 2)
        } },
        num("sparse_infill_density")?.let { v -> { m ->
            NumberField(v, { vm.presets.setOption(t, "sparse_infill_density", "${it.toInt()}%") }, m, vm.translator.tr("Sparse infill density"), "%", 0)
        } },
        num("wall_loops")?.let { v -> { m ->
            NumberField(v, { vm.presets.setOption(t, "wall_loops", it.toInt().toString()) }, m, vm.translator.tr("Wall loops"), null, 0)
        } },
    )
    // Large text: two across, or the unit covers the number.
    fields.chunked(if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 2 else 3).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { line.forEach { it(Modifier.weight(1f)) } }
    }
    SwitchRow(vm.translator.tr("Enable support"), state.device.value(t, "enable_support") == "1") { vm.presets.setOption(t, "enable_support", if (it) "1" else "0") }
    // What the threshold angle means: the faces it would support go red in the view, live while the slider moves.
    // The chip stays while the overhang view is on, so a level drop cannot strand it.
    if ((state.shows(Feature.OVERHANG_VIEW) && state.device.value(t, "enable_support") == "1") || state.workspace.overhangView) num("support_threshold_angle")?.let { saved ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(state.workspace.overhangView, { vm.scene.setOverhangView(!state.workspace.overhangView) }, label = { Text(stringResource(R.string.show_overhangs)) })
            if (state.workspace.overhangView) {
                val angle = state.workspace.overhangDrag ?: saved
                val angleText = if (angle.roundToInt() == 0) stringResource(R.string.overhang_angle_auto) else stringResource(R.string.overhang_angle, angle.roundToInt())
                Text(angleText,
                    Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                Slider(angle, { vm.scene.setOverhangView(true, it.roundToInt().toFloat()) }, valueRange = 0f..90f,
                    onValueChangeFinished = {
                        vm.state.value.workspace.overhangDrag?.let { vm.presets.setOption(t, "support_threshold_angle", it.roundToInt().toString()) }
                        vm.scene.setOverhangView(true)
                    }, modifier = Modifier.weight(1f).padding(start = 8.dp).sliderNamed(angleText))
            }
        }
    }
    state.device.value(t, "brim_type")?.let { brim ->
        SwitchRow(vm.translator.tr("Brim"), brim != "no_brim") { vm.presets.setOption(t, "brim_type", if (it) "auto_brim" else "no_brim") }
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    // The whole row toggles, not just the switch.
    Row(Modifier.fillMaxWidth().toggleRow(checked, Role.Switch, enabled, onChange), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, null, enabled = enabled)
    }
}

@Composable
private fun WipeTowerRow(state: UiState, vm: AppViewModel) {
    val plate = state.workspace.scene.plates.getOrNull(state.workspace.activePlate) ?: return
    val pos = plate.wipeTower
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(vm.translator.tr("Prime tower"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (pos != null) {
            val version = state.workspace.scene.meshVersion
            // The place asked for last, until the engine answers: Y typed right after X must not bring the old X back.
            var asked by remember(plate.index, version, pos) { mutableStateOf(pos) }
            fun move(to: Pair<Float, Float>) { asked = to; vm.scene.setWipeTower(plate.index, to) }
            // Per plate: a number typed for one plate never goes to the next one.
            key(plate.index) {
                NumberField(pos.first, { move(it to asked.second) }, Modifier.weight(1f), "X", "mm", 1, answer = version)
                NumberField(pos.second, { move(asked.first to it) }, Modifier.weight(1f), "Y", "mm", 1, answer = version)
            }
            Tip(stringResource(R.string.reset)) { IconButton(onClick = { vm.scene.setWipeTower(plate.index, null) }) { Icon(Icons.Default.Delete, stringResource(R.string.reset)) } }
        } else {
            TextButton(onClick = { vm.scene.fixWipeTower(plate.index) }) { Text(stringResource(R.string.set_position)) }
        }
    }
}

// --- Object details (the panel's page for the selection) ------------------------------------------

/** Actions on all selected objects: their filament, duplicate, delete. */
@Composable
private fun MultiSelectionCard(state: UiState, vm: AppViewModel) {
    val objs = state.workspace.selectedItems.map { it.obj }.distinct().mapNotNull { state.workspace.scene.objects.getOrNull(it) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // The count is in the Details page header.
            if (state.device.filaments.size > 1) {
                // Shown when all selected objects share it; picking sets it on all of them.
                val ext = objs.map { it.settings["extruder"] ?: "1" }.distinct().singleOrNull() ?: ""
                PickerField(stringResource(R.string.filament), ext,
                    state.device.filaments.mapIndexed { i, f -> PickerItem((i + 1).toString(), "${i + 1}: ${f.preset}", color = f.color.orEmpty()) },
                    { vm.scene.setSelectedObjectsSetting("extruder", it) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { vm.scene.duplicate(1) }) { Text(stringResource(R.string.duplicate)) }
                OutlinedButton(onClick = vm.scene::deleteSelected) { Icon(Icons.Default.Delete, null); Text(" " + stringResource(R.string.delete)) }
            }
        }
    }
}

@Composable
private fun ObjectDetails(state: UiState, vm: AppViewModel, objIndex: Int) {
    val o = state.workspace.scene.objects[objIndex]
    val sel = state.workspace.selection ?: return
    val inst = o.instances.getOrNull(sel.instance) ?: return
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (o.instances.size > 1) {
            PickerField(stringResource(R.string.instance), sel.instance.toString(),
                o.instances.map { PickerItem(it.index.toString(), "#${it.index + 1}") }, { vm.scene.select(sel.copy(instance = it.toInt(), volume = -1)) })
        }
        Vec3Fields(stringResource(R.string.position), inst.offset.x, inst.offset.y, inst.offset.z, "mm", { x, y, z -> vm.scene.setTransform(offset = Vec3(x, y, z)) })
        Vec3Fields(stringResource(R.string.rotation), inst.rotation.x, inst.rotation.y, inst.rotation.z, "°", { x, y, z -> vm.scene.setTransform(rotation = Vec3(x, y, z)) }, 1)
        Vec3Fields(stringResource(R.string.scale), inst.scale.x * 100, inst.scale.y * 100, inst.scale.z * 100, "%",
            { x, y, z -> vm.scene.setTransform(scale = Vec3(x / 100, y / 100, z / 100)) }, 1)
        Vec3Fields(stringResource(R.string.size), inst.size.x, inst.size.y, inst.size.z, "mm", { x, y, z ->
            vm.scene.setTransform(scale = scaleForSize(inst.scale, inst.size, Vec3(x, y, z), app.orcaandroid.ui.components.ownAxes(inst.rotation)))
        })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mirror), style = MaterialTheme.typography.labelMedium)
            listOf("X", "Y", "Z").forEachIndexed { axis, label ->
                OutlinedButton(onClick = {
                    val m = inst.mirror
                    vm.scene.setTransform(mirror = when (axis) { 0 -> m.copy(x = -m.x); 1 -> m.copy(y = -m.y); else -> m.copy(z = -m.z) })
                }) { Text(label) }
            }
        }
        if (state.device.filaments.size > 1) {
            val ext = o.settings["extruder"] ?: "1"
            PickerField(stringResource(R.string.filament), ext,
                state.device.filaments.mapIndexed { i, f -> PickerItem((i + 1).toString(), "${i + 1}: ${f.preset}", color = f.color.orEmpty()) },
                { vm.scene.setObjectSetting(objIndex, -1, "extruder", it) })
        }
        if (state.shows(Feature.OBJECT_SETTINGS)) FilledTonalButton(onClick = { vm.presets.openEditor(EditorTarget.Object(objIndex)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Tune, null); Text(" " + stringResource(R.string.object_settings, o.settings.overrides.size))
        }

        if (o.volumes.size > 1) {
            HorizontalDivider()
            Text(stringResource(R.string.parts_and_modifiers), style = MaterialTheme.typography.labelLarge)
            o.volumes.forEach { v ->
                val vSel = sel.volume == v.index
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // The name takes the tap, not the row: a D-pad never gets to buttons inside something it can focus itself.
                    Text(volumeLabel(v.type) + " · " + v.name, Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(vSel) { vm.scene.select(sel.copy(volume = if (vSel) -1 else v.index)) }.wrapContentHeight(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = if (vSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    if (v.type == VolumeType.PART || v.type == VolumeType.MODIFIER) {
                        Tip(stringResource(R.string.settings)) { IconButton(onClick = { vm.presets.openEditor(EditorTarget.Object(objIndex, v.index)) }) { Icon(Icons.Default.Tune, stringResource(R.string.settings)) } }
                    }
                    Tip(stringResource(R.string.delete)) { IconButton(onClick = { vm.scene.select(sel.copy(volume = v.index)); vm.scene.deleteSelected() }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) } }
                }
                if (vSel) VolumeTransform(vm, v)
            }
        }

        // Height ranges are project data: the block stays while the object has any, and its "+" needs LAYER_HEIGHT.
        val addRange = state.shows(Feature.LAYER_HEIGHT)
        if (addRange || o.layerRanges.isNotEmpty()) {
            HorizontalDivider()
            LayerRanges(vm, objIndex, o.layerRanges, inst.size.z, addRange)
        }
    }
}

/**
 * The copy's scale that makes its box [size] (world axes) come out as [wanted]. The scale is on the copy's own axes, which a
 * turn swaps: [own] ([app.orcaandroid.ui.components.ownAxes]) names them; null (a free angle) keeps the axes as they are.
 */
internal fun scaleForSize(scale: Vec3, size: Vec3, wanted: Vec3, own: IntArray?): Vec3 {
    val world = floatArrayOf(wanted.x / size.x.coerceAtLeast(1e-3f), wanted.y / size.y.coerceAtLeast(1e-3f), wanted.z / size.z.coerceAtLeast(1e-3f))
    val f = FloatArray(3).also { o -> for (i in 0..2) o[own?.get(i) ?: i] = world[i] }
    return Vec3(scale.x * f[0], scale.y * f[1], scale.z * f[2])
}

/** Position, rotation and size of the selected part, in its object's coordinates. */
@Composable
private fun VolumeTransform(vm: AppViewModel, v: Volume) {
    Column(Modifier.padding(start = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Vec3Fields(stringResource(R.string.part_position), v.offset.x, v.offset.y, v.offset.z, "mm", { x, y, z -> vm.scene.setVolumeTransform(offset = Vec3(x, y, z)) })
        Vec3Fields(stringResource(R.string.rotation), v.rotation.x, v.rotation.y, v.rotation.z, "°", { x, y, z -> vm.scene.setVolumeTransform(rotation = Vec3(x, y, z)) }, 1)
        Vec3Fields(stringResource(R.string.size), v.size.x, v.size.y, v.size.z, "mm", { x, y, z ->
            vm.scene.setVolumeTransform(scale = Vec3(v.scale.x * x / v.size.x.coerceAtLeast(1e-3f), v.scale.y * y / v.size.y.coerceAtLeast(1e-3f),
                v.scale.z * z / v.size.z.coerceAtLeast(1e-3f)))
        })
    }
}

@Composable
private fun volumeLabel(t: VolumeType) = stringResource(
    when (t) {
        VolumeType.PART -> R.string.vol_part
        VolumeType.NEGATIVE -> R.string.vol_negative
        VolumeType.MODIFIER -> R.string.vol_modifier
        VolumeType.SUPPORT_BLOCKER -> R.string.vol_blocker
        VolumeType.SUPPORT_ENFORCER -> R.string.vol_enforcer
    }
)

/** [r] with a new start; one at or above the end moves the end 0.5 mm above it (desktop: GUI_ObjectLayers.cpp). */
internal fun rangeFrom(r: LayerRange, from: Float): LayerRange = r.copy(from = from, to = if (from < r.to) r.to else from + 0.5f)

/** [r] with a new end; null when it is not above the start. */
internal fun rangeTo(r: LayerRange, to: Float): LayerRange? = if (to > r.from) r.copy(to = to) else null

/** Height ranges with their own settings (desktop: "Height range modifier"). */
@Composable
private fun LayerRanges(vm: AppViewModel, obj: Int, ranges: List<LayerRange>, height: Float, canAdd: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.height_ranges), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (canAdd) Tip(stringResource(R.string.add)) { IconButton(onClick = {
            val from = ranges.maxOfOrNull { it.to } ?: 0f
            vm.scene.setLayerRanges(obj, ranges + LayerRange(from, (from + 2f).coerceAtMost(height.coerceAtLeast(from + 0.2f)), emptyMap()))
        }) { Icon(Icons.Default.Add, stringResource(R.string.add)) } }
    }
    ranges.forEachIndexed { i, r ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // A refused end leaves the range as it is; [refused] then makes the field show it again.
            var refused by remember { mutableIntStateOf(0) }
            fun put(changed: LayerRange?) {
                if (changed == null) refused++
                else vm.scene.setLayerRanges(obj, ranges.mapIndexed { j, x -> if (j == i) changed else x })
            }
            NumberField(r.from, { v -> put(rangeFrom(r, v)) }, Modifier.weight(1f), stringResource(R.string.from), "mm")
            NumberField(r.to, { v -> put(rangeTo(r, v)) }, Modifier.weight(1f), stringResource(R.string.to), "mm", answer = refused)
            Tip(stringResource(R.string.settings)) { IconButton(onClick = { vm.presets.openEditor(EditorTarget.Range(obj, i)) }) { Icon(Icons.Default.Tune, stringResource(R.string.settings)) } }
            Tip(stringResource(R.string.delete)) { IconButton(onClick = { vm.scene.setLayerRanges(obj, ranges.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) } }
        }
    }
}
