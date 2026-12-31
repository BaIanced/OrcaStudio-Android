package app.orcaandroid.ui.prepare

import androidx.compose.material.icons.filled.SyncProblem
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import app.orcaandroid.ui.mayStartSlice
import app.orcaandroid.ui.plateTriangles
import app.orcaandroid.ui.WIDE_LAYOUT
import app.orcaandroid.ui.components.ToolCardDefaults
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import app.orcaandroid.ui.components.verticalFocusScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Close
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.Interests
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import app.orcaandroid.ui.Selection
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import app.orcaandroid.R
import app.orcaandroid.core.AlignKind
import app.orcaandroid.core.PlateSwitcher
import app.orcaandroid.core.ViewDefaults
import app.orcaandroid.ui.Screen
import androidx.compose.material.icons.filled.AlignHorizontalCenter
import androidx.compose.material.icons.filled.AlignHorizontalLeft
import androidx.compose.material.icons.filled.AlignHorizontalRight
import androidx.compose.material.icons.filled.VerticalAlignCenter
import androidx.compose.material.icons.filled.VerticalAlignTop
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.core.VolumeType
import app.orcaandroid.render.PlateView
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.CreateNamedDocument
import app.orcaandroid.ui.SliceStatus
import app.orcaandroid.ui.SliceDelta
import app.orcaandroid.ui.components.formatDuration
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.orcaandroid.ui.EditorTarget
import app.orcaandroid.ui.Tool
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.components.CutoutRow
import app.orcaandroid.ui.components.PickerDialog
import app.orcaandroid.ui.components.PickerItem
import app.orcaandroid.ui.components.framePlate
import app.orcaandroid.ui.buildObject
import app.orcaandroid.ui.Feature
import app.orcaandroid.ui.canEditShape
import app.orcaandroid.ui.edgeMenuOn
import app.orcaandroid.ui.shows
import app.orcaandroid.ui.roomOwnsShapes
import app.orcaandroid.ui.components.showPlate

/** Controls over the 3D view on the Prepare screen. */
@Composable
fun PrepareOverlay(state: UiState, vm: AppViewModel, view: PlateView?, wide: Boolean, fromPanel: FocusWay = remember { FocusWay() }) {
    // The paint shop has its own bar and dock around the 3D view (PaintShop.kt): no plate tools over it.
    if (state.inPaintShop) return
    // The Build workspace edits the design's shapes: the plate tools would act on the whole object.
    if (state.buildObject != null) return
    val sliceOnGrip = sliceOnGrip(state, wide)
    // Experimental edge menu (EdgePanel.kt): no tool column or row, the view buttons in the top bar.
    val edge = state.edgeMenuOn
    // Tools in a column on the left: wide layouts always, portrait too by default.
    val column = !edge && (wide || state.chrome.toolsLeft)
    // Portrait with the switcher on the panel grip (AppScaffold): nothing of it over the 3D view.
    val onHandle = state.chrome.platesOnHandle && !wide
    val filmstrip = state.chrome.plates == PlateSwitcher.FILMSTRIP && state.workspace.tool == Tool.None && !onHandle && state.chrome.showPlates
    CompositionLocalProvider(LocalOverlayAlpha provides state.chrome.overlayAlpha) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current
    // Measured: the top bar moves below a camera hole it can't sit beside (CutoutRow).
    var bars by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    var inOverlay by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().padding(8.dp).onSizeChanged { containerSize = it }.onFocusChanged { inOverlay = it.hasFocus }) {
        Column(Modifier.align(Alignment.TopStart).fillMaxWidth().onSizeChanged { bars = with(density) { it.height.toDp() } },
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TopBar(state, vm, view, viewButtons = !column, onHandle = onHandle)
            state.workspace.calibration?.let { cal ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.calibration_active, CALIBRATION_LABELS[cal.type]?.let { stringResource(it) } ?: cal.name), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall)
                        androidx.compose.material3.TextButton(onClick = vm.scene::stopCalibration,
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)) { Text(stringResource(R.string.end_calibration)) }
                    }
                }
            }
            if (state.showSelectionBanner) SelectionBanner(state, vm)
            // The guided first part (GuideBar.kt): the guide itself, or on an empty plate its offer (until done) or the one-line hint.
            val emptyPlate = state.workspace.scene.isEmpty && state.design.scad == null && state.workspace.focus == null
            if (state.workspace.calibration == null) when {
                state.chrome.guide -> GuideBar(state, vm)
                emptyPlate && !state.chrome.guideDone -> GuideOffer(vm)
                emptyPlate -> SkipperHint()
            }
        }
        GuideWatch(state, vm, view)
        // Right from the tool column (D-pad): to an open tool card, else to Slice / Cancel. Compose's own search takes the
        // full-height panel divider instead. Left from there goes back to the same tool, or to the filmstrip when it shows.
        val sliceFocus = remember { FocusRequester() }
        val toolFocus = remember { FocusRequester() }
        val rowFocus = remember { FocusRequester() }
        // The selected objects' filament (FilamentRow.kt), between the tools and Slice for a D-pad too.
        val filamentObjects = filamentRowObjects(state)
        val focusManager = LocalFocusManager.current
        val toSliceKeys = Modifier.onKeyEvent {
            if (!it.isPlainDown(Key.DirectionRight)) false
            else {
                toolFocus.saveFocusedChild()
                val waiting = (state.slicing.slice as? SliceStatus.Running)?.background == false
                val moved = !waiting && state.workspace.tool != Tool.None && focusManager.moveFocus(FocusDirection.Right)
                moved && inOverlay || filamentObjects.isNotEmpty() && rowFocus.requestFocus(FocusDirection.Enter) || sliceFocus.requestFocus(FocusDirection.Enter) || moved
            }
        }
        val backToTools = { column && !filmstrip && (toolFocus.restoreFocusedChild() || toolFocus.requestFocus(FocusDirection.Enter)) }
        val leftOfSlice = { filamentObjects.isNotEmpty() && rowFocus.requestFocus(FocusDirection.Enter) || backToTools() }
        // Left from the panel divider: to Slice / Cancel, without one to the tools.
        androidx.compose.runtime.SideEffect { fromPanel.enter = { sliceFocus.requestFocus(FocusDirection.Enter) || backToTools() } }
        if (column) {
            // Below the top bar (and the banners): the column scrolls instead of covering the plate selector.
            val top = maxOf(bars + 12.dp, 60.dp + (if (state.workspace.calibration != null) 50.dp else 0.dp) + (if (state.showSelectionBanner) 50.dp else 0.dp))
            val scroll = rememberScrollState()
            Box(Modifier.align(Alignment.TopStart).padding(top = top, bottom = if (filmstrip) 64.dp else 0.dp)) {
                // toolFocus after the scroll: save/restore only sees the direct children of its group.
                Column(toSliceKeys.verticalFocusScroll(scroll).focusRequester(toolFocus).focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ViewButtons(state, vm, view, rail = true, undoRedo = state.room == null)
                    HorizontalDivider(Modifier.width(48.dp).padding(horizontal = 8.dp))
                    // The focus room has its own toolbar (RoomToolbar) in place of these.
                    if (state.workspace.focus == null) ToolButtons(state, vm)
                }
                ScrollCue(scroll, up = true, Modifier.align(Alignment.TopCenter))
                ScrollCue(scroll, up = false, Modifier.align(Alignment.BottomCenter))
            }
        } else if (!edge && state.workspace.focus == null) {
            val defaultY = maxOf(0f, (containerSize.height - rowSize.height - with(density) { 64.dp.roundToPx() }).toFloat())
            val rowScroll = rememberScrollState()
            Row(
                Modifier
                    .offset {
                        val curX = (if (state.chrome.toolsRow.first >= 0f) with(density) { state.chrome.toolsRow.first.dp.toPx() } else 0f) + dragOffsetX
                        val curY = (if (state.chrome.toolsRow.second >= 0f) with(density) { state.chrome.toolsRow.second.dp.toPx() } else defaultY) + dragOffsetY
                        val maxX = maxOf(0f, (containerSize.width - rowSize.width).toFloat())
                        val maxY = maxOf(0f, (containerSize.height - rowSize.height).toFloat())
                        IntOffset(curX.coerceIn(0f, maxX).roundToInt(), curY.coerceIn(0f, maxY).roundToInt())
                    }
                    .then(if (containerSize.width > 0) Modifier.widthIn(max = with(density) { containerSize.width.toDp() }) else Modifier)
                    .onSizeChanged { rowSize = it }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .horizontalScroll(rowScroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToolButtons(
                    state, vm,
                    collapsed = state.chrome.toolsCollapsed,
                    onAddDrag = { delta ->
                        dragOffsetX += delta.x
                        dragOffsetY += delta.y
                    },
                    onAddDragEnd = {
                        val curX = (if (state.chrome.toolsRow.first >= 0f) with(density) { state.chrome.toolsRow.first.dp.toPx() } else 0f) + dragOffsetX
                        val curY = (if (state.chrome.toolsRow.second >= 0f) with(density) { state.chrome.toolsRow.second.dp.toPx() } else defaultY) + dragOffsetY
                        val maxX = maxOf(0f, (containerSize.width - rowSize.width).toFloat())
                        val maxY = maxOf(0f, (containerSize.height - rowSize.height).toFloat())
                        val finalX = curX.coerceIn(0f, maxX)
                        val finalY = curY.coerceIn(0f, maxY)
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        vm.setToolsRow(with(density) { finalX.toDp().value }, with(density) { finalY.toDp().value })
                    },
                    onAddLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.setToolsCollapsed(!state.chrome.toolsCollapsed)
                    }
                )
            }
        }
        // With the tool column the filmstrip shares the bottom row with the Slice button and takes the space it leaves.
        // So does the edge menu (no tool row to keep clear of), from the left edge.
        val stripWithSlice = filmstrip && (column || edge)
        // On a narrow canvas (less than about two thumbnails left beside it) the strip gets its own row above.
        if (stripWithSlice) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = if (column) 60.dp else 0.dp)) {
            if (maxWidth >= 360.dp) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                PlateScale(state.chrome.plateScale) { Filmstrip(state, vm, view, Modifier.weight(1f)) }
                if (!sliceOnGrip && !ViewDefaults.SLICE_FLOATING) SliceButton(state, vm, Modifier, sliceFocus, leftOfSlice)
            } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateScale(state.chrome.plateScale) { Filmstrip(state, vm, view, Modifier.fillMaxWidth()) }
                if (!sliceOnGrip && !ViewDefaults.SLICE_FLOATING) SliceButton(state, vm, Modifier, sliceFocus, leftOfSlice)
            }
        } else if (filmstrip) PlateScale(state.chrome.plateScale) { Filmstrip(state, vm, view, Modifier.align(Alignment.BottomStart).padding(bottom = 120.dp)) }
        // The layer height graph is tall: on wide layouts it sits at the right edge (like the desktop's)
        // above the Slice button, not over the object in the middle.
        val rightPanel = wide && state.workspace.tool == Tool.LayerHeight
        val editing = state.workspace.tool is Tool.MeshEdit
        if (editing) {
            // Push / pull: the docked tool card (design spec section 6): end side on a wide window, else the bottom.
            val w = with(density) { containerSize.width.toDp() }
            val h = with(density) { containerSize.height.toDp() }
            val side = w >= 600.dp && w > h
            MeshEditCard(state, vm, side,
                if (side) Modifier.align(Alignment.BottomEnd).padding(bottom = 72.dp).width(if (w >= WIDE_LAYOUT) ToolCardDefaults.SIDE_WIDTH_WIDE else ToolCardDefaults.SIDE_WIDTH)
                    .heightIn(max = (h - 72.dp).coerceAtLeast(96.dp))
                else Modifier.align(Alignment.BottomStart).padding(bottom = 72.dp).fillMaxWidth().heightIn(max = (h * ToolCardDefaults.MAX_HEIGHT_FRACTION).coerceAtLeast(96.dp)))
        }
        // Reshape with the edge menu (BrushStrip.kt): the brush strip above the bottom row and the size slider opposite the
        // handle, in place of the Sculpt card.
        val sculpt = (state.workspace.tool as? Tool.Sculpt)?.takeIf { edge }
        if (sculpt != null) {
            ReshapeBar(state, vm, view, sculpt, wide, Modifier.align(Alignment.BottomStart).padding(bottom = 72.dp))
            val left = state.chrome.edgeMenuLeft
            BrushSizeSlider(sculpt, vm, labelRight = !left, Modifier.align(androidx.compose.ui.BiasAlignment(if (left) 1f else -1f, -0.1f)))
        }
        // Reshape's floating card on a narrow view: the camera centres the model in what the card leaves free (Camera.bottomInset).
        var cardH by remember { mutableStateOf(0) }
        val cardBottom = if (column || edge) 72.dp else 116.dp
        val cardInset = if (!wide && !editing && sculpt == null && state.workspace.tool is Tool.Sculpt) cardH + with(density) { cardBottom.roundToPx() } else 0
        androidx.compose.runtime.LaunchedEffect(view, cardInset) { view?.camera?.bottomInset = cardInset }
        androidx.compose.runtime.DisposableEffect(view) { onDispose { view?.camera?.bottomInset = 0 } }
        if (!editing && sculpt == null) Column(if (rightPanel) Modifier.align(Alignment.BottomEnd).padding(bottom = 72.dp)
               else Modifier.align(Alignment.BottomStart).padding(start = if (column) 64.dp else 0.dp,
                   bottom = if (wide) 0.dp else cardBottom)) {
            // Shortcut dock (ShortcutDock.kt): end side, 8 dp above the tool card or the bottom row.
            if (edge && !wide) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.BottomEnd) {
                ShortcutDock(state, vm, view, vertical = false)
            }
            if (filamentObjects.isNotEmpty()) FilamentRow(state, vm, filamentObjects,
                // On a wide layout beside Slice, or above it where the two don't fit side by side.
                Modifier.padding(bottom = if (wide && (stripWithSlice || filamentRowWidth(state.device.filaments.size) + 264.dp > with(density) { containerSize.width.toDp() })) 72.dp else 0.dp),
                rowFocus, toStart = backToTools) { sliceFocus.requestFocus(FocusDirection.Enter) }
            // Capped (the card's body scrolls): on a narrow portrait view it covered the lower part of the 3D view.
            ToolPanel(state, vm, with(density) { ToolCardDefaults.floatingMaxHeight(containerSize.width.toDp(), containerSize.height.toDp()) }
                .takeIf { containerSize.height > 0 } ?: androidx.compose.ui.unit.Dp.Unspecified, onHeight = { cardH = it })
        }
        // Wide: a column beside the handle (8 dp clear of its touch box, which sits outside this 8 dp inset), above the Slice
        // button (and above the brush strip in Reshape).
        if (edge && wide && !editing) ShortcutDock(state, vm, view, vertical = true,
            Modifier.align(Alignment.BottomEnd).padding(bottom = if (sculpt != null) 136.dp else 72.dp, end = if (state.chrome.edgeMenuLeft) 0.dp
                else ViewDefaults.edgeHandleTouch(state.chrome.edgeHandleWidth, state.chrome.edgeHandleHeight).first.dp))
        if (ViewDefaults.SLICE_FLOATING) FloatingSlice(state, vm, containerSize, sliceFocus, leftOfSlice)
        else if (!stripWithSlice && !sliceOnGrip) SliceButton(state, vm, Modifier.align(Alignment.BottomEnd), sliceFocus, leftOfSlice)
        // Setup problems (first case: a filament slot of the wrong type): tap opens the panel at the offending setting.
        val problems = state.setupProblems()
        if (problems.isNotEmpty() && !rightPanel) {
            val label = stringResource(R.string.filament_type_mismatch, problems[0].have, problems[0].tray)
            androidx.compose.material3.SmallFloatingActionButton(
                onClick = { ProblemFocus.show(problems[0].slot) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 72.dp),
                containerColor = androidx.compose.ui.graphics.Color.Red, contentColor = androidx.compose.ui.graphics.Color.White,
            ) { Icon(Icons.Default.SyncProblem, label) } // not the "!" of the messages (Notices.kt)
        }
        ViewContextMenu(state, vm, view)
    }
    // Outside the 8 dp inset: the handle sits on the view's edge. The panel starts below the top bar.
    if (edge) EdgePanel(state, vm, view, top = bars + 14.dp)
    }
}

private val UiState.showSelectionBanner get() = workspace.selectMode || workspace.multiSelection.isNotEmpty()

/** While several objects are selected or select mode is on: the count, select all, and leaving select mode. */
@Composable
private fun SelectionBanner(state: UiState, vm: AppViewModel) {
    // Full width with the text taking the rest, so the buttons stay put when the count changes.
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = state.workspace.selectedItems.size
            Text(if (count == 0) stringResource(R.string.select_mode_hint) else stringResource(R.string.n_selected, count),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            androidx.compose.material3.TextButton(onClick = vm.scene::selectAll) { Text(stringResource(R.string.select_all)) }
            if (state.workspace.selectMode) androidx.compose.material3.TextButton(onClick = { vm.scene.setSelectMode(false) }) { Text(stringResource(R.string.done)) }
        }
    }
}

/**
 * The 3D view's context menu (right click, long press) at the pointer, as on the desktop: object
 * actions on an object (or on all selected objects), adding things on the empty bed. With the edge menu on: the menu tree
 * (HoldMenu.kt). Either way it hosts the add dialogs of the whole overlay.
 */
@Composable
private fun ViewContextMenu(state: UiState, vm: AppViewModel, view: PlateView?) {
    var dialog by remember { mutableStateOf<String?>(null) }
    val importModels = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.files.openModels(it) }
    val at = state.workspace.contextMenu
    // The overlay is inset by 8 dp from the view whose pixels [at] are in.
    val inset = with(LocalDensity.current) { 8.dp.roundToPx() }
    if (state.edgeMenuOn) HoldMenu(state, vm, view)
    else if (at != null) {
        val close = vm.scene::closeContextMenu
        Box(Modifier.offset { IntOffset(at.first.toInt() - inset, at.second.toInt() - inset) }) {
            DropdownMenu(expanded = true, onDismissRequest = close) {
                val sel = state.workspace.selection
                // Focus room (setting on): "Edit shape" first; the old builder row below goes, except for code designs (no room).
                if (state.canEditShape && sel != null) EditShapeItem(vm, sel.obj, close)
                if (state.workspace.selectedItems.isNotEmpty()) {
                    // One object, or several (the page then has their shared actions): the Prepare panel's details page.
                    DropdownMenuItem(text = { Text(stringResource(R.string.details)) }, leadingIcon = { Icon(Icons.Default.Info, null) },
                        onClick = { close(); vm.scene.openDetails() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.duplicate)) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                        onClick = { close(); vm.scene.duplicate(1) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { close(); vm.scene.deleteSelected() })
                }
                if (state.workspace.selectedItems.isNotEmpty())
                    DropdownMenuItem(text = { Text(stringResource(R.string.center_on_plate)) }, leadingIcon = { Icon(Icons.Default.CenterFocusStrong, null) },
                        onClick = { close(); vm.scene.centerSelected() })
                if (state.workspace.multiSelection.size >= 2) {
                    // Left to right, then front to back (top view: back is up).
                    if (state.shows(Feature.ALIGN)) Row(Modifier.padding(horizontal = 8.dp)) {
                        listOf(
                            Triple(AlignKind.LEFT, Icons.Default.AlignHorizontalLeft, R.string.align_left),
                            Triple(AlignKind.CENTER_X, Icons.Default.AlignHorizontalCenter, R.string.align_center_x),
                            Triple(AlignKind.RIGHT, Icons.Default.AlignHorizontalRight, R.string.align_right),
                            Triple(AlignKind.BACK, Icons.Default.VerticalAlignTop, R.string.align_back),
                            Triple(AlignKind.CENTER_Y, Icons.Default.VerticalAlignCenter, R.string.align_center_y),
                            Triple(AlignKind.FRONT, Icons.Default.VerticalAlignBottom, R.string.align_front),
                        ).forEach { (kind, icon, label) ->
                            Tip(stringResource(label)) { IconButton(onClick = { close(); vm.scene.alignSelected(kind) }) { Icon(icon, stringResource(label)) } }
                        }
                    }
                    if (state.shows(Feature.ASSEMBLE))
                        DropdownMenuItem(text = { Text(stringResource(R.string.assemble)) }, leadingIcon = { Icon(Icons.Default.CallMerge, null) },
                            onClick = { close(); vm.scene.assemble() })
                }
                if (sel != null) {
                    // Every object opens in the builder: a design as itself, a plain mesh as one MESH shape per part.
                    if (!state.roomOwnsShapes(sel.obj) && state.shows(Feature.SHAPE_BUILDER))
                        DropdownMenuItem(text = { Text(stringResource(R.string.edit_in_builder)) }, leadingIcon = { Icon(Icons.Default.Architecture, null) },
                            trailingIcon = { CadBadge() }, onClick = { close(); vm.scad.editMesh(sel.obj) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.select_multiple)) }, leadingIcon = { Icon(Icons.Default.SelectAll, null) },
                        onClick = { close(); vm.scene.setSelectMode(true) })
                    if (state.shows(Feature.LAY_ON_FACE))
                        DropdownMenuItem(text = { Text(stringResource(R.string.lay_on_face)) }, leadingIcon = { Icon(Icons.Default.VerticalAlignBottom, null) },
                            onClick = { close(); vm.scene.setTool(Tool.LayOnFace) })
                    if (state.workspace.multiSelection.isEmpty())
                        DropdownMenuItem(text = { Text(stringResource(if (state.workspace.resizing) R.string.resize_done else R.string.resize)) },
                            leadingIcon = { Icon(Icons.Default.OpenInFull, null) }, onClick = { close(); vm.scene.toggleResize() })
                    if (state.workspace.multiSelection.isEmpty())
                        DropdownMenuItem(text = { Text(stringResource(if (state.workspace.rotating) R.string.rotate_done else R.string.rotate)) },
                            leadingIcon = { Icon(Icons.Default.Rotate90DegreesCcw, null) }, onClick = { close(); vm.scene.toggleRotate() })
                    if (state.shows(Feature.VOLUMES))
                        DropdownMenuItem(text = { Text(stringResource(R.string.add_modifier)) },
                            onClick = { close(); vm.scene.addVolume(VolumeType.MODIFIER, "box") })
                    if (state.shows(Feature.MESH_BOOLEAN) && (state.workspace.scene.objects.getOrNull(sel.obj)?.volumes?.count { it.type == VolumeType.PART } ?: 0) >= 2)
                        DropdownMenuItem(text = { Text(stringResource(R.string.mesh_boolean)) },
                            onClick = { close(); dialog = "boolean" })
                    if (state.shows(Feature.OBJECT_SETTINGS))
                        DropdownMenuItem(text = { Text(stringResource(R.string.object_settings_title)) },
                            onClick = { close(); vm.presets.openEditor(EditorTarget.Object(sel.obj)) })
                } else if (state.workspace.multiSelection.isEmpty()) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_model)) }, leadingIcon = { Icon(Icons.Default.FileOpen, null) },
                        onClick = { close(); importModels.launch(arrayOf("*/*")) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.add_shape)) }, leadingIcon = { Icon(Icons.Default.Interests, null) },
                        onClick = { close(); dialog = "primitive" })
                    DropdownMenuItem(text = { Text(stringResource(R.string.add_text)) }, leadingIcon = { Icon(Icons.Default.TextFields, null) },
                        onClick = { close(); dialog = "text" })
                    if (state.shows(Feature.ADD_SVG))
                        DropdownMenuItem(text = { Text(stringResource(R.string.add_svg)) }, leadingIcon = { Icon(Icons.Default.Category, null) },
                            onClick = { close(); dialog = "svg" })
                    DesignEntries(state, vm, close)
                    if (!state.workspace.scene.isEmpty)
                        DropdownMenuItem(text = { Text(stringResource(R.string.arrange)) }, leadingIcon = { Icon(Icons.Default.AutoAwesomeMosaic, null) },
                            onClick = { close(); vm.scene.arrange(false) })
                }
            }
        }
    }
    AddDialogs(state, vm, dialog ?: state.workspace.addDialog) { dialog = null; vm.scene.openAddDialog(null) }
}

/** Plate switcher, profile-update chip, undo/redo/view (when not in the tool column) and File. */
@Composable
private fun TopBar(state: UiState, vm: AppViewModel, view: PlateView?, viewButtons: Boolean, onHandle: Boolean) {
    val alpha = LocalOverlayAlpha.current
    val bar = MaterialTheme.colorScheme.surface.copy(alpha = alpha)
    val views: @Composable () -> Unit = { Surface(shape = RoundedCornerShape(20.dp), color = bar) { Row { ViewButtons(state, vm, view, rail = false, undoRedo = state.room == null, showView = !state.edgeMenuOn) } } }
    // In fullscreen portrait the bar can sit beside the camera hole (CutoutRow). With the switcher on the grip the
    // view buttons take the free start, left of the hole, and File stays right of it (together they didn't fit past it).
    // The object list chip ("N objects") sits after the switcher in every mode, also when the switcher is hidden or on the grip.
    CutoutRow(minStart = 96.dp, start = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f, fill = false)) {
                if (onHandle) { if (viewButtons) views() }
                else if (state.chrome.showPlates) PlateScale(state.chrome.plateScale) {
                    when (state.chrome.plates) {
                        PlateSwitcher.TABS -> Surface(shape = RoundedCornerShape(20.dp), color = bar) { PlateTabs(state, vm, view, Modifier.padding(start = 4.dp)) }
                        PlateSwitcher.FILMSTRIP -> if (ViewDefaults.PLATE_LABEL) Surface(shape = RoundedCornerShape(20.dp), color = bar) { PlateLabel(state, vm) }
                        PlateSwitcher.CHIPS -> PlateChips(state, vm, view)
                    }
                }
            }
            ObjectsChip(state, vm, bar)
        }
    }) {
        UpdatesChip(state, vm)
        if (viewButtons && !onHandle) views()
        // No File menu while an object is being edited (room, Reshape, mesh edit): user 2026-11-16.
        if (state.workspace.focus == null && state.workspace.tool !is Tool.Sculpt && state.workspace.tool !is Tool.MeshEdit) FileButton(state, vm)
    }
}

/**
 * "N objects" chip in the top bar: its popup is the object list (it used to be the panel's Objects tab). Tap a row selects the
 * object (select mode: adds or removes it, the popup stays open); long press selects it and opens the 3D view's context menu at the row.
 * Project data, so it shows at every feature level; hidden on an empty plate set.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ObjectsChip(state: UiState, vm: AppViewModel, bar: androidx.compose.ui.graphics.Color) {
    val scene = state.workspace.scene
    if (scene.isEmpty) return
    var open by remember { mutableStateOf(false) }
    var chip by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current.density
    Box(Modifier.onGloballyPositioned { chip = it }) {
        AssistChip(onClick = { open = true }, label = { Text(pluralStringResource(R.plurals.objects_chip, scene.objects.size, scene.objects.size), maxLines = 1) },
            colors = AssistChipDefaults.assistChipColors(containerColor = bar))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (scene.outsideCount > 0) Text(pluralStringResource(R.plurals.objects_outside, scene.outsideCount, scene.outsideCount),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            scene.objects.forEach { o ->
                val selected = state.workspace.selectedItems.any { it.obj == o.index }
                var row by remember(o.index) { mutableStateOf<LayoutCoordinates?>(null) }
                Box(
                    Modifier.fillMaxWidth().widthIn(min = 160.dp).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .onGloballyPositioned { row = it }
                        .combinedClickable(
                            onClick = {
                                if (state.workspace.selectMode) vm.scene.toggleObject(o.index)
                                else {
                                    vm.scene.select(if (selected && state.workspace.selection?.volume == -1) null else Selection(o.index))
                                    open = false
                                }
                            },
                            onLongClick = {
                                val r = row
                                val c = chip
                                vm.scene.select(Selection(o.index))
                                open = false
                                if (r != null && c != null && r.isAttached && c.isAttached) {
                                    // The menu's position is in the 3D view's pixels. The row is in the popup's window and the chip in
                                    // the main one: their on-screen difference, from the chip's place in the view (the overlay fills it).
                                    val bounds = CanvasBounds.rect
                                    val view = bounds?.topLeft ?: Offset.Zero
                                    val topLeft = c.positionInWindow() - view + (r.positionOnScreen() - c.positionOnScreen())
                                    // The menu goes beside the popup, level with the row, so no entry is under the finger (a quick
                                    // second tap would hit "Edit shape"): right of the popup's edge, left when the right has no room
                                    // for a menu (max 280 dp wide; DropdownMenu clamps it vertically to the screen).
                                    // The menu is composed inside the overlay, so it has the overlay's density: [density] is that one.
                                    val menuMax = 280 * density
                                    // The 3D view's width (the menu's coordinates), not the screen's: a docked panel takes part of it.
                                    val screenRight = bounds?.width ?: Float.MAX_VALUE
                                    val right = topLeft.x + r.size.width
                                    val x = (if (screenRight - right >= menuMax || topLeft.x < screenRight - right) right else topLeft.x - menuMax).coerceAtLeast(0f)
                                    vm.scene.openMenuAt(x, topLeft.y)
                                }
                            },
                        ).padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Column {
                        Text(o.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        // Second line from the scene already in the state: the first copy's size, and a marker when a copy is off the plates.
                        val size = o.instances.firstOrNull()?.size
                        val off = o.instances.any { it.plate < 0 }
                        if (size != null || off) {
                            val dims = size?.let { stringResource(R.string.object_size_mm, Math.round(it.x), Math.round(it.y), Math.round(it.z)) }
                            val note = listOfNotNull(dims, if (off) stringResource(R.string.object_off_plate) else null).joinToString(" · ")
                            Text(note, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                color = if (off) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** The original plate chips: tap the active one for its menu. */
@Composable
private fun PlateChips(state: UiState, vm: AppViewModel, view: PlateView?) {
    var plateMenu by remember { mutableStateOf<Int?>(null) }
    // Unselected chips are transparent by default and vanish against the canvas; use the bar colour.
    val bar = MaterialTheme.colorScheme.surface.copy(alpha = LocalOverlayAlpha.current)
    PlateRow(state, vm, Modifier, 4.dp, Alignment.CenterVertically, add = {
        if (state.shows(Feature.PLATES)) AssistChip(onClick = vm.scene::addPlate, label = { Text("+") }, colors = AssistChipDefaults.assistChipColors(containerColor = bar))
    }) { plate, _ ->
        val plateName = stringResource(R.string.plate_n, plate.index + 1)
        Box {
            FilterChip(
                selected = plate.index == state.workspace.activePlate,
                onClick = {
                    if (plate.index == state.workspace.activePlate) plateMenu = plate.index
                    else { vm.scene.selectPlate(plate.index); view?.showPlate(plate.index) }
                },
                // Just the number ("Plate" took too much room, user 2026-10-14); "Plate n" for TalkBack.
                label = { Text("${plate.index + 1}") },
                modifier = Modifier.semantics { contentDescription = plateName },
                trailingIcon = if (plate.index == state.workspace.activePlate) { { Icon(Icons.Default.ExpandMore, null, Modifier.size(16.dp)) } } else null,
                colors = FilterChipDefaults.filterChipColors(containerColor = bar),
            )
            if (plateMenu == plate.index) PlateMenu(state, vm, plate.index) { plateMenu = null }
        }
    }
}

/** Undo, redo ([undoRedo]) and the view menu: tool-column buttons ([rail]) or plain icons in the top bar. */
@Composable
internal fun ViewButtons(state: UiState, vm: AppViewModel, view: PlateView?, rail: Boolean, undoRedo: Boolean = true, showView: Boolean = true) {
    var viewMenu by remember { mutableStateOf(false) }
    val button: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { icon, label, enabled, onClick ->
        if (rail) ToolButton(icon, label, enabled = enabled, onClick = onClick)
        else Tip(label) { IconButton(onClick = onClick, enabled = enabled) { Icon(icon, label) } }
    }
    // A room (mode strip) carries its own Undo and Redo.
    if (undoRedo) {
        button(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo), state.workspace.scene.canUndo, vm.scene::undo)
        button(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.redo), state.workspace.scene.canRedo, vm.scene::redo)
    }
    // With the edge menu on, View lives in the menu tree (edge panel and hold menu): no third entry here.
    if (showView) Box {
        button(Icons.Default.Videocam, stringResource(R.string.view), true) { viewMenu = true }
        DropdownMenu(expanded = viewMenu, onDismissRequest = { viewMenu = false }) {
            // Each extra stays while it is on, so a level drop never leaves a view setting with no way to switch it off.
            val extras = state.shows(Feature.VIEW_EXTRAS)
            // The selection's bounding box (corner brackets): the same bit as More > Selection style > Box.
            val boxOn = state.workspace.selectionStyle and app.orcaandroid.render.SelectionStyle.BOX != 0
            listOf(R.string.view_iso to 0, R.string.view_top to 1, R.string.view_front to 2, R.string.view_left to 3, R.string.view_right to 4).forEach { (label, id) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { viewMenu = false; view?.camera?.preset(id) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.view_fit)) }, onClick = { viewMenu = false; view?.framePlate(state.workspace.activePlate) },
                leadingIcon = { Icon(Icons.Default.CenterFocusStrong, null) })
            // The desktop's canvas toolbar button: toggles the cut and opens its panel.
            if (state.shows(Feature.VIEW_SECTION) || view?.section?.active == true) DropdownMenuItem(text = { Text(stringResource(R.string.section_view)) },
                onClick = { viewMenu = false; view?.section?.let { it.toggle(); it.panelOpen = it.active } },
                leadingIcon = { Icon(Icons.Default.ContentCut, null) },
                trailingIcon = { if (view?.section?.active == true) Icon(Icons.Default.Check, null) })
            // Physically based shading with a studio environment (in the spirit of Google's Filament renderer); the plain look stays the default.
            if (extras || state.workspace.realistic) DropdownMenuItem(text = { Text(stringResource(R.string.view_realistic)) },
                onClick = { viewMenu = false; vm.setRealistic(!state.workspace.realistic) },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                trailingIcon = { if (state.workspace.realistic) Icon(Icons.Default.Check, null) })
            // Printed layer lines on the models, from the print preset's layer heights.
            if (extras || state.workspace.layerLines) DropdownMenuItem(text = { Text(stringResource(R.string.view_layer_lines)) },
                onClick = { viewMenu = false; vm.setLayerLines(!state.workspace.layerLines) },
                leadingIcon = { Icon(Icons.Default.Reorder, null) },
                trailingIcon = { if (state.workspace.layerLines) Icon(Icons.Default.Check, null) })
            // Dark lines along the sharp edges of every model (the Regions paint view draws the same lines for one copy).
            if (extras || state.workspace.edgeOutline) DropdownMenuItem(text = { Text(stringResource(R.string.view_edge_outline)) },
                onClick = { viewMenu = false; vm.setEdgeOutline(!state.workspace.edgeOutline) },
                leadingIcon = { Icon(Icons.Default.BorderOuter, null) },
                trailingIcon = { if (state.workspace.edgeOutline) Icon(Icons.Default.Check, null) })
            // Godot's wireframe shading: the triangle edges of every model.
            if (extras || state.workspace.wireframe) DropdownMenuItem(text = { Text(stringResource(R.string.view_wireframe)) },
                onClick = { viewMenu = false; vm.setWireframe(!state.workspace.wireframe) },
                leadingIcon = { Icon(Icons.Default.GridOn, null) },
                trailingIcon = { if (state.workspace.wireframe) Icon(Icons.Default.Check, null) })
            // Drag the key light on a ball (the light angles, live).
            if (extras || state.workspace.lightPanel) DropdownMenuItem(text = { Text(stringResource(R.string.light_direction)) },
                onClick = { viewMenu = false; vm.setLightPanel(!state.workspace.lightPanel) },
                leadingIcon = { Icon(Icons.Default.WbSunny, null) },
                trailingIcon = { if (state.workspace.lightPanel) Icon(Icons.Default.Check, null) })
            // Simple too (it is the selection's corner brackets, on by default).
            DropdownMenuItem(text = { Text(stringResource(R.string.view_bounding_box)) },
                onClick = { viewMenu = false; vm.setSelectionStyle(state.workspace.selectionStyle xor app.orcaandroid.render.SelectionStyle.BOX) },
                leadingIcon = { Icon(Icons.Default.Crop, null) },
                trailingIcon = { if (boxOn) Icon(Icons.Default.Check, null) })
            if (extras || state.workspace.dimensions) DropdownMenuItem(text = { Text(stringResource(R.string.view_dimensions)) },
                onClick = { viewMenu = false; vm.setDimensions(!state.workspace.dimensions) },
                leadingIcon = { Icon(Icons.Default.Straighten, null) },
                trailingIcon = { if (state.workspace.dimensions) Icon(Icons.Default.Check, null) })
        }
    }
}

@Composable
internal fun PlateMenu(state: UiState, vm: AppViewModel, plate: Int, onDismiss: () -> Unit) {
    var bedPicker by remember { mutableStateOf(false) }
    var gcodes by remember { mutableStateOf(false) }
    // The menu hides while one of its dialogs is open.
    DropdownMenu(expanded = !bedPicker && !gcodes, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(stringResource(R.string.slice_plate)) }, onClick = { onDismiss(); vm.slicing.slice(plate) })
        DropdownMenuItem(text = { Text(stringResource(R.string.arrange_plate)) }, onClick = { onDismiss(); vm.scene.arrange(false) })
        if (state.device.supportsBedTypes) {
            DropdownMenuItem(text = { Text(stringResource(R.string.plate_type) + ": " + vm.translator.plate(state.bedTypeOf(plate).orEmpty())) },
                onClick = { bedPicker = true })
        }
        // Layer G-codes already on the plate stay reachable at every level.
        if (state.shows(Feature.LAYER_GCODES) || state.workspace.scene.plates.getOrNull(plate)?.layerGcodes?.isNotEmpty() == true)
            DropdownMenuItem(text = { Text(stringResource(R.string.layer_gcodes)) }, onClick = { gcodes = true })
        if (state.workspace.scene.plates.size > 1)
            // No confirm: the plate's objects stay as floaters, like on the desktop (user, 2026-10-13).
            DropdownMenuItem(text = { Text(stringResource(R.string.delete_plate)) }, onClick = { onDismiss(); vm.scene.deletePlate(plate) })
    }
    if (bedPicker) {
        val current = state.bedTypeOf(plate)
        PickerDialog(stringResource(R.string.plate_type), current,
            state.device.bedTypeChoices(current).map { PickerItem(it, vm.translator.plate(it)) }, onDismiss = { bedPicker = false; onDismiss() }) {
            bedPicker = false; onDismiss(); vm.scene.setPlateBedType(plate, it)
        }
    }
    if (gcodes) LayerGcodeDialog(state, vm, plate) { gcodes = false; onDismiss() }
}

@Composable
internal fun ProjectMenu(state: UiState, vm: AppViewModel, open: Boolean, onDismiss: () -> Unit) {
    val openProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm.files::openProject) }
    val saveProject = rememberLauncherForActivityResult(CreateNamedDocument()) { it?.let(vm.files::saveProject) }
    val exportStl = rememberLauncherForActivityResult(CreateNamedDocument()) { it?.let { u -> vm.files.exportStl(u, state.workspace.activePlate) } }
    // Like the desktop: an unsaved project is named after its first object.
    val base = state.workspace.projectName ?: state.workspace.scene.objects.firstOrNull()?.name?.substringBeforeLast('.') ?: "project"
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(stringResource(R.string.new_project)) }, onClick = { onDismiss(); vm.files.requestNewProject() })
        DropdownMenuItem(text = { Text(stringResource(R.string.open_project)) }, onClick = { onDismiss(); openProject.launch(arrayOf("*/*")) })
        DropdownMenuItem(text = { Text(stringResource(R.string.save_project)) }, onClick = { onDismiss(); saveProject.launch("$base.3mf") },
            enabled = !state.workspace.scene.isEmpty)
        DropdownMenuItem(text = { Text(stringResource(R.string.export_stl)) }, onClick = { onDismiss(); exportStl.launch("$base.stl") },
            enabled = !state.workspace.scene.isEmpty)
        if (state.chrome.recents.isNotEmpty()) {
            HorizontalDivider()
            Text(stringResource(R.string.recent), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            state.chrome.recents.take(6).forEach { r ->
                DropdownMenuItem(text = { Text(r.name, maxLines = 1) }, onClick = { onDismiss(); vm.files.openRecent(r) })
            }
        }
    }
}

/** Context-dependent tool buttons: plate tools always, object tools once something is selected. */
@Composable
private fun ToolButtons(
    state: UiState,
    vm: AppViewModel,
    collapsed: Boolean = false,
    onAddDrag: ((Offset) -> Unit)? = null,
    onAddDragEnd: (() -> Unit)? = null,
    onAddLongPress: (() -> Unit)? = null,
) {
    var addMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var moreGroup by remember { mutableStateOf<String?>(null) }
    var splitMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val selected = state.workspace.selection != null

    val currentOnTap by rememberUpdatedState { addMenu = true }
    val currentOnLongPress by rememberUpdatedState(onAddLongPress)
    val currentOnDrag by rememberUpdatedState(onAddDrag)
    val currentOnDragEnd by rememberUpdatedState(onAddDragEnd)

    // A finger's or mouse's tap, hold and drag are told apart below; a click without one comes from a key, a D-pad or a screen reader.
    val pointerDown = remember { booleanArrayOf(false) }
    val addModifier = if (onAddDrag != null) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // Lifting ends the press only after the button saw it (its click comes in the Main pass).
                    if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) pointerDown[0] = true
                    else { awaitPointerEvent(PointerEventPass.Final); pointerDown[0] = false }
                }
            }
        }.pointerInput(Unit) {
            detectTapDragOrLongPress(
                onTap = { currentOnTap() },
                onLongPress = { currentOnLongPress?.invoke() },
                onDrag = { currentOnDrag?.invoke(it) },
                onDragEnd = { currentOnDragEnd?.invoke() }
            )
        }
    } else Modifier

    Box(addModifier) {
        // The plus carries its word (the guide and the empty-plate hint name the button "Add").
        ToolButton(Icons.Default.Add, stringResource(R.string.add), active = false, tip = onAddDrag == null, face = { AddFace() }) {
            if (onAddDrag == null || !pointerDown[0]) addMenu = true
        }
        AddMenu(state, vm, addMenu, onDismiss = { addMenu = false }, onDialog = { dialog = it })
    }
    if (!collapsed) {
        ToolButton(Icons.Default.AutoAwesomeMosaic, stringResource(R.string.arrange), enabled = !state.workspace.scene.isEmpty) { vm.scene.arrange(false) }
        ToolButton(AutoOrientIcon, stringResource(R.string.auto_orient), enabled = !state.workspace.scene.isEmpty) { vm.scene.autoOrient() }
        ToolButton(Icons.Default.SelectAll, stringResource(R.string.select_multiple), active = state.workspace.selectMode, enabled = !state.workspace.scene.isEmpty) {
            vm.scene.setSelectMode(!state.workspace.selectMode)
        }
        // Snap and move lock stay while on, so a level drop never leaves a locked axis with no button to unlock it.
        if (state.shows(Feature.SNAP) || state.workspace.snapPrepare)
            ToolButton(SnapIcon, stringResource(R.string.snap_toggle), active = state.workspace.snapPrepare, enabled = !state.workspace.scene.isEmpty) { vm.toggleSnap() }
        if (state.shows(Feature.MOVE_LOCK) || state.workspace.moveLock >= 0)
            ToolButton(Icons.Default.OpenWith, stringResource(R.string.move_lock), enabled = !state.workspace.scene.isEmpty,
                face = { MoveLockFace(state.workspace.moveLock) }) { vm.cycleMoveLock() }
        if (state.workspace.multiSelection.isNotEmpty()) {
            ToolButton(Icons.Default.ContentCopy, stringResource(R.string.duplicate)) { vm.scene.duplicate(1) }
            if (state.shows(Feature.ASSEMBLE))
                ToolButton(Icons.Default.CallMerge, stringResource(R.string.assemble), enabled = state.workspace.multiSelection.size >= 2) { vm.scene.assemble() }
            ToolButton(Icons.Default.Delete, stringResource(R.string.delete)) { vm.scene.deleteSelected() }
        } else if (selected) {
            if (state.shows(Feature.LAY_ON_FACE))
                ToolButton(Icons.Default.VerticalAlignBottom, stringResource(R.string.lay_on_face), active = state.workspace.tool == Tool.LayOnFace) {
                    vm.scene.setTool(if (state.workspace.tool == Tool.LayOnFace) Tool.None else Tool.LayOnFace)
                }
            if (state.shows(Feature.CUT))
                ToolButton(Icons.Default.ContentCut, stringResource(R.string.cut), active = state.workspace.tool is Tool.Cut) {
                    if (state.workspace.tool is Tool.Cut) vm.scene.setTool(Tool.None) else vm.scene.startCut()
                }
            if (state.shows(Feature.SCULPT))
                ToolButton(Icons.Default.Gesture, stringResource(R.string.sculpt), active = state.workspace.tool is Tool.Sculpt) {
                    if (state.workspace.tool is Tool.Sculpt) vm.scene.setTool(Tool.None) else vm.scene.openReshape()
                }
            if (state.shows(Feature.PAINT_COLOR))
                ToolButton(Icons.Default.Brush, stringResource(R.string.paint), active = state.workspace.tool is Tool.Paint) { vm.scene.openPaint("color", 2) }
            if (state.shows(Feature.LAYER_HEIGHT))
                ToolButton(Icons.Default.Layers, stringResource(R.string.variable_layer_height), active = state.workspace.tool == Tool.LayerHeight) {
                    vm.scene.setTool(if (state.workspace.tool == Tool.LayerHeight) Tool.None else Tool.LayerHeight)
                }
            if (state.shows(Feature.BRIM_EARS))
                ToolButton(Icons.Default.Adjust, stringResource(R.string.brim_ears), active = state.workspace.tool is Tool.BrimEars) {
                    vm.scene.setTool(if (state.workspace.tool is Tool.BrimEars) Tool.None else Tool.BrimEars())
                }
            ToolButton(Icons.Default.ContentCopy, stringResource(R.string.duplicate)) { vm.scene.duplicate(1) }
            ToolButton(Icons.Default.Delete, stringResource(R.string.delete)) { vm.scene.deleteSelected() }
            if (state.shows(Feature.SPLIT)) Box {
                ToolButton(Icons.Default.CallSplit, stringResource(R.string.split)) { splitMenu = true }
                DropdownMenu(expanded = splitMenu, onDismissRequest = { splitMenu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.split_objects)) }, onClick = { splitMenu = false; vm.scene.split(false) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.split_parts)) }, onClick = { splitMenu = false; vm.scene.split(true) })
                }
            }
            // The More rows the level shows; no button when none is left (Simple).
            val editShape = state.canEditShape && state.workspace.selection != null
            val volumes = state.shows(Feature.VOLUMES)
            val meshRows = listOf(
                Triple(R.string.mesh_boolean, Feature.MESH_BOOLEAN, "boolean"), Triple(R.string.simplify, Feature.MESH_SIMPLIFY, "simplify"),
                Triple(R.string.deform, Feature.MESH_DEFORM, "deform"), Triple(R.string.blend, Feature.MESH_BLEND, "blend"),
                Triple(R.string.hollow, Feature.MESH_HOLLOW, "hollow"), Triple(R.string.repair, Feature.MESH_REPAIR, "repair"),
                Triple(R.string.check_mesh, Feature.MESH_REPAIR, "check"),
            ).filter { state.shows(it.second) }
            val roomTools = !state.roomOwnsShapes(state.workspace.selection?.obj ?: -1)
            val sculptRow = roomTools && state.shows(Feature.SCULPT)
            val meshEditRow = roomTools && state.shows(Feature.MESH_EDIT)
            val measureRow = state.shows(Feature.MEASURE)
            if (editShape || volumes || meshRows.isNotEmpty() || sculptRow || meshEditRow || measureRow) Box {
                ToolButton(Icons.Default.MoreVert, stringResource(R.string.more)) { moreMenu = true }
                // Two collapsible groups (one open at a time) keep the menu short: 4 rows closed instead of 14.
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false; moreGroup = null }) {
                    @Composable fun item(label: Int, action: () -> Unit) {
                        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { moreMenu = false; moreGroup = null; action() })
                    }
                    @Composable fun groupHeader(id: String, label: Int) {
                        val open = moreGroup == id
                        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { moreGroup = if (open) null else id },
                            trailingIcon = { Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null) })
                    }
                    if (editShape) EditShapeItem(vm, state.workspace.selection!!.obj) { moreMenu = false; moreGroup = null }
                    if (volumes) groupHeader("volume", R.string.more_add_volume)
                    if (volumes && moreGroup == "volume") listOf(
                        R.string.add_part to VolumeType.PART, R.string.add_modifier to VolumeType.MODIFIER,
                        R.string.add_support_blocker to VolumeType.SUPPORT_BLOCKER, R.string.add_support_enforcer to VolumeType.SUPPORT_ENFORCER,
                        R.string.add_negative_volume to VolumeType.NEGATIVE,
                    ).forEach { (label, type) -> item(label) { vm.scene.addVolume(type, "box") } }
                    if (meshRows.isNotEmpty()) groupHeader("mesh", R.string.more_mesh_tools)
                    if (meshRows.isNotEmpty() && moreGroup == "mesh") meshRows.forEach { (label, _, id) ->
                        item(label) { if (id == "repair") vm.scene.repair() else dialog = id }
                    }
                    if (sculptRow || meshEditRow || measureRow) HorizontalDivider()
                    // The focus room has these two (Reshape, Push / pull) in its own toolbar.
                    if (sculptRow) DropdownMenuItem(text = { Text(stringResource(R.string.sculpt)) }, onClick = { moreMenu = false; vm.scene.openReshape() })
                    if (meshEditRow) DropdownMenuItem(text = { Text(stringResource(R.string.mesh_edit)) }, onClick = { moreMenu = false; vm.scene.setTool(Tool.MeshEdit()) })
                    if (measureRow) DropdownMenuItem(text = { Text(stringResource(R.string.measure)) }, onClick = { moreMenu = false; vm.scene.setTool(Tool.Measure) },
                        leadingIcon = { Icon(Icons.Default.Straighten, null) })
                }
            }
        } else if (!state.workspace.scene.isEmpty && state.shows(Feature.MEASURE)) {
            ToolButton(Icons.Default.Straighten, stringResource(R.string.measure), active = state.workspace.tool == Tool.Measure) {
                vm.scene.setTool(if (state.workspace.tool == Tool.Measure) Tool.None else Tool.Measure)
            }
        }
    }
    AddDialogs(state, vm, dialog) { dialog = null }
}

/** The Add button's face: the plus over the word "Add" (10 sp, one line; the word fits the 48 dp button in English and German). */
@Composable
private fun AddFace() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.Add, stringResource(R.string.add), Modifier.size(20.dp))
        Text(stringResource(R.string.add_short), fontSize = 10.sp, lineHeight = 10.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, active: Boolean = false, enabled: Boolean = true, tip: Boolean = true,
                       face: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val alpha = LocalOverlayAlpha.current
    // No tooltip where long press means something else (the movable row's + collapses the row).
    val wrap: @Composable (@Composable () -> Unit) -> Unit = if (tip) { c -> Tip(label, c) } else { c -> c() }
    wrap {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = if (active) androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) else
                androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = alpha)),
            modifier = Modifier.focusRing(if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                .semantics { if (active) selected = true }.size(ViewDefaults.TOOL_BUTTON_DP.dp),
        ) { if (face != null) face() else Icon(icon, label) }
    }
}

/** Portrait Prepare without the OpenSCAD editor: the Slice button sits at the right end of the panel's grip (user, 2026-10-17). */
fun sliceOnGrip(state: UiState, wide: Boolean) = !wide && state.design.scad == null && !ViewDefaults.SLICE_FLOATING

/** The Slice button on the panel grip. */
@Composable
fun GripSliceButton(state: UiState, vm: AppViewModel, modifier: Modifier = Modifier) {
    val base = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
        androidx.compose.ui.unit.Density(base.density * state.chrome.sliceScale, base.fontScale)) {
        SliceButton(state, vm, modifier.padding(vertical = 4.dp))
    }
}

/**
 * The Slice button floating over the 3D view (user 2026-10-28): a tap slices, dragging it anywhere moves it. The spot is saved as
 * fractions of the free room (like the view cube), so it stays put across rotation; default bottom right.
 */
@Composable
private fun BoxScope.FloatingSlice(state: UiState, vm: AppViewModel, area: IntSize, focus: FocusRequester, back: () -> Boolean) {
    val spot = state.chrome.sliceSpot
    var size by remember { mutableStateOf(IntSize.Zero) }
    var live by remember { mutableStateOf<Offset?>(null) }
    val roomX = (area.width - size.width).coerceAtLeast(0).toFloat()
    val roomY = (area.height - size.height).coerceAtLeast(0).toFloat()
    val saved = if (spot.first < 0f || spot.second < 0f) Offset(roomX, roomY) else Offset(spot.first * roomX, spot.second * roomY)
    val at = (live ?: saved).let { Offset(it.x.coerceIn(0f, roomX), it.y.coerceIn(0f, roomY)) }
    // The drag handler outlives recompositions (keyed on the room only): read the current spot, not the first one.
    val curAt by rememberUpdatedState(at)
    val base = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
        androidx.compose.ui.unit.Density(base.density * state.chrome.sliceScale, base.fontScale)) {
        SliceButton(state, vm, Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
            .onSizeChanged { size = it }
            .pointerInput(roomX, roomY) {
                detectDragGestures(
                    onDrag = { change, d ->
                        change.consume()
                        val cur = live ?: curAt
                        live = Offset((cur.x + d.x).coerceIn(0f, roomX), (cur.y + d.y).coerceIn(0f, roomY))
                    },
                    onDragEnd = {
                        live?.let { p ->
                            vm.setSliceSpot(if (roomX > 0f) (p.x / roomX).coerceIn(0f, 1f) else 0f,
                                            if (roomY > 0f) (p.y / roomY).coerceIn(0f, 1f) else 0f)
                        }
                        live = null
                    },
                    onDragCancel = { live = null },
                )
            }, focus, back)
    }
}

/** Progress and Cancel of a slice the user waits for; [cancel] goes on the Cancel button. */
@Composable
internal fun SliceRunning(running: SliceStatus.Running, vm: AppViewModel, cancel: Modifier = Modifier) {
    Text(if (running.busy) running.text else "${running.text} · ${running.percent} %", style = MaterialTheme.typography.bodySmall, maxLines = 2)
    if (running.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { running.percent / 100f }, modifier = Modifier.fillMaxWidth())
    // A thick ring when a key focuses it: the default tint doesn't show on a TV.
    var focused by remember { mutableStateOf(false) }
    OutlinedButton(onClick = vm.slicing::cancelSlice, modifier = cancel.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        border = if (focused) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else ButtonDefaults.outlinedButtonBorder(true),
    ) { Text(stringResource(R.string.cancel)) }
}

/** A press of [key] without Ctrl, Alt or Meta. */
internal fun KeyEvent.isPlainDown(key: Key) =
    type == KeyEventType.KeyDown && this.key == key && !isCtrlPressed && !isAltPressed && !isMetaPressed

/** Slice, or progress and Cancel while a slice runs. [focus] requests its focus; [back] takes Left from it (false: not handled). */
@Composable
private fun SliceButton(state: UiState, vm: AppViewModel, modifier: Modifier,
                        focus: FocusRequester = remember { FocusRequester() }, back: () -> Boolean = { false }) {
    val running = state.slicing.slice as? SliceStatus.Running
    val waiting = running != null && !running.background
    // Focused and used by key: then the focus follows when Slice and Cancel swap (else it jumps to the navigation).
    var keyed by remember { mutableStateOf(false) }
    val refocus = remember(waiting) { keyed }
    androidx.compose.runtime.LaunchedEffect(waiting) { if (refocus && focus.requestFocus(FocusDirection.Enter)) keyed = true }
    val keys = modifier.focusRequester(focus).onFocusChanged { if (!it.hasFocus) keyed = false }
        .onPreviewKeyEvent { keyed = true; false }
        .onKeyEvent { it.isPlainDown(Key.DirectionLeft) && back() }
    if (running != null && waiting) {
        Surface(keys.width(260.dp), shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SliceRunning(running, vm)
            }
        }
    } else {
        var menu by remember { mutableStateOf(false) }
        val multi = state.workspace.scene.plates.size > 1
        // G4: once the plate's slice is ready (background or not) the button opens it, showing its time and weight and how
        // they changed since the plate's previous slice. While a background slice runs, a small ring shows its progress.
        val result = state.slicing.results[state.workspace.activePlate]
        val auto = running?.takeIf { it.plate == state.workspace.activePlate }
        val label = stringResource(when {
            result != null -> if (multi) R.string.preview_plate_n else R.string.preview_plate
            else -> if (multi) R.string.slice_plate_n else R.string.slice
        }, state.workspace.activePlate + 1)
        val autoText = stringResource(R.string.auto_slicing)
        // A plate too dense to slice by itself (AUTO_SLICE_MAX_TRIANGLES) waits for the tap.
        val waitsForTap = result == null && running == null && state.slicing.autoSlice &&
            !mayStartSlice(plateTriangles(state.workspace.scene, state.workspace.activePlate), manual = false)
        var focused by remember { mutableStateOf(false) }
        // The same ring as on Cancel, for keys only.
        val ring = if (focused && keyed) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, FloatingActionButtonDefaults.extendedFabShape) else Modifier
        // Right from the button to its "more" arrow, Left back: they overlap, so the default search skips the arrow.
        val fab = remember { FocusRequester() }
        val more = remember { FocusRequester() }
        Box(keys) {
            // The FAB's text isn't in the accessibility tree (no label for TalkBack or ui dumps): name it here.
            ExtendedFloatingActionButton(
                onClick = { if (result != null) vm.slicing.showPreview() else vm.slicing.slice() },
                modifier = Modifier.focusRequester(fab).onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { multi && it.isPlainDown(Key.DirectionRight) && more.requestFocus(FocusDirection.Enter) }.then(ring).semantics {
                    contentDescription = when {
                        auto == null -> label
                        auto.busy -> "$label, ${auto.text}"
                        else -> "$label, $autoText ${auto.percent} %"
                    }
                },
                text = {
                    // The "more" arrow lies over the end of the button: keep the text clear of it.
                    Box(Modifier.padding(end = if (multi) 28.dp else 0.dp)) {
                        if (result == null && waitsForTap) Column {
                            Text(label)
                            Text(stringResource(R.string.slice_large_model), style = MaterialTheme.typography.labelSmall)
                        }
                        else if (result == null) Text(label)
                        else Column {
                            Text(label)
                            Text(sliceStats(result.printTimeSeconds, result.filamentGrams,
                                state.slicing.sliceDelta?.takeIf { it.plate == state.workspace.activePlate }), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                },
                icon = {
                    if (auto?.busy == true) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    else if (auto != null) CircularProgressIndicator(progress = { auto.percent / 100f }, Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    else Icon(if (result != null) Icons.Default.Visibility else Icons.Default.Layers, null)
                },
            )
            if (multi) {
                IconButton(onClick = { menu = true }, modifier = Modifier.align(Alignment.TopEnd).focusRequester(more)
                    .onKeyEvent { it.isPlainDown(Key.DirectionLeft) && fab.requestFocus(FocusDirection.Enter) }.focusRing().size(48.dp)) { Icon(Icons.Default.ExpandMore, stringResource(R.string.slice_more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.slice_all)) }, onClick = { menu = false; vm.slicing.sliceAll() })
                }
            }
        }
    }
}

/** "1 h 2 min · 34.5 g", then the change since the plate's previous slice in bold ("+12 min · −3.1 g"; zero parts left out). */
@Composable
private fun sliceStats(seconds: Double, grams: Double, delta: SliceDelta?) = buildAnnotatedString {
    append("${formatDuration(seconds)} · ${"%.1f".format(grams)} g")
    val parts = listOfNotNull(delta?.let { signedDuration(it.seconds) }, delta?.let { signedGrams(it.grams) })
    if (parts.isNotEmpty()) withStyle(SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { append("  " + parts.joinToString(" · ")) }
}

/** "+12 min", "−1 h 5 min", "+20 s"; null when it rounds to nothing. */
private fun signedDuration(seconds: Double): String? {
    val s = kotlin.math.abs(seconds).roundToInt()
    val sign = if (seconds < 0) "−" else "+"
    val m = (s + 30) / 60
    return when {
        s == 0 -> null
        s < 60 -> "$sign$s s"
        m < 60 -> "$sign$m min"
        else -> "$sign${m / 60} h ${m % 60} min"
    }
}

/** "+3 g" / "−0.4 g" (one decimal under 10 g); null when it rounds to nothing. */
private fun signedGrams(grams: Double): String? {
    val a = kotlin.math.abs(grams)
    val text = if (a < 10) "%.1f".format(a) else a.roundToInt().toString()
    return if (text == "0.0" || text == "0,0") null else "${if (grams < 0) "−" else "+"}$text g"
}

/**
 * Small arrow at the end of the tool column while more buttons are hidden that way (user, 2026-10-13);
 * tapping it scrolls by most of a screen.
 */
@Composable
private fun ScrollCue(scroll: androidx.compose.foundation.ScrollState, up: Boolean, modifier: Modifier) {
    val show = if (up) scroll.canScrollBackward else scroll.canScrollForward
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.animation.AnimatedVisibility(show, modifier, enter = androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.fadeOut()) {
        Surface(
            onClick = { scope.launch { scroll.animateScrollBy(if (up) -scroll.viewportSize * 0.8f else scroll.viewportSize * 0.8f) } },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = LocalOverlayAlpha.current),
            // No D-pad stop: focus in the column scrolls it, and from outside it only got in the way of the tools.
            modifier = Modifier.focusProperties { canFocus = false }.size(width = 28.dp, height = 18.dp),
        ) {
            Icon(if (up) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                stringResource(if (up) R.string.scroll_up else R.string.scroll_down), Modifier.padding(1.dp))
        }
    }
}

/** The plate switcher as a bar of its own (nested on the portrait panel's grip). */
@Composable
fun PlateSwitcherBar(state: UiState, vm: AppViewModel, view: PlateView?, modifier: Modifier = Modifier) {
    PlateScale(state.chrome.plateScale) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            when (state.chrome.plates) {
                PlateSwitcher.TABS -> PlateTabs(state, vm, view, Modifier.weight(1f))
                PlateSwitcher.FILMSTRIP -> Filmstrip(state, vm, view, Modifier.weight(1f))
                PlateSwitcher.CHIPS -> Box(Modifier.weight(1f)) { PlateChips(state, vm, view) }
            }
        }
    }
}

/**
 * Detects tap, long-press, or drag on the + button without gesture conflicts.
 * Pointer movements past touch slop are consumed so the underlying 3D view does not orbit.
 */
private suspend fun PointerInputScope.detectTapDragOrLongPress(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var totalDrag = Offset.Zero
        var isDragging = false
        var tapped = false

        val passedSlop = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                if (!change.pressed) {
                    change.consume()
                    tapped = true
                    return@withTimeoutOrNull false
                }
                totalDrag += change.positionChange()
                if (totalDrag.x * totalDrag.x + totalDrag.y * totalDrag.y > slop * slop) {
                    change.consume()
                    return@withTimeoutOrNull true
                }
            }
            @Suppress("UNREACHABLE_CODE") false
        }

        if (tapped) {
            onTap()
            return@awaitEachGesture
        }
        if (passedSlop == null) {
            onLongPress()
        } else if (passedSlop) {
            isDragging = true
            onDrag(totalDrag)
        }

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                if (isDragging) onDragEnd()
                break
            }
            // positionChange(): both positions in the button's current coordinates, so the row moving under the finger doesn't skew it.
            val diff = change.positionChange()
            totalDrag += diff
            if (!isDragging && (totalDrag.x * totalDrag.x + totalDrag.y * totalDrag.y > slop * slop)) {
                isDragging = true
            }
            if (isDragging) {
                change.consume()
                onDrag(diff)
            }
        }
    }
}
