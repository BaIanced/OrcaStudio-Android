package app.orcaandroid.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield

/** Makes arriving imports take turns, in order, and wait while a project open (and its questions) is under way. */
class ImportGate {
    private val holds = MutableStateFlow(0)
    private val queue = Mutex()

    /** Keeps imports waiting while [block] runs. May be used inside [enter]; [block] must not call [enter]. */
    suspend fun <T> hold(block: suspend () -> T): T {
        holds.update { it + 1 }
        try {
            return block()
        } finally {
            holds.update { it - 1 }
        }
    }

    /** Runs [block] after every earlier caller's and once nothing holds the gate. Not reentrant. */
    suspend fun <T> enter(block: suspend () -> T): T = queue.withLock {
        do {
            holds.first { it == 0 }
            // Lets the holder's own cleanup (the busy dialog) run first, so it does not undo what [block] shows.
            yield()
        } while (holds.value != 0) // a project opened just then holds the gate again
        block()
    }
}
