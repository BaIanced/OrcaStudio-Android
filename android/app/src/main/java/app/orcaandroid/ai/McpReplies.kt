package app.orcaandroid.ai

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Plate
import app.orcaandroid.core.Tuning
import app.orcaandroid.scad.ShapeDesign

/*
 * What an edit tool's reply lists: the difference between the state before and after the call (CONTRIBUTING.md,
 * "MCP tools"). Pure functions, so that they are tested on the JVM.
 */

/**
 * settings_edit: what became of the unsaved edits, [before] to [after]. [show] puts a value in reply form, [preset] has the
 * preset's own values, [disabled] the settings other settings grey out now ([disabledBefore]: before the call).
 */
internal fun settingChanges(
    before: Map<String, String>, after: Map<String, String>, preset: Map<String, String>,
    disabledBefore: Set<String>, disabled: Set<String>, show: (String, String) -> String,
): List<String> = buildList {
    for (k in (before.keys + after.keys)) {
        val v = after[k]
        if (before[k] == v) continue
        val own = preset[k]?.let { show(k, it) }
        if (v == null) add("$k reset to the preset's $own")
        else add("$k = ${show(k, v)} (preset: $own)" + if (k in disabled) " - greyed out by other settings, has no effect now" else "")
    }
    // Other edits that this call put out of effect.
    for (k in after.keys) if (before[k] == after[k] && k in disabled && k !in disabledBefore)
        add("$k (unsaved edit) is greyed out by other settings now")
}

/** The line for slice results that a call dropped, or null. Plates are 0-based. */
internal fun slicesCleared(before: Set<Int>, after: Set<Int>): String? = (before - after).sorted().takeIf { it.isNotEmpty() }
    ?.let { p -> "Slice result${if (p.size > 1) "s" else ""} of plate${if (p.size > 1) "s" else ""} ${p.joinToString { "${it + 1}" }} cleared." }

/** What a preset switch can change besides the preset asked for. [edits] are labelled "process key" / "filament 2 key". */
internal data class PresetState(
    val print: String?, val filaments: List<FilamentSlot>, val edits: List<String>, val sliced: Set<Int>,
    val plateWidth: Float, val plateDepth: Float,
)

/** preset_select: what followed the switch. [picked] (0-based slot, or "process") was asked for and is not repeated. */
internal fun presetFollowers(before: PresetState, after: PresetState, pickedSlot: Int? = null, pickedProcess: Boolean = false): List<String> = buildList {
    if (!pickedProcess && before.print != after.print) add("Process: ${before.print} -> ${after.print}")
    val a = before.filaments
    val b = after.filaments
    if (a.size != b.size) add("Filament slots: ${a.size} -> ${b.size}")
    for (i in b.indices) {
        val old = a.getOrNull(i)
        val new = b[i]
        if (i != pickedSlot && old?.preset != new.preset) add("Filament ${i + 1}: ${old?.preset?.let { "$it -> " } ?: ""}${new.preset}")
        if (old != null && old.color != new.color) add("Filament ${i + 1} colour: ${old.color ?: "none"} -> ${new.color ?: "none"}")
    }
    val dropped = before.edits - after.edits.toSet()
    if (dropped.isNotEmpty()) add("Dropped unsaved edits: ${dropped.joinToString()}")
    if (before.plateWidth != after.plateWidth || before.plateDepth != after.plateDepth)
        add("Plate size ${n(after.plateWidth)} x ${n(after.plateDepth)} mm")
    slicesCleared(before.sliced, after.sliced)?.let(::add)
}

/** filament_slots: the slots added or removed ([removed]: the 0-based slot taken out, null for a new count). */
internal fun slotChanges(before: List<FilamentSlot>, after: List<FilamentSlot>, removed: Int?): List<String> = buildList {
    fun slot(i: Int, f: FilamentSlot) = "slot ${i + 1} (${f.preset}${f.color?.let { ", $it" } ?: ""})"
    fun lost(f: FilamentSlot) = if (f.overrides.isEmpty()) "" else " with its unsaved edits ${f.overrides.keys.joinToString()}"
    if (before.size == after.size) add("Filament slots unchanged: ${after.size}.")
    else add("Filament slots: ${before.size} -> ${after.size}.")
    if (removed != null) {
        before.getOrNull(removed)?.let { add("Removed ${slot(removed, it)}${lost(it)}${if (removed < after.size) "; later slots moved up" else ""}.") }
    } else {
        for (i in before.size until after.size) add("Added ${slot(i, after[i])}.")
        for (i in after.size until before.size) add("Removed ${slot(i, before[i])}${lost(before[i])}.")
    }
}

/** tuning_set: the knobs that moved, and the asked ones that the range cut short. Values are by knob key. */
internal fun knobChanges(knobs: List<Tuning.Knob>, before: Map<String, Float>, after: Map<String, Float>, asked: Map<String, Float>): List<String> =
    knobs.mapNotNull { k ->
        val old = before.getValue(k.key)
        val new = after.getValue(k.key)
        val clamped = asked[k.key]?.let { it < k.min || it > k.max } == true
        if (old == new && !clamped) return@mapNotNull null
        "${k.key} = ${Tuning.fmt(new)}${k.unit}" + (if (old != new) " (was ${Tuning.fmt(old)})" else "") +
            if (clamped) " (clamped to ${Tuning.fmt(k.min)}..${Tuning.fmt(k.max)})" else ""
    }

/** The prime towers as lines keyed by plate, for the plate edits' diff; x / y as the prime_tower tool takes them. */
internal fun towerLines(plates: List<Plate>): Map<String, String> = plates.mapNotNull { p ->
    p.tower?.let { t ->
        "prime tower of plate ${p.index + 1}" to "prime tower of plate ${p.index + 1}: x ${n(t[0])}, y ${n(t[1])}, ${n(t[2])} x ${n(t[3])} mm (bed coordinates)"
    }
}.toMap()

/** The lines of [after] that are new or differ from [before], then the keys that are gone. */
internal fun changedLines(before: Map<String, String>, after: Map<String, String>): List<String> =
    after.filter { (k, l) -> before[k] != l }.values + before.keys.filter { it !in after }.map { "$it: removed" }

private fun n(x: Float) = ShapeDesign.n(x.toDouble())
