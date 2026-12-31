package app.orcaandroid.ui.settings

import app.orcaandroid.core.PresetType
import app.orcaandroid.ui.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingGuardsTest {
    @Test fun fixesForKnownMessages() {
        assertEquals(NoticeFix.Option(PresetType.PRINT, "prime_tower_width"),
            noticeFix("The prime tower (about 35 x 35 mm) has no free spot on plate 1: every position would overlap an object."))
        assertEquals(NoticeFix.Option(PresetType.PRINT, "spiral_mode"),
            noticeFix("Spiral (vase) mode does not work when an object contains more than one material."))
        assertEquals(NoticeFix.Option(PresetType.PRINT, "support_type"),
            noticeFix("Variable layer height is not supported with Organic supports."))
        // Print.cpp:2994: painted or placed enforcers with Enable support off.
        assertEquals(NoticeFix.Set("enable_support", "1"),
            noticeFix("Support enforcers are used but support is not enabled. Please enable support."))
        assertEquals(NoticeFix.Go(Screen.MORE), noticeFix("Selected nozzle temperatures are incompatible: PLA, PETG"))
        assertNull(noticeFix("Something unrelated happened"))
    }

    @Test fun whoseSettingSwitchesSupportsOff() {
        fun off(own: Map<String, String>, vararg process: Pair<String, String>) = supportsOff(own) { process.toMap()[it] }
        assertEquals(SupportsOff.PROCESS, off(emptyMap(), "enable_support" to "0", "enforce_support_layers" to "0"))
        assertNull(off(emptyMap(), "enable_support" to "1"))
        // The object's own value counts before the process's.
        assertEquals(SupportsOff.OBJECT, off(mapOf("enable_support" to "0"), "enable_support" to "1"))
        assertNull(off(mapOf("enable_support" to "1"), "enable_support" to "0"))
        // Enforced on the first layers: the object has supports, painted ones too.
        assertNull(off(emptyMap(), "enable_support" to "0", "enforce_support_layers" to "3"))
        assertEquals(SupportsOff.PROCESS, off(mapOf("enforce_support_layers" to "0"), "enable_support" to "0", "enforce_support_layers" to "3"))
        // The values aren't read yet.
        assertNull(off(emptyMap()))
    }

    @Test fun rowLabels() {
        val same = { s: String -> s }
        assertEquals("Cool Plate · First layer", withRow("Cool Plate", "First layer", "k", same))
        assertEquals("Walls", withRow("Walls", "Walls", "k", same))
        assertEquals("Walls", withRow(null, "Walls", "k", same))
        assertEquals("Fan speed-up time", withRow("Fan speed-up time", "", "fan_speedup_time", same))
        assertEquals("hotend_heating_rate", withRow(null, "", "hotend_heating_rate", same))
    }

    @Test fun dangerRules() {
        assertEquals(DangerRule.NOZZLE_TEMP, dangerRule(PresetType.FILAMENT, "nozzle_temperature", "220,320"))
        assertNull(dangerRule(PresetType.FILAMENT, "nozzle_temperature", "300"))
        assertEquals(DangerRule.BED_TEMP, dangerRule(PresetType.FILAMENT, "hot_plate_temp_initial_layer", "120"))
        assertNull(dangerRule(PresetType.FILAMENT, "hot_plate_temp", "110"))
        assertEquals(DangerRule.PRINTER_GEOMETRY, dangerRule(PresetType.PRINTER, "z_offset", "0.1"))
        assertNull(dangerRule(PresetType.PRINT, "z_offset", "0.1"))
        assertNull(dangerRule(PresetType.PRINTER, "machine_start_gcode", "G28"))
        assertNull(dangerRule(PresetType.PRINT, "layer_height", "0.2"))
    }

    @Test fun clumpingDetectionAsksForItsPrimeTower() {
        fun ask(key: String, value: String, tower: String?, detection: String?, type: PresetType = PresetType.PRINT) =
            clumpingQuestion(type, key, value) { mapOf("enable_prime_tower" to tower, "enable_wrapping_detection" to detection)[it] }
        assertEquals(ClumpingQuestion.DETECTION_ON, ask("enable_wrapping_detection", "1", tower = "0", detection = "0"))
        assertEquals(ClumpingQuestion.TOWER_OFF, ask("enable_prime_tower", "0", tower = "1", detection = "1"))
        // The other half is as it should be, or goes the other way.
        assertNull(ask("enable_wrapping_detection", "1", tower = "1", detection = "0"))
        assertNull(ask("enable_wrapping_detection", "0", tower = "0", detection = "1"))
        assertNull(ask("enable_prime_tower", "0", tower = "1", detection = "0"))
        assertNull(ask("enable_prime_tower", "1", tower = "0", detection = "1"))
        assertNull(ask("enable_wrapping_detection", "1", tower = null, detection = "0"))
        assertNull(ask("enable_wrapping_detection", "1", tower = "0", detection = "0", type = PresetType.FILAMENT))
        assertNull(ask("layer_height", "1", tower = "0", detection = "1"))
    }

    @Test fun vendorFixedHidden() {
        assertEquals(false, shownWithoutExpert(PresetType.PRINTER, "printable_area", 0, vendorPrinter = true))
        assertEquals(true, shownWithoutExpert(PresetType.PRINTER, "printable_area", 0, vendorPrinter = false))
        assertEquals(true, shownWithoutExpert(PresetType.PRINTER, "machine_start_gcode", 1, vendorPrinter = true))
        assertEquals(true, shownWithoutExpert(PresetType.PRINT, "printable_area", 0, vendorPrinter = true))
        assertEquals(false, shownWithoutExpert(PresetType.PRINT, "layer_height", 2, vendorPrinter = false))
        assertEquals(false, shownWithoutExpert(PresetType.PRINT, "layer_height", 3, vendorPrinter = false))
    }

    // Elegoo OrangeStorm Giga, as libslic3r serializes the list (escape_strings_cstyle quotes entries with spaces).
    // The empty first entry is quoted only when it is the list's only entry.
    private val giga = ";\"400x0, 810x0, 810x805, 400x805\";\"200x0, 810x0, 810x805, 200x805\";\"200x0, 810x0, 810x805, 200x805\""

    @Test fun parallelHeadsPickTheirExcludeArea() {
        assertEquals("", parallelHeadsExcludeArea("1", "1", giga))
        assertEquals("", parallelHeadsExcludeArea("1", "1", "\"\""))
        assertEquals("400x0,810x0,810x805,400x805", parallelHeadsExcludeArea("1", "2", giga))
        assertEquals("200x0,810x0,810x805,200x805", parallelHeadsExcludeArea("1", "4", giga))
        // Past the list or under one head: no exclude area, as on the desktop.
        assertEquals("", parallelHeadsExcludeArea("1", "5", giga))
        assertEquals("", parallelHeadsExcludeArea("1", "0", giga))
        assertEquals("", parallelHeadsExcludeArea("1", "2", ""))
        // An entry without spaces is not quoted.
        assertEquals("1x2,3x4,5x6", parallelHeadsExcludeArea("1", "2", ";1x2,3x4,5x6"))
    }

    @Test fun noExcludeAreaChangeWithoutParallelHeads() {
        assertNull(parallelHeadsExcludeArea("0", "2", giga))
        assertNull(parallelHeadsExcludeArea(null, "2", giga))
        assertNull(parallelHeadsExcludeArea("1", "two", giga))
        assertNull(parallelHeadsExcludeArea("1", null, giga))
        assertNull(parallelHeadsExcludeArea("1", "2", "\"unclosed"))
        assertEquals(setOf("parallel_printheads_count", "parallel_printheads_bed_exclude_areas"), PARALLEL_HEAD_KEYS)
    }

    @Test fun aChangedHeadCountTakesItsExcludeAreaAlong() {
        val preset = mapOf("support_parallel_printheads" to "1", "parallel_printheads_count" to "1",
            "parallel_printheads_bed_exclude_areas" to giga, "bed_exclude_area" to "")
        val count = "parallel_printheads_count"
        val two = mapOf(count to "2", "bed_exclude_area" to "400x0,810x0,810x805,400x805")
        assertEquals(two, withParallelHeadsArea(setOf(count), mapOf(count to "2"), preset))
        // Back to the preset's count: the area goes back too.
        assertEquals(emptyMap<String, String>(), withParallelHeadsArea(setOf(count), two - count, preset))
        // Another option, or a call that sets the area itself.
        assertEquals(mapOf(count to "2"), withParallelHeadsArea(setOf("printable_height"), mapOf(count to "2"), preset))
        val own = mapOf(count to "2", "bed_exclude_area" to "0x0,9x0,9x9")
        assertEquals(own, withParallelHeadsArea(setOf(count, "bed_exclude_area"), own, preset))
        // No parallel printheads.
        assertEquals(mapOf(count to "2"), withParallelHeadsArea(setOf(count), mapOf(count to "2"), preset - "support_parallel_printheads"))
    }
}
