package app.orcaandroid.core

import app.orcaandroid.ui.PresetController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mixed filament slots and slot colours: what a slot prints with, and what a reopened project keeps of it. */
class MixTest {
    private fun mixed(components: String, ratios: String, vararg more: Pair<String, String>) =
        FilamentSlot("PLA", overrides = mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to components, Mix.RATIOS to ratios) + more)

    @Test fun thePartsOfAMix() {
        assertEquals(listOf(1 to 0.25f, 3 to 0.75f), Mix.parts(mixed("1,3", "0.250,0.750")))
        assertEquals("without shares: even", listOf(1 to 0.5f, 2 to 0.5f), Mix.parts(mixed("1, 2", "")))
        assertEquals(emptyList<Pair<Int, Float>>(), Mix.parts(FilamentSlot("PLA")))
        assertEquals("switched off", emptyList<Pair<Int, Float>>(), Mix.parts(mixed("1,3", "0.5,0.5", Mix.IS_MIXED to "0")))
    }

    /** Slots picked again hold no recipe: the one last saved for the slot comes back, but nothing else of that slot. */
    @Test fun aSlotGetsTheSavedRecipeOnly() {
        val saved = mixed("1,2", "0.5,0.5", "nozzle_temperature" to "250")
        val recipe = saved.overrides - "nozzle_temperature"
        assertEquals(mapOf("filament_flow_ratio" to "0.9") + recipe, Mix.carry(FilamentSlot("PLA", overrides = mapOf("filament_flow_ratio" to "0.9")), saved))
        val plain = FilamentSlot("PLA", overrides = mapOf(Mix.IS_MIXED to "0"))
        assertEquals("a project's slot that is no mix stays none", plain.overrides, Mix.carry(plain, saved))
        assertEquals("its own wins", mixed("2,3", "0.1,0.9").overrides, Mix.carry(mixed("2,3", "0.1,0.9"), saved))
        assertEquals(emptyMap<String, String>(), Mix.carry(FilamentSlot("PLA"), null))
    }

    @Test fun aGradientIsAMixOfTwo() {
        assertTrue(Mix.isGradient(mixed("1,2", "0.5,0.5", Mix.GRADIENT to "1")))
        assertFalse(Mix.isGradient(mixed("1,2", "0.5,0.5")))
        assertFalse(Mix.isGradient(mixed("1,2,3", "0.4,0.3,0.3", Mix.GRADIENT to "1")))
        assertFalse("switched off", Mix.isGradient(mixed("1,2", "0.5,0.5", Mix.GRADIENT to "1", Mix.IS_MIXED to "0")))
    }

    @Test fun blendedColours() {
        assertEquals("#FF0000", Mix.blend(listOf("#FF0000", "#0000FF"), listOf(1f, 0f)))
        // Half of each in linear light: 255 * 0.5^(1 / 2.2) = 186.
        assertEquals("#BA00BA", Mix.blend(listOf("#FF0000", "#0000FF"), listOf(0.5f, 0.5f)))
        assertEquals("shares need not add up to 1", "#BA00BA", Mix.blend(listOf("FF0000", "0000FF"), listOf(3f, 3f)))
        assertEquals("no share at all", "#808080", Mix.blend(listOf("#FF0000"), listOf(0f)))
    }

    /** The G-code, the project and the plate take the colour from the slot. */
    @Test fun aSlotWithoutAColourGetsTheOneOfItsPlace() {
        val out = PresetController.withColors(listOf(FilamentSlot("A"), FilamentSlot("B", "#123456"), FilamentSlot("C", ""), FilamentSlot("D")))
        assertEquals("#123456", out[1].color)
        assertTrue(out.all { Regex("#[0-9A-F]{6}").matches(it.color!!) })
        assertEquals("different for each slot", 4, out.map { it.color }.toSet().size)
        assertEquals(listOf("A", "B", "C", "D"), out.map { it.preset })
        assertEquals("and the same the next time", out, PresetController.withColors(out))
    }
}
