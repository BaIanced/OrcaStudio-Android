package app.orcaandroid.render

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BedLookTest {
    private val bambuTypes = listOf("Cool Plate", "Textured Cool Plate", "Supertack Plate", "Engineering Plate", "High Temp Plate", "Textured PEI Plate", null)

    @Test fun `the dark look has no surfaces`() {
        assertArrayEquals(floatArrayOf(0.17f, 0.18f, 0.19f, 0.45f, 0f, 1f), BedLook.DARK.body, 0f)
        for (vendor in listOf("Bambulab", "Prusa", "Voron", "Creality", "")) for (type in bambuTypes) assertNull(BedLook.DARK.surface(vendor, type))
    }

    // "Bambulab" is what the engine calls the vendor of the BBL profiles; a user preset's vendor is "User".
    @Test fun `the sheet follows the maker and Bambu's plate type`() {
        val real = BedLook.REAL
        val gold = real.surface("Bambulab", "Textured PEI Plate")
        assertSame(gold, real.surface("Voron", null))
        assertSame(gold, real.surface("User", "Textured PEI Plate"))
        assertSame(real.surface("Bambulab", "Cool Plate"), real.surface("Bambulab", "Supertack Plate"))
        val different = listOf(gold, real.surface("Bambulab", "Cool Plate"), real.surface("Bambulab", "Engineering Plate"),
            real.surface("Bambulab", "High Temp Plate"), real.surface("Prusa", null), real.surface("Creality", null))
        assertEquals(different.size, different.toSet().size)
    }

    @Test fun `grid, hatching and lettering stand out from every plate`() {
        fun grey(c: FloatArray) = 0.299f * c[0] + 0.587f * c[1] + 0.114f * c[2]
        val themeGrid = floatArrayOf(0x7F / 255f, 0x81 / 255f, 0x8C / 255f)
        for (vendor in listOf("Bambulab", "Prusa", "Voron", "Creality")) for (type in bambuTypes) {
            val s = BedLook.REAL.surface(vendor, type)!!
            val plate = grey(s.color)
            val at = "$vendor $type"
            assertTrue("$at grid", abs(grey(s.line ?: themeGrid) - plate) > 0.13f)
            assertTrue("$at hatching", abs(grey(s.mark) - plate) > 0.22f)
            assertTrue("$at lettering", abs(grey(s.ink) - plate) > 0.35f)
        }
    }
}
