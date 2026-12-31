package app.orcaandroid.ui

import app.orcaandroid.core.SliceResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** What a save writes when the Preview went on behind its file dialog ([showing]). */
class ShownPlateTest {
    private fun result(file: String) = SliceResult(file, "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())
    private val first = result("plate_1.gcode")
    private val second = result("plate_2.gcode")
    private val opened = result("opened.gcode")

    @Test fun sliceAllGoesOnBehindTheDialog() {
        val asked = SliceState(results = mapOf(0 to first), previewPlate = 0).shownPlate
        val now = UiState(slicing = SliceState(results = mapOf(0 to first, 1 to second), previewPlate = 1)).showing(asked)
        assertSame(first, now.slicing.shownResult)
        assertEquals(0, now.slicing.previewPlate)
    }

    @Test fun aGcodeFileOpenedMeanwhileIsNotThePlate() {
        val now = UiState(slicing = SliceState(results = mapOf(0 to first), external = opened))
        assertSame(first, now.showing(0).slicing.shownResult)
        assertNull(now.showing(1).slicing.shownResult)
    }

    @Test fun anOpenedFileStaysTheOpenedFile() {
        val asked = SliceState(results = mapOf(0 to first), external = opened).shownPlate
        assertSame(opened, UiState(slicing = SliceState(results = mapOf(0 to first), external = opened)).showing(asked).slicing.shownResult)
        // Closed behind the dialog: nothing, not the plate below it.
        val closed = UiState(chrome = ChromeState(phase = Phase.READY), slicing = SliceState(results = mapOf(0 to first)))
        assertNull(closed.showing(asked).slicing.shownResult)
        assertFalse(closed.awaitsSlice(asked))
    }
}
