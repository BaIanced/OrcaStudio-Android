package app.orcaandroid.ai

import app.orcaandroid.ai.GesturePlan.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GesturePlanTest {
    private fun plan(kind: String, from: Float = 200f, to: Float = 200f, dx: Float = 0f, dy: Float = 0f, deg: Float = 0f, angle: Float = 0f,
                     steps: Int = 4, ms: Long = 400) = GesturePlan.plan(kind, 500f, 300f, from, to, dx, dy, deg, angle, steps, ms)

    @Test fun sequenceIsDownPointerDownMovesPointerUpUp() {
        val f = plan("pinch", 200f, 400f)
        assertEquals(listOf(Phase.DOWN, Phase.POINTER_DOWN, Phase.MOVE, Phase.MOVE, Phase.MOVE, Phase.MOVE, Phase.POINTER_UP, Phase.UP), f.map { it.phase })
        assertEquals(listOf(1, 2, 2, 2, 2, 2, 2, 1), f.map { it.pts.size })
        assertEquals(1, f[1].index); assertEquals(1, f[6].index)
        assertEquals(listOf(0, 1), f[2].pts.map { it.id })
        assertEquals(listOf(0), f.last().pts.map { it.id })
    }

    @Test fun timesNeverGoBackAndMovesSpanTheDuration() {
        val f = plan("pan2", dx = 10f, ms = 400)
        assertEquals(f.map { it.timeMs }, f.map { it.timeMs }.sorted())
        assertEquals(GesturePlan.LAND_MS + 400, f[f.size - 3].timeMs)
        assertEquals(0L, f.first().timeMs)
    }

    @Test fun pinchSpanInterpolatesAboutTheCentre() {
        val f = plan("pinch", 200f, 400f)
        assertEquals(400f, f[1].pts[0].x, 1e-3f) // 500 - 100
        assertEquals(600f, f[1].pts[1].x, 1e-3f)
        assertEquals(300f, f[1].pts[0].y, 1e-3f)
        val mid = f[3] // step 2 of 4: span 300
        assertEquals(350f, mid.pts[0].x, 1e-3f); assertEquals(650f, mid.pts[1].x, 1e-3f)
        val end = f[6]
        assertEquals(300f, end.pts[0].x, 1e-3f); assertEquals(700f, end.pts[1].x, 1e-3f)
    }

    @Test fun pan2KeepsSpanAndMovesCentre() {
        val f = plan("pan2", dx = 40f, dy = -80f)
        val end = f[6]
        assertEquals(540f, (end.pts[0].x + end.pts[1].x) / 2, 1e-3f)
        assertEquals(220f, (end.pts[0].y + end.pts[1].y) / 2, 1e-3f)
        assertEquals(200f, end.pts[1].x - end.pts[0].x, 1e-3f)
    }

    @Test fun twistTurnsClockwiseOnScreenKeepingSpan() {
        val f = plan("twist", deg = 90f)
        val end = f[6]
        // Finger 1 starts right of the centre and ends below it (y grows downward); finger 0 ends above.
        assertEquals(500f, end.pts[1].x, 1e-2f); assertEquals(400f, end.pts[1].y, 1e-2f)
        assertEquals(500f, end.pts[0].x, 1e-2f); assertEquals(200f, end.pts[0].y, 1e-2f)
    }

    @Test fun badInputIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { plan("swipe") }
        assertThrows(IllegalArgumentException::class.java) { plan("pinch", steps = 0) }
        assertThrows(IllegalArgumentException::class.java) { plan("pinch", from = 0f) }
    }
}
