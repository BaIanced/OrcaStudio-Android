package app.orcaandroid.ui.prepare

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.VolumeType
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.SceneState
import app.orcaandroid.ui.SliceStatus
import app.orcaandroid.ui.Tool
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.components.hexToRgb
import app.orcaandroid.ui.theme.onColor

/** The filament slots (1 = first) [objects] print in, without their color painting: each part's own, else its object's. */
fun filamentsOf(objects: List<SceneObject>): Set<Int> = objects.flatMapTo(sortedSetOf()) { o ->
    val own = o.settings["extruder"]?.toIntOrNull()?.takeIf { it > 0 } ?: 1
    o.volumes.filter { it.type == VolumeType.PART }.map { it.settings["extruder"]?.toIntOrNull()?.takeIf { n -> n > 0 } ?: own }.ifEmpty { listOf(own) }
}

/**
 * The objects whose filament the row over the 3D view sets: those selected, while no tool is open and there is a choice of
 * filaments. None with a single part selected (its filament is on its own page), in the focus room and while waiting for a slice.
 */
fun filamentRowObjects(workspace: SceneState, filaments: Int, waiting: Boolean): List<SceneObject> =
    if (filaments < 2 || waiting || workspace.tool != Tool.None || workspace.focus != null || workspace.selectedItems.any { it.volume >= 0 }) emptyList()
    else workspace.selectedItems.map { it.obj }.distinct().mapNotNull { workspace.scene.objects.getOrNull(it) }

internal fun filamentRowObjects(state: UiState): List<SceneObject> = filamentRowObjects(state.workspace, state.device.filaments.size,
    (state.slicing.slice as? SliceStatus.Running)?.background == false)

/** The row's width with [filaments] fields and the [+]. */
internal fun filamentRowWidth(filaments: Int) = 48.dp * (filaments + 1)

/**
 * The plate's filaments, the selected objects' ringed: a tap prints them whole in that one, [+] adds a filament.
 * [focus] requests the row's focus; [toStart] and [toEnd] take a D-pad's left from the first field and right from the last.
 */
@Composable
internal fun FilamentRow(state: UiState, vm: AppViewModel, objects: List<SceneObject>, modifier: Modifier, focus: FocusRequester, toStart: () -> Boolean, toEnd: () -> Boolean) {
    val used = filamentsOf(objects)
    Surface(modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = LocalOverlayAlpha.current), tonalElevation = 6.dp) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            state.device.filaments.forEachIndexed { i, f ->
                val on = i + 1 in used
                Tip(filamentLabel(state, i)) {
                    FilamentDot(f.color, i + 1, on, Modifier
                        .then(if (i == 0) Modifier.focusRequester(focus).onKeyEvent { it.isPlainDown(Key.DirectionLeft) && toStart() } else Modifier)
                        .focusRing().clip(CircleShape)
                        // Also when it is one of several in use: then all of the object turns into it.
                        .selectable(on, role = Role.RadioButton) { if (!on || used.size > 1) vm.scene.setSelectedObjectsSetting("extruder", "${i + 1}") }
                        .semantics { contentDescription = filamentLabel(state, i) })
                }
            }
            Tip(stringResource(R.string.filament_add)) {
                IconButton(onClick = vm.presets::addFilament, Modifier.onKeyEvent { it.isPlainDown(Key.DirectionRight) && toEnd() }.focusRing().size(48.dp)) {
                    Icon(Icons.Default.Add, stringResource(R.string.filament_add))
                }
            }
        }
    }
}

/** A filament's colour with its number, 48 dp wide; ringed when it is the one in use. */
@Composable
internal fun FilamentDot(color: String?, number: Int, used: Boolean, modifier: Modifier = Modifier) {
    val rgb = hexToRgb(color ?: "#FF7F27")
    val fill = Color(rgb[0], rgb[1], rgb[2])
    val scheme = MaterialTheme.colorScheme
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (used) Box(Modifier.size(40.dp).border(3.dp, scheme.primary, CircleShape))
        Box(Modifier.size(30.dp).background(fill, CircleShape).border(1.dp, scheme.outline, CircleShape), contentAlignment = Alignment.Center) {
            // The dot keeps its size with a large system font, so the number does too.
            val size = with(LocalDensity.current) { 14.dp.toSp() }
            Text("$number", Modifier.clearAndSetSemantics { }, color = onColor(fill), fontSize = size, lineHeight = size, maxLines = 1)
        }
    }
}
