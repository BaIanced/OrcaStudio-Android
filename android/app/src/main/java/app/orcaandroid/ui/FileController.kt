package app.orcaandroid.ui

import android.content.Intent
import android.net.Uri
import app.orcaandroid.ai.McpExport
import app.orcaandroid.R
import app.orcaandroid.core.FailureStreak
import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetType
import app.orcaandroid.ui.FilamentChoice
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.RecentFile
import app.orcaandroid.core.RestoreGuard
import app.orcaandroid.core.SessionFiles
import app.orcaandroid.core.SessionSaveStep
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.sessionSaveStep
import app.orcaandroid.net.FilamentProfiles
import app.orcaandroid.net.ModelDownloads
import app.orcaandroid.plugins.Plugins
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Opening models, projects and G-code, saving and exporting, and the recent files. */
/** Mesh files a zip with an OpenSCAD design ships as pre-rendered variants of it. */
private val VARIANT_EXTENSIONS = setOf("stl", "obj", "3mf", "step", "stp", "amf")

/** The setting changes a new project keeps: the sublayer switch of a mixed filament, while a slot is still mixed. */
internal fun overridesForNewProject(overrides: Map<PresetType, Map<String, String>>, filaments: List<FilamentSlot>): Map<PresetType, Map<String, String>> {
    val kept = overrides[PresetType.PRINT].orEmpty().filterKeys { it == "enable_mixed_color_sublayer" }
    return if (kept.isEmpty() || filaments.none(Mix::isMixed)) emptyMap() else mapOf(PresetType.PRINT to kept)
}

/** Longer than the pause after an edit before the background slice starts (SliceController). */
private const val NEXT_SLICE_MS = 3000L

/**
 * [plate] has no slice result, but one is on its way or starts by itself. Not before the app is ready: a save dialog that
 * outlived the app does not say which plate it was for.
 */
internal fun UiState.awaitsSlice(plate: Int): Boolean = plate != OPENED_GCODE && chrome.phase == Phase.READY && slicing.external == null &&
    slicing.results[plate] == null && (slicing.autoSlice || slicing.slice != SliceStatus.Idle)

/** In place of a plate number: the opened G-code file. */
internal const val OPENED_GCODE = -1

/** The plate whose G-code the Preview shows, or [OPENED_GCODE]. */
internal val SliceState.shownPlate: Int get() = if (external != null) OPENED_GCODE else previewPlate

/** This state showing the G-code that [plate] ([shownPlate] of an earlier state) stands for, whatever the Preview shows by now. */
internal fun UiState.showing(plate: Int): UiState =
    copy(slicing = if (plate == OPENED_GCODE) slicing.copy(results = emptyMap()) else slicing.copy(previewPlate = plate, external = null))

/** A session restore has started in this process (by any view model): a later pick in Setup must not run another. */
@Volatile private var restoreRan = false

/** For the process, like the engine's scene. */
private val openedShares = OpenedShares()

class FileController(
    private val store: Store,
    private val presets: PresetController,
    private val scene: SceneController,
    private val slicing: SliceController,
) {
    private val engine = store.engine
    private val settings = store.settings
    private val resources = store.resources
    var scad: ScadController? = null
    private val outDir get() = File(store.app.cacheDir, "out").apply { mkdirs() }

    private val exports by lazy { ExportFiles(File(outDir, "export")) }

    /** Whether the files of the share [id] are on the plate already (see [OpenedShares]). Known once the app is ready. */
    fun isShareOpen(id: String) = id in openedShares

    /** Opens models (appended to the plate), a project (replacing the scene) or a G-code file (preview). [share]: the id of files another app shared. */
    fun openModels(uris: List<Uri>, append: Boolean = true, share: String? = null) = store.launch {
        // Files arriving while a question is up (or a project is half open) wait and then load into what was chosen.
        imports.enter {
            store.update { it.copy(chrome = it.chrome.copy(busy = store.str(R.string.loading_model), busyCancel = null)) }
            try {
                importModels(uris, append, share)
            } finally {
                store.update { it.copy(chrome = it.chrome.copy(busy = null, busyCancel = null)) }
            }
        }
    }

    private val imports = ImportGate()

    /** Keeps arriving files waiting while [block] runs; they then load in the order they came. [block] must not open models. */
    suspend fun <T> holdImports(block: suspend () -> T): T = imports.hold(block)

    private suspend fun importModels(uris: List<Uri>, append: Boolean, share: String?) {
        if (uris.isEmpty()) return
        val imported = resources.importFiles(uris)
        // A zip (a model site's download, "open with") opens the model files inside it.
        // A .gltf picked together with its .bin is one model.
        val gathered = withContext(Dispatchers.IO) { app.orcaandroid.core.MeshConvert.gatherGltf(imported, ModelDownloads::isOpenable) }
        val unpacked = withContext(Dispatchers.IO) { gathered.map { f -> f?.let(ModelDownloads::modelFiles).orEmpty() } }
        // glTF / GLB / PLY / OFF are converted to a 3MF, with colors snapped to the filament slots.
        val slotColors = store.value.device.filaments.map { app.orcaandroid.core.MeshConvert.parseColor(it.color) }
        var outOfMemory = false
        var failedConvert = 0
        var tooLarge: Long? = null
        var dataTooLarge = false
        val converted = mutableMapOf<File, File>()
        val all = withContext(Dispatchers.IO) {
            unpacked.flatten().mapNotNull { f ->
                if (f.extension.lowercase() !in app.orcaandroid.core.MeshConvert.EXTENSIONS) f
                else try {
                    app.orcaandroid.core.MeshConvert.convert(f, slotColors)?.also { converted[f] = it } ?: run { failedConvert++; null }
                } catch (e: app.orcaandroid.core.MeshConvert.ModelDataTooLargeException) {
                    dataTooLarge = true
                    null
                } catch (e: app.orcaandroid.core.MeshConvert.TooManyTrianglesException) {
                    tooLarge = e.triangles
                    null
                } catch (e: OutOfMemoryError) {
                    // Only this file is given up; the others opened with it still load.
                    android.util.Log.w("OrcaStore", "model conversion ran out of memory", e)
                    outOfMemory = true
                    null
                }
            }
        }
        val tooLargeCount = tooLarge
        if (tooLargeCount != null) store.toast(store.str(R.string.mesh_too_large, String.format(java.util.Locale.US, "%.1f", tooLargeCount / 1e6)))
        else if (dataTooLarge) store.toast(store.str(R.string.mesh_data_too_large))
        else if (outOfMemory) store.toast(store.str(R.string.out_of_memory))
        else if (failedConvert > 0) store.toast(store.str(R.string.mesh_convert_failed))
        if (all.isEmpty()) {
            // A conversion message above already says why nothing opened.
            if (tooLarge == null && !dataTooLarge && !outOfMemory && failedConvert == 0) store.toast(store.str(R.string.models_no_files))
            return
        }
        // OpenSCAD sources open in the editor; with several (a design and its libraries), the one no other includes.
        val sources = all.filter { it.name.endsWith(".scad", true) }
        if (sources.isNotEmpty()) {
            val texts = sources.associateWith { runCatching { it.readText() }.getOrDefault("") }
            val main = sources.firstOrNull { f -> texts.none { (o, t) -> o != f && Regex("""(include|use)\s*<([^>]*/)?${Regex.escape(f.name)}\s*>""").containsMatchIn(t) } }
            scad?.openFile(main ?: sources.first())
        }
        // A zip with a design (Thingiverse's Customizer things) ships pre-rendered variants of it: those stay off
        // the plate (the editor places the design), behind an Add button on the message bar.
        val variants = unpacked.filterIndexed { i, list -> imported[i].name.endsWith(".zip", true) && list.any { it in sources } }
            .flatten().filter { it !in sources && it.extension.lowercase() in VARIANT_EXTENSIONS }
        if (variants.isNotEmpty()) store.toast(store.app.resources.getQuantityString(R.plurals.scad_zip_variants, variants.size, variants.size),
            MessageAction(store.str(R.string.add)) { addVariants(variants) })
        val files = all - sources.toSet() - variants.toSet()
        if (files.isEmpty()) return
        files.firstOrNull { it.name.endsWith(".gcode", true) || it.name.endsWith(".gco", true) }?.let {
            slicing.viewGcodeFile(it)
            return
        }
        val project = files.singleOrNull()?.takeIf { it.name.endsWith(".3mf", true) && isProject(it) }
        // A project onto a plate with objects: open it as a project (its plates, settings, filaments) or import its models.
        val asProject = project != null && (!append || store.value.workspace.scene.isEmpty || (askOpenAsProject(project.name) ?: return))
        // The question above already mentions unsaved work; an empty plate can still hold some (plates, settings).
        if (asProject && append && store.value.workspace.scene.isEmpty && !confirmDiscard()) return
        if (project != null && asProject) {
            openProjectFile(project, uris.first())
            return
        }
        // Objects already in the project stay where they are: each new file gets a plate of its own (user, 2026-10-14).
        // The engine picks or adds those plates inside the load, so one Undo takes back the objects and the plates.
        val ownPlates = !store.value.workspace.scene.isEmpty
        val before = store.value.workspace.scene.objects.size
        val s = engine.loadModels(files.map { it.path }, append = append || ownPlates, plate = store.value.workspace.activePlate, ownPlates = ownPlates)
        store.applyScene(s)
        // Not when a file failed to convert or went elsewhere (the design editor, the Add button).
        if (share != null && files.size == unpacked.sumOf { it.size }) openedShares.add(share)
        if (!ownPlates) syncCalibration(s)
        else s.objects.lastOrNull()?.instances?.firstOrNull()?.plate?.takeIf { it >= 0 }?.let { p -> store.update { it.copy(workspace = it.workspace.copy(activePlate = p)) } }
        // A .gltf is left out when it needed other files: from the list it would come back without them.
        uris.forEachIndexed { i, u ->
            if (unpacked[i].any { (converted[it] ?: it) in files } && !(null in gathered && imported[i].extension.equals("gltf", true)))
                rememberRecent(u, imported[i].name, false)
        }
        store.update { it.copy(workspace = it.workspace.copy(selection = Selection(s.objects.lastIndex), multiSelection = emptyList()), chrome = it.chrome.copy(screen = Screen.PREPARE)) }
        // Not for project files (as on the desktop), and not over the zip variants' Add button on the message bar.
        if (variants.isEmpty() && files.none { it.name.endsWith(".3mf", true) && isProject(it) }) offerUnitScale(s.objects.drop(before), before)
    }

    /** Offers on the message bar to scale [added] objects (from index [first]) that look saved in metres or inches. */
    private fun offerUnitScale(added: List<SceneObject>, first: Int) {
        val fix = unitFix(added.map { it.instances.firstOrNull()?.size ?: Vec3(0f, 0f, 0f) }) ?: return
        val small = fix.objects.map { first + it to added[it] }
        store.toast(store.str(if (fix.factor > 100f) R.string.import_maybe_metres else R.string.import_maybe_inches),
            MessageAction(store.str(R.string.scale_to_mm)) { scaleToMillimetres(small, fix.factor) })
    }

    /**
     * Scales the parts of each object (object index to the object as imported) like the desktop's mesh conversion, so
     * the object's own scale stays 100 %. The room calls fold all the steps into one Undo.
     */
    private fun scaleToMillimetres(small: List<Pair<Int, SceneObject>>, factor: Float) = store.launch(store.str(R.string.loading_model)) {
        val workspace = store.value.workspace
        // Changed or gone since the offer (Undo, delete), or the focus room holds the history: leave it alone.
        val unchanged = small.all { (i, o) ->
            workspace.scene.objects.getOrNull(i)?.let { it.name == o.name && it.triangles == o.triangles && it.instances.firstOrNull()?.size == o.instances.firstOrNull()?.size } == true
        }
        if (workspace.focus != null || !unchanged) return@launch
        val current = small.map { (i, _) -> i to workspace.scene.objects[i] }
        engine.roomBegin()
        try {
            var s = workspace.scene
            for ((i, o) in current) for (v in o.volumes)
                s = engine.setTransform(i, 0, offset = v.offset * factor, scale = v.scale * factor, volume = v.index)
            // Each copy grows around its own middle.
            for ((i, o) in current) for (old in o.instances) {
                val now = s.objects[i].instances[old.index]
                val d = (old.min + old.size * 0.5f) - (now.min + now.size * 0.5f)
                s = engine.moveItems(listOf(i to old.index), d.x, d.y)
            }
            // Copies grown into each other are arranged, on plates that hold nothing else.
            val ids = current.map { it.first }.toSet()
            val plates = current.flatMap { it.second.instances }.map { it.plate }.filter { it >= 0 }.groupingBy { it }.eachCount()
            for ((plate, count) in plates) {
                val alone = s.objects.all { o -> o.index in ids || o.instances.none { it.plate == plate } }
                if (count > 1 && alone && store.value.device.printer != null) s = engine.arrange(plate)
            }
        } finally {
            store.applyScene(engine.roomEnd())
        }
    }

    private fun addVariants(files: List<File>) = store.launch(store.str(R.string.loading_model)) {
        val s = engine.loadModels(files.map { it.path }, append = true, plate = store.value.workspace.activePlate)
        store.applyScene(s)
        store.update { it.copy(workspace = it.workspace.copy(selection = Selection(s.objects.lastIndex), multiSelection = emptyList()), design = it.design.copy(scadHidden = true), chrome = it.chrome.copy(screen = Screen.PREPARE)) }
    }

    /**
     * Opens a file a model site hands over: [fetch] downloads or saves it (off the main thread);
     * a zip opens the model files inside it.
     */
    fun openDownloaded(busy: String, fetch: () -> File) = store.launch(busy) {
        val file = withContext(Dispatchers.IO) { fetch() }
        // Filament profiles (3D Filament Profiles and the like) go to the preset import instead.
        if (withContext(Dispatchers.IO) { ModelDownloads.isPresetFile(file) }) {
            // The import replaces user presets of the same name, and a page can start a download by itself: ask first.
            if (!askPresetImport(file.name)) {
                withContext(Dispatchers.IO) { file.delete() }
                return@launch
            }
            val (printers, setup) = engine.importPresets(listOf(file.path))
            store.update { it.copy(device = it.device.copy(printers = printers)) }
            presets.adoptSetup(setup)
            store.toast(store.app.resources.getQuantityString(R.plurals.presets_imported, 1, 1))
            return@launch
        }
        // Joined: the end of this block closes the busy dialog the import shows.
        openModels(listOf(Uri.fromFile(file))).join()
    }

    private var presetAnswer: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    /** Asks whether to import a downloaded preset file; waits for the answer. A second file while one is asked about is refused. */
    private suspend fun askPresetImport(name: String): Boolean {
        if (presetAnswer != null) return false
        val answer = kotlinx.coroutines.CompletableDeferred<Boolean>()
        presetAnswer = answer
        store.update { it.copy(chrome = it.chrome.copy(presetImport = name)) }
        return answer.await()
    }

    fun answerPresetImport(import: Boolean) {
        store.update { it.copy(chrome = it.chrome.copy(presetImport = null)) }
        presetAnswer?.complete(import)
        presetAnswer = null
    }

    /** 3MF files with a desktop project config are opened as projects (with plates and settings). */
    private fun isProject(file: File): Boolean = runCatching {
        ZipFile(file).use { z -> z.getEntry("Metadata/project_settings.config") != null }
    }.getOrDefault(false)

    fun openProject(uri: Uri) = store.launch(store.str(R.string.opening_project)) {
        val project = imports.hold {
            if (openingProject || discardAnswer != null) return@hold true
            val file = resources.importFile(uri)
            if (!isProject(file)) return@hold false
            if (confirmDiscard()) openProjectFile(file, uri)
            true
        }
        // A plain model has no plate layout: loaded as a project it would sit at the bed's corner. It opens like an import.
        if (!project) openModels(listOf(uri))
    }

    private var discardAnswer: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    /** Before a project replaces the current one: true at once when nothing is unsaved, else asks and waits. A second request while one is asked about is refused. */
    private suspend fun confirmDiscard(title: Int = R.string.open_project): Boolean {
        if (!store.value.workspace.projectDirty) return true
        if (discardAnswer != null) return false
        val answer = kotlinx.coroutines.CompletableDeferred<Boolean>()
        discardAnswer = answer
        store.update { it.copy(chrome = it.chrome.copy(discardConfirm = title)) }
        return answer.await()
    }

    fun answerDiscard(discard: Boolean) {
        store.update { it.copy(chrome = it.chrome.copy(discardConfirm = null)) }
        discardAnswer?.complete(discard)
        discardAnswer = null
    }

    /** Ends the calibration here too when [scene] replaced the test: the engine has dropped the test's settings. */
    private fun syncCalibration(scene: Scene) {
        if (store.value.workspace.calibration != null && !scene.calibrationActive)
            store.update { it.copy(workspace = it.workspace.copy(calibration = null, projectName = it.workspace.nameBeforeCalibration)) }
    }

    /** A project the user opened is being loaded, possibly waiting for the filament answer. No session is saved meanwhile. */
    @Volatile private var openingProject = false

    private suspend fun openProjectFile(file: File, uri: Uri?) {
        // The session restore asks nothing and is never refused.
        if (uri == null) return loadProjectFile(file, null)
        // One at a time: a second load would replace the engine's model under the first one's question, which would never be answered.
        if (openingProject) return
        openingProject = true
        try {
            // A session save already under way still belongs to the project before: it ends before the engine gets the new one.
            SessionFiles.lock.withLock { }
            loadProjectFile(file, uri)
        } finally {
            openingProject = false
        }
    }

    private suspend fun loadProjectFile(file: File, uri: Uri?) {
        val (loaded, info) = engine.loadProject(file.path, restore = uri == null)
        syncCalibration(loaded)
        val s = store.value
        // Use the project's presets where they exist here, with its setting changes on top.
        // A file the user opens or downloads never switches the printer (a MakerWorld project for another printer
        // or nozzle would slice for the wrong machine; user 2026-10-15). Only the session restore brings its printer back.
        val projectPrinter = s.device.printers.firstOrNull { it.name == info.printer }?.name
        val printer = if (uri == null) projectPrinter ?: s.device.printer else s.device.printer ?: projectPrinter
        val printerKept = uri != null && info.printer.isNotBlank() && s.device.printer != null && info.printer != s.device.printer
        if (printerKept)
            store.toast(store.str(R.string.project_printer_kept, info.printer, s.device.printer))
        var filaments = PresetController.withColors(info.filaments.mapIndexed { i, name ->
            FilamentSlot(name, info.filamentColors.getOrNull(i)?.ifBlank { null }, info.filamentOverrides.getOrNull(i).orEmpty())
        })
        // A project the user opens may bring its own filaments, which would undo their syncs and edits: they choose.
        val mine = s.device.filaments
        if (uri != null && filaments.isNotEmpty() && mine.isNotEmpty() && filaments.map { it.preset to it.color } != mine.map { it.preset to it.color }) {
            val mode = s.device.projectFilaments.takeIf { it != "ask" } ?: askFilaments(mine, filaments)
            filaments = when (mode) {
                "mine" -> List(filaments.size) { mine.getOrNull(it) ?: mine.last() }
                // Both: the project's slots stay where its objects use them; mine that it lacks come after.
                "both" -> filaments + mine.filter { m -> filaments.none { it.preset == m.preset && it.color.equals(m.color, true) } }
                else -> filaments
            }
        }
        if (printer != null) presets.selectPrinterNow(printer, info.print, filaments.ifEmpty { null })
        store.update { st ->
            val slots = if (filaments.isEmpty()) st.device.filaments
            else filaments.mapIndexed { i, f ->
                // Keep the AMS tray, surface look and mix selectPrinterNow found for the slot.
                val same = st.device.filaments.getOrNull(i)?.takeIf { it.preset == f.preset }
                if (st.device.setup?.filaments?.any { it.name == f.preset } == true) f.copy(source = same?.source, look = same?.look, overrides = Mix.carry(f, same))
                else f.copy(preset = st.device.filaments.first().preset)
            }
            st.copy(device = st.device.copy(filaments = slots, overrides = if (info.printOverrides.isEmpty()) st.device.overrides else st.device.overrides + (PresetType.PRINT to info.printOverrides)))
        }
        presets.refreshPresetValues(listOf(PresetType.FILAMENT, PresetType.PRINT))
        // Selecting the printer re-laid the plates for its bed, and the project's settings may change the prime tower: [loaded] is outdated.
        store.applyScene(engine.scene(), dirty = false)
        uri?.let { rememberRecent(it, file.name, true) }
        store.update { it.copy(workspace = it.workspace.copy(selection = null, multiSelection = emptyList(), projectName = file.name.removeSuffix(".3mf"), projectDirty = false),
            // An opened G-code file and the last slice error belong to what was open before.
            slicing = it.slicing.copy(external = null, sliceError = null, fitIssue = null), chrome = it.chrome.copy(screen = Screen.PREPARE)) }
        // Said, because reopening the project already on screen changes nothing visible.
        if (uri != null && !printerKept) store.toast(store.str(R.string.project_opened, file.name))
    }

    private var filamentAnswer: kotlinx.coroutines.CompletableDeferred<String>? = null

    /** Asks whether to keep the app's filaments ("mine"), take the project's ("project") or both; waits for the answer. */
    private suspend fun askFilaments(mine: List<FilamentSlot>, project: List<FilamentSlot>): String {
        val answer = kotlinx.coroutines.CompletableDeferred<String>()
        filamentAnswer = answer
        store.update { it.copy(chrome = it.chrome.copy(filamentChoice = FilamentChoice(mine, project))) }
        return answer.await()
    }

    private var openAnswer: kotlinx.coroutines.CompletableDeferred<Boolean?>? = null

    /** Asks whether a project file replaces the current project (true) or only adds its models (false); null = cancelled. */
    private suspend fun askOpenAsProject(name: String): Boolean? {
        // A second file while one is asked about is refused (cancelled).
        if (openAnswer != null) return null
        val answer = kotlinx.coroutines.CompletableDeferred<Boolean?>()
        openAnswer = answer
        store.update { it.copy(chrome = it.chrome.copy(projectOrImport = name)) }
        return answer.await()
    }

    fun answerOpenAsProject(asProject: Boolean?) {
        store.update { it.copy(chrome = it.chrome.copy(projectOrImport = null)) }
        openAnswer?.complete(asProject)
        openAnswer = null
    }

    /** The dialog's answer; [remember] makes it the standing choice. */
    fun answerFilaments(mode: String, remember: Boolean) {
        if (remember) {
            store.settings.projectFilaments = mode
            store.update { it.copy(device = it.device.copy(projectFilaments = mode)) }
        }
        store.update { it.copy(chrome = it.chrome.copy(filamentChoice = null)) }
        filamentAnswer?.complete(mode)
        filamentAnswer = null
    }

    // --- Session: the app comes back as it was left, even after Android ended the process ---------------

    private val session by lazy { SessionFiles(File(store.app.filesDir, "session").apply { mkdirs() }) }
    /**
     * True once the session restore has run to an end: it succeeded, found no session, or failed and quarantined the
     * bad pair (the current session is then absent and the pair is safe in `session.bad.*`). An empty plate deletes
     * the saved session only then; before the restore has run, or while it is cancelled, an empty plate is not the
     * user's doing.
     */
    @Volatile private var sessionLoadedOrAbsent = false

    /** Saves the scene, presets and setting changes as a project (called when the app goes to the background). */
    suspend fun saveSession() = SessionFiles.lock.withLock { saveSessionLocked() }

    /**
     * Saves the session, then runs [replace], which puts a calibration test in place of the project. No other save runs
     * in between, so the test never lands in the session. A failed save keeps the older session and does not stop the test.
     */
    suspend fun saveSessionThen(replace: suspend () -> Unit) = SessionFiles.lock.withLock {
        try {
            saveSessionLocked()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Orca", "session save before a calibration failed", e)
        }
        replace()
    }

    private suspend fun saveSessionLocked() {
        val s = store.value
        if (s.chrome.phase != Phase.READY) return
        when (sessionSaveStep(s.workspace.scene.isEmpty, s.workspace.calibration != null, sessionLoadedOrAbsent, openingProject)) {
            SessionSaveStep.KEEP -> return
            SessionSaveStep.CLEAR -> return withContext(Dispatchers.IO) { session.clear() }
            SessionSaveStep.WRITE -> Unit
        }
        try {
            presets.syncSelection()
            val info = JSONObject().apply {
                openedShares.save(this)
                put("projectName", s.workspace.projectName ?: "")
                put("projectDirty", s.workspace.projectDirty)
                put("activePlate", s.workspace.activePlate)
            }.toString()
            engine.saveProject(session.tmpProject.path)
            if (!withContext(Dispatchers.IO) { session.commit(info) })
                throw java.io.IOException("the new session could not replace the old one (the old one was kept)")
            saveFailures.succeeded()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Thrown on, so the caller does not count the state as saved and the next auto-save tries again; told once.
            if (saveFailures.failed()) {
                store.toast(store.str(R.string.session_save_failed))
                if (e is java.io.IOException) noteCrashReport("Session save failed: ${e.message}.")
            }
            throw e
        }
    }

    private val saveFailures = FailureStreak()

    /** Present while the session is being loaded, so a load that ended the process is noticed. */
    private val restoreGuard by lazy { RestoreGuard(File(store.app.filesDir, "session/session.restoring")) }

    /**
     * For a start that landed in Setup, once the printer is chosen and before READY: restores the session unless a restore
     * already ran in this process. A failure does not keep the app in Setup.
     */
    suspend fun restoreSessionAfterSetup() {
        if (restoreRan) return
        store.update { it.copy(chrome = it.chrome.copy(busy = store.str(R.string.opening_project))) }
        try {
            restoreSession()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Orca", "session not restored", e)
        }
    }

    /** Restores the last session if the engine has no scene (a fresh start of the process). */
    suspend fun restoreSession() = SessionFiles.lock.withLock { restoreSessionLocked() }

    private suspend fun restoreSessionLocked() {
        restoreRan = true
        val scene = store.value.workspace.scene
        // A calibration test is never the session: the project saved before it comes back, as after a restart.
        if (!scene.isEmpty && !scene.calibrationActive) return adoptOpenProject()
        withContext(Dispatchers.IO) { session.recoverInterrupted() }
        if (!session.project.exists()) {
            restoreGuard.end()
            sessionLoadedOrAbsent = true
            // A pair kept from an earlier failed restore is still offered.
            if (session.hasBad()) store.update { it.copy(chrome = it.chrome.copy(sessionBad = true)) }
            return
        }
        val info = runCatching { JSONObject(session.info.readText()) }.getOrNull()
        if (!withContext(Dispatchers.IO) { restoreGuard.begin() }) {
            // The last loads never came back (a native crash, or killed for memory): keep the pair aside instead.
            android.util.Log.w("Orca", "session not restored: loading it ended the app before")
            withContext(Dispatchers.IO) { session.quarantine(); restoreGuard.end() }
            sessionLoadedOrAbsent = true
            store.update { it.copy(chrome = it.chrome.copy(sessionBad = true)) }
            return
        }
        try {
            openProjectFile(session.project, null)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Orca", "session not restored", e)
            withContext(Dispatchers.IO) { session.quarantine() }
            sessionLoadedOrAbsent = true
            store.update { it.copy(chrome = it.chrome.copy(sessionBad = true)) }
            return
        } finally {
            // Whatever way the load came back, the process is alive.
            restoreGuard.end()
        }
        openedShares.restore(info)
        sessionLoadedOrAbsent = true
        store.update { it.copy(workspace = it.workspace.withSessionInfo(info?.optInt("activePlate") ?: 0, info?.optString("projectName"), info?.optBoolean("projectDirty") ?: true)) }
    }

    /**
     * The window was closed and opened again while the process lived on (a print notification keeps it): the engine still has
     * the project, only what the last session save noted about it is missing.
     */
    private suspend fun adoptOpenProject() {
        // The lock was free, so the closed window's last save has ended and this is what it noted.
        val info = withContext(Dispatchers.IO) { runCatching { JSONObject(session.info.readText()) }.getOrNull() }
        openedShares.restore(info)
        sessionLoadedOrAbsent = true
        store.update { it.copy(workspace = it.workspace.withSessionInfo(info?.optInt("activePlate") ?: 0, info?.optString("projectName"), info?.optBoolean("projectDirty") ?: true)) }
    }

    /** "Try again" on the notice: the kept session becomes the session again and is restored. */
    fun retryBadSession() = store.launch(store.str(R.string.loading_model)) {
        // Arriving files wait, then load into the restored project. The restore never opens models itself.
        imports.hold {
            // Reopening replaces the scene, so it only runs on an empty plate; the notice stays until then.
            if (!store.value.workspace.scene.isEmpty) {
                store.toast(store.str(R.string.session_retry_empty_plate))
                return@hold
            }
            store.update { it.copy(chrome = it.chrome.copy(sessionBad = false)) }
            SessionFiles.lock.withLock {
                if (!withContext(Dispatchers.IO) { session.restoreBad() }) return@hold
                sessionLoadedOrAbsent = false
                restoreSessionLocked()
            }
        }
    }

    /** "Discard" on the notice: the kept session is deleted. */
    fun discardBadSession() {
        store.update { it.copy(chrome = it.chrome.copy(sessionBad = false)) }
        store.launch { SessionFiles.lock.withLock { withContext(Dispatchers.IO) { session.discardBad() } } }
    }

    /** Adds a line to the crash report file the app shows on the next start. */
    private suspend fun noteCrashReport(text: String) = withContext(Dispatchers.IO) {
        runCatching { File(store.app.filesDir, "crash_report.txt").appendText(text + "\n") }
    }

    /** New project from the menu or Ctrl+N: asks about unsaved work first; arriving files wait for the answer. */
    fun requestNewProject() = store.launch {
        imports.hold { if (!openingProject && confirmDiscard(R.string.new_project)) newProject().join() }
    }

    /** Starts an empty project without asking. */
    fun newProject() = store.launch {
        scene.deleteAll()?.join()
        // Refused (the error is on screen): the objects are still there, so their name and unsaved mark stay too.
        if (!store.value.workspace.scene.isEmpty) return@launch
        if (store.value.workspace.calibration != null) store.applyScene(engine.calibStop())
        // Like the desktop, a new project starts with one plate.
        val extra = (1 until store.value.workspace.scene.plates.size).toList()
        if (extra.isNotEmpty()) store.applyScene(engine.deletePlates(extra))
        // Unsaved setting changes go too, as on the desktop after "discard" (Plater::new_project reloads the presets).
        // Mixed-filament slots keep their definition; saved presets are not touched.
        store.update { it.copy(workspace = it.workspace.copy(activePlate = 0, projectName = null, projectDirty = false, calibration = null), slicing = it.slicing.copy(results = emptyMap(), external = null, sliceError = null, fitIssue = null),
            device = it.device.copy(overrides = overridesForNewProject(it.device.overrides, it.device.filaments), filaments = it.device.filaments.map { f -> f.copy(overrides = f.overrides.filterKeys { k -> k in Mix.KEYS }) })) }
        presets.refreshPresetValues(listOf(PresetType.FILAMENT, PresetType.PRINT, PresetType.PRINTER))
    }

    fun saveProject(target: Uri) = store.launch(store.str(R.string.saving_project)) {
        // Before the first engine call: an edit made from here on may be missing in the file.
        val saved = store.value
        presets.syncSelection()
        val tmp = File(outDir, "project.3mf")
        saveInto(store.app.contentResolver, target) {
            engine.saveProject(tmp.path)
            if (!copyTo(tmp, target)) return@launch
        }
        val name = resources.displayName(target).removeSuffix(".3mf")
        rememberRecent(target, "$name.3mf", true)
        store.update { it.afterSave(saved, name) }
        store.toast(store.str(R.string.project_saved))
    }

    fun exportStl(target: Uri, plate: Int) = store.launch(store.str(R.string.saving)) {
        val tmp = File(outDir, "export.stl")
        saveInto(store.app.contentResolver, target) {
            engine.exportStl(tmp.path, plate)
            if (!copyTo(tmp, target)) return@launch
        }
        store.toast(store.str(R.string.saved))
    }

    /** The [SliceState.shownPlate] now: what a save started now is of. */
    val shownPlate: Int get() = store.value.slicing.shownPlate

    /** File name for the G-code of [plate]: project or first object name, with the plate if there are several. */
    fun gcodeFileName(plate: Int = store.value.slicing.previewPlate): String {
        val s = store.value
        val base = s.workspace.projectName ?: s.workspace.scene.objectsOn(plate).firstOrNull()?.name?.substringBeforeLast('.') ?: "plate"
        // A name can hold "/", which some printers take for a folder and others refuse.
        return McpExport.defaultGcodeName(if (s.workspace.scene.plates.size > 1) "${base}_plate${plate + 1}.gcode" else "$base.gcode")
    }

    /** [plate]: the [shownPlate] when the file dialog was opened, which its suggested name stands for. */
    fun saveGcode(target: Uri, plate: Int) = saveSlice(plate) { s ->
        saveInto(store.app.contentResolver, target) {
            val file = writeGcode("File", gcodeFileName(s.slicing.previewPlate), s) ?: return@saveSlice store.toast(store.str(R.string.not_saved))
            val saved = try { copyTo(file, target) } finally { exports.delete(file) }
            if (!saved) return@saveSlice
        }
        toastSaved()
    }

    /**
     * Runs [save] with the state to save [plate] from. The plate can be sliced again behind the system's file dialog: that slice
     * is waited for, as some phones (ColorOS) keep the dialog's empty file even when it is deleted. The result can also be gone
     * for good (the app was closed behind the dialog).
     */
    private fun saveSlice(plate: Int, save: suspend (UiState) -> Unit) = store.launch {
        // Not under the "Saving" dialog: no background slice starts while one is up.
        if (store.value.awaitsSlice(plate)) store.toast(store.str(R.string.save_after_slice))
        while (store.value.awaitsSlice(plate)) {
            // An edit stops a background slice, and the next one starts after a pause.
            withTimeoutOrNull(NEXT_SLICE_MS) { store.state.first { !it.awaitsSlice(plate) || it.slicing.slice != SliceStatus.Idle } } ?: break
            store.state.first { !it.awaitsSlice(plate) || it.slicing.slice == SliceStatus.Idle }
        }
        // Another plate may be shown by now: Slice all shows each one it finishes, also behind the dialog.
        val s = store.value.showing(plate)
        store.launch(store.str(R.string.saving)) { save(s) }
    }

    /**
     * The shown G-code as it leaves the app: a working copy with the G-code step of the
     * slicing-pipeline plugins applied, as the desktop's PostProcessor does on each export and
     * upload. [host] is "File" for files, else the printer type. Null without a result.
     */
    suspend fun exportedGcode(host: String, outputName: String = gcodeFileName(), s: UiState = store.value): File? =
        // Share copies the file once more and does not say when it is done.
        writeGcode(host, outputName, s)?.also(exports::handOut)

    /** [exportedGcode]; for "File" the caller ends its use of the file with [ExportFiles.delete]. */
    private suspend fun writeGcode(host: String, outputName: String, s: UiState = store.value): File? {
        pluginMessages = emptyList()
        val r = s.slicing.shownResult ?: return null
        if (r.external) return File(r.gcodeFile)
        // A send reads its file until the printer has it all, so Save and Share meanwhile write another one.
        val copy = if (host == "File") exports.create(".gcode") else File(outDir, "upload.gcode")
        try {
            withContext(Dispatchers.IO) { File(r.gcodeFile).copyTo(copy, overwrite = true) }
            pluginMessages = Plugins.postProcess(s.slicing.previewPlate, copy, host, outputName)
        } catch (e: Exception) {
            exports.delete(copy)
            throw e
        }
        pluginMessages.forEach { store.toast(it) }
        return copy
    }

    /** Opens the shown slice result in 3D Filament Profiles' print log (pick spools, subtract). */
    fun logPrintToFilamentProfiles() = store.launch {
        val s = store.value
        val r = s.slicing.shownResult ?: return@launch
        val url = withContext(Dispatchers.IO) { FilamentProfiles.printLogUrl(File(r.gcodeFile), gcodeFileName(), s.slicing.previewPlate + 1) }
            ?: return@launch store.toast(store.str(R.string.fp_no_usage))
        store.update { it.copy(workspace = it.workspace.copy(tool = Tool.None), chrome = it.chrome.copy(modelsUrl = url, screen = Screen.MODELS)) }
    }

    /** Messages of the slicing-pipeline plugins from the last [exportedGcode]. */
    private var pluginMessages = emptyList<String>()

    /** "Saved", keeping the plugins' messages of that export visible below it. */
    private fun toastSaved() = store.toast((listOf(store.str(R.string.saved)) + pluginMessages).joinToString("\n"))

    /** Saves the preview plate as a sliced-plate archive (.gcode.3mf, as Bambu printers and the desktop use). */
    fun saveGcode3mf(target: Uri, plate: Int) = saveSlice(plate) { s ->
        saveInto(store.app.contentResolver, target) {
            val archive = exportGcode3mf(s = s) ?: return@saveSlice store.toast(store.str(R.string.not_saved))
            val saved = try { copyTo(archive, target) } finally { exports.delete(archive) }
            if (!saved) return@saveSlice
        }
        toastSaved()
    }

    /** Writes the shown slice result as .gcode.3mf into the cache; null without a result. */
    suspend fun exportGcode3mf(host: String = "File", s: UiState = store.value): File? {
        // One state for the whole export: another plate may be shown before the copy is made.
        val name = gcodeFileName(s.slicing.previewPlate).removeSuffix(".gcode") + ".gcode.3mf"
        val plate = s.slicing.previewPlate
        val sliced = s.slicing.shownResult?.gcodeFile
        // The engine describes the file as last sliced. Slicing the plate again replaces it, maybe while the copy is made.
        val slicedAt = sliced?.let { withContext(Dispatchers.IO) { File(it).lastModified() } }
        val gcode = writeGcode(host, name, s) ?: return null
        val archive = if (host == "File") exports.create(".gcode.3mf") else File(outDir, "upload.gcode.3mf")
        try {
            engine.exportGcode3mf(plate, gcode.path, archive.path, sliced ?: gcode.path)
            check(sliced == null || withContext(Dispatchers.IO) { File(sliced).lastModified() } == slicedAt) { store.str(R.string.gcode_3mf_resliced) }
        } catch (e: Exception) {
            exports.delete(archive)
            throw e
        } finally {
            exports.delete(gcode)
        }
        return archive
    }

    fun openRecent(recent: RecentFile) = store.launch {
        val uri = Uri.parse(recent.uri)
        val readable = withContext(Dispatchers.IO) { runCatching { store.app.contentResolver.openInputStream(uri)?.use { true } ?: false }.getOrDefault(false) }
        if (!readable) {  // moved, deleted, cache purged or access revoked: drop the entry instead of an error dialog
            removeRecent(recent)
            store.toast(store.str(R.string.recent_missing, recent.name))
            return@launch
        }
        if (recent.isProject) openProject(uri) else openModels(listOf(uri))
    }

    fun removeRecent(recent: RecentFile) {
        settings.recents = settings.recents.filter { it.uri != recent.uri }
        store.update { it.copy(chrome = it.chrome.copy(recents = settings.recents)) }
    }

    private fun rememberRecent(uri: Uri, name: String, project: Boolean) {
        // Keep access to documents across restarts where the provider allows it.
        runCatching { store.app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        settings.addRecent(RecentFile(uri.toString(), name, project, System.currentTimeMillis()))
        store.update { it.copy(chrome = it.chrome.copy(recents = settings.recents)) }
    }

    /** Copies [file] to [target]; false (with a "Not saved" toast) when the bytes written differ from the source length. */
    private suspend fun copyTo(file: File, target: Uri): Boolean {
        val written = withContext(Dispatchers.IO) {
            store.app.contentResolver.openOutputStream(target, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        }
        if (written == file.length()) return true
        store.toast(store.str(R.string.not_saved))
        return false
    }
}

/**
 * The working copies of G-code for Save and Share in [dir], one per export so that none changes another's. They can be hundreds
 * of MB: each goes when its export is done, and what an ended process left behind goes with the first export.
 */
internal class ExportFiles(private val dir: File) {
    private val own = mutableSetOf<File>()
    private val handedOut = ArrayDeque<File>()
    private var swept = false

    @Synchronized fun create(suffix: String): File {
        if (!swept) {
            dir.deleteRecursively()
            // The names used before each export had its own file.
            listOf("export.gcode", "export.gcode.3mf").forEach { File(dir.parentFile, it).delete() }
            swept = true
        }
        dir.mkdirs()
        return File.createTempFile("export", suffix, dir).also { own += it }
    }

    /** Ends the use of [file]; one that [create] did not make (an opened G-code file) stays. */
    @Synchronized fun delete(file: File) {
        if (own.remove(file)) file.delete()
    }

    /** For a reader that does not say when it is done: the last two of its files stay. */
    @Synchronized fun handOut(file: File) {
        if (file !in own) return
        handedOut += file
        while (handedOut.size > 2) delete(handedOut.removeFirst())
    }
}

/** The scene with what the session noted besides it: the open plate (as far as it exists), the project's name and unsaved state. */
internal fun SceneState.withSessionInfo(plate: Int, name: String?, dirty: Boolean): SceneState =
    copy(activePlate = plate.coerceIn(0, (scene.plates.size - 1).coerceAtLeast(0)), projectName = name?.ifBlank { null }, projectDirty = dirty)
