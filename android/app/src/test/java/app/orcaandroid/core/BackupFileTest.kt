package app.orcaandroid.core

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The backup file itself ([AppBackupRestoreTest] covers unpacking it): one written by an older build must still open, and nothing else may. */
class BackupFileTest {
    private val root: File = Files.createTempDirectory("backup-file").toFile()
    private val context = FakeContext(root)
    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    private val process = File(context.filesDir, "data/user/default/process/My process.json")
    private val plugins = File(context.filesDir, "data/orca_plugins/config.json")

    @After fun cleanUp() { root.deleteRecursively() }

    private fun restore(bytes: ByteArray, passphrase: String = PASSPHRASE) = AppBackup.import(context, bytes.inputStream(), passphrase.toCharArray())

    private val saved = mapOf("theme" to "DARK", "undo_limit" to 50, "update_last_check_ms" to 1700000000000L, "panel_width" to 320.5f,
        "match_nozzle" to false, "selected_printers" to setOf("Model A|0.4", "Model B|0.6"))

    @Test fun aBackupOfDecember2026StillOpens() {
        prefs.edit().putString("theme", "LIGHT").putString("printer", "Printer A").apply()
        restore(Base64.getMimeDecoder().decode(DECEMBER_2026))
        assertEquals("the settings are the backup's, with their types, and none of the old ones", saved, prefs.all)
        assertEquals("""{"name":"My process","wall_loops":"4"}""", process.readText())
        assertEquals("""{"plugin":{"on":true}}""", plugins.readText())
        assertEquals("log=0", File(context.noBackupFilesDir, "obn/obn.conf").readText())
        assertFalse("the unpacked copy holds logins", File(context.noBackupFilesDir, "restore").exists())
    }

    @Test fun aNewBackupMovesToAnotherDevice() {
        prefs.edit().putInt("undo_limit", 7).putStringSet("hidden_bed_types", mutableSetOf("Cool Plate")).apply()
        process.apply { parentFile!!.mkdirs(); writeText("mine") }
        File(context.noBackupFilesDir, "obn").mkdirs()
        File(context.noBackupFilesDir, "obn/obn.log").writeText("log")
        val out = ByteArrayOutputStream()
        AppBackup.export(context, out, PASSPHRASE.toCharArray())
        assertFalse("readable without the passphrase", "undo_limit" in String(out.toByteArray(), Charsets.ISO_8859_1))

        val other = File(root, "other")
        val target = FakeContext(other)
        AppBackup.import(target, out.toByteArray().inputStream(), PASSPHRASE.toCharArray())
        assertEquals(prefs.all, target.getSharedPreferences("app_settings", Context.MODE_PRIVATE).all)
        assertEquals("mine", File(target.filesDir, "data/user/default/process/My process.json").readText())
        assertFalse(File(target.noBackupFilesDir, "obn/obn.log").exists())
    }

    @Test fun aWrongPassphraseOrADamagedFileChangesNothing() {
        prefs.edit().putString("theme", "LIGHT").apply()
        val good = Base64.getMimeDecoder().decode(DECEMBER_2026)
        fun refused(bytes: ByteArray, passphrase: String = PASSPHRASE) = assertThrows(IOException::class.java) { restore(bytes, passphrase) }.message!!
        assertTrue(refused(good, "made for a Test").startsWith("Wrong passphrase"))
        assertTrue(refused(good.copyOf(good.size - 1)).startsWith("Wrong passphrase"))
        assertTrue(refused(good.clone().also { it[good.size / 2] = (it[good.size / 2] + 1).toByte() }).startsWith("Wrong passphrase"))
        for (other in listOf(ByteArray(0), good.copyOf(20), "PK".toByteArray() + good)) assertEquals("Not an OrcaStudio backup", refused(other))
        assertEquals(mapOf("theme" to "LIGHT"), prefs.all)
        assertFalse(process.exists() || plugins.exists())
    }

    private companion object {
        const val PASSPHRASE = "made for a test"

        /** Written by [AppBackup.export] with [PASSPHRASE]; everything in it is made up. Never replace it: a change it does not survive locks users out. */
        const val DECEMBER_2026 = """
T1NCSzFc4pXy2OUno8Nn22RODrD5u4X6TE6Z7v0vyCQyRndLa8N1Lc7KjUPHSi8NLeprgRl96Ti/1L1s6o1PzfkwGurXOX7EtkO1PtuTdh56Kpiwy3jMm+snjAobTFCFUiEPKIyH1t2N
gzaAX1mZvT3gPHSP8vT8GZ7i1JSahzeMwNUeknKNvxBMpKB3GSvb0YWxmpS63qTYFrZ2Kjhj2QHra4mKGgZkJTydbksVGbagLmlhye+MGZ1wlmmYd1ZvCSB6rOoa9fSjo0avl+UWUjDh
hIdb6wzoNRa7JdHuZZSNE7p9XNEDpGU7fOF6TRZcYp10BQuYwG74QRXjXvbJ/qNYkf8+j919lp1tS45ZC9c7BWASZX0aq+QJRSGIhHmBLf/iNSe4zon4Feon+IzUaLSk/nqteRY8iZje
+NLZ+wMxhJu4BYOphqMuGBbFlrDWrrbiwi6hq3SZnSD7SFcGmEOB898QsMnSRhR/kTBz9AYaAbzfmszLFYSNHgFbqAygmVSteGTuFLDgeuyPd0ryuTKymIeDA4rGVft/qy0giCqXrj9r
5T7DlB6ciJzqTh/Gxhy3i4J0wjQKI8dIr1AzjSXhBpWQS5PtuczUKzKAUyc221C+QX5AlW8mT7+a8PmX9RDkUwr9nLEpYqCpUcEMjOA4UT+Ow2cGR8VwGFt2fJmVl5fiolV8KJBlOqI2
k1wlddkPDud5wrcXe6GT3bjYQXbfeZyVR4N5TTL2odoxmnJ9paFWtvGu/de+dE8nSQGhS/lclViOFKNc0XsvDTttY9Sn4VPaiBXA0j4b252zW1KhTpvJigBXdGIu8ZlpMj6qPmuuoBqu
XNs39vx9PDMD9UDrRVe49sNoCW8Uk8b0/e9JEl0+LbN0LMUQbOf2PcCh20c2TUsfxqpIroZeIvM+If3ntPt+DHD30P5ysn/ktGygzpc9czCIBzjknCsZ4xOViux8nddxdyU1m5ewgK9j
ZbmslqmwEX8AXfZjuz6B/4pY6BgrrU66MfnLbG8PQGN+xRggr5GRWg7GIrM7vH9PNvRn2tQwF2QaRR9KM8gvkbrooUjfN9Nvxp5PK5g7vtJDl0V8C2eEruYMgUDmt3eLGE3s9sa9Nq36
+lMrQgYM/w==
"""
    }
}
