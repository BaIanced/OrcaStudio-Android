package app.orcaandroid.core

import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Whether the running slice is a background one that gives way to other engine calls, and whether it was told to stop for one.
 * Asked and answered on any thread.
 */
internal class BackgroundSlice {
    private var open = false
    private var stopped = false

    @Synchronized fun begin() { open = true; stopped = false }
    @Synchronized fun end() { open = false }

    /** An engine call needs the engine: true when the slice has to be cancelled for it. */
    @Synchronized fun preempt(): Boolean = open.also { if (it) stopped = true }

    /** The user waits for the slice from now on, so nothing stops it any more. False when it is being stopped already: it will bring no result. */
    @Synchronized fun keep(): Boolean {
        if (open && stopped) return false
        open = false
        return true
    }

    /** It was told to stop, and nobody waits for it. */
    @get:Synchronized val preempted: Boolean get() = open && stopped
}

/**
 * Coroutine context of an edit: the scene its object, copy and part numbers were picked in. The engine then finds the same ones when
 * the call's turn comes, or ends it with [ObjectGone]: a delete that waits behind a slice shifts the numbers of all later ones.
 */
class PickedIn(val scene: Scene) : AbstractCoroutineContextElement(PickedIn) {
    companion object Key : CoroutineContext.Key<PickedIn>
}

/** Adds what the numbers in [args] mean in the scene [picked], as "ids" (jni/FindAgain.hpp). Numbers it does not have get none. */
internal fun addIds(args: JSONObject, picked: Scene): JSONObject {
    val out = JSONObject()
    if (args.has("object")) picked.ids.getOrNull(args.optInt("object", -1))?.let { o ->
        out.put("object", o.obj)
        o.copies.getOrNull(args.optInt("instance", -1))?.let { out.put("instance", it) }
        for (part in listOf("volume", "src", "tool")) o.parts.getOrNull(args.optInt(part, -1))?.let { out.put(part, it) }
    }
    // Of a list all or none: the engine reads them side by side.
    args.optJSONArray("objects")?.map { picked.ids.getOrNull(it as Int)?.obj }?.takeIf { null !in it }?.let { out.put("objects", JSONArray(it)) }
    args.optJSONArray("items")?.map { item ->
        // setLayerGcodes also sends "items": heights, not copies on the plate. An empty list (the last pause removed) has no ids either.
        val (o, i) = item as? List<*> ?: (item as? JSONArray)?.map { it } ?: return@map null
        picked.ids.getOrNull(o as Int)?.let { ids -> ids.copies.getOrNull(i as Int)?.let { JSONArray(listOf(ids.obj, it)) } }
    }?.takeIf { it.isNotEmpty() && null !in it }?.let { out.put("items", JSONArray(it)) }
    return if (out.length() == 0) args else args.put("ids", out)
}

/**
 * Typed Kotlin API over the native engine. The core is not re-entrant, so every call runs on one
 * dedicated thread; only [cancel] may be called concurrently.
 */
class Engine(private val cacheDir: File) {

    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "orca-engine") }.asCoroutineDispatcher()

    private suspend fun call(method: String, args: JSONObject = JSONObject()): JSONObject {
        preempt()
        currentCoroutineContext()[PickedIn]?.let { addIds(args, it.scene) }
        return withContext(thread) {
            // Android's JSONObject.toString() returns null when a nested array holds NaN or Infinity (put() rejects them
            // only at the top level); unchecked, that null surfaced as a bare NullPointerException dialog (r197).
            val json: String = args.toString() ?: throw OrcaException("$method: a number is not finite (NaN or Infinity)")
            JSONObject(OrcaNative.call(method, json)).throwIfError()
        }
    }

    suspend fun init(resourcesDir: File, dataDir: File) = withContext(thread) {
        JSONObject(OrcaNative.init(resourcesDir.path, dataDir.path, File(cacheDir, "tmp").path)).throwIfError()
        Unit
    }

    // --- Presets ---------------------------------------------------------------------------------

    suspend fun loadPresets(): List<PrinterInfo> = parsePrinters(call("loadPresets"))
    suspend fun printerList(): List<PrinterInfo> = parsePrinters(call("printerList"))
    suspend fun selectPrinter(name: String): PrinterSetup = parseSetup(call("selectPrinter", args("printer" to name)))
    /** Plate type of plates without their own ("" = the printer's default); returns the selected printer's resulting default. */
    suspend fun setDefaultBedType(bedType: String): String =
        call("setDefaultBedType", args("bedType" to bedType)).optString("default_bed_type")

    /** Lets filaments whose nozzle temperatures are far apart share a print (desktop: "Remove mixed temperature restriction"). */
    suspend fun setAllowMixedTemperatures(allow: Boolean) { call("setAllowMixedTemperatures", args("allow" to allow)) }

    private val defsCache = java.util.concurrent.ConcurrentHashMap<PresetType, List<OptionDef>>()

    suspend fun optionDefs(type: PresetType): List<OptionDef> = defsCache[type] ?: call("optionDefs", args("type" to type.id))
        .getJSONArray("defs").map { parseDef(it as JSONObject) }.also { defsCache[type] = it }

    suspend fun presetValues(type: PresetType, name: String): Map<String, String> =
        call("presetValues", args("type" to type.id, "name" to name)).strings()

    suspend fun savePreset(type: PresetType, base: String, name: String, overrides: Map<String, String>): PrinterSetup =
        parseSetup(call("savePreset", args("type" to type.id, "base" to base, "name" to name, "overrides" to overrides)))

    suspend fun deletePreset(type: PresetType, name: String): PrinterSetup =
        parseSetup(call("deletePreset", args("type" to type.id, "name" to name)))

    suspend fun setSelection(print: String, filaments: List<FilamentSlot>, overrides: Map<String, String>): BedShape {
        val fils = filaments.map { f -> mapOf("name" to f.preset, "color" to f.color, "overrides" to f.overrides) }
        val o = call("setSelection", args("print" to print, "filaments" to fils, "overrides" to overrides))
        return BedShape(o.outline("bed"), o.outline("bed_exclude"), o.outline("wrapping_exclude"), o.optBoolean("bed_changed"))
    }

    /** [objectSettings]: an object / part / range editor's settings, applied over the process (null: the process). */
    suspend fun optionStates(objectSettings: Map<String, String>? = null): OptionStates =
        call("optionStates", if (objectSettings == null) JSONObject() else args("object" to objectSettings)).let { o ->
        OptionStates(o.getJSONArray("disabled").map { it as String }.toSet(), o.getJSONArray("hidden").map { it as String }.toSet())
    }

    suspend fun importPresets(paths: List<String>): Pair<List<PrinterInfo>, PrinterSetup> =
        call("importPresets", args("paths" to paths)).let { parsePrinters(it) to parseSetup(it) }

    suspend fun presetFile(type: PresetType, name: String): String = call("presetFile", args("type" to type.id, "name" to name)).getString("path")

    /** Loads cloud presets ({ name: { key: value } }) and saves them as user presets; returns how many and the printers. */
    suspend fun loadCloudPresets(presets: JSONObject): Pair<Int, List<PrinterInfo>> =
        call("loadCloudPresets", args("presets" to presets)).let { it.optInt("count") to parsePrinters(it) }

    /** User presets to upload to the cloud account [userId]: [{type, name, setting_id, sync_info, values}]. */
    suspend fun cloudUploads(userId: String): org.json.JSONArray = call("cloudUploads", args("userId" to userId)).getJSONArray("presets")

    /** Records an upload: the preset's cloud id, sync state ("" = in sync) and cloud updated_time. */
    suspend fun markUploaded(type: String, name: String, settingId: String, syncInfo: String, updatedTime: Long) {
        call("markUploaded", args("type" to type, "name" to name, "settingId" to settingId, "syncInfo" to syncInfo, "updatedTime" to updatedTime))
    }

    /** Installed version of a vendor's profiles, "" if not installed. */
    suspend fun vendorVersion(vendor: String): String = call("vendorVersion", args("vendor" to vendor)).optString("version")

    /**
     * The desktop's filament sync: one slot per loaded tray (keys: filament_id, filament_type,
     * color, colors, color_type, ams_id, slot_id, name). Returns the new slots and, per tray that
     * had no exact preset, the tray name and the reason.
     */
    suspend fun syncFilaments(trays: List<Map<String, Any?>>, filaments: List<FilamentSlot>): Pair<List<FilamentSlot>, List<Pair<String, String>>> {
        val fils = filaments.map { f -> mapOf("name" to f.preset, "color" to f.color) }
        val r = call("syncFilaments", args("trays" to trays, "filaments" to fils))
        val slots = r.getJSONArray("filaments").map { (it as JSONObject).let { f -> FilamentSlot(f.getString("name"), f.optString("color").ifEmpty { null }) } }
        val unknown = r.getJSONArray("unknown").map { (it as JSONObject).let { u -> u.optString("tray") to u.optString("message") } }
        return slots to unknown
    }

    // --- Scene -----------------------------------------------------------------------------------

    suspend fun scene() = parseScene(call("scene"))
    /** The scene as the engine holds it, without writing its files again. */
    suspend fun sceneState() = parseScene(call("sceneState"))
    /** The new scene if the settings sent last changed a prime tower (size, brim, whether there is one), else null. */
    suspend fun refreshTowers(): Scene? = call("refreshTowers").let { if (it.has("mesh")) parseScene(it) else null }
    suspend fun loadModels(paths: List<String>, append: Boolean, plate: Int, ownPlates: Boolean = false) =
        parseScene(call("loadModels", args("paths" to paths, "append" to append, "plate" to plate, "own_plates" to ownPlates)))
    /** [volume] >= 0 transforms that part within its object instead of the copy. */
    suspend fun setTransform(obj: Int, instance: Int, offset: Vec3? = null, rotation: Vec3? = null, scale: Vec3? = null, mirror: Vec3? = null, volume: Int = -1) =
        parseScene(call("setTransform", args("object" to obj, "instance" to instance, "volume" to volume,
            "transform" to buildMap { offset?.let { put("offset", it) }; rotation?.let { put("rotation", it) }; scale?.let { put("scale", it) }; mirror?.let { put("mirror", it) } })))
    suspend fun deleteObject(obj: Int) = parseScene(call("deleteObject", args("object" to obj)))
    suspend fun deleteInstance(obj: Int, instance: Int) = parseScene(call("deleteInstance", args("object" to obj, "instance" to instance)))
    /** [items]: (object, instance) pairs; each batch call is one undo step. */
    suspend fun duplicate(items: List<Pair<Int, Int>>, copies: Int) =
        parseScene(call("duplicate", args("items" to items.map { listOf(it.first, it.second) }, "copies" to copies)))
    suspend fun deleteItems(items: List<Pair<Int, Int>>) = parseScene(call("deleteItems", args("items" to items.map { listOf(it.first, it.second) })))
    suspend fun moveItems(items: List<Pair<Int, Int>>, dx: Float, dy: Float) =
        parseScene(call("moveItems", args("items" to items.map { listOf(it.first, it.second) }, "dx" to dx, "dy" to dy)))
    suspend fun arrange(plate: Int) = parseScene(call("arrange", args("plate" to plate)))
    suspend fun layOnFace(obj: Int, instance: Int, normal: Vec3) = parseScene(call("layOnFace", args("object" to obj, "instance" to instance, "normal" to normal)))
    suspend fun autoOrient(obj: Int) = parseScene(call("autoOrient", args("object" to obj)))
    /** The copies of [obj] (-1: all objects) that don't fit the printer as posed, each with the fix found or none. */
    suspend fun fitCheck(obj: Int = -1): List<FitIssue> = call("fitCheck", args("object" to obj)).getJSONArray("issues").map {
        val o = it as JSONObject
        fun floats(k: String) = o.getJSONArray(k).let { a -> List(a.length()) { i -> a.getDouble(i).toFloat() } }
        FitIssue(o.getInt("object"), o.getInt("instance"), o.optString("name"), floats("size"), floats("bed"),
            if (o.isNull("fix")) null else o.getString("fix"))
    }
    suspend fun fitToPrinter(obj: Int) = parseScene(call("fitToPrinter", args("object" to obj)))
    suspend fun split(obj: Int, toParts: Boolean) = parseScene(call("split", args("object" to obj, "toParts" to toParts)))
    suspend fun assemble(items: List<Pair<Int, Int>>) = parseScene(call("assemble", args("items" to items.map { listOf(it.first, it.second) })))
    suspend fun meshBoolean(obj: Int, src: Int, tool: Int, op: String, keepTool: Boolean) =
        parseScene(call("meshBoolean", args("object" to obj, "src" to src, "tool" to tool, "op" to op, "keepTool" to keepTool)))
    suspend fun cut(obj: Int, instance: Int, z: Float, keepUpper: Boolean, keepLower: Boolean, flipUpper: Boolean, floatUpper: Boolean = false, rot: Vec3 = Vec3(0f, 0f, 0f),
                    shiftX: Float = 0f, shiftY: Float = 0f) =
        parseScene(call("cut", args("object" to obj, "instance" to instance, "z" to z, "keepUpper" to keepUpper, "keepLower" to keepLower, "flipUpper" to flipUpper, "floatUpper" to floatUpper, "rotX" to rot.x, "rotY" to rot.y, "rotZ" to rot.z, "shiftX" to shiftX, "shiftY" to shiftY)))
    suspend fun simplify(obj: Int, ratio: Float) = parseScene(call("simplify", args("object" to obj, "ratio" to ratio)))
    suspend fun repair(obj: Int) = parseScene(call("repair", args("object" to obj)))
    /** Bends, twists or tapers ([kind] "bend" / "twist" / "taper") one object along plate [axis] 0..2, in this copy's frame: [amount] in degrees, or the far end's scale for a taper. */
    /**
     * Live sculpt of [target]'s part: one dab per ray (world origin, direction) that hits it, in stroke order; brushes draw,
     * inflate, smooth, flatten, pinch, crease, grab. Only the changed scene triangles come back ([SculptStep.patch]);
     * [sculptEnd] writes the part's mesh and the scene. [end] does that in the same call (MCP). [probe] only hit-tests
     * the rays, for the brush cursor ([SculptStep.cursor]). [mirror] bits 1/2/4 repeat each dab across the part's X/Y/Z middle plane.
     */
    suspend fun sculpt(target: PickHit, rays: List<Pair<Vec3, Vec3>>, brush: String, radius: Float, strength: Float, invert: Boolean,
                       newStroke: Boolean, end: Boolean = false, probe: Boolean = false, mirror: Int = 0): SculptStep {
        val o = call("sculpt", args("object" to target.obj, "instance" to target.instance, "volume" to target.volume,
            "rays" to rays.map { (a, d) -> listOf(a.x, a.y, a.z, d.x, d.y, d.z).map { it.toDouble() } },
            "brush" to brush, "radius" to radius, "strength" to strength, "invert" to invert, "newStroke" to newStroke, "end" to end, "probe" to probe,
            "mirror" to mirror))
        val scene = if (o.has("objects")) parseScene(o) else null
        val patch = o.optString("patch").takeIf { it.isNotEmpty() }?.let { MeshPatch.load(it, o.getInt("mesh_version")) }
        val cursor = if (o.has("point")) o.vec3("point") to o.vec3("normal") else null
        return SculptStep(scene, patch, o.optBoolean("hit"), cursor)
    }
    suspend fun sculptEnd() = parseScene(call("sculptEnd"))
    /**
     * Mesh edit mode on [target]'s part (OrcaMeshEdit.cpp): [op] "select" (the [kind] vertex / edge / face feature under
     * world [ray]; [angle] crease limit in degrees, 0 = raw triangles; [toggle] adds / removes), "clear", "all", "grow", "move"
     * (world 4x4 [matrix], row-major, about the selection's pivot at the drag's start), "extrude" (walls around the selected
     * faces, then moves the cap by [matrix] like "move"; "end" closes it, at zero height it is taken back), "inset" (the cap's
     * border pulled [amount] mm in; ends at once), "cut" (the plane through the [ray]'s hit across world [axis], default Z,
     * splits the band there into a vertex ring, selected; ends at once) or "end" (writes the mesh, returns the scene).
     */
    suspend fun meshEdit(target: PickHit, op: String, ray: Pair<Vec3, Vec3>? = null, kind: String = "face", angle: Float = 30f,
                         toggle: Boolean = false, matrix: List<Double>? = null, reach: Float = 2f, amount: Float = 0f,
                         axis: List<Double>? = null): MeshEditStep {
        val o = call("meshEdit", args("object" to target.obj, "instance" to target.instance, "volume" to target.volume, "op" to op,
            "ray" to ray?.let { (a, d) -> listOf(a.x, a.y, a.z, d.x, d.y, d.z).map { it.toDouble() } }, "kind" to kind, "angle" to angle,
            "toggle" to toggle, "matrix" to matrix, "reach" to reach, "amount" to amount, "axis" to axis))
        val scene = if (o.has("objects")) parseScene(o) else null
        val patch = o.optString("patch").takeIf { it.isNotEmpty() }?.let { MeshPatch.load(it, o.getInt("mesh_version")) }
        return MeshEditStep(scene, patch, o.optJSONObject("selection") ?: JSONObject())
    }
    suspend fun hollowObject(obj: Int, instance: Int, wall: Float) =
        parseScene(call("hollowObject", args("object" to obj, "instance" to instance, "wall" to wall)))
    suspend fun smoothBlend(obj: Int, instance: Int, radius: Float) =
        parseScene(call("smoothBlend", args("object" to obj, "instance" to instance, "radius" to radius)))
    suspend fun deform(obj: Int, instance: Int, kind: String, axis: Int, amount: Float) =
        parseScene(call("deform", args("object" to obj, "instance" to instance, "kind" to kind, "axis" to axis, "amount" to amount)))
    /** Per-region edit on the faces a Regions tap on [facet] picks: op "smooth" ([amount] iterations) or "modifier" ([amount] mm deep). */
    suspend fun regionEdit(obj: Int, instance: Int, volume: Int, facet: Int, edgeAngle: Float, op: String, amount: Float) =
        parseScene(call("regionEdit", args("object" to obj, "instance" to instance, "volume" to volume, "facet" to facet,
            "edgeAngle" to edgeAngle, "op" to op, "amount" to amount)))
    /** Read-only mesh report of one copy; see [MeshReport.text]. Faces whose wall is thinner than [thickness] mm are counted. */
    suspend fun checkMesh(obj: Int, instance: Int = 0, thickness: Float = 0.4f): JSONObject =
        call("checkMesh", args("object" to obj, "instance" to instance, "thickness" to thickness))
    /** The object's mesh from [path], its painting on it. Null, and nothing changed, when some painting finds no surface there, unless [paintMayGo]. */
    suspend fun replaceMesh(obj: Int, path: String, module: String, paintMayGo: Boolean): Scene? =
        call("replaceMesh", args("object" to obj, "path" to path, "module" to module, "paint" to if (paintMayGo) "move" else "ask"))
            .let { if (it.optBoolean("paint_lost")) null else parseScene(it) }
    /** Sets the object's design tag; [undo] makes it an undo step of its own (the focus room's freeze). */
    suspend fun setObjectModule(obj: Int, module: String, undo: Boolean = false) =
        parseScene(call("setObjectModule", args("object" to obj, "module" to module, "undo" to undo)))
    suspend fun addVolume(obj: Int, type: VolumeType, shape: String, size: Vec3) =
        parseScene(call("addVolume", args("object" to obj, "type" to type.code, "shape" to shape, "size" to size)))
    suspend fun deleteVolume(obj: Int, volume: Int) = parseScene(call("deleteVolume", args("object" to obj, "volume" to volume)))
    /**
     * Replaces all volumes of [obj] in one undo step (Build workspace, one volume per shape piece). Each entry takes its
     * mesh from `stl` (piece frame, missing/empty file = skipped) or keeps volume `keep` (mesh + paint), placed by
     * `matrix` (row-major 4x4 into the object frame). [keepCenter] shifts the copies so the parts stay centred in place,
     * or, when entries name an `anchor` (the old volume of the same unchanged piece), so the anchors stay in place.
     */
    suspend fun setVolumes(obj: Int, volumes: List<VolumeSpec>, keepCenter: Boolean = false) = parseScene(replaceVolumes(obj, volumes, keepCenter, ""))
    /**
     * [setVolumes] with the old parts' painting put on the new meshes. When some of it has no surface there any more, nothing
     * changes and the answer is null, unless [paintMayGo].
     */
    suspend fun setVolumesPainted(obj: Int, volumes: List<VolumeSpec>, paintMayGo: Boolean): Scene? =
        replaceVolumes(obj, volumes, true, if (paintMayGo) "move" else "ask").let { if (it.optBoolean("paint_lost")) null else parseScene(it) }
    private suspend fun replaceVolumes(obj: Int, volumes: List<VolumeSpec>, keepCenter: Boolean, paint: String) =
        call("setVolumes", args("object" to obj, "keepCenter" to keepCenter, "paint" to paint, "volumes" to volumes.map {
            // No null "stl" / "matrix": the native side reads them as a string / an array.
            mapOf("keep" to it.keep, "type" to it.type.code, "name" to it.name, "anchor" to it.anchor, "extruder" to it.extruder) + (it.stl?.let { s -> mapOf("stl" to s) } ?: emptyMap()) +
                (it.matrix?.let { m -> mapOf("matrix" to m) } ?: emptyMap())
        }))
    /** The object the Build workspace edits (-1 = none): the scene mesh then gives its volumes selection id -1000 - volume. */
    suspend fun setBuildObject(obj: Int) = parseScene(call("setBuildObject", args("object" to obj)))
    suspend fun setObjectSetting(obj: Int, volume: Int, key: String, value: String?) =
        parseScene(call("setObjectSetting", args("object" to obj, "volume" to volume, "key" to key, "value" to value)))
    /** The same object setting on several objects, as one undo step. */
    suspend fun setObjectsSetting(objs: List<Int>, key: String, value: String?) =
        parseScene(call("setObjectSetting", args("objects" to objs, "key" to key, "value" to value)))
    suspend fun setLayerRanges(obj: Int, ranges: List<LayerRange>) = parseScene(call("setLayerRanges", args("object" to obj,
        "ranges" to ranges.map { mapOf("from" to it.from, "to" to it.to, "settings" to it.settings) })))
    /**
     * The filament slots [slots] of [count] go, one after the other: every filament number of the scene follows, as one undo step.
     * [ids]: a name for each removal, for [Scene.removedSlots]. [modules]: the new [SceneObject.module] of the objects whose design
     * holds filament numbers of its own.
     */
    suspend fun removeFilaments(slots: List<Int>, ids: List<Int>, count: Int, modules: Map<Int, String>) =
        parseScene(call("removeFilaments", args("slots" to slots, "removals" to ids, "count" to count, "modules" to modules.map { listOf(it.key, it.value) })))

    suspend fun addPlate() = parseScene(call("addPlate"))
    suspend fun deletePlate(plate: Int) = parseScene(call("deletePlate", args("plate" to plate)))
    /** Several plates as one undo step. */
    suspend fun deletePlates(plates: List<Int>) = parseScene(call("deletePlate", args("plates" to plates)))
    suspend fun setPlateBedType(plate: Int, bedType: String) = parseScene(call("setPlateBedType", args("plate" to plate, "bedType" to bedType)))
    suspend fun undo() = parseStep(call("undo"))
    suspend fun redo() = parseStep(call("redo"))
    suspend fun setUndoLimit(limit: Int) = parseScene(call("setUndoLimit", args("limit" to limit)))
    /**
     * The focus room's plate history (docs/design/FOCUS-ROOM.md section 7). [roomBegin] opens it at the current depth (nothing
     * if open); while open Undo stops at the tool floor, which [roomFloor] moves to the current depth (Redo dropped);
     * [roomEnd] leaves the visit as one plate step; with [discard] the visit leaves nothing: the model is as at entry, no step
     * stays and Redo is as before entry.
     */
    suspend fun roomBegin() = parseScene(call("roomBegin"))
    suspend fun roomFloor() = parseScene(call("roomFloor"))
    suspend fun roomEnd(discard: Boolean = false) = call("roomEnd", args("discard" to discard)).let { if (discard) parseStep(it) else parseScene(it) }
    suspend fun addPrimitive(shape: String, size: Vec3, plate: Int, round: Float = 0f) = parseScene(call("addPrimitive", args("shape" to shape, "size" to size, "plate" to plate, "round" to round)))
    /** Shape builder Blend joins: [spec] = {radius, parts} (ShapeDesign.blendCode) fused in OCCT into the STL [out]; its triangle count. */
    suspend fun blendSolids(spec: JSONObject, out: File): Int =
        call("blendSolids", args("parts" to spec.getJSONArray("parts"), "radius" to spec.getDouble("radius"), "out" to out.path)).optInt("triangles")
    suspend fun addText(text: String, font: String, height: Float, depth: Float, plate: Int) =
        parseScene(call("addText", args("text" to text, "font" to font, "height" to height, "depth" to depth, "plate" to plate)))
    suspend fun addSvg(path: String, width: Float, depth: Float, plate: Int) =
        parseScene(call("addSvg", args("path" to path, "width" to width, "depth" to depth, "plate" to plate)))

    // --- Tools -----------------------------------------------------------------------------------

    /** [only] >= 0: hits on that object alone (the Build workspace). */
    /** [snap] > 0 (world mm): the point moves to the nearest corner or sharp edge of its facet within that distance. */
    /** [stick]: the last snap's point, whose corner or edge holds out to [release] mm. [seed]: a ray to look round from if this one misses (only a snap counts then). */
    suspend fun pick(origin: Vec3, dir: Vec3, only: Int = -1, snap: Double = 0.0, release: Double = 0.0, stick: Vec3? = null, seed: Pair<Vec3, Vec3>? = null): PickHit? =
        call("pick", args("origin" to origin, "dir" to dir, "object" to only, "snap" to snap, "release" to release, "stick" to stick,
            "seedOrigin" to seed?.first, "seedDir" to seed?.second)).let { o ->
        if (!o.optBoolean("hit")) null
        else PickHit(o.getInt("object"), o.getInt("instance"), o.getInt("volume"), o.getInt("facet"), o.vec3("point"), o.vec3("normal"), o.vec3("local"),
            if (o.has("snap")) o.getString("snap") else null,
            o.optJSONObject("feature")?.let { f -> SnapFeature(f.getString("kind"), f.optJSONArray("lines").floats(),
                if (f.has("diameter")) f.getDouble("diameter").toFloat() else null) })
    }

    /** Paints [hits] (one stroke's brush positions, in order) in one engine pass. */
    /** [joins]: per hit, whether it continues the line from the stroke's previous hit (painted as a capsule, no gaps). */
    suspend fun paint(hits: List<PickHit>, camera: Vec3, radius: Float, kind: String, state: Int, newStroke: Boolean, section: FloatArray? = null,
                      joins: List<Boolean> = emptyList(), edgeAngle: Float = 0f, shape: String = "sphere", height: Float = 0.2f, overhang: Float = 0f,
                      guard: Float? = null, overColours: Boolean = false, locked: Int = 0, refill: Boolean = false) = parseScene(call("paint", args(
        "hits" to hits.mapIndexed { i, it -> mapOf("object" to it.obj, "instance" to it.instance, "volume" to it.volume, "facet" to it.facet, "local" to it.local,
            "join" to joins.getOrElse(i) { false }) },
        "camera" to camera, "radius" to radius, "kind" to kind, "state" to state, "newStroke" to newStroke, "section" to section, "edgeAngle" to edgeAngle,
        "shape" to shape, "height" to height, "overhang" to overhang, "guard" to guard, "overColours" to overColours, "locked" to locked, "refill" to refill)))
    suspend fun paintClear(obj: Int, kind: String) = parseScene(call("paintClear", args("object" to obj, "kind" to kind)))
    suspend fun paintFillCancel() = parseScene(call("paintFillCancel", args()))
    /** Eyedropper: the paint state under [hit] (0 = unpainted) and the part's own extruder (1-based, 0 = the object's). */
    suspend fun paintStateAt(hit: PickHit, kind: String) = call("paintStateAt", args("object" to hit.obj, "volume" to hit.volume,
        "facet" to hit.facet, "local" to hit.local, "kind" to kind)).let { it.getInt("state") to it.optInt("base", 0) }
    suspend fun paintByPart(obj: Int) = parseScene(call("paintByPart", args("object" to obj)))
    /** Regions view: world line segments (x, y, z per end) of a copy's crease edges sharper than [angle] degrees and open edges. */
    suspend fun creaseLines(obj: Int, instance: Int, angle: Float): FloatArray =
        call("creaseLines", args("object" to obj, "instance" to instance, "angle" to angle)).getJSONArray("lines").floats()
    /** [base]: also moves unpainted faces (parts whose own filament is remapped get the new one). */
    suspend fun paintRemap(obj: Int, dest: List<Int>, base: Boolean = false) =
        parseScene(call("paintRemap", args("object" to obj, "dest" to dest, "base" to base)))
    /** Paint shop layer bars: printed surface in mm2 per filament (index 0 = filament 1), unpainted faces as their part's. */
    suspend fun paintCoverage(obj: Int): FloatArray = call("paintCoverage", args("object" to obj)).getJSONArray("area").floats()
    /** [locked]: filaments whose specks stay (bit i = filament i + 1). */
    suspend fun paintGapFill(obj: Int, kind: String, area: Float, locked: Int = 0) =
        parseScene(call("paintGapFill", args("object" to obj, "kind" to kind, "area" to area, "locked" to locked)))

    private fun parseProfile(o: JSONObject) = parseScene(o) to LayerProfile(
        o.getJSONArray("profile").floats(), o.getDouble("min").toFloat(), o.getDouble("max").toFloat(), o.getDouble("height").toFloat())
    suspend fun layerProfile(obj: Int) = parseProfile(call("layerProfile", args("object" to obj)))
    suspend fun layerAdaptive(obj: Int, quality: Float) = parseProfile(call("layerAdaptive", args("object" to obj, "quality" to quality)))
    suspend fun layerSmooth(obj: Int, radius: Int, keepMin: Boolean) = parseProfile(call("layerSmooth", args("object" to obj, "radius" to radius, "keepMin" to keepMin)))
    suspend fun layerAdjust(obj: Int, z: Float, delta: Float, band: Float) = parseProfile(call("layerAdjust", args("object" to obj, "z" to z, "delta" to delta, "band" to band)))
    suspend fun layerReset(obj: Int) = parseProfile(call("layerReset", args("object" to obj)))

    /** The hand-placed brim ears of [obj], where they are for the copy [instance]. */
    suspend fun brimEars(obj: Int, instance: Int): BrimEars {
        val o = call("brimEars", args("object" to obj, "instance" to instance))
        val list = o.getJSONArray("ears")
        return BrimEars(List(list.length()) { i ->
            val e = list.getJSONObject(i)
            BrimEar(e.getDouble("x").toFloat(), e.getDouble("y").toFloat(), e.getDouble("z").toFloat(), e.getDouble("radius").toFloat(), e.getBoolean("valid"))
        }, o.getBoolean("painted"), o.getDouble("radius").toFloat())
    }
    /** An ear on the bed at ([x], [y]) world mm; the object's brim type becomes "painted". */
    suspend fun brimEarAdd(obj: Int, instance: Int, x: Float, y: Float, radius: Float) =
        parseScene(call("brimEarAdd", args("object" to obj, "instance" to instance, "x" to x, "y" to y, "radius" to radius)))
    suspend fun brimEarRemove(obj: Int, index: Int) = parseScene(call("brimEarRemove", args("object" to obj, "index" to index)))
    /** Ears on the outline's corners up to [angle] degrees; [detection] mm: smaller details of the outline are left out. */
    suspend fun brimEarsAuto(obj: Int, instance: Int, radius: Float, angle: Float, detection: Float) = parseScene(call("brimEarsAuto",
        args("object" to obj, "instance" to instance, "radius" to radius, "angle" to angle, "detection" to detection)))
    suspend fun brimEarsClear(obj: Int) = parseScene(call("brimEarsClear", args("object" to obj)))

    suspend fun setLayerGcodes(plate: Int, items: List<LayerGcode>) = parseScene(call("setLayerGcodes", args("plate" to plate,
        "items" to items.map { mapOf("z" to it.z, "type" to it.type, "extra" to it.extra, "color" to it.color, "extruder" to it.extruder) })))
    suspend fun setWipeTower(plate: Int, pos: Pair<Float, Float>?) =
        parseScene(call("setWipeTower", args("plate" to plate, "x" to pos?.first, "y" to pos?.second)))
    suspend fun flushMatrix(): List<Float> = call("flushMatrix").getJSONArray("matrix").floats().toList()

    suspend fun calibStart(type: String, params: Map<String, Any?>): Pair<Scene, Calibration> =
        call("calibStart", args("type" to type, "params" to params)).let { o ->
            val c = o.getJSONObject("calibration")
            parseScene(o) to Calibration(c.getString("type"), c.getString("name"), c.getDouble("start").toFloat(), c.getDouble("end").toFloat(), c.getDouble("step").toFloat())
        }
    suspend fun calibStop() = parseScene(call("calibStop"))

    // --- Files -----------------------------------------------------------------------------------

    suspend fun saveProject(path: String) { call("saveProject", args("path" to path)) }
    suspend fun loadProject(path: String, restore: Boolean = false): Pair<Scene, ProjectInfo> = call("loadProject", args("path" to path, "restore" to restore)).let { o ->
        val p = o.getJSONObject("project")
        parseScene(o) to ProjectInfo(
            printer = p.optString("printer"),
            print = p.optString("print"),
            filaments = p.getJSONArray("filaments").map { it as String },
            printOverrides = p.optJSONObject("print_overrides").strings(),
            filamentOverrides = p.getJSONArray("filament_overrides").map { (it as JSONObject).strings() },
            filamentColors = p.getJSONArray("filament_colors").map { it as String },
            flush = p.optJSONObject("flush").strings(),
        )
    }
    suspend fun exportStl(path: String, plate: Int) { call("exportStl", args("path" to path, "plate" to plate)) }
    /** Each part / negative volume of [obj] as an STL in [dir] (object frame): volume index -> (file, bounds x0 y0 z0 x1 y1 z1). */
    suspend fun exportVolumes(obj: Int, dir: String): List<Triple<Int, String, List<Double>>> =
        call("exportVolumes", args("object" to obj, "dir" to dir)).getJSONArray("volumes").map {
            val v = it as JSONObject
            val b = v.getJSONArray("bounds")
            Triple(v.getInt("volume"), v.getString("path"), (0 until 6).map { i -> b.getDouble(i) })
        }
    /** Renders a mesh file (e.g. the OpenSCAD preview STL) to a square PNG; returns its base64 (as MCP image data wants it). */
    suspend fun snapshotPng(stlPath: String, size: Int): String =
        call("snapshot", args("stl" to stlPath, "size" to size)).getString("png")
    /** [sliced]: the slice result's G-code when [gcode] is a post-processed copy of it (for slice_info.config). */
    suspend fun exportGcode3mf(plate: Int, gcode: String, path: String, sliced: String = gcode) {
        call("exportGcode3mf", args("plate" to plate, "gcode" to gcode, "path" to path, "sliced" to sliced))
    }

    // --- Slicing ---------------------------------------------------------------------------------

    /**
     * A [background] slice (G4 auto-slice) gives way to the user: until [keepSlice] is called, any other engine call
     * cancels it first ([preempt]), so an edit never queues behind it on the single engine thread. A pre-empted
     * slice throws [SlicePreempted].
     */
    suspend fun slice(plate: Int, background: Boolean = false, onProgress: (Int, String) -> Unit): SliceResult {
        if (background) autoSlice.begin()
        try {
            return withContext(thread) {
                if (background && autoSlice.preempted) throw SlicePreempted()
                val out = File(cacheDir, "out/plate_${plate + 1}").apply { mkdirs() }
                val gcode = File(cacheDir, "out/plate_${plate + 1}.gcode")
                val json = OrcaNative.slice(plate, gcode.path, out.path) { p, t ->
                    // Closes the gap between the check above and the native Print starting (cancel() is a no-op before that).
                    if (background && autoSlice.preempted) OrcaNative.cancel()
                    onProgress(p, t)
                }
                if (background && autoSlice.preempted) throw SlicePreempted()
                parseSlice(JSONObject(json).throwIfError(), out.path, false)
            }
        } catch (e: OrcaException) {
            // The native "Slicing cancelled" a pre-emption causes.
            throw if (background && autoSlice.preempted) SlicePreempted() else e
        } finally {
            if (background) autoSlice.end()
        }
    }

    /** The user now waits for the running background slice (tapped Slice): edits no longer cancel it. False when one just did ([BackgroundSlice.keep]). */
    fun keepSlice(): Boolean = autoSlice.keep()

    private val autoSlice = BackgroundSlice()

    private fun preempt() {
        if (autoSlice.preempt()) OrcaNative.cancel()
    }

    class SlicePreempted : Exception("Slice pre-empted by an edit")

    suspend fun viewGcode(path: String, onProgress: (Int, String) -> Unit): SliceResult = preempt().let { withContext(thread) {
        val out = File(cacheDir, "out/external").apply { mkdirs() }
        parseSlice(JSONObject(OrcaNative.viewGcode(path, out.path) { p, t -> onProgress(p, t) }).throwIfError(), out.path, true)
    } }

    /** Cancels a running slice or smooth blend; safe to call from any thread. */
    fun cancel() = OrcaNative.cancel()

    // --- Parsing ---------------------------------------------------------------------------------

    private fun parsePrinters(o: JSONObject) = o.getJSONArray("printers").map {
        val p = it as JSONObject
        PrinterInfo(p.getString("name"), p.getString("vendor"), p.optString("model"), p.optDouble("nozzle"), p.optBoolean("system"), p.optString("base"))
    }

    private fun parseRefs(a: JSONArray) = a.map {
        val o = it as JSONObject
        PresetRef(o.getString("name"), o.optString("vendor"), o.optBoolean("system"), o.optString("brand"), o.optString("type"), o.optString("base"), o.optString("color"))
    }

    /** [[x, y], ...] as x0,y0,x1,y1,...; empty when left out. */
    private fun JSONObject.outline(key: String): FloatArray =
        optJSONArray(key)?.let { a -> FloatArray(a.length() * 2) { i -> a.getJSONArray(i / 2).getDouble(i % 2).toFloat() } } ?: FloatArray(0)

    private fun parseSetup(o: JSONObject): PrinterSetup {
        return PrinterSetup(
            prints = parseRefs(o.getJSONArray("prints")),
            filaments = parseRefs(o.getJSONArray("filaments")),
            bed = o.outline("bed"),
            maxHeight = o.getDouble("max_height").toFloat(),
            defaultPrint = o.getString("default_print"),
            defaultFilament = o.getString("default_filament"),
            bedTypes = o.optJSONArray("bed_types")?.map { it as String }.orEmpty(),
            defaultBedType = o.optString("default_bed_type"),
            bedExclude = o.outline("bed_exclude"),
            wrappingExclude = o.outline("wrapping_exclude"),
        )
    }

    private fun parseDef(o: JSONObject) = OptionDef(
        key = o.getString("key"),
        label = o.optString("label"),
        fullLabel = o.optString("full_label"),
        category = o.optString("category"),
        tooltip = o.optString("tooltip"),
        type = o.getString("type"),
        sidetext = o.optString("sidetext"),
        mode = o.optInt("mode"),
        min = if (o.has("min")) o.getDouble("min") else null,
        max = if (o.has("max")) o.getDouble("max") else null,
        enumValues = o.optJSONArray("enum_values")?.map { it as String }.orEmpty(),
        enumLabels = o.optJSONArray("enum_labels")?.map { it as String }.orEmpty(),
        readonly = o.optBoolean("readonly"),
        multiline = o.optBoolean("multiline"),
        isCode = o.optBoolean("is_code"),
        pluginType = o.optString("plugin_type"),
    )

    /** The scene of an undo, a redo or a discarded visit of the focus room, with [Scene.samePlates]. */
    private fun parseStep(o: JSONObject): Scene =
        parseScene(o).copy(samePlates = o.optJSONArray("same_plates")?.map { (it as Number).toInt() }.orEmpty().toSet())

    private fun parseScene(o: JSONObject): Scene {
        val size = o.getJSONArray("plate_size").floats()
        return Scene(
            meshFile = o.getString("mesh"),
            meshVersion = o.getInt("mesh_version"),
            paintFile = o.optString("paint_mesh"),
            paintVersion = o.optInt("paint_version"),
            canUndo = o.optBoolean("can_undo"),
            canRedo = o.optBoolean("can_redo"),
            removedSlots = o.optJSONArray("removed_slots")?.map { (it as Number).toInt() }.orEmpty(),
            calibrationActive = o.optBoolean("calibration_active"),
            plateWidth = size[0],
            plateDepth = size[1],
            nozzleUnreached = o.optJSONArray("nozzle_unreached")?.map { rings -> (rings as JSONArray).map { (it as JSONArray).floats().toList() } }.orEmpty(),
            plates = o.getJSONArray("plates").let { a -> List(a.length()) { i ->
                val p = a.getJSONObject(i)
                val origin = p.getJSONArray("origin").floats()
                val wt = p.optJSONArray("wipe_tower")?.floats()
                Plate(
                    index = i,
                    originX = origin[0],
                    originY = origin[1],
                    bedType = p.optString("bed_type"),
                    instances = p.optInt("instances"),
                    layerGcodes = p.optJSONArray("layer_gcodes")?.map {
                        val g = it as JSONObject
                        LayerGcode(g.getDouble("z").toFloat(), g.getString("type"), g.optString("extra"), g.optString("color"), g.optInt("extruder", 1))
                    }.orEmpty(),
                    wipeTower = wt?.let { it[0] to it[1] },
                    tower = p.optJSONArray("tower")?.floats(),
                    wipeTowerSet = p.optJSONArray("wipe_tower_set")?.floats()?.let { it[0] to it[1] },
                )
            } },
            ids = o.getJSONArray("objects").map {
                fun ids(a: JSONArray) = a.map { e -> (e as JSONObject).getLong("id") }
                (it as JSONObject).let { obj -> ObjectIds(obj.getLong("id"), ids(obj.getJSONArray("instances")), ids(obj.getJSONArray("volumes"))) }
            },
            objects = o.getJSONArray("objects").let { a -> List(a.length()) { i ->
                val obj = a.getJSONObject(i)
                SceneObject(
                    index = i,
                    name = obj.optString("name"),
                    triangles = obj.optInt("triangles"),
                    settings = obj.stringMap("settings"),
                    volumes = obj.getJSONArray("volumes").let { va -> List(va.length()) { vi ->
                        val v = va.getJSONObject(vi)
                        Volume(vi, v.optString("name"), VolumeType.of(v.getInt("type")), v.stringMap("settings"), v.vec3("offset"), v.vec3("size"),
                            if (v.has("rotation")) v.vec3("rotation") else Vec3(0f, 0f, 0f), if (v.has("scale")) v.vec3("scale") else Vec3(1f, 1f, 1f))
                    } },
                    instances = obj.getJSONArray("instances").let { ia -> List(ia.length()) { ii ->
                        val inst = ia.getJSONObject(ii)
                        val plate = inst.getInt("plate")
                        val design = inst.optJSONObject("design")?.let {
                            Instance(ii, plate, it.vec3("offset"), Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), Vec3(1f, 1f, 1f), it.vec3("size"), it.vec3("min"))
                        }
                        Instance(ii, plate, inst.vec3("offset"), inst.vec3("rotation"), inst.vec3("scale"), inst.vec3("mirror"), inst.vec3("size"), inst.vec3("min"), design)
                    } },
                    layerRanges = obj.optJSONArray("layer_ranges")?.map {
                        val r = it as JSONObject
                        LayerRange(r.getDouble("from").toFloat(), r.getDouble("to").toFloat(), r.stringMap("settings"))
                    }.orEmpty(),
                    hasLayerProfile = obj.optBoolean("layer_profile"),
                    module = obj.optString("module"),
                )
            } },
        )
    }

    private fun parseSlice(o: JSONObject, previewDir: String, external: Boolean): SliceResult {
        val origin = o.optJSONArray("origin").floats()
        val ranges = o.optJSONObject("ranges")
        return SliceResult(
            gcodeFile = o.getString("gcode"),
            previewDir = previewDir,
            printTimeSeconds = o.optDouble("print_time_s"),
            filamentMm = o.optDouble("filament_mm"),
            filamentGrams = o.optDouble("filament_g"),
            cost = o.optDouble("cost"),
            warnings = o.optJSONArray("warnings")?.map { it as String }.orEmpty(),
            originX = origin.getOrElse(0) { 0f },
            originY = origin.getOrElse(1) { 0f },
            layers = o.getJSONArray("layers").map {
                val l = it as JSONObject
                PreviewLayer(l.getDouble("z").toFloat(), l.getInt("extrusion"), l.getInt("travel"), l.getInt("marker"), l.optDouble("time").toFloat())
            },
            roles = o.optJSONArray("roles")?.map {
                val r = it as JSONObject
                RoleStat(r.getInt("role"), r.optDouble("time").toFloat(), r.optDouble("filament_m").toFloat(), r.optDouble("filament_g").toFloat())
            }.orEmpty(),
            travelTime = o.optDouble("travel_time").toFloat(),
            ranges = ranges?.keys()?.asSequence()?.associateWith { k -> ranges.getJSONArray(k).floats().let { it[0] to it[1] } }.orEmpty(),
            filamentUse = o.optJSONArray("filaments")?.map { val f = it as JSONObject; f.optDouble("m").toFloat() to f.optDouble("g").toFloat() }.orEmpty(),
            extrusionCount = o.optJSONObject("counts")?.optInt("extrusions") ?: 0,
            external = external,
            blockers = o.optJSONArray("blockers")?.map { it as String }.orEmpty(),
        )
    }
}
