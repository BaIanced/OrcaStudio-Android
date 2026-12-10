package app.orcaandroid.ui

import app.orcaandroid.core.Scene

/** Above this many triangles on the plate the background slice does not start by itself (an 830k STL keeps the engine busy for minutes). */
const val AUTO_SLICE_MAX_TRIANGLES = 300_000L

/** Total triangles on [plate]: each object's triangles times its instances there. */
fun plateTriangles(scene: Scene, plate: Int): Long =
    scene.objectsOn(plate).sumOf { o -> o.triangles.toLong() * o.instances.count { it.plate == plate } }

/** Whether a slice may start: the manual Slice button always, an automatic one only up to [AUTO_SLICE_MAX_TRIANGLES] (inclusive). */
fun mayStartSlice(triangles: Long, manual: Boolean): Boolean = manual || triangles <= AUTO_SLICE_MAX_TRIANGLES
