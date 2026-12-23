package app.orcaandroid.core

import java.io.File
import java.util.Random

/**
 * Reads cut-off and damaged copies of a small model. A reader may only refuse one with IllegalArgumentException or
 * one of the two "too big" errors, in time and without a huge allocation; the conversion around it ends in a file,
 * null or a "too big" error. The seed is fixed, so a failure repeats.
 */
object ReaderFuzz {
    private val EDGE = intArrayOf(0, 1, -1, 0x7F, 0x80, 0x7FFFFFFF, Int.MIN_VALUE, 0x10000000, 0x00FFFFFF, 0x7FC00000)
    private const val MAX_BYTES = 64L * 1024 * 1024
    private const val MAX_MS = 5_000L

    // The thread's allocation counter of the desktop JVM; android.jar does not have the class, so by reflection.
    private val counter: () -> Long = run {
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val method = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        ({ method.invoke(bean, Thread.currentThread().id) as Long })
    }

    /** Runs [read] on one damaged input; [what] names it in the failure. */
    fun guard(what: String, read: () -> Unit) {
        val start = System.nanoTime()
        val before = counter()
        try {
            read()
        } catch (_: IllegalArgumentException) {
        } catch (_: MeshConvert.TooManyTrianglesException) {
        } catch (e: Throwable) {
            throw AssertionError("$what: $e", e)
        }
        val bytes = counter() - before
        val ms = (System.nanoTime() - start) / 1_000_000
        if (bytes > MAX_BYTES) throw AssertionError("$what: allocated ${bytes shr 20} MB")
        if (ms > MAX_MS) throw AssertionError("$what: took $ms ms")
    }

    private fun readFile(f: File, what: String, bytes: ByteArray) {
        f.writeBytes(bytes)
        // MeshConvert turns every Exception into null, so its own readers are only checked for errors, time and memory.
        when (f.extension) {
            "fbx" -> guard("${f.name}, $what") { FbxReader.read(f) }
            "3ds" -> guard("${f.name}, $what") { Max3dsReader.read(f) }
            "dae" -> guard("${f.name}, $what") { ColladaReader.read(f) }
        }
        guard("${f.name}, $what, converted") { MeshConvert.convert(f, listOf(0xFFFFFF, 0xFF0000)) }
    }

    /** Every cut of [good] (at most 400) and [rounds] copies with one to three damaged places. */
    fun damage(good: ByteArray, rounds: Int, use: (String, ByteArray) -> Unit) {
        val rnd = Random(17)
        val step = maxOf(1, good.size / 400)
        for (n in 0 until good.size step step) use("cut at $n", good.copyOf(n))
        repeat(rounds) { round ->
            val b = good.copyOf()
            repeat(1 + rnd.nextInt(3)) {
                val at = rnd.nextInt(b.size)
                if (rnd.nextBoolean()) b[at] = rnd.nextInt(256).toByte()
                else {
                    val v = EDGE[rnd.nextInt(EDGE.size)]
                    for (i in 0 until 4) if (at + i < b.size) b[at + i] = (v shr (8 * i)).toByte()
                }
            }
            use("round $round", b)
        }
    }

    fun check(dir: File, name: String, good: ByteArray, rounds: Int = 1500) =
        damage(good, rounds) { what, b -> readFile(File(dir, name), what, b) }

    /** The same for text formats: numbers are replaced by other numbers. */
    fun checkText(dir: File, name: String, good: String, rounds: Int = 1500) {
        check(dir, name, good.toByteArray(), rounds / 2)
        val numbers = Regex("-?\\d+(\\.\\d+)?").findAll(good).map { it.range }.toList()
        val values = listOf("0", "-1", "1", "2", "3", "7", "255", "65536", "2147483647", "-2147483648", "4294967296",
            "99999999999999999999", "1e38", "1e400", "NaN", "0.5", "", "5 -2")
        // Few enough places to try every value at every number.
        for (r in numbers) for (v in values) {
            readFile(File(dir, name), "number at ${r.first} = $v", good.replaceRange(r, v).toByteArray())
        }
    }
}
