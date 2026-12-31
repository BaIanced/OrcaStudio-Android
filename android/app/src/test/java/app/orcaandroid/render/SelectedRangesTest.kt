package app.orcaandroid.render

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedRangesTest {
    private fun id(obj: Int, copy: Int) = obj * INSTANCE_ID_STRIDE + copy
    private fun floats(ids: Collection<Int>) = ids.map { it.toFloat() }.toFloatArray()

    @Test fun aWholePlateIsOneRange() {
        val all = (0 until 100).flatMap { listOf(id(it, 0), id(it, 1)) }
        assertArrayEquals(floatArrayOf(0f, id(99, 1).toFloat()), selectedRanges(floats(all.shuffled(java.util.Random(1))), all), 0f)
    }

    @Test fun anUnselectedCopyBetweenSplitsIt() {
        val ids = listOf(id(0, 0), id(0, 1), id(0, 3), id(1, 0))
        assertArrayEquals(floats(listOf(id(0, 0), id(0, 1), id(0, 3), id(1, 0))), selectedRanges(floats(ids), ids + id(0, 2)), 0f)
    }

    @Test fun aSelectedOneThatIsNotInTheMeshYetCounts() =
        assertArrayEquals(floatArrayOf(5f, 5f, 7f, 7f), selectedRanges(floatArrayOf(7f, 5f), listOf(6)), 0f)

    @Test fun theTowerAndBuildIdsAreBelowZero() {
        assertArrayEquals(floatArrayOf(-2f, -2f), selectedRanges(floatArrayOf(-2f), listOf(-3, -2, 0, 1)), 0f)
        assertEquals(0, selectedRanges(FloatArray(0), listOf(0, 1)).size)
    }

    /** Any selection: exactly the selected copies are in the ranges. */
    @Test fun rangesHoldTheSelectedCopiesOnly() {
        val r = java.util.Random(3)
        repeat(200) {
            val all = List(1 + r.nextInt(150)) { id(r.nextInt(8), r.nextInt(40)) }.distinct()
            val picked = all.filter { r.nextInt(3) > 0 }.toSet()
            val ranges = selectedRanges(floats(picked), all)
            for (c in all) assertEquals(c in picked, (ranges.indices step 2).any { c.toFloat() in ranges[it]..ranges[it + 1] })
            assertTrue(ranges.size / 2 <= picked.size)
        }
    }
}
