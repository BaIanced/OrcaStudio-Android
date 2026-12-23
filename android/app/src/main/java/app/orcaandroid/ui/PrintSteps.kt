package app.orcaandroid.ui

import app.orcaandroid.core.PrintHistoryEntry
import app.orcaandroid.core.SliceResult
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus

/** The printer a file goes to, fixed when the user tapped Print or Send: the selected printer may change meanwhile. */
internal class PrintTarget(val printer: String, val connection: PrinterConnection)

/** What follows after the printer was asked for its loaded trays. */
internal enum class TrayStep {
    /** Nothing to map: start the print. */
    SEND,

    /** Ask which tray each filament prints from. */
    ASK,

    /** The printer did not report its trays: a print started now would run without the AMS, unasked. */
    NO_ANSWER,

    /** Another printer is connected by now: its user would answer the question for the wrong one. */
    PRINTER_CHANGED,
}

internal fun trayStep(status: PrinterStatus?, readFrom: PrinterConnection, shown: PrinterConnection?): TrayStep = when {
    !readFrom.type.isBambu -> TrayStep.SEND
    !hasFullReport(status) && status?.trays.isNullOrEmpty() -> TrayStep.NO_ANSWER
    status?.trays.isNullOrEmpty() -> TrayStep.SEND
    shown != readFrom -> TrayStep.PRINTER_CHANGED
    else -> TrayStep.ASK
}

/**
 * Whether [status] comes from a complete Bambu report, so that "no trays" in it means that none are loaded. The host returns
 * what it has when the report does not come in time: nothing, or the few fields of a report of changes.
 */
private fun hasFullReport(status: PrinterStatus?) = status != null && status.state != PrinterStatus.State.OFFLINE &&
    status.progress != null && status.nozzleTemp != null && status.bedTemp != null

internal val HostType.isBambu get() = this == HostType.BAMBU || this == HostType.BAMBU_SIGNED

/** The history entry of the shown [result], taken before the upload; its id, time and file are set once it was sent. */
internal fun historyEntry(device: DeviceState, result: SliceResult, name: String, sentName: String, started: Boolean) = PrintHistoryEntry(
    id = "", time = 0, name = name, printer = device.printer.orEmpty(), started = started, seconds = result.printTimeSeconds,
    grams = result.filamentGrams, cost = result.cost, filaments = device.filaments.map { it.preset }, fileName = "", sentName = sentName, thumbnail = null,
)
