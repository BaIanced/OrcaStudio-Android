package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import org.junit.Assert.assertEquals
import org.junit.Test

class DeletedFilamentTest {
    @Test fun everySlotWithTheDeletedPresetGetsTheDefault() {
        val slots = listOf(FilamentSlot("Mine", "#111111"), FilamentSlot("PETG", "#222222", mapOf("k" to "1")), FilamentSlot("Mine", "#333333", mapOf("k" to "1")))
        assertEquals(listOf(FilamentSlot("PLA", "#111111"), slots[1], FilamentSlot("PLA", "#333333")), slots.withoutPreset("Mine", "PLA"))
    }

    private val mix = mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to "1,2", Mix.RATIOS to "0.500,0.500")

    @Test fun aMixedSlotStaysMixed() {
        val slot = FilamentSlot("Mine", "#111111", mix + ("k" to "1"), look = "Silk")
        assertEquals(listOf(FilamentSlot("PLA", "#111111", mix)), listOf(slot).withoutPreset("Mine", "PLA"))
        assertEquals(FilamentSlot("New", "#111111", mix, look = "Silk"), slot.savedAs("New"))
    }
}
