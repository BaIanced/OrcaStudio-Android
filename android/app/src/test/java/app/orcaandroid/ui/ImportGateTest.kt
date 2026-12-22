package app.orcaandroid.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
        val holder = launch { gate.hold { CompletableDeferred<Unit>().await() } }
        settle()
        answer.complete(Unit)
        settle()
        assertEquals(listOf("first"), log)
        holder.cancel()
        settle()
        assertEquals(listOf("first", "second"), log)
    }
}
