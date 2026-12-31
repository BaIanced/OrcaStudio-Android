package app.orcaandroid.render

/**
 * The selection for the mesh shader, which has room for [Shaders.MAX_SELECTED] ranges of selection ids: [ids] as (first, last)
 * pairs. Copies follow one another in one range as long as no copy of the scene ([present]) between them is unselected, so a whole
 * plate is a single range.
 */
internal fun selectedRanges(ids: FloatArray, present: Collection<Int>): FloatArray {
    val selected = HashSet<Int>(ids.size * 2)
    ids.forEach { selected += Math.round(it) }
    val out = ArrayList<Float>()
    var open = false
    for (id in (selected + present).sorted()) {
        if (id !in selected) { open = false; continue }
        if (open) out[out.lastIndex] = id.toFloat() else { out += id.toFloat(); out += id.toFloat(); open = true }
    }
    return out.toFloatArray()
}
