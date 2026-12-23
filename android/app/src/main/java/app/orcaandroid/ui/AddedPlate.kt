package app.orcaandroid.ui

import app.orcaandroid.core.Scene

/** Whether no copy of any object stands on [plate]. */
internal fun Scene.plateEmpty(plate: Int) = objects.none { o -> o.instances.any { it.plate == plate } }

/**
 * The plate the shape builder added for a new design. Adding it is an undo step of its own that the user never asked
 * for, so undo takes it back together with the placement and redo brings both back. [index]: its place (the last one
 * when it was added); [activeBefore]: the plate that was active then; [added]: the project right after it was added.
 */
internal class AddedPlate(val index: Int, val activeBefore: Int, added: Scene) {
    private val objects = shape(added)

    /** The add was undone and waits among the redo steps. */
    var undone = false

    private fun shape(scene: Scene) = scene.objects.map { it.name to it.instances.size }

    private fun isAdded(scene: Scene) = scene.plates.size == index + 1 && scene.plateEmpty(index) && shape(scene) == objects

    /**
     * Whether the plate can still be the added one in [scene], the project's newest state. Once it was missing for
     * another reason than undo, or a new step dropped the redo steps, a plate in its place is the user's own.
     */
    fun lives(scene: Scene) = if (undone) scene.canRedo && scene.plates.size <= index else scene.plates.size > index

    /** Whether the undo from [old] to [new] took back the placement, so the next undo step should be the added plate. */
    fun placementUndone(old: Scene, new: Scene) = !undone && new.canUndo && !old.plateEmpty(index) && isAdded(new)

    /** Whether [scene], one undo step before the added plate's state, is the project without that plate. */
    fun isGone(scene: Scene) = scene.plates.size == index && shape(scene) == objects

    /** Whether a redo to [new] brought back only the plate, with the placement still to come. */
    fun plateRedone(new: Scene) = undone && new.canRedo && isAdded(new)
}
