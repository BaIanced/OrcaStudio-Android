package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Test

class ReloadKeepsEditsTest {
    private val printerEdit = mapOf(PresetType.PRINTER to mapOf("a" to "1"))
    private val before = DeviceState(printer = "P", print = "fine", filaments = listOf(FilamentSlot("A"), FilamentSlot("B")),
        activeFilament = 1, overrides = printerEdit + (PresetType.PRINT to mapOf("b" to "2")))
    private val reloaded = before.copy(overrides = emptyMap(), activeFilament = 0)

    @Test fun editsAndTheActiveSlotStay() = assertEquals(before, reloaded.withEditsOf(before))

    @Test fun editsOfAProcessThatIsGoneDoNotMoveToAnother() =
        assertEquals(printerEdit, reloaded.copy(print = "draft").withEditsOf(before).overrides)

    @Test fun theActiveSlotExists() =
        assertEquals(0, reloaded.copy(filaments = listOf(FilamentSlot("A"))).withEditsOf(before).activeFilament)
}
