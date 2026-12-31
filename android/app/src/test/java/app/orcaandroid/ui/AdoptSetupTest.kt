package app.orcaandroid.ui

import app.orcaandroid.core.BedShape
import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetRef
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterSetup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AdoptSetupTest {
    private fun setup(prints: List<String>, filaments: List<String>) =
        PrinterSetup(prints.map { PresetRef(it, "", true) }, filaments.map { PresetRef(it, "", true) }, FloatArray(0), 200f, "std", "PLA", emptyList(), "")
    private val mix = mapOf(Mix.KEYS.first() to "1")
    private val device = UiState().device.copy(printer = "P", print = "mine", overrides = mapOf(PresetType.PRINT to mapOf("k" to "1"), PresetType.PRINTER to mapOf("p" to "1")),
        filaments = listOf(FilamentSlot("My PLA", "#111111", mix + ("k" to "1")), FilamentSlot("PETG", "#222222", mapOf("k" to "1"))))

    @Test fun removedPresetsBecomeTheDefaults() {
        val d = device.withSetup(setup(listOf("std"), listOf("PLA", "PETG")))
        assertEquals("std", d.print)
        assertEquals(mapOf(PresetType.PRINTER to mapOf("p" to "1")), d.overrides)
        assertEquals(listOf(FilamentSlot("PLA", "#111111", mix), device.filaments[1]), d.filaments)
    }

    @Test fun aSlotWhosePresetIsMissingKeepsItsPlace() {
        // As saved for the printer before the preset was deleted: the slots after it must not move up.
        val saved = listOf(FilamentSlot("Gone", "#111111"), FilamentSlot("PETG", "#222222"))
        val s = setup(listOf("std"), listOf("PLA", "PETG"))
        assertEquals(listOf(FilamentSlot("PLA", "#111111"), saved[1]), saved.map { it.availableIn(s) })
    }

    @Test fun presetsThatAreStillThereKeepTheirEdits() {
        val s = setup(listOf("std", "mine"), listOf("PLA", "PETG", "My PLA"))
        assertEquals(device.copy(setup = s), device.withSetup(s))
    }

    @Test fun anEditedBedReplacesTheOutlines() {
        val d = device.copy(setup = setup(listOf("mine"), listOf("PLA")))
        val area = floatArrayOf(0f, 0f, 180f, 0f, 180f, 180f)
        val edited = d.withBed(BedShape(area, FloatArray(0), FloatArray(0), true))
        assertArrayEquals(area, edited.setup!!.bed, 0f)
        assertEquals(200f, edited.setup!!.maxHeight)
        assertSame(edited, edited.withBed(BedShape(area.copyOf(), FloatArray(0), FloatArray(0), false)))
    }
}
