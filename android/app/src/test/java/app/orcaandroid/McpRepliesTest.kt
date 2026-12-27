package app.orcaandroid

import app.orcaandroid.ai.PresetState
import app.orcaandroid.ai.changedLines
import app.orcaandroid.ai.knobChanges
import app.orcaandroid.ai.presetFollowers
import app.orcaandroid.ai.settingChanges
import app.orcaandroid.ai.slicesCleared
import app.orcaandroid.ai.slotChanges
import app.orcaandroid.ai.towerLines
import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.Plate
import app.orcaandroid.core.Tuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class McpRepliesTest {
    private val preset = mapOf("layer_height" to "0.2", "wall_loops" to "2", "brim_width" to "5")

    private fun settings(before: Map<String, String>, after: Map<String, String>, off: Set<String> = emptySet(), offBefore: Set<String> = emptySet()) =
        settingChanges(before, after, preset, offBefore, off) { _, v -> v }

    @Test fun settingsListOnlyWhatChanged() {
        assertEquals(listOf("wall_loops = 4 (preset: 2)"), settings(mapOf("layer_height" to "0.3"), mapOf("layer_height" to "0.3", "wall_loops" to "4")))
        assertEquals(emptyList<String>(), settings(mapOf("wall_loops" to "4"), mapOf("wall_loops" to "4")))
    }

    @Test fun settingsNameTheReset() {
        assertEquals(listOf("layer_height reset to the preset's 0.2"), settings(mapOf("layer_height" to "0.3", "wall_loops" to "4"), mapOf("wall_loops" to "4")))
    }

    @Test fun settingsSayWhatIsGreyedOut() {
        assertEquals(listOf("brim_width = 8 (preset: 5) - greyed out by other settings, has no effect now"),
            settings(emptyMap(), mapOf("brim_width" to "8"), off = setOf("brim_width")))
        // An older edit that this call put out of effect; one that was greyed out before stays quiet.
        assertEquals(listOf("wall_loops = 0 (preset: 2)", "brim_width (unsaved edit) is greyed out by other settings now"),
            settings(mapOf("brim_width" to "8"), mapOf("brim_width" to "8", "wall_loops" to "0"), off = setOf("brim_width")))
        assertEquals(emptyList<String>(), settings(mapOf("brim_width" to "8"), mapOf("brim_width" to "8"), off = setOf("brim_width"), offBefore = setOf("brim_width")))
    }

    @Test fun clearedSlices() {
        assertNull(slicesCleared(setOf(0), setOf(0)))
        assertEquals("Slice result of plate 1 cleared.", slicesCleared(setOf(0), emptySet()))
        assertEquals("Slice results of plates 1, 3 cleared.", slicesCleared(setOf(2, 0, 1), setOf(1)))
    }

    private val pla = FilamentSlot("PLA", "#FF0000")
    private val petg = FilamentSlot("PETG", "#00FF00")

    @Test fun printerSwitchListsWhatFollowed() {
        val before = PresetState("0.20 A", listOf(pla), listOf("process wall_loops"), setOf(0), 256f, 256f)
        val after = PresetState("0.20 B", listOf(petg, pla), emptyList(), emptySet(), 180f, 180f)
        assertEquals(listOf("Process: 0.20 A -> 0.20 B", "Filament slots: 1 -> 2", "Filament 1: PLA -> PETG",
            "Filament 1 colour: #FF0000 -> #00FF00", "Filament 2: PLA", "Dropped unsaved edits: process wall_loops",
            "Plate size 180 x 180 mm", "Slice result of plate 1 cleared."), presetFollowers(before, after))
    }

    @Test fun thePickedPresetIsNotRepeated() {
        val before = PresetState("0.20 A", listOf(pla), emptyList(), emptySet(), 256f, 256f)
        assertEquals(emptyList<String>(), presetFollowers(before, before.copy(print = "0.16 A"), pickedProcess = true))
        assertEquals(listOf("Filament 1 colour: #FF0000 -> #00FF00"), presetFollowers(before, before.copy(filaments = listOf(petg)), pickedSlot = 0))
    }

    @Test fun slotsAddedAndRemoved() {
        assertEquals(listOf("Filament slots: 1 -> 2.", "Added slot 2 (PETG, #00FF00)."), slotChanges(listOf(pla), listOf(pla, petg), null))
        val edited = petg.copy(overrides = mapOf("nozzle_temperature" to "240"))
        assertEquals(listOf("Filament slots: 2 -> 1.", "Removed slot 2 (PETG, #00FF00) with its unsaved edits nozzle_temperature."),
            slotChanges(listOf(pla, edited), listOf(pla), null))
        assertEquals(listOf("Filament slots: 2 -> 1.", "Removed slot 1 (PLA, #FF0000); later slots moved up."),
            slotChanges(listOf(pla, petg), listOf(petg), 0))
        assertEquals(listOf("Filament slots unchanged: 1."), slotChanges(listOf(pla), listOf(pla), null))
    }

    @Test fun knobsThatMovedOrWereClamped() {
        val knobs = listOf(Tuning.Knob("a", "A", 3f, 1f, 8f, "x"), Tuning.Knob("b", "B", 5f, 0f, 10f), Tuning.Knob("c", "C", 2f, 0f, 2f, " mm"))
        val before = mapOf("a" to 3f, "b" to 5f, "c" to 2f)
        assertEquals(listOf("a = 4x (was 3)", "c = 2 mm (clamped to 0..2)"),
            knobChanges(knobs, before, before + ("a" to 4f), mapOf("a" to 4f, "b" to 5f, "c" to 9f)))
        assertEquals(emptyList<String>(), knobChanges(knobs, before, before, emptyMap()))
    }

    @Test fun primeTowerComesMovesAndGoes() {
        fun plate(tower: FloatArray?) = Plate(0, 0f, 0f, "", 1, emptyList(), null, tower)
        val none = towerLines(listOf(plate(null)))
        val a = towerLines(listOf(plate(floatArrayOf(10f, 20f, 60f, 30.5f, 5f))))
        val b = towerLines(listOf(plate(floatArrayOf(15f, 20f, 60f, 30.5f, 5f))))
        assertEquals(listOf("prime tower of plate 1: x 10, y 20, 60 x 30.5 mm (bed coordinates)"), changedLines(none, a))
        assertEquals(listOf("prime tower of plate 1: x 15, y 20, 60 x 30.5 mm (bed coordinates)"), changedLines(a, b))
        assertEquals(listOf("prime tower of plate 1: removed"), changedLines(a, none))
        assertEquals(emptyList<String>(), changedLines(a, a))
    }
}
