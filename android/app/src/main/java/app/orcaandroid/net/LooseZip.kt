package app.orcaandroid.net

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException

/**
 * Reads a zip through its directory, for the zips model sites make on the fly. Android's ZipFile refuses one with
 * two files of the same name (Printables cuts long names), and ZipInputStream one with 64-bit sizes behind a file.
 */
internal class LooseZip(file: File) : Closeable {
    class Entry(val name: String, val size: Long, val packed: Long, val method: Int, val flags: Int, val header: Long) {
        val isDirectory get() = name.endsWith("/")
    }

    private val raf = RandomAccessFile(file, "r")
    val entries: List<Entry> = try { readDirectory() } catch (e: Throwable) { raf.close(); throw e }

    private fun read(at: Long, n: Int): ByteBuffer {
        if (at < 0 || at + n > raf.length()) throw ZipException("damaged zip")
        val b = ByteArray(n)
        raf.seek(at)
        raf.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun ByteBuffer.u16(at: Int) = getShort(at).toInt() and 0xffff
    private fun ByteBuffer.u32(at: Int) = getInt(at).toLong() and MAX32

    private fun readDirectory(): List<Entry> {
        val tailSize = minOf(raf.length(), 22L + 0xffff).toInt()
        val tailAt = raf.length() - tailSize
        val tail = read(tailAt, tailSize)
        val i = (tailSize - 22 downTo 0).firstOrNull { tail.getInt(it) == 0x06054b50 && it + 22 + tail.u16(it + 20) <= tailSize }
            ?: throw ZipException("not a zip")
        var end = tailAt + i
        var size = tail.u32(i + 12)
        var offset = tail.u32(i + 16)
        if (end >= 20) {
            val locator = read(end - 20, 20)
            if (locator.getInt(0) == 0x07064b50) {
                val at = locator.getLong(8)
                val end64 = read(at, 56)
                if (end64.getInt(0) != 0x06064b50) throw ZipException("damaged zip")
                end = at
                size = end64.getLong(40)
                offset = end64.getLong(48)
            }
        }
        if (size < 0 || size > MAX_DIRECTORY || offset < 0) throw ZipException("damaged zip")
        val start = end - size
        val shift = start - offset // bytes put before the zip
        val dir = read(start, size.toInt())
        val out = ArrayList<Entry>()
        var p = 0
        while (p + 46 <= dir.capacity() && dir.getInt(p) == 0x02014b50) {
            val nameLen = dir.u16(p + 28)
            val extraLen = dir.u16(p + 30)
            val next = p + 46 + nameLen + extraLen + dir.u16(p + 32)
            if (next > dir.capacity()) throw ZipException("damaged zip")
            var packed = dir.u32(p + 20)
            var full = dir.u32(p + 24)
            var header = dir.u32(p + 42)
            var x = p + 46 + nameLen
            val extraEnd = x + extraLen
            while (x + 4 <= extraEnd) {
                val fieldEnd = x + 4 + dir.u16(x + 2)
                if (dir.u16(x) == 1 && fieldEnd <= extraEnd) {
                    var v = x + 4
                    fun long(old: Long) = if (old == MAX32 && v + 8 <= fieldEnd) dir.getLong(v).also { v += 8 } else old
                    full = long(full)
                    packed = long(packed)
                    header = long(header)
                }
                x = fieldEnd
            }
            if (full < 0 || packed < 0 || header < 0) throw ZipException("damaged zip")
            out += Entry(String(dir.array(), p + 46, nameLen, Charsets.UTF_8), full, packed, dir.u16(p + 10), dir.u16(p + 8), header + shift)
            p = next
        }
        return out
    }

    /** The unpacked bytes of [e]; read one entry at a time. */
    fun open(e: Entry): InputStream {
        if (e.flags and 1 != 0) throw ZipException("the zip has a password")
        val h = read(e.header, 30)
        if (h.getInt(0) != 0x04034b50) throw ZipException("damaged zip")
        val data = Slice(e.header + 30 + h.u16(26) + h.u16(28), e.packed)
        return when (e.method) {
            0 -> data
            8 -> {
                val inflater = Inflater(true)
                // Inflater without a zlib header wants one more byte than the data has.
                object : InflaterInputStream(SequenceInputStream(data, ByteArray(1).inputStream()), inflater, 64 * 1024) {
                    override fun close() { super.close(); inflater.end() }
                }
            }
            else -> throw ZipException("unsupported zip compression ${e.method}")
        }
    }

    override fun close() = raf.close()

    private inner class Slice(private var at: Long, private var left: Long) : InputStream() {
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (left <= 0) return -1
            raf.seek(at)
            val n = raf.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw EOFException("damaged zip")
            at += n
            left -= n
            return n
        }
    }

    private companion object {
        const val MAX32 = 0xffffffffL
        const val MAX_DIRECTORY = 64L * 1024 * 1024
    }
}
