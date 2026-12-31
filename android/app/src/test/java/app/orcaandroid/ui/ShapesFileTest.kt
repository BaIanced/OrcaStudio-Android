package app.orcaandroid.ui

import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A shape design saved as a .scad file opens in the builder again, unless its code was edited since. */
class ShapesFileTest {
    private val d = ShapeDesign(listOf(ShapeDesign.create(Shape.Kind.CYLINDER, 1, "Peg")), nextId = 2)

    @Test fun aSavedFileOpensInTheBuilder() = assertEquals(d, shapesIn(shapesFile(d, d.toScad())))

    @Test fun codeWrittenByAnotherVersionIsNoEdit() {
        // Another "Round shapes: detail", or an app that writes the helpers differently.
        val older = d.toScad().replace("max(12, min(180", "max(8, min(90")
        assertEquals(d, shapesIn(shapesFile(d, older)))
    }

    @Test fun editedCodeStaysCode() {
        val file = shapesFile(d, d.toScad())
        assertNull(shapesIn(file.replace("20", "21")))
        assertNull(shapesIn("cube(1);\n"))
        assertNull(shapesIn("cube(1);\n// OrcaStudio shapes: not json\n"))
    }

    @Test fun filesSavedBeforeTheHashStillOpen() {
        val old = d.toScad().trimEnd() + "\n\n// OrcaStudio shapes: " + d.encode() + "\n"
        assertEquals(d, shapesIn(old))
        assertNull(shapesIn(old.replace("max(12", "max(8")))
    }
}
