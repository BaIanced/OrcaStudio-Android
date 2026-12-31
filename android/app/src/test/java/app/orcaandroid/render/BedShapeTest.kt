package app.orcaandroid.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BedShapeTest {
    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float) = floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1)

    @Test fun rectangleBedNeedsNoClip() {
        assertTrue(BedShape.isRect(rect(0f, 0f, 256f, 256f)))
        assertEquals(0, BedShape.clipPolygon(rect(0f, 0f, 256f, 256f)).size)
    }

    @Test fun roundBedIsClippedAndDecimated() {
        val n = 239
        val c = FloatArray(n * 2) { i -> val a = 2 * Math.PI * (i / 2) / n; (100 * if (i % 2 == 0) Math.cos(a) else Math.sin(a)).toFloat() }
        assertFalse(BedShape.isRect(c))
        val clip = BedShape.clipPolygon(c)
        assertEquals(BedShape.MAX_CLIP * 2, clip.size)
        assertTrue(BedShape.contains(clip, 0f, 0f))
        assertFalse(BedShape.contains(clip, 99f, 99f))
    }

    @Test fun kobra3ExcludeRingHatchesOnlyTheBorder() {
        // Kobra 3: outer square 0..255, inner square 2..253, each ring closed on its first point (bridge between them).
        val p = floatArrayOf(0f, 0f, 255f, 0f, 255f, 255f, 0f, 255f, 0f, 0f, 2f, 2f, 2f, 253f, 253f, 253f, 253f, 2f, 2f, 2f)
        val h = BedShape.hatch(p, 4f)
        assertTrue(h.isNotEmpty())
        // Every hatch segment midpoint lies in the 2 mm border, never in the free middle.
        for (i in 0 until h.size / 4) {
            val mx = (h[4 * i] + h[4 * i + 2]) / 2; val my = (h[4 * i + 1] + h[4 * i + 3]) / 2
            assertTrue("($mx,$my) in the free area", mx < 2.01f || mx > 252.99f || my < 2.01f || my > 252.99f)
        }
    }

    @Test fun p1pStyleCornerBlockHatches() {
        val h = BedShape.hatch(rect(0f, 0f, 18f, 28f), 4f)
        assertTrue(h.isNotEmpty())
        for (i in 0 until h.size / 4) {
            for (k in 0..1) {
                assertTrue(h[4 * i + 2 * k] in -0.01f..18.01f)
                assertTrue(h[4 * i + 2 * k + 1] in -0.01f..28.01f)
            }
        }
    }

    private fun strip(x0: Float, x1: Float, depth: Float) = listOf(rect(x0, 0f, x1, depth).toList())
    private fun xs(p: FloatArray) = p.filterIndexed { i, _ -> i % 2 == 0 }

    @Test fun noNozzleMarksWhereEveryNozzleReaches() {
        for (none in listOf(emptyList(), listOf(emptyList<List<Float>>(), emptyList()))) {
            val m = BedShape.nozzleMarks(none)
            assertEquals(0, m.hatch.size + m.letters.size)
        }
    }

    @Test fun twoNozzleStripsStayInPlaceAndCarryALetterEach() {
        // H2D: the first nozzle misses x 325-350, the second x 0-25.
        val m = BedShape.nozzleMarks(listOf(strip(325f, 350f, 320f), strip(0f, 25f, 320f)))
        for (x in xs(m.hatch) + xs(m.letters)) assertTrue("x $x", x in -0.01f..25.01f || x in 324.99f..350.01f)
        // Left strip: only the right nozzle misses it, so L (2 strokes); right strip: R (7 strokes).
        assertEquals(2 * 2, xs(m.letters).count { it < 100f })
        assertEquals(7 * 2, xs(m.letters).count { it > 100f })
        // The hatch leaves the letters free.
        for (i in 0 until m.hatch.size / 4) {
            val mx = (m.hatch[4 * i] + m.hatch[4 * i + 2]) / 2; val my = (m.hatch[4 * i + 1] + m.hatch[4 * i + 3]) / 2
            assertFalse("($mx,$my) over a letter", my in 155f..165f && (mx in 10f..15f || mx in 335f..340f))
        }
    }

    @Test fun oneSidedAndNarrowStrips() {
        // X2D: only the second nozzle misses a strip.
        val x2d = BedShape.nozzleMarks(listOf(emptyList(), strip(0f, 20.5f, 256f)))
        assertTrue(x2d.hatch.isNotEmpty() && xs(x2d.hatch).all { it in -0.01f..20.51f })
        assertEquals(2 * 4, x2d.letters.size)
        // H2C: 5 mm on the right is hatched but too narrow for a letter.
        val h2c = BedShape.nozzleMarks(listOf(strip(325f, 330f, 320f), emptyList()))
        assertTrue(h2c.hatch.isNotEmpty())
        assertEquals(0, h2c.letters.size)
    }

    @Test fun noLetterWhereNeitherNozzleReaches() {
        val m = BedShape.nozzleMarks(listOf(strip(0f, 25f, 320f), strip(0f, 25f, 320f)))
        assertTrue(m.hatch.isNotEmpty())
        assertEquals(0, m.letters.size)
    }

    @Test fun hatchKeepsAHoleFree() {
        val h = BedShape.hatch(listOf(rect(0f, 0f, 100f, 100f), rect(10f, 10f, 90f, 90f)), 8f)
        assertTrue(h.isNotEmpty())
        for (i in 0 until h.size / 4) {
            val mx = (h[4 * i] + h[4 * i + 2]) / 2; val my = (h[4 * i + 1] + h[4 * i + 3]) / 2
            assertFalse("($mx,$my) in the hole", mx in 10.01f..89.99f && my in 10.01f..89.99f)
        }
    }

    @Test fun onBedFollowsARoundBedNotItsBox() {
        val c = FloatArray(200) { i -> val a = 2 * Math.PI * (i / 2) / 100; (100 * if (i % 2 == 0) Math.cos(a) else Math.sin(a)).toFloat() }
        assertTrue(BedShape.onBed(c, 0f, 0f))
        assertTrue(BedShape.onBed(c, 95f, 0f))
        assertFalse(BedShape.onBed(c, 90f, 90f)) // inside the box, beside the bed
    }

    @Test fun onBedKeepsTheEdgesOfARectangle() {
        val r = rect(0f, 0f, 256f, 256f)
        assertTrue(BedShape.onBed(r, 0f, 0f))
        assertTrue(BedShape.onBed(r, 256f, 256f))
        assertFalse(BedShape.onBed(r, 256.5f, 10f))
        assertFalse(BedShape.onBed(FloatArray(0), 0f, 0f))
    }

    private fun box(p: FloatArray) = floatArrayOf(xs(p).min(), p.filterIndexed { i, _ -> i % 2 == 1 }.min(), xs(p).max(), p.filterIndexed { i, _ -> i % 2 == 1 }.max())

    @Test fun h2dWrappingAreaIsCutToTheBack() {
        // Bambu Lab H2D: bed 350 x 320, clumping detection area 145..256 x 310..326 (6 mm past the back edge).
        val cut = BedShape.clipConvex(rect(145f, 310f, 256f, 326f), rect(0f, 0f, 350f, 320f))
        val b = box(cut)
        assertEquals(145f, b[0], 1e-3f); assertEquals(310f, b[1], 1e-3f)
        assertEquals(256f, b[2], 1e-3f); assertEquals(320f, b[3], 1e-3f)
    }

    @Test fun p2sClockwiseWrappingAreaStaysWhole() {
        // Bambu Lab P2S lists its area clockwise: 153x256, 216x256, 216x235, 153x235 on a 256 x 256 bed.
        val area = floatArrayOf(153f, 256f, 216f, 256f, 216f, 235f, 153f, 235f)
        val b = box(BedShape.clipConvex(area, rect(0f, 0f, 256f, 256f)))
        assertEquals(153f, b[0], 1e-3f); assertEquals(235f, b[1], 1e-3f)
        assertEquals(216f, b[2], 1e-3f); assertEquals(256f, b[3], 1e-3f)
        // A clockwise bed outline (and a repeated closing point) cuts the same way.
        val cw = floatArrayOf(0f, 0f, 0f, 256f, 256f, 256f, 256f, 0f, 0f, 0f)
        assertEquals(b.toList(), box(BedShape.clipConvex(area, cw)).toList())
    }

    @Test fun wrappingAreaOffTheBedLeavesNoMarks() {
        assertEquals(0, BedShape.clipConvex(rect(10f, 330f, 50f, 340f), rect(0f, 0f, 350f, 320f)).size)
        // Only touching the edge: a line, no area.
        assertEquals(0, BedShape.clipConvex(rect(10f, 320f, 50f, 340f), rect(0f, 0f, 350f, 320f)).size)
        assertEquals(0, BedShape.wrappingMarks(FloatArray(0), rect(0f, 0f, 350f, 320f)).size)
        assertEquals(0, BedShape.wrappingMarks(floatArrayOf(1f, 1f, 2f, 2f), rect(0f, 0f, 350f, 320f)).size)
    }

    @Test fun wrappingMarksStayInsideTheBedPart() {
        val m = BedShape.wrappingMarks(rect(145f, 310f, 256f, 326f), rect(0f, 0f, 350f, 320f))
        assertTrue(m.size >= 16) // the four outline edges and some hatch
        for (i in 0 until m.size / 2) {
            assertTrue("x ${m[2 * i]}", m[2 * i] in 144.99f..256.01f)
            assertTrue("y ${m[2 * i + 1]}", m[2 * i + 1] in 309.99f..320.01f)
        }
    }

    @Test fun wrappingAreaIsCutToARoundBed() {
        val c = FloatArray(200) { i -> val a = 2 * Math.PI * (i / 2) / 100; (100 * if (i % 2 == 0) Math.cos(a) else Math.sin(a)).toFloat() }
        val cut = BedShape.clipConvex(rect(50f, 50f, 150f, 150f), c)
        assertTrue(cut.size >= 6)
        for (i in 0 until cut.size / 2) {
            val x = cut[2 * i]; val y = cut[2 * i + 1]
            assertTrue("($x,$y) off the bed", x * x + y * y <= 100.01f * 100.01f && x >= 49.99f && y >= 49.99f)
        }
    }

    @Test fun keepOutMarksMatchTheExcludeAreaMarks() {
        val p = rect(0f, 0f, 18f, 28f)
        assertEquals((BedShape.outlineSegments(p) + BedShape.hatch(p)).toList(), BedShape.keepOutMarks(p).toList())
        assertEquals(0, BedShape.keepOutMarks(FloatArray(4)).size)
    }

    /** A wrong number in a preset: at 100 km a float no longer changes by the 4 mm between two lines, and the loop never ended. */
    @Test(timeout = 10_000) fun anAbsurdOutlineEndsWithFewLines() {
        for (size in listOf(1e5f, 1e8f, 1e12f, 3e38f)) {
            val lines = BedShape.hatch(floatArrayOf(0f, 0f, size, 0f, size, size, 0f, size)).size / 4
            assertTrue("$size: $lines", lines <= 2002)
        }
        val far = 2e8f
        assertTrue(BedShape.hatch(floatArrayOf(far, 0f, far + 64, 0f, far + 64, 64f, far, 64f)).size / 4 < 100)
    }
}
