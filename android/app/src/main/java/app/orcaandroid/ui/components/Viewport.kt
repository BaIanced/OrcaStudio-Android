package app.orcaandroid.ui.components

import app.orcaandroid.core.PresetType
import app.orcaandroid.ui.theme.LocalAppColors
import app.orcaandroid.ui.theme.Region
import app.orcaandroid.ui.theme.Slot
import app.orcaandroid.ui.theme.VIEW_ACTIVE_PLATE
import app.orcaandroid.ui.theme.VIEW_BACKGROUND
import app.orcaandroid.ui.theme.VIEW_GRID
import app.orcaandroid.ui.theme.VIEW_PART
import app.orcaandroid.ui.theme.VIEW_SELECTION
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.orcaandroid.core.SliceResult
import app.orcaandroid.core.ViewDefaults
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.plateBox
import app.orcaandroid.render.BedLook
import app.orcaandroid.render.CutPlane
import app.orcaandroid.render.DragSnap
import app.orcaandroid.render.FilamentMaterial
import app.orcaandroid.render.FloatData
import app.orcaandroid.render.INSTANCE_ID_STRIDE
import app.orcaandroid.render.InteractionMode
import app.orcaandroid.render.PlateBadge
import app.orcaandroid.render.PlateListener
import androidx.compose.ui.platform.LocalContext
import app.orcaandroid.render.PlateLook
import app.orcaandroid.render.PlateView
import app.orcaandroid.render.PreviewData
import app.orcaandroid.render.PreviewExtra
import app.orcaandroid.render.PreviewRange
import app.orcaandroid.render.PreviewStyle
import app.orcaandroid.render.RotateGizmo
import app.orcaandroid.render.TowerBox
import app.orcaandroid.render.ViewColors
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.Screen
import app.orcaandroid.ui.SliceStatus
import app.orcaandroid.ui.buildObject
import app.orcaandroid.ui.edgeMenuOn
import app.orcaandroid.ui.isolated
import app.orcaandroid.ui.measureLockColor
import app.orcaandroid.ui.printHeight
import app.orcaandroid.ui.Selection
import app.orcaandroid.ui.Tool
import app.orcaandroid.ui.UiState
import app.orcaandroid.ui.prepare.PlateMenu
import app.orcaandroid.ui.prepare.inPaintShop
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val REVEAL_TRIES = 40
private const val REVEAL_RETRY_MS = 50L

/** Parses "#RRGGBB" into 0..1 RGB. */
fun hexToRgb(hex: String?): FloatArray {
    val h = hex?.removePrefix("#")?.take(6) ?: return floatArrayOf(0.8f, 0.8f, 0.8f)
    val v = h.toLongOrNull(16) ?: return floatArrayOf(0.8f, 0.8f, 0.8f)
    return floatArrayOf(((v shr 16) and 0xff) / 255f, ((v shr 8) and 0xff) / 255f, (v and 0xff) / 255f)
}

private fun Color.rgb() = floatArrayOf(red, green, blue)

/** Visible index ranges of the preview buffers for the chosen layers / moves. */
fun previewRange(result: SliceResult, low: Int, high: Int, moveEnd: Int?, data: PreviewData): PreviewRange {
    val layers = result.layers
    if (layers.isEmpty()) return PreviewRange()
    val lo = low.coerceIn(0, layers.lastIndex)
    val hi = high.coerceIn(lo, layers.lastIndex)
    val next = layers.getOrNull(hi + 1)
    val eEnd = moveEnd?.let { layers[hi].extrusion + it } ?: (next?.extrusion ?: data.extrusions.count)
    var tEnd = next?.travel ?: data.travels.count
    var mEnd = next?.marker ?: data.markers.count
    if (moveEnd != null) {
        tEnd = data.travelsUntil(eEnd, layers[hi].travel, tEnd)
        mEnd = data.markersUntil(eEnd, layers[hi].marker, mEnd)
    }
    return PreviewRange(
        layers[lo].extrusion until eEnd,
        layers[lo].travel until tEnd,
        layers[lo].marker until mEnd,
    )
}

/**
 * The shared 3D view of the Prepare and Preview screens. Pushes scene, selection, tool and
 * preview state to the GL thread and turns touches into view-model actions.
 */
/** Measure loupe: a finger's dot sits this far above it; a placed point within the grab radius (a mouse's or pen's: the small one) is picked up. */
private val LOUPE_LIFT_DP get() = app.orcaandroid.core.Tuning["loupe.lift"]

/** Rays on a ring round (x, y) as wide as a held snap reaches: aimed just off the model, they find the face whose edge to catch. */
private fun snapRing(v: PlateView, x: Float, y: Float) = List(8) { i ->
    val a = i * Math.PI / 4
    val r = app.orcaandroid.ui.SNAP_PX * app.orcaandroid.ui.SNAP_RELEASE
    v.camera.ray(x + r * kotlin.math.cos(a).toFloat(), y + r * kotlin.math.sin(a).toFloat())
}

/** Where the ray through (x, y) meets the bed of a plate, or null (off every plate): the measure tool's bed pick. */
private fun bedAt(v: PlateView, x: Float, y: Float) = if (v.renderer.buildSolo || v.renderer.plateAt(x, y) != null) v.camera.rayOnPlane(x, y) else null

/** The measure loupe's colour for what the snap caught (SnapFeature.kind): snaps green, a hole's rim amber, a face blue. */
private fun snapColor(kind: String?) = when (kind) {
    "vertex", "edge", "curve" -> Color(0xFF4CAF50)
    "ring" -> Color(0xFFFFB300)
    "face" -> Color(0xFF4FC3F7)
    else -> Color.White
}
private const val LOUPE_GRAB_DP = 40f
/** The magnified loupe: its side, and its gap to the aim ring (dp). */
private val LOUPE_INSET_DP get() = app.orcaandroid.core.Tuning["loupe.size"]
private val LOUPE_INSET_GAP_DP get() = app.orcaandroid.core.Tuning["loupe.gap"]

/**
 * Where the magnified loupe sits for an aim spot at ([x], [y]) in a [w] x [h] view: left, top, size (px). Above the aim ring
 * (a finger is below it); near the top edge beside it instead, on the side with room.
 */
private fun loupeInset(x: Float, y: Float, w: Float, h: Float, density: Float): FloatArray {
    val size = minOf(LOUPE_INSET_DP * density, minOf(w, h) * 0.45f)
    val gap = LOUPE_INSET_GAP_DP * density
    var left = x - size / 2
    var top = y - gap - size
    if (top < 0f) {
        left = if (x + gap + size <= w) x + gap else x - gap - size
        top = y - size / 2
    }
    return floatArrayOf(left.coerceIn(0f, maxOf(0f, w - size)), top.coerceIn(0f, maxOf(0f, h - size)), size)
}
private const val LOUPE_GRAB_EXACT_DP = 12f

/** The toolpaths of the preview in [dir] don't fit in the graphics memory ([problem]). Runs on the GL thread, once per upload. */
private fun previewOutOfMemory(dir: String, problem: app.orcaandroid.render.PreviewProblem) {
    android.util.Log.w("OrcaRender", "preview not shown, $problem: $dir")
    PreviewData.record(dir, problem)
}

@Composable
fun Viewport(state: UiState, vm: AppViewModel, onView: (PlateView) -> Unit, modifier: Modifier = Modifier) {
    var view by remember { mutableStateOf<PlateView?>(null) }
    var preview by remember { mutableStateOf<PreviewData?>(null) }
    val showPreview = state.chrome.screen == Screen.PREVIEW
    val result = state.slicing.shownResult

    val scheme = MaterialTheme.colorScheme
    // The 3D view's colours (theme defaults or the user's, design mode).
    val appColors = LocalAppColors.current
    val slots = listOf(VIEW_BACKGROUND, VIEW_GRID, VIEW_ACTIVE_PLATE, VIEW_PART, VIEW_SELECTION).map { appColors.color(Region.VIEW_3D, it) }
    // Remembered: its arrays never equal new ones, so a new object at each state change (four a second while slicing)
    // would redraw the 3D view without a pause.
    val colors = remember(slots) {
        ViewColors(background = slots[0].rgb(), grid = slots[1].rgb(), activePlate = slots[2].rgb(), part = slots[3].rgb(), selected = slots[4].rgb())
    }

    // The selection rectangle being drawn (Shift/Alt+drag), in view pixels: x0, y0, x1, y1.
    var rectangle by remember { mutableStateOf<FloatArray?>(null) }
    var glView by remember { mutableStateOf<PlateView?>(null) }
    app.orcaandroid.render.GlLifecycle(glView)
    val livePreview = remember { LivePreview() }
    /** Holds the preview of a gesture released now ([LivePreview.hold]). */
    fun holdPreview(v: PlateView, wait: Long) = livePreview.hold(v, vm.state.value.workspace.scene.meshVersion.toLong(), wait)
    /**
     * Build workspace: runs the commit [edit] of a released gesture. One that changed nothing (refused, or the same code)
     * brings no new mesh, so the preview ends at once instead of waiting for its timer.
     */
    fun commitBuild(v: PlateView, edit: () -> Unit) {
        val before = vm.state.value.design.scad?.source
        edit()
        if (vm.state.value.design.scad?.source == before) livePreview.end(v)
    }
    // The plate menu opened from a plate's menu badge: plate, view x, y.
    var plateMenu by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    val rectangleColor = scheme.primary
    // Push / pull: bumped by each arrow drag step so the face overlay redraws.
    val faceTick = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val facePick by vm.shapes.facePick.collectAsState()
    val meshEditSel by vm.scene.meshEditSel.collectAsState()
    // Live size (mm) beside the finger while a box corner is dragged: text, view x, y.
    var resizeLabel by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    // Grab's live label: the finger's view x, y and the stroke's screen direction (degrees), and the distance from the engine.
    var grabFinger by remember { mutableStateOf<Triple<Float, Float, Float>?>(null) }
    val grabMm by vm.scene.grabReading.collectAsState()
    Box(modifier) {
    AndroidView(
        factory = { ctx ->
            PlateView(ctx).also { v ->
                glView = v
                PlateView.active = java.lang.ref.WeakReference(v)
                v.listener = object : PlateListener {
                    override fun onTap(x: Float, y: Float, additive: Boolean, part: Boolean, emptyPlate: Int?) {
                        // Measure: a tap on a placed point selects it (a drag from it then moves it); with one selected, a tap
                        // elsewhere sets it (deselects) instead of placing a new point (user 2026-10-27).
                        if (vm.state.value.workspace.tool == app.orcaandroid.ui.Tool.Measure) {
                            val near = placedNear(x, y, LOUPE_GRAB_DP * v.resources.displayMetrics.density, LOUPE_LIFT_DP * v.resources.displayMetrics.density)
                            if (near != null) { vm.scene.measureSelect(near.first); return }
                            if (vm.state.value.workspace.measureActive != null) { vm.scene.measureSelect(null); return }
                        }
                        val (o, d) = v.camera.ray(x, y)
                        if (vm.state.value.workspace.tool is Tool.MeshEdit) {
                            val px = 24 * v.resources.displayMetrics.density
                            vm.scene.meshEditTap(o, d, v.section.current) { p -> v.camera.pxSize(p) * px }
                            return
                        }
                        // The Build workspace: a tap picks a shape of the design (a flat face in push / pull mode).
                        if (vm.state.value.buildObject != null && vm.shapes.faceMode) vm.shapes.pickFace(o, d)
                        else if (vm.state.value.buildObject != null) vm.shapes.tapAt(o, d, additive || part || vm.state.value.workspace.selectMode)
                        else vm.scene.onViewTap(o, d, additive, part, v.section.current, emptyPlate, v.camera::pxSize,
                            vm.state.value.workspace.tool.let { t -> if (t == app.orcaandroid.ui.Tool.Measure || t is Tool.Cut) snapRing(v, x, y) else emptyList() },
                            vm.state.value.workspace.tool.let { t -> if (t == app.orcaandroid.ui.Tool.Measure || t is Tool.BrimEars) bedAt(v, x, y) else null })
                    }
                    override fun onCopyAt(x: Float, y: Float, result: (Pair<Int, Int>?, Vec3, Vec3) -> Unit) {
                        val (o, d) = v.camera.ray(x, y)
                        vm.scene.copyAt(o, d, v.section.current) { copy, lo, hi -> v.post { result(copy, lo, hi) } }
                    }
                    override fun onDragCheck(x: Float, y: Float, result: (Boolean) -> Unit) {
                        val (o, d) = v.camera.ray(x, y)
                        if (vm.state.value.buildObject != null) vm.shapes.grabAt(o, d) { hit -> v.post { result(hit) } }
                        else {
                            // This drag moves what is selected now, not what the one before moved.
                            if (livePreview.selection.waiting) livePreview.end(v)
                            vm.scene.checkDragStart(o, d, v.section.current) { hit -> v.post { result(hit) } }
                        }
                    }
                    override fun onTowerCheck(x: Float, y: Float, entry: Vec3, result: (Boolean) -> Unit) {
                        val (o, d) = v.camera.ray(x, y)
                        vm.scene.checkTowerStart(o, d, entry, v.section.current) { clear -> v.post { result(clear) } }
                    }
                    override fun onRectangle(x0: Float, y0: Float, x1: Float, y1: Float, remove: Boolean, done: Boolean) {
                        rectangle = if (done) null else floatArrayOf(x0, y0, x1, y1)
                        if (!done) return
                        // Copies whose bounding box centre falls inside the rectangle, as on the desktop.
                        val (left, right) = minOf(x0, x1) to maxOf(x0, x1)
                        val (top, bottom) = minOf(y0, y1) to maxOf(y0, y1)
                        val inside = vm.state.value.workspace.scene.objects.flatMap { o ->
                            o.instances.filter { inst ->
                                v.camera.project(inst.min + inst.size * 0.5f)?.let { (px, py) -> px in left..right && py in top..bottom } == true
                            }.map { Selection(o.index, it.index) }
                        }
                        vm.scene.changeSelection(inside, remove)
                    }
                    override fun onResize(scale: Vec3?, pivot: Vec3, x: Float, y: Float, done: Boolean) {
                        if (vm.state.value.buildObject != null) {
                            // The Build workspace: the selected shapes are resized; the re-rendered pieces end the live scale.
                            val box = v.gizmoBox()
                            if (!done && box != null && scale != null) {
                                val s = box.second - box.first
                                resizeLabel = Triple("%.1f x %.1f x %.1f mm".format(s.x * scale.x, s.y * scale.y, s.z * scale.z), x, y)
                                return
                            }
                            resizeLabel = null
                            if (!done || scale == null) { v.onGl { resizeScale = floatArrayOf(1f, 1f, 1f) }; return }
                            holdPreview(v, BUILD_RENDER_WAIT)
                            commitBuild(v) { vm.shapes.resizeOnPlate(scale, pivot) }
                            return
                        }
                        val sel = vm.state.value.workspace.selectedItems.singleOrNull()
                        val inst = sel?.let { vm.state.value.workspace.scene.objects.getOrNull(it.obj)?.instances?.getOrNull(it.instance) }
                        if (!done && inst != null && scale != null) {
                            resizeLabel = Triple("%.1f x %.1f x %.1f mm".format(inst.size.x * scale.x, inst.size.y * scale.y, inst.size.z * scale.z), x, y)
                            return
                        }
                        resizeLabel = null
                        val noScale = floatArrayOf(1f, 1f, 1f)
                        if (!done || scale == null || inst == null) { v.onGl { resizeScale = noScale }; return }
                        // The live scale stays until the scaled mesh is uploaded (cleared there), or after a timeout.
                        holdPreview(v, 1500)
                        // World scale about the pivot: it stays put, the offset follows it (x, y; the engine drops onto the bed).
                        // On the copy's own axes, which lie along the world's in some order ([ownAxes]; a uniform scale needs none).
                        val f = floatArrayOf(scale.x, scale.y, scale.z)
                        val own = ownAxes(inst.rotation)?.let { m -> FloatArray(3).also { o -> for (i in 0..2) o[m[i]] = f[i] } }
                            ?.let { Vec3(it[0], it[1], it[2]) } ?: Vec3(scale.x, scale.x, scale.x)
                        val off = Vec3(pivot.x + (inst.offset.x - pivot.x) * scale.x, pivot.y + (inst.offset.y - pivot.y) * scale.y, inst.offset.z)
                        vm.scene.setTransform(offset = off, scale = Vec3(inst.scale.x * own.x, inst.scale.y * own.y, inst.scale.z * own.z))
                    }
                    override fun onRotate(axis: Int, degrees: Float?, pivot: Vec3, x: Float, y: Float, done: Boolean) {
                        val sel = vm.state.value.workspace.selectedItems.singleOrNull()
                        val inst = sel?.let { vm.state.value.workspace.scene.objects.getOrNull(it.obj)?.instances?.getOrNull(it.instance) }
                        if (!done && degrees != null) {
                            resizeLabel = Triple("%s %.1f°".format("XYZ"[axis], degrees), x, y)
                            return
                        }
                        resizeLabel = null
                        if (vm.state.value.buildObject != null && degrees != null && kotlin.math.abs(degrees) >= 0.05f) {
                            // The Build workspace: the selected shapes turn (new matrices only, unless a cached piece is missing).
                            holdPreview(v, BUILD_RENDER_WAIT)
                            commitBuild(v) { vm.shapes.turnOnPlate(axis, degrees, pivot) }
                            return
                        }
                        if (degrees == null || inst == null || kotlin.math.abs(degrees) < 0.05f) { v.onGl { rotateMatrix = null }; return }
                        // The live turn stays until the turned mesh is uploaded (cleared there), or after a timeout.
                        holdPreview(v, 1500)
                        // A world turn about the box centre: the rotation is composed in front of the copy's own
                        // (Rz * Ry * Rx) and the offset turns round the centre; the engine drops the copy onto the bed.
                        val m = RotateGizmo.matrix(axis, degrees)
                        val rotation = RotateGizmo.toEuler(RotateGizmo.mul(m, RotateGizmo.fromEuler(inst.rotation)))
                        vm.scene.setTransform(offset = pivot + RotateGizmo.apply(m, inst.offset - pivot), rotation = rotation)
                    }
                    override fun onCutMove(d: Float) {
                        val t = vm.state.value.workspace.tool as? Tool.Cut ?: return
                        val i = vm.state.value.workspace.selectedObject?.instances?.getOrNull(vm.state.value.workspace.selection?.instance ?: 0) ?: return
                        if (!CutPlane.upright(t.rot)) { vm.scene.setTool(t.copy(z = (t.z + d).coerceIn(i.min.z, i.min.z + i.size.z))); return }
                        // An upright plane slides sideways, within the copy's box.
                        val a = CutPlane.slideAxis(t.rot)
                        val reach = (kotlin.math.abs(a.x) * i.size.x + kotlin.math.abs(a.y) * i.size.y) / 2
                        val s = (a.x * t.dx + a.y * t.dy + d).coerceIn(-reach, reach)
                        vm.scene.setTool(t.copy(dx = a.x * s, dy = a.y * s))
                    }
                    override fun onCutTilt(axis: Int, degrees: Float?, base: Vec3, x: Float, y: Float, done: Boolean) {
                        val t = vm.state.value.workspace.tool as? Tool.Cut ?: return
                        if (degrees == null) { resizeLabel = null; vm.scene.setTool(t.copy(rot = base)); return }
                        val rot = RotateGizmo.toEuler(RotateGizmo.mul(RotateGizmo.matrix(axis, degrees), RotateGizmo.fromEuler(base)))
                        vm.scene.setTool(t.copy(rot = rot))
                        resizeLabel = if (done) null else Triple("%.1f°".format(CutPlane.tilt(rot)), x, y)
                    }
                    override fun onBrushScroll(steps: Int) = vm.scene.scaleBrush(if (steps > 0) 1.15f else 1 / 1.15f)
                    override fun onMoved(dx: Float, dy: Float) {
                        // The drag offset stays until the moved mesh is uploaded (below); the timer covers a move
                        // that changes nothing or fails.
                        if (vm.state.value.buildObject != null) {
                            // The shapes move in the design; the pieces' new places arrive with the next scene mesh (a
                            // shape inside a group re-renders its group's piece, so this waits as long as a resize).
                            holdPreview(v, BUILD_RENDER_WAIT)
                            commitBuild(v) { vm.shapes.moveOnPlate(dx, dy) }
                            return
                        }
                        // Back where it was (or along a locked axis): no undo step, and Redo stays.
                        if (dx == 0f && dy == 0f) { v.onGl { dragOffset = floatArrayOf(0f, 0f, 0f) }; return }
                        val gen = holdPreview(v, BUILD_RENDER_WAIT)
                        // After the engine's move the mesh is due at once: a short timer covers one that never comes.
                        vm.scene.moveSelected(dx, dy)?.invokeOnCompletion { v.post { livePreview.expire(v, gen, 500) } }
                            ?: livePreview.end(v)
                    }
                    override fun onLifted(dz: Float) {
                        // Only the Build workspace shows the lift dot; the offset stays until the lifted mesh arrives.
                        if (vm.state.value.buildObject == null) { v.onGl { dragOffset = floatArrayOf(0f, 0f, 0f) }; return }
                        holdPreview(v, BUILD_RENDER_WAIT)
                        commitBuild(v) { vm.shapes.moveOnPlate(0f, 0f, dz) }
                    }
                    override fun onFacePush(d: Float?, done: Boolean) {
                        faceTick.longValue++
                        if (vm.state.value.workspace.tool is Tool.MeshEdit) { vm.scene.meshEditDrag(d, done); return }
                        if (done && d != null && d != vm.shapes.facePick.value?.op?.d?.toFloat()) vm.shapes.pushPicked(d.toDouble())
                    }
                    override fun onTowerMoved(plate: Int, dx: Float, dy: Float) {
                        // Back where it was (or along a locked axis): no undo step, and an automatic place stays automatic.
                        if (dx == 0f && dy == 0f) { v.onGl { dragOffset = floatArrayOf(0f, 0f, 0f) }; return }
                        val t = vm.state.value.workspace.scene.plates.getOrNull(plate)?.tower ?: return
                        val gen = holdPreview(v, BUILD_RENDER_WAIT)
                        // The engine keeps the position on the bed, so a drop past the edge stops at it.
                        vm.scene.setWipeTower(plate, (t[0] + dx) to (t[1] + dy)).invokeOnCompletion { v.post { livePreview.expire(v, gen, 500) } }
                    }
                    private var strokeStart = 0f to 0f
                    override fun onPaint(x: Float, y: Float, newStroke: Boolean, pressure: Float) {
                        if (newStroke) strokeStart = x to y
                        // Only where to draw the Grab label and which way its arrow points; its number comes from the engine.
                        grabFinger = Triple(x, y, Math.toDegrees(kotlin.math.atan2((y - strokeStart.second).toDouble(), (x - strokeStart.first).toDouble())).toFloat())
                        if (vm.state.value.workspace.tool is Tool.Sculpt) {
                            val (o, d) = v.camera.ray(x, y)
                            vm.scene.sculptAt(o, d, newStroke, pressure)
                            return
                        }
                        val lock = (vm.state.value.workspace.tool as? Tool.Paint)?.lock
                        val (o, d) = v.camera.ray(if (lock == "v") strokeStart.first else x, if (lock == "h") strokeStart.second else y)
                        vm.scene.paintAt(o, d, v.camera.eye(), newStroke, v.section.current, pressure)
                    }
                    override fun onPaintEnd() { vm.scene.sculptEnd(); vm.scene.paintEnd() }
                    override fun onPaintHover(x: Float, y: Float, inside: Boolean) {
                        val ray = if (inside) v.camera.ray(x, y) else null
                        if (vm.state.value.workspace.tool is Tool.Paint) vm.scene.paintHover(ray, v.section.current) else vm.scene.sculptHover(ray)
                    }
                    override fun onPlateDoubleTap(index: Int) = vm.scene.selectPlate(index)
                    // Icons act on their plate, which becomes the active one (except delete), as on the desktop.
                    override fun onPlateBadge(plate: Int, badge: PlateBadge, x: Float, y: Float) {
                        when (badge) {
                            PlateBadge.NUMBER -> vm.scene.selectPlate(plate)
                            PlateBadge.DELETE -> vm.scene.deletePlate(plate)
                            PlateBadge.ARRANGE -> { vm.scene.selectPlate(plate); vm.scene.arrange(false) }
                            PlateBadge.MENU -> { vm.scene.selectPlate(plate); plateMenu = Triple(plate, x, y) }
                        }
                    }

                    override fun onPenAction(action: app.orcaandroid.core.PenAction) {
                        when (action) {
                            app.orcaandroid.core.PenAction.UNDO -> vm.scene.undo()
                            app.orcaandroid.core.PenAction.REDO -> vm.scene.redo()
                            app.orcaandroid.core.PenAction.FRAME -> v.onGl { frame(activePlate) }
                            else -> Unit
                        }
                    }

                    override fun onContextMenu(x: Float, y: Float) {
                        app.orcaandroid.ui.prepare.HoldTouch.reset()
                        val (o, d) = v.camera.ray(x, y)
                        if (vm.state.value.workspace.tool is Tool.Cut) vm.scene.cutAlignAt(o, d, x, y, v.section.current)
                        // Reshape (edge menu): the Reshape tree, the selection stays (a pick would change the part being shaped).
                        else if (paintMenu()) vm.scene.openMenuAt(x, y)
                        else vm.scene.openContextMenu(o, d, x, y, v.section.current)
                    }
                    override fun paintMenu() = vm.state.value.let { it.edgeMenuOn && it.workspace.tool is Tool.Sculpt }
                    // The hold menu's slide-through (edge menu setting): the finger stays with this view after the long press.
                    override fun onLongPressTouch(x: Float, y: Float, held: Boolean) = app.orcaandroid.ui.prepare.HoldTouch.touch(v, x, y, held)

                    /** This gesture's aim, as an offset from the pointer: a finger's dot sits above it; a picked-up point stays put and moves 1:1. */
                    private var aimOffset = floatArrayOf(0f, 0f)

                    /**
                     * The placed point within [radius] px of (x, y), or of the aim [lift] px above it: its index and screen spot.
                     * [aimed]: skip points the hover's snap says the press is not after (MeasurePoint.grabs).
                     */
                    private fun placedNear(x: Float, y: Float, radius: Float, lift: Float, aimed: Boolean = false, fingerPress: Boolean = false) = vm.state.value.workspace.measure.withIndex().mapNotNull { (i, m) ->
                        if (aimed && !app.orcaandroid.ui.MeasurePoint.grabs(m, vm.state.value.workspace.loupe?.preview)) return@mapNotNull null
                        if (fingerPress && !app.orcaandroid.ui.MeasurePoint.fingerGrabs(m, i, vm.state.value.workspace.measureActive)) return@mapNotNull null
                        v.camera.project(m.point)?.let { s -> Triple(i, s, minOf(kotlin.math.hypot(s.first - x, s.second - y), kotlin.math.hypot(s.first - x, s.second - y + lift))) }
                    }.filter { it.third <= radius }.minByOrNull { it.third }

                    override fun onMeasureGrab(x: Float, y: Float, exact: Boolean): Boolean {
                        val density = v.resources.displayMetrics.density
                        if (exact) return placedNear(x, y, LOUPE_GRAB_EXACT_DP * density, 0f, aimed = true) != null
                        val active = vm.state.value.workspace.measureActive ?: return false
                        return placedNear(x, y, LOUPE_GRAB_DP * density, LOUPE_LIFT_DP * density)?.first == active
                    }

                    /** The steered-point camera (Steer camera toggle, a finger's loupe only): each frame it moved, the dot is picked again. */
                    private val steer = app.orcaandroid.render.MeasureSteer(v, v.camera, {
                        vm.state.value.workspace.loupe?.let { l ->
                            l.point?.let { p -> app.orcaandroid.render.MeasureSteer.focusOf(p, l.feature?.kind, l.feature?.lines ?: FloatArray(0),
                                l.feature?.diameter, l.preview?.normal, v.camera.towardsEye()) }
                        }
                    }, { vm.state.value.workspace.loupe?.point }) { ax, ay -> loupeAt(ax, ay, 1, null) }

                    /** A move's or hover's pick still on the engine thread, and the latest aim that came in meanwhile (x, y, phase). */
                    private var movePick: kotlinx.coroutines.Job? = null
                    private var nextAim: FloatArray? = null

                    private fun loupeAt(ax: Float, ay: Float, phase: Int, grab: Int?) {
                        // Moves and hovers come every frame (the steered camera too), faster than a pick on a big mesh: one at a
                        // time, then the latest aim. Queued up, each pick ran later than the last and the dot fell behind the view.
                        val move = phase == 1 || phase == 4
                        if (move && movePick?.isActive == true) { nextAim = floatArrayOf(ax, ay, phase.toFloat()); return }
                        nextAim = null
                        val (o, d) = v.camera.ray(ax, ay)
                        // The snap radius is sized for this view, even if the camera has moved on when the pick runs.
                        val job = vm.scene.measureLoupe(o, d, ax, ay, phase, v.section.current, v.camera.pxSizer(), if (phase == 3) emptyList() else snapRing(v, ax, ay),
                            grab, bedAt(v, ax, ay), android.view.ViewConfiguration.get(v.context).scaledTouchSlop.toFloat())
                        movePick = if (move) job else null
                        if (move) job.invokeOnCompletion { v.post { if (movePick === job) nextAim?.let { a -> loupeAt(a[0], a[1], a[2].toInt(), null) } } }
                    }

                    override fun onMeasureFreeze(frozen: Boolean) = steer.freeze(frozen)

                    private var press = floatArrayOf(0f, 0f)
                    private var easeLift = 0f

                    override fun onMeasureLoupe(x: Float, y: Float, phase: Int, exact: Boolean) {
                        val density = v.resources.displayMetrics.density
                        val lift = if (exact) 0f else LOUPE_LIFT_DP * density
                        val near = if (phase != 0) null else placedNear(x, y, (if (exact) LOUPE_GRAB_EXACT_DP else LOUPE_GRAB_DP) * density, lift, aimed = exact, fingerPress = !exact)
                        // A mouse or pen aims right under itself; a finger's dot sits above it so the finger doesn't hide it.
                        // A picked-up point keeps its spot and follows the pointer 1:1 (it used to jump to the aim).
                        if (phase == 0 || phase == 4)
                            {
                                press = floatArrayOf(x, y)
                                aimOffset = near?.let { floatArrayOf(it.second.first - x, it.second.second - y) } ?: floatArrayOf(0f, 0f)
                                easeLift = if (near == null) lift else 0f
                            }
                        else if (easeLift > 0f && phase == 1) {
                            // A long press starts the dot under the finger (where a tap would set it); moving eases it up to the lift.
                            aimOffset = floatArrayOf(0f, -easeLift * minOf(1f, kotlin.math.hypot(x - press[0], y - press[1]) / easeLift))
                        }
                        if (phase == 0 && !exact && vm.state.value.workspace.measureSteer) steer.begin(x, y, x + aimOffset[0], y + aimOffset[1])
                        if (steer.active) {
                            // Steered: the finger's moves steer the dot, the frames pick it; the lift places it before the camera goes back.
                            when (phase) {
                                0 -> loupeAt(steer.aimX, steer.aimY, 0, near?.first)
                                1 -> steer.move(x, y)
                                else -> { loupeAt(steer.aimX, steer.aimY, phase, null); steer.end() }
                            }
                            return
                        }
                        loupeAt(x + aimOffset[0], y + aimOffset[1], phase, near?.first)
                    }
                }
                view = v
                onView(v)
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    rectangle?.let { r ->
        Canvas(Modifier.fillMaxSize()) {
            val topLeft = androidx.compose.ui.geometry.Offset(minOf(r[0], r[2]), minOf(r[1], r[3]))
            val size = androidx.compose.ui.geometry.Size(kotlin.math.abs(r[2] - r[0]), kotlin.math.abs(r[3] - r[1]))
            drawRect(rectangleColor.copy(alpha = 0.15f), topLeft, size)
            drawRect(rectangleColor, topLeft, size, style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
        }
    }
    // Redraws the selected point's ring while the camera moves under it.
    val activeFrame = androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(state.workspace.measureActive != null && state.workspace.tool == Tool.Measure) {
        if (state.workspace.measureActive != null && state.workspace.tool == Tool.Measure) followView(activeFrame) { view?.camera?.viewKey() }
    }
    state.workspace.measureActive?.let { state.workspace.measure.getOrNull(it) }?.takeIf { state.workspace.loupe == null && state.workspace.tool == Tool.Measure }?.let { m ->
        // The selected point: a ring round it (drag from it to move it, tap elsewhere to set it).
        Canvas(Modifier.fillMaxSize()) {
            activeFrame.longValue
            view?.camera?.project(m.point)?.let { (px, py) ->
                val c = androidx.compose.ui.geometry.Offset(px, py)
                drawCircle(Color.Black.copy(alpha = 0.5f), 14.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(5f))
                drawCircle(Color.White, 14.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f))
            }
        }
    }
    state.workspace.loupe?.let { l ->
        // What the snap caught, named under the ring; the view outlines it in the same colour (snapLines).
        val kind = l.feature?.kind
        val label = when (kind) {
            "vertex" -> androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.measure_snap_corner)
            "edge" -> androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.measure_snap_edge)
            "ring" -> androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.measure_snap_ring, "%.2f".format(l.feature?.diameter ?: 0f))
            "curve" -> androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.measure_snap_curve)
            "face" -> androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.measure_snap_face)
            "bed" -> androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.measure_snap_bed)
            else -> null
        }
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelLarge.copy(color = Color.White)
        val density = androidx.compose.ui.platform.LocalDensity.current.density
        Canvas(Modifier.fillMaxSize()) {
            // The magnified loupe (the renderer draws the scene into it): a frame, a small crosshair on the aim and the snapped point.
            view?.let { vw ->
                val (il, itop, isz) = loupeInset(l.x, l.y, vw.width.toFloat(), vw.height.toFloat(), density).let { Triple(it[0], it[1], it[2]) }
                val tl = androidx.compose.ui.geometry.Offset(il, itop)
                val box = androidx.compose.ui.geometry.Size(isz, isz)
                drawRect(Color.Black.copy(alpha = 0.5f), tl, box, style = androidx.compose.ui.graphics.drawscope.Stroke(5f))
                drawRect(snapColor(kind), tl, box, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f))
                val m = tl + androidx.compose.ui.geometry.Offset(isz / 2, isz / 2)
                val arm = 8.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.7f), m.copy(x = m.x - arm), m.copy(x = m.x + arm), 1.5f)
                drawLine(Color.White.copy(alpha = 0.7f), m.copy(y = m.y - arm), m.copy(y = m.y + arm), 1.5f)
                l.point?.let { p -> vw.camera.project(p) }?.let { (px, py) ->
                    val d = m + androidx.compose.ui.geometry.Offset((px - l.x) * app.orcaandroid.render.LOUPE_ZOOM, (py - l.y) * app.orcaandroid.render.LOUPE_ZOOM)
                    if (d.x in il..il + isz && d.y in itop..itop + isz) {
                        drawCircle(Color.Black.copy(alpha = 0.5f), 5.dp.toPx(), d)
                        drawCircle(snapColor(kind), 3.5f.dp.toPx(), d)
                    }
                }
            }
            // Crosshair ring on the aim spot (above a finger, under a mouse or pen), in the snap kind's colour; white when nothing was hit.
            val c = androidx.compose.ui.geometry.Offset(l.x, l.y)
            val color = snapColor(kind)
            val r = 22.dp.toPx()
            drawCircle(Color.Black.copy(alpha = 0.35f), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(5f))
            drawCircle(color, r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f))
            drawLine(color, c.copy(x = c.x - r * 1.5f), c.copy(x = c.x - r * 0.4f), 2.5f)
            drawLine(color, c.copy(x = c.x + r * 0.4f), c.copy(x = c.x + r * 1.5f), 2.5f)
            drawLine(color, c.copy(y = c.y - r * 1.5f), c.copy(y = c.y - r * 0.4f), 2.5f)
            drawLine(color, c.copy(y = c.y + r * 0.4f), c.copy(y = c.y + r * 1.5f), 2.5f)
            // The snapped point itself, tied to the aim spot when the snap pulled it away.
            l.point?.let { p -> view?.camera?.project(p) }?.let { (px, py) ->
                val d = androidx.compose.ui.geometry.Offset(px, py)
                if ((d - c).getDistance() > 3f) drawLine(color.copy(alpha = 0.8f), c, d, 2f)
                drawCircle(Color.Black.copy(alpha = 0.5f), 6.dp.toPx(), d)
                drawCircle(color, 4.5f.dp.toPx(), d)
            }
            if (label != null) {
                val t = measurer.measure(label, labelStyle)
                val tl = androidx.compose.ui.geometry.Offset(c.x - t.size.width / 2f, c.y + r * 1.7f)
                val pad = 4.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = 0.6f), tl - androidx.compose.ui.geometry.Offset(pad, pad / 2),
                    androidx.compose.ui.geometry.Size(t.size.width + 2 * pad, t.size.height + pad), androidx.compose.ui.geometry.CornerRadius(pad))
                drawText(t, topLeft = tl)
                drawRoundRect(color, tl - androidx.compose.ui.geometry.Offset(pad, pad / 2),
                    androidx.compose.ui.geometry.Size(t.size.width + 2 * pad, t.size.height + pad), androidx.compose.ui.geometry.CornerRadius(pad),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            }
        }
    }
    grabMm?.let { mm -> grabFinger?.let { (fx, fy, angle) ->
        LiveLabel(mm, "mm", -1, angle, null, Modifier.fillMaxSize().liveLabelAt(fx, fy))
    } }
    val label = resizeLabel
    if (label != null) {
        androidx.compose.material3.Surface(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 72.dp), shape = MaterialTheme.shapes.small, tonalElevation = 4.dp) {
            androidx.compose.material3.Text(label.first, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
        }
    } else if (state.workspace.resizing && !showPreview) {
        // While corner resizing is on: what to do, and the way out on a touchscreen.
        androidx.compose.material3.Surface(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 72.dp), shape = MaterialTheme.shapes.small, tonalElevation = 4.dp) {
            androidx.compose.foundation.layout.Row(Modifier.padding(start = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.resize_hint), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.TextButton(onClick = vm.scene::toggleResize) {
                    androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.done))
                }
            }
        }
    } else if (state.workspace.rotating && !showPreview) {
        androidx.compose.material3.Surface(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 72.dp), shape = MaterialTheme.shapes.small, tonalElevation = 4.dp) {
            androidx.compose.foundation.layout.Row(Modifier.padding(start = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.rotate_hint), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.TextButton(onClick = vm.scene::toggleRotate) {
                    androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(app.orcaandroid.R.string.done))
                }
            }
        }
    }
    plateMenu?.let { (plate, x, y) ->
        Box(Modifier.offset { IntOffset(x.toInt(), y.toInt()) }) { PlateMenu(state, vm, plate) { plateMenu = null } }
    }
    if (state.workspace.lightPanel) {
        LightPanel(state.workspace.lightAzimuth, state.workspace.lightElevation, vm::setLight, { vm.setLightPanel(false) }, Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars).padding(end = 8.dp, bottom = 96.dp))
    }
    val pushPick = facePick?.takeIf { state.buildObject != null && vm.shapes.faceMode }
    val editSel = meshEditSel?.takeIf { state.workspace.tool is Tool.MeshEdit && it.version == state.workspace.scene.meshVersion.toLong() }
    if (pushPick != null || editSel != null) {
        // Push / pull: the picked face's outline (moved along with a drag) and its arrow; the distance beside the arrow's tip.
        // Mesh edit: the selection's crease edges and vertices the same way, its arrow at the centroid along its normal.
        val frame = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        LaunchedEffect(pushPick, editSel) { followView(frame) { view?.let { Triple(it.camera.viewKey(), it.faceD, it.faceArrow) } } }
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelLarge.copy(color = Color.White)
        // White on a dark edge: the theme colour was lost on a model in a filament of that colour (orange on orange, r735).
        val color = Color.White
        val typedMm by vm.scene.meshEditReading.collectAsState()
        typedMm?.takeIf { editSel != null }?.let { mm ->
            frame.longValue
            val vw = view
            val s = vw?.faceArrowScreen(vw.faceD.takeIf { vw.faceArrow != null } ?: 0f)
            if (s != null) LiveLabel(mm, "mm", -1, Math.toDegrees(kotlin.math.atan2((s[3] - s[1]).toDouble(), (s[2] - s[0]).toDouble())).toFloat(), null,
                Modifier.fillMaxSize().liveLabelAt(s[2], s[3]))
        }
        Canvas(Modifier.fillMaxSize()) {
            frame.longValue; faceTick.longValue
            val vw = view ?: return@Canvas
            val d0 = pushPick?.op?.d?.toFloat() ?: 0f
            val d = vw.faceD.takeIf { vw.faceArrow != null } ?: d0
            val normal = pushPick?.normal ?: editSel!!.normal
            val shift = normal * (d - d0)
            fun at(p: Vec3) = vw.camera.project(p + shift)?.let { androidx.compose.ui.geometry.Offset(it.first, it.second) }
            fun seg(p: Vec3, q: Vec3) {
                val a = at(p) ?: return
                val b = at(q) ?: return
                drawLine(Color.Black.copy(alpha = 0.6f), a, b, 3.5f.dp.toPx())
                drawLine(color, a, b, 1.5f.dp.toPx())
            }
            pushPick?.outline?.forEach { loop -> for (i in loop.indices) seg(loop[i], loop[(i + 1) % loop.size]) }
            editSel?.let { e ->
                val g = e.edges
                for (i in 0 until g.size / 6) seg(Vec3(g[6 * i], g[6 * i + 1], g[6 * i + 2]), Vec3(g[6 * i + 3], g[6 * i + 4], g[6 * i + 5]))
                val w = e.verts
                for (i in 0 until w.size / 3) at(Vec3(w[3 * i], w[3 * i + 1], w[3 * i + 2]))?.let {
                    drawCircle(Color.Black.copy(alpha = 0.5f), 4.dp.toPx(), it)
                    drawCircle(color, 2.5f.dp.toPx(), it)
                }
            }
            val s = vw.faceArrowScreen(d) ?: return@Canvas
            val base = androidx.compose.ui.geometry.Offset(s[0], s[1])
            val tip = androidx.compose.ui.geometry.Offset(s[2], s[3])
            val dir = (tip - base) / (tip - base).getDistance()
            val side = androidx.compose.ui.geometry.Offset(-dir.y, dir.x)
            val head = 10.dp.toPx()
            for ((w, c) in listOf(4.dp.toPx() to Color.Black.copy(alpha = 0.6f), 2.dp.toPx() to color)) {
                drawLine(c, base, tip, w)
                drawLine(c, tip, tip - dir * head + side * head * 0.6f, w)
                drawLine(c, tip, tip - dir * head - side * head * 0.6f, w)
            }
            drawCircle(Color.Black.copy(alpha = 0.6f), 5.dp.toPx(), base)
            drawCircle(color, 4.dp.toPx(), base)
            // A typed Move shows its own label (below, a node of its own).
            if (typedMm != null) return@Canvas
            // Travel from the arrow's base (the face's current distance), so a pushed face reads 0.0 again.
            val mm = (d - d0) * normal.length()
            val t = measurer.measure((if (mm > 0f) "+" else "") + "%.1f mm".format(mm), labelStyle)
            val pad = 4.dp.toPx()
            val tl = tip + dir * (t.size.height.toFloat()) - androidx.compose.ui.geometry.Offset(t.size.width / 2f, t.size.height / 2f)
            drawRoundRect(Color.Black.copy(alpha = 0.6f), tl - androidx.compose.ui.geometry.Offset(pad, pad / 2),
                androidx.compose.ui.geometry.Size(t.size.width + 2 * pad, t.size.height + pad), androidx.compose.ui.geometry.CornerRadius(pad))
            drawText(t, topLeft = tl)
        }
    }
    if (state.workspace.dimensions && !showPreview) DimensionOverlay(view, state.workspace.selection to state.workspace.selectedObject?.instances?.getOrNull(state.workspace.selection?.instance ?: 0)) { vm.scene.thinnestWall() }
    view?.section?.takeIf { it.panelOpen }?.let {
        // Below the top bar (and a camera hole in fullscreen portrait) and clear of the tool buttons down the left edge.
        SectionViewPanel(it, Modifier.align(androidx.compose.ui.Alignment.TopCenter)
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.only(androidx.compose.foundation.layout.WindowInsetsSides.Top)).padding(top = 72.dp, start = 80.dp, end = 8.dp).widthIn(max = 420.dp))
    }
    }

    val v = view ?: return
    DisposableEffect(v) { onDispose { savedCamera = v.camera.state() } }
    // Restored here, not in the factory: a new view can be made before the old one's onDispose has saved.
    val restored = remember(v) { savedCamera?.also(v.camera::restore) != null }
    val setup = state.device.setup
    val scene = state.workspace.scene

    LaunchedEffect(v, colors) { v.onGl { this.colors = colors } }
    LaunchedEffect(v, state.workspace.contactShadows) {
        v.onGl { contactShadows = state.workspace.contactShadows }
    }
    LaunchedEffect(v, state.workspace.realistic) { v.onGl { realistic = state.workspace.realistic } }
    LaunchedEffect(v, state.workspace.wireframe) { v.onGl { wireAll = state.workspace.wireframe } }
    // The lettering is that of Bambu Lab plates: other makers' printers with plate types get none.
    val plateTypes = scene.plates.indices.map { if (state.device.printerInfo?.isBambu == true) state.bedTypeOf(it) else null }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(v) { v.onGl { plateAlpha = ViewDefaults.PLATE_HD_ALPHA } }
    LaunchedEffect(v, state.workspace.plateUnderAlpha) { v.onGl { plateUnderAlpha = state.workspace.plateUnderAlpha } }
    LaunchedEffect(v, state.workspace.plateHd, plateTypes) {
        v.onGl {
            plateSurface = state.workspace.plateHd; plateLooks = plateTypes.map { PlateLook.of(it) }
            decalLoader = { name -> runCatching { appContext.assets.open("plate_decals/$name.png").use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull() }
        }
    }
    // The printer's own bed model (the vendor machine model's bed_model STL); none = the plain plate.
    val printerModel = state.device.value(PresetType.PRINTER, "printer_model")?.takeIf { it.isNotBlank() } ?: state.device.printerInfo?.model.orEmpty()
    val printerVendor = state.device.printerInfo?.vendor.orEmpty()
    val bedModelFile = produceState<java.io.File?>(null, printerModel, printerVendor) {
        value = withContext(Dispatchers.IO) { app.orcaandroid.render.BedModel.resolve(java.io.File(appContext.filesDir, "data/system"), printerVendor, printerModel) }
    }.value
    // The vendor's bed_texture (SVG/PNG), rasterised off the GL thread, uploaded once per printer change.
    val bedTexture = produceState<android.graphics.Bitmap?>(null, printerModel, printerVendor) {
        value = withContext(Dispatchers.IO) {
            app.orcaandroid.render.BedTexture.resolve(java.io.File(appContext.filesDir, "data/system"), printerVendor, printerModel)
                ?.let(app.orcaandroid.render.SvgRaster::load)
        }
    }.value
    LaunchedEffect(v, bedTexture) { v.onGl { setBedTexture(bedTexture) } }
    val look = if (state.workspace.plateHd && state.workspace.plateRealistic) BedLook.REAL else BedLook.DARK
    LaunchedEffect(v, bedModelFile, printerVendor, plateTypes, look) {
        v.onGl { bedLook = look; bedSurfaces = plateTypes.mapNotNull { look.surface(printerVendor, it) }; setBedModel(bedModelFile) }
    }
    // Layer lines: the print preset's first layer and layer heights (one value each; 0 = off).
    val layers = if (!state.workspace.layerLines) floatArrayOf(0f, 0f) else {
        fun mm(key: String) = state.device.value(PresetType.PRINT, key)?.split(',', ';')?.firstOrNull()?.trim()?.toFloatOrNull()?.takeIf { it > 0f } ?: 0.2f
        floatArrayOf(mm("initial_layer_print_height"), mm("layer_height"))
    }
    LaunchedEffect(v, layers[0], layers[1]) { v.onGl { layerLines = layers } }
    LaunchedEffect(v, state.workspace.supersample) {
        v.onGl { supersample = state.workspace.supersample }
    }
    val solo = state.inPaintShop
    LaunchedEffect(v, solo) { v.onGl { this.solo = solo } }
    val hidden = (state.workspace.tool as? Tool.Paint)?.takeIf { solo && it.kind == "color" }?.hidden ?: 0
    LaunchedEffect(v, hidden) { v.onGl { hiddenFilaments = hidden } }
    // The paint shop's view is smaller than the plate view: it frames the painted copy on entry (same view angles) and
    // Done puts the plate camera back.
    // The Build workspace does the same with its object.
    val focused = solo || state.isolated != null
    // The box to frame: the painted copy, or the build object's copies (null while the scene has none yet, so the effect runs again).
    val focusTarget: Pair<Vec3, Vec3>? = if (!focused) null else if (solo) state.workspace.selectedObject?.instances?.getOrNull(state.workspace.selection?.instance ?: 0)?.let { it.min to (it.min + it.size) }
        else state.isolated?.let { state.workspace.scene.objects.getOrNull(it) }?.instances?.takeIf { it.isNotEmpty() }?.map { it.shown }?.let { insts ->
            Vec3(insts.minOf { it.min.x }, insts.minOf { it.min.y }, insts.minOf { it.min.z }) to
                Vec3(insts.maxOf { it.min.x + it.size.x }, insts.maxOf { it.min.y + it.size.y }, insts.maxOf { it.min.z + it.size.z })
        }
    val focusPlate = if (solo) null else state.isolated?.let { state.workspace.scene.objects.getOrNull(it) }?.instances?.firstOrNull()?.plate
    LaunchedEffect(v, focused, focusTarget != null) {
        val plate = shopCamera
        if (focused && plate == null) {
            val box = focusTarget ?: return@LaunchedEffect
            // The live camera: the paint shop keeps this view (savedCamera may be from an older tab switch); a new view
            // (Build workspace) has savedCamera restored already (above).
            shopCamera = v.camera.state()
            shopPlate = focusPlate
            v.onGl { fitPending = box }
        } else if (!focused && plate != null) {
            val builderPlate = shopPlate
            shopCamera = null; shopPlate = null
            // Closing the builder frames the plate that holds the edited object (it may not be the one active before).
            if (builderPlate != null) v.onGl { frame(builderPlate) } else v.camera.restore(plate)
        }
    }
    LaunchedEffect(v, state.workspace.selectionStyle) {
        v.onGl { selectionStyle = state.workspace.selectionStyle }
    }
    LaunchedEffect(v) { v.onGl { shadowStrength = ViewDefaults.SHADOW_STRENGTH; shadowSoftMm = ViewDefaults.SHADOW_SOFT_MM; shadowBiasMm = ViewDefaults.SHADOW_BIAS_MM } }
    LaunchedEffect(v, state.workspace.lightAzimuth, state.workspace.lightElevation) {
        v.onGl { keyAzimuth = state.workspace.lightAzimuth; keyElevation = state.workspace.lightElevation; keyStrength = ViewDefaults.LIGHT_STRENGTH; cameraLight = ViewDefaults.CAMERA_LIGHT }
    }
    LaunchedEffect(v, state.workspace.pinchSpeed) { v.pinchSpeed = state.workspace.pinchSpeed }
    LaunchedEffect(v) { v.orbitInertia = ViewDefaults.ORBIT_INERTIA }
    // The guided first part: aim at the bracket's hole (a 14 mm box, 60 degrees up, 40 % down the view between the guide bar and
    // the tool card) once the room's own fit has landed. The user's pinch and orbit afterwards are theirs.
    LaunchedEffect(v) {
        vm.guide.aimRequest.collect { box ->
            if (box == null) return@collect
            var tries = 0
            while (v.renderer.fitPending != null && tries++ < 40) kotlinx.coroutines.delay(50)
            v.camera.aimAt(box.first, box.second, pitch = 60f, heightFraction = 0.4f)
            vm.guide.aimRequest.value = null
        }
    }
    LaunchedEffect(v, state.workspace.wheelSpeed) { v.wheelSpeed = state.workspace.wheelSpeed }
    LaunchedEffect(v, state.workspace.perspective) { v.camera.perspective = state.workspace.perspective }
    LaunchedEffect(v, state.workspace.pen) { v.pen = state.workspace.pen }
    // The Build workspace's selection is shapes: their handles and rings always show (groups scale by corners only), on the
    // selected volumes' mesh box in the copy last tapped or dragged.
    val building = state.buildObject != null
    val buildCopy by vm.shapes.buildCopy.collectAsState()
    val buildGroupCopies by vm.shapes.buildGroupCopies.collectAsState()
    val buildGizmo = if (!building) null else remember(state.workspace.scene, state.design.scad?.selected, state.design.scad?.shapes, buildCopy, buildGroupCopies) { vm.shapes.buildGizmoTarget() }
    LaunchedEffect(v, building) { v.gizmoOnMesh = building }
    // Without OpenSCAD in the build a resize can't render, so its handles stay away.
    val openscadAvailable by vm.scad.openscadAvailable.collectAsState()
    LaunchedEffect(v, state.workspace.resizing, showPreview, building, buildGizmo, openscadAvailable) {
        v.resizeMode = if (building) buildGizmo != null && openscadAvailable else state.workspace.resizing && !showPreview
    }
    // Build: the lift dot above the selection moves the shapes up or down.
    LaunchedEffect(v, building, buildGizmo) { v.liftMode = building && buildGizmo != null }
    LaunchedEffect(v, building, vm.shapes.faceMode, facePick, meshEditSel, state.workspace.tool is Tool.MeshEdit, showPreview, scene.meshVersion) {
        if (!building && vm.shapes.faceMode) vm.shapes.setPushPull(false)
        // The arrow starts at the middle of the face's outer outline.
        v.faceArrow = facePick?.takeIf { building && vm.shapes.faceMode }?.let { p ->
            val l = p.outline.first()
            PlateView.FaceArrow(l.fold(Vec3.ZERO) { a, b -> a + b } * (1f / l.size), p.normal, p.op.d.toFloat())
        } ?: meshEditSel?.takeIf { state.workspace.tool is Tool.MeshEdit && !showPreview && it.version == scene.meshVersion.toLong() }?.let { PlateView.FaceArrow(it.centroid, it.normal, 0f, endsOnSwap = false) }
    }
    LaunchedEffect(v, state.workspace.rotating, showPreview, building, buildGizmo) {
        v.rotateMode = if (building) buildGizmo != null else state.workspace.rotating && !showPreview
    }
    // Plate numbers always; the plate icons only while arranging (Prepare).
    val atlas = rememberBadgeAtlas(scene.plates.size)
    val badges = if (showPreview) emptyList()
        else listOfNotNull(PlateBadge.DELETE.takeIf { scene.plates.size > 1 }, PlateBadge.ARRANGE, PlateBadge.MENU)
    LaunchedEffect(v, atlas, badges) { v.onGl { setBadges(atlas, badges) } }
    // Clumping detection (a print setting) makes the printer's probe area a keep-out, as on the desktop (Plater::get_enable_wrapping_detection).
    val wrapping = setup?.wrappingExclude?.takeIf { state.device.value(PresetType.PRINT, "enable_wrapping_detection") == "1" } ?: FloatArray(0)
    LaunchedEffect(v, setup?.bed, setup?.bedExclude, wrapping.contentHashCode(), scene.nozzleUnreached, scene.plates.map { it.originX to it.originY }) {
        val bed = setup?.bed ?: return@LaunchedEffect
        val origins = scene.plates.map { it.originX to it.originY }
        // A camera kept from before the printer changed on another tab aims at the old bed: frame the new one.
        val otherBed = savedBed?.contentEquals(bed) == false
        savedBed = bed
        v.onGl {
            val first = plateOriginsCount == 0
            setBed(bed, origins, setup.bedExclude, scene.nozzleUnreached, wrapping)
            plateOriginsCount = origins.size
            if (first && (!restored || otherBed)) frame(state.workspace.activePlate)
        }
    }
    // Live sculpt: the stroke's changed triangles go straight into the scene buffer.
    LaunchedEffect(v) { vm.scene.meshPatches.collect { p -> v.onGl { applyPatch(p) } } }
    // The brush ring, at the brush's size (Ctrl+wheel resizes it in place): sculpt brushes and the paint brushes with a size.
    val sculptCursor by vm.scene.sculptCursor.collectAsState()
    val sculptRadius = (state.workspace.tool as? Tool.Sculpt)?.radius
        ?: (state.workspace.tool as? Tool.Paint)?.takeIf { it.shape == "sphere" || it.shape == "circle" }?.radius
    // Reshape size drag (edge menu brush strip / slider): the ring stays at the last brush point while the finger is down; with
    // none yet, at the part under the view's centre (no ring when the centre misses the part).
    val sizing = app.orcaandroid.ui.prepare.BrushSizeDrag.active && state.workspace.tool is Tool.Sculpt
    val lastCursor = remember(state.workspace.selection?.obj) { arrayOfNulls<Pair<app.orcaandroid.core.Vec3, app.orcaandroid.core.Vec3>>(1) }
    LaunchedEffect(v, sizing) {
        if (sizing && lastCursor[0] == null && v.width > 0) vm.scene.sculptHover(v.camera.ray(v.width / 2f, v.height / 2f))
        else if (!sizing && lastCursor[0] != null && sculptCursor == lastCursor[0]) vm.scene.sculptHover(null)
    }
    LaunchedEffect(v, sculptCursor, sculptRadius, sizing) {
        if (sculptCursor != null) lastCursor[0] = sculptCursor
        val c = (sculptCursor ?: lastCursor[0]?.takeIf { sizing })?.takeIf { sculptRadius != null }
        val ring = c?.let { (p, n) -> floatArrayOf(p.x, p.y, p.z, n.x, n.y, n.z, sculptRadius!!) }
        v.onGl { brushCursor = ring }
    }
    LaunchedEffect(v, scene.meshVersion, scene.meshFile) {
        if (scene.meshFile.isEmpty()) return@LaunchedEffect
        val mesh = withContext(Dispatchers.IO) { FloatData.loadMesh(scene.meshFile) }
        val version = scene.meshVersion
        v.onGl { setMesh(mesh, version) }
        // A finished drag: the moved mesh is queued first, so the old offset goes away without a jump back.
        livePreview.meshLanded(v, version.toLong())
    }
    // Build: a failed render (OpenSCAD missing, a piece error) brings no mesh; the preview ends instead of holding a shape
    // the plate never shows. The design keeps the change (the editor's status says why the plate did not follow).
    LaunchedEffect(v) {
        var seen = vm.scad.buildFailures.value
        vm.scad.buildFailures.collect { n -> if (n != seen) { seen = n; livePreview.end(v) } }
    }
    // Eye toggle: the OpenSCAD design shown see-through, standing in the middle of the active plate (other objects hidden).
    // A shape design placed as pieces shows its object instead (the Build workspace).
    val ghost = state.design.scad?.preview?.takeIf { state.design.scadOnPlate && !state.design.scadHidden && state.chrome.screen == app.orcaandroid.ui.Screen.PREPARE && !building }
    val plate = scene.plates.getOrNull(state.workspace.activePlate)
    LaunchedEffect(v, ghost, plate?.originX, plate?.originY, setup?.bed) {
        val bed = setup?.bed
        val data = if (ghost == null || plate == null || bed == null || bed.size < 4) null else withContext(Dispatchers.Default) {
            val xs = bed.filterIndexed { i, _ -> i % 2 == 0 }
            val ys = bed.filterIndexed { i, _ -> i % 2 == 1 }
            ghostData(ghost, plate.originX + (xs.min() + xs.max()) / 2, plate.originY + (ys.min() + ys.max()) / 2)
        }
        v.onGl { setGhost(data) }
    }
    LaunchedEffect(v, scene.paintVersion, scene.paintFile) {
        if (scene.paintFile.isEmpty()) return@LaunchedEffect
        val start = android.os.SystemClock.elapsedRealtime()
        val paint = withContext(Dispatchers.IO) { FloatData.loadMesh(scene.paintFile) }
        val read = android.os.SystemClock.elapsedRealtime() - start
        // Slow reads show next to the engine's "paint:" timings in logcat (paint lag, user r316).
        if (read > 20) android.util.Log.w("OrcaRender", "paint mesh read $read ms")
        v.onGl { setPaint(paint) }
    }
    LaunchedEffect(v, result?.previewDir, result?.gcodeFile) {
        val data = result?.let { PreviewData.load(it.previewDir) }
        preview = data
        val dir = result?.previewDir
        v.onGl { setPreview(data) { if (dir != null) previewOutOfMemory(dir, it) } }
    }
    // The other sliced plates stay on screen next to the selected one (whole; the layer sliders drive the selected plate).
    val extraCache = remember { HashMap<String, PreviewData>() }
    val extraKey = if (showPreview && state.slicing.external == null) state.slicing.results.filter { it.key != state.slicing.previewPlate }.map { Triple(it.key, it.value.previewDir, it.value.gcodeFile) } else emptyList()
    LaunchedEffect(v, extraKey, extraKey.map { (plate) -> state.slicing.results[plate]?.let { it.originX to it.originY } }, state.slicing.preview.scheme) {
        val list = extraKey.mapNotNull { (plate, dir, gcode) ->
            val r = state.slicing.results[plate] ?: return@mapNotNull null
            val data = extraCache["$dir|$gcode"]
                ?: PreviewData.load(dir)?.also { extraCache["$dir|$gcode"] = it }
                ?: return@mapNotNull null
            PreviewExtra(data, floatArrayOf(r.originX, r.originY), r.ranges[schemeKey(state.slicing.preview.scheme)] ?: (0f to 1f)) { previewOutOfMemory(dir, it) }
        }
        extraCache.keys.retainAll(extraKey.map { "${it.second}|${it.third}" }.toSet())
        v.onGl { setPreviewExtras(list) }
    }
    // A slice that was cancelled or failed leaves the selected plate without toolpaths: the others may fit now.
    val nothingComing = result == null && state.slicing.slice == SliceStatus.Idle
    LaunchedEffect(v, nothingComing) { if (nothingComing) v.onGl { retrySkippedExtras() } }
    // Also a background slice: it needs the same memory. The pause spans the moment between two plates of Slice all, so the
    // toolpaths don't come back only to leave again.
    val sliceRuns = state.slicing.slice is SliceStatus.Running
    LaunchedEffect(v, sliceRuns) {
        if (!sliceRuns) delay(300)
        v.onGl { this.sliceRuns = sliceRuns }
    }
    // Follow the active plate when it changes (a new plate, a deleted one), not only on a chip tap.
    var framedPlate by remember { mutableIntStateOf(-1) }
    LaunchedEffect(v, state.workspace.activePlate) {
        val plate = state.workspace.activePlate
        // A view with a restored camera also brings the active plate on screen (it may have changed meanwhile).
        val move = framedPlate != plate && (framedPlate >= 0 || restored)
        framedPlate = plate
        // A plate already on screen becomes active without moving the camera (user, 2026-10-13); double tap frames it.
        v.onGl { activePlate = plate }
    }
    // A new object alone on its plate (an import onto a project gets a plate of its own, FileController.useEmptyPlate) that
    // the view does not show: frame that plate, so what was just added is on screen. A plate in view keeps the camera, and
    // the builder / focus room frame their own object.
    var seenObjects by remember { mutableIntStateOf(-1) }
    LaunchedEffect(v, scene.objects.size) {
        val prev = seenObjects
        seenObjects = scene.objects.size
        // Skips the first composition and a restore into an empty view (the restored camera stays).
        if (prev <= 0 || scene.objects.size <= prev || state.design.scad != null || state.workspace.focus != null) return@LaunchedEffect
        val plate = scene.objects.last().instances.firstOrNull()?.plate?.takeIf { it >= 0 } ?: return@LaunchedEffect
        if (scene.objects.dropLast(1).any { o -> o.instances.any { it.plate == plate } }) return@LaunchedEffect
        v.onGl { if (!plateInView(plate)) frame(plate) }
    }
    // Undo / redo that changed another plate than the shown one: frame it, so the change is seen (a plate in view keeps the camera).
    // The plate may be new to the view (an undo that brings a deleted plate back): the view learns the plates with the scene
    // (the setBed effect above), so this asks again on the next frame until it knows the plate, else frame() would show all.
    LaunchedEffect(v) {
        vm.scene.revealPlate.collect { plate ->
            repeat(REVEAL_TRIES) {
                val known = CompletableDeferred<Boolean>()
                v.onGl {
                    if (plateOriginsCount > plate) { if (!plateInView(plate)) frame(plate); known.complete(true) } else known.complete(false)
                }
                if (known.await()) return@collect
                delay(REVEAL_RETRY_MS)
            }
        }
    }
    LaunchedEffect(v, state.device.filaments) {
        val cols = state.device.filaments.map { hexToRgb(it.color ?: "#FF7F27") }
        val mats = state.device.filaments.map { FilamentMaterial.entries.firstOrNull { m -> m.name == it.look } ?: FilamentMaterial.of(it.preset, it.overrides["filament_type"]) }
        v.onGl { filamentColors = cols; filamentMaterials = mats }
    }
    val build = state.buildObject?.let { scene.objects.getOrNull(it) }
    // The isolate view: the build object, or in the focus room the object a mesh tool works on (the engine's build object, see AppViewModel).
    val isolate = state.isolated?.let { scene.objects.getOrNull(it) }
    LaunchedEffect(v, isolate != null) { v.onGl { buildSolo = isolate != null } }
    LaunchedEffect(v, state.design.buildOthers) { v.onGl { buildOthers = state.design.buildOthers } }
    // Assemble space: the floor and printer ghost centre on the build object's shown copies.
    val focusBox = isolate?.instances?.takeIf { it.isNotEmpty() }?.map { it.shown }?.let { s ->
        listOf(s.minOf { it.min.x }, s.minOf { it.min.y }, s.minOf { it.min.z },
            s.maxOf { it.min.x + it.size.x }, s.maxOf { it.min.y + it.size.y }, s.maxOf { it.min.z + it.size.z })
    }
    val printHeight = state.device.printHeight()
    LaunchedEffect(v, focusBox, state.design.buildPrinter, printHeight) {
        val focus = focusBox?.toFloatArray(); val ghost = state.design.buildPrinter; val h = printHeight
        v.onGl { buildFocus = focus; printerGhost = ghost; printerHeight = h }
    }
    LaunchedEffect(v, build != null, state.design.snapBuild, state.workspace.snapPrepare) { v.snapOn = if (build != null) state.design.snapBuild else state.workspace.snapPrepare }
    LaunchedEffect(v, state.workspace.moveLock) { v.axisLock = state.workspace.moveLock }
    // Build workspace: the selected shapes' volumes are the selection; a drag starts on the object's box (the pick decides).
    LaunchedEffect(v, build, state.design.scad?.selected, state.design.scad?.shapes, buildCopy, buildGroupCopies) {
        if (build == null) { v.dragSnap = null; v.onGl { boxOverride = null; buildCopies = null }; return@LaunchedEffect }
        val ids = vm.scad.buildSelectedIds(build)
        // Shapes inside a group: the gizmos sit on their own box, not the group's mesh.
        val box = vm.shapes.buildGizmoBox()?.let { (lo, hi) -> floatArrayOf(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z) }
        // Several copies share the volume ids: the gizmos take the active copy's share of the mesh box.
        val copies = build.instances.takeIf { it.size > 1 }?.let { list ->
            list.flatMap { it.shown.offset.let { o -> listOf(o.x, o.y, o.z) } }.toFloatArray() to buildCopy.coerceIn(0, list.size - 1)
        }
        livePreview.selection.run {}
        v.onGl { selectedIds = ids; boxOverride = box; buildCopies = copies }
        // The design pose's box: Build draws and picks the copies there, not where they lie on the plate.
        v.selectedBounds = if (ids.isEmpty()) emptyList() else build.instances.map { it.shown.let { s -> s.min to (s.min + s.size) } }
        val target = vm.shapes.buildGizmoTarget()
        val shapes = state.design.scad?.shapes
        v.resizeAxes = target?.let { (inst, tops) -> shapes?.let { app.orcaandroid.scad.BuildTransform.axesFree(it, inst, tops, buildGroupCopies) } } ?: true
        // Only the rings the commit can take: a ring repeat turns about its own Z only.
        v.rotateAxes = target?.let { (inst, tops) -> shapes?.let { app.orcaandroid.scad.BuildTransform.turnAxes(it, inst, tops, buildGroupCopies) } } ?: booleanArrayOf(true, true, true)
        v.towerBoxes = emptyList()
        // A body drag sticks the selection's edges and middle to the other shapes' edges and middles.
        v.dragSnap = vm.shapes.buildSnapBoxes()
    }
    LaunchedEffect(v, state.workspace.selection, state.workspace.multiSelection, scene, build != null, setup?.bed) {
        if (build != null) return@LaunchedEffect
        val items = state.workspace.selectedItems
        val ids = FloatArray(items.size) { (items[it].obj * INSTANCE_ID_STRIDE + items[it].instance).toFloat() }
        // A tap while a released move is applied: its offset moves what is selected, so the tapped object would jump and the moved one go back.
        livePreview.selection.run { v.onGl { selectedIds = ids } }
        v.towerBoxes = scene.plates.mapNotNull { p -> p.tower?.let { t ->
            val lo = Vec3(p.originX + t[0], p.originY + t[1], 0f)
            TowerBox(p.index, lo, Vec3(lo.x + t[2], lo.y + t[3], t[4]))
        } }
        val insts = items.mapNotNull { s -> scene.objects.getOrNull(s.obj)?.instances?.getOrNull(s.instance) }
        v.selectedBounds = insts.map { it.min to (it.min + it.size) }
        v.resizeAxes = insts.singleOrNull()?.let { ownAxes(it.rotation) != null } ?: true
        v.rotateAxes = booleanArrayOf(true, true, true)
        // Smart guides: a body drag sticks the selection's edges and middle to the plate's edges and middle and to the other objects' edges and middles.
        v.dragSnap = insts.firstOrNull()?.let { first ->
            val plate = scene.plates.getOrNull(first.plate.takeIf { it >= 0 } ?: state.workspace.activePlate)
            if (plate == null) null else {
                val lo = Vec3(insts.minOf { it.min.x }, insts.minOf { it.min.y }, insts.minOf { it.min.z })
                val hi = Vec3(insts.maxOf { it.min.x + it.size.x }, insts.maxOf { it.min.y + it.size.y }, insts.maxOf { it.min.z + it.size.z })
                val bed = scene.plateBox(plate, setup?.bed)
                val sel = items.map { it.obj to it.instance }.toSet()
                val others = arrayListOf(bed)
                scene.objects.forEachIndexed { o, obj -> obj.instances.forEachIndexed { i, inst ->
                    if ((o to i) !in sel && inst.plate == first.plate) others.add(inst.min to (inst.min + inst.size))
                } }
                DragSnap(lo, hi, others, mid = true)
            }
        }
    }
    LaunchedEffect(v, state.workspace.tool, showPreview, state.workspace.overhangView, state.workspace.overhangDrag, state.device.value(PresetType.PRINT, "support_threshold_angle")) {
        v.mode = when {
            showPreview -> InteractionMode.VIEW
            else -> when (state.workspace.tool) {
            is Tool.Paint -> if (state.workspace.tool.shape == "gap") InteractionMode.VIEW else InteractionMode.PAINT
            is Tool.Sculpt -> InteractionMode.PAINT
            is Tool.MeshEdit -> InteractionMode.EDIT
            // Brim ears: taps only, like lay on face.
            Tool.LayOnFace, is Tool.BrimEars -> InteractionMode.LAY_ON_FACE
            Tool.Measure -> InteractionMode.MEASURE
            else -> InteractionMode.NAVIGATE
            }
        }
        // The cut tool's plane: a disc round the object's middle, at the cut height, turned by the tilt.
        val cutGeom = (state.workspace.tool as? Tool.Cut)?.takeIf { !showPreview }?.let { t ->
            state.workspace.selectedObject?.instances?.getOrNull(state.workspace.selection?.instance ?: 0)?.let { i ->
                PlateView.CutGeom(Vec3(i.min.x + i.size.x / 2 + t.dx, i.min.y + i.size.y / 2 + t.dy, t.z), i.size.length() / 2 * 1.1f, t.rot)
            }
        }
        v.cutGeom = cutGeom
        v.onGl {
            cutDisc = cutGeom?.let { CutPlane.disc(it.c, it.r, it.rot) }
            cutBand = cutGeom?.let { CutPlane.band(it.c, it.rot) }
            cutRings = cutGeom?.let { floatArrayOf(it.c.x, it.c.y, it.c.z, it.r) }
            cutXrayPanel = cutGeom != null && (state.workspace.tool as? Tool.Cut)?.placing == true
        }
        val cut = (state.workspace.tool as? Tool.Paint)?.takeIf { it.guardOn && !showPreview }?.let { t ->
            // The paint guard plane, drawn as the cut plane.
            state.workspace.selectedObject?.instances?.getOrNull(state.workspace.selection?.instance ?: 0)?.let { i ->
                floatArrayOf(i.min.x - 5, i.min.y - 5, i.min.x + i.size.x + 5, i.min.y + i.size.y + 5, t.guardZ)
            }
        }
        val highlight = (state.workspace.tool as? Tool.Paint)?.takeIf { !showPreview && it.kind == "support" }?.highlight ?: 0f
        // "Show overhangs": every part, at the support threshold angle (0 = auto: tree supports' 30).
        val viewAngle = if (!state.workspace.overhangView || showPreview) 0f
            else (state.workspace.overhangDrag ?: state.device.value(PresetType.PRINT, "support_threshold_angle")?.toFloatOrNull() ?: 30f).let { if (it < 0.5f) 30f else it }
        v.onGl { cutPlane = cut; overhangHighlight = if (highlight > 0f) highlight else viewAngle; overhangAll = highlight <= 0f && viewAngle > 0f }
    }
    // Check mesh: the problem spots stay up until another copy is selected.
    val marks by vm.scene.meshMarkers.collectAsState()
    LaunchedEffect(v, marks, state.workspace.selection, state.workspace.scene) {
        // The spots follow the copy's moves; a turn, scale or mirror makes them wrong, so they go.
        val base = vm.scene.checkBase
        val now = state.workspace.selection?.let { s -> state.workspace.scene.objects.getOrNull(s.obj)?.instances?.getOrNull(s.instance) }
        fun near(a: Vec3, b: Vec3) = (a - b).length() < 1e-3f
        val unchanged = base != null && now != null && near(now.rotation, base.rotation) && near(now.scale, base.scale) &&
            near(now.mirror, base.mirror) && near(now.size, base.size)
        if (marks != null && (marks?.first != state.workspace.selection || !unchanged)) vm.scene.clearMeshMarkers()
        val data = marks?.takeIf { it.first == state.workspace.selection && unchanged }?.second
        val shift = if (data != null && base != null && now != null) now.min - base.min else Vec3.ZERO
        v.onGl { meshMarkers = data; meshMarkerShift = floatArrayOf(shift.x, shift.y, shift.z) }
    }
    // Regions view: the selected copy's crease lines, again after the model or the angle changes (a paint stroke changes
    // the scene too, but the lines only depend on the geometry; recomputing them is cheap next to a stroke).
    val regions = (state.workspace.tool as? Tool.Paint)?.takeIf { it.shape == "regions" && !showPreview }
    val regionAngle = regions?.edgeAngle?.takeIf { it > 0f } ?: 30f
    // The View menu's edge outline: the same lines for every copy on the active plate (the Regions view wins on the selected copy).
    val outline = state.workspace.edgeOutline && regions == null && !showPreview
    LaunchedEffect(v, regions != null, outline, regionAngle, state.workspace.selection, scene.objects, state.workspace.activePlate) {
        val lines = if (regions != null) runCatching { vm.scene.creaseLines(regionAngle) }.getOrNull()
            else if (outline) runCatching { vm.scene.plateCreaseLines(regionAngle) }.getOrNull() else null
        v.onGl { creaseLines = lines }
    }
    // Section view: the plane sweeps the bounding box of the active plate's objects, else of all objects
    // (GLCanvas3D::_get_section_view_plane, volumes_bounding_box(true)).
    val bounds = remember(scene.objects, state.workspace.activePlate) {
        val all = scene.objects.flatMap { it.instances }
        val boxes = all.filter { it.plate == state.workspace.activePlate }.ifEmpty { all }
        if (boxes.isEmpty()) null else
            Vec3(boxes.minOf { it.min.x }, boxes.minOf { it.min.y }, boxes.minOf { it.min.z }) to
                Vec3(boxes.maxOf { it.min.x + it.size.x }, boxes.maxOf { it.min.y + it.size.y }, boxes.maxOf { it.min.z + it.size.z })
    }
    val section = v.section
    LaunchedEffect(v, section.ratio, section.normal, bounds) {
        val plane = bounds?.let { (min, max) -> section.plane(min, max) }
        section.current = plane
        v.onGl { this.section = plane }
    }
    // Compose's density (the UI scale), as the overlay's frame uses.
    val loupeDensity = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(v, state.workspace.loupe?.x, state.workspace.loupe?.y) {
        val l = state.workspace.loupe
        val r = l?.let { loupeInset(it.x, it.y, v.width.toFloat(), v.height.toFloat(), loupeDensity) }
        v.onGl { loupe = if (l == null || r == null) null else floatArrayOf(l.x, l.y, r[0], r[1], r[2]) }
    }
    val measuring = state.workspace.tool == Tool.Measure
    LaunchedEffect(v, state.workspace.loupe?.feature, measuring) {
        val f = state.workspace.loupe?.feature?.takeIf { measuring }
        val c = snapColor(f?.kind)
        v.onGl { snapLines = f?.lines; snapColor = floatArrayOf(c.red, c.green, c.blue) }
    }
    // Brim ears: read again after every change of the plate, of the selected copy or of the brim setting.
    val brimEarsOn = state.workspace.tool is Tool.BrimEars
    LaunchedEffect(brimEarsOn, state.workspace.scene, state.workspace.selection, state.device.value(PresetType.PRINT, "brim_type")) {
        if (brimEarsOn) vm.scene.refreshBrimEars()
    }
    LaunchedEffect(v, state.workspace.brimEars, brimEarsOn, showPreview) {
        val ears = state.workspace.brimEars?.ears?.takeIf { brimEarsOn && !showPreview && it.isNotEmpty() }
            ?.flatMap { listOf(it.x, it.y, it.radius, if (it.valid) 1f else 0f) }?.toFloatArray()
        v.onGl { brimEars = ears }
    }
    val measureLine = state.workspace.measureLine
    LaunchedEffect(v, state.workspace.measure, state.workspace.loupe?.point, measureLine, measuring) {
        // The line ends where a click would place B (a ring: its centre).
        val pts = if (!measuring) emptyList() else (state.workspace.measure.map { it.point } + listOfNotNull(state.workspace.loupe?.let { it.preview?.point ?: it.point })).takeLast(2)
            .map { floatArrayOf(it.x, it.y, it.z) }
        val lock = measureLine?.takeIf { measuring }?.third?.let { l -> val c = measureLockColor(l.axis); floatArrayOf(l.foot.x, l.foot.y, l.foot.z, c.red, c.green, c.blue) }
        v.onGl { measurePoints = pts; measureLock = lock }
    }
    LaunchedEffect(v, showPreview, result, state.slicing.preview, preview, extraKey.isEmpty()) {
        val p = state.slicing.preview
        val data = preview
        val style = PreviewStyle(
            scheme = p.scheme,
            hiddenRoles = p.hiddenRoles,
            range = result?.ranges?.get(schemeKey(p.scheme)) ?: (0f to 1f),
            showTravels = p.showTravels,
            showRetracts = p.showRetracts,
            showSeams = p.showSeams,
        )
        val range = if (result != null && data != null)
            previewRange(result, p.layerLow, p.layerHigh, p.moveEnd, data)
        else PreviewRange()
        v.onGl {
            this.showPreview = showPreview && (result != null || extraKey.isNotEmpty())
            previewOrigin = floatArrayOf(result?.originX ?: 0f, result?.originY ?: 0f)
            previewStyle = style
            previewRange = range
        }
    }
}

/**
 * Redraws what reads [frame] once per display frame while [key] (the camera's view and what else the drawing takes from the 3D
 * view) changes. Without the check these drawings had the whole window redrawn at the display's rate over a still view.
 */
internal suspend fun followView(frame: androidx.compose.runtime.MutableLongState, key: () -> Any?) {
    var seen: Any? = null
    while (true) androidx.compose.runtime.withFrameNanos {
        val now = key()
        if (now != seen) { seen = now; frame.longValue = it }
    }
}

/** ranges key of a colour scheme index (see PreviewStyle.scheme). */
fun schemeKey(scheme: Int) = when (scheme) {
    1 -> "speed"; 2 -> "height"; 3 -> "width"; 4 -> "fan"; 5 -> "temperature"; 6 -> "volumetric"; else -> ""
}

/** Frames plate [plate] of the given view. */
/**
 * The 3D view's camera when its view went away (the OpenSCAD design view replaced it, the screen turned), so the
 * next view looks the same instead of framing plate 1 again.
 */
private var savedCamera: FloatArray? = null
/** The bed the 3D view last showed. */
private var savedBed: FloatArray? = null

/** The plate camera from before the paint shop or the Build workspace, restored when it closes. */
private var shopCamera: FloatArray? = null

/** The plate of the Build workspace's object while it is open (null in the paint shop). */
private var shopPlate: Int? = null

/**
 * How long a released Build move / resize / turn (or an engine move still running) waits for its new mesh before it lets
 * go. Only a safety net: the mesh, a failed render ([app.orcaandroid.ui.ScadController.buildFailures]) or a commit that
 * changed nothing end it first.
 */
private const val BUILD_RENDER_WAIT = 30_000L

/**
 * The live preview a released drag leaves on screen (its offset, scale or turn) until its result shows. Each release
 * [hold]s it under a new number, which drops the earlier gesture's timer, so an old timer never ends a newer preview; it
 * ends with the first newer mesh, a failed render or the timer ([end]), all three preview fields together. Main thread only.
 */
private class LivePreview {
    private var gen = 0L
    private var waiting = false
    /** The scene mesh version when the newest gesture was released: only a newer mesh ends its preview. */
    private var heldAt = Long.MIN_VALUE
    private var timer: Runnable? = null
    /** The Prepare selection, which waits for the end. */
    val selection = HeldChange()

    /**
     * A gesture was released with scene mesh version [meshVersion]: its preview stays until [end], at most [wait] ms.
     * Returns the gesture's number, for [expire].
     */
    fun hold(v: PlateView, meshVersion: Long, wait: Long): Long {
        val mine = ++gen
        waiting = true
        selection.hold()
        heldAt = meshVersion
        restart(v, mine, wait)
        return mine
    }

    /** Gesture [mine]'s preview, if still the waiting one, ends after [wait] ms instead (its work is done, the mesh is due). */
    fun expire(v: PlateView, mine: Long, wait: Long) { if (mine == gen && waiting) restart(v, mine, wait) }

    private fun restart(v: PlateView, mine: Long, wait: Long) {
        timer?.let { v.removeCallbacks(it) }
        timer = Runnable { if (gen == mine) end(v) }.also { v.postDelayed(it, wait) }
    }

    /** A mesh of version [meshVersion] was uploaded: ends the waiting preview when it is newer than the release. */
    fun meshLanded(v: PlateView, meshVersion: Long) { if (meshVersion > heldAt) end(v) }

    /** Ends the waiting preview now (no mesh is coming, or the render failed). */
    fun end(v: PlateView) {
        timer?.let { v.removeCallbacks(it) }
        timer = null
        if (!waiting) return
        waiting = false
        v.onGl { dragOffset = floatArrayOf(0f, 0f, 0f); resizeScale = floatArrayOf(1f, 1f, 1f); rotateMatrix = null }
        selection.release()
    }
}

/**
 * For a copy turned [rotation] (degrees, applied X then Y then Z as the engine's Geometry::rotation_transform) only in
 * 90 degree steps: for each world axis the copy's own axis along it. Null for other turns, where one world axis can't be
 * scaled alone.
 */
internal fun ownAxes(rotation: Vec3): IntArray? {
    fun cs(deg: Float): Pair<Int, Int>? {
        val q = deg / 90f
        val k = Math.round(q)
        if (kotlin.math.abs(q - k) > 0.01f) return null
        return when (Math.floorMod(k, 4)) { 0 -> 1 to 0; 1 -> 0 to 1; 2 -> -1 to 0; else -> 0 to -1 }
    }
    val (cx, sx) = cs(rotation.x) ?: return null
    val (cy, sy) = cs(rotation.y) ?: return null
    val (cz, sz) = cs(rotation.z) ?: return null
    fun mul(a: Array<IntArray>, b: Array<IntArray>) = Array(3) { i -> IntArray(3) { j -> (0..2).sumOf { a[i][it] * b[it][j] } } }
    val rx = arrayOf(intArrayOf(1, 0, 0), intArrayOf(0, cx, -sx), intArrayOf(0, sx, cx))
    val ry = arrayOf(intArrayOf(cy, 0, sy), intArrayOf(0, 1, 0), intArrayOf(-sy, 0, cy))
    val rz = arrayOf(intArrayOf(cz, -sz, 0), intArrayOf(sz, cz, 0), intArrayOf(0, 0, 1))
    val r = mul(rz, mul(ry, rx))
    return IntArray(3) { i -> (0..2).first { r[i][it] != 0 } }
}

fun PlateView.framePlate(plate: Int, top: Boolean = false) = onGl { frame(plate, top) }

/** Brings plate [plate] into view: the camera stays when its centre is already on screen (user, 2026-10-13). */
fun PlateView.showPlate(plate: Int) = Unit // selecting a plate no longer moves the camera (user, 2026-10-15)

/** [mesh] (position + normal per vertex) as scene-mesh vertices of type 98, centred on (cx, cy) and standing on the bed. */
private fun ghostData(mesh: app.orcaandroid.render.PreviewMesh, cx: Float, cy: Float): FloatData {
    val src = mesh.data.duplicate().apply { rewind() }
    val vertices = src.limit() / 6
    val out = FloatData.directFloats(vertices * 8)
    val dx = cx - (mesh.min.x + mesh.max.x) / 2
    val dy = cy - (mesh.min.y + mesh.max.y) / 2
    val dz = -mesh.min.z
    repeat(vertices) {
        out.put(src.get() + dx); out.put(src.get() + dy); out.put(src.get() + dz)
        out.put(src.get()); out.put(src.get()); out.put(src.get())
        out.put(-1f); out.put(98f)
    }
    out.rewind()
    return FloatData(out, 8)
}
