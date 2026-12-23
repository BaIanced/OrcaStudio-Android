package app.orcaandroid.ui

import app.orcaandroid.core.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionInfoTest {
    private val open = SceneState(scene = Scene())

    @Test fun theNameAndUnsavedStateComeBack() {
        val next = open.withSessionInfo(0, "Box", true)
        assertEquals("Box", next.projectName)
        assertTrue(next.projectDirty)
    }

    @Test fun anUnnamedProjectStaysUnnamed() = assertNull(open.withSessionInfo(0, "", true).projectName)

    @Test fun thePlateExists() =
        assertEquals((open.scene.plates.size - 1).coerceAtLeast(0), open.withSessionInfo(9, null, false).activePlate)
}
