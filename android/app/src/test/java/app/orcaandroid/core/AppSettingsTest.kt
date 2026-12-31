package app.orcaandroid.core

import android.content.Context
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrinterConnection
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What [AppSettings] remembers per printer: a mix-up here sends a print to another printer or slices with other filaments. */
class AppSettingsTest {
    private val root: File = Files.createTempDirectory("settings").toFile()
    private val context = FakeContext(root)
    private val settings = AppSettings(context)
    /** The settings as the next start reads them. */
    private val next get() = AppSettings(context)

    private val workshop = PrinterConnection(HostType.BAMBU, "printer-a.local", "code-a", "http://page.local:8000", "SERIAL-A")
    private val office = PrinterConnection(HostType.MOONRAKER, "http://printer-b.local:7125/", "key-b")

    @After fun cleanUp() { root.deleteRecursively() }

    private fun stored(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE).all

    @Test fun eachPrinterKeepsItsOwnConnection() {
        settings.setConnection("Printer A", workshop)
        settings.setConnection("Printer B", office)
        assertEquals(workshop, next.connection("Printer A"))
        assertEquals(office, next.connection("Printer B"))
        assertNull(next.connection("Printer C"))
        settings.setConnection("Printer A", null)
        assertNull(next.connection("Printer A"))
        assertEquals(office, next.connection("Printer B"))
    }

    @Test fun aUserPresetSharesTheConnectionOfItsPrinter() {
        settings.setConnection("Printer A", workshop)
        settings.setPrinterBase("My A", "Printer A")
        assertEquals(workshop, next.connection("My A"))
        // Set from either of them, it is the same printer's.
        settings.setConnection("My A", office)
        assertEquals(office, next.connection("Printer A"))
        settings.setPrinterBase("My A", "")
        assertNull(next.connection("My A"))
    }

    /** A preset that had a connection of its own before it was known to belong to a printer. */
    @Test fun anOlderConnectionOfAUserPresetIsUsedUntilThePrinterHasOne() {
        settings.setConnection("My A", workshop)
        settings.setPrinterBase("My A", "Printer A")
        assertEquals(workshop, next.connection("My A"))
        settings.setConnection("Printer A", office)
        assertEquals(office, next.connection("My A"))
        // Removed from the preset, neither comes back.
        settings.setConnection("My A", null)
        assertNull(next.connection("My A"))
        assertNull(next.connection("Printer A"))
    }

    /** app_settings goes into the system's cloud backup, secure_settings does not. */
    @Test fun accessCodesAndTheTokenStayOutOfTheBackedUpFile() {
        settings.setConnection("Printer A", workshop)
        val token = settings.aiToken
        // Before the next start, which would move them.
        assertTrue(stored("app_settings").values.none { it.toString().contains("code-a") || it.toString().contains(token) })
        assertTrue(stored("secure_settings").values.any { it.toString().contains("code-a") })
        assertEquals(token, next.aiToken)
        val android = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/jni/EngineCalls.cpp").isFile }
        for (rules in File(android, "app/src/main/res/xml").listFiles { f -> "cloud-backup" in f.readText() || "full-backup-content" in f.readText() }!!.also { assertTrue(it.isNotEmpty()) })
            assertEquals(rules.name, Regex("</(cloud-backup|device-transfer|full-backup-content)>").findAll(rules.readText()).count(),
                Regex("""<exclude\s+domain="sharedpref"\s+path="secure_settings.xml"""").findAll(rules.readText()).count())
    }

    private val mixed = mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to "1,2", Mix.RATIOS to "0.250,0.750")
    private val slots = listOf(
        FilamentSlot("PLA", "#FF7F27", source = TraySource("SERIAL-A/0/1", "GFA00 #FF7F27", "Generic PLA"), look = "SILK"),
        FilamentSlot("PETG", null),
        FilamentSlot("PLA", "#808080", mixed),
    )

    @Test fun theFilamentSlotsComeBack() {
        settings.setLastFilaments("Printer A", slots)
        settings.setLastFilaments("Printer B", slots.take(1))
        assertEquals(slots, next.lastFilaments("Printer A"))
        assertEquals(slots.take(1), next.lastFilaments("Printer B"))
        settings.setPrinterBase("My A", "Printer A")
        assertEquals(slots, next.lastFilaments("My A"))
        assertEquals(emptyList<FilamentSlot>(), next.lastFilaments("Printer C"))
    }

    /** A forgotten temperature edit would print with it weeks later, on slots that no longer show it as an edit. */
    @Test fun unsavedFilamentEditsEndWithTheApp() {
        val edits = mapOf("nozzle_temperature" to "250")
        settings.setLastFilaments("Printer A", listOf(slots[0].copy(overrides = edits), slots[2].copy(overrides = mixed + edits)))
        assertEquals(listOf(emptyMap(), mixed), next.lastFilaments("Printer A").map { it.overrides })
    }

    @Test fun picksForTraysAndNozzlesComeBack() {
        val picks = mapOf("SERIAL-A/0/1" to ("GFA00 #FF7F27" to "My PLA"), "SERIAL-A/255/0" to ("GFG99 #FFFFFF" to "My PETG"))
        settings.trayPicks = picks
        settings.installedNozzles = mapOf("Model A" to 0.4f, "Model B" to 0.6f)
        assertEquals(picks, next.trayPicks)
        assertEquals(mapOf("Model A" to 0.4f, "Model B" to 0.6f), next.installedNozzles)
    }

    @Test fun recentFilesAreUniqueAndNewestFirst() {
        repeat(14) { settings.addRecent(RecentFile("content://f/$it", "$it.3mf", it % 2 == 0, it.toLong())) }
        settings.addRecent(RecentFile("content://f/5", "5 again.3mf", true, 99))
        val all = next.recents
        assertEquals(listOf("5 again.3mf") + (13 downTo 2).filter { it != 5 }.map { "$it.3mf" }, all.map { it.name })
        assertEquals(RecentFile("content://f/13", "13.3mf", false, 13), all[1])
    }

    @Test fun unreadableEntriesAreIgnored() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit()
            .putString("filaments:Printer A", "[{}]").putString("tray_picks", "x").putString("installed_nozzles", "[").putString("recents", "{").apply()
        context.getSharedPreferences("secure_settings", Context.MODE_PRIVATE).edit().putString("conn:Printer A", "{").apply()
        assertEquals(emptyList<FilamentSlot>(), next.lastFilaments("Printer A"))
        assertNull(next.connection("Printer A"))
        assertTrue(next.trayPicks.isEmpty() && next.installedNozzles.isEmpty() && next.recents.isEmpty())
    }
}
