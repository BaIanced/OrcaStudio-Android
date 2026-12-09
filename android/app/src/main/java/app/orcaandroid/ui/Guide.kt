package app.orcaandroid.ui

import app.orcaandroid.core.GuideSample
import app.orcaandroid.render.HoleFinder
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

enum class GuideStep { GONE, SELECT, OPEN, ROOM_OFF, TOOL, FACE, PICK, WRONG_PICK, TYPE, OFF_SIZE, LEAVE_ROOM, SLICE, SLICING, SLICE_FAILED, FINISHED }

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

/** A slice of the plate [plate] is running (a Running status for another plate does not count). */
fun guideSlicing(status: SliceStatus, plate: Int?) = plate != null && status is SliceStatus.Running && status.plate == plate
