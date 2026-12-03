package app.orcaandroid.ui

import app.orcaandroid.scad.D3
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import app.orcaandroid.scad.libraryMissing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The render pipeline's pure checks: which empty pieces are meant to be empty, and when OpenSCAD is really not in the build. */
class ScadRenderTest {
    private fun piece(shape: Shape) = ShapeDesign(listOf(shape), nextId = 2).pieces().single().scad

    @Test
    fun blankTextAndMissingFilesArePlaceholders() {
        assertTrue(placeholderPiece(piece(Shape(1, Shape.Kind.TEXT, "T", D3(40.0, 12.0, 3.0), text = ""))))
        assertTrue(placeholderPiece(piece(Shape(1, Shape.Kind.TEXT, "T", D3(40.0, 12.0, 3.0), text = "   "))))
        assertTrue(placeholderPiece(piece(Shape(1, Shape.Kind.MESH, "M", D3(10.0, 10.0, 10.0)))))
        assertTrue(placeholderPiece(piece(Shape(1, Shape.Kind.SKETCH, "S", D3(10.0, 10.0, 10.0)))))
    }

    @Test
    fun realShapesAreNotPlaceholders() {
        assertFalse(placeholderPiece(piece(Shape(1, Shape.Kind.TEXT, "T", D3(40.0, 12.0, 3.0), text = "Hi"))))
        assertFalse(placeholderPiece(piece(Shape(1, Shape.Kind.BOX, "B", D3(10.0, 10.0, 10.0)))))
        assertFalse(placeholderPiece(piece(Shape(1, Shape.Kind.CYLINDER, "C", D3(10.0, 10.0, 10.0)))))
    }

    @Test
    fun aPlaceholderCommentInsideCodeDoesNotCount() {
        assertFalse(placeholderPiece("// (no text)\ncube(1);\n"))
        assertTrue(placeholderPiece("\$fs = 0.4;\n\n// (no text)\n\n"))
        assertFalse(placeholderPiece(""))
    }

    @Test
    fun onlyAMissingLibraryIsNotInBuild() {
        assertTrue(libraryMissing(UnsatisfiedLinkError("dlopen failed: library \"libopenscad.so\" not found")))
        assertTrue(libraryMissing(UnsatisfiedLinkError(
            "dalvik.system.PathClassLoader[DexPathList[...]] couldn't find \"libopenscad.so\"")))
        // libopenscad.so is there but needs a library that isn't.
        assertFalse(libraryMissing(UnsatisfiedLinkError(
            "dlopen failed: library \"libc++_shared.so\" not found: needed by /data/app/x/lib/arm64/libopenscad.so in namespace classloader-namespace")))
        assertFalse(libraryMissing(UnsatisfiedLinkError(
            "No implementation found for int app.orcaandroid.scad.ScadNative.init(java.lang.String, java.lang.String)")))
        assertFalse(libraryMissing(IllegalStateException("OpenSCAD failed to start")))
        assertEquals(false, libraryMissing(UnsatisfiedLinkError()))
    }
}
