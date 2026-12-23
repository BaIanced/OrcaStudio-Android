package app.orcaandroid.net

import java.io.IOException
import org.json.JSONObject

/** The command was sent, but the printer neither answered it nor showed its effect. It may still have been carried out. */
internal class NotConfirmedException(message: String) : IOException(message)

/**
 * Sends {"print": ...} commands and finds out what became of them, for [BambuHost] and [ObnHost].
 * [request] sends a payload and returns the report the answer arrives in; [pump] delivers queued reports.
 */
internal class BambuCommands(
    private val replyMs: Long,
    private val confirmMs: Long,
    private val pump: () -> Unit = {},
    private val request: (JSONObject) -> BambuReport,
) {
    /** Sends [print]; returns the printer's reply, null if none came. Throws when the printer refuses. [report]: where an old answer may be. */
    fun send(print: JSONObject, report: BambuReport): JSONObject? = exchange(print, report) { _, _ -> }

    /** As [send], but without a reply the printer's state must show [done]; else throws [NotConfirmedException]. */
    fun sendConfirmed(print: JSONObject, report: BambuReport, done: (PrinterStatus) -> Boolean) {
        exchange(print, report) { sentTo, reply -> confirm(print.optString("command"), sentTo, reply, done) }
    }

    private fun exchange(print: JSONObject, report: BambuReport, silent: (BambuReport, (BambuReport) -> JSONObject?) -> Unit): JSONObject? {
        val seq = BambuReport.nextSequence()
        val name = print.optString("command")
        // Another app's command (the desktop counts from 20000 too) may have left an answer under this number.
        report.reply(seq, name)
        val sentTo = request(JSONObject().put("print", JSONObject(print.toString()).put("sequence_id", seq)))
        var reply: JSONObject? = null
        sentTo.await(replyMs, pump) { sentTo.reply(seq, name)?.also { reply = it } != null }
        reply?.let { throwIfRefused(name, it) } ?: silent(sentTo) { it.reply(seq, name) }
        return reply
    }

    /** The state in a new complete report, for [printStarted]; null when the printer sends none in time. Sends no command. */
    fun freshStatus(report: BambuReport): PrinterStatus? {
        val before = report.fullCount
        val now = request(BambuReport.pushAll())
        val seen = if (now === report) before else 0
        return if (now.await(replyMs, pump) { now.fullCount > seen }) now.status() else null
    }

    /** Waits for a late [reply] to [name], or for a complete report (and the changes after it) that shows [done]. */
    fun confirm(name: String, report: BambuReport, reply: (BambuReport) -> JSONObject?, done: (PrinterStatus) -> Boolean) {
        val before = report.fullCount
        var late: JSONObject? = null
        val known = try {
            // Another report when the connection served another printer meanwhile.
            val now = request(BambuReport.pushAll())
            val seen = if (now === report) before else 0
            now.await(confirmMs, pump) { reply(now)?.also { late = it } != null || (now.fullCount > seen && done(now.status())) }
        } catch (_: IOException) {
            // The connection is gone, but the command was sent before that.
            false
        }
        late?.let { throwIfRefused(name, it) }
        if (!known) throw NotConfirmedException(
            if (name == PRINT) "The printer has not confirmed the print. Check on the printer whether it started before you send it again."
            else "The printer has not confirmed \"$name\". Check on the printer whether it worked.")
    }

    private fun throwIfRefused(name: String, reply: JSONObject) {
        if (!BambuReport.refused(reply)) return
        val reason = reply.optString("reason").ifBlank { reply.optString("err_code") }
        throw IOException("The printer refused \"$name\"" + if (reason.isNotBlank()) ": $reason" else "")
    }

    companion object {
        const val PRINT = "project_file"

        fun jobCommand(action: PrintHost.JobAction): JSONObject = JSONObject().put("param", "").put("command", when (action) {
            PrintHost.JobAction.PAUSE -> "pause"
            PrintHost.JobAction.RESUME -> "resume"
            PrintHost.JobAction.CANCEL -> "stop"
        })

        /** Whether the printer's state shows that [action] was carried out. */
        fun shows(action: PrintHost.JobAction, s: PrinterStatus): Boolean = when (action) {
            PrintHost.JobAction.PAUSE -> s.state == PrinterStatus.State.PAUSED
            PrintHost.JobAction.RESUME -> s.state == PrinterStatus.State.PRINTING
            PrintHost.JobAction.CANCEL -> !s.isActive && s.state != PrinterStatus.State.OFFLINE
        }

        /** Whether the printer's state shows what the manual command [print] ([PrinterControl]) asked for; never for a move, which it does not report. */
        fun shows(print: JSONObject, s: PrinterStatus): Boolean {
            val param = print.optString("param").trim()
            fun number(prefix: String) = param.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.toFloatOrNull()
            if (print.optString("command") == "print_speed") return s.speedLevel != null && s.speedLevel == param.toIntOrNull()
            number("M104 S")?.let { return s.nozzleTarget == it }
            number("M140 S")?.let { return s.bedTarget == it }
            // Some models report the fan in 15 steps only.
            number("M106 P1 S")?.let { return s.partFan != null && kotlin.math.abs(s.partFan - it * 100 / 255) <= 7 }
            return false
        }

        /** Whether the state shows that [command] answered [alert], which the printer showed in the state [before]. */
        fun answered(command: JSONObject, alert: PrinterAlert, before: PrinterStatus): (PrinterStatus) -> Boolean {
            val action = when (command.optString("command")) {
                "resume" -> PrintHost.JobAction.RESUME
                "stop" -> PrintHost.JobAction.CANCEL
                else -> null
            }?.takeIf { !shows(it, before) }
            return { s ->
                s.state != PrinterStatus.State.OFFLINE && (s.alerts.none { it.code == alert.code } || action != null && shows(action, s))
            }
        }

        /** Whether the state shows that the print [name] started; never when it ran already [before] the command, or may have (null: not known). */
        fun printStarted(name: String, before: PrinterStatus?): (PrinterStatus) -> Boolean {
            val ran = before == null || before.isActive && before.file == name
            return { !ran && it.isActive && it.file == name }
        }
    }
}
