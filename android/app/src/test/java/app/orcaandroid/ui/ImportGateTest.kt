package app.orcaandroid.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportGateTest {
    private suspend fun settle() = repeat(10) { yield() }

    @Test
    fun importsWaitForTheAnswerAndKeepTheirOrder() = runBlocking {
        val gate = ImportGate()
        val answer = CompletableDeferred<Unit>()
        val log = mutableListOf<String>()
        launch(start = CoroutineStart.UNDISPATCHED) { gate.hold { answer.await(); log += "project" } }
        launch { gate.enter { yield(); log += "first" } }
        launch { gate.enter { log += "second" } }
        settle()
        assertEquals(emptyList<String>(), log)
        answer.complete(Unit)
        settle()
        assertEquals(listOf("project", "first", "second"), log)
    }

    @Test
    fun anImportThatAsksItselfDoesNotHangAndACancelledQuestionReleases() = runBlocking {
        val gate = ImportGate()
        val answer = CompletableDeferred<Unit>()
        val log = mutableListOf<String>()
        launch { gate.enter { gate.hold { answer.await() }; log += "first" } }
        launch { gate.enter { log += "second" } }
        settle() // the first import is under way
        val holder = launch { gate.hold { CompletableDeferred<Unit>().await() } }
        settle()
        answer.complete(Unit)
        settle()
        assertEquals(listOf("first"), log)
        holder.cancel()
        settle()
        assertEquals(listOf("first", "second"), log)
    }

    /** A confirmed tool holds the gate around its question and its action, however the question ends. */
    @Test
    fun filesLoadOnceAfterAllowDenyAndTimeout() = runBlocking {
        for (end in listOf("allow", "deny", "timeout")) {
            val gate = ImportGate()
            val answer = CompletableDeferred<Boolean>()
            val log = mutableListOf<String>()
            val tool = launch(start = CoroutineStart.UNDISPATCHED) {
                gate.hold {
                    if (withTimeoutOrNull(if (end == "timeout") 20 else 60_000) { answer.await() } == true) { yield(); log += "emptied" }
                }
            }
            val first = launch { gate.enter { log += "first" } }
            val second = launch { gate.enter { log += "second" } }
            settle()
            assertEquals(emptyList<String>(), log)
            if (end != "timeout") answer.complete(end == "allow")
            joinAll(tool, first, second)
            assertEquals(if (end == "allow") listOf("emptied", "first", "second") else listOf("first", "second"), log)
        }
    }

    @Test
    fun aCancelledImportLeavesTheQueueToTheNextOne() = runBlocking {
        val gate = ImportGate()
        val answer = CompletableDeferred<Unit>()
        val log = mutableListOf<String>()
        val tool = launch(start = CoroutineStart.UNDISPATCHED) { gate.hold { answer.await() } }
        val gone = launch { gate.enter { log += "gone" } }
        val kept = launch { gate.enter { log += "kept" } }
        settle()
        gone.cancel()
        answer.complete(Unit)
        joinAll(tool, gone, kept)
        assertEquals(listOf("kept"), log)
    }

    /** The import had found the gate free and only let others go first; the project it let go first must still hold it. */
    @Test
    fun aProjectOpenedInTheSameMomentHoldsTheImportBack() = runBlocking {
        val gate = ImportGate()
        val answer = CompletableDeferred<Unit>()
        val log = mutableListOf<String>()
        launch { gate.enter { log += "import" } }
        launch { gate.hold { answer.await(); log += "project" } }
        settle()
        assertEquals(emptyList<String>(), log)
        answer.complete(Unit)
        settle()
        assertEquals(listOf("project", "import"), log)
    }
}
