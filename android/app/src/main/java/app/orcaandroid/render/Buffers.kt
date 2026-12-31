package app.orcaandroid.render

import androidx.annotation.StringRes
import app.orcaandroid.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel

/**
 * Float data prepared off the GL thread and uploaded by [PlateRenderer]: the scene/paint meshes
 * (8 floats per vertex) and the preview buffers written by the native core.
 */
class FloatData(val data: FloatBuffer, val stride: Int, /** The file has more records than were read. */ val cut: Boolean = false,
    /** The file could not be read at all: there was no memory to map it. */ val noMemory: Boolean = false) {
    val count get() = data.limit() / stride

    companion object {
        /** [maxBytes]: a mapping's limit; a longer file (a scene mesh of over 22 million triangles) is cut there, as mapping it whole throws. */
        fun load(path: String, stride: Int, maxBytes: Long = PreviewData.MAX_BYTES): FloatData? {
            val file = File(path)
            if (!file.exists() || file.length() == 0L) return FloatData(directFloats(0), stride)
            // Memory-mapped, not copied: a big slice's preview runs to hundreds of MB, and a copy in a
            // direct buffer counts against the Java heap (OutOfMemoryError). The engine writes every
            // one of these files to a temporary name and renames it over the old one, so an existing
            // mapping keeps the previous data instead of seeing a truncated file (SIGBUS).
            return RandomAccessFile(file, "r").use { f ->
                val record = 4L * stride
                val bytes = f.channel.map(FileChannel.MapMode.READ_ONLY, 0, minOf(f.length(), maxBytes) / record * record).order(ByteOrder.LITTLE_ENDIAN)
                FloatData(bytes.asFloatBuffer(), stride, cut = f.length() / record * record > bytes.limit())
            }
        }

        /** [load] for the scene and paint meshes, 8 floats a vertex: a mapping the system refuses gives an empty mesh, not a crash. [warn] and [open] are for the tests. */
        fun loadMesh(
            path: String,
            warn: (Throwable) -> Unit = { android.util.Log.w("OrcaRender", "mesh not read: ${File(path).name}", it) },
            open: (String) -> FloatData? = { load(it, 8) },
        ): FloatData? = try {
            open(path)
        } catch (e: OutOfMemoryError) {
            warn(e)
            unread()
        } catch (e: IOException) {
            // FileChannel.map wraps "Map failed" in an IOException.
            warn(e)
            unread()
        }

        private fun unread() = FloatData(directFloats(0), 8, noMemory = true)

        fun directFloats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(maxOf(n, 1) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { it.limit(n) }
    }
}

/** Why the 3D view shows not all objects of the plate; [text] is what the user reads (ui/components/Notices.kt). The slice has them all. */
enum class SceneProblem(@StringRes val text: Int) {
    CUT(R.string.scene_cut),
    NO_MEMORY(R.string.scene_no_memory);

    companion object {
        /** What became of the last scene mesh; the renderer sets it once per upload. */
        val shown = MutableStateFlow<SceneProblem?>(null)

        /** For the scene mesh [mesh] of which [uploaded] vertices are in the graphics memory. */
        fun of(mesh: FloatData, uploaded: Int): SceneProblem? = when {
            mesh.noMemory || uploaded == 0 && mesh.count > 0 -> NO_MEMORY
            mesh.cut -> CUT
            else -> null
        }
    }
}

/** Why a preview is not shown; [text] is what the user reads (ui/components/Notices.kt). */
enum class PreviewProblem(@StringRes val text: Int) {
    TOO_LARGE(R.string.preview_too_large),
    MISSING(R.string.preview_missing),
    NO_MEMORY(R.string.preview_no_memory),
    DEVICE_MEMORY(R.string.preview_device_memory),
    UNREADABLE(R.string.preview_unreadable),
}

/** The outcome of reading a preview: [data], or the [problem] with a [detail] for the log. */
class PreviewLoad(val data: PreviewData?, val problem: PreviewProblem?, val detail: String = "")

/** The three preview buffers of one slice result. */
class PreviewData(val extrusions: FloatData, val travels: FloatData, val markers: FloatData,
    /** How many extrusions come before each travel / marker; null for the files of an older version and for files that do not fit the preview. */
    val travelsAt: FloatData? = null, val markersAt: FloatData? = null) {
    /** Of the travels [from] until [end], the end of those before extrusion [extrusion] is done. */
    fun travelsUntil(extrusion: Int, from: Int, end: Int): Int = before(travelsAt, extrusion, from, end)
    fun markersUntil(extrusion: Int, from: Int, end: Int): Int = before(markersAt, extrusion, from, end)

    private fun before(at: FloatData?, extrusion: Int, from: Int, end: Int): Int {
        if (at == null || at.count < end) return end
        var lo = from; var hi = end
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (countIn(at.data.get(mid)) < extrusion) lo = mid + 1 else hi = mid }
        return lo
    }

    /** What the renderer's buffers for this preview take, in bytes. */
    val graphicsBytes: Long = extrusions.count.toLong() * PackedExtrusions.BYTES + 4L * (travels.count.toLong() * TRAVEL_STRIDE + markers.count.toLong() * MARKER_STRIDE)

    companion object {
        const val EXTRUSION_STRIDE = 15
        const val TRAVEL_STRIDE = 6
        const val MARKER_STRIDE = 4

        /**
         * A file mapping, a GL buffer size and a vertex attribute offset are all a signed 32-bit number of bytes: 2 GB, about
         * 36 million extrusion moves. Larger previews are refused, not mapped in parts: the parts would need over 2 GB of
         * graphics memory and a billion triangles per frame, which no tablet draws.
         */
        const val MAX_BYTES = Int.MAX_VALUE.toLong()

        /**
         * The most graphics memory the toolpaths may take on a device with [ram] bytes: a sixth. Graphics memory is ordinary RAM
         * here, and past its share Android kills the app instead of the driver reporting an error. On a 3 GB device this is about
         * 480 MB; 430 MB of toolpaths ran there, more was never measured.
         */
        fun graphicsLimit(ram: Long): Long = ram / 6

        /**
         * Whether [bytes] of toolpaths leave the graphics memory of a device with [ram] bytes while a slice runs. On a 3 GB
         * device a full plate's slice alone ended at 1240 to 1270 MB; with 290 MB of toolpaths beside it Android killed the
         * app at 1320 to 1370 MB. So up to 4 GB (not measured there) only small ones stay; larger devices keep them all.
         */
        fun leaveForSlice(bytes: Long, ram: Long): Boolean = ram <= SMALL_RAM && bytes > ram / 64

        private const val SMALL_RAM = 4L shl 30

        /** Records of [stride] floats that fit, with the renderer's two dummy records around them (uploadExtrusions). */
        fun maxRecords(stride: Int, maxBytes: Long = MAX_BYTES): Long = maxBytes / (4L * stride) - 2

        /** Whether a file of [bytes] can be shown; a cut-off last record does not count, as in [FloatData.load]. */
        fun fits(bytes: Long, stride: Int, maxBytes: Long = MAX_BYTES): Boolean = bytes / (4L * stride) <= maxRecords(stride, maxBytes)

        private val _problems = MutableStateFlow<Map<String, PreviewProblem>>(emptyMap())

        /** The last [load] of each preview folder that failed; a load that works removes its entry. */
        val problems: StateFlow<Map<String, PreviewProblem>> = _problems

        fun record(dir: String, problem: PreviewProblem?) = _problems.update { if (problem == null) it - dir else it + (dir to problem) }

        fun clearProblems() { _problems.value = emptyMap() }

        /** The toolpaths left the graphics memory for a running slice ([leaveForSlice]); the renderer sets it, Preview says so. */
        val awayForSlice = MutableStateFlow(false)

        /**
         * Null when the preview cannot be shown; [problems] then says why. Reads on [Dispatchers.IO]. Cancelled during the read
         * it records nothing: the plate may have been chosen again meanwhile, and what that load found has to stay.
         * [reader] is for the tests.
         */
        suspend fun load(dir: String, reader: (String) -> PreviewLoad = { read(it) }): PreviewData? {
            val load = withContext(Dispatchers.IO) { reader(dir) }
            if (load.problem != null) android.util.Log.w("OrcaRender", "preview not loaded: ${load.problem}, ${load.detail}")
            record(dir, load.problem)
            return load.data
        }

        /** [load] without the log and [problems]; [maxBytes] and [open] are for the tests. */
        fun read(dir: String, maxBytes: Long = MAX_BYTES, open: (String, Int) -> FloatData? = { path, stride -> FloatData.load(path, stride) }): PreviewLoad {
            val files = listOf("extrusions" to EXTRUSION_STRIDE, "travels" to TRAVEL_STRIDE, "markers" to MARKER_STRIDE)
                .map { (name, stride) -> File("$dir/$name.bin") to stride }
            // The engine writes all three, also when one is empty.
            files.firstOrNull { !it.first.exists() }?.let { return PreviewLoad(null, PreviewProblem.MISSING, it.first.name) }
            files.firstOrNull { (file, stride) -> !fits(file.length(), stride, maxBytes) }
                ?.let { return PreviewLoad(null, PreviewProblem.TOO_LARGE, "${it.first.name}: ${it.first.length()} bytes") }
            return try {
                val (extrusions, travels, markers) = files.map { (file, stride) -> open(file.path, stride)!! }
                // Without these two the preview only shows the travels and markers of the whole layer: no reason to show nothing.
                fun at(name: String, of: FloatData): FloatData? {
                    val file = File("$dir/$name.bin").takeIf { it.exists() } ?: return null
                    val data = try { open(file.path, 1) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
                    return data?.takeIf { it.count == of.count }
                }
                PreviewLoad(PreviewData(extrusions, travels, markers, at("travels_at", travels), at("markers_at", markers)), null)
            } catch (e: OutOfMemoryError) {
                PreviewLoad(null, PreviewProblem.NO_MEMORY, e.toString())
            } catch (e: Exception) {
                // FileChannel.map wraps "Map failed" in an IOException.
                PreviewLoad(null, if (e.cause is OutOfMemoryError) PreviewProblem.NO_MEMORY else PreviewProblem.UNREADABLE, e.toString())
            }
        }
    }

    /** G-code line of extrusion [index] (for the G-code text view). */
    fun gcodeLine(index: Int): Int = if (index in 0 until extrusions.count) countIn(extrusions.data.get(index * EXTRUSION_STRIDE + 14)) else -1
}

/** A count the engine stored as a float's bits (Preview.cpp count_bits), or as a number, as files of older versions have it (1 and up there). */
internal fun countIn(f: Float): Int = f.toRawBits().let { if (it >= 1f.toRawBits()) f.toInt() else it }
