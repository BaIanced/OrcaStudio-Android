package app.orcaandroid.ui

import androidx.annotation.StringRes
import app.orcaandroid.R
import app.orcaandroid.core.GuideSample
import app.orcaandroid.render.HoleFinder
import app.orcaandroid.render.INSTANCE_ID_STRIDE
import kotlin.math.abs
import kotlin.math.cos

/**
 * What the guided first part (docs/design/GUIDED-FIRST-PART.md) can read off the app, one value per question. Built by
 * [GuideController.inputs] on every state change; the step is derived from it, never stored.
 */
data class GuideInputs(
    /** Index of the last object named [GuideSample.NAME], or null when the bracket is not on the plate. */
    val sample: Int?,
    /** The bracket is the selected object. */
    val selected: Boolean,
    /** "One place to edit shapes" is on. */
    val focusRoomOn: Boolean,
    /** The feature level shows "Edit shape" and Push / pull, the two tools the guide walks through. */
    val toolsShown: Boolean,
    /** The room is open on the bracket. */
    val inRoom: Boolean,
    val roomTool: RoomTool?,
    /** The Edit mesh pick kind ("face", "vertex", ...) while that tool is on. */
    val meshKind: String?,
    /** Diameter of the selected round wall of the bracket, or null. */
    val pickedWall: Float?,
    /** A live selection on the bracket that is not a round wall. */
    val pickedFlat: Boolean,
    /** Diameter of the bracket's vertical round hole as measured on the scene mesh, or null. */
    val hole: Float?,
    val autoSlice: Boolean,
    /** The bracket's plate is being sliced. */
    val slicing: Boolean,
    val sliceFailed: Boolean,
    /** The bracket's plate has a slice result. */
    val result: Boolean,
)

enum class GuideStep { GONE, LEVEL, SELECT, OPEN, ROOM_OFF, TOOL, FACE, PICK, WRONG_PICK, TYPE, OFF_SIZE, LEAVE_ROOM, SLICE, SLICING, SLICE_FAILED, FINISHED }

/** The hole counts as a diameter this close (mm) to [GuideSample.HOLE] / [GuideSample.TARGET]. */
const val GUIDE_TOLERANCE = 0.05f

private fun near(hole: Float?, value: Float) = hole != null && abs(hole - value) <= GUIDE_TOLERANCE

/** The step the guide is on, first match wins (section 4 of the design). */
fun guideStep(i: GuideInputs): GuideStep {
    if (i.sample == null) return GuideStep.GONE
    val fixed = near(i.hole, GuideSample.TARGET)
    val original = near(i.hole, GuideSample.HOLE)
    if (fixed && i.result && !i.slicing) return GuideStep.FINISHED
    if (fixed && i.inRoom) return GuideStep.LEAVE_ROOM
    if (fixed) return when {
        i.sliceFailed -> GuideStep.SLICE_FAILED
        i.slicing || i.autoSlice -> GuideStep.SLICING
        else -> GuideStep.SLICE
    }
    // Below Everything there is no Push / pull to tap (new installs start on Standard).
    if (!i.toolsShown) return GuideStep.LEVEL
    if (!i.inRoom) return when {
        !i.focusRoomOn -> GuideStep.ROOM_OFF
        i.selected -> GuideStep.OPEN
        else -> GuideStep.SELECT
    }
    if (i.roomTool != RoomTool.PUSH_PULL) return GuideStep.TOOL
    if (i.meshKind != "face") return GuideStep.FACE
    if (i.hole != null && !original) return GuideStep.OFF_SIZE
    if (i.pickedWall != null) return GuideStep.TYPE
    return if (i.pickedFlat) GuideStep.WRONG_PICK else GuideStep.PICK
}

/**
 * The bracket's hole among [holes]: round, and along Z within 3 degrees. Its diameter, or null when there is none.
 * A slot is not the hole; the first match wins (the bracket has one).
 */
fun guideHole(holes: List<HoleFinder.Hole>): HoleFinder.Hole? {
    val minZ = cos(Math.toRadians(3.0)).toFloat()
    return holes.firstOrNull { !it.isSlot && abs(it.dir.z) >= minZ }
}

/**
 * The scene mesh's selection ids of object [obj] (copy 0) for [HoleFinder.find]. Normally `obj * INSTANCE_ID_STRIDE`; while the
 * object is the engine's build object ([isolated]: the focus room, or the Build workspace) each of its [volumes] has its own id,
 * -1000 - volume index (OrcaScene.cpp:594), and the plain id matches nothing.
 */
fun guideSelectionIds(obj: Int, volumes: Int, isolated: Boolean): Set<Int> =
    if (isolated) (0 until maxOf(volumes, 1)).mapTo(HashSet()) { -1000 - it } else setOf(obj * INSTANCE_ID_STRIDE)

/** A slice of the plate [plate] is running (a Running status for another plate does not count). */
fun guideSlicing(status: SliceStatus, plate: Int?) = plate != null && status is SliceStatus.Running && status.plate == plate

/** The line shown for [step]; [GuideStep.OFF_SIZE] takes the measured diameter ([guideDiameterText]), [GuideStep.ROOM_OFF] the room setting's title. */
@StringRes
fun guideStepText(step: GuideStep): Int = when (step) {
    GuideStep.GONE -> R.string.guide_gone
    GuideStep.LEVEL -> R.string.guide_level
    GuideStep.SELECT -> R.string.guide_select
    GuideStep.OPEN -> R.string.guide_open
    GuideStep.ROOM_OFF -> R.string.guide_room_off
    GuideStep.TOOL -> R.string.guide_tool
    GuideStep.FACE -> R.string.guide_face
    GuideStep.PICK -> R.string.guide_pick
    GuideStep.WRONG_PICK -> R.string.guide_wrong_pick
    GuideStep.TYPE -> R.string.guide_type
    GuideStep.OFF_SIZE -> R.string.guide_off_size
    GuideStep.LEAVE_ROOM -> R.string.guide_leave_room
    GuideStep.SLICE -> R.string.guide_slice
    GuideStep.SLICING -> R.string.guide_slicing_auto
    GuideStep.SLICE_FAILED -> R.string.guide_slice_failed
    GuideStep.FINISHED -> R.string.guide_finish
}

/** The measured diameter for the text: 2 decimals, trailing zeros cut (as the dimension overlay shows it). */
fun guideDiameterText(d: Float): String = String.format(java.util.Locale.ROOT, "%.2f", d).trimEnd('0').trimEnd('.')
