package app.orcaandroid.core

import kotlin.math.hypot
import kotlin.math.max

/** What a tap of the brim ears tool does. */
sealed interface BrimEarTap {
    data class Add(val x: Float, val y: Float) : BrimEarTap
    /** [index]: the ear's place in [BrimEars.ears]. */
    data class Remove(val index: Int) : BrimEarTap
    data object Nothing : BrimEarTap
}

object BrimEarMath {
    /** The ear with the nearest middle whose circle, or at least [touch] mm round its middle, holds the spot; null = none. */
    fun earAt(ears: List<BrimEar>, x: Float, y: Float, touch: Float = 0f): Int? = ears.indices
        .filter { hypot(ears[it].x - x, ears[it].y - y) <= max(ears[it].radius, touch) }
        .minByOrNull { hypot(ears[it].x - x, ears[it].y - y) }

    /**
     * A tap that hit the object at [onObject] or else the bed at [onBed] (world mm): an ear there goes, otherwise a spot on the
     * object gets one, straight below it. The bare bed never gets an ear: it would hold nothing.
     */
    fun tap(ears: List<BrimEar>, onObject: Vec3?, onBed: Vec3?, touch: Float = 0f): BrimEarTap {
        val at = onObject ?: onBed ?: return BrimEarTap.Nothing
        earAt(ears, at.x, at.y, touch)?.let { return BrimEarTap.Remove(it) }
        return if (onObject != null) BrimEarTap.Add(at.x, at.y) else BrimEarTap.Nothing
    }
}
