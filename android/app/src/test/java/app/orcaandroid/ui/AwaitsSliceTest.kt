package app.orcaandroid.ui

import app.orcaandroid.core.SliceResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When saving G-code waits for a slice ([awaitsSlice]). */
class AwaitsSliceTest {
    private val result = SliceResult("plate_2.gcode", "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())
    private val running = SliceStatus.Running(1, 10, "")
    private fun state(slicing: SliceState, phase: Phase = Phase.READY) = UiState(chrome = ChromeState(phase = phase), slicing = slicing)

    @Test fun aRunningOrComingSliceIsAwaited() {
        assertTrue(state(SliceState(slice = running, autoSlice = false)).awaitsSlice(1))
        assertTrue(state(SliceState()).awaitsSlice(1))
        assertTrue(state(SliceState(results = mapOf(0 to result))).awaitsSlice(1))
    }

    @Test fun nothingIsAwaitedWithAResultOrWithoutASliceToCome() {
        assertFalse(state(SliceState(results = mapOf(1 to result), slice = running)).awaitsSlice(1))
        assertFalse(state(SliceState(external = result)).awaitsSlice(1))
        assertFalse(state(SliceState(autoSlice = false)).awaitsSlice(1))
    }

    @Test fun aDialogThatOutlivedTheAppIsNotAwaited() = assertFalse(state(SliceState(slice = running), Phase.LOADING).awaitsSlice(0))
}
