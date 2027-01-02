package app.orcaandroid.ui

import android.app.Application
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.orcaandroid.R
import app.orcaandroid.container
import app.orcaandroid.core.PrintHistory
import app.orcaandroid.core.FitIssue
import app.orcaandroid.core.PickedIn
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SliceResult
import app.orcaandroid.core.Vec3
import app.orcaandroid.ui.prepare.Shortcuts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The selection as far as [scene] still has it: a copy that is gone gives the object's last one, a part that is gone the object. */
internal fun Selection.within(scene: Scene): Selection? {
    val o = scene.objects.getOrNull(obj) ?: return null
    return copy(instance = instance.coerceIn(0, (o.instances.size - 1).coerceAtLeast(0)), volume = if (o.volumes.any { it.index == volume }) volume else -1)
}

/**
 * What was selected in [before], in [now]: a delete, an undo or a redo shifts the numbers of objects, copies and parts. Null when the
 * object is gone; of a copy or part that is gone the number stays ([within] then picks one that exists).
 */
internal fun Selection.after(before: Scene, now: Scene): Selection? {
    val o = objectNow(obj, before, now) ?: return null
    val was = before.ids.getOrNull(obj)
    val ids = now.ids.getOrNull(o)?.takeIf { it.obj == was?.obj } ?: return copy(obj = o)
    // The same place first: parts copied inside an object can share an id.
    fun number(n: Int, was: List<Long>, now: List<Long>) = if (n !in was.indices || now.getOrNull(n) == was[n]) n else now.indexOf(was[n]).takeIf { it >= 0 } ?: n
    return copy(obj = o, instance = number(instance, was!!.copies, ids.copies), volume = number(volume, was.parts, ids.parts))
}

/** The numbers that object [obj] and its copy [copy] of [before] have in [now]; null when either is gone. */
internal fun copyNow(obj: Int, copy: Int, before: Scene, now: Scene): Pair<Int, Int>? {
    if (now === before) return obj to copy
    val sel = Selection(obj, copy).after(before, now) ?: return null
    val was = before.ids.getOrNull(obj)
    val ids = now.ids.getOrNull(sel.obj)
    // An object made anew in its place has new copies: the number stays.
    if (was != null && ids != null && ids.obj == was.obj && ids.copies.getOrNull(sel.instance) != was.copies.getOrNull(copy)) return null
    return sel.obj to sel.instance
}

/**
 * The number in [now] of object [index] of [before]: a delete, an undo or a redo shifts the numbers. Null when the object is gone or
 * can't be told from another.
 */
internal fun objectNow(index: Int, before: Scene, now: Scene): Int? {
    val id = before.ids.getOrNull(index)?.obj
    if (id != null && now.ids.isNotEmpty()) {
        now.ids.indexOfFirst { it.obj == id }.takeIf { it >= 0 }?.let { return it }
        // The edit made a new object of it, in its place.
        return index.takeIf { now.ids.size == before.ids.size && it in now.ids.indices && before.ids.none { o -> o.obj == now.ids[it].obj } }
    }
    if (now.objects.size == before.objects.size) return index.takeIf { it in now.objects.indices }
    val was = before.objects.getOrNull(index) ?: return null
    now.objects.firstOrNull { it.copy(index = was.index) == was }?.let { return it.index }
    // Edited or moved in the same step, for example by a new plate grid.
    val alike = now.objects.filter { it.name == was.name && it.triangles == was.triangles }
    return (alike.singleOrNull() ?: alike.firstOrNull { it.index == index })?.index
}

/** The height without its rounding residue: an edit of one copy puts them all on the bed again, which leaves about 1e-15 mm. */
private fun Vec3.flat() = copy(z = (z * 1e4f).roundToInt() / 1e4f)

/** What the scene shows of plate [index]'s print: the plate and the objects with copies on it, in order; numbers that only count the rest of the scene are left out, and the design tag, which is only kept in the project. The [tower]'s box and place can change with no edit of the plate ([plateEdited]). With [onPlate] the places are those on the plate, wherever the grid puts it. */
private fun Scene.printOn(index: Int, tower: Boolean = true, onPlate: Boolean = false): List<Any?>? {
    val plate = plates.getOrNull(index) ?: return null
    fun Vec3.placed() = if (onPlate) Vec3(fromOrigin(x, plate.originX), fromOrigin(y, plate.originY), z) else this
    val print = if (onPlate) plate.copy(originX = 0f, originY = 0f) else plate
    // The tower is an array, which equals only itself.
    return listOf(print.copy(tower = null, wipeTower = plate.wipeTower.takeIf { tower }, wipeTowerSet = null), plate.tower?.toList().takeIf { tower }) + objectsOn(index).map { o ->
        o.copy(index = 0, module = "", instances = o.instances.filter { it.plate == index }.map { it.copy(index = 0, design = null, offset = it.offset.flat().placed(), min = it.min.flat().placed()) })
    }
}

/** [world] from a plate's [origin], without the rounding of the move there and back. */
private fun fromOrigin(world: Float, origin: Float) = ((world - origin) * 1e3f).roundToInt() / 1e3f

/** The result of plate [index] for the scene [after], null when its print is another one. A plate that the grid only put elsewhere takes its result along. */
private fun SliceResult.keptFor(index: Int, before: Scene, after: Scene): SliceResult? {
    val was = before.plates.getOrNull(index) ?: return null
    val now = after.plates.getOrNull(index) ?: return null
    val moved = was.originX != now.originX || was.originY != now.originY
    if (before.printOn(index, onPlate = moved) != after.printOn(index, onPlate = moved)) return null
    return if (moved) copy(originX = now.originX, originY = now.originY) else this
}

/** The plates no copy of object [obj] is on. */
internal fun Scene.platesWithout(obj: Int): Set<Int> = plates.indices.toSet() - objects.getOrNull(obj)?.instances.orEmpty().map { it.plate }.toSet()

/**
 * Whether plate [index] was edited between two scenes with as many plates. The place where a hand-placed tower stands also
 * changes with its size and brim, which come from the rest: only another place to put it is an edit.
 */
private fun plateEdited(before: Scene, after: Scene, index: Int): Boolean =
    before.printOn(index, tower = false) != after.printOn(index, tower = false) ||
        before.plates.getOrNull(index)?.wipeTowerSet != after.plates.getOrNull(index)?.wipeTowerSet

/** Whether the engine made this scene before [other]: it counts the scenes it draws, and the changes of their paint. */
internal fun Scene.olderThan(other: Scene): Boolean =
    meshVersion < other.meshVersion || meshVersion == other.meshVersion && paintVersion < other.paintVersion

/** What stands on plate [index], without places: those move along when another number of plates is laid out anew. */
private fun Scene.workOn(index: Int) = objectsOn(index).map { o -> Triple(o.name, o.triangles, o.instances.count { it.plate == index }) }

/** What decides whether the copy of [issue] fits the printer; null when it is gone. */
private fun Scene.poseOf(issue: FitIssue): List<Any>? = objects.getOrNull(issue.obj)?.let { o ->
    o.instances.getOrNull(issue.instance)?.let { listOf(o.name, it.rotation, it.scale, it.mirror, it.size) }
}

/** `commits` of a call that only moves marks in the undo history (the focus room's): the model is as it was. */
internal const val NO_COMMIT = -1

/**
 * Whether the results of plates that look the same in [before] and [after] still fit: only for an edit of [commits] engine
 * commits whose whole effect the scene shows. Mesh edits, sculpting and paint don't show in it, so nothing else may have
 * happened between the two scenes: every commit counts the mesh version up by one, and changed paint the paint version.
 * New plates come last, so they leave the others alone; with a plate gone, a number may mean another plate.
 * An undo or redo may take back anything: its scene names the plates it did not touch otherwise ([Scene.samePlates]).
 */
private fun onlyVisibleChanges(before: Scene, after: Scene, commits: Int): Boolean = (commits > 0 || commits == NO_COMMIT) && (after === before ||
    after.meshVersion == before.meshVersion + maxOf(commits, 0) && after.paintVersion == before.paintVersion &&
    after.plates.size >= before.plates.size && after.plateWidth == before.plateWidth && after.plateDepth == before.plateDepth &&
    !after.calibrationActive && !before.calibrationActive)

/**
 * The slicing state for the scene [after] an edit of [before]. A result stays only when [commits] says that the scene shows
 * all the edit did ([onlyVisibleChanges]) and its plate is the same in both, for an undo or redo also in what the scene
 * does not show ([Scene.samePlates]). The preview shows a plate that exists. The last
 * error goes when its plate number may mean another plate: with a plate gone, or one more (an undone delete puts it back in
 * its old place) and other work on that number; also when its plate was edited, as the edit may be the cure. With [shaping]
 * (paint, sculpt or mesh edit in hand) a new mesh or paint version is such an edit too: the scene doesn't tell which plate
 * it was on. The "doesn't fit" notice goes when its copy is another one or has another size or pose, or the bed another
 * size; a move doesn't make it fit.
 */
internal fun SliceState.forScene(before: Scene, after: Scene, commits: Int = 0, shaping: Boolean = false): SliceState = copy(
    results = if (results.isNotEmpty() && onlyVisibleChanges(before, after, commits)) results.mapNotNull { (p, r) -> if (after.samePlates?.contains(p) == false) null else r.keptFor(p, before, after)?.let { p to it } }.toMap()
        else emptyMap(),
    previewPlate = previewPlate.coerceIn(0, (after.plates.size - 1).coerceAtLeast(0)),
    sliceError = sliceError?.takeIf { (p) ->
        if (shaping && (after.meshVersion != before.meshVersion || after.paintVersion != before.paintVersion)) false
        else if (after.plates.size == before.plates.size) !plateEdited(before, after, p)
        else after.plates.size > before.plates.size && after.workOn(p) == before.workOn(p)
    },
    fitIssue = fitIssue?.takeIf { after.poseOf(it) == before.poseOf(it) && after.plateWidth == before.plateWidth && after.plateDepth == before.plateDepth },
)

/**
 * This state after a change of [old], without the results made with another default plate type (of plates that follow the
 * default) or another answer to mixed nozzle temperatures: both go into the G-code, and neither is part of the scene.
 */
internal fun UiState.withoutOutdatedResults(old: UiState): UiState {
    if (slicing.results.isEmpty() || device === old.device) return this
    if (device.allowMixedTemps != old.device.allowMixedTemps) return copy(slicing = slicing.copy(results = emptyMap()))
    if (device.setup?.defaultBedType == old.device.setup?.defaultBedType) return this
    return copy(slicing = slicing.copy(results = slicing.results.filterKeys { !workspace.scene.plates.getOrNull(it)?.bedType.isNullOrEmpty() }))
}

/** The printer's height limit is not part of the scene: another one makes the "doesn't fit" notice and the slice error of [old] outdated (it may be the cure). */
internal fun UiState.withoutOutdatedFit(old: UiState): UiState {
    if (slicing.fitIssue == null && slicing.sliceError == null || device === old.device) return this
    fun DeviceState.height() = setup?.maxHeight to overrides[PresetType.PRINTER]?.get("printable_height")
    return if (device.height() == old.device.height()) this else copy(slicing = slicing.copy(
        fitIssue = slicing.fitIssue.takeIf { it !== old.slicing.fitIssue }, sliceError = slicing.sliceError.takeIf { it !== old.slicing.sliceError }))
}

/** A running slice would not stop in time for an edit (the toast was shown): a cancellation, so [Store.launch] ends quietly. */
class SliceStillStopping : CancellationException("Slicing is still stopping")

/**
 * The UI state and the helpers every controller needs: the app services, a coroutine launcher
 * that turns failures into the error dialog, and adopting a new scene from the engine.
 */
class Store(val app: Application, val scope: CoroutineScope) {
    val container = app.container
    val engine = container.engine
    val settings = container.settings
    val resources = container.resources
    val printHistory = PrintHistory(app)
    val sliceMarker = SliceMarker(java.io.File(app.filesDir, "slicing"))

    // The retired Layout lab's JSON moves into its own keys before anything reads the settings (a restored backup restarts the app, so it runs again).
    init { settings.migrateOldLayout() }

    val state = MutableStateFlow(
        UiState(
            workspace = SceneState(
                snapPrepare = settings.snapPrepare,
                pen = settings.pen,
                contactShadows = settings.contactShadows,
                realistic = settings.realistic,
                layerLines = settings.layerLines,
                edgeOutline = settings.edgeOutline,
                selectionStyle = settings.selectionStyle,
                perspective = settings.perspective,
                supersample = settings.supersample,
                pinchSpeed = settings.pinchSpeed,
                wheelSpeed = settings.wheelSpeed,
                plateHd = settings.plateHd,
                plateRealistic = settings.plateRealistic,
                plateUnderAlpha = settings.plateUnderAlpha,
                lightAzimuth = settings.lightAzimuth,
                lightElevation = settings.lightElevation,
            ),
            design = DesignState(
                snapBuild = settings.snapBuild,
                buildOthers = settings.buildOthers,
                buildPrinter = settings.buildPrinter,
            ),
            slicing = SliceState(autoSlice = settings.autoSlice),
            device = DeviceState(
                hiddenFilamentVendors = settings.hiddenFilamentVendors,
                pinnedSettings = settings.pinnedSettings,
                hiddenBedTypes = settings.hiddenBedTypes,
                preferredBedType = settings.preferredBedType,
                matchNozzle = settings.matchNozzle,
                filamentTiles = settings.filamentTiles,
                preferMyFilaments = settings.preferMyFilaments,
                allowMixedTemps = settings.allowMixedTemps,
                dangerAllowed = settings.dangerAllowed,
                expertSettings = settings.expertSettings,
                installedNozzles = settings.installedNozzles,
                printHistory = printHistory.load(),
                projectFilaments = settings.projectFilaments,
            ),
            chrome = ChromeState(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                themeSpec = settings.themeSpec,
                doubleBackToQuit = settings.doubleBackToQuit,
                focusRoom = settings.focusRoom,
                featureLevel = settings.featureLevel,
                featureLevelAsked = settings.featureLevelAsked,
                edgeMenu = settings.edgeMenu,
                edgeMenuLeft = settings.edgeMenuLeft,
                edgeHandleWidth = settings.edgeHandleWidth,
                edgeHandleHeight = settings.edgeHandleHeight,
                edgeHandleAlpha = settings.edgeHandleAlpha,
                edgeHintSeen = settings.edgeHintSeen,
                shortcuts = Shortcuts.parse(settings.shortcuts),
                guideDone = settings.guideDone,
                interfaceSize = settings.interfaceSize,
                showPlates = settings.showPlates,
                panelTucked = settings.panelTucked,
                panelWidth = settings.panelWidth,
                sliceSpot = settings.sliceX to settings.sliceY,
                overlayAlpha = settings.overlayAlpha,
                plateScale = settings.plateScale,
                overlayScale = settings.overlayScale,
                sliceScale = settings.sliceScale,
                textScale = settings.textScale,
                fullscreenPortrait = settings.fullscreenPortrait,
                plates = settings.plates,
                platesOnHandle = settings.platesOnHandle,
                toolsLeft = settings.toolsLeft,
                toolsCollapsed = settings.toolsCollapsed,
                toolsRow = settings.toolsRowX to settings.toolsRowY,
                undoLimit = settings.undoLimit,
                autoSaveSeconds = settings.autoSaveSeconds,
                recents = settings.recents,
            ),
        )
    )

    val value: UiState get() = state.value

    // Corner resizing and rotating end with any selection change, so selecting the copy again later doesn't bring them back.
    fun update(transform: (UiState) -> UiState) = state.update { s ->
        transform(s).let { if (it.workspace.resizeFor != null && !it.workspace.resizing) it.copy(workspace = it.workspace.copy(resizeFor = null)) else it }
            .let { if (it.workspace.rotateFor != null && !it.workspace.rotating) it.copy(workspace = it.workspace.copy(rotateFor = null)) else it }
            .withoutOutdatedResults(s).withoutOutdatedFit(s)
    }

    /** Without [args] the text is taken as it is: formatting it would fail on a plain "%". */
    fun str(@StringRes id: Int, vararg args: Any): String = if (args.isEmpty()) app.getString(id) else app.getString(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = app.resources.getQuantityString(id, count, *args)

    fun toast(message: String, action: MessageAction? = null) = update { it.copy(chrome = it.chrome.copy(message = message, messageAction = action)) }

    /**
     * Frees the single engine thread for an entry that needs it at once (the focus room's roomBegin, a mesh edit or sculpt
     * tool): a running slice or G-code read is stopped through the Cancel path ([container].cancelSlice, which also marks it as
     * the user's so no error badge shows), then this waits, bounded, until the engine is idle. Without it the entry queued
     * behind the slice, which took minutes on a dense mesh. Returns false (and says so) when the engine is still busy after
     * [STOP_WAIT_MS]; the caller then does not enter. A background auto-slice is stopped silently.
     */
    suspend fun stopSliceForEdit(): Boolean = holdAutoSlice { stopRunningSlice() }

    /** How many wait for the running slice to end. Meanwhile no background slice starts in its place ([SliceController.autoSlice]). */
    val autoSliceHolds = MutableStateFlow(0)

    /** Runs [block] with no new background slice starting. On the Preview screen the next one follows at once, so a wait for the end of one would never see it. */
    suspend fun <T> holdAutoSlice(block: suspend () -> T): T {
        autoSliceHolds.update { it + 1 }
        try {
            return block()
        } finally {
            autoSliceHolds.update { it - 1 }
        }
    }

    private suspend fun stopRunningSlice(): Boolean {
        val running = value.slicing.slice as? SliceStatus.Running ?: return true
        val deadline = android.os.SystemClock.elapsedRealtime() + STOP_WAIT_MS
        while (value.slicing.slice != SliceStatus.Idle) {
            if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                // The engine thread is still inside one long native step. The edit must not run beside it (every engine call
                // shares that one thread, so it could only queue behind the slice anyway): say so and offer the way out, a
                // restart that reopens the last session (Notices). The cancel stays requested, so the slice ends at its
                // next check and the notice goes away by itself.
                update { it.copy(chrome = it.chrome.copy(engineStuck = true)) }
                toast(str(R.string.slicing_still_stopping))
                return false
            }
            // Repeated: a cancel that comes before the native slice has started does nothing (Engine.slice).
            container.cancelSlice?.invoke() ?: engine.cancel()
            kotlinx.coroutines.delay(STOP_POLL_MS)
        }
        // Said once the slice is down: on a timeout only "still stopping" shows.
        if (!running.background) toast(str(R.string.slicing_stopped_to_edit))
        return true
    }

    /**
     * Restarts the app out of a slice that cannot be interrupted (the engine thread is inside one long native step). The
     * helper in its own process ([RestartActivity]) kills this one, then launches the app again on [from]'s display; the
     * project comes back from the session saved before the slice began (or the last auto-save). Nothing here touches the
     * model or the engine, so no edit ever runs beside the slice.
     */
    fun restartApp(from: android.app.Activity) {
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val display = from.window.decorView.display?.displayId ?: android.view.Display.DEFAULT_DISPLAY
        val options = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(display)
        // The user's own choice: the next start says nothing about an interrupted slice.
        sliceMarker.clear()
        from.startActivity(android.content.Intent(from, RestartActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(RestartActivity.EXTRA_PID, android.os.Process.myPid())
            .putExtra(RestartActivity.EXTRA_DISPLAY, display)
            .putExtra(RestartActivity.EXTRA_NEXT, launch), options.toBundle())
    }

    private companion object {
        const val STOP_WAIT_MS = 20_000L
        const val STOP_POLL_MS = 250L
    }

    /**
     * Runs [block], showing [busy] (if any) and turning exceptions into an error dialog. With [cancel] the busy
     * dialog gets a Cancel button; the failure the cancelled operation throws then shows no error.
     */
    fun launch(busy: String? = null, cancel: (() -> Unit)? = null, block: suspend () -> Unit): Job = scope.launch {
        var cancelled = false
        val onCancel = cancel?.let { { cancelled = true; it() } }
        if (busy != null) update { it.copy(chrome = it.chrome.copy(busy = busy, busyCancel = onCancel)) }
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cancelled) return@launch
            android.util.Log.w("OrcaStore", "operation failed", e)
            showError(errorText(e))
        } catch (e: OutOfMemoryError) {
            // A big model or archive: the import / mesh work that ran out of heap is abandoned, the app stays up.
            if (cancelled) return@launch
            android.util.Log.w("OrcaStore", "operation ran out of memory", e)
            update { it.copy(chrome = it.chrome.copy(error = str(R.string.out_of_memory))) }
        } finally {
            if (busy != null) update { it.copy(chrome = it.chrome.copy(busy = null, busyCancel = null)) }
        }
    }

    /** The sentence the user gets for [e]. */
    fun errorText(e: Exception): ErrorText {
        val message = e.message ?: e.toString()
        // System file errors carry content:// URIs, cache paths and errno names; show the plain sentence instead.
        val unreadable = e is java.io.FileNotFoundException || e is SecurityException ||
            listOf("content://", "ENOENT", "EACCES", "open failed").any { it in message }
        return when {
            // A failed print / send: "did not answer" only when nothing answered; a cause with a sentence of its own (a refused
            // access code, a missing setting) is shown as it is, below; raw text goes under Details.
            e is PrinterFailure && e.unreachable -> ErrorText(str(R.string.printer_no_answer), str(R.string.printer_no_answer_hint), message)
            e is PrinterFailure && hasRawNetworkText(message) -> ErrorText(str(R.string.printer_send_failed), details = message)
            e is app.orcaandroid.net.ArchiveTooLargeException -> ErrorText(str(R.string.archive_too_large))
            unreadable -> ErrorText(str(R.string.file_unreadable))
            else -> ErrorText(message)
        }
    }

    fun showError(e: ErrorText) = update { it.copy(chrome = it.chrome.copy(error = e.error, errorHint = e.hint, errorDetails = e.details)) }

    /** The plate the shape builder added by itself, while undo and redo have to treat it with the placement. */
    internal var addedPlate: AddedPlate? = null

    /**
     * Adopts a scene from the engine. Every slice result is stale afterwards, unless [commits] is set: the number of engine
     * commits of an edit that changed nothing the scene doesn't show, or [NO_COMMIT]; plates it left alone then keep theirs ([forScene]).
     * [view]: the call only changed what the 3D view shows, not the model, so the results also stay with a mesh tool open.
     */
    fun applyScene(scene: Scene, dirty: Boolean = true, commits: Int = 0, view: Boolean = false) {
        // A later edit's scene, which has this edit too, was faster: the AI tools read theirs on another thread than the UI.
        if (scene.olderThan(value.workspace.scene)) {
            if (dirty) update { it.copy(workspace = it.workspace.copy(projectDirty = true)) }
            return
        }
        if (addedPlate?.lives(scene) == false) addedPlate = null
        val slots = value.slotsMove(scene)
        adoptScene(scene, dirty, commits, view)
        if (slots != null) slotsJob = slotsMoved?.invoke(slots)
    }

    /** Called after an adopted scene took filament slots along (a removal, its undo or redo), and what the last call started. Set by the view model. */
    var slotsMoved: ((SlotsMove) -> Job)? = null
    var slotsJob: Job? = null
        private set

    /**
     * After a failed edit of several engine calls (a sculpt stroke, a mesh edit drag): the engine took back what it could not
     * write, and the 3D view may show triangles of it. Reads the engine's scene, unless it is the one shown.
     */
    suspend fun sceneAgain() {
        runCatching { engine.sceneState() }.getOrNull()?.takeIf { it.meshVersion != value.workspace.scene.meshVersion }?.let { applyScene(it) }
    }

    /** For a change of the model that no scene tells of (yet): a sculpt or mesh edit step under way. */
    fun dropResults() = update { if (it.slicing.results.isEmpty()) it else it.copy(slicing = it.slicing.copy(results = emptyMap())) }

    private fun adoptScene(scene: Scene, dirty: Boolean, commits: Int, view: Boolean) = update { old ->
        val s = old.withRemovedSlots(scene)
        // The focus room keeps its own object and closes when that one is gone.
        fun Selection.now() = if (s.workspace.focus != null) this else after(s.workspace.scene, scene)
        val multi = s.workspace.multiSelection.mapNotNull { it.now() }.filter { it.obj < scene.objects.size && it.instance < scene.objects[it.obj].instances.size }
        s.copy(
            // samePlates is about this step alone.
            workspace = s.workspace.copy(scene = if (scene.samePlates == null) scene else scene.copy(samePlates = null), activePlate = s.workspace.activePlate.coerceIn(0, (scene.plates.size - 1).coerceAtLeast(0)), selection = s.workspace.selection?.now()?.within(scene) ?: multi.singleOrNull(), multiSelection = multi.takeIf { it.size > 1 }.orEmpty(), projectDirty = s.workspace.projectDirty || dirty),
            // With these tools open the engine may hold mesh changes it has not committed: the edit's commit would take them along.
            // A [view] call commits nothing, and each such change dropped the results itself ([dropResults]).
            slicing = (!view && (s.workspace.tool is Tool.Sculpt || s.workspace.tool is Tool.MeshEdit)).let { mesh ->
                s.slicing.forScene(s.workspace.scene, scene, if (mesh) 0 else commits, shaping = mesh || s.workspace.tool is Tool.Paint)
            },
        )
    }

    /** The edits whose scene has not come yet. Main thread only. */
    private val edits = LinkedHashSet<Job>()

    /** Whether an edit is on its way. Main thread only. */
    val editing: Boolean get() = edits.isNotEmpty()

    /** [launch] for an edit of the scene or the settings: a later one, or a slice, can wait for its scene ([afterEarlierEdits]). */
    fun edit(busy: String? = null, cancel: (() -> Unit)? = null, block: suspend () -> Unit) = launch(busy, cancel) {
        val own = currentCoroutineContext().job
        edits += own
        try {
            block()
        } finally {
            edits -= own
        }
    }

    /** [edit] for a caller that waits for it and takes its errors (an AI client). Main thread only. */
    suspend fun <T> editNow(block: suspend () -> T): T = coroutineScope {
        val own = coroutineContext.job
        edits += own
        try {
            block()
        } finally {
            edits -= own
        }
    }

    /**
     * Waits for the scenes of the edits made before the calling one ([edit]), or for all of them if the caller is none. They can wait behind a slice for minutes, and the
     * object and plate numbers picked on the screen meanwhile are not the engine's any more when the calling edit's turn comes.
     */
    suspend fun afterEarlierEdits() {
        val own = currentCoroutineContext().job
        edits.takeWhile { it !== own }.forEach { it.join() }
    }

    /**
     * Runs an engine operation that returns the new scene; [commits] as in [applyScene]. The object, copy and part numbers it names
     * are those of the scene on the screen now ([PickedIn]), also when it has to wait behind a slice and other edits. [after]: [block]
     * reads the state the earlier edits leave, such as the numbers of the filament slots; it can't wait for them itself.
     */
    fun sceneOp(busy: String? = null, cancel: (() -> Unit)? = null, commits: Int = 0, after: Boolean = false, block: suspend () -> Scene): Job {
        val picked = PickedIn(value.workspace.scene)
        return edit(busy, cancel) {
            if (after) afterEarlierEdits()
            applyScene(withContext(picked) { block() }, commits = commits)
        }
    }
}
