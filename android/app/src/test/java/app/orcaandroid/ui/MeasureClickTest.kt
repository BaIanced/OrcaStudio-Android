package app.orcaandroid.ui

import app.orcaandroid.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeasureClickTest {
    private val ring = MeasurePoint(Vec3(1f, 2f, 3f), "ring", Vec3(0f, 0f, 1f), 20f)

    @Test fun clickOnGrabbedRingPutsItBack() = assertEquals(ring, grabbedBack(true, false, ring))
    @Test fun dragRepicks() = assertNull(grabbedBack(true, true, ring))
    @Test fun noGrabRepicks() = assertNull(grabbedBack(false, false, ring))

    @Test fun fingerLeavesUnselectedRingForTheSecondRing() {
        assertEquals(false, MeasurePoint.fingerGrabs(ring, 0, null))
        assertEquals(false, MeasurePoint.fingerGrabs(ring, 0, 1))
        assertEquals(true, MeasurePoint.fingerGrabs(ring, 0, 0))
        assertEquals(true, MeasurePoint.fingerGrabs(MeasurePoint(Vec3(0f, 0f, 0f), "edge"), 0, null))
    }

    @Test fun jitterIsNoDrag() = assertEquals(false, pastSlop(100f, 100f, 101f, 100f, 16f))
    @Test fun farMoveIsDrag() = assertEquals(true, pastSlop(100f, 100f, 100f, 130f, 16f))

    @Test fun toolSwitchDropsSelectedPoint() {
        val s = SceneState(measure = listOf(ring, ring), measureActive = 1)
        assertNull(s.withTool(Tool.Measure).measureActive)
        assertEquals(0, s.withTool(Tool.Measure).measure.size)
        assertNull(s.withTool(Tool.None).measureActive)
        assertEquals(2, s.withTool(Tool.None).measure.size)
    }
}
