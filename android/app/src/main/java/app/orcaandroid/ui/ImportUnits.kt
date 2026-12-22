package app.orcaandroid.ui

import app.orcaandroid.core.Vec3

/** Scale the imported objects at [objects] (indices into the sizes given to [unitFix]) by [factor] to get millimetres. */
data class UnitFix(val factor: Float, val objects: List<Int>)

/**
 * A model saved in metres or inches arrives tiny. The desktop's rule (Model::looks_like_saved_in_meters, then
 * looks_like_imperial_units, libslic3r/Model.cpp:1105-1170): any object under 0.008 mm3 means metres, else any under
 * 8 mm3 means inches, and only the objects under that threshold are scaled. The scene carries no mesh volume, so the
 * volume of each object's bounding box ([sizes], mm) stands in for it. That is never smaller than the mesh's volume:
 * nothing is offered that the desktop would leave alone, though a thin or hollow model it would catch can be missed.
 * Objects with no extent along an axis are ignored (the desktop removes zero-volume objects first).
 */
fun unitFix(sizes: List<Vec3>): UnitFix? {
    val volumes = sizes.map { if (it.x > 0f && it.y > 0f && it.z > 0f) it.x.toDouble() * it.y * it.z else null }
    fun under(limit: Double) = volumes.indices.filter { i -> volumes[i]?.let { it < limit } == true }
    val metres = under(0.008)
    if (metres.isNotEmpty()) return UnitFix(1000f, metres)
    val inches = under(8.0)
    return if (inches.isEmpty()) null else UnitFix(25.4f, inches)
}
