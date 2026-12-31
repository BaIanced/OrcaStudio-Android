package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetRef
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterInfo
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.ProjectInfo
import app.orcaandroid.core.TraySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What an opened project does to the printer and the filament slots: its objects name the slots by number, and the user's own must not go unasked. */
class OpenProjectTest {
    private val printers = listOf("A 0.4", "B 0.4").map { PrinterInfo(it, "V", it, 0.4, true) }
    private val red = FilamentSlot("PLA", "#FF0000")
    private val green = FilamentSlot("PETG", "#00FF00")
    private val blue = FilamentSlot("ABS", "#0000FF", mapOf("nozzle_temperature" to "250"))

    @Test fun anOpenedProjectKeepsTheUsersPrinter() {
        assertEquals(ProjectPrinter("A 0.4", true), projectPrinter("B 0.4", "A 0.4", printers, restore = false))
        assertEquals(ProjectPrinter("A 0.4", false), projectPrinter("A 0.4", "A 0.4", printers, restore = false))
        assertEquals("a file that names none", ProjectPrinter("A 0.4", false), projectPrinter("", "A 0.4", printers, restore = false))
        assertEquals("no printer yet: the project's", ProjectPrinter("B 0.4", false), projectPrinter("B 0.4", null, printers, restore = false))
        assertEquals("one that is not installed", ProjectPrinter(null, false), projectPrinter("C 0.4", null, printers, restore = false))
    }

    @Test fun theSessionBringsItsPrinterBack() {
        assertEquals(ProjectPrinter("B 0.4", false), projectPrinter("B 0.4", "A 0.4", printers, restore = true))
        assertEquals("gone since", ProjectPrinter("A 0.4", false), projectPrinter("C 0.4", "A 0.4", printers, restore = true))
    }

    @Test fun theProjectsSlots() {
        val info = ProjectInfo("", "", listOf("PLA", "PETG", "ABS"), emptyMap(), listOf(emptyMap(), mapOf("fan" to "1")), listOf("#FF0000", ""))
        val slots = info.slots()
        assertEquals(listOf("PLA", "PETG", "ABS"), slots.map { it.preset })
        assertEquals(listOf(emptyMap(), mapOf("fan" to "1"), emptyMap()), slots.map { it.overrides })
        assertEquals("#FF0000", slots[0].color)
        assertTrue("each has a colour", slots.all { !it.color.isNullOrBlank() })
    }

    @Test fun theUserIsAskedOnlyWhenTheSlotsDiffer() {
        assertFalse("edits alone are no other filament", slotsDiffer(listOf(red, blue), listOf(red, blue.copy(overrides = emptyMap()))))
        assertTrue(slotsDiffer(listOf(red), listOf(red.copy(color = "#FFFFFF"))))
        assertTrue(slotsDiffer(listOf(red), listOf(red, green)))
        assertFalse("a project without filaments", slotsDiffer(listOf(red), emptyList()))
        assertFalse("a first start", slotsDiffer(emptyList(), listOf(red)))
    }

    @Test fun theUsersChoice() {
        assertEquals(listOf(red, green), chosenSlots("project", listOf(blue), listOf(red, green)))
        // A part on the project's slot 3 needs a slot 3.
        assertEquals(listOf(red, blue, blue), chosenSlots("mine", listOf(red, blue), listOf(green, green, green)))
        // The user's own that the project has no use for stay too.
        assertEquals(listOf(red, green, blue), chosenSlots("mine", listOf(red, green, blue), listOf(blue)))
        // The project's numbers stay; what both have is there once.
        assertEquals(listOf(red, green, blue), chosenSlots("both", listOf(green.copy(color = "#00ff00", overrides = mapOf("x" to "1")), blue), listOf(red, green)))
    }

    /** A mix names its parts by slot number, and behind the project's slots those are others. */
    @Test fun aMixOfMineKeepsItsPartsBehindTheProjects() {
        fun mix(components: String, ratios: String = "0.250,0.750") = FilamentSlot("PLA", "#884400", mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to components, Mix.RATIOS to ratios))
        val white = FilamentSlot("TPU", "#FFFFFF")
        assertEquals(listOf(white, red, green, mix("2,3")), chosenSlots("both", listOf(red, green, mix("1,2")), listOf(white)))
        assertEquals("a part the project has too", listOf(white, green, red, mix("3,2")), chosenSlots("both", listOf(red, green, mix("1,2")), listOf(white, green)))
        assertEquals("two parts of one filament: no mix", mix("1,2").copy(overrides = emptyMap()), chosenSlots("both", listOf(red, red, mix("1,2")), listOf(red)).last())
        assertEquals("mine alone: as they were", mix("1,2"), chosenSlots("mine", listOf(red, green, mix("1,2")), listOf(white)).last())
    }

    /** The slot had a mix of the same preset when the project was opened: its parts would have printed in the wrong filaments. */
    @Test fun theProjectSaysWhichSlotsAreMixes() {
        val setup = PrinterSetup(emptyList(), listOf(PresetRef("PLA", "V", true)), FloatArray(0), 0f, "", "PLA", emptyList(), "")
        val mix = mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to "1,2", Mix.RATIOS to "0.500,0.500")
        val d = DeviceState(setup = setup, filaments = listOf(red, red, red.copy(overrides = mix)))
        val own = mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to "1,3", Mix.RATIOS to "0.300,0.700")
        fun open(vararg edits: Map<String, String>) = d.withProject(ProjectInfo("", "", edits.map { "PLA" }, emptyMap(), edits.asList(), edits.map { "#FF0000" }).slots(), emptyMap()).filaments.map { it.overrides }
        val no = mapOf(Mix.IS_MIXED to "0")
        assertEquals(listOf(emptyMap(), emptyMap(), mapOf("fan" to "1")), open(no, no, no + ("fan" to "1")))
        assertEquals(listOf(emptyMap(), own, emptyMap()), open(no, own, no))
    }

    @Test fun theSlotsAndEditsInTheApp() {
        val setup = PrinterSetup(emptyList(), listOf("PLA", "PETG").map { PresetRef(it, "V", true) }, FloatArray(0), 0f, "", "PLA", emptyList(), "")
        val tray = TraySource("s/0/1", "GFG00 #00FF00", "PETG")
        // As selectPrinterNow left it: the tray and the look the slot had before.
        val d = DeviceState(setup = setup, filaments = listOf(red, green.copy(source = tray, look = "SILK")), overrides = mapOf(PresetType.PRINT to mapOf("a" to "1")))
        val out = d.withProject(listOf(red.copy(source = tray), green.copy(overrides = mapOf("fan" to "1")), blue), mapOf("walls" to "4"))
        assertNull("the tray belongs to the app's slot, not to the file", out.filaments[0].source)
        assertEquals(green.copy(source = tray, look = "SILK", overrides = mapOf("fan" to "1")), out.filaments[1])
        assertEquals("not for this printer: the first slot's filament", blue.copy(preset = "PLA"), out.filaments[2])
        assertEquals(mapOf("walls" to "4"), out.overrides[PresetType.PRINT])
        val none = d.withProject(emptyList(), emptyMap())
        assertEquals(d.filaments to d.overrides, none.filaments to none.overrides)
        // Another filament in the slot now: its tray is not this one's.
        assertNull(d.withProject(listOf(red, red), emptyMap()).filaments[1].source)
    }
}
