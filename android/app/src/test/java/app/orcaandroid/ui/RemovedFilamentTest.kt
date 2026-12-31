package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class RemovedFilamentTest {
    private fun mix(components: String, ratios: String) = mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to components, Mix.RATIOS to ratios)
    private val red = FilamentSlot("A", "#FF0000")
    private val green = FilamentSlot("B", "#00FF00")
    private val blue = FilamentSlot("C", "#0000FF")

    @Test fun aMixFollowsItsParts() {
        val m = FilamentSlot("B", "#00AAAA", mix("2,3", "0.700,0.300") + ("k" to "1"))
        val left = listOf(red, green, blue, m).withoutSlot(0)
        assertEquals(listOf(green, blue, m.copy(overrides = mix("1,2", "0.700,0.300") + ("k" to "1"))), left)
        // A slot after the parts goes: nothing to change.
        assertEquals(listOf(red, green, blue, m), listOf(red, green, blue, m, red).withoutSlot(4))
    }

    @Test fun aMixKeepsItsOtherParts() {
        val m = FilamentSlot("A", "#555555", mix("1,2,3", "0.500,0.250,0.250"))
        val left = listOf(red, green, blue, m).withoutSlot(0).last()
        assertEquals(listOf(1 to 0.5f, 2 to 0.5f), Mix.parts(left))
        assertEquals(Mix.blend(listOf("#00FF00", "#0000FF"), listOf(0.5f, 0.5f)), left.color)
    }

    private val gradient = mapOf(Mix.GRADIENT to "1", "filament_mixed_gradient_range" to "0.10,0.90", "filament_mixed_gradient_curve" to "0,0.1|1,0.9")

    @Test fun aGradientStaysWithItsMix() {
        val m = FilamentSlot("B", "#00AAAA", mix("2,3", "0.700,0.300") + gradient)
        assertEquals("renumbered", mix("1,2", "0.700,0.300") + gradient, listOf(red, green, blue, m).withoutSlot(0).last().overrides)
        assertEquals(mix("4,5", "0.700,0.300") + gradient, m.withMixParts { it + 2 }.overrides)
        assertEquals("a part gone", emptyMap<String, String>(), listOf(red, green, blue, m).withoutSlot(1).last().overrides)
        assertEquals("OK without a change", m.overrides, m.overrides.withMix(listOf(2 to 0.7f, 3 to 0.3f)))
        assertEquals("other shares", mix("2,3", "0.500,0.500"), m.overrides.withMix(listOf(2 to 0.5f, 3 to 0.5f)))
        assertEquals("other parts", mix("1,3", "0.700,0.300"), m.overrides.withMix(listOf(1 to 0.7f, 3 to 0.3f)))
        val three = FilamentSlot("A", "#555555", mix("1,2,3", "0.500,0.250,0.250") + gradient)
        assertFalse("three parts had none: it must not start with two", Mix.isGradient(listOf(red, green, blue, three).withoutSlot(0).last()))
        assertFalse(Mix.isGradient(three.withMixParts { minOf(it, 2) }))
    }

    @Test fun oneLeftPartIsNoMix() {
        val m = FilamentSlot("A", "#777700", mix("1,2", "0.500,0.500") + ("k" to "1"))
        val left = listOf(red, green, m).withoutSlot(1).last()
        assertFalse(Mix.isMixed(left))
        assertEquals(mapOf("k" to "1"), left.overrides)
    }

    private fun state(edits: Map<String, String>, preset: Map<String, String> = emptyMap(), active: Int = 0) =
        UiState().let { it.copy(device = it.device.copy(filaments = listOf(red, green, blue), activeFilament = active,
            overrides = mapOf(PresetType.PRINT to edits), presetValues = mapOf(PresetType.PRINT to preset))) }

    private fun printEdits(s: UiState) = s.device.overrides[PresetType.PRINT].orEmpty()

    @Test fun theSupportFilamentStaysTheSameFilament() {
        val edits = mapOf("support_filament" to "3", "support_interface_filament" to "2", "brim_filament_id" to "1", "outer_wall_filament_id" to "3", "wall_loops" to "3")
        assertEquals(mapOf("support_filament" to "2", "support_interface_filament" to "0", "brim_filament_id" to "1", "outer_wall_filament_id" to "2", "wall_loops" to "3"),
            printEdits(state(edits).withoutFilament(1)))
    }

    @Test fun aNumberFromThePresetFollowsToo() {
        val preset = mapOf("support_filament" to "2", "support_interface_filament" to "0", "brim_filament_id" to "7")
        val s = state(emptyMap(), preset).withoutFilament(0)
        // Slot 7 was never there: not this removal's business.
        assertEquals(mapOf("support_filament" to "1"), printEdits(s))
        // The edit goes when it is the preset's value again.
        assertEquals(emptyMap<String, String>(), printEdits(state(mapOf("support_filament" to "3"), preset).withoutFilament(0)))
    }

    /** Kept for three filaments, they would come back for the wrong pairs as soon as a new slot makes it three again. */
    @Test fun flushingVolumesSetByHandStayWithTheirFilaments() {
        fun left(volumes: String, slot: Int) = printEdits(state(mapOf("flush_volumes_matrix" to volumes)).withoutFilament(slot))["flush_volumes_matrix"]
        assertEquals("0,23,32,0", left("0,12,13,21,0,23,31,32,0", 0))
        assertEquals("0,13,31,0", left("0,12,13,21,0,23,31,32,0", 1))
        // One block per nozzle.
        assertEquals("0,12,21,0,0,42,51,0", left("0,12,13,21,0,23,31,32,0,0,42,43,51,0,53,61,62,0", 2))
        assertEquals(null, left("0,1,2,0", 0))
    }

    @Test fun theOpenSlotStaysOpen() {
        assertEquals(1, state(emptyMap(), active = 2).withoutFilament(0).device.activeFilament)
        assertEquals(1, state(emptyMap(), active = 2).withoutFilament(2).device.activeFilament)
        assertEquals(0, state(emptyMap(), active = 0).withoutFilament(2).device.activeFilament)
    }

    @Test fun theLastSlotStays() {
        val one = UiState().let { it.copy(device = it.device.copy(filaments = listOf(red))) }
        assertSame(one, one.withoutFilament(0))
        assertEquals(listOf(red), listOf(red).withoutSlot(0))
    }
}
