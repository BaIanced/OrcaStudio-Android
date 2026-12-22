package app.orcaandroid.core

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoreGuardTest {
    private val dir: File = Files.createTempDirectory("guard").toFile()
    private val marker = File(dir, "session.restoring")

    @After fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test fun aLoadThatComesBackLeavesNoMarker() {
        val guard = RestoreGuard(marker)
        assertTrue(guard.begin())
        assertTrue(marker.exists())
        guard.end()
        assertFalse(marker.exists())
        assertTrue(guard.begin())
        assertEquals("1", marker.readText())
    }

    @Test fun oneRetryAfterALostLoadThenNoMore() {
        // Each new instance is a new process: the one before never reached end().
        assertTrue(RestoreGuard(marker).begin())
        assertTrue(RestoreGuard(marker).begin())
        assertFalse(RestoreGuard(marker).begin())
        RestoreGuard(marker).end()
        assertTrue(RestoreGuard(marker).begin())
    }

    @Test fun aRetryThatComesBackResetsTheCount() {
        assertTrue(RestoreGuard(marker).begin())
        val retry = RestoreGuard(marker)
        assertTrue(retry.begin())
        retry.end()
        assertTrue(RestoreGuard(marker).begin())
        assertTrue(RestoreGuard(marker).begin())
    }

    @Test fun anUnreadableMarkerCountsAsOneAttempt() {
        marker.writeText("")
        assertTrue(RestoreGuard(marker).begin())
        assertFalse(RestoreGuard(marker).begin())
    }
}
