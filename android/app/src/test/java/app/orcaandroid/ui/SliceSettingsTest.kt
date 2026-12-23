package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.TraySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SliceSettingsTest {
    private val base = UiState().let { it.copy(device = it.device.copy(printer = "P", print = "fine", filaments = listOf(FilamentSlot("A", "#112233")))) }

    @Test fun anEditDuringTheSliceMakesItsResultOld() {
        val before = base.device.sliceSettings()
        assertNotEquals(before, base.withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }.device.sliceSettings())
        assertNotEquals(before, base.withOverrides(PresetType.FILAMENT, 0) { it + ("k" to "1") }.device.sliceSettings())
        assertNotEquals(before, base.withPrint("draft").device.sliceSettings())
        assertNotEquals(before, base.withFilaments(listOf(FilamentSlot("B", "#112233"))).device.sliceSettings())
    }

    @Test fun anEditTakenBackOrATrayNameKeepsIt() {
        val before = base.device.sliceSettings()
        val back = base.withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }.withOverrides(PresetType.PRINT, 0) { it - "k" }
        assertEquals(before, back.device.sliceSettings())
        val synced = base.withFilaments(base.device.filaments.map { it.copy(source = TraySource("s/0/0", "id", "A")) })
        assertEquals(before, synced.device.sliceSettings())
    }
}
