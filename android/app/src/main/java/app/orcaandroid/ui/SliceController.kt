package app.orcaandroid.ui

import app.orcaandroid.R
import app.orcaandroid.SliceProgress
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.SliceResult
import app.orcaandroid.service.SliceService
import app.orcaandroid.ui.preview.ColourChangeLine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * What a slice progress step shows. The engine reports 100 % "Done" and then still writes the preview, which can take
 * many seconds; while Slice all has plates left that reads as finished, so it shows [preparing] with a busy bar instead.
 */
internal fun sliceStep(percent: Int, text: String, platesLeft: Boolean, preparing: String): SliceProgress =
    if (platesLeft && percent >= 100) SliceProgress(0, preparing) else SliceProgress(percent, text)

/**
 * The engine's last step (OrcaEngine.cpp): the G-code is written, and freeing the slice and writing the preview files
 * follow with no progress of their own.
 */
internal fun isSliceDone(percent: Int, text: String) = percent >= 100 && text == "Done"

/** How long after [isSliceDone] the busy "Writing preview" shows, so a small slice does not flash it. */
private const val WRITING_LABEL_DELAY_MS = 700L

/** The presets and edits a slice depends on. An emptied edit list equals a missing one, and the AMS tray a slot came from does not matter. */
internal fun DeviceState.sliceSettings(): List<Any?> =
    listOf(printer, print, overrides.filterValues { it.isNotEmpty() }, filaments.map { Triple(it.preset, it.color, it.overrides) })

/** The printer's height limit in mm: the unsaved edit if any, else the preset's; 0 without a printer. */
internal fun DeviceState.printHeight(): Float =
    overrides[PresetType.PRINTER]?.get("printable_height")?.toFloatOrNull() ?: setup?.maxHeight ?: 0f

internal enum class SliceEnd { SHOW, DROP, AGAIN, GIVE_UP }

/**
 * What to do with a finished slice. With a preset or setting [changed] meanwhile it has the old settings: one the user
 * waits for runs again, up to [MAX_SLICE_RUNS] in all, then says so; a background one starts again by itself.
 */
internal fun sliceEnd(changed: Boolean, waited: Boolean, cancelled: Boolean, runs: Int): SliceEnd = when {
    !changed -> SliceEnd.SHOW
    !waited || cancelled -> SliceEnd.DROP
    runs < MAX_SLICE_RUNS -> SliceEnd.AGAIN
    else -> SliceEnd.GIVE_UP
}

internal const val MAX_SLICE_RUNS = 3

/** A plate's last successful slice, for the delta badge; [objects]: the names of what was on it. */
internal data class SliceSummary(val project: String?, val objects: Set<String>, val seconds: Double, val grams: Double) {
    /** Whether [other] is a slice of the same work: plate numbers shift with a delete, and unsaved projects have no name. */
    fun comparable(other: SliceSummary) = project == other.project && objects.any { it in other.objects }
}

/** Slicing with progress, the preview state and viewing external G-code files. */
class SliceController(private val store: Store, private val presets: PresetController) {
    private val engine = store.engine
    private val progress = store.container.sliceProgress

    init { store.container.cancelSlice = ::cancelSlice }

    /** In-flight G-code tool-change parses per plate (Task 11); a plate's parse is cancelled when it is re-sliced. */
    private val parseJobs = mutableMapOf<Int, Job>()

    fun slice(plate: Int = store.value.workspace.activePlate) = store.launch {
        if (!commitField()) return@launch
        val running = store.value.slicing.slice as? SliceStatus.Running
        if (running != null && !running.background) return@launch
        if (store.value.workspace.scene.objectsOn(plate).isEmpty()) {
            // A part beside the bed is on no plate: say so, or the user sees a part and reads that there is none.
            val outside = store.value.workspace.scene.outsideCount
            store.toast(if (outside > 0) store.plural(R.plurals.objects_outside, outside, outside) else store.str(R.string.nothing_to_slice))
            return@launch
        }
        // A background slice of this plate is already under way: wait for it instead of starting over.
        // Not with an edit on its way: it would be missing in that slice.
        if (running != null && running.plate == plate && !store.editing && promote()) {
            autoJob?.join()
            return@launch
        }
        // Held until this slice is done: else, on the Preview screen, a new background slice takes the place of the stopped one first.
        store.holdAutoSlice {
            stopAutoSlice()
            autoJob?.join()
            store.afterEarlierEdits()
            // Cancel tapped while Slice all waited here.
            if (batch && userCancelled) return@holdAutoSlice
            // A second tap that waited here too: the first one's slice is running.
            if (store.value.slicing.isSlicing) return@holdAutoSlice
            runSlice(plate, background = false)
        }
    }

    /** The value being typed becomes an edit, as if the field had lost the focus. False: the app asks about it first, so nothing slices yet. */
    private suspend fun commitField(): Boolean {
        if (!app.orcaandroid.ui.settings.OpenField.commit()) return false
        // An edit started inside a running coroutine only begins, and counts as one, once that coroutine waits.
        yield()
        return true
    }

    /** Waits for the edits on their way; a background slice they would wait behind stops. Inside [Store.holdAutoSlice]. */
    private suspend fun awaitEdits() {
        if (!store.editing) return
        stopAutoSlice()
        autoJob?.join()
        store.afterEarlierEdits()
    }

    /** The main button: the active plate's slice in the preview, or a new one if there is none, or the value being typed changes it. */
    fun previewOrSlice(plate: Int = store.value.workspace.activePlate) = store.launch {
        if (!commitField()) return@launch
        store.holdAutoSlice { awaitEdits() }
        if (plate in store.value.slicing.results) showPreview(plate) else slice(plate)
    }

    /** Shows the active plate's current slice in the preview (the Slice button once a background slice is ready). */
    fun showPreview(plate: Int = store.value.workspace.activePlate) = store.update { s ->
        val result = s.slicing.results[plate] ?: return@update s
        s.copy(slicing = s.slicing.copy(previewPlate = plate, external = null, preview = s.slicing.preview.showingAll(result.layers.lastIndex)), chrome = s.chrome.copy(screen = Screen.PREVIEW))
    }

    /** Turns the running background slice into one the user waits for: progress panel, notification, Preview at the end. */
    private fun promote(): Boolean {
        // An edit or a tap on the plate just before is stopping it: waited for, it would end as "Slicing cancelled".
        if (autoStopped || !engine.keepSlice()) return false
        // Before the slice counts as waited for: its next progress step would take an older slice's Cancel as its own.
        if (!batch) userCancelled = false
        var promoted = false
        var current: SliceStatus.Running? = null
        store.update { s ->
            val r = s.slicing.slice as? SliceStatus.Running
            if (r == null || !r.background) s else { promoted = true; current = r; s.copy(slicing = s.slicing.copy(slice = r.copy(background = false), sliceError = null)) }
        }
        if (promoted) {
            // Before the service starts: it stops itself when the first value it sees is null.
            progress.value = step(current?.plate ?: 0, current?.percent ?: 0, current?.text ?: store.str(R.string.preparing))
            runCatching { SliceService.start(store.app) }
            store.sliceMarker.write(android.os.Process.myPid())
        }
        return promoted
    }

    /**
     * Run before a slice, while the engine is still free (the argument tells a background one): keeps the session current,
     * so a restart out of a slice that cannot be stopped (Store.restartApp) loses little. Auto-save does not run during a
     * slice, so without it a dense model's first slice would leave nothing saved. Set by the view model.
     */
    var beforeSlice: (suspend (background: Boolean) -> Unit)? = null

    private suspend fun runSlice(plate: Int, background: Boolean) {
        parseJobs.remove(plate)?.cancel()
        if (!background && !batch) userCancelled = false
        val preparing = store.str(R.string.preparing)
        // The plate's old result goes: this slice writes over its files, also when it fails or is cancelled.
        store.update { it.copy(slicing = it.slicing.copy(results = it.slicing.results - plate, slice = SliceStatus.Running(plate, 0, preparing, background), sliceError = if (background) it.slicing.sliceError else null,
            fitIssue = if (background) it.slicing.fitIssue else null)) }
        if (!background) {
            progress.value = SliceProgress(0, preparing)
            runCatching { SliceService.start(store.app) }
            store.sliceMarker.write(android.os.Process.myPid())
        }
        val key = editKey(store.value, plate)
        try {
            beforeSlice?.invoke(background)
            var runs = 0
            var result: SliceResult
            while (true) {
                val sliced = store.value.device.sliceSettings()
                presets.syncSelection()
                // Cancel tapped while preparing: the native slice clears a cancel from before its start, so it must not start.
                // The same for a background slice that was stopped meanwhile.
                if (if (store.value.slicing.isSlicing) userCancelled else autoStopped) return
                // One the user waits for by now (Slice tapped while it was prepared, or a repeated run) no longer gives way to edits.
                var writing: Job? = null
                try {
                    result = engine.slice(plate, background && !store.value.slicing.isSlicing) { percent, text ->
                        if (if (store.value.slicing.isSlicing) userCancelled else autoStopped) engine.cancel()
                        val (p, t) = step(plate, percent, text)
                        // Keeps the flag a promote() may have cleared meanwhile.
                        store.update { s -> s.copy(slicing = s.slicing.copy(slice = SliceStatus.Running(plate, p, t, (s.slicing.slice as? SliceStatus.Running)?.background ?: background))) }
                        if (store.value.slicing.isSlicing) progress.value = SliceProgress(p, t)
                        writing?.cancel()
                        writing = if (isSliceDone(percent, text)) store.scope.launch { delay(WRITING_LABEL_DELAY_MS); showWritingPreview() } else null
                    }
                } finally {
                    writing?.cancel()
                }
                runs++
                when (sliceEnd(store.value.device.sliceSettings() != sliced, store.value.slicing.isSlicing, userCancelled, runs)) {
                    SliceEnd.SHOW -> break
                    SliceEnd.DROP -> return
                    SliceEnd.AGAIN -> {
                        store.update { it.copy(slicing = it.slicing.copy(slice = SliceStatus.Running(plate, 0, preparing))) }
                        progress.value = SliceProgress(0, preparing)
                    }
                    // As a slice error, so Slice all stops here too.
                    SliceEnd.GIVE_UP -> {
                        failed = true
                        store.update { it.copy(slicing = it.slicing.copy(sliceError = plate to store.str(R.string.slicing_interrupted))) }
                        return
                    }
                }
            }
            val waited = store.value.slicing.isSlicing
            val summary = SliceSummary(key.project, key.scene.objectsOn(plate).map { it.name }.toSet(), result.printTimeSeconds, result.filamentGrams)
            val before = lastSlices.put(plate, summary)?.takeIf(summary::comparable)
            val delta = before?.let { SliceDelta(plate, result.printTimeSeconds - it.seconds, result.filamentGrams - it.grams) }
            store.update {
                val shown = if (waited) it.copy(
                    slicing = it.slicing.copy(previewPlate = plate, external = null, preview = it.slicing.preview.showingAll(result.layers.lastIndex)), device = it.device.copy(upload = it.device.upload as? UploadState.Running),
                    chrome = it.chrome.copy(screen = Screen.PREVIEW))
                // In the background the preview only follows when nobody is looking at another plate's.
                else if (it.chrome.screen != Screen.PREVIEW || it.slicing.previewPlate == plate) it.copy(slicing = it.slicing.copy(previewPlate = plate,
                    preview = it.slicing.preview.showingAll(result.layers.lastIndex)))
                else it
                shown.copy(slicing = shown.slicing.copy(results = it.slicing.results + (plate to result), sliceError = it.slicing.sliceError?.takeIf { (p) -> p != plate }, sliceDelta = delta ?: it.slicing.sliceDelta?.takeIf { d -> d.plate != plate }))
            }
            parseToolChanges(plate, result)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!store.value.slicing.isSlicing) {
                // Pre-empted by an edit, or a background failure: silent. A failure is not retried until something changes;
                // tapping Slice shows it.
                if (e !is app.orcaandroid.core.Engine.SlicePreempted && e.message != CANCELLED) failedKey = key
                android.util.Log.i("OrcaSlice", "background slice ended: ${e.message}")
                return
            }
            // On the 3D view (Notices), not in a dialog: a dialog window could open out of sight (Quest panel, user 2026-10-19).
            // The failure a user cancel makes is not an error (user 2026-10-28): no badge.
            android.util.Log.w("OrcaSlice", "slice failed", e)
            failed = true
            if (!userCancelled) store.update { it.copy(slicing = it.slicing.copy(sliceError = plate to (e.message ?: e.toString()))) }
            // Any failure: say which object is too big and offer a turn / lay that fits. Not only on "inside the
            // print volume": an oversized object often fails first on the prime tower spot (WSA r524, 2026-11-04).
            if (!userCancelled) store.checkFit()
        } finally {
            store.sliceMarker.clear()
            // A slice the user cancelled stays cancelled: without this the background slice starts it again at once.
            // The background slice takes the active plate, which in Slice all can be another one than the cancelled.
            if (userCancelled && store.value.slicing.isSlicing) failedKey = editKey(store.value, if (batch) store.value.workspace.activePlate else plate)
            // Slice all keeps it until its last plate: null stops the service, which may not start again from the background.
            if (!batch) progress.value = null
            store.update { it.copy(slicing = it.slicing.copy(slice = SliceStatus.Idle), chrome = it.chrome.copy(engineStuck = false)) }
        }
    }

    /** A busy bar, in the app and (percent 0) in the notification. */
    private fun showWritingPreview() {
        val text = store.str(R.string.writing_preview)
        store.update { s ->
            val r = s.slicing.slice as? SliceStatus.Running ?: return@update s
            s.copy(slicing = s.slicing.copy(slice = r.copy(percent = 0, text = text, busy = true)))
        }
        if (store.value.slicing.isSlicing) progress.value = SliceProgress(0, text)
    }

    private fun step(plate: Int, percent: Int, text: String): SliceProgress {
        val scene = store.value.workspace.scene
        val left = batch && (plate + 1 until scene.plates.size).any { scene.objectsOn(it).isNotEmpty() }
        return sliceStep(percent, text, left, store.str(R.string.preparing))
    }

    // --- Background auto-slice (G4) ---------------------------------------------------------------

    /** What a slice depends on; [project] tells deltas of unrelated projects apart. */
    private data class EditKey(val plate: Int, val scene: app.orcaandroid.core.Scene, val printer: String?, val print: String?,
        val filaments: List<app.orcaandroid.core.FilamentSlot>, val overrides: Map<app.orcaandroid.core.PresetType, Map<String, String>>,
        val project: String?)

    private fun editKey(s: UiState, plate: Int) = EditKey(plate, s.workspace.scene, s.device.printer, s.device.print, s.device.filaments, s.device.overrides, s.workspace.projectName)

    /** Each plate's last successful slice, for the delta badge. */
    private val lastSlices = mutableMapOf<Int, SliceSummary>()

    /** The edit state a background slice failed on or the user cancelled; not sliced in the background until it changes. */
    @Volatile private var failedKey: EditKey? = null

    private var autoJob: Job? = null

    /**
     * Slices the active plate in the background [IDLE_MS] after the last change (at once on the Preview screen) while
     * its result is missing. Any engine call cancels the background slice first (Engine.preempt), so editing never
     * waits for it; the next pause starts it again. Off in Battery Saver. Runs for the view model's lifetime.
     */
    suspend fun autoSlice() {
        val power = store.app.getSystemService(android.os.PowerManager::class.java)
        combine(store.state, store.autoSliceHolds) { s, holds ->
            val plate = s.workspace.activePlate
            val wanted = s.slicing.autoSlice && s.chrome.phase == Phase.READY && s.slicing.results[plate] == null && s.workspace.scene.objectsOn(plate).isNotEmpty() &&
                mayStartSlice(plateTriangles(s.workspace.scene, plate), manual = false)
            Triple(if (wanted) editKey(s, plate) else null, s.slicing.slice == SliceStatus.Idle && s.chrome.busy == null && holds == 0, s.chrome.screen == Screen.PREVIEW)
        }.distinctUntilChanged().collectLatest { (key, idle, onPreview) ->
            if (key == null || !idle || key == failedKey) return@collectLatest
            if (!onPreview) delay(IDLE_MS)
            if (power?.isPowerSaveMode == true) return@collectLatest
            val s = store.value
            if (s.slicing.slice != SliceStatus.Idle || s.chrome.busy != null || store.autoSliceHolds.value > 0 || editKey(s, s.workspace.activePlate) != key || key == failedKey) return@collectLatest
            // Marked running at once, so a Slice tap from here on finds it; its own job, so a plate switch doesn't throw away
            // a slice that is still valid.
            store.update { it.copy(slicing = it.slicing.copy(slice = SliceStatus.Running(key.plate, 0, store.str(R.string.preparing), background = true))) }
            autoStopped = false
            autoJob = store.scope.launch { runSlice(key.plate, background = true) }
        }
    }

    /** Stops a running background slice (setting turned off, another plate sliced). */
    fun stopAutoSlice() {
        if ((store.value.slicing.slice as? SliceStatus.Running)?.background != true) return
        autoStopped = true
        engine.cancel()
    }

    /** Set by [stopAutoSlice] until the next background slice starts: a cancel that comes while one prepares (its session save can take seconds) does nothing. */
    @Volatile private var autoStopped = false

    private companion object {
        const val IDLE_MS = 1500L
        /** The native message of a cancelled slice (OrcaEngine.cpp). */
        const val CANCELLED = "Slicing cancelled"
    }

    /** Slices every non-empty plate that has no current result, one after the other, stopping at the first error. With nothing left to slice it shows the Preview. */
    fun sliceAll() = store.launch {
        if (batch) return@launch
        batch = true
        // Held between the plates too: the background slice would take the active plate first.
        store.holdAutoSlice { sliceAllPlates() }
    }

    private suspend fun sliceAllPlates() {
        try {
            if (!commitField()) return
            // A slice the user already waits for ends first: while it runs, slice() refuses every plate.
            if (store.value.slicing.isSlicing) {
                store.state.first { !it.slicing.isSlicing }
                if (userCancelled) return
            }
            userCancelled = false
            // Before the first look at the results: a plate whose edit is still on its way would count as sliced.
            awaitEdits()
            if (userCancelled) return
            var sliced = false
            for (p in store.value.workspace.scene.plates.indices) {
                if (store.value.workspace.scene.objectsOn(p).isEmpty()) continue
                // Asked per plate: an edit made meanwhile drops the results it touches. The system may have cleared the cache.
                if (store.value.slicing.results[p]?.let { File(it.gcodeFile).exists() } == true) continue
                sliced = true
                failed = false
                slice(p).join()
                // Not only the error card: an edit made since the failure may have taken it away.
                if (failed || store.value.chrome.error != null || store.value.slicing.sliceError != null || userCancelled) break
            }
            if (!sliced) {
                val s = store.value
                val plate = if (s.chrome.screen == Screen.PREVIEW) s.slicing.previewPlate else s.workspace.activePlate
                (if (plate in s.slicing.results) plate else s.slicing.results.keys.minOrNull())?.let(::showPreview)
            }
        } finally {
            // Cancelled between two plates: the background slice stays off too, as after a cancel during one.
            if (userCancelled) failedKey = editKey(store.value, store.value.workspace.activePlate)
            batch = false
            if (!store.value.slicing.isSlicing) progress.value = null
        }
    }

    /** True while [sliceAll] runs: the progress, and with it the foreground service, stays between its plates. */
    private var batch = false

    /** A slice the user waited for failed: what stops [sliceAll]. */
    @Volatile private var failed = false

    /** Set by [cancelSlice] while a slice or Slice all runs (cleared when the next one starts), so the failure the cancel causes raises no error badge and Slice all stops. */
    @Volatile private var userCancelled = false

    fun cancelSlice() {
        // Also between two plates of Slice all (the notification's Cancel).
        if (store.value.slicing.isSlicing || batch) userCancelled = true
        engine.cancel()
    }

    /** Shows an existing G-code file in the preview. */
    suspend fun viewGcodeFile(file: File) {
        // A background slice ends first: marked as running below, its pre-emption would show as a failed slice.
        // Repeated: a cancel that comes before the native slice has started does nothing (Engine.slice).
        while ((store.value.slicing.slice as? SliceStatus.Running)?.background == true) {
            engine.cancel()
            delay(100)
        }
        store.update { it.copy(slicing = it.slicing.copy(slice = SliceStatus.Running(-1, 0, store.str(R.string.reading_gcode)))) }
        try {
            val result = engine.viewGcode(file.path) { p, t -> store.update { it.copy(slicing = it.slicing.copy(slice = SliceStatus.Running(-1, p, t))) } }
            store.update { it.copy(slicing = it.slicing.copy(external = result, preview = it.slicing.preview.showingAll(result.layers.lastIndex)), chrome = it.chrome.copy(screen = Screen.PREVIEW)) }
        } catch (e: Exception) {
            if (e.message != CANCELLED) throw e
        } finally {
            store.update { it.copy(slicing = it.slicing.copy(slice = SliceStatus.Idle)) }
        }
    }

    fun closeExternal() = store.update { it.copy(slicing = it.slicing.copy(external = null)) }

    /**
     * Counts [result]'s tool changes off the main thread (Task 11): the G-code is streamed
     * line by line (`useLines`), never read whole — the files can be 50+ MB. The count is
     * attached to that plate's result; a re-slice replaces the result (discarding the old
     * count), and re-slicing the plate cancels its in-flight parse. Other plates' parses and
     * plate switches leave it running (each plate has its own G-code file).
     * A parse failure just leaves the result without a count (the Preview line stays hidden).
     */
    private fun parseToolChanges(plate: Int, result: SliceResult) {
        parseJobs.remove(plate)?.cancel()
        parseJobs[plate] = store.launch {
            val parsed = try {
                withContext(Dispatchers.IO) {
                    File(result.gcodeFile).bufferedReader().useLines { lines -> ColourChangeLine.parse(lines) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("OrcaSlice", "tool-change parse failed", e)
                null
            } ?: return@launch
            // Attach only if this slice is still the plate's result (not re-sliced meanwhile).
            store.update { s ->
                if (s.slicing.results[plate] === result) s.copy(slicing = s.slicing.copy(results = s.slicing.results + (plate to result.copy(toolChanges = parsed)))) else s
            }
        }
    }

    /** A plate chip in the Preview: shows the plate, and slices it first when it has objects but no result (user, 2026-11-04). */
    fun pickPreviewPlate(plate: Int) {
        setPreviewPlate(plate)
        val s = store.value
        if (!s.slicing.results.containsKey(plate) && s.workspace.scene.objectsOn(plate).isNotEmpty() && !s.slicing.isSlicing) slice(plate)
    }

    fun setPreviewPlate(plate: Int) = store.update { s ->
        s.copy(slicing = s.slicing.copy(previewPlate = plate, external = null, preview = s.slicing.preview.showingAll(s.slicing.results[plate]?.layers?.lastIndex ?: 0)))
    }

    fun updatePreview(transform: (PreviewUi) -> PreviewUi) = store.update { it.copy(slicing = it.slicing.copy(preview = transform(it.slicing.preview))) }

    private fun PreviewUi.showingAll(lastLayer: Int) = copy(layerLow = 0, layerHigh = lastLayer, moveEnd = null)
}
