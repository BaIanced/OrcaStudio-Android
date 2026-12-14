package app.orcaandroid.ui

import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import app.orcaandroid.ui.scad.scadTabs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The focus room's pure parts (docs/design/FOCUS-ROOM.md sections 3, 4 and 6). */
class FocusRoomTest {
    private fun obj(index: Int = 0, name: String = "part", module: String = "") =
        SceneObject(index, name, 12, emptyMap(), emptyList(), emptyList(), emptyList(), false, module)

    private fun design(shapes: ShapeDesign?) = obj(module = ScadDesign("d.scad", "cube(1);", emptyMap(), shapes = shapes).encode())

    private val shapes = ShapeDesign(listOf(Shape(1, Shape.Kind.BOX, "Box", D3(10.0, 10.0, 10.0))), nextId = 2)

    @Test fun designWithShapesIsADesign() {
        val o = design(shapes)
        assertEquals(RoomKind.DESIGN, roomKind(o))
        assertTrue(hasRoom(o))
        assertFalse(isCodeDesign(o))
    }

    @Test fun plainMeshIsAMesh() {
        val o = obj()
        assertEquals(RoomKind.MESH, roomKind(o))
        assertTrue(hasRoom(o))
        assertFalse(isCodeDesign(o))
        assertEquals(RoomKind.MESH, roomKind(null))
        assertFalse(hasRoom(null))
    }

    @Test fun codeDesignHasNoRoom() {
        val o = design(null)
        assertTrue(isCodeDesign(o))
        assertFalse(hasRoom(o))
        // Derived like any non-design: it never counts as a design, so no builder tool runs on it.
        assertEquals(RoomKind.MESH, roomKind(o))
    }

    /** The test the mesh edits use to decide whether the design tag goes first (AppViewModel.dropDesignTag). */
    @Test fun carriesDesignIsTrueForShapeAndCodeDesignsOnly() {
        assertTrue(carriesDesign(design(shapes)))
        assertTrue(carriesDesign(design(null)))
        assertFalse(carriesDesign(obj()))
        assertFalse(carriesDesign(obj(module = "something else")))
        assertFalse(carriesDesign(null))
    }

    @Test fun otherModuleTagIsAMesh() {
        assertEquals(RoomKind.MESH, roomKind(obj(module = "something else")))
    }

    @Test fun defaultToolIsShapesForADesignAndPushPullForAMesh() {
        val all = FeatureLevel.EVERYTHING
        assertEquals(RoomTool.SHAPES, defaultRoomTool(RoomKind.DESIGN, all))
        assertEquals(RoomTool.PUSH_PULL, defaultRoomTool(RoomKind.MESH, all))
        assertEquals(RoomTool.SHAPES, defaultRoomTool(roomKind(design(shapes)), all))
        assertEquals(RoomTool.PUSH_PULL, defaultRoomTool(roomKind(obj()), all))
    }

    @Test fun meshOpensOnShapesBelowEverything() {
        assertEquals(RoomTool.SHAPES, defaultRoomTool(RoomKind.MESH, FeatureLevel.STANDARD))
        assertEquals(RoomTool.SHAPES, defaultRoomTool(RoomKind.MESH, FeatureLevel.SIMPLE))
        assertEquals(RoomTool.PUSH_PULL, defaultRoomTool(RoomKind.MESH, FeatureLevel.EVERYTHING))
        FeatureLevel.entries.forEach { assertEquals(RoomTool.SHAPES, defaultRoomTool(RoomKind.DESIGN, it)) }
        // The tool a visit opens on is always one the toolbar shows at that level (Simple has no room at all).
        listOf(FeatureLevel.STANDARD, FeatureLevel.EVERYTHING).forEach { level ->
            RoomKind.entries.forEach { assertTrue(defaultRoomTool(it, level) in roomTools(level)) }
        }
    }

    @Test fun roomToolsPerLevel() {
        assertEquals(emptyList<RoomTool>(), roomTools(FeatureLevel.SIMPLE))
        assertEquals(listOf(RoomTool.SHAPES, RoomTool.SKETCH), roomTools(FeatureLevel.STANDARD))
        assertEquals(listOf(RoomTool.SHAPES, RoomTool.PUSH_PULL, RoomTool.RESHAPE, RoomTool.MESH_EDIT, RoomTool.SKETCH),
            roomTools(FeatureLevel.EVERYTHING))
    }

    @Test fun editShapeNeedsTheShapeBuilderLevel() {
        val objects = listOf(obj(0, "a"), design(shapes).copy(index = 1, name = "d"))
        fun state(level: FeatureLevel, sel: Int) = UiState(
            workspace = SceneState(scene = Scene(objects = objects), selection = Selection(sel)),
            chrome = ChromeState(focusRoom = true, featureLevel = level))
        assertFalse(state(FeatureLevel.SIMPLE, 0).canEditShape)
        assertFalse(state(FeatureLevel.SIMPLE, 1).canEditShape)
        assertTrue(state(FeatureLevel.STANDARD, 0).canEditShape)
        assertTrue(state(FeatureLevel.STANDARD, 1).canEditShape)
        assertTrue(state(FeatureLevel.EVERYTHING, 0).canEditShape)
    }

    @Test fun scadTabsFollowTheLevelForShapeDesignsOnly() {
        assertEquals(listOf("shapes"), scadTabs(builder = true, code = false, customizer = false))
        assertEquals(listOf("shapes", "code", "custom"), scadTabs(builder = true, code = true, customizer = true))
        // A code design keeps both tabs at every level: never an empty list (the panel reads tabs[0]).
        assertEquals(listOf("code", "custom"), scadTabs(builder = false, code = false, customizer = false))
        assertEquals(listOf("code", "custom"), scadTabs(builder = false, code = true, customizer = true))
    }

    @Test fun kindFollowsTheObjectWhenUndoChangesIt() {
        val before = design(shapes)
        val after = obj(name = before.name)
        assertEquals(RoomKind.DESIGN, roomKind(before))
        assertEquals(RoomKind.MESH, roomKind(after))
    }

    @Test fun roomClosesWhenItsObjectNameChangesOrIsGone() {
        val focus = FocusRoom(1, "b", RoomTool.PUSH_PULL)
        val objects = listOf(obj(0, "a"), obj(1, "b"))
        assertFalse(roomGone(focus, objects))
        assertTrue(roomGone(focus, listOf(obj(0, "a"), obj(1, "c"))))
        assertTrue(roomGone(focus, listOf(obj(0, "a"))))
        assertTrue(roomGone(focus, emptyList()))
        assertFalse(roomGone(null, objects))
        // A made part has no object until its first shape is on the plate.
        assertFalse(roomGone(FocusRoom(-1, "New part", RoomTool.SHAPES, created = true), emptyList()))
    }

    @Test fun selectionIsKeptWhileTheRoomIsOpen() {
        val sel = Selection(0)
        val room = SceneState(selection = sel, focus = FocusRoom(0, "a", RoomTool.PUSH_PULL))
        assertEquals(sel, room.withSelected(emptyList()).selection)
        assertEquals(sel, room.withSelected(listOf(Selection(1))).selection)
        assertEquals(sel, room.toggled(listOf(Selection(1))).selection)
        // Without a room nothing changes from today.
        assertNull(SceneState(selection = sel).withSelected(emptyList()).selection)
        assertEquals(Selection(1), SceneState(selection = sel).withSelected(listOf(Selection(1))).selection)
    }

    @Test fun editShapeNeedsTheSettingOneObjectAndNoRoom() {
        val objects = listOf(obj(0, "a"), design(shapes).copy(index = 1, name = "d"), design(null).copy(index = 2, name = "code"))
        fun state(setting: Boolean, selection: Selection?, focus: FocusRoom? = null, multi: List<Selection> = emptyList()) = UiState(
            workspace = SceneState(scene = Scene(objects = objects), selection = selection, multiSelection = multi, focus = focus),
            chrome = ChromeState(focusRoom = setting))
        assertFalse(state(false, Selection(0)).canEditShape)
        assertTrue(state(true, Selection(0)).canEditShape)
        assertTrue(state(true, Selection(1)).canEditShape)
        assertFalse(state(true, Selection(2)).canEditShape)
        assertFalse(state(true, null).canEditShape)
        assertFalse(state(true, null, multi = listOf(Selection(0), Selection(1))).canEditShape)
        assertFalse(state(true, Selection(0), focus = FocusRoom(0, "a", RoomTool.PUSH_PULL)).canEditShape)
        // The room replaces the old entries only where it applies.
        assertFalse(state(false, Selection(0)).roomOwnsShapes(0))
        assertTrue(state(true, Selection(0)).roomOwnsShapes(0))
        assertFalse(state(true, Selection(2)).roomOwnsShapes(2))
    }

    @Test fun focusRoomIsOnByDefault() {
        assertTrue(ChromeState().focusRoom)
    }

    @Test fun wrapOnlyVisitLeavesNothing() {
        val entered = FocusRoom(0, "a", RoomTool.PUSH_PULL, wrapOnly = true)
        assertFalse(entered.leavesNothing(true)) // nothing wrapped yet
        val wrapped = entered.copy(wrapped = true)
        assertTrue(wrapped.leavesNothing(true))
        assertFalse(wrapped.leavesNothing(false)) // a real change in the builder: the design is no longer a plain wrap
        // A change before the wrap, or a freeze, ends the "nothing happened" case for good.
        assertFalse(wrapped.copy(wrapOnly = false).leavesNothing(true))
        // A visit entered on a design, or a made part, never discards.
        assertFalse(FocusRoom(0, "d", RoomTool.SHAPES).copy(wrapped = true).leavesNothing(true))
        assertFalse(FocusRoom(-1, "New part", RoomTool.SHAPES, created = true).leavesNothing(true))
    }

    @Test fun isolatesMeshObjectsOfTheRoomOnly() {
        val objects = listOf(obj(0, "a"), design(shapes).copy(index = 1, name = "d"))
        fun state(focus: FocusRoom?) = UiState(workspace = SceneState(scene = Scene(objects = objects), focus = focus))
        assertNull(state(null).isolated)
        assertEquals(0, state(FocusRoom(0, "a", RoomTool.PUSH_PULL)).isolated)
        // A design isolates through the builder (buildObject), not through the room itself.
        assertNull(state(FocusRoom(1, "d", RoomTool.SHAPES)).isolated)
        assertNull(state(FocusRoom(-1, "New part", RoomTool.SHAPES, created = true)).isolated)
    }

    @Test fun onlyPartsAndNegativesAreRebuiltByUpdateOnPlate() {
        // placePieces keeps modifiers and support blockers / enforcers; parts and negatives are replaced by the design.
        assertTrue(volumeRebuiltByDesign(app.orcaandroid.core.VolumeType.PART))
        assertTrue(volumeRebuiltByDesign(app.orcaandroid.core.VolumeType.NEGATIVE))
        assertFalse(volumeRebuiltByDesign(app.orcaandroid.core.VolumeType.MODIFIER))
        assertFalse(volumeRebuiltByDesign(app.orcaandroid.core.VolumeType.SUPPORT_BLOCKER))
        assertFalse(volumeRebuiltByDesign(app.orcaandroid.core.VolumeType.SUPPORT_ENFORCER))
        assertFalse(volumeRebuiltByDesign(null))
    }
}
