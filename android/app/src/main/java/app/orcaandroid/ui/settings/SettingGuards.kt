package app.orcaandroid.ui.settings

import app.orcaandroid.core.OptionDef
import app.orcaandroid.core.PresetType
import app.orcaandroid.ui.Screen

/** Where a notice's "Fix" link leads: an option in the settings editor, or another screen. */
sealed interface NoticeFix {
    data class Option(val type: PresetType, val key: String) : NoticeFix
    /** Sets the process option [key] to [value] at once; when it already has it (an object's own value differs), leads to it like [Option]. */
    data class Set(val key: String, val value: String) : NoticeFix
    data class Go(val screen: Screen) : NoticeFix
    /** Turns or lays the object so it fits the printer ([app.orcaandroid.core.FitIssue]). */
    data class Fit(val issue: app.orcaandroid.core.FitIssue) : NoticeFix
}

/** Curated fix for a slicer message (matched on the untranslated text), null when there is no obvious one. */
fun noticeFix(message: String): NoticeFix? {
    val m = message.lowercase()
    return when {
        "prime tower" in m && "no free spot" in m -> NoticeFix.Option(PresetType.PRINT, "prime_tower_width")
        "spiral" in m && ("vase" in m || "mode" in m) -> NoticeFix.Option(PresetType.PRINT, "spiral_mode")
        "organic support" in m || "tree support" in m -> NoticeFix.Option(PresetType.PRINT, "support_type")
        "support enforcers are used" in m -> NoticeFix.Set("enable_support", "1")
        "nozzle temperatures are incompatible" in m -> NoticeFix.Go(Screen.MORE)
        else -> null
    }
}

/** Whose setting switches supports off for an object. */
enum class SupportsOff { PROCESS, OBJECT }

/**
 * Null when an object gets supports (PrintObject::has_support: enabled, or enforced on the first layers), else whose setting to
 * change. [own]: the object's own values, [process]: the process's; without process values nothing is known yet.
 */
fun supportsOff(own: Map<String, String>, process: (String) -> String?): SupportsOff? {
    val enabled = own["enable_support"] ?: process("enable_support") ?: return null
    if (enabled == "1" || ((own["enforce_support_layers"] ?: process("enforce_support_layers"))?.toIntOrNull() ?: 0) > 0) return null
    return if ("enable_support" in own) SupportsOff.OBJECT else SupportsOff.PROCESS
}

/** A setting change that can damage the printer or a print: confirmed once, or allowed for good ("Always"). */
enum class DangerRule { NOZZLE_TEMP, BED_TEMP, PRINTER_GEOMETRY }

private val GEOMETRY_KEYS = setOf("nozzle_diameter", "z_offset", "extruder_offset")

/**
 * Printer settings fixed by the hardware of a vendor printer (user 2026-11-01): hidden when editing a vendor
 * preset or a user preset inheriting one, unless Expert settings is on. Scratch-built printers show them.
 */
private val VENDOR_FIXED_PRINTER_KEYS = setOf(
    "printable_area", "printable_height", "extruder_printable_area", "extruder_printable_height", "bed_exclude_area", "extruder_offset", "printer_structure", "printer_technology",
    "gcode_flavor", "auxiliary_fan", "support_chamber_temp_control", "support_air_filtration",
)

fun isVendorFixed(type: PresetType, key: String) = type == PresetType.PRINTER && key in VENDOR_FIXED_PRINTER_KEYS

/**
 * Whether an option with [mode] (0 simple, 1 advanced, 2 expert, 3 develop) shows outside Expert settings.
 * [vendorPrinter]: the edited printer preset is (or inherits) a vendor one.
 */
fun shownWithoutExpert(type: PresetType, key: String, mode: Int, vendorPrinter: Boolean) =
    mode <= 1 && !(vendorPrinter && isVendorFixed(type, key))

/**
 * Whether the desktop gives the option a place or a name. The rest are internal keys (drying data of the AMS, hotend
 * heating rates): only Expert settings lists them, by key. [placed]: the desktop's settings pages have it.
 */
fun hasDesktopName(def: OptionDef, placed: Boolean) = placed || def.label.isNotEmpty() || def.fullLabel.isNotEmpty()

/** The rule [value] for [key] breaks, or null. Temperatures look at every number in a vector value. */
fun dangerRule(type: PresetType, key: String, value: String): DangerRule? {
    fun maxNumber() = value.split(',', ';').mapNotNull { it.trim().toDoubleOrNull() }.maxOrNull() ?: 0.0
    return when {
        type == PresetType.PRINTER && key in GEOMETRY_KEYS -> DangerRule.PRINTER_GEOMETRY
        key.startsWith("nozzle_temperature") && maxNumber() > 300 -> DangerRule.NOZZLE_TEMP
        key.contains("plate_temp") && maxNumber() > 110 -> DangerRule.BED_TEMP
        else -> null
    }
}

/** A process change that leaves clumping detection without the prime tower it needs. */
enum class ClumpingQuestion { DETECTION_ON, TOWER_OFF }

/**
 * What the desktop asks before setting [key] to [value] (src-orca src/slic3r/GUI/Tab.cpp:2686 and :2736), or null: clumping
 * detection switched on without a prime tower, or the tower switched off under it. [current]: the process's values.
 */
fun clumpingQuestion(type: PresetType, key: String, value: String, current: (String) -> String?): ClumpingQuestion? = when {
    type != PresetType.PRINT -> null
    key == "enable_wrapping_detection" && value == "1" && current("enable_prime_tower") == "0" -> ClumpingQuestion.DETECTION_ON
    key == "enable_prime_tower" && value == "0" && current("enable_wrapping_detection") == "1" -> ClumpingQuestion.TOWER_OFF
    else -> null
}

/** Characters the desktop's save dialog refuses in a preset name (src-orca src/slic3r/GUI/SavePresetDialog.cpp:186): the name is also the file's. */
const val PRESET_NAME_REFUSED = "<>[]:/\\|?*\""

/**
 * Whether a preset can be saved as [name] (spaces around it don't count). libslic3r only logs a file it couldn't write, so a
 * preset called "PLA 0.4/0.6" would look saved and be gone after a restart.
 */
fun isPresetName(name: String): Boolean = name.isNotBlank() && name.trim().none { it in PRESET_NAME_REFUSED || it.isISOControl() }

/**
 * The process options the desktop sets by itself when others rule them out (src-orca src/slic3r/GUI/ConfigManipulation.cpp:823
 * and :1388) and the slicer doesn't check: extrusion rate smoothing can't read the arcs of arc fitting, and reversing only the
 * inner walls means on every layer, not only over a steep overhang. [value]: the process's values.
 */
fun desktopFixes(value: (String) -> String?): Map<String, String> = buildMap {
    if ((value("max_volumetric_extrusion_rate_slope")?.toDoubleOrNull() ?: 0.0) > 0) put("enable_arc_fitting", "disabled")
    if (value("overhang_reverse_internal_only") == "1") put("overhang_reverse_threshold", "0%")
}.filter { (key, fixed) -> value(key).let { it != null && it != fixed } }

/**
 * The filament [edits] with the filament_diameter that goes with a change of pellet_flow_coefficient, if that is among the options
 * [changed]: the slicer reads only the diameter, and the desktop's filament tab sets it along (src-orca src/slic3r/GUI/Tab.cpp:2500,
 * Preset.hpp:436). A change that sets the diameter itself keeps what it set.
 */
fun withPelletDiameter(changed: Set<String>, edits: Map<String, String>): Map<String, String> {
    if ("pellet_flow_coefficient" !in changed || "filament_diameter" in changed) return edits
    val flow = edits["pellet_flow_coefficient"] ?: return edits - "filament_diameter"
    val diameters = flow.split(',').map { it.trim().toDoubleOrNull()?.takeIf { f -> f > 0 } ?: return edits }
        .map { "%.5f".format(java.util.Locale.ROOT, kotlin.math.sqrt(4 / (Math.PI * it))) }
    return edits + ("filament_diameter" to diameters.joinToString(","))
}

/** Printer options whose change sets bed_exclude_area on a printer with parallel printheads ([parallelHeadsExcludeArea]). */
val PARALLEL_HEAD_KEYS = setOf("parallel_printheads_count", "parallel_printheads_bed_exclude_areas")

/**
 * The bed_exclude_area for [count] parallel printheads, as the desktop's printer tab sets it when the count or the list
 * changes (src-orca src/slic3r/GUI/Tab.cpp:3018): entry count - 1 of parallel_printheads_bed_exclude_areas ([areas], a
 * "strings" value), with its spaces dropped; "" for an empty entry, past the list's end or a count under 1. Null, for no
 * change, unless [supported] (support_parallel_printheads) is "1", or when the count or the list can't be read. Only
 * the Elegoo OrangeStorm Giga sets the list among the bundled printers: nothing, then 400 or 200 mm off its left side.
 */
fun parallelHeadsExcludeArea(supported: String?, count: String?, areas: String?): String? {
    if (supported != "1") return null
    val n = count?.trim()?.toIntOrNull() ?: return null
    val list = parseStrings(areas.orEmpty()) ?: return null
    return if (n < 1) "" else list.getOrNull(n - 1)?.filterNot { it.isWhitespace() }.orEmpty()
}

/**
 * The printer [edits] with the bed_exclude_area that goes with a change of the options [changed] ([PARALLEL_HEAD_KEYS]);
 * [preset] = the preset's own values. A change that sets bed_exclude_area itself keeps what it set.
 */
fun withParallelHeadsArea(changed: Set<String>, edits: Map<String, String>, preset: Map<String, String>): Map<String, String> {
    if ("bed_exclude_area" in changed || changed.none { it in PARALLEL_HEAD_KEYS }) return edits
    fun v(k: String) = edits[k] ?: preset[k]
    val area = parallelHeadsExcludeArea(v("support_parallel_printheads"), v("parallel_printheads_count"),
        v("parallel_printheads_bed_exclude_areas")) ?: return edits
    return if (preset["bed_exclude_area"] == area) edits - "bed_exclude_area" else edits + ("bed_exclude_area" to area)
}
