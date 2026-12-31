package app.orcaandroid.ui.preview

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.render.PlateView
import app.orcaandroid.render.PreviewData
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.components.CutoutRow
import app.orcaandroid.ui.components.sliderNamed
import app.orcaandroid.ui.components.showPlate
import java.io.File
import java.util.Locale
import app.orcaandroid.ui.prepare.Tip
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import app.orcaandroid.ui.prepare.FocusWay
import app.orcaandroid.ui.prepare.focusRing

/** Colour schemes of the preview, in PreviewStyle.scheme order. */
internal val SCHEMES = listOf(
    R.string.scheme_type, R.string.scheme_speed, R.string.scheme_height, R.string.scheme_width,
    R.string.scheme_fan, R.string.scheme_temperature, R.string.scheme_volumetric, R.string.scheme_filament,
)

/** Plate / scheme selection on top, layer and move sliders at the bottom of the preview. */
@Composable
fun PreviewOverlay(state: UiState, vm: AppViewModel, view: PlateView?, wide: Boolean, fromPanel: FocusWay = remember { FocusWay() }) {
    val result = state.slicing.shownResult
    // Left from the panel divider: to the layer buttons, else the open plate's chip, else past the 3D view (no visible focus).
    val layerFocus = remember { FocusRequester() }
    val chipFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    SideEffect {
        fromPanel.enter = {
            layerFocus.requestFocus(FocusDirection.Enter) || chipFocus.requestFocus(FocusDirection.Enter) ||
                focusManager.moveFocus(FocusDirection.Left) && (view?.hasFocus() != true || focusManager.moveFocus(FocusDirection.Left))
        }
    }
    Box(Modifier.fillMaxSize().padding(8.dp)) {
        // In fullscreen portrait the bar can sit beside the camera hole (CutoutRow).
        CutoutRow(Modifier.align(Alignment.TopStart), minStart = 96.dp, start = {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.slicing.external != null) {
                    var focused by remember { mutableStateOf(false) }
                    AssistChip(onClick = vm.slicing::closeExternal, modifier = Modifier.focusRequester(chipFocus).onFocusChanged { focused = it.isFocused },
                        border = if (focused) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else AssistChipDefaults.assistChipBorder(true), label = { Text(File(state.slicing.external.gcodeFile).name, maxLines = 1) },
                        trailingIcon = { Icon(Icons.Default.Close, stringResource(R.string.close), Modifier.size(16.dp)) })
                } else if (state.workspace.scene.plates.size > 1) {
                    state.workspace.scene.plates.forEach { p ->
                        val open = p.index == state.slicing.previewPlate
                        var focused by remember { mutableStateOf(false) }
                        FilterChip(
                            selected = open,
                            modifier = (if (open) Modifier.focusRequester(chipFocus) else Modifier).onFocusChanged { focused = it.isFocused },
                            border = if (focused) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else FilterChipDefaults.filterChipBorder(true, open),
                            onClick = { vm.slicing.pickPreviewPlate(p.index); view?.showPlate(p.index) },
                            label = { Text(stringResource(R.string.plate_n, p.index + 1) + if (state.slicing.results.containsKey(p.index)) " ✓" else "") },
                        )
                    }
                }
            }
        }) {
            if (result != null) SchemeButton(state, vm)
        }
        Column(Modifier.align(Alignment.BottomCenter), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val away by PreviewData.awayForSlice.collectAsState()
            val problems by PreviewData.problems.collectAsState()
            // Not with the "Preview not shown" card: that plate's toolpaths don't come back.
            if (away && result != null && result.previewDir !in problems) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(stringResource(R.string.preview_away), Modifier.widthIn(max = 480.dp).padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (result != null && result.layers.isNotEmpty()) {
                LayerSliders(state, vm, if (wide) Modifier.widthIn(max = 640.dp) else Modifier.fillMaxWidth(), layerFocus)
            }
        }
    }
}

@Composable
private fun SchemeButton(state: UiState, vm: AppViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { open = true }, shape = RoundedCornerShape(20.dp), tonalElevation = 3.dp) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Tip(stringResource(R.string.color_scheme)) { IconButton(onClick = { open = true }) { Icon(Icons.Default.Palette, stringResource(R.string.color_scheme)) } }
                Text(stringResource(SCHEMES[state.slicing.preview.scheme]), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SCHEMES.forEachIndexed { i, label ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { open = false; vm.slicing.updatePreview { it.copy(scheme = i) } })
            }
        }
    }
}

@Composable
private fun LayerSliders(state: UiState, vm: AppViewModel, modifier: Modifier, focus: FocusRequester) {
    val result = state.slicing.shownResult ?: return
    val layers = result.layers
    val p = state.slicing.preview
    val last = layers.lastIndex
    val lo = p.layerLow.coerceIn(0, last)
    val hi = p.layerHigh.coerceIn(lo, last)
    // Segments in the top shown layer, for the moves slider.
    val movesInLayer = (layers.getOrNull(hi + 1)?.extrusion ?: result.extrusionCount) - layers[hi].extrusion
    Surface(modifier, shape = RoundedCornerShape(16.dp), tonalElevation = 4.dp) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.layer_of, hi + 1, layers.size) + "  ·  %.2f mm".format(Locale.ROOT, layers[hi].z),
                    Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                )
                Tip(stringResource(R.string.layer_down)) { IconButton(onClick = { vm.slicing.updatePreview { it.copy(layerHigh = (hi - 1).coerceAtLeast(lo), moveEnd = null) } }, Modifier.focusRing().size(48.dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.layer_down))
                } }
                Tip(stringResource(R.string.layer_up)) { IconButton(onClick = { vm.slicing.updatePreview { it.copy(layerHigh = (hi + 1).coerceAtMost(last), moveEnd = null) } }, Modifier.focusRequester(focus).focusRing().size(48.dp)) {
                    Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.layer_up))
                } }
            }
            if (last > 0) {
                val rangeLabel = stringResource(R.string.layer_range_slider)
                RangeSlider(
                    modifier = Modifier.semantics { contentDescription = rangeLabel },
                    value = lo.toFloat()..hi.toFloat(),
                    onValueChange = { r -> vm.slicing.updatePreview { it.copy(layerLow = r.start.roundToInt(), layerHigh = r.endInclusive.roundToInt(), moveEnd = null) } },
                    valueRange = 0f..last.toFloat(),
                )
            }
            if (movesInLayer > 1) {
                val movesLabel = stringResource(R.string.layer_moves_slider)
                Slider(
                    modifier = Modifier.sliderNamed(movesLabel),
                    value = (p.moveEnd ?: movesInLayer).toFloat(),
                    onValueChange = { v -> vm.slicing.updatePreview { it.copy(moveEnd = v.roundToInt().takeIf { m -> m < movesInLayer }) } },
                    valueRange = 1f..movesInLayer.toFloat(),
                )
            }
        }
    }
}
