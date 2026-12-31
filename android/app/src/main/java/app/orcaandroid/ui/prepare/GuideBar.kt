package app.orcaandroid.ui.prepare

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.render.HoleFinder
import app.orcaandroid.render.PlateView
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.Feature
import app.orcaandroid.ui.FeatureLevel
import app.orcaandroid.ui.GuideStep
import app.orcaandroid.ui.Screen
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.guideDiameterText
import app.orcaandroid.ui.guideHole
import app.orcaandroid.ui.guideStep
import app.orcaandroid.ui.guideStepText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A bar of the guided first part (docs/design/GUIDED-FIRST-PART.md section 2): one short line, at most two text buttons, an x. */
@Composable
private fun GuideSurface(text: String, buttons: @Composable () -> Unit = {}, onClose: (() -> Unit)? = null, closeLabel: String = "") {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = if (onClose == null) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f, fill = false).padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
            buttons()
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Default.Close, closeLabel) }
        }
    }
}

/** The guide's next step needs Push / pull, which [level] hides: the bar asks for the level instead of naming a tool that isn't there. */
internal fun guideNeedsTools(step: GuideStep, level: FeatureLevel): Boolean =
    level < Feature.PUSH_PULL.level && (step == GuideStep.SELECT || step == GuideStep.OPEN || step == GuideStep.TOOL)

/** The guide while it runs: the line for the step it is on, its button if any, and the x that stops the guide. */
@Composable
fun GuideBar(state: UiState, vm: AppViewModel) {
    val hole by vm.guide.measured.collectAsState()
    val sel by vm.scene.meshEditSel.collectAsState()
    val step = guideStep(vm.guide.inputs(state, sel, hole?.diameter))
    val needsTools = guideNeedsTools(step, state.chrome.featureLevel)
    val text = when {
        needsTools -> stringResource(R.string.guide_room_off, stringResource(R.string.feature_level_title) + ": " + stringResource(R.string.feature_level_everything))
        step == GuideStep.ROOM_OFF -> stringResource(guideStepText(step), stringResource(R.string.focus_room_title))
        step == GuideStep.OFF_SIZE -> stringResource(guideStepText(step), guideDiameterText(hole?.diameter ?: 0f))
        else -> stringResource(guideStepText(step))
    }
    GuideSurface(text, buttons = {
        if (needsTools) TextButton(onClick = {
            // Below Everything the room turns the mesh into a design, where Push / pull never gets to the guide's Face step: leave it first.
            if (state.workspace.focus != null) vm.closeRoom()
            vm.setFeatureLevel(FeatureLevel.EVERYTHING)
        }) { Text(stringResource(R.string.guide_turn_on)) }
        else when (step) {
            GuideStep.GONE -> TextButton(onClick = { vm.guide.putBack() }) { Text(stringResource(R.string.guide_put_back)) }
            GuideStep.ROOM_OFF -> TextButton(onClick = { vm.setFocusRoom(true) }) { Text(stringResource(R.string.guide_turn_on)) }
            GuideStep.PICK, GuideStep.WRONG_PICK -> TextButton(onClick = { vm.guide.pickForMe() }) { Text(stringResource(R.string.guide_pick_for_me)) }
            GuideStep.FINISHED -> TextButton(onClick = { vm.setScreen(Screen.DEVICE) }) { Text(stringResource(R.string.guide_open_device)) }
            else -> {}
        }
    }, onClose = if (step == GuideStep.FINISHED) vm.guide::close else vm.guide::stop, closeLabel = stringResource(R.string.guide_stop))
}

/** The offer on an empty plate (first run, or any empty plate until the guide is done): Start, or No thanks to never see it again. */
@Composable
fun GuideOffer(vm: AppViewModel) {
    GuideSurface(stringResource(R.string.guide_offer), buttons = {
        TextButton(onClick = vm.guide::start) { Text(stringResource(R.string.guide_start)) }
        TextButton(onClick = vm.guide::stop) { Text(stringResource(R.string.guide_no_thanks)) }
    })
}

/** For anyone who is past the guide: a line on an empty plate that names the Add button; it goes when something is on the plate. */
@Composable
fun SkipperHint() {
    GuideSurface(stringResource(R.string.guide_skip_hint, stringResource(R.string.add_short)))
}

/**
 * While the guide runs: measures the bracket's hole on the scene mesh every 300 ms (like the dimension overlay), off the main
 * thread and only when the mesh or the bracket's index changed, and publishes it as [app.orcaandroid.ui.GuideController.measured].
 */
@Composable
fun GuideWatch(state: UiState, vm: AppViewModel, view: PlateView?) {
    val on = state.chrome.guide
    val latest by rememberUpdatedState(state)
    LaunchedEffect(view, on) {
        val renderer = view?.renderer
        if (!on || renderer == null) return@LaunchedEffect
        var seenMesh: Any? = null
        var seenIds: Set<Int>? = null
        while (true) {
            val mesh = renderer.sceneMesh
            val ids = vm.guide.sampleIds(latest)
            if (mesh !== seenMesh || ids != seenIds) {
                seenMesh = mesh
                seenIds = ids
                vm.guide.measured.value = if (mesh == null || ids.isEmpty()) null
                else withContext(Dispatchers.Default) { guideHole(HoleFinder.find(mesh, ids)?.holes.orEmpty()) }
            }
            delay(300)
        }
    }
}
