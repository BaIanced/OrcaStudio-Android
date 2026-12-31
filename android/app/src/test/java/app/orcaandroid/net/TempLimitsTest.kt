package app.orcaandroid.net

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TempLimitsTest {
    private val dir = File("../../src-orca/resources/printers")

    @Test
    fun everyModelTheAppNamesHasItsOwnLimits() {
        assumeTrue("the OrcaSlicer submodule is not checked out", dir.isDirectory)
        val expected = mapOf(
            "00M" to TempLimits(300, 110), "00W" to TempLimits(300, 110), "03W" to TempLimits(320, 110),
            "01S" to TempLimits(300, 100), "01P" to TempLimits(300, 100), "030" to TempLimits(300, 80), "039" to TempLimits(300, 100),
            "093" to TempLimits(350, 120), "094" to TempLimits(350, 120),
        )
        for ((serial, limits) in expected) assertEquals(serial, limits, TempLimits.read(dir, serial + "000000000000"))
    }

    @Test
    fun anUnknownModelOrAMissingFileGetsTheCarefulLimits() {
        assertEquals(TempLimits.UNKNOWN, TempLimits.read(dir, "ZZZ000000000000"))
        assertEquals(TempLimits.UNKNOWN, TempLimits.read(File("no-such-folder"), "039000000000000"))
        assertEquals(TempLimits(300, 110), TempLimits.read(File("no-such-folder"), "00M000000000000"))
    }

    @Test
    fun aTargetOverTheLimitIsLowered() {
        val small = TempLimits(300, 80)
        assertEquals("M140 S80\n", PrinterControl.bedTemp(100, small).print?.getString("param"))
        assertEquals("M104 S300\n", PrinterControl.nozzleTemp(350, small).print?.getString("param"))
    }
}
