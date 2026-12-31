package app.orcaandroid.ui.scad

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlignHorizontalCenter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.ui.components.KeyboardOnOk
import app.orcaandroid.ui.components.ScrubCell
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.Dim
import app.orcaandroid.scad.FitPresets
import app.orcaandroid.scad.P2
import app.orcaandroid.scad.Part
import app.orcaandroid.scad.Repeat
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import app.orcaandroid.scad.Sketch
import app.orcaandroid.scad.SketchPart
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.Feature
import app.orcaandroid.ui.ScadEditorState
import app.orcaandroid.ui.components.scrollingFocus
import app.orcaandroid.ui.components.rowKeys
import app.orcaandroid.ui.shows
import app.orcaandroid.ui.ShapeController
import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.ui.components.NumberField
import app.orcaandroid.ui.components.PickerField
import app.orcaandroid.ui.components.PickerItem
import app.orcaandroid.ui.prepare.ColorDot
import app.orcaandroid.ui.prepare.Tip
import app.orcaandroid.ui.prepare.toggleRow

/** Shapes the palette offers, in Tinkercad's order. */
private val PALETTE = listOf(
    Shape.Kind.BOX, Shape.Kind.CYLINDER, Shape.Kind.SPHERE, Shape.Kind.CONE, Shape.Kind.PYRAMID, Shape.Kind.WEDGE,
    Shape.Kind.ROUNDED_BOX, Shape.Kind.TUBE, Shape.Kind.TORUS, Shape.Kind.DOME, Shape.Kind.PRISM, Shape.Kind.TEXT,
    Shape.Kind.SKETCH,
)

/**
 * The shape builder (no code): palette, tools, the list of shapes and the selected shape's
 * settings. Keys while nothing is typed in a field: Delete, Ctrl+D / G / Shift+G / Z / Y / A,
 * arrows (1 mm, Shift 10 mm), Page Up / Down (height), H hole, S solid, Esc deselect.
 * The arrows move the selected shapes while the tab itself has focus. OK / Enter goes on to its buttons and fields,
 * where the arrows move the focus; Back returns to the shapes. With nothing selected the arrows go there directly.
 */
@Composable
fun ShapesTab(s: ScadEditorState, vm: AppViewModel) {
    val d = s.shapes ?: return
    val sh = vm.shapes
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // The tab itself has focus, or something in it.
    var onShapes by remember { mutableStateOf(false) }
    var inPanel by remember { mutableStateOf(false) }
    val nudging = onShapes && s.selected.isNotEmpty()
    val okDown = remember { booleanArrayOf(false) }
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    BackHandler(enabled = keys && inPanel && s.selected.isNotEmpty()) { runCatching { focus.requestFocus() } }
    val scroll = rememberScrollState()
    val stl = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(sh::importMesh) }
    // The open drawing lives in the controller (the Sketch chip and the focus room's Sketch tool open it there), so a
    // rebuilt panel shows it again.
    sh.sketching(s.loadId)?.let { (id, part) ->
        val shape = d.find(id)
        val keep = { s: Sketch, dims: List<Dim>, draft: List<P2> -> sh.drawingChanged(id, part, s, dims, draft) }
        if (shape == null) LaunchedEffect(id) { sh.openSketch(null) }
        // Only the base's holes are cut through a loft: the top outline has no Hole switch.
        else if (part == SketchPart.TOP) SketchEditor(shape.top ?: shape.sketch ?: Sketch.START, false, d.dims, shape.name, holes = false, resumed = sh.resumed, onChange = keep,
            onDone = { s, dims -> sh.setTop(id, s, dims); sh.openSketch(null) }, onCancel = { sh.openSketch(null) })
        else if (part == SketchPart.PATH) SketchEditor(shape.path ?: Sketch(), false, d.dims, shape.name, path = true, resumed = sh.resumed, onChange = keep,
            onDone = { s, dims -> sh.setPath(id, s, dims); sh.openSketch(null) }, onCancel = { sh.openSketch(null) })
        else {
            // Leaving without Done or Cancel (the panel rebuilt or hidden) must not keep the build held.
            DisposableEffect(id) { sh.sketchShown(id, true); onDispose { sh.sketchShown(id, false) } }
            SketchEditor(shape.sketch ?: Sketch.START, shape.x(Shape.REVOLVE, 0.0) != 0.0, d.dims, shape.name,
                title = if (shape.path != null && shape.x(Shape.REVOLVE, 0.0) == 0.0) stringResource(R.string.sketch_title_profile) else null, resumed = sh.resumed, onChange = keep,
                onDone = { s, dims -> sh.setSketch(id, s, dims); sh.openSketch(null) }, onCancel = { sh.cancelNewSketch(id); sh.openSketch(null) })
        }
    }
    Column(
        Modifier.fillMaxSize().focusRequester(focus).onFocusChanged {
            onShapes = it.isFocused
            inPanel = it.hasFocus && !it.isFocused
        }.focusable().onPreviewKeyEvent { e ->
            // Before scrollingFocus, which takes up and down.
            if (!nudging) return@onPreviewKeyEvent false
            val down = e.type == KeyEventType.KeyDown
            val step = if (e.isShiftPressed) 10.0 else 1.0
            when (e.key) {
                Key.DirectionLeft -> { if (down) sh.move(D3(-step, 0.0, 0.0)); true }
                Key.DirectionRight -> { if (down) sh.move(D3(step, 0.0, 0.0)); true }
                Key.DirectionUp -> { if (down) sh.move(D3(0.0, step, 0.0)); true }
                Key.DirectionDown -> { if (down) sh.move(D3(0.0, -step, 0.0)); true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    // On release: a button that gets the focus on the press would be clicked by the release.
                    if (!down && okDown[0]) focusManager.moveFocus(FocusDirection.Enter)
                    okDown[0] = down
                    true
                }
                else -> false
            }
        }.onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val step = if (e.isShiftPressed) 10.0 else 1.0
            when {
                e.key == Key.Delete || e.key == Key.Backspace -> { sh.delete(); true }
                e.isCtrlPressed && e.key == Key.D -> { sh.duplicate(); true }
                e.isCtrlPressed && e.key == Key.G && e.isShiftPressed -> { sh.ungroup(); true }
                e.isCtrlPressed && e.key == Key.G -> { sh.group(); true }
                e.isCtrlPressed && (e.key == Key.Y || (e.key == Key.Z && e.isShiftPressed)) -> { sh.redo(); true }
                e.isCtrlPressed && e.key == Key.Z -> { sh.undo(); true }
                e.isCtrlPressed && e.key == Key.A -> { sh.selectAll(); true }
                e.key == Key.PageUp -> { sh.move(D3(0.0, 0.0, step)); true }
                e.key == Key.PageDown -> { sh.move(D3(0.0, 0.0, -step)); true }
                e.key == Key.H && !e.isCtrlPressed -> { sh.setHole(true); true }
                e.key == Key.S && !e.isCtrlPressed -> { sh.setHole(false); true }
                e.key == Key.Escape && s.selected.isNotEmpty() -> { sh.select(emptyList()); true }
                else -> false
            }
        }.scrollingFocus(scroll).verticalScroll(scroll).padding(bottom = 16.dp),
    ) {
        val ui = vm.state.collectAsState().value
        val tv = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        if (tv && nudging) Text(stringResource(R.string.shape_remote_hint), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val room = ui.workspace.focus
        room?.takeIf { it.wrapNote }?.let {
            Text(stringResource(R.string.room_wrap_note), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Push / pull is on (the room's tool or the Shape panel's chip): its card replaces the Add palette, so the switch
        // shows at once (r562: with the palette up, nothing visible happened). Below its feature level it never shows.
        val faceMode = sh.faceMode && ui.shows(Feature.PUSH_PULL)
        if (faceMode) PushPullCard {
            if (room != null) vm.setRoomTool(app.orcaandroid.ui.RoomTool.SHAPES) else sh.setPushPull(false)
        }
        if (!faceMode) Text(stringResource(R.string.shape_add), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp))
        if (!faceMode) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PALETTE.forEach { k ->
                AssistChip(onClick = { if (k == Shape.Kind.SKETCH) sh.addSketch() else sh.add(k); runCatching { focus.requestFocus() } }, label = { Text(stringResource(ShapeController.kindName(k))) },
                    leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) })
            }
            if (ui.shows(Feature.BUILDER_IMPORT_STL)) AssistChip(onClick = { stl.launch(arrayOf("model/stl", "application/sla", "application/vnd.ms-pki.stl", "application/octet-stream", "*/*")) },
                label = { Text(stringResource(R.string.shape_import)) }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) })
            Box {
                var parts by remember { mutableStateOf(false) }
                AssistChip(onClick = { parts = true }, label = { Text(stringResource(R.string.shape_parts)) },
                    leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) })
                var saved by remember { mutableStateOf(emptyList<String>()) }
                LaunchedEffect(parts) { if (parts) saved = sh.savedParts() }
                var deleting by remember { mutableStateOf<String?>(null) }
                deleting?.let { n ->
                    app.orcaandroid.ui.components.ConfirmDialog(stringResource(R.string.part_delete, n), stringResource(R.string.delete_preset_text, n),
                        stringResource(R.string.delete), { sh.deleteSaved(n) }) { deleting = null }
                }
                DropdownMenu(parts, { parts = false }) {
                    Part.entries.forEach { p ->
                        DropdownMenuItem(text = { Text(stringResource(ShapeController.partName(p))) },
                            onClick = { parts = false; sh.addPart(p); runCatching { focus.requestFocus() } })
                    }
                    saved.forEach { n ->
                        DropdownMenuItem(text = { Text(n) },
                            onClick = { parts = false; sh.addSaved(n); runCatching { focus.requestFocus() } },
                            trailingIcon = {
                                IconButton({ parts = false; deleting = n }, Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Delete, stringResource(R.string.part_delete, n), Modifier.size(18.dp))
                                }
                            })
                    }
                    if (sh.canSavePart) {
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text(stringResource(R.string.part_save)) },
                            onClick = { parts = false; sh.saveAsPart(); runCatching { focus.requestFocus() } })
                    }
                }
            }
        }
        Toolbar(s, vm)
        HorizontalDivider()
        if (d.shapes.isEmpty()) {
            Text(stringResource(R.string.shape_empty), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }
        val filaments = vm.state.collectAsState().value.device.filaments
        d.shapes.forEach { ShapeRow(it, 0, s, vm, filaments) { runCatching { focus.requestFocus() } } }
        val one = s.selected.singleOrNull()?.let { d.find(it) }
        if (one != null) {
            HorizontalDivider(Modifier.padding(top = 8.dp))
            Properties(one, d, vm, filaments) { part -> sh.openSketch(one.id, part) }
        } else if (s.selected.size > 1) {
            Text(stringResource(R.string.shape_multi, s.selected.size), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
        Dims(d, vm)
    }
}

@Composable
private fun Toolbar(s: ScadEditorState, vm: AppViewModel) {
    val sh = vm.shapes
    val d = s.shapes ?: return
    val any = s.selected.isNotEmpty()
    val tops = s.selected.count { id -> d.shapes.any { it.id == id } }
    var mirror by remember { mutableStateOf(false) }
    var align by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Tip(stringResource(R.string.shape_undo)) {
            IconButton(onClick = sh::undo, enabled = sh.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.shape_undo)) }
        }
        Tip(stringResource(R.string.shape_redo)) {
            IconButton(onClick = sh::redo, enabled = sh.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.shape_redo)) }
        }
        Tip(stringResource(R.string.shape_duplicate)) {
            IconButton(onClick = sh::duplicate, enabled = tops > 0) { Icon(Icons.Default.ContentCopy, stringResource(R.string.shape_duplicate)) }
        }
        Tip(stringResource(R.string.shape_delete)) {
            IconButton(onClick = sh::delete, enabled = any) { Icon(Icons.Default.Delete, stringResource(R.string.shape_delete)) }
        }
        Tip(stringResource(R.string.shape_group_action)) {
            IconButton(onClick = sh::group, enabled = tops > 1) { Icon(Icons.Default.Workspaces, stringResource(R.string.shape_group_action)) }
        }
        Tip(stringResource(R.string.shape_ungroup)) {
            IconButton(onClick = sh::ungroup, enabled = s.selected.any { id -> d.shapes.any { it.id == id && it.isGroup } }) {
                Icon(Icons.Default.CallSplit, stringResource(R.string.shape_ungroup))
            }
        }
        Tip(stringResource(R.string.shape_merge)) {
            IconButton(onClick = { sh.merge() }, enabled = tops > 1 || (tops == 1 && s.selected.any { id -> d.shapes.any { it.id == id && it.isGroup } })) {
                Icon(Icons.Default.Merge, stringResource(R.string.shape_merge))
            }
        }
        Tip(stringResource(R.string.snap_toggle)) {
            val on = vm.state.collectAsState().value.design.snapBuild
            IconToggleButton(on, { vm.toggleSnap() }) { Icon(app.orcaandroid.ui.prepare.SnapIcon, stringResource(R.string.snap_toggle)) }
        }
        Tip(stringResource(R.string.build_others)) {
            val others = vm.state.collectAsState().value.design.buildOthers
            IconButton(onClick = vm::cycleBuildOthers) {
                Icon(when (others) { 0 -> Icons.Default.Opacity; 1 -> Icons.Default.Visibility; else -> Icons.Default.VisibilityOff },
                    stringResource(R.string.build_others))
            }
        }
        Tip(stringResource(R.string.build_printer)) {
            val on = vm.state.collectAsState().value.design.buildPrinter
            IconToggleButton(on, { vm.toggleBuildPrinter() }) { Icon(Icons.Default.ViewInAr, stringResource(R.string.build_printer)) }
        }
        Tip(stringResource(R.string.move_lock)) {
            val lock = vm.state.collectAsState().value.workspace.moveLock
            IconButton(onClick = vm::cycleMoveLock) { app.orcaandroid.ui.prepare.MoveLockFace(lock) }
        }
        Tip(stringResource(R.string.shape_mirror)) {
            IconButton(onClick = { mirror = true }, enabled = any) {
                Icon(Icons.Default.Flip, stringResource(R.string.shape_mirror))
                DropdownMenu(mirror, { mirror = false }) {
                    listOf("X", "Y", "Z").forEachIndexed { i, a ->
                        val on = s.selected.isNotEmpty() && s.selected.all { id -> d.find(id)?.let { it.mirror[i] != 0.0 } == true }
                    DropdownMenuItem(text = { Text(stringResource(R.string.shape_mirror_axis, a)) }, onClick = { mirror = false; sh.mirror(i) },
                        trailingIcon = if (on) ({ Icon(Icons.Default.Check, null) }) else null)
                    }
                }
            }
        }
        Tip(stringResource(R.string.shape_align)) {
            IconButton(onClick = { align = true }, enabled = tops > 1) {
                Icon(Icons.Default.AlignHorizontalCenter, stringResource(R.string.shape_align))
                DropdownMenu(align, { align = false }) {
                    val names = listOf(R.string.shape_align_min, R.string.shape_align_center, R.string.shape_align_max)
                    listOf("X", "Y", "Z").forEachIndexed { axis, a ->
                        listOf(-1, 0, 1).forEach { mode ->
                            DropdownMenuItem(text = { Text("$a: " + stringResource(names[mode + 1])) }, onClick = { align = false; sh.align(axis, mode) })
                        }
                    }
                }
            }
        }
        Tip(stringResource(R.string.shape_drop)) {
            IconButton(onClick = sh::drop, enabled = tops > 0) { Icon(Icons.Default.VerticalAlignBottom, stringResource(R.string.shape_drop)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShapeRow(shape: Shape, depth: Int, s: ScadEditorState, vm: AppViewModel, filaments: List<FilamentSlot>, onClicked: () -> Unit) {
    val selected = shape.id in s.selected
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) scheme.secondaryContainer else scheme.surface)
            .combinedClickable(onLongClick = { vm.shapes.tap(shape.id, add = true); onClicked() }) {
                vm.shapes.tap(shape.id, add = false); onClicked()
            }
            .padding(start = (16 + depth * 20).dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A solid with its own filament shows that filament's colour.
        val own = filaments.getOrNull(shape.filament - 1)?.takeIf { !shape.hole && depth == 0 }
        if (own != null) ColorDot(own.color, 12)
        else Icon(if (shape.hole) Icons.Outlined.Circle else Icons.Default.Circle, null, Modifier.size(12.dp),
            tint = if (shape.hole) scheme.onSurfaceVariant else scheme.primary)
        Text(shape.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 12.dp))
        val tags = listOfNotNull(
            stringResource(R.string.shape_hole).takeIf { shape.hole },
            shape.repeat?.takeIf { it.count > 1 }?.let { "×${it.count}" },
        )
        if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        val failedIds by vm.scad.shapeFailures.collectAsState()
        if (shape.id in failedIds) {
            val why = stringResource(R.string.shape_render_failed)
            Tip(why) {
                Icon(Icons.Default.ErrorOutline, why, Modifier.padding(start = 8.dp).size(18.dp), tint = scheme.error)
            }
        }
    }
    if (shape.isGroup) shape.children.forEach { ShapeRow(it, depth + 1, s, vm, filaments, onClicked) }
}

// --- Properties of the selected shape ------------------------------------------------------------

@Composable
private fun Properties(shape: Shape, d: ShapeDesign, vm: AppViewModel, filaments: List<FilamentSlot>, onEditSketch: (SketchPart) -> Unit) {
    val sh = vm.shapes
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Keyed on the model's name too, so an undo shows in the field; a run of keystrokes is one undo step.
        var name by remember(shape.id, shape.name) { mutableStateOf(shape.name) }
        KeyboardOnOk { tv, _ ->
            OutlinedTextField(name, { name = it; if (it.isNotBlank()) sh.type(shape.id, "name") { s -> s.copy(name = it) } },
                label = { Text(stringResource(R.string.shape_name)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().then(tv).rowKeys().onFocusChanged { if (!it.isFocused) sh.endTyping() })
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(!shape.hole, { sh.update(shape.id) { it.copy(hole = false) } }, SegmentedButtonDefaults.itemShape(0, 2)) {
                Text(stringResource(R.string.shape_solid))
            }
            SegmentedButton(shape.hole, { sh.update(shape.id) { it.copy(hole = true) } }, SegmentedButtonDefaults.itemShape(1, 2)) {
                Text(stringResource(R.string.shape_hole))
            }
        }
        if (shape.hole && shape.kind == Shape.Kind.CYLINDER) HoleFit(shape, vm)
        // Each top-level solid is its own part, so it can print in its own filament (a group as one).
        if (!shape.hole && filaments.size > 1 && d.shapes.any { it.id == shape.id }) {
            PickerField(stringResource(R.string.filament), shape.filament.takeIf { it in 1..filaments.size }?.toString() ?: "0",
                listOf(PickerItem("0", stringResource(R.string.shape_filament_object))) +
                    filaments.mapIndexed { i, f -> PickerItem((i + 1).toString(), "${i + 1}: ${f.preset}", color = f.color.orEmpty()) },
                { v -> sh.update(shape.id) { it.copy(filament = v.toInt()) } })
        }
        if (shape.kind == Shape.Kind.TEXT) {
            var text by remember(shape.id, shape.text) { mutableStateOf(shape.text) }
            KeyboardOnOk { tv, _ ->
                OutlinedTextField(text, { text = it; sh.type(shape.id, "text") { s -> s.copy(text = it) } },
                    label = { Text(stringResource(R.string.shape_text_value)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().then(tv).rowKeys().onFocusChanged { if (!it.isFocused) sh.endTyping() })
            }
        }
        if (shape.kind == Shape.Kind.SKETCH) SketchSettings(shape, d, vm, onEditSketch)
        if (!shape.isGroup) {
            FieldRow(stringResource(R.string.shape_size), shape, d, vm, "size", listOf("W", "D", "H"), shape.size, listOf("width", "depth", "height"))
        } else {
            val b = d.bounds(shape.copy(pos = D3(), rot = D3(), repeat = null)).size
            Text(stringResource(R.string.scad_size, ShapeDesign.n(b.x), ShapeDesign.n(b.y), ShapeDesign.n(b.z)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.shape_hull), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(shape.x(Shape.HULL, 0.0) != 0.0, { on -> vm.shapes.update(shape.id) { it.copy(extra = it.extra + (Shape.HULL to if (on) 1.0 else 0.0)) } })
            }
            Text(stringResource(R.string.shape_hull_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ExtraField(stringResource(R.string.shape_blend), shape, d, vm, Shape.BLEND, 0.0)
            Text(stringResource(R.string.shape_blend_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ExtraField(stringResource(R.string.shape_scale), shape, d, vm, Shape.SCALE, 100.0)
        }
        FieldRow(stringResource(R.string.shape_position), shape, d, vm, "pos", listOf("X", "Y", "Z"), shape.pos, listOf("x", "y", "z"))
        FieldRow(stringResource(R.string.shape_rotation), shape, d, vm, "rot", listOf("X°", "Y°", "Z°"), shape.rot, listOf("turn_x", "turn_y", "turn_z"))
        when (shape.kind) {
            Shape.Kind.ROUNDED_BOX -> ExtraField(stringResource(R.string.shape_radius), shape, d, vm, Shape.RADIUS, ShapeController.extraDefault(shape, Shape.RADIUS))
            Shape.Kind.TUBE -> ExtraField(stringResource(R.string.shape_wall), shape, d, vm, Shape.WALL, 2.0)
            Shape.Kind.TORUS -> ExtraField(stringResource(R.string.shape_ring_thickness), shape, d, vm, Shape.TUBE, ShapeController.extraDefault(shape, Shape.TUBE))
            Shape.Kind.CONE -> ExtraField(stringResource(R.string.shape_top), shape, d, vm, Shape.TOP, 0.0, slider = false)
            Shape.Kind.PRISM, Shape.Kind.CYLINDER -> ExtraField(stringResource(R.string.shape_sides), shape, d, vm, Shape.SIDES,
                if (shape.kind == Shape.Kind.PRISM) 6.0 else 0.0, slider = false, decimals = 0)
            else -> {}
        }
        if (shape.kind == Shape.Kind.MESH) Text(stringResource(R.string.shape_mesh_file, shape.file.substringAfterLast('/')),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (shape.kind == Shape.Kind.MESH) FaceEditor(shape, vm)
        val revolve = shape.x(Shape.REVOLVE, 0.0) != 0.0
        if (shape.kind in Shape.EDGED) EdgeEditor(shape, d, vm)
        if (shape.kind in Shape.SHELLED && !revolve) ShellEditor(shape, d, vm)
        RepeatEditor(shape, vm)
    }
}

/** "Hole for...": chips that set a Hole cylinder's diameter (and depth) for a screw, nut, magnet or heat-set insert. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoleFit(shape: Shape, vm: AppViewModel) {
    var kind by remember(shape.id) { mutableStateOf<FitPresets.Kind?>(null) }
    var size by remember(shape.id) { mutableStateOf("M3") }
    var fit by remember(shape.id) { mutableStateOf(FitPresets.Fit.NORMAL) }
    fun go(k: FitPresets.Kind, sz: String, f: FitPresets.Fit) {
        kind = k; size = sz; fit = f
        vm.shapes.applyFit(shape.id, k, sz, f)
    }
    val gap = Arrangement.spacedBy(6.dp)
    Text(stringResource(R.string.shape_fit_title), style = MaterialTheme.typography.labelLarge)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        FitPresets.Kind.entries.forEach { k ->
            val name = when (k) {
                FitPresets.Kind.THROUGH -> R.string.shape_fit_through
                FitPresets.Kind.TAPPING -> R.string.shape_fit_tapping
                FitPresets.Kind.NUT -> R.string.shape_fit_nut
                FitPresets.Kind.COUNTERSUNK -> R.string.shape_fit_countersunk
                FitPresets.Kind.HEAT_SET -> R.string.shape_fit_heat_set
                FitPresets.Kind.MAGNET -> R.string.shape_fit_magnet
            }
            androidx.compose.material3.FilterChip(kind == k, {
                go(k, size.takeIf { it in FitPresets.sizes(k) } ?: FitPresets.sizes(k).let { if ("M3" in it) "M3" else it.first() }, fit)
            }, { Text(stringResource(name)) })
        }
    }
    val k = kind ?: return
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        FitPresets.sizes(k).forEach { sz ->
            androidx.compose.material3.FilterChip(size == sz, { go(k, sz, fit) }, { Text(sz) })
        }
    }
    if (k.usesFit) {
        Text(stringResource(R.string.shape_fit_fit), style = MaterialTheme.typography.labelLarge)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            FitPresets.Fit.entries.forEach { f ->
                val name = when (f) {
                    FitPresets.Fit.TIGHT -> R.string.shape_fit_tight
                    FitPresets.Fit.NORMAL -> R.string.shape_fit_normal
                    FitPresets.Fit.LOOSE -> R.string.shape_fit_loose
                }
                androidx.compose.material3.FilterChip(fit == f, { go(k, size, f) }, { Text(stringResource(name)) })
            }
        }
    }
    val hint = when {
        k == FitPresets.Kind.HEAT_SET -> R.string.shape_fit_heat_hint
        k == FitPresets.Kind.COUNTERSUNK && !vm.shapes.canCountersink(shape) -> R.string.shape_fit_cone_hint
        else -> null
    }
    if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Push / pull is on: what to do (tap a flat face, drag its arrow) and the way back to adding shapes ([onDone]). */
@Composable
private fun PushPullCard(onDone: () -> Unit) {
    androidx.compose.material3.Surface(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.shape_push_pull), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(stringResource(R.string.shape_push_pull_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            androidx.compose.material3.TextButton(onClick = onDone) { Text(stringResource(R.string.room_tool_shapes)) }
        }
    }
}

/**
 * Push / pull on a MESH shape: the mode switch (a tap in the main view picks a flat face) and the face edits made so far.
 * The switch follows the feature level; face edits already made are project data and always show.
 */
@Composable
private fun FaceEditor(shape: Shape, vm: AppViewModel) {
    val sh = vm.shapes
    val pushPull = vm.state.collectAsState().value.shows(Feature.PUSH_PULL)
    if (pushPull) androidx.compose.material3.FilterChip(sh.faceMode, { sh.setPushPull(!sh.faceMode) }, { Text(stringResource(R.string.shape_push_pull)) })
    if (pushPull && sh.faceMode) Text(stringResource(R.string.shape_push_pull_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (shape.faces.isEmpty()) return
    Text(stringResource(R.string.shape_face_edits), style = MaterialTheme.typography.labelLarge)
    shape.faces.forEachIndexed { i, op ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            NumberField(op.d.toFloat(), { if (it != 0f) sh.pushFace(shape.id, i, op, it.toDouble()) }, Modifier.weight(1f),
                label = stringResource(R.string.shape_face_edit, i + 1), decimals = 1)
            IconButton(onClick = { sh.removeFace(shape.id, i) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
        }
    }
}

/** Rounded or chamfered edges (a sketch: its outline's corners). */
@Composable
private fun EdgeEditor(shape: Shape, d: ShapeDesign, vm: AppViewModel) {
    val chamfer = shape.x(Shape.CHAMFER, 0.0) != 0.0
    Text(stringResource(if (shape.kind == Shape.Kind.SKETCH) R.string.shape_corners else R.string.shape_edges), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(!chamfer, { vm.shapes.update(shape.id) { it.copy(extra = it.extra + (Shape.CHAMFER to 0.0)) } }, SegmentedButtonDefaults.itemShape(0, 2)) {
            Text(stringResource(R.string.shape_edge_round))
        }
        SegmentedButton(chamfer, { vm.shapes.update(shape.id) { it.copy(extra = it.extra + (Shape.CHAMFER to 1.0)) } }, SegmentedButtonDefaults.itemShape(1, 2)) {
            Text(stringResource(R.string.shape_edge_chamfer))
        }
    }
    ExtraField(stringResource(R.string.shape_edge_size), shape, d, vm, Shape.EDGE, 0.0)
}

/** Hollow: a wall thickness, top open or closed. */
@Composable
private fun ShellEditor(shape: Shape, d: ShapeDesign, vm: AppViewModel) {
    Text(stringResource(R.string.shape_hollow), style = MaterialTheme.typography.labelLarge)
    ExtraField(stringResource(R.string.shape_shell_wall), shape, d, vm, Shape.SHELL, 0.0)
    val open = shape.x(Shape.OPEN, 0.0) != 0.0
    Row(Modifier.toggleRow(open, Role.Switch) { on -> vm.shapes.update(shape.id) { it.copy(extra = it.extra + (Shape.OPEN to if (on) 1.0 else 0.0)) } },
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shape_open_top), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(open, null)
    }
}

/** A sketch shape: open the drawing, extrude or revolve it. */
@Composable
private fun SketchSettings(shape: Shape, d: ShapeDesign, vm: AppViewModel, onEditSketch: (SketchPart) -> Unit) {
    val revolve = shape.x(Shape.REVOLVE, 0.0) != 0.0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { onEditSketch(SketchPart.SKETCH) }) {
            Icon(Icons.Default.Draw, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.sketch_edit))
        }
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            SegmentedButton(!revolve, { vm.shapes.setRevolve(shape.id, false) }, SegmentedButtonDefaults.itemShape(0, 2)) {
                Text(stringResource(R.string.sketch_extrude))
            }
            SegmentedButton(revolve, { vm.shapes.setRevolve(shape.id, true) }, SegmentedButtonDefaults.itemShape(1, 2)) {
                Text(stringResource(R.string.sketch_revolve))
            }
        }
    }
    if (revolve) {
        ExtraField(stringResource(R.string.sketch_angle), shape, d, vm, Shape.ANGLE, 360.0)
        ExtraField(stringResource(R.string.sketch_pitch), shape, d, vm, Shape.PITCH, 0.0)
    } else {
        if (shape.path == null) {
            ExtraField(stringResource(R.string.sketch_top_scale), shape, d, vm, Shape.TOP, 1.0, slider = false)
            ExtraField(stringResource(R.string.sketch_twist), shape, d, vm, Shape.TWIST, 0.0)
            // A second outline the sides loft up to (square to circle and the like).
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onEditSketch(SketchPart.TOP) }) {
                    Text(stringResource(if (shape.top == null) R.string.sketch_top_add else R.string.sketch_top_edit))
                }
                if (shape.top != null) TextButton(onClick = { vm.shapes.setTop(shape.id, null) }) { Text(stringResource(R.string.sketch_top_remove)) }
            }
        }
        // Or a path (seen from above) the drawing follows as a profile: a rail, rim, handle or pipe.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onEditSketch(SketchPart.PATH) }) {
                Text(stringResource(if (shape.path == null) R.string.sketch_path_add else R.string.sketch_path_edit))
            }
            if (shape.path != null) TextButton(onClick = { vm.shapes.setPath(shape.id, null) }) { Text(stringResource(R.string.sketch_path_remove)) }
        }
    }
}

/** Three numbers (size / position / rotation); the menu turns one into a slider or links it to one. */
@Composable
private fun FieldRow(title: String, shape: Shape, d: ShapeDesign, vm: AppViewModel, prefix: String, labels: List<String>, raw: D3,
                     names: List<String>) {
    var menu by remember { mutableStateOf(false) }
    val size = prefix == "size"
    val lock = size && vm.shapes.sizeLock
    // The cell being dragged; with the lock on, the other two grey out as its followers.
    var dragged by remember { mutableIntStateOf(-1) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            // One lock for the row (a badge in each narrow cell crowded the numbers).
            if (size) Tip(stringResource(R.string.shape_size_lock)) {
                IconToggleButton(lock, { vm.shapes.sizeLock = it }, Modifier.size(48.dp)) {
                    Icon(if (lock) Icons.Default.Lock else Icons.Default.LockOpen, stringResource(R.string.shape_size_lock), Modifier.size(18.dp),
                        tint = if (lock) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { i, label ->
                val field = "$prefix.${"xyz"[i]}"
                val bound = shape.bind[field]?.takeIf { d.dim(it) != null }
                val set = { v: Double -> if (size) vm.shapes.setSize(shape.id, i, v) else vm.shapes.setField(shape.id, field, v) }
                val value = d.value(shape, field, raw[i])
                ScrubCell(value, set, { on -> dragged = if (on) i else -1; vm.shapes.live(on) },
                    Modifier.weight(1f).alpha(if (lock && dragged >= 0 && dragged != i) 0.45f else 1f), min = if (size) 0.1 else -1e6) { fine ->
                    NumberField(value.toFloat(), { set(it.toDouble()) }, Modifier.fillMaxWidth(),
                        label = (if (bound != null) "$label = $bound" else label) + if (fine == true) " ·0.1" else "", decimals = 2)
                }
            }
            Column {
                Tip(stringResource(R.string.shape_slider_menu)) { IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.shape_slider_menu))
                } }
                SliderMenu(menu, { menu = false }, shape, d, vm, labels.mapIndexed { i, l -> Triple("$prefix.${"xyz"[i]}", "$title $l", names[i]) })
            }
        }
    }
}

@Composable
private fun ExtraField(title: String, shape: Shape, d: ShapeDesign, vm: AppViewModel, key: String, def: Double,
                       slider: Boolean = true, decimals: Int = 2) {
    var menu by remember { mutableStateOf(false) }
    // Counts the refused numbers: the field then shows the value it still has.
    var refused by remember { mutableIntStateOf(0) }
    val bound = shape.bind[key]?.takeIf { d.dim(it) != null }
    Row(verticalAlignment = Alignment.CenterVertically) {
        NumberField(d.value(shape, key, shape.x(key, def)).toFloat(), { if (!vm.shapes.typeField(shape.id, key, it.toDouble())) refused++ },
            Modifier.weight(1f), label = if (bound != null) "$title = $bound" else title, decimals = decimals, answer = refused)
        if (slider) Column {
            Tip(stringResource(R.string.shape_slider_menu)) { IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.shape_slider_menu))
            } }
            SliderMenu(menu, { menu = false }, shape, d, vm, listOf(Triple(key, title, key)))
        }
    }
}

/** Per field: make a new slider, link to an existing one, or unlink. */
@Composable
private fun SliderMenu(open: Boolean, onDismiss: () -> Unit, shape: Shape, d: ShapeDesign, vm: AppViewModel, fields: List<Triple<String, String, String>>) {
    DropdownMenu(open, onDismiss) {
        fields.forEach { (field, label, word) ->
            val bound = shape.bind[field]
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (bound != null) DropdownMenuItem(text = { Text(stringResource(R.string.shape_unlink, bound)) },
                onClick = { onDismiss(); vm.shapes.bind(shape.id, field, null) })
            else {
                DropdownMenuItem(text = { Text(stringResource(R.string.shape_make_slider)) }, leadingIcon = { Icon(Icons.Default.Add, null) },
                    onClick = { onDismiss(); vm.shapes.makeSlider(shape.id, field, "${shape.name} $word") })
                d.dims.forEach { dim ->
                    DropdownMenuItem(text = { Text(stringResource(R.string.shape_link, dim.name)) }, leadingIcon = { Icon(Icons.Default.Link, null) },
                        onClick = { onDismiss(); vm.shapes.bind(shape.id, field, dim.name) })
                }
            }
        }
    }
}

@Composable
private fun RepeatEditor(shape: Shape, vm: AppViewModel) {
    val r = shape.repeat
    val set = { rep: Repeat? -> vm.shapes.setRepeat(shape.id, rep) }
    Row(Modifier.toggleRow(r != null, Role.Switch) { on -> set(if (on) Repeat(step = D3(shape.size.x + 5, 0.0, 0.0)) else null) },
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shape_repeat), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(r != null, null)
    }
    if (r == null) return
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(!r.circular, { set(r.copy(circular = false)) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.shape_repeat_row)) }
        SegmentedButton(r.circular, { set(r.copy(circular = true)) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.shape_repeat_circle)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumberField(r.count.toFloat(), { set(r.copy(count = it.toInt().coerceIn(1, 500))) }, Modifier.weight(1f),
            label = stringResource(R.string.shape_repeat_count), decimals = 0)
        if (r.circular) NumberField(r.angle.toFloat(), { set(r.copy(angle = it.toDouble())) }, Modifier.weight(1f),
            label = stringResource(R.string.shape_repeat_angle), decimals = 1)
    }
    if (r.circular) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumberField(r.center.x.toFloat(), { set(r.copy(center = r.center.copy(x = it.toDouble()))) }, Modifier.weight(1f),
            label = stringResource(R.string.shape_repeat_center) + " X", decimals = 2)
        NumberField(r.center.y.toFloat(), { set(r.copy(center = r.center.copy(y = it.toDouble()))) }, Modifier.weight(1f),
            label = stringResource(R.string.shape_repeat_center) + " Y", decimals = 2)
    } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("X", "Y", "Z").forEachIndexed { i, a ->
            NumberField(r.step[i].toFloat(), { set(r.copy(step = r.step.with(i, it.toDouble()))) }, Modifier.weight(1f),
                label = stringResource(R.string.shape_repeat_step) + " " + a, decimals = 2)
        }
    }
}

// --- Dimensions --------------------------------------------------------------------------------

/** The sliders: named numbers the shapes' fields can follow; they show up in the Customizer too. */
@Composable
private fun Dims(d: ShapeDesign, vm: AppViewModel) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.shape_dims), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (d.dims.isEmpty()) Text(stringResource(R.string.shape_dims_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        d.dims.forEach { dim -> DimRow(dim, d, vm) }
    }
}

@Composable
private fun DimRow(dim: Dim, d: ShapeDesign, vm: AppViewModel) {
    val users = d.shapes.flatMap { it.all().toList() }.count { s -> dim.name in s.dimNames() }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(dim.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(pluralUses(users), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { vm.shapes.removeDim(dim.name) }) { Text(stringResource(R.string.shape_dim_remove)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberField(dim.value.toFloat(), { vm.shapes.setDim(dim.copy(value = it.toDouble(), min = minOf(dim.min, it.toDouble()), max = maxOf(dim.max, it.toDouble()))) },
                    Modifier.weight(1f), label = stringResource(R.string.scad_setting_value))
                NumberField(dim.min.toFloat(), { vm.shapes.setDim(dim.copy(min = it.toDouble())) }, Modifier.weight(1f), label = stringResource(R.string.scad_setting_min))
                NumberField(dim.max.toFloat(), { vm.shapes.setDim(dim.copy(max = it.toDouble())) }, Modifier.weight(1f), label = stringResource(R.string.scad_setting_max))
                NumberField(dim.step.toFloat(), { if (it > 0) vm.shapes.setDim(dim.copy(step = it.toDouble())) }, Modifier.weight(1f), label = stringResource(R.string.scad_setting_step))
            }
        }
    }
}

@Composable
private fun pluralUses(n: Int) = stringResource(R.string.shape_dim_uses, n)
