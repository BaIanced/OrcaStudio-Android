package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.TraySource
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

    @Test fun pickingAnotherProcessPresetMarksTheProjectUnsaved() {
        val next = clean.withPrint("fine")
        assertTrue(next.workspace.projectDirty)
        assertEquals("fine", next.device.print)
    }

    @Test fun pickingTheSameProcessPresetIsNoChange() {
        assertFalse(clean.withPrint("fine").copy(workspace = clean.workspace).withPrint("fine").workspace.projectDirty)
    }

    @Test fun changingAFilamentSlotMarksTheProjectUnsaved() {
        val slots = clean.device.filaments
        assertTrue(clean.withFilaments(listOf(slots[0], FilamentSlot("C"))).workspace.projectDirty)
        assertTrue(clean.withFilaments(slots.take(1)).workspace.projectDirty)
        assertTrue(clean.withFilaments(listOf(slots[0].copy(color = "#000000"), slots[1])).workspace.projectDirty)
    }

    @Test fun aSyncThatOnlyNamesTheTrayIsNoChange() {
        val synced = clean.device.filaments.map { it.copy(source = TraySource("s/0/0", "id", it.preset)) }
        assertFalse(clean.withFilaments(synced).workspace.projectDirty)
    }

    @Test fun onlyARealChangeDropsTheSlices() {
        val result = app.orcaandroid.core.SliceResult("a.gcode", "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())
        val sliced = clean.withPrint("fine").withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }.let { it.copy(slicing = it.slicing.copy(results = mapOf(0 to result))) }
        val slots = sliced.device.filaments
        assertEquals(1, sliced.withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }.slicing.results.size)
        assertEquals(1, sliced.withOverrides(PresetType.PRINTER, 0) { it - "k" }.slicing.results.size)
        assertEquals(1, sliced.withFilaments(slots.map { it.copy(source = TraySource("s/0/0", "id", it.preset)) }).slicing.results.size)
        assertEquals(0, sliced.withOverrides(PresetType.PRINT, 0) { it + ("k" to "2") }.slicing.results.size)
        assertEquals(0, sliced.withPrint("fine").slicing.results.size) // drops the edit
        assertEquals(0, sliced.withFilaments(slots + FilamentSlot("C")).slicing.results.size)
        assertEquals(0, sliced.withFilaments(slots.map { it.copy(color = "#000000") }).slicing.results.size)
    }

    private val edited = clean.copy(workspace = clean.workspace.copy(projectDirty = true, projectName = "old"))

    @Test fun aSaveClearsTheUnsavedMark() {
        val next = edited.afterSave(edited, "new")
        assertFalse(next.workspace.projectDirty)
        assertEquals("new", next.workspace.projectName)
    }

    @Test fun anEditDuringTheSaveStaysUnsaved() {
        val setting = edited.withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }.afterSave(edited, "new")
        assertTrue(setting.workspace.projectDirty)
        assertEquals("new", setting.workspace.projectName)
        assertTrue(edited.withOverrides(PresetType.FILAMENT, 1) { it + ("k" to "1") }.afterSave(edited, "new").workspace.projectDirty)
        val moved = edited.copy(workspace = edited.workspace.copy(scene = app.orcaandroid.core.Scene()))
        assertTrue(moved.afterSave(edited, "new").workspace.projectDirty)
    }

    @Test fun aTraySyncDuringTheSaveIsNoEdit() {
        val synced = edited.withFilaments(edited.device.filaments.map { it.copy(source = TraySource("s/0/0", "id", it.preset)) })
        assertFalse(synced.afterSave(edited, "new").workspace.projectDirty)
    }

    @Test fun aProjectOpenedDuringTheSaveKeepsItsName() {
        val other = edited.copy(workspace = edited.workspace.copy(projectName = "other", projectDirty = false))
        assertEquals("other", other.afterSave(edited, "new").workspace.projectName)
        assertFalse(other.afterSave(edited, "new").workspace.projectDirty)
    }

    @Test fun undoingAnEditKeepsTheProjectUnsaved() {
        val edited = clean.withOverrides(PresetType.PRINT, 0) { it + ("k" to "1") }
        assertTrue(edited.withOverrides(PresetType.PRINT, 0) { it - "k" }.workspace.projectDirty)
    }
}
