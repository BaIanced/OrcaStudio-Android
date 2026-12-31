package app.orcaandroid.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.orcaandroid.R
import app.orcaandroid.core.Instance
import app.orcaandroid.core.Vec3
import app.orcaandroid.render.DragSnap
import app.orcaandroid.render.RotateGizmo
import app.orcaandroid.scad.Bounds
import app.orcaandroid.scad.BuildTransform
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.Dim
import app.orcaandroid.scad.FitPresets
import app.orcaandroid.scad.OpenDrawing
import app.orcaandroid.scad.P2
import app.orcaandroid.scad.Part
import app.orcaandroid.scad.Repeat
import app.orcaandroid.scad.SavedParts
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import app.orcaandroid.scad.Sketch
import app.orcaandroid.scad.SketchPart
import app.orcaandroid.scad.Stl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The shape builder's edits (no code): add, move, group, cut, align, repeat, sliders, with undo.
 * Every change goes through [commit], which regenerates the OpenSCAD code ([ScadController.setShapes]).
 */
class ShapeController(private val store: Store, private val scad: ScadController) {
    private val undo = ArrayDeque<Pair<ShapeDesign, List<Int>>>()
    private val redo = ArrayDeque<Pair<ShapeDesign, List<Int>>>()
    private var undoOwner: ShapeDesign? = null
    // By object: two steps may differ in nothing but a filament that is gone.
    private val movedSteps = MovedDesigns { java.util.IdentityHashMap() }

    /** Filament slots went or came back, and the open design's numbers with them: the steps' follow, so its undo goes on. */
    fun slotsMoved(m: SlotsMove) {
        val owner = undoOwner?.takeIf { it === m.open } ?: return
        val cur = design ?: return
        // The scene brought another design than this one with its numbers moved: a fresh history, at the next change.
        if (!movedSteps.became(owner, cur, m)) return
        for (steps in listOf(undo, redo)) for (i in steps.indices) steps[i] = steps[i].let { (d, sel) -> movedSteps.move(d, m) to sel }
        undoOwner = cur
    }

    private val st get() = store.value.design.scad
    private val design get() = st?.shapes
    val selected get() = st?.selected.orEmpty()

    val canUndo get() = undo.isNotEmpty() && undoOwner === design
    val canRedo get() = redo.isNotEmpty() && undoOwner === design

    /** A number drag runs ([live]): its first change is the undo step, the rest join it. */
    private var liveDrag = false
    private var liveStepped = false

    fun live(on: Boolean) { liveDrag = on; liveStepped = false; lockStart = null }

    /** The size row's one proportional lock (W / D / H follow each other); kept for the session, like a tool setting. */
    var sizeLock by androidx.compose.runtime.mutableStateOf(false)

    /** The shape and its sizes when the locked size drag began ([setSize] keeps their proportions, not the clamped ones). */
    private var lockStart: Pair<Int, D3>? = null

    /** What the last change was typing into ([type]): the next keystroke in the same field joins its undo step. */
    private var lastJoin: Any? = null

    private fun commit(next: ShapeDesign, sel: List<Int> = selected, join: Any? = null) {
        val cur = design ?: return
        if (next == cur && sel == selected) return
        // A picked face whose shape changed another way (a move, the size row, Customizer) no longer lies where it shows.
        // A lookup still in flight (no pick yet) has no shape to compare: any design change drops it.
        if (next != cur) pickGen++
        facePick.value?.let { p -> if (pickStale(p.shapeId, cur, next)) clearPick() }
        // A design loaded from elsewhere starts a fresh history.
        if (undoOwner !== cur) { undo.clear(); redo.clear(); liveStepped = false; lastJoin = null }
        if (next != cur && !(liveDrag && liveStepped) && !(join != null && join == lastJoin)) {
            liveStepped = liveDrag
            undo.addLast(cur to selected)
            if (undo.size > 200) undo.removeFirst()
            redo.clear()
        }
        lastJoin = join
        undoOwner = next
        scad.setShapes(next, sel)
    }

    fun undo() {
        val cur = design ?: return
        if (!canUndo) return
        val (d, sel) = undo.removeLast()
        clearPick()
        redo.addLast(cur to selected)
        // The next change is a step of its own, even inside a drag or typing.
        liveStepped = false; lastJoin = null
        undoOwner = d
        scad.setShapes(d, sel)
    }

    fun redo() {
        val cur = design ?: return
        if (!canRedo) return
        val (d, sel) = redo.removeLast()
        clearPick()
        undo.addLast(cur to selected)
        liveStepped = false; lastJoin = null
        undoOwner = d
        scad.setShapes(d, sel)
    }

    fun select(ids: List<Int>) = scad.select(ids)

    /** Replaces the whole design (AI tools) as one undo step; by default selected shapes that still exist stay selected. */
    fun replace(next: ShapeDesign, sel: List<Int> = selected.filter { next.find(it) != null }) = commit(next, sel)

    /** Tap: only [id]; with Ctrl / Shift / long press ([add]) toggles it in the selection. */
    fun tap(id: Int?, add: Boolean) {
        if (id == null) { if (!add) select(emptyList()); return }
        select(if (!add) listOf(id) else if (id in selected) selected - id else selected + id)
    }

    fun selectAll() = design?.let { d -> select(d.shapes.map { it.id }) }

    /**
     * Build workspace: a tap in the main view picks the shape under it (as [tap]): its top-level shape, or one level
     * into the group that holds the selection, so a second tap on a selected group picks the shape inside it under the
     * tap, and a tap on its neighbour there picks the neighbour. A tap on nothing clears it, back to the top level.
     */
    fun tapAt(origin: Vec3, dir: Vec3, add: Boolean) {
        val obj = store.value.buildObject ?: return
        store.launch {
            val hit = scad.shapeAt(obj, origin, dir)
            if (hit != null) { buildCopy.value = hit.first; buildGroupCopies.value = hit.second.toMap() }
            val path = hit?.second?.map { it.first }
            val d = design
            if (path == null || d == null) return@launch tap(null, add)
            tap(path[BuildTransform.pickLevel(d.pathTo(selected.lastOrNull() ?: -1).map { it.id }, path)], add)
        }
    }

    /**
     * The copy of the build object last tapped or grabbed in the main view: the gizmos sit on it and its pose maps drags
     * into the design (the Build view draws every copy in its design pose, so they differ only in where they stand).
     */
    val buildCopy = kotlinx.coroutines.flow.MutableStateFlow(0)

    /**
     * Inside the design: the repeat copy of each shape (by id) on the last tapped or grabbed path. A shape inside a
     * repeated group gets its gizmos, drags and turns in that copy of the group ([ShapeDesign.parentFrame]).
     */
    val buildGroupCopies = kotlinx.coroutines.flow.MutableStateFlow<Map<Int, Int>>(emptyMap())

    /** Build workspace: [result] gets whether a drag starting on the ray grabs a selected shape. */
    fun grabAt(origin: Vec3, dir: Vec3, result: (Boolean) -> Unit) {
        val obj = store.value.buildObject ?: return result(false)
        store.launch {
            val hit = scad.shapeAt(obj, origin, dir)
            if (hit != null) { buildCopy.value = hit.first; buildGroupCopies.value = hit.second.toMap() }
            // A selected shape under the finger, or the group holding it.
            result(hit != null && hit.second.any { it.first in selected })
        }
    }

    /** Build workspace, push / pull: [result] gets the flat MESH face under the ray ([ScadController.faceAt]), or null. */
    fun faceAt(origin: Vec3, dir: Vec3, result: (ScadController.FacePick?) -> Unit) {
        val obj = store.value.buildObject ?: return result(null)
        store.launch {
            val pick = scad.faceAt(obj, origin, dir)
            if (pick != null) { buildCopy.value = pick.copy; buildGroupCopies.value = pick.copies }
            result(pick)
        }
    }

    /** Push / pull mode (the Shape panel of a MESH shape): a tap in the main view picks a flat face ([facePick]) instead of a shape. */
    var faceMode by androidx.compose.runtime.mutableStateOf(false)
        private set
    /** Push / pull: the face picked in [faceMode]; its arrow drags it. */
    val facePick = kotlinx.coroutines.flow.MutableStateFlow<ScadController.FacePick?>(null)

    // Another design loaded, the builder closed or the design turned into code: the pick (outline, arrow) belongs to the old one.
    // Edits are handled by [commit] (the picked shape changed), undo / redo above.
    // [ScadController.setShapes] (also the Customizer's slider path, which bypasses [commit]) reports shape changes the same way.
    init {
        // So does an open drawing: load ids start over when the editor is opened again, the next design's shape would open it.
        // Only an open drawing takes its kept copy along: one kept from before the app was ended waits for its design.
        scad.onDesignChanged = { clearPick(); if (sketchOpen != null) openSketch(null); justAdded = null }
        scad.onDesignOpened = ::resumeDrawing
        scad.onShapesChanged = { old, new -> if (old != new) pickGen++; facePick.value?.let { p -> if (pickStale(p.shapeId, old, new)) clearPick() } }
    }

    /** Counts how often the pick was dropped: a pick still being found ([pickFace]) when it moved on belongs to the old design. */
    private var pickGen = 0

    private fun clearPick() { pickGen++; facePick.value = null }

    fun setPushPull(on: Boolean) { faceMode = on; clearPick() }

    /** Push / pull mode: a main-view tap picks the face under it (a miss clears the pick). */
    fun pickFace(origin: Vec3, dir: Vec3) {
        val gen = pickGen
        faceAt(origin, dir) { pick ->
            // The design changed (or the mode went off) while the face was looked up, or the rendered mesh it was read from lags the design.
            if (gen != pickGen || pick != null && !pickFits(pick, design)) return@faceAt
            applyPick(pick)
        }
    }

    private fun applyPick(pick: ScadController.FacePick?) {
        facePick.value = pick
        // The face's shape shows in the panel, so its "Face edits" list is at hand.
        if (pick != null && selected != listOf(pick.shapeId)) tap(pick.shapeId, false)
    }

    /** Push / pull: the arrow drag of [facePick] let go at distance [d] (file mm); the pick follows the face to its new cap. */
    fun pushPicked(d: Double) {
        val p = facePick.value ?: return
        if (p.side != null) {
            // A side of a shape's box (not a MESH): the box grows or shrinks out of it; the pick moves with the side.
            val made = pushSide(p.shapeId, p.side, d - p.op.d) ?: return
            val moved = p.normal * made.toFloat()
            facePick.value = p.copy(op = p.op.copy(d = p.op.d + made), outline = p.outline.map { l -> l.map { it + moved } })
            return
        }
        val before = design?.find(p.shapeId)?.faces?.size ?: return
        pushFace(p.shapeId, p.index, p.op, d)
        val shift = p.normal * (d - p.op.d).toFloat()
        val index = when { kotlin.math.abs(d) <= 1e-9 -> -1; p.index >= 0 -> p.index; else -> before }
        // An op taken off shifts the later ones down: re-pick by index from the shape's list.
        facePick.value = p.copy(index = index, op = p.op.copy(d = if (index < 0) 0.0 else d), outline = p.outline.map { l -> l.map { it + shift } })
    }

    /**
     * Push / pull: MESH shape [id]'s face op [index] (or a new one, [op], when out of range) set to [d] mm (> 0 push,
     * < 0 pull, 0 removes it), as one undo step; the shape's box grows so the rest of the model stays put ([ShapeDesign.withFaces]).
     */
    fun pushFace(id: Int, index: Int, op: app.orcaandroid.scad.FaceOp, d: Double) {
        val des = design ?: return
        val s = des.find(id)?.takeIf { it.kind == Shape.Kind.MESH } ?: return
        val faces = if (index in s.faces.indices) s.faces.mapIndexed { i, f -> if (i == index) f.copy(d = d) else f } else s.faces + op.copy(d = d)
        commit(held(des, des.withFaces(id, faces.filter { kotlin.math.abs(it.d) > 1e-9 }), id))
    }

    /**
     * Push / pull on a shape that is not a MESH: box side [side] ([app.orcaandroid.scad.ShapeDesign.boxSide]) of shape [id]
     * moved [delta] mm out (one undo step; a field bound to a slider changes the slider). Returns the move made, or null.
     */
    private fun pushSide(id: Int, side: Int, delta: Double): Double? {
        val des = design ?: return null
        val s = des.find(id) ?: return null
        val (size, pos, made) = des.sidePushed(id, side, delta) ?: return null
        if (kotlin.math.abs(made) < 1e-9) return null
        var next = des
        for ((name, now, to) in listOf(Triple("size", des.size(s), size), Triple("pos", des.pos(s), pos)))
            for (i in 0..2) if (kotlin.math.abs(now[i] - to[i]) > 1e-6) next = withField(next, id, "$name.${"xyz"[i]}", to[i]) ?: next
        commit(held(des, next, id))
        return made
    }

    /** Push / pull: MESH shape [id]'s face op [index] taken off (the Shape panel's "Face edits" list). */
    fun removeFace(id: Int, index: Int) {
        val s = design?.find(id) ?: return
        s.faces.getOrNull(index)?.let { pushFace(id, index, it, 0.0) }
        if (facePick.value?.shapeId == id) clearPick()
    }

    /** Build workspace: a main-view drag moved the selection [dx], [dy] mm on the plate. */
    fun moveOnPlate(dx: Float, dy: Float, dz: Float = 0f) {
        val inst = store.value.buildObject?.let { store.value.workspace.scene.objects.getOrNull(it) }?.instances?.let { it.getOrNull(buildCopy.value) ?: it.firstOrNull() }?.shown ?: return
        // Plate -> design frame: the copy's matrix is translation * rotation * scale * mirror (mirror = +-1 per axis).
        val r = RotateGizmo.fromEuler(inst.rotation)
        fun local(i: Int, scale: Float, mirror: Float) = (r[i] * dx + r[3 + i] * dy + r[6 + i] * dz) / scale.toDouble() * (if (mirror < 0f) -1.0 else 1.0)
        val v = D3(local(0, inst.scale.x, inst.mirror.x), local(1, inst.scale.y, inst.mirror.y), local(2, inst.scale.z, inst.mirror.z))
        val d = design ?: return
        if (selected.isEmpty() || v == D3()) return
        // A shape inside a group moves in the group's frame (its turn and flip).
        commit(outermost(d, selected).fold(d) { acc, id -> held(acc, shifted(acc, id, d.toParent(id, v, buildGroupCopies.value)), id) })
    }

    /** [d] with shape [id] moved by [delta] (its parent's frame); a moved axis bound to a slider leaves it, so only this shape moves. */
    private fun shifted(d: ShapeDesign, id: Int, delta: D3): ShapeDesign = d.update(id) { shiftedShape(d, it, delta) }

    /**
     * Build workspace: the copy the gizmos sit on ([buildCopy]) and the selected shapes, all in one frame: top level, or
     * inside the same group (the gizmos then act in that group's frame).
     */
    fun buildGizmoTarget(): Pair<Instance, List<Shape>>? {
        val inst = store.value.buildObject?.let { store.value.workspace.scene.objects.getOrNull(it) }?.instances
            ?.let { it.getOrNull(buildCopy.value) ?: it.firstOrNull() }?.shown ?: return null
        val d = design ?: return null
        val sel = selected.map { d.find(it) ?: return null }
        if (sel.isEmpty() || sel.map { d.pathTo(it.id).dropLast(1).lastOrNull()?.id }.toSet().size != 1) return null
        return inst to sel
    }

    /**
     * Build workspace: the plate box the gizmos sit on when the selection is inside a group (its volume is the group's
     * mesh, too big): the shapes' design boxes ([ShapeDesign.bounds], with their repeats) in the copy of the group last tapped ([buildGroupCopies]).
     * Null at the top level: the selected volumes' mesh box is exact there.
     */
    fun buildGizmoBox(): Pair<Vec3, Vec3>? {
        val (inst, sel) = buildGizmoTarget() ?: return null
        val d = design ?: return null
        if (sel.first().id in d.shapes.map { it.id }) return null
        return plateBox(d, inst, sel)
    }

    /**
     * Build workspace: the selected shapes' plate box and the boxes of the shapes around them (the other top-level shapes and
     * the selection's siblings in its group), for the main view's body-drag edge snap, in copy [buildCopy]. Null without a selection.
     */
    fun buildSnapBoxes(): DragSnap? {
        val (inst, sel) = buildGizmoTarget() ?: return null
        val d = design ?: return null
        // The selection and the groups that hold it move together: none of them is a target.
        val moving = sel.flatMap { s -> d.pathTo(s.id).map { it.id } }.toSet()
        val siblings = d.pathTo(sel.first().id).dropLast(1).lastOrNull()?.children.orEmpty()
        val others = (d.shapes + siblings).filter { it.id !in moving }.distinctBy { it.id }
        val (lo, hi) = plateBox(d, inst, sel)
        return DragSnap(lo, hi, others.map { plateBox(d, inst, listOf(it)) }, mid = true)
    }

    /** The plate box of [shapes]' design boxes ([ShapeDesign.bounds], with their repeats), each in its group's frame, in copy [inst]. */
    private fun plateBox(d: ShapeDesign, inst: Instance, shapes: List<Shape>): Pair<Vec3, Vec3> {
        val pts = shapes.flatMap { s ->
            val frame = d.parentFrame(s.id, buildGroupCopies.value)
            val b = d.bounds(s)
            (0 until 8).map { k ->
                val c = D3(if (k and 1 == 0) b.min.x else b.max.x, if (k and 2 == 0) b.min.y else b.max.y, if (k and 4 == 0) b.min.z else b.max.z)
                val q = D3((0..2).sumOf { frame[it] * c[it] } + frame[3], (0..2).sumOf { frame[4 + it] * c[it] } + frame[7],
                    (0..2).sumOf { frame[8 + it] * c[it] } + frame[11])
                BuildTransform.toPlate(inst, q)
            }
        }
        return Vec3(pts.minOf { it.x }, pts.minOf { it.y }, pts.minOf { it.z }) to Vec3(pts.maxOf { it.x }, pts.maxOf { it.y }, pts.maxOf { it.z })
    }

    /** Build workspace: the main view's scale gizmo scaled the selection by [scale] (plate axes) about plate point [pivot]. */
    fun resizeOnPlate(scale: Vec3, pivot: Vec3) {
        val (inst, sel) = buildGizmoTarget() ?: return
        val d = design ?: return
        val frame = d.parentFrame(sel.first().id, buildGroupCopies.value)
        // Off the axes the gizmo has corners only: an even scale.
        val f = BuildTransform.designScale(inst, scale)?.let { BuildTransform.scaleInFrame(frame, it) }
            ?: D3(scale.x.toDouble(), scale.x.toDouble(), scale.x.toDouble())
        val p = BuildTransform.inFrame(frame, BuildTransform.toDesign(inst, pivot))
        // Every pose is worked out on the design as it was, then set in one pass (sliders the shapes share move once).
        val poses = sel.mapNotNull { s -> BuildTransform.scaled(d, s, f, p)?.let { s.id to it } }
        if (poses.isEmpty()) return
        commit(held(d, posed(d, poses), sel.first().id))
    }

    /** Build workspace: the main view's rotate gizmo turned the selection [degrees] about plate axis [axis] through plate point [pivot]. */
    fun turnOnPlate(axis: Int, degrees: Float, pivot: Vec3) {
        val (inst, sel) = buildGizmoTarget() ?: return
        val d = design ?: return
        val frame = d.parentFrame(sel.first().id, buildGroupCopies.value)
        val m = BuildTransform.turnInFrame(frame, BuildTransform.designTurn(inst, RotateGizmo.matrix(axis, degrees)))
        val c = BuildTransform.inFrame(frame, BuildTransform.toDesign(inst, pivot))
        commit(held(d, posed(d, sel.map { it.id to BuildTransform.turned(d, it, m, c) }), sel.first().id))
    }

    /**
     * [next] (shape [id] changed from [before]) with the groups holding it moved so their other children stay put
     * ([ShapeDesign.groupShifts]); the same for other groups a slider that moved along changed ([ShapeDesign.childrenHeld]).
     */
    private fun held(before: ShapeDesign, next: ShapeDesign, id: Int): ShapeDesign {
        val others = next.childrenHeld(before, except = next.pathTo(id).dropLast(1).map { it.id }.toSet())
        return others.groupShifts(before, id).fold(others) { acc, (g, pos) ->
            val s = acc.find(g) ?: return@fold acc
            (0..2).fold(acc) { a, i -> if (kotlin.math.abs(acc.pos(s)[i] - pos[i]) > 1e-6) withField(a, g, "pos.${"xyz"[i]}", pos[i]) ?: a else a }
        }
    }

    /**
     * [d] with each shape of [poses] (all worked out on [d]) at its pose, in one pass; only changed fields are set. A slider
     * the changed fields follow moves once. When they want it at different values, or it also drives a field of these shapes
     * the pose keeps, those changed fields leave it and take their own values, so nothing grows twice or along an axis the
     * gizmo did not touch.
     */
    private fun posed(d: ShapeDesign, poses: List<Pair<Int, BuildTransform.Pose>>): ShapeDesign {
        class Write(val id: Int, val field: String, val value: Double)
        val writes = ArrayList<Write>()
        val kept = ArrayList<Pair<Int, String>>()
        for ((id, pose) in poses) {
            val s = d.find(id) ?: continue
            for ((name, now, to) in listOf(Triple("pos", d.pos(s), pose.pos), Triple("rot", d.rot(s), pose.rot), Triple("size", d.size(s), pose.size)))
                for (i in 0..2) {
                    val field = "$name.${"xyz"[i]}"
                    if (kotlin.math.abs(now[i] - to[i]) > 1e-6) writes += Write(id, field, to[i]) else kept += id to field
                }
            val scale = pose.scale?.takeIf { kotlin.math.abs(d.scaleOf(s) * 100 - it) > 1e-6 }
            if (scale != null) writes += Write(id, Shape.SCALE, scale) else kept += id to Shape.SCALE
        }
        fun dimOf(id: Int, field: String) = d.find(id)?.bind?.get(field)?.takeIf { d.dim(it) != null }
        val byDim = writes.filter { dimOf(it.id, it.field) != null }.groupBy { dimOf(it.id, it.field)!! }
        val split = byDim.filter { (dim, ws) ->
            ws.any { kotlin.math.abs(it.value - ws[0].value) > 1e-6 } || kept.any { (id, f) -> dimOf(id, f) == dim }
        }.keys
        var next = d
        for ((dim, ws) in byDim) if (dim !in split) next = withField(next, ws[0].id, ws[0].field, ws[0].value) ?: next
        for (w in writes) {
            val dim = dimOf(w.id, w.field)
            if (dim == null || dim in split) next = next.update(w.id) { setRaw(it, w.field, w.value).copy(bind = it.bind - w.field) }
        }
        for ((id, pose) in poses) {
            val s = d.find(id) ?: continue
            if (pose.repeat != s.repeat) next = next.update(id) { it.copy(repeat = pose.repeat) }
        }
        return next
    }

    // --- Adding ------------------------------------------------------------------------------------

    /** Adds a new [kind] shape beside the others and selects it; returns its id. */
    fun add(kind: Shape.Kind): Int? {
        val d = design ?: return null
        val name = store.str(kindName(kind)) + " " + (d.shapes.flatMap { it.all().toList() }.count { it.kind == kind } + 1)
        val shape = beside(d, ShapeDesign.create(kind, d.nextId, name))
        commit(d.copy(shapes = d.shapes + shape, nextId = d.nextId + 1), listOf(shape.id))
        return shape.id
    }

    /**
     * The design load ([ScadEditorState.loadId]) and the sketch shape and drawing of it open in the builder panel. Kept
     * here, not in the panel, so a panel that is rebuilt (device turned, window resized, tab switched) opens it again.
     */
    private var sketchOpen by androidx.compose.runtime.mutableStateOf<Pair<Int, Pair<Int, SketchPart>>?>(null)

    /** The sketch shape whose drawing is open and which of its drawings, when it belongs to design load [loadId]; null when none is. */
    fun sketching(loadId: Int): Pair<Int, SketchPart>? = sketchOpen?.takeIf { it.first == loadId }?.second

    /** Opens drawing [part] of sketch shape [id] in the builder panel (null closes it). */
    fun openSketch(id: Int?, part: SketchPart = SketchPart.SKETCH) {
        resumed = null
        sketchOpen = id?.let { (st?.loadId ?: 0) to (it to part) }
        if (id == null) scad.keepDrawing(null)
    }

    /** The open drawing as it was when Android ended the app ([resumeDrawing]): the editor goes on from it. */
    var resumed: OpenDrawing? = null
        private set

    /** The editor of drawing [part] of shape [id] shows [sketch] (sliders [dims], lines being drawn [draft]): kept in case the app is ended. */
    fun drawingChanged(id: Int, part: SketchPart, sketch: Sketch, dims: List<Dim>, draft: List<P2>) {
        if (sketchOpen != (st?.loadId ?: 0) to (id to part)) return
        scad.keepDrawing(OpenDrawing(id, part, part == SketchPart.SKETCH && justAdded?.id == id, sketch, dims, draft))
    }

    /** A design was opened: a drawing of it that was open when the app was ended opens again, with what was drawn. */
    private fun resumeDrawing() {
        val d = design ?: return
        val kept = scad.keptDrawing()?.takeIf { d.find(it.id)?.kind == Shape.Kind.SKETCH } ?: return
        openSketch(kept.id, kept.part)
        resumed = kept
        if (!kept.added) return
        // The design before it is not known any more: Cancel then deletes the shape ([cancelNewSketch]).
        justAdded = JustAdded(kept.id, st?.loadId ?: 0, null, emptyList(), null)
        scad.holdBuild(true)
        releaseIfNotShown(kept.id)
    }

    /** The sketch shape whose drawing editor is on screen now ([sketchShown]). */
    private var editorShown: Int? = null

    /** The palette's Sketch chip: adds a sketch shape and opens its drawing (the focus room's Sketch tool calls this too). */
    fun addSketch() {
        val before = design to selected
        // Its placeholder outline stays off the plate until the drawing is done (it showed as a stray cube, r562).
        scad.holdBuild(true)
        val id = add(Shape.Kind.SKETCH)
        if (id == null) { scad.holdBuild(false); return }
        justAdded = JustAdded(id, st?.loadId ?: 0, before.first, before.second, design)
        openSketch(id)
        releaseIfNotShown(id)
    }

    /** No editor on screen to let the build go (the Shapes tab is not showing): it goes on, the placeholder shows. */
    private fun releaseIfNotShown(id: Int) = store.launch {
        kotlinx.coroutines.delay(2000)
        if (justAdded?.id == id && editorShown != id) scad.holdBuild(false)
    }

    /**
     * The drawing editor of sketch shape [id] came on screen ([shown]) or left it. While a just-added sketch's editor shows,
     * the build is held; when it goes without Done or Cancel (the panel was rebuilt or hidden), the hold goes with it.
     */
    fun sketchShown(id: Int, shown: Boolean) {
        editorShown = if (shown) id else editorShown?.takeIf { it != id }
        val j = justAdded?.takeIf { it.id == id && it.load == st?.loadId } ?: return
        if (shown) return scad.holdBuild(true)
        scad.holdBuild(false)
        // The shape itself is gone (undo, design replaced): nothing is left to cancel.
        if (design?.find(j.id) == null) justAdded = null
    }

    /** A sketch shape [addSketch] added whose drawing was not confirmed yet: the design load, the design and selection before it, and after. */
    private class JustAdded(val id: Int, val load: Int, val before: ShapeDesign?, val selection: List<Int>, val after: ShapeDesign?)
    private var justAdded: JustAdded? = null

    /**
     * The drawing of sketch shape [id] was left with Back / Cancel. A shape [addSketch] just added and nobody confirmed
     * goes again, and its builder undo step with it (when nothing else changed meanwhile; otherwise it is deleted as one more
     * step). A sketch that was already there, or one with a confirmed drawing ([setSketch]), stays.
     */
    fun cancelNewSketch(id: Int) {
        // One from an earlier design load is stale: the same id is another shape now.
        val j = justAdded?.takeIf { it.id == id && it.load == st?.loadId } ?: return
        justAdded = null
        val cur = design ?: return scad.holdBuild(false)
        val before = j.before
        if (before != null && cur === j.after && undoOwner === cur && undo.lastOrNull()?.first === before) {
            undo.removeLast()
            undoOwner = before
            scad.setShapes(before, j.selection)
        } else if (cur.find(id) != null) {
            fun prune(list: List<Shape>): List<Shape> = list.filter { it.id != id }.map { if (it.isGroup) it.copy(children = prune(it.children)) else it }
            commit(cur.copy(shapes = prune(cur.shapes)), selected.filter { it != id })
        }
        // Still held: the plate only catches up if the design now differs from it (usually it doesn't: nothing to render).
        scad.holdBuild(false)
    }

    /** Adds a ready-made [part] (one editable group) beside the others and selects it. */
    fun addPart(part: Part) {
        val d = design ?: return
        val label = store.str(partName(part))
        val name = label + " " + (d.shapes.count { it.isGroup && it.name.startsWith("$label ") } + 1)
        val (g, dim) = part.place(d.nextId, name) { d.dim(it) != null }
        addGroup(d, g, d.dims + dim)
    }

    /** [g] (numbered from [ShapeDesign.nextId]) beside the others, on the workplane, with sliders [dims]; selected. */
    private fun addGroup(d: ShapeDesign, g: Shape, dims: List<Dim>) {
        // Measured with the part's own sliders, so its bound fields count at their slider values.
        val m = d.copy(dims = dims)
        val own = m.bounds(g)
        val z = -own.min.z
        val pos = if (d.shapes.isEmpty()) g.pos.with(2, g.pos.z + z) else {
            val all = d.shapes.map { m.bounds(it) }.reduce { a, b -> a.union(b) }
            D3(snap(all.max.x + 5 - own.min.x), snap(all.center.y - own.center.y), g.pos.z + z)
        }
        val placed = g.copy(pos = pos, repeat = g.repeat?.moved(pos - g.pos))
        commit(d.copy(shapes = d.shapes + placed, dims = dims, nextId = d.nextId + g.all().count()), listOf(placed.id))
    }

    private fun partsDir() = File(store.app.filesDir, "openscad/parts")

    /** Names of the parts saved with [saveAsPart], A to Z. */
    fun savedParts(): List<String> = partsDir().listFiles { f -> f.extension == "json" }.orEmpty().map { it.nameWithoutExtension }.sortedBy { it.lowercase() }

    /** True when exactly one group is selected, so it can be saved as a part. */
    val canSavePart: Boolean get() = selected.singleOrNull()?.let { design?.find(it)?.isGroup } == true

    /** Saves the selected group (with the sliders it uses) to files/openscad/parts, named after it. */
    fun saveAsPart() {
        val d = design ?: return
        val g = selected.singleOrNull()?.let { d.find(it) }?.takeIf { it.isGroup } ?: return
        val base = g.name.trim().replace(Regex("[^\\p{L}\\p{N} _-]+"), "").trim().ifEmpty { "part" }
        val dir = partsDir().apply { mkdirs() }
        var name = base
        var i = 2
        while (File(dir, "$name.json").exists()) name = "$base ${i++}"
        File(dir, "$name.json").writeText(SavedParts.encode(d, g))
        store.toast(store.str(R.string.part_saved, name))
    }

    /** Adds the saved part [name] like a built-in one (own sliders, renamed when taken). */
    fun addSaved(name: String) {
        val d = design ?: return
        val json = runCatching { File(partsDir(), "$name.json").readText() }.getOrNull() ?: return
        val label = name + " "
        val title = name + " " + (d.shapes.count { it.isGroup && it.name.startsWith(label) } + 1)
        val (g, dims) = SavedParts.place(json, d.nextId, title) { d.dim(it) != null } ?: return
        addGroup(d, g, d.dims + dims)
    }

    fun deleteSaved(name: String) { File(partsDir(), "$name.json").delete() }

    /** Adds a picked STL as a mesh shape, at its own size; the file is kept in files/openscad/meshes. */
    fun importMesh(uri: android.net.Uri) = store.launch {
        val (name, file, b) = withContext(Dispatchers.IO) {
            val src = store.resources.importFile(uri, "openscad")
            val dir = File(store.app.filesDir, "openscad/meshes").apply { mkdirs() }
            // Named by content: a file is never overwritten under a design (or a cached piece / triangle list) that uses it,
            // and the same model imported again shares it.
            val hash = java.security.MessageDigest.getInstance("SHA-1").digest(src.readBytes()).joinToString("") { "%02x".format(it) }.take(16)
            // OpenSCAD's import() goes by the extension, which a file from another app may lack.
            val dst = File(dir, src.nameWithoutExtension + "-" + hash + "." + (src.extension.takeIf { it.equals("stl", ignoreCase = true) } ?: "stl"))
            val fresh = !dst.isFile
            if (fresh) src.copyTo(dst, overwrite = true)
            src.delete()
            Triple(src.nameWithoutExtension, dst, Stl.bounds(dst).also { if (it == null && fresh) dst.delete() })
        }
        if (b == null) { store.toast(store.str(R.string.shape_import_failed)); return@launch }
        val d = design ?: return@launch
        val size = D3(maxOf(0.01, b[3] - b[0]), maxOf(0.01, b[4] - b[1]), maxOf(0.01, b[5] - b[2]))
        val shape = beside(d, Shape(d.nextId, Shape.Kind.MESH, name, size, file = file.absolutePath,
            extra = Shape.MESH_BOUNDS.zip(b).toMap()))
        commit(d.copy(shapes = d.shapes + shape, nextId = d.nextId + 1), listOf(shape.id))
    }

    /** [shape] placed beside what is there already (right of it, on the workplane), so it can be seen and picked. */
    fun beside(d: ShapeDesign, shape: Shape): Shape {
        if (d.shapes.isEmpty()) return shape
        val all = d.shapes.map { d.bounds(it) }.reduce { a, b -> a.union(b) }
        return shape.copy(pos = D3(snap(all.max.x + 5 + shape.size.x / 2), snap(all.center.y), 0.0))
    }

    // --- Editing ------------------------------------------------------------------------------------

    /** Shape [id] changed by [f]; the groups holding it move so its turned siblings stay put. */
    fun update(id: Int, f: (Shape) -> Shape) {
        val d = design ?: return
        commit(held(d, d.update(id, f), id))
    }

    /**
     * Typing into text field [key] of shape [id] (its name, a Text shape's text): keystrokes in a row are one undo step,
     * until [endTyping].
     */
    fun type(id: Int, key: String, f: (Shape) -> Shape) {
        val d = design ?: return
        commit(held(d, d.update(id, f), id), join = id to key)
    }

    /** The text field lost focus: the next keystroke starts a new undo step. */
    fun endTyping() { lastJoin = null }

    /** Sets a numeric field; a field bound to a dimension changes the dimension instead. */
    fun setField(id: Int, field: String, value: Double) {
        val d = design ?: return
        commit(held(d, withField(d, id, field, value) ?: return, id))
    }

    /**
     * Size [axis] of shape [id] set to [mm]; with [sizeLock] the other two scale by the same factor (one undo step), kept to
     * the proportions the drag ([live]) began with, and no size goes under the 0.01 mm floor.
     */
    fun setSize(id: Int, axis: Int, mm: Double) {
        val d = design ?: return
        val s = d.find(id) ?: return
        val cur = d.size(s)
        val start = lockStart?.takeIf { liveDrag && it.first == id }?.second ?: cur
        if (!sizeLock || (0..2).any { start[it] <= 0.0 }) return setField(id, "size.${"xyz"[axis]}", mm)
        if (mm <= 0.0) return
        if (liveDrag) lockStart = id to start
        val sizes = lockedSizes(start, axis, mm)
        commit(held(d, (0..2).fold(d) { acc, i -> withField(acc, id, "size.${"xyz"[i]}", sizes[i]) ?: acc }, id))
    }

    /**
     * [setField] with a number typed into the field. A Scale outside its limits is a typo ("10150" for 101.50): it is refused
     * with a note (false), where [clampField] would make the group 100 times as large.
     */
    fun typeField(id: Int, field: String, value: Double): Boolean {
        if (!typedOk(field, value)) { store.toast(store.str(R.string.shape_scale_limits)); return false }
        setField(id, field, value)
        return true
    }

    /** [d] with [field] of shape [id] set to [value]; a field bound to a dimension changes the dimension instead. */
    fun withField(d: ShapeDesign, id: Int, field: String, value: Double): ShapeDesign? {
        val s = d.find(id) ?: return null
        val dim = s.bind[field]?.let { d.dim(it) }
        val v = clampField(field, value)
        if (dim != null) return d.withDims(d.dims.map { if (it.name == dim.name) it.copy(value = v, min = minOf(it.min, v), max = maxOf(it.max, v)) else it })
        return d.update(id) { sh -> setRaw(sh, field, v) }
    }

    /** Size handle in the preview: the lone selected shape grows by [mm] along [axis], its min side kept (one undo step). */
    fun resize(axis: Int, mm: Double) {
        val d = design ?: return
        val id = selected.singleOrNull() ?: return
        val s = d.find(id) ?: return
        val c = "xyz"[axis]
        var next = withField(d, id, "size.$c", (d.size(s)[axis] + mm).coerceAtLeast(1.0)) ?: return
        // pos is the bottom centre: x / y follow half the growth, z (the bottom) stays.
        if (axis < 2) next = withField(next, id, "pos.$c", d.pos(s)[axis] + mm / 2) ?: return
        commit(next)
    }

    /** Turn handle in the preview: the lone selected shape turns by [degrees] about Z, kept in -180..180. */
    fun turn(degrees: Double) {
        val d = design ?: return
        val id = selected.singleOrNull() ?: return
        val s = d.find(id) ?: return
        var z = (d.rot(s).z + degrees) % 360.0
        if (z > 180) z -= 360.0
        if (z <= -180) z += 360.0
        commit(withField(d, id, "rot.z", z) ?: return)
    }

    /**
     * New drawing for sketch shape [id] (one undo step): its box follows the drawing at the scale it had (1:1 until resized). [dims]: the
     * sliders as the sketch editor left them (other sketches following a changed one are solved again).
     */
    fun setSketch(id: Int, sketch: Sketch, dims: List<Dim>? = null) {
        val d = design ?: return
        if (justAdded?.id == id) { justAdded = null; scad.holdBuild(false) }
        // The box keeps its scale to the drawing: a resized box stays resized after Done, also when the drawing was edited or
        // re-solved a hair differently (an exact bounds compare put it back to 1:1). A fresh drawing is at scale 1 anyway.
        val next = if (dims != null) d.withDims(dims) else d
        commit(held(d, next.update(id) { ShapeDesign.fitSketch(it, sketch, keepScale = true, rot = next.rot(it)) }, id))
    }

    /** Sketch shape [id]'s top outline its sides loft to (null = straight extrusion). */
    fun setTop(id: Int, top: Sketch?, dims: List<Dim>? = null) {
        val d = design ?: return
        commit(held(d, (if (dims != null) d.withDims(dims) else d).update(id) { it.copy(top = top) }, id))
    }

    /** Sketch shape [id]'s path its drawing is swept along (null = extruded straight up); the box fits the result. */
    fun setPath(id: Int, path: Sketch?, dims: List<Dim>? = null) {
        val d = design ?: return
        val next = if (dims != null) d.withDims(dims) else d
        commit(held(d, next.update(id) { s ->
            val p = path?.takeIf { it.loops.isNotEmpty() }
            // A sweep's box is the swept solid's (1:1), so a changed path starts over; an unchanged path (or a revolve, which ignores
            // the path) leaves the box's scale alone.
            val keep = s.path == p || s.x(Shape.REVOLVE, 0.0) != 0.0
            s.sketch?.let { ShapeDesign.fitSketch(s.copy(path = p), it, keepScale = keep, rot = next.rot(s)) } ?: s.copy(path = p)
        }, id))
    }

    /** Sketch shape [id]: extrude ([revolve] false) or revolve about Z. */
    fun setRevolve(id: Int, revolve: Boolean) {
        val d = design ?: return
        // Switching mode changes what the box means (revolved: X/Y are the diameter, Z the height), so a real switch fits 1:1;
        // setting the mode it already has keeps the box's scale.
        commit(held(d, d.update(id) { s ->
            val same = (s.x(Shape.REVOLVE, 0.0) != 0.0) == revolve
            ShapeDesign.fitSketch(s.copy(extra = s.extra + (Shape.REVOLVE to if (revolve) 1.0 else 0.0)), s.sketch ?: Sketch.START, keepScale = same, rot = d.rot(s))
        }, id))
    }

    private fun setRaw(s: Shape, field: String, value: Double): Shape {
        fun axis(c: Char) = when (c) { 'x' -> 0; 'y' -> 1; else -> 2 }
        val v = clampField(field, value)
        return when {
            field.startsWith("size.") -> s.copy(size = s.size.with(axis(field.last()), v))
            field.startsWith("pos.") -> s.copy(pos = s.pos.with(axis(field.last()), v))
            field.startsWith("rot.") -> s.copy(rot = s.rot.with(axis(field.last()), v))
            else -> s.copy(extra = s.extra + (field to v))
        }
    }

    fun delete() {
        val d = design ?: return
        val ids = selected
        if (ids.isEmpty()) return
        // One at a time, so the groups that held each one move to keep their other (turned) children where they were.
        val next = ids.fold(d) { acc, id ->
            val pruned = acc.without(id)
            // The innermost group that held it and still stands (emptied groups go with their last shape).
            val inner = acc.pathTo(id).dropLast(1).asReversed().firstNotNullOfOrNull { pruned.find(it.id) } ?: return@fold pruned
            held(acc, pruned, inner.children.first().id)
        }
        commit(next, emptyList())
    }

    /** Copies the selected top-level shapes, 10 mm to the right and back (their X / Y leave a slider, so the copy moves). */
    fun duplicate() {
        val d = design ?: return
        val (next, ids) = d.duplicated(selected, D3(10.0, 10.0, 0.0)) ?: return
        commit(next, ids)
    }

    fun setHole(hole: Boolean) {
        val d = design ?: return
        commit(selected.fold(d) { acc, id -> acc.update(id) { it.copy(hole = hole) } })
    }

    /** The countersink cone [applyFit] adds for hole [s]: a hole cone beside it, named after it. */
    private fun countersinkOf(d: ShapeDesign, s: Shape): Shape? {
        val name = store.str(R.string.shape_fit_countersink, s.name)
        val siblings = d.pathTo(s.id).dropLast(1).lastOrNull()?.children ?: d.shapes
        return siblings.firstOrNull { it.kind == Shape.Kind.CONE && it.hole && it.name == name }
    }

    /** True when the "Hole for..." chips can add a countersink cone to [s] (it must stand upright, not repeated). */
    fun canCountersink(s: Shape) = design?.let { upright(it, s) } == true

    /**
     * "Hole for...": sets the Hole cylinder [id] to the diameter (and depth) of [size] of [kind] with [fit], as one undo step.
     * It stays an ordinary cylinder (a nut pocket has 6 sides). Countersunk also adds, or updates, a cone hole at its top;
     * any other kind removes that cone again.
     */
    fun applyFit(id: Int, kind: FitPresets.Kind, size: String, fit: FitPresets.Fit) {
        val d = design ?: return
        val s = d.find(id)?.takeIf { it.kind == Shape.Kind.CYLINDER } ?: return
        val spec = FitPresets.spec(kind, size, fit) ?: return
        var next = withField(d, id, "size.x", spec.diameter) ?: return
        next = withField(next, id, "size.y", spec.diameter) ?: return
        spec.depth?.let { next = withField(next, id, "size.z", it) ?: return }
        next = next.update(id) { it.copy(extra = it.extra + (Shape.SIDES to spec.sides.toDouble())) }
        val old = countersinkOf(d, s)
        val parent = d.pathTo(id).dropLast(1).lastOrNull()
        val cone = spec.cone?.takeIf { canCountersink(s) }
        if (old != null && cone == null) {
            next = if (parent == null) next.copy(shapes = next.shapes.filter { it.id != old.id })
            else next.update(parent.id) { g -> g.copy(children = g.children.filter { it.id != old.id }) }
        }
        if (cone != null) {
            val me = next.find(id) ?: return
            val pos = next.pos(me)
            val shape = (old ?: Shape(next.nextId, Shape.Kind.CONE, store.str(R.string.shape_fit_countersink, s.name), D3(), hole = true))
                .copy(size = D3(cone.head, cone.head, cone.height),
                    // Turned over (about its own centre), so the wide end is up and flush with the top of the hole.
                    pos = D3(pos.x, pos.y, pos.z + next.size(me).z - cone.height), rot = D3(180.0, 0.0, 0.0),
                    extra = mapOf(Shape.TOP to cone.topRatio))
            next = when {
                old != null -> next.update(old.id) { shape }
                parent == null -> next.copy(shapes = next.shapes + shape, nextId = next.nextId + 1)
                else -> next.update(parent.id) { g -> g.copy(children = g.children + shape) }.copy(nextId = next.nextId + 1)
            }
        }
        commit(held(d, next, id), listOf(id))
    }

    fun mirror(axis: Int) {
        val d = design ?: return
        commit(selected.fold(d) { acc, id -> acc.update(id) { s -> s.copy(mirror = s.mirror.with(axis, if (s.mirror[axis] != 0.0) 0.0 else 1.0)) } })
    }

    /** Moves the selection by [delta] mm in the design (arrow keys, dragging in the preview); a shape in a group moves in its frame. */
    fun move(delta: D3, ids: List<Int> = selected) {
        val d = design ?: return
        if (ids.isEmpty() || delta == D3()) return
        commit(outermost(d, ids).fold(d) { acc, id -> held(acc, shifted(acc, id, d.toParent(id, delta)), id) })
    }

    /** Puts the selected shapes' boxes on one line: [mode] -1 = min side, 0 = centre, 1 = max side. */
    fun align(axis: Int, mode: Int) {
        val d = design ?: return
        val shapes = selected.mapNotNull { id -> d.shapes.firstOrNull { it.id == id } }
        if (shapes.size < 2) return
        val boxes = shapes.map { d.bounds(it) }
        val all = boxes.reduce { a, b -> a.union(b) }
        val target = when (mode) { -1 -> all.min[axis]; 1 -> all.max[axis]; else -> all.center[axis] }
        var next = d
        shapes.zip(boxes).forEach { (s, b) ->
            val at = when (mode) { -1 -> b.min[axis]; 1 -> b.max[axis]; else -> b.center[axis] }
            next = next.update(s.id) { movedWhole(next, it, D3().with(axis, target - at)) }
        }
        commit(next)
    }

    /** Puts the selection on the workplane (z = 0). */
    fun drop() {
        val d = design ?: return
        commit(selected.mapNotNull { id -> d.shapes.firstOrNull { it.id == id } }.fold(d) { acc, s ->
            shifted(acc, s.id, D3(0.0, 0.0, -acc.bounds(s).min.z))
        })
    }

    fun setRepeat(id: Int, repeat: Repeat?) = update(id) { it.copy(repeat = repeat) }

    // --- Groups ------------------------------------------------------------------------------------

    /** Groups the selected top-level shapes: holes in the group cut its solids. */
    fun group() {
        val d = design ?: return
        commit(grouped(d, R.string.shape_group) ?: return, listOf(d.nextId))
    }

    /** [d] with the selected top-level shapes (two or more) in a new group, id [ShapeDesign.nextId], named [name] + id. */
    private fun grouped(d: ShapeDesign, name: Int): ShapeDesign? {
        val members = d.shapes.filter { it.id in selected }
        if (members.size < 2) return null
        val b = members.map { d.bounds(it) }.reduce { a, c -> a.union(c) }
        val origin = D3(snap(b.center.x), snap(b.center.y), b.min.z)
        val kids = members.map { inGroup(d, it, origin) }
        // Only a top-level shape's filament counts: the group prints in the one its solids share, else the object's.
        val filament = members.filter { !it.hole }.map { it.filament }.distinct().singleOrNull() ?: 0
        val g = Shape(d.nextId, Shape.Kind.GROUP, store.str(name) + " " + d.nextId, D3(), origin, children = kids, filament = filament)
        val at = d.shapes.indexOfFirst { it.id in selected }
        val rest = d.shapes.filter { it.id !in selected }.toMutableList()
        rest.add(at.coerceAtMost(rest.size), g)
        return d.copy(shapes = rest, nextId = d.nextId + 1)
    }

    /**
     * Merge: the selected top-level shapes (two or more, or one group) baked into one mesh shape, holes cut
     * ([ShapeDesign.merged]). It moves, colours and renders as one solid; its parts are no longer editable (undo
     * brings them back). The render runs first; an edit meanwhile drops the result.
     */
    fun merge(): kotlinx.coroutines.Job? {
        val d = design ?: return null
        val tops = d.shapes.filter { it.id in selected }
        val (g, id) = when {
            tops.size > 1 -> (grouped(d, R.string.shape_merged) ?: return null) to d.nextId
            tops.singleOrNull()?.isGroup == true -> d to tops[0].id
            else -> return null
        }
        return store.launch {
            val file = scad.renderMesh(g.pieces().first { it.shapeId == id }.scad) ?: return@launch
            val b = withContext(Dispatchers.IO) { Stl.bounds(file) }
            if (b == null) { store.toast(store.str(R.string.shape_import_failed)); return@launch }
            if (design != d) { store.toast(store.str(R.string.shape_merge_changed)); return@launch }
            commit(g.merged(id, file.absolutePath, b), listOf(id))
        }
    }

    /**
     * Takes the selected groups apart, keeping where their shapes are (the group's turn, mirror, repeat and filament go to
     * each shape). A group whose Scale is not 100 %, or whose repeat a child's own repeat cannot be put beside, stays whole.
     */
    fun ungroup() {
        val d = design ?: return
        val picked = d.shapes.filter { it.id in selected && it.isGroup }
        val refused = picked.mapNotNull { s -> ungroupRefusal(d, s)?.let { s to it } }
        refused.firstOrNull()?.let { (s, why) -> store.toast(store.str(why, s.name)) }
        val groups = picked - refused.map { it.first }.toSet()
        if (groups.isEmpty()) return
        val out = ArrayList<Shape>()
        val sel = ArrayList<Int>()
        for (s in d.shapes) {
            if (s !in groups) { out += s; continue }
            val h = d.height(s)
            val gp = d.pos(s)
            val gr = d.rot(s)
            val gm = s.mirror
            val g = ShapeDesign.matrix(gr)
            fun sign(i: Int) = if (gm[i] != 0.0) -1.0 else 1.0
            for (c in s.children) {
                val ch = d.height(c)
                // In OpenSCAD: T(gp + h/2) Rg Mg T(-h/2) T(cp + ch/2) Rc Mc T(-ch/2)
                //            = T(gp + h/2 + Rg Mg (cp + ch/2 - h/2)) (Rg Mg Rc Mg) (Mg Mc) T(-ch/2).
                val centre = ShapeDesign.rotate(ShapeDesign.flip(d.pos(c) + D3(0.0, 0.0, ch / 2 - h / 2), gm), gr) + D3(0.0, 0.0, h / 2) + gp
                val rot = if (gr == D3() && gm == D3()) d.rot(c) else {
                    val r = ShapeDesign.matrix(d.rot(c))
                    ShapeDesign.angles(Array(3) { i -> DoubleArray(3) { j -> (0..2).sumOf { k -> g[i][k] * r[k][j] * sign(k) * sign(j) } } })
                }
                fun xor(i: Int) = if ((gm[i] != 0.0) != (c.mirror[i] != 0.0)) 1.0 else 0.0
                val hole = c.hole || s.hole
                out += placed(d, c, centre - D3(0.0, 0.0, ch / 2), rot).copy(
                    mirror = D3(xor(0), xor(1), xor(2)),
                    hole = hole,
                    repeat = c.repeat?.takeIf { it.count > 1 }?.let { repeatOut(it, gp, gr, gm, h) } ?: s.repeat
                        ?: c.repeat?.let { repeatOut(it, gp, gr, gm, h) },
                    // The group's filament was the one in use; a child's own was hidden while it was grouped.
                    filament = if (hole) 0 else if (s.filament > 0) s.filament else c.filament,
                )
                sel += c.id
            }
        }
        commit(d.copy(shapes = out), sel)
    }

    /** Why group [s] cannot be taken apart as it is (a message naming it), or null when it can. */
    private fun ungroupRefusal(d: ShapeDesign, s: Shape): Int? {
        if (kotlin.math.abs(d.scaleOf(s) - 1.0) > 1e-9) return R.string.shape_ungroup_scaled
        val repeated = s.children.filter { it.repeat?.let { r -> r.count > 1 } == true }
        if (repeated.isEmpty()) return null
        if (s.repeat?.let { it.count > 1 } == true) return R.string.shape_ungroup_repeats
        // A circular repeat turns about the group's Z: outside, that must still be a Z axis.
        val up = ShapeDesign.rotate(ShapeDesign.flip(D3(0.0, 0.0, 1.0), s.mirror), d.rot(s))
        if (repeated.any { it.repeat!!.circular } && kotlin.math.abs(kotlin.math.abs(up.z) - 1.0) > 1e-6) return R.string.shape_ungroup_repeats
        return null
    }

    /**
     * Child repeat [r] (in its group's frame) in the frame around the group: the group at [gp], turned [gr], mirrored [gm],
     * [h] high (it turns about its middle). Rows step along the turned axes; a circle turns about the moved centre, the other
     * way round when the group turns its Z upside down or mirrors an odd number of axes.
     */
    private fun repeatOut(r: Repeat, gp: D3, gr: D3, gm: D3, h: Double): Repeat {
        fun out(v: D3) = ShapeDesign.rotate(ShapeDesign.flip(v, gm), gr)
        if (!r.circular) return r.copy(step = out(r.step))
        val mid = D3(0.0, 0.0, h / 2)
        val up = out(D3(0.0, 0.0, 1.0)).z
        val det = (0..2).fold(1.0) { a, i -> if (gm[i] != 0.0) -a else a }
        return r.copy(center = out(r.center - mid) + mid + gp, angle = r.angle * (if (up < 0) -1.0 else 1.0) * det)
    }

    // --- Dimensions (sliders) ---------------------------------------------------------------------

    /** A new slider named [name] that drives [field] of shape [id], starting at its current value. */
    fun makeSlider(id: Int, field: String, name: String) {
        val d = design ?: return
        val s = d.find(id) ?: return
        val ident = identifier(name, d)
        val dim = Dim.forLength(ident, current(d, s, field), signed = field.startsWith("pos.") || field.startsWith("rot."),
            angle = field.startsWith("rot.") || field == Shape.ANGLE, small = field in setOf(Shape.EDGE, Shape.SHELL, Shape.WALL, Shape.BLEND))
        commit(d.copy(dims = d.dims + dim).update(id) { it.copy(bind = it.bind + (field to ident)) })
    }

    /** Customizer "Add a slider" in the builder: a new dimension no shape follows yet; returns its name. */
    fun addDim(label: String, value: Double, min: Double, max: Double, step: Double): String? {
        val d = design ?: return null
        val ident = identifier(label, d)
        commit(d.copy(dims = d.dims + Dim(ident, value, minOf(min, value), maxOf(max, value), step)))
        return ident
    }

    fun bind(id: Int, field: String, dim: String?) {
        val d = design ?: return
        val s = d.find(id) ?: return
        // Unlinking keeps the value the field had.
        if (dim == null) commit(d.update(id) { setRaw(it, field, current(d, s, field)).copy(bind = it.bind - field) })
        else commit(held(d, d.update(id) { it.copy(bind = it.bind + (field to dim)) }, id))
    }

    fun setDim(dim: Dim) {
        val d = design ?: return
        // The shapes that follow it can sit in any group: each group keeps its other children where they are.
        commit(d.withDims(d.dims.map { if (it.name == dim.name) dim else it }).childrenHeld(d))
    }

    /**
     * The Customizer moved slider [name] of the shape design to [value], through the builder's undo: while [sliding], one
     * slide is one undo step (end it with live(false)). False when the design has no such slider.
     */
    fun slideDim(name: String, value: Double, sliding: Boolean): Boolean {
        val d = design ?: return false
        val dim = d.dim(name) ?: return false
        if (sliding && !liveDrag) live(true)
        if (!sliding && liveDrag) live(false)
        scad.dragDim(sliding)
        setDim(dim.copy(value = value, min = minOf(dim.min, value), max = maxOf(dim.max, value)))
        return true
    }

    fun removeDim(name: String) {
        val d = design ?: return
        val value = d.dim(name)?.value ?: 0.0
        // Sketch lengths that followed it keep its value.
        var next = d.copy(dims = d.dims.filter { it.name != name }).mapShapes { s ->
            s.mapDrawings { sk ->
                if (sk.cons.none { it.dim == name }) sk
                else sk.copy(cons = sk.cons.map { if (it.dim == name) it.copy(value = value, dim = null) else it })
            }
        }
        d.shapes.flatMap { it.all().toList() }.filter { s -> s.bind.containsValue(name) }.forEach { s ->
            next = next.update(s.id) { sh ->
                sh.bind.filterValues { it == name }.keys.fold(sh) { acc, f -> setRaw(acc, f, current(d, s, f)) }.copy(bind = sh.bind.filterValues { it != name })
            }
        }
        commit(next)
    }

    private fun current(d: ShapeDesign, s: Shape, field: String): Double {
        val raw = when {
            field.startsWith("size.") -> s.size["xyz".indexOf(field.last())]
            field.startsWith("pos.") -> s.pos["xyz".indexOf(field.last())]
            field.startsWith("rot.") -> s.rot["xyz".indexOf(field.last())]
            else -> s.extra[field] ?: extraDefault(s, field)
        }
        return d.value(s, field, raw)
    }

    private fun identifier(label: String, d: ShapeDesign) = Dim.ident(label) { d.dim(it) != null }

    companion object {
        /** [ids] without the shapes inside a group that is in [ids] too: moving the group moves those already. */
        internal fun outermost(d: ShapeDesign, ids: List<Int>): List<Int> =
            ids.filter { id -> d.pathTo(id).dropLast(1).none { it.id in ids } }

        /** A face pick on shape [shapeId] no longer holds once the design went from [old] to [new]: the shape (or a slider it follows) changed. */
        fun pickStale(shapeId: Int, old: ShapeDesign?, new: ShapeDesign?): Boolean =
            old == null || new == null || new.find(shapeId) != old.find(shapeId) || new.dims != old.dims

        /** [pick] (read off the rendered mesh) still names a face of [d]: its shape is there, and a MESH shape's op at that index is the same. */
        fun pickFits(pick: ScadController.FacePick, d: ShapeDesign?): Boolean {
            val s = d?.find(pick.shapeId) ?: return false
            if (pick.side != null) return pick.index < 0
            return s.kind == Shape.Kind.MESH && (pick.index !in s.faces.indices || s.faces[pick.index] == pick.op)
        }

        fun snap(v: Double, grid: Double = 1.0) = Math.round(v / grid) * grid

        /** The value extra [field] of [s] has when it is not set: what the code it makes uses (an Angle is a full turn). */
        fun extraDefault(s: Shape, field: String): Double = when (field) {
            Shape.ANGLE -> 360.0
            Shape.SCALE -> 100.0
            Shape.RADIUS -> 2.0
            Shape.WALL -> 2.0
            Shape.TUBE -> 5.0
            Shape.TOP -> if (s.kind == Shape.Kind.SKETCH) 1.0 else 0.0
            else -> 0.0
        }

        /** A group's Scale stops where an object's Scale % does ([SceneController] keeps a factor to 100); a number typed past it is refused ([typedOk]). */
        const val MAX_GROUP_SCALE = 10000.0

        /** [v] kept to what [field] can hold, the same whether the field is its own or a slider's: a size at least 0.01 mm, a Scale 1 to [MAX_GROUP_SCALE] %. */
        fun clampField(field: String, v: Double): Double = when {
            field.startsWith("size.") -> v.coerceAtLeast(0.01)
            field == Shape.SCALE -> v.coerceIn(1.0, MAX_GROUP_SCALE)
            else -> v
        }

        /** Whether [v] typed into [field] can be meant: a Scale has to lie within its limits. */
        fun typedOk(field: String, v: Double): Boolean = field != Shape.SCALE || clampField(field, v) == v

        /**
         * The locked size row: size [axis] set to [mm], the other two scaled from [start] by the same factor. [mm] is raised
         * where needed so no size falls under the 0.01 mm floor (which would lose the proportions).
         */
        fun lockedSizes(start: D3, axis: Int, mm: Double): D3 {
            val m = maxOf(mm, (0..2).maxOf { 0.01 * start[axis] / start[it] })
            val f = m / start[axis]
            return D3(if (axis == 0) m else start.x * f, if (axis == 1) m else start.y * f, if (axis == 2) m else start.z * f)
        }

        /**
         * Shape [s] (resolved with [d]'s sliders) moved by [delta] in its parent's frame. A moved axis that followed a slider
         * leaves it at its moved value (the slider and its other shapes stay); an axis that does not move keeps its slider.
         */
        fun shiftedShape(d: ShapeDesign, s: Shape, delta: D3): Shape {
            val moved = (0..2).filter { kotlin.math.abs(delta[it]) > 1e-9 }
            if (moved.isEmpty()) return s
            val now = d.pos(s)
            return s.copy(pos = moved.fold(s.pos) { p, i -> p.with(i, now[i] + delta[i]) }, bind = s.bind - moved.map { "pos.${"xyz"[it]}" }.toSet())
        }
        /** [s] at [pos] turned by [rot]; a field bound to a dimension stays bound only while its value is unchanged. */
        private fun placed(d: ShapeDesign, s: Shape, pos: D3, rot: D3): Shape {
            var bind = s.bind
            for ((k, old, new) in listOf(Triple("pos", d.pos(s), pos), Triple("rot", d.rot(s), rot))) for (i in 0..2) {
                if (kotlin.math.abs(old[i] - new[i]) > 1e-9) bind = bind - "$k.${"xyz"[i]}"
            }
            return s.copy(pos = pos, rot = rot, bind = bind)
        }

        /** Hole [s] stands upright (also when a slider turns it: its own turn is out of date then), once, not mirrored. */
        internal fun upright(d: ShapeDesign, s: Shape) = d.rot(s) == D3() && s.repeat == null && s.mirror == D3()

        /** Top-level [s] as a child of a new group at [origin]: it stays where it was, a circle of copies too. */
        internal fun inGroup(d: ShapeDesign, s: Shape, origin: D3): Shape =
            placed(d, s, d.pos(s) - origin, d.rot(s)).copy(repeat = s.repeat?.moved(D3() - origin))

        /** [shiftedShape] with a circular repeat's centre taken along, so every copy moves by [delta]. */
        internal fun movedWhole(d: ShapeDesign, s: Shape, delta: D3): Shape =
            shiftedShape(d, s, delta).copy(repeat = s.repeat?.moved(delta))

        fun partName(p: Part) = when (p) {
            Part.WHEEL -> R.string.part_wheel
            Part.FIGURE -> R.string.part_figure
            Part.PEG_PAIR -> R.string.part_peg_pair
            Part.HINGE -> R.string.part_hinge
            Part.GEAR -> R.string.part_gear
        }

        fun kindName(k: Shape.Kind) = when (k) {
            Shape.Kind.BOX -> R.string.shape_box
            Shape.Kind.ROUNDED_BOX -> R.string.shape_rounded_box
            Shape.Kind.CYLINDER -> R.string.shape_cylinder
            Shape.Kind.PRISM -> R.string.shape_prism
            Shape.Kind.CONE -> R.string.shape_cone
            Shape.Kind.PYRAMID -> R.string.shape_pyramid
            Shape.Kind.SPHERE -> R.string.shape_sphere
            Shape.Kind.DOME -> R.string.shape_dome
            Shape.Kind.TORUS -> R.string.shape_torus
            Shape.Kind.TUBE -> R.string.shape_tube
            Shape.Kind.WEDGE -> R.string.shape_wedge
            Shape.Kind.TEXT -> R.string.shape_text
            Shape.Kind.SKETCH -> R.string.shape_sketch
            Shape.Kind.MESH -> R.string.shape_mesh
            Shape.Kind.GROUP -> R.string.shape_group
        }

        /** World-space bounds of shape [id] (its groups' moves, turns and Scale applied; copies ignored). */
        fun worldBounds(d: ShapeDesign, id: Int): Bounds? {
            fun path(list: List<Shape>): List<Shape>? {
                for (s in list) {
                    if (s.id == id) return listOf(s)
                    path(s.children)?.let { return listOf(s) + it }
                }
                return null
            }
            val p = path(d.shapes) ?: return null
            var b = d.bounds(p.last().let { if (p.size > 1) it.copy(repeat = null) else it })
            for (g in p.dropLast(1).asReversed()) {
                val r = d.rot(g)
                val gp = d.pos(g)
                val pivot = D3(0.0, 0.0, d.height(g) / 2)
                // The group scales its children about its own origin, then turns about its (scaled) middle.
                val k = d.scaleOf(g)
                b = Bounds.of((0 until 8).map { i ->
                    val c = D3(if (i and 1 == 0) b.min.x else b.max.x, if (i and 2 == 0) b.min.y else b.max.y, if (i and 4 == 0) b.min.z else b.max.z)
                    ShapeDesign.rotate(ShapeDesign.flip(D3(c.x * k, c.y * k, c.z * k) - pivot, g.mirror), r) + pivot + gp
                })
            }
            return b
        }

        /**
         * Preview handles for shape [id]: whether its world box is its own size (a plain shape, no
         * turn, no copies, unturned and unscaled groups) and its turn pivot in world space (null under a turned or scaled group).
         */
        fun handles(d: ShapeDesign, id: Int): Pair<Boolean, D3?> {
            fun path(list: List<Shape>): List<Shape>? {
                for (s in list) {
                    if (s.id == id) return listOf(s)
                    path(s.children)?.let { return listOf(s) + it }
                }
                return null
            }
            val p = path(d.shapes) ?: return false to null
            val groups = p.dropLast(1)
            if (groups.any { d.rot(it) != D3() || it.mirror != D3() || kotlin.math.abs(d.scaleOf(it) - 1.0) > 1e-9 }) return false to null
            val s = p.last()
            val pivot = groups.fold(d.pos(s) + D3(0.0, 0.0, d.height(s) / 2)) { acc, g -> acc + d.pos(g) }
            return (!s.isGroup && s.repeat == null && d.rot(s) == D3()) to pivot
        }
    }
}
