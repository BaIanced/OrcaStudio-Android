package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Picking the printer in use again in the printer list changes nothing: its unsaved edits and the slices stay. */
class PickSamePrinterTest {
    private val device = DeviceState(printer = "P", print = "fine", filaments = listOf(FilamentSlot("A")),
        overrides = mapOf(PresetType.PRINT to mapOf("wall_loops" to "3")))

    @Test fun theSelectedPrinterAgainIsNoChange() = assertFalse(device.isOtherPrinter("P"))

    @Test fun anotherPrinterIsAChange() = assertTrue(device.isOtherPrinter("Q"))

    @Test fun anyPrinterIsAChangeWithoutOne() = assertTrue(DeviceState().isOtherPrinter("P"))
}
