package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Test

class NewProjectOverridesTest {
    private val sublayers = "enable_mixed_color_sublayer" to "1"
    private val edits = mapOf(
        PresetType.PRINT to mapOf(sublayers, "layer_height" to "0.12"),
        PresetType.PRINTER to mapOf("retraction_length" to "1"),
    )
    private val plain = FilamentSlot("PLA")
    private val mixed = FilamentSlot("PLA", overrides = mapOf(Mix.IS_MIXED to "1"))

    @Test
    fun aMixedSlotKeepsOnlyTheSublayerSwitch() =
        assertEquals(mapOf(PresetType.PRINT to mapOf(sublayers)), overridesForNewProject(edits, listOf(plain, mixed)))

    @Test
    fun withoutAMixedSlotEverythingIsDropped() {
        assertEquals(emptyMap<PresetType, Map<String, String>>(), overridesForNewProject(edits, listOf(plain)))
        assertEquals(emptyMap<PresetType, Map<String, String>>(),
            overridesForNewProject(mapOf(PresetType.PRINT to mapOf("layer_height" to "0.12")), listOf(mixed)))
    }
}
