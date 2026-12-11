package app.orcaandroid.ai

import kotlin.math.cos
import kotlin.math.sin

/**
 * The pointer coordinates of a synthetic two-finger gesture (debug builds only; no Android types, so a JVM test covers
 * it). [GestureTool] turns each [Frame] into a MotionEvent. Pointer ids are 0 and 1; both fingers share the frame list.
 */
object GesturePlan {
    enum class Phase { DOWN, POINTER_DOWN, MOVE, POINTER_UP, UP }

    class Pt(val id: Int, val x: Float, val y: Float) {
        override fun toString() = "#$id(${"%.1f".format(x)},${"%.1f".format(y)})"
    }

    /** One MotionEvent: [pts] are the pointers in the event (index order), [index] the one that goes down or up. */
    class Frame(val phase: Phase, val index: Int, val timeMs: Long, val pts: List<Pt>)

    /** Delay between the first finger landing and the second (and between the last move and the lifts). */
    const val LAND_MS = 16L

    /**
     * [kind]: `pinch` (the span goes [fromSpan] to [toSpan] about ([cx], [cy])), `pan2` (the fingers keep [fromSpan] apart and
     * the centre moves by [dx], [dy]) or `twist` (they keep [fromSpan] apart and turn [degrees] about the centre, positive =
     * clockwise on screen). [angle] is the direction from finger 0 to the centre at the start: 0 = finger 0 left of the centre.
     */
    fun plan(kind: String, cx: Float, cy: Float, fromSpan: Float, toSpan: Float, dx: Float, dy: Float, degrees: Float,
             angle: Float, steps: Int, durationMs: Long): List<Frame> {
        require(kind == "pinch" || kind == "pan2" || kind == "twist") { "kind must be pinch, pan2 or twist" }
        require(steps >= 1) { "steps must be at least 1" }
        require(fromSpan > 0f && toSpan > 0f) { "spans must be positive" }
        require(durationMs >= 0) { "duration_ms must not be negative" }
        fun at(f: Float): List<Pt> {
            val span = if (kind == "pinch") fromSpan + (toSpan - fromSpan) * f else fromSpan
            val rad = Math.toRadians((angle + if (kind == "twist") degrees * f else 0f).toDouble())
            val x = if (kind == "pan2") cx + dx * f else cx
            val y = if (kind == "pan2") cy + dy * f else cy
            val ox = (span / 2f * cos(rad)).toFloat()
            val oy = (span / 2f * sin(rad)).toFloat()
            // Finger 0 is on the angle 180 degrees from finger 1, so angle 0 puts finger 0 left of the centre.
            return listOf(Pt(0, x - ox, y - oy), Pt(1, x + ox, y + oy))
        }
        val frames = ArrayList<Frame>()
        frames += Frame(Phase.DOWN, 0, 0, at(0f).take(1))
        frames += Frame(Phase.POINTER_DOWN, 1, LAND_MS, at(0f))
        for (i in 1..steps) frames += Frame(Phase.MOVE, 0, LAND_MS + durationMs * i / steps, at(i.toFloat() / steps))
        val end = LAND_MS + durationMs + LAND_MS
        frames += Frame(Phase.POINTER_UP, 1, end, at(1f))
        frames += Frame(Phase.UP, 0, end + LAND_MS, at(1f).take(1))
        return frames
    }
}
