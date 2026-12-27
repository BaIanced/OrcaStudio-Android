package app.orcaandroid.ui

import android.app.ApplicationExitInfo
import java.io.File

/**
 * Whether an exit record (ApplicationExitInfo, API 30+) means that Android ended the process to free memory. A device that
 * cannot report this ([reported]: ActivityManager.isLowMemoryKillReportSupported) gives a plain SIGKILL instead.
 */
fun endedForMemory(reason: Int, status: Int, reported: Boolean): Boolean =
    reason == ApplicationExitInfo.REASON_LOW_MEMORY || !reported && reason == ApplicationExitInfo.REASON_SIGNALED && status == SIGKILL

private const val SIGKILL = 9

/**
 * A file that exists while a slice the user waits for runs, so the next start can say it was lost when Android ended the
 * app: every ending inside the app calls [clear]. It holds the slicing process's id.
 */
class SliceMarker(private val file: File) {
    fun write(pid: Int) {
        runCatching { file.writeText(pid.toString()) }
    }

    fun clear() {
        runCatching { file.delete() }
    }

    /**
     * The process that was slicing when the app ended (0 if the file cannot be read), or null if none was. Deletes the
     * marker, so it is reported once. A marker of [ownPid] belongs to a slice still running here and stays.
     */
    fun take(ownPid: Int): Int? {
        if (!file.exists()) return null
        val pid = runCatching { file.readText().trim().toInt() }.getOrDefault(0)
        if (pid == ownPid) return null
        clear()
        return pid
    }
}
