package app.orcaandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The brim ears tool: which ear a tap means, and whether it adds or removes. */
class BrimEarMathTest {
    private fun ear(x: Float, y: Float, radius: Float = 3f, valid: Boolean = true) = BrimEar(x, y, 0f, radius, valid)
    private val corners = listOf(ear(0f, 0f), ear(10f, 0f), ear(10f, 10f))

    @Test fun aTapInsideAnEarFindsIt() {
        assertEquals(1, BrimEarMath.earAt(corners, 11f, 2f))
        assertEquals(0, BrimEarMath.earAt(corners, 3f, 0f))
        assertNull(BrimEarMath.earAt(corners, 3.1f, 0f))
        assertNull(BrimEarMath.earAt(emptyList(), 0f, 0f))
    }

    @Test fun overlappingEarsGiveTheNearestMiddle() {
        val two = listOf(ear(0f, 0f, 10f), ear(6f, 0f, 3f))
        assertEquals(0, BrimEarMath.earAt(two, 2.9f, 0f))
        assertEquals(1, BrimEarMath.earAt(two, 3.1f, 0f))
    }

    @Test fun smallEarsHaveATouchMargin() {
        val tiny = listOf(ear(0f, 0f, 0.5f))
        assertNull(BrimEarMath.earAt(tiny, 1.5f, 0f))
        assertEquals(0, BrimEarMath.earAt(tiny, 1.5f, 0f, touch = 2f))
        // The margin is a least size, not something added to a big ear.
        assertNull(BrimEarMath.earAt(corners, 4f, 0f, touch = 2f))
    }

    @Test fun aTapOnTheObjectAddsStraightBelow() {
        assertEquals(BrimEarTap.Add(0f, 10f), BrimEarMath.tap(corners, Vec3(0f, 10f, 4f), null))
        assertEquals(BrimEarTap.Add(0f, 10f), BrimEarMath.tap(corners, Vec3(0f, 10f, 4f), Vec3(10f, 0f, 0f)))
    }

    @Test fun aTapOnAnEarRemovesItFromTheObjectOrTheBed() {
        assertEquals(BrimEarTap.Remove(2), BrimEarMath.tap(corners, Vec3(10f, 9f, 5f), null))
        assertEquals(BrimEarTap.Remove(2), BrimEarMath.tap(corners, null, Vec3(11f, 11f, 0f)))
        assertEquals(BrimEarTap.Remove(0), BrimEarMath.tap(listOf(ear(0f, 0f, valid = false)), null, Vec3(1f, 0f, 0f)))
    }

    @Test fun theBareBedGetsNoEar() {
        assertEquals(BrimEarTap.Nothing, BrimEarMath.tap(corners, null, Vec3(30f, 30f, 0f)))
        assertEquals(BrimEarTap.Nothing, BrimEarMath.tap(corners, null, null))
    }
}
