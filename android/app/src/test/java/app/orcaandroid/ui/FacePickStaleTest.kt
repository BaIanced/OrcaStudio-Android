package app.orcaandroid.ui

import app.orcaandroid.core.Vec3
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.Dim
import app.orcaandroid.scad.FaceOp
import app.orcaandroid.scad.P2
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign

/** Push / pull: when a face pick (arrow, outline) no longer names a face of the design. */
class FacePickStaleTest {
    private fun op(d: Double) = FaceOp(D3(), D3(0.0, 0.0, 1.0), D3(1.0, 0.0, 0.0), listOf(listOf(P2(0.0, 0.0), P2(1.0, 0.0), P2(0.0, 1.0))), d)
    private fun mesh(id: Int, faces: List<FaceOp> = emptyList()) = Shape(id, Shape.Kind.MESH, "M$id", D3(10.0, 10.0, 10.0), faces = faces)
    private fun box(id: Int) = Shape(id, Shape.Kind.BOX, "B$id", D3(10.0, 10.0, 10.0))
    private fun pick(shapeId: Int, index: Int, o: FaceOp = op(0.0), side: Int? = null) =
        ScadController.FacePick(shapeId, index, o, 0, emptyMap(), listOf(listOf(Vec3(0f, 0f, 0f))), Vec3(0f, 0f, 1f), side)

    @org.junit.Test fun stale_whenThePickedShapeChanged() {
        val a = ShapeDesign(listOf(mesh(1), box(2)))
        val moved = a.copy(shapes = listOf(mesh(1).copy(pos = D3(5.0, 0.0, 0.0)), box(2)))
        org.junit.Assert.assertTrue(ShapeController.pickStale(1, a, moved))
    }

    @org.junit.Test fun notStale_whenAnotherShapeChanged() {
        val a = ShapeDesign(listOf(mesh(1), box(2)))
        val other = a.copy(shapes = listOf(mesh(1), box(2).copy(pos = D3(5.0, 0.0, 0.0))))
        org.junit.Assert.assertFalse(ShapeController.pickStale(1, a, other))
    }

    @org.junit.Test fun stale_whenASliderMoved() {
        // The Customizer path (ScadController.setValue) changes only the dims; a bound shape still moves.
        val a = ShapeDesign(listOf(mesh(1)), listOf(Dim("w", 10.0, 0.0, 50.0)))
        val b = a.withDims(listOf(Dim("w", 20.0, 0.0, 50.0)))
        org.junit.Assert.assertTrue(ShapeController.pickStale(1, a, b))
    }

    @org.junit.Test fun stale_whenTheShapeIsGoneOrNoDesign() {
        val a = ShapeDesign(listOf(mesh(1), box(2)))
        org.junit.Assert.assertTrue(ShapeController.pickStale(1, a, a.copy(shapes = listOf(box(2)))))
        org.junit.Assert.assertTrue(ShapeController.pickStale(1, null, a))
        org.junit.Assert.assertTrue(ShapeController.pickStale(1, a, null))
    }

    @org.junit.Test fun fits_newFaceOnMeshShape() {
        val d = ShapeDesign(listOf(mesh(1)))
        org.junit.Assert.assertTrue(ShapeController.pickFits(pick(1, 0), d))
    }

    @org.junit.Test fun fits_onlyWhileTheOpAtTheIndexIsTheSame() {
        val d = ShapeDesign(listOf(mesh(1, listOf(op(2.0)))))
        org.junit.Assert.assertTrue(ShapeController.pickFits(pick(1, 0, op(2.0)), d))
        // The design moved on (render lag): the pick read distance 3, the design holds 2 now.
        org.junit.Assert.assertFalse(ShapeController.pickFits(pick(1, 0, op(3.0)), d))
    }

    @org.junit.Test fun fits_notWhenShapeGoneOrNoLongerMesh() {
        org.junit.Assert.assertFalse(ShapeController.pickFits(pick(1, 0), ShapeDesign(listOf(box(2)))))
        org.junit.Assert.assertFalse(ShapeController.pickFits(pick(1, 0), ShapeDesign(listOf(box(1)))))
        org.junit.Assert.assertFalse(ShapeController.pickFits(pick(1, 0), null))
    }

    @org.junit.Test fun fits_sideOfABox() {
        val d = ShapeDesign(listOf(box(1)))
        org.junit.Assert.assertTrue(ShapeController.pickFits(pick(1, -1, side = 2), d))
        org.junit.Assert.assertFalse(ShapeController.pickFits(pick(5, -1, side = 2), d))
    }
}
