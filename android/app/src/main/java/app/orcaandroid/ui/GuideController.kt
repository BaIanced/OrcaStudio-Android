package app.orcaandroid.ui

import app.orcaandroid.R
import app.orcaandroid.core.GuideSample
import app.orcaandroid.render.HoleFinder
import app.orcaandroid.render.INSTANCE_ID_STRIDE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The guided first part (docs/design/GUIDED-FIRST-PART.md): a bracket with a 3 mm hole is put on the plate and the user is
 * walked through making it 3.4 mm and slicing it. The step is derived from the app's state every time ([guideStep]); only
 * "a guide is running" ([ChromeState.guide]) and "never offer again" ([ChromeState.guideDone]) are kept.
 */
class GuideController(private val store: Store, private val scene: SceneController) {
    /** The bracket's vertical round hole as measured on the scene mesh by the 3D view ([app.orcaandroid.ui.prepare.GuideWatch]); null when none. */
    val measured = MutableStateFlow<HoleFinder.Hole?>(null)

    init {
        // Reaching the finish ends the offer for good, even if the user leaves the Prepare tab before closing the bar.
        store.scope.launch {
            combine(store.state, measured) { s, hole -> s to hole }
                .map { (s, hole) -> s.chrome.guide && !s.chrome.guideDone && guideStep(inputs(s, null, hole?.diameter)) == GuideStep.FINISHED }
                .distinctUntilChanged()
                .collect { if (it) markDone() }
        }
    }

    /** Index of the bracket on the plate (the last object of its name), or null. */
    fun sampleIndex(s: UiState): Int? = s.workspace.scene.objects.indexOfLast { GuideSample.isSample(it.name) }.takeIf { it >= 0 }

    /** Selection ids of the bracket's first copy in the scene mesh, for [HoleFinder.find]. */
    fun sampleIds(s: UiState): Set<Int> = sampleIndex(s)?.let { setOf(it * INSTANCE_ID_STRIDE) }.orEmpty()

    /** The inputs of [guideStep] now: [sel] = the Edit mesh selection ([SceneController.meshEditSel]), [hole] = the measured hole's diameter. */
    fun inputs(s: UiState, sel: SceneController.MeshEditSel?, hole: Float?): GuideInputs {
        val w = s.workspace
        val sample = sampleIndex(s)
        val plate = sample?.let { w.scene.objects[it].instances.firstOrNull()?.plate }?.takeIf { it >= 0 }
        // A selection counts while it is for the scene mesh as it is now and sits on the bracket.
        val live = sel?.takeIf { sample != null && it.version == w.scene.meshVersion.toLong() && it.target.obj == sample }
        val wall = live?.let { scene.meshEditRoundWall(it) }
        val focus = w.focus?.takeIf { sample != null && it.obj == sample }
        return GuideInputs(
            sample = sample,
            selected = sample != null && w.selection?.obj == sample,
            focusRoomOn = s.chrome.focusRoom,
            inRoom = focus != null,
            roomTool = focus?.tool,
            meshKind = (w.tool as? Tool.MeshEdit)?.kind,
            pickedWall = wall?.diameter,
            pickedFlat = live != null && wall == null,
            hole = hole,
            autoSlice = s.slicing.autoSlice,
            slicing = guideSlicing(s.slicing.slice, plate),
            sliceFailed = plate != null && s.slicing.sliceError?.first == plate,
            result = plate != null && s.slicing.results[plate] != null,
        )
    }

    /** The guide's step and measured hole as one line for the debug `app_state` ("SELECT hole=3.00"), or "off". */
    fun report(s: UiState): String {
        if (!s.chrome.guide) return "off"
        val hole = measured.value?.diameter
        val step = guideStep(inputs(s, scene.meshEditSel.value, hole))
        return "$step hole=" + (hole?.let { String.format(java.util.Locale.ROOT, "%.2f", it) } ?: "none")
    }

    /** Puts the bracket on the plate and starts the guide (Start on the offer, More > Help). */
    fun start() {
        store.update { it.copy(chrome = it.chrome.copy(guide = true)) }
        putBack()
    }

    /** Writes the bracket and loads it like a sample (also "Put it back" after the user deleted it). */
    fun putBack() = store.sceneOp(store.str(R.string.loading_model)) {
        val file = withContext(Dispatchers.IO) { GuideSample.write(File(store.app.cacheDir, "guide")) }
        store.engine.loadModels(listOf(file.path), true, store.value.workspace.activePlate)
    }

    /** No thanks, the x on a step: the guide ends and is not offered again; the bracket stays on the plate. */
    fun stop() {
        close()
        store.toast(store.str(R.string.guide_stopped))
    }

    /** The x on the finish line: the guide ends quietly. */
    fun close() {
        markDone()
        measured.value = null
        store.update { it.copy(chrome = it.chrome.copy(guide = false)) }
    }

    private fun markDone() {
        if (!store.settings.guideDone) store.settings.guideDone = true
        store.update { if (it.chrome.guideDone) it else it.copy(chrome = it.chrome.copy(guideDone = true)) }
    }
}
