package app.orcaandroid.ui.settings

import app.orcaandroid.core.PresetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrintDoctorTest {
    private fun fix(op: DoctorOp) = DoctorFix(PresetType.PRINT, "k", op)

    @Test fun addKeepsTheRange() {
        assertEquals("1.2", fix(DoctorOp.Add(0.4f, 0f, 3f)).newValue("0.8"))
        assertEquals("3", fix(DoctorOp.Add(0.4f, 0f, 3f)).newValue("2.9"))
        assertEquals("150", fix(DoctorOp.Add(-5f, 150f)).newValue("152"))
    }

    @Test fun scaleKeepsPercentAndRange() {
        assertEquals("3000", fix(DoctorOp.Scale(0.6f, 500f, 20000f)).newValue("5000"))
        assertEquals("30%", fix(DoctorOp.Scale(0.5f)).newValue("60%"))
    }

    @Test fun nothingToChange() {
        assertNull(fix(DoctorOp.Set("1")).newValue("1"))
        assertNull(fix(DoctorOp.Add(1f)).newValue(null))
        assertNull(fix(DoctorOp.Set("1")).newValue("1,1"))
        assertNull(fix(DoctorOp.Scale(2f)).newValue("nil,nil"))
        assertNull(fix(DoctorOp.Add(5f, max = 10f)).newValue("10"))
    }

    @Test fun everyNozzleGetsTheFix() {
        // Printers with two nozzles, or two kinds of nozzle, have one entry for each.
        assertEquals("215,215", fix(DoctorOp.Add(-5f, 150f)).newValue("220,220"))
        assertEquals("3000,600,nil", fix(DoctorOp.Scale(0.6f, 500f, 20000f)).newValue("5000, 1000, nil"))
        assertEquals("1,1", fix(DoctorOp.Set("1")).newValue("0,1"))
    }

    @Test fun bedTempGoesToThePlateThatPrints() {
        val bed = DoctorFix(PresetType.FILAMENT, "hot_plate_temp_initial_layer", DoctorOp.Add(5f, 0f, 120f))
        assertEquals("textured_plate_temp_initial_layer", bed.onPlate("Textured PEI Plate").key)
        assertEquals("cool_plate_temp_initial_layer", bed.onPlate("Cool Plate").key)
        assertEquals(bed, bed.onPlate(null))
        assertNull(bed.onPlate("Cool Plate").newValue("0"))
        assertEquals("65", bed.newValue("60"))
    }

    @Test fun neverMovesAgainstTheFix() {
        assertNull(fix(DoctorOp.Scale(1.25f, 20f, 500f)).newValue("700"))
        assertNull(fix(DoctorOp.Add(-5f, 150f)).newValue("100"))
        assertEquals("500", fix(DoctorOp.Scale(1.25f, 20f, 500f)).newValue("450"))
    }

    @Test fun everySymptomHasFixes() {
        DOCTOR_SYMPTOMS.forEach { assert(it.fixes.isNotEmpty() || it.slider != null) }
        assertEquals(DOCTOR_SYMPTOMS.size, DOCTOR_SYMPTOMS.map { it.id }.toSet().size)
    }

    @Test fun retractionGoesToTheFilamentThatHasItsOwn() {
        val fix = DoctorFix(PresetType.PRINTER, "retraction_length", DoctorOp.Add(0.4f, 0f, 3f))
        assertEquals(DoctorFix(PresetType.FILAMENT, "filament_retraction_length", fix.op), fix.onFilament { "0.8" })
        assertEquals(fix, fix.onFilament { "nil,nil" })
        assertEquals(fix, fix.onFilament { null })
        val speed = DoctorFix(PresetType.PRINT, "travel_speed", fix.op)
        assertEquals(speed, speed.onFilament { "1" })
    }
}
