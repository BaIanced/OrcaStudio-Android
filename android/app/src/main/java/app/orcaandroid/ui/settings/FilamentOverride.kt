package app.orcaandroid.ui.settings

/** The filament options that replace one of the printer or the process, "nil" when they don't (PrintConfig.cpp is_filament_extruder_override_key). */
private val OVERRIDES = setOf(
    "retraction_length", "z_hop", "z_hop_types", "retract_lift_above", "retract_lift_below", "retract_lift_enforce", "retraction_speed",
    "deretraction_speed", "retract_restart_extra", "retraction_minimum_travel", "retract_length_toolchange", "retract_restart_extra_toolchange",
    "wipe_distance", "retract_when_changing_layer", "wipe", "retract_before_wipe", "retract_after_wipe", "long_retractions_when_cut",
    "retraction_distances_when_cut", "retract_length_nc", "ironing_flow", "ironing_spacing", "ironing_inset", "ironing_speed",
)

/** The printer or process option that filament option [key] replaces; null for any other option. */
internal fun overriddenKey(key: String): String? = key.removePrefix("filament_").takeIf { it != key && it in OVERRIDES }

/** Whether filament option value [value] leaves it to the printer, for every nozzle. */
internal fun isUnset(value: String): Boolean = value.split(',').all { it.trim() == "nil" }

/** [value] for a filament option with as many entries as [like]: the first nozzle's, repeated. */
internal fun entriesLike(like: String, value: String): String = List(like.split(',').size) { value.substringBefore(',').trim() }.joinToString(",")
