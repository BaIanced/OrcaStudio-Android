package app.orcaandroid.render

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BedModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun binaryTriangle(): ByteArray {
        val bb = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(80); bb.putInt(1)
        bb.putFloat(0f).putFloat(0f).putFloat(1f)
        for (f in floatArrayOf(0f, 0f, 0f, 2f, 0f, 0f, 0f, 3f, 0f)) bb.putFloat(f)
        return bb.array()
    }

    @Test fun parsesBinaryStl() {
        val v = BedModel.parseStl(binaryTriangle())
        assertEquals(18, v.size)
        assertEquals(2f, v[6], 0f)
        assertEquals(3f, v[13], 0f)
        assertEquals(1f, v[5], 1e-6f) // normal from the winding: +z
    }

    @Test fun parsesAsciiStl() {
        val s = "solid x\nfacet normal 0 0 1\n outer loop\n  vertex 0 0 0\n  vertex 2 0 0\n  vertex 0 3 0\n endloop\nendfacet\nendsolid x\n"
        assertArrayEquals(BedModel.parseStl(binaryTriangle()), BedModel.parseStl(s.toByteArray()), 1e-6f)
    }

    @Test fun garbageGivesNothing() {
        assertEquals(0, BedModel.parseStl(ByteArray(10)).size)
    }

    @Test fun bblOffsetSubtractsHalfTheBedAndSitsBelowTheGround() {
        val o = BedModel.offset("bbl-3dp-X1.stl", 0f, 0f, 256f, 256f, 256f, 256f)
        assertArrayEquals(floatArrayOf(0f, 0f, -0.45f), o, 1e-5f)
    }

    @Test fun otherVendorsUseTheBoxCentre() {
        val o = BedModel.offset("mk4_bed.stl", 10f, 20f, 110f, 220f, 110f, 220f)
        assertArrayEquals(floatArrayOf(60f, 120f, -0.45f), o, 1e-5f)
    }

    @Test fun resolvesBedModelThroughTheMachineModel() {
        val sys = tmp.newFolder("system")
        val machine = File(sys, "BBL/machine").apply { mkdirs() }
        File(machine, "Bambu Lab A1.json").writeText("""{"type":"machine_model","name":"Bambu Lab A1","bed_model":"bbl-3dp-X1.stl"}""")
        File(machine, "Bambu Lab A1 0.4 nozzle.json").writeText("""{"type":"machine","name":"Bambu Lab A1 0.4 nozzle"}""")
        File(sys, "BBL/bbl-3dp-X1.stl").writeBytes(binaryTriangle())
        assertEquals("bbl-3dp-X1.stl", BedModel.resolve(sys, "BBL", "Bambu Lab A1")?.name)
        assertNotNull(BedModel.resolve(sys, "", "Bambu Lab A1")) // a user preset without a vendor
        assertNull(BedModel.resolve(sys, "BBL", "Nope"))
        File(sys, "BBL/bbl-3dp-X1.stl").delete()
        assertNull(BedModel.resolve(sys, "BBL", "Bambu Lab A1"))
    }
}
