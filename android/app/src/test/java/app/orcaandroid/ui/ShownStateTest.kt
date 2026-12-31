package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Plate
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterInfo
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SliceResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The values that Save, Send and the slicer take from the state: which slice, which setting, which plate type. */
class ShownStateTest {
    private fun slice(file: String) =
        SliceResult(file, "", 0.0, 0.0, 0.0, 0.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())

    /** [SliceState.shownResult] is the G-code file that is saved and sent. */
    @Test fun theShownSliceIsThePreviewPlates() {
        val s = SliceState(results = mapOf(0 to slice("one"), 2 to slice("three")), previewPlate = 2)
        assertEquals("three", s.shownResult!!.gcodeFile)
        assertNull("no slice of another plate instead", s.copy(previewPlate = 1).shownResult)
        assertEquals("an opened file covers it", "file", s.copy(external = slice("file")).shownResult!!.gcodeFile)
    }

    @Test fun anUnsavedEditCountsBeforeThePreset() {
        val d = DeviceState(print = "P", printer = "M", filaments = listOf(FilamentSlot("A", overrides = mapOf("t" to "1")), FilamentSlot("B", overrides = mapOf("t" to "2"))),
            overrides = mapOf(PresetType.PRINT to mapOf("walls" to "4")),
            presetValues = mapOf(PresetType.PRINT to mapOf("walls" to "2", "infill" to "15%"), PresetType.FILAMENT to mapOf("t" to "0", "fan" to "50")))
        assertEquals("4", d.value(PresetType.PRINT, "walls"))
        assertEquals("15%", d.value(PresetType.PRINT, "infill"))
        assertNull("not another preset's", d.value(PresetType.PRINTER, "walls"))
        assertEquals("1", d.value(PresetType.FILAMENT, "t"))
        val second = d.copy(activeFilament = 1)
        assertEquals("the slot in the editor", "2", second.value(PresetType.FILAMENT, "t"))
        assertEquals(listOf("P", "B", "M"), listOf(PresetType.PRINT, PresetType.FILAMENT, PresetType.PRINTER).map(second::presetName))
    }

    @Test fun aPlateWithoutItsOwnTypeFollowsTheDefault() {
        fun plate(type: String) = Plate(0, 0f, 0f, type, 0, emptyList(), null)
        val setup = PrinterSetup(emptyList(), emptyList(), FloatArray(0), 0f, "", "", listOf("Cool Plate", "Hot Plate", "Textured PEI Plate"), "Hot Plate")
        val s = UiState(workspace = SceneState(scene = Scene(plates = listOf(plate(""), plate("Cool Plate")))),
            device = DeviceState(setup = setup, hiddenBedTypes = setOf("Cool Plate", "Hot Plate")))
        assertEquals("Hot Plate", s.bedTypeOf(0))
        assertEquals("Cool Plate", s.bedTypeOf(1))
        assertEquals("a hidden one stays while it is in use", listOf("Cool Plate", "Textured PEI Plate"), s.device.bedTypeChoices("Cool Plate"))
        assertEquals(listOf("Textured PEI Plate"), s.device.bedTypeChoices(null))
    }

    @Test fun aPresetForAnotherNozzleIsHiddenAndToldOf() {
        fun printer(name: String, nozzle: Double, system: Boolean = true) = PrinterInfo(name, "V", "Model A", nozzle, system)
        val d = DeviceState(printers = listOf(printer("A 0.4", 0.4), printer("A 0.6", 0.6), printer("Mine 0.2", 0.2, system = false), printer("A 0.8", 0.8)),
            printer = "A 0.4", selectedPrinters = setOf("Model A|0.4", "Model A|0.6"), installedNozzles = mapOf("Model A" to 0.4f))
        assertEquals(listOf("A 0.4"), d.visiblePrinters.map { it.name })
        assertNull(d.nozzleMismatch)
        val wrong = d.copy(printer = "A 0.6")
        assertEquals("the one in use stays in the list", listOf("A 0.4", "A 0.6"), wrong.visiblePrinters.map { it.name })
        assertEquals(0.4f, wrong.nozzleMismatch)
        assertEquals("without the filter: the chosen and the user's own", listOf("A 0.4", "A 0.6", "Mine 0.2"), d.copy(matchNozzle = false).visiblePrinters.map { it.name })
        assertEquals("no report, no filter", 3, d.copy(installedNozzles = emptyMap()).visiblePrinters.size)
    }
}
