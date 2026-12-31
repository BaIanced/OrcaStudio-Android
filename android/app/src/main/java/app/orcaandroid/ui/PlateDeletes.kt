package app.orcaandroid.ui

/**
 * The plate deletes since the app started, newest last: plates have no name of their own, so an undo or a redo of a delete could not
 * tell which one was active. Told apart by the number of plates before and after a step.
 */
internal class PlateDeletes {
    /** [plates] of [count] were deleted while [active] was the active one. */
    private class Step(val plates: List<Int>, val count: Int, val active: Int) {
        val left get() = count - plates.size

        /** The place of plate [plate] once the others are gone; of a deleted one the place it had, or the last. */
        fun after(plate: Int) = (plate - plates.count { it < plate }).coerceIn(0, left - 1)
    }

    private val done = ArrayList<Step>()
    private val undone = ArrayList<Step>()

    /** The active plate after [plates] of [count] went. */
    fun deleted(plates: Collection<Int>, count: Int, active: Int): Int {
        undone.clear()
        return Step(plates.distinct(), count, active).also(done::add).after(active)
    }

    /** The active plate after an undo from [from] to [to] plates; null when it took back no plate delete. */
    fun undone(from: Int, to: Int): Int? {
        val step = done.lastOrNull()?.takeIf { it.left == from && it.count == to } ?: return null
        undone += done.removeAt(done.lastIndex)
        return step.active
    }

    /** The active plate after a redo from [from] to [to] plates with [active] before it; null when it deleted no plates. */
    fun redone(from: Int, to: Int, active: Int): Int? {
        val step = undone.lastOrNull()?.takeIf { it.count == from && it.left == to } ?: return null
        undone.removeAt(undone.lastIndex)
        done += Step(step.plates, step.count, active)
        return step.after(active)
    }
}
