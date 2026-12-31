package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.LayerGcode
import app.orcaandroid.core.LayerRange
import app.orcaandroid.core.Mix
import app.orcaandroid.core.PresetType
import app.orcaandroid.core.PrinterSetup
import app.orcaandroid.core.Scene
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.scad.ShapeDesign

/**
 * Filament slot [slot] (from 0) went: the slots [before] and the unsaved process [edits] of then, for an undo.
 *
 * The scene names filaments by number, so the slots and the scene change together. The engine moves the scene's numbers as an undo
 * step and lists in each scene which removals it is without ([Scene.removedSlots]); the slots follow that list ([withRemovedSlots]).
 */
data class SlotRemoval(val slot: Int, val before: List<FilamentSlot>, val edits: Map<String, String>)

/** The slots after the first [count], as they are on the printer of [setup] picked now: it has none for them, so they are about to go. Their edits were for the printer before. */
internal fun List<FilamentSlot>.slotsPast(count: Int, setup: PrinterSetup): List<FilamentSlot> =
    drop(count).map { f -> f.copy(overrides = f.overrides.mixOnly(), source = null).availableIn(setup) }

/** What filament number [n] (from 1; 0 = the object's) of a part is once [slots] went one after the other: a removed one becomes the first, as on the desktop. */
internal fun filamentWithout(slots: List<Int>, n: Int): Int = slots.fold(n) { now, slot ->
    when {
        now == slot + 1 -> 1
        now > slot + 1 -> now - 1
        else -> now
    }
}

private fun ShapeDesign.withFilaments(number: (Int) -> Int): ShapeDesign = mapShapes { s -> number(s.filament).let { if (it == s.filament) s else s.copy(filament = it) } }

/** The filament slots changed with a scene: the removals it is without, [was] and [now], and what a filament [number] of before is now. [open]: the builder's design of before. */
class SlotsMove(val was: List<Int>, val now: List<Int>, val open: ShapeDesign?, val number: (Int) -> Int)

/** What [withRemovedSlots] of [scene] does to the numbers; null if no slot goes or comes. */
internal fun UiState.slotsMove(scene: Scene): SlotsMove? {
    val was = device.removedSlots ?: return null
    val now = scene.removedSlots
    if (was == now) return null
    val same = was.zip(now).takeWhile { (a, b) -> a == b }.size
    val back = was.drop(same).asReversed().mapNotNull { device.slotRemovals[it] }
    val gone = now.drop(same).mapNotNull { device.slotRemovals[it]?.slot }
    return SlotsMove(was, now, design.scad?.shapes) { n -> filamentWithout(gone, back.fold(n, ::filamentBack)) }
}

/**
 * Designs no scene has (the builder's undo steps, a closed draft), as the slots go and come. A removal makes the removed slot's
 * shapes the first filament's, which its undo could not tell from the others: what a design was is kept here, in [store].
 */
internal class MovedDesigns(private val store: () -> MutableMap<ShapeDesign, ShapeDesign>) {
    private val before = HashMap<List<Int>, MutableMap<ShapeDesign, ShapeDesign>>()

    /** [d] with its numbers moved; the same object if none does. */
    fun move(d: ShapeDesign, m: SlotsMove): ShapeDesign {
        before[m.now]?.get(d)?.let { return it }
        val next = d.withFilaments(m.number)
        if (next == d) return d
        note(d, next, m)
        return next
    }

    /** True if [now] is [d] with its numbers moved (or as it was before they were), whichever object it is; kept for the way back. */
    fun became(d: ShapeDesign, now: ShapeDesign, m: SlotsMove): Boolean {
        if (now != move(d, m) && now != d.withFilaments(m.number)) return false
        if (now !== d) note(d, now, m)
        return true
    }

    private fun note(d: ShapeDesign, next: ShapeDesign, m: SlotsMove) { before.getOrPut(m.was, store)[next] = d }
}

/** Object -> its design with the filament numbers after [slots] went, for the designs that name one that moves. */
internal fun Scene.designsWithout(slots: List<Int>): Map<Int, String> = objects.mapNotNull { o ->
    val design = ScadDesign.of(o) ?: return@mapNotNull null
    val shapes = design.shapes ?: return@mapNotNull null
    val now = shapes.withFilaments { filamentWithout(slots, it) }
    if (now == shapes) null else o.index to design.copy(shapes = now).encode()
}.toMap()

/**
 * This state with a [SlotRemoval] noted for each of [slots] that can go (one always stays), and their new ids. The slots are still
 * all there: they go with the engine's scene.
 */
internal fun UiState.removing(slots: Iterable<Int>): Pair<UiState, List<Int>> {
    var last = (device.slotRemovals.keys + device.removedSlots.orEmpty()).maxOrNull() ?: 0
    val noted = LinkedHashMap<Int, SlotRemoval>()
    slots.fold(this) { s, slot ->
        if (s.device.filaments.size <= 1 || slot !in s.device.filaments.indices) return@fold s
        noted[++last] = SlotRemoval(slot, s.device.filaments, s.device.overrides[PresetType.PRINT].orEmpty())
        s.withoutFilament(slot)
    }
    return copy(device = device.copy(slotRemovals = device.slotRemovals + noted)) to noted.keys.toList()
}

/** This state with the filament slots that go with [scene]: what an undo took back comes back, what a redo or a removal took goes. */
internal fun UiState.withRemovedSlots(scene: Scene): UiState {
    val was = device.removedSlots
    val now = scene.removedSlots
    if (was == now) return this
    // The first scene of this window: the slots are what they are.
    if (was == null) return copy(device = device.copy(removedSlots = now))
    val same = was.zip(now).takeWhile { (a, b) -> a == b }.size
    val back = was.drop(same).asReversed().mapNotNull { device.slotRemovals[it] }
    val gone = now.drop(same).mapNotNull { device.slotRemovals[it] }
    val slots = gone.fold(back.fold(this) { s, r -> s.withFilamentBack(r) }) { s, r -> s.withoutFilament(r.slot).let { it.copy(workspace = it.workspace.withPaintWithout(r.slot)) } }
    return slots.copy(device = slots.device.copy(removedSlots = now), design = slotsMove(scene)?.let { design.withSlotsOf(workspace.scene, scene, it.number) } ?: design)
}

/** Filament number [n] once the slot [removal] took is back in its place. */
private fun filamentBack(n: Int, removal: SlotRemoval) = if (n > removal.slot) n + 1 else n

/**
 * What filament number [n] (from 1; 0 = none) is now that was picked on the screen when the removals were [picked]; null when its slot
 * went since. An edit can wait minutes behind a slice, and a removal before it moves the numbers.
 */
internal fun DeviceState.filamentNow(n: Int, picked: List<Int>?): Int? {
    if (n <= 0 || picked == null) return n
    val now = removedSlots.orEmpty()
    val same = picked.zip(now).takeWhile { (a, b) -> a == b }.size
    val back = picked.drop(same).asReversed().mapNotNull { slotRemovals[it] }
    return now.drop(same).mapNotNull { slotRemovals[it]?.slot }.fold(back.fold(n, ::filamentBack) as Int?) { f, slot ->
        when {
            f == null || f == slot + 1 -> null
            f > slot + 1 -> f - 1
            else -> f
        }
    }
}

/** True if the setting [key] of an object, part or layer range names a filament by its number. */
internal fun namesFilament(key: String) = key == "extruder" || key in FILAMENT_NUMBER_KEYS

/** [filamentNow] for the [value] of a setting; that of a removed slot is what the engine makes of it (jni/FilamentSlots.hpp). Others stay. */
internal fun DeviceState.settingNow(key: String, value: String?, picked: List<Int>?, range: Boolean = false): String? {
    val n = value?.toIntOrNull()?.takeIf { namesFilament(key) } ?: return value
    return when (val now = filamentNow(n, picked)) {
        n -> value
        null -> when (key) {
            "extruder" -> if (range) "0" else "1"
            "support_filament", "support_interface_filament", "brim_filament_id" -> null
            else -> "0"
        }
        else -> now.toString()
    }
}

internal fun DeviceState.rangesNow(ranges: List<LayerRange>, picked: List<Int>?): List<LayerRange> = ranges.map { r ->
    r.copy(settings = r.settings.mapNotNull { (k, v) -> settingNow(k, v, picked, range = true)?.let { k to it } }.toMap())
}

/** Filament changes at a height; one to a removed slot goes. */
internal fun DeviceState.gcodesNow(items: List<LayerGcode>, picked: List<Int>?): List<LayerGcode> = items.mapNotNull { g ->
    if (g.type != "color") g else filamentNow(g.extruder, picked)?.let { g.copy(extruder = it) }
}

/** "Filament i becomes [dest] of i" (both from 0) for the slots of now; what names a removed slot changes nothing. */
internal fun DeviceState.remapNow(dest: List<Int>, picked: List<Int>?): List<Int> {
    if (picked == null || picked == removedSlots) return dest
    val out = filaments.indices.toMutableList()
    dest.forEachIndexed { i, to ->
        val a = (filamentNow(i + 1, picked) ?: return@forEachIndexed) - 1
        val b = (if (to < 0) null else filamentNow(to + 1, picked)) ?: return@forEachIndexed
        if (a in out.indices && b - 1 in out.indices) out[a] = b - 1
    }
    return out
}

/** Paint shop [bits] (bit i = filament i + 1) for the slots of now. */
internal fun DeviceState.paintBitsNow(bits: Int, picked: List<Int>?): Int = (0 until 32).fold(0) { out, i ->
    if (bits ushr i and 1 == 0) out else filamentNow(i + 1, picked)?.takeIf { it <= 32 }?.let { out or (1 shl it - 1) } ?: out
}

/** The brush of a stroke for the slots of now; the first filament paints for a removed one, as the brush itself then does. */
internal fun DeviceState.brushNow(tool: Tool.Paint, picked: List<Int>?): Tool.Paint =
    if (tool.kind != "color" || picked == removedSlots) tool
    else tool.copy(state = filamentNow(tool.state, picked) ?: 1, hidden = paintBitsNow(tool.hidden, picked), locked = paintBitsNow(tool.locked, picked))

/**
 * The layer ranges of object [obj] of the scene [picked], as they are [now], with [value] for [key] in its range [range] (null: without
 * it); null when the object or the range is gone. Another range edit may have been on its way when this one was made.
 */
internal fun rangesWith(picked: Scene, now: Scene, obj: Int, range: Int, key: String, value: String?): List<LayerRange>? {
    val at = picked.objects.getOrNull(obj)?.layerRanges?.getOrNull(range) ?: return null
    val id = picked.ids.getOrNull(obj)?.obj
    val i = if (id == null) obj else now.ids.indexOfFirst { it.obj == id }
    val ranges = now.objects.getOrNull(i)?.layerRanges ?: return null
    if (ranges.none { it.from == at.from && it.to == at.to }) return null
    return ranges.map { r ->
        if (r.from != at.from || r.to != at.to) r else r.copy(settings = if (value == null) r.settings - key else r.settings + (key to value))
    }
}

/**
 * This state with the removed slot back in its place. What the removal changed is as it was; what was changed since stays and
 * follows the numbers: other colours, new slots at the end, another mix.
 */
private fun UiState.withFilamentBack(removal: SlotRemoval): UiState {
    val at = removal.slot.coerceAtMost(device.filaments.size)
    val left = removal.before.withoutSlot(removal.slot)
    val slots = device.filaments.mapIndexed { i, f ->
        val after = left.getOrNull(i)
        val was = removal.before.getOrNull(if (i < removal.slot) i else i + 1)
        if (after != null && was != null && f.preset == after.preset && f.overrides.mixOnly() == after.overrides.mixOnly())
            if (was.overrides.mixOnly() == after.overrides.mixOnly()) f
            else f.copy(overrides = f.overrides - Mix.KEYS + was.overrides.mixOnly(), color = if (f.color == after.color) was.color else f.color)
        else if (Mix.isMixed(f)) f.copy(overrides = f.overrides + (Mix.COMPONENTS to Mix.parts(f).joinToString(",") { filamentBack(it.first, removal).toString() }))
        else f
    }
    val active = device.activeFilament.let { if (it >= at) it + 1 else it }
    val preset = device.presetValues[PresetType.PRINT].orEmpty()
    val changed = numbersWithout(removal.slot, removal.before.size, removal.edits, preset)
    // Its preset may be gone meanwhile, or not be for the printer picked since.
    val slot = removal.before[removal.slot].let { f -> device.setup?.let(f::availableIn) ?: f }
    return withFilaments(slots.toMutableList().apply { add(at, slot) })
        .let { it.copy(device = it.device.copy(activeFilament = active), workspace = it.workspace.withPaintBack(removal.slot)) }
        .withOverrides(PresetType.PRINT, 0) { edits ->
            // Volumes typed since are for one filament less: calculated anew.
            val flush = removal.edits[FLUSH_VOLUMES]?.takeIf { edits[FLUSH_VOLUMES] == changed[FLUSH_VOLUMES] && slots.size + 1 == removal.before.size }
            FILAMENT_NUMBER_KEYS.fold(edits - FLUSH_VOLUMES + listOfNotNull(flush?.let { FLUSH_VOLUMES to it })) { out, key ->
                if (out[key] == changed[key]) return@fold removal.edits[key]?.let { out + (key to it) } ?: (out - key)
                val n = out[key]?.toIntOrNull() ?: return@fold out
                out + (key to filamentBack(n, removal).toString())
            }
        }
}

/** The colour brush keeps its filament, and the paint shop its hidden and locked ones. */
private fun SceneState.withPaint(number: (Int) -> Int, bits: (Int) -> Int): SceneState {
    val t = tool as? Tool.Paint ?: return this
    return if (t.kind != "color") this else copy(tool = t.copy(state = number(t.state), hidden = bits(t.hidden), locked = bits(t.locked)))
}

private fun SceneState.withPaintWithout(slot: Int) = withPaint({ filamentWithout(listOf(slot), it) }) { bits ->
    val low = (1 shl slot.coerceAtMost(31)) - 1
    if (slot >= 31) bits and low else bits and low or (bits ushr slot + 1 shl slot)
}

private fun SceneState.withPaintBack(slot: Int) = withPaint({ if (it > slot) it + 1 else it }) { bits ->
    val low = (1 shl slot.coerceAtMost(31)) - 1
    if (slot >= 31) bits and low else bits and low or (bits and low.inv() shl 1)
}

/** The design open in the builder, also when its panel is tucked away: as its object has it now, or with its own numbers moved when it is ahead of the object. */
private fun DesignState.withSlotsOf(before: Scene, now: Scene, number: (Int) -> Int): DesignState {
    val open = scad ?: return this
    val shapes = open.shapes ?: return this
    val i = open.onPlateAt?.takeIf { before.objects.getOrNull(it)?.name == open.onPlate } ?: before.objects.indexOfLast { it.name == open.onPlate }
    val placed = ScadDesign.of(before.objects.getOrNull(i))?.shapes
    val moved = if (placed == shapes) ScadDesign.of(now.objects.getOrNull(i))?.shapes else null
    val next = moved ?: shapes.withFilaments(number)
    // The same design object as long as nothing moved: the builder's own undo goes by it ([ShapeController.slotsMoved]).
    return if (next == shapes) this else copy(scad = open.copy(shapes = next))
}
