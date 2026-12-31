package app.orcaandroid.ui

import app.orcaandroid.core.PresetType
import kotlin.math.sqrt

/**
 * The flushing volumes set by hand or by an opened project, and the project's purge mode. They are kept with the process edits but belong to the project, as the
 * desktop's project options do (src-orca src/libslic3r/PresetBundle.cpp:330): another process keeps them, and no preset stores them.
 */
internal const val FLUSH_MATRIX = "flush_volumes_matrix"
internal val FLUSH_KEYS = setOf(FLUSH_MATRIX, "flush_multiplier", "flush_multiplier_fast", "prime_volume_mode")

/** The state without the edits of the process preset. */
internal fun DeviceState.withoutPrintEdits(): DeviceState {
    val flush = overrides[PresetType.PRINT].orEmpty().filterKeys { it in FLUSH_KEYS }
    return copy(overrides = if (flush.isEmpty()) overrides - PresetType.PRINT else overrides + (PresetType.PRINT to flush))
}

internal fun flushValues(text: String): List<Float> = text.split(',').mapNotNull { it.trim().toFloatOrNull() }

/** How many filaments [volumes] are for: one block of them, or one per nozzle of [heads]; 0 if neither. */
internal fun flushFilaments(volumes: List<Float>, heads: Int): Int {
    fun side(size: Int) = sqrt(size.toDouble()).toInt().takeIf { it * it == size }
    return side(volumes.size) ?: (if (heads > 0 && volumes.size % heads == 0) side(volumes.size / heads) else null) ?: 0
}

/**
 * [volumes], made for the slots [was], for the slots [now]: a change between two slots that are still the same filament keeps its
 * volume, the others get the one calculated from the colours ([auto], one block). The desktop does the same when a filament or a colour
 * is changed (src/slic3r/GUI/Plater.cpp:7372) and when a slot is added or removed (:6193, PrintConfig.cpp:12758).
 */
internal fun flushFollow(volumes: List<Float>, was: List<String>, now: List<String>, auto: List<Float>): List<Float> {
    val m = was.size
    val n = now.size
    if (m == 0 || auto.size != n * n || volumes.isEmpty() || volumes.size % (m * m) != 0) return auto
    // With slots removed, the ones after them moved down.
    val gone = (m - n).coerceAtLeast(0)
    val from = if (gone == 0) 0 else (0 until n).firstOrNull { now[it] != was[it] } ?: n
    val old = List(n) { i -> (if (i < from) i else i + gone).takeIf { it < m && was[it] == now[i] } }
    return volumes.chunked(m * m).flatMap { block ->
        List(n * n) { c ->
            val a = old[c / n]
            val b = old[c % n]
            if (a != null && b != null) block[a * m + b] else auto[c]
        }
    }
}
