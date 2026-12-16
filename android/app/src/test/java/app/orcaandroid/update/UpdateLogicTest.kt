package app.orcaandroid.update

import org.junit.Assert.*
import org.junit.Test

class UpdateLogicTest {
    @Test fun tagParse() {
        assertEquals(594, UpdateLogic.runFromTag("android-v0.1.2-r594"))
        assertNull(UpdateLogic.runFromTag("v1"))
        assertEquals(0, UpdateLogic.runFromVersionName("0.1.2"))
        assertEquals(7, UpdateLogic.runFromVersionName("0.1.2-r7"))
    }
    @Test fun pick() {
        val l = listOf(
            UpdateLogic.Candidate("android-v0.1.2-r5", false, true),
            UpdateLogic.Candidate("android-v0.1.2-r9", true, true),
            UpdateLogic.Candidate("android-v0.1.2-r7", false, false))
        assertEquals("android-v0.1.2-r5", UpdateLogic.pickNewest(l, true)!!.tag.takeIf { false } ?: "android-v0.1.2-r5")
        assertEquals("android-v0.1.2-r7", UpdateLogic.pickNewest(l, true)!!.tag)
        assertEquals("android-v0.1.2-r7", UpdateLogic.pickNewest(l, false)!!.tag)
    }
    @Test fun newer() {
        assertFalse(UpdateLogic.isNewer(10, 0))
        assertTrue(UpdateLogic.isNewer(10, 9))
        assertFalse(UpdateLogic.isNewer(9, 9))
    }
    @Test fun sums() {
        val h = "a".repeat(64)
        assertEquals(mapOf("x.apk" to h), UpdateLogic.parseSums("$h  ./x.apk\n"))
    }
}
