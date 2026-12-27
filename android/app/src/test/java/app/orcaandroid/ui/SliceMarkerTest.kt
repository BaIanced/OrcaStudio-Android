package app.orcaandroid.ui

import android.app.ApplicationExitInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SliceMarkerTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file() = File(folder.root, "slicing")

    @Test fun writtenMarkerIsReadOnce() {
        SliceMarker(file()).write(41)
        assertEquals(41, SliceMarker(file()).take(ownPid = 42))
        assertNull(SliceMarker(file()).take(ownPid = 42))
    }

    @Test fun clearedMarkerSaysNothing() {
        val marker = SliceMarker(file())
        marker.clear()
        marker.write(41)
        marker.clear()
        assertNull(marker.take(ownPid = 42))
    }

    @Test fun markerOfThisProcessStays() {
        val marker = SliceMarker(file())
        marker.write(42)
        assertNull(marker.take(ownPid = 42))
        assertTrue(file().exists())
    }

    @Test fun unreadableContentStillCountsOnce() {
        file().writeText("not a number")
        assertEquals(0, SliceMarker(file()).take(ownPid = 42))
        assertFalse(file().exists())
    }

    @Test fun exitRecordsThatMeanLowMemory() {
        val lowMemory = ApplicationExitInfo.REASON_LOW_MEMORY
        val signaled = ApplicationExitInfo.REASON_SIGNALED
        assertTrue(endedForMemory(lowMemory, 0, reported = true))
        assertTrue(endedForMemory(signaled, 9, reported = false))
        // Where Android reports low memory itself, a SIGKILL had another cause; and a crash is never one.
        assertFalse(endedForMemory(signaled, 9, reported = true))
        assertFalse(endedForMemory(signaled, 11, reported = false))
        assertFalse(endedForMemory(ApplicationExitInfo.REASON_USER_REQUESTED, 9, reported = false))
    }

    @Test fun unreadableFileDoesNotThrow() {
        // A directory with something in it: it can be neither read nor deleted.
        File(file().apply { mkdirs() }, "child").writeText("x")
        val marker = SliceMarker(file())
        marker.write(41)
        assertEquals(0, marker.take(ownPid = 42))
    }
}
