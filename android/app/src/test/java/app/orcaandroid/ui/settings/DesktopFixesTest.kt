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

    @Test fun nothingToFixOrNothingLoaded() {
        assertEquals(emptyMap<String, String>(), fixes())
        assertEquals(emptyMap<String, String>(), desktopFixes { null })
    }
}
