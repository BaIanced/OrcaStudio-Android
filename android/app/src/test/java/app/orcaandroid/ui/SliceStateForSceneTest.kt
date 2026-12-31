package app.orcaandroid.ui

import app.orcaandroid.core.FitIssue
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.Instance
import app.orcaandroid.core.LayerGcode
import app.orcaandroid.core.LayerRange
import app.orcaandroid.core.Plate
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.SliceResult
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Volume
import app.orcaandroid.core.VolumeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SliceStateForSceneTest {
    private val v = Vec3(0f, 0f, 0f)
    private fun copy(index: Int, plate: Int) = Instance(index, plate, Vec3(200f * plate + index, 50f, 5f), v, v, v, v, v)
    private fun obj(index: Int, name: String, vararg plates: Int) = SceneObject(
        index, name, 12, emptyMap(), listOf(Volume(0, "part", VolumeType.PART, emptyMap(), v, v)),
        plates.mapIndexed { i, p -> copy(i, p) }, emptyList(), false,
    )
    private fun plates(count: Int) = List(count) { Plate(it, 200f * it, 0f, "", 1, emptyList(), null, floatArrayOf(150f, 150f, 30f, 30f, 10f)) }

    /** Plate 1: a and a copy of c; plate 2: b and a copy of c; plate 3: d. */
    private val before = Scene(meshVersion = 7, paintVersion = 3, plates = plates(3),
        objects = listOf(obj(0, "a", 0), obj(1, "b", 1), obj(2, "c", 0, 1), obj(3, "d", 2)))
    private fun result(plate: Int) = SliceResult("plate_${plate + 1}.gcode", "", 60.0, 1.0, 2.0, 3.0, emptyList(), 0f, 0f, emptyList(), emptyList(), 0f, emptyMap(), emptyList())
    private val sliced = SliceState(results = (0..2).associateWith(::result), previewPlate = 2, sliceError = 2 to "failed")

    /** [before] after one edit, read anew from the engine: no array or list is the same instance. */
    private fun edited(commits: Int = 1, change: (Scene) -> Scene = { it }) =
        change(before.copy(meshVersion = before.meshVersion + commits, plates = plates(3), objects = before.objects.map { it.copy() }))
    private fun Scene.withObject(index: Int, change: (SceneObject) -> SceneObject) = copy(objects = objects.map { if (it.index == index) change(it) else it })
    private fun Scene.withPlate(index: Int, change: (Plate) -> Plate) = copy(plates = plates.map { if (it.index == index) change(it) else it })
    private fun kept(after: Scene, commits: Int = 1) = sliced.forScene(before, after, commits).results.keys

    @Test fun aMoveDropsOnlyItsPlate() {
        val next = sliced.forScene(before, edited { s -> s.withObject(0) { o -> o.copy(instances = o.instances.map { it.copy(offset = it.offset + Vec3(1f, 0f, 0f)) }) } }, 1)
        assertEquals(setOf(1, 2), next.results.keys)
        assertEquals("plate_2.gcode", next.results.getValue(1).gcodeFile)
    }

    @Test fun aMoveToAnotherPlateDropsBoth() = assertEquals(setOf(1), kept(edited { s -> s.withObject(0) { it.copy(instances = listOf(copy(0, 2))) } }))

    @Test fun aSettingDropsEveryPlateWithACopy() {
        assertEquals(setOf(2), kept(edited { s -> s.withObject(2) { it.copy(settings = mapOf("wall_loops" to "4")) } }))
        assertEquals(setOf(0, 2), kept(edited { s -> s.withObject(1) { o -> o.copy(volumes = o.volumes.map { it.copy(settings = mapOf("extruder" to "2")) }) } }))
        assertEquals(setOf(0, 1), kept(edited { s -> s.withObject(3) { it.copy(layerRanges = listOf(LayerRange(0f, 2f, mapOf("layer_height" to "0.1")))) } }))
    }

    @Test fun oneMovedCopyDropsOnlyItsPlate() =
        assertEquals(setOf(0, 2), kept(edited { s -> s.withObject(2) { it.copy(instances = listOf(it.instances[0], it.instances[1].copy(rotation = Vec3(0f, 0f, 45f)))) } }))

    @Test fun aRoundingResidueInTheHeightIsNoEdit() {
        fun moved(z: Float) = edited { s -> s.withObject(2) { o -> o.copy(instances = listOf(
            o.instances[0].copy(offset = o.instances[0].offset + Vec3(1f, 0f, 0f)),
            o.instances[1].let { it.copy(offset = it.offset + Vec3(0f, 0f, z), min = it.min + Vec3(0f, 0f, z)) })) } }
        assertEquals(setOf(1, 2), kept(moved(1.78e-15f)))
        assertEquals(setOf(1, 2), kept(moved(-3.55e-15f)))
        assertEquals(setOf(1, 2), kept(edited { s -> s.withObject(2) { o -> o.copy(instances = listOf(o.instances[0].copy(rotation = Vec3(0f, 0f, 1f)), o.instances[1].copy(min = Vec3(0f, 0f, -0f)))) } }))
        assertEquals(setOf(2), kept(moved(0.01f)))
    }

    @Test fun aDeletedObjectOnlyRenumbersTheOthers() =
        assertEquals(setOf(1, 2), kept(edited { s -> s.copy(objects = s.objects.drop(1).mapIndexed { i, o -> o.copy(index = i) }) }))

    @Test fun aDeletedCopyOnlyRenumbersTheOthers() =
        assertEquals(setOf(1, 2), kept(edited { s -> s.withObject(2) { it.copy(instances = listOf(it.instances[1].copy(index = 0))) } }))

    @Test fun anotherPrintOrderDrops() =
        assertEquals(setOf(2), kept(edited { s -> s.copy(objects = listOf(2, 1, 0, 3).mapIndexed { i, o -> s.objects[o].copy(index = i) }) }))

    @Test fun plateSettingsDropTheirPlate() {
        assertEquals(setOf(0, 2), kept(edited { s -> s.withPlate(1) { it.copy(bedType = "Textured PEI Plate") } }))
        assertEquals(setOf(0, 2), kept(edited { s -> s.withPlate(1) { it.copy(layerGcodes = listOf(LayerGcode(2f, "pause"))) } }))
        assertEquals(setOf(0, 2), kept(edited { s -> s.withPlate(1) { it.copy(wipeTower = 10f to 10f) } }))
        assertEquals(setOf(0, 2), kept(edited { s -> s.withPlate(1) { it.copy(tower = floatArrayOf(150f, 150f, 30f, 30f, 12f)) } }))
    }

    @Test fun anEditTheSceneDoesNotShowDropsAll() {
        // No word of what it did: a mesh edit, a loaded project.
        assertEquals(emptySet<Int>(), kept(edited(), commits = 0))
        // Another commit came between, whose scene never arrived.
        assertEquals(emptySet<Int>(), kept(edited(commits = 2)))
        assertEquals(emptySet<Int>(), kept(edited(commits = 0)))
        assertEquals(emptySet<Int>(), kept(edited { it.copy(paintVersion = 4) }))
        assertEquals(emptySet<Int>(), kept(edited { it.copy(calibrationActive = true) }))
        assertEquals(emptySet<Int>(), kept(edited { it.copy(plateWidth = 300f) }))
    }

    private fun undone(vararg same: Int, change: (Scene) -> Scene = { it }) = edited(change = change).copy(samePlates = same.toSet())

    @Test fun anUndoneMoveDropsOnlyItsPlate() {
        val back = undone(0, 1, 2) { s -> s.withObject(0) { o -> o.copy(instances = o.instances.map { it.copy(offset = it.offset + Vec3(1f, 0f, 0f)) }) } }
        assertEquals(setOf(1, 2), kept(back))
        // Two steps at once, or a commit whose scene never arrived.
        assertEquals(emptySet<Int>(), kept(back, commits = 0))
        assertEquals(emptySet<Int>(), kept(back.copy(meshVersion = back.meshVersion + 1)))
    }

    @Test fun anUndoneMeshPaintOrLayerEditDropsItsPlatesThoughTheSceneLooksTheSame() {
        assertEquals(setOf(1, 2), kept(undone(1, 2)))
        assertEquals(setOf(2), kept(undone(2)))
        assertEquals(emptySet<Int>(), kept(undone()))
    }

    @Test fun anUndoneSettingDropsEveryPlateWithACopy() =
        assertEquals(setOf(2), kept(undone(0, 1, 2) { s -> s.withObject(2) { it.copy(settings = mapOf("wall_loops" to "4")) } }))

    @Test fun aMeshEditDropsOnlyThePlatesWithACopy() {
        fun hollowed(obj: Int) = edited().let { it.copy(samePlates = it.platesWithout(obj)) }
        assertEquals(setOf(1, 2), kept(hollowed(0)))
        assertEquals(setOf(2), kept(hollowed(2)))
        assertEquals(setOf(0, 1), kept(hollowed(3)))
    }

    /** Edit shape opened and left again: marks in the undo history, the object shown in its design pose, a mesh wrapped into a design and back. */
    @Test fun aVisitOfTheFocusRoomWithoutAChangeKeepsAll() {
        val all = setOf(0, 1, 2)
        val began = before.copy(canUndo = false, plates = plates(3))
        assertEquals(all, kept(began, NO_COMMIT))
        assertEquals(all, kept(edited { s -> s.withObject(0) { it.copy(module = "openscad:{}") } }))
        assertEquals(all, kept(edited { s -> s.withObject(0) { o -> o.copy(instances = o.instances.map { it.copy(design = it.copy(offset = v)) }) } }))
        assertEquals(all, kept(edited().copy(samePlates = all)))
        // The discarded visit had another mesh on plate 1 for a while, sliced there.
        assertEquals(setOf(1, 2), kept(edited().copy(samePlates = setOf(1, 2))))
    }

    /** A scene that says "no commit" but comes after one that did not arrive (yet). */
    @Test fun aMissedEditDropsAll() {
        assertEquals(emptySet<Int>(), kept(edited(), NO_COMMIT))
        assertEquals(emptySet<Int>(), kept(before.copy(paintVersion = 4), NO_COMMIT))
        assertEquals(emptySet<Int>(), kept(before.copy(canUndo = false), 0))
    }

    @Test fun severalCommitsCount() = assertEquals(setOf(0, 1, 2), kept(edited(commits = 3), commits = 3))

    @Test fun theSameSceneAgainKeepsAll() {
        assertEquals(setOf(0, 1, 2), kept(before))
        assertEquals(emptySet<Int>(), kept(before, commits = 0))
    }

    private val setup = PrinterSetup(emptyList(), emptyList(), FloatArray(0), 200f, "", "", emptyList(), "Cool Plate")
    private fun state(scene: Scene) = UiState().let { it.copy(workspace = it.workspace.copy(scene = scene), slicing = sliced, device = it.device.copy(setup = setup)) }

    @Test fun anotherDefaultPlateTypeDropsThePlatesThatFollowIt() {
        val old = state(before.withPlate(1) { it.copy(bedType = "Textured PEI Plate") })
        val new = old.copy(device = old.device.copy(setup = setup.copy(defaultBedType = "Smooth PEI Plate")))
        assertEquals(setOf(1), new.withoutOutdatedResults(old).slicing.results.keys)
    }

    @Test fun mixedTemperaturesDropAll() {
        val old = state(before)
        assertEquals(emptySet<Int>(), old.copy(device = old.device.copy(allowMixedTemps = true)).withoutOutdatedResults(old).slicing.results.keys)
        assertEquals(setOf(0, 1, 2), old.copy(device = old.device.copy(preferMyFilaments = !old.device.preferMyFilaments)).withoutOutdatedResults(old).slicing.results.keys)
    }

    @Test fun aPlateGoneDropsAll() {
        assertEquals(emptySet<Int>(), kept(edited { it.copy(plates = plates(2)) }))
    }

    @Test fun aNewPlateKeepsTheOthers() {
        assertEquals(setOf(0, 1, 2), kept(edited { it.copy(plates = plates(4)) }))
    }

    /** From four plates to five, the grid gets a third column: the third and later plates stand elsewhere. */
    @Test fun aPlateTheNewGridMovesTakesItsResultAlong() {
        fun grid(nudge: Float) = edited { s ->
            s.copy(plates = plates(4).map { if (it.index == 2) it.copy(originX = 0f, originY = -307.2f) else it })
                .withObject(3) { o -> o.copy(instances = o.instances.map { it.copy(offset = it.offset + Vec3(nudge - 400f, -307.2f, 0f), min = it.min + Vec3(-400f, -307.2f, 0f)) }) }
        }
        val next = sliced.forScene(before, grid(0f), 1)
        assertEquals(setOf(0, 1, 2), next.results.keys)
        assertEquals(0f to -307.2f, next.results.getValue(2).let { it.originX to it.originY })
        // Moved on the plate too.
        assertEquals(setOf(0, 1), kept(grid(1f)))
    }

    @Test fun thePreviewLeavesADeletedPlate() {
        assertEquals(1, sliced.forScene(before, edited { it.copy(plates = plates(2)) }).previewPlate)
        assertEquals(0, sliced.forScene(before, Scene()).previewPlate)
    }

    @Test fun theErrorGoesWithADeletedPlate() = assertNull(sliced.forScene(before, edited { it.copy(plates = plates(2)) }).sliceError)

    @Test fun theErrorGoesWhenAnUndoneDeleteMovesItsPlate() {
        val undone = edited { s -> s.copy(plates = plates(4), objects = listOf(obj(0, "x", 0)) + s.objects.map { o -> o.copy(index = o.index + 1, instances = o.instances.map { it.copy(plate = it.plate + 1) }) }) }
        assertNull(sliced.forScene(before, undone).sliceError)
    }

    @Test fun anEditOrANewPlateKeepsBoth() {
        for (count in 3..4) {
            val next = sliced.forScene(before, edited { it.copy(plates = plates(count)) })
            assertEquals(2, next.previewPlate)
            assertEquals(2 to "failed", next.sliceError)
        }
    }

    private fun Scene.withCopy(obj: Int, change: (Instance) -> Instance) = withObject(obj) { o -> o.copy(instances = o.instances.map(change)) }

    @Test fun theErrorGoesWhenItsPlateIsEdited() {
        assertNull(sliced.forScene(before, edited { s -> s.withCopy(3) { it.copy(offset = it.offset + Vec3(1f, 0f, 0f)) } }, 1).sliceError)
        // An undo tells nothing of what it did, but the scene shows it.
        assertNull(sliced.forScene(before, edited { s -> s.withCopy(3) { it.copy(scale = Vec3(2f, 2f, 2f)) } }).sliceError)
        assertNull(sliced.forScene(before, edited { s -> s.withPlate(2) { it.copy(bedType = "Textured PEI Plate") } }, 1).sliceError)
    }

    @Test fun theErrorStaysWhenAnotherPlateIsEdited() {
        assertEquals(2 to "failed", sliced.forScene(before, edited { s -> s.withCopy(0) { it.copy(offset = it.offset + Vec3(1f, 0f, 0f)) } }, 1).sliceError)
        assertEquals(2 to "failed", sliced.forScene(before, edited { s -> s.withPlate(2) { it.copy(tower = floatArrayOf(1f, 1f, 30f, 30f, 12f)) } }, 1).sliceError)
    }

    @Test fun theErrorGoesWithPaintOrANewMeshOnlyFromTheirTools() {
        val painted = edited { it.copy(paintVersion = 4) }
        assertNull(sliced.forScene(before, painted, 1, shaping = true).sliceError)
        assertNull(sliced.forScene(before, edited(), shaping = true).sliceError)
        // A move of a painted object on another plate raises the paint version too.
        assertEquals(2 to "failed", sliced.forScene(before, painted, 1).sliceError)
        // Nothing done yet.
        assertEquals(2 to "failed", sliced.forScene(before, before.copy(), shaping = true).sliceError)
    }

    @Test fun theErrorGoesWithAMovedTowerButNotWithOneKeptOnTheBed() {
        fun Scene.tower(at: Pair<Float, Float>?, width: Float, set: Pair<Float, Float>? = at) = withPlate(2) { it.copy(wipeTower = at, wipeTowerSet = set, tower = floatArrayOf(at?.first ?: 150f, at?.second ?: 150f, width, 30f, 10f)) }
        val placed = before.tower(160f to 100f, 30f)
        fun error(from: Scene, to: Scene) = sliced.forScene(from, to, 1).sliceError
        assertNull(error(placed, edited { it.tower(150f to 100f, 30f) }))
        assertNull(error(before, edited { it.tower(160f to 100f, 30f) }))
        assertNull(error(placed, edited { it.tower(null, 30f) }))
        // A wider box, pushed back from the edge.
        assertEquals(2 to "failed", error(placed, edited { it.tower(150f to 100f, 40f, set = 160f to 100f) }))
        // A wider brim pushes a box that stays as large; the plate's result is still outdated.
        val pushed = edited { it.tower(150f to 100f, 30f, set = 160f to 100f) }
        assertEquals(2 to "failed", error(placed, pushed))
        assertEquals(setOf(0, 1), sliced.forScene(placed, pushed, 1).results.keys)
        // Moved by hand while the box also grew.
        assertNull(error(placed, edited { it.tower(140f to 100f, 40f) }))
    }

    @Test fun theFitNoticeGoesWithItsCopysPose() {
        val issue = FitIssue(3, 0, "d", listOf(300f, 10f, 10f), listOf(200f, 200f, 200f), null)
        fun next(change: (Scene) -> Scene) = sliced.copy(fitIssue = issue).forScene(before, edited(change = change), 1).fitIssue
        assertNull(next { s -> s.withCopy(3) { it.copy(scale = Vec3(0.5f, 0.5f, 0.5f)) } })
        assertNull(next { s -> s.withCopy(3) { it.copy(rotation = Vec3(0f, 0f, 45f)) } })
        assertNull(next { it.copy(objects = it.objects.dropLast(1)) })
        assertNull(next { it.copy(plateWidth = 400f) })
        assertEquals(issue, next { s -> s.withCopy(3) { it.copy(offset = it.offset + Vec3(1f, 0f, 0f)) } })
        assertEquals(issue, next { s -> s.withCopy(0) { it.copy(scale = Vec3(2f, 2f, 2f)) } })
    }

    @Test fun theFitNoticeGoesWithAnotherHeightLimit() {
        val issue = FitIssue(3, 0, "d", listOf(10f, 10f, 300f), listOf(200f, 200f, 200f), null)
        val old = state(before).let { it.copy(slicing = it.slicing.copy(fitIssue = issue)) }
        fun next(change: (DeviceState) -> DeviceState) = old.copy(device = change(old.device))
        fun height(mm: String) = next { it.copy(overrides = mapOf(PresetType.PRINTER to mapOf("printable_height" to mm))) }
        assertNull(next { it.copy(setup = setup.copy(maxHeight = 350f)) }.withoutOutdatedFit(old).slicing.fitIssue)
        assertNull(height("350").withoutOutdatedFit(old).slicing.fitIssue)
        assertNull(old.withoutOutdatedFit(height("350")).slicing.fitIssue)
        assertEquals(issue, next { it.copy(overrides = mapOf(PresetType.PRINT to mapOf("wall_loops" to "3"))) }.withoutOutdatedFit(old).slicing.fitIssue)
        // A check made with the new limit counts.
        val fresh = issue.copy(name = "e")
        assertEquals(fresh, height("250").let { it.copy(slicing = it.slicing.copy(fitIssue = fresh)) }.withoutOutdatedFit(old).slicing.fitIssue)
    }

    @Test fun theEditedHeightLimitCounts() {
        val device = state(before).device
        fun height(mm: String) = device.copy(overrides = mapOf(PresetType.PRINTER to mapOf("printable_height" to mm))).printHeight()
        assertEquals(setup.maxHeight, device.copy(setup = setup).printHeight(), 0f)
        assertEquals(350f, height("350"), 0f)
        assertEquals(0f, DeviceState().printHeight(), 0f)
    }

    @Test fun theErrorGoesWithAnotherHeightLimit() {
        val old = state(before).let { it.copy(slicing = it.slicing.copy(fitIssue = null, sliceError = 2 to "failed")) }
        fun with(type: PresetType, key: String, value: String) = old.copy(device = old.device.copy(overrides = mapOf(type to mapOf(key to value))))
        val higher = with(PresetType.PRINTER, "printable_height", "350")
        assertNull(higher.withoutOutdatedFit(old).slicing.sliceError)
        assertEquals(2 to "failed", with(PresetType.PRINT, "wall_loops", "3").withoutOutdatedFit(old).slicing.sliceError)
        // A slice that failed with the new limit counts.
        val fresh = 1 to "failed again"
        assertEquals(fresh, higher.copy(slicing = higher.slicing.copy(sliceError = fresh)).withoutOutdatedFit(old).slicing.sliceError)
    }

    /** Turned and moved in one edit through MCP: a try, its undo and the edit itself. */
    @Test fun anEditOfThreeCommitsKeepsOtherPlatesResults() {
        val moved = edited { s -> s.withCopy(0) { it.copy(offset = it.offset + Vec3(1f, 0f, 0f)) } }.copy(meshVersion = before.meshVersion + 3)
        assertEquals(setOf(1, 2), sliced.forScene(before, moved, 3).results.keys)
        assertEquals(emptySet<Int>(), sliced.forScene(before, moved, 1).results.keys)
    }
}
