package app.orcaandroid.render

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BedTextureTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun vendor(texture: String, file: String?, size: Int = 10): File {
        val sys = tmp.newFolder("system")
        val dir = File(sys, "V").also { File(it, "machine").mkdirs() }
        File(dir, "machine/M1.json").writeText("""{"type":"machine_model","name":"M1","bed_texture":"$texture"}""")
        if (file != null) File(dir, file).writeBytes(ByteArray(size) { 1 })
        return sys
    }

    @Test fun resolvesSvgInVendorFolder() {
        val f = BedTexture.resolve(vendor("logo.svg", "logo.svg"), "V", "M1")
        assertNotNull(f); assertEquals("logo.svg", f!!.name)
    }

    @Test fun otherVendorIsSearchedWhenVendorUnknown() {
        assertNotNull(BedTexture.resolve(vendor("logo.png", "logo.png"), "", "M1"))
    }

    @Test fun noneForEmptyMissingWrongTypeOrTooBig() {
        assertNull(BedTexture.resolve(vendor("", null), "V", "M1"))
        tmp.root.deleteRecursively(); tmp.root.mkdirs()
        assertNull(BedTexture.resolve(vendor("gone.svg", null), "V", "M1"))
        tmp.root.deleteRecursively(); tmp.root.mkdirs()
        assertNull(BedTexture.resolve(vendor("a.jpg", "a.jpg"), "V", "M1"))
        tmp.root.deleteRecursively(); tmp.root.mkdirs()
        assertNull(BedTexture.resolve(vendor("big.svg", "big.svg", (BedTexture.MAX_FILE_BYTES + 1).toInt()), "V", "M1"))
    }

    @Test fun noEscapeFromVendorFolder() {
        assertNull(BedTexture.resolve(vendor("../../x.svg", null), "V", "M1"))
    }

    @Test fun rasterSizeKeepsAspectAndLimit() {
        assertArrayEquals(intArrayOf(986, 1024), BedTexture.rasterSize(988f, 1026f))
        assertArrayEquals(intArrayOf(1024, 512), BedTexture.rasterSize(10f, 5f))
        assertArrayEquals(intArrayOf(1024, 1), BedTexture.rasterSize(5000f, 1f))
        assertArrayEquals(intArrayOf(1024, 1024), BedTexture.rasterSize(0f, 5f))
    }

    @Test fun sampleSizeIsPowerOfTwo() {
        assertEquals(1, BedTexture.sampleSize(1000, 500))
        assertEquals(2, BedTexture.sampleSize(2048, 100))
        assertEquals(4, BedTexture.sampleSize(4100, 100))
    }

    @Test fun styleColourTransform() {
        assertEquals("#fff", SvgStyle.parseStyle("fill:#fff; stroke : none")["fill"])
        assertEquals(0xFF444646.toInt(), SvgStyle.parseColor("#444646"))
        assertEquals(0xFFFFFFFF.toInt(), SvgStyle.parseColor("#fff"))
        assertNull(SvgStyle.parseColor("url(#g)"))
        assertNull(SvgStyle.parseColor("none"))
        assertEquals(0xFF0A141E.toInt(), SvgStyle.parseColor("rgb(10,20,30)"))
        val t = SvgStyle.parseTransform("translate(5 6) scale(2)")!!
        assertArrayEquals(floatArrayOf(2f, 0f, 0f, 2f, 5f, 6f), t, 1e-6f)
        assertNull(SvgStyle.parseTransform("skewX(3)"))
        assertEquals(listOf(0f, 0f, 988f, 1026f), SvgStyle.numbers("0 0 988 1026"))
    }
}
