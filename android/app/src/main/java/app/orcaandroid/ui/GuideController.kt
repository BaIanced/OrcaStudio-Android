package app.orcaandroid.ui

import app.orcaandroid.R
import app.orcaandroid.core.GuideSample
import app.orcaandroid.core.Vec3
import app.orcaandroid.render.HoleFinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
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

    /** The 14 mm box round the hole the 3D view should aim at (low corner, high corner), or null; the view clears it once done. */
    val aimRequest = MutableStateFlow<Pair<Vec3, Vec3>?>(null)

    /** The aim was asked for in this room visit (once per visit). */
    private var aimed = false

    init {
        store.scope.launch {
            combine(store.state, measured) { s, hole -> s to hole }
                .collect { (s, hole) -> watch(s, hole) }
        }
    }

    private fun watch(s: UiState, hole: HoleFinder.Hole?) {
        if (s.workspace.focus == null) aimed = false
        if (!s.chrome.guide) return
        val step = guideStep(inputs(s, scene.meshEditSel.value, hole?.diameter))
        // Reaching the finish ends the offer for good, even if the user leaves the Prepare tab before closing the bar.
        if (step == GuideStep.FINISHED && !s.chrome.guideDone) markDone()
        // The hole wall needs a close-up to hit: when the pick starts in a room visit, the view aims at the hole once, after the room's own fit.
        if (step == GuideStep.PICK && hole != null && !aimed) {
            aimed = true
            val centre = (hole.lo + hole.hi) * 0.5f
            store.scope.launch {
                delay(AIM_DELAY_MS)
                aimRequest.value = (centre - Vec3(AIM_BOX_MM, AIM_BOX_MM, AIM_BOX_MM)) to (centre + Vec3(AIM_BOX_MM, AIM_BOX_MM, AIM_BOX_MM))
            }
        }
    }

    /**
     * "Pick it for me": the tap a finger would make, from the hole's axis outward along X. From inside the hole the first hit is
     * the wall facing the axis, so the selection is the round wall exactly as a tap on it would make.
     */
    fun pickForMe() {
        val hole = measured.value ?: return
        scene.meshEditTap((hole.lo + hole.hi) * 0.5f, Vec3(1f, 0f, 0f), null) { 0.5f }
    }

    /** Index of the bracket on the plate (the last object of its name), or null. */
    fun sampleIndex(s: UiState): Int? = s.workspace.scene.objects.indexOfLast { GuideSample.isSample(it.name) }.takeIf { it >= 0 }

    /**
     * Selection ids of the bracket's first copy in the scene mesh, for [HoleFinder.find]. In the focus room the object is the
     * engine's build object ([UiState.isolated]), whose volumes carry ids -1000 - volume instead (OrcaScene.cpp:594), see [guideSelectionIds].
     */
    fun sampleIds(s: UiState): Set<Int> {
        val sample = sampleIndex(s) ?: return emptySet()
        return guideSelectionIds(sample, s.workspace.scene.objects[sample].volumes.size, s.isolated == sample)
    }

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
            toolsShown = s.shows(Feature.SHAPE_BUILDER) && s.shows(RoomTool.PUSH_PULL.feature()),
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

    private companion object {
        /** The aim waits this long after the pick step starts, so the room's own fit lands first. */
        const val AIM_DELAY_MS = 300L
        /** Half the side of the box (mm) the aim fits: 14 mm round the hole's centre. */
        const val AIM_BOX_MM = 7f
    }

    private fun markDone() {
        if (!store.settings.guideDone) store.settings.guideDone = true
        store.update { if (it.chrome.guideDone) it else it.copy(chrome = it.chrome.copy(guideDone = true)) }
    }
}
