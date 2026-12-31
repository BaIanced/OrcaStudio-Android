package app.orcaandroid.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HeldChangeTest {
    @Test fun aSelectionWaitsForTheMoveAndOnlyTheLastCounts() {
        val shown = ArrayList<String>()
        val s = HeldChange()
        s.run { shown += "A" }
        s.hold()
        s.run { shown += "B" }
        s.run { shown += "C" }
        assertEquals(listOf("A"), shown)
        s.release()
        assertEquals(listOf("A", "C"), shown)
        s.release()
        s.run { shown += "D" }
        assertEquals(listOf("A", "C", "D"), shown)
    }
}
