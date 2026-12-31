package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopFixesTest {
    private val bambu = mapOf("max_volumetric_extrusion_rate_slope" to "0", "enable_arc_fitting" to "enabled",
        "overhang_reverse_internal_only" to "0", "overhang_reverse_threshold" to "50%")

    private fun fixes(vararg edits: Pair<String, String>) = desktopFixes((bambu + edits)::get)

    @Test fun extrusionRateSmoothingTurnsArcFittingOff() {
        assertEquals(mapOf("enable_arc_fitting" to "disabled"), fixes("max_volumetric_extrusion_rate_slope" to "200"))
        assertEquals(emptyMap<String, String>(), fixes("max_volumetric_extrusion_rate_slope" to "200", "enable_arc_fitting" to "disabled"))
    }

    @Test fun reversingInnerWallsOnlyMeansOnEveryLayer() =
        assertEquals(mapOf("overhang_reverse_threshold" to "0%"), fixes("overhang_reverse_internal_only" to "1"))

    @Test fun thePelletFlowSetsTheDiameterTheSlicerReads() {
        val flow = "pellet_flow_coefficient"
        // 0.4157 is the desktop's figure for 1.75 mm.
        assertEquals(mapOf(flow to "0.4157", "filament_diameter" to "1.75011"), withPelletDiameter(setOf(flow), mapOf(flow to "0.4157")))
        assertEquals(emptyMap<String, String>(), withPelletDiameter(setOf(flow), mapOf("filament_diameter" to "1.75011")))
        val own = mapOf(flow to "0.4157", "filament_diameter" to "2.85")
        assertEquals(own, withPelletDiameter(setOf(flow, "filament_diameter"), own))
        assertEquals(own, withPelletDiameter(setOf("filament_cost"), own))
        assertEquals(mapOf(flow to "0"), withPelletDiameter(setOf(flow), mapOf(flow to "0")))
    }

    @Test fun aProjectBringsBackOnlyTheUsersOwnEdits() {
        val slope = "max_volumetric_extrusion_rate_slope" to "200"
        val inner = "overhang_reverse_internal_only" to "1"
        val off = "enable_arc_fitting" to "disabled"
        assertEquals(mapOf(slope, inner), withoutDesktopFixes(mapOf(slope, off, inner, "overhang_reverse_threshold" to "0%"), bambu))
        // Without the cause, or with another value, it is an edit. The cause may be the preset's.
        assertEquals(mapOf(off), withoutDesktopFixes(mapOf(off), bambu))
        assertEquals(mapOf(inner, "overhang_reverse_threshold" to "20%"), withoutDesktopFixes(mapOf(inner, "overhang_reverse_threshold" to "20%"), bambu))
        assertEquals(emptyMap<String, String>(), withoutDesktopFixes(mapOf(off), bambu + slope))
        assertEquals(mapOf(off), withoutDesktopFixes(mapOf(off), emptyMap()))
    }

    @Test fun nothingToFixOrNothingLoaded() {
        assertEquals(emptyMap<String, String>(), fixes())
        assertEquals(emptyMap<String, String>(), desktopFixes { null })
    }
}
