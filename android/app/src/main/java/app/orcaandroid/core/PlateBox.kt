package app.orcaandroid.core

/**
 * The corners of [plate]'s bed rectangle in the scene. The plate's origin is where the printer's 0,0 lies: the front-left
 * corner on most beds, but the middle on a delta or another bed with a centred origin, so the rectangle comes from the
 * printer's [bed] outline (PrinterSetup.bed). Without an outline the origin counts as the corner.
 */
fun Scene.plateBox(plate: Plate, bed: FloatArray?): Pair<Vec3, Vec3> {
    if (bed == null || bed.size < 6)
        return Vec3(plate.originX, plate.originY, 0f) to Vec3(plate.originX + plateWidth, plate.originY + plateDepth, 0f)
    var x0 = bed[0]; var x1 = x0; var y0 = bed[1]; var y1 = y0
    for (i in 1 until bed.size / 2) {
        x0 = minOf(x0, bed[2 * i]); x1 = maxOf(x1, bed[2 * i])
        y0 = minOf(y0, bed[2 * i + 1]); y1 = maxOf(y1, bed[2 * i + 1])
    }
    return Vec3(plate.originX + x0, plate.originY + y0, 0f) to Vec3(plate.originX + x1, plate.originY + y1, 0f)
}

/** Where the front-left corner of [plate]'s bed rectangle lies in the scene (see [plateBox]; without a plate: the origin). */
fun Scene.plateCorner(plate: Plate?, bed: FloatArray?): Vec3 = plate?.let { plateBox(it, bed).first } ?: Vec3(0f, 0f, 0f)

/** Centre of [i]'s footprint in mm from [plate]'s front-left corner (see [plateCorner]). */
fun Scene.footprintCentre(i: Instance, plate: Plate?, bed: FloatArray?): Pair<Double, Double> {
    val corner = plateCorner(plate, bed)
    return (i.min.x + i.size.x / 2 - corner.x).toDouble() to (i.min.y + i.size.y / 2 - corner.y).toDouble()
}
