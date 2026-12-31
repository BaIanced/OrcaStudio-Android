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

    /** The open host and the calls to it, one at a time. All fields are guarded by [LiveHost]'s monitor. */
    private class Slot {
        val turn = Mutex()
        var live: Pair<PrinterConnection, PrintHost>? = null
        /** The calls that have or wait for their turn. */
        var calls = 0
        var poll: Poll? = null
    }

    /** A running status poll. [over]: a call for another printer came, its answer is of no use any more. */
    private class Poll(val connection: PrinterConnection, var over: Boolean = false)

    private var slot = Slot()

    /** The calls that run or wait. */
    internal val waiting get() = synchronized(this) { slot.calls }

    /** Keeps the host of [use] open while [block] runs. */
    suspend fun hold(block: suspend () -> Unit) {
        val me = Any()
        holder.set(me)
        try {
            block()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                while (true) {
                    val s = synchronized(this@LiveHost) { slot }
                    val current = s.turn.withLock {
                        synchronized(this@LiveHost) { s === slot }.also { if (it && holder.compareAndSet(me, null)) closeLive(s) }
                    }
                    if (current) break
                }
            }
        }
    }

    /**
     * Runs [call] once it is the only one on its slot. It does not wait for a status poll of another printer, which can take many
     * seconds when that one is off: the poll's host is closed and it ends by itself. A command or an upload is always waited for.
     */
    private suspend fun <T> inTurn(connection: PrinterConnection, call: (Slot) -> T): T {
        var overtaken: PrintHost? = null
        val mine = synchronized(this) {
            slot.poll?.takeIf { it.connection != connection && !it.over }?.let { poll ->
                poll.over = true
                overtaken = slot.live?.second
                slot.live = null
                // Behind the poll may be a command for the old printer: that one goes first, on a connection of its own.
                if (slot.calls == 1) slot = Slot()
            }
            slot.also { it.calls++ }
        }
        overtaken?.close()
        try {
            return mine.turn.withLock {
                try {
                    call(mine)
                } finally {
                    // Left behind meanwhile: nobody else would close it.
                    if (synchronized(this) { mine !== slot }) closeLive(mine)
                }
            }
        } finally {
            synchronized(this) { mine.calls-- }
        }
    }

    /** The open host of [s] when it is the one for [connection], else a new one. */
    private fun hostOn(s: Slot, connection: PrinterConnection): PrintHost {
        synchronized(this) { s.live }?.takeIf { it.first == connection }?.let { return it.second }
        closeLive(s)
        return create(connection).also { synchronized(this) { s.live = connection to it } }
    }

    private fun closeLive(s: Slot) = synchronized(this) { s.live.also { s.live = null } }?.second?.close()

    suspend fun <T> use(connection: PrinterConnection, block: (PrintHost) -> T): T = withContext(Dispatchers.IO) {
        if (holder.get() == null) once(connection, block)
        // The hold may have ended during the wait: nobody would close a host opened now.
        else inTurn(connection) { s -> if (holder.get() == null) once(connection, block) else block(hostOn(s, connection)) }
    }

    /** [use] to read the status: a call for another printer breaks it off, then this gives null. */
    suspend fun <T : Any> poll(connection: PrinterConnection, block: (PrintHost) -> T): T? = withContext(Dispatchers.IO) {
        if (holder.get() == null) once(connection, block)
        else inTurn(connection) { s ->
            if (holder.get() == null) return@inTurn once(connection, block)
            val poll = Poll(connection)
            fun over() = synchronized(this@LiveHost) { poll.over }
            synchronized(this@LiveHost) { s.poll = poll }
            try {
                val host = hostOn(s, connection)
                val result = if (over()) null else block(host)
                result.takeUnless { over() }
            } finally {
                synchronized(this@LiveHost) { s.poll = null }
            }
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
            withContext(Dispatchers.IO) { if (holder.get() == null) me.run(connection, block) else inTurn(connection) { me.run(connection, block) } }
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
