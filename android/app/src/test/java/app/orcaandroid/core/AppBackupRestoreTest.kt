package app.orcaandroid.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBackupRestoreTest {
    private val dir: File = Files.createTempDirectory("backup").toFile()
    private val user = File(dir, "data/user")
    private val obn = File(dir, "obn")
    private val plugins = File(dir, "data/orca_plugins/config.json")
    private val work = File(dir, "restore")

    @After fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()) } }
    }.toByteArray()

    private fun stage(vararg entries: Pair<String, String>) =
        AppBackup.stage(zip(*entries), mapOf("user" to user, "obn" to obn), plugins, File(work, "new"))

    private fun put(f: File, text: String) = f.apply { parentFile!!.mkdirs(); writeText(text) }

    @Test fun onlyTheUnchangedFileWithItsPassphraseOpens() {
        val file = ByteArrayOutputStream().also { AppBackup.encrypt("zip".toByteArray(), it, "passphrase".toCharArray()) }.toByteArray()
        fun open(bytes: ByteArray, passphrase: String = "passphrase") = AppBackup.decrypt(bytes.inputStream(), passphrase.toCharArray())
        assertEquals("zip", open(file).decodeToString())
        assertThrows(IOException::class.java) { open(file, "passphrasf") }
        for (at in listOf(0, 5, 21, 33, file.size - 1))
            assertThrows("byte $at", IOException::class.java) { open(file.copyOf().also { it[at] = (it[at] + 1).toByte() }) }
        for (size in listOf(0, 4, 32, 33, file.size - 1)) assertThrows("size $size", IOException::class.java) { open(file.copyOf(size)) }
    }

    @Test fun aLargeFileOfAnotherKindIsNotReadIntoMemory() {
        var read = 0L
        val video = object : java.io.InputStream() {
            override fun read(): Int = 0.also { if (++read > 1 shl 20) throw AssertionError("read on") }
        }
        val e = assertThrows(IOException::class.java) { AppBackup.decrypt(video, "passphrase".toCharArray()) }
        assertEquals("Not an OrcaStudio backup", e.message)
    }

    @Test fun aGoodBackupReplacesAndKeepsOtherFiles() {
        val a = put(File(user, "p/a.json"), "old a")
        val mine = put(File(user, "p/mine.json"), "mine")
        val s = stage("prefs/app_settings.json" to """{"n":{"t":"i","v":3},"f":{"t":"f","v":0.5},"l":{"t":"set","v":["x"]}}""",
            "user/p/a.json" to "new a", "user/q/b.json" to "new b", "obn/obn.conf" to "conf", "plugins/config.json" to "{}",
            "orca_cloud/session.json" to """{"k":"v"}""", "user/../../evil" to "x")
        assertEquals("old a", a.readText())  // nothing is touched while unpacking
        assertEquals(mapOf("app_settings" to mapOf("n" to 3, "f" to 0.5f, "l" to setOf("x"))), s.prefs)
        assertEquals("v", s.session!!.getString("k"))
        AppBackup.replaceFiles(s.files, File(work, "old")) {}
        assertEquals("new a", a.readText())
        assertEquals("mine", mine.readText())
        assertEquals("new b", File(user, "q/b.json").readText())
        assertEquals("conf", File(obn, "obn.conf").readText())
        assertEquals("{}", plugins.readText())
        assertFalse(File(dir, "evil").exists())
    }

    @Test fun anUnreadableEntryChangesNothing() {
        val a = put(File(user, "a.json"), "old a")
        assertThrows(IOException::class.java) { stage("user/a.json" to "new a", "prefs/app_settings.json" to """{"n":{"t":"i","v":"no"}}""") }
        assertThrows(IOException::class.java) { stage("user/a.json" to "new a", "orca_cloud/session.json" to "{") }
        assertEquals("old a", a.readText())
    }

    @Test fun theTokenOfTheAiToolsNeverComesFromAFile() {
        val s = stage("prefs/app_settings.json" to
            """{"ai_token":{"t":"s","v":"known"},"ai_tools":{"t":"b","v":true},"conn:P":{"t":"s","v":"{}"}}""")
        assertEquals(mapOf("app_settings" to mapOf("ai_tools" to true, "conn:P" to "{}")), s.prefs)
    }

    @Test fun anAccountIdThatIsAPathIsRefused() {
        for (id in listOf("../x", "a/b", "..", ".", "a\\\\b", "x".repeat(65)))
            assertThrows(id, IOException::class.java) { stage("orca_cloud/session.json" to """{"user_id":"$id"}""") }
        val id = "0f8fad5b-d9cb-469f-a165-70867728950e"
        assertEquals(id, stage("orca_cloud/session.json" to """{"user_id":"$id"}""").session!!.getString("user_id"))
    }

    @Test fun aFileThatCannotBePlacedBringsTheOldOnesBack() {
        val a = put(File(user, "a.json"), "old a")
        put(File(user, "taken/x.json"), "x")  // a folder where the backup has a file
        val s = stage("user/a.json" to "new a", "user/new.json" to "new", "user/taken" to "file", "user/z.json" to "z")
        assertThrows(IOException::class.java) { AppBackup.replaceFiles(s.files, File(work, "old")) {} }
        assertEquals("old a", a.readText())
        assertEquals("x", File(user, "taken/x.json").readText())
        assertFalse(File(user, "new.json").exists())
        assertFalse(File(user, "z.json").exists())
    }

    @Test fun failingSettingsBringTheOldFilesBack() {
        val a = put(File(user, "a.json"), "old a")
        val s = stage("user/a.json" to "new a", "obn/new.pem" to "pem")
        val e = assertThrows(IOException::class.java) {
            AppBackup.replaceFiles(s.files, File(work, "old")) {
                assertTrue(a.readText() == "new a")
                throw IOException("settings")
            }
        }
        assertEquals("settings", e.message)
        assertEquals("old a", a.readText())
        assertFalse(File(obn, "new.pem").exists())
    }
}
