package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Test

class ReopenedWindowTest {
    private val fresh = DeviceState(selectedPrinters = setOf("v/P"))
    private val closed = DeviceState(printer = "P", print = "fine", filaments = listOf(FilamentSlot("A"), FilamentSlot("B")),
        activeFilament = 1, overrides = mapOf(PresetType.PRINT to mapOf("b" to "2")), upload = UploadState.Running(0.5f, true, "P"))

    @Test fun theSelectionAndEditsComeBack() {
        val next = fresh.continuing(closed)
        assertEquals(closed.copy(upload = null, selectedPrinters = fresh.selectedPrinters), next)
    }

    @Test fun aFirstWindowStartsFresh() {
        assertEquals(fresh, fresh.continuing(null))
        assertEquals(fresh, fresh.continuing(DeviceState(print = "fine")))
    }
}
