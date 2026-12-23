package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExportFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, "export") }

    @Test fun eachExportHasItsOwnFileUntilItIsDone() {
        val files = ExportFiles(dir)
        val a = files.create(".gcode")
        val b = files.create(".gcode")
        assertNotEquals(a, b)
        files.delete(a)
        assertFalse(a.exists())
        assertTrue(b.exists())
    }

    @Test fun sharesDoNotPileUpAndLeaveARunningSaveAlone() {
        val files = ExportFiles(dir)
        val save = files.create(".gcode")
        val shared = List(4) { files.create(".gcode").also(files::handOut) }
        assertEquals(setOf(save) + shared.takeLast(2), dir.listFiles()!!.toSet())
    }

    @Test fun leftoversOfAnEndedProcessGo() {
        val old = listOf(File(dir, "export1.gcode"), File(tmp.root, "export.gcode"), File(tmp.root, "export.gcode.3mf"))
        dir.mkdirs()
        old.forEach { it.writeText("x") }
        val sent = File(tmp.root, "upload.gcode").apply { writeText("x") }
        ExportFiles(dir).create(".gcode")
        assertTrue(old.none { it.exists() })
        assertTrue(sent.exists())
    }

    @Test fun anOpenedFileIsNotDeleted() {
        val opened = tmp.newFile("opened.gcode")
        ExportFiles(dir).apply { handOut(opened); delete(opened) }
        assertTrue(opened.exists())
    }
}
