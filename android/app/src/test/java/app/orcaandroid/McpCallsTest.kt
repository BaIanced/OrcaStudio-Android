package app.orcaandroid

import app.orcaandroid.ai.McpTools
import app.orcaandroid.ai.failureText
import app.orcaandroid.ai.mergeFailure
import app.orcaandroid.ai.placedReply
import app.orcaandroid.ai.stillNotFitting
import app.orcaandroid.ai.toTheEnd
import app.orcaandroid.ai.toolReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private fun reply(run: suspend () -> Any): JSONObject = runBlocking { toolReply({ "no memory left" }, {}, run) }
    private fun JSONObject.text() = getJSONArray("content").getJSONObject(0).getString("text")

    @Test fun resultsAreNoErrors() {
        val done = reply { "Done." }
        assertEquals("Done.", done.text())
        assertFalse(done.has("isError"))
        assertEquals(2, reply { JSONArray().put(1).put(2) }.getJSONArray("content").length())
    }

    @Test fun everyFailureIsAnErrorReply() {
        val failures = listOf<Pair<Throwable, String>>(
            McpTools.ToolError("No object 3") to "No object 3",
            IllegalStateException("bad mesh") to "Failed: bad mesh",
            // Past the reply it only closed the connection.
            OutOfMemoryError() to "Failed: no memory left",
        )
        for ((e, text) in failures) reply { throw e }.let {
            assertEquals(text, it.text())
            assertTrue(it.getBoolean("isError"))
        }
    }

    @Test(expected = CancellationException::class) fun aCancelledCallIsNotAnswered() { reply { throw CancellationException() } }

    @Test fun aMergeIsJudgedByTheDesign() {
        // An old preview error on the status line, and a merge that worked (its mesh came from the cache).
        assertNull(mergeFailure(unchanged = false, error = "Rendering failed", message = null))
        assertEquals("Merge failed: Rendering failed", mergeFailure(true, "Rendering failed", null))
        // These two were reported as merged.
        assertEquals("Merge failed: The design changed", mergeFailure(true, null, "The design changed"))
        assertEquals("Merge failed; the design is unchanged", mergeFailure(true, null, null))
    }

    @Test fun designToPlateSaysWhatIsOnThePlate() {
        assertEquals("Placed on plate 2 as \"Box\". 1,200 triangles", placedReply(2, "Box", "1,200 triangles", error = false))
        // Stopped: no error on the status line, and no object.
        assertNull(placedReply(2, null, "Stopped", error = false))
        // One part failed, the others are on the plate.
        assertEquals("Placed on plate 1 as \"Box\", but not all of it: Text 1 failed", placedReply(1, "Box", "Text 1 failed", error = true))
    }

    @Test fun aFixSaysWhichCopiesStillDoNotFit() {
        assertNull(stillNotFitting(emptyList()))
        assertEquals("But copy 2 still does not fit the printer.", stillNotFitting(listOf(2)))
        assertEquals("But copies 1, 3 still do not fit the printer.", stillNotFitting(listOf(1, 3)))
    }
}
