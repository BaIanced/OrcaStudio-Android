package app.orcaandroid.core

import java.io.File

/**
 * A marker file that exists while the saved session is being loaded, holding the number of the attempt. A load that
 * ends the process (a native crash, or Android killing it for memory) leaves the marker behind, so the next start
 * knows. No Android or engine types, so it runs in JVM tests.
 */
class RestoreGuard(private val marker: File) {
    /**
     * Call before the load. False when [MAX_ATTEMPTS] attempts in a row never came back: do not load again. A marker
     * that cannot be read counts as one attempt.
     */
    fun begin(): Boolean {
        val lost = if (!marker.exists()) 0 else runCatching { marker.readText().trim().toInt() }.getOrDefault(1).coerceAtLeast(1)
        if (lost >= MAX_ATTEMPTS) return false
        // Without room for the marker the load still runs, unguarded.
        runCatching { marker.writeText((lost + 1).toString()) }
        return true
    }

    /** Call once the load came back, whether it worked or not. */
    fun end() {
        marker.delete()
    }

    companion object {
        /** The first load and one retry: the user closing the app during a long load leaves the marker too. */
        const val MAX_ATTEMPTS = 2
    }
}
