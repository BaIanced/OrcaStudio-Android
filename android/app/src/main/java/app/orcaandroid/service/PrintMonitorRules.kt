package app.orcaandroid.service

import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus

/** What the print monitor makes of its polls: when the job has ended, and how. Holds only its own printer's reports. */
internal class PrintMonitorRules(
    /** A print was just sent: an idle printer may only be slow to start it. */
    private val awaitStart: Boolean = true,
    /** The job was seen running by the monitor this one takes over from. */
    seenBefore: Boolean = false,
) {
    private var idlePolls = 0
    private var missedPolls = 0
    /** Whether the job has been seen running or paused. */
    var seenActive = seenBefore
        private set
    private var last: PrinterStatus? = null

    /** Whether the printer has not answered for a while; the monitor then asks less often. */
    val lost get() = missedPolls >= LOST_AFTER

    /** How long to wait before the next poll. */
    val delayMs get() = if (lost) LOST_POLL_MS else POLL_MS

    /** Takes one poll's [status] (null or OFFLINE = no answer); false when the monitor should end. */
    fun next(status: PrinterStatus?): Boolean {
        if (status == null || status.state == PrinterStatus.State.OFFLINE) return ++missedPolls < LOST_AFTER + LOST_POLLS
        missedPolls = 0
        last = status
        if (status.isActive) {
            idlePolls = 0
            seenActive = true
            return true
        }
        // A printer slow to start still reports idle, or how the job before this one ended.
        return ++idlePolls < if (seenActive || !awaitStart) IDLE_POLLS else START_POLLS
    }

    /** The finished / stopped / failed job; null when it was never seen running, or the monitor lost the printer. */
    val result: PrinterStatus? get() = last?.takeIf { seenActive && it.state in ENDED }

    companion object {
        private const val POLL_MS = 5_000L
        private const val LOST_POLL_MS = 30_000L
        private const val LOST_AFTER = 6
        /** At [LOST_POLL_MS] half an hour: longer than a Wi-Fi drop, short enough for the battery. */
        private const val LOST_POLLS = 60
        private const val IDLE_POLLS = 3
        /** How long a print may take to show as running: 5 minutes. */
        private const val START_POLLS = 60
        private val ENDED = setOf(PrinterStatus.State.FINISHED, PrinterStatus.State.STOPPED, PrinterStatus.State.ERROR)

        /** Whether the Device tab, which shows the printer connected through [shown], may show a status read through [monitored]. */
        fun showsInDeviceTab(monitored: PrinterConnection, shown: PrinterConnection?) = shown == monitored
    }
}
