package app.orcaandroid.net

import java.io.IOException

/** The user cancelled the upload before the printer had the job. */
class UploadCancelledException : IOException("The upload was cancelled")

/** Ends one upload from another thread. */
internal class UploadCancel {
    private var cancelled = false
    private var stop: (() -> Unit)? = null
    /** A [cancel] has broken off, or is about to, what [run] did. */
    private var stopped = false

    val isCancelled get() = synchronized(this) { cancelled }

    fun cancel() {
        val s = synchronized(this) { cancelled = true; if (stop != null) stopped = true; stop }
        runCatching { s?.invoke() }
    }

    fun check() { if (isCancelled) throw UploadCancelledException() }

    /**
     * Runs [block]; a [cancel] meanwhile calls [stop] to break off its blocking calls, and ends this with an [UploadCancelledException], also
     * in the last moment of [block]: what [stop] closed is of no use any more.
     */
    fun <T> run(stop: () -> Unit, block: () -> T): T {
        synchronized(this) { check(); this.stop = stop }
        val result = try {
            block()
        } catch (e: IOException) {
            check()
            throw e
        } finally {
            synchronized(this) { this.stop = null }
        }
        if (synchronized(this) { stopped }) throw UploadCancelledException()
        return result
    }
}
