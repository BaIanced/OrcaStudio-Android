package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.LayerGcode
import app.orcaandroid.core.LayerRange
import app.orcaandroid.core.Mix
import app.orcaandroid.core.ObjectIds
import app.orcaandroid.core.PresetRef
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.TraySource
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filament slots go and come back with the scene that names them: a removal, its undo and its redo. */
class SlotRemovalTest {
    private val red = FilamentSlot("A", "#FF0000")
    private val green = FilamentSlot("B", "#00FF00", mapOf("nozzle_temperature" to "230"))
    private val blue = FilamentSlot("C", "#0000FF")
    private val mix = FilamentSlot("A", "#777700", mapOf(Mix.IS_MIXED to "1", Mix.COMPONENTS to "1,2", Mix.RATIOS to "0.500,0.500"))

    private fun state(slots: List<FilamentSlot> = listOf(red, green, blue), edits: Map<String, String> = emptyMap(), preset: Map<String, String> = emptyMap()) =
        UiState().let { it.copy(device = it.device.copy(filaments = slots, overrides = mapOf(PresetType.PRINT to edits), presetValues = mapOf(PresetType.PRINT to preset))) }
            .withRemovedSlots(Scene())

    /** Removes [slots] as PresetController does: noted first, then the engine's scene takes them. */
    private fun UiState.remove(vararg slots: Int): UiState = removing(slots.asList()).let { (s, ids) -> s.withRemovedSlots(Scene(removedSlots = device.removedSlots.orEmpty() + ids)) }
    private fun UiState.at(vararg removals: Int) = withRemovedSlots(Scene(removedSlots = removals.asList()))
    private val UiState.edits get() = device.overrides[PresetType.PRINT].orEmpty()

    @Test fun undoBringsTheSlotBackAndRedoTakesItAgain() {
        val before = state(edits = mapOf("support_filament" to "2", "brim_filament_id" to "3"), preset = mapOf("outer_wall_filament_id" to "3"))
        val gone = before.remove(1)
        assertEquals(listOf(red, blue), gone.device.filaments)
        assertEquals(mapOf("support_filament" to "0", "brim_filament_id" to "2", "outer_wall_filament_id" to "2"), gone.edits)
        val back = gone.at()
        assertEquals(before.device.filaments, back.device.filaments)
        assertEquals(before.edits, back.edits)
        assertEquals(gone.device.filaments to gone.edits, back.at(1).device.filaments to back.at(1).edits)
        assertTrue(gone.workspace.projectDirty && back.workspace.projectDirty)
    }

    /** The first scene a window sees may be without slots already: the window's slots are the ones that are left. */
    @Test fun theFirstSceneTakesNothing() {
        val s = UiState().let { it.copy(device = it.device.copy(filaments = listOf(red, blue))) }.withRemovedSlots(Scene(removedSlots = listOf(4)))
        assertEquals(listOf(red, blue), s.device.filaments)
        assertSame(s, s.withRemovedSlots(Scene(removedSlots = listOf(4))))
        // A new removal never gets the id of one the engine still knows.
        assertEquals(listOf(5), s.removing(listOf(0)).second)
    }

    @Test fun aMixComesBackWithItsParts() {
        val before = state(listOf(red, green, blue, mix))
        val gone = before.remove(0)
        assertFalse(Mix.isMixed(gone.device.filaments.last()))
        assertEquals(before.device.filaments, gone.at().device.filaments)
        // Its colour was the mix's own, unless the user gave it another one since.
        val named = gone.copy(device = gone.device.copy(filaments = gone.device.filaments.dropLast(1) + gone.device.filaments.last().copy(color = "#ABCDEF")))
        assertEquals(mix.copy(color = "#ABCDEF"), named.at().device.filaments.last())
        // Mixed anew since: that stays, by its new numbers.
        val other = gone.copy(device = gone.device.copy(filaments = listOf(green, blue, mix.copy(preset = "C"))))
        assertEquals("2,3", other.at().device.filaments.last().overrides[Mix.COMPONENTS])
        // Another filament in its place since (an AMS sync): no mix.
        val synced = gone.copy(device = gone.device.copy(filaments = listOf(green, blue, FilamentSlot("D", "#777700"))))
        assertEquals(listOf(red, green, blue, FilamentSlot("D", "#777700")), synced.at().device.filaments)
    }

    @Test fun flushingVolumesSetByHandComeBackWithTheSlot() {
        val before = state(edits = mapOf("flush_volumes_matrix" to "0,12,13,21,0,23,31,32,0"))
        val gone = before.remove(0)
        assertEquals("0,23,32,0", gone.edits["flush_volumes_matrix"])
        assertEquals(before.edits, gone.at().edits)
        // Typed again for the two that were left: not for three.
        val typed = gone.copy(device = gone.device.copy(overrides = mapOf(PresetType.PRINT to mapOf("flush_volumes_matrix" to "0,99,99,0"))))
        assertEquals(emptyMap<String, String>(), typed.at().edits)
        val two = state(listOf(red, green), mapOf("flush_volumes_matrix" to "0,12,21,0"))
        assertEquals(two.edits, two.remove(1).at().edits)
    }

    @Test fun whatChangedSinceStays() {
        val gone = state(edits = mapOf("support_filament" to "3")).remove(0)
        val changed = gone.withOverrides(PresetType.PRINT, 0) { it + ("brim_filament_id" to "2") + ("wall_loops" to "4") }
            .let { it.copy(device = it.device.copy(filaments = listOf(green.copy(color = "#123456"), blue, mix.copy(overrides = emptyMap())))) }
        val back = changed.at()
        assertEquals(listOf(red, green.copy(color = "#123456"), blue, mix.copy(overrides = emptyMap())), back.device.filaments)
        assertEquals(mapOf("support_filament" to "3", "brim_filament_id" to "3", "wall_loops" to "4"), back.edits)
    }

    /** The engine refuses every setting while a slot names a preset it does not have. */
    @Test fun aSlotWhosePresetIsGoneComesBackWithTheDefault() {
        val gone = state().remove(1)
        val setup = PrinterSetup(emptyList(), listOf("A", "C").map { PresetRef(it, "", true) }, FloatArray(0), 200f, "", "A", emptyList(), "")
        val back = gone.copy(device = gone.device.copy(setup = setup)).at()
        assertEquals(listOf(red, FilamentSlot("A", "#00FF00"), blue), back.device.filaments)
    }

    @Test fun severalSlotsAreOneStep() {
        val before = state(listOf(red, green, blue, mix))
        val gone = before.remove(3, 2)
        assertEquals(listOf(1, 2), gone.device.removedSlots)
        assertEquals(listOf(red, green), gone.device.filaments)
        assertEquals(before.device.filaments, gone.at().device.filaments)
        assertEquals(before.device.filaments, before.remove(0, 0).at().device.filaments)
        // A discarded visit: one removal back, another one instead.
        val (noted, ids) = gone.at(1).removing(listOf(0))
        assertEquals(listOf(green, blue), noted.at(1, ids.single()).device.filaments)
        assertEquals(listOf(red, green), noted.at(1, ids.single()).at(1, 2).device.filaments)
    }

    /** The app takes the last slots out first and then sets what the printer has; an undo brings the others back behind these. */
    @Test fun aSyncWithFewerSlotsIsOneStep() {
        val synced = FilamentSlot("S", "#123456")
        val gone = state().remove(2, 1)
        val now = gone.withFilaments(listOf(synced))
        assertEquals(listOf(synced, green, blue), now.at().device.filaments)
        assertEquals(listOf(synced), now.at().withRemovedSlots(Scene(removedSlots = now.device.removedSlots.orEmpty())).device.filaments)
    }

    @Test fun slotsPastThoseOfAnotherPrinter() {
        val setup = PrinterSetup(emptyList(), listOf("A", "B").map { PresetRef(it, "", true) }, FloatArray(0), 200f, "", "A", emptyList(), "")
        val past = listOf(red, green.copy(source = TraySource("S/0/1", "x", "B")), mix, blue).slotsPast(1, setup)
        assertEquals(listOf("B", "A", "A"), past.map { it.preset })
        assertEquals(listOf(emptyMap(), mix.overrides, emptyMap()), past.map { it.overrides })
        assertTrue(past.all { it.source == null })
        assertEquals(emptyList<FilamentSlot>(), listOf(red).slotsPast(3, setup))
    }

    @Test fun oneSlotStays() {
        val (s, ids) = state(listOf(red, green)).removing(listOf(1, 0, 7))
        assertEquals(listOf(1), ids)
        assertEquals(1, s.device.slotRemovals.getValue(1).slot)
        assertEquals(2, s.device.filaments.size)
    }

    @Test fun theOpenSlotAndTheBrushKeepTheirFilament() {
        val s = state().let { it.copy(device = it.device.copy(activeFilament = 2), workspace = it.workspace.copy(tool = Tool.Paint("color", 3, 3f, hidden = 0b101, locked = 0b110))) }
        val gone = s.remove(1)
        assertEquals(1, gone.device.activeFilament)
        assertEquals(Tool.Paint("color", 2, 3f, hidden = 0b11, locked = 0b10), gone.workspace.tool)
        assertEquals(2, gone.at().device.activeFilament)
        assertEquals(Tool.Paint("color", 3, 3f, hidden = 0b101, locked = 0b100), gone.at().workspace.tool)
        assertEquals(1, (s.remove(2).workspace.tool as Tool.Paint).state)
        // Support painting: 2 is "block", no filament.
        val supports = s.copy(workspace = s.workspace.copy(tool = Tool.Paint("support", 2, 3f)))
        assertEquals(2, (supports.remove(0).workspace.tool as Tool.Paint).state)
    }

    private fun obj(i: Int, name: String, module: String = "") = SceneObject(i, name, 1, emptyMap(), emptyList(), emptyList(), emptyList(), false, module)
    private fun design(vararg filaments: Int) = ScadDesign("d.scad", "x", mapOf("w" to 5.0), pieces = true,
        shapes = ShapeDesign(filaments.mapIndexed { i, f -> Shape(i + 1, Shape.Kind.BOX, "s$i", D3(10.0, 10.0, 10.0), filament = f) }, nextId = 9))
    private fun scene(d: ScadDesign, vararg removed: Int) = Scene(objects = listOf(obj(0, "plain"), obj(1, "d", d.encode())), removedSlots = removed.asList())

    @Test fun designsFollow() {
        val s = scene(design(1, 3, 2, 0))
        val now = s.designsWithout(listOf(1))
        assertEquals(setOf(1), now.keys)
        // The removed one becomes the first, as the part does in the engine.
        assertEquals(design(1, 2, 1, 0).shapes, ScadDesign.of(obj(0, "d", now.getValue(1)))!!.shapes)
        assertEquals(s.objects[1].module.replace("\"filament\":3", "\"filament\":-").replace("\"filament\":2", "\"filament\":1").replace("\"filament\":-", "\"filament\":2"), now.getValue(1))
        assertTrue(s.designsWithout(listOf(3)).isEmpty())
    }

    @Test fun theOpenDesignFollowsItsObject() {
        val was = scene(design(1, 3, 2))
        fun open(d: ScadDesign) = state().let { it.copy(workspace = it.workspace.copy(scene = was), design = it.design.copy(scad = ScadEditorState("d", "d.scad", "", shapes = d.shapes, onPlate = "d", onPlateAt = 1))) }
        fun UiState.shapes() = design.scad!!.shapes!!.shapes.map { it.filament }
        val gone = open(design(1, 3, 2)).removing(listOf(1)).first.withRemovedSlots(scene(design(1, 2, 1), 1))
        assertEquals(listOf(1, 2, 1), gone.shapes())
        // Back as the object has it: the numbers alone could not tell which of the two ones was the removed filament.
        val there = gone.copy(workspace = gone.workspace.copy(scene = scene(design(1, 2, 1), 1)))
        assertEquals(listOf(1, 3, 2), there.withRemovedSlots(was).shapes())
        // An edit that is not on the plate yet stays, with its numbers moved.
        assertEquals(listOf(2, 0), open(design(3, 0)).removing(listOf(1)).first.withRemovedSlots(scene(design(1, 2, 1), 1)).shapes())
        // Nothing to move: the same design, which the builder's own undo goes by.
        val plain = open(design(1, 0))
        assertSame(plain.design, plain.removing(listOf(2)).first.withRemovedSlots(scene(design(1, 3, 2), 1)).design)
        assertNull(state().remove(0).design.scad)
    }

    /** Designs no scene has: a removal and its undo give them back as they were, the removed filament's shapes too. */
    @Test fun designsOfNoSceneFollow() {
        fun d(vararg f: Int) = design(*f).shapes!!
        fun ShapeDesign.numbers() = shapes.map { it.filament }
        val (noted, ids) = state().removing(listOf(1))
        val gone = noted.slotsMove(Scene(removedSlots = ids))!!
        val back = noted.withRemovedSlots(Scene(removedSlots = ids)).slotsMove(Scene())!!
        assertNull(noted.slotsMove(Scene()))
        // Builder steps, by object: two that differ in the removed filament only are the same after it.
        val steps = MovedDesigns { java.util.IdentityHashMap() }
        val was = listOf(d(1, 2, 3), d(1, 1, 3), d(1, 0))
        val now = was.map { steps.move(it, gone) }
        assertEquals(listOf(listOf(1, 1, 2), listOf(1, 1, 2), listOf(1, 0)), now.map { it.numbers() })
        assertSame(was[2], now[2])
        assertEquals(was, now.map { steps.move(it, back) })
        // A step made since has no other one to go back to.
        assertEquals(listOf(3, 1), steps.move(d(2, 1), back).numbers())
        // And the redo of the removal.
        assertEquals(now, was.map { steps.move(it, gone) })
        // A closed draft is read from its file again each time.
        val drafts = MovedDesigns(::HashMap)
        drafts.move(d(1, 2, 3), gone)
        assertEquals(d(1, 2, 3), drafts.move(d(1, 1, 2), back))
    }

    @Test fun theBuildersUndoGoesOnWithTheSameDesign() {
        fun d(vararg f: Int) = design(*f).shapes!!
        val (noted, ids) = state().removing(listOf(1))
        val gone = noted.slotsMove(Scene(removedSlots = ids))!!
        val back = noted.withRemovedSlots(Scene(removedSlots = ids)).slotsMove(Scene())!!
        val steps = MovedDesigns { java.util.IdentityHashMap() }
        val open = d(1, 2, 3)
        // The store's own object for it, and the way back from that one.
        val shown = d(1, 1, 2)
        assertTrue(steps.became(open, shown, gone))
        assertSame(open, steps.move(shown, back))
        assertTrue(steps.became(shown, d(1, 2, 3), back))
        // By its numbers alone, when the object on the plate has it no longer.
        assertTrue(steps.became(shown, d(1, 1, 3), back))
        // Another design: its history starts anew.
        assertFalse(steps.became(open, d(1, 2, 2), gone))
    }

    @Test fun aFilamentPickedBeforeARemovalIsFoundAgain() {
        val before = state()
        val gone = before.remove(1)
        fun UiState.now(picked: UiState) = (0..3).map { device.filamentNow(it, picked.device.removedSlots) }
        assertEquals(listOf(0, 1, 2, 3), before.now(before))
        assertEquals(listOf(0, 1, null, 2), gone.now(before))
        // Picked after the removal, whose undo came first; and its redo.
        val undone = gone.at()
        assertEquals(listOf(0, 1, 3), (0..2).map { undone.device.filamentNow(it, gone.device.removedSlots) })
        val redone = undone.at(*gone.device.removedSlots!!.toIntArray())
        assertEquals(listOf(0, 1, null, 2), redone.now(undone))
        // Undone, and another slot removed instead.
        val other = undone.remove(0)
        assertEquals(listOf(null, 2), (1..2).map { other.device.filamentNow(it, gone.device.removedSlots) })
        // Two in a row, the second by the numbers the first left.
        assertEquals(listOf(0, null, null, 1), gone.remove(0).now(before))
        // Before the first scene nothing is known.
        assertEquals(3, gone.device.filamentNow(3, null))
    }

    @Test fun whatAWaitingEditNamesFollowsTheSlots() {
        val before = state()
        val picked = before.device.removedSlots
        val d = before.remove(1).device
        assertEquals("2", d.settingNow("extruder", "3", picked))
        assertEquals("1", d.settingNow("extruder", "2", picked))
        assertEquals("0", d.settingNow("extruder", "2", picked, range = true))
        assertNull(d.settingNow("support_filament", "2", picked))
        assertEquals("0", d.settingNow("outer_wall_filament_id", "2", picked))
        assertEquals("3", d.settingNow("wall_loops", "3", picked))
        assertNull(d.settingNow("extruder", null, picked))
        assertEquals(listOf(LayerRange(0f, 1f, mapOf("extruder" to "2", "wall_loops" to "3")), LayerRange(1f, 2f, emptyMap())),
            d.rangesNow(listOf(LayerRange(0f, 1f, mapOf("extruder" to "3", "wall_loops" to "3")), LayerRange(1f, 2f, mapOf("support_filament" to "2"))), picked))
        val pause = LayerGcode(1f, "pause", extruder = 3)
        assertEquals(listOf(pause, LayerGcode(3f, "color", extruder = 2)),
            d.gcodesNow(listOf(pause, LayerGcode(2f, "color", extruder = 2), LayerGcode(3f, "color", extruder = 3)), picked))
        // Red and blue changed places; green, to which nothing else went, is gone.
        assertEquals(listOf(1, 0), d.remapNow(listOf(2, 1, 0), picked))
        assertEquals(listOf(0, 0), d.remapNow(listOf(1, 0, 0), picked))
        assertEquals(listOf(2, 1, 0), before.device.remapNow(listOf(2, 1, 0), picked))
        assertEquals(0b11, d.paintBitsNow(0b111, picked))
        assertEquals(0b10, d.paintBitsNow(0b100, picked))
        assertEquals(0, d.paintBitsNow(0b010, picked))
        val brush = Tool.Paint("color", 3, 5f, hidden = 0b010, locked = 0b100)
        assertEquals(brush.copy(state = 2, hidden = 0, locked = 0b10), d.brushNow(brush, picked))
        assertEquals(1, d.brushNow(brush.copy(state = 2), picked).state)
        val support = Tool.Paint("support", 2, 5f)
        assertSame(support, d.brushNow(support, picked))
    }

    @Test fun aRangeSettingKeepsWhatTheOneBeforeItSet() {
        fun obj(vararg r: LayerRange) = SceneObject(0, "", 0, emptyMap(), emptyList(), emptyList(), r.asList(), false)
        fun scene(vararg o: Pair<Long, SceneObject>) = Scene(objects = o.map { it.second }, ids = o.map { ObjectIds(it.first, emptyList(), emptyList()) })
        val low = LayerRange(0f, 1f, emptyMap())
        val high = LayerRange(1f, 2f, mapOf("wall_loops" to "3"))
        val tapped = scene(7L to obj(), 8L to obj(low, high))
        // The object before it went, its first range too, and the other setting is there meanwhile.
        val set = high.copy(settings = high.settings + ("top_shell_layers" to "5"))
        val now = scene(8L to obj(set))
        assertEquals(listOf(set.copy(settings = set.settings + ("brim_width" to "2"))), rangesWith(tapped, now, 1, 1, "brim_width", "2"))
        assertEquals(listOf(set.copy(settings = mapOf("top_shell_layers" to "5"))), rangesWith(tapped, now, 1, 1, "wall_loops", null))
        assertNull(rangesWith(tapped, now, 1, 0, "brim_width", "2"))
        assertNull(rangesWith(tapped, scene(7L to obj(low, high)), 1, 1, "brim_width", "2"))
    }
}
