package app.orcaandroid.core

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SessionFilesTest {
    private lateinit var dir: File
    private lateinit var files: SessionFiles

    @Before fun setUp() {
        dir = Files.createTempDirectory("session-files").toFile()
        files = SessionFiles(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun savePair(project: String, info: String): Boolean {
        files.tmpProject.writeText(project)
        return files.commit(info)
    }

    @Test fun commitSwapsInTheNewPair() {
        assertTrue(savePair("p1", "i1"))
        assertEquals("p1", files.project.readText())
        assertEquals("i1", files.info.readText())
        assertTrue(savePair("p2", "i2"))
        assertEquals("p2", files.project.readText())
        assertEquals("i2", files.info.readText())
        assertFalse(files.tmpProject.exists())
        assertFalse(files.tmpInfo.exists())
        assertEquals(setOf("session.3mf", "session.json"), dir.list()!!.toSet())
    }

    @Test fun commitWithoutTheTemporaryProjectKeepsTheOldPair() {
        assertTrue(savePair("p1", "i1"))
        assertFalse(files.commit("i2"))
        assertEquals("p1", files.project.readText())
        assertEquals("i1", files.info.readText())
    }

    @Test fun commitThatFailsOnTheInfoStepPutsTheOldProjectBack() {
        assertTrue(savePair("p1", "i1"))
        // A directory where the info has to go makes that last rename fail.
        files.info.delete()
        files.info.mkdir()
        File(files.info, "x").writeText("x")
        assertFalse(savePair("p2", "i2"))
        assertEquals("p1", files.project.readText())
        assertFalse(files.tmpInfo.exists())
    }

    @Test fun quarantineKeepsOneGeneration() {
        assertTrue(savePair("p1", "i1"))
        files.quarantine()
        assertFalse(files.project.exists())
        assertFalse(files.info.exists())
        assertTrue(files.hasBad())
        assertTrue(savePair("p2", "i2"))
        files.quarantine()
        assertTrue(files.hasBad())
        assertEquals(setOf("session.bad.3mf", "session.bad.json"), dir.list()!!.toSet())
        assertEquals("p2", File(dir, "session.bad.3mf").readText())
        assertEquals("i2", File(dir, "session.bad.json").readText())
    }

    @Test fun quarantineWithoutASessionKeepsTheOlderBadPair() {
        assertTrue(savePair("p1", "i1"))
        files.quarantine()
        files.quarantine()
        assertEquals("p1", File(dir, "session.bad.3mf").readText())
    }

    @Test fun restoreBadRoundTrip() {
        assertTrue(savePair("p1", "i1"))
        files.quarantine()
        assertTrue(files.restoreBad())
        assertFalse(files.hasBad())
        assertEquals("p1", files.project.readText())
        assertEquals("i1", files.info.readText())
        assertFalse(files.restoreBad())
    }

    @Test fun recoverInterruptedMovesTheOldProjectBack() {
        File(dir, "session.old.3mf").writeText("old")
        files.info.writeText("i1")
        assertTrue(files.recoverInterrupted())
        assertEquals("old", files.project.readText())
        assertFalse(File(dir, "session.old.3mf").exists())
        assertEquals("i1", files.info.readText())
    }

    @Test fun recoverInterruptedDropsAStaleOldProject() {
        assertTrue(savePair("p1", "i1"))
        File(dir, "session.old.3mf").writeText("old")
        assertFalse(files.recoverInterrupted())
        assertEquals("p1", files.project.readText())
        assertFalse(File(dir, "session.old.3mf").exists())
    }

    @Test fun recoverInterruptedAfterTheProjectMoveBringsTheNewInfo() {
        assertTrue(savePair("p1", "i1"))
        // Cut off with the new project in place and its info still temporary.
        assertTrue(files.project.renameTo(File(dir, "session.old.3mf")))
        files.project.writeText("p2")
        files.tmpInfo.writeText("i2")
        assertFalse(files.recoverInterrupted())
        assertEquals("p2", files.project.readText())
        assertEquals("i2", files.info.readText())
        assertEquals(setOf("session.3mf", "session.json"), dir.list()!!.toSet())
    }

    @Test fun recoverInterruptedBeforeTheProjectMovesKeepsTheOldInfo() {
        assertTrue(savePair("p1", "i1"))
        files.tmpProject.writeText("p2")
        files.tmpInfo.writeText("i2")
        assertFalse(files.recoverInterrupted())
        assertEquals("p1", files.project.readText())
        assertEquals("i1", files.info.readText())
        assertFalse(files.tmpInfo.exists())
    }

    @Test fun recoverInterruptedBetweenTheProjectMovesKeepsTheOldPair() {
        assertTrue(savePair("p1", "i1"))
        assertTrue(files.project.renameTo(File(dir, "session.old.3mf")))
        files.tmpProject.writeText("p2")
        files.tmpInfo.writeText("i2")
        assertTrue(files.recoverInterrupted())
        assertEquals("p1", files.project.readText())
        assertEquals("i1", files.info.readText())
        assertFalse(files.tmpInfo.exists())
    }

    @Test fun recoverInterruptedWithNothingDoesNothing() {
        assertFalse(files.recoverInterrupted())
        assertEquals(0, dir.list()!!.size)
    }

    @Test fun discardBadAndClear() {
        assertTrue(savePair("p1", "i1"))
        files.quarantine()
        assertTrue(savePair("p2", "i2"))
        files.discardBad()
        assertFalse(files.hasBad())
        assertTrue(files.project.exists())
        files.clear()
        assertEquals(0, dir.list()!!.size)
    }

    /** Two windows of one process: each has its own SessionFiles on the same folder and saves in steps, like the app. */
    @Test fun savesOfTwoWindowsNeverMix() {
        runBlocking(Dispatchers.Default) {
            for (window in listOf("a", "b")) launch {
                val own = SessionFiles(dir)
                repeat(20) { i ->
                    SessionFiles.lock.withLock {
                        own.tmpProject.writeText("$window$i")
                        delay(1)
                        assertTrue(own.commit("$window$i"))
                        assertEquals("$window$i", own.project.readText())
                        assertEquals("$window$i", own.info.readText())
                    }
                }
            }
        }
    }

    @Test fun onlyTheFirstFailureInARowIsTold() {
        val streak = FailureStreak()
        assertTrue(streak.failed())
        assertFalse(streak.failed())
        streak.succeeded()
        assertTrue(streak.failed())
    }

    @Test fun aCalibrationKeepsTheSavedSession() {
        for (empty in listOf(true, false)) for (restored in listOf(true, false))
            assertEquals(SessionSaveStep.KEEP, sessionSaveStep(empty, calibrating = true, restored = restored, opening = false))
    }

    @Test fun aProjectBeingOpenedKeepsTheSavedSession() {
        for (empty in listOf(true, false)) for (restored in listOf(true, false))
            assertEquals(SessionSaveStep.KEEP, sessionSaveStep(empty, calibrating = false, restored = restored, opening = true))
    }

    @Test fun anEmptyPlateClearsTheSessionOnlyAfterTheRestore() {
        assertEquals(SessionSaveStep.CLEAR, sessionSaveStep(empty = true, calibrating = false, restored = true, opening = false))
        assertEquals(SessionSaveStep.KEEP, sessionSaveStep(empty = true, calibrating = false, restored = false, opening = false))
        assertEquals(SessionSaveStep.WRITE, sessionSaveStep(empty = false, calibrating = false, restored = true, opening = false))
    }
}
