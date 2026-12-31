package app.orcaandroid.render

import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Selection id of a copy in the scene mesh: object * stride + instance (the engine's INSTANCE_ID_STRIDE). */
const val INSTANCE_ID_STRIDE = 4096

/** The plate shrinks with the view height down to this share of the tallest view since the last reframe, then holds. */
private const val SCALE_FLOOR = 0.6f

/** Plate badge size and gap, as fractions of the bed depth (desktop: 16 and 3 mm per 200 mm, a bit bigger for touch). */
private const val BADGE_SIZE = 0.1f
private const val BADGE_GAP = 0.02f

/** Opacity of a plate seen from below (its see-through side). */

/** Contact shadow: geometry up to this height above the bed casts it, mm; darkness right under a part. */
private const val SHADOW_FADE_MM = 12f
/** Build workspace floor: the grid's smallest fade-out radius (mm; else 3x the object's largest side). */
private const val FLOOR_MIN_RADIUS = 400f
private val EXCLUDE_COLOR = floatArrayOf(0.42f, 0.43f, 0.45f)
/** Indices of PlateRenderer.lookPrograms. */
private const val LOOK_MODEL = 0
private const val LOOK_PLATE = 1
private const val LOOK_ART = 2
private const val LOOK_DECAL = 3
/** Build workspace: opacity of the printer volume ghost's lines. */
private const val PRINTER_GHOST_ALPHA = 0.45f
private const val SHADOW_STRENGTH = 0.8f
/** Realistic mode's AO: the disc (mm) over which the key light's shadow map says how much of its softbox a point sees. */
private const val AO_SOFT_MM = 24f
/** Preview supersampling: samples per view pixel each way (4 a pixel), and how long the camera rests before it starts. */
private const val SUPERSAMPLE = 2
private const val STILL_NS = 200_000_000L
private const val SUPER_REFRESH_NS = 1_000_000_000L
/** Measure loupe: how much the 2nd render magnifies the screen around the aim spot. */
val LOUPE_ZOOM: Float get() = app.orcaandroid.core.Tuning["loupe.zoom"]
/**
 * Temporal supersampling: jittered frames per still view, and the path shader's regime scale meanwhile. Below 1 the
 * lying cylinder's layer lines (1-2 px apart) came back as arcs (WSA 2026-10-20: 0.7 faint, 0.5 clear, 0.35 strong).
 */
private const val ACCUM_FRAMES = 32
private const val ACCUM_REGIME = 1f
/** Segments per instanced toolpath draw; the chunks go nearest-first for early depth rejection (drawExtrusions). */
private const val EXTRUSION_CHUNK = 16384
/** Tegra only: segments drawn between two waits for the GPU (PlateRenderer.drawExtrusions). */
private const val TEGRA_DRAW_WAIT = 16 * EXTRUSION_CHUNK
/** PlateRenderer.fillBuffer: floats per copy (4 MB), and floats between two waits for the GPU (64 MB). */
private const val UPLOAD_STEP = 1 shl 20
private const val UPLOAD_WAIT = 16 * UPLOAD_STEP
/** Largest upload (floats) that goes through the reused scratch buffer (PlateRenderer.floats); 256 KB. */
private const val SCRATCH_MAX_FLOATS = 65536

/** Colours of the 3D view, following the app theme (RGB 0..1). */
data class ViewColors(
    val background: FloatArray = floatArrayOf(0.12f, 0.13f, 0.15f),
    val grid: FloatArray = floatArrayOf(0.4f, 0.42f, 0.46f),
    val activePlate: FloatArray = floatArrayOf(0.3f, 0.7f, 0.65f),
    val part: FloatArray = floatArrayOf(0.95f, 0.6f, 0.2f),
    val selected: FloatArray = floatArrayOf(0.3f, 0.75f, 0.95f),
)

/** How the sliced toolpaths are coloured and which parts are shown. */
data class PreviewStyle(
    /** 0 feature type, 1 speed, 2 height, 3 width, 4 fan, 5 temperature, 6 volumetric rate, 7 filament. */
    val scheme: Int = 0,
    val hiddenRoles: Int = 0,
    val range: Pair<Float, Float> = 0f to 1f,
    val showTravels: Boolean = false,
    val showRetracts: Boolean = false,
    val showSeams: Boolean = false,
    val filamentColors: List<FloatArray> = emptyList(),
)

/**
 * A sliced plate shown whole beside the selected one: its toolpaths, plate origin and colour range for the current scheme.
 * [onNoMemory] is called on the GL thread, once per upload, when the toolpaths don't fit in the graphics memory.
 */
class PreviewExtra(val data: PreviewData, val origin: FloatArray, val range: Pair<Float, Float>, val onNoMemory: ((PreviewProblem) -> Unit)? = null)

/** Visible slice of the preview buffers: [start, end) per buffer. */
data class PreviewRange(val extrusions: IntRange = IntRange.EMPTY, val travels: IntRange = IntRange.EMPTY, val markers: IntRange = IntRange.EMPTY)

/**
 * Renders the plates, the scene (objects, modifiers, paint) and the sliced toolpaths. Scene
 * setters are called on the GL thread (GLSurfaceView.queueEvent); the camera is thread-safe.
 */
class PlateRenderer(val camera: Camera) : GLSurfaceView.Renderer {

    // --- Scene state (GL thread) ---
    var colors = ViewColors()
    private var bedOutline = FloatArray(0)
    /** bed_exclude_area (x,y pairs) and the round/odd bed's decimated outline for the grid clip (empty for a rectangle). */
    private var bedExclude = FloatArray(0)
    /** wrapping_exclude_area (x,y pairs) while clumping detection is on, else empty. */
    private var bedWrapping = FloatArray(0)
    private var bedClip = FloatArray(0)
    /** Per nozzle, the bed parts it can't reach (see [BedShape.nozzleMarks]). */
    private var nozzleUnreached: List<List<List<Float>>> = emptyList()
    private var plateOrigins = listOf(0f to 0f)
    var activePlate = 0
    /** Selection ids (object * INSTANCE_ID_STRIDE + instance) of the selected copies. */
    @Volatile var selectedIds = FloatArray(0)
    /**
     * The gizmos' box (x0, y0, z0, x1, y1, z1) instead of the selected meshes' (Build: a shape inside a group, whose volume
     * is the whole group's); the live resize and turn then move only the box and rings, not the group's mesh.
     */
    @Volatile var boxOverride: FloatArray? = null
    /**
     * Build workspace object with several copies: their design-pose offsets (x, y, z per copy) and the copy the gizmos sit
     * on. The copies share the volume ids, so the selection's mesh box spans them all; they differ only by their offsets,
     * which gives back one copy's box. The live resize and turn then move only the box and rings, as with [boxOverride].
     */
    @Volatile var buildCopies: Pair<FloatArray, Int>? = null
    /** Paint shop: only the selected copies are drawn (objects, paint, shadows); the plates stay. */
    var solo = false
    /** Build workspace: the build object (selection ids -1000 - volume, see Engine.setBuildObject) and the others per [buildOthers]. */
    @Volatile var buildSolo = false
    /**
     * Build workspace (Assemble space): the build object's box (x0, y0, z0, x1, y1, z1, its shown copies). Beds, plate
     * surfaces and badges give way to a floor grid around it, and [printerGhost] draws the printer's volume
     * (bed outline up to [printerHeight]) centred under it for scale.
     */
    @Volatile var buildFocus: FloatArray? = null
    @Volatile var printerGhost = true
    @Volatile var printerHeight = 0f
    /** Build workspace: the plate's other objects 0 ghosted (no shadows, picks or selection), 1 solid, 2 hidden. */
    var buildOthers = 0
    /** Paint shop: filaments drawn grey (bit i = 0-based filament i). */
    var hiddenFilaments = 0
    /** A box to fit the camera to (current angles) once the surface has its size: the paint shop's entry framing. */
    var fitPending: Pair<app.orcaandroid.core.Vec3, app.orcaandroid.core.Vec3>? = null
    /** Live offset of the selected copies while they are dragged. */
    var dragOffset = floatArrayOf(0f, 0f, 0f)
        set(v) {
            field = v
            if (v[0] == 0f && v[1] == 0f) dragTower = -1
        }
    /** Live resize: the selection is drawn scaled by this (x, y, z) about [resizeAnchor] (its box's bottom centre). */
    var resizeScale = floatArrayOf(1f, 1f, 1f)
    var resizeAnchor = floatArrayOf(0f, 0f, 0f)
    /** Resize mode: the scale gizmo's handles ([ScaleGizmo]) on the selection box; [gizmoAxes] false shows only the corners. */
    var gizmo = false
    var gizmoAxes = true
    /** The handle being dragged: only it shows meanwhile, moved with the scale. */
    var gizmoGrab: ScaleGizmo.Handle? = null
    /** Half the side of a handle square, px. */
    var handlePx = 14f
    /** The lift dot ([ZRail.handle]) shows above the selection box; [liftGrab] while it is dragged (drawn bigger). */
    var liftHandle = false
    var liftGrab = false
    /** Rotate mode: the rotate gizmo's rings ([RotateGizmo]) round the selection box; [ringAxes] the rings shown (X, Y, Z). */
    var rotateGizmo = false
    var ringAxes = booleanArrayOf(true, true, true)
    /** The ring being dragged (0 X, 1 Y, 2 Z) or -1: only it shows meanwhile, with spokes from [rotateFrom] to its turn. */
    var rotateAxis = -1
    var rotateFrom: app.orcaandroid.core.Vec3? = null
    /** Live rotate: the selection is drawn turned by this row-major 3x3 about [rotatePivot] (its box's centre); null = none. */
    var rotateMatrix: FloatArray? = null
    var rotatePivot = floatArrayOf(0f, 0f, 0f)
    /** The snap step in force on the dragged ring (0 free, [RotateGizmo.FINE_STEP] or [RotateGizmo.COARSE_STEP]): its marks show bolder. */
    var rotateStep = 0f
    /** Screen density (px per dp), for the rotate gizmo's tick lengths. */
    var density = 1f
    /** Plate whose prime tower (selection id -2 - plate) is being dragged, or -1: it takes the highlight and [dragOffset]. */
    var dragTower = -1
    /** Also false while the toolpaths are away for a slice: the models show meanwhile. */
    var showPreview = false
        get() = field && !toolpathsAway
    var previewOrigin = floatArrayOf(0f, 0f)
    var previewStyle = PreviewStyle()
    var previewRange = PreviewRange()
    /** Measurement points (world), drawn as markers and a connecting line. */
    var measurePoints: List<FloatArray> = emptyList()
    /** The measure line's lock: B's foot on the locked line through A (x, y, z) and the lock colour (r, g, b), or null (no lock). */
    var measureLock: FloatArray? = null
    /** Sculpt brush ring: centre x, y, z, surface normal x, y, z, radius (world mm), or null. */
    var brushCursor: FloatArray? = null
    /** Height of the cut plane preview for the selected object's bounds (x0,y0,x1,y1,z), or null. */
    var cutPlane: FloatArray? = null
    /** Regions view: crease line segments (x, y, z per end, world), drawn over the model with depth test. */
    var creaseLines: FloatArray? = null
    /** Measure tool, while aiming: what the snap caught (x, y, z per end, world) and its colour (r, g, b). */
    var snapLines: FloatArray? = null
    var snapColor = floatArrayOf(0.3f, 0.85f, 0.35f)
    /** Build workspace body drag: the edges the moved shapes stick to (x, y, z per end, world), amber over everything. */
    var dragGuides: FloatArray? = null
    /** A locked move's axis line (one segment) and the axis (0 X, 1 Y, 2 Z) for its colour; null = a free move. */
    var axisGuide: Pair<FloatArray, Int>? = null
    /**
     * Measure loupe (E3): aim x, y and the inset square (left, top, size; view px) that a 2nd render of the scene fills,
     * the same camera magnified [LOUPE_ZOOM] times around the aim, so it stays sharp at any zoom. Null = off.
     */
    var loupe: FloatArray? = null
    /** Drawing the loupe: passes that use the whole view (shadow map, selection outline) are left out. */
    private var loupePass = false
    /** Check mesh problem spots: x, y, z, kind (5 thin wall, 6 open edge, 7 self-intersection, 8 sharp edge) per marker. */
    var meshMarkers: FloatArray? = null
    /** How far the checked copy has moved since [meshMarkers] were found. */
    var meshMarkerShift = floatArrayOf(0f, 0f, 0f)
    /** Cut tool: the plane as a disc (centre xyz, in-plane radius vectors u xyz and v xyz), drawn depth-tested; null = none. */
    var cutDisc: FloatArray? = null
    /** Brim ears tool: centre x, y, radius and 1 (holds) or 0 (touches nothing) per ear; null = none. */
    var brimEars: FloatArray? = null
    /** Cut tool: the plane (nx, ny, nz, d) the selected object shows as a red line on its surface; null = off. */
    var cutBand: FloatArray? = null
    /** Cut tool: tilt rings (X and Y only) round this centre xyz, radius of the plane disc; null = none. */
    var cutRings: FloatArray? = null
    /** Cut tool: the plane is being placed (a drag in the view, or the panel's slider): the copy shows x-ray. */
    var cutXray = false
    /** Cut tool: the panel's slider is held (x-ray as [cutXray]). */
    var cutXrayPanel = false

    /** Section view plane (nx, ny, nz, d): world points with n . p > d are cut away; null = off. */
    var section: FloatArray? = null
    var filamentColors: List<FloatArray> = emptyList()
    /** The surface look per filament slot (Prepare's model shader); missing slots are [FilamentMaterial.BASIC]. */
    var filamentMaterials: List<FilamentMaterial> = emptyList()
    /** Plates known to the view; 0 until the first bed arrives (then the camera frames plate 1). */
    var plateOriginsCount = 0
    /** The shadow under objects (Prepare). */
    var contactShadows = true
    /** Set per frame: the lit mesh pass samples the real shadow map (a depth map was rendered this frame or before, and shadows are on). */
    private var useRealShadow = false
    /** Real shadow look (Layout lab): darkness 0-1, penumbra and depth bias in mm. */
    var shadowStrength = 0.5f
    var shadowSoftMm = 6f
    var shadowBiasMm = 2f
    /** Key light of the models (layout lab): azimuth about the plate from +X and elevation above the bed in degrees, strength 1 = as designed. */
    var keyAzimuth = -57.5f
    var keyElevation = 49f
    var keyStrength = 1f
    /** Preview toolpaths' camera light share (PATH_FS uCamLight, 0-1); 0 = the fixed studio light. */
    var cameraLight = 0f
    /** Realistic render mode: physically based shading of the parts with a studio environment (MESH_FS uRealistic). */
    var realistic = false

    /** Layout lab "HD plate": a dark plate with upstream's bed-type decals, solid from above, see-through from below. */
    var plateSurface = false
    /** Opacity of the HD plate (Layout lab slider), 0.1-1. */
    var plateAlpha = 1f
    /** Opacity of the HD plate seen from below (Layout lab slider), 0-1; 0 skips the underside. */
    var plateUnderAlpha = 0f
    /** Per plate (index = plate), set with [plateSurface]. */
    var plateLooks: List<PlateLook> = emptyList()
    /** Decal art by asset name (UI thread callback, called on the GL thread); null = not found. */
    var decalLoader: ((String) -> android.graphics.Bitmap?)? = null
    private val decalTex = HashMap<String, Int>()
    /** Layer lines on the models (MESH_FS uLayers): first layer height and layer height in mm; layer height 0 = off. */
    var layerLines = floatArrayOf(0f, 0f)
    /** Support painting's "Highlight overhangs": > 0 tints the selected parts' faces overhanging by more than this many degrees. */
    var overhangHighlight = 0f
    /** The quick settings' "Show overhangs": [overhangHighlight] tints every part, not only the selection, and skips faces on the bed. */
    var overhangAll = false
    /** View > Wireframe: the triangle edges of every part. */
    var wireAll = false
    private val keyDir get() = Math.toRadians(keyElevation.toDouble()).let { el ->
        Math.toRadians(keyAzimuth.toDouble()).let { az ->
            floatArrayOf((Math.cos(el) * Math.cos(az)).toFloat(), (Math.cos(el) * Math.sin(az)).toFloat(), Math.sin(el).toFloat())
        }
    }

    /** How the selection shows ([SelectionStyle] bits) and the outline width in px. */
    var selectionStyle = SelectionStyle.DEFAULT
    var outlinePx = 6f
    /** Bounds (x0, y0, z0, x1, y1, z1) of each selection id's parts in the scene mesh, for the bounding box. */
    @Volatile private var copyBounds: Map<Int, FloatArray> = emptyMap()

    /** Preview supersampling ([Supersample]). */
    var supersample = Supersample.STILL
    private val supersampler = Supersampler()
    /** Samples per view pixel each way in this frame (1 unless supersampled): px sizes (lines, points) scale by it. */
    private var pxScale = 1f
    /** The last frame's view-projection and when it last changed, for "the camera stopped". */
    private val lastMvp = FloatArray(16)
    private var movedAt = 0L
    /** What the supersampled frame in the target shows ([superKey]) and when it was drawn: an unchanged view only re-averages it. */
    private var superShown: List<Any?>? = null
    private var superAt = 0L
    /** Temporal supersampling when still (the 2x target is its fallback): what the sum shows, its frames, the next jitter. */
    private val accumulator = Accumulator()
    private var accumShown: List<Any?>? = null
    private var accumFrames = 0
    private var jitterIndex = 0
    /**
     * The path shader's view-pixel regimes go by uPxScale * this: while accumulating the samples' tent filter holds finer
     * patterns, so the layer profile and wave stay down to a smaller size (MCP view_set "regime" while tuning).
     */
    @Volatile var accumRegime = ACCUM_REGIME
    private var regimeScale = 1f
    /** False while the still frame is still being refined (the MCP screenshot waits for it). */
    @Volatile var settled = true
        private set

    private val effects = SceneEffects()
    private val selection = SelectionOverlay()
    /** Set by the view from the screen configuration (read on the GL thread, so volatile). */
    @Volatile var deviceLandscape = false
    private var frameLandscape = false
    private var viewW = 1
    private var viewH = 1
    /** x0, y0, x1, y1 of the scene mesh (null = empty) and a counter of its uploads, for the shadow. */
    private var meshBounds: FloatArray? = null
    /** The translucent pass finds something in the scene mesh; without, it would run over every triangle to draw none. */
    private var meshTranslucent = false
    /** The filaments in the scene mesh and in the paint ([MeshFacts.filaments]); the paint's once they are asked for. */
    private var meshFilaments = 0
    private var paintFilaments: Int? = null
    private var meshVersion = 0
    private var previewVersion = 0

    private var pendingMesh: FloatData? = null
    private var pendingEngineMesh = -1
    /** The engine's scene mesh version in [meshVbo]. */
    private var engineMesh = -1
    private val pendingPatches = ArrayList<app.orcaandroid.core.MeshPatch>()
    private var pendingPaint: FloatData? = null
    private var pendingPreview: PreviewData? = null
    private var previewNoMemory: ((PreviewProblem) -> Unit)? = null
    /** The most the toolpaths of all plates may take on the GPU, in bytes ([PreviewData.graphicsLimit]). */
    @Volatile var graphicsLimit = Long.MAX_VALUE
    /** What the selected plate's toolpaths take of it now. */
    private var previewBytes = 0L
    /** Another plate's toolpaths were left out for [graphicsLimit]: they are tried again after the next [setPreview]. */
    private var extrasSkipped = false
    /** The device's memory in bytes, for [PreviewData.leaveForSlice]. */
    @Volatile var deviceRam = Long.MAX_VALUE
    /** A slice runs, also one in the background. */
    var sliceRuns = false
    /** The toolpaths of all plates are off the GPU until the slice ends, to leave it the memory. */
    private var toolpathsAway = false
    /** The selected plate's toolpaths, uploaded again when they come back. */
    private var selectedPreview: PreviewData? = null
    private var bedDirty = true

    private var meshVbo = 0; private var meshCount = 0
    private var paintVbo = 0; private var paintCount = 0
    /** The OpenSCAD design as a see-through ghost on the plate (type 98, translucent pass). */
    private var ghostVbo = 0; private var ghostCount = 0
    private var pendingGhost: FloatData? = null
    private var extrVbo = 0; private var extrCount = 0
    private var travelVbo = 0; private var travelCount = 0
    private var markerVbo = 0; private var markerCount = 0
    /** GL buffers of one [PreviewExtra]: extrusions, travels, markers. */
    private class ExtraSlot(val data: PreviewData, val vbos: IntArray, val counts: IntArray, var origin: FloatArray, var range: Pair<Float, Float>)
    private val extraSlots = ArrayList<ExtraSlot>()
    private var extrasWanted: List<PreviewExtra> = emptyList()
    private var extrasDirty = false
    private var extraVersion = 0
    private var bedVbo = 0; private var bedCount = 0
    /** The hatched no-go and nozzle areas of one plate, built with the bed; [bedMarkLetters] vertices at the end are letters. */
    private var bedMarkVbo = 0; private var bedMarkCount = 0; private var bedMarkLetters = 0
    /** The grid's quad: the bed outline's box, plate-local (x0, y0, x1, y1). */
    private var gridRect: FloatArray? = null
    private var boxVbo = 0; private var boxIbo = 0; private var boxIndexCount = 0; private var boxOutsideCount = 0
    private var scratchVbo = 0
    // Crease lines and mesh markers are set once per check, so they live in their own VBOs (re-uploaded only when the array changes).
    private var creaseVbo = 0
    private var creaseUp: FloatArray? = null
    private var markerPtsVbo = 0
    private var markerPtsUp: FloatArray? = null
    /** Plate badges: icons per plate (top down, right of the plate; empty = numbers only), atlas, quads. */
    private var badgeIcons: List<PlateBadge> = emptyList()
    private var atlas: BadgeAtlas? = null
    private var pendingAtlas: BadgeAtlas? = null
    private var atlasTex = 0
    private var badgeVbo = 0; private var badgeCount = 0
    private var badgesDirty = true
    private var badgesActive = -1
    /** Tap targets of the badges, replaced on the GL thread and read on the UI thread. */
    @Volatile private var badgeRects: List<BadgeRect> = emptyList()

    private var meshProgram = 0
    private var lineProgram = 0
    private var wideLineProgram = 0
    private var pathProgram = 0
    // PATH_FS without the section cut's discard, drawn while the cut is off: any discard turns the early depth test off.
    private var pathProgramNoCut = 0
    private var pointProgram = 0
    private var badgeProgram = 0
    private var gridProgram = 0
    private var plateProgram = 0
    private var bedModelProgram = 0
    private var bedTexProgram = 0
    private var decalProgram = 0
    private val mvp = FloatArray(16)

    /** The printer's bed model (STL, see [BedModel]); null = the plain plate. Parsed once per file, uploaded on the GL thread. */
    private var bedModelFile: java.io.File? = null
    private class BedModelGl(val vbo: Int, val count: Int)
    private val bedModels = HashMap<String, BedModelGl?>()

    /** Draws [file] (or nothing) under the plates. */
    fun setBedModel(file: java.io.File?) { bedModelFile = file }

    /** The vendor's bed texture ([BedTexture]); null = none. The bitmap is kept for re-upload after a GL context loss. GL thread only. */
    private var bedTexBitmap: android.graphics.Bitmap? = null
    private var bedTexId = 0
    private var bedTexDirty = false

    /** Draws [bmp] (rasterised off the GL thread, ARGB premultiplied) over the printable area; null = the plain plate. Frees the previous texture. */
    fun setBedTexture(bmp: android.graphics.Bitmap?) {
        if (bedTexId != 0) { glDeleteTextures(1, intArrayOf(bedTexId), 0); bedTexId = 0 }
        if (bmp !== bedTexBitmap) bedTexBitmap?.recycle()
        bedTexBitmap = bmp
        bedTexDirty = bmp != null
    }

    private fun bedTexture(): Int {
        val bmp = bedTexBitmap?.takeIf { !it.isRecycled } ?: return 0
        if (bedTexDirty) {
            bedTexDirty = false
            val t = IntArray(1)
            glGenTextures(1, t, 0)
            glBindTexture(GL_TEXTURE_2D, t[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
            glGenerateMipmap(GL_TEXTURE_2D)
            bedTexId = t[0]
        }
        return bedTexId
    }

    /** How the bed model is coloured (debug knob, temporary). */
    var bedLook = BedLook.DARK
    /** Per plate (index = plate): what the HD plate and the sheet of the bed model look like; empty = the flat dark plate. */
    var bedSurfaces: List<BedSurface> = emptyList()
    /** [BedLookShaders]' programs (model, plate, art, decal), compiled on first use; 0 = not yet. */
    private val lookPrograms = IntArray(4)

    private fun lookProgram(i: Int): Int {
        if (lookPrograms[i] == 0) lookPrograms[i] = when (i) {
            LOOK_MODEL -> program(BedLookShaders.MODEL_VS, BedLookShaders.MODEL_FS)
            LOOK_PLATE -> program(Shaders.GRID_VS, BedLookShaders.PLATE_FS)
            LOOK_ART -> program(Shaders.GRID_VS, BedLookShaders.ART_FS)
            else -> program(Shaders.DECAL_VS, BedLookShaders.DECAL_FS)
        }
        return lookPrograms[i]
    }

    /** A plate just added has no surface of its own yet: it borrows the last one. */
    private fun surfaceOf(plate: Int): BedSurface? = bedSurfaces.getOrNull(plate) ?: bedSurfaces.lastOrNull()

    private fun setSurface(program: Int, s: BedSurface) {
        glUniform3fv(loc(program, "uBase"), 1, s.color, 0)
        glUniform4fv(loc(program, "uGrain"), 1, s.grain, 0)
    }

    private fun setInk(program: Int, s: BedSurface, alpha: Float) {
        glUniform3fv(loc(program, "uBase"), 1, s.color, 0)
        glUniform3fv(loc(program, "uInk"), 1, s.ink, 0)
        glUniform1f(loc(program, "uAlpha"), alpha * s.art)
    }

    private fun bedModelGl(file: java.io.File): BedModelGl? =
        if (bedModels.containsKey(file.path)) bedModels[file.path] else loadBedModel(file).also { bedModels[file.path] = it }

    private fun loadBedModel(file: java.io.File): BedModelGl? {
        val data = runCatching { BedModel.parseStl(file.readBytes()) }.getOrDefault(FloatArray(0))
        if (data.isEmpty()) return null
        val id = IntArray(1)
        glGenBuffers(1, id, 0)
        glBindBuffer(GL_ARRAY_BUFFER, id[0])
        glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STATIC_DRAW)
        return BedModelGl(id[0], data.size / 6)
    }

    /** The bed model under every plate: upstream's placement (translation only), opaque, written to the depth buffer. */
    private fun drawBedModel() {
        val file = bedModelFile ?: return
        val b = bedOutline
        if (b.size < 6 || buildSolo) return
        val m = bedModelGl(file) ?: return
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in 0 until b.size / 2) { x0 = minOf(x0, b[i * 2]); x1 = maxOf(x1, b[i * 2]); y0 = minOf(y0, b[i * 2 + 1]); y1 = maxOf(y1, b[i * 2 + 1]) }
        // bed_shape[2] is the third outline point.
        val off = BedModel.offset(file.name, x0, y0, x1, y1, b[4], b[5])
        val rect = gridRect
        val looked = bedSurfaces.isNotEmpty() && rect != null
        val p = if (looked) lookProgram(LOOK_MODEL) else bedModelProgram
        glUseProgram(p)
        glUniformMatrix4fv(loc(p, "uMvp"), 1, false, mvp, 0)
        val bl = bedLook.body
        glUniform3f(loc(p, "uColor"), bl[0], bl[1], bl[2])
        glUniform1f(loc(p, "uContrast"), bl[3])
        glUniform1f(loc(p, "uRim"), bl[4])
        if (looked) {
            glUniform4fv(loc(p, "uRect"), 1, rect, 0)
            glUniform1f(loc(p, "uPxScale"), pxScale)
            glUniform2f(loc(p, "uPlace"), off[0], off[1])
        } else glUniform1f(loc(p, "uAlpha"), bl[5])
        val blend = !looked && bl[5] < 1f
        if (blend) { glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA) }
        glBindBuffer(GL_ARRAY_BUFFER, m.vbo)
        glEnableVertexAttribArray(0); glEnableVertexAttribArray(1)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12)
        plateOrigins.forEachIndexed { i, (ox, oy) ->
            if (looked) surfaceOf(i)?.let { setSurface(p, it) }
            glUniform3f(loc(p, "uOffset"), ox + off[0], oy + off[1], off[2])
            glDrawArrays(GL_TRIANGLES, 0, m.count)
        }
        glDisableVertexAttribArray(0); glDisableVertexAttribArray(1)
        if (blend) glDisable(GL_BLEND)
    }

    fun setBed(outline: FloatArray, origins: List<Pair<Float, Float>>, exclude: FloatArray = FloatArray(0), unreached: List<List<List<Float>>> = emptyList(),
               wrapping: FloatArray = FloatArray(0)) {
        // A different bed shape (another printer preset): the camera target would stay at the old bed centre, so reframe.
        val reshaped = bedOutline.size >= 4 && outline.size >= 4 && !bedOutline.contentEquals(outline)
        bedOutline = outline
        bedExclude = exclude
        bedWrapping = wrapping
        bedClip = BedShape.clipPolygon(outline)
        nozzleUnreached = unreached
        plateOrigins = origins.ifEmpty { listOf(0f to 0f) }
        if (outline.size >= 4) {
            val xs = outline.filterIndexed { i, _ -> i % 2 == 0 }
            val ys = outline.filterIndexed { i, _ -> i % 2 == 1 }
            camera.setScene(xs.min() + plateOrigins.minOf { it.first }, ys.min() + plateOrigins.minOf { it.second },
                xs.max() + plateOrigins.maxOf { it.first }, ys.max() + plateOrigins.maxOf { it.second })
        }
        bedDirty = true
        badgesDirty = true
        if (reshaped) lastFrame.let { frame(it?.first ?: activePlate, it?.second ?: false) }  // no lastFrame: the camera was restored
        else if (framePending && outline.size >= 4) { framePending = false; lastFrame?.let { (index, top) -> frame(index, top) } }
    }

    /** The badge art and which icons each plate shows (GL thread). */
    fun setBadges(atlas: BadgeAtlas, icons: List<PlateBadge>) {
        if (atlas !== this.atlas) pendingAtlas = atlas
        badgeIcons = icons
        badgesDirty = true
    }

    /** The plate badge under screen point (x, y), or null. */
    fun badgeAt(x: Float, y: Float): Pair<Int, PlateBadge>? {
        if (buildSolo) return null
        val p = camera.rayOnPlane(x, y) ?: return null
        return badgeRects.firstOrNull { p.x in it.x0..it.x1 && p.y in it.y0..it.y1 }?.let { it.plate to it.badge }
    }

    /** [version]: the engine's scene mesh version of [data] (live sculpt patches apply to that one only). */
    fun setMesh(data: FloatData?, version: Int = -1) {
        pendingMesh = data ?: FloatData(FloatData.directFloats(0), 8); pendingEngineMesh = version
        sceneMesh = pendingMesh
    }
    /** The latest scene mesh (read-only for off-thread analysis, e.g. [HoleFinder]); sculpt patches aren't in it. */
    @Volatile var sceneMesh: FloatData? = null
        private set
    /** Live sculpt: changed triangles, copied into the scene buffer once the mesh they belong to is in it. */
    fun applyPatch(patch: app.orcaandroid.core.MeshPatch) { if (pendingPatches.size < 256) pendingPatches += patch }
    fun setGhost(data: FloatData?) { pendingGhost = data ?: FloatData(FloatData.directFloats(0), 8) }
    fun setPaint(data: FloatData?) {
        pendingPaint = data ?: FloatData(FloatData.directFloats(0), 8)
        paintMesh = pendingPaint
    }
    /** The latest paint mesh, for the upload after a lost GL context. */
    private var paintMesh: FloatData? = null
    /** The selected plate's toolpaths; [onNoMemory] as in [PreviewExtra]. */
    fun setPreview(data: PreviewData?, onNoMemory: ((PreviewProblem) -> Unit)? = null) {
        pendingPreview = data
        selectedPreview = data
        previewNoMemory = onNoMemory
        // Also without new data: a new slice runs meanwhile and needs the memory. [upload] does it, where the GL context is current.
        previewStale = true
        if (data == null) { extrCount = 0; travelCount = 0; markerCount = 0 }
    }
    /** The preview buffers hold toolpaths that are no longer shown: their storage is freed before anything else is uploaded. */
    private var previewStale = false

    /** The other sliced plates drawn whole beside the selected one (buffers are reused for unchanged data). */
    fun setPreviewExtras(list: List<PreviewExtra>) { extrasWanted = list; extrasDirty = true }
    /** Tries the other plates that had no room again, once the selected one's toolpaths are gone for good. Not while a slice runs: it needs the memory. */
    fun retrySkippedExtras() { if (extrasSkipped) extrasDirty = true }

    /** The plate under screen point (x, y), or null. */
    fun plateAt(x: Float, y: Float): Int? {
        // The Build workspace has no plates: taps and the measure tool's bed pick see the floor instead.
        if (buildSolo) return null
        if (bedOutline.size < 4) return null
        val p = camera.rayOnPlane(x, y) ?: return null
        return plateOrigins.indexOfFirst { (ox, oy) -> BedShape.onBed(bedOutline, p.x - ox, p.y - oy) }
            .takeIf { it >= 0 }
    }

    /** Whether plate [index]'s centre is on screen (then making it active leaves the camera alone). */
    fun plateInView(index: Int): Boolean {
        if (bedOutline.size < 4 || index !in plateOrigins.indices) return false
        val xs = bedOutline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = bedOutline.filterIndexed { i, _ -> i % 2 == 1 }
        val (ox, oy) = plateOrigins[index]
        val (w, h) = camera.viewportSize()
        val (px, py) = camera.project(app.orcaandroid.core.Vec3(ox + (xs.min() + xs.max()) / 2, oy + (ys.min() + ys.max()) / 2, 0f)) ?: return false
        return px in 0f..w.toFloat() && py in 0f..h.toFloat()
    }

    /** Each plate's bed box (x0, y0, x1, y1); one unbounded box while no bed is known. */
    private fun bedRects(): List<FloatArray> {
        if (bedOutline.size < 4 || buildSolo) return listOf(floatArrayOf(-1e9f, -1e9f, 1e9f, 1e9f))
        val xs = bedOutline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = bedOutline.filterIndexed { i, _ -> i % 2 == 1 }
        return plateOrigins.map { (ox, oy) -> floatArrayOf(xs.min() + ox, ys.min() + oy, xs.max() + ox, ys.max() + oy) }
    }

    /** Frames plate [index] (or all plates for -1). */
    private var lastFrame: Pair<Int, Boolean>? = null
    private var framePending = false

    fun frame(index: Int, top: Boolean = false) {
        lastFrame = index to top
        // No bed yet (a new view): the framing waits for it.
        if (bedOutline.size < 4) { framePending = true; return }
        val xs = bedOutline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = bedOutline.filterIndexed { i, _ -> i % 2 == 1 }
        val origins = if (index in plateOrigins.indices) listOf(plateOrigins[index]) else plateOrigins
        camera.frame(xs.min() + origins.minOf { it.first }, ys.min() + origins.minOf { it.second },
            xs.max() + origins.maxOf { it.first }, ys.max() + origins.maxOf { it.second }, top, SCALE_FLOOR)
        // The floor now refers to this height (as after a rotation), not to the tallest view before it.
        if (viewH > 1) maxViewH = viewH
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        tegra = glGetString(GL_RENDERER)?.contains("Tegra") == true
        drawnSinceWait = 0
        gpuTimer.newContext()
        glEnable(GL_DEPTH_TEST)
        meshProgram = program(Shaders.MESH_VS, Shaders.MESH_FS)
        lineProgram = program(Shaders.LINE_VS, Shaders.LINE_FS)
        wideLineProgram = program(Shaders.WIDE_LINE_VS, Shaders.WIDE_LINE_FS)
        pathProgram = program(Shaders.PATH_VS, Shaders.PATH_FS)
        pathProgramNoCut = program(Shaders.PATH_VS, Shaders.PATH_FS.replace(Shaders.PATH_SECTION_DISCARD, "").also { check(it != Shaders.PATH_FS) })
        pointProgram = program(Shaders.POINT_VS, Shaders.POINT_FS)
        badgeProgram = program(Shaders.BADGE_VS, Shaders.BADGE_FS)
        gridProgram = program(Shaders.GRID_VS, Shaders.GRID_FS)
        plateProgram = program(Shaders.GRID_VS, Shaders.PLATE_FS)
        bedModelProgram = program(Shaders.BEDMODEL_VS, Shaders.BEDMODEL_FS)
        bedModels.clear()
        lookPrograms.fill(0)
        bedTexProgram = program(Shaders.GRID_VS, Shaders.BEDTEX_FS)
        // The old GL objects died with the context: upload the kept bitmap again on the next draw.
        bedTexId = 0
        bedTexDirty = bedTexBitmap != null
        decalProgram = program(Shaders.DECAL_VS, Shaders.DECAL_FS)
        decalTex.clear()
        val ids = IntArray(14)
        glGenBuffers(14, ids, 0)
        creaseVbo = ids[11]; creaseUp = null
        markerPtsVbo = ids[12]; markerPtsUp = null
        ghostVbo = ids[9]; ghostCount = 0
        badgeVbo = ids[10]; bedMarkVbo = ids[13]
        val tex = IntArray(1)
        glGenTextures(1, tex, 0)
        atlasTex = tex[0]
        if (pendingAtlas == null) pendingAtlas = atlas
        badgesDirty = true
        meshVbo = ids[0]; paintVbo = ids[1]; extrVbo = ids[2]; travelVbo = ids[3]; markerVbo = ids[4]
        bedVbo = ids[5]; boxVbo = ids[6]; boxIbo = ids[7]; scratchVbo = ids[8]
        uploadBox()
        effects.create { vs, fs -> program(vs, fs) }
        selection.create { vs, fs -> program(vs, fs) }
        supersampler.create { vs, fs -> program(vs, fs) }
        accumulator.create { vs, fs -> program(vs, fs) }
        superShown = null; accumShown = null
        // A new EGL context lost all buffers. The host sends nothing again, so what it sent last is uploaded once more (not
        // the ghost and the live sculpt patches: the next edit brings those).
        bedDirty = true
        if (pendingMesh == null) pendingMesh = sceneMesh
        if (pendingPaint == null) pendingPaint = paintMesh
        pendingPreview = selectedPreview
        // Also a new activity's renderer: the last one may have gone while its toolpaths were away.
        PreviewData.awayForSlice.value = toolpathsAway
        meshCount = 0; paintCount = 0; extrCount = 0; travelCount = 0; markerCount = 0
        previewBytes = 0
        extraSlots.clear(); extrasDirty = true
    }

    private var maxViewH = 0

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        glViewport(0, 0, width, height)
        // Resizing the surface (pulling the panel handle) keeps the camera (user, 2026-10-15); only the first layout and a
        // rotation re-frame, since the framing depends on the aspect ratio.
        // The device orientation decides, not the surface's own aspect: a tall panel turns the canvas wide in portrait.
        val reframe = viewW <= 1 || deviceLandscape != frameLandscape
        frameLandscape = deviceLandscape
        viewW = width; viewH = height
        camera.setViewport(width, height)
        // The plate shrinks with the view height down to SCALE_FLOOR of the tallest view since the last reframe, then holds
        // (the view crops instead), so a fully raised panel never shrinks it out of sight.
        maxViewH = if (reframe) height else maxOf(maxViewH, height)
        camera.minScaleHeight = (SCALE_FLOOR * maxViewH).toInt()
        if (reframe) lastFrame?.let { (index, top) -> frame(index, top) }
    }

    /** Frame timing for the MCP perf tool. */
    val frameStats = FrameStats()
    /** Per-pass GPU time for the MCP perf tool (off until perf turns it on). */
    val gpuTimer = GpuTimer()

    override fun onDrawFrame(gl: GL10?) {
        val start = System.nanoTime()
        gpuTimer.beginFrame()
        drawFrame()
        gpuTimer.section("loupe") { drawLoupe() }
        frameStats.record(start, System.nanoTime())
        afterFrame?.invoke()
    }

    /** Called on the GL thread after each frame: the on-demand view asks for the next one while [settled] is false. */
    @Volatile var afterFrame: (() -> Unit)? = null

    private fun drawFrame() {
        if (viewW > 1) fitPending?.let { (lo, hi) -> camera.fit(lo, hi, keepAngles = true); fitPending = null }
        upload()
        camera.viewProjection(mvp)
        val now = System.nanoTime()
        if (!mvp.contentEquals(lastMvp)) { mvp.copyInto(lastMvp); movedAt = now }
        // Preview only: its layer lines are what beats against the pixel grid. "Still" waits a moment, so a finger
        // resting mid-drag doesn't flip the look back and forth.
        val still = showPreview && supersample != Supersample.OFF && now - movedAt > STILL_NS
        val wantSuper = showPreview && when (supersample) {
            Supersample.ALWAYS -> true
            Supersample.STILL -> still
            else -> false
        }
        if (!showPreview) { supersampler.release(); accumulator.release(); superShown = null; accumShown = null }
        if (!still) accumShown = null
        if (still && accumulate(now)) { settled = accumFrames >= ACCUM_FRAMES; return }
        // Only the wait before a still view starts refining is unsettled (the 2x fallback is done in one frame).
        settled = !(showPreview && supersample != Supersample.OFF && !still)
        // The view redraws continuously: while nothing changes, the frame already in the target is averaged again
        // instead of drawing 4 times the pixels. A fresh one now and then covers any state the key misses.
        val key = if (wantSuper) superKey() else null
        if (key != null && key == superShown && now - superAt < SUPER_REFRESH_NS) { gpuTimer.section("2x resolve") { supersampler.end(viewW, viewH) }; return }
        val supered = wantSuper && supersampler.begin(viewW, viewH, SUPERSAMPLE)
        pxScale = if (supered) supersampler.factor.toFloat() else 1f
        drawScene()
        if (supered) { gpuTimer.section("2x resolve") { supersampler.end(viewW, viewH) }; superShown = key; superAt = now } else superShown = null
        pxScale = 1f
    }

    /**
     * The measure loupe over the finished frame: the projection scaled about the aim spot (clip x' = s x + t w, as the
     * jitter in [accumulate]) and drawn into the inset only (viewport + scissor, so its clear stays inside).
     */
    private fun drawLoupe() {
        val l = loupe ?: return
        if (viewW <= 1 || l[4] < 8f) return
        val (ax, ay, size) = Triple(l[0], l[1], l[4])
        val frame = mvp.copyOf()
        val sx = viewW * LOUPE_ZOOM / size
        val sy = viewH * LOUPE_ZOOM / size
        val tx = (viewW / 2f - ax) * 2f * LOUPE_ZOOM / size
        val ty = (ay - viewH / 2f) * 2f * LOUPE_ZOOM / size
        for (c in 0 until 4) {
            val w = mvp[4 * c + 3]
            mvp[4 * c] = mvp[4 * c] * sx + tx * w
            mvp[4 * c + 1] = mvp[4 * c + 1] * sy + ty * w
        }
        val x = l[2].toInt()
        val y = (viewH - l[3] - size).toInt()
        val s = size.toInt()
        glViewport(x, y, s, s)
        glEnable(GL_SCISSOR_TEST)
        glScissor(x, y, s, s)
        loupePass = true
        drawScene()
        loupePass = false
        glDisable(GL_SCISSOR_TEST)
        glViewport(0, 0, viewW, viewH)
        frame.copyInto(mvp)
    }

    /**
     * One step of temporal supersampling on a still Preview: a frame with the projection shifted by a sub-pixel jitter
     * mixed into the sum, until [ACCUM_FRAMES] are in; then the sum is shown as it is, with one more frame now and then
     * (weight 1/[ACCUM_FRAMES], so no restart flashes) for any state [superKey] misses. Any change of the key restarts.
     * False when the GPU can't (the 2x path then draws).
     */
    private fun accumulate(now: Long): Boolean {
        val key = superKey() + accumRegime
        if (key != accumShown) { accumFrames = 0; jitterIndex = 0 }
        if (accumFrames >= ACCUM_FRAMES && now - superAt < SUPER_REFRESH_NS) { gpuTimer.section("accum show") { accumulator.show(viewW, viewH) }; return true }
        if (!accumulator.begin(viewW, viewH)) return false
        // "Always" draws 2x again as soon as the camera moves: keep its target then.
        if (supersample != Supersample.ALWAYS) supersampler.release()
        superShown = null
        val (jx, jy) = Accumulator.jitter(jitterIndex % ACCUM_FRAMES)
        jitterIndex++
        // Clip x += dx * w moves the image by jx px (NDC spans 2 over the view); column-major, row 0/1 += d * row 3.
        val frame = mvp.copyOf()
        val dx = 2f * jx / viewW
        val dy = 2f * jy / viewH
        for (c in 0 until 4) { mvp[4 * c] += dx * mvp[4 * c + 3]; mvp[4 * c + 1] += dy * mvp[4 * c + 3] }
        regimeScale = accumRegime
        drawScene()
        regimeScale = 1f
        frame.copyInto(mvp)
        accumFrames = minOf(accumFrames + 1, ACCUM_FRAMES)
        gpuTimer.section("accum mix") { accumulator.end(viewW, viewH, 1f / accumFrames) }
        accumShown = key; superAt = now
        return true
    }

    /** Everything the Preview frame depends on (data classes compare by value, arrays by identity unless listed). */
    private fun superKey(): List<Any?> = listOf(mvp.toList(), viewW, viewH, previewVersion, previewStyle, previewRange,
        previewOrigin.toList(), extraVersion, section?.toList(), filamentColors, colors, measurePoints.map { it.toList() }, measureLock?.toList(), cutPlane?.toList(), cutDisc?.toList(),
        bedCount, plateOrigins, activePlate, badgeCount, atlas, gridRect?.toList(), cameraLight,
        // The plate's look can arrive after the picture settled (a bed texture still loading, the HD plate switched on).
        plateSurface, plateAlpha, plateUnderAlpha, plateLooks, bedTexBitmap, bedModelFile, bedLook, bedSurfaces,
        bedOutline.contentHashCode(), bedExclude.contentHashCode(), bedWrapping.contentHashCode(), nozzleUnreached)

    private fun drawScene() {
        val bg = colors.background
        glClearColor(bg[0], bg[1], bg[2], 1f)
        gpuTimer.section("clear") { glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT) }
        // The OpenSCAD design on the plate stands alone: the project's objects are hidden meanwhile.
        val models = ghostCount == 0
        val bounds = meshBounds
        val shadow = contactShadows && !showPreview && models && meshCount > 0 && bounds != null
        if (!loupePass) useRealShadow = false
        if (shadow && !loupePass) {
            effects.lightDir = keyDir
            val key = listOf(meshVersion, dragOffset.toList(), resizeScale.toList(), rotateMatrix?.toList(), selectedIds.toList(), dragTower, section?.toList(), keyAzimuth, keyElevation, solo, buildSolo, buildOthers)
            // A dragged copy may leave the footprint: widen it by the drag.
            // A fixed widening for the whole drag: any change of the map area mid-drag rescales the texels and
            // shows as a step ("strobe") in the shadow.
            val dragging = dragOffset[0] != 0f || dragOffset[1] != 0f || dragOffset[2] != 0f
            val dx = if (dragging) 150f else 0f
            val dy = dx
            val area = floatArrayOf(bounds!![0] - dx, bounds[1] - dy, bounds[2] + dx, bounds[3] + dy)
            useRealShadow = false
            gpuTimer.section("shadow map") { effects.renderShadow(area, key, viewW, viewH) { ortho ->
                val frame = mvp.copyOf()
                ortho.copyInto(mvp)
                drawMesh(meshVbo, meshCount, pass = if (effects.isRealShadow) 4 else 3)
                frame.copyInto(mvp)
            } }
            useRealShadow = effects.realShadowReady
            // The shadow pass changed the clear colour.
            glClearColor(bg[0], bg[1], bg[2], 1f)
        }
        // The HD plate top goes under the shadow: drawn after it, an opaque plate hid every shadow on the bed (user 2026-11-08).
        val plateTopFirst = !(buildSolo && !showPreview) && plateSurface && camera.eye().z >= 0f
        if (plateTopFirst) { drawBedModel(); drawPlateSurfaces(plateAlpha) }
        if (shadow) gpuTimer.section("shadow") {
            effects.drawShadow(
                mvp, if (effects.isRealShadow) shadowStrength else SHADOW_STRENGTH, shadowSoftMm, shadowBiasMm, bedRects(),
                if (buildSolo) FloatArray(0) else bedClip, plateOrigins,
            )
        }
        val floor = buildSolo && !showPreview
        if (floor) gpuTimer.section("floor") { drawFloor() } else gpuTimer.section("beds") {
            drawBeds()
            drawBadges()
        }
        if (showPreview) gpuTimer.section("preview") {
            drawExtrusions(extrVbo, extrCount, previewOrigin, previewRange.extrusions, previewStyle.range)
            drawPreviewExtras(previewOrigin, previewRange, travelVbo, travelCount, markerVbo, markerCount)
            for (x in extraSlots) {
                val whole = PreviewRange(0 until x.counts[0], 0 until x.counts[1], 0 until x.counts[2])
                drawExtrusions(x.vbos[0], x.counts[0], x.origin, whole.extrusions, x.range)
                drawPreviewExtras(x.origin, whole, x.vbos[1], x.counts[1], x.vbos[2], x.counts[2])
            }
        } else {
            if (models) gpuTimer.section("mesh") { drawMesh(meshVbo, meshCount, pass = 0) }
            if (models && paintCount > 0) {
                glEnable(GL_POLYGON_OFFSET_FILL)
                glPolygonOffset(-1f, -2f)
                gpuTimer.section("paint") { drawMesh(paintVbo, paintCount, pass = 2) }
                glDisable(GL_POLYGON_OFFSET_FILL)
            }
            if (models) gpuTimer.section("creases+guides") { drawCreases(); drawSnapLines(); drawDragGuides(); drawMeshMarkers() }
            // Modifiers and support blockers/enforcers are drawn translucent on top.
            glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            glDepthMask(false)
            // Realistic mode's clear filaments (premultiplied): far faces first, then the near ones over them.
            val clear = if (models && realistic) clearFilaments(filamentMaterials) else 0
            val clearMesh = clear and meshFilaments != 0
            val clearPaint = clear != 0 && paintCount > 0 &&
                clear and (paintFilaments ?: MeshFacts.paintedFilaments(paintMesh!!).also { paintFilaments = it }) != 0
            if (clearMesh || clearPaint) gpuTimer.section("clear filaments") {
                glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
                glEnable(GL_CULL_FACE)
                glCullFace(GL_FRONT)
                if (clearMesh) drawMesh(meshVbo, meshCount, pass = 7)
                if (clearPaint) drawClearPaint()
                glCullFace(GL_BACK)
                if (clearMesh) drawMesh(meshVbo, meshCount, pass = 7)
                if (clearPaint) drawClearPaint()
                glDisable(GL_CULL_FACE)
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            }
            if (models && meshTranslucent) gpuTimer.section("translucent") { drawMesh(meshVbo, meshCount, pass = 1) }
            if (models && buildSolo && buildOthers == 0) drawMesh(meshVbo, meshCount, pass = 9)
            drawMesh(ghostVbo, ghostCount, pass = 1)
            glDepthMask(true)
            glDisable(GL_BLEND)
            if (models && !loupePass) gpuTimer.section("selection") { drawSelection() }
            if (models && (cutXray || cutXrayPanel) && cutBand != null) drawCutXray()
        }
        // Seen from below the plate is a window: drawn last, over the parts behind it.
        // The first layer's bottom faces lie on z 0 too: pull the window towards the eye so it wins that tie
        // (it strobed in triangles while dragging; user 2026-11-07). Parts sunk below the bed still win by real depth.
        if (!floor && plateSurface && camera.eye().z < 0f && plateUnderAlpha > 0f) {
            glEnable(GL_POLYGON_OFFSET_FILL)
            glPolygonOffset(-2f, -8f)
            drawPlateSurfaces(plateUnderAlpha * plateAlpha)
            glDisable(GL_POLYGON_OFFSET_FILL)
        }
        gpuTimer.section("overlays") { drawOverlays() }
    }

    /** Paint of clear filaments (realistic mode), drawn like the clear parts. */
    private fun drawClearPaint() {
        if (paintCount == 0) return
        glEnable(GL_POLYGON_OFFSET_FILL)
        glPolygonOffset(-1f, -2f)
        drawMesh(paintVbo, paintCount, pass = 7)
        glDisable(GL_POLYGON_OFFSET_FILL)
    }

    // --- Upload --------------------------------------------------------------------------------

    private fun upload() {
        pendingMesh?.let {
            meshCount = uploadFloats(meshVbo, it)
            SceneProblem.shown.value = SceneProblem.of(it, meshCount)
            val facts = MeshFacts.of(it)
            meshBounds = facts.footprint
            copyBounds = facts.copies
            meshTranslucent = facts.translucent
            meshFilaments = facts.filaments
            meshVersion++
            pendingMesh = null
            engineMesh = pendingEngineMesh
        }
        if (pendingPatches.isNotEmpty()) {
            // Older patches are in the new mesh already; newer ones wait for theirs.
            val later = pendingPatches.filter { it.version > engineMesh }
            for (p in pendingPatches) if (p.version == engineMesh) uploadPatch(p)
            pendingPatches.clear()
            pendingPatches += later
        }
        pendingPaint?.let {
            val start = android.os.SystemClock.elapsedRealtime()
            paintCount = uploadFloats(paintVbo, it)
            paintFilaments = null
            pendingPaint = null
            val upload = android.os.SystemClock.elapsedRealtime() - start
            if (upload > 10) android.util.Log.w("OrcaRender", "paint mesh upload $upload ms")
        }
        pendingGhost?.let { ghostCount = uploadFloats(ghostVbo, it); pendingGhost = null }
        val away = sliceRuns && PreviewData.leaveForSlice((selectedPreview?.graphicsBytes ?: 0) + extrasWanted.sumOf { it.data.graphicsBytes }, deviceRam)
        if (away != toolpathsAway) {
            toolpathsAway = away
            PreviewData.awayForSlice.value = away
            if (away) previewStale = true else pendingPreview = selectedPreview
            extrasDirty = true
            android.util.Log.i("OrcaRender", if (away) "toolpaths leave for a slice" else "toolpaths come back after a slice")
        }
        // The old toolpaths go before the new ones come: a big plate's take hundreds of MB, and both at once got the app
        // killed on a 3 GB device.
        if (extrasDirty) dropGoneExtras()
        if (previewStale) {
            if (previewBytes > 0) waitToRelease()
            for (vbo in intArrayOf(extrVbo, travelVbo, markerVbo)) {
                glBindBuffer(GL_ARRAY_BUFFER, vbo)
                glBufferData(GL_ARRAY_BUFFER, 0, null, GL_STATIC_DRAW)
            }
            extrCount = 0; travelCount = 0; markerCount = 0
            previewBytes = 0
            previewStale = false
        }
        // While they are away, both what is pending here and the others wait for the end of the slice.
        pendingPreview?.takeUnless { away }?.let {
            val bytes = it.graphicsBytes
            // Refused before the driver is asked: on a small device it gives the memory, and Android then kills the app.
            var problem = if (bytes > graphicsLimit) PreviewProblem.DEVICE_MEMORY else null
            if (problem == null) {
                // The selected plate goes before the others: they make room and come back below as far as they fit.
                if (extraSlots.isNotEmpty() && bytes + extraSlots.sumOf { x -> x.data.graphicsBytes } > graphicsLimit) {
                    waitToRelease()
                    for (x in extraSlots) glDeleteBuffers(3, x.vbos, 0)
                    extraSlots.clear()
                    extraVersion++
                    extrasDirty = true
                }
                extrCount = uploadExtrusions(extrVbo, it.extrusions)
                if (extrCount == 0 && it.extrusions.count > 0) problem = PreviewProblem.NO_MEMORY
            } else android.util.Log.w("OrcaRender", "toolpaths not shown: $bytes bytes, the limit is $graphicsLimit")
            // Without the toolpaths no travels either: lines on their own look like a broken preview.
            if (problem == null) {
                travelCount = uploadFloats(travelVbo, it.travels)
                markerCount = uploadFloats(markerVbo, it.markers)
                previewBytes = bytes
            } else previewNoMemory?.invoke(problem)
            if (extrasSkipped) extrasDirty = true
            previewVersion++
            pendingPreview = null
        }
        if (extrasDirty && !away) { syncExtras(); extrasDirty = false }
        if (bedDirty) {
            val lines = bedLines()
            glBindBuffer(GL_ARRAY_BUFFER, bedVbo)
            glBufferData(GL_ARRAY_BUFFER, lines.size * 4, floats(lines), GL_STATIC_DRAW)
            bedCount = lines.size / 3
            uploadBedMarks()
            bedDirty = false
        }
        pendingAtlas?.let { a ->
            glBindTexture(GL_TEXTURE_2D, atlasTex)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, a.bitmap, 0)
            glGenerateMipmap(GL_TEXTURE_2D)
            atlas = a
            pendingAtlas = null
            badgesDirty = true
        }
        if (badgesDirty || badgesActive != activePlate) uploadBadges()
    }

    /**
     * Badge quads beside every plate, as on the desktop (PartPlate::calc_vertex_for_icons): the icons
     * down the right side from the top, the plate number at the bottom right. Sizes follow the bed depth.
     */
    private fun uploadBadges() {
        badgesDirty = false
        badgesActive = activePlate
        val a = atlas
        if (a == null || bedOutline.size < 4) { badgeCount = 0; badgeRects = emptyList(); return }
        val xs = bedOutline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = bedOutline.filterIndexed { i, _ -> i % 2 == 1 }
        val depth = ys.max() - ys.min()
        val s = depth * BADGE_SIZE
        val g = depth * BADGE_GAP
        val v = ArrayList<Float>()
        val rects = ArrayList<BadgeRect>()
        fun quad(plate: Int, badge: PlateBadge, cell: Int, x0: Float, y0: Float) {
            val (u0, v0, u1, v1) = a.uv(cell)
            val x1 = x0 + s; val y1 = y0 + s
            // Upright when seen from the front: the cell's top row lies on the far edge.
            v += listOf(x0, y0, 0f, u0, v1, x1, y0, 0f, u1, v1, x1, y1, 0f, u1, v0)
            v += listOf(x0, y0, 0f, u0, v1, x1, y1, 0f, u1, v0, x0, y1, 0f, u0, v0)
            rects += BadgeRect(plate, badge, x0 - g / 2, y0 - g / 2, x1 + g / 2, y1 + g / 2)
        }
        plateOrigins.forEachIndexed { i, (ox, oy) ->
            val x0 = xs.max() + ox + g
            badgeIcons.forEachIndexed { k, b -> quad(i, b, b.ordinal, x0, ys.max() + oy - k * (s + g) - s) }
            if (i < a.plates) quad(i, PlateBadge.NUMBER, BadgeAtlas.numberCell(i, i == activePlate), x0, ys.min() + oy)
        }
        val data = v.toFloatArray()
        glBindBuffer(GL_ARRAY_BUFFER, badgeVbo)
        glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STATIC_DRAW)
        badgeCount = data.size / 5
        badgeRects = rects
    }

    private fun uploadPatch(p: app.orcaandroid.core.MeshPatch) {
        glBindBuffer(GL_ARRAY_BUFFER, meshVbo)
        var at = 0
        for (i in p.firsts.indices) {
            val n = p.counts[i] * 24
            if ((p.firsts[i] + p.counts[i]) * 3 > meshCount) break
            p.data.position(at)
            glBufferSubData(GL_ARRAY_BUFFER, p.firsts[i] * 96, n * 4, p.data)
            at += n
        }
        p.data.position(0)
        meshVersion++
    }

    /**
     * Before toolpaths are released. The Tegra driver doesn't give back storage that the GPU still draws from, whether it goes
     * by glBufferData or glDeleteBuffers: 292 MB stayed through later frames, a pause and a later glFinish, until something
     * else was released. After this wait they went at once.
     */
    private fun waitToRelease() { glFinish(); drawnSinceWait = 0 }

    /** Frees the buffers of the [extraSlots] that are no longer in [extrasWanted], or of all while they are away for a slice. */
    private fun dropGoneExtras() {
        val gone = extraSlots.filter { o -> toolpathsAway || extrasWanted.none { it.data === o.data } }
        if (gone.isEmpty()) return
        waitToRelease()
        for (o in gone) { glDeleteBuffers(3, o.vbos, 0); extraVersion++ }
        extraSlots.removeAll(gone.toSet())
    }

    /** Makes [extraSlots] (after [dropGoneExtras]) match [extrasWanted]: new data is uploaded, a kept one just takes its new origin / range. */
    private fun syncExtras() {
        val keep = ArrayList<ExtraSlot>()
        extrasSkipped = false
        // Kept ones count from the start, also those further down the list.
        var used = previewBytes + extraSlots.sumOf { it.data.graphicsBytes }
        for (e in extrasWanted) {
            val old = extraSlots.firstOrNull { it.data === e.data }
            if (old != null) {
                if (!old.origin.contentEquals(e.origin) || old.range != e.range) extraVersion++
                old.origin = e.origin; old.range = e.range
                keep += old
                continue
            }
            val bytes = e.data.graphicsBytes
            if (used + bytes > graphicsLimit) {
                // No card: it would be about a plate that is not the selected one. Selected, it gets the room.
                extrasSkipped = true
                android.util.Log.w("OrcaRender", "another plate's toolpaths not shown: $used + $bytes bytes, the limit is $graphicsLimit")
                continue
            }
            used += bytes
            val ids = IntArray(3)
            glGenBuffers(3, ids, 0)
            val counts = intArrayOf(uploadExtrusions(ids[0], e.data.extrusions), 0, 0)
            // As for the selected plate: no travels without the toolpaths.
            if (counts[0] == 0 && e.data.extrusions.count > 0) e.onNoMemory?.invoke(PreviewProblem.NO_MEMORY)
            else {
                counts[1] = uploadFloats(ids[1], e.data.travels)
                counts[2] = uploadFloats(ids[2], e.data.markers)
            }
            keep += ExtraSlot(e.data, ids, counts, e.origin, e.range)
            extraVersion++
        }
        extraSlots.clear(); extraSlots.addAll(keep)
    }

    private fun uploadFloats(vbo: Int, data: FloatData): Int {
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        if (data.data.limit() <= UPLOAD_STEP) {
            glBufferData(GL_ARRAY_BUFFER, data.data.limit() * 4, data.data.position(0), GL_STATIC_DRAW)
        } else {
            if (!allocate(data.data.limit() * 4)) {
                android.util.Log.w("OrcaRender", "not shown: no graphics memory for ${data.data.limit() * 4L} bytes")
                return 0
            }
            fillBuffer(data.data)
            android.util.Log.i("OrcaRender", "uploaded: buffer $vbo, ${data.data.limit() * 4L} bytes")
        }
        return data.count
    }

    /**
     * Copies [data] into the bound buffer, in steps: a driver may keep its own copy of what one call hands over until the
     * GPU has taken it, and for a big preview in one call that was hundreds of MB once more. The wait every [UPLOAD_WAIT]
     * floats lets it free those copies.
     */
    private fun fillBuffer(data: FloatBuffer) {
        val n = data.limit()
        for (at in 0 until n step UPLOAD_STEP) {
            val step = minOf(UPLOAD_STEP, n - at)
            writeBuffer(at * 4, step * 4) { to ->
                val part = data.duplicate()
                part.limit(at + step).position(at)
                to.asFloatBuffer().put(part)
            }
            if ((at + step) % UPLOAD_WAIT == 0) glFinish()
        }
    }

    /**
     * Has [fill] write [bytes] bytes of the bound buffer from byte [offset] on. Mapped, because one glBufferSubData, even of
     * 60 bytes, makes the Tegra driver keep a copy of the whole buffer in the heap for as long as the buffer lives.
     * glBufferSubData stays the way out when the driver doesn't map or lost the mapped data ([fill] then runs again).
     */
    private fun writeBuffer(offset: Int, bytes: Int, fill: (ByteBuffer) -> Unit) {
        val to = glMapBufferRange(GL_ARRAY_BUFFER, offset, bytes, GL_MAP_WRITE_BIT or GL_MAP_INVALIDATE_RANGE_BIT) as? ByteBuffer
        if (to != null) {
            fill(to.order(ByteOrder.nativeOrder()))
            if (glUnmapBuffer(GL_ARRAY_BUFFER)) return
        }
        val copy = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        fill(copy)
        glBufferSubData(GL_ARRAY_BUFFER, offset, bytes, copy.position(0))
    }

    /** Storage of [bytes] for the bound buffer; false when the graphics memory is too small: the buffer is then empty and stays usable. */
    private fun allocate(bytes: Int): Boolean {
        // Older errors out of the queue, so the check below only sees this allocation (bounded: a lost context may keep reporting).
        for (i in 0 until 8) if (glGetError() == GL_NO_ERROR) break
        glBufferData(GL_ARRAY_BUFFER, bytes, null, GL_STATIC_DRAW)
        if (glGetError() != GL_OUT_OF_MEMORY) return true
        // Frees the storage and keeps the name: the buffers are made once per surface and the next upload goes into them.
        glBufferData(GL_ARRAY_BUFFER, 0, null, GL_STATIC_DRAW)
        return false
    }

    /**
     * The toolpaths of [data] as [PackedExtrusions] between two far-away dummy records, so the toolpath shader can read each
     * segment's neighbours (previous / next record) from the same buffer to mitre the joints.
     * Returns 0 (nothing to draw) when the graphics memory is too small; [vbo] is then empty but stays usable.
     */
    private fun uploadExtrusions(vbo: Int, data: FloatData): Int {
        val start = android.os.SystemClock.elapsedRealtime()
        val record = PackedExtrusions.BYTES
        val bytes = data.count * record
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        if (!allocate(bytes + 2 * record)) {
            android.util.Log.w("OrcaRender", "toolpaths not shown: no graphics memory for ${data.count} segments ($bytes bytes)")
            return 0
        }
        val far = { to: ByteBuffer -> repeat(record / 4) { to.putFloat(-1e6f) } }
        writeBuffer(0, record, far)
        val packer = PackedExtrusions(data.data)
        val step = UPLOAD_STEP * 4 / record
        for (at in 0 until data.count step step) {
            val n = minOf(step, data.count - at)
            writeBuffer((at + 1) * record, n * record) { packer.pack(at, n, it.asIntBuffer()) }
            if ((at / step + 1) % (UPLOAD_WAIT / UPLOAD_STEP) == 0) glFinish()
        }
        writeBuffer(record + bytes, record, far)
        if (bytes > UPLOAD_STEP * 4) android.util.Log.i("OrcaRender",
            "toolpaths uploaded: buffer $vbo, ${data.count} segments, $bytes bytes, ${android.os.SystemClock.elapsedRealtime() - start} ms")
        return data.count
    }

    /** The bed outline as x,y,z line vertices in plate-local coordinates; sets [gridRect] (the grid is a shader quad). */
    private fun bedLines(): FloatArray {
        val out = ArrayList<Float>()
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) { out += listOf(x0, y0, 0f, x1, y1, 0f) }
        gridRect = null
        if (bedOutline.size >= 6) {
            val xs = bedOutline.filterIndexed { i, _ -> i % 2 == 0 }
            val ys = bedOutline.filterIndexed { i, _ -> i % 2 == 1 }
            gridRect = floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
            val n = bedOutline.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                line(bedOutline[2 * i], bedOutline[2 * i + 1], bedOutline[2 * j], bedOutline[2 * j + 1])
            }
        }
        return out.toFloatArray()
    }

    /**
     * Unit box for instanced toolpaths: 12 shared corners, per vertex (u, side, vertical) + a face (right, up, dir weights).
     * Vertical: 1 the top, -1 the layer's bottom, -2 the bottom of the overlap into the layer below (PATH_VS); the walls
     * have a vertex ring at -1, so only the overlap is pushed back in depth. Faces share corners (the vertex shader runs
     * 12 times a segment, not 4 per face): each triangle ends on a corner carrying its face, read as flat (last vertex).
     */
    private fun uploadBox() {
        // Corner (ring r: 0 top, 1 layer bottom, 2 overlap bottom; k: 0 start/left, 1 start/right, 2 end/right, 3 end/left) = r * 4 + k.
        val us = floatArrayOf(0f, 0f, 1f, 1f)
        val ss = floatArrayOf(-1f, 1f, 1f, -1f)
        val ts = floatArrayOf(1f, -1f, -2f)
        val faceOf = mapOf(0 to floatArrayOf(0f, 1f, 0f), 8 to floatArrayOf(0f, -1f, 0f), 5 to floatArrayOf(1f, 0f, 0f),
            7 to floatArrayOf(-1f, 0f, 0f), 6 to floatArrayOf(0f, 0f, 1f), 4 to floatArrayOf(0f, 0f, -1f))
        val v = ArrayList<Float>()
        for (r in 0..2) for (k in 0..3) {
            v += listOf(us[k], ss[k], ts[r])
            v += (faceOf[r * 4 + k] ?: floatArrayOf(0f, 0f, 0f)).toList()
        }
        val idx = ArrayList<Short>()
        /** Quad a b c d (outward winding) as a fan ending on [f], the corner that carries the face. */
        fun quad(f: Int, vararg q: Int) {
            val i = q.indexOf(f)
            val p = IntArray(4) { q[(i + it) % 4] }
            listOf(p[1], p[2], f, p[2], p[3], f).forEach { idx += it.toShort() }
        }
        quad(0, 0, 3, 2, 1)                                  // top
        quad(8, 9, 10, 11, 8)                                // bottom
        // Layer walls (right, left, end, start), then the overlap walls below them.
        quad(5, 5, 1, 2, 6); quad(7, 7, 3, 0, 4); quad(6, 6, 2, 3, 7); quad(4, 4, 0, 1, 5)
        quad(5, 9, 5, 6, 10); quad(7, 11, 7, 4, 8); quad(6, 10, 6, 7, 11); quad(4, 8, 4, 5, 9)
        // The box winds every face clockwise seen from outside, so GL calls the outside the back face (r340 tested the
        // other way and dropped every top seen from above). drawExtrusions culls front faces: a top or bottom seen from
        // inside the bead never shows (from below, the bead's own top won over its bottom, user r339). The layer walls
        // stay two-sided (they fill the cracks between beads: the orange rim lines at the top of a wall) through a
        // reversed copy. Culling instead of PATH_FS's old gl_FrontFacing discard keeps the early depth test on
        // (NOTES-gl-audit item 5 fix 2). The overlap walls get no reversed copy: pixel-identical without it (look A/B,
        // 4 views) and 36 -> 28 tris a box, preview GPU 44.4 -> 38.8 ms at the default zoom (NOTES item 5 look A/B).
        // Only the right/left layer walls get one: the end/start copies only filled segment joints inside a skin, same
        // colour either way (393 px of 2.5M at 250 mm), 28 -> 24 tris, GPU 33.6 -> 29.9 ms at 1138 mm (NOTES magenta diag).
        boxOutsideCount = idx.size
        val walls = idx.subList(12, 24).toList()
        for (t in walls.indices step 3) idx += listOf(walls[t + 1], walls[t], walls[t + 2])
        boxIndexCount = idx.size
        glBindBuffer(GL_ARRAY_BUFFER, boxVbo)
        glBufferData(GL_ARRAY_BUFFER, v.size * 4, floats(v.toFloatArray()), GL_STATIC_DRAW)
        val ib = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(idx.toShortArray())
        ib.flip()
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, boxIbo)
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, idx.size * 2, ib, GL_STATIC_DRAW)
    }

    // --- Drawing -------------------------------------------------------------------------------

    private fun decalTexture(name: String): Int = decalTex.getOrPut(name) {
        val bmp = decalLoader?.invoke(name) ?: return@getOrPut 0
        val t = IntArray(1)
        glGenTextures(1, t, 0)
        glBindTexture(GL_TEXTURE_2D, t[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
        glGenerateMipmap(GL_TEXTURE_2D)
        bmp.recycle()
        t[0]
    }

    /** The plates' surface quads; [alpha] 1 = solid (top side). Blended, depth-tested, no depth writes. */
    private fun drawPlateSurfaces(alpha: Float) {
        val rect = gridRect ?: return
        val looked = bedSurfaces.isNotEmpty()
        val plate = if (looked) lookProgram(LOOK_PLATE) else plateProgram
        glUseProgram(plate)
        glUniformMatrix4fv(loc(plate, "uMvp"), 1, false, mvp, 0)
        glUniform4fv(loc(plate, "uRect"), 1, rect, 0)
        glUniform1f(loc(plate, "uPxScale"), pxScale)
        glUniform1f(loc(plate, "uAlpha"), alpha)
        setBedClip(plate)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false)
        plateOrigins.forEachIndexed { i, (ox, oy) ->
            if (looked) surfaceOf(i)?.let { setSurface(plate, it) }
            glUniform3f(loc(plate, "uOffset"), ox, oy, 0f)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        }
        val bw = rect[2] - rect[0]
        val bh = rect[3] - rect[1]
        // The vendor's bed texture over the printable area, under the grid; plates with bed-type lettering get that instead.
        val tex = if (buildSolo) 0 else bedTexture()
        if (tex != 0) {
            val art = if (looked) lookProgram(LOOK_ART) else bedTexProgram
            glUseProgram(art)
            glUniformMatrix4fv(loc(art, "uMvp"), 1, false, mvp, 0)
            glUniform4fv(loc(art, "uRect"), 1, rect, 0)
            glUniform1f(loc(art, "uAlpha"), alpha * BedTexture.STRENGTH)
            glUniform1i(loc(art, "uTex"), 0)
            setBedClip(art)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA) // premultiplied
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D, tex)
            plateOrigins.forEachIndexed { i, (ox, oy) ->
                if (plateLooks.getOrNull(i)?.drawnOn(bw) == true) return@forEachIndexed
                if (looked) surfaceOf(i)?.let { setInk(art, it, alpha) }
                glUniform3f(loc(art, "uOffset"), ox, oy, 0f)
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            }
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        }
        // Decals: upstream lays them out for a 256 mm bed (PartPlate::init_bed_type_info) and scales by the bed size.
        if (bw <= PlateLook.MAX_WIDTH) {
            val xr = bw / 256f
            val yr = bh / 256f
            val print = if (looked) lookProgram(LOOK_DECAL) else decalProgram
            glUseProgram(print)
            glUniformMatrix4fv(loc(print, "uMvp"), 1, false, mvp, 0)
            glUniform1f(loc(print, "uAlpha"), alpha)
            glUniform1i(loc(print, "uTex"), 0)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA) // bitmap texels are premultiplied
            glActiveTexture(GL_TEXTURE0)
            plateOrigins.forEachIndexed { i, (ox, oy) ->
                val look = plateLooks.getOrNull(i) ?: return@forEachIndexed
                if (looked) surfaceOf(i)?.let { setInk(print, it, alpha) }
                fun decal(name: String?, x: Float, y: Float, w: Float, h: Float) {
                    val tex = name?.let(::decalTexture) ?: 0
                    if (tex == 0) return
                    glBindTexture(GL_TEXTURE_2D, tex)
                    glUniform4f(loc(print, "uQuad"), ox + rect[0] + x * xr, oy + rect[1] + y * yr, w * xr, h * yr)
                    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
                }
                // Rects as upstream: x, y, w, h in mm from the bed's corner (the bottom strip lies just in front of the bed).
                when (look.left) {
                    "pc_left", "pct_left" -> decal(look.left, 10f, 130f, 10f, 110f)
                    "ep_left" -> decal(look.left, 7.5f, 90f, 12.5f, 150f)
                    "pei_left" -> decal(look.left, 7.5f, 50f, 12.5f, 190f)
                    "pte_left" -> decal(look.left, 10f, 80f, 10f, 160f)
                    "st_left" -> decal(look.left, 9f, 70f, 12.5f, 170f)
                }
                decal(look.bottom, 74f, -10f, 148f, 12f)
            }
        }
        glDepthMask(true)
        glDisable(GL_BLEND)
    }

    /**
     * Build workspace floor: a 10 mm grid on z 0 around the build object (on world 10 mm lines, fading out), and with
     * [printerGhost] the printer's volume centred under the object: bed outline, the same at [printerHeight], verticals.
     */
    private fun drawFloor() {
        val f = buildFocus ?: return
        val mx = (f[0] + f[3]) / 2; val my = (f[1] + f[4]) / 2
        val cx = Math.round(mx / 10f) * 10f; val cy = Math.round(my / 10f) * 10f
        val r = maxOf(FLOOR_MIN_RADIUS, maxOf(f[3] - f[0], f[4] - f[1], f[5] - f[2]) * 3f)
        glUseProgram(gridProgram)
        glUniformMatrix4fv(loc(gridProgram, "uMvp"), 1, false, mvp, 0)
        glUniform4f(loc(gridProgram, "uRect"), cx - r, cy - r, cx + r, cy + r)
        glUniform3fv(loc(gridProgram, "uColor"), 1, colors.grid, 0)
        glUniform1f(loc(gridProgram, "uPxScale"), pxScale)
        glUniform1f(loc(gridProgram, "uFade"), r)
        glUniform1i(loc(gridProgram, "uClipN"), 0)
        glUniform3f(loc(gridProgram, "uOffset"), 0f, 0f, 0f)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        if (printerGhost && bedOutline.size >= 6) {
            val n = bedOutline.size / 2
            val xs = bedOutline.filterIndexed { i, _ -> i % 2 == 0 }
            val ys = bedOutline.filterIndexed { i, _ -> i % 2 == 1 }
            val dx = mx - (xs.min() + xs.max()) / 2; val dy = my - (ys.min() + ys.max()) / 2
            val h = printerHeight
            val pts = ArrayList<Float>(n * 18)
            // Round beds: verticals on 8 of the outline's points, not all of them.
            val step = maxOf(1, n / 8)
            for (i in 0 until n) {
                val j = (i + 1) % n
                val x0 = bedOutline[2 * i] + dx; val y0 = bedOutline[2 * i + 1] + dy
                val x1 = bedOutline[2 * j] + dx; val y1 = bedOutline[2 * j + 1] + dy
                pts += listOf(x0, y0, 0f, x1, y1, 0f)
                if (h > 0f) {
                    pts += listOf(x0, y0, h, x1, y1, h)
                    if (i % step == 0) pts += listOf(x0, y0, 0f, x0, y0, h)
                }
            }
            glUseProgram(lineProgram)
            glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
            glUniform3f(loc(lineProgram, "uOffset"), 0f, 0f, 0f)
            glUniform3fv(loc(lineProgram, "uColor"), 1, colors.activePlate, 0)
            setSection(lineProgram, on = false)
            glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
            glBufferData(GL_ARRAY_BUFFER, pts.size * 4, floats(pts.toFloatArray()), GL_STREAM_DRAW)
            glEnableVertexAttribArray(0)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
            glBlendColor(0f, 0f, 0f, PRINTER_GHOST_ALPHA)
            glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA)
            glLineWidth(1.5f * pxScale)
            glDrawArrays(GL_LINES, 0, pts.size / 3)
            glLineWidth(1f)
            glDisableVertexAttribArray(0)
        }
        glDepthMask(true)
        glDisable(GL_BLEND)
    }

    /** Uploads the clip outline for a program using the grid vertex shader (n = 0 for a rectangular bed). */
    private fun setBedClip(program: Int) {
        glUniform1i(loc(program, "uClipN"), bedClip.size / 2)
        if (bedClip.isNotEmpty()) glUniform2fv(loc(program, "uClip"), bedClip.size / 2, bedClip, 0)
    }

    /**
     * bed_exclude_area as a grey outline with 45 degree hatching (upstream PartPlate::render_exclude_area), and the parts
     * a nozzle of a multi-nozzle printer can't reach (upstream PartPlate::calc_extruder_only_area). With clumping detection
     * on, the printer's wrapping_exclude_area cut to the bed is hatched the same way (upstream fills it grey,
     * PartPlate::render_wrapping_detection_area, on the selected plate only; here on every plate, as arranging avoids it on each).
     */
    private fun uploadBedMarks() {
        val nozzles = BedShape.nozzleMarks(nozzleUnreached)
        val exclude = BedShape.keepOutMarks(bedExclude) + BedShape.wrappingMarks(bedWrapping, bedOutline)
        val seg = exclude + nozzles.hatch + nozzles.letters
        bedMarkCount = seg.size / 2
        bedMarkLetters = nozzles.letters.size / 2
        if (seg.isEmpty()) return
        val pts = FloatArray(bedMarkCount * 3) { i -> val k = i / 3; when (i % 3) { 0 -> seg[2 * k]; 1 -> seg[2 * k + 1]; else -> 0f } }
        glBindBuffer(GL_ARRAY_BUFFER, bedMarkVbo)
        glBufferData(GL_ARRAY_BUFFER, pts.size * 4, floats(pts), GL_STATIC_DRAW)
    }

    /** The areas of [uploadBedMarks] on every plate. */
    private fun drawBedMarks(looked: Boolean) {
        if (bedMarkCount == 0 || buildSolo) return
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        setSection(lineProgram, on = false)
        glUniform3fv(loc(lineProgram, "uColor"), 1, EXCLUDE_COLOR, 0)
        glBindBuffer(GL_ARRAY_BUFFER, bedMarkVbo)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false)
        val hatched = bedMarkCount - bedMarkLetters
        plateOrigins.forEachIndexed { i, (ox, oy) ->
            if (looked) surfaceOf(i)?.let { glUniform3fv(loc(lineProgram, "uColor"), 1, it.mark, 0) }
            glUniform3f(loc(lineProgram, "uOffset"), ox, oy, 0f)
            glLineWidth(1f * pxScale)
            glDrawArrays(GL_LINES, 0, hatched)
            if (bedMarkLetters > 0) {
                glLineWidth(3f * pxScale)
                glDrawArrays(GL_LINES, hatched, bedMarkLetters)
            }
        }
        glLineWidth(1f)
        glDepthMask(true)
        glDisable(GL_BLEND)
        glDisableVertexAttribArray(0)
    }

    private fun drawBeds() {
        if (bedCount == 0) return
        // Lines that show on the plate's own colour; without a plate under them (or seen from below) the theme's.
        val looked = bedSurfaces.isNotEmpty() && plateSurface && camera.eye().z >= 0f
        gridRect?.let { rect ->
            glUseProgram(gridProgram)
            glUniformMatrix4fv(loc(gridProgram, "uMvp"), 1, false, mvp, 0)
            glUniform4fv(loc(gridProgram, "uRect"), 1, rect, 0)
            glUniform3fv(loc(gridProgram, "uColor"), 1, colors.grid, 0)
            glUniform1f(loc(gridProgram, "uPxScale"), pxScale)
            glUniform1f(loc(gridProgram, "uFade"), 0f)
            setBedClip(gridProgram)
            glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            glDepthMask(false)
            plateOrigins.forEachIndexed { i, (ox, oy) ->
                if (looked) glUniform3fv(loc(gridProgram, "uColor"), 1, surfaceOf(i)?.line ?: colors.grid, 0)
                glUniform3f(loc(gridProgram, "uOffset"), ox, oy, 0f)
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            }
            glDepthMask(true)
            glDisable(GL_BLEND)
        }
        drawBedMarks(looked)
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        setSection(lineProgram, on = false)
        glBindBuffer(GL_ARRAY_BUFFER, bedVbo)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        plateOrigins.forEachIndexed { i, (ox, oy) ->
            glUniform3f(loc(lineProgram, "uOffset"), ox, oy, 0f)
            glUniform3fv(loc(lineProgram, "uColor"), 1, if (i == activePlate) colors.activePlate else colors.grid, 0)
            glLineWidth((if (i == activePlate) 3f else 1f) * pxScale)
            glDrawArrays(GL_LINES, 0, bedCount)
            glLineWidth(1f)
        }
        glDisableVertexAttribArray(0)
    }

    private fun drawMesh(vbo: Int, count: Int, pass: Int) {
        if (count == 0) return
        glUseProgram(meshProgram)
        glUniformMatrix4fv(loc(meshProgram, "uMvp"), 1, false, mvp, 0)
        glUniform1i(loc(meshProgram, "uPass"), pass)
        glUniform1f(loc(meshProgram, "uShadowFade"), SHADOW_FADE_MM)
        // The real shadow map is sampled by the lit passes only (parts, paint; not while it is being drawn, not in the occlusion pre-pass).
        val real = useRealShadow && (pass == 0 || pass == 2 || pass == 7)
        glUniform1i(loc(meshProgram, "uUseRealShadow"), if (real) 1 else 0)
        glUniform1i(loc(meshProgram, "uRealShadowMap"), 2)
        if (real) {
            glUniformMatrix4fv(loc(meshProgram, "uLightMvp"), 1, false, effects.lightMvp, 0)
            glUniform1f(loc(meshProgram, "uShadowStrength"), shadowStrength)
            glUniform1f(loc(meshProgram, "uSoft"), shadowSoftMm / effects.lightSpanMm)
            glUniform1f(loc(meshProgram, "uAoSoft"), AO_SOFT_MM / effects.lightSpanMm)
            glUniform1f(loc(meshProgram, "uBiasMm"), shadowBiasMm)
            glUniform1f(loc(meshProgram, "uDepthMm"), effects.lightDepthMm)
            glActiveTexture(GL_TEXTURE2)
            glBindTexture(GL_TEXTURE_2D, effects.realShadowTex)
            glActiveTexture(GL_TEXTURE0)
        }
        val ids = highlighted
        glUniform1i(loc(meshProgram, "uSelStyle"), activeSelectionStyle)
        keyDir.let { glUniform3f(loc(meshProgram, "uKeyDir"), it[0], it[1], it[2]) }
        glUniform1f(loc(meshProgram, "uKeyStrength"), keyStrength)
        glUniform1i(loc(meshProgram, "uRealistic"), if (realistic) 1 else 0)
        glUniform2f(loc(meshProgram, "uLayers"), layerLines[0], layerLines[1])
        // TriangleSelector::select_patch's test: world normal z below -cos(angle); -2 = off.
        glUniform1f(loc(meshProgram, "uOverhangZ"), if (overhangHighlight > 0f) -Math.cos(Math.toRadians(overhangHighlight.toDouble())).toFloat() else -2f)
        glUniform1i(loc(meshProgram, "uOverhangAll"), if (overhangAll) 1 else 0)
        glUniform1i(loc(meshProgram, "uWireAll"), if (wireAll) 1 else 0)
        cutBand.let { b ->
            glUniform1i(loc(meshProgram, "uCutBandOn"), if (b != null) 1 else 0)
            if (b != null) glUniform4f(loc(meshProgram, "uCutBand"), b[0], b[1], b[2], b[3])
        }
        selScratch.fill(0f)
        if (rangesOf !== copyBounds || !ids.contentEquals(rangesFor)) {
            rangesOf = copyBounds; rangesFor = ids
            ranges = selectedRanges(ids, copyBounds.keys)
        }
        ranges.copyInto(selScratch, endIndex = minOf(ranges.size, selScratch.size))
        glUniform2fv(loc(meshProgram, "uSelected"), Shaders.MAX_SELECTED, selScratch, 0)
        glUniform1i(loc(meshProgram, "uSelectedCount"), minOf(ranges.size / 2, Shaders.MAX_SELECTED))
        val buildSoloMode = when (buildOthers) { 0 -> 4; 1 -> 3; else -> 2 }
        glUniform1i(loc(meshProgram, "uSolo"), if (buildSolo) buildSoloMode else if (solo && ids.isNotEmpty()) 1 else 0)
        glUniform1i(loc(meshProgram, "uHidden"), if (solo) hiddenFilaments else 0)
        glUniform3fv(loc(meshProgram, "uDrag"), 1, dragOffset, 0)
        glUniform3fv(loc(meshProgram, "uScaleAnchor"), 1, resizeAnchor, 0)
        val own = boxOverride == null && buildCopies == null
        val sc = if (own) resizeScale else ONE3
        // Column major for GL (diagonal; the off-diagonal zeros of m3Scratch are rewritten each call).
        val sm = m3Scratch
        sm.fill(0f); sm[0] = sc[0]; sm[4] = sc[1]; sm[8] = sc[2]
        glUniformMatrix3fv(loc(meshProgram, "uScale"), 1, false, sm, 0)
        val rot = rotateMatrix?.takeIf { own }
        glUniform1i(loc(meshProgram, "uRotOn"), if (rot != null) 1 else 0)
        if (rot != null) {
            // Column major for GL.
            val rm = m3Scratch
            for (c in 0 until 3) for (r in 0 until 3) rm[c * 3 + r] = rot[r * 3 + c]
            glUniformMatrix3fv(loc(meshProgram, "uRot"), 1, false, rm, 0)
            glUniform3fv(loc(meshProgram, "uRotPivot"), 1, rotatePivot, 0)
        }
        glUniform3fv(loc(meshProgram, "uPartColor"), 1, colors.part, 0)
        glUniform3fv(loc(meshProgram, "uSelectedColor"), 1, colors.selected, 0)
        camera.eye().let { glUniform3f(loc(meshProgram, "uEye"), it.x, it.y, it.z) }
        setFilamentColors(meshProgram)
        setFilamentMaterials(meshProgram)
        setSection(meshProgram)
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        for (a in 0..2) glEnableVertexAttribArray(a)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 32, 0)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 32, 12)
        glVertexAttribPointer(2, 2, GL_FLOAT, false, 32, 24)
        glDrawArrays(GL_TRIANGLES, 0, count)
        for (a in 0..2) glDisableVertexAttribArray(a)
        // Nothing left bound on unit 2: the next pass must not sample the map while it renders into it.
        if (real) { glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, 0); glActiveTexture(GL_TEXTURE0) }
    }

    /** Selection ids shown as selected: the dragged prime tower, else the selected copies. */
    private val highlighted get() = if (dragTower >= 0) floatArrayOf(-2f - dragTower) else selectedIds

    // The cut tool shows the object plain: its own red line and disc mark the cut, not the selection look.
    /** The prime tower is always shown x-ray outlined while touched, whatever the selection style setting (user r325). */
    private val activeSelectionStyle get() = if (cutBand != null) 0 else if (dragTower >= 0) SelectionStyle.OUTLINE or SelectionStyle.XRAY else selectionStyle

    /** Outline / x-ray and the bounding box of the selection (Prepare). */
    private fun drawSelection() {
        val ids = highlighted
        if (ids.isEmpty() || meshCount == 0) return
        val style = activeSelectionStyle
        if (style and (SelectionStyle.OUTLINE or SelectionStyle.XRAY) != 0)
            selection.draw(viewW, viewH, style, colors.selected, outlinePx) { pass -> drawMesh(meshVbo, meshCount, pass) }
        val box = selectionBox(ids) ?: return
        if (style and SelectionStyle.BOX != 0 || gizmo) drawSelectionBox(box.copyOf())
        // The gizmos ride along with a move drag, as the box does (user 2026-10-28: they stayed behind until release).
        val moved = FloatArray(6) { box[it] + dragOffset[it % 3] }
        if (gizmo) drawGizmo(moved)
        if (rotateGizmo) drawRings(moved, occlude = true, axes = ringAxes)
        // The lift dot hides while another handle or ring is dragged.
        if (liftHandle && gizmoGrab == null && rotateMatrix == null) {
            val p = ZRail.handle(app.orcaandroid.core.Vec3(moved[0], moved[1], moved[2]), app.orcaandroid.core.Vec3(moved[3], moved[4], moved[5]))
            drawDots(listOf(p to ScaleGizmo.color(2)), if (liftGrab) handlePx * 1.25f else handlePx)
        }
    }

    /** The cut tool's tilt rings (X red, Y green) round the plane disc's centre. */
    private fun drawCutRings() {
        val g = cutRings ?: return
        val k = g[3] / Math.sqrt(3.0).toFloat()
        drawRings(floatArrayOf(g[0] - k, g[1] - k, g[2] - k, g[0] + k, g[1] + k, g[2] + k), 2)
    }

    /** The sculpt brush: a ring of its radius on the surface's tangent plane, on top of the scene (dark rim under white). */
    private fun drawBrushCursor() {
        val c = brushCursor ?: return
        var nx = c[3]; var ny = c[4]; var nz = c[5]
        val nl = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
        if (nl < 1e-6f) { nx = 0f; ny = 0f; nz = 1f } else { nx /= nl; ny /= nl; nz /= nl }
        // Two axes across the normal: the one least like it crossed with it, then normal x first.
        val (ax, ay, az) = if (kotlin.math.abs(nx) < 0.9f) Triple(1f, 0f, 0f) else Triple(0f, 1f, 0f)
        var ux = ny * az - nz * ay; var uy = nz * ax - nx * az; var uz = nx * ay - ny * ax
        val ul = kotlin.math.sqrt(ux * ux + uy * uy + uz * uz)
        ux /= ul; uy /= ul; uz /= ul
        val vx = ny * uz - nz * uy; val vy = nz * ux - nx * uz; val vz = nx * uy - ny * ux
        val r = c[6]
        val n = 48
        // Segments for the wide-line shader (GL line width is 1 px on some GPUs, WSA among them).
        val pts = FloatArray(n * 6)
        for (i in 0 until n) for (e in 0..1) {
            val a = (i + e) * 2.0 * Math.PI / n
            val co = Math.cos(a).toFloat() * r; val si = Math.sin(a).toFloat() * r
            val o = i * 6 + e * 3
            pts[o] = c[0] + ux * co + vx * si
            pts[o + 1] = c[1] + uy * co + vy * si
            pts[o + 2] = c[2] + uz * co + vz * si
        }
        glDisable(GL_DEPTH_TEST)
        drawWideLines(pts, 4f * density, floatArrayOf(0.1f, 0.1f, 0.1f), section = false)
        drawWideLines(pts, 2f * density, floatArrayOf(1f, 1f, 1f), section = false)
        glEnable(GL_DEPTH_TEST)
    }

    /** Cut x-ray: the cut copy's hidden faces and cut line, drawn only where the scene is in front of them. */
    private fun drawCutXray() {
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_GREATER)
        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        drawMesh(meshVbo, meshCount, pass = 8)
        glDisable(GL_BLEND)
        glDepthMask(true)
        glDepthFunc(GL_LESS)
    }

    /** Brim ears: flat discs just above the bed, faintly seen through the object; red when they touch nothing. */
    private fun drawBrimEars() {
        val ears = brimEars ?: return
        val n = 32
        val count = ears.size / 4
        val pts = FloatArray(count * (n + 2) * 3)
        var at = 0
        for (e in 0 until count) {
            val x = ears[e * 4]; val y = ears[e * 4 + 1]; val r = ears[e * 4 + 2]
            pts[at++] = x; pts[at++] = y; pts[at++] = 0.3f
            for (i in 0..n) {
                val a = i * 2.0 * Math.PI / n
                pts[at++] = x + r * Math.cos(a).toFloat(); pts[at++] = y + r * Math.sin(a).toFloat(); pts[at++] = 0.3f
            }
        }
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3f(loc(lineProgram, "uOffset"), 0f, 0f, 0f)
        setSection(lineProgram, on = false)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        glBufferData(GL_ARRAY_BUFFER, pts.size * 4, floats(pts), GL_STREAM_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        glEnable(GL_DEPTH_TEST)
        glDepthMask(false)
        glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA)
        glLineWidth(3f * pxScale)
        for (e in 0 until count) {
            val first = e * (n + 2)
            if (ears[e * 4 + 3] > 0.5f) glUniform3f(loc(lineProgram, "uColor"), 0.2f, 0.7f, 1f)
            else glUniform3f(loc(lineProgram, "uColor"), 1f, 0.3f, 0.3f)
            glEnable(GL_BLEND)
            glBlendColor(0f, 0f, 0f, 0.55f)
            glDrawArrays(GL_TRIANGLE_FAN, first, n + 2)
            glDepthFunc(GL_GREATER)
            glBlendColor(0f, 0f, 0f, 0.25f)
            glDrawArrays(GL_TRIANGLE_FAN, first, n + 2)
            glDepthFunc(GL_LESS)
            glDisable(GL_BLEND)
            glDrawArrays(GL_LINE_STRIP, first + 1, n + 1)
        }
        glLineWidth(1f)
        glDepthMask(true)
        glDisableVertexAttribArray(0)
    }

    /** The cut plane: a translucent disc and its rim, depth-tested so the object hides the part inside it (x-ray: faintly seen through). */
    private fun drawCutDisc() {
        val d = cutDisc ?: return
        val n = 64
        val pts = FloatArray((n + 2) * 3)
        pts[0] = d[0]; pts[1] = d[1]; pts[2] = d[2]
        for (i in 0..n) {
            val a = i * 2.0 * Math.PI / n
            val c = Math.cos(a).toFloat(); val s = Math.sin(a).toFloat()
            for (k in 0..2) pts[(i + 1) * 3 + k] = d[k] + d[3 + k] * c + d[6 + k] * s
        }
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3f(loc(lineProgram, "uOffset"), 0f, 0f, 0f)
        setSection(lineProgram, on = false)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        glBufferData(GL_ARRAY_BUFFER, pts.size * 4, floats(pts), GL_STREAM_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        glEnable(GL_DEPTH_TEST)
        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendColor(0f, 0f, 0f, 0.2f)
        glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA)
        glUniform3f(loc(lineProgram, "uColor"), 1f, 0.25f, 0.25f)
        glDrawArrays(GL_TRIANGLE_FAN, 0, n + 2)
        if (cutXray || cutXrayPanel) {
            glDepthFunc(GL_GREATER)
            glBlendColor(0f, 0f, 0f, 0.12f)
            glDrawArrays(GL_TRIANGLE_FAN, 0, n + 2)
            glDepthFunc(GL_LESS)
        }
        glDisable(GL_BLEND)
        glLineWidth(3f * pxScale)
        glUniform3f(loc(lineProgram, "uColor"), 1f, 0.3f, 0.3f)
        glDrawArrays(GL_LINE_STRIP, 1, n + 1)
        glLineWidth(1f)
        glDepthMask(true)
        glDisableVertexAttribArray(0)
    }

    /**
     * The rotate gizmo's rings ([RotateGizmo]) round [box]'s centre, on top of the scene as the desktop draws them. While one
     * is dragged only it shows, thicker, with spokes from where the drag started to where it has turned. [axes]: the rings
     * shown (null: all).
     */
    private fun drawRings(box: FloatArray, axisCount: Int = 3, occlude: Boolean = false, axes: BooleanArray? = null) {
        val lo = app.orcaandroid.core.Vec3(box[0], box[1], box[2])
        val hi = app.orcaandroid.core.Vec3(box[3], box[4], box[5])
        val c = RotateGizmo.center(lo, hi)
        val r = RotateGizmo.radius(lo, hi, camera)
        val grab = rotateAxis
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3fv(loc(lineProgram, "uOffset"), 1, floatArrayOf(0f, 0f, 0f), 0)
        setSection(lineProgram, on = false)
        glDisable(GL_DEPTH_TEST)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        glEnableVertexAttribArray(0)
        fun draw(points: List<app.orcaandroid.core.Vec3>, mode: Int, color: FloatArray, width: Float) {
            val data = FloatArray(points.size * 3).also { d -> points.forEachIndexed { i, p -> d[i * 3] = p.x; d[i * 3 + 1] = p.y; d[i * 3 + 2] = p.z } }
            glUniform3fv(loc(lineProgram, "uColor"), 1, color, 0)
            glLineWidth(width * pxScale)
            glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STREAM_DRAW)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
            glDrawArrays(mode, 0, points.size)
        }
        val dark = floatArrayOf(0.1f, 0.1f, 0.1f)
        for (axis in 0 until axisCount) {
            if (grab >= 0 && axis != grab) continue
            if (axes?.getOrNull(axis) == false) continue
            var ring = RotateGizmo.ring(axis, c, r)
            var mode = GL_LINE_STRIP
            // The selection's rings leave out what the box hides (they can't be grabbed there); a dragged ring shows whole.
            if (occlude && grab < 0) {
                val behind = RotateGizmo.hidden(ring, lo, hi, camera)
                ring = ring.indices.toList().dropLast(1).filter { !behind[it] }.flatMap { listOf(ring[it], ring[it + 1]) }
                mode = GL_LINES
            }
            val w = if (grab >= 0) 4f else 3f
            // A dark rim under the colour, as the handles have.
            draw(ring, mode, dark, w + 2f)
            draw(ring, mode, RotateGizmo.color(axis), w)
        }
        val from = rotateFrom
        val m = rotateMatrix
        if (grab >= 0) {
            // The desktop's scale (a tick every 5 degrees, long every 10, just outside the ring) and its 45 degree snap
            // radii (r/3 to 2r/3), counted from where the drag started: a snapped spoke lands on a mark.
            val a0 = from?.takeIf { it.length() > 1e-6f }?.let { it * (1f / it.length()) } ?: RotateGizmo.basis(grab).first
            val px = camera.pxSize(c) * density
            val color = RotateGizmo.color(grab)
            val ticks = ArrayList<app.orcaandroid.core.Vec3>()
            for (k in 0 until (360f / RotateGizmo.FINE_STEP).toInt()) {
                val dir = RotateGizmo.apply(RotateGizmo.matrix(grab, k * RotateGizmo.FINE_STEP), a0)
                ticks += c + dir * r
                ticks += c + dir * (r + px * (if (k % 2 == 0) 10f else 5f))
            }
            draw(ticks, GL_LINES, color, if (rotateStep == RotateGizmo.FINE_STEP) 2.5f else 1.5f)
            val spokes = ArrayList<app.orcaandroid.core.Vec3>()
            for (k in 0 until (360f / RotateGizmo.COARSE_STEP).toInt()) {
                val dir = RotateGizmo.apply(RotateGizmo.matrix(grab, k * RotateGizmo.COARSE_STEP), a0)
                spokes += c + dir * (r / 3f)
                spokes += c + dir * (r * 2f / 3f)
            }
            draw(spokes, GL_LINES, color, if (rotateStep == RotateGizmo.COARSE_STEP) 3f else 1.5f)
        }
        if (grab >= 0 && from != null && from.length() > 1e-6f) {
            val a = from * (r / from.length())
            val b = if (m != null) RotateGizmo.apply(m, a) else a
            draw(listOf(c, c + a, c, c + b), GL_LINES, floatArrayOf(0.85f, 0.85f, 0.85f), 2f)
        }
        glDisableVertexAttribArray(0)
        glLineWidth(1f)
        glEnable(GL_DEPTH_TEST)
    }

    /** The mesh bounding box (x0, y0, z0, x1, y1, z1) of the selection ids [ids], without the live resize; any thread. */
    private fun meshBox(ids: FloatArray): FloatArray? {
        boxOverride?.let { return it.copyOf() }
        val bounds = copyBounds
        val b = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        var any = false
        for (id in ids) {
            val c = bounds[Math.round(id)] ?: continue
            any = true
            for (k in 0..2) { b[k] = minOf(b[k], c[k]); b[k + 3] = maxOf(b[k + 3], c[k + 3]) }
        }
        if (!any) return null
        buildCopies?.let { (offsets, copy) ->
            val n = offsets.size / 3
            if (copy !in 0 until n) return@let
            // Union = one box + the lowest / highest offset per axis.
            for (k in 0..2) {
                val axis = (0 until n).map { offsets[it * 3 + k] }
                b[k] += offsets[copy * 3 + k] - axis.min()
                b[k + 3] += offsets[copy * 3 + k] - axis.max()
            }
        }
        return b
    }

    /** The box the gizmos sit on: the selection's mesh box (the Build workspace's shapes have no box of their own); any thread. */
    fun selectionBounds(): Pair<app.orcaandroid.core.Vec3, app.orcaandroid.core.Vec3>? = meshBox(selectedIds)?.let { b ->
        app.orcaandroid.core.Vec3(b[0], b[1], b[2]) to app.orcaandroid.core.Vec3(b[3], b[4], b[5])
    }

    /** The bounding box (x0, y0, z0, x1, y1, z1) of the selection ids [ids], with the live resize. */
    private fun selectionBox(ids: FloatArray): FloatArray? {
        val b = meshBox(ids) ?: return null
        for (k in 0..2) {
            val s = resizeScale[k]
            if (s != 1f) { b[k] = resizeAnchor[k] + (b[k] - resizeAnchor[k]) * s; b[k + 3] = resizeAnchor[k] + (b[k + 3] - resizeAnchor[k]) * s }
        }
        return b
    }

    /**
     * The scale gizmo's handles ([ScaleGizmo]) on [box] as screen-size squares on top of the scene (the desktop draws its
     * grabbers on top too; only those the box doesn't hide are shown). While one is dragged, only it shows, moved with the scale.
     */
    private fun drawGizmo(box: FloatArray) {
        val lo = app.orcaandroid.core.Vec3(box[0], box[1], box[2])
        val hi = app.orcaandroid.core.Vec3(box[3], box[4], box[5])
        val grab = gizmoGrab
        val handles = if (grab == null) ScaleGizmo.visible(lo, hi, camera, gizmoAxes) else {
            val p = resizeAnchor
            val q = grab.pos
            listOf(ScaleGizmo.Handle(grab.index, app.orcaandroid.core.Vec3(
                p[0] + (q.x - p[0]) * resizeScale[0], p[1] + (q.y - p[1]) * resizeScale[1], p[2] + (q.z - p[2]) * resizeScale[2]), grab.axis))
        }
        // The dragged handle a little bigger.
        drawDots(handles.map { it.pos to ScaleGizmo.color(it.axis) }, if (grab != null) handlePx * 1.25f else handlePx)
    }

    /** Screen squares of half side [size] px at world [dots] (position, colour), on top of the scene with a dark rim. */
    private fun drawDots(dots: List<Pair<app.orcaandroid.core.Vec3, FloatArray>>, size: Float) {
        if (dots.isEmpty()) return
        val identity = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, identity, 0)
        glUniform3fv(loc(lineProgram, "uOffset"), 1, floatArrayOf(0f, 0f, 0f), 0)
        setSection(lineProgram, on = false)
        glDisable(GL_DEPTH_TEST)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        glEnableVertexAttribArray(0)
        val clip = FloatArray(4)
        for ((pos, dotColor) in dots) {
            android.opengl.Matrix.multiplyMV(clip, 0, mvp, 0, floatArrayOf(pos.x, pos.y, pos.z, 1f), 0)
            if (clip[3] <= 0f) continue
            val x = clip[0] / clip[3]
            val y = clip[1] / clip[3]
            // A dark rim, then the colour.
            for ((px, color) in listOf(size + outlinePx * 0.6f to floatArrayOf(0.1f, 0.1f, 0.1f), size to dotColor)) {
                val hx = px * 2f / viewW
                val hy = px * 2f / viewH
                val quad = floatArrayOf(x - hx, y - hy, 0f, x + hx, y - hy, 0f, x + hx, y + hy, 0f, x - hx, y - hy, 0f, x + hx, y + hy, 0f, x - hx, y + hy, 0f)
                glUniform3fv(loc(lineProgram, "uColor"), 1, color, 0)
                glBufferData(GL_ARRAY_BUFFER, quad.size * 4, floats(quad), GL_STREAM_DRAW)
                glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
                glDrawArrays(GL_TRIANGLES, 0, 6)
            }
        }
        glDisableVertexAttribArray(0)
        glEnable(GL_DEPTH_TEST)
    }

    /**
     * Corner brackets of the selection's bounding box [b], as on the desktop (Selection::render_bounding_box): at each corner
     * three strokes a quarter of the shortest side long, moved with the drag.
     */
    private fun drawSelectionBox(b: FloatArray) {
        // A little off the surface, so the strokes don't sink into faces flush with the box.
        val pad = 0.5f
        for (k in 0..2) { b[k] -= pad; b[k + 3] += pad }
        val len = minOf(b[3] - b[0], b[4] - b[1], b[5] - b[2]).coerceAtLeast(1f) * 0.25f
        val lines = ArrayList<Float>(8 * 3 * 6)
        for (cx in 0..1) for (cy in 0..1) for (cz in 0..1) {
            val p = floatArrayOf(b[cx * 3], b[1 + cy * 3], b[2 + cz * 3])
            val dir = floatArrayOf(if (cx == 0) 1f else -1f, if (cy == 0) 1f else -1f, if (cz == 0) 1f else -1f)
            for (axis in 0..2) {
                val q = p.copyOf(); q[axis] += dir[axis] * len
                lines += p.toList(); lines += q.toList()
            }
        }
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3fv(loc(lineProgram, "uOffset"), 1, dragOffset, 0)
        glUniform3fv(loc(lineProgram, "uColor"), 1, colors.selected, 0)
        setSection(lineProgram, on = false)
        glLineWidth(3f * pxScale)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        val data = lines.toFloatArray()
        glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STREAM_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        glDrawArrays(GL_LINES, 0, data.size / 3)
        glDisableVertexAttribArray(0)
        glLineWidth(1f)
    }

    private fun setFilamentColors(program: Int) {
        glUniform3fv(loc(program, "uFilamentColors"), Shaders.MAX_FILAMENTS, Shaders.filamentColors(filamentColors), 0)
    }

    private fun setFilamentMaterials(program: Int) {
        val n = Shaders.MAX_FILAMENTS
        val a = FloatArray(n * 4)
        val b = FloatArray(n * 4)
        val p = FloatArray(n * 4)
        for (i in 0 until n) {
            val m = filamentMaterials.getOrNull(i) ?: FilamentMaterial.BASIC
            m.a.copyInto(a, i * 4); m.b.copyInto(b, i * 4); m.p.copyInto(p, i * 4)
        }
        glUniform4fv(loc(program, "uMatA"), n, a, 0)
        glUniform4fv(loc(program, "uMatB"), n, b, 0)
        glUniform4fv(loc(program, "uMatP"), n, p, 0)
    }

    /** The section view's cut for [program]; [on] false draws it whole (beds, overlays). */
    private fun setSection(program: Int, on: Boolean = true) {
        val s = section.takeIf { on }
        glUniform1i(loc(program, "uSectionOn"), if (s != null) 1 else 0)
        if (s != null) glUniform4fv(loc(program, "uSection"), 1, s, 0)
    }

    private var tegra = false
    private var drawnSinceWait = 0

    private fun drawExtrusions(vbo: Int, count: Int, origin: FloatArray, extrusions: IntRange, valueRange: Pair<Float, Float>) {
        val style = previewStyle
        // Extrusions: one instanced box per segment.
        val first = extrusions.first.coerceIn(0, count)
        val last = (extrusions.last + 1).coerceIn(first, count)
        if (last > first) {
            val prog = if (section != null) pathProgram else pathProgramNoCut
            glUseProgram(prog)
            glUniformMatrix4fv(loc(prog, "uMvp"), 1, false, mvp, 0)
            glUniform3f(loc(prog, "uOrigin"), origin[0], origin[1], 0f)
            glUniform1i(loc(prog, "uScheme"), style.scheme)
            glUniform1i(loc(prog, "uHidden"), style.hiddenRoles)
            val value = PackedExtrusions.value(style.scheme)
            // Rounded like the values: with one width everywhere, the range is a point, and a value rounded off it turned red.
            val (low, high) = if (value.type == GL_HALF_FLOAT) PackedExtrusions.rounded(valueRange.first) to PackedExtrusions.rounded(valueRange.second) else valueRange
            glUniform2f(loc(prog, "uRange"), low, high)
            glUniform1f(loc(prog, "uPxScale"), pxScale * regimeScale)
            val eye = camera.eye()
            glUniform3f(loc(prog, "uEye"), eye.x, eye.y, eye.z)
            glUniform1f(loc(prog, "uCamLight"), cameraLight)
            glUniform3fv(loc(prog, "uRoleColors"), 20, Shaders.ROLE_COLORS, 0)
            setFilamentColors(prog)
            setSection(prog)
            glBindBuffer(GL_ARRAY_BUFFER, boxVbo)
            glEnableVertexAttribArray(0)
            glEnableVertexAttribArray(1)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0)
            glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12)
            glBindBuffer(GL_ARRAY_BUFFER, vbo)
            val stride = PackedExtrusions.BYTES
            val p0 = PackedExtrusions.P0
            val p1 = PackedExtrusions.P1
            // aP0, aP1, aRole, aWidth, aHeight, aValue, then the previous and next segments' ends
            val attribs = listOf(2 to p0, 3 to p1, 4 to PackedExtrusions.ROLE, 5 to PackedExtrusions.WIDTH, 6 to PackedExtrusions.HEIGHT, 7 to value,
                8 to p0.shifted(-stride), 9 to p1.shifted(-stride), 10 to p0.shifted(stride), 11 to p1.shifted(stride))
            for ((a, _) in attribs) { glEnableVertexAttribArray(a); glVertexAttribDivisor(a, 1) }
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, boxIbo)
            // Segments are stored bottom layer first. Drawn in that order from above, every layer lands in front of the
            // ones already drawn, so each covered pixel runs the (heavy) PATH_FS again. Drawing chunks nearest-first lets
            // the early depth test drop the hidden fragments (Preview orbit was fragment-bound: NOTES-gl-audit "Item 5").
            val chunks = (first until last step EXTRUSION_CHUNK).toList().let { if (eye.z > 0f) it.reversed() else it }
            glEnable(GL_CULL_FACE)
            glCullFace(GL_FRONT)
            // The reversed wall copies (the last 4 tris) only while the section cut is on: a cut bead shows its far walls'
            // insides. Otherwise they only painted real gaps between beads with an inside lit as an outside (bright rim
            // dashes); a 0.01 mm widening changed 0 px, so the gaps are geometry, not cracks (NOTES-gl-audit "widen").
            val boxCount = if (section != null) boxIndexCount else boxOutsideCount
            for (c in chunks) {
                val n = minOf(EXTRUSION_CHUNK, last - c)
                // Record 0 of the buffer is padding (uploadExtrusions), so segment i is record i + 1.
                val base = (c + 1) * stride
                for ((a, f) in attribs) glVertexAttribPointer(a, f.size, f.type, false, stride, base + f.offset)
                glUniform1i(loc(prog, "uFirst"), c)
                glDrawElementsInstanced(GL_TRIANGLES, boxCount, GL_UNSIGNED_SHORT, 0, n)
                // The Tegra driver writes commands for every instance and takes 2 MB blocks, never given back, for all that
                // the GPU hasn't drawn yet: 500 MB on a big plate. Tegra only: tiled GPUs would likely pay a lot for a mid-frame wait (not measured).
                if (tegra) {
                    drawnSinceWait += n
                    if (drawnSinceWait >= TEGRA_DRAW_WAIT) { glFinish(); drawnSinceWait = 0 }
                }
            }
            glCullFace(GL_BACK)
            glDisable(GL_CULL_FACE)
            for ((a, _) in attribs) { glVertexAttribDivisor(a, 0); glDisableVertexAttribArray(a) }
            glDisableVertexAttribArray(0)
            glDisableVertexAttribArray(1)
        }
    }

    /** Travels and markers over the toolpaths. */
    private fun drawPreviewExtras(origin: FloatArray, range: PreviewRange, travelVbo: Int, travelCount: Int, markerVbo: Int, markerCount: Int) {
        val style = previewStyle
        if (style.showTravels) {
            val tFirst = range.travels.first.coerceIn(0, travelCount)
            val tLast = (range.travels.last + 1).coerceIn(tFirst, travelCount)
            if (tLast > tFirst) {
                glUseProgram(lineProgram)
                glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
                glUniform3f(loc(lineProgram, "uOffset"), origin[0], origin[1], 0f)
                glUniform3f(loc(lineProgram, "uColor"), 0.2f, 0.45f, 1f)
                setSection(lineProgram)
                glBindBuffer(GL_ARRAY_BUFFER, travelVbo)
                glEnableVertexAttribArray(0)
                glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, tFirst * 24)
                glLineWidth(pxScale)
                glDrawArrays(GL_LINES, 0, (tLast - tFirst) * 2)
                glLineWidth(1f)
                glDisableVertexAttribArray(0)
            }
        }
        if (style.showRetracts || style.showSeams) {
            val mFirst = range.markers.first.coerceIn(0, markerCount)
            val mLast = (range.markers.last + 1).coerceIn(mFirst, markerCount)
            if (mLast > mFirst) {
                glUseProgram(pointProgram)
                glUniformMatrix4fv(loc(pointProgram, "uMvp"), 1, false, mvp, 0)
                glUniform3f(loc(pointProgram, "uOffset"), origin[0], origin[1], 0f)
                glUniform1f(loc(pointProgram, "uPxScale"), pxScale)
                glUniform1i(loc(pointProgram, "uKinds"), (if (style.showRetracts) 0b0011 else 0) or (if (style.showSeams) 0b0100 else 0))
                camera.eye().let { glUniform3f(loc(pointProgram, "uEye"), it.x, it.y, it.z) }
                setSection(pointProgram)
                glBindBuffer(GL_ARRAY_BUFFER, markerVbo)
                glEnableVertexAttribArray(0)
                glEnableVertexAttribArray(1)
                glVertexAttribPointer(0, 3, GL_FLOAT, false, 16, mFirst * 16)
                glVertexAttribPointer(1, 1, GL_FLOAT, false, 16, mFirst * 16 + 12)
                glDrawArrays(GL_POINTS, 0, mLast - mFirst)
                glDisableVertexAttribArray(0)
                glDisableVertexAttribArray(1)
            }
        }
    }

    private fun drawBadges() {
        if (badgeCount == 0) return
        glUseProgram(badgeProgram)
        glUniformMatrix4fv(loc(badgeProgram, "uMvp"), 1, false, mvp, 0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, atlasTex)
        glUniform1i(loc(badgeProgram, "uAtlas"), 0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false)
        glBindBuffer(GL_ARRAY_BUFFER, badgeVbo)
        glEnableVertexAttribArray(0)
        glEnableVertexAttribArray(1)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 20, 0)
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 20, 12)
        glDrawArrays(GL_TRIANGLES, 0, badgeCount)
        glDisableVertexAttribArray(1)
        glDisableVertexAttribArray(0)
        glDepthMask(true)
        glDisable(GL_BLEND)
    }

    /** Regions view outlines: depth-tested, pulled a hair toward the eye so they win over the faces they lie on. */
    private fun drawCreases() {
        val data = creaseLines?.takeIf { it.isNotEmpty() } ?: return
        glEnable(GL_DEPTH_TEST)
        glDepthRangef(0f, 0.9998f)
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3f(loc(lineProgram, "uOffset"), 0f, 0f, 0f)
        glUniform3f(loc(lineProgram, "uColor"), 0.08f, 0.08f, 0.1f)
        setSection(lineProgram)
        glLineWidth(2f * pxScale)
        glBindBuffer(GL_ARRAY_BUFFER, creaseVbo)
        if (creaseUp !== data) { glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STATIC_DRAW); creaseUp = data }
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        glDrawArrays(GL_LINES, 0, data.size / 3)
        glDisableVertexAttribArray(0)
        glLineWidth(1f)
        glDepthRangef(0f, 1f)
    }

    /**
     * The measure snap's feature: in [snapColor] over a dark border (readable on any filament colour), depth-tested like the creases;
     * the parts the model hides dashed and thinner (a CAD hidden line: a hole's far rim, the back of an outline).
     */
    private fun drawSnapLines() {
        val data = snapLines?.takeIf { it.isNotEmpty() } ?: return
        glEnable(GL_DEPTH_TEST)
        glDepthRangef(0f, 0.9996f)
        glDepthMask(false)
        glDepthFunc(GL_GREATER)
        drawWideLines(data, 4f * density, floatArrayOf(0.05f, 0.05f, 0.06f), dash = 6f * density)
        drawWideLines(data, 1.5f * density, snapColor, dash = 6f * density)
        glDepthMask(true)
        glDepthFunc(GL_LEQUAL)
        drawWideLines(data, 6f * density, floatArrayOf(0.05f, 0.05f, 0.06f))
        drawWideLines(data, 2.5f * density, snapColor)
        glDepthFunc(GL_LESS)
        glDepthRangef(0f, 1f)
    }

    /** The body drag's snap guides ([dragGuides]): one thin magenta line as in Illustrator / Figma, over everything (they lie on the plate under the shapes). */
    private fun drawDragGuides() {
        val data = dragGuides?.takeIf { it.isNotEmpty() }
        val axis = axisGuide
        if (data == null && axis == null) return
        glDisable(GL_DEPTH_TEST)
        axis?.let { (seg, a) -> drawWideLines(seg, 1.25f * density, ScaleGizmo.color(a), section = false) }
        data?.let { drawWideLines(it, 1.25f * density, floatArrayOf(1f, 0.15f, 0.65f), section = false) }
        glEnable(GL_DEPTH_TEST)
    }

    /**
     * The measure line over everything, wide over a dark border (GL line width is 1 px on some GPUs): white from A to B, or
     * locked: A to B's foot on the locked line in the lock colour, and a thin dashed offset from the foot to B.
     */
    private fun drawMeasureLine() {
        if (measurePoints.size < 2) return
        val a = measurePoints[0]
        val b = measurePoints[1]
        val dark = floatArrayOf(0.05f, 0.05f, 0.06f)
        glDisable(GL_DEPTH_TEST)
        val lock = measureLock
        if (lock == null) {
            val seg = a + b
            drawWideLines(seg, 5f * density, dark, section = false)
            drawWideLines(seg, 2f * density, floatArrayOf(0.95f, 0.95f, 0.95f), section = false)
        } else {
            val foot = lock.copyOfRange(0, 3)
            val main = a + foot
            val offset = foot + b
            drawWideLines(offset, 1.5f * density, floatArrayOf(0.8f, 0.8f, 0.8f), dash = 5f * density, section = false)
            drawWideLines(main, 6f * density, dark, section = false)
            drawWideLines(main, 3f * density, lock.copyOfRange(3, 6), section = false)
        }
        glEnable(GL_DEPTH_TEST)
    }

    /** [data]: segments (x, y, z per end, world) drawn [width] px wide in [color] with WIDE_LINE_VS, in the current depth state; [dash] > 0: dashes and gaps that long (px). */
    private fun drawWideLines(data: FloatArray, width: Float, color: FloatArray, dash: Float = 0f, section: Boolean = true) {
        val segs = data.size / 6
        val v = FloatArray(segs * 6 * 7)
        var o = 0
        fun put(i: Int, j: Int, side: Float) {
            for (k in 0 until 3) v[o + k] = data[i + k]
            for (k in 0 until 3) v[o + 3 + k] = data[j + k]
            v[o + 6] = side
            o += 7
        }
        for (s in 0 until segs) {
            val a = s * 6
            val b = a + 3
            // The far end's sideways direction is flipped (its other end is behind it): -side there is the same side.
            put(a, b, 1f); put(a, b, -1f); put(b, a, -1f)
            put(a, b, -1f); put(b, a, 1f); put(b, a, -1f)
        }
        glUseProgram(wideLineProgram)
        glUniformMatrix4fv(loc(wideLineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3f(loc(wideLineProgram, "uOffset"), 0f, 0f, 0f)
        if (loupePass) loupe?.let { glUniform2f(loc(wideLineProgram, "uViewport"), it[4], it[4]) }
        else glUniform2f(loc(wideLineProgram, "uViewport"), viewW * pxScale, viewH * pxScale)
        glUniform1f(loc(wideLineProgram, "uWidth"), width * pxScale)
        glUniform3f(loc(wideLineProgram, "uColor"), color[0], color[1], color[2])
        glUniform1f(loc(wideLineProgram, "uDash"), dash * pxScale)
        setSection(wideLineProgram, on = section)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        glBufferData(GL_ARRAY_BUFFER, v.size * 4, floats(v), GL_STREAM_DRAW)
        glEnableVertexAttribArray(0)
        glEnableVertexAttribArray(1)
        glEnableVertexAttribArray(2)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 28, 0)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 28, 12)
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 28, 24)
        glDrawArrays(GL_TRIANGLES, 0, segs * 6)
        glDisableVertexAttribArray(2)
        glDisableVertexAttribArray(1)
        glDisableVertexAttribArray(0)
    }

    /** Measurement line and cut plane outline, drawn without depth test so they stay visible. */
    private fun drawMeshMarkers() {
        val data = meshMarkers?.takeIf { it.isNotEmpty() } ?: return
        // A live turn or resize moves the copy's surface but not the spots: hide them until it is applied.
        if (rotateMatrix != null || resizeScale.any { it != 1f }) return
        glEnable(GL_DEPTH_TEST)
        glUseProgram(pointProgram)
        glUniformMatrix4fv(loc(pointProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3f(loc(pointProgram, "uOffset"), dragOffset[0] + meshMarkerShift[0], dragOffset[1] + meshMarkerShift[1], dragOffset[2] + meshMarkerShift[2])
        camera.eye().let { glUniform3f(loc(pointProgram, "uEye"), it.x, it.y, it.z) }
        glUniform1i(loc(pointProgram, "uKinds"), 0b111100000)
        glUniform1f(loc(pointProgram, "uPxScale"), pxScale)
        setSection(pointProgram)
        glBindBuffer(GL_ARRAY_BUFFER, markerPtsVbo)
        if (markerPtsUp !== data) { glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STATIC_DRAW); markerPtsUp = data }
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 16, 0)
        glEnableVertexAttribArray(1)
        glVertexAttribPointer(1, 1, GL_FLOAT, false, 16, 12)
        glDrawArrays(GL_POINTS, 0, data.size / 4)
        glDisableVertexAttribArray(0)
        glDisableVertexAttribArray(1)
    }

    private fun drawOverlays() {
        drawBrushCursor()
        drawCutDisc()
        drawBrimEars()
        if (cutRings != null) drawCutRings()
        drawMeasureLine()
        val lines = ArrayList<Float>()
        cutPlane?.let { c ->
            val x0 = c[0]; val y0 = c[1]; val x1 = c[2]; val y1 = c[3]; val z = c[4]
            listOf(x0 to y0, x1 to y0, x1 to y0, x1 to y1, x1 to y1, x0 to y1, x0 to y1, x0 to y0).forEach { (x, y) -> lines += listOf(x, y, z) }
        }
        if (lines.isEmpty() && measurePoints.isEmpty()) return
        glDisable(GL_DEPTH_TEST)
        glUseProgram(lineProgram)
        glUniformMatrix4fv(loc(lineProgram, "uMvp"), 1, false, mvp, 0)
        glUniform3f(loc(lineProgram, "uOffset"), 0f, 0f, 0f)
        glUniform3f(loc(lineProgram, "uColor"), 1f, 0.3f, 0.3f)
        setSection(lineProgram, on = false)
        glLineWidth(3f * pxScale)
        glBindBuffer(GL_ARRAY_BUFFER, scratchVbo)
        val data = (lines + measurePoints.flatMap { it.toList() }).toFloatArray()
        glBufferData(GL_ARRAY_BUFFER, data.size * 4, floats(data), GL_STREAM_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0)
        if (lines.isNotEmpty()) glDrawArrays(GL_LINES, 0, lines.size / 3)
        glLineWidth(1f)
        glDisableVertexAttribArray(0)
        if (measurePoints.isNotEmpty()) {
            glUseProgram(pointProgram)
            glUniformMatrix4fv(loc(pointProgram, "uMvp"), 1, false, mvp, 0)
            glUniform3f(loc(pointProgram, "uOffset"), 0f, 0f, 0f)
            glUniform1i(loc(pointProgram, "uKinds"), 0b10000)
            glUniform1f(loc(pointProgram, "uPxScale"), pxScale)
            setSection(pointProgram, on = false)
            glEnableVertexAttribArray(0)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, lines.size * 4)
            glVertexAttrib1f(1, 4f)
            glDrawArrays(GL_POINTS, 0, measurePoints.size)
            glDisableVertexAttribArray(0)
        }
        glEnable(GL_DEPTH_TEST)
    }

    private fun loc(program: Int, name: String) = uloc(program, name)

    /** Reused direct buffer for uploads (GL thread only; glBuffer(Sub)Data copies it before returning). */
    private var scratch: java.nio.FloatBuffer? = null
    /** drawMesh per-pass uniform arrays (GL thread only; glUniform* copies them). */
    private val selScratch = FloatArray(Shaders.MAX_SELECTED * 2)
    /** The shader's ranges for the selection [rangesFor] among the copies [rangesOf]. */
    private var ranges = FloatArray(0)
    private var rangesFor = FloatArray(0)
    private var rangesOf: Map<Int, FloatArray>? = null
    private val m3Scratch = FloatArray(9)
    private val ONE3 = floatArrayOf(1f, 1f, 1f)

    /** [a] in a direct buffer for one glBuffer(Sub)Data call. Small uploads (per-frame overlays, lines, dots) reuse
     *  [scratch] instead of an allocateDirect per call; big one-off static uploads get their own buffer so the scratch stays small. */
    private fun floats(a: FloatArray): java.nio.FloatBuffer {
        val n = maxOf(a.size, 1)
        if (n > SCRATCH_MAX_FLOATS) return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(a).also { it.flip() }
        val s = scratch?.takeIf { it.capacity() >= n }
            ?: ByteBuffer.allocateDirect(Integer.highestOneBit(n - 1).coerceAtLeast(512) * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { scratch = it }
        s.clear()
        s.put(a)
        s.flip()
        return s
    }

    private fun program(vs: String, fs: String): Int {
        fun shader(type: Int, src: String): Int {
            val s = glCreateShader(type)
            glShaderSource(s, src)
            glCompileShader(s)
            val ok = IntArray(1)
            glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader compile failed: " + glGetShaderInfoLog(s) }
            return s
        }
        val p = glCreateProgram()
        glAttachShader(p, shader(GL_VERTEX_SHADER, vs))
        glAttachShader(p, shader(GL_FRAGMENT_SHADER, fs))
        glLinkProgram(p)
        ULoc.reset(p)
        val ok = IntArray(1)
        glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Program link failed: " + glGetProgramInfoLog(p) }
        return p
    }
}
