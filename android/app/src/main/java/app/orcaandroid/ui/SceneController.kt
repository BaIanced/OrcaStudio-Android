package app.orcaandroid.ui

import android.net.Uri
import app.orcaandroid.R
import app.orcaandroid.core.AlignKind
import app.orcaandroid.core.AlignMath
import app.orcaandroid.core.BrimEarMath
import app.orcaandroid.core.BrimEarTap
import app.orcaandroid.core.BrimEars
import app.orcaandroid.core.FitIssue
import app.orcaandroid.core.Footprint
import app.orcaandroid.core.Instance
import app.orcaandroid.core.LayerGcode
import app.orcaandroid.core.LayerProfile
import app.orcaandroid.core.LayerRange
import app.orcaandroid.core.MeshPatch
import app.orcaandroid.core.ObjectGone
import app.orcaandroid.core.OrcaException
import app.orcaandroid.core.PickHit
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import app.orcaandroid.render.CutPlane
import app.orcaandroid.render.SectionView
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.ui.prepare.PaintMode
import app.orcaandroid.core.VolumeType
import app.orcaandroid.core.plateBox
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Plates, objects and their parts, the 3D tools, custom G-code and calibration. */
/** Measure tool: how far (screen pixels) a point reaches to snap to a corner or sharp edge. */
const val SNAP_PX = 14f
/** A caught corner or edge lets go only past this many times the capture distance (no flicker at the rim). */
const val SNAP_RELEASE = 1.6f
/** Brim ears tool: a tap this close (screen pixels) to the middle of a small ear counts as on it. */
const val BRIM_EAR_TOUCH_PX = 24f
const val SCULPT_MIN_MM = 0.5f
const val SCULPT_MAX_MM = 150f
/** The live label stays this long after the finger lifts (design spec, "Live label"). */
const val LIVE_LABEL_LINGER_MS = 2000L

/** Printer fit check (Assemble A2): the first copy of [obj] (-1: all objects) that doesn't fit, shown on the 3D view (Notices). */
fun Store.checkFit(obj: Int = -1) = launch {
    val issue = runCatching { engine.fitCheck(obj) }.getOrNull()?.firstOrNull()
    update { it.copy(slicing = it.slicing.copy(fitIssue = issue)) }
}

/**
 * Parts and negative volumes are what "Update on plate" replaces (ScadController.placePieces keeps only modifiers and
 * support blockers / enforcers), so adding or deleting one of those must drop the design tag first.
 */
internal fun volumeRebuiltByDesign(type: VolumeType?) = type == VolumeType.PART || type == VolumeType.NEGATIVE

/**
 * Where the copied (object, copy) pairs are now: deleting or undoing shifts the object indices, so an object is found
 * by what it is (unchanged at its place, unchanged elsewhere, then by name for an edited one). Gone ones are left out.
 */
internal fun pasteItems(copied: List<Pair<SceneObject, Int>>, objects: List<SceneObject>): List<Pair<Int, Int>> = copied.mapNotNull { (was, copy) ->
    val same = objects.filter { it.name == was.name && it.triangles == was.triangles }.ifEmpty { objects.filter { it.name == was.name } }
    val now = same.firstOrNull { it == was } ?: same.firstOrNull { it.copy(index = was.index) == was }
        ?: same.firstOrNull { it.index == was.index } ?: same.firstOrNull()
    now?.takeIf { copy in it.instances.indices }?.let { it.index to copy }
}

class SceneController(private val store: Store, private val presets: PresetController) {
    private val engine = store.engine
    private val resources = store.resources

    private val activePlate get() = store.value.workspace.activePlate
    private val selection get() = store.value.workspace.selection
    private val selectedItems get() = store.value.workspace.selectedItems.map { it.obj to it.instance }

    // --- Selection -------------------------------------------------------------------------------------

    fun selectPlate(plate: Int) = store.update { it.copy(workspace = it.workspace.copy(activePlate = plate)) }

    /** Ignored while the focus room is open: it keeps its object selected until Done. */
    fun select(selection: Selection?) = store.update {
        if (it.workspace.focus != null) it
        else it.copy(workspace = it.workspace.copy(selection = selection, multiSelection = emptyList(), tool = if (selection == null) Tool.None else it.workspace.tool))
    }

    /** Adds every copy of the object to the selection, or removes them (the object list in select mode). */
    fun toggleObject(obj: Int) = store.update { st ->
        val copies = st.workspace.scene.objects.getOrNull(obj)?.instances?.map { Selection(obj, it.index) } ?: return@update st
        st.toggled(copies)
    }

    /** Selects every copy on the active plate. */
    fun selectAll() = store.update { st ->
        st.withSelected(st.workspace.scene.objects.flatMap { o -> o.instances.filter { it.plate == st.workspace.activePlate }.map { Selection(o.index, it.index) } })
    }

    fun setSelectMode(on: Boolean) = store.update { it.copy(workspace = it.workspace.copy(selectMode = on)) }

    /** Adds the copies to the selection, or removes them (the desktop's Shift / Alt rectangle). */
    fun changeSelection(items: List<Selection>, remove: Boolean) = store.update { st ->
        val current = st.workspace.selectedItems.map { it.copy(volume = -1) }
        st.withSelected(if (remove) current - items.toSet() else current + items.filterNot { it in current })
    }

    /** Selects every copy on every plate (Ctrl+Shift+A). */
    fun selectAllPlates() = store.update { st ->
        st.withSelected(st.workspace.scene.objects.flatMap { o -> o.instances.map { Selection(o.index, it.index) } })
    }

    /** Copies kept by Ctrl+C for Ctrl+V. */
    private var clipboard: List<Pair<SceneObject, Int>> = emptyList()

    fun copySelected() {
        val objects = store.value.workspace.scene.objects
        clipboard = selectedItems.mapNotNull { (o, i) -> objects.getOrNull(o)?.let { it to i } }
    }

    /** Ctrl+V: a copy of each copied object, placed next to the others (like Duplicate). */
    fun paste() {
        val items = pasteItems(clipboard, store.value.workspace.scene.objects).ifEmpty { return }
        store.sceneOp(commits = 1) { engine.duplicate(items, 1) }
    }

    /** Arrow keys: moves the selected copies by (dx, dy) mm. */
    fun nudge(dx: Float, dy: Float) = moveSelected(dx, dy)

    /** Page up / down: rotates the selected copy about Z by [degrees]. */
    fun rotateSelected(degrees: Float) {
        val sel = selection ?: return
        val inst = store.value.workspace.scene.objects.getOrNull(sel.obj)?.instances?.getOrNull(sel.instance) ?: return
        store.sceneOp(commits = 1) { engine.setTransform(sel.obj, sel.instance, rotation = inst.rotation.copy(z = inst.rotation.z + degrees)) }
    }

    /** "-" key: removes the selected object's last copy (never the only one). */
    fun removeCopy() {
        val sel = selection ?: return
        val copies = store.value.workspace.scene.objects.getOrNull(sel.obj)?.instances?.size ?: return
        if (copies > 1) store.sceneOp(commits = 1) { engine.deleteInstance(sel.obj, copies - 1) }
    }

    /** Ctrl+wheel while painting: scales the brush within the panel slider's range. */
    fun scaleBrush(factor: Float) {
        (store.value.workspace.tool as? Tool.Sculpt)?.let { t ->
            val sized = t.copy(radius = (t.radius * factor).coerceIn(SCULPT_MIN_MM, SCULPT_MAX_MM))
            rememberSculpt(sized)
            store.update { it.copy(workspace = it.workspace.copy(tool = sized)) }; return
        }
        val tool = (store.value.workspace.tool as? Tool.Paint)?.takeIf { it.shape != "gap" } ?: return
        store.update { it.copy(workspace = it.workspace.copy(tool = tool.copy(radius = (tool.radius * factor).coerceIn(0.5f, 15f)))) }
    }

    // --- Adding objects --------------------------------------------------------------------------------

    fun sampleModels() = resources.sampleModels()

    fun addSample(file: File) = store.sceneOp(store.str(R.string.loading_model)) { engine.loadModels(listOf(file.path), true, activePlate) }

    fun addSvg(uri: Uri, width: Float, depth: Float) = store.sceneOp(store.str(R.string.loading_model)) {
        engine.addSvg(resources.importFile(uri).path, width, depth, activePlate)
    }

    // --- Objects -----------------------------------------------------------------------------------------
    // `commits` below: the edit is that many engine commits and the scene shows all it did, so plates it leaves alone keep
    // their slices (Store.applyScene). Leave it out for anything that changes a mesh, paint or layer heights.

    fun moveSelected(dx: Float, dy: Float): Job? {
        val items = selectedItems.ifEmpty { return null }
        return store.sceneOp(commits = 1) { engine.moveItems(items, dx, dy) }
    }

    /** The selected copies as footprints on the plate (one per copy, volumes folded into their copy). */
    private fun selectedFootprints(): List<Triple<Int, Int, Instance>> {
        val scene = store.value.workspace.scene
        val out = ArrayList<Triple<Int, Int, Instance>>()
        for ((o, i) in selectedItems.distinct()) {
            val inst = scene.objects.getOrNull(o)?.instances?.getOrNull(i) ?: continue
            out.add(Triple(o, i, inst.shown))
        }
        return out
    }

    /** Prepare "Center": the selection as one group, on the middle of its plate (objects may overlap afterwards). */
    fun centerSelected() {
        val items = selectedFootprints().ifEmpty { return }
        val scene = store.value.workspace.scene
        val plate = scene.plates.getOrNull(items.first().third.plate.takeIf { it >= 0 } ?: activePlate) ?: return
        val (lo, hi) = scene.plateBox(plate, store.value.device.setup?.bed)
        val (dx, dy) = AlignMath.center(items.map { Footprint.of(it.third) }, (lo.x + hi.x) / 2, (lo.y + hi.y) / 2)
        if (dx != 0f || dy != 0f) store.sceneOp(commits = 1) { engine.moveItems(items.map { it.first to it.second }, dx, dy) }
    }

    /**
     * Prepare "Align": each selected copy moves to the group's left / centre / right / front / middle / back edge. The room
     * calls fold the moves into one Undo; an open focus room holds the history itself, so there each move stays a step.
     */
    fun alignSelected(kind: AlignKind) {
        val items = selectedFootprints()
        if (items.size < 2) return
        val moves = items.zip(AlignMath.align(items.map { Footprint.of(it.third) }, kind)).filter { (_, d) -> d.first != 0f || d.second != 0f }
        if (moves.isEmpty()) return
        store.sceneOp(commits = moves.size) {
            var scene = store.value.workspace.scene
            val fold = store.value.workspace.focus == null && moves.size > 1
            if (fold) engine.roomBegin()
            try {
                for ((item, d) in moves) scene = engine.moveItems(listOf(item.first to item.second), d.first, d.second)
            } finally {
                // Also after a failed move or a cancel: a history left open would swallow every later step.
                if (fold) withContext(NonCancellable) { scene = engine.roomEnd(); store.applyScene(scene, commits = moves.size) }
            }
            scene
        }
    }

    /** A typed 0 or negative scale would flatten or flip the part, a huge one hang the viewer: keep 0.1 % to 100x. */
    private fun Vec3.sane() = Vec3(x.coerceIn(0.001f, 100f), y.coerceIn(0.001f, 100f), z.coerceIn(0.001f, 100f))

    fun setTransform(offset: Vec3? = null, rotation: Vec3? = null, scale: Vec3? = null, mirror: Vec3? = null) {
        val sel = selection ?: return
        store.sceneOp(commits = 1) { engine.setTransform(sel.obj, sel.instance, offset, rotation, scale?.sane(), mirror) }
    }

    /**
     * Scale by reference: makes the measured length [measured] (mm) come out as [wanted], on the one selected copy, about its
     * centre; [axis] null = the whole copy, else only along that world axis, on which [along] of the length lies. One undo step.
     * The measure points are cleared (they sat on the old size). Returns false (with a message) when refused.
     */
    fun scaleToMeasure(measured: Float, wanted: Float, axis: Int?, along: Float = measured): Boolean {
        val sel = store.value.workspace.selectedItems.singleOrNull() ?: return false
        val inst = store.value.workspace.scene.objects.getOrNull(sel.obj)?.instances?.getOrNull(sel.instance) ?: return false
        val refused = { store.toast(store.str(R.string.measure_make_refused)); false }
        val factor = (if (axis == null) referenceFactor(measured, wanted) else referenceAxisFactor(measured, along, wanted)) ?: return refused()
        val centre = inst.min + inst.size * 0.5f
        val (off, scale) = referenceScale(inst.offset, inst.scale, centre, factor, axis, app.orcaandroid.ui.components.ownAxes(inst.rotation)) ?: return refused()
        setTransform(offset = off, scale = scale)
        // The points sat on the old size: left in place, a second tap would scale again from the stale length.
        store.update { it.copy(workspace = it.workspace.copy(measure = emptyList())) }
        store.toast(store.str(R.string.measure_make_done, "%.3f".format(java.util.Locale.ROOT, factor).trimEnd('0').trimEnd('.')))
        return true
    }

    /** Moves, turns or scales the selected part (or modifier) inside its object. */
    fun setVolumeTransform(offset: Vec3? = null, rotation: Vec3? = null, scale: Vec3? = null) {
        val sel = selection?.takeIf { it.volume >= 0 } ?: return
        store.sceneOp(commits = 1) { engine.setTransform(sel.obj, sel.instance, offset, rotation, scale?.sane(), volume = sel.volume) }
    }

    /** Deletes the selected part, else the selected copy, else the whole object; or all selected copies. */
    fun deleteSelected() {
        val multi = store.value.workspace.multiSelection
        if (multi.isNotEmpty()) {
            store.update { it.copy(workspace = it.workspace.copy(multiSelection = emptyList(), tool = Tool.None)) }
            store.sceneOp(commits = 1) { engine.deleteItems(multi.map { it.obj to it.instance }) }
            return
        }
        val sel = selection ?: return
        val type = store.value.workspace.scene.objects.getOrNull(sel.obj)?.volumes?.firstOrNull { it.index == sel.volume }?.type
        store.update { it.copy(workspace = it.workspace.copy(selection = null, tool = Tool.None)) }
        // The object goes with its last copy. Behind a slice it stays on the screen; deleted a second time meanwhile, it is gone by then
        // and the next one stays.
        if (sel.volume < 0) store.sceneOp(commits = 1) { engine.deleteItems(listOf(sel.obj to sel.instance)) }
        else store.sceneOp { if (volumeRebuiltByDesign(type)) tagged(sel.obj) { engine.deleteVolume(sel.obj, sel.volume) } else engine.deleteVolume(sel.obj, sel.volume) }
    }

    /** Deletes every object, as one undo step. */
    fun deleteAll(): Job? {
        if (store.value.workspace.scene.isEmpty) return null
        store.update { it.copy(workspace = it.workspace.copy(selection = null, multiSelection = emptyList(), tool = Tool.None)) }
        return store.edit {
            store.afterEarlierEdits()
            val all = store.value.workspace.scene.objects.flatMap { o -> o.instances.map { o.index to it.index } }.ifEmpty { return@edit }
            store.applyScene(engine.deleteItems(all), commits = 1)
        }
    }

    /** Opens the cut tool at the middle height of the selected copy. */
    fun startCut() {
        val sel = selection ?: return
        val inst = store.value.workspace.scene.objects.getOrNull(sel.obj)?.instances?.getOrNull(sel.instance)
        setTool(Tool.Cut(inst?.let { it.min.z + it.size.z / 2 } ?: 5f))
    }

    /** Adds copies of every selected copy. */
    fun duplicate(copies: Int) {
        val items = selectedItems.ifEmpty { return }
        store.sceneOp(commits = 1) { engine.duplicate(items, copies) }
    }
    fun arrange(allPlates: Boolean) = store.sceneOp(store.str(R.string.arranging), commits = 1) { engine.arrange(if (allPlates) -1 else activePlate).also { noticeIfUnchanged(it, R.string.already_arranged) } }
    fun autoOrient() = store.sceneOp(store.str(R.string.orienting), commits = 1) { engine.autoOrient(selection?.obj ?: -1).also { noticeIfUnchanged(it, R.string.already_oriented) } }

    /** Toasts [message] when [scene] poses every copy as the current scene does (the operation changed nothing). */
    private fun noticeIfUnchanged(scene: Scene, message: Int) {
        fun poses(s: Scene) = s.objects.map { o -> o.instances.map { listOf(it.plate, it.offset, it.rotation, it.scale, it.mirror) } }
        if (poses(scene) == poses(store.value.workspace.scene)) store.toast(store.str(message))
    }

    /** Applies the fit the notice offered; the object list changed since: checks again instead. */
    fun fitToPrinter(issue: FitIssue) {
        store.update { it.copy(slicing = it.slicing.copy(fitIssue = null)) }
        if (store.value.workspace.scene.objects.getOrNull(issue.obj)?.name != issue.name) { store.checkFit(); return }
        store.sceneOp(store.str(R.string.orienting), commits = 1) { engine.fitToPrinter(issue.obj) }
    }

    fun split(toParts: Boolean) = selection?.let { sel ->
        store.update { it.copy(workspace = it.workspace.copy(selection = if (toParts) sel else null)) }
        store.sceneOp { tagged(sel.obj) { engine.split(sel.obj, toParts) } }
    }

    /** Desktop "Assemble": the selected copies become the parts of one object, each staying in place. */
    fun assemble() {
        val items = selectedItems.takeIf { it.size >= 2 } ?: return
        store.update { it.copy(workspace = it.workspace.copy(selection = null, multiSelection = emptyList(), selectMode = false)) }
        store.sceneOp { engine.assemble(items) }
    }

    /** Union / difference / intersection of two parts of an object (desktop Mesh Boolean gizmo). */
    fun meshBoolean(obj: Int, src: Int, tool: Int, op: String, keepTool: Boolean) {
        store.update { it.copy(workspace = it.workspace.copy(selection = Selection(obj))) }
        meshOp(obj) { engine.meshBoolean(obj, src, tool, op, keepTool) }
    }

    fun simplify(ratio: Float) = selection?.let { sel -> meshOp(sel.obj, store.str(R.string.simplifying)) { engine.simplify(sel.obj, ratio) } }
    fun repair() = selection?.let { sel -> meshOp(sel.obj) { engine.repair(sel.obj) } }
    fun hollow(wall: Float) =
        selection?.let { sel -> meshOp(sel.obj, store.str(R.string.hollowing), engine::cancel) { engine.hollowObject(sel.obj, sel.instance, wall) } }
    fun smoothBlend(radius: Float) =
        selection?.let { sel -> meshOp(sel.obj, store.str(R.string.blending), engine::cancel) { engine.smoothBlend(sel.obj, sel.instance, radius) } }
    fun deform(kind: String, axis: Int, amount: Float) =
        selection?.let { sel -> meshOp(sel.obj, store.str(R.string.deforming)) { engine.deform(sel.obj, sel.instance, kind, axis, amount) } }

    /**
     * Parts and negative volumes are what "Update on plate" replaces (ScadController.placePieces keeps only modifiers and
     * support blockers / enforcers), so adding or deleting one of those must drop the design tag first.
     */
    /** Set by the view model, which owns the builder: see AppViewModel.dropDesignTag. */
    var dropDesignTag: (suspend (Int) -> Boolean)? = null

    /** A design object whose mesh is about to change outside the builder becomes a plain mesh first (true when it did). */
    private suspend fun dropTag(obj: Int) = dropDesignTag?.invoke(obj) == true

    /**
     * Runs [op] after the design tag of [obj] is dropped. When [op] fails or is cancelled the tag step is undone (it is the
     * last step), so a failed operation leaves the object a design.
     */
    private suspend fun <T> tagged(obj: Int, op: suspend () -> T): T {
        val dropped = dropTag(obj)
        try {
            return op()
        } catch (e: Throwable) {
            if (dropped) withContext(NonCancellable) { runCatching { store.applyScene(engine.undo()) } }
            throw e
        }
    }

    /** Runs [op], one step that changes only the meshes of [obj]: plates without a copy of it keep their slice results. */
    private fun meshOp(obj: Int, busy: String? = null, cancel: (() -> Unit)? = null, op: suspend () -> Scene) =
        store.sceneOp(busy, cancel, commits = 1) {
            tagged(obj) { op() }.let { it.copy(samePlates = it.platesWithout(obj)) }
        }

    /** Report of the selected copy's mesh problems (null without a selection); [thickness] is the thin-wall limit in mm. */
    suspend fun meshReport(thickness: Float): String? = selection?.let { sel ->
        val r = store.engine.checkMesh(sel.obj, sel.instance, thickness)
        lastCheck = sel to app.orcaandroid.core.MeshReport.markers(r)
        checkBase = store.value.workspace.scene.objects.getOrNull(sel.obj)?.instances?.getOrNull(sel.instance)
        app.orcaandroid.core.MeshReport.text(r)
    }

    /** The selected copy's thinnest wall within 5 mm (world point midway through it, thickness in mm), or null when there is none. */
    suspend fun thinnestWall(): Pair<Vec3, Float>? {
        val sel = selection ?: return null
        val r = store.engine.checkMesh(sel.obj, sel.instance, 5f)
        val d = r.optDouble("minWall", -1.0).toFloat()
        val p = r.optJSONArray("minWallPoint")
        if (d <= 0f || d >= 5f || p == null || p.length() < 3) return null
        return Vec3(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getDouble(2).toFloat()) to d
    }

    private var lastCheck: Pair<Selection, FloatArray>? = null

    /** The checked copy as it was when the spots were found: the spots follow its moves, and go when it turns or scales. */
    var checkBase: app.orcaandroid.core.Instance? = null
        private set

    /** Problem spots (x, y, z, kind quadruples) of the copy they were found on, drawn in the 3D view until the selection changes. */
    val meshMarkers = kotlinx.coroutines.flow.MutableStateFlow<Pair<Selection, FloatArray>?>(null)

    /** True when the last report found spots to show. */
    val hasMeshMarkers get() = lastCheck?.second?.isNotEmpty() == true

    fun showMeshMarkers() { meshMarkers.value = lastCheck }
    fun clearMeshMarkers() { meshMarkers.value = null }

    fun cut(t: Tool.Cut, keepUpper: Boolean, keepLower: Boolean, flip: Boolean, floatUpper: Boolean) {
        val sel = selection ?: return
        store.update { it.copy(workspace = it.workspace.copy(selection = null, tool = Tool.None)) }
        store.sceneOp(store.str(R.string.cutting)) { tagged(sel.obj) { engine.cut(sel.obj, sel.instance, t.z, keepUpper, keepLower, flip, floatUpper, t.rot, t.dx, t.dy) } }
    }

    /** Adds a modifier, blocker, enforcer or negative volume sized to the selected object. */
    fun addVolume(type: VolumeType, shape: String) = selection?.let { sel ->
        val size = store.value.workspace.selectedObject?.instances?.firstOrNull()?.size ?: Vec3(10f, 10f, 10f)
        val s = maxOf(5f, minOf(size.x, size.y, size.z) / 2)
        store.sceneOp {
            if (volumeRebuiltByDesign(type)) tagged(sel.obj) { engine.addVolume(sel.obj, type, shape, Vec3(s, s, s)) } else engine.addVolume(sel.obj, type, shape, Vec3(s, s, s))
        }
    }

    /** Per-object/part setting (null removes it). */
    fun setObjectSetting(obj: Int, volume: Int, key: String, value: String?): Job {
        val picked = slotsPicked
        return store.sceneOp(commits = 1, after = namesFilament(key)) { engine.setObjectSetting(obj, volume, key, store.value.device.settingNow(key, value, picked)) }
    }

    /** The filament slots the numbers on the screen are of, for [filamentNow] and the like. */
    private val slotsPicked get() = store.value.device.removedSlots

    /** The same setting on every selected object (e.g. the filament of a multi-selection). */
    fun setSelectedObjectsSetting(key: String, value: String?) {
        val objs = store.value.workspace.selectedItems.map { it.obj }.distinct().ifEmpty { return }
        val picked = slotsPicked
        store.sceneOp(commits = 1, after = namesFilament(key)) { engine.setObjectsSetting(objs, key, store.value.device.settingNow(key, value, picked)) }
    }

    fun setRangeSetting(obj: Int, range: Int, key: String, value: String?): Job {
        val picked = slotsPicked
        val scene = store.value.workspace.scene
        return store.sceneOp(commits = 1, after = true) {
            val s = store.value
            engine.setLayerRanges(obj, rangesWith(scene, s.workspace.scene, obj, range, key, s.device.settingNow(key, value, picked, range = true))
                ?: throw ObjectGone("layer range $range of object $obj"))
        }
    }

    fun setLayerRanges(obj: Int, ranges: List<LayerRange>): Job {
        val picked = slotsPicked
        return store.sceneOp(commits = 1, after = true) { engine.setLayerRanges(obj, store.value.device.rangesNow(ranges, picked)) }
    }

    // --- Plates ------------------------------------------------------------------------------------------

    fun addPlate() = store.edit {
        store.applyScene(engine.addPlate(), commits = 1)
        store.update { it.copy(workspace = it.workspace.copy(activePlate = it.workspace.scene.plates.lastIndex)) }
    }

    fun deletePlate(plate: Int) = deletePlates(listOf(plate))

    /** Deletes the plates as one undo step (their objects move off the grid); the active plate stays the same plate. */
    fun deletePlates(plates: Collection<Int>): Job {
        val picked = plateDeletes.moment
        return store.edit {
            store.afterEarlierEdits()
            // Another plate delete (or its undo) may have been on its way: the plates' numbers now. One plate always stays.
            val now = plates.mapNotNull { plateDeletes.now(it, picked) }.distinct()
            val count = store.value.workspace.scene.plates.size
            if (now.isEmpty() || now.size >= count) return@edit
            val scene = engine.deletePlates(now)
            // After the call: it waits behind a running slice, and the user may switch plates meanwhile.
            val active = plateDeletes.deleted(now, count, activePlate)
            store.applyScene(scene)
            showActive(active, scene)
        }
    }

    /** So that the undo and the redo of a plate delete keep the active plate too. */
    private val plateDeletes = PlateDeletes()

    private fun showActive(plate: Int, scene: Scene) = selectPlate(plate.coerceIn(0, scene.plates.lastIndex))

    /** [Store.sceneOp] for an edit of [plate]: [block] gets the number it has once the edits before it are done, and does not run when one deleted it. */
    private fun plateOp(plate: Int, block: suspend (Int) -> Scene): Job {
        val picked = plateDeletes.moment
        return store.edit {
            store.afterEarlierEdits()
            store.applyScene(block(plateDeletes.now(plate, picked) ?: return@edit), commits = 1)
        }
    }

    /**
     * Sets the plate's type. It also becomes the default for new plates until the user picks another
     * (user, 2026-10-13); other plates that followed the old default keep it.
     */
    fun setPlateBedType(picked: Int, bedType: String) = plateOp(picked) { plate ->
        val s = store.value
        val old = s.device.setup?.defaultBedType.orEmpty()
        if (bedType.isNotEmpty() && old.isNotEmpty() && bedType != old)
            s.workspace.scene.plates.filter { it.index != plate && it.bedType.isEmpty() }.forEach { engine.setPlateBedType(it.index, old) }
        if (bedType.isNotEmpty()) presets.rememberBedType(bedType)
        engine.setPlateBedType(plate, bedType)
    }
    fun setLayerGcodes(plate: Int, items: List<LayerGcode>): Job {
        val picked = slotsPicked
        return plateOp(plate) { engine.setLayerGcodes(it, store.value.device.gcodesNow(items, picked)) }
    }
    /** Places [plate]'s prime tower at [pos] (printer coordinates of its lower left corner), or back to automatic with null. */
    fun setWipeTower(plate: Int, pos: Pair<Float, Float>?) = plateOp(plate) { now -> engine.setWipeTower(now, pos?.let { towerSpot(now, it) }) }

    /** [pos] kept on the printer's bed ([TowerPlace.asked]). */
    internal fun towerSpot(plate: Int, pos: Pair<Float, Float>): Pair<Float, Float> {
        val s = store.value
        return TowerPlace.asked(pos, s.workspace.scene.plates.getOrNull(plate)?.tower, s.device.setup?.bed ?: return pos)
    }

    /** "Set position": the tower stays where it is shown and its place becomes fixed; without one, a place on the bed. */
    fun fixWipeTower(plate: Int) {
        val s = store.value
        setWipeTower(plate, TowerPlace.start(s.workspace.scene.plates.getOrNull(plate)?.tower, s.device.setup?.bed ?: FloatArray(0)))
    }

    /** Plates an undo/redo or MCP `preview_set` asks the view to bring on screen (the viewport frames it unless it is already in view). */
    val revealPlate = kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 4)

    /** What stands on each plate: object names with their copies' places, to tell which plates an undo/redo changed. */
    private fun plateContents(scene: Scene): Map<Int, List<String>> = scene.objects
        .flatMap { o -> o.instances.map { it.plate to "${o.name}@${it.offset.x},${it.offset.y},${it.offset.z}" } }
        .groupBy({ it.first }, { it.second }).mapValues { it.value.sorted() }

    /** After an undo/redo: when it changed another plate and left the active one alone, that plate becomes active and is shown. */
    private fun revealChanged(old: Scene, new: Scene) {
        val a = plateContents(old)
        val b = plateContents(new)
        val active = activePlate
        if (a[active] != b[active]) return
        val plate = (a.keys + b.keys).filter { it >= 0 && a[it] != b[it] && b[it] != null }.minOrNull() ?: return
        selectPlate(plate)
        revealPlate.tryEmit(plate)
    }

    fun undo() = store.edit {
        // The picked region's applied marks would no longer match the model.
        regionPick.value = null
        val could = store.value.workspace.scene.canUndo
        val old = store.value.workspace.scene
        var scene = engine.undo()
        // The shape builder's own plate goes with the placement it was added for.
        val added = store.addedPlate?.takeIf { it.placementUndone(old, scene) }
        if (added != null) {
            val without = engine.undo()
            added.undone = added.isGone(without)
            // Another step came between (the user's plates changed): that one stays.
            scene = if (added.undone) without else engine.redo()
        }
        // Two steps at once: no scene tells what both did.
        store.applyScene(scene, commits = if (added == null) 1 else 0)
        if (could) store.toast(store.str(R.string.undone))
        // An undone plate delete gets its active plate back: that is the plate to show, nothing to reveal.
        val active = if (added?.undone == true) added.activeBefore else plateDeletes.undone(old.plates.size, scene.plates.size)
        if (active != null) showActive(active, scene) else revealChanged(old, scene)
        if (store.value.workspace.calibration != null && !scene.calibrationActive)
            store.update { it.copy(workspace = it.workspace.copy(calibration = null, projectName = it.workspace.nameBeforeCalibration)) }
        if (store.value.workspace.tool == Tool.LayerHeight) readLayerProfile()
    }
    fun redo() = store.edit {
        val could = store.value.workspace.scene.canRedo
        val old = store.value.workspace.scene
        var scene = engine.redo()
        var commits = 1
        // The shape builder's own plate comes back with the placement ([undo]).
        store.addedPlate?.takeIf { it.plateRedone(scene) }?.let {
            scene = engine.redo()
            commits = 0 // two steps at once, as in [undo]
            it.undone = false
        }
        // Before the scene is adopted, which moves the active plate off a place that is gone.
        val active = plateDeletes.redone(old.plates.size, scene.plates.size, activePlate)
        store.applyScene(scene, commits = commits)
        if (could) store.toast(store.str(R.string.redone))
        // After the scene is adopted: the view then knows the plates, and the active plate is the one the scene left.
        if (active != null) showActive(active, scene) else revealChanged(old, scene)
        if (store.value.workspace.tool == Tool.LayerHeight) readLayerProfile()
    }

    /** Fills the process's flushing matrix from the filament colours (like the desktop's auto-calc). */
    fun autoFlushMatrix() = store.launch {
        presets.syncSelection()
        val m = engine.flushMatrix()
        presets.setOption(PresetType.PRINT, "flush_volumes_matrix", m.joinToString(",") { it.toInt().toString() })
    }

    // --- 3D tools ----------------------------------------------------------------------------------------

    /** The paint tool each kind was last left with (session-only), for [openPaint]. */
    private val lastPaint = HashMap<String, Tool.Paint>()

    /** Opens paint [kind] as it was last left (PaintMode.reopened). */
    fun openPaint(kind: String, state: Int) = setTool(PaintMode.reopened(lastPaint[kind], kind, state))

    /** Reshape (Sculpt) with the brush and radius used last; the first use is Grab, 30 mm. */
    fun openReshape() = setTool(Tool.Sculpt(brush = store.settings.sculptBrush, radius = store.settings.sculptRadius.coerceIn(SCULPT_MIN_MM, SCULPT_MAX_MM)))

    private fun rememberSculpt(t: Tool.Sculpt) {
        store.settings.sculptBrush = t.brush
        store.settings.sculptRadius = t.radius
    }

    /** Design -> mesh without a question (a plain wrap loses nothing); set by the view model, which owns the builder. */
    var freezeObject: (suspend (Int) -> Unit)? = null

    /**
     * Sculpt and Edit mesh change the surface directly, and the next builder render would overwrite that (U-05): on a design
     * object they first ask "Keep as a fixed shape?" (a plain wrap of a mesh is frozen without asking). Setting on or off alike.
     */
    private suspend fun freezeGuard(tool: Tool): Boolean {
        if (tool !is Tool.Sculpt && tool !is Tool.MeshEdit) return true
        val w = store.value.workspace
        val index = w.focus?.obj?.takeIf { it >= 0 } ?: w.selection?.obj ?: return true
        val obj = w.scene.objects.getOrNull(index) ?: return true
        if (roomKind(obj) != RoomKind.DESIGN) return true
        if (ScadDesign.of(obj)?.shapes?.isPlainWrap() == true) { freezeObject?.invoke(index); return true }
        store.update { it.copy(workspace = it.workspace.copy(freezeAsk = FreezeAsk(index, obj.name, tool))) }
        return false
    }

    fun setTool(tool: Tool) = store.launch {
        // Feature levels: a tool the level hides cannot be opened (keys, menus, shortcuts); before the freeze question.
        if (!store.value.shows(tool)) return@launch
        // Sculpt and Edit mesh send engine calls at once: a running slice is stopped first, not waited for. Before the
        // freeze question too: its answer queues setObjectModule on the engine thread, behind a running slice.
        val entering = (tool is Tool.Sculpt || tool is Tool.MeshEdit) && store.value.workspace.tool::class != tool::class
        if (entering && !store.stopSliceForEdit()) return@launch
        if (!freezeGuard(tool)) return@launch
        val old = store.value.workspace.tool as? Tool.Paint
        old?.let { lastPaint[it.kind] = it }
        if (tool is Tool.Sculpt) rememberSculpt(tool)
        measureGrabbed = false; measureGrabPoint = null; measureMoved = false
        // Before the tool shows: its curve may still be of the object it was open on last.
        if (tool == Tool.LayerHeight) profileOf = selection?.obj
        store.update { it.copy(workspace = it.workspace.withTool(tool).run { if (tool is Tool.BrimEars) this else copy(brimEars = null) }.run { if (tool == Tool.LayerHeight) copy(layerProfile = null) else this }) }
        if (tool !is Tool.Paint || tool.shape != "regions" || tool.kind != old?.kind) regionPick.value = null
        if (tool is Tool.Paint && old != null && tool.kind == old.kind && tool.shape == old.shape && (tool.shape == "fill" || tool.shape == "regions")
            && (tool.edgeAngle != old.edgeAngle || tool.overColours != old.overColours)) refillLast()
        if (tool == Tool.LayerHeight) readLayerProfile()
        if (tool !is Tool.MeshEdit) meshEditSel.value = null
    }

    /**
     * Handles a tap on the 3D view according to the current tool. [additive] (Ctrl/Shift held) or
     * select mode adds the tapped copy to the selection or removes it. [section] = the section view's
     * plane: what it cuts away can't be picked. [bed]: where the ray meets a plate's bed (measure: placed there when no part is hit).
     */
    fun onViewTap(origin: Vec3, dir: Vec3, additive: Boolean = false, part: Boolean = false, section: FloatArray? = null, emptyPlate: Int? = null,
                  pxSize: ((Vec3) -> Float)? = null, around: List<Pair<Vec3, Vec3>> = emptyList(), bed: Vec3? = null) = store.launch {
        // Measure: Alt held (or Snap off) takes the bare hit.
        val hit = if ((store.value.workspace.tool == Tool.Measure || store.value.workspace.tool is Tool.Cut) && pxSize != null)
            measurePick(origin, dir, section, pxSize, around, store.value.workspace.measureSnap && !part)
            else pick(origin, dir, section)
        if (hit == null && emptyPlate != null && store.value.workspace.tool == Tool.None && store.value.workspace.focus == null) {
            selectPlate(emptyPlate)
            return@launch
        }
        when (store.value.workspace.tool) {
            Tool.LayOnFace -> if (hit != null) {
                store.applyScene(engine.layOnFace(hit.obj, hit.instance, hit.normal))
                store.update { it.withSelected(listOf(Selection(hit.obj, hit.instance))).run { copy(workspace = workspace.copy(tool = Tool.None)) } }
            }
            Tool.Measure -> (hit?.let { MeasurePoint.of(it) } ?: bed?.let { MeasurePoint.bed(it) })?.let { m ->
                store.update { st -> st.copy(workspace = st.workspace.copy(measure = (st.workspace.measure + m).takeLast(2), measureShiftPlaced = st.workspace.measureShift)) }
            }
            // Cut: a tap on the cut copy moves the plane through the snapped spot (a hole's rim: its centre), keeping its tilt.
            is Tool.Cut -> if (hit != null && !additive && !part && hit.obj == selection?.obj && hit.instance == selection?.instance) cutThrough(hit, false)
                else store.update { st -> if (hit == null) st else st.withSelected(listOf(Selection(hit.obj, hit.instance))) }
            is Tool.BrimEars -> if (hit != null && (hit.obj != selection?.obj || hit.instance != selection?.instance))
                store.update { st -> st.withSelected(listOf(Selection(hit.obj, hit.instance))) }
                else brimEarTap(hit?.point, bed, (hit?.point ?: bed)?.let { at -> pxSize?.invoke(at) }?.times(BRIM_EAR_TOUCH_PX) ?: 0f)
            else -> store.update { st ->
                when {
                    // Alt+click: the part under the pointer, as on the desktop.
                    part && hit != null -> st.withSelected(listOf(Selection(hit.obj, hit.instance, hit.volume)))
                    additive || st.workspace.selectMode -> if (hit == null) st else st.toggled(listOf(Selection(hit.obj, hit.instance)))
                    else -> st.withSelected(listOfNotNull(hit?.let { Selection(it.obj, it.instance) }))
                }
            }
        }
    }

    /** Whether the ray first hits a copy in the selection: the bounding-box test of a drag start is only a pre-check. */
    fun checkDragStart(origin: Vec3, dir: Vec3, section: FloatArray?, result: (Boolean) -> Unit) {
        store.launch {
            val hit = pick(origin, dir, section)
            result(hit != null && store.value.workspace.selectedItems.any { it.obj == hit.obj && it.instance == hit.instance })
        }
    }

    /** A drag began on a prime tower's box at [entry]: [result] gets false when an object is hit nearer than the box. */
    fun checkTowerStart(origin: Vec3, dir: Vec3, entry: Vec3, section: FloatArray?, result: (Boolean) -> Unit) {
        store.launch {
            val hit = pick(origin, dir, section)
            result(hit == null || (hit.point - origin).length() >= (entry - origin).length() - 0.5f)
        }
    }

    /** The copy under the ray, as (object, copy, box min, box max), or null; [result] runs on the engine's coroutine. */
    fun copyAt(origin: Vec3, dir: Vec3, section: FloatArray?, result: (Pair<Int, Int>?, Vec3, Vec3) -> Unit) {
        store.launch {
            val hit = pick(origin, dir, section)
            val copy = hit?.let { store.value.workspace.scene.objects.getOrNull(it.obj)?.instances?.getOrNull(it.instance) }
            if (hit == null || copy == null) result(null, Vec3.ZERO, Vec3.ZERO)
            else result(hit.obj to hit.instance, copy.min, copy.min + copy.size)
        }
    }

    /** Right click / long press on the 3D view: selects what lies there (or nothing), then opens the menu at (x, y). */
    fun openContextMenu(origin: Vec3, dir: Vec3, x: Float, y: Float, section: FloatArray? = null) = store.launch {
        if (store.value.chrome.screen != Screen.PREPARE) return@launch
        val hit = pick(origin, dir, section)
        store.update { st ->
            // On a copy of the multi-selection the menu acts on all of them, as on the desktop.
            val inMulti = hit != null && st.workspace.multiSelection.any { it.obj == hit.obj && it.instance == hit.instance }
            (if (inMulti) st else st.withSelected(listOfNotNull(hit?.let { Selection(it.obj, it.instance) }))).run { copy(workspace = workspace.copy(contextMenu = x to y)) }
        }
    }

    /**
     * Cut tool, long press: on the cut copy the plane turns parallel to the pressed face (facing up) and goes through the spot;
     * anywhere else the context menu opens as usual.
     */
    fun cutAlignAt(origin: Vec3, dir: Vec3, x: Float, y: Float, section: FloatArray?) = store.launch {
        val hit = pick(origin, dir, section)
        if (hit != null && hit.obj == selection?.obj && hit.instance == selection?.instance) cutThrough(hit, true)
        else openContextMenu(origin, dir, x, y, section)
    }

    /** Puts the cut plane through [hit] ([align]: parallel to its face first): by its height, or an upright plane by its sideways shift. */
    private fun cutThrough(hit: PickHit, align: Boolean) {
        val t = store.value.workspace.tool as? Tool.Cut ?: return
        val inst = store.value.workspace.scene.objects.getOrNull(hit.obj)?.instances?.getOrNull(hit.instance) ?: return
        val rot = if (align) CutPlane.rotFacing(hit.normal) else t.rot
        val p = if (align) hit.point else MeasurePoint.of(hit).point
        val cx = inst.min.x + inst.size.x / 2
        val cy = inst.min.y + inst.size.y / 2
        val z = CutPlane.heightThrough(cx + t.dx, cy + t.dy, rot, p)
        val next = if (z != null) t.copy(z = z, rot = rot, placing = false)
            else CutPlane.shiftThrough(cx, cy, rot, p).let { (dx, dy) -> t.copy(z = inst.min.z + inst.size.z / 2, rot = rot, placing = false, dx = dx, dy = dy) }
        store.update { it.copy(workspace = it.workspace.copy(tool = next)) }
    }

    fun closeContextMenu() = store.update { it.copy(workspace = it.workspace.copy(contextMenu = null)) }

    /** Opens the menu at (x, y) without picking (Reshape: the selection is the part being shaped). */
    fun openMenuAt(x: Float, y: Float) = store.update { it.copy(workspace = it.workspace.copy(contextMenu = x to y)) }

    /** The Prepare panel's details page for the selection (Details... in the context menu); it closes itself when nothing is selected. */
    fun openDetails() = store.update { it.copy(workspace = it.workspace.copy(detailsOpen = true)) }
    fun closeDetails() = store.update { if (it.workspace.detailsOpen) it.copy(workspace = it.workspace.copy(detailsOpen = false)) else it }

    fun setMeasureSnap(on: Boolean) = store.update { it.copy(workspace = it.workspace.copy(measureSnap = on)) }
    fun setMeasureAxes(on: Boolean) = store.update { it.copy(workspace = it.workspace.copy(measureAxes = on)) }
    fun setMeasureSteps(on: Boolean) = store.update { it.copy(workspace = it.workspace.copy(measureSteps = on)) }
    fun setMeasureSteer(on: Boolean) = store.update { it.copy(workspace = it.workspace.copy(measureSteer = on)) }
    fun setOverhangView(on: Boolean, drag: Float? = null) = store.update { it.copy(workspace = it.workspace.copy(overhangView = on, overhangDrag = drag)) }
    fun setMeasureShift(held: Boolean) { if (store.value.workspace.measureShift != held) store.update { it.copy(workspace = it.workspace.copy(measureShift = held)) } }

    /** Turns corner resizing of the lone selected copy on, or off when it is already on. */
    fun toggleResize() = store.update {
        val one = it.workspace.selectedItems.singleOrNull()
        it.copy(workspace = it.workspace.copy(resizeFor = if (it.workspace.resizeFor != null && it.workspace.resizeFor == one) null else one, rotateFor = null))
    }

    /** Turns the rotate gizmo on the lone selected copy on, or off when it is already on (resizing goes off). */
    fun toggleRotate() = store.update {
        val one = it.workspace.selectedItems.singleOrNull()
        it.copy(workspace = it.workspace.copy(rotateFor = if (it.workspace.rotateFor != null && it.workspace.rotateFor == one) null else one, resizeFor = null))
    }

    fun openAddDialog(name: String?) = store.update { it.copy(workspace = it.workspace.copy(addDialog = name)) }

    /** The first hit along the ray that the section view [section] leaves visible. */
    private suspend fun pick(origin: Vec3, dir: Vec3, section: FloatArray?, snap: Double = 0.0, release: Double = 0.0, stick: Vec3? = null,
                             seed: Pair<Vec3, Vec3>? = null): PickHit? {
        if (section == null) return engine.pick(origin, dir, snap = snap, release = release, stick = stick, seed = seed)
        val start = SectionView.rayStart(section, origin, dir) ?: return null
        val seedStart = seed?.let { (o, d) -> SectionView.rayStart(section, o, d)?.let { it to d } }
        return engine.pick(start, dir, snap = snap, release = release, stick = stick, seed = seedStart)?.takeIf { SectionView.kept(section, it.point) }
    }

    /**
     * The measure tool's point: the hit, moved to a corner or sharp edge within [SNAP_PX] screen pixels of it ([snapOn] false: the bare hit).
     * Aimed just off the model, [around] (rays on a ring round the aim, [SNAP_RELEASE] x [SNAP_PX] wide) still find the edge. [sticky] (the loupe moving):
     * the last catch holds out to [SNAP_RELEASE] times that distance.
     */
    private suspend fun measurePick(origin: Vec3, dir: Vec3, section: FloatArray?, pxSize: (Vec3) -> Float, around: List<Pair<Vec3, Vec3>>,
                                    snapOn: Boolean = true, sticky: Boolean = false): PickHit? {
        if (!snapOn) return pick(origin, dir, section)
        val hit = pick(origin, dir, section)
        val seed = if (hit != null) null else around.mapNotNull { r -> pick(r.first, r.second, section)?.let { r to it.point } }
            .minByOrNull { (_, p) -> (p - origin).let { v -> (v - dir * v.dot(dir)).length() } }
        val mm = pxSize(hit?.point ?: seed?.second ?: return null) * SNAP_PX
        val stick = if (sticky) measureStick else null
        val snapped = pick(origin, dir, section, snap = mm.toDouble(), release = (mm * SNAP_RELEASE).toDouble(), stick = stick, seed = seed?.first)
        if (sticky) measureStick = snapped?.takeIf { it.snap != null }?.point
        // Aimed off the model, only a caught corner or edge counts: the face the seed found is not under the aim (the bed is).
        if (hit == null && snapped?.snap == null) return null
        return snapped ?: hit
    }

    /** The loupe's last snap (corner or edge point), which holds while the aim stays near it. */
    @Volatile private var measureStick: Vec3? = null
    @Volatile private var loupeActive = false

    /**
     * Measure tool, touch and hold (or a mouse / pen hovering): the dot follows the aim (x, y) and snaps to corners and sharp
     * edges; lifting (a click) places it. [phase] 0 = down, 1 = move, 2 = up (places), 3 = cancel, 4 = hover (shows only).
     * [grab] (down only): the placed point under the pointer, picked up to be placed again. [bed]: where the aim meets a
     * plate's bed (used when no part is hit). Returns the pick's job (the view sends a move's next aim once it is done).
     */
    fun measureLoupe(origin: Vec3, dir: Vec3, x: Float, y: Float, phase: Int, section: FloatArray?, pxSize: (Vec3) -> Float,
                     around: List<Pair<Vec3, Vec3>>, grab: Int? = null, bed: Vec3? = null, slop: Float = 16f): kotlinx.coroutines.Job {
        // A hover's first move, or a click with no hover before it (a pen without hover), starts fresh.
        if (phase == 0 || (phase == 4 || phase == 2) && !loupeActive) measureStick = null
        if (phase == 0 || phase == 4) loupeActive = true
        else if (phase == 2 || phase == 3) loupeActive = false
        // A picked-up point is selected again where it lands; a new point or a cancel leaves nothing selected.
        if (phase == 0) { measureGrabbed = grab != null; measureMoved = false; measureDownX = x; measureDownY = y; measureGrabPoint = grab?.let { store.value.workspace.measure.getOrNull(it) } }
        if (phase == 1 && !measureMoved) measureMoved = pastSlop(measureDownX, measureDownY, x, y, slop)
        val reselect = phase == 2 && measureGrabbed
        // A click on a picked-up point (no drag) puts it back as it was: re-picking its spot can miss (a ring's centre lies over a hole).
        val back = grabbedBack(reselect, measureMoved, measureGrabPoint)
        if (phase == 2 || phase == 3) { measureGrabbed = false; measureGrabPoint = null }
        return store.launch {
            if (phase == 0 && grab != null) store.update { st -> st.copy(workspace = st.workspace.copy(measure = st.workspace.measure.filterIndexed { i, _ -> i != grab })) }
            if (phase == 3) { store.update { it.copy(workspace = it.workspace.copy(loupe = null, measureActive = null)) }; return@launch }
            val hit = measurePick(origin, dir, section, pxSize, around, store.value.workspace.measureSnap, sticky = true)
            if (app.orcaandroid.BuildConfig.DEBUG)
                android.util.Log.d("SNAPDBG", "phase $phase snap ${hit?.snap} feature ${hit?.feature?.kind} d ${hit?.feature?.diameter} at ${hit?.point}")
            if (phase == 2) {
                val m = back ?: hit?.let { MeasurePoint.of(it) } ?: bed?.let { MeasurePoint.bed(it) }
                store.update { st ->
                    val placed = if (m != null) (st.workspace.measure + m).takeLast(2) else st.workspace.measure
                    st.copy(workspace = st.workspace.copy(loupe = null, measure = placed, measureActive = if (reselect && m != null) placed.lastIndex else null, measureShiftPlaced = if (m != null) st.workspace.measureShift else st.workspace.measureShiftPlaced))
                }
            } else if (loupeActive) {
                val l = if (hit == null && bed != null) Loupe(x, y, bed, null, app.orcaandroid.core.SnapFeature("bed", FloatArray(0), null), MeasurePoint.bed(bed))
                    else Loupe(x, y, hit?.point, hit?.snap, hit?.feature, hit?.let { MeasurePoint.of(it) })
                store.update { it.copy(workspace = it.workspace.copy(loupe = l)) }
            }
        }
    }

    /** Measure: the loupe began on a placed point (picked up). */
    private var measureGrabbed = false
    private var measureMoved = false
    private var measureDownX = 0f
    private var measureDownY = 0f
    private var measureGrabPoint: MeasurePoint? = null

    /** Measure: selects placed point [index] (null = none; the point stays where it is). */
    fun measureSelect(index: Int?) = store.update { it.copy(workspace = it.workspace.copy(measureActive = index?.takeIf { i -> i in it.workspace.measure.indices })) }

    private val paintLock = Mutex()
    private class PaintSample(val origin: Vec3, val dir: Vec3, val camera: Vec3, val newStroke: Boolean, val section: FloatArray?, val pressure: Float,
                              val tool: Tool.Paint, val slots: List<Int>?)
    private val pendingPaint = ArrayDeque<PaintSample>()
    /** A stroke began but none of its samples hit yet: its first hit takes the undo snapshot. Guarded by [paintLock]. */
    private var strokePending = false
    /** The stroke's last sample hit the model: the next hit joins it (a miss breaks the line, as on the desktop). */
    private var paintLastHit = false
    /** Hold-to-preview fill: this stroke's fill is on the model (native FillPreview). Guarded by [paintLock]. */
    private var fillShown = false

    /**
     * Paint sample from the 3D view; samples are queued and applied in order on the engine thread. Every sample that
     * queued up while the engine painted goes into the next engine call together (up to the next stroke's start):
     * one paint per sample fell further and further behind the finger, since each pass rebuilds the whole paint mesh
     * (user r314).
     */
    fun paintAt(origin: Vec3, dir: Vec3, camera: Vec3, newStroke: Boolean, section: FloatArray? = null, pressure: Float = 1f) {
        val tool = (store.value.workspace.tool as? Tool.Paint)?.takeIf { it.shape != "gap" } ?: return
        if (PaintMode.needsFilament(tool.kind, store.value.device.filaments.size)) {
            if (newStroke) store.toast(store.str(R.string.paint_needs_filament))
            return
        }
        if (newStroke) paintDown = true
        synchronized(pendingPaint) { pendingPaint.addLast(PaintSample(origin, dir, camera, newStroke, section, pressure, tool, slotsPicked)) }
        if (paintLock.isLocked) return
        store.launch {
            paintLock.withLock {
                while (true) {
                    val batch = synchronized(pendingPaint) {
                        val out = mutableListOf<PaintSample>()
                        while (pendingPaint.isNotEmpty() && (out.isEmpty() || !pendingPaint.first().newStroke)) out += pendingPaint.removeFirst()
                        out
                    }
                    if (batch.isEmpty()) break
                    // The brush of this stroke: another one may be picked already while the engine catches up.
                    val tool = batch.first().let { store.value.device.brushNow(it.tool, it.slots) }
                    if (batch.first().newStroke) { strokePending = true; fillShown = false }
                    if (tool.shape == "pick") {
                        // Eyedropper: the state under the finger becomes the brush's, then the previous shape is back.
                        // Unpainted colour = the part's own filament.
                        val last = batch.last()
                        val hit = pick(last.origin, last.dir, last.section) ?: continue
                        val (picked, base) = engine.paintStateAt(hit, tool.kind)
                        val s = if (picked == 0 && tool.kind == "color") base.coerceAtLeast(1) else picked
                        (store.value.workspace.tool as? Tool.Paint)?.let { t -> store.update { it.copy(workspace = it.workspace.copy(tool = t.copy(state = s, shape = t.back))) } }
                        synchronized(pendingPaint) { pendingPaint.clear() }
                        strokePending = false
                        continue
                    }
                    if (tool.shape == "fill" || tool.shape == "regions") {
                        // Hold-to-preview fill: the fill follows the finger (only its latest position counts) and stays
                        // when it lifts; sliding off the model drops it. Back on the model = a new fill.
                        val last = batch.last()
                        val hit = pick(last.origin, last.dir, last.section)
                        if (hit == null) {
                            if (fillShown) store.applyScene(engine.paintFillCancel())
                            fillShown = false
                            regionPick.value = null
                        } else {
                            store.applyScene(fill(tool, hit, last.camera, last.section, !fillShown))
                            lastFill = Triple(hit, last.camera, last.section)
                            fillShown = true
                            regionPick.value = if (tool.shape == "regions")
                                RegionPick(hit, last.camera, last.section, tool.edgeAngle, mapOf(tool.kind to tool.state)) else null
                        }
                        strokePending = false
                        continue
                    }
                    val hits = mutableListOf<PickHit>()
                    val joins = mutableListOf<Boolean>()
                    for (s in batch) {
                        if (s.newStroke) paintLastHit = false
                        val hit = pick(s.origin, s.dir, s.section)
                        if (hit != null) { hits += hit; joins += paintLastHit }
                        paintLastHit = hit != null
                    }
                    if (hits.isEmpty()) continue
                    if (paintDown && brushRing(tool)) sculptCursor.value = hits.last().let { it.point to it.normal }
                    val last = batch.last()
                    // Pen pressure sizes round brushes (mean over the batch; a light touch still paints at 15 %).
                    val radius = if (tool.shape == "sphere" || tool.shape == "circle") tool.radius * (0.15f + 0.85f * batch.map { it.pressure }.average().toFloat()) else tool.radius
                    store.applyScene(engine.paint(hits, last.camera, radius, tool.kind, tool.state, strokePending, last.section, joins, tool.edgeAngle,
                        tool.shape, tool.height, tool.overhang, tool.guardZ.takeIf { tool.guardOn }, locked = tool.locked))
                    strokePending = false
                }
            }
        }
    }

    /** The last fill's seed (hit, camera, section): a crease angle change redoes that fill from it while it is the live preview. */
    private var lastFill: Triple<PickHit, Vec3, FloatArray?>? = null
    private var refillJob: Job? = null
    private var refillWanted = false

    private suspend fun fill(tool: Tool.Paint, hit: PickHit, camera: Vec3, section: FloatArray?, newStroke: Boolean, refill: Boolean = false) =
        engine.paint(listOf(hit), camera, tool.radius, tool.kind, tool.state, newStroke, section, listOf(false), tool.edgeAngle, "fill", tool.height,
            tool.overhang, tool.guardZ.takeIf { tool.guardOn }, tool.overColours || tool.shape == "regions", tool.locked, refill)

    /**
     * Mask as explanation (interaction plan step 7): the crease angle (or "Fill over colours") changed, so the last fill grows or shrinks
     * live from the same seed. The engine skips it once another edit came after the fill. Slider moves are conflated: only the newest runs.
     */
    private fun refillLast() {
        synchronized(pendingPaint) {
            refillWanted = true
            if (refillJob != null) return
            refillJob = store.launch {
                while (true) {
                    val go = synchronized(pendingPaint) { refillWanted.also { refillWanted = false; if (!it) refillJob = null } }
                    if (!go) break
                    paintLock.withLock {
                        // Not live (another region edit came after it): the region it showed no longer matches the angle.
                        val f = lastFill ?: run { regionPick.value = null; return@withLock }
                        val tool = (store.value.workspace.tool as? Tool.Paint)?.takeIf { it.shape == "fill" || it.shape == "regions" } ?: return@withLock
                        runCatching { fill(tool, f.first, f.second, f.third, newStroke = false, refill = true) }.getOrNull()?.let { store.applyScene(it) }
                        regionPick.value = regionPick.value?.let { RegionPick(it.hit, it.camera, it.section, tool.edgeAngle, it.applied) }
                    }
                }
            }
        }
    }

    /**
     * Per-region edits (interaction plan step 8b): the last Regions tap's seed, its crease angle and what was put on it (kind -> state).
     * A Regions fill ignores existing paint, so a fill from the same seed covers the same faces in any paint kind.
     */
    class RegionPick(val hit: PickHit, val camera: Vec3, val section: FloatArray?, val edgeAngle: Float, val applied: Map<String, Int>)
    val regionPick = kotlinx.coroutines.flow.MutableStateFlow<RegionPick?>(null)

    /** Paints the picked region with [kind] / [state] (0 = clears that kind there); one undo step each. */
    fun paintRegion(kind: String, state: Int): Job {
        val slots = slotsPicked
        return store.launch {
            if (state > 0 && PaintMode.needsFilament(kind, store.value.device.filaments.size)) return@launch store.toast(store.str(R.string.paint_needs_filament))
            store.afterEarlierEdits()
            paintRegionNow(kind, if (kind == "color") store.value.device.filamentNow(state, slots) ?: return@launch else state)
        }
    }

    private suspend fun paintRegionNow(kind: String, state: Int) {
        paintLock.withLock {
            val r = regionPick.value ?: return@withLock
            val tool = store.value.workspace.tool as? Tool.Paint ?: return@withLock
            runCatching {
                engine.paint(listOf(r.hit), r.camera, tool.radius, kind, state, true, r.section, listOf(false), r.edgeAngle, "fill", tool.height, 0f,
                    tool.guardZ.takeIf { tool.guardOn }, true, if (kind == "color") tool.locked else 0)
            }.getOrNull()?.let { store.applyScene(it) } ?: return@withLock
            // The live fill is now this one: a crease change would redo it with the tool's kind and state, so it no longer refills.
            lastFill = null
            regionPick.value = RegionPick(r.hit, r.camera, r.section, r.edgeAngle, r.applied + (kind to state))
        }
    }

    /**
     * Per-region geometry edits (step 8b slice 2): "smooth" = [amount] Taubin iterations on the picked region, border pinned (same faces,
     * so the pick and its painting stay); "modifier" = a modifier volume [amount] mm into the part under the region. One undo step each.
     */
    fun editRegion(op: String, amount: Float) = store.launch(busy = store.str(R.string.region_working)) {
        paintLock.withLock {
            val r = regionPick.value ?: return@withLock
            dropTag(r.hit.obj)
            store.applyScene(engine.regionEdit(r.hit.obj, r.hit.instance, r.hit.volume, r.hit.facet, r.edgeAngle, op, amount))
            // A crease change must not redo the fill over the edited mesh.
            lastFill = null
        }
    }

    /** The paint brush ring (in [sculptCursor]): a finger or button is down painting, so the stroke's hits move it, not the hover. */
    @Volatile private var paintDown = false
    /** The latest paint hover ray (and section) not yet probed; only the newest counts. Guarded by [pendingPaint]. */
    private var paintHoverRay: Pair<Pair<Vec3, Vec3>, FloatArray?>? = null
    private var paintHoverJob: Job? = null

    /** Brushes with a size show their ring on the surface (interaction plan step 7). */
    private fun brushRing(tool: Tool?) = tool is Tool.Paint && (tool.shape == "sphere" || tool.shape == "circle")

    /** A paint stroke ended: the ring goes until the next hover or stroke. */
    fun paintEnd() {
        if (store.value.workspace.tool !is Tool.Paint) return
        paintDown = false
        sculptCursor.value = null
    }

    /** A mouse or pen hovers along this ray (null: it left the view): the paint brush ring follows the surface under it. */
    fun paintHover(ray: Pair<Vec3, Vec3>?, section: FloatArray?) {
        if (!brushRing(store.value.workspace.tool)) return
        synchronized(pendingPaint) {
            paintHoverRay = ray?.let { it to section }
            if (ray == null) { sculptCursor.value = null; return }
            if (paintHoverJob != null) return
            paintHoverJob = store.launch {
                while (true) {
                    // The job ends (and a new ray starts the next) inside the lock, so no ray waits unprobed.
                    val (r, sec) = synchronized(pendingPaint) { paintHoverRay.also { paintHoverRay = null; if (it == null) paintHoverJob = null } } ?: break
                    val hit = runCatching { pick(r.first, r.second, sec) }.getOrNull()
                    if (!paintDown && brushRing(store.value.workspace.tool)) sculptCursor.value = hit?.let { it.point to it.normal }
                }
            }
        }
    }

    /**
     * Mesh edit ([Tool.MeshEdit]): the selection on [target] in world mm, as the engine sent it: [edges] = crease segments
     * (x0 y0 z0 x1 y1 z1 each), [verts] = selected vertices (first 500). Holds for scene mesh [version] only.
     */
    class MeshEditSel(val target: PickHit, val count: Int, val centroid: Vec3, val normal: Vec3, val edges: FloatArray,
                      val verts: FloatArray, val version: Long)
    val meshEditSel = kotlinx.coroutines.flow.MutableStateFlow<MeshEditSel?>(null)
    private val meshEditLock = Any()
    /** The newest arrow distance (mm) and whether the finger was lifted, not yet sent. Guarded by [meshEditLock]. */
    private var meshEditPending: Pair<Float, Boolean>? = null
    private var meshEditRunning = false
    /** A move went out since the last end. Used on the drain's coroutine only. */
    private var meshEditMoved = false

    private fun meshEditSelOf(target: PickHit, o: org.json.JSONObject): MeshEditSel? {
        val count = o.optInt("count")
        if (count == 0) return null
        fun v(k: String) = o.getJSONArray(k).let { Vec3(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat()) }
        fun f(k: String) = o.optJSONArray(k)?.let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } } ?: FloatArray(0)
        return MeshEditSel(target, count, v("centroid"), v("normal"), f("edges"), f("verts"), store.value.workspace.scene.meshVersion.toLong())
    }

    private fun meshEditAngle() = (store.value.workspace.tool as? Tool.MeshEdit)?.let { if (it.triangles) 0f else 30f } ?: 30f

    /** The current selection, dropped when the scene mesh changed since (undo, another edit): the engine dropped it too. */
    private fun liveMeshEditSel() = meshEditSel.value?.takeIf { it.version == store.value.workspace.scene.meshVersion.toLong() }
        ?: null.also { meshEditSel.value = null }

    /**
     * Mesh edit tap: toggles the pick under the ray on the part it hits (that object becomes the selection). [reach]: world mm
     * of 24 dp at a point (vertex picks snap to a feature corner that close). A miss keeps the selection.
     */
    fun meshEditTap(origin: Vec3, dir: Vec3, section: FloatArray?, reach: (Vec3) -> Float) = store.launch {
        val tool = store.value.workspace.tool as? Tool.MeshEdit ?: return@launch
        var hit = pick(origin, dir, section) ?: return@launch
        // The freeze question only covers the object selected when the tool opened: a tap on another design object drops its tag first.
        if (dropTag(hit.obj)) hit = pick(origin, dir, section) ?: return@launch
        if (hit.obj != selection?.obj || hit.instance != selection?.instance) store.update { it.withSelected(listOf(Selection(hit.obj, hit.instance))) }
        if (tool.cut in 0..2) {
            // Cut ring: the plane through the tap across the axis splits the band there; the ring becomes the selection.
            val axis = List(3) { if (it == tool.cut) 1.0 else 0.0 }
            val step = engine.meshEdit(hit, "cut", origin to dir, tool.kind, meshEditAngle(), axis = axis)
            step.scene?.let { store.applyScene(it) }
            meshEditSel.value = meshEditSelOf(hit, step.selection)
            return@launch
        }
        val same = liveMeshEditSel()?.target?.let { it.obj == hit.obj && it.instance == hit.instance && it.volume == hit.volume } == true
        val step = engine.meshEdit(hit, "select", origin to dir, tool.kind, meshEditAngle(), toggle = same, reach = reach(hit.point))
        step.scene?.let { store.applyScene(it) }
        meshEditSel.value = meshEditSelOf(hit, step.selection)
    }

    private var meshEditReadingJob: Job? = null
    /** The arrow label's number for a typed Move (mm, the typed vector's length): shown while typed, kept [LIVE_LABEL_LINGER_MS] after Apply, else null. */
    val meshEditReading = kotlinx.coroutines.flow.MutableStateFlow<Float?>(null)

    /** The typed Move is [mm] long (null / 0: nothing typed; an applied one's label stays until its linger ends). */
    fun meshEditTyped(mm: Float?) {
        val v = mm?.takeIf { it != 0f }
        if (v == null && meshEditReadingJob?.isActive == true) return
        meshEditReadingJob?.cancel()
        meshEditReading.value = v
    }

    /** The typed Move of [mm] was applied: its label lingers. */
    fun meshEditApplied(mm: Float) {
        meshEditReadingJob?.cancel()
        meshEditReading.value = mm
        meshEditReadingJob = store.launch { kotlinx.coroutines.delay(LIVE_LABEL_LINGER_MS); meshEditReading.value = null }
    }

    /** Mesh edit "clear", "all", "grow" or "shrink" on the current selection. */
    fun meshEditOp(op: String) = store.launch {
        val sel = liveMeshEditSel() ?: return@launch
        val step = engine.meshEdit(sel.target, op, kind = (store.value.workspace.tool as? Tool.MeshEdit)?.kind ?: "face", angle = meshEditAngle())
        meshEditSel.value = meshEditSelOf(sel.target, step.selection)
    }

    /** Runs a [step] that may change the mesh without a new scene to tell of it: the slice results go, also when it fails half way. */
    private suspend fun <T> unseen(step: suspend () -> T): T = try { shown(step) } finally { store.dropResults() }

    /** Runs a [step] of a stroke or drag whose triangles the view has drawn already; when it fails, the view goes back to the engine's scene. */
    private suspend fun <T> shown(step: suspend () -> T): T = try { step() } catch (e: OrcaException) { store.sceneAgain(); throw e }

    /** Mesh edit typed transform: [matrix] ([meshEditMatrix]) about the selection's centroid, one undo step. */
    fun meshEditTransform(matrix: List<Double>) = store.launch {
        val sel = liveMeshEditSel() ?: return@launch
        unseen { engine.meshEdit(sel.target, "move", matrix = matrix) }
        val step = shown { engine.meshEdit(sel.target, "end", kind = (store.value.workspace.tool as? Tool.MeshEdit)?.kind ?: "face", angle = meshEditAngle()) }
        step.scene?.let { store.applyScene(it) }
        meshEditSel.value = meshEditSelOf(sel.target, step.selection)
    }

    /** The Face selection as a round wall about X, Y or Z ([app.orcaandroid.render.HoleFinder.roundWall]), or null: not whole (over 500 vertices), not a wall. */
    fun meshEditRoundWall(sel: MeshEditSel): app.orcaandroid.render.HoleFinder.RoundWall? =
        if (sel.verts.size == sel.count * 3) app.orcaandroid.render.HoleFinder.roundWall(sel.verts) else null

    /** Mesh edit Diameter: the selected round wall [wall] scaled about its axis to [diameter] mm, one undo step. */
    fun meshEditDiameter(wall: app.orcaandroid.render.HoleFinder.RoundWall, diameter: Float) = store.launch {
        val sel = liveMeshEditSel() ?: return@launch
        if (!(diameter > 0f)) return@launch
        meshEditTransform(app.orcaandroid.core.roundWallMatrix(wall, sel.centroid, diameter)).join()
    }

    /** Mesh edit typed extrude ("extrude": [mm] along the selection's normal, < 0 = pocket), "inset" ([mm] in), "fillet" or "chamfer" ([mm] radius / size on the selection's creases), one undo step. */
    fun meshEditFaces(op: String, mm: Float) = store.launch {
        val sel = liveMeshEditSel() ?: return@launch
        val kind = (store.value.workspace.tool as? Tool.MeshEdit)?.kind ?: "face"
        val t = sel.normal * mm
        val step = if (op != "extrude") engine.meshEdit(sel.target, op, kind = kind, angle = meshEditAngle(), amount = mm)
        else {
            unseen { engine.meshEdit(sel.target, "extrude", matrix = translation(t)) }
            shown { engine.meshEdit(sel.target, "end", kind = kind, angle = meshEditAngle()) }
        }
        step.scene?.let { store.applyScene(it) }
        meshEditSel.value = meshEditSelOf(sel.target, step.selection)
    }

    private fun translation(t: Vec3) = listOf(1.0, 0.0, 0.0, t.x.toDouble(), 0.0, 1.0, 0.0, t.y.toDouble(), 0.0, 0.0, 1.0, t.z.toDouble(), 0.0, 0.0, 0.0, 1.0)

    /**
     * The selection's arrow is dragged: the selection moves [d] mm along its normal, live (only the newest distance is sent);
     * [done] once let go (one undo step per drag), [d] null when cancelled (back to the start). With [Tool.MeshEdit.extrude]
     * the first step extrudes the selected faces instead (new mesh and selection, then the cap moves).
     */
    fun meshEditDrag(d: Float?, done: Boolean) {
        synchronized(meshEditLock) {
            meshEditPending = (d ?: 0f) to done
            if (meshEditRunning) return
            meshEditRunning = true
        }
        store.launch {
            try {
                while (true) {
                    val (mm, end) = synchronized(meshEditLock) { meshEditPending.also { meshEditPending = null } } ?: break
                    val sel = liveMeshEditSel() ?: continue
                    if (mm != 0f || meshEditMoved) {
                        val extrude = !meshEditMoved && (store.value.workspace.tool as? Tool.MeshEdit)?.extrude == true
                        val step = unseen { engine.meshEdit(sel.target, if (extrude) "extrude" else "move", matrix = translation(sel.normal * mm)) }
                        if (extrude) {
                            // A new mesh (walls, cap copies): its scene first, then the cap as the selection for the version check.
                            step.scene?.let { store.applyScene(it) }
                            meshEditSel.value = meshEditSelOf(sel.target, step.selection)
                        }
                        step.patch?.let { meshPatches.tryEmit(it) }
                        meshEditMoved = true
                    }
                    if (end && meshEditMoved) {
                        meshEditMoved = false
                        val step = shown { engine.meshEdit(sel.target, "end", kind = (store.value.workspace.tool as? Tool.MeshEdit)?.kind ?: "face", angle = meshEditAngle()) }
                        step.scene?.let { store.applyScene(it) }
                        meshEditSel.value = meshEditSelOf(sel.target, step.selection)
                    }
                }
            } catch (e: OrcaException) {
                meshEditMoved = false // the engine took the drag back, or it never started
                throw e
            } finally {
                synchronized(meshEditLock) { meshEditRunning = false }
            }
            // A sample queued after the loop's last look but before the flag was down.
            synchronized(meshEditLock) { meshEditPending?.also { meshEditPending = null } }?.let { (mm, end) -> meshEditDrag(mm, end) }
        }
    }

    /** The live sculpt's changed triangles, for the 3D view to copy into its scene buffer. */
    val meshPatches = kotlinx.coroutines.flow.MutableSharedFlow<MeshPatch>(extraBufferCapacity = 64)
    private class SculptSample(val origin: Vec3, val dir: Vec3, val newStroke: Boolean, val end: Boolean, val pressure: Float = 1f)
    private val pendingSculpt = ArrayDeque<SculptSample>()
    /** The part this stroke sculpts (picked at its first sample), or null before / without a hit. Guarded by [paintLock]. */
    private var sculptTarget: PickHit? = null
    /** Grab: where the stroke grabbed the part (world mm, the engine's hit), or null before the first hit. Guarded by [paintLock]. */
    private var grabAnchor: Vec3? = null
    private var grabLingerJob: Job? = null
    /** Grab's live label: mm between [grabAnchor] and the engine's current point, kept [LIVE_LABEL_LINGER_MS] after release, else null. */
    val grabReading = kotlinx.coroutines.flow.MutableStateFlow<Float?>(null)
    /** The brush ring: world point and surface normal under the finger, mouse or pen, or null (lifted, off the part). */
    val sculptCursor = kotlinx.coroutines.flow.MutableStateFlow<Pair<Vec3, Vec3>?>(null)
    /** The latest hover ray not yet probed (only the newest counts). Guarded by [pendingSculpt]. */
    private var hoverRay: Pair<Vec3, Vec3>? = null
    /** The part the last hover or stroke was on, probed first. Guarded by [paintLock]. */
    private var hoverTarget: PickHit? = null

    /**
     * Sculpt sample from the 3D view, queued like [paintAt]: every sample that waited while the engine worked goes into
     * the next call. The engine hits the rays on the part as sculpted so far and sends back only the changed triangles.
     */
    fun sculptAt(origin: Vec3, dir: Vec3, newStroke: Boolean, pressure: Float = 1f) = queueSculpt(SculptSample(origin, dir, newStroke, false, pressure))

    /** The finger lifted: the stroke's mesh goes into the part (and the scene, its outline and slicing). */
    fun sculptEnd() = queueSculpt(SculptSample(Vec3.ZERO, Vec3.ZERO, false, true))

    /**
     * The tool was left (a key, the pen button, another screen, a delete) with the finger still down: its lift no longer
     * reaches [sculptEnd], so the stroke is ended here. Without a stroke this does nothing.
     */
    private fun sculptLeft() {
        synchronized(pendingSculpt) { pendingSculpt.addLast(SculptSample(Vec3.ZERO, Vec3.ZERO, false, true)) }
        drainSculpt()
    }

    init {
        store.scope.launch { store.state.map { it.workspace.tool is Tool.Sculpt }.distinctUntilChanged().drop(1).filter { !it }.collect { sculptLeft() } }
    }

    /** A mouse or pen hovers along this ray (null: it left the view): the brush ring follows the surface under it. */
    fun sculptHover(ray: Pair<Vec3, Vec3>?) {
        if (store.value.workspace.tool !is Tool.Sculpt) return
        synchronized(pendingSculpt) { hoverRay = ray }
        if (ray == null) sculptCursor.value = null else drainSculpt()
    }

    /** The surface under [ray] on the selected object: a hit test on the sculpt session's part, else a scene pick. */
    private suspend fun probeHover(ray: Pair<Vec3, Vec3>) {
        val tool = store.value.workspace.tool as? Tool.Sculpt
        val sel = selection
        if (tool == null || sel == null) { sculptCursor.value = null; return }
        val step = hoverTarget?.takeIf { it.obj == sel.obj }?.let {
            runCatching { engine.sculpt(it, listOf(ray), tool.brush, tool.radius, tool.strength, tool.invert, newStroke = false, probe = true) }.getOrNull()
        }
        if (step?.cursor != null) { sculptCursor.value = step.cursor; return }
        val hit = runCatching { engine.pick(ray.first, ray.second, only = sel.obj) }.getOrNull()
        hoverTarget = hit
        sculptCursor.value = hit?.let { it.point to it.normal }
    }

    private fun queueSculpt(sample: SculptSample) {
        if (store.value.workspace.tool !is Tool.Sculpt) return
        synchronized(pendingSculpt) { pendingSculpt.addLast(sample) }
        drainSculpt()
    }

    private fun drainSculpt() {
        if (paintLock.isLocked) return
        store.launch {
            paintLock.withLock {
                while (true) {
                    var batch = synchronized(pendingSculpt) {
                        val out = mutableListOf<SculptSample>()
                        while (pendingSculpt.isNotEmpty() && (out.isEmpty() || !pendingSculpt.first().newStroke && !out.last().end)) out += pendingSculpt.removeFirst()
                        out
                    }
                    if (batch.isEmpty()) {
                        // Strokes first; a hover waits for them, then only its newest ray is probed.
                        val ray = synchronized(pendingSculpt) { hoverRay.also { hoverRay = null } } ?: break
                        probeHover(ray)
                        continue
                    }
                    val tool = store.value.workspace.tool as? Tool.Sculpt
                    // A grab's anchor is the engine's hit of the first ray that lands on the part: until it is known the engine gets
                    // one ray per call, so the point it returns is that anchor (not a later ray's point on the grab plane).
                    if (tool?.brush == "grab" && (batch.first().newStroke || grabAnchor == null) && batch.size > 1) {
                        val rest = batch.drop(1)
                        synchronized(pendingSculpt) { rest.asReversed().forEach { pendingSculpt.addFirst(it) } }
                        batch = batch.take(1).toMutableList()
                    }
                    val first = batch.first()
                    if (first.newStroke) {
                        grabAnchor = null
                        grabLingerJob?.cancel()
                        grabReading.value = null
                        val sel = selection
                        sculptTarget = if (tool == null || sel == null) null else engine.pick(first.origin, first.dir, only = sel.obj)
                        // The tool outlived its freeze question (another object selected since): the tag goes before the stroke.
                        if (sculptTarget != null && sel != null && dropTag(sel.obj)) sculptTarget = engine.pick(first.origin, first.dir, only = sel.obj)
                    }
                    val target = sculptTarget
                    val rays = batch.filter { !it.end }.map { it.origin to it.dir }
                    if (target != null && tool != null && rays.isNotEmpty()) {
                        val t0 = android.os.SystemClock.elapsedRealtime()
                        // Pen pressure scales the strength (mean over the batch, floor 5 % so a light touch still marks).
                        val strength = tool.strength * batch.filter { !it.end }.map { it.pressure }.average().toFloat().coerceAtLeast(0.05f)
                        val before = store.value.workspace.scene.meshVersion
                        val step = try {
                            unseen { engine.sculpt(target, rays, tool.brush, tool.radius, strength, tool.invert, first.newStroke, mirror = tool.mirror) }
                        } catch (e: OrcaException) {
                            // A stroke that was refused or taken back has no undo step: its other samples are left out.
                            if (first.newStroke || store.value.workspace.scene.meshVersion != before) sculptTarget = null
                            throw e
                        }
                        android.util.Log.d("OrcaSculpt", "${rays.size} ray(s) ${android.os.SystemClock.elapsedRealtime() - t0} ms, patch ${step.patch?.counts?.sum() ?: 0} tris")
                        step.scene?.let { store.applyScene(it) }
                        step.patch?.let { meshPatches.tryEmit(it) }
                        step.cursor?.let { sculptCursor.value = it }
                        if (tool.brush == "grab") step.cursor?.let { (point, _) ->
                            // The engine's own world-space points: the anchor it grabbed, then where the finger's ray meets the grab plane.
                            val anchor = grabAnchor ?: (if (step.hit) point else null)?.also { grabAnchor = it }
                            if (anchor != null) grabReading.value = (point - anchor).length()
                        }
                        hoverTarget = target
                    }
                    if (batch.last().end) {
                        sculptCursor.value = null
                        if (grabReading.value != null) {
                            grabLingerJob?.cancel()
                            grabLingerJob = store.launch { kotlinx.coroutines.delay(LIVE_LABEL_LINGER_MS); grabReading.value = null }
                        }
                    }
                    if (batch.last().end && target != null) {
                        sculptTarget = null
                        store.applyScene(shown { engine.sculptEnd() })
                    }
                }
            }
            // A sample (the finger's lift above all) queued after the loop's last look but before the lock was free.
            if (synchronized(pendingSculpt) { pendingSculpt.isNotEmpty() || hoverRay != null }) drainSculpt()
        }
    }

    fun paintClear(kind: String) = selection?.let { sel -> store.sceneOp { engine.paintClear(sel.obj, kind) } }
    fun paintRemap(dest: List<Int>, base: Boolean = false) = selection?.let { sel ->
        val picked = slotsPicked
        store.sceneOp(after = true) { engine.paintRemap(sel.obj, store.value.device.remapNow(dest, picked), base) }
    }
    suspend fun paintCoverage(): FloatArray? = selection?.let { engine.paintCoverage(it.obj) }
    /** Regions view: the selected copy's crease lines, or null without a selection. */
    suspend fun creaseLines(angle: Float): FloatArray? = selection?.let { engine.creaseLines(it.obj, it.instance, angle) }
    /** Edge outline: crease lines of every copy on the active plate (capped so a big plate stays cheap). */
    suspend fun plateCreaseLines(angle: Float): FloatArray {
        val s = store.value
        val out = ArrayList<FloatArray>()
        var total = 0
        for ((o, obj) in s.workspace.scene.objects.withIndex()) for ((i, inst) in obj.instances.withIndex()) {
            if (inst.plate != s.workspace.activePlate || total > 600_000) continue
            val l = engine.creaseLines(o, i, angle)
            total += l.size; out += l
        }
        val all = FloatArray(total)
        var at = 0
        for (l in out) { l.copyInto(all, at); at += l.size }
        return all
    }
    fun paintByPart() = selection?.let { sel -> store.sceneOp { engine.paintByPart(sel.obj) } }
    fun paintGapFill(kind: String, area: Float, locked: Int = 0) = selection?.let { sel ->
        val picked = slotsPicked
        store.sceneOp(after = locked != 0) { engine.paintGapFill(sel.obj, kind, area, if (kind == "color") store.value.device.paintBitsNow(locked, picked) else locked) }
    }

    // --- Variable layer height ------------------------------------------------------------------------

    /** The object the panel's curve ([SceneState.layerProfile]) is of, or is being read for. */
    private var profileOf: Int? = null

    private suspend fun loadLayerProfile(edit: Boolean = true, op: suspend (Int) -> Pair<Scene, LayerProfile>) {
        val sel = selection ?: return
        // The curve of another object must not be tapped meanwhile: a tap's height counts from that object's top.
        if (profileOf != sel.obj) store.update { it.copy(workspace = it.workspace.copy(layerProfile = null)) }
        profileOf = sel.obj
        presets.syncSelection()
        val (scene, profile) = op(sel.obj)
        store.applyScene(scene, dirty = edit, commits = if (edit) 0 else 1)
        // Another object was picked meanwhile: its own read is on the way.
        if (profileOf == sel.obj) store.update { it.copy(workspace = it.workspace.copy(layerProfile = profile)) }
    }

    /** Shows the selected object's curve; the model stays as it is. */
    private suspend fun readLayerProfile() = loadLayerProfile(edit = false) { engine.layerProfile(it) }

    init {
        // Another object tapped with the tool open.
        store.scope.launch {
            store.state.map { it.workspace.run { if (tool == Tool.LayerHeight) selection?.obj else null } }.distinctUntilChanged()
                .collect { obj -> if (obj != null && obj != profileOf) store.launch { readLayerProfile() } }
        }
    }

    fun layerAdaptive(quality: Float) = store.launch { loadLayerProfile { engine.layerAdaptive(it, quality) } }
    fun layerSmooth(radius: Int, keepMin: Boolean) = store.launch { loadLayerProfile { engine.layerSmooth(it, radius, keepMin) } }
    fun layerAdjust(z: Float, delta: Float, band: Float) = store.launch { loadLayerProfile { engine.layerAdjust(it, z, delta, band) } }
    fun layerReset() = store.launch { loadLayerProfile { engine.layerReset(it) } }

    // --- Brim ears --------------------------------------------------------------------------------------

    /** One edit at a time: a quick second tap must see the ears the first one left. */
    private val brimEarLock = Mutex()

    private suspend fun readBrimEars(sel: Selection): BrimEars {
        presets.syncSelection()
        return engine.brimEars(sel.obj, sel.instance)
    }

    /** Reads the selected copy's ears for the view and the panel (after every change of the plate while the tool is open). */
    suspend fun refreshBrimEars() = brimEarLock.withLock {
        val sel = selection
        val ears = try {
            sel?.let { readBrimEars(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // The object went meanwhile: the next change reads again.
        }
        store.update { st -> if (st.workspace.tool is Tool.BrimEars && st.workspace.selection == sel) st.copy(workspace = st.workspace.copy(brimEars = ears)) else st }
    }

    private suspend fun brimEarTap(onObject: Vec3?, onBed: Vec3?, touch: Float) = brimEarLock.withLock {
        val sel = selection ?: return@withLock
        val tool = store.value.workspace.tool as? Tool.BrimEars ?: return@withLock
        val now = readBrimEars(sel)
        when (val tap = BrimEarMath.tap(now.ears, onObject, onBed, touch)) {
            is BrimEarTap.Add -> store.applyScene(engine.brimEarAdd(sel.obj, sel.instance, tap.x, tap.y, if (tool.radius > 0f) tool.radius else now.radius))
            is BrimEarTap.Remove -> store.applyScene(engine.brimEarRemove(sel.obj, tap.index))
            BrimEarTap.Nothing -> {}
        }
    }

    fun brimEarsAuto() = store.launch {
        brimEarLock.withLock {
            val sel = selection ?: return@withLock
            val tool = store.value.workspace.tool as? Tool.BrimEars ?: return@withLock
            val radius = if (tool.radius > 0f) tool.radius else readBrimEars(sel).radius
            presets.syncSelection()
            store.applyScene(engine.brimEarsAuto(sel.obj, sel.instance, radius, tool.angle, tool.detection))
        }
    }

    fun brimEarsClear() = store.launch {
        brimEarLock.withLock { selection?.let { store.applyScene(engine.brimEarsClear(it.obj)) } }
    }

    /** Ears without the "painted" brim type (changed in the object's settings) are not printed: this sets it again. */
    fun useBrimEars() = selection?.let { setObjectSetting(it.obj, -1, "brim_type", "painted") }

    // --- Calibration -------------------------------------------------------------------------------------

    /** Saves the session before a calibration replaces the project ([FileController.saveSessionThen]); set by the view model. */
    var saveSessionThen: suspend (suspend () -> Unit) -> Unit = { it() }

    fun startCalibration(type: String, params: Map<String, Any?>) = store.launch(store.str(R.string.preparing_calibration)) {
        saveSessionThen {
            presets.syncSelection()
            val (scene, calib) = engine.calibStart(type, params)
            store.applyScene(scene)
            store.update { it.copy(workspace = it.workspace.copy(selection = null, calibration = calib, projectName = calib.name, nameBeforeCalibration = if (it.workspace.calibration == null) it.workspace.projectName else it.workspace.nameBeforeCalibration), chrome = it.chrome.copy(screen = Screen.PREPARE)) }
        }
    }

    fun stopCalibration() = store.launch {
        store.applyScene(engine.calibStop())
        store.update { it.copy(workspace = it.workspace.copy(calibration = null)) }
    }
}
