package app.orcaandroid.net

import java.io.IOException

/** The user cancelled the upload before the printer had the job. */
class UploadCancelledException : IOException("The upload was cancelled")

/** Ends one upload from another thread. */
internal class UploadCancel {
    private var cancelled = false
    private var stop: (() -> Unit)? = null

    val isCancelled get() = synchronized(this) { cancelled }

    fun cancel() {
        val s = synchronized(this) { cancelled = true; stop }
        runCatching { s?.invoke() }
    }

    fun check() { if (isCancelled) throw UploadCancelledException() }

    /** Runs [block]; a [cancel] meanwhile calls [stop] to break off its blocking calls, and the error this causes becomes [UploadCancelledException]. */
    fun <T> run(stop: () -> Unit, block: () -> T): T {
        synchronized(this) { check(); this.stop = stop }
        try {
            return block()
        } catch (e: IOException) {
            check()
            throw e
        } finally {
            synchronized(this) { this.stop = null }
        }
    }
}
