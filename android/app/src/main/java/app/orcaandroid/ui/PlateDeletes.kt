package app.orcaandroid.ui

/**
 * The plate deletes since the app started, newest last: plates have no name of their own, so an undo or a redo of a delete could not
 * tell which one was active. Told apart by the number of plates before and after a step. Also finds a plate again for an edit that
 * waited behind a delete ([now]).
 */
internal class PlateDeletes {
    /** [plates] of [count] were deleted while [active] was the active one. */
    private class Step(val plates: List<Int>, val count: Int, val active: Int) {
        val left get() = count - plates.size

        /** The place of plate [plate] once the others are gone; of a deleted one the place it had, or the last. */
        fun after(plate: Int) = (plate - plates.count { it < plate }).coerceIn(0, left - 1)

        /** The same with null for a deleted plate, and the way back. */
        fun forth(plate: Int) = if (plate in plates) null else plate - plates.count { it < plate }
        fun back(plate: Int) = (0 until count).filter { it !in plates }.getOrElse(plate) { plate + plates.size }
    }

    /** What each delete, undone delete and redone delete did to the plate numbers. A new plate comes last and moves none. */
    private val moves = ArrayList<(Int) -> Int?>()

    /** The moment a plate is picked on the screen, for [now]. */
    val moment: Int get() = moves.size

    /** The number now of the plate that was [plate] at [moment]; null when it was deleted. */
    fun now(plate: Int, moment: Int): Int? = moves.drop(moment).fold(plate as Int?) { p, move -> p?.let(move) }

    private val done = ArrayList<Step>()
    private val undone = ArrayList<Step>()

    /** The active plate after [plates] of [count] went. */
    fun deleted(plates: Collection<Int>, count: Int, active: Int): Int {
        undone.clear()
        return Step(plates.distinct(), count, active).also(done::add).also { moves += it::forth }.after(active)
    }

    /** The active plate after an undo from [from] to [to] plates; null when it took back no plate delete. */
    fun undone(from: Int, to: Int): Int? {
        val step = done.lastOrNull()?.takeIf { it.left == from && it.count == to } ?: return null
        undone += done.removeAt(done.lastIndex)
        moves += step::back
        return step.active
    }

    /** The active plate after a redo from [from] to [to] plates with [active] before it; null when it deleted no plates. */
    fun redone(from: Int, to: Int, active: Int): Int? {
        val step = undone.lastOrNull()?.takeIf { it.count == from && it.left == to } ?: return null
        undone.removeAt(undone.lastIndex)
        done += Step(step.plates, step.count, active)
        moves += step::forth
        return step.after(active)
    }
}
