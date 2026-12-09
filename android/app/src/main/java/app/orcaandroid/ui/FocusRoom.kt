package app.orcaandroid.ui

import app.orcaandroid.core.SceneObject
import app.orcaandroid.scad.ScadDesign

/**
 * The focus room (docs/design/FOCUS-ROOM.md): one place to change an object's shape, behind the setting
 * [app.orcaandroid.core.AppSettings.focusRoom]. Session only; lives in [SceneState.focus] because it names a plate object.
 */
data class FocusRoom(
    /** Index in scene.objects; -1 while a "Make a part" visit has no shape on the plate yet. */
    val obj: Int,
    /** The object's name at entry: a scene whose objects[obj].name differs closes the room. */
    val name: String,
    val tool: RoomTool,
    /** Entered through "+ > Make a part". */
    val created: Boolean = false,
    /** The one-line "now made of shapes" note shows in the builder panel (first wrap of the visit). */
    val wrapNote: Boolean = false,
    /** The note was shown in this visit: it is not shown again. */
    val wrapNoted: Boolean = false,
    /**
     * The visit can still end as "nothing happened": it was entered on a mesh, nothing was changed before its wrap and no
     * freeze happened since. See [leavesNothing].
     */
    val wrapOnly: Boolean = false,
    /** A mesh was wrapped into a design in this visit. */
    val wrapped: Boolean = false,
)

/**
 * Done on a visit that only wrapped a mesh and left the design a plain wrap ([plainWrap], `ShapeDesign.isPlainWrap()`):
 * the object goes back to the plain mesh it was at entry and the plate history gets no step (the engine's `roomEnd` with discard).
 */
fun FocusRoom.leavesNothing(plainWrap: Boolean): Boolean = wrapOnly && wrapped && plainWrap

/**
 * "Keep as a fixed shape?": a mesh tool was asked for on design object [obj] (named [name]); [tool] is the plate tool to open
 * after the freeze, [room] the room tool when the room asked.
 */
data class FreezeAsk(val obj: Int, val name: String, val tool: Tool? = null, val room: RoomTool? = null)

enum class RoomTool { SHAPES, PUSH_PULL, RESHAPE, MESH_EDIT, SKETCH }

enum class RoomKind { DESIGN, MESH }

/**
 * What an object is in the room: a [RoomKind.DESIGN] when it carries a shape-builder design, else a [RoomKind.MESH].
 * Derived on every read, never stored (Undo can change it). A hand-written code design counts as MESH here;
 * it has no room at all ([hasRoom]).
 */
fun roomKind(obj: SceneObject?): RoomKind = if (ScadDesign.of(obj)?.shapes != null) RoomKind.DESIGN else RoomKind.MESH

/** A design of hand-written OpenSCAD code: no room, "Edit shape" would open the code pane as before. */
fun isCodeDesign(obj: SceneObject?): Boolean = ScadDesign.of(obj).let { it != null && it.shapes == null }

/**
 * Whether the object carries a design tag (shape-builder or code design). A mesh change made outside the builder
 * (sculpt, deform, mesh edit, hollow, ...) must drop the tag first: it would otherwise reopen the original shape, and
 * "Update on plate" would overwrite the change.
 */
fun carriesDesign(obj: SceneObject?): Boolean = ScadDesign.of(obj) != null

/** Objects the room can open on: any object that is not a code design. */
fun hasRoom(obj: SceneObject?): Boolean = obj != null && !isCodeDesign(obj)

/**
 * The tool a visit starts with: Shapes for a design, Push / pull for a mesh (user answer 13b). Below the level that shows
 * Push / pull a mesh opens on Shapes, through the wrap (docs/design/FEATURE-LEVELS.md section 5).
 */
fun defaultRoomTool(kind: RoomKind, level: FeatureLevel): RoomTool =
    if (kind == RoomKind.MESH && level >= RoomTool.PUSH_PULL.feature().level) RoomTool.PUSH_PULL else RoomTool.SHAPES

/** The room tools [level] shows, in the toolbar's order: Shapes and Sketch at Standard, all five at Everything. */
fun roomTools(level: FeatureLevel): List<RoomTool> = RoomTool.entries.filter { level >= it.feature().level }

/** The room's name check: the scene no longer has the object the room was opened on. */
fun roomGone(focus: FocusRoom?, objects: List<SceneObject>): Boolean =
    focus != null && focus.obj >= 0 && objects.getOrNull(focus.obj)?.name != focus.name

/** The setting is on, the level shows the shape builder and one object that has a room is selected, outside a room: "Edit shape" is offered. */
val UiState.canEditShape: Boolean get() = chrome.focusRoom && shows(Feature.SHAPE_BUILDER) && workspace.focus == null && workspace.multiSelection.isEmpty() &&
    hasRoom(workspace.selection?.let { workspace.scene.objects.getOrNull(it.obj) })

/**
 * The object the 3D view isolates (others ghosted, camera framed, printer ghost): the builder's object, or in the room the
 * object a mesh tool works on. A design's room isolates through the builder, so only meshes are added here.
 */
val UiState.isolated: Int? get() = buildObject ?: workspace.focus?.takeIf { it.obj >= 0 }
    ?.takeIf { roomKind(workspace.scene.objects.getOrNull(it.obj)) == RoomKind.MESH }?.obj

/** The room replaces the old entries (Add shapes or holes, More > Reshape / Push / pull) for [obj]: the setting is on and the object has a room. */
fun UiState.roomOwnsShapes(obj: Int): Boolean = chrome.focusRoom && hasRoom(workspace.scene.objects.getOrNull(obj))
