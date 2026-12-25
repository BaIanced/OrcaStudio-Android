package app.orcaandroid.ui

import androidx.annotation.StringRes
import app.orcaandroid.R

/**
 * Feature levels (docs/design/FEATURE-LEVELS.md): how many tools the UI shows. Only the UI is gated; MCP and project data are not.
 * The ordinal is the level order: a feature shows when the chosen level is at least its own.
 */
enum class FeatureLevel(@StringRes val label: Int) {
    SIMPLE(R.string.feature_level_simple),
    STANDARD(R.string.feature_level_standard),
    EVERYTHING(R.string.feature_level_everything),
}

/**
 * One gated part of the UI and the lowest level that shows it. [summary] is a short plain tool name for the level picker;
 * features may share one (all mesh tools say "mesh tools"). The Simple ids are never gated in code: they are here so the
 * picker can say what Simple shows. Declaration order is the order [levelSummary] lists them in.
 */
enum class Feature(val level: FeatureLevel, @StringRes val summary: Int) {
    // Simple
    IMPORT(FeatureLevel.SIMPLE, R.string.fl_import),
    SAMPLES(FeatureLevel.SIMPLE, R.string.fl_samples),
    ADD_SHAPE(FeatureLevel.SIMPLE, R.string.fl_add_shape),
    ADD_TEXT(FeatureLevel.SIMPLE, R.string.fl_add_text),
    ARRANGE(FeatureLevel.SIMPLE, R.string.fl_arrange),
    AUTO_ORIENT(FeatureLevel.SIMPLE, R.string.fl_auto_orient),
    SELECT_MULTIPLE(FeatureLevel.SIMPLE, R.string.fl_select_multiple),
    TRANSFORM(FeatureLevel.SIMPLE, R.string.fl_transform),
    DUPLICATE_DELETE(FeatureLevel.SIMPLE, R.string.fl_duplicate_delete),
    VIEW_BASIC(FeatureLevel.SIMPLE, R.string.fl_view_basic),
    SLICE_PREVIEW(FeatureLevel.SIMPLE, R.string.fl_slice_preview),
    PRINT_SEND(FeatureLevel.SIMPLE, R.string.fl_print_send),
    FILAMENTS(FeatureLevel.SIMPLE, R.string.fl_filaments),
    MODELS_TAB(FeatureLevel.SIMPLE, R.string.fl_models_tab),

    // Standard
    CUT(FeatureLevel.STANDARD, R.string.fl_cut),
    LAY_ON_FACE(FeatureLevel.STANDARD, R.string.fl_lay_on_face),
    MEASURE(FeatureLevel.STANDARD, R.string.fl_measure),
    PAINT_COLOR(FeatureLevel.STANDARD, R.string.fl_paint_color),
    PAINT_SUPPORT(FeatureLevel.STANDARD, R.string.fl_paint_support),
    SHAPE_BUILDER(FeatureLevel.STANDARD, R.string.fl_shape_builder),
    ADD_SVG(FeatureLevel.STANDARD, R.string.fl_add_svg),
    OBJECT_SETTINGS(FeatureLevel.STANDARD, R.string.fl_object_settings),
    PLATES(FeatureLevel.STANDARD, R.string.fl_plates),
    SNAP(FeatureLevel.STANDARD, R.string.fl_snap_lock),
    MOVE_LOCK(FeatureLevel.STANDARD, R.string.fl_snap_lock),
    ALIGN(FeatureLevel.STANDARD, R.string.fl_align),
    VIEW_SECTION(FeatureLevel.STANDARD, R.string.fl_view_section),
    VIEW_EXTRAS(FeatureLevel.STANDARD, R.string.fl_view_extras),
    MULTI_FILAMENT(FeatureLevel.STANDARD, R.string.fl_multi_filament),
    OVERHANG_VIEW(FeatureLevel.STANDARD, R.string.fl_overhang_view),
    SPLIT(FeatureLevel.STANDARD, R.string.fl_split),
    ASSEMBLE(FeatureLevel.STANDARD, R.string.fl_assemble),
    LAYER_HEIGHT(FeatureLevel.STANDARD, R.string.fl_layer_height),
    BRIM_EARS(FeatureLevel.STANDARD, R.string.fl_brim_ears),
    CALIBRATION(FeatureLevel.STANDARD, R.string.fl_calibration),
    MESH_REPAIR(FeatureLevel.STANDARD, R.string.fl_mesh_repair),
    AI_TOOLS(FeatureLevel.STANDARD, R.string.fl_ai_tools),
    PAINT_SEAM(FeatureLevel.STANDARD, R.string.fl_paint_finish),
    PAINT_FUZZY(FeatureLevel.STANDARD, R.string.fl_paint_finish),
    LAYER_GCODES(FeatureLevel.STANDARD, R.string.fl_layer_gcodes),

    // Everything
    SCULPT(FeatureLevel.EVERYTHING, R.string.fl_sculpt),
    MESH_EDIT(FeatureLevel.EVERYTHING, R.string.fl_mesh_edit),
    PUSH_PULL(FeatureLevel.EVERYTHING, R.string.fl_push_pull),
    MESH_BOOLEAN(FeatureLevel.EVERYTHING, R.string.fl_mesh_tools),
    MESH_SIMPLIFY(FeatureLevel.EVERYTHING, R.string.fl_mesh_tools),
    MESH_DEFORM(FeatureLevel.EVERYTHING, R.string.fl_mesh_tools),
    MESH_BLEND(FeatureLevel.EVERYTHING, R.string.fl_mesh_tools),
    MESH_HOLLOW(FeatureLevel.EVERYTHING, R.string.fl_mesh_tools),
    VOLUMES(FeatureLevel.EVERYTHING, R.string.fl_volumes),
    SCAD_CODE(FeatureLevel.EVERYTHING, R.string.fl_scad_code),
    SCAD_CUSTOMIZER(FeatureLevel.EVERYTHING, R.string.fl_scad_code),
    BUILDER_IMPORT_STL(FeatureLevel.EVERYTHING, R.string.fl_builder_import_stl),
    FILAMENT_MIX(FeatureLevel.EVERYTHING, R.string.fl_filament_mix),
    PYTHON_PLUGINS(FeatureLevel.EVERYTHING, R.string.fl_python_plugins),
    EDGE_MENU(FeatureLevel.EVERYTHING, R.string.fl_edge_menu),
    DESIGN_MODE(FeatureLevel.EVERYTHING, R.string.fl_design_mode),
    TUNING(FeatureLevel.EVERYTHING, R.string.fl_tuning),
    EXPERIMENTAL(FeatureLevel.EVERYTHING, R.string.fl_experimental),
}

fun UiState.shows(f: Feature): Boolean = chrome.featureLevel >= f.level

/** A tool without a feature (None) always shows. */
fun UiState.shows(t: Tool): Boolean = t.feature()?.let { shows(it) } ?: true

fun UiState.showsMenu(id: String): Boolean = featureOfMenuId(id)?.let { shows(it) } ?: true

/** The edge menu is on and its level shows it: the one read every edge-menu entry point uses instead of `chrome.edgeMenu`. */
val UiState.edgeMenuOn: Boolean get() = chrome.edgeMenu && shows(Feature.EDGE_MENU)

/** The feature a plate tool belongs to; null for [Tool.None]. */
fun Tool.feature(): Feature? = when (this) {
    Tool.None -> null
    is Tool.Paint -> when (kind) {
        "color" -> Feature.PAINT_COLOR
        "support" -> Feature.PAINT_SUPPORT
        "seam" -> Feature.PAINT_SEAM
        "fuzzy" -> Feature.PAINT_FUZZY
        else -> Feature.PAINT_COLOR
    }
    is Tool.Sculpt -> Feature.SCULPT
    // A mesh's Push / pull runs Tool.MeshEdit.
    is Tool.MeshEdit -> Feature.MESH_EDIT
    Tool.LayOnFace -> Feature.LAY_ON_FACE
    Tool.Measure -> Feature.MEASURE
    is Tool.Cut -> Feature.CUT
    Tool.LayerHeight -> Feature.LAYER_HEIGHT
    is Tool.BrimEars -> Feature.BRIM_EARS
}

fun RoomTool.feature(): Feature = when (this) {
    RoomTool.SHAPES, RoomTool.SKETCH -> Feature.SHAPE_BUILDER
    RoomTool.PUSH_PULL -> Feature.PUSH_PULL
    RoomTool.RESHAPE -> Feature.SCULPT
    RoomTool.MESH_EDIT -> Feature.MESH_EDIT
}

private val MENU_EXACT: Map<String, Feature> = mapOf(
    "plate.add.svg" to Feature.ADD_SVG,
    "plate.add.part" to Feature.SHAPE_BUILDER,
    "plate.add.calibration" to Feature.CALIBRATION,
    "object.edit_shape" to Feature.SHAPE_BUILDER,
    "object.lay_on_face" to Feature.LAY_ON_FACE,
    "object.cut" to Feature.CUT,
    "object.paint" to Feature.PAINT_COLOR,
    "object.layer_height" to Feature.LAYER_HEIGHT,
    "object.brim_ears" to Feature.BRIM_EARS,
    "object.settings" to Feature.OBJECT_SETTINGS,
    "selection.assemble" to Feature.ASSEMBLE,
    "plate.edit.reshape" to Feature.SCULPT,
    // It runs Tool.MeshEdit().
    "plate.edit.push_pull" to Feature.MESH_EDIT,
    "plate.edit.mesh.boolean" to Feature.MESH_BOOLEAN,
    "plate.edit.mesh.simplify" to Feature.MESH_SIMPLIFY,
    "plate.edit.mesh.deform" to Feature.MESH_DEFORM,
    "plate.edit.mesh.blend" to Feature.MESH_BLEND,
    "plate.edit.mesh.hollow" to Feature.MESH_HOLLOW,
    "plate.edit.mesh.repair" to Feature.MESH_REPAIR,
    "plate.edit.mesh.check" to Feature.MESH_REPAIR,
    "plate.edit.builder" to Feature.SHAPE_BUILDER,
    "plate.arrange.snap" to Feature.SNAP,
    "plate.arrange.move_lock" to Feature.MOVE_LOCK,
    "plate.measure" to Feature.MEASURE,
    "view.section" to Feature.VIEW_SECTION,
    "view.realistic" to Feature.VIEW_EXTRAS,
    "view.layer_lines" to Feature.VIEW_EXTRAS,
    "view.edge_outline" to Feature.VIEW_EXTRAS,
    "view.wireframe" to Feature.VIEW_EXTRAS,
    "view.light" to Feature.VIEW_EXTRAS,
    "view.dimensions" to Feature.VIEW_EXTRAS,
)

private val MENU_PREFIX: Map<String, Feature> = mapOf(
    "selection.align" to Feature.ALIGN,
    "plate.edit.split" to Feature.SPLIT,
    "plate.edit.volume" to Feature.VOLUMES,
    "plate.meshedit" to Feature.MESH_EDIT,
    "reshape" to Feature.SCULPT,
)

/**
 * The feature a menu node id belongs to: an exact id first, then the longest prefix that ends on a dot boundary
 * (`plate.edit.split` covers `plate.edit.split.parts`, not `plate.edit.splitx`). Null for ids no level gates.
 */
fun featureOfMenuId(id: String): Feature? {
    MENU_EXACT[id]?.let { return it }
    var p = id
    while (true) {
        MENU_PREFIX[p]?.let { return it }
        val dot = p.lastIndexOf('.')
        if (dot < 0) return null
        p = p.substring(0, dot)
    }
}

/** [tool] if its feature shows at [level], else [Tool.None]. Like [toolAfterScreenChange], for a level change. */
fun toolAfterLevelChange(tool: Tool, level: FeatureLevel): Tool =
    if (tool.feature()?.let { level >= it.level } ?: true) tool else Tool.None

/** What a level shows, adds over the one below, and hides, as distinct summary strings in registry order. */
data class LevelSummary(@StringRes val shows: List<Int>, @StringRes val adds: List<Int>, @StringRes val hides: List<Int>)

fun levelSummary(level: FeatureLevel): LevelSummary {
    val all = Feature.entries
    return LevelSummary(
        shows = all.filter { it.level <= level }.map { it.summary }.distinct(),
        adds = all.filter { it.level == level }.map { it.summary }.distinct(),
        hides = all.filter { it.level > level }.map { it.summary }.distinct(),
    )
}
