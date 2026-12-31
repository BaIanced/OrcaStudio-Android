package app.orcaandroid.ui

import app.orcaandroid.core.PresetType
import org.json.JSONObject

/** Addresses and logins of a printer: they go into no project or session file (OrcaProject.cpp drop_print_host). */
private val PRINT_HOST_KEYS = setOf("print_host", "print_host_webui", "printhost_apikey", "printhost_cafile", "printhost_user", "printhost_password", "printhost_port")

private const val PRINTER_EDITS = "printerEdits"

/**
 * Writes the unsaved printer edits into the session's note [info]. The session's project holds the edited values, but no project says
 * which of them are edits: a project opened from a file never changes the printer.
 */
internal fun DeviceState.writePrinterEdits(info: JSONObject) {
    val edits = overrides[PresetType.PRINTER].orEmpty() - PRINT_HOST_KEYS
    if (printer != null && edits.isNotEmpty()) info.put(PRINTER_EDITS, JSONObject().put("printer", printer).put("values", JSONObject(edits)))
}

/**
 * The state with the printer edits that [info] noted, if they are for the printer in use. Settings its preset doesn't have (an update took
 * them away) would stop every slice and stay out, and so do values the preset has by now.
 */
internal fun DeviceState.withPrinterEdits(info: JSONObject?): DeviceState {
    val note = info?.optJSONObject(PRINTER_EDITS)?.takeIf { it.optString("printer") == printer } ?: return this
    val values = note.optJSONObject("values") ?: return this
    val preset = presetValues[PresetType.PRINTER].orEmpty()
    val edits = values.keys().asSequence().filter { it in preset && it !in PRINT_HOST_KEYS }.associateWith { values.getString(it) }.filter { (k, v) -> preset[k] != v }
    return if (edits.isEmpty()) this else copy(overrides = overrides + (PresetType.PRINTER to edits))
}
