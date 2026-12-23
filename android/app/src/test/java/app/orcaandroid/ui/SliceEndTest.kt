package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SliceEndTest {
    @Test fun aCurrentResultIsShown() {
        assertEquals(SliceEnd.SHOW, sliceEnd(changed = false, waited = true, cancelled = false, runs = MAX_SLICE_RUNS))
        assertEquals(SliceEnd.SHOW, sliceEnd(changed = false, waited = false, cancelled = false, runs = 1))
    }

    @Test fun aWaitedSliceRunsAgainThenSaysSo() {
        val ends = (1..MAX_SLICE_RUNS).map { sliceEnd(changed = true, waited = true, cancelled = false, runs = it) }
        assertEquals(listOf(SliceEnd.AGAIN, SliceEnd.AGAIN, SliceEnd.GIVE_UP), ends)
    }

    @Test fun aBackgroundOrCancelledSliceIsDropped() {
        assertEquals(SliceEnd.DROP, sliceEnd(changed = true, waited = false, cancelled = false, runs = 1))
        assertEquals(SliceEnd.DROP, sliceEnd(changed = true, waited = true, cancelled = true, runs = 1))
    }
}
