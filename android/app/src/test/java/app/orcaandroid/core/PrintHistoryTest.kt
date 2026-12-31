package app.orcaandroid.core

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** [PrintHistory]: a reprint sends the file kept here, so an entry must stay with its own file, and old files must go. */
class PrintHistoryTest {
    private val root: File = Files.createTempDirectory("history").toFile()
    private val folder = File(root, "files/history")
    private val history = PrintHistory(FakeContext(root))

    @After fun cleanUp() { root.deleteRecursively() }

    private fun entry(id: String) =
        PrintHistoryEntry(id, 1700000000000, "Part $id", "Printer 0.4", true, 61.5, 12.25, 0.5, listOf("PLA", "PETG"), "", "Part $id.gcode.3mf", null)

    /** The send always writes the same upload file. */
    private fun sent(text: String, name: String = "upload.gcode") = File(root, name).apply { writeText(text) }

    private fun archive(picture: String?) = File(root, "upload.gcode.3mf").apply {
        ZipOutputStream(outputStream()).use { z ->
            z.putNextEntry(ZipEntry("Metadata/plate_1.gcode")); z.write("G1".toByteArray())
            picture?.let { z.putNextEntry(ZipEntry("Metadata/plate_1.png")); z.write(it.toByteArray()) }
        }
    }

    @Test fun anEntryComesBackWithEverythingAndItsOwnFile() {
        history.add(entry("1"), sent("first"))
        history.add(entry("2"), sent("second"))
        val (second, first) = PrintHistory(FakeContext(root)).load()
        assertEquals(entry("1").copy(fileName = first.fileName), first)
        assertEquals("first", history.file(first)!!.readText())
        assertEquals("second", history.file(second)!!.readText())
    }

    @Test fun aBambuArchiveKeepsItsNameAndPicture() {
        val (e) = history.add(entry("1"), archive("png"))
        // DeviceController asks for the trays, and BambuHost names the job, by this ending.
        assertEquals("1.gcode.3mf", e.fileName)
        assertEquals("png", history.thumbnail(e)!!.readText())
        assertNull(history.add(entry("2"), archive(null)).first().thumbnail)
        assertNull(history.add(entry("3"), sent("G1")).first().thumbnail)
    }

    @Test fun theOldestGoWithTheirFiles() {
        repeat(PrintHistory.MAX + 2) { history.add(entry("${100 + it}"), archive("png")) }
        val all = history.load()
        assertEquals((PrintHistory.MAX + 1 downTo 2).map { "${100 + it}" }, all.map { it.id })
        assertEquals((all.flatMap { listOf(it.fileName, it.thumbnail!!) } + "history.json").toSet(), folder.list()!!.toSet())
    }

    @Test fun removingOneLeavesTheOthers() {
        history.add(entry("1"), archive("png"))
        val (second, first) = history.add(entry("2"), archive("png"))
        assertEquals(listOf(first), history.remove(second))
        assertEquals(listOf(first), history.load())
        assertEquals(setOf("1.gcode.3mf", "1.png", "history.json"), folder.list()!!.toSet())
    }

    private fun names() = folder.list()!!.toSet()

    /** The app is ended while the list is written: what reached the disk is only half a file beside the list. */
    @Test fun aListThatIsNotWrittenToTheEndLeavesTheOldOne() {
        history.add(entry("1"), sent("G1"))
        // The write fails as on a full disk: its second file cannot be made.
        File(folder, "history.json.tmp").mkdir()
        assertThrows(Exception::class.java) { history.add(entry("2"), sent("G1")) }
        assertEquals(listOf("1"), history.load().map { it.id })
    }

    @Test fun filesNobodyNamesGoAtTheNextStart() {
        history.add(entry("1"), archive("png"))
        listOf("0.gcode", "0.png", "history.json.tmp").forEach { File(folder, it).writeText("left") }
        val now = System.currentTimeMillis()
        folder.listFiles()!!.forEach { it.setLastModified(now - 60_000) }
        // One the running app just copied, not in the list yet.
        File(folder, "2.gcode").writeText("sending")
        history.removeUnnamed(now - 1000)
        assertEquals(setOf("1.gcode.3mf", "1.png", "history.json", "2.gcode"), names())
    }

    @Test fun aDamagedOrMissingListKeepsNoFiles() {
        history.add(entry("1"), sent("G1"))
        File(folder, "history.json").run { writeText(readText().dropLast(5)) }
        folder.listFiles()!!.forEach { it.setLastModified(1000) }
        history.removeUnnamed(2000)
        assertEquals(setOf("history.json"), names())
        history.add(entry("2"), sent("G1"))
        assertEquals(listOf("2"), history.load().map { it.id })
        File(folder, "history.json").delete()
        folder.listFiles()!!.forEach { it.setLastModified(1000) }
        history.removeUnnamed(2000)
        assertEquals(emptySet<String>(), names())
    }
}
