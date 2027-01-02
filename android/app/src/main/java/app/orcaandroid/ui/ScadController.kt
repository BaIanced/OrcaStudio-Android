package app.orcaandroid.ui

import android.net.Uri
import app.orcaandroid.R
import app.orcaandroid.core.OrcaException
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Volume
import app.orcaandroid.core.VolumeSpec
import app.orcaandroid.core.VolumeType
import app.orcaandroid.core.plateBox
import app.orcaandroid.render.PreviewMesh
import app.orcaandroid.scad.OpenDrawing
import app.orcaandroid.scad.PieceMatch
import app.orcaandroid.scad.PlateShapes
import app.orcaandroid.scad.PlateSpot
import app.orcaandroid.scad.ScadClient
import app.orcaandroid.scad.ScadDeps
import app.orcaandroid.scad.ScadDraft
import app.orcaandroid.scad.draftKey
import app.orcaandroid.scad.writeAtomic
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.scad.ScadExamples
import app.orcaandroid.scad.ScadParam
import app.orcaandroid.scad.ScadRender
import app.orcaandroid.scad.ScadUnavailable
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** The OpenSCAD editor beside the 3D view (null in [UiState.scad] while closed). */
data class ScadEditorState(
    /** Shown name, also the name of the object on the plate. */
    val name: String,
    /** Path include / use resolve against: the opened file, else the draft. */
    val file: String,
    /** Source as last synced from the editor. */
    val source: String,
    /** Bumped when a different source is loaded, so the editor replaces its text. */
    val loadId: Int = 0,
    val params: List<ScadParam> = emptyList(),
    /** Customizer values that differ from the parameters' defaults. */
    val values: Map<String, Any> = emptyMap(),
    /** The source doesn't parse (the Customizer keeps the last good parameters). */
    val parseError: Boolean = false,
    val log: String = "",
    val status: String? = null,
    val statusError: Boolean = false,
    val rendering: Boolean = false,
    /** The code's mesh has no place for some of the painting on the object it replaces: nothing was placed yet, the user decides. */
    val paintAsk: Boolean = false,
    /** Name of the object this editor put on the plate; Render replaces it. */
    val onPlate: String? = null,
    /**
     * Index of the [onPlate] object the editor was opened on, so it is told apart from objects of the same name (two
     * "Cube.stl"); used only while that object still has the name. Null: the last object of that name.
     */
    val onPlateAt: Int? = null,
    /** Live preview: edits re-render the preview, Customizer changes also the object on the plate. */
    val autoRender: Boolean = true,
    /** The editor's 3D preview: the last design that rendered. */
    val preview: PreviewMesh? = null,
    /** The preview shows an older version (the current one failed or is being rendered). */
    val previewStale: Boolean = false,
    /** The preview is a coarse one made while a slider is dragged. */
    val draftPreview: Boolean = false,
    val previewing: Boolean = false,
    /** Shape-builder design the source is generated from; null = hand-written code. */
    val shapes: ShapeDesign? = null,
    /** Selected shape ids in the builder. */
    val selected: List<Int> = emptyList(),
    /** Name of the unsaved design this one replaced, kept until it is restored or discarded. */
    val previous: String? = null,
    /** [app.orcaandroid.scad.draftKey] of the content that exists elsewhere too (see [app.orcaandroid.scad.ScadDraft]). */
    val saved: Int? = null,
) {
    // A shape design's sliders read its dimensions: the params re-parsed from the code lag behind while dragging.
    fun value(p: ScadParam): Any = shapes?.dim(p.name)?.value ?: values[p.name] ?: p.initial
}

/**
 * The Build workspace's object: what the open shape design put on the plate as pieces, while the design is shown on
 * the plate (eye toggle). The main view then shows it alone and edits its shapes; null otherwise.
 */
val UiState.buildObject: Int? get() {
    val s = design.scad?.takeIf { it.shapes != null && design.scadOnPlate && !design.scadHidden && chrome.screen == Screen.PREPARE } ?: return null
    val name = s.onPlate ?: return null
    val objects = workspace.scene.objects
    fun isIt(o: SceneObject?) = o != null && o.name == name && ScadDesign.of(o)?.pieces == true
    s.onPlateAt?.takeIf { isIt(objects.getOrNull(it)) }?.let { return it }
    return objects.indexOfLast(::isIt).takeIf { it >= 0 }
}

/**
 * OpenSCAD modelling: edits a .scad source with its Customizer parameters and renders it (in the
 * ":scad" process, see [ScadClient]) onto the plate. The draft survives closing the editor and the
 * app (files/openscad/draft.*).
 */
/** Delay before a preview while a slider is dragged (ms): the newest value is taken once the running render ends. */
private const val DRAG_DEBOUNCE = 40L

/** Starts the last line of a saved shape-builder .scad file; the rest of the line is the design's JSON. */
private const val SHAPES_MARK = "// OrcaStudio shapes: "

/** A shape design as a .scad file: its [code], then the shapes as a last comment line, with the code's hash ([shapesIn]). */
internal fun shapesFile(shapes: ShapeDesign, code: String): String =
    code.trimEnd() + "\n\n" + SHAPES_MARK + shapes.json().put("code", code.trimEnd().hashCode()) + "\n"

/**
 * The shapes in .scad file [text] when its code is still what the builder wrote: by the hash saved with it, as another app
 * version or another "Round shapes: detail" writes the same shapes differently; in a file without one, by that code itself.
 */
internal fun shapesIn(text: String): ShapeDesign? {
    val json = runCatching { JSONObject(text.substringAfterLast("\n$SHAPES_MARK", "").trim()) }.getOrNull() ?: return null
    val shapes = runCatching { ShapeDesign.of(json) }.getOrNull() ?: return null
    val code = text.substringBeforeLast("\n$SHAPES_MARK").trimEnd()
    return shapes.takeIf { if (json.has("code")) json.optInt("code") == code.hashCode() else it.toScad().trimEnd() == code }
}

/** Rendered shape pieces kept in files/openscad/pieces (least recently used go first). */
private const val PIECE_CACHE = 500

/**
 * Piece code that draws nothing on purpose: its shape's body is a placeholder, an empty statement with a comment such
 * as "; // (no text)" or "; /* (no sketch) */" (blank text, a model or sketch not chosen yet). Only such a piece's
 * empty render is kept; any other empty piece is a problem.
 */
internal fun placeholderPiece(scad: String): Boolean {
    val last = scad.lineSequence().lastOrNull { it.isNotBlank() }?.trim()?.removePrefix(";")?.trimStart() ?: return false
    return last.startsWith("// (") || last.startsWith("/* (")
}

/**
 * The object called [name] that a design was placed as, or null when it is gone: object [at] (the one the editor was opened
 * on) while it keeps that name, else the last one of that name. Only an object that carries a design counts, so a model of
 * the user's own that happens to be called "box.stl" is never replaced.
 */
internal fun placedObject(objects: List<SceneObject>, name: String?, at: Int?): Int? {
    fun isIt(o: SceneObject?) = o != null && o.name == name && ScadDesign.of(o) != null
    return at?.takeIf { isIt(objects.getOrNull(it)) } ?: objects.indexOfLast(::isIt).takeIf { it >= 0 }
}

/**
 * Whether an object's [volumes] still hold the meshes a placement gave them, [pieces] saying which piece volume index holds:
 * [app.orcaandroid.core.Engine.setVolumes] puts a piece's mesh at its matrix, while the 3MF loader centres every mesh and
 * moves its offset instead, and a centred mesh put at a piece's matrix lands half its height too low. One volume that is
 * where it was put is enough: the user may have moved another in Prepare.
 */
internal fun asPlaced(volumes: List<Volume>, pieces: Collection<Pair<ShapeDesign.Piece, Int>>): Boolean =
    pieces.isEmpty() || pieces.any { (p, index) ->
        val o = volumes.firstOrNull { it.index == index }?.offset ?: return@any false
        kotlin.math.abs(o.x - p.matrix[3]) < 0.01 && kotlin.math.abs(o.y - p.matrix[7]) < 0.01 && kotlin.math.abs(o.z - p.matrix[11]) < 0.01
    }

private val IDENTITY = listOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)

class ScadController(private val store: Store) {
    private val engine = store.engine
    private val client = ScadClient(store.app)
    private val dir get() = File(store.app.filesDir, "openscad").apply { mkdirs() }
    private val draftFile get() = File(dir, "draft.scad")
    private val draftMeta get() = File(dir, "draft.json")
    /** The unsaved design the last replacement would have lost ([restorePrevious]). */
    private val previousFile get() = File(dir, "draft.prev.json")
    /** The drawing open in the sketch editor ([keepDrawing]). */
    private val drawingFile get() = File(dir, "drawing.json")
    @Volatile private var drawing: OpenDrawing? = null
    private var drawingJob: Job? = null
    /** The draft on disk while [open] shows its placeholder: what the caller's [load] replaces. */
    private var closedDraft: ScadDraft? = null
    private val draftLock = Any()
    private var paramsJob: Job? = null
    private var draftJob: Job? = null
    /** The last write of the draft files outside the editor's pause ([close], [slotsMoved]): the next one, and [open], wait for it. */
    @Volatile private var draftWrite: Job? = null
    private val movedDrafts = MovedDesigns(::HashMap)
    private val movedPrevious = MovedDesigns(::HashMap)
    private var renderJob: Job? = null
    private var renderAgain = false
    private var previewDelay: Job? = null
    private var previewJob: Job? = null
    private var previewAgain = false
    /** The render [afterRequest] queued, waiting for the running request to end ([awaitIdle] waits for it too). */
    private var againJob: Job? = null
    /** The next preview replaces the object on the plate (a Customizer change). */
    private var pushToPlate = false
    /**
     * A Customizer slider is being dragged: previews come at once and coarse (few circle segments),
     * the full one when it is let go (user, 2026-10-13: as instant as possible).
     */
    private var dragging = false
    /** The STL [ScadEditorState.preview] was read from and the input it was rendered from. */
    private var previewStl: File? = null
    private var previewKey: String? = null
    /** That render's console output and status (null for a coarse one): shown again when a failed edit is taken back. */
    private var previewNote: Pair<String, String>? = null

    /** Path of the STL the current preview mesh was read from, for [design_snapshot]; null when none rendered. */
    val previewStlPath: String? get() = previewStl?.takeIf { it.isFile }?.path

    private val failures = MutableStateFlow(0)

    /** Counts shape-builder renders that failed (also with OpenSCAD missing), so the view can show the error. */
    val buildFailures: StateFlow<Int> = failures.asStateFlow()

    private val available = MutableStateFlow(true)

    /** False once a render found the build without libopenscad.so ([ScadUnavailable.notInBuild]); nothing can render then. */
    val openscadAvailable: StateFlow<Boolean> = available.asStateFlow()

    private val failedShapes = MutableStateFlow<Set<Int>>(emptySet())

    /** Ids of the shapes whose piece failed in the last shape-builder render (all of them when OpenSCAD is missing). */
    val shapeFailures: StateFlow<Set<Int>> = failedShapes.asStateFlow()

    private fun noteUnavailable(e: ScadUnavailable) { if (e.notInBuild) available.value = false }

    /**
     * Bumped by each [load]: a render started for an earlier design still lands on the plate, but must not write its
     * object name, status or preview into the design loaded since.
     */
    private var loadGen = 0

    private val st get() = store.value.design.scad

    /** The open design was replaced, closed or turned into code: what the shape builder picked in it (a face) is stale. */
    var onDesignChanged: () -> Unit = {}
    /** A design is open (the saved draft or a loaded one), nothing of it is rendered yet: a drawing kept for it can go on ([keptDrawing]). */
    var onDesignOpened: () -> Unit = {}
    /** The shape design goes from the first to the second ([setShapes], every edit incl. a slider): a face pick on it may be stale. */
    var onShapesChanged: (ShapeDesign?, ShapeDesign) -> Unit = { _, _ -> }

    private fun set(transform: (ScadEditorState) -> ScadEditorState) =
        store.update { s -> s.copy(design = s.design.copy(scad = s.design.scad?.let(transform))) }

    /**
     * After an edit: the preview is of older code until it is rendered again, which without live preview only happens on
     * request. Not while a slider is dragged: its previews follow at once.
     */
    private fun markPreview() { if (!dragging) set { it.copy(previewStale = staleFor(it)) } }

    private fun staleFor(s: ScadEditorState) = s.preview != null && previewKey != key(s)

    /**
     * Opens the editor on the saved draft (or the first example). A [newDesign] (not an object's own design)
     * moves to an empty plate when the draft isn't on the plate yet.
     *
     * [draft] false: the caller loads its own design right after (an object's design, a mesh, a new or opened file), so
     * the draft only opens the editor: no plate link, no shapes, no render. Rendering it would place the old draft on the
     * plate once its object is gone (or put its mesh into an object of the same name) when the caller's load comes later
     * than the render delay, e.g. a large mesh being wrapped.
     */
    fun open(newDesign: Boolean = true, draft: Boolean = true) = store.launch {
        if (st != null) return@launch
        draftWrite?.join()
        if (st != null) return@launch
        if (!draft) {
            val (auto, previous) = withContext(Dispatchers.IO) {
                val meta = runCatching { JSONObject(draftMeta.readText()) }.getOrNull()
                closedDraft = runCatching {
                    ScadDraft(meta?.optString("name")?.takeIf { it.isNotEmpty() } ?: ScadExamples.BOX.file, meta?.optString("file").orEmpty(),
                        draftFile.readText(), meta?.optString("values")?.takeIf { it.isNotEmpty() } ?: ScadParam.encode(emptyMap()),
                        meta?.optString("onPlate")?.takeIf { it.isNotEmpty() }, meta?.takeIf { it.has("saved") }?.getInt("saved"),
                        meta?.optJSONObject("shapes"))
                }.getOrNull()
                (meta?.optBoolean("autoRender", true) ?: true) to readPrevious()?.name
            }
            store.update {
                it.copy(design = it.design.copy(scad = ScadEditorState(name = ScadExamples.BOX.file, file = draftFile.path, source = "",
                    autoRender = auto, previous = previous)),
                    chrome = it.chrome.copy(screen = Screen.PREPARE))
            }
            return@launch
        }
        val (source, meta) = withContext(Dispatchers.IO) {
            (draftFile.takeIf { it.isFile }?.readText() ?: ScadExamples.BOX.source) to
                runCatching { JSONObject(draftMeta.readText()) }.getOrNull()
        }
        val file = meta?.optString("file")?.takeIf { it.isNotEmpty() && File(it).isFile } ?: draftFile.path
        store.update {
            it.copy(design = it.design.copy(scad = ScadEditorState(
                name = meta?.optString("name")?.takeIf { n -> n.isNotEmpty() } ?: ScadExamples.BOX.file,
                file = file, source = source,
                values = ScadParam.decode(meta?.optString("values")),
                onPlate = meta?.optString("onPlate")?.takeIf { n -> n.isNotEmpty() },
                autoRender = meta?.optBoolean("autoRender", true) ?: true,
                shapes = meta?.optJSONObject("shapes")?.let { j -> runCatching { ShapeDesign.of(j) }.getOrNull() },
                saved = meta?.takeIf { m -> m.has("saved") }?.optInt("saved"),
                previous = readPrevious()?.name,
            )), chrome = it.chrome.copy(screen = Screen.PREPARE))
        }
        onDesignOpened()
        if (newDesign && placed(st?.onPlate) == null) useEmptyPlate()
        refreshParams(0)
        if (!buildIfShapes()) preview()
    }

    /**
     * A shape design is edited in the main view, the Build workspace (Tinkercad-like; user 2026-10-25: the separate
     * preview pane is the old view): it goes on the plate as pieces once it has a solid shape ([placeShapes]), and an
     * object placed before gets the draft's edits ([showBuild]). Code designs keep the preview pane. True for a shape design.
     */
    private fun buildIfShapes(): Boolean {
        if (st?.shapes == null) return false
        store.update { it.copy(design = it.design.copy(scadOnPlate = true, scadHidden = false)) }
        if (store.value.buildObject == null) placeShapes()
        return true
    }

    /** Puts the shape design on the plate as pieces (a new design, or one placed as a single mesh); empty: nothing yet. */
    private fun placeShapes() {
        if (st?.shapes?.pieces()?.any { !it.hole } == true) pushBuild()
    }

    /** The plate [useEmptyPlate] added; it goes again when the editor closes while it is still empty. */
    private var addedPlate: AddedPlate? = null

    /**
     * A new design starts on an empty plate (user, 2026-10-13), so placing it can't land on or move the
     * project's objects: the active plate if it is empty, else the first empty one, else a new one.
     */
    private suspend fun useEmptyPlate() {
        val s = store.value.workspace.scene
        if (s.plates.isEmpty() || s.plateEmpty(store.value.workspace.activePlate)) return
        val free = s.plates.indices.firstOrNull { s.plateEmpty(it) }
        if (free != null) { store.update { it.copy(workspace = it.workspace.copy(activePlate = free)) }; return }
        // At the plate limit (or without a printer) the design stays on the active plate.
        val scene = runCatching { engine.addPlate() }.getOrNull() ?: return
        val added = AddedPlate(scene.plates.lastIndex, store.value.workspace.activePlate, scene)
        store.applyScene(scene, commits = 1)
        addedPlate = added
        store.addedPlate = added
        store.update { it.copy(workspace = it.workspace.copy(activePlate = scene.plates.lastIndex)) }
    }

    /** Opens a .scad file (from the file picker, a download or a model site's zip). */
    fun openFile(file: File) = store.launch {
        val source = withContext(Dispatchers.IO) { file.readText() }
        if (st == null) open(draft = false).join()
        store.update { it.copy(design = it.design.copy(scadHidden = false)) }
        // A shape-builder design saved by [save] reopens in the builder; if its code was edited since, it opens as
        // code without the (stale) shapes line.
        val shapes = shapesIn(source)
        if (shapes != null) load(file.name, file.path, shapes.toScad(), shapes = shapes)
        else load(file.name, file.path, if ("\n$SHAPES_MARK" in source) source.substringBeforeLast("\n$SHAPES_MARK").trimEnd() + "\n" else source)
    }

    fun openUri(uri: Uri) = store.launch {
        openFile(store.resources.importFile(uri, "openscad")).join()
    }

    /** Opens the design an object was rendered from (kept in the project, see [ScadDesign]). */
    fun editObject(index: Int) = store.launch {
        val obj = store.value.workspace.scene.objects.getOrNull(index) ?: return@launch
        val design = ScadDesign.of(obj) ?: return@launch
        showPlateOf(obj)
        if (st == null) open(newDesign = false, draft = false).join()
        // A design with its own include files gets them back in a folder of its own.
        val file = if (design.files.isEmpty()) draftFile.path else withContext(Dispatchers.IO) {
            design.unpack(File(dir, "designs/" + Integer.toHexString(design.encode().hashCode()))).path
        }
        load(design.name, file, design.shapes?.toScad() ?: design.source, design.values, onPlate = obj.name, shapes = design.shapes,
            onPlateAt = index)
    }

    /** The builder opens on the plate that holds [obj], so it is framed there and not on the plate that was active. */
    private fun showPlateOf(obj: SceneObject) {
        val plate = obj.instances.firstOrNull()?.plate ?: return
        if (store.value.workspace.activePlate != plate) store.update { it.copy(workspace = it.workspace.copy(activePlate = plate)) }
    }

    /**
     * Opens any object in the shape builder: a design as [editObject]; a plain mesh object becomes a design of one
     * MESH shape per part (a hole per negative volume), where the volume sits in the object, filament kept. The object
     * is tagged with it as already placed, so nothing is rendered until the first edit (which then keeps it centred).
     * The editor opens once the parts are read (not before: an empty code editor would cover the view meanwhile, and stay
     * up if reading fails). A focus room closed meanwhile drops the wrap.
     */
    fun editMesh(index: Int) = store.launch(store.str(R.string.shape_reading_mesh).takeIf {
        // The room's toolbar shows its own busy bar.
        store.value.workspace.focus == null && ScadDesign.of(store.value.workspace.scene.objects.getOrNull(index)) == null
    }) {
        val obj = store.value.workspace.scene.objects.getOrNull(index) ?: return@launch
        if (ScadDesign.of(obj) != null) { editObject(index).join(); return@launch }
        val inRoom = store.value.workspace.focus != null
        showPlateOf(obj)
        // The editor may still hold an earlier shape design (and a render of it queued): while the volumes are exported
        // nothing of it may reach the plate, or it lands there as a stray object. [load] below lifts the hold; every other
        // way out (a failed export, a closed room, any exception) lifts it in the finally, so the hold can't stay on, and
        // the plate then catches up with the design the editor still holds. A hold that was already on (a sketch being
        // drawn) is left as it was.
        val tookHold = st != null && !buildHeld
        if (st != null) { holdBuild(true); previewJob?.cancel(); renderJob?.cancel() }
        val myHold = holdTaken
        try {
            val tmp = File(store.app.cacheDir, "openscad/volumes-${System.nanoTime()}").apply { mkdirs() }
            val shapes = try {
                val volumes = engine.exportVolumes(index, tmp.path)
                withContext(Dispatchers.IO) {
                    val meshes = File(dir, "meshes").apply { mkdirs() }
                    volumes.mapIndexed { i, (vi, path, b) ->
                        val src = File(path)
                        val file = File(meshes, "mesh-" + MessageDigest.getInstance("SHA-1").digest(src.readBytes())
                            .joinToString("") { "%02x".format(it) }.take(16) + ".stl")
                        if (!file.isFile) src.copyTo(file)
                        val vol = obj.volumes.firstOrNull { it.index == vi }
                        val hole = vol?.type == VolumeType.NEGATIVE
                        Shape(i + 1, Shape.Kind.MESH, vol?.name?.ifEmpty { null } ?: obj.name,
                            D3(maxOf(0.01, b[3] - b[0]), maxOf(0.01, b[4] - b[1]), maxOf(0.01, b[5] - b[2])),
                            pos = D3((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, b[2]), hole = hole, file = file.absolutePath,
                            extra = Shape.MESH_BOUNDS.zip(b).toMap(),
                            filament = if (hole) 0 else vol?.settings?.get("extruder")?.toIntOrNull() ?: 0)
                    }
                }
            } catch (e: OrcaException) {
                // No editor opens (nothing was read): the user sees why, the mesh stays as it was.
                store.toast(e.message ?: store.str(R.string.shape_import_failed)); return@launch
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { tmp.deleteRecursively() }
            }
            if (shapes.none { !it.hole }) { store.toast(store.str(R.string.shape_import_failed)); return@launch }
            // Done / Back closed the room while the parts were read: the visit is over, the mesh stays as it was.
            if (inRoom && store.value.workspace.focus == null) return@launch
            val d = ShapeDesign(shapes, nextId = shapes.size + 1)
            val name = obj.name.substringBeforeLast('.') + ".scad"
            // In the focus room the wrap is a plate step of its own: the room's entry snapshot is then the untagged mesh (without
            // it the first render's step snapshots the tagged object and Undo / a discarding roomEnd would keep the design).
            store.applyScene(engine.setObjectModule(index, ScadDesign(name, d.toScad(), emptyMap(), shapes = d, pieces = true).encode(),
                undo = inRoom), commits = 1)
            if (st == null) open(newDesign = false, draft = false).join()
            load(name, draftFile.path, d.toScad(), onPlate = obj.name, shapes = d, onPlateAt = index)
        } finally {
            // No-op once [load] has lifted the hold.
            if (tookHold && holdTaken == myHold) holdBuild(false)
        }
    }

    fun loadExample(example: ScadExamples.Example) = load(example.file, draftFile.path, example.source)

    /** A new design from the box template. */
    fun new() = load("untitled.scad", draftFile.path, ScadExamples.BLANK.source)

    /** A new design built from shapes (no code). */
    fun newShapes() = store.launch {
        if (st == null) open(draft = false).join()
        val d = ShapeDesign()
        load(store.str(R.string.shape_new_name), draftFile.path, d.toScad(), shapes = d)
    }

    private fun readPrevious(): ScadDraft? = ScadDraft.decode(previousFile.takeIf { it.isFile }?.runCatching { readText() }?.getOrNull())

    private fun ScadEditorState.draft() = ScadDraft(name, if (file != draftFile.path) file else "", source, ScadParam.encode(values),
        onPlate, saved, shapes?.json())

    /**
     * Keeps the design about to be replaced by [source] / [values] when that would lose it (the editor's undo doesn't
     * reach it, and a dialog would hang AI tools). Returns the kept design's name, if one was kept.
     */
    private fun keepReplaced(source: String, values: String): String? {
        val cur = st ?: return null
        // The placeholder of open(draft = false): the design being replaced is still the one on disk.
        val old = if (cur.loadId == 0 && cur.source.isEmpty() && cur.shapes == null) closedDraft else cur.draft()
        closedDraft = null
        val lost = old?.lostBy(source, values) { key ->
            store.value.workspace.scene.objects.any { o ->
                ScadDesign.of(o)?.let { draftKey(it.source, ScadParam.encode(it.values)) == key } == true
            }
        } == true
        if (!lost) return null
        return runCatching { writeAtomic(previousFile, old!!.encode()); old.name }
            .onFailure { android.util.Log.w("Orca", "replaced design not kept", it) }.getOrNull()
    }

    /** Swaps the kept design back in; the one it replaces is kept in turn if it would be lost. */
    fun restorePrevious() {
        val p = readPrevious() ?: return discardPrevious()
        val file = p.file.takeIf { it.isNotEmpty() && File(it).isFile } ?: draftFile.path
        val shapes = p.shapes?.let { j -> runCatching { ShapeDesign.of(j) }.getOrNull() }
        val onPlate = p.onPlate?.takeIf { n -> store.value.workspace.scene.objects.any { it.name == n && ScadDesign.of(it) != null } }
        load(p.name, file, p.source, ScadParam.decode(p.values), onPlate, shapes, saved = p.saved, restoring = true)
    }

    fun discardPrevious() {
        previousFile.delete()
        set { it.copy(previous = null) }
    }

    /** [saved]: see [ScadEditorState.saved]; a loaded design exists where it came from, a restored one only if it did. */
    private fun load(name: String, file: String, source: String, values: Map<String, Any> = emptyMap(), onPlate: String? = null,
                     shapes: ShapeDesign? = null, onPlateAt: Int? = null,
                     saved: Int? = draftKey(source, ScadParam.encode(values)), restoring: Boolean = false) {
        val kept = keepReplaced(source, ScadParam.encode(values))
        // Restored, and nothing took its place: the kept copy is the draft again.
        if (restoring && kept == null) previousFile.delete()
        val previous = kept ?: readPrevious()?.name
        buildHeld = false
        failedShapes.value = emptySet()
        onDesignChanged()
        // A render or preview queued for the previous design is dropped; one still running keeps its result to itself.
        loadGen++
        renderAgain = false
        previewAgain = false
        paintMayGo = null
        set { it.copy(name = name, file = file, source = source, loadId = it.loadId + 1, values = values,
            params = emptyList(), log = "", status = null, paintAsk = false, onPlate = onPlate, onPlateAt = onPlateAt, preview = null, shapes = shapes,
            selected = emptyList(), saved = saved, previous = previous) }
        onDesignOpened()
        refreshParams(0)
        saveDraft()
        pushToPlate = false
        if (onPlate == null) store.launch { useEmptyPlate() }
        if (!buildIfShapes()) preview()
    }

    /** A [close] waiting for the last edit to reach the plate. */
    private var closing: Job? = null

    /**
     * Closes the builder. In the Build workspace the render is the save, so an edit not on the plate yet is rendered first
     * (its delay skipped) under a busy dialog, whose Cancel closes without it. Returns the job to wait for (that render, then
     * the removal of the plate added for the design; the focus room waits for it), or null when there is none.
     */
    fun close(): Job? {
        closing?.takeIf { it.isActive }?.let { return it }
        if (!flushBuild()) return closeNow()
        return store.launch(store.str(R.string.scad_closing), cancel = { againJob?.cancel(); stop() }) {
            awaitIdle()
            closeNow()?.join()
        }.also { closing = it }
    }

    /**
     * Build workspace: starts the render the last edit still waits for (its delay skipped), or one when the object on the
     * plate differs from the design. True while a render is running or queued. Held edits (a sketch being drawn) stay off.
     */
    private fun flushBuild(): Boolean {
        val s = st ?: return false
        if (s.shapes == null || !store.value.design.scadOnPlate || buildHeld) return false
        val waiting = previewDelay?.isActive == true
        previewDelay?.cancel()
        val o = store.value.buildObject
        if (waiting || o != null && ScadDesign.of(store.value.workspace.scene.objects.getOrNull(o))?.shapes != s.shapes) {
            if (renderJob?.isActive == true || previewJob?.isActive == true) renderAgain = true else render()
        }
        return renderJob?.isActive == true || renderAgain || againJob?.isActive == true
    }

    /** Closes the builder at once: a running or queued render is dropped. */
    private fun closeNow(): Job? {
        buildHeld = false
        onDesignChanged()
        renderAgain = false
        againJob?.cancel()
        paramsJob?.cancel()
        renderJob?.cancel()
        previewDelay?.cancel()
        previewJob?.cancel()
        previewStl?.delete(); previewStl = null; previewKey = null; previewNote = null
        saveDraft(now = true)
        store.update { it.copy(design = it.design.copy(scad = null, scadOnPlate = false)) }
        client.release()
        // The plate added for the design goes again if nothing was placed on it.
        val added = addedPlate ?: return null
        addedPlate = null
        return store.launch {
            // Undone already, or the plate in its place is the user's.
            if (store.addedPlate !== added || added.undone) return@launch
            val plate = added.index
            val s = store.value.workspace.scene
            if (s.plates.size < 2 || plate !in s.plates.indices || !s.plateEmpty(plate)) return@launch
            val scene = engine.deletePlates(listOf(plate))
            store.applyScene(scene)
            store.update { it.copy(workspace = it.workspace.copy(activePlate = (if (it.workspace.activePlate > plate) it.workspace.activePlate - 1 else it.workspace.activePlate).coerceIn(0, scene.plates.lastIndex))) }
        }
    }

    /**
     * The shape builder changed the design: the code is generated again and previewed. Customizer
     * values are dropped, the dimensions hold them.
     */
    fun setShapes(design: ShapeDesign, selected: List<Int>) {
        val s = st ?: return
        val source = design.toScad()
        onShapesChanged(s.shapes, design)
        // An empty design has nothing to preview: drop the last mesh.
        set { it.copy(shapes = design, selected = selected, source = source, values = emptyMap(),
            preview = if (design.shapes.isEmpty()) null else it.preview) }
        if (s.source == source) {
            // The code doesn't say everything (a part's filament, a sketch's constraints): the draft and the plate still need it.
            if (s.shapes != design) {
                saveDraft()
                if (store.value.buildObject != null && s.shapes?.pieces() != design.pieces()) pushBuild()
            }
            return
        }
        refreshParams(300)
        saveDraft()
        // A dimension change is a Customizer-like change: the object on the plate follows.
        pushToPlate = s.shapes?.let { it.dims != design.dims && it.withDims(design.dims) == design } == true
        // The Build workspace shows the object itself: every edit goes there.
        if (store.value.buildObject != null) { pushBuild(); return }
        // Not on the plate yet (or removed from it): the first solid shape puts it there.
        if (store.value.design.scadOnPlate) { placeShapes(); return }
        if (st?.autoRender == true) preview(if (dragging) DRAG_DEBOUNCE else 500) else markPreview()
    }

    fun select(ids: List<Int>) = set { it.copy(selected = ids) }

    /** Turns a shape design into plain code (the shapes are dropped, the code is kept); code is edited with the preview pane. */
    fun detachShapes() {
        onDesignChanged()
        set { it.copy(shapes = null, selected = emptyList(), loadId = it.loadId + 1) }
        store.update { it.copy(design = it.design.copy(scadOnPlate = false)) }
        saveDraft()
        preview()
    }

    /** The editor's text changed. */
    fun edit(source: String) {
        if (st?.shapes != null) return
        if (st?.source == source) return
        set { it.copy(source = source) }
        markPreview()
        refreshParams(600)
        saveDraft()
        pushToPlate = false
        if (st?.autoRender == true) preview(1200)
    }

    fun setValue(p: ScadParam, value: Any, dragging: Boolean = false) {
        this.dragging = dragging
        // Shape designs keep slider values in their dimensions.
        val sd = st?.shapes
        if (sd != null && value is Double && sd.dim(p.name) != null) {
            setShapes(sd.withDims(sd.dims.map { if (it.name == p.name) it.copy(value = value) else it }), st?.selected.orEmpty())
            return
        }
        if (st?.value(p) == value) return
        set { s -> s.copy(values = if (value == p.initial) s.values - p.name else s.values + (p.name to value)) }
        markPreview()
        saveDraft()
        onCustomizerChange()
    }

    /**
     * A shape design's slider is moved through the builder ([ShapeController.slideDim], which keeps its undo) instead of
     * [setValue]: [on] while it is dragged, so previews stay quick; [endDrag] ends it.
     */
    fun dragDim(on: Boolean) { dragging = on }

    /** The slider was let go: the full-quality preview (and the object on the plate) follow. */
    fun endDrag() {
        if (!dragging) return
        dragging = false
        if (st?.autoRender == true) preview() else markPreview()
    }

    /** Every parameter back to its default; Undo in the message brings the values back, while the same design is open. */
    fun resetValues() {
        val before = st ?: return
        setValues(emptyMap())
        store.toast(store.str(R.string.changes_reset), MessageAction(store.str(R.string.undo)) {
            val now = st
            if (now?.loadId == before.loadId && now.file == before.file) setValues(before.values + now.values)
        })
    }

    private fun setValues(values: Map<String, Any>) {
        set { it.copy(values = values) }
        markPreview()
        saveDraft()
        onCustomizerChange()
    }

    fun setAutoRender(on: Boolean) {
        set { it.copy(autoRender = on) }
        saveDraft()
        if (on) preview()
    }

    /** Live preview: re-renders the preview, then the object already on the plate (never adds one). */
    private fun onCustomizerChange() {
        if (st?.autoRender != true) return
        pushToPlate = true
        preview(if (dragging) DRAG_DEBOUNCE else 300)
    }

    /** What a render depends on; whole-line comments don't count (renaming a shape only changes its comment). */
    private fun key(s: ScadEditorState, draft: Boolean = false) = s.file + "\u0000" +
        s.source.lineSequence().filterNot { it.trimStart().startsWith("//") }.joinToString("\n") + "\u0000" + ScadParam.encode(s.values) +
        if (draft) "\u0000draft" else ""

    /** Renders the current design into the preview after [debounce] ms (F5). */
    fun preview(debounce: Long = 0) {
        previewDelay?.cancel()
        previewDelay = store.scope.launch {
            delay(debounce)
            // One request at a time: the newest state is previewed when the running one is done.
            if (previewJob?.isActive == true || renderJob?.isActive == true) { previewAgain = true; return@launch }
            runPreview()
        }
    }

    private fun runPreview() {
        val s = st ?: return
        val draft = dragging
        val k = key(s, draft)
        if (k == previewKey && s.preview != null) {
            // Back at the code the preview shows: the error of the version in between goes.
            val note = previewNote
            set { if (note != null && it.statusError) it.copy(previewStale = false, log = note.first, status = note.second, statusError = false)
                else it.copy(previewStale = false) }
            pushPreview(); return
        }
        previewJob = store.scope.launch {
            set { it.copy(previewing = true, previewStale = it.preview != null) }
            try {
                val out = File(store.app.cacheDir, "openscad/preview/${System.nanoTime()}.stl")
                // Draft: a last top-level assignment wins in OpenSCAD, so this caps round things at 16 segments
                // (calls with their own $fn keep it). Appended, so the line numbers stay the same.
                val source = if (draft) s.source + "\n\$fn = 16;\n" else s.source
                val r = client.render(source, s.file, ScadParam.encode(s.values), out)
                val stl = r.stl
                val mesh = stl?.let { withContext(Dispatchers.IO) { runCatching { PreviewMesh.readStl(it) }.getOrNull() } }
                // Another design was loaded meanwhile: this result is not its preview.
                if (st?.let { key(it, draft) } != k) {
                    out.delete(); stl?.delete()
                    previewAgain = true
                    return@launch
                }
                if (stl != null && mesh != null) {
                    previewStl?.delete()
                    previewStl = stl
                    previewKey = k
                    previewNote = if (draft) null else r.log to summary(r)
                    // A draft's log would only warn about the overridden $fn.
                    if (draft) set { it.copy(preview = mesh, previewStale = false, draftPreview = true) }
                    else set { it.copy(log = r.log, preview = mesh, previewStale = false, status = summary(r), statusError = false, draftPreview = false) }
                    pushPreview()
                } else {
                    out.delete()
                    val res = when { !r.ok -> R.string.scad_failed; r.dimension == 2 -> R.string.scad_2d; else -> R.string.scad_empty }
                    set { it.copy(log = r.log, previewStale = it.preview != null, status = store.str(res), statusError = true) }
                }
            } catch (e: CancellationException) {
                set { it.copy(status = store.str(R.string.scad_stopped), statusError = false) }
                throw e
            } catch (e: Exception) {
                set { it.copy(log = "", status = message(e), statusError = true) }
            } finally {
                set { it.copy(previewing = false) }
                afterRequest()
            }
        }
    }

    /** After a Customizer change, puts the fresh preview on the plate in place of the old object. */
    private fun pushPreview() {
        if (!pushToPlate || dragging) return
        pushToPlate = false
        val s = st ?: return
        if (placed(s.onPlate) == null) return
        render()
    }

    private fun afterRequest() {
        if (renderAgain) {
            renderAgain = false
            againJob = store.scope.launch { renderJob?.join(); previewJob?.join(); render() }
        } else if (previewAgain) {
            previewAgain = false
            // Called by the job that just ended, which still counts as running: asked right away, the request would only be queued again.
            againJob = store.scope.launch { renderJob?.join(); previewJob?.join(); preview() }
        }
    }

    private fun refreshParams(debounce: Long) {
        paramsJob?.cancel()
        paramsJob = store.scope.launch {
            delay(debounce)
            val s = st ?: return@launch
            val json = try {
                client.parameters(s.source, s.file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                set { it.copy(status = message(e), statusError = true) }
                return@launch
            }
            if (json == null) { set { it.copy(parseError = true) }; return@launch }
            val params = ScadParam.parse(json)
            set { cur ->
                // Keep values whose parameter still exists with the same kind.
                cur.copy(params = params, values = ScadParam.keep(cur.values, params), parseError = false)
            }
        }
    }

    /**
     * Writes the design to the draft files, after a pause unless [now]. [now] takes the state as it is at the call: [close]
     * clears it right after, before the write runs. The placeholder [open] shows while an object's design is on its way
     * (no source yet, nothing loaded) is never written over the draft.
     */
    private fun saveDraft(now: Boolean = false) {
        draftJob?.cancel()
        val write: suspend (ScadEditorState?) -> Unit = { s ->
            if (s != null && !(s.loadId == 0 && s.source.isEmpty() && s.shapes == null)) withContext(Dispatchers.IO) {
                runCatching {
                    val meta = JSONObject()
                        .put("name", s.name)
                        .put("file", if (s.file != draftFile.path) s.file else "")
                        .put("values", ScadParam.encode(s.values))
                        .put("onPlate", s.onPlate ?: "")
                        .put("autoRender", s.autoRender)
                        .apply { s.saved?.let { put("saved", it) }; s.shapes?.let { put("shapes", it.json()) } }
                        .toString()
                    // A write under way can't be cancelled: the next one waits for it, they share the temporary file.
                    synchronized(draftLock) {
                        // The source always goes to the draft; an opened file stays the include<> base.
                        writeAtomic(draftFile, s.source)
                        writeAtomic(draftMeta, meta)
                    }
                }.onFailure { android.util.Log.w("Orca", "design draft not saved", it) }
            }
        }
        if (now) { val s = st; afterDraftWrite { write(s) } }
        else draftJob = store.scope.launch { delay(1500); write(st) }
    }

    private fun afterDraftWrite(block: suspend () -> Unit) {
        val last = draftWrite
        draftWrite = store.container.appScope.launch { last?.join(); block() }
    }

    /** Filament slots went or came back: the closed draft and the design kept from before it, which no scene has, follow. */
    fun slotsMoved(m: SlotsMove) {
        val open = st?.let { it.loadId != 0 || it.source.isNotEmpty() || it.shapes != null } == true
        if (open && st?.shapes !== m.open) saveDraft()
        afterDraftWrite {
            withContext(Dispatchers.IO) {
                synchronized(draftLock) {
                    if (!open) moveShapes(draftMeta, movedDrafts, m)
                    moveShapes(previousFile, movedPrevious, m)
                }
            }
        }
    }

    /** The shape design in the JSON of [file] with its filament numbers moved. */
    private fun moveShapes(file: File, moved: MovedDesigns, m: SlotsMove) {
        if (!file.isFile) return
        runCatching {
            val j = JSONObject(file.readText())
            val shapes = ShapeDesign.of(j.optJSONObject("shapes") ?: return)
            val next = moved.move(shapes, m)
            if (next != shapes) writeAtomic(file, j.put("shapes", next.json()).toString())
        }.onFailure { android.util.Log.w("Orca", "draft's filaments not moved", it) }
    }

    /** Writes an edit still waiting in [saveDraft]'s or [keepDrawing]'s delay: the app may be ended while in the background. */
    fun flushDraft() {
        if (draftJob?.isActive == true) saveDraft(now = true)
        if (drawingJob?.isActive == true) writeDrawing()
    }

    /** Keeps the drawing open in the sketch editor on disk, after a pause; null (Done, Cancel, another design): it goes. */
    fun keepDrawing(d: OpenDrawing?) {
        drawingJob?.cancel()
        drawing = d
        if (d != null) { drawingJob = store.scope.launch { delay(700); writeDrawing() }; return }
        store.container.appScope.launch(Dispatchers.IO) { synchronized(draftLock) { if (drawing == null) drawingFile.delete() } }
    }

    private fun writeDrawing() {
        drawingJob?.cancel()
        val d = drawing ?: return
        val source = st?.source ?: return
        store.container.appScope.launch(Dispatchers.IO) {
            synchronized(draftLock) {
                // Closed or drawn on since: that one is written (or the file deleted) by its own call.
                if (drawing === d) runCatching { writeAtomic(drawingFile, d.encode(source)) }
                    .onFailure { android.util.Log.w("Orca", "open drawing not kept", it) }
            }
        }
    }

    /** The drawing that was open in the design that is open now when the app was ended; null when none was. */
    fun keptDrawing(): OpenDrawing? = st?.let { s ->
        OpenDrawing.decode(drawingFile.takeIf { it.isFile }?.runCatching { readText() }?.getOrNull(), s.source)
    }

    /**
     * Renders the design. The result replaces the object this editor placed before (keeping its
     * position, rotation and scale) unless [asNew].
     */
    /** Waits until no preview or render is running or queued (AI tools). */
    suspend fun awaitIdle() {
        do {
            previewDelay?.join(); previewJob?.join(); renderJob?.join(); againJob?.join()
            kotlinx.coroutines.yield()
        } while (previewDelay?.isActive == true || previewJob?.isActive == true || renderJob?.isActive == true || againJob?.isActive == true)
    }

    fun render(asNew: Boolean = false) {
        if (renderJob?.isActive == true) return
        if (previewJob?.isActive == true) { renderAgain = true; return }
        val s = st ?: return
        // A copy is the newest object of the design's name: later renders go to it, not to the one the editor opened on.
        if (asNew) set { it.copy(onPlateAt = null) }
        val gen = loadGen
        // Writes into the editor only while the rendered design is still the one loaded.
        fun update(transform: (ScadEditorState) -> ScadEditorState) { if (gen == loadGen) set(transform) }
        renderJob = store.scope.launch {
            // The log is replaced only by a fresh render (right before it) or a preview's own; a cached preview keeps its log.
            set { it.copy(rendering = true, paintAsk = false, status = store.str(R.string.scad_rendering), statusError = false) }
            try {
                val shapes = s.shapes
                if (shapes != null) {
                    renderPieces(s, shapes, asNew, gen = gen)
                    return@launch
                }
                // The preview already shows this exact design: place its mesh, no second render.
                val cached = previewStl?.takeIf { previewKey == key(s) && it.isFile }
                if (cached != null) {
                    val files = withContext(Dispatchers.IO) { ScadDeps.collect(s.source, s.file) }
                    // The object is named after its file: a copy named after the design, not the preview's.
                    val stem = s.name.substringBeforeLast('.').ifEmpty { "openscad" }
                    val named = File(store.app.cacheDir, "openscad/${System.nanoTime()}/$stem.stl")
                    withContext(Dispatchers.IO) { cached.copyTo(named, overwrite = true) }
                    val name = try {
                        place(named, if (asNew) null else s.onPlate, ScadDesign(s.name, s.source, s.values, files, s.shapes))
                    } finally {
                        named.parentFile?.deleteRecursively()
                    }
                    if (gen == loadGen) {
                        set { it.copy(onPlate = name, status = store.str(R.string.scad_placed), statusError = false) }
                        saveDraft()
                    }
                    return@launch
                }
                val stem = s.name.substringBeforeLast('.').ifEmpty { "openscad" }
                val out = File(store.app.cacheDir, "openscad/${System.nanoTime()}/$stem.stl")
                // This run's own log: a failed run (an exception below) must not show the previous run's output.
                update { it.copy(log = "") }
                val r = client.render(s.source, s.file, ScadParam.encode(s.values), out)
                update { it.copy(log = r.log) }
                val stl = r.stl
                when {
                    !r.ok -> update { it.copy(status = store.str(R.string.scad_failed), statusError = true) }
                    stl == null && r.dimension == 2 -> update { it.copy(status = store.str(R.string.scad_2d), statusError = true) }
                    stl == null -> update { it.copy(status = store.str(R.string.scad_empty), statusError = true) }
                    else -> {
                        val files = withContext(Dispatchers.IO) { ScadDeps.collect(s.source, s.file) }
                        val name = place(stl, if (asNew) null else s.onPlate, ScadDesign(s.name, s.source, s.values, files, s.shapes))
                        if (gen == loadGen) {
                            set { it.copy(onPlate = name, status = summary(r), statusError = false) }
                            saveDraft()
                        }
                        // The render doubles as the preview.
                        if (gen == loadGen) withContext(Dispatchers.IO) { runCatching { PreviewMesh.readStl(stl) }.getOrNull() }?.let { mesh ->
                            val keep = File(store.app.cacheDir, "openscad/preview/${System.nanoTime()}.stl")
                            keep.parentFile?.mkdirs()
                            if (gen == loadGen && stl.renameTo(keep)) {
                                previewStl?.delete(); previewStl = keep; previewKey = key(s)
                                previewNote = r.log to summary(r)
                                // The code may have been edited while it rendered.
                                set { it.copy(preview = mesh, previewStale = staleFor(it), draftPreview = false) }
                            }
                        }
                    }
                }
                out.parentFile?.deleteRecursively()
            } catch (e: CancellationException) {
                update { it.copy(status = store.str(R.string.scad_stopped), statusError = false) }
                throw e
            } catch (e: PaintAskException) {
                update { it.copy(paintAsk = true, status = store.str(R.string.scad_paint_lost), statusError = true) }
            } catch (e: Exception) {
                update { it.copy(status = message(e), statusError = true) }
                if (s.shapes != null) {
                    failures.value++
                    if (e is ScadUnavailable) { noteUnavailable(e); failedShapes.value = s.shapes.shapes.map { it.id }.toSet() }
                    // Without OpenSCAD no shape can reach the plate: say so plainly, not only in the console line.
                    if (e is ScadUnavailable && e.notInBuild) store.toast(store.str(R.string.scad_not_in_build))
                }
            } finally {
                set { it.copy(rendering = false) }
                afterRequest()
            }
        }
    }

    /** The answer to [ScadEditorState.paintAsk]: the code goes on the plate with the painting that still fits, or not at all. */
    fun answerPaint(place: Boolean) {
        set { it.copy(paintAsk = false) }
        paintMayGo = st?.onPlate.takeIf { place }
        if (place) render()
    }

    /** The object whose painting may go where the code's mesh has no place for it ([answerPaint]), for its next update. */
    private var paintMayGo: String? = null

    private class PaintAskException : Exception()

    fun stop() {
        renderAgain = false
        previewAgain = false
        pushToPlate = false
        previewDelay?.cancel()
        previewJob?.cancel()
        renderJob?.cancel()
    }

    private fun fail(res: Int) = set { it.copy(status = store.str(res), statusError = true) }

    /**
     * A Blend joins piece ([ShapeDesign.BLEND_TAG]) fused by the engine into [out]; its triangles, or null after passing
     * why not to [onError] (default: the status line).
     */
    private suspend fun blend(code: String, out: File,
                              onError: (String) -> Unit = { msg -> set { it.copy(status = msg, statusError = true) } }): Int? {
        val spec = code.removePrefix(ShapeDesign.BLEND_TAG)
        if (spec.startsWith("!")) {
            onError(store.str(R.string.shape_blend_unsupported, spec.drop(1)))
            return null
        }
        set { it.copy(status = store.str(R.string.shape_blending), statusError = false) }
        return try {
            engine.blendSolids(JSONObject(spec), out)
        } catch (e: OrcaException) {
            onError(message(e))
            null
        }
    }

    private fun summary(r: ScadRender) =
        store.str(R.string.scad_rendered, "%,d".format(r.triangles), "%.1f".format(r.millis / 1000.0))

    private fun message(e: Exception) = when (e) {
        is ScadUnavailable -> if (e.notInBuild) store.str(R.string.scad_not_in_build) else e.message.orEmpty()
        else -> e.message ?: e.toString()
    }

    /**
     * Adds the mesh to the plate tagged with its [design], or replaces the mesh of the object named
     * [replace] if it is still there (keeping its settings, modifiers, copies and painting); returns
     * the object's name. Painting that finds no place on the new mesh asks first ([PaintAskException]).
     */
    private suspend fun place(stl: File, replace: String?, design: ScadDesign): String {
        val oldIndex = placed(replace)
        val index: Int
        var s: Scene
        if (oldIndex != null) {
            val old = store.value.workspace.scene.objects[oldIndex]
            // A shape design built from pieces, now code: its one mesh (in the design's frame) replaces the pieces.
            s = if (ScadDesign.of(old)?.pieces == true) {
                engine.setVolumesPainted(oldIndex, listOf(VolumeSpec(VolumeType.PART, IDENTITY, stl = stl.path)) + otherVolumes(old.volumes), paintMayGo == replace)
                    ?: throw PaintAskException()
                engine.setObjectModule(oldIndex, design.encode())
            } else engine.replaceMesh(oldIndex, stl.path, design.encode(), paintMayGo == replace) ?: throw PaintAskException()
            paintMayGo = null
            index = oldIndex
        } else {
            s = engine.loadModels(listOf(stl.path), append = true, plate = store.value.workspace.activePlate)
            index = s.objects.lastIndex
            s = engine.setObjectModule(index, design.encode())
            s = placeFree(s, index)
        }
        store.applyScene(s)
        store.update { it.copy(workspace = it.workspace.copy(selection = Selection(index), multiSelection = emptyList())) }
        return s.objects[index].name
    }

    /** The object named [name] this editor placed ([placedObject]), or null when it is gone. */
    private fun placed(name: String?): Int? =
        placedObject(store.value.workspace.scene.objects, name, st?.takeIf { it.onPlate == name }?.onPlateAt)

    /** Modifiers and support blockers / enforcers of an object, kept where they are by [Engine.setVolumes]. */
    private fun otherVolumes(volumes: List<Volume>) =
        volumes.filter { it.type != VolumeType.PART && it.type != VolumeType.NEGATIVE }.map { VolumeSpec(it.type, null, keep = it.index) }

    // --- Build workspace: a shape design as one volume per piece -----------------------------------

    private val piecesDir get() = File(dir, "pieces").apply { mkdirs() }

    /** Where piece [scad] is cached once rendered (an empty file = an empty piece, e.g. blank text). */
    private fun pieceFile(scad: String, file: String) = File(piecesDir, sha1(file + "\u0000" + scad) + ".stl")

    private fun sha1(text: String) = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /**
     * Shape builder Merge: renders piece code [scad] once into files/openscad/meshes (kept like imported meshes, as a
     * MESH shape's file); null after showing why not (failed, empty).
     */
    suspend fun renderMesh(scad: String): File? {
        val s = st ?: return null
        val out = File(File(dir, "meshes").apply { mkdirs() }, "merged-" + sha1(s.file + "\u0000" + scad).take(16) + ".stl")
        if (out.length() > 0) return out
        val part = File(out.path + ".part")
        set { it.copy(status = store.str(R.string.shape_merging), statusError = false) }
        try {
            if (scad.startsWith(ShapeDesign.BLEND_TAG)) {
                blend(scad, part) ?: return null
                if (!withContext(Dispatchers.IO) { part.renameTo(out) }) { fail(R.string.scad_failed); return null }
                return out
            }
            // The merge's own log replaces the previous one only once it has run (a blend or an exception leaves it alone).
            val r = client.render(scad, s.file, null, part)
            set { it.copy(log = r.log) }
            when {
                !r.ok -> { fail(R.string.scad_failed); return null }
                r.stl == null -> { fail(R.string.scad_empty); return null }
            }
            if (!withContext(Dispatchers.IO) { part.renameTo(out) }) { fail(R.string.scad_failed); return null }
            set { it.copy(status = summary(r), statusError = false) }
            return out
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            set { it.copy(status = message(e), statusError = true) }
            return null
        } finally {
            part.delete()
        }
    }

    /**
     * Renders a shape design piece by piece ([ShapeDesign.pieces]; only pieces not rendered before) and puts it
     * on the plate as one volume per piece; returns the object's name, or null after showing why not. A piece that
     * fails, is flat or comes out empty is left off like blank text (an empty piece file, tried again next time) and
     * named in the status; the other pieces still go on the plate. [quiet]: no editor is shown (a design added from a
     * dialog), so a failure is a toast and the editor state stays untouched. [gen]: the [loadGen] the render was
     * started for; the editor state is only written while that design is still loaded.
     */
    private suspend fun renderPieces(s: ScadEditorState, shapes: ShapeDesign, asNew: Boolean, quiet: Boolean = false,
                                     gen: Int = loadGen): String? {
        fun mine() = !quiet && gen == loadGen
        fun problem(text: String) { if (quiet) store.toast(text) else if (mine()) set { it.copy(status = text, statusError = true) } }
        val pieces = shapes.pieces()
        if (pieces.none { !it.hole }) { problem(store.str(R.string.scad_empty)); return null }
        val stls = pieces.map { pieceFile(it.scad, s.file) }
        var triangles = 0
        var millis = 0L
        var rendered = 0
        // Why pieces were left off, each naming its shape; the first failed render's log goes to the console.
        val failed = mutableListOf<String>()
        val failedIds = mutableSetOf<Int>()
        var failLog: String? = null
        fun shapeName(p: ShapeDesign.Piece) = shapes.shapes.firstOrNull { it.id == p.shapeId }?.name.orEmpty()
        for ((piece, stl) in pieces.zip(stls).distinctBy { it.second.path }) {
            // An empty file stands for good only for a placeholder (blank text, no file yet); any other is rendered again.
            if (stl.isFile && (stl.length() > 0 || placeholderPiece(piece.scad))) { stl.setLastModified(System.currentTimeMillis()); continue }
            val part = File(stl.path + ".part")
            try {
                if (piece.scad.startsWith(ShapeDesign.BLEND_TAG)) {
                    val t0 = System.currentTimeMillis()
                    val t = blend(piece.scad, part) { failed += it }
                    if (t == null) failedIds += piece.shapeId
                    millis += System.currentTimeMillis() - t0; rendered++
                    if (t != null) triangles += t
                    withContext(Dispatchers.IO) {
                        if (t == null) part.writeBytes(ByteArray(0))
                        if (!part.renameTo(stl)) throw java.io.IOException("Unable to keep the rendered piece")
                    }
                    continue
                }
                val r = client.render(piece.scad, s.file, null, part)
                triangles += r.triangles; millis += r.millis; rendered++
                val why = when {
                    !r.ok -> R.string.shape_piece_failed
                    r.stl == null && r.dimension == 2 -> R.string.shape_piece_2d
                    r.stl == null && !placeholderPiece(piece.scad) -> R.string.shape_piece_empty
                    else -> null
                }
                if (why != null) {
                    failedIds += piece.shapeId
                    failed += store.str(why, shapeName(piece))
                    if (failLog == null && why != R.string.shape_piece_empty) failLog = r.log
                }
                withContext(Dispatchers.IO) {
                    if (r.stl == null || why != null) part.writeBytes(ByteArray(0))
                    if (!part.renameTo(stl)) throw java.io.IOException("Unable to keep the rendered piece")
                }
            } finally {
                part.delete()
            }
        }
        val why = failed.firstOrNull()?.let { if (failed.size > 1) store.str(R.string.shape_failed_more, it, failed.size - 1) else it }
        if (mine()) {
            failLog?.let { log -> set { it.copy(log = log) } }
            if (why != null) failures.value++
            failedShapes.value = failedIds
        }
        if (pieces.indices.none { !pieces[it].hole && stls[it].length() > 0 }) { problem(why ?: store.str(R.string.scad_empty)); return null }
        val files = withContext(Dispatchers.IO) { ScadDeps.collect(s.source, s.file) }
        val name = placePieces(shapes, pieces, stls, if (asNew) null else s.onPlate,
            ScadDesign(s.name, s.source, s.values, files, shapes, pieces = true))
        if (mine()) {
            // Cached pieces weren't rendered this time, so count the whole design from the piece files.
            val total = withContext(Dispatchers.IO) { stls.distinctBy { it.path }.sumOf { app.orcaandroid.scad.Stl.count(it) ?: 0 } }
            val status = why ?: if (rendered == 0) store.str(R.string.scad_placed)
                else store.str(R.string.scad_rendered, "%,d".format(maxOf(triangles, total)), "%.1f".format(millis / 1000.0))
            set { it.copy(onPlate = name, status = status, statusError = why != null) }
            saveDraft()
        } else if (quiet && why != null) store.toast(why)
        prunePieces()
        return name
    }

    /**
     * + Shape and + Text: puts a one-shape design on the active plate through the same piece path the builder uses
     * (so "Edit in builder" reopens it with its parameters), without opening the builder. The object is named after
     * [name] (the design's file name). The builder state, if one is open, is not touched.
     */
    private suspend fun placeDesign(design: ShapeDesign, name: String) {
        try {
            renderPieces(ScadEditorState(name = name, file = draftFile.path, source = design.toScad(), shapes = design), design, asNew = true, quiet = true)
        } catch (e: ScadUnavailable) {
            noteUnavailable(e)
            // The error dialog shows the app's own (translated) sentence, not OpenSCAD's English one.
            throw Exception(message(e), e)
        }
    }

    /**
     * Runs [block] behind the [busy] dialog with a Cancel button: a render that runs very long (odd text, a huge size)
     * can then be stopped, which ends the OpenSCAD process.
     */
    private fun launchCancellable(busy: String, block: suspend () -> Unit): Job {
        lateinit var job: Job
        job = store.launch(busy, cancel = { job.cancel() }, block = block)
        return job
    }

    /** + Shape: one [shape] ("cube", "cylinder", "sphere", "cone") of [size] with edges rounded by [round] mm. */
    fun addShapeDesign(shape: String, size: Vec3, round: Float) = launchCancellable(store.str(R.string.scad_rendering)) {
        try {
            val label = store.str(when (shape) {
                "cylinder" -> R.string.shape_cylinder
                "sphere" -> R.string.shape_sphere
                "cone" -> R.string.shape_cone
                else -> R.string.shape_cube
            })
            placeDesign(PlateShapes.primitive(shape, size.x.toDouble(), size.y.toDouble(), size.z.toDouble(), round.toDouble(), "$label 1"), "$label.scad")
        } finally {
            if (st == null) client.release()
        }
    }

    /** + Text: [text] as a text shape [height] mm tall and [depth] mm thick, as wide as its letters make it. */
    fun addTextDesign(text: String, height: Float, depth: Float) = launchCancellable(store.str(R.string.creating_text)) {
        try {
            val natural = measureText(text)
            placeDesign(PlateShapes.text(text, height.toDouble(), depth.toDouble(), natural, store.str(R.string.shape_text) + " 1"), PlateShapes.textName(text) + ".scad")
        } finally {
            if (st == null) client.release()
        }
    }

    /**
     * A text's size at OpenSCAD's size 10 (x = width, y = height of its box, mm), as the builder's text shape sets it
     * ([PlateShapes.textProbe]); null when it can't be measured (the design then guesses its width).
     */
    private suspend fun measureText(text: String): D3? {
        val out = File(store.app.cacheDir, "openscad/probe/${System.nanoTime()}.stl")
        return try {
            val r = client.render(PlateShapes.textProbe(text), draftFile.path, null, out)
            val b = r.stl?.let { f -> withContext(Dispatchers.IO) { app.orcaandroid.scad.Stl.bounds(f) } } ?: return null
            D3(b[3] - b[0], b[4] - b[1], b[5] - b[2])
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            out.delete()
        }
    }

    /**
     * Replaces the volumes of the object named [replace] with [pieces] (rendered to [stls]), or adds a new object;
     * returns its name. A piece whose code didn't change keeps its volume (mesh and paint) and only gets its new
     * place; modifiers stay. The first time (a new object or one whole-design mesh), the object stays centred where
     * it was; after that the object's frame is the design's, so moving one shape moves only that volume.
     */
    private suspend fun placePieces(shapes: ShapeDesign, pieces: List<ShapeDesign.Piece>, stls: List<File>, replace: String?,
                                    design: ScadDesign): String {
        val oldIndex = placed(replace)
        val old = oldIndex?.let { store.value.workspace.scene.objects[it] }
        val keepCenter = old != null && !placedNow(old)
        val keep = old?.takeIf { !keepCenter }?.let { kept(it, pieces, stls) }.orEmpty()
        val anchor = old?.takeIf { keepCenter }?.let { anchors(it, pieces, stls) }.orEmpty()
        val filaments = store.value.device.filaments.size
        val specs = pieces.mapIndexed { i, p ->
            val shape = shapes.shapes.firstOrNull { it.id == p.shapeId }
            val name = shape?.name.orEmpty() + if (shape?.repeat?.takeIf { it.count > 1 } != null) " ${p.copy + 1}" else ""
            val k = keep[i]
            // A part prints with its shape's filament, or the object's (also when that filament was removed).
            VolumeSpec(if (p.hole) VolumeType.NEGATIVE else VolumeType.PART, p.matrix, stl = stls[i].path.takeIf { k == null },
                keep = k ?: -1, name = name, anchor = anchor[i] ?: -1,
                extruder = if (p.hole) -1 else p.filament.takeIf { it <= filaments } ?: 0)
        }
        val index: Int
        var s: Scene
        if (old != null) {
            index = oldIndex
            s = engine.setVolumes(index, specs + otherVolumes(old.volumes), keepCenter = keepCenter)
            s = engine.setObjectModule(index, design.encode())
        } else {
            // A new object starts from its first solid piece (named after the design), then gets all of them.
            val first = stls.indices.first { !pieces[it].hole && stls[it].length() > 0 }
            val stem = PlateSpot.objectStem(design.name, store.str(R.string.shape_new_name), shapes.shapes.filter { !it.hole }.singleOrNull()?.name)
            val named = File(store.app.cacheDir, "openscad/${System.nanoTime()}/$stem.stl")
            try {
                withContext(Dispatchers.IO) { stls[first].copyTo(named, overwrite = true) }
                s = engine.loadModels(listOf(named.path), append = true, plate = store.value.workspace.activePlate)
            } finally {
                named.parentFile?.deleteRecursively()
            }
            index = s.objects.lastIndex
            s = engine.setVolumes(index, specs, keepCenter = true)
            s = engine.setObjectModule(index, design.encode())
            s = placeFree(s, index)
        }
        store.applyScene(s)
        store.update { it.copy(workspace = it.workspace.copy(selection = Selection(index), multiSelection = emptyList())) }
        return s.objects[index].name.also { placedThisSession += it }
    }

    /**
     * Objects [placePieces] set up since the app started: their frame is the design's and their volume meshes are the
     * pieces as rendered. A project loaded from 3MF may have re-centred both, so such an object first gets fresh
     * meshes, its unchanged pieces staying where they are ([anchors]; none: the object stays centred).
     */
    private val placedThisSession = mutableSetOf<String>()

    /** [obj] was placed since the app started, and is not one of that name read from a project since ([asPlaced]). */
    private fun placedNow(obj: SceneObject): Boolean {
        if (obj.name !in placedThisSession) return false
        val file = st?.file ?: return true
        val pieces = ScadDesign.of(obj)?.takeIf { it.pieces }?.shapes?.pieces() ?: return true
        return asPlaced(obj.volumes, matched(obj, pieces, pieces.map { pieceFile(it.scad, file) }).values)
    }

    /**
     * Piece index -> volume of [obj] to keep for it: pieces whose code is unchanged since the object's design was
     * placed. Only for one [placedNow] (see [matched]).
     */
    private fun kept(obj: SceneObject, pieces: List<ShapeDesign.Piece>, stls: List<File>): Map<Int, Int> =
        matched(obj, pieces, stls).mapValues { it.value.second }

    /**
     * Piece index -> volume of [obj] for pieces neither edited nor moved since the design was last placed: they pin
     * the design in place when the object's frame may have changed (after a restart), so only the moved shapes move.
     */
    private fun anchors(obj: SceneObject, pieces: List<ShapeDesign.Piece>, stls: List<File>): Map<Int, Int> =
        matched(obj, pieces, stls).filter { (i, m) -> m.first.matrix == pieces[i].matrix }.mapValues { it.value.second }

    /**
     * Piece index -> (piece as last placed, volume of [obj]) for pieces whose code is unchanged since the object's
     * design was placed. Empty when the object's parts don't line up with its design's pieces (edited in Prepare, a
     * piece's cached render gone).
     */
    private fun matched(obj: SceneObject, pieces: List<ShapeDesign.Piece>, stls: List<File>): Map<Int, Pair<ShapeDesign.Piece, Int>> {
        val old = ScadDesign.of(obj)?.takeIf { it.pieces } ?: return emptyMap()
        val file = st?.file ?: return emptyMap()
        val oldPieces = old.shapes?.pieces() ?: return emptyMap()
        val oldFiles = oldPieces.map { pieceFile(it.scad, file) }
        if (oldFiles.any { !it.isFile }) return emptyMap()
        val parts = obj.volumes.filter { it.type == VolumeType.PART || it.type == VolumeType.NEGATIVE }
            .map { it.index to (it.type == VolumeType.NEGATIVE) }
        return PieceMatch.match(oldPieces, oldFiles.map { it.length() == 0L }, pieces, stls.map { it.length() == 0L }, parts)
    }

    /** Keeps the piece cache at its [PIECE_CACHE] most recently used renders. */
    private suspend fun prunePieces() = withContext(Dispatchers.IO) {
        val files = piecesDir.listFiles { f -> f.name.endsWith(".stl") }.orEmpty()
        if (files.size > PIECE_CACHE) files.sortedByDescending { it.lastModified() }.drop(PIECE_CACHE).forEach { it.delete() }
    }

    // --- Build workspace view: the design object alone in the main view ([buildObject]) ----------

    private var buildShown = -1

    /**
     * The Build workspace opened, closed or its object moved in the list: the engine gives that object's volumes their
     * own selection ids. Opening sends edits made in the preview pane to the object; closing brings the preview up to date.
     */
    fun showBuild(obj: Int?) {
        val o = obj ?: -1
        if (o == buildShown) return
        val opened = buildShown < 0
        val left = buildShown
        buildShown = o
        // Leaving the builder: does the design fit the printer in its print pose? (Notices offers a fix.)
        if (o < 0) store.checkFit(left)
        store.launch { store.applyScene(engine.setBuildObject(o), dirty = false, commits = 1, view = true) }
        if (o >= 0 && opened && ScadDesign.of(store.value.workspace.scene.objects.getOrNull(o))?.shapes != st?.shapes) pushBuild()
        if (o < 0 && st?.shapes != null && !store.value.design.scadOnPlate) preview()
    }

    /**
     * A sketch shape was just added and its drawing is still open ([ShapeController.addSketch]): edits stay off the plate,
     * so its placeholder outline never shows as a stray piece. Released when the drawing is done or dropped.
     */
    private var buildHeld = false

    /** Counts the times the hold was taken: a release by its taker ([editMesh]) is void once a later holder took it. */
    private var holdTaken = 0

    /** [on]: edits stop going to the plate (a queued one is dropped). Off: the plate catches up once, if the design differs from it. */
    fun holdBuild(on: Boolean) {
        if (on) holdTaken++
        if (buildHeld == on) return
        buildHeld = on
        if (on) { previewDelay?.cancel(); renderAgain = false; return }
        val o = store.value.buildObject
        if (o != null) { if (ScadDesign.of(store.value.workspace.scene.objects.getOrNull(o))?.shapes != st?.shapes) pushBuild() }
        else if (store.value.design.scadOnPlate) placeShapes()
    }

    /** Build workspace: an edit goes straight to the object's pieces (no whole-design preview); one during a render queues the next. */
    private fun pushBuild() {
        if (buildHeld) return
        previewDelay?.cancel()
        previewDelay = store.scope.launch {
            delay(if (dragging) DRAG_DEBOUNCE else 150)
            if (renderJob?.isActive == true || previewJob?.isActive == true) { renderAgain = true; return@launch }
            render()
        }
    }

    private var volumeShapesOf: Pair<SceneObject, Map<Int, ShapeDesign.Piece>>? = null

    /** Build workspace: volume index -> piece (top-level shape id, copy) of [obj]'s parts and holes ([placePieces]' order, empty pieces left out). */
    fun volumeShapes(obj: SceneObject): Map<Int, ShapeDesign.Piece> {
        volumeShapesOf?.takeIf { it.first === obj }?.let { return it.second }
        val pieces = ScadDesign.of(obj)?.takeIf { it.pieces }?.shapes?.pieces() ?: return emptyMap()
        val file = st?.file ?: return emptyMap()
        // A piece whose render left the cache counts as placed (only blank text renders empty).
        val placed = pieces.filter { p -> pieceFile(p.scad, file).let { !it.isFile || it.length() > 0 } }
        val parts = obj.volumes.filter { it.type == VolumeType.PART || it.type == VolumeType.NEGATIVE }
        val map = if (parts.size != placed.size) emptyMap() else parts.zip(placed).associate { (v, p) -> v.index to p }
        volumeShapesOf = obj to map
        return map
    }

    /** Build workspace: the selection ids (-1000 - volume) of the volumes of the selected shapes (a shape inside a group: the group's). */
    fun buildSelectedIds(obj: SceneObject): FloatArray {
        val d = st?.shapes ?: return FloatArray(0)
        val tops = st?.selected.orEmpty().mapNotNull { d.topOf(it)?.id }.toSet()
        return volumeShapes(obj).filterValues { it.shapeId in tops }.keys.map { -1000f - it }.toFloatArray()
    }

    /**
     * Build workspace: the copy of build object [obj] under the ray and the shapes there, outermost first, each with its
     * repeat copy under the hit (its top-level shape, then inside groups the child under the hit: [ShapeDesign.hitAt]), or null.
     */
    suspend fun shapeAt(obj: Int, origin: Vec3, dir: Vec3): Pair<Int, List<Pair<Int, Int>>>? {
        val hit = engine.pick(origin, dir, only = obj) ?: return null
        val o = store.value.workspace.scene.objects.getOrNull(obj) ?: return null
        val piece = volumeShapes(o)[hit.volume] ?: return null
        val inst = o.instances.getOrNull(hit.instance)?.shown ?: return null
        // The object's own design: the pieces' matrices are its (an edit may still be rendering).
        val path = ScadDesign.of(o)?.shapes?.hitAt(piece, app.orcaandroid.scad.BuildTransform.toDesign(inst, hit.point))
        return hit.instance to path.orEmpty().ifEmpty { listOf(piece.shapeId to piece.copy) }
    }

    /**
     * Push / pull: the flat face of a MESH shape under a tap. [index] = the op whose cap was hit (its drag edits it) or -1
     * for a new [op] (d = 0). [outline] (outer loop, then holes) and [normal] (one file mm along the face's normal) are on
     * the plate, at the op's current cap, for the overlay; [copy] / [copies] say which copies the tap was on.
     * [side]: the face is on a side of a top-level shape that is not a MESH (a box, a sketch's extrusion): the drag
     * resizes that shape's box out of this side ([ShapeDesign.boxSide]); [op] then only carries the face and the distance dragged.
     */
    data class FacePick(val shapeId: Int, val index: Int, val op: app.orcaandroid.scad.FaceOp, val copy: Int, val copies: Map<Int, Int>,
        val outline: List<List<Vec3>>, val normal: Vec3, val side: Int? = null)

    /**
     * Build workspace: the flat face under the ray on build object [obj]'s MESH shapes (the innermost on the hit path), or on
     * a side of a top-level shape's box (any other kind, from its rendered piece), or null (no hit, a group's child, or a
     * curved spot / a cut wall that isn't in the model file). Reads the file off the main thread.
     */
    suspend fun faceAt(obj: Int, origin: Vec3, dir: Vec3): FacePick? {
        val hit = engine.pick(origin, dir, only = obj) ?: return null
        val o = store.value.workspace.scene.objects.getOrNull(obj) ?: return null
        val piece = volumeShapes(o)[hit.volume] ?: return null
        val inst = o.instances.getOrNull(hit.instance)?.shown ?: return null
        val d = ScadDesign.of(o)?.shapes ?: return null
        val p = app.orcaandroid.scad.BuildTransform.toDesign(inst, hit.point)
        val path = d.hitAt(piece, p)
        val copies = path.toMap()
        val s = path.asReversed().firstNotNullOfOrNull { (id, _) -> d.find(id)?.takeIf { it.kind == Shape.Kind.MESH } }
        if (s == null) {
            // Not a MESH (a box, a sketch's extrusion, ...; r563: Push / pull did nothing on a new sketch): a flat face on a
            // side of a top-level shape's box resizes that box. Its rendered piece is in the shape's own frame.
            if (path.size != 1) return null
            val file = st?.file ?: return null
            val op = withContext(Dispatchers.IO) {
                app.orcaandroid.scad.Stl.triangles(pieceFile(piece.scad, file))?.let { app.orcaandroid.scad.FaceOps.region(it, d.toPiece(piece, p)) }
            } ?: return null
            val side = d.boxSide(piece.shapeId, op) ?: return null
            fun onPlate(f: D3) = app.orcaandroid.scad.BuildTransform.toPlate(inst, d.fromPiece(piece, f))
            return FacePick(piece.shapeId, -1, op, hit.instance, copies, op.outline.map { l -> l.map { onPlate(op.at(it)) } },
                onPlate(op.at(app.orcaandroid.scad.P2(0.0, 0.0), 1.0)) - onPlate(op.origin), side)
        }
        val q = d.designToMesh(s.id, p, copies) ?: return null
        val index = app.orcaandroid.scad.FaceOps.capAt(s.faces, q)
        val op = s.faces.getOrNull(index) ?: withContext(Dispatchers.IO) {
            app.orcaandroid.scad.Stl.triangles(File(s.file))?.let { app.orcaandroid.scad.FaceOps.region(it, q) }
        } ?: return null
        fun plate(f: D3) = d.meshToDesign(s.id, f, copies)?.let { app.orcaandroid.scad.BuildTransform.toPlate(inst, it) }
        val outline = op.outline.map { l -> l.map { plate(op.at(it, op.d)) ?: return null } }
        val a = plate(op.origin) ?: return null
        val b = plate(op.at(app.orcaandroid.scad.P2(0.0, 0.0), 1.0)) ?: return null
        return FacePick(s.id, index, op, hit.instance, copies, outline, b - a)
    }

    /**
     * Moves the new object [idx] to the plate centre, or the free spot of its plate nearest it (5 mm grid, 5 mm gap,
     * see [PlateSpot]), wherever the loader dropped it: it doesn't land inside another, and a later resize about its
     * centre stays on the plate. The other objects stay where they are.
     */
    private suspend fun placeFree(s: Scene, idx: Int): Scene {
        val inst = s.objects[idx].instances.firstOrNull() ?: return s
        val plate = s.plates.getOrNull(inst.plate) ?: return s
        val others = s.objects.filterIndexed { i, _ -> i != idx }.flatMap { o -> o.instances.filter { it.plate == inst.plate } }
            .map { PlateSpot.Box(it.min.x, it.min.y, it.size.x, it.size.y) }
        val (lo, hi) = s.plateBox(plate, store.value.device.setup?.bed)
        val (bx, by) = PlateSpot.nearestCentre(inst.size.x, inst.size.y, lo.x, lo.y, hi.x - lo.x, hi.y - lo.y, others) ?: return s
        if (bx == inst.min.x && by == inst.min.y) return s
        return engine.setTransform(idx, 0, offset = Vec3(inst.offset.x + bx - inst.min.x, inst.offset.y + by - inst.min.y, inst.offset.z))
    }

    /** Writes the source to a file the user picked; a shape design adds its shapes as a last comment line. */
    fun save(target: Uri) = store.launch {
        val s = st
        saveInto(store.app.contentResolver, target) {
            if (s == null) return@launch
            val text = s.shapes?.let { shapesFile(it, s.source) } ?: s.source
            withContext(Dispatchers.IO) {
                store.app.contentResolver.openOutputStream(target, "wt")!!.use { it.write(text.toByteArray()) }
            }
        }
        if (s == null) return@launch
        val name = store.resources.displayName(target)
        // The file holds the code without the Customizer values.
        set { it.copy(name = name, saved = draftKey(s.source, ScadParam.encode(emptyMap()))) }
        saveDraft()
        store.toast(store.str(R.string.saved))
    }

    /** Names the open design (MCP design_set). */
    fun rename(name: String) {
        set { it.copy(name = name) }
        saveDraft()
    }
}
