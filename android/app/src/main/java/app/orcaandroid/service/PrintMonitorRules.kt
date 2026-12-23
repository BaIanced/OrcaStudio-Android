package app.orcaandroid.service

import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus

/** What the print monitor makes of its polls: when the job has ended, and how. Holds only its own printer's reports. */
internal class PrintMonitorRules {
    private var idlePolls = 0
    private var missedPolls = 0
    private var last: PrinterStatus? = null

    /** Takes one poll's [status] (null = no answer); false when the monitor should end. */
    fun next(status: PrinterStatus?): Boolean {
        if (status == null) return ++missedPolls < MISSED_POLLS
        missedPolls = 0
        last = status
        if (status.isActive) {
            idlePolls = 0
            return true
        }
        return ++idlePolls < IDLE_POLLS
    }

    /** The finished / stopped / failed job; null when the monitor ended for another reason (it lost the printer). */
    val result: PrinterStatus? get() = last?.takeIf { it.state in ENDED }

    companion object {
        private const val MISSED_POLLS = 6
        private const val IDLE_POLLS = 3
        private val ENDED = setOf(PrinterStatus.State.FINISHED, PrinterStatus.State.STOPPED, PrinterStatus.State.ERROR)

        /** Whether the Device tab, which shows the printer connected through [shown], may show a status read through [monitored]. */
        fun showsInDeviceTab(monitored: PrinterConnection, shown: PrinterConnection?) = shown == monitored
    }
}
