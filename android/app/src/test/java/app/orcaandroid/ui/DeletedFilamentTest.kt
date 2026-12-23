package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import org.junit.Assert.assertEquals
import org.junit.Test

class DeletedFilamentTest {
    @Test fun everySlotWithTheDeletedPresetGetsTheDefault() {
        val slots = listOf(FilamentSlot("Mine", "#111111"), FilamentSlot("PETG", "#222222", mapOf("k" to "1")), FilamentSlot("Mine", "#333333", mapOf("k" to "1")))
        assertEquals(listOf(FilamentSlot("PLA", "#111111"), slots[1], FilamentSlot("PLA", "#333333")), slots.withoutPreset("Mine", "PLA"))
    }
}
