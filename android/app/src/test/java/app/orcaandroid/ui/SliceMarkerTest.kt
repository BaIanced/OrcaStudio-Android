package app.orcaandroid.ui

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

    @Test fun unreadableFileDoesNotThrow() {
        // A directory with something in it: it can be neither read nor deleted.
        File(file().apply { mkdirs() }, "child").writeText("x")
        val marker = SliceMarker(file())
        marker.write(41)
        assertEquals(0, marker.take(ownPid = 42))
    }
}
