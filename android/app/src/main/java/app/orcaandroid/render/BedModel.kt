package app.orcaandroid.render

import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A printer's own bed model (upstream's `bed_model`, an STL in the vendor folder): where to find it, how to read it and
 * where upstream places it (Bed3D::update_model_offset).
 */
object BedModel {
    /**
     * The absolute `bed_model` file of the machine model [model] (a preset's `printer_model`), looked up in the vendor's
     * `machine/` folder under [systemDir] (Preset.cpp system_printer_bed_model: `<vendor dir>/<bed_model>`). [vendor] is tried
     * first, then every other installed vendor (user presets may not name theirs). Null when there is none or the file is missing.
     */
    fun resolve(systemDir: File, vendor: String, model: String): File? = resolveFile(systemDir, vendor, model, "bed_model")

    /** Like [resolve] for any file-name key of the machine model's JSON (`bed_model`, `bed_texture`). */
    fun resolveFile(systemDir: File, vendor: String, model: String, key: String): File? {
        if (model.isBlank()) return null
        val dirs = buildList {
            if (vendor.isNotBlank()) add(File(systemDir, vendor))
            systemDir.listFiles { f -> f.isDirectory }?.sortedBy { it.name }?.filter { it.name != vendor }?.let(::addAll)
        }
        for (dir in dirs) {
            val json = machineModelJson(dir, model) ?: continue
            val name = json.optString(key)
            if (name.isEmpty()) return null
            return File(dir, name).takeIf { it.isFile && it.canonicalPath.startsWith(dir.canonicalPath) }
        }
        return null
    }

    private fun machineModelJson(vendorDir: File, model: String): JSONObject? {
        val machine = File(vendorDir, "machine")
        fun read(f: File): JSONObject? = runCatching { JSONObject(f.readText()) }.getOrNull()
            ?.takeIf { it.optString("type") == "machine_model" && it.optString("name") == model }
        read(File(machine, "$model.json"))?.let { return it }
        return machine.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.firstNotNullOfOrNull(::read)
    }

    /**
     * Where the model's origin goes, in plate-local mm (x, y, z), as Bed3D::update_model_offset: the centre of the printable
     * area's box, shifted down by -0.41 + GROUND_Z (-0.04) in z. Files named "bbl-3dp-*" are modelled from the bed's corner
     * instead, so half of bed_shape[2] (the bed's far corner, [farX], [farY]) comes off x and y.
     * [minX]..[maxY]: the printable area's box.
     */
    fun offset(fileName: String, minX: Float, minY: Float, maxX: Float, maxY: Float, farX: Float, farY: Float): FloatArray {
        var x = (minX + maxX) / 2f
        var y = (minY + maxY) / 2f
        if ("bbl-3dp-" in fileName) { x -= farX / 2f; y -= farY / 2f }
        return floatArrayOf(x, y, -0.41f + GROUND_Z)
    }

    const val GROUND_Z = -0.04f

    /** Triangles of a binary or ASCII STL as interleaved position + normal floats (6 per vertex, 3 vertices per triangle); empty when unreadable. */
    fun parseStl(bytes: ByteArray): FloatArray {
        val binary = bytes.size >= 84 &&
            ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong().let { it >= 0 && 84L + 50L * it == bytes.size.toLong() }
        return if (binary) parseBinary(bytes) else parseAscii(String(bytes, Charsets.ISO_8859_1))
    }

    private fun parseBinary(b: ByteArray): FloatArray {
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val n = bb.getInt(80)
        val out = FloatArray(n * 18)
        for (t in 0 until n) {
            val o = 84 + 50 * t
            val v = FloatArray(9) { bb.getFloat(o + 12 + it * 4) }
            fill(out, t * 18, v)
        }
        return out
    }

    private fun parseAscii(s: String): FloatArray {
        val nums = ArrayList<Float>()
        for (line in s.lineSequence()) {
            val l = line.trim()
            if (!l.startsWith("vertex")) continue
            val p = l.split(Regex("\\s+"))
            if (p.size < 4) continue
            nums += p[1].toFloatOrNull() ?: continue
            nums += p[2].toFloatOrNull() ?: continue
            nums += p[3].toFloatOrNull() ?: continue
        }
        val tris = nums.size / 9
        val out = FloatArray(tris * 18)
        for (t in 0 until tris) fill(out, t * 18, FloatArray(9) { nums[t * 9 + it] })
        return out
    }

    /** One triangle's vertices [v] (9 floats) into [out] at [at], each with the face normal from the winding. */
    private fun fill(out: FloatArray, at: Int, v: FloatArray) {
        val ux = v[3] - v[0]; val uy = v[4] - v[1]; val uz = v[5] - v[2]
        val wx = v[6] - v[0]; val wy = v[7] - v[1]; val wz = v[8] - v[2]
        var nx = uy * wz - uz * wy; var ny = uz * wx - ux * wz; var nz = ux * wy - uy * wx
        val len = Math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat()
        if (len > 1e-12f) { nx /= len; ny /= len; nz /= len }
        for (k in 0 until 3) {
            out[at + k * 6] = v[k * 3]; out[at + k * 6 + 1] = v[k * 3 + 1]; out[at + k * 6 + 2] = v[k * 3 + 2]
            out[at + k * 6 + 3] = nx; out[at + k * 6 + 4] = ny; out[at + k * 6 + 5] = nz
        }
    }
}
