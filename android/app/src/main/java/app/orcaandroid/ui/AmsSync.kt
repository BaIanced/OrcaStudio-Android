package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.TraySource
import app.orcaandroid.net.PrinterTray

/** The slots of an AMS sync, the picks that still hold ([app.orcaandroid.core.AppSettings.trayPicks]) and what the user is told of the others. */
internal data class SyncedSlots(val slots: List<FilamentSlot>, val picks: Map<String, Pair<String, String>>, val replaced: List<String>)

/**
 * The [slots] the engine made of [trays] with the user's own picks for them. A tray that still reports the filament and colour it had
 * when the user picked a preset for it keeps that pick; a changed tray (another spool: RFID, or set on the printer) takes the sync's
 * preset and the old pick is dropped. Never-picked trays keep the sync's preset. [types]: preset -> material, of the presets for the
 * printer; [prefer]: the setting "Keep my filament picks per AMS slot".
 */
internal fun syncedSlots(slots: List<FilamentSlot>, trays: List<PrinterTray>, serial: String, picks: Map<String, Pair<String, String>>,
                         types: Map<String, String>, prefer: Boolean): SyncedSlots {
    // One slot per tray, in order.
    if (slots.size != trays.size) return SyncedSlots(slots, picks, emptyList())
    val left = picks.toMutableMap()
    val replaced = mutableListOf<String>()
    val result = slots.mapIndexed { i, slot ->
        val t = trays[i]
        val src = TraySource("$serial/${t.amsId}/${t.slotId}", "${t.filamentId} ${t.color}", slot.preset)
        val pick = left[src.key]
        if (pick != null && pick.first != src.loaded) left.remove(src.key)
        var keep = pick?.takeIf { it.first == src.loaded && prefer && it.second in types }
        // A pick of another material type than the tray holds would fail to slice: the sync's preset wins.
        if (keep != null && types[slot.preset].orEmpty().isNotEmpty() && !types[keep.second].equals(types[slot.preset], true)) {
            replaced += "${i + 1}: ${keep.second} -> ${slot.preset}"
            left.remove(src.key)
            keep = null
        }
        slot.copy(preset = keep?.second ?: slot.preset, source = src)
    }
    return SyncedSlots(result, left, replaced)
}
