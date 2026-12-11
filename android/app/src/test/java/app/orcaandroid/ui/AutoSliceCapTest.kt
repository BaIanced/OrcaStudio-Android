package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSliceCapTest {
    @Test fun belowCapSlicesByItself() {
        assertTrue(mayStartSlice(10_000, manual = false))
        assertTrue(mayStartSlice(AUTO_SLICE_MAX_TRIANGLES, manual = false))
    }

    @Test fun aboveCapWaits() {
        assertFalse(mayStartSlice(AUTO_SLICE_MAX_TRIANGLES + 1, manual = false))
        assertFalse(mayStartSlice(830_000, manual = false))
    }

    @Test fun manualSliceAlwaysRuns() {
        assertTrue(mayStartSlice(0, manual = true))
        assertTrue(mayStartSlice(830_000, manual = true))
    }

    private val v = Vec3(0f, 0f, 0f)

    private fun obj(index: Int, tris: Int, vararg plates: Int) = SceneObject(
        index, "o$index", tris, emptyMap(), emptyList(),
        plates.map { Instance(0, it, v, v, v, v, v, v) }, emptyList(), false,
    )

    @Test fun plateTrianglesCountsInstancesOnThatPlate() {
        val scene = Scene(objects = listOf(obj(0, 100_000, 0, 0, 1), obj(1, 5, 1)))
        assertEquals(200_000L, plateTriangles(scene, 0))
        assertEquals(100_005L, plateTriangles(scene, 1))
        assertEquals(0L, plateTriangles(scene, 2))
    }
}
