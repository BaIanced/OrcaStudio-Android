package app.orcaandroid.ui.prepare

import app.orcaandroid.core.LayerRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrepareRulesTest {
    @Test fun aNewFilamentKeepsTheStoredFlushValues() {
        val auto = List(9) { 100f }
        assertEquals(listOf(0f, 2f, 100f, 3f, 0f, 100f, 100f, 100f, 100f), flushFill(listOf(0f, 2f, 3f, 0f), auto, 3, 1))
        assertEquals(listOf(0f, 2f, 3f, 0f), flushFill(listOf(0f, 2f, 9f, 3f, 0f, 9f, 9f, 9f, 9f), List(4) { 1f }, 2, 1))
        assertEquals(auto, flushFill(emptyList(), auto, 3, 1))
    }

    @Test fun aHeightRangeStaysAboveItsStart() {
        val r = LayerRange(1f, 3f, emptyMap())
        assertEquals(LayerRange(2f, 3f, emptyMap()), rangeFrom(r, 2f))
        assertEquals(LayerRange(4f, 4.5f, emptyMap()), rangeFrom(r, 4f))
        assertEquals(LayerRange(1f, 2f, emptyMap()), rangeTo(r, 2f))
        assertNull(rangeTo(r, 1f))
    }
}
