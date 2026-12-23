package app.orcaandroid.ui.device

import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.UploadCancelledException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The host the Device tab keeps open between its polls; without a [hold], each [use] opens and closes its own. */
internal class LiveHost(private val create: (PrinterConnection) -> PrintHost) {
    /** The newest [hold]. After an edit of the connection the old one ends while the next already runs, and must leave its host open. */
    private val holder = AtomicReference<Any?>()
    private val lock = Mutex()
    private var live: Pair<PrinterConnection, PrintHost>? = null

    /** Keeps the host of [use] open while [block] runs. */
    suspend fun hold(block: suspend () -> Unit) {
        val me = Any()
        holder.set(me)
        try {
            block()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                lock.withLock {
                    if (holder.compareAndSet(me, null)) {
                        live?.second?.close()
                        live = null
                    }
                }
            }
        }
    }

    suspend fun <T> use(connection: PrinterConnection, block: (PrintHost) -> T): T = withContext(Dispatchers.IO) {
        if (holder.get() == null) once(connection, block)
        else lock.withLock {
            // The hold may have ended during the wait: nobody would close a host opened now.
            if (holder.get() == null) return@withLock once(connection, block)
            val held = live?.takeIf { it.first == connection }?.second ?: run {
                live?.second?.close()
                live = null
                create(connection).also { live = connection to it }
            }
            block(held)
        }
    }

    /** One upload, which [cancelUpload] can end. */
    private inner class Upload {
        private var cancelled = false
        private var host: PrintHost? = null

        fun cancel() = synchronized(this) { cancelled = true; host }?.cancelUpload()

        fun <T> run(connection: PrinterConnection, block: (PrintHost) -> T): T = once(connection) {
            synchronized(this) {
                if (cancelled) throw UploadCancelledException()
                host = it
            }
            block(it)
        }
    }

    private val uploading = AtomicReference<Upload?>()

    /**
     * As [use] for an upload, on a host of its own; the polls wait for it. [cancelUpload] ends it with an [UploadCancelledException],
     * unless the printer has the job already: then [block] ends as usual.
     */
    suspend fun <T> upload(connection: PrinterConnection, block: (PrintHost) -> T): T {
        val me = Upload()
        uploading.set(me)
        return try {
            withContext(Dispatchers.IO) { if (holder.get() == null) me.run(connection, block) else lock.withLock { me.run(connection, block) } }
        } finally {
            uploading.compareAndSet(me, null)
        }
    }

    suspend fun cancelUpload() {
        withContext(Dispatchers.IO) { uploading.get()?.cancel() }
    }

    private fun <T> once(connection: PrinterConnection, block: (PrintHost) -> T): T {
        val host = create(connection)
        return try { block(host) } finally { host.close() }
    }
}
