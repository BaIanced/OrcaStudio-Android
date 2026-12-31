package app.orcaandroid.ui

import android.net.Uri
import app.orcaandroid.R
import app.orcaandroid.core.AppBackup
import app.orcaandroid.core.BedShape
import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.OptionDef
import app.orcaandroid.core.OptionStates
import app.orcaandroid.core.OrcaException
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.SettingsGroup
import app.orcaandroid.core.SettingsPage
import app.orcaandroid.core.map
import app.orcaandroid.core.printerKey
import app.orcaandroid.net.BambuAccount
import app.orcaandroid.net.HostType
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Printer selection, presets and their edits, filament slots and the settings editor. */
class PresetController(private val store: Store, private val device: DeviceController) {
    private val engine = store.engine
    private val settings = store.settings
    private val resources = store.resources

    // --- Printers ------------------------------------------------------------------------------------

    fun openPrinterSetup() = store.update { it.copy(chrome = it.chrome.copy(showPrinterSetup = true)) }
    fun closePrinterSetup() = store.update { it.copy(chrome = it.chrome.copy(showPrinterSetup = false)) }

    /** Restores the last session if the start landed in Setup and so never did. Set by the view model. */
    var restoreSession: (suspend () -> Unit)? = null

    /** Installs the vendors of the chosen printers (and drops unused ones), then activates a new pick. */
    fun applyPrinterSelection(keys: Set<String>) = store.launch(store.str(R.string.installing_profiles)) {
        val s = store.value
        val added = keys - s.device.selectedPrinters
        val vendorIds = s.device.vendors.filter { v -> v.models.any { m -> m.nozzles.any { printerKey(m.name, it) in keys } } }.map { it.id }.toSet()
        resources.setInstalledVendors(vendorIds)
        settings.selectedPrinters = keys
        store.update { it.copy(device = it.device.copy(selectedPrinters = keys), chrome = it.chrome.copy(showPrinterSetup = false)) }
        reloadPresets(added)
        // Before READY: from then on auto-save writes the plate over the saved session.
        restoreSession?.invoke()
        store.update { it.copy(chrome = it.chrome.copy(phase = Phase.READY)) }
    }

    /** The connected Bambu printer (the selected preset's) reported nozzle [diameter] mm: remembered for its model. */
    fun recordNozzle(diameter: Float) {
        val s = store.value
        val model = s.device.printerInfo?.model?.takeIf { it.isNotEmpty() } ?: return
        if (s.device.connection?.type != HostType.BAMBU && s.device.connection?.type != HostType.BAMBU_SIGNED) return
        if (s.device.installedNozzles[model] == diameter) return
        val nozzles = s.device.installedNozzles + (model to diameter)
        settings.installedNozzles = nozzles
        store.update { it.copy(device = it.device.copy(installedNozzles = nozzles)) }
    }

    fun setFilamentTiles(on: Boolean) {
        settings.filamentTiles = on
        store.update { it.copy(device = it.device.copy(filamentTiles = on)) }
    }

    fun setMatchNozzle(on: Boolean) {
        settings.matchNozzle = on
        store.update { it.copy(device = it.device.copy(matchNozzle = on)) }
    }

    /** Plate types shown in the pickers and the default of plates without their own ("" = the printer's). */
    fun setPlateTypes(hidden: Set<String>, preferred: String) = store.launch {
        settings.hiddenBedTypes = hidden
        settings.preferredBedType = preferred
        val default = engine.setDefaultBedType(preferred)
        store.update { s -> s.copy(device = s.device.copy(hiddenBedTypes = hidden, preferredBedType = preferred, setup = s.device.setup?.copy(defaultBedType = default))) }
    }

    /** Makes [bedType] the default of plates without their own type (and keeps it shown in the pickers). */
    suspend fun rememberBedType(bedType: String) {
        if (bedType == settings.preferredBedType) return
        val hidden = store.value.device.hiddenBedTypes - bedType
        settings.preferredBedType = bedType
        settings.hiddenBedTypes = hidden
        val default = engine.setDefaultBedType(bedType)
        store.update { s -> s.copy(device = s.device.copy(hiddenBedTypes = hidden, preferredBedType = bedType, setup = s.device.setup?.copy(defaultBedType = default))) }
    }

    /** Pins a process option to the main view, or unpins it. */
    fun togglePinned(key: String) {
        val now = store.value.device.pinnedSettings.let { if (key in it) it - key else it + key }
        settings.pinnedSettings = now
        store.update { it.copy(device = it.device.copy(pinnedSettings = now)) }
    }

    fun setHiddenFilamentVendors(vendors: Set<String>) {
        settings.hiddenFilamentVendors = vendors
        store.update { it.copy(device = it.device.copy(hiddenFilamentVendors = vendors)) }
    }

    /** Reloads all presets and selects a printer: a newly added one, the last used, or any 0.4 mm one. */
    suspend fun reloadPresets(prefer: Set<String>) {
        store.update { it.copy(chrome = it.chrome.copy(busy = store.str(R.string.loading_profiles))) }
        val printers = engine.loadPresets()
        store.update { it.copy(device = it.device.copy(printers = printers), chrome = it.chrome.copy(busy = null)) }
        val visible = store.value.device.visiblePrinters
        val printer = visible.filter { it.system && it.key in prefer }.minByOrNull { abs(it.nozzle - 0.4) }
            ?: visible.firstOrNull { it.name == settings.lastPrinter }
            ?: visible.firstOrNull { it.system && abs(it.nozzle - 0.4) < 1e-3 }
            ?: visible.firstOrNull()
        val before = store.value.device
        if (printer == null) return
        if (printer.name != before.printer) return selectPrinterNow(printer.name)
        // The printer in use, with new profiles: the user's presets and unsaved edits stay.
        selectPrinterNow(printer.name, before.print, before.filaments)
        store.update { it.copy(device = it.device.withEditsOf(before)) }
        // The filament too: the values read above are those of slot 1, not of the slot in the editor.
        refreshPresetValues(listOf(PresetType.PRINT, PresetType.FILAMENT))
    }

    fun selectPrinter(name: String) {
        // The printer in use picked again in the list: selecting it anew would drop every unsaved edit and slice for nothing.
        if (!store.value.device.isOtherPrinter(name)) return
        store.launch(store.str(R.string.selecting_printer)) { selectPrinterNow(name) }
    }

    /**
     * Activates printer [name] with [print] and [filaments] if given, else the ones last used with it. If these are fewer slots than
     * now, the extra ones are removed from the scene too ([removeFilamentsNow]), unless [keepNumbers]: the scene is a project's just loaded.
     */
    suspend fun selectPrinterNow(name: String, print: String? = null, filaments: List<FilamentSlot>? = null, keepNumbers: Boolean = false) {
        engine.setDefaultBedType(settings.preferredBedType)
        engine.setAllowMixedTemperatures(settings.allowMixedTemps)
        val setup = engine.selectPrinter(name)
        settings.lastPrinter = name
        // A user printer preset shares the connection and loaded filaments of the system preset it inherits.
        // One without a system parent (detached, or made where its parent isn't installed) falls back to the
        // system preset of the same printer model and nozzle, else it would lose them.
        val info = store.value.device.printers.firstOrNull { it.name == name }
        val base = info?.base?.ifEmpty { null }
            ?: info?.takeIf { !it.system && it.model.isNotEmpty() }?.let { u ->
                store.value.device.printers.firstOrNull { it.system && it.model == u.model && abs(it.nozzle - u.nozzle) < 1e-3 }?.name
            }.orEmpty()
        settings.setPrinterBase(name, base)
        val p = print?.takeIf { n -> setup.prints.any { it.name == n } }
            ?: (settings.lastPrint(name) ?: base.takeIf { it.isNotEmpty() }?.let(settings::lastPrint))?.takeIf { n -> setup.prints.any { it.name == n } }
            ?: setup.defaultPrint
        // A project (the restored session too) has no AMS tray sources: a slot that still holds the preset the
        // last sync left in it keeps that tray, so picks made right after a restart stick to it. Its surface look too
        // (3MF files don't carry it).
        val saved = settings.lastFilaments(name)
        val given = filaments?.mapIndexed { i, f ->
            val same = saved.getOrNull(i)?.takeIf { it.preset == f.preset }
            f.copy(source = f.source ?: same?.source, look = f.look ?: same?.look, overrides = Mix.carry(f, same))
        }
        val fils = withColors((given ?: saved).map { it.availableIn(setup) }.ifEmpty { listOf(FilamentSlot(setup.defaultFilament)) })
        val extra = if (keepNumbers || store.value.workspace.scene.isEmpty) emptyList() else store.value.device.filaments.slotsPast(fils.size, setup)
        store.update {
            it.copy(device = it.device.copy(printer = name, setup = setup, print = p, filaments = fils + extra, activeFilament = 0, overrides = emptyMap()), slicing = it.slicing.copy(results = emptyMap()))
        }
        refreshPresetValues(PresetType.entries)
        device.refreshConnection()
        store.applyScene(engine.scene(), dirty = false)
        // Last, with the new printer's values: an undo brings them back on this printer, and the old one keeps its own list.
        if (extra.isNotEmpty()) removeFilamentsNow(fils.size + extra.size - 1 downTo fils.size)
    }

    /** Reads the option values of the selected presets of [types] and pushes the selection to the engine. */
    suspend fun refreshPresetValues(types: Collection<PresetType>) {
        val device = store.value.device
        val read = types.mapNotNull { type -> device.presetName(type)?.let { type to engine.presetValues(type, it) } }
        // Added to the newest state: another pick may have read other types meanwhile.
        store.update { it.copy(device = it.device.copy(presetValues = it.device.presetValues + read)) }
        syncSelection()
        refreshOptionStates()
        refreshTowers()
    }

    /** Redraws the prime towers if the settings just sent changed them. Not while a tool may hold mesh or paint changes it has not committed. */
    private suspend fun refreshTowers() {
        val tool = store.value.workspace.tool
        if (tool is Tool.Sculpt || tool is Tool.MeshEdit || tool is Tool.Paint) return
        engine.refreshTowers()?.let { store.applyScene(it, dirty = false) }
    }

    /** The slots that the stored flushing volumes are for: the volumes as text, and each slot's preset and colour. */
    private var flushFor: Pair<String, List<String>>? = null

    /** Brings the stored flushing volumes to the slots of now ([flushFollow]); true if that changed them. The engine has the slots already. */
    private suspend fun followFilaments(): Boolean {
        val d = store.value.device
        val stored = d.overrides[PresetType.PRINT]?.get(FLUSH_MATRIX)
        if (stored == null) { flushFor = null; return false }
        val now = d.filaments.map { "${it.preset}\n${it.color}" }
        val volumes = flushValues(stored)
        val made = flushFilaments(volumes, d.value(PresetType.PRINTER, "nozzle_diameter")?.split(',')?.size ?: 1)
        // Volumes not seen before are for the slots they came with; a project's may be fewer, with the user's own slots after its own.
        val was = flushFor?.takeIf { it.first == stored }?.second ?: List(made) { now.getOrNull(it).orEmpty() }
        if (was == now) { flushFor = stored to now; return false }
        val auto = runCatching { engine.flushMatrix() }.getOrNull() ?: return false
        val text = flushFollow(volumes, was, now, auto).joinToString(",") { it.toInt().toString() }
        val edits = store.value.device.overrides[PresetType.PRINT].orEmpty()
        if (edits[FLUSH_MATRIX] != stored) return false
        flushFor = text to now
        if (text == stored) return false
        store.update { it.copy(device = it.device.copy(overrides = it.device.overrides + (PresetType.PRINT to edits + (FLUSH_MATRIX to text)))) }
        return true
    }

    /** Sends the current preset selection and edits to the engine (needed before slicing etc.). */
    suspend fun syncSelection() {
        sendSelection()
        if (followFilaments()) sendSelection()
    }

    private suspend fun sendSelection() {
        val s = store.value
        val print = s.device.print ?: return
        if (s.device.filaments.isEmpty()) return
        val bed = engine.setSelection(print, s.device.filaments, s.device.overrides[PresetType.PRINTER].orEmpty() + s.device.overrides[PresetType.PRINT].orEmpty() +
            app.orcaandroid.ui.settings.desktopFixes { s.device.value(PresetType.PRINT, it) })
        store.update { it.copy(device = it.device.withBed(bed)) }
        if (bed.changed) store.applyScene(engine.scene(), dirty = false)
    }

    /** Greyed-out / hidden options of an object / part / range editor with [settings] (desktop ObjectSettings rules). */
    suspend fun objectOptionStates(settings: Map<String, String>): OptionStates = engine.optionStates(settings)

    private suspend fun refreshOptionStates() {
        runCatching { engine.optionStates() }.onSuccess { st -> store.update { it.copy(device = it.device.copy(optionStates = st)) } }
    }

    fun selectPrint(name: String) = store.launch { selectPrintNow(name) }

    // --- Filament slots ------------------------------------------------------------------------------

    fun setFilament(slot: Int, name: String) = store.launch { setFilamentNow(slot, name) }

    /**
     * A preset picked for a slot an AMS sync filled sticks to that tray ([AppSettings.trayPicks]) while the
     * tray reports the same filament; picking the sync's own choice drops it again.
     */
    private fun rememberTrayPick(slot: FilamentSlot?, name: String) {
        val src = slot?.source ?: return
        val picks = settings.trayPicks
        settings.trayPicks = if (name == src.synced) picks - src.key else picks + (src.key to (src.loaded to name))
    }

    /** [rule] no longer asks, in any project ("Always" in the risky-setting dialog). */
    fun allowDanger(rule: String) {
        settings.dangerAllowed = settings.dangerAllowed + rule
        store.update { it.copy(device = it.device.copy(dangerAllowed = settings.dangerAllowed)) }
    }

    fun resetDangerAllowed() {
        settings.dangerAllowed = emptySet()
        store.update { it.copy(device = it.device.copy(dangerAllowed = emptySet())) }
    }

    fun setExpertSettings(on: Boolean) {
        settings.expertSettings = on
        store.update { it.copy(device = it.device.copy(expertSettings = on)) }
    }

    fun setAllowMixedTemps(on: Boolean) = store.launch {
        settings.allowMixedTemps = on
        engine.setAllowMixedTemperatures(on)
        store.update { it.copy(device = it.device.copy(allowMixedTemps = on)) }
    }

    fun setPreferMyFilaments(on: Boolean) {
        settings.preferMyFilaments = on
        store.update { it.copy(device = it.device.copy(preferMyFilaments = on)) }
    }
    fun addFilament() = updateFilaments { list -> list + FilamentSlot(list.last().preset, nextColor(list.size)) }
    /** Sets the number of filament slots: new ones copy the last preset with the next colour, extra ones go from the end (at least one stays). */
    suspend fun setFilamentCountNow(count: Int) {
        val size = store.value.device.filaments.size
        val c = count.coerceAtLeast(1)
        if (c < size) removeFilamentsNow(size - 1 downTo c)
        else updateFilamentsNow { list -> list + (list.size until c).map { FilamentSlot(list.last().preset, nextColor(it)) } }
    }
    suspend fun removeFilamentNow(slot: Int) = removeFilamentsNow(slot..slot)
    fun removeFilament(slot: Int): Job {
        val asked = store.value.device
        return store.edit {
            store.afterEarlierEdits()
            // Another removal may have waited behind a slice: by now the slot has another number, or is gone (a second tap).
            val d = store.value.device
            if (asked.removedSlots == null && d.filaments.size != asked.filaments.size) return@edit
            val now = (d.filamentNow(slot + 1, asked.removedSlots) ?: return@edit) - 1
            if (d.filaments.getOrNull(now)?.preset == asked.filaments.getOrNull(slot)?.preset) removeFilamentNow(now)
        }
    }

    /** Waits for a render on its way to the plate: it would bring the old filament numbers back. Set by the view model, which owns the builder. */
    var beforeSlotsGo: (suspend () -> Unit)? = null

    /**
     * Removes filament slots one after the other, in the order of [slots], as one undo step. The engine moves the filament numbers
     * of the scene; the slots themselves follow with its scene ([withRemovedSlots]), as they do on an undo or redo.
     */
    private suspend fun removeFilamentsNow(slots: Iterable<Int>) {
        if (store.value.device.printer == null) return
        beforeSlotsGo?.invoke()
        // The designs below go by object number.
        store.afterEarlierEdits()
        val (state, ids) = store.value.removing(slots)
        if (ids.isEmpty()) return
        // First, so that the removal is known whichever scene brings it.
        store.update { it.copy(device = it.device.copy(slotRemovals = it.device.slotRemovals + state.device.slotRemovals)) }
        val gone = ids.map { state.device.slotRemovals.getValue(it).slot }
        val scene = store.value.workspace.scene
        store.applyScene(engine.removeFilaments(gone, ids, state.device.filaments.size, scene.designsWithout(gone)))
        store.slotsJob?.join()
    }

    /** After slots went or came back: the settings and the engine get the new list. */
    suspend fun slotsChanged() {
        settings.setLastFilaments(store.value.device.printer ?: return, store.value.device.filaments)
        refreshPresetValues(listOf(PresetType.FILAMENT))
    }
    fun setFilamentColor(slot: Int, color: String) = store.launch { setFilamentColorNow(slot, color) }
    /** [setFilamentColor], waiting until the engine has the colour (the next slice or save reads it from there). */
    suspend fun setFilamentColorNow(slot: Int, color: String) = updateFilamentsNow { list -> list.mapIndexed { i, f -> if (i == slot) f.copy(color = color) else f } }
    fun setFilamentLook(slot: Int, look: String?) = updateFilaments { list -> list.mapIndexed { i, f -> if (i == slot) f.copy(look = look) else f } }

    /** Makes [slot] a mix of the given (1-based slot, share) parts, or a plain filament again when [parts] is null. */
    fun setMix(slot: Int, parts: List<Pair<Int, Float>>?, sublayers: Boolean) = store.launch { setMixNow(slot, parts, sublayers) }

    /** The "+ Mix" button: a new virtual slot (preset of the first part) that mixes the given (1-based slot, share) parts. */
    fun addMix(parts: List<Pair<Int, Float>>, sublayers: Boolean) = store.launch {
        val slot = store.value.device.filaments.size
        updateFilamentsNow { list -> list + FilamentSlot(list.getOrElse(parts.first().first - 1) { list.last() }.preset, nextColor(list.size)) }
        setMixNow(slot, parts, sublayers)
    }

    private suspend fun setMixNow(slot: Int, parts: List<Pair<Int, Float>>?, sublayers: Boolean) {
        if (parts != null) {
            val colors = parts.map { (c, _) -> store.value.device.filaments.getOrNull(c - 1)?.color }
            updateFilamentsNow { list -> list.mapIndexed { i, f -> if (i == slot) f.copy(color = Mix.blend(colors, parts.map { it.second })) else f } }
        }
        editOverridesNow(PresetType.FILAMENT, slot) { cur -> if (parts == null) cur - Mix.KEYS else cur.withMix(parts) }
        store.value.device.printer?.let { settings.setLastFilaments(it, store.value.device.filaments) }
        if (parts != null) editOverridesNow(PresetType.PRINT, slot) { it + ("enable_mixed_color_sublayer" to if (sublayers) "1" else "0") }
    }

    fun setActiveFilament(slot: Int) = store.launch { setActiveFilamentNow(slot) }

    private fun updateFilaments(transform: (List<FilamentSlot>) -> List<FilamentSlot>) = store.launch { updateFilamentsNow(transform) }

    private suspend fun updateFilamentsNow(transform: (List<FilamentSlot>) -> List<FilamentSlot>) {
        val s = store.value
        val list = transform(s.device.filaments)
        settings.setLastFilaments(s.device.printer ?: return, list)
        store.update { it.withFilaments(list) }
        refreshPresetValues(listOf(PresetType.FILAMENT))
    }

    private fun nextColor(i: Int) = SLOT_COLORS[i % SLOT_COLORS.size]

    /**
     * Sets the filament slots to what the connected Bambu printer has loaded (AMS slots, then the
     * external spool), picking presets like the desktop's filament sync (PresetBundle::sync_ams_list).
     */
    fun syncFilamentsFromPrinter() = store.launch(store.str(R.string.syncing_filaments)) {
        val trays = device.loadedFilaments()
        if (trays.isEmpty()) {
            store.toast(store.str(R.string.sync_filaments_none))
            return@launch
        }
        val (slots, unknown) = engine.syncFilaments(trays.map { t ->
            mapOf("filament_id" to t.filamentId, "filament_type" to t.type, "color" to t.color, "colors" to t.colors,
                "color_type" to t.colorType, "ams_id" to t.amsId, "slot_id" to t.slotId, "name" to t.name)
        }, store.value.device.filaments)
        if (slots.isEmpty()) {
            store.toast(store.str(R.string.sync_filaments_none))
            return@launch
        }
        val synced = syncedSlots(slots, trays, store.value.device.connection?.serial.orEmpty(), settings.trayPicks,
            store.value.device.setup?.filaments.orEmpty().associate { it.name to it.type }, settings.preferMyFilaments)
        settings.trayPicks = synced.picks
        // Slots the printer has no filament for go from the scene too, as on the desktop (Plater::on_filament_count_change).
        val size = store.value.device.filaments.size
        if (synced.slots.size < size) removeFilamentsNow(size - 1 downTo synced.slots.size)
        updateFilamentsNow { withColors(synced.slots) }
        store.toast(store.plural(R.plurals.sync_filaments_done, slots.size, slots.size) +
            synced.replaced.joinToString("") { "\n" + store.str(R.string.sync_pick_replaced, it) } +
            unknown.joinToString("") { (tray, why) -> "\n$tray: $why" })
    }

    /**
     * Loads the presets saved in the signed-in Bambu account, like the desktop's cloud sync, as
     * user presets. Newer cloud versions replace local copies; presets made only in the app stay.
     */
    fun syncCloudPresets() = store.launch(store.str(R.string.syncing_cloud_presets)) {
        val version = engine.vendorVersion("BBL")
        loadCloudPresets(R.plurals.cloud_presets_synced) { BambuAccount.cloudPresets(store.app, version) }
    }

    /** The same for the presets synced to the signed-in Orca Cloud account (pull only). */
    fun syncOrcaCloudPresets() = store.launch(store.str(R.string.syncing_orca_cloud_presets)) {
        loadCloudPresets(R.plurals.orca_cloud_presets_synced) { app.orcaandroid.net.OrcaCloud.cloudPresets(store.app) }
    }

    /**
     * Uploads new and changed user presets to Orca Cloud, like the desktop's sync thread
     * (GUI_App::sync_preset). An update carries the cloud version it was based on; if the cloud has
     * a newer one (409) the preset is left as it is and reported. Deletions are never uploaded.
     */
    fun uploadOrcaCloudPresets() = store.launch(store.str(R.string.uploading_orca_cloud_presets)) {
        val user = withContext(Dispatchers.IO) { app.orcaandroid.net.OrcaCloud.user(store.app) }
            ?: throw OrcaException(store.str(R.string.orca_cloud_sign_in_first))
        val uploads = engine.cloudUploads(user.id)
        var done = 0
        val conflicts = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (i in 0 until uploads.length()) {
            val p = uploads.getJSONObject(i)
            val type = p.getString("type")
            val name = p.getString("name")
            val settingId = p.optString("setting_id")
            val values = p.getJSONObject("values")
            val create = settingId.isEmpty() || p.optString("sync_info") == "create"
            // The desktop drops a setting_id that is only the parent's (base_id) instead of uploading.
            if (!create && values.optString("base_id") == settingId) {
                engine.markUploaded(type, name, "", "", 0)
                continue
            }
            val content = org.json.JSONObject()
            for (key in values.keys()) if (key != "updated_time") content.put(key, values.get(key))
            content.put("name", name)
            val id = if (create) app.orcaandroid.net.OrcaCloud.settingId(name, user.id) else settingId
            val result = withContext(Dispatchers.IO) {
                app.orcaandroid.net.OrcaCloud.pushPreset(store.app, id, name, content, if (create) null else values.optString("updated_time"))
            }
            when (result.http) {
                200 -> { engine.markUploaded(type, name, id, "", result.updatedTime); done++ }
                409 -> conflicts += name
                413 -> { engine.markUploaded(type, name, settingId, "will_not_sync", 0); failed += "$name (> 1 MB)" }
                else -> failed += "$name (HTTP ${result.http})"
            }
        }
        store.toast(buildString {
            append(store.plural(R.plurals.orca_cloud_presets_uploaded, done, done))
            if (conflicts.isNotEmpty()) append('\n').append(store.str(R.string.orca_cloud_upload_conflicts, conflicts.joinToString()))
            if (failed.isNotEmpty()) append("\n✗ ").append(failed.joinToString())
        })
    }

    /** Takes over the current printer's reread [setup] after presets came in from outside: they may have replaced or removed selected ones, so old slices go too. */
    suspend fun adoptSetup(setup: PrinterSetup) {
        store.update { it.copy(device = it.device.withSetup(setup), slicing = it.slicing.copy(results = emptyMap())) }
        refreshPresetValues(PresetType.entries)
        // The bed may have changed with them: plate places, moved objects and the strips a nozzle cannot reach come with the scene.
        store.applyScene(engine.scene(), dirty = false)
    }

    private suspend fun loadCloudPresets(doneMessage: Int, fetch: () -> org.json.JSONObject) {
        val presets = withContext(Dispatchers.IO) { fetch() }
        val (count, printers) = engine.loadCloudPresets(presets)
        store.update { it.copy(device = it.device.copy(printers = printers)) }
        val current = store.value.device.printer
        if (current != null && printers.any { it.name == current }) {
            adoptSetup(engine.selectPrinter(current))
        } else {
            store.value.device.visiblePrinters.firstOrNull()?.let { selectPrinterNow(it.name) }
        }
        store.toast(store.plural(doneMessage, count, count))
    }

    // --- Settings editor -----------------------------------------------------------------------------

    fun openEditor(target: EditorTarget) = store.launch {
        if (target is EditorTarget.Preset && target.type == PresetType.FILAMENT) refreshPresetValues(listOf(PresetType.FILAMENT))
        store.update { it.copy(chrome = it.chrome.copy(editor = target)) }
    }

    /** Back from a comparison returns to the preset it was opened from; everything else closes the editor. */
    fun closeEditor() = store.update { s ->
        val e = s.chrome.editor
        s.copy(chrome = s.chrome.copy(editor = if (e is EditorTarget.Compare) EditorTarget.Preset(e.type) else null))
    }

    suspend fun optionDefs(type: PresetType): List<OptionDef> = engine.optionDefs(type)

    suspend fun presetValuesOf(type: PresetType, name: String): Map<String, String> = engine.presetValues(type, name)

    /** Desktop settings layout (pages and groups) of a preset type. */
    fun settingsLayout(type: PresetType): List<SettingsPage> {
        val json = store.app.assets.open("settings_layout.json").bufferedReader().use { it.readText() }
        return JSONObject(json).getJSONArray(type.id).map { p ->
            val page = p as JSONObject
            SettingsPage(page.getString("page"), page.getJSONArray("groups").map { g ->
                val group = g as JSONObject
                val rows = group.optJSONObject("lines")
                SettingsGroup(group.getString("group"), group.getJSONArray("options").map { it as String },
                    rows?.keys()?.asSequence()?.associateWith { rows.getString(it) }.orEmpty())
            })
        }
    }

    /**
     * Sets an option; setting it back to the preset's value drops the edit. [slot]: the filament slot it is for, the one in
     * the settings editor unless given (a value typed there may arrive when another one was picked).
     */
    fun setOption(type: PresetType, key: String, value: String, slot: Int = store.value.device.activeFilament) = store.launch {
        val d = store.value.device
        val preset = if (type != PresetType.FILAMENT || slot == d.activeFilament) d.presetValues[type]
            else d.filaments.getOrNull(slot)?.let { engine.presetValues(type, it.preset) }
        editOverridesNow(type, slot) { current ->
            withCoupled(type, key, if (preset?.get(key) == value) current - key else current + (key to value))
        }
    }

    fun resetOption(type: PresetType, key: String) = editOverrides(type) { withCoupled(type, key, it - key) }

    /** [edits] of [type] with what the desktop's tab sets along when option [key] changes. */
    private fun withCoupled(type: PresetType, key: String, edits: Map<String, String>) = when (type) {
        PresetType.PRINTER -> app.orcaandroid.ui.settings.withParallelHeadsArea(setOf(key), edits, store.value.device.presetValues[type].orEmpty())
        PresetType.FILAMENT -> app.orcaandroid.ui.settings.withPelletDiameter(setOf(key), edits)
        PresetType.PRINT -> edits
    }

    /**
     * Drops the edits of [type]'s preset; a mixed slot stays mixed, and the project keeps its flushing volumes. Undo in the
     * message brings them back while that preset is still picked; what was edited since then stays.
     */
    fun resetAll(type: PresetType) {
        val slot = store.value.device.activeFilament
        fun picked() = store.value.device.let { d -> if (type == PresetType.FILAMENT) d.filaments.getOrNull(slot)?.preset else d.presetName(type) }
        val preset = picked()
        var dropped = emptyMap<String, String>()
        store.launch {
            editOverridesNow(type, slot) { edits ->
                val kept = edits.filterKeys { it in Mix.KEYS || it in FLUSH_KEYS }
                dropped = edits - kept.keys
                kept
            }
        }
        store.toast(store.str(R.string.changes_reset), MessageAction(store.str(R.string.undo)) {
            if (picked() == preset) store.launch { editOverridesNow(type, slot) { dropped + it } }
        })
    }

    /** Applies [edit] to the edits of [type] (filament: of the active slot) and syncs the engine. */
    private fun editOverrides(type: PresetType, edit: (Map<String, String>) -> Map<String, String>) = store.launch {
        editOverridesNow(type, store.value.device.activeFilament, edit)
    }

    /** [editOverrides] for filament slot [slot], waiting until the engine has the new edits. */
    suspend fun editOverridesNow(type: PresetType, slot: Int, edit: (Map<String, String>) -> Map<String, String>) {
        store.update { it.withOverrides(type, slot, edit) }
        syncSelection()
        refreshOptionStates()
        refreshTowers()
    }

    /** Shows filament slot [slot] in the settings editor (its values become [AppState.presetValues]). */
    suspend fun setActiveFilamentNow(slot: Int) {
        store.update { it.copy(device = it.device.copy(activeFilament = slot.coerceIn(0, it.device.filaments.size - 1))) }
        refreshPresetValues(listOf(PresetType.FILAMENT))
    }

    /** Selects process preset [name] (its unsaved edits are dropped). */
    suspend fun selectPrintNow(name: String) {
        settings.setLastPrint(store.value.device.printer ?: return, name)
        store.update { it.withPrint(name) }
        refreshPresetValues(listOf(PresetType.PRINT))
    }

    /** Puts filament preset [name] in slot [slot] (its unsaved edits are dropped). */
    suspend fun setFilamentNow(slot: Int, name: String) = setFilamentsNow(setOf(slot), name)

    /** Bulk edit: the same preset for all [slots] in one update. */
    fun setFilaments(slots: Set<Int>, name: String) = store.launch { setFilamentsNow(slots, name) }

    private suspend fun setFilamentsNow(slots: Set<Int>, name: String) {
        val s = store.value
        slots.forEach { rememberTrayPick(s.device.filaments.getOrNull(it), name) }
        // A user filament with its own colour recolours the slot, as on the desktop.
        val own = s.device.setup?.filaments?.firstOrNull { it.name == name }?.color?.ifEmpty { null }
        val list = s.device.filaments.mapIndexed { i, f -> if (i in slots) FilamentSlot(name, own ?: f.color, source = f.source) else f }
        settings.setLastFilaments(s.device.printer ?: return, list)
        store.update { it.withFilaments(list) }
        refreshPresetValues(listOf(PresetType.FILAMENT))
    }

    fun savePresetAs(type: PresetType, name: String) = store.launch(store.str(R.string.saving_preset)) { savePresetNow(type, name) }

    /**
     * Whether saving as [name] would replace another preset of the user's. Asks the engine, whose list also has the presets
     * made for other printers; the ones here don't. A system preset is refused by the engine itself.
     */
    suspend fun replacesPreset(type: PresetType, name: String): Boolean {
        val d = store.value.device
        if (name == d.presetName(type)) return false
        val system = when (type) {
            PresetType.PRINTER -> d.printers.any { it.name == name && it.system }
            PresetType.PRINT -> d.setup?.prints.orEmpty().any { it.name == name && it.system }
            PresetType.FILAMENT -> d.setup?.filaments.orEmpty().any { it.name == name && it.system }
        }
        return !system && try { engine.presetValues(type, name); true } catch (e: OrcaException) { false }
    }

    /** Saves the selected preset of [type] (filament: the active slot's) with its edits as user preset [name] and selects it. */
    suspend fun savePresetNow(type: PresetType, name: String) {
        val s = store.value
        val base = s.device.presetName(type) ?: return
        val newName = name.trim()
        // The mix belongs to the slot and the flushing volumes to the project, not to the preset.
        val setup = engine.savePreset(type, base, newName, s.device.overridesOf(type) - Mix.KEYS - FLUSH_KEYS)
        when (type) {
            PresetType.PRINTER -> {
                val printers = engine.printerList()
                store.update { it.copy(device = it.device.copy(printers = printers, overrides = it.device.overrides - type)) }
                selectPrinterNow(newName, s.device.print, s.device.filaments)
                // Switching printers drops the process edits; here only the printer's name changed, so they stay (synced below).
                val print = s.device.overrides[PresetType.PRINT].orEmpty()
                if (print.isNotEmpty()) store.update {
                    if (it.device.print == s.device.print) it.copy(device = it.device.copy(overrides = it.device.overrides + (PresetType.PRINT to print))) else it
                }
            }
            PresetType.PRINT -> {
                s.device.printer?.let { settings.setLastPrint(it, newName) }
                store.update { it.copy(device = it.device.copy(setup = setup, print = newName).withoutPrintEdits()) }
            }
            PresetType.FILAMENT -> {
                store.update {
                    it.copy(device = it.device.copy(setup = setup, filaments = it.device.filaments.mapIndexed { i, f -> if (i == it.device.activeFilament) f.savedAs(newName) else f }))
                }
                // Another slot that uses the overwritten preset prints with the new values: its slice is old.
                if (s.device.filaments.withIndex().any { (i, f) -> i != s.device.activeFilament && f.preset == newName }) store.dropResults()
                // Saving counts as picking it for the slot's AMS tray.
                rememberTrayPick(s.device.filaments.getOrNull(s.device.activeFilament), newName)
                s.device.printer?.let { settings.setLastFilaments(it, store.value.device.filaments) }
            }
        }
        refreshPresetValues(listOf(type))
    }

    fun deleteSelectedPreset(type: PresetType) = store.launch(store.str(R.string.deleting_preset)) {
        val name = store.value.device.presetName(type) ?: return@launch
        val setup = engine.deletePreset(type, name)
        // Another preset takes its place: a slice made with the deleted one is old.
        store.update { it.copy(slicing = it.slicing.copy(results = emptyMap())) }
        when (type) {
            PresetType.PRINTER -> {
                val printers = engine.printerList()
                store.update { it.copy(device = it.device.copy(printers = printers)) }
                store.value.device.visiblePrinters.firstOrNull()?.let { selectPrinterNow(it.name) }
            }
            PresetType.PRINT -> store.update { it.copy(device = it.device.copy(setup = setup, print = setup.defaultPrint).withoutPrintEdits()) }
            PresetType.FILAMENT -> {
                store.update { it.copy(device = it.device.copy(setup = setup, filaments = it.device.filaments.withoutPreset(name, setup.defaultFilament))) }
                store.value.device.printer?.let { settings.setLastFilaments(it, store.value.device.filaments) }
            }
        }
        refreshPresetValues(listOf(type))
    }

    /** Deletes user preset [name] of [type] that isn't selected anywhere (the selected one: [deleteSelectedPreset]). */
    suspend fun deleteUnusedPresetNow(type: PresetType, name: String) {
        val setup = engine.deletePreset(type, name)
        if (type == PresetType.PRINTER) {
            val printers = engine.printerList()
            store.update { it.copy(device = it.device.copy(printers = printers)) }
        } else {
            store.update { it.copy(device = it.device.copy(setup = setup)) }
        }
        syncSelection()
    }

    fun isUserPreset(type: PresetType): Boolean {
        val s = store.value
        val name = s.device.presetName(type) ?: return false
        return when (type) {
            PresetType.PRINTER -> s.device.printers.any { it.name == name && !it.system }
            PresetType.PRINT -> s.device.setup?.prints?.any { it.name == name && !it.system } == true
            PresetType.FILAMENT -> s.device.setup?.filaments?.any { it.name == name && !it.system } == true
        }
    }

    fun importPresets(uris: List<Uri>) = store.launch(store.str(R.string.importing_presets)) {
        val files = resources.importFiles(uris, "presets").map { it.path }
        val (printers, setup) = engine.importPresets(files)
        store.update { it.copy(device = it.device.copy(printers = printers)) }
        adoptSetup(setup) // an imported preset replaces a user preset of the same name, also a selected one
        store.toast(store.app.resources.getQuantityString(R.plurals.presets_imported, files.size, files.size))
    }

    fun exportPreset(type: PresetType, target: Uri) = store.launch {
        saveInto(store.app.contentResolver, target) {
            // Two statements: a return out of saveInto from inside the call crashes the Kotlin compiler.
            val name = store.value.device.presetName(type) ?: return@launch
            val path = engine.presetFile(type, name)
            withContext(Dispatchers.IO) {
                store.app.contentResolver.openOutputStream(target, "wt")!!.use { out -> File(path).inputStream().use { it.copyTo(out) } }
            }
        }
        store.toast(store.str(R.string.preset_exported))
    }

    // --- Backup ----------------------------------------------------------------------------------------

    /** Writes the encrypted backup (settings, connections, user presets, Bambu login) to [target]. */
    fun exportBackup(target: Uri, passphrase: CharArray) = store.launch(store.str(R.string.backup_working)) {
        try {
            saveInto(store.app.contentResolver, target) {
                withContext(Dispatchers.IO) {
                    store.app.contentResolver.openOutputStream(target, "wt")!!.use { AppBackup.export(store.app, it, passphrase) }
                }
            }
        } finally {
            passphrase.fill(' ')
        }
        store.toast(store.str(R.string.backup_saved))
    }

    /** Restores a backup over the current setup, installs its printers' profiles and restarts the app. */
    fun importBackup(source: Uri, passphrase: CharArray) = store.launch(store.str(R.string.backup_working)) {
        try {
            withContext(Dispatchers.IO) {
                store.app.contentResolver.openInputStream(source)!!.use { AppBackup.import(store.app, it, passphrase) }
            }
        } finally {
            passphrase.fill(' ')
        }
        val keys = settings.selectedPrinters
        resources.setInstalledVendors(store.value.device.vendors.filter { v -> v.models.any { m -> m.nozzles.any { printerKey(m.name, it) in keys } } }.map { it.id }.toSet())
        val app = store.app
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Runtime.getRuntime().exit(0)
    }

    // --- Profile updates -----------------------------------------------------------------------------

    fun checkProfileUpdates() = store.launch(store.str(R.string.checking_updates)) {
        val updates = resources.checkProfileUpdates()
        settings.lastProfileCheck = System.currentTimeMillis()
        store.update { it.copy(device = it.device.copy(profileUpdates = updates)) }
        if (updates.isEmpty()) store.toast(store.str(R.string.profiles_up_to_date))
    }

    /** At most once a day, quietly in the background: found updates show as a chip on Prepare. */
    fun autoCheckProfileUpdates() {
        val now = System.currentTimeMillis()
        if (now - settings.lastProfileCheck < 24 * 3600_000L) return
        store.container.appScope.launch {
            val updates = runCatching { resources.checkProfileUpdates() }.getOrNull() ?: return@launch
            settings.lastProfileCheck = now
            store.update { it.copy(device = it.device.copy(profileUpdates = updates)) }
        }
    }

    /** Installs the found updates in the background; the app stays usable meanwhile. */
    fun installProfileUpdates() {
        if (store.value.device.profileUpdateProgress != null) return
        // Set at once, not after the first downloads: a second tap would start another update in the same folder.
        val first = store.value.device.profileUpdates.orEmpty().firstOrNull()?.vendor.orEmpty()
        store.update { it.copy(device = it.device.copy(profileUpdateProgress = store.str(R.string.updating_vendor, first, 0, 0))) }
        store.launch {
            try {
                for (u in store.value.device.profileUpdates.orEmpty()) {
                    resources.updateVendor(u.vendor) { done, total ->
                        store.update { it.copy(device = it.device.copy(profileUpdateProgress = store.str(R.string.updating_vendor, u.vendor, done, total))) }
                    }
                }
            } finally {
                store.update { it.copy(device = it.device.copy(profileUpdateProgress = null)) }
            }
            store.update { it.copy(device = it.device.copy(profileUpdates = null)) }
            reloadPresets(emptySet())
            store.toast(store.str(R.string.profiles_updated))
        }
    }

    companion object {
        private val SLOT_COLORS = listOf("#FF7F27", "#2F7FEF", "#2FBF4F", "#EF3F3F", "#FFFFFF", "#202020", "#FFD700", "#8F3FDF")

        /**
         * Gives every slot an explicit colour, so the plate, the G-code, thumbnails and saved
         * projects all use the colour the app shows (instead of the filament preset's own).
         */
        fun withColors(slots: List<FilamentSlot>): List<FilamentSlot> =
            slots.mapIndexed { i, f -> if (f.color.isNullOrBlank()) f.copy(color = SLOT_COLORS[i % SLOT_COLORS.size]) else f }
    }
}

/** The state after the printer in use was loaded again, with the unsaved edits it had [before]; process edits only while their preset is still selected. */
internal fun DeviceState.withEditsOf(before: DeviceState): DeviceState = copy(
    overrides = before.overrides.filterKeys { it != PresetType.PRINT || print == before.print },
    activeFilament = before.activeFilament.coerceIn(0, (filaments.size - 1).coerceAtLeast(0)),
)

/** The state with the outlines of [shape] in its printer setup; the same state if they are the ones it has. */
internal fun DeviceState.withBed(shape: BedShape): DeviceState {
    val s = setup ?: return this
    if (s.bed.contentEquals(shape.bed) && s.bedExclude.contentEquals(shape.exclude) && s.wrappingExclude.contentEquals(shape.wrappingExclude)) return this
    return copy(setup = s.copy(bed = shape.bed, bedExclude = shape.exclude, wrappingExclude = shape.wrappingExclude))
}

/** Whether picking printer [name] changes the printer; the selected one picked again keeps its presets, unsaved edits and slices. */
internal fun DeviceState.isOtherPrinter(name: String): Boolean = name != printer

/** A new window's state with the printer, presets and unsaved edits of the [closed] one, for [PresetController.reloadPresets] to keep. */
internal fun DeviceState.continuing(closed: DeviceState?): DeviceState =
    if (closed?.printer == null) this
    else copy(printer = closed.printer, print = closed.print, filaments = closed.filaments, activeFilament = closed.activeFilament, overrides = closed.overrides,
        // The engine still has the undo steps.
        slotRemovals = closed.slotRemovals, removedSlots = closed.removedSlots)

/** The state with the same printer's new preset lists; a selected process or filament that is no longer in them becomes the default (a mixed slot stays mixed). */
internal fun DeviceState.withSetup(setup: PrinterSetup): DeviceState {
    val printGone = print != null && setup.prints.none { it.name == print }
    return copy(
        setup = setup,
        print = if (printGone) setup.defaultPrint else print,
        overrides = if (printGone) overrides - PresetType.PRINT else overrides,
        filaments = filaments.map { it.availableIn(setup) },
    )
}

/**
 * The slot, with the default filament if its preset is not among [setup]'s (deleted, or not for this printer). It is never
 * dropped: objects, painted colours and mixes name slots by their number.
 */
internal fun FilamentSlot.availableIn(setup: PrinterSetup): FilamentSlot =
    if (setup.filaments.any { it.name == preset }) this else FilamentSlot(setup.defaultFilament, color, overrides.mixOnly(), source)

/** The slots after filament preset [name] was deleted: every slot that used it (not only the active one) gets [fallback]; a mixed one stays mixed. */
internal fun List<FilamentSlot>.withoutPreset(name: String, fallback: String): List<FilamentSlot> =
    map { f -> if (f.preset == name) FilamentSlot(fallback, f.color, f.overrides.mixOnly(), f.source) else f }

/** Of a slot's edits only the mix recipe, which is the slot's own and no preset option. */
internal fun Map<String, String>.mixOnly(): Map<String, String> = filterKeys { it in Mix.KEYS }

/** The slot after its preset was saved with the slot's edits as [name]: colour, look, tray and mix are the slot's and stay. */
internal fun FilamentSlot.savedAs(name: String): FilamentSlot = copy(preset = name, overrides = overrides.mixOnly())

/** The per-slot options of a mix of the given (1-based slot, share) [parts]. */
private fun mixRecipe(parts: List<Pair<Int, Float>>) = mapOf(
    Mix.IS_MIXED to "1",
    Mix.COMPONENTS to parts.joinToString(",") { it.first.toString() },
    Mix.RATIOS to parts.joinToString(",") { "%.3f".format(java.util.Locale.ROOT, it.second) },
)

/** A slot's edits with the mix of [parts]. A gradient goes with the mix it was made for: other parts or shares are a plain mix. */
internal fun Map<String, String>.withMix(parts: List<Pair<Int, Float>>): Map<String, String> {
    val recipe = mixRecipe(parts)
    val same = recipe == mixRecipe(Mix.parts(FilamentSlot("", overrides = this)))
    return (if (same) this else this - Mix.GRADIENT_KEYS) + recipe
}

/** The slot with the parts of its mix renumbered by [number]; two that become the same one are one part, and one part alone is no mix. */
internal fun FilamentSlot.withMixParts(number: (Int) -> Int): FilamentSlot {
    val parts = Mix.parts(this)
    val now = parts.groupBy({ number(it.first) }, { it.second }).map { (c, shares) -> c to shares.sum() }
    return when {
        now == parts -> this
        now.size < 2 -> copy(overrides = overrides - Mix.KEYS)
        else -> copy(overrides = (if (now.size == parts.size) overrides else overrides - Mix.GRADIENT_KEYS) + mixRecipe(now))
    }
}

/**
 * The slots without [slot]. A mix names its parts by slot number, so the numbers above it move down, as on the desktop
 * (src-orca src/libslic3r/FilamentMixer.cpp, remap_mixed_components_on_delete). A mix that used the removed slot keeps its
 * other parts; with one part left it is a plain filament again (the desktop marks it broken and won't slice; here it would print
 * as a filament that isn't loaded).
 */
internal fun List<FilamentSlot>.withoutSlot(slot: Int): List<FilamentSlot> {
    if (size <= 1 || slot !in indices) return this
    val number = slot + 1
    return filterIndexed { i, _ -> i != slot }.map { f ->
        val parts = Mix.parts(f)
        val left = parts.filter { it.first != number }
        val moved = left.map { (c, share) -> (if (c > number) c - 1 else c) to share }
        when {
            moved == parts -> f
            left.size == parts.size -> f.copy(overrides = f.overrides + (Mix.COMPONENTS to moved.joinToString(",") { it.first.toString() }))
            left.size < 2 -> f.copy(overrides = f.overrides - Mix.KEYS)
            else -> {
                val total = moved.sumOf { it.second.toDouble() }.toFloat()
                val shares = moved.map { (c, share) -> c to if (total > 0f) share / total else 1f / moved.size }
                f.copy(color = Mix.blend(left.map { (c, _) -> getOrNull(c - 1)?.color }, shares.map { it.second }), overrides = f.overrides - Mix.GRADIENT_KEYS + mixRecipe(shares))
            }
        }
    }
}

/** Process options that name a filament slot by its number, 0 = none (Plater::on_filaments_delete, and feature_filament_keys in FilamentMixer.hpp). */
internal val FILAMENT_NUMBER_KEYS = listOf("support_filament", "support_interface_filament", "brim_filament_id", "wipe_tower_filament",
    "outer_wall_filament_id", "inner_wall_filament_id", "sparse_infill_filament_id", "internal_solid_filament_id",
    "top_surface_filament_id", "bottom_surface_filament_id")

internal const val FLUSH_VOLUMES = "flush_volumes_matrix"

/**
 * Flushing volumes [stored] for [count] filaments (one block of from x to per nozzle) without filament [slot], as the desktop's
 * resize_flush_volumes_matrix (src-orca src/libslic3r/PrintConfig.cpp:12759); null when nothing is left to
 * flush between, or they are not for [count] filaments.
 */
internal fun flushWithoutSlot(stored: String, count: Int, slot: Int): String? {
    val cells = stored.split(',')
    if (count <= 2 || cells.size % (count * count) != 0) return null
    return cells.filterIndexed { i, _ -> i % count != slot && i / count % count != slot }.joinToString(",")
}

/** The state without filament slot [slot] (the last one stays): mixes, flushing volumes and process options that name a slot by its number follow. */
internal fun UiState.withoutFilament(slot: Int): UiState {
    val count = device.filaments.size
    if (count <= 1 || slot !in 0 until count) return this
    val preset = device.presetValues[PresetType.PRINT].orEmpty()
    val active = if (device.activeFilament > slot) device.activeFilament - 1 else device.activeFilament
    return withFilaments(device.filaments.withoutSlot(slot)).let { it.copy(device = it.device.copy(activeFilament = active.coerceAtMost(count - 2))) }
        .withOverrides(PresetType.PRINT, 0) { numbersWithout(slot, count, it, preset) }
}

/** The process [edits] over [preset] after slot [slot] of [count] went. */
internal fun numbersWithout(slot: Int, count: Int, edits: Map<String, String>, preset: Map<String, String>): Map<String, String> {
    // Left as they were, they were for the wrong pairs of filaments once another slot made the number the same again.
    val flush = edits[FLUSH_VOLUMES]?.let { flushWithoutSlot(it, count, slot) }
    return FILAMENT_NUMBER_KEYS.fold(edits - FLUSH_VOLUMES + listOfNotNull(flush?.let { FLUSH_VOLUMES to it })) { out, key ->
        val n = (out[key] ?: preset[key])?.toIntOrNull()
        if (n == null || n <= slot || n > count) return@fold out
        val now = if (n == slot + 1) "0" else (n - 1).toString()
        if (preset[key] == now) out - key else out + (key to now)
    }
}

/** The slices after the settings went from [before] to [after]: they stay only if nothing that a slice is made with changed. */
private fun SliceState.forSettings(before: DeviceState, after: DeviceState): SliceState =
    if (after.sliceSettings() == before.sliceSettings()) this else copy(results = emptyMap())

/**
 * The state with [edit] applied to the edits of [type] (filament: of slot [slot]). A change marks the project unsaved:
 * opening another project drops these edits, so it has to ask first.
 */
internal fun UiState.withOverrides(type: PresetType, slot: Int, edit: (Map<String, String>) -> Map<String, String>): UiState {
    val next = if (type == PresetType.FILAMENT) {
        device.copy(filaments = device.filaments.mapIndexed { i, f -> if (i == slot) f.copy(overrides = edit(f.overrides)) else f })
    } else {
        device.copy(overrides = device.overrides + (type to edit(device.overrides[type].orEmpty())))
    }
    // An emptied entry equals a missing one, so a reset with nothing to reset is no change.
    val changed = next.overridesByType() != device.overridesByType() || next.filaments.map { it.overrides } != device.filaments.map { it.overrides }
    return copy(device = next, slicing = slicing.forSettings(device, next), workspace = workspace.copy(projectDirty = workspace.projectDirty || changed))
}

/**
 * The state with process preset [name] picked (its unsaved edits dropped). Only picks by the user or the AI come here
 * (opening a project and switching the printer go through selectPrinterNow), so a change marks the project unsaved.
 */
internal fun UiState.withPrint(name: String): UiState {
    val next = device.copy(print = name).withoutPrintEdits()
    val changed = device.print != name || next.overridesByType() != device.overridesByType()
    return copy(device = next, slicing = slicing.forSettings(device, next),
        workspace = workspace.copy(projectDirty = workspace.projectDirty || changed))
}

/** The state with the filament slots replaced by the user (a pick, add, remove, colour, AMS sync); see [withPrint]. */
internal fun UiState.withFilaments(list: List<FilamentSlot>): UiState {
    // The AMS tray a slot came from is not part of a saved project.
    val changed = list.map { it.copy(source = null) } != device.filaments.map { it.copy(source = null) }
    val next = device.copy(filaments = list, activeFilament = device.activeFilament.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
    return copy(device = next, slicing = slicing.forSettings(device, next), workspace = workspace.copy(projectDirty = workspace.projectDirty || changed))
}

/**
 * The state after [saved], the state as a project save started, was written as project [name]: clean, unless something the
 * project holds changed during the save. The name stays if another project took its place meanwhile.
 */
internal fun UiState.afterSave(saved: UiState, name: String): UiState {
    val same = workspace.scene === saved.workspace.scene && device.printer == saved.device.printer && device.print == saved.device.print &&
        device.overridesByType() == saved.device.overridesByType() &&
        device.filaments.map { it.copy(source = null) } == saved.device.filaments.map { it.copy(source = null) }
    return copy(workspace = workspace.copy(projectName = if (workspace.projectName == saved.workspace.projectName) name else workspace.projectName,
        projectDirty = workspace.projectDirty && !same))
}

private fun DeviceState.overridesByType() = overrides.filterValues { it.isNotEmpty() }
