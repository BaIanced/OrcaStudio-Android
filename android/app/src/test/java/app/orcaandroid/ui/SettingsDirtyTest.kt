package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDirtyTest {
    private val clean = UiState(device = DeviceState(filaments = listOf(FilamentSlot("A"), FilamentSlot("B"))))

    @Test fun processAndPrinterEditsMarkTheProjectUnsaved() {
        for (type in listOf(PresetType.PRINT, PresetType.PRINTER)) {
            val next = clean.withOverrides(type, 0) { it + ("k" to "1") }
            assertTrue(next.workspace.projectDirty)
            assertEquals("1", next.device.overrides[type]?.get("k"))
        }
    }

    @Test fun filamentEditMarksTheProjectUnsaved() {
        val next = clean.withOverrides(PresetType.FILAMENT, 1) { it + ("k" to "1") }
        assertTrue(next.workspace.projectDirty)
        assertEquals(mapOf("k" to "1"), next.device.filaments[1].overrides)
    }

    @Test fun editThatChangesNothingLeavesTheProjectClean() {
        assertFalse(clean.withOverrides(PresetType.PRINT, 0) { it - "k" }.workspace.projectDirty)
        assertFalse(clean.withOverrides(PresetType.FILAMENT, 0) { emptyMap() }.workspace.projectDirty)
    }

    @Test fun undoingAnEditKeepsTheProjectUnsaved() {
        val edited = clean.withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }
        assertTrue(edited.withOverrides(PresetType.PRINT, 0) { it - "k" }.workspace.projectDirty)
    }
}
