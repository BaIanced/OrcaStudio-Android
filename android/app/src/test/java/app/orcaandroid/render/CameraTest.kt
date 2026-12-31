package app.orcaandroid.render

import app.orcaandroid.core.Vec3
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The orbit camera's pure state maths: presets, clamps, framing, and the eye geometry.
 * Nothing here touches the GL matrices (`viewProjection`, `ray`, `project`), which need
 * `android.opengl.Matrix` and so cannot run in a plain JVM unit test.
 * Default camera: yaw -60, pitch 40, distance 400, target (100, 100, 0).
 */
class CameraTest {

    private fun assertState(c: Camera, yaw: Float, pitch: Float, distance: Float, tx: Float, ty: Float, tz: Float) {
        val s = c.state()
        assertArrayEquals(floatArrayOf(yaw, pitch, distance, tx, ty, tz), s, 0.01f)
    }

    @Test fun defaults() {
        assertState(Camera(), -60f, 40f, 400f, 100f, 100f, 0f)
    }

    @Test fun presets() {
        // View preset: 0 iso, 1 top, 2 front, 3 left, 4 right, 5 bottom, 6 rear (distance/target untouched).
        val expected = mapOf(
            0 to (-60f to 40f), 1 to (-90f to 89f), 2 to (-90f to 0f), 3 to (180f to 0f),
            4 to (0f to 0f), 5 to (-90f to -89f), 6 to (90f to 0f),
        )
        for ((view, yp) in expected) {
            val c = Camera()
            c.preset(view)
            assertState(c, yp.first, yp.second, 400f, 100f, 100f, 0f)
        }
        // An unknown preset index falls back to iso, like 0.
        val c = Camera()
        c.preset(99)
        assertState(c, -60f, 40f, 400f, 100f, 100f, 0f)
    }

    @Test fun orbitClampsPitch() {
        val c = Camera()
        c.orbit(10f, 100f) // yaw -60 - 10 = -70; pitch 40 + 100 clamps to 89
        assertState(c, -70f, 89f, 400f, 100f, 100f, 0f)
        c.orbit(-20f, -300f) // yaw back to -50; pitch 89 - 300 clamps to -89
        assertState(c, -50f, -89f, 400f, 100f, 100f, 0f)
    }

    @Test fun zoomClampsDistance() {
        val c = Camera()
        c.zoom(2f) // 400 / 2 = 200
        assertEquals(200f, c.state()[2], 1e-3f)
        c.zoom(1000f) // 200 / 1000 = 0.2, clamped to the 5 mm minimum
        assertEquals(5f, c.state()[2], 1e-3f)
        val far = Camera()
        far.zoom(0.001f) // 400 / 0.001 = 400000, clamped to the 10000 mm maximum
        assertEquals(10000f, far.state()[2], 1e-3f)
    }

    @Test fun aimClampsAndLeavesNullsAlone() {
        val c = Camera()
        c.aim(pitch = 120f)
        assertEquals(89f, c.state()[1], 1e-3f)
        c.aim(pitch = -120f)
        assertEquals(-89f, c.state()[1], 1e-3f)
        c.aim(distance = 1f)
        assertEquals(5f, c.state()[2], 1e-3f)
        c.aim(distance = 1e9f)
        assertEquals(10000f, c.state()[2], 1e-3f)
        // Yaw is set unclamped, and arguments left null keep their values.
        c.aim(yaw = 33f)
        assertState(c, 33f, -89f, 10000f, 100f, 100f, 0f)
    }

    @Test fun frameCentresTargetAndFitsDiagonal() {
        // Landscape 200 x 100 viewport: diag = hypot(200, 100) = 223.607; aspect >= 1, so
        // distance = diag * 1.5 + 20 = 355.41. Target is the box centre, z reset to 0.
        val c = Camera()
        c.setViewport(200, 100)
        c.frame(0f, 0f, 200f, 100f)
        assertState(c, -60f, 40f, 355.41f, 100f, 50f, 0f)
        // top = true only changes the pitch to (near) straight down.
        c.frame(0f, 0f, 200f, 100f, top = true)
        assertState(c, -60f, 89f, 355.41f, 100f, 50f, 0f)
        // Portrait: aspect 0.5 < 1, so distance = diag * 1.8 / 0.5 + 20 = 824.98.
        val p = Camera()
        p.setViewport(100, 200)
        p.frame(0f, 0f, 200f, 100f)
        assertState(p, -60f, 40f, 824.98f, 100f, 50f, 0f)
    }

    @Test fun frameFitsTheViewAboveAFloatingCard() {
        // Landscape 200 x 100 with the bottom 50 px covered: the visible half is 50 px, so the fit grows by 100 / 50 = 2:
        // distance = 223.607 * 3 + 20 = 690.82. No inset, or an inset of 0, keeps the plain 355.41.
        val c = Camera()
        c.setViewport(200, 100)
        c.bottomInset = 50
        c.frame(0f, 0f, 200f, 100f)
        assertState(c, -60f, 40f, 690.82f, 100f, 50f, 0f)
        c.bottomInset = 0
        c.frame(0f, 0f, 200f, 100f)
        assertState(c, -60f, 40f, 355.41f, 100f, 50f, 0f)
        // Portrait 100 x 200 (aspect 0.5) is width-bound at 824.98; an inset of 20 px (1.5 * 200 / 180 = 1.67) leaves that.
        val p = Camera()
        p.setViewport(100, 200)
        p.bottomInset = 20
        p.frame(0f, 0f, 200f, 100f)
        assertState(p, -60f, 40f, 824.98f, 100f, 50f, 0f)
    }

    @Test fun frameRebasesTheScaleFloorOnTheCurrentHeight() {
        // A view shortened by the panel (300 px) still holding the floor of the full-height view (600 px) kept the larger
        // scale, so Frame left the plate overflowing the visible part; the floor now follows the height it frames.
        val c = Camera()
        c.setViewport(360, 300)
        c.minScaleHeight = 600
        c.frame(0f, 0f, 256f, 256f, scaleFloor = 0.6f)
        assertEquals(180, c.minScaleHeight)
        // Without a floor to set, it stays as it was.
        val k = Camera()
        k.setViewport(360, 300)
        k.minScaleHeight = 600
        k.frame(0f, 0f, 256f, 256f)
        assertEquals(600, k.minScaleHeight)
    }

    @Test fun fitCentresBoxAndResetsAngles() {
        // Box 0..20 on every axis: centre (10, 10, 10), radius = |(20,20,20)| / 2 = 17.3205.
        // half = tan(35 / 2 deg) * min(1, aspect 2) = 0.31530; distance = 17.3205 / 0.31530 * 1.1 = 60.43.
        val c = Camera()
        c.setViewport(200, 100)
        c.fit(Vec3(0f, 0f, 0f), Vec3(20f, 20f, 20f))
        assertState(c, -60f, 30f, 60.43f, 10f, 10f, 10f)
        // keepAngles keeps the current yaw/pitch (here the right-side preset 0 / 0).
        val k = Camera()
        k.setViewport(200, 100)
        k.preset(4)
        k.fit(Vec3(0f, 0f, 0f), Vec3(20f, 20f, 20f), keepAngles = true)
        assertState(k, 0f, 0f, 60.43f, 10f, 10f, 10f)
    }

    @Test fun focusSnapsYawToNearestSide() {
        // Yaw snaps to the nearest multiple of 90 and pitch levels to 0; the box is then fit.
        val c = Camera()
        c.setViewport(200, 100)
        c.aim(yaw = 100f, pitch = 55f) // round(100 / 90) * 90 = 90
        c.focus(Vec3(0f, 0f, 0f), Vec3(20f, 20f, 20f))
        assertState(c, 90f, 0f, 60.43f, 10f, 10f, 10f)
        val d = Camera()
        d.setViewport(200, 100)
        d.aim(yaw = -100f) // round(-100 / 90) * 90 = -90
        d.focus(Vec3(0f, 0f, 0f), Vec3(20f, 20f, 20f))
        assertEquals(-90f, d.state()[0], 1e-3f)
        assertEquals(0f, d.state()[1], 1e-3f)
    }

    @Test fun eyeAndTowardsEye() {
        // Yaw 0, pitch 0 looks from +X: towardsEye = (cos0*cos0, cos0*sin0, sin0) = (1, 0, 0),
        // and the eye sits one distance along it from the target.
        val c = Camera()
        c.aim(yaw = 0f, pitch = 0f, distance = 100f, target = Vec3(0f, 0f, 0f))
        val t = c.towardsEye()
        assertEquals(1f, t.x, 1e-5f); assertEquals(0f, t.y, 1e-5f); assertEquals(0f, t.z, 1e-5f)
        val e = c.eye()
        assertEquals(100f, e.x, 1e-3f); assertEquals(0f, e.y, 1e-3f); assertEquals(0f, e.z, 1e-3f)
        // Default angles: (cos40*cos-60, cos40*sin-60, sin40) = (0.38302, -0.66341, 0.64279), a unit vector.
        val d = Camera().towardsEye()
        assertEquals(0.38302f, d.x, 1e-4f); assertEquals(-0.66341f, d.y, 1e-4f); assertEquals(0.64279f, d.z, 1e-4f)
        assertEquals(1f, d.length(), 1e-5f)
    }

    @Test fun clipDistances() {
        // Perspective: near = max(1, distance / 50), far = distance * 20 but at least distance + 2000 (no scene). At 400: 8 to 8000.
        val c = Camera()
        assertEquals(8f to 8000f, c.clip())
        c.aim(distance = 10f) // near would be 0.2, floored to 1; far would be 200, less than a bed's diagonal
        assertEquals(1f to 2010f, c.clip())
        // Orthographic: near is always 1; far = (distance + ORTHO_BACK) + ORTHO_BACK = 400 + 10000.
        c.aim(distance = 400f)
        c.perspective = false
        assertEquals(1f to 10400f, c.clip())
    }

    /** 36 plates of a 256 mm bed (1536 mm of beds, 5 gaps of 51.2 mm), the view on a corner plate, level, both ways along the diagonal. */
    @Test fun orthographicViewReachesAcrossThePlateGrid() {
        val c = Camera()
        c.perspective = false
        c.aim(yaw = 45f, pitch = 0f, distance = 400f, target = Vec3(0f, 0f, 0f))
        val (near, far) = c.clip()
        for (side in listOf(-1f, 1f)) {
            val corner = c.towardsEye() * (side * 1792f * 1.414f)
            val depth = (c.eye() - corner).dot(c.towardsEye())
            assertTrue("$side: $depth in $near..$far", depth in near..far)
        }
    }

    /** The same grid, a close-up (50 mm) of the corner plate: the plate at the far corner (2.53 m away) stays in view. */
    @Test fun perspectiveCloseUpReachesAcrossThePlateGrid() {
        val c = Camera()
        c.setScene(0f, 0f, 1792f, 1792f)
        c.aim(yaw = -135f, pitch = 20f, distance = 50f, target = Vec3(5f, 5f, 0f))
        val (near, far) = c.clip()
        assertEquals(1f, near)
        val depth = (c.eye() - Vec3(1792f, 1792f, 0f)).dot(c.towardsEye())
        assertTrue("$depth in $near..$far", depth in near..far)
        // A tall part (300 mm) on the far plate too.
        assertTrue((c.eye() - Vec3(1792f, 1792f, 300f)).dot(c.towardsEye()) <= far)
    }

    @Test fun viewKeyChangesWithEverythingThatMovesThePicture() {
        val c = Camera().apply { setViewport(1000, 800) }
        val changes = listOf<Camera.() -> Unit>(
            { orbit(1f, 0f) }, { orbit(0f, 1f) }, { zoom(1.1f) }, { pan(3f, 0f) }, { aim(target = Vec3(1f, 2f, 3f)) },
            { setViewport(1000, 700) }, { perspective = false }, { minScaleHeight = 900 }, { bottomInset = 50 },
        )
        for ((i, change) in changes.withIndex()) {
            val before = c.viewKey()
            assertEquals(before, c.viewKey())
            c.change()
            org.junit.Assert.assertNotEquals("change $i", before, c.viewKey())
        }
    }

    @Test fun panMovesTargetInViewPlane() {
        // Viewport height 100, distance 400: scale = 2 * 400 * tan(17.5 deg) / 100 = 2.52239 mm per px.
        // At yaw -60 / pitch 40: right = (0.86603, 0.5, 0), up = (-0.32139, 0.55667, 0.76604).
        // pan(10, 0) moves the target by -10 * right * scale = (-21.845, -12.612, 0).
        val c = Camera()
        c.setViewport(100, 100)
        c.pan(10f, 0f)
        assertState(c, -60f, 40f, 400f, 78.155f, 87.388f, 0f)
        // pan(0, 10) moves it by +10 * up * scale = (-8.107, 14.041, 19.323) from the default target.
        val d = Camera()
        d.setViewport(100, 100)
        d.pan(0f, 10f)
        assertState(d, -60f, 40f, 400f, 91.893f, 114.041f, 19.323f)
    }

    /**
     * Screen offset (px, x right / y down) of [p] from the view centre, by a plain pinhole (independent of Camera's matrices):
     * the camera-frame right / up parts over the depth, scaled by height / (2 tan(FOV / 2)).
     */
    private fun screen(c: Camera, p: Vec3, height: Int): Pair<Float, Float> {
        val (yaw, pitch) = c.angles()
        val y = Math.toRadians(yaw.toDouble()); val pi = Math.toRadians(pitch.toDouble())
        val right = Vec3(-kotlin.math.sin(y).toFloat(), kotlin.math.cos(y).toFloat(), 0f)
        val up = Vec3((-kotlin.math.sin(pi) * kotlin.math.cos(y)).toFloat(), (-kotlin.math.sin(pi) * kotlin.math.sin(y)).toFloat(), kotlin.math.cos(pi).toFloat())
        val rel = p - c.eye()
        val depth = -rel.dot(c.towardsEye())
        val k = height / (2f * depth * kotlin.math.tan(Math.toRadians(Camera.FOV / 2.0)).toFloat())
        return rel.dot(right) * k to -rel.dot(up) * k
    }

    @Test fun panAtMovesThatPointExactlyAsFarAsAsked() {
        // The measure steer's follow: a point well in front of the target (depth 250 of 400) must move the 30 / -20 px
        // the dot moves; plain pan() moves it 400 / 250 = 1.6 times as far, which made the dot creep over the surface.
        val near = Vec3(100f, 100f, 0f) + Camera().towardsEye() * 150f
        val c = Camera()
        c.setViewport(1000, 800)
        val (x0, y0) = screen(c, near, 800)
        c.panAt(near, 30f, -20f)
        val (x1, y1) = screen(c, near, 800)
        assertEquals(30f, x1 - x0, 0.01f)
        assertEquals(-20f, y1 - y0, 0.01f)
        val old = Camera()
        old.setViewport(1000, 800)
        old.pan(30f, -20f)
        val (x2, y2) = screen(old, near, 800)
        assertEquals(48f, x2 - x0, 0.05f)
        assertEquals(-32f, y2 - y0, 0.05f)
        // Off-centre and farther than the target, the same holds (a sideways shift moves a whole depth alike).
        val far = Vec3(160f, 40f, 30f) - Camera().towardsEye() * 200f
        val f = Camera()
        f.setViewport(1000, 800)
        val (fx0, fy0) = screen(f, far, 800)
        f.panAt(far, -12f, 7f)
        val (fx1, fy1) = screen(f, far, 800)
        assertEquals(-12f, fx1 - fx0, 0.01f)
        assertEquals(7f, fy1 - fy0, 0.01f)
    }

    @Test fun panAtInOrthoIsPlainPan() {
        val a = Camera().apply { setViewport(1000, 800); perspective = false }
        val b = Camera().apply { setViewport(1000, 800); perspective = false }
        a.panAt(Vec3(10f, 20f, 30f), 25f, 5f)
        b.pan(25f, 5f)
        assertArrayEquals(b.state(), a.state(), 1e-3f)
    }

    @Test fun pxSizerKeepsTheViewItWasTakenIn() {
        // A pick runs on the engine thread after the steered camera moved on: its snap radius stays the one for its ray's view.
        val c = Camera()
        c.setViewport(1000, 800)
        val p = Vec3(120f, 90f, 10f)
        val sizer = c.pxSizer()
        val before = c.pxSize(p)
        assertEquals(before, sizer(p), 1e-6f)
        c.zoomAbout(p, 4f)
        assertEquals(before / 4f, c.pxSize(p), 1e-4f)
        assertEquals(before, sizer(p), 1e-6f)
    }

    @Test fun stateRestoreRoundTrip() {
        val c = Camera()
        c.aim(yaw = 12f, pitch = -34f, distance = 777f, target = Vec3(1f, 2f, 3f))
        val saved = c.state()
        c.preset(1)
        c.zoom(3f)
        c.restore(saved)
        assertArrayEquals(saved, c.state(), 0f)
    }
}
