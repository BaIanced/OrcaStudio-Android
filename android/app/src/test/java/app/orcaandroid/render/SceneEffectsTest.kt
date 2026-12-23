package app.orcaandroid.render

import org.junit.Assert.assertTrue
import org.junit.Test

class SceneEffectsTest {
    // The default key light, as a unit vector.
    private val len = Math.sqrt((0.35 * 0.35 + 0.55 * 0.55 + 0.75 * 0.75)).toFloat()
    private val lx = 0.35f / len
    private val ly = -0.55f / len
    private val lz = 0.75f / len

    /** Distance from the light's eye (350 mm along the direction from the middle) to (x, y, z). */
    private fun depth(x: Float, y: Float, z: Float) = SceneEffects.REAL_DISTANCE - (x * lx + y * ly + z * lz)

    @Test fun partsOfABigProjectStayInTheShadowMap() {
        val (near, far) = SceneEffects.realDepthRange(450f, 450f, lx, ly, lz)
        // The front right part, towards the light, was nearer than the old fixed near plane of 10 mm.
        assertTrue(depth(450f, -450f, 200f) < 10f)
        for (x in listOf(-450f, 450f)) for (y in listOf(-450f, 450f)) for (z in listOf(0f, 400f))
            assertTrue("($x, $y, $z)", depth(x, y, z) in near..far)
    }

    @Test fun depthRangeNeverShrinks() {
        val (near, far) = SceneEffects.realDepthRange(0f, 0f, lx, ly, lz)
        assertTrue(near <= 10f && far >= 1050f)
    }
}
