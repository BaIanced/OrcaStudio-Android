package app.orcaandroid

import app.orcaandroid.ai.failureText
import app.orcaandroid.ai.toTheEnd
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch

class McpCallsTest {
    /** The AI tools switched off while the engine works: the app still takes over the scene the engine then has. */
    @Test fun anEditUnderWayIsAdoptedAfterTheServerStops() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        var engine = 1
        var app = 1
        val call = launch(Dispatchers.Default) {
            toTheEnd {
                // The engine's thread is not interrupted: its step ends whatever happens to the call.
                val scene = withContext(Dispatchers.IO) { started.complete(Unit); finish.await(); engine = 2; engine }
                app = scene
            }
        }
        started.await()
        launch { finish.countDown() }
        call.cancelAndJoin()
        assertEquals(2, engine)
        assertEquals(engine, app)
    }

    /** Undo, Redo and New project end their job without a word when the engine refuses. */
    @Test fun aButtonThatFailedSaysWhy() {
        assertEquals("Undo failed: out of memory", failureText("Undo", null, "out of memory"))
        // An error dialog that was there before is about something else.
        assertEquals("Undo failed; nothing was changed", failureText("Undo", "No printer", "No printer"))
        assertEquals("Redo failed; nothing was changed", failureText("Redo", null, null))
    }
}
