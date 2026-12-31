package app.orcaandroid.ui

import app.orcaandroid.core.Vec3
import app.orcaandroid.render.HoleFinder
import app.orcaandroid.ui.prepare.guideNeedsTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guided first part's steps (docs/design/GUIDED-FIRST-PART.md section 4): inputs in, step out. */
class GuideTest {
    /** The bracket on the plate, nothing selected, the room setting on, the hole measured at 3.0. */
    private fun inputs(
        sample: Int? = 0, selected: Boolean = false, focusRoomOn: Boolean = true, inRoom: Boolean = false,
        roomTool: RoomTool? = null, meshKind: String? = null, pickedWall: Float? = null, pickedFlat: Boolean = false,
        hole: Float? = 3.0f, autoSlice: Boolean = true, slicing: Boolean = false, sliceFailed: Boolean = false, result: Boolean = false,
        toolsShown: Boolean = true,
    ) = GuideInputs(sample, selected, focusRoomOn, toolsShown, inRoom, roomTool, meshKind, pickedWall, pickedFlat, hole, autoSlice, slicing, sliceFailed, result)

    private fun inRoom(pickedWall: Float? = null, pickedFlat: Boolean = false, hole: Float? = 3.0f, tool: RoomTool? = RoomTool.PUSH_PULL, kind: String? = "face") =
        inputs(selected = true, inRoom = true, roomTool = tool, meshKind = kind, pickedWall = pickedWall, pickedFlat = pickedFlat, hole = hole)

    @Test fun sampleGoneBeatsEverything() {
        assertEquals(GuideStep.GONE, guideStep(inputs(sample = null)))
        assertEquals(GuideStep.GONE, guideStep(inputs(sample = null, hole = 3.4f, result = true, inRoom = true)))
        assertEquals(GuideStep.GONE, guideStep(inputs(sample = null, focusRoomOn = false)))
    }

    @Test fun outsideTheRoomItWalksSelectThenOpen() {
        assertEquals(GuideStep.SELECT, guideStep(inputs()))
        assertEquals(GuideStep.OPEN, guideStep(inputs(selected = true)))
        // Leaving the room before the fix lands on OPEN: Done keeps the object selected.
        assertEquals(GuideStep.OPEN, guideStep(inputs(selected = true, hole = 3.0f)))
    }

    @Test fun roomSettingOffAsksToTurnItOn() {
        assertEquals(GuideStep.ROOM_OFF, guideStep(inputs(focusRoomOn = false)))
        assertEquals(GuideStep.ROOM_OFF, guideStep(inputs(focusRoomOn = false, selected = true)))
    }

    @Test fun aLevelWithoutPushPullAsksForEverything() {
        // Standard, the level of a new install: Edit shape opens, but the room has no Push / pull to tap.
        assertEquals(GuideStep.LEVEL, guideStep(inputs(toolsShown = false)))
        assertEquals(GuideStep.LEVEL, guideStep(inputs(toolsShown = false, selected = true, focusRoomOn = false)))
        assertEquals(GuideStep.LEVEL, guideStep(inputs(toolsShown = false, selected = true, inRoom = true, roomTool = RoomTool.SHAPES)))
        // Once the hole is right, the rest needs no hidden tool.
        assertEquals(GuideStep.SLICE, guideStep(inputs(toolsShown = false, hole = 3.4f, autoSlice = false)))
        assertEquals(GuideStep.GONE, guideStep(inputs(toolsShown = false, sample = null)))
    }

    @Test fun inTheRoomItWalksToolThenFaceThenPick() {
        assertEquals(GuideStep.TOOL, guideStep(inRoom(tool = RoomTool.SHAPES, kind = null)))
        assertEquals(GuideStep.TOOL, guideStep(inRoom(tool = RoomTool.RESHAPE)))
        assertEquals(GuideStep.TOOL, guideStep(inRoom(tool = RoomTool.MESH_EDIT)))
        assertEquals(GuideStep.FACE, guideStep(inRoom(kind = "vertex")))
        assertEquals(GuideStep.FACE, guideStep(inRoom(kind = null)))
        assertEquals(GuideStep.PICK, guideStep(inRoom()))
    }

    /** Push / pull is an Everything tool: at Simple and Standard step 2 named a button that is not in the bar. */
    @Test fun belowEverythingTheGuideAsksForTheTools() {
        for (level in listOf(FeatureLevel.SIMPLE, FeatureLevel.STANDARD)) {
            assertFalse(RoomTool.PUSH_PULL in roomTools(level))
            for (step in listOf(GuideStep.SELECT, GuideStep.OPEN, GuideStep.TOOL)) assertTrue("$level $step", guideNeedsTools(step, level))
        }
        assertTrue(GuideStep.entries.none { guideNeedsTools(it, FeatureLevel.EVERYTHING) })
        // The room setting, a lost bracket and a hole that is already fixed need no other tools.
        for (step in listOf(GuideStep.ROOM_OFF, GuideStep.GONE, GuideStep.SLICE, GuideStep.FINISHED)) assertFalse(guideNeedsTools(step, FeatureLevel.SIMPLE))
    }

    @Test fun aPickedRoundWallAsksForTheNumber() {
        assertEquals(GuideStep.TYPE, guideStep(inRoom(pickedWall = 3.0f)))
    }

    @Test fun aFlatPickIsWrongUntilTheWallIsPicked() {
        assertEquals(GuideStep.WRONG_PICK, guideStep(inRoom(pickedFlat = true)))
        assertEquals(GuideStep.TYPE, guideStep(inRoom(pickedFlat = false, pickedWall = 3.0f)))
    }

    @Test fun aWrongNumberIsOffSize() {
        assertEquals(GuideStep.OFF_SIZE, guideStep(inRoom(pickedWall = 3.9f, hole = 3.9f)))
        assertEquals(GuideStep.OFF_SIZE, guideStep(inRoom(hole = 34f)))
        // Still off size with nothing selected.
        assertEquals(GuideStep.OFF_SIZE, guideStep(inRoom(hole = 3.9f)))
    }

    @Test fun anUnmeasuredHoleFallsBackToTheSelection() {
        assertEquals(GuideStep.TYPE, guideStep(inRoom(pickedWall = 3.0f, hole = null)))
        assertEquals(GuideStep.PICK, guideStep(inRoom(hole = null)))
    }

    @Test fun toleranceIsFiveHundredthsOfAMillimetre() {
        assertEquals(GuideStep.TYPE, guideStep(inRoom(pickedWall = 3.0f, hole = 3.04f)))
        assertEquals(GuideStep.OFF_SIZE, guideStep(inRoom(pickedWall = 3.0f, hole = 3.2f)))
        assertEquals(GuideStep.LEAVE_ROOM, guideStep(inRoom(hole = 3.44f)))
        assertEquals(GuideStep.OFF_SIZE, guideStep(inRoom(hole = 3.46f)))
    }

    @Test fun fixedInTheRoomAsksToLeave() {
        assertEquals(GuideStep.LEAVE_ROOM, guideStep(inRoom(pickedWall = 3.4f, hole = 3.4f)))
        assertEquals(GuideStep.LEAVE_ROOM, guideStep(inRoom(hole = 3.4f, tool = RoomTool.SHAPES)))
    }

    @Test fun fixedOutsideTheRoomSlices() {
        assertEquals(GuideStep.SLICE, guideStep(inputs(hole = 3.4f, autoSlice = false)))
        assertEquals(GuideStep.SLICING, guideStep(inputs(hole = 3.4f, autoSlice = true)))
        assertEquals(GuideStep.SLICING, guideStep(inputs(hole = 3.4f, autoSlice = false, slicing = true)))
        assertEquals(GuideStep.SLICE_FAILED, guideStep(inputs(hole = 3.4f, sliceFailed = true)))
        assertEquals(GuideStep.SLICE_FAILED, guideStep(inputs(hole = 3.4f, autoSlice = false, sliceFailed = true)))
    }

    @Test fun fixedWithAResultIsFinishedEvenWithAutoSlice() {
        assertEquals(GuideStep.FINISHED, guideStep(inputs(hole = 3.4f, result = true, autoSlice = true)))
        assertEquals(GuideStep.FINISHED, guideStep(inputs(hole = 3.4f, result = true, autoSlice = false)))
        // A slice still running (a new one over an old result) is not finished.
        assertEquals(GuideStep.SLICING, guideStep(inputs(hole = 3.4f, result = true, slicing = true)))
        // A result for an unfixed hole is not the finish.
        assertEquals(GuideStep.SELECT, guideStep(inputs(hole = 3.0f, result = true)))
    }

    @Test fun aResultInTheRoomAlreadyFinishes() {
        assertEquals(GuideStep.FINISHED, guideStep(inRoom(hole = 3.4f).copy(result = true)))
    }

    @Test fun undoAfterTheFixFallsBack() {
        // Fixed and sliced, then one Undo: the hole is 3.0 again.
        assertEquals(GuideStep.SELECT, guideStep(inputs(hole = 3.0f, result = false)))
        assertEquals(GuideStep.OPEN, guideStep(inputs(hole = 3.0f, selected = true)))
        // Undo inside the room: the selection went with the mesh change.
        assertEquals(GuideStep.PICK, guideStep(inRoom(hole = 3.0f)))
        // Redo: forward again.
        assertEquals(GuideStep.LEAVE_ROOM, guideStep(inRoom(hole = 3.4f)))
    }

    @Test fun holeNineMillimetresIsOffSize() {
        assertEquals(GuideStep.OFF_SIZE, guideStep(inRoom(hole = 3.9f)))
    }

    @Test fun aSliceRunningForAnotherPlateDoesNotCount() {
        assertTrue(guideSlicing(SliceStatus.Running(plate = 1, percent = 10, text = ""), 1))
        assertFalse(guideSlicing(SliceStatus.Running(plate = 0, percent = 10, text = ""), 1))
        assertFalse(guideSlicing(SliceStatus.Idle, 0))
        assertFalse(guideSlicing(SliceStatus.Running(plate = 0, percent = 10, text = ""), null))
    }

    private fun hole(dir: Vec3, diameter: Float = 3f, length: Float = diameter) =
        HoleFinder.Hole(2, Vec3(0f, 0f, 0f), Vec3(0f, 0f, 4f), diameter, dir, length, Vec3(1f, 0f, 0f))

    @Test fun theBracketsHoleIsTheRoundOneAlongZ() {
        assertEquals(3f, guideHole(listOf(hole(Vec3(0f, 0f, 1f))))!!.diameter, 0f)
        assertEquals(3f, guideHole(listOf(hole(Vec3(0f, 0f, -1f))))!!.diameter, 0f)
        // 2 degrees off Z still counts, 5 degrees does not.
        val two = Math.toRadians(2.0); val five = Math.toRadians(5.0)
        assertTrue(guideHole(listOf(hole(Vec3(Math.sin(two).toFloat(), 0f, Math.cos(two).toFloat())))) != null)
        assertNull(guideHole(listOf(hole(Vec3(Math.sin(five).toFloat(), 0f, Math.cos(five).toFloat())))))
        // A hole along X, a slot along Z, and nothing at all.
        assertNull(guideHole(listOf(hole(Vec3(1f, 0f, 0f)))))
        assertNull(guideHole(listOf(hole(Vec3(0f, 0f, 1f), diameter = 3f, length = 8f))))
        assertNull(guideHole(emptyList()))
    }
}
