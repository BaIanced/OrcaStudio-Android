package app.orcaandroid.render

/**
 * What the renderer has to know of a scene mesh (8 floats a vertex: position, normal, selection id, type), read in one pass
 * when it is uploaded: on the GL thread, so it holds up the next frame.
 */
internal class MeshFacts(
    /** x0, y0, x1, y1 of all vertices; null for an empty mesh. */
    val footprint: FloatArray?,
    /** Bounds (x0, y0, z0, x1, y1, z1) of the parts (type 0, 100+) and prime towers (99) per selection id. */
    val copies: Map<Int, FloatArray>,
    /** Something in it is drawn by the translucent pass (MESH_FS uPass 1): modifiers, blockers and enforcers, prime towers. */
    val translucent: Boolean,
    /** The filaments of its parts (type 100+), a bit each as the shader counts them (the last one also for those beyond it). */
    val filaments: Int = 0,
    /** Every selection id in it, also those of modifiers and holes only (the Build workspace gives each volume its own). */
    val ids: Set<Int> = copies.keys,
) {
    companion object {
        /** The filaments a paint mesh colours (types 10+), as [filaments]. A triangle has one type: its first corner is read. */
        fun paintedFilaments(paint: FloatData): Int {
            var bits = 0
            for (at in 7 until paint.data.limit() step 24) {
                val t = Math.round(paint.data.get(at))
                if (t in 10 until 98) bits = bits or bit(t - 10)
            }
            return bits
        }

        private fun bit(filament: Int) = 1 shl minOf(filament, Shaders.MAX_FILAMENTS - 1)

        /** Vertices per copy out of the mapped file. */
        private const val BATCH = 4096

        fun of(mesh: FloatData): MeshFacts {
            val src = mesh.data.duplicate()
            src.position(0)
            val foot = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
            val copies = HashMap<Int, FloatArray>()
            val ids = HashSet<Int>()
            val v = FloatArray(BATCH * 8)
            // Neighbouring vertices nearly always share id and type: only a change is looked up.
            var id = Float.NaN
            var type = Float.NaN
            var box: FloatArray? = null
            var translucent = false
            var filaments = 0
            var left = mesh.count
            while (left > 0) {
                val n = minOf(left, BATCH)
                src.get(v, 0, n * 8)
                for (o in 0 until n * 8 step 8) {
                    val x = v[o]; val y = v[o + 1]; val z = v[o + 2]
                    if (x < foot[0]) foot[0] = x
                    if (y < foot[1]) foot[1] = y
                    if (x > foot[2]) foot[2] = x
                    if (y > foot[3]) foot[3] = y
                    if (v[o + 6] != id || v[o + 7] != type) {
                        id = v[o + 6]; type = v[o + 7]
                        ids += Math.round(id)
                        val t = Math.round(type)
                        if (t in 1..4 || t == 98 || t == 99) translucent = true
                        if (t >= 100) filaments = filaments or bit(t - 100)
                        box = if (t != 0 && t != 99 && t < 100) null else copies.getOrPut(Math.round(id)) {
                            floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
                        }
                    }
                    val b = box ?: continue
                    if (x < b[0]) b[0] = x
                    if (y < b[1]) b[1] = y
                    if (z < b[2]) b[2] = z
                    if (x > b[3]) b[3] = x
                    if (y > b[4]) b[4] = y
                    if (z > b[5]) b[5] = z
                }
                left -= n
            }
            return MeshFacts(foot.takeIf { mesh.count > 0 }, copies, translucent, filaments, ids)
        }
    }
}
