package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterInfo
import app.orcaandroid.core.ProjectInfo

// What an opened project does to the printer and the filament slots (FileController.loadProjectFile).

/** The printer a project opens with; [kept]: the app's own, although the project is for another one. */
internal data class ProjectPrinter(val name: String?, val kept: Boolean)

/**
 * A project the user opens keeps the printer [current]: a file for another printer or nozzle would slice for the wrong machine.
 * Only the [restore] of the app's own session brings its printer back, when it is still one of [printers].
 */
internal fun projectPrinter(project: String, current: String?, printers: List<PrinterInfo>, restore: Boolean): ProjectPrinter {
    val own = printers.firstOrNull { it.name == project }?.name
    return ProjectPrinter(if (restore) own ?: current else current ?: own, !restore && project.isNotBlank() && current != null && project != current)
}

/** The filament slots of the project itself, each with a colour. One that is no mix says so ([Mix.IS_MIXED] "0") until [withProject]. */
internal fun ProjectInfo.slots(): List<FilamentSlot> = PresetController.withColors(filaments.mapIndexed { i, name ->
    FilamentSlot(name, filamentColors.getOrNull(i)?.ifBlank { null }, filamentOverrides.getOrNull(i).orEmpty())
})

/** Whether the slots of an opened project and the user's differ, so that the user has to say which to keep. */
internal fun slotsDiffer(mine: List<FilamentSlot>, project: List<FilamentSlot>): Boolean =
    project.isNotEmpty() && mine.isNotEmpty() && project.map { it.preset to it.color } != mine.map { it.preset to it.color }

/**
 * The slots by the user's choice [mode]: "mine" (all of them), "both" or the project's. The project's objects name them by number, so
 * there are never fewer than the project has.
 */
internal fun chosenSlots(mode: String, mine: List<FilamentSlot>, project: List<FilamentSlot>): List<FilamentSlot> = when (mode) {
    "mine" -> List(maxOf(mine.size, project.size)) { mine.getOrNull(it) ?: mine.last() }
    // Both: the project's slots stay where its objects use them; mine that it lacks come after.
    "both" -> {
        fun inProject(m: FilamentSlot) = project.indexOfFirst { it.preset == m.preset && it.color.equals(m.color, true) }
        val added = mine.indices.filter { inProject(mine[it]) < 0 }
        // A mix of mine names its parts by the numbers they had.
        project + added.map { i -> mine[i].withMixParts { c -> mine.getOrNull(c - 1)?.let { inProject(it).takeIf { at -> at >= 0 } ?: (project.size + added.indexOf(c - 1)) }?.plus(1) ?: c } }
    }
    else -> project
}

/**
 * The state with the project's [slots] and process [edits], after its presets were selected: a filament this printer does not have
 * becomes the first slot's, with the colour and edits of its own slot.
 */
internal fun DeviceState.withProject(slots: List<FilamentSlot>, edits: Map<String, String>): DeviceState = copy(
    filaments = if (slots.isEmpty()) filaments else slots.mapIndexed { i, f ->
        // Keep the AMS tray, surface look and mix selectPrinterNow found for the slot.
        val same = filaments.getOrNull(i)?.takeIf { it.preset == f.preset }
        if (setup?.filaments?.any { it.name == f.preset } == true) f.copy(source = same?.source, look = same?.look, overrides = Mix.carry(f, same))
        else f.copy(preset = filaments.first().preset)
    }.map { if (Mix.isMixed(it)) it else it.copy(overrides = it.overrides - Mix.KEYS) },
    overrides = if (edits.isEmpty()) overrides else overrides + (PresetType.PRINT to edits),
)
