package app.orcaandroid.core

import app.orcaandroid.scad.PlateSpot
import org.junit.Assert.assertEquals
import org.junit.Test

/** The bed rectangle of a plate, on beds with 0,0 in the corner and in the middle. */
class PlateBoxTest {
    private fun plate(x: Float, y: Float) = Plate(0, x, y, "", 0, emptyList(), null)
    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float) = floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1)
    private fun scene(w: Float, d: Float) = Scene(plateWidth = w, plateDepth = d)

    private fun check(x0: Float, y0: Float, x1: Float, y1: Float, box: Pair<Vec3, Vec3>) {
        assertEquals(x0, box.first.x, 0.01f)
        assertEquals(y0, box.first.y, 0.01f)
        assertEquals(x1, box.second.x, 0.01f)
        assertEquals(y1, box.second.y, 0.01f)
    }

    @Test fun cornerOrigin() =
        check(0f, 0f, 256f, 250f, scene(256f, 250f).plateBox(plate(0f, 0f), rect(0f, 0f, 256f, 250f)))

    @Test fun centredOriginOnTheSecondPlate() =
        check(150f, -100f, 350f, 100f, scene(200f, 200f).plateBox(plate(250f, 0f), rect(-100f, -100f, 100f, 100f)))

    @Test fun roundBed() {
        val outline = FloatArray(144) { i ->
            val a = Math.toRadians((i / 2) * 5.0)
            (130 * if (i % 2 == 0) Math.cos(a) else Math.sin(a)).toFloat()
        }
        check(-130f, -130f, 130f, 130f, scene(260f, 260f).plateBox(plate(0f, 0f), outline))
    }

    @Test fun withoutAnOutlineTheOriginIsTheCorner() {
        check(10f, 20f, 210f, 200f, scene(200f, 180f).plateBox(plate(10f, 20f), null))
        check(10f, 20f, 210f, 200f, scene(200f, 180f).plateBox(plate(10f, 20f), FloatArray(0)))
    }

    @Test fun aNewObjectLandsInTheMiddleOfACentredBed() {
        val (lo, hi) = scene(200f, 200f).plateBox(plate(0f, 0f), rect(-100f, -100f, 100f, 100f))
        val (x, y) = PlateSpot.nearestCentre(20f, 30f, lo.x, lo.y, hi.x - lo.x, hi.y - lo.y, emptyList())!!
        assertEquals(-10f, x, 0.01f)
        assertEquals(-15f, y, 0.01f)
    }
}
