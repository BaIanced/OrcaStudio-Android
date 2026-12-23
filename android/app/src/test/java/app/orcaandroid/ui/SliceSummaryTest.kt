package app.orcaandroid.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SliceSummaryTest {
    private fun slice(project: String?, vararg objects: String) = SliceSummary(project, objects.toSet(), 60.0, 1.0)

    @Test fun theSamePlateIsCompared() {
        assertTrue(slice(null, "a").comparable(slice(null, "a")))
        assertTrue(slice("p", "a", "b").comparable(slice("p", "b")))
    }

    @Test fun anotherUnsavedProjectOrShiftedPlateIsNot() = assertFalse(slice(null, "a").comparable(slice(null, "b")))

    @Test fun anotherProjectIsNot() = assertFalse(slice("p", "a").comparable(slice("q", "a")))
}
