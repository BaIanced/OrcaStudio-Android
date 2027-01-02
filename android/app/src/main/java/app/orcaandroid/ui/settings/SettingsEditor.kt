package app.orcaandroid.ui.settings

import app.orcaandroid.ui.FLUSH_KEYS
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.core.Mix
import app.orcaandroid.core.OptionDef
import app.orcaandroid.core.overrides
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.SettingsGroup
import app.orcaandroid.core.SettingsPage
import app.orcaandroid.core.Translator
import app.orcaandroid.plugins.Plugins
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.CreateNamedDocument
import app.orcaandroid.ui.EditorTarget
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.WIDE_LAYOUT
import app.orcaandroid.ui.components.KeyboardOnOk
import app.orcaandroid.ui.components.rowKeys
import app.orcaandroid.ui.components.ConfirmDialog
import app.orcaandroid.ui.components.PickerDialog
import app.orcaandroid.ui.components.PickerItem
import app.orcaandroid.ui.components.inactiveTabLine
import app.orcaandroid.ui.prepare.ColorDot
import app.orcaandroid.ui.prepare.presetItems
import app.orcaandroid.ui.prepare.Tip
import kotlinx.coroutines.launch

/** Where the edited values come from and go to: a preset, an object/part, or a height range. */
private class EditSource(
    val type: PresetType,
    val value: (String) -> String?,
    val isModified: (String) -> Boolean,
    val set: (String, String) -> Unit,
    val reset: (String) -> Unit,
    val modifiedCount: Int,
    /** The filament slot [set] is for (0 for everything else). */
    val slot: Int = 0,
)

@Composable
fun SettingsEditor(state: UiState, vm: AppViewModel) {
    val target = state.chrome.editor ?: return
    androidx.activity.compose.BackHandler(onBack = vm.presets::closeEditor)
    when (target) {
        is EditorTarget.Preset -> PresetEditor(state, vm, target.type, target.pickCompare, target.focus, target.pinMode)
        is EditorTarget.Object -> {
            val o = state.workspace.scene.objects.getOrNull(target.obj) ?: run { LaunchedEffect(Unit) { vm.presets.closeEditor() }; return }
            val settings = (if (target.volume >= 0) o.volumes.getOrNull(target.volume)?.settings.orEmpty() else o.settings).overrides
            val title = if (target.volume >= 0) o.volumes.getOrNull(target.volume)?.name.orEmpty() else o.name
            // A part prints with its object's settings where it has none of its own.
            val merged = if (target.volume >= 0) o.settings.overrides + settings else settings
            val source = EditSource(
                PresetType.PRINT,
                value = { k -> merged[k] ?: state.device.value(PresetType.PRINT, k) },
                isModified = { k -> settings.containsKey(k) },
                set = { k, v -> vm.scene.setObjectSetting(target.obj, target.volume, k, v) },
                reset = { k -> vm.scene.setObjectSetting(target.obj, target.volume, k, null) },
                modifiedCount = settings.size,
            )
            EditorFrame(vm, state, stringResource(R.string.object_settings_title), title, source, objectMode = true, objectSettings = merged)
        }
        is EditorTarget.Range -> {
            val o = state.workspace.scene.objects.getOrNull(target.obj)
            val r = o?.layerRanges?.getOrNull(target.range) ?: run { LaunchedEffect(Unit) { vm.presets.closeEditor() }; return }
            val source = EditSource(
                PresetType.PRINT,
                value = { k -> r.settings[k] ?: o.settings[k] ?: state.device.value(PresetType.PRINT, k) },
                isModified = { k -> k in r.settings.overrides },
                set = { k, v -> vm.scene.setRangeSetting(target.obj, target.range, k, v) },
                reset = { k -> vm.scene.setRangeSetting(target.obj, target.range, k, null) },
                modifiedCount = r.settings.overrides.size,
            )
            EditorFrame(vm, state, stringResource(R.string.range_settings_title), "${o.name} · %.2f–%.2f mm".format(java.util.Locale.ROOT, r.from, r.to),
                source, objectMode = true, objectSettings = o.settings.overrides + r.settings.overrides)
        }
        is EditorTarget.Compare -> CompareView(vm, target)
    }
}

private val TYPE_TITLES = mapOf(PresetType.PRINT to R.string.process, PresetType.FILAMENT to R.string.filament, PresetType.PRINTER to R.string.printer)

@Composable
private fun PresetEditor(state: UiState, vm: AppViewModel, type: PresetType, pickCompare: Boolean = false, focus: String? = null, pinMode: Boolean = false) {
    var saveDialog by remember { mutableStateOf(false) }
    var replacing by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var comparePick by remember { mutableStateOf(pickCompare) }
    var menu by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(CreateNamedDocument()) { it?.let { u -> vm.presets.exportPreset(type, u) } }
    val slot = if (type == PresetType.FILAMENT) state.device.activeFilament else 0
    val source = EditSource(
        type,
        value = { k -> state.device.value(type, k) },
        isModified = { k -> state.device.isModified(type, k) },
        set = { k, v -> vm.presets.setOption(type, k, v, slot) },
        reset = { k -> vm.presets.resetOption(type, k) },
        // The mix recipe of a mixed slot is no edit of its preset.
        modifiedCount = (state.device.overridesOf(type) - Mix.KEYS - FLUSH_KEYS).size,
        slot = slot,
    )
    val focusManager = LocalFocusManager.current
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
    val name = state.device.presetName(type).orEmpty()
    EditorFrame(vm, state, stringResource(R.string.settings), name, source, objectMode = false, focus = focus, pinMode = pinMode,
        tabs = {
            PrimaryTabRow(selectedTabIndex = type.ordinal) {
                PresetType.entries.forEach { t ->
                    Tab(t == type, { vm.presets.openEditor(EditorTarget.Preset(t)) }, Modifier.inactiveTabLine(t == type), text = { app.orcaandroid.ui.TabLabel(stringResource(TYPE_TITLES.getValue(t))) })
                }
            }
            if (type == PresetType.FILAMENT && state.device.filaments.size > 1) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.device.filaments.forEachIndexed { i, f ->
                        FilterChip(i == state.device.activeFilament, { vm.presets.setActiveFilament(i) }, label = { Text("${i + 1}") }, leadingIcon = { ColorDot(f.color) })
                    }
                }
            }
        },
        actions = { narrow ->
            // A tap leaves the focus in the field: without this the preset is saved without the value just typed there.
            val save = { if (touch) focusManager.clearFocus(); saveDialog = true }
            if (narrow) Tip(stringResource(R.string.save_as)) { IconButton(onClick = save) { Icon(Icons.Default.Save, stringResource(R.string.save_as)) } }
            else TextButton(onClick = save) { Text(stringResource(R.string.save_as), maxLines = 1) }
            Box {
                Tip(stringResource(R.string.more)) { IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) } }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (source.modifiedCount > 0) DropdownMenuItem(text = { Text(stringResource(R.string.reset_all)) }, onClick = { menu = false; vm.presets.resetAll(type) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.compare_with)) }, onClick = { menu = false; comparePick = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.export_preset)) }, onClick = { menu = false; export.launch("$name.json") })
                    if (vm.presets.isUserPreset(type)) DropdownMenuItem(text = { Text(stringResource(R.string.delete_preset)) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        })

    val scope = rememberCoroutineScope()
    if (saveDialog) PresetNameDialog(suggestUserName(name), { scope.launch { if (vm.presets.replacesPreset(type, it)) replacing = it else vm.presets.savePresetAs(type, it) } }) { saveDialog = false }
    replacing?.let { n ->
        ConfirmDialog(stringResource(R.string.save_preset_title), stringResource(R.string.ai_confirm_overwrites, n), stringResource(R.string.save),
            { vm.presets.savePresetAs(type, n) }) { replacing = null }
    }
    if (confirmDelete) ConfirmDialog(stringResource(R.string.delete_preset), stringResource(R.string.delete_preset_text, name), stringResource(R.string.delete),
        { vm.presets.deleteSelectedPreset(type) }) { confirmDelete = false }
    if (comparePick) {
        val userGroup = vm.translator.tr("User presets")
        val vendorGroup = stringResource(R.string.vendor_presets)
        val items = when (type) {
            PresetType.PRINT -> presetItems(state.device.setup?.prints.orEmpty(), userGroup, vendorGroup, { it.name }, { it.system }) { listOf(it.vendor.ifEmpty { "System" }) }
            PresetType.FILAMENT -> presetItems(state.device.setup?.filaments.orEmpty(), userGroup, vendorGroup, { it.name }, { it.system }, { it.color }) { listOf(it.brandName, it.type.ifEmpty { "?" }) }
            PresetType.PRINTER -> presetItems(state.device.printers, userGroup, vendorGroup, { it.name }, { it.system }) { listOf(it.vendor) }
        }.filter { it.id != name }
        PickerDialog(stringResource(R.string.compare_with), null, items, onDismiss = { comparePick = false }, openGroups = setOf(userGroup)) {
            comparePick = false
            vm.presets.openEditor(EditorTarget.Compare(type, name, it))
        }
    }
}

@Composable
private fun EditorFrame(
    vm: AppViewModel,
    state: UiState,
    title: String,
    subtitle: String,
    source: EditSource,
    objectMode: Boolean,
    objectSettings: Map<String, String>? = null,
    focus: String? = null,
    pinMode: Boolean = false,
    tabs: @Composable () -> Unit = {},
    /** The title bar's own buttons; true where a worded one would leave the title no room. */
    actions: @Composable (narrow: Boolean) -> Unit = {},
) {
    val type = source.type
    val tr = vm.translator
    // Process options of the preset itself can be pinned to the main view (not per-object ones).
    val pinnable = !objectMode && type == PresetType.PRINT
    // An object's editor greys out by the object's own settings (support enabled there, not in the process).
    val optionStates by produceState(state.device.optionStates, objectSettings, state.device.optionStates) {
        value = objectSettings?.let { s -> runCatching { vm.presets.objectOptionStates(s) }.getOrNull() } ?: state.device.optionStates
    }
    var defs by remember(type) { mutableStateOf<Map<String, OptionDef>>(emptyMap()) }
    LaunchedEffect(type) {
        runCatching { vm.presets.optionDefs(type) }.onSuccess { list -> defs = list.associateBy { it.key } }
            .onFailure { vm.showError(it.message ?: it.toString()) }
    }
    val pages = remember(type, defs) { if (defs.isEmpty()) emptyList() else buildPages(vm.presets.settingsLayout(type), defs) }
    var mode by rememberSaveable { mutableIntStateOf(1) }
    var query by remember(type, focus) { mutableStateOf(focus.orEmpty()) }
    var searching by remember(focus) { mutableStateOf(focus != null) }
    var pageIndex by rememberSaveable(type) { mutableIntStateOf(0) }
    // Per-object editors start with only what the object overrides; "all" shows every option.
    var onlyModified by remember { mutableStateOf(objectMode && source.modifiedCount > 0) }
    // Risky values (hot nozzle/bed, printer geometry) wait for a confirm; cancel re-keys the rows to drop the typed text.
    // The change waits with its question: a tap on another slot or tab may have asked it, so [source] is another one by then.
    var pendingDanger by remember { mutableStateOf<Pair<DangerRule, () -> Unit>?>(null) }
    // Clumping detection without its prime tower waits for a yes the same way, as on the desktop.
    var pendingClumping by remember { mutableStateOf<Pair<ClumpingQuestion, () -> Unit>?>(null) }
    var resetTick by remember { mutableIntStateOf(0) }
    val guardedSet: (String, String) -> Unit = { key, v ->
        val rule = dangerRule(type, key, v)?.takeIf { it.name !in state.device.dangerAllowed }
        val clumping = if (objectMode) null else clumpingQuestion(type, key, v, source.value)
        val apply = { source.set(key, v) }
        if (rule != null) pendingDanger = rule to apply
        else if (clumping != null) pendingClumping = clumping to apply
        else apply()
        if (rule != null || clumping != null) OpenField.asks()
    }
    pendingClumping?.let { (question, apply) ->
        ClumpingDialog(question, onConfirm = { apply(); pendingClumping = null }, onDismiss = { pendingClumping = null; resetTick++ })
    }
    pendingDanger?.let { (rule, apply) ->
        DangerDialog(rule, onConfirm = { always ->
            if (always) vm.presets.allowDanger(rule.name)
            apply(); pendingDanger = null
        }, onDismiss = { pendingDanger = null; resetTick++ })
    }
    // Without Expert settings: Simple/Advanced options only, and a vendor printer's fixed hardware stays hidden.
    // Changed options and the one a link points at always show, so they can be traced and reset.
    val expert = state.device.expertSettings
    val vendorPrinter = type == PresetType.PRINTER && !objectMode &&
        state.device.printers.firstOrNull { it.name == state.device.printer }?.let { it.system || it.base.isNotEmpty() } == true
    val placed = remember(type) { vm.presets.settingsLayout(type).flatMap { p -> p.groups.flatMap { it.options } }.toSet() }
    fun allowed(def: OptionDef) = expert || (shownWithoutExpert(type, def.key, def.mode, vendorPrinter) && hasDesktopName(def, def.key in placed)) || source.isModified(def.key) || def.key == focus
    val shownMode = if (expert) mode else mode.coerceAtMost(1)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxWidth = maxWidth
        val wide = maxWidth >= WIDE_LAYOUT
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Tip(stringResource(R.string.back)) { IconButton(onClick = vm.presets::closeEditor) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle + if (source.modifiedCount > 0) "  ·  " + stringResource(R.string.n_modified, source.modifiedCount) else "",
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Tip(stringResource(R.string.search)) { IconButton(onClick = { searching = !searching; if (!searching) query = "" }) { Icon(Icons.Default.Search, stringResource(R.string.search)) } }
                actions(maxWidth < 360.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale)
            }
            tabs()
            if (searching) {
                val focus = remember { FocusRequester() }
                KeyboardOnOk { tv, _ ->
                    OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.search_setting)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus).then(tv).rowKeys())
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f, fill = false)) {
                    val labels = listOf(R.string.mode_simple, R.string.mode_advanced, R.string.mode_expert).take(if (expert) 3 else 2)
                    labels.forEachIndexed { i, label ->
                        SegmentedButton(shownMode == i, { mode = i }, SegmentedButtonDefaults.itemShape(i, labels.size)) { Text(stringResource(label), maxLines = 1) }
                    }
                }
                // Presets too: "N modified" in the title is otherwise hard to trace to its options.
                if (objectMode || source.modifiedCount > 0 || onlyModified)
                    FilterChip(onlyModified, { onlyModified = !onlyModified }, label = { Text(stringResource(R.string.only_changed) + if (source.modifiedCount > 0) " (${source.modifiedCount})" else "") })
            }
            HorizontalDivider()

            fun visible(def: OptionDef) = allowed(def) && (def.mode <= shownMode || (shownMode == 2 && def.mode == 3))
            val rows = remember(pages) { pages.rowLabels() }
            val hidden = optionStates.hidden
            // A tab with no option at this mode (e.g. Speed in Simple) is dropped.
            val shown = pages.filter { page ->
                page.groups.any { g -> g.options.any { key -> defs[key]?.let { visible(it) && key !in hidden && source.value(key) != null } == true } }
            }.ifEmpty { pages }
            val current = pageIndex.coerceIn(0, (shown.size - 1).coerceAtLeast(0))
            val groups: List<SettingsGroup> = when {
                query.isNotBlank() -> {
                    val q = query.trim().lowercase()
                    pages.flatMap { page ->
                        page.groups.mapNotNull { g ->
                            val hits = g.options.filter { key ->
                                val d = defs[key]?.takeIf(::allowed) ?: return@filter false
                                val row = rows[key].orEmpty()
                                listOf(key, d.label, d.fullLabel, row, tr.tr(d.label), tr.tr(d.fullLabel), tr.tr(row), tr.tr(d.tooltip)).any { it.lowercase().contains(q) }
                            }
                            if (hits.isEmpty()) null else SettingsGroup("${tr.tr(page.title)} › ${tr.tr(g.title)}", hits)
                        }
                    }
                }
                onlyModified -> pages.flatMap { page ->
                    page.groups.mapNotNull { g ->
                        val hits = g.options.filter(source.isModified)
                        if (hits.isEmpty()) null else SettingsGroup("${tr.tr(page.title)} › ${tr.tr(g.title)}", hits)
                    }
                }
                else -> shown.getOrNull(current)?.groups.orEmpty()
            }
            val showPages = query.isBlank() && !onlyModified
            if (!wide && showPages && shown.isNotEmpty()) {
                PrimaryScrollableTabRow(selectedTabIndex = current, edgePadding = 8.dp) {
                    shown.forEachIndexed { i, p -> Tab(i == current, { pageIndex = i }, Modifier.inactiveTabLine(i == current), text ={ Text(tr.tr(p.title)) }) }
                }
            }
            val haptic = LocalHapticFeedback.current
            // `current` is a key: the gesture lambda would otherwise keep the page it started on and only swipe once.
            Row(Modifier.fillMaxSize().pointerInput(shown.size, showPages, current) {
                if (!showPages) return@pointerInput
                // Swipe sideways to move between tabs.
                var drag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        val to = if (drag < -80.dp.toPx() && current < shown.lastIndex) current + 1
                            else if (drag > 80.dp.toPx() && current > 0) current - 1 else null
                        if (to != null) { pageIndex = to; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    },
                ) { _, dx -> drag += dx }
            }) {
                if (wide && showPages) {
                    LazyColumn(Modifier.width(220.dp).fillMaxHeight().padding(vertical = 8.dp)) {
                        itemsIndexed(shown) { i, page ->
                            val selected = i == current
                            Text(
                                tr.tr(page.title),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
                                    .clickable { pageIndex = i }.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
                val paneName = if (showPages) shown.getOrNull(current)?.let { tr.tr(it.title) }.orEmpty() else ""
                LazyColumn(Modifier.weight(1f).fillMaxHeight().semantics { paneTitle = paneName }.padding(horizontal = 12.dp)) {
                    groups.forEach { group ->
                        val options = group.options.mapNotNull { defs[it] }.filter {
                            (if (query.isNotBlank() || onlyModified) allowed(it) else visible(it)) && it.key !in hidden && source.value(it.key) != null
                        }
                        if (options.isEmpty()) return@forEach
                        item(key = "g:${group.title}") {
                            SettingHeading(if (showPages) tr.tr(group.title) else group.title, SettingFamily.of(group.title))
                        }
                        items(options, key = { "o:${group.title}:${it.key}" }) { def ->
                            androidx.compose.runtime.key(resetTick, source.slot) {
                                OptionRow(def, rows[def.key], source.value(def.key).orEmpty(), source.isModified(def.key), def.key !in optionStates.disabled,
                                    wide, tr, { guardedSet(def.key, it) }, { source.reset(def.key) },
                                    pinned = if (pinnable) def.key in state.device.pinnedSettings else null, pinToggle = pinMode,
                                    inherited = overriddenKey(def.key)?.let { k -> state.device.value(PresetType.PRINTER, k) ?: state.device.value(PresetType.PRINT, k) }?.ifEmpty { null },
                                ) { vm.presets.togglePinned(def.key) }
                            }
                        }
                    }
                    item { Spacer(Modifier.heightIn(min = 48.dp)) }
                }
            }
        }
    }
}

private val DANGER_TEXT = mapOf(DangerRule.NOZZLE_TEMP to R.string.danger_nozzle_temp, DangerRule.BED_TEMP to R.string.danger_bed_temp,
    DangerRule.PRINTER_GEOMETRY to R.string.danger_printer_geometry)

/** The desktop's question about clumping detection without a prime tower: Yes sets the value, Cancel leaves it. */
@Composable
private fun ClumpingDialog(question: ClumpingQuestion, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.clumping_title)) },
        text = { Text(stringResource(if (question == ClumpingQuestion.DETECTION_ON) R.string.clumping_detection_on else R.string.clumping_tower_off)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.yes)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** One confirm for a risky value: Allow once, Always (this kind of change, app-wide; reset in More) or Cancel. */
@Composable
private fun DangerDialog(rule: DangerRule, onConfirm: (always: Boolean) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.danger_title)) },
        text = {
            Column {
                Text(stringResource(DANGER_TEXT.getValue(rule)))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.danger_always_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onConfirm(true) }) { Text(stringResource(R.string.danger_always)) }
                TextButton(onClick = { onConfirm(false) }) { Text(stringResource(R.string.danger_allow_once)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Desktop layout plus a trailing page for options the layout does not place. */
private fun buildPages(layout: List<SettingsPage>, defs: Map<String, OptionDef>): List<SettingsPage> {
    val placed = layout.flatMap { p -> p.groups.flatMap { it.options } }.toSet()
    val rest = defs.values.filter { it.key !in placed && !it.readonly }
    val extra = rest.groupBy { it.category.ifEmpty { "Others" } }.toSortedMap()
        .map { (category, list) -> SettingsGroup(category, list.map { it.key }) }
    if (extra.isEmpty()) return layout
    // Append to the desktop's own "Others" page where there is one.
    val others = layout.indexOfLast { it.title == "Others" }
    return if (others < 0) layout + SettingsPage("Others", extra)
    else layout.mapIndexed { i, p -> if (i == others) p.copy(groups = p.groups + extra) else p }
}

/** Option key -> label of the desktop row it shares (see [SettingsGroup.rows]). */
private fun List<SettingsPage>.rowLabels(): Map<String, String> = flatMap { p -> p.groups.flatMap { it.rows.entries } }.associate { it.key to it.value }

/** "Cool Plate · First layer" for an option on a shared row, else the option's own label. An option without one ([own] is empty) has the row's, or its key. */
internal fun withRow(row: String?, own: String, key: String, tr: (String) -> String): String {
    val shared = row?.let(tr).orEmpty()
    return if (shared == own) own.ifEmpty { key } else listOf(shared, own).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Asks for the name to save a preset under; a name that can't be a file's shows the refused characters. [onConfirm] gets it trimmed. */
@Composable
private fun PresetNameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val refused = text.isNotBlank() && !isPresetName(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_preset_title)) },
        text = {
            KeyboardOnOk { tv, _ ->
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, isError = refused,
                    supportingText = if (refused) { { Text("✗ " + PRESET_NAME_REFUSED.toList().joinToString(" ")) } } else null, modifier = tv.rowKeys())
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm(text.trim()) }, enabled = isPresetName(text)) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun suggestUserName(base: String): String = base.substringBefore(" @").trim().ifEmpty { base } + " - Custom"

@Composable
private fun OptionRow(
    def: OptionDef,
    row: String?,
    value: String,
    modified: Boolean,
    enabled: Boolean,
    wide: Boolean,
    tr: Translator,
    onChange: (String) -> Unit,
    onReset: () -> Unit,
    pinned: Boolean? = null,
    pinToggle: Boolean = false,
    /** What a filament option without a value of its own takes, from the printer or the process. */
    inherited: String? = null,
    onPin: () -> Unit = {},
) {
    var showTooltip by remember { mutableStateOf(false) }
    // Options sharing a desktop row carry its label: six plates each have a "First layer" / "Other layers".
    val text = withRow(row, tr.tr(def.label.ifEmpty { def.fullLabel }), def.key, tr::tr)
    val label: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (modified) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surface, CircleShape))
            Text(text, Modifier.padding(start = 8.dp).clickable(enabled = def.tooltip.isNotEmpty() || pinned != null) { showTooltip = true },
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
            if (pinned == true && !pinToggle) Icon(Icons.Filled.PushPin, stringResource(R.string.pinned), Modifier.padding(start = 4.dp).size(14.dp),
                tint = MaterialTheme.colorScheme.primary)
        }
    }
    val trailing: @Composable () -> Unit = {
        if (pinToggle && pinned != null) {
            val pinLabel = stringResource(if (pinned) R.string.unpin_setting else R.string.pin_setting)
            Tip(pinLabel) { IconButton(onClick = onPin) {
                Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, pinLabel, tint = if (pinned) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            } }
        }
        if (wide) Tip(stringResource(R.string.info)) { IconButton(onClick = { showTooltip = true }, enabled = def.tooltip.isNotEmpty() || pinned != null) { Icon(Icons.Default.Info, stringResource(R.string.info)) } }
        Tip(stringResource(R.string.reset)) { IconButton(onClick = onReset, enabled = modified) { Icon(Icons.Default.Refresh, stringResource(R.string.reset)) } }
    }
    // As on the desktop: a tick for a value of its own, else the inherited one in grey.
    val editor: @Composable () -> Unit = {
        if (inherited == null) OptionEditor(def, value, enabled, tr, onChange = onChange)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            val own = !isUnset(value)
            val ownLabel = stringResource(R.string.filament_own_value, text)
            Checkbox(own, { onChange(entriesLike(value, if (it) inherited else "nil")) }, Modifier.semantics { contentDescription = ownLabel }, enabled = enabled)
            val ownNow by rememberUpdatedState(own)
            // A new field per tick, else the greyed one keeps what was typed when that was never handed on.
            Box(Modifier.weight(1f)) { key(own) { OptionEditor(def, if (own) value else entriesLike(value, inherited), enabled && own, tr, onChange = {
                // Unticked while its value was being typed: the field that goes away would tick it again.
                if (ownNow) onChange(it)
            }) } }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            label(Modifier.weight(1f).padding(end = 12.dp))
            Box(Modifier.width(300.dp)) { editor() }
            trailing()
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            label(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(start = 16.dp)) { editor() }
                trailing()
            }
        }
    }
    if (showTooltip) {
        AlertDialog(
            onDismissRequest = { showTooltip = false },
            title = { Text(if (row != null) text else tr.tr(def.fullLabel.ifEmpty { def.label }).ifEmpty { def.key }) },
            text = {
                Column {
                    if (def.tooltip.isNotEmpty()) Text(tr.tr(def.tooltip), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.setting_key_fmt, def.key),
                        Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showTooltip = false }) { Text(stringResource(R.string.ok)) } },
            dismissButton = pinned?.let { p -> {
                TextButton(onClick = { onPin(); showTooltip = false }) { Text(stringResource(if (p) R.string.unpin_setting else R.string.pin_setting)) }
            } },
        )
    }
}

/**
 * Number of entries of a numeric / bool vector whose entries are all equal (profiles repeat a value
 * once per nozzle variant, e.g. "190,190,190,190,190"), else 0. Such a value is shown and edited once.
 */
private fun uniformEntries(def: OptionDef, value: String): Int {
    if (!def.isVector || def.type == "strings" || def.type == "points") return 0
    val entries = value.split(',')
    return if (entries.size > 1 && entries.all { it == entries[0] }) entries.size else 0
}

@Composable
private fun OptionEditor(def: OptionDef, value: String, enabled: Boolean, tr: Translator, entries: Int = 1, onChange: (String) -> Unit) {
    val repeat = uniformEntries(def, value)
    if (repeat > 0) {
        OptionEditor(def, value.substringBefore(','), enabled, tr, repeat) { v -> onChange(if (v.contains(',')) v else List(repeat) { v.trim() }.joinToString(",")) }
        return
    }
    // Vector options with several distinct entries (e.g. per-extruder values) are edited as raw text.
    val single = !def.isVector || !value.contains(',')
    when {
        def.readonly -> Text(unquoted(def, value) ?: value, style = MaterialTheme.typography.bodyMedium)
        def.pluginType.isNotEmpty() && def.type == "strings" -> PluginPicker(def, value, enabled, tr, onChange)
        def.baseType == "bool" && single -> Switch(checked = value == "1", onCheckedChange = { onChange(if (it) "1" else "0") }, enabled = enabled)
        def.enumValues.isNotEmpty() && single -> EnumEditor(def, value, enabled, tr, onChange)
        def.isCode || def.multiline -> CodeEditor(tr.tr(def.label), def.type, value, enabled, onChange)
        else -> TextEditor(def, value, enabled, tr, entries, onChange)
    }
}

@Composable
private fun EnumEditor(def: OptionDef, value: String, enabled: Boolean, tr: Translator, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val index = def.enumValues.indexOf(value)
    val label = if (index >= 0) tr.tr(def.enumLabels.getOrElse(index) { value }) else value
    Box {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            def.enumValues.forEachIndexed { i, v ->
                DropdownMenuItem(text = { Text(tr.tr(def.enumLabels.getOrElse(i) { v })) }, onClick = { open = false; onChange(v) })
            }
        }
    }
}

/**
 * Plugin-backed list option (desktop: plugin_picker, e.g. slicing_pipeline_plugin): ticks the loaded
 * capabilities of the option's type. The value holds bare capability names; the engine resolves them
 * into the "plugins" manifest.
 */
@Composable
private fun PluginPicker(def: OptionDef, value: String, enabled: Boolean, tr: Translator, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val plugins by Plugins.plugins.collectAsState()
    val selected = remember(value) { parseStrings(value).orEmpty().filter { it.isNotEmpty() } }
    val none = stringResource(R.string.none)
    OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(selected.joinToString(", ").ifEmpty { none }, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) {
        // Selected names stay listed when their plugin is not loaded, so they can be unticked.
        val available = plugins.flatMap { p -> p.capabilities.filter { it.type == def.pluginType }.map { it.name to p.name } }
        val rows = available + selected.filter { s -> available.none { it.first == s } }.map { it to "" }
        var picked by remember { mutableStateOf(selected) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(tr.tr(def.label)) },
            text = {
                Column {
                    if (rows.isEmpty()) Text(stringResource(R.string.no_plugin_capabilities), style = MaterialTheme.typography.bodyMedium)
                    rows.forEach { (name, plugin) ->
                        Row(Modifier.fillMaxWidth().clickable { picked = if (name in picked) picked - name else picked + name },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(name in picked, null)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                Text(plugin.ifEmpty { stringResource(R.string.plugin_not_loaded) }, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false; onChange(stringsValue(picked)) }) { Text(stringResource(R.string.apply)) } },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Text field that commits on "done" or when focus leaves, so each keystroke does not trigger work. [entries]: how many equal entries of a list it stands for. */
@Composable
private fun TextEditor(def: OptionDef, value: String, enabled: Boolean, tr: Translator, entries: Int, onChange: (String) -> Unit) {
    val plain = unquoted(def, value)
    var text by remember(value) { mutableStateOf(plain ?: value) }
    val numeric = def.baseType in setOf("int", "float", "percent", "float_or_percent")
    var focused by remember { mutableStateOf(false) }
    // The text last handed on, so that a refused question doesn't ask again when its row is dropped.
    var handed by remember { mutableStateOf<String?>(null) }
    val commit = {
        val edited = when {
            plain != null -> quoted(text.trim())
            text.isBlank() -> clearedValue(def, value).also { if (it == value) text = value }
            numeric -> (typedNumber(def, value, text, entries) ?: value).also { text = it }
            else -> text.trim()
        }
        handed = text
        if (edited != value) onChange(edited)
    }
    // A tap on another filament slot, a tab or Back takes the field away without a focus event: hand on what was typed for this one.
    val last by rememberUpdatedState(commit)
    val field = remember { Any() }
    DisposableEffect(Unit) {
        onDispose {
            OpenField.closed(field)
            if (focused && text != handed) last()
        }
    }
    KeyboardOnOk { tv, done ->
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            enabled = enabled,
            suffix = if (def.sidetext.isNotEmpty() && !def.sidetext.startsWith("%")) { { Text(tr.tr(def.sidetext), maxLines = 1) } } else null,
            isError = numeric && !isValidNumber(def, text.trim().replace(',', '.')),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric && !def.isVector) KeyboardType.Decimal else KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { commit(); done() }),
            modifier = Modifier.fillMaxWidth().then(tv).rowKeys().onFocusChanged {
                if (focused && !it.isFocused) { OpenField.closed(field); commit() }
                if (!focused && it.isFocused) OpenField.opened(field) { if (text != handed) last() }
                focused = it.isFocused
            },
        )
    }
}

/**
 * A list-of-strings option with a single entry is serialized by libslic3r with C-style quotes
 * ("Bambu Lab"); it is shown and edited as plain text and quoted again on commit. Null for anything
 * else (several entries stay raw text).
 */
private fun unquoted(def: OptionDef, value: String): String? {
    if (def.type != "strings" || value.length < 2 || !value.startsWith('"') || !value.endsWith('"') || value.contains("\";\"")) return null
    return value.substring(1, value.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
}

private fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

/**
 * What a cleared field of [def], which held [shown], stands for, as in the desktop's fields (src-orca src/slic3r/GUI/Field.cpp:948):
 * no text is a text, and one empty entry in a list of them; a list of points can be empty, except the bed. Anything else gets back what it
 * held: a list without an entry stops the slice ("Assigning from an empty vector").
 */
internal fun clearedValue(def: OptionDef, shown: String): String = when {
    shown.isEmpty() || def.type == "string" -> ""
    def.type == "strings" -> quoted("")
    def.type == "points" && def.key != "printable_area" -> ""
    else -> shown
}

private val TYPED_NUMBER = Regex("[+-]?(\\d+\\.?\\d*|\\.\\d+)")
private val DECIMAL_COMMA = Regex("[+-]?\\d*,\\d+%?")

/**
 * The value that [text] stands for in the field of number option [def], which opened with [shown] for [entries] equal entries.
 * As in the desktop's fields (src-orca src/slic3r/GUI/Field.cpp:452) a decimal comma is a point and a number past the
 * option's limits becomes the limit; libslic3r checks neither and would read "0,25" as 0. Text that is the same number is [shown],
 * so it is no edit. Null: not a number.
 */
internal fun typedNumber(def: OptionDef, shown: String, text: String, entries: Int = 1): String? {
    val t = text.trim()
    if (t == shown) return shown
    if (!def.isVector || ',' !in t || decimalComma(def, shown, t, entries)) return typedEntry(def, shown, t.replace(',', '.'))
    return t.split(',').map { typedEntry(def, "", it.trim()) ?: return null }.joinToString(",")
}

/**
 * Whether the comma in [t], typed for a list, is a decimal one. "200,150" for a value that two nozzles share can also mean
 * one value each: that reading wins, except for a fraction of zero ("0,98") or one with a leading zero ("1,05").
 */
private fun decimalComma(def: OptionDef, shown: String, t: String, entries: Int): Boolean =
    def.baseType != "int" && ',' !in shown && DECIMAL_COMMA.matches(t) &&
        (entries != 2 || t.substringBefore(',').trimStart('+', '-').all { it == '0' } || t.substringAfter(',').let { it.length > 1 && it[0] == '0' })

private fun typedEntry(def: OptionDef, shown: String, t: String): String? {
    if (t == "nil") return if (def.isVector) t else null
    val percent = def.baseType == "percent" || t.endsWith("%")
    if (percent && def.baseType != "percent" && def.baseType != "float_or_percent") return null
    val digits = t.removeSuffix("%").trimEnd()
    if (!TYPED_NUMBER.matches(digits)) return null
    val number = if (def.baseType == "int") digits.toLongOrNull()?.toDouble() ?: return null else digits.toDouble()
    if (shown.endsWith("%") == percent && shown.removeSuffix("%").toDoubleOrNull() == number) return shown
    val limit = def.min?.takeIf { number < it } ?: def.max?.takeIf { number > it }
    // The limits are single precision in libslic3r: 0.95 arrives as 0.949999988.
    val value = limit?.let { java.math.BigDecimal(it.toFloat().toString()).stripTrailingZeros().toPlainString() } ?: digits.removePrefix("+")
    return if (percent) "$value%" else value
}

private fun isValidNumber(def: OptionDef, text: String): Boolean {
    if (def.isVector) return true
    val number = text.removeSuffix("%").toDoubleOrNull() ?: return false
    if (text.endsWith("%") && def.baseType !in setOf("percent", "float_or_percent")) return false
    if (!text.endsWith("%")) {
        def.min?.let { if (number < it) return false }
        def.max?.let { if (number > it) return false }
    }
    return true
}

/** Multi-line values (G-code, notes, post-processing) open a full-size editor. */
@Composable
private fun CodeEditor(title: String, type: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val empty = stringResource(R.string.empty)
    OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(codeText(type, value).lineSequence().firstOrNull()?.ifEmpty { empty } ?: empty, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) {
        // Values are stored escaped ("\n" as two characters); edit them as real lines.
        var text by remember { mutableStateOf(codeText(type, value)) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                KeyboardOnOk { tv, _ ->
                    OutlinedTextField(text, { text = it }, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 600.dp).then(tv))
                }
            },
            confirmButton = { TextButton(onClick = { open = false; if (text != codeText(type, value)) onChange(codeValue(type, value, text)) }) { Text(stringResource(R.string.apply)) } },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Inverse of libslic3r's escape_string_cstyle for the characters G-code templates use. */
internal fun unescape(s: String): String {
    val v = if (s.length >= 2 && s.startsWith('"') && s.endsWith('"')) s.substring(1, s.length - 1) else s
    val out = StringBuilder()
    var i = 0
    while (i < v.length) {
        val c = v[i]
        if (c == '\\' && i + 1 < v.length) {
            when (v[i + 1]) {
                'n' -> out.append('\n'); 'r' -> out.append('\r'); 't' -> out.append('\t')
                '\\' -> out.append('\\'); '"' -> out.append('"')
                else -> out.append(c).append(v[i + 1])
            }
            i += 2
        } else {
            out.append(c); i++
        }
    }
    return out.toString()
}

/**
 * The process options the user pinned, edited in place under the process picker, plus the button that
 * opens the process editor with a pin toggle on every row. Risky values open the editor on that option
 * (its second confirm lives there) instead of being set here.
 */
@Composable
internal fun PinnedSettings(state: UiState, vm: AppViewModel) {
    val type = PresetType.PRINT
    val pins = state.device.pinnedSettings
    if (pins.isNotEmpty()) {
        var defs by remember { mutableStateOf<Map<String, OptionDef>>(emptyMap()) }
        LaunchedEffect(state.device.setup != null) { runCatching { vm.presets.optionDefs(type) }.onSuccess { l -> defs = l.associateBy { it.key } } }
        val pages = remember(defs) { if (defs.isEmpty()) emptyList() else buildPages(vm.presets.settingsLayout(type), defs) }
        val rows = remember(pages) { pages.rowLabels() }
        val groupOf = remember(pages) { pages.flatMap { p -> p.groups.flatMap { g -> g.options.map { it to g.title } } }.toMap() }
        var resetTick by remember { mutableIntStateOf(0) }
        val hidden = state.device.optionStates.hidden
        pins.forEach { key ->
            val def = defs[key] ?: return@forEach
            val value = state.device.value(type, key)
            if (value == null || key in hidden) return@forEach
            androidx.compose.runtime.key(key, resetTick) {
                // Out of its group the short label is too bare ("Default" of Line width): use the full one.
                val own = def.fullLabel.ifEmpty { def.label }
                val label = if (rows[key] == null && own.equals("Default", true)) groupOf[key]?.let { "$it · $own" } ?: own else own
                OptionRow(def.copy(label = label), rows[key], value, state.device.isModified(type, key), key !in state.device.optionStates.disabled, false, vm.translator,
                    { v ->
                        if (dangerRule(type, key, v)?.takeIf { it.name !in state.device.dangerAllowed } == null &&
                            clumpingQuestion(type, key, v) { state.device.value(type, it) } == null) vm.presets.setOption(type, key, v)
                        else { resetTick++; vm.presets.openEditor(EditorTarget.Preset(type, focus = key)) }
                    },
                    { vm.presets.resetOption(type, key) }, pinned = true) { vm.presets.togglePinned(key) }
            }
        }
    }
    TextButton(onClick = { vm.presets.openEditor(EditorTarget.Preset(type, pinMode = true)) }) {
        Icon(Icons.Outlined.PushPin, null, Modifier.size(18.dp))
        Text(stringResource(R.string.pin_settings), Modifier.padding(start = 6.dp))
    }
}

/** Two presets side by side, differing options only (desktop: "Compare presets"). */
@Composable
private fun CompareView(vm: AppViewModel, target: EditorTarget.Compare) {
    val tr = vm.translator
    var defs by remember { mutableStateOf<Map<String, OptionDef>>(emptyMap()) }
    var left by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var right by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val rows = remember(target.type) { vm.presets.settingsLayout(target.type).rowLabels() }
    LaunchedEffect(target) {
        runCatching {
            defs = vm.presets.optionDefs(target.type).associateBy { it.key }
            left = vm.presets.presetValuesOf(target.type, target.left)
            right = vm.presets.presetValuesOf(target.type, target.right)
        }.onFailure { vm.showError(it.message ?: it.toString()) }
    }
    val diff = remember(left, right) {
        (left.keys + right.keys).filter { left[it] != right[it] && defs[it]?.readonly != true }.sortedBy { defs[it]?.category + it }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Tip(stringResource(R.string.back)) { IconButton(onClick = vm.presets::closeEditor) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }
            Text(stringResource(R.string.compare_presets) + " · " + stringResource(R.string.n_differences, diff.size), style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Text(target.left, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(target.right, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            items(diff, key = { it }) { key ->
                val d = defs[key]
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(withRow(rows[key], tr.tr(d?.let { it.label.ifEmpty { it.fullLabel } }.orEmpty()), key, tr::tr), style = MaterialTheme.typography.bodyMedium)
                    Row {
                        Text(unescape(left[key] ?: "—").take(200), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(unescape(right[key] ?: "—").take(200), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
