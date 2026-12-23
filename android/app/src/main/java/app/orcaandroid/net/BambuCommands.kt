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

        /** Whether the state shows that the print [name] started; never when it ran already [before] the command. */
        fun printStarted(name: String, before: PrinterStatus): (PrinterStatus) -> Boolean {
            val ran = before.isActive && before.file == name
            return { !ran && it.isActive && it.file == name }
        }
    }
}
