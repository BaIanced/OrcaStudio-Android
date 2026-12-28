package app.orcaandroid.render

import android.opengl.GLES30.GL_FLOAT
import android.opengl.GLES30.GL_HALF_FLOAT
import android.opengl.GLES30.GL_UNSIGNED_BYTE
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * The toolpath records as the GPU gets them: 40 bytes a segment instead of the 60 of extrusions.bin ([source]). The ends and
 * the height stay floats, since joints and layer edges need them exact; the rest is half floats (11 bits) and bytes. The
 * G-code line stays in the file ([PreviewData.gcodeLine]).
 */
class PackedExtrusions(private val source: FloatBuffer) {
    /** A vertex attribute: [size] values of GL type [type], [offset] bytes into the record. */
    class Field(val size: Int, val type: Int, val offset: Int) {
        fun shifted(bytes: Int) = Field(size, type, offset + bytes)
    }

    private val records = source.duplicate()
    private val from = FloatArray(BATCH * PreviewData.EXTRUSION_STRIDE)
    private val to = IntArray(BATCH * INTS)

    /** Writes the segments [first] until [first] + [count] to [out], in the machine's (little endian) byte order. */
    fun pack(first: Int, count: Int, out: IntBuffer) {
        records.position(first * PreviewData.EXTRUSION_STRIDE)
        var left = count
        while (left > 0) {
            val n = minOf(left, BATCH)
            records.get(from, 0, n * PreviewData.EXTRUSION_STRIDE)
            for (i in 0 until n) {
                val f = i * PreviewData.EXTRUSION_STRIDE
                val t = i * INTS
                for (k in 0 until 6) to[t + k] = from[f + k].toRawBits()
                to[t + 6] = from[f + 8].toRawBits()
                to[t + 7] = half(from[f + 7]) or (half(from[f + 9]) shl 16)
                to[t + 8] = half(from[f + 10]) or (half(from[f + 11]) shl 16)
                to[t + 9] = half(from[f + 12]) or (byte(from[f + 6]) shl 16) or (byte(from[f + 13]) shl 24)
            }
            out.put(to, 0, n * INTS)
            left -= n
        }
    }

    companion object {
        const val BYTES = 40
        private const val INTS = BYTES / 4
        private const val BATCH = 1024

        val P0 = Field(3, GL_FLOAT, 0)
        val P1 = Field(3, GL_FLOAT, 12)
        val HEIGHT = Field(1, GL_FLOAT, 24)
        val WIDTH = Field(1, GL_HALF_FLOAT, 28)
        val SPEED = Field(1, GL_HALF_FLOAT, 30)
        val FAN = Field(1, GL_HALF_FLOAT, 32)
        val TEMPERATURE = Field(1, GL_HALF_FLOAT, 34)
        val RATE = Field(1, GL_HALF_FLOAT, 36)
        /** Role + 32 * (depth label + 1), up to 191 (Preview.cpp). */
        val ROLE = Field(1, GL_UNSIGNED_BYTE, 38)
        val EXTRUDER = Field(1, GL_UNSIGNED_BYTE, 39)

        /** What the colour [scheme] (PreviewStyle.scheme) shows. */
        fun value(scheme: Int): Field = when (scheme) {
            1 -> SPEED; 2 -> HEIGHT; 3 -> WIDTH; 4 -> FAN; 5 -> TEMPERATURE; 6 -> RATE; 7 -> EXTRUDER; else -> ROLE
        }

        private fun byte(v: Float): Int = (v + 0.5f).toInt().coerceIn(0, 255)

        /** [v] as a half float's 16 bits, to the nearest (ties to even); past the largest one (65504) that one. */
        fun half(v: Float): Int {
            val bits = v.toRawBits()
            val sign = (bits ushr 16) and 0x8000
            val a = bits and 0x7fffffff
            if (a > 0x7f800000) return sign or 0x7e00
            if (a >= 0x477ff000) return sign or 0x7bff
            // Below 2^-14 a half counts in steps of 2^-24.
            if (a < 0x38800000) return sign or Math.rint(Float.fromBits(a) * 16777216.0).toInt()
            val r = a - 0x38000000
            return sign or ((r + 0xfff + ((r ushr 13) and 1)) ushr 13)
        }

        /** [v] as the shader reads it back from a half float. */
        fun rounded(v: Float): Float {
            val h = half(v)
            val e = (h ushr 10) and 31
            val m = h and 1023
            val a = when (e) { 0 -> m / 16777216f; 31 -> Float.NaN; else -> Float.fromBits(((e + 112) shl 23) or (m shl 13)) }
            return if (h and 0x8000 != 0) -a else a
        }
    }
}
