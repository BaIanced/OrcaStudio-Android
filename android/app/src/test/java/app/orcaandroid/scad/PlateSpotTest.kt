package app.orcaandroid.scad

import app.orcaandroid.scad.PlateSpot.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a design added to the plate lands, and what the object is called. */
class PlateSpotTest {
    private fun spot(w: Float, d: Float, others: List<Box> = emptyList()) =
        PlateSpot.nearestCentre(w, d, 0f, 0f, 256f, 256f, others)

    @Test fun emptyPlateGivesTheCentre() {
        assertEquals(118f to 118f, spot(20f, 20f))
    }

    @Test fun centreIsUsedEvenWhenTheLoaderLeftTheObjectAtTheEdge() {
        // The loader's position (x 10.5) is not an input, so a free edge position can't keep the object there.
        val (x, y) = spot(21f, 21f)!!
        assertEquals((256f - 21f) / 2, x, 0.001f)
        assertEquals((256f - 21f) / 2, y, 0.001f)
    }

    @Test fun resizeAboutTheCentreStaysOnThePlate() {
        val (x, _) = spot(20f, 20f)!!
        val centre = x + 10f
        val grown = 200f
        assertTrue(centre - grown / 2 >= 0f && centre + grown / 2 <= 256f)
    }

    @Test fun takenCentreMovesToTheNearestFreeSpotWithAGap() {
        val other = Box(108f, 108f, 40f, 40f)
        val (x, y) = spot(20f, 20f, listOf(other))!!
        assertTrue("no overlap with the 5 mm gap", x + 20f + 5f <= other.x || x >= other.x + other.w + 5f ||
            y + 20f + 5f <= other.y || y >= other.y + other.d + 5f)
        // Nearest the centre: just beside the other object, not out at the plate edge.
        assertTrue(Math.abs(x - 118f) + Math.abs(y - 118f) < 60f)
    }

    @Test fun partBiggerThanThePlateFitsNowhere() {
        assertNull(spot(300f, 20f))
    }

    @Test fun fullPlateFitsNowhere() {
        assertNull(spot(20f, 20f, listOf(Box(0f, 0f, 256f, 256f))))
    }

    @Test fun plateOriginIsRespected() {
        val p = PlateSpot.nearestCentre(20f, 20f, 300f, 0f, 256f, 256f, emptyList())
        assertNotNull(p)
        assertEquals(418f, p!!.first, 0.001f)
    }

    @Test fun namedDesignKeepsItsName() {
        assertEquals("Bracket", PlateSpot.objectStem("Bracket.scad", "New part", "Box 1"))
        assertEquals("Bracket", PlateSpot.objectStem("Bracket", "New part", null))
    }

    @Test fun untouchedDefaultNameTakesTheSoloShapeName() {
        assertEquals("Box 1", PlateSpot.objectStem("New part", "New part", "Box 1"))
        assertEquals("New part", PlateSpot.objectStem("New part", "New part", null))
        assertEquals("New part", PlateSpot.objectStem("New part", "New part", "  "))
    }

    @Test fun emptyNameFallsBack() {
        assertEquals("openscad", PlateSpot.objectStem("", "New part", null))
    }
}
