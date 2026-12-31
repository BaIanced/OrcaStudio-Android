package app.orcaandroid.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a background slice gives way to other engine calls, and when it can still become the one the user waits for. */
class BackgroundSliceTest {
    private val slice = BackgroundSlice()

    @Test fun anEngineCallStopsIt() {
        slice.begin()
        assertFalse(slice.preempted)
        assertTrue(slice.preempt())
        assertTrue(slice.preempted)
    }

    @Test fun oneTheUserWaitsForIsNotStopped() {
        slice.begin()
        assertTrue(slice.keep())
        assertFalse(slice.preempt())
        assertFalse(slice.preempted)
    }

    /** Tap an object (its pick stops the slice), then Slice: the slice that is ending must not be waited for. */
    @Test fun oneThatIsBeingStoppedCannotBeWaitedFor() {
        slice.begin()
        slice.preempt()
        assertFalse(slice.keep())
        assertTrue(slice.preempted)
    }

    @Test fun nothingIsStoppedOutsideASlice() {
        assertFalse(slice.preempt())
        slice.begin()
        slice.preempt()
        slice.end()
        assertFalse(slice.preempt())
        assertTrue(slice.keep())
        // The next one starts anew.
        slice.begin()
        assertFalse(slice.preempted)
    }
}
