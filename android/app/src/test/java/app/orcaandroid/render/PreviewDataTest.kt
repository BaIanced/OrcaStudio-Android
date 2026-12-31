package app.orcaandroid.render

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PreviewDataTest {
    private val strides = listOf(PreviewData.EXTRUSION_STRIDE, PreviewData.TRAVEL_STRIDE, PreviewData.MARKER_STRIDE)

    /** A new folder per call: Windows cannot write over a file that is still mapped. */
    private fun folder(extrusions: Int? = 3, travels: Int? = 2, markers: Int? = 1): String {
        val dir = Files.createTempDirectory("preview").toFile().apply { deleteOnExit() }
        fun write(name: String, records: Int?, stride: Int) {
            if (records == null) return
            val bytes = ByteBuffer.allocate(records * stride * 4).order(ByteOrder.LITTLE_ENDIAN)
            repeat(records * stride) { bytes.putFloat(it.toFloat()) }
            File(dir, name).apply { writeBytes(bytes.array()); deleteOnExit() }
        }
        write("extrusions.bin", extrusions, PreviewData.EXTRUSION_STRIDE)
        write("travels.bin", travels, PreviewData.TRAVEL_STRIDE)
        write("markers.bin", markers, PreviewData.MARKER_STRIDE)
        return dir.path
    }

    @Test fun `the largest preview and its two dummy records are still an Int of bytes`() {
        for (stride in strides) {
            val record = 4L * stride
            val max = PreviewData.maxRecords(stride)
            assertTrue((max + 2) * record <= Int.MAX_VALUE)
            assertTrue((max + 3) * record > Int.MAX_VALUE)
            assertTrue(PreviewData.fits(max * record, stride))
            assertTrue("a cut-off last record is not read", PreviewData.fits(max * record + record - 1, stride))
            assertFalse(PreviewData.fits((max + 1) * record, stride))
        }
        assertEquals(35_791_392L, PreviewData.maxRecords(PreviewData.EXTRUSION_STRIDE))
    }

    @Test fun `sizes around 2 GB`() {
        val two = 1L shl 31
        for (stride in strides) {
            assertTrue(PreviewData.fits(0, stride))
            assertTrue(PreviewData.fits(two - 1 - 3 * 4L * stride, stride))
            // An Int would see the last two as 0 and as one record.
            for (bytes in listOf(two - 1, two, two + 1, 2 * two, 2 * two + 4L * stride)) assertFalse("$bytes", PreviewData.fits(bytes, stride))
        }
    }

    @Test fun `a normal preview loads`() {
        val load = PreviewData.read(folder())
        assertNull(load.problem)
        val data = load.data!!
        assertEquals(listOf(3, 2, 1), listOf(data.extrusions.count, data.travels.count, data.markers.count))
        assertEquals(44, data.gcodeLine(2))
    }

    private fun counts(dir: String, name: String, n: Int) = File(dir, name).apply {
        val bytes = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(n) { bytes.putInt(it + 1) }
        writeBytes(bytes.array()); deleteOnExit()
    }

    @Test fun `the counts before each travel and marker load with the preview`() {
        val dir = folder().also { counts(it, "travels_at.bin", 2); counts(it, "markers_at.bin", 1) }
        val data = PreviewData.read(dir).data!!
        assertEquals(listOf(2, 1), listOf(data.travelsAt!!.count, data.markersAt!!.count))
        assertEquals(1, data.travelsUntil(2, 0, 2))
    }

    @Test fun `counts that do not fit the travels and markers are left out`() {
        val dir = folder().also { counts(it, "travels_at.bin", 5); counts(it, "markers_at.bin", 0) }
        val load = PreviewData.read(dir)
        assertNull(load.problem)
        assertNull(load.data!!.travelsAt)
        assertNull(load.data!!.markersAt)
        assertEquals(2, load.data!!.travelsUntil(1, 0, 2))
    }

    @Test fun `counts that cannot be read leave the preview`() {
        val dir = folder().also { counts(it, "travels_at.bin", 2); counts(it, "markers_at.bin", 1) }
        for (error in listOf(IOException("gone"), OutOfMemoryError())) {
            val load = PreviewData.read(dir) { path, stride -> if (path.endsWith("_at.bin")) throw error else FloatData.load(path, stride) }
            assertNull(load.problem)
            assertEquals(3, load.data!!.extrusions.count)
            assertNull(load.data!!.travelsAt)
        }
    }

    @Test fun `empty files are a preview without moves, not a problem`() {
        val load = PreviewData.read(folder(0, 0, 0))
        assertNull(load.problem)
        assertEquals(0, load.data!!.extrusions.count)
    }

    @Test fun `a preview over the limit is refused without opening it`() {
        val limit = 5L * 4 * PreviewData.EXTRUSION_STRIDE
        assertNotNull(PreviewData.read(folder(extrusions = 3), limit).data)
        val load = PreviewData.read(folder(extrusions = 4), limit) { _, _ -> throw AssertionError("opened") }
        assertNull(load.data)
        assertEquals(PreviewProblem.TOO_LARGE, load.problem)
    }

    @Test fun `each missing file is reported`() {
        for (dir in listOf(folder(extrusions = null), folder(travels = null), folder(markers = null))) {
            val load = PreviewData.read(dir)
            assertNull(load.data)
            assertEquals(PreviewProblem.MISSING, load.problem)
        }
    }

    @Test fun `memory and read errors are reported`() {
        val dir = folder()
        fun problem(error: Throwable) = PreviewData.read(dir) { _, _ -> throw error }.also { assertNull(it.data) }.problem
        assertEquals(PreviewProblem.NO_MEMORY, problem(OutOfMemoryError()))
        assertEquals(PreviewProblem.NO_MEMORY, problem(IOException("Map failed", OutOfMemoryError("Map failed"))))
        assertEquals(PreviewProblem.UNREADABLE, problem(IOException("EIO")))
    }

    @Test fun `a problem stays until its plate loads or a new slice clears it`() {
        PreviewData.clearProblems()
        PreviewData.record("plate_1", PreviewProblem.TOO_LARGE)
        PreviewData.record("plate_2", null)
        assertEquals(mapOf("plate_1" to PreviewProblem.TOO_LARGE), PreviewData.problems.value)
        // load() of a good preview, all the way.
        val good = folder()
        PreviewData.record(good, PreviewProblem.MISSING)
        assertNotNull(runBlocking { PreviewData.load(good) })
        assertEquals(setOf("plate_1"), PreviewData.problems.value.keys)
        PreviewData.clearProblems()
        assertTrue(PreviewData.problems.value.isEmpty())
    }

    // Plates A, B, A in quick succession: the first load of A ends after the second one was drawn and refused.
    @Test fun `a cancelled load does not clear the problem found since`() = runBlocking {
        PreviewData.clearProblems()
        val dir = folder()
        val reading = CountDownLatch(1)
        val go = CountDownLatch(1)
        val first = launch(Dispatchers.Default) {
            PreviewData.load(dir) { reading.countDown(); go.await(); PreviewData.read(it) }
        }
        assertTrue(reading.await(10, TimeUnit.SECONDS))
        first.cancel()
        PreviewData.record(dir, PreviewProblem.DEVICE_MEMORY)
        go.countDown()
        first.join()
        assertEquals(PreviewProblem.DEVICE_MEMORY, PreviewData.problems.value[dir])
        PreviewData.clearProblems()
    }

    @Test fun `the graphics bytes count the packed record, travels and markers`() {
        val data = PreviewData.read(folder(extrusions = 3, travels = 2, markers = 1)).data!!
        assertEquals(3L * 40 + 2 * 24 + 16, data.graphicsBytes)
    }

    @Test fun `the largest preview that ran on a 3 GB device stays allowed`() {
        assertTrue(PreviewData.graphicsLimit(2_900_000_000) > 432_000_000)
    }

    @Test fun `toolpaths leave for a slice only on a small device and only when they are big`() {
        val fullPlate = 292_000_000L
        assertTrue(PreviewData.leaveForSlice(fullPlate, 3_088_814_076))
        assertTrue(PreviewData.leaveForSlice(fullPlate, 3_900_000_000))
        assertFalse(PreviewData.leaveForSlice(fullPlate, 5_600_000_000))
        assertFalse(PreviewData.leaveForSlice(4 * fullPlate, 11_500_000_000))
        assertFalse(PreviewData.leaveForSlice(20_000_000, 3_088_814_076))
        assertFalse(PreviewData.leaveForSlice(0, 3_088_814_076))
        // The memory of the device is unknown.
        assertFalse(PreviewData.leaveForSlice(fullPlate, Long.MAX_VALUE))
    }

    @Test fun `a scene mesh past the mapping limit is cut there instead of throwing`() {
        // 3 triangles of 96 bytes under a limit of 2.5: whole vertices only. The real limit, 2 GB, ends between two triangles.
        val file = File.createTempFile("scene", ".bin").apply { deleteOnExit(); writeBytes(ByteArray(3 * 96)) }
        val data = FloatData.load(file.path, 8, 240L)!!
        assertEquals(7, data.count)
        assertEquals(9, FloatData.load(file.path, 8)!!.count)
        assertEquals(0L, PreviewData.MAX_BYTES / 32 % 3)
    }

    @Test fun `every problem has its own text`() {
        assertEquals(PreviewProblem.entries.size, PreviewProblem.entries.map { it.text }.toSet().size)
    }

    @Test fun aSceneThatIsNotShownWholeHasAReason() {
        val f = File.createTempFile("scene", ".bin").apply { deleteOnExit(); writeBytes(ByteArray(32 * 9 + 5)) }
        val whole = FloatData.load(f.path, 8)!!
        assertEquals(null, SceneProblem.of(whole, whole.count))
        assertEquals(SceneProblem.NO_MEMORY, SceneProblem.of(whole, 0))
        val cut = FloatData.load(f.path, 8, maxBytes = 200)!!
        assertEquals(6, cut.count)
        assertEquals(SceneProblem.CUT, SceneProblem.of(cut, cut.count))
        assertEquals(null, SceneProblem.of(FloatData(FloatData.directFloats(0), 8), 0))
    }

    @Test fun aMeshThatCannotBeMappedIsNamedNotThrown() {
        for (e in listOf(OutOfMemoryError("Map failed"), java.io.IOException("Map failed"))) {
            val mesh = FloatData.loadMesh("scene.bin", warn = {}) { throw e }!!
            assertEquals(0, mesh.count)
            assertEquals(SceneProblem.NO_MEMORY, SceneProblem.of(mesh, 0))
        }
    }

    /** As the engine writes it (Preview.cpp count_bits): a float number would give 16777216 for 16777217. */
    @Test fun gcodeLinesAreExactPastSixteenMillion() {
        val d = FloatData.directFloats(3 * PreviewData.EXTRUSION_STRIDE)
        listOf(16_777_217, 36_000_001, 0).forEachIndexed { i, n -> d.put(i * PreviewData.EXTRUSION_STRIDE + 14, Float.fromBits(n)) }
        val none = FloatData(FloatData.directFloats(0), 1)
        val p = PreviewData(FloatData(d, PreviewData.EXTRUSION_STRIDE), none, none)
        assertEquals(listOf(16_777_217, 36_000_001, 0, -1), (0..3).map { p.gcodeLine(it) })
        // A session saved by an older version has the number itself.
        d.put(14, 1f); d.put(PreviewData.EXTRUSION_STRIDE + 14, 123_456f)
        assertEquals(listOf(1, 123_456), (0..1).map { p.gcodeLine(it) })
    }
}
