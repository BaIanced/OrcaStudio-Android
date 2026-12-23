package app.orcaandroid.ui.prepare

import app.orcaandroid.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Test

class SizeScaleTest {
    @Test fun unturnedCopyScalesTheSameAxis() =
        assertEquals(Vec3(2f, 1f, 1f), scaleForSize(Vec3(1f, 1f, 1f), Vec3(10f, 20f, 30f), Vec3(20f, 20f, 30f), intArrayOf(0, 1, 2)))

    /** Turned 90 degrees about Z: the world X size lies along the copy's own Y. */
    @Test fun turnedCopyScalesItsOwnAxis() =
        assertEquals(Vec3(1f, 2f, 1f), scaleForSize(Vec3(1f, 1f, 1f), Vec3(10f, 20f, 30f), Vec3(20f, 20f, 30f), intArrayOf(1, 0, 2)))
}
