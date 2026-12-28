package app.orcaandroid.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs

class PackedExtrusionsTest {
    @Test fun `half floats of known values`() {
        for ((v, bits) in listOf(0f to 0, 1f to 0x3c00, -2f to 0xc000, 65504f to 0x7bff, 1e6f to 0x7bff, 0.5f to 0x3800,
            1f / 16384 to 0x0400, 1f / 16777216 to 1, 1f / 3 to 0x3555, 2049f to 0x6800, 2051f to 0x6802))
            assertEquals("$v", bits, PackedExtrusions.half(v))
        assertTrue(PackedExtrusions.rounded(Float.NaN).isNaN())
    }

    @Test fun `every half float survives and the error stays within half a step`() {
        for (h in 0 until 0x7c00) {
            val e = h ushr 10
            val v = if (e == 0) (h and 1023) / 16777216f else Float.fromBits(((e + 112) shl 23) or ((h and 1023) shl 13))
            assertEquals(h, PackedExtrusions.half(v))
            assertEquals(v, PackedExtrusions.rounded(v), 0f)
        }
        for (v in listOf(0.42f, 0.449999f, 220f, 299.99f, 12.345f, 1000.3f)) assertTrue(abs(PackedExtrusions.rounded(v) - v) <= v / 2048)
    }

    @Test fun `records land in their fields`() {
        val n = 2500 // over two batches
        val src = FloatArray(n * PreviewData.EXTRUSION_STRIDE)
        for (i in 0 until n) floatArrayOf(i + 0.1f, 2f, 3f, 4f, 5f, 6.7f, (i % 192).toFloat(), 0.42f, 0.2f, 250f, 100f, 220f, 12.5f, (i % 16).toFloat(), i.toFloat())
            .copyInto(src, i * PreviewData.EXTRUSION_STRIDE)
        val out = ByteBuffer.allocate((n - 1) * PackedExtrusions.BYTES).order(ByteOrder.LITTLE_ENDIAN)
        PackedExtrusions(FloatBuffer.wrap(src)).pack(1, n - 1, out.asIntBuffer())
        for (i in 1 until n) {
            val at = (i - 1) * PackedExtrusions.BYTES
            fun float(f: PackedExtrusions.Field, k: Int = 0) = out.getFloat(at + f.offset + 4 * k)
            fun half(f: PackedExtrusions.Field) = out.getShort(at + f.offset).toInt() and 0xffff
            fun byte(f: PackedExtrusions.Field) = out.get(at + f.offset).toInt() and 0xff
            assertEquals(i + 0.1f, float(PackedExtrusions.P0), 0f)
            assertEquals(6.7f, float(PackedExtrusions.P1, 2), 0f)
            assertEquals(0.2f, float(PackedExtrusions.HEIGHT), 0f)
            assertEquals(PackedExtrusions.half(0.42f), half(PackedExtrusions.WIDTH))
            assertEquals(PackedExtrusions.half(250f), half(PackedExtrusions.SPEED))
            assertEquals(PackedExtrusions.half(100f), half(PackedExtrusions.FAN))
            assertEquals(PackedExtrusions.half(220f), half(PackedExtrusions.TEMPERATURE))
            assertEquals(PackedExtrusions.half(12.5f), half(PackedExtrusions.RATE))
            assertEquals(i % 192, byte(PackedExtrusions.ROLE))
            assertEquals(i % 16, byte(PackedExtrusions.EXTRUDER))
        }
    }
}
