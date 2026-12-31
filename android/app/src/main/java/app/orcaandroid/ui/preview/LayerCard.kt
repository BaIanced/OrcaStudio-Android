package app.orcaandroid.ui.preview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.PreviewUi
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.components.TextInputDialog
import app.orcaandroid.ui.components.sliderNamed
import app.orcaandroid.ui.prepare.Tip
import app.orcaandroid.ui.prepare.focusRing
import java.util.Locale
import kotlin.math.roundToInt

/** Shows [layer] on top ([last]: the highest): alone with [PreviewUi.onlyLayer], else down to the lower end, which gives way. */
fun PreviewUi.showLayer(layer: Int, last: Int): PreviewUi {
    val top = layer.coerceIn(0, last)
    return copy(layerLow = if (onlyLayer) top else layerLow.coerceIn(0, top), layerHigh = top, moveEnd = null)
}

/** One layer up or down; a range stops at its lower end, a single layer moves on. */
fun PreviewUi.stepLayer(by: Int, last: Int): PreviewUi =
    showLayer(maxOf(layerHigh.coerceIn(0, last) + by, if (onlyLayer) 0 else layerLow.coerceIn(0, last)), last)

/** Only the top shown layer, or again everything up to it. */
fun PreviewUi.withOnlyLayer(on: Boolean): PreviewUi = copy(onlyLayer = on, layerLow = if (on) layerHigh else 0)

/**
 * The index of the layer meant by [text]: a whole number is the layer's number (1 = first), one with a decimal point or comma, or
 * with "mm", a height, which is in the first layer reaching up to it. Null for anything else and for what the print doesn't have.
 */
fun layerFor(text: String, tops: List<Float>): Int? {
    val typed = text.trim().lowercase(Locale.ROOT)
    val number = typed.removeSuffix("mm").trim().replace(',', '.')
    if (number.none { it.isDigit() } || !number.all { it.isDigit() || it == '.' }) return null
    if (!typed.endsWith("mm") && '.' !in number) return number.toIntOrNull()?.minus(1)?.takeIf { it in tops.indices }
    val height = number.toFloatOrNull() ?: return null
    return tops.indexOfFirst { it >= height - 0.0005f }.takeIf { it >= 0 }
}

enum class LayerLabel { ONE_LINE, TWO_LINES, NUMBERS }

/** [oneLine]: the slider is in the row of the buttons. [words]: the switch has its text, else only its icon. */
data class LayerCardPlan(val oneLine: Boolean, val label: LayerLabel, val words: Boolean)

/**
 * What fits in the card's [room] (dp, as all widths): the layer and its height, with the switch's text rather than on one line.
 * A [low] window gets a single row, if that leaves the slider [MIN_SLIDER]. [twoLines] is null where two lines are too high.
 */
fun layerCardPlan(room: Float, low: Boolean, oneLine: Float, twoLines: Float?, numbers: Float, words: Float): LayerCardPlan {
    if (low && room - numbers - 3 * ICON >= MIN_SLIDER) return LayerCardPlan(true, LayerLabel.NUMBERS, false)
    val free = room - 2 * ICON
    return when {
        oneLine + words <= free -> LayerCardPlan(false, LayerLabel.ONE_LINE, true)
        twoLines != null && twoLines + words <= free -> LayerCardPlan(false, LayerLabel.TWO_LINES, true)
        oneLine + ICON <= free -> LayerCardPlan(false, LayerLabel.ONE_LINE, false)
        twoLines != null && twoLines + ICON <= free -> LayerCardPlan(false, LayerLabel.TWO_LINES, false)
        else -> LayerCardPlan(false, LayerLabel.NUMBERS, false)
    }
}

private const val ICON = 48f
private const val MIN_SLIDER = 120f

/** The preview's layer card: which layers show, one or a range, and the moves in the top one. [low]: a window with little height. */
@Composable
internal fun LayerSliders(state: UiState, vm: AppViewModel, modifier: Modifier, focus: FocusRequester, low: Boolean) {
    val result = state.slicing.shownResult ?: return
    val layers = result.layers
    val p = state.slicing.preview
    val last = layers.lastIndex
    val hi = p.layerHigh.coerceIn(0, last)
    val lo = p.layerLow.coerceIn(0, hi)
    // Segments in the top shown layer, for the moves slider.
    val movesInLayer = (layers.getOrNull(hi + 1)?.extrusion ?: result.extrusionCount) - layers[hi].extrusion
    var typing by remember { mutableStateOf(false) }
    Surface(modifier, shape = RoundedCornerShape(16.dp), tonalElevation = 4.dp) {
        BoxWithConstraints(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            val number = stringResource(R.string.layer_of, hi + 1, layers.size)
            val short = "${hi + 1} / ${layers.size}"
            val height = "%.2f mm".format(Locale.ROOT, layers[hi].z)
            val style = MaterialTheme.typography.labelLarge
            val small = MaterialTheme.typography.bodySmall
            val words = stringResource(R.string.only_this_layer)
            val measure = rememberTextMeasurer()
            val plan = with(LocalDensity.current) {
                fun width(text: String, style: TextStyle) = measure.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp().value + 2 * TEXT_PAD
                // The widest number, so the card doesn't change its shape while a slider moves.
                val most = layers.size.toString()
                val widest = stringResource(R.string.layer_of, layers.size, layers.size)
                val top = "%.2f mm".format(Locale.ROOT, layers.maxOf { it.z })
                layerCardPlan(maxWidth.value, low, width("$widest  ·  $top", style), maxOf(width(widest, style), width(top, small))
                    .takeIf { (style.lineHeight.toDp() + small.lineHeight.toDp()).value <= ICON }, width("$most / $most", style), width(words, style) + 2 * CHIP_PAD)
            }
            val setOnly = { on: Boolean -> vm.slicing.updatePreview { it.withOnlyLayer(on) } }
            val label = @Composable { m: Modifier ->
                val change = stringResource(R.string.go_to_layer)
                Column(m.focusRing(shape = RoundedCornerShape(8.dp)).heightIn(min = ICON.dp).clickable(role = Role.Button, onClickLabel = change) { typing = true }
                    .wrapContentHeight().padding(horizontal = TEXT_PAD.dp)) {
                    // Its colour says that it can be tapped.
                    val color = MaterialTheme.colorScheme.primary
                    Text(when (plan.label) { LayerLabel.ONE_LINE -> "$number  ·  $height"; LayerLabel.TWO_LINES -> number; LayerLabel.NUMBERS -> short }, style = style, color = color, maxLines = 1)
                    if (plan.label == LayerLabel.TWO_LINES) Text(height, style = small, maxLines = 1)
                }
            }
            val down = @Composable {
                Tip(stringResource(R.string.layer_down)) { IconButton(onClick = { vm.slicing.updatePreview { it.stepLayer(-1, last) } }, Modifier.focusRing().size(ICON.dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.layer_down))
                } }
            }
            val up = @Composable {
                Tip(stringResource(R.string.layer_up)) { IconButton(onClick = { vm.slicing.updatePreview { it.stepLayer(1, last) } }, Modifier.focusRequester(focus).focusRing().size(ICON.dp)) {
                    Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.layer_up))
                } }
            }
            val toggle = @Composable {
                if (plan.words) FilterChip(p.onlyLayer, { setOnly(!p.onlyLayer) }, label = { Text(words, maxLines = 1) }, modifier = Modifier.focusRing(shape = RoundedCornerShape(8.dp)))
                else Tip(words) { FilledIconToggleButton(p.onlyLayer, setOnly, Modifier.focusRing().size(ICON.dp)) { Icon(Icons.Default.LooksOne, words) } }
            }
            val slider = @Composable { m: Modifier ->
                val rangeLabel = stringResource(R.string.layer_range_slider)
                if (p.onlyLayer) Slider(hi.toFloat(), { v -> vm.slicing.updatePreview { it.showLayer(v.roundToInt(), last) } }, m.sliderNamed(words), valueRange = 0f..last.toFloat())
                else RangeSlider(
                    modifier = m.semantics { contentDescription = rangeLabel },
                    value = lo.toFloat()..hi.toFloat(),
                    onValueChange = { r -> vm.slicing.updatePreview { it.copy(layerLow = r.start.roundToInt(), layerHigh = r.endInclusive.roundToInt(), moveEnd = null) } },
                    valueRange = 0f..last.toFloat(),
                )
            }
            Column {
                if (plan.oneLine) Row(verticalAlignment = Alignment.CenterVertically) {
                    if (last > 0) toggle()
                    down(); label(Modifier); up()
                    if (last > 0) slider(Modifier.weight(1f).padding(horizontal = 8.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                        label(Modifier.weight(1f))
                        if (last > 0) toggle()
                        down(); up()
                    }
                    if (last > 0) slider(Modifier.padding(horizontal = 4.dp))
                }
                // A low window keeps its 3D view: the moves of a layer are looked at with that layer alone.
                if (movesInLayer > 1 && (!plan.oneLine || p.onlyLayer)) {
                    val movesLabel = stringResource(R.string.layer_moves_slider)
                    Slider(
                        modifier = Modifier.padding(horizontal = 4.dp).sliderNamed(movesLabel),
                        value = (p.moveEnd ?: movesInLayer).toFloat(),
                        onValueChange = { v -> vm.slicing.updatePreview { it.copy(moveEnd = v.roundToInt().takeIf { m -> m < movesInLayer }) } },
                        valueRange = 1f..movesInLayer.toFloat(),
                    )
                }
            }
        }
    }
    if (typing) {
        val tops = remember(layers) { layers.map { it.z } }
        TextInputDialog(stringResource(R.string.go_to_layer), "", stringResource(R.string.go_to_layer_hint, layers.size),
            { text -> layerFor(text, tops)?.let { n -> vm.slicing.updatePreview { it.showLayer(n, last) } } }, valid = { layerFor(it, tops) != null }) { typing = false }
    }
}

private const val TEXT_PAD = 6
private const val CHIP_PAD = 12
