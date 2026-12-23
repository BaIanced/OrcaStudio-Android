package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class TowerPlaceTest {
    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float) = floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1)
    private fun round(r: Double) = FloatArray(144) { i -> val a = 2 * Math.PI * (i / 2) / 72; (r * if (i % 2 == 0) cos(a) else sin(a)).toFloat() }

    @Test fun startKeepsTheShownTowerWhereItIs() {
        assertEquals(-40f to 55f, TowerPlace.start(floatArrayOf(-40f, 55f, 35f, 20f, 10f), round(100.0)))
    }

    @Test fun startWithoutATowerLiesOnTheBed() {
        assertEquals(15f to 150f, TowerPlace.start(null, rect(0f, 0f, 256f, 256f)))
        assertEquals(15f to 60f, TowerPlace.start(null, rect(0f, 0f, 120f, 120f)))
        assertEquals(-113f to 22f, TowerPlace.start(null, rect(-128f, -128f, 128f, 128f)))
        for (r in listOf(60.0, 85.0, 130.0, 200.0)) {
            val (x, y) = TowerPlace.start(null, round(r))
            for ((cx, cy) in listOf(x to y, x + 60 to y, x to y + 60, x + 60 to y + 60)) assertTrue("r $r: $cx, $cy", hypot(cx, cy) <= r)
        }
    }

    @Test fun askedPositionWithoutATowerStaysOnTheBed() {
        val bed = rect(0f, 0f, 256f, 256f)
        assertEquals(215f to 30f, TowerPlace.asked(215f to 30f, null, bed))
        assertEquals(256f to 0f, TowerPlace.asked(9999f to -5f, null, bed))
        assertEquals(-50f to -60f, TowerPlace.asked(-50f to -60f, null, round(100.0)))
        val (x, y) = TowerPlace.asked(95f to 95f, null, round(100.0))
        assertTrue("$x, $y", hypot(x, y) <= 100f && hypot(x, y) > 95f)
    }

    @Test fun askedPositionOfAShownTowerIsKeptInTheBedsBox() {
        val tower = floatArrayOf(0f, 0f, 35f, 20f, 10f)
        assertEquals(65f to -100f, TowerPlace.asked(500f to -500f, tower, round(100.0)))
        assertEquals(-20f to 30f, TowerPlace.asked(-20f to 30f, tower, round(100.0)))
    }

    @Test fun noOutlineLeavesTheValue() {
        assertEquals(500f to 7f, TowerPlace.asked(500f to 7f, null, FloatArray(0)))
        assertEquals(15f to 150f, TowerPlace.start(null, FloatArray(0)))
    }
}
