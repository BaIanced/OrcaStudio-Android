package app.orcaandroid.ui

import app.orcaandroid.core.BrimEars
import app.orcaandroid.core.Calibration
import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.PrintHistoryEntry
import app.orcaandroid.core.LayerProfile
import app.orcaandroid.core.OptionStates
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterInfo
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.RecentFile
import app.orcaandroid.core.ResourceStore
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SliceResult
import app.orcaandroid.core.ThemeMode
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Vendor
import app.orcaandroid.core.printerKey
import app.orcaandroid.net.DiscoveredPrinter
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.PrinterTray
import app.orcaandroid.net.UsedFilament

enum class Phase { LOADING, SETUP, READY }

/** Top-level destinations, like the desktop's Prepare / Preview / Device tabs. */
enum class Screen { PREPARE, PREVIEW, DEVICE, MODELS, MORE }

/** The object (and optionally one of its parts) the user works on. */
data class Selection(val obj: Int, val instance: Int = 0, val volume: Int = -1)

/** A modal interaction with the 3D view. */
sealed interface Tool {
    data object None : Tool
    // edgeAngle > 0: edge detection (degrees, the desktop's smart fill angle): a stroke stays on the surface it started on.
    /** [shape]: "sphere" / "circle" brush, "triangle", "fill" (bucket fill, bounded by [edgeAngle]), "height" (band of [height] mm). [overhang] > 0: support brushes paint only faces overhanging by more than that many degrees. */
    data class Paint(val kind: String, val state: Int, val radius: Float, val edgeAngle: Float = 0f, val shape: String = "sphere",
                     val height: Float = 0.2f, val overhang: Float = 0f,
                     /** > 0: support painting tints the selection's faces overhanging by more than this many degrees (the desktop's "Highlight overhangs"). */
                     val highlight: Float = 0f,
                     /** Brush stroke locked to a screen axis through its first point: "v" (straight up/down), "h" (sideways) or "". */
                     val lock: String = "",
                     /** The shape the eyedropper ("pick") goes back to after a pick. */
                     val back: String = "sphere",
                     /** Guard plane: painting stops at the horizontal plane at [guardZ] mm (world) while [guardOn]. */
                     val guardOn: Boolean = false, val guardZ: Float = 10f,
                     /** Fill over colours: the fill ignores existing colours and stops only at edges / the guard plane. */
                     val overColours: Boolean = false,
                     /** Paint shop layers (bit i = filament i + 1): [hidden] ones are drawn grey, [locked] ones no paint covers. */
                     val hidden: Int = 0, val locked: Int = 0,
                     /** Colour painting's Object task mode (its shape is plain "fill", so the mode needs its own flag;
                      *  it used to be a composable-local in ColorPaintOptions and was lost when the paint shop left
                      *  composition, landing the user on Fill). Session-only: [UiState] is never persisted. */
                     val objectMode: Boolean = false,
                     /** The brush / fill shapes each paint mode used last (Task 11, the Task 7 follow-up: these
                      *  were `rememberSaveable` in ColorPaintOptions and died with its composition, like Object
                      *  mode did). Session-only, like [objectMode]. */
                     val brushShape: String = "sphere", val fillShape: String = "fill",
                     /** The fill settings Object mode overrides, saved on entering it and restored on leaving
                      *  (was a plain `remember` snapshot in ColorPaintOptions, lost the same way). */
                     val fillKeepOverColours: Boolean = false, val fillKeepGuardOn: Boolean = false,
                     /** [edgeAngle] of the mode that isn't active: a brush paints over edges, a fill stops at 30 degrees until told
                      *  otherwise, as on the desktop (its smart fill always has an angle). */
                     val brushEdgeAngle: Float = 0f, val fillEdgeAngle: Float = 30f) : Tool
    /**
     * Sculpt mode: a drag on the selected object dabs [brush] (draw, inflate, smooth, flatten, pinch, crease, grab) of [radius] mm.
     * [mirror] bits 1/2/4 repeat every dab across the part's X/Y/Z middle plane.
     */
    data class Sculpt(val brush: String = "draw", val radius: Float = 5f, val strength: Float = 0.5f, val invert: Boolean = false,
                      val mirror: Int = 0) : Tool
    /**
     * Mesh edit (OrcaMesh, `NOTES-orcamesh-edit.md`): taps on a part toggle [kind] picks ("vertex", "edge", "face"); feature
     * level (crease-bounded regions) unless [triangles]. The selection's arrow drags it along its normal ([extrude]: pulls out
     * a copy of the selected faces with walls instead). [cut] 0-2: a tap cuts a vertex ring across that world axis instead
     * of selecting (-1 = off).
     */
    data class MeshEdit(val kind: String = "face", val triangles: Boolean = false, val extrude: Boolean = false, val cut: Int = -1) : Tool
    data object LayOnFace : Tool
    data object Measure : Tool
    /**
     * The cut plane passes through the object's middle moved by ([dx], [dy]) at height [z], turned by [rot] (Euler degrees) from the
     * horizontal (an upright plane moves by the shift, any other by [z]); [placing]: the panel's height slider is held (the view
     * shows the copy x-ray).
     */
    data class Cut(val z: Float, val rot: Vec3 = Vec3(0f, 0f, 0f), val placing: Boolean = false, val dx: Float = 0f, val dy: Float = 0f) : Tool
    data object LayerHeight : Tool
    /**
     * Hand-placed brim ears: a tap on the object adds one, a tap on an ear removes it. [radius] mm of a new ear (0: the usual size,
     * [app.orcaandroid.core.BrimEars.radius]). [angle] (degrees) and [detection] (mm) belong to the automatic placement.
     */
    data class BrimEars(val radius: Float = 0f, val angle: Float = 125f, val detection: Float = 1f) : Tool
}

/**
 * The tool in force after switching from screen [from] to screen [to]. Prepare and
 * Preview are two views of the same workspace (the preview viewport already ignores
 * the tool), so the tool — the paint mode included — survives switching between
 * them; leaving the workspace for another tab clears it, as before.
 */
fun toolAfterScreenChange(from: Screen, to: Screen, tool: Tool): Tool = when {
    to == Screen.PREPARE -> tool
    from == Screen.PREPARE && to == Screen.PREVIEW -> tool
    else -> Tool.None
}

/** What the settings editor currently edits. */
sealed interface EditorTarget {
    /** [pickCompare]: open with the "compare with" picker showing (More > Compare presets). */
    /** [focus]: open searched for this option key (a notice's "Fix" link). */
    /** [pinMode]: every process row shows a pin toggle (opened from the main view's "Pin settings"). */
    data class Preset(val type: PresetType, val pickCompare: Boolean = false, val focus: String? = null, val pinMode: Boolean = false) : EditorTarget
    /** Per-object (volume < 0) or per-part/modifier settings. */
    data class Object(val obj: Int, val volume: Int = -1) : EditorTarget
    data class Range(val obj: Int, val range: Int) : EditorTarget
    /** Side-by-side comparison of two presets of a type. */
    data class Compare(val type: PresetType, val left: String, val right: String) : EditorTarget
}

sealed interface SliceStatus {
    data object Idle : SliceStatus
    /**
     * [background]: an auto-slice (G4) nobody waits for yet; it shows no progress panel and gives way to edits.
     * [busy]: a step of unknown length, shown without [percent].
     */
    data class Running(val plate: Int, val percent: Int, val text: String, val background: Boolean = false, val busy: Boolean = false) : SliceStatus
}

/** How a plate's new slice differs from its previous one (G4 badge): print time in seconds and filament in grams. */
data class SliceDelta(val plate: Int, val seconds: Double, val grams: Double)

sealed interface UploadState {
    data class Running(val progress: Float, val startPrint: Boolean, val printer: String) : UploadState
    data class Done(val message: String) : UploadState
}

/** An error dialog's text: the sentence, what to do about it, and the raw text under "Details". */
data class ErrorText(val error: String, val hint: String? = null, val details: String? = null)

/** A button on the message bar ([UiState.message]). */
class MessageAction(val label: String, val run: () -> Unit)

/** A Bambu print waiting for the tray of each used filament; [choice] starts as the desktop's automatic mapping. */
data class AmsPrompt(
    val used: List<UsedFilament>,
    val trays: List<PrinterTray>,
    val choice: Map<Int, PrinterTray>,
    val filamentCount: Int,
)

/** A print or send held back because the sliced printer model differs from the connected one. */
data class MismatchPrompt(val sliced: String, val connected: String, val startPrint: Boolean)

/** How the preview is shown. */
data class PreviewUi(
    val layerLow: Int = 0,
    val layerHigh: Int = 0,
    /** Number of segments drawn in the top layer (moves slider); null = all. */
    val moveEnd: Int? = null,
    val scheme: Int = 0,
    val hiddenRoles: Int = 0,
    val showTravels: Boolean = false,
    val showRetracts: Boolean = false,
    val showSeams: Boolean = false,
    val showGcode: Boolean = false,
)

/** Scene and workspace fields of [UiState], read as `state.workspace.x`. */
data class SceneState(
    val scene: Scene = Scene(),
    val activePlate: Int = 0,
    val selection: Selection? = null,
    /** Two or more copies selected together (Ctrl/Shift click, select mode); [selection] is null then. */
    val multiSelection: List<Selection> = emptyList(),
    /** Taps on the 3D view and the object list add or remove objects instead of replacing the selection. */
    val selectMode: Boolean = false,
    val tool: Tool = Tool.None,
    /** The focus room while it is open (setting `focusRoom`); the selection does not change meanwhile. */
    val focus: FocusRoom? = null,
    /** The "Keep as a fixed shape?" question while it is open (a shape tool on a design object, FOCUS-ROOM.md section 5). */
    val freezeAsk: FreezeAsk? = null,
    /** Where the 3D view's context menu is open (view pixels), or null. */
    val contextMenu: Pair<Float, Float>? = null,
    /** The Prepare panel shows the selection's details page (Details in the context menu) in place of the print settings. */
    val detailsOpen: Boolean = false,
    /**
     * The copy whose box corners resize it (Resize in the context menu, Ctrl+T or S); off again once the
     * selection changes, so a drag can't resize by accident (user, 2026-10-19).
     */
    val resizeFor: Selection? = null,
    /** The copy the rotate gizmo is on (Rotate in the context menu or R), as [resizeFor]. */
    val rotateFor: Selection? = null,
    /** An add dialog asked for by a shortcut ("text" for T), shown by the 3D view's context menu host. */
    val addDialog: String? = null,
    /** Body drags snap (smart guides) on the plate / in the Build workspace; Ctrl held flips it for one drag. */
    val snapPrepare: Boolean = false,
    /** The move lock button: -1 free, 0 drags move along X only, 1 along Y only (session only). */
    val moveLock: Int = -1,
    /** View > Light direction: the light ball panel is open (session only). */
    val lightPanel: Boolean = false,
    /** View > Dimensions: X / Y / Z size lines on the selection's box (session only). */
    val dimensions: Boolean = false,
    val pen: app.orcaandroid.core.PenConfig = app.orcaandroid.core.PenConfig(),
    /** 3D view contact shadows. */
    val contactShadows: Boolean = true,
    /** 3D view realistic render mode (physically based shading, studio lighting). */
    val realistic: Boolean = false,
    /** 3D view printed layer lines on the models. */
    val layerLines: Boolean = false,
    /** 3D view: dark outline along the models' crease edges (View menu). */
    val edgeOutline: Boolean = false,
    /** 3D view: the triangle edges of every model (View menu; this session only). */
    val wireframe: Boolean = false,
    /** How the selection shows ([app.orcaandroid.render.SelectionStyle] bits). */
    val selectionStyle: Int = app.orcaandroid.render.SelectionStyle.DEFAULT,
    /** Preview supersampling ([app.orcaandroid.render.Supersample]). */
    val supersample: Int = app.orcaandroid.render.Supersample.STILL,
    /** 3D view projection: perspective, or orthographic when false. */
    val perspective: Boolean = true,
    /** Pinch zoom speed: exponent on the fingers' gap ratio (More > Controls). */
    val pinchSpeed: Float = app.orcaandroid.core.ViewDefaults.PINCH_SPEED,
    /** Wheel / touchpad / thumbstick zoom speed: exponent on the 15 % per notch (More > Controls). */
    val wheelSpeed: Float = app.orcaandroid.core.ViewDefaults.WHEEL_SPEED,
    /** Plates drawn dark with upstream's bed-type decals. */
    val plateHd: Boolean = true,
    /** With [plateHd]: each plate in the colour and grain of the real one instead of dark. */
    val plateRealistic: Boolean = false,
    /** Detailed plate opacity seen from below (More > Appearance). */
    val plateUnderAlpha: Float = app.orcaandroid.core.ViewDefaults.PLATE_UNDER_ALPHA,
    /** Key light direction of the 3D models, set by the view menu's light ball (removable after lighting review, UA-7). */
    val lightAzimuth: Float = app.orcaandroid.core.ViewDefaults.LIGHT_AZIMUTH,
    val lightElevation: Float = app.orcaandroid.core.ViewDefaults.LIGHT_ELEVATION,

    /** Measure tool: the placed points (at most 2). */
    val measure: List<MeasurePoint> = emptyList(),
    /** Measure tool: points snap to corners and edges (off: the bare hit; Alt held does the same for one click). */
    val measureSnap: Boolean = true,
    /** Measure tool: a line near the X, Y or Z axis locks to it (measured along it, in the axis colour). */
    val measureAxes: Boolean = true,
    /** Measure tool: the line locks to 15° steps (the touch toggle; Shift held does the same). */
    val measureSteps: Boolean = false,
    /** Measure tool: a held finger steers the dot and the camera follows it (hold = zoom in, fast slide = out; interaction plan step 6). */
    val measureSteer: Boolean = false,
    /** "Show overhangs" (quick settings): every part's faces the support threshold angle would support are tinted red; [overhangDrag] = the
     *  angle slider while it moves (degrees), before it is written to the print settings. Interaction plan step 7. */
    val overhangView: Boolean = false,
    val overhangDrag: Float? = null,
    /** Measure tool: Shift held now, and whether it was held when the second point went down (that pair keeps its steps). */
    val measureShift: Boolean = false,
    val measureShiftPlaced: Boolean = false,
    /** Measure tool, loupe up (finger held, or a mouse / pen hovering): the aim spot, and the point (snapped, with how) the dot sits on. */
    val loupe: Loupe? = null,
    /** Measure: the placed point a tap selected (index in [measure]): a drag from it moves it, a tap elsewhere sets it. */
    val measureActive: Int? = null,
    val layerProfile: LayerProfile? = null,
    /** Brim ears tool: the ears of the selected copy; null until read. */
    val brimEars: BrimEars? = null,
    val calibration: Calibration? = null,
    val projectName: String? = null,
    /** The project name before a calibration replaced it, restored when Undo leaves the calibration. */
    val nameBeforeCalibration: String? = null,
    /** Unsaved changes since the project was opened/saved. */
    val projectDirty: Boolean = false,
) {
    val selectedObject get() = selection?.let { scene.objects.getOrNull(it.obj) }

    /** Every selected copy: the multi-selection, else the single selection. */
    val selectedItems: List<Selection> get() = multiSelection.ifEmpty { listOfNotNull(selection) }

    /** Corner resizing is on for the lone selected copy. */
    val resizing: Boolean get() = resizeFor != null && selectedItems.singleOrNull() == resizeFor

    /** The rotate gizmo is on for the lone selected copy. */
    val rotating: Boolean get() = rotateFor != null && selectedItems.singleOrNull() == rotateFor

    /** Selects the copies [items]: one becomes the single selection, more a multi-selection. A focus room keeps its selection. */
    fun withSelected(items: List<Selection>) = if (focus != null) this else copy(
        selection = items.singleOrNull(),
        multiSelection = if (items.size > 1) items else emptyList(),
        tool = if (items.size == 1) tool else Tool.None,
    )

    /** Adds [items] to the selection, or removes them when all of them are selected already. */
    fun toggled(items: List<Selection>): SceneState {
        val current = selectedItems.map { it.copy(volume = -1) }
        val keys = items.map { it.copy(volume = -1) }
        return withSelected(if (keys.all { it in current }) current - keys.toSet() else current + keys.filterNot { it in current })
    }

    /**
     * The measure line's two ends as drawn (the last placed point and the loupe's preview, else the two placed points)
     * and the direction it locks to, if any.
     */
    val measureLine: Triple<MeasurePoint, MeasurePoint, MeasureLock?>? get() {
        val (a, b) = (measure + listOfNotNull(loupe?.preview)).takeLast(2).takeIf { it.size == 2 } ?: return null
        val steps = measureSteps || measureShift || (loupe?.preview == null && measureShiftPlaced)
        return Triple(a, b, measureLock(a, b, measureAxes, steps))
    }
}

/** Design (OpenSCAD / shape builder) fields of [UiState], read as `state.design.x`. */
data class DesignState(
    /** The OpenSCAD editor, while open. */
    val scad: ScadEditorState? = null,
    /** On narrow screens: the editor is folded away to show the plate ("Hide editor"). */
    val scadHidden: Boolean = false,
    /** The OpenSCAD design is shown on the active plate (eye toggle) instead of alone in the design view. */
    val scadOnPlate: Boolean = false,
    val snapBuild: Boolean = true,
    /** The plate's other objects in the Build workspace: 0 ghosted, 1 solid, 2 hidden. */
    val buildOthers: Int = 0,
    /** Build workspace: the printer volume ghost under the object. */
    val buildPrinter: Boolean = true,
)

/** Slicing and preview fields of [UiState], read as `state.slicing.x`. */
data class SliceState(
    val slice: SliceStatus = SliceStatus.Idle,
    val results: Map<Int, SliceResult> = emptyMap(),
    /** Why the last slice failed (plate, message), shown on the 3D view (Notices); cleared by the next slice. */
    val sliceError: Pair<Int, String>? = null,
    /** A copy that doesn't fit the printer (checked on leaving the builder and on a slice with nothing inside), shown in Notices. */
    val fitIssue: app.orcaandroid.core.FitIssue? = null,
    val previewPlate: Int = 0,
    /** An opened external G-code file (preview only). */
    val external: SliceResult? = null,
    val preview: PreviewUi = PreviewUi(),
    /** The last slice's change against the plate's slice before it, while that result is current. */
    val sliceDelta: SliceDelta? = null,
    /** Slice the active plate in the background once edits pause (G4). */
    val autoSlice: Boolean = true,
) {
    /** The result shown in the preview (external G-code or the preview plate's slice). */
    val shownResult: SliceResult? get() = external ?: results[previewPlate]

    /** A slice the user waits for (not a background auto-slice). */
    val isSlicing get() = (slice as? SliceStatus.Running)?.background == false
}

/** App chrome fields of [UiState] (notices, dialogs, navigation, theme, AI server), read as `state.chrome.x`. */
data class ChromeState(
    val phase: Phase = Phase.LOADING,
    val busy: String? = null,
    /** Cancels the [busy] operation (Cancel button on the busy dialog); null = not cancellable. */
    val busyCancel: (() -> Unit)? = null,
    val error: String? = null,
    /** A plain-language hint under [error] and the raw text behind it (collapsed "Details"); null for other errors. */
    val errorHint: String? = null,
    val errorDetails: String? = null,
    val message: String? = null,
    val messageAction: MessageAction? = null,
    /** A page the Models tab's browser should open next (e.g. a 3D Filament Profiles print log). */
    val modelsUrl: String? = null,
    val screen: Screen = Screen.PREPARE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val themeSpec: app.orcaandroid.core.ThemeSpec = app.orcaandroid.core.ThemeSpec(),
    /** The floating colour panel is open over the app (design mode). */
    val designMode: Boolean = false,
    val doubleBackToQuit: Boolean = false,
    /** Experimental setting "One place to edit shapes" (the focus room, docs/design/FOCUS-ROOM.md). */
    val focusRoom: Boolean = true,
    /** How many tools the UI shows (docs/design/FEATURE-LEVELS.md). The defaults keep tests and the old UI on Everything. */
    val featureLevel: FeatureLevel = FeatureLevel.EVERYTHING,
    /** The one-time level picker was answered; false only on a new install until it is. */
    val featureLevelAsked: Boolean = true,
    /** Experimental setting "Edge menu" (docs/design/EDGE-MENU.md): no tool column, an edge panel instead; and its side. */
    val edgeMenu: Boolean = false,
    val edgeMenuLeft: Boolean = false,
    /** The edge handle's tab size in dp and opacity, see [app.orcaandroid.core.ViewDefaults]; the one-time hint beside it was seen. */
    val edgeHandleWidth: Float = app.orcaandroid.core.ViewDefaults.EDGE_HANDLE_WIDTH,
    val edgeHandleHeight: Float = app.orcaandroid.core.ViewDefaults.EDGE_HANDLE_HEIGHT,
    val edgeHandleAlpha: Float = app.orcaandroid.core.ViewDefaults.EDGE_HANDLE_ALPHA,
    val edgeHintSeen: Boolean = true,
    /** The edge menu's shortcuts: stable menu node ids in dock order (section 7; unknown ids are skipped when shown). */
    val shortcuts: List<String> = emptyList(),
    /** The guided first part is not offered (see [app.orcaandroid.core.AppSettings.guideDone]). */
    val guideDone: Boolean = true,
    /** The guided first part is running (session only: process death ends it). */
    val guide: Boolean = false,
    val filamentChoice: FilamentChoice? = null,
    /** A project file dropped onto a plate with objects: its name while asking open-as-project vs import. */
    val projectOrImport: String? = null,
    /** Opening or starting a project over unsaved work: the title of the discard question while it is asked. */
    val discardConfirm: Int? = null,
    /** A preset file downloaded in the Models tab: its name while asking whether to import it. */
    val presetImport: String? = null,
    /** Interface size, one of [app.orcaandroid.core.ViewDefaults.INTERFACE_SIZES] (More > Appearance). */
    val interfaceSize: Float = app.orcaandroid.core.ViewDefaults.INTERFACE_SIZE,
    /** The plate switcher shows over the 3D view. */
    val showPlates: Boolean = true,
    /** Wide layouts: the settings panel is tucked away to a thin edge, and its width in dp (0 = default), both set by dragging its edge. */
    val panelTucked: Boolean = false,
    val panelWidth: Float = 0f,
    /** The floating Slice button's spot, as fractions of the free room (-1 = bottom right), set by dragging it. */
    val sliceSpot: Pair<Float, Float> = -1f to -1f,
    /** Layout values (More > Appearance), see [app.orcaandroid.core.ViewDefaults] for defaults and ranges. */
    val overlayAlpha: Float = app.orcaandroid.core.ViewDefaults.OVERLAY_ALPHA,
    val plateScale: Float = app.orcaandroid.core.ViewDefaults.PLATE_SCALE,
    val overlayScale: Float = app.orcaandroid.core.ViewDefaults.OVERLAY_SCALE,
    val sliceScale: Float = app.orcaandroid.core.ViewDefaults.SLICE_SCALE,
    val textScale: Float = app.orcaandroid.core.ViewDefaults.TEXT_SCALE,
    val fullscreenPortrait: Boolean = app.orcaandroid.core.ViewDefaults.FULLSCREEN_PORTRAIT,
    val plates: app.orcaandroid.core.PlateSwitcher = app.orcaandroid.core.ViewDefaults.PLATES,
    val platesOnHandle: Boolean = app.orcaandroid.core.ViewDefaults.PLATES_ON_HANDLE,
    val toolsLeft: Boolean = app.orcaandroid.core.ViewDefaults.TOOLS_LEFT,
    /** Portrait tool row: collapsed to the + button (long press), and its dragged offset in dp (-1 = default), set by gestures. */
    val toolsCollapsed: Boolean = app.orcaandroid.core.ViewDefaults.TOOLS_COLLAPSED,
    val toolsRow: Pair<Float, Float> = app.orcaandroid.core.ViewDefaults.TOOLS_ROW_X to app.orcaandroid.core.ViewDefaults.TOOLS_ROW_Y,
    val undoLimit: Int = app.orcaandroid.core.DEFAULT_UNDO_LIMIT,
    /** Auto-save interval in seconds; 0 or less = off (-seconds keeps the interval it had). */
    val autoSaveSeconds: Int = app.orcaandroid.core.DEFAULT_AUTO_SAVE_SECONDS,
    /** The MCP server for AI clients is switched on; [aiToken] is what they must send. */
    val aiTools: Boolean = false,
    val aiToken: String = "",
    /** It also listens on the local network; [aiAddresses] are this device's addresses there. */
    val aiToolsLan: Boolean = false,
    val aiAddresses: List<String> = emptyList(),
    /** What an AI tool asks the user to allow (shown as a dialog), or null. */
    val aiConfirm: String? = null,
    /** Why the server isn't running although switched on (port taken, ...). */
    val aiError: String? = null,
    val editor: EditorTarget? = null,
    val showPrinterSetup: Boolean = false,
    /** The last session could not be opened and was kept aside; Notices offers Try again / Discard. */
    val sessionBad: Boolean = false,
    /**
     * A slice did not stop within the wait of [Store.stopSliceForEdit] (the engine thread is stuck in one long native
     * step, which only checks for Cancel between steps): Notices offers to restart the app. Cleared when the slice ends.
     */
    val engineStuck: Boolean = false,
    val recents: List<RecentFile> = emptyList(),
    /** Report of a crash that closed the app last time (see CrashReport). */
    val crashReport: String? = null,
)

/** Printer link, jobs and preset policy fields of [UiState], read as `state.device.x`. */
data class DeviceState(
    val connection: PrinterConnection? = null,
    val suggestedConnection: PrinterConnection? = null,
    val upload: UploadState? = null,
    val amsPrompt: AmsPrompt? = null,
    val mismatchPrompt: MismatchPrompt? = null,
    val printerStatus: PrinterStatus? = null,
    /** Why the last status request failed, shown instead of waiting forever. */
    val printerStatusError: String? = null,
    /** The printer answers, but this model reports no job state ([app.orcaandroid.net.PrintHost.hasNoStatus]). */
    val printerNoStatus: Boolean = false,
    val discovered: List<DiscoveredPrinter> = emptyList(),
    val discovering: Boolean = false,
    /** Files sent to a printer, newest first (Device tab). */
    val printHistory: List<PrintHistoryEntry> = emptyList(),
    /** Option values of the selected presets (filament: of the active slot). */
    val presetValues: Map<PresetType, Map<String, String>> = emptyMap(),
    /** Unsaved edits of the process and printer presets (filament edits live in the slots). */
    val overrides: Map<PresetType, Map<String, String>> = emptyMap(),
    val optionStates: OptionStates = OptionStates(),
    val hiddenFilamentVendors: Set<String> = emptySet(),
    /** Process option keys shown on the main view under the process picker (see AppSettings.pinnedSettings). */
    val pinnedSettings: List<String> = emptyList(),
    /** Plate types left out of the plate type pickers, and the user's default one ("" = the printer's). */
    val hiddenBedTypes: Set<String> = emptySet(),
    val preferredBedType: String = "",
    /** AMS sync and new slots take the user's own filament preset saved from a system one (switchable). */
    val preferMyFilaments: Boolean = true,
    val allowMixedTemps: Boolean = false,
    /** Risky-setting rules allowed for good, and whether every slicer option shows (More > Expert settings). */
    val dangerAllowed: Set<String> = emptySet(),
    val expertSettings: Boolean = false,
    /** Printer presets with another nozzle than the model's [installedNozzles] entry are hidden (switchable). */
    val matchNozzle: Boolean = true,
    val filamentTiles: Boolean = true,
    val installedNozzles: Map<String, Float> = emptyMap(),
    /** What an opened project does to the filament slots ("ask", "project", "mine") and the question being asked. */
    val projectFilaments: String = "ask",
    val profileUpdates: List<ResourceStore.ProfileUpdate>? = null,
    /** Progress text while profile updates install in the background; null when idle. */
    val profileUpdateProgress: String? = null,
    val vendors: List<Vendor> = emptyList(),
    val selectedPrinters: Set<String> = emptySet(),
    val printers: List<PrinterInfo> = emptyList(),
    val printer: String? = null,
    val setup: PrinterSetup? = null,
    val print: String? = null,
    val filaments: List<FilamentSlot> = emptyList(),
    /** Filament slot shown in the settings editor. */
    val activeFilament: Int = 0,
    /** Every removal of a filament slot since the app started, by its id, and the ones the slots above are without ([app.orcaandroid.core.Scene.removedSlots]; null: no scene seen yet). */
    val slotRemovals: Map<Int, SlotRemoval> = emptyMap(),
    val removedSlots: List<Int>? = null,
) {
    fun presetName(type: PresetType) = when (type) {
        PresetType.PRINT -> print
        PresetType.FILAMENT -> filaments.getOrNull(activeFilament)?.preset
        PresetType.PRINTER -> printer
    }

    fun overridesOf(type: PresetType): Map<String, String> =
        if (type == PresetType.FILAMENT) filaments.getOrNull(activeFilament)?.overrides.orEmpty() else overrides[type].orEmpty()

    /** Effective value of an option: the unsaved edit if any, else the preset's value. */
    fun value(type: PresetType, key: String): String? = overridesOf(type)[key] ?: presetValues[type]?.get(key)

    fun isModified(type: PresetType, key: String) = overridesOf(type).containsKey(key)

    /**
     * Printers offered for selection: the chosen system printers plus all user printers; with
     * [matchNozzle], not those whose nozzle differs from what that model last reported (the selected one stays).
     */
    val visiblePrinters: List<PrinterInfo>
        get() = (if (selectedPrinters.isEmpty()) printers else printers.filter { !it.system || it.key in selectedPrinters })
            .filter { it.name == printer || !matchNozzle || nozzleFits(it) }

    fun nozzleFits(p: PrinterInfo) = installedNozzles[p.model]?.let { kotlin.math.abs(it - p.nozzle) < 1e-3 } ?: true

    /** The selected printer preset's nozzle differs from the one installed in that printer, which is [Float]. */
    val nozzleMismatch: Float? get() = printerInfo?.takeIf { !nozzleFits(it) }?.let { installedNozzles[it.model] }

    /** Process options printers without multiple plate types never see. */
    val supportsBedTypes get() = setup?.bedTypes?.isNotEmpty() == true

    /** Plate types the pickers offer: the visible ones, plus [current] even when hidden. */
    fun bedTypeChoices(current: String?): List<String> = setup?.bedTypes.orEmpty().filter { it !in hiddenBedTypes || it == current }

    val printerInfo: PrinterInfo? get() = printers.firstOrNull { it.name == printer }
}

data class UiState(
    val workspace: SceneState = SceneState(),
    val design: DesignState = DesignState(),
    val slicing: SliceState = SliceState(),
    val chrome: ChromeState = ChromeState(),
    val device: DeviceState = DeviceState(),
) {
    /** Selects the copies [items]: one becomes the single selection, more a multi-selection. */
    fun withSelected(items: List<Selection>) = copy(workspace = workspace.withSelected(items))

    /** Adds [items] to the selection, or removes them when all of them are selected already. */
    fun toggled(items: List<Selection>) = copy(workspace = workspace.toggled(items))

    /** Plate type [plate] slices with: its own, else the default. */
    fun bedTypeOf(plate: Int): String? = workspace.scene.plates.getOrNull(plate)?.bedType?.ifEmpty { null } ?: device.setup?.defaultBedType
}

/** A project came with filaments that differ from the app's: the user picks which slots to keep. */
data class FilamentChoice(val current: List<app.orcaandroid.core.FilamentSlot>, val project: List<app.orcaandroid.core.FilamentSlot>)

data class Loupe(val x: Float, val y: Float, val point: Vec3?, val snap: String?, val feature: app.orcaandroid.core.SnapFeature? = null,
                 /** What a click here would place (a ring: its centre). */
                 val preview: MeasurePoint? = null)
