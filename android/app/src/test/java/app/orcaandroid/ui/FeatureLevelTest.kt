package app.orcaandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The feature registry (docs/design/FEATURE-LEVELS.md section 2): levels, tool and menu id mappings, and the level-drop tool rule. */
class FeatureLevelTest {
    private fun at(level: FeatureLevel) = UiState(chrome = ChromeState(featureLevel = level))

    private val allTools: List<Tool> = listOf(
        Tool.None, Tool.Paint("color", 2, 1f), Tool.Paint("support", 2, 1f), Tool.Paint("seam", 2, 1f), Tool.Paint("fuzzy", 2, 1f),
        Tool.Sculpt(), Tool.MeshEdit(), Tool.LayOnFace, Tool.Measure, Tool.Cut(1f), Tool.LayerHeight, Tool.BrimEars(),
    )

    @Test fun levelsAreOrderedSimpleStandardEverything() {
        assertEquals(listOf(FeatureLevel.SIMPLE, FeatureLevel.STANDARD, FeatureLevel.EVERYTHING), FeatureLevel.entries)
        assertTrue(FeatureLevel.SIMPLE < FeatureLevel.STANDARD)
        assertTrue(FeatureLevel.STANDARD < FeatureLevel.EVERYTHING)
    }

    @Test fun theRegistryHasTheSpecifiedCounts() {
        assertEquals(14, Feature.entries.count { it.level == FeatureLevel.SIMPLE })
        assertEquals(26, Feature.entries.count { it.level == FeatureLevel.STANDARD })
        assertEquals(18, Feature.entries.count { it.level == FeatureLevel.EVERYTHING })
    }

    @Test fun showsFollowsTheLevel() {
        for (f in listOf(Feature.IMPORT, Feature.CUT, Feature.SCULPT)) {
            for (level in FeatureLevel.entries) assertEquals("$f at $level", level >= f.level, at(level).shows(f))
        }
        assertTrue(at(FeatureLevel.SIMPLE).shows(Feature.IMPORT))
        assertFalse(at(FeatureLevel.SIMPLE).shows(Feature.CUT))
        assertTrue(at(FeatureLevel.STANDARD).shows(Feature.CUT))
        assertFalse(at(FeatureLevel.STANDARD).shows(Feature.SCULPT))
        assertTrue(at(FeatureLevel.EVERYTHING).shows(Feature.SCULPT))
    }

    @Test fun theDefaultStateShowsEveryFeature() {
        val s = UiState()
        assertEquals(FeatureLevel.EVERYTHING, s.chrome.featureLevel)
        assertTrue(s.chrome.featureLevelAsked)
        assertTrue(Feature.entries.all { s.shows(it) })
    }

    @Test fun everyFeatureHasASummaryAndEveryLevelAName() {
        assertTrue(Feature.entries.all { it.summary != 0 })
        assertTrue(FeatureLevel.entries.all { it.label != 0 })
        assertEquals(FeatureLevel.entries.size, FeatureLevel.entries.map { it.label }.distinct().size)
    }

    @Test fun edgeMenuNeedsBothTheSwitchAndTheLevel() {
        fun s(level: FeatureLevel, on: Boolean) = UiState(chrome = ChromeState(featureLevel = level, edgeMenu = on))
        assertTrue(s(FeatureLevel.EVERYTHING, true).edgeMenuOn)
        assertFalse(s(FeatureLevel.EVERYTHING, false).edgeMenuOn)
        assertFalse(s(FeatureLevel.STANDARD, true).edgeMenuOn)
        assertFalse(s(FeatureLevel.SIMPLE, true).edgeMenuOn)
    }

    @Test fun everyToolMapsToItsFeature() {
        assertNull(Tool.None.feature())
        assertEquals(Feature.PAINT_COLOR, Tool.Paint("color", 2, 1f).feature())
        assertEquals(Feature.PAINT_SUPPORT, Tool.Paint("support", 2, 1f).feature())
        assertEquals(Feature.PAINT_SEAM, Tool.Paint("seam", 2, 1f).feature())
        assertEquals(Feature.PAINT_FUZZY, Tool.Paint("fuzzy", 2, 1f).feature())
        assertEquals(Feature.PAINT_COLOR, Tool.Paint("other", 2, 1f).feature())
        assertEquals(Feature.SCULPT, Tool.Sculpt().feature())
        assertEquals(Feature.MESH_EDIT, Tool.MeshEdit().feature())
        assertEquals(Feature.LAY_ON_FACE, Tool.LayOnFace.feature())
        assertEquals(Feature.MEASURE, Tool.Measure.feature())
        assertEquals(Feature.CUT, Tool.Cut(1f).feature())
        assertEquals(Feature.LAYER_HEIGHT, Tool.LayerHeight.feature())
        assertEquals(Feature.BRIM_EARS, Tool.BrimEars().feature())
    }

    @Test fun toolsShowByTheirFeature() {
        assertTrue(at(FeatureLevel.SIMPLE).shows(Tool.None))
        assertFalse(at(FeatureLevel.SIMPLE).shows(Tool.Cut(1f)))
        assertTrue(at(FeatureLevel.STANDARD).shows(Tool.Cut(1f)))
        assertFalse(at(FeatureLevel.STANDARD).shows(Tool.Sculpt()))
    }

    @Test fun roomToolsMapToTheirFeature() {
        assertEquals(5, RoomTool.entries.size)
        assertEquals(Feature.SHAPE_BUILDER, RoomTool.SHAPES.feature())
        assertEquals(Feature.SHAPE_BUILDER, RoomTool.SKETCH.feature())
        assertEquals(Feature.PUSH_PULL, RoomTool.PUSH_PULL.feature())
        assertEquals(Feature.SCULPT, RoomTool.RESHAPE.feature())
        assertEquals(Feature.MESH_EDIT, RoomTool.MESH_EDIT.feature())
    }

    /** Every id of MenuTree.kt and the view ids, with the feature a level check uses (null: never gated). */
    private val menuIds: Map<String, Feature?> = mapOf(
        "plate.add" to null,
        "plate.add.import" to null, "plate.add.shape" to null, "plate.add.text" to null, "plate.add.samples" to null,
        "plate.add.svg" to Feature.ADD_SVG, "plate.add.part" to Feature.SHAPE_BUILDER, "plate.add.calibration" to Feature.CALIBRATION,
        "object" to null,
        "object.edit_shape" to Feature.SHAPE_BUILDER, "object.lay_on_face" to Feature.LAY_ON_FACE, "object.cut" to Feature.CUT,
        "object.paint" to Feature.PAINT_COLOR, "object.layer_height" to Feature.LAYER_HEIGHT, "object.brim_ears" to Feature.BRIM_EARS, "object.settings" to Feature.OBJECT_SETTINGS,
        "object.resize" to null, "object.rotate" to null, "object.center" to null,
        "selection" to null, "selection.duplicate" to null, "selection.delete" to null, "selection.center" to null,
        "selection.align" to Feature.ALIGN, "selection.align.left" to Feature.ALIGN, "selection.align.center_x" to Feature.ALIGN,
        "selection.align.right" to Feature.ALIGN, "selection.align.back" to Feature.ALIGN, "selection.align.center_y" to Feature.ALIGN,
        "selection.align.front" to Feature.ALIGN, "selection.assemble" to Feature.ASSEMBLE,
        "plate.edit" to null,
        "plate.edit.reshape" to Feature.SCULPT, "plate.edit.push_pull" to Feature.MESH_EDIT,
        "plate.edit.split" to Feature.SPLIT, "plate.edit.split.objects" to Feature.SPLIT, "plate.edit.split.parts" to Feature.SPLIT,
        "plate.edit.volume" to Feature.VOLUMES, "plate.edit.volume.part" to Feature.VOLUMES, "plate.edit.volume.modifier" to Feature.VOLUMES,
        "plate.edit.volume.support_blocker" to Feature.VOLUMES, "plate.edit.volume.support_enforcer" to Feature.VOLUMES,
        "plate.edit.volume.negative" to Feature.VOLUMES,
        "plate.edit.mesh" to null,
        "plate.edit.mesh.boolean" to Feature.MESH_BOOLEAN, "plate.edit.mesh.simplify" to Feature.MESH_SIMPLIFY,
        "plate.edit.mesh.deform" to Feature.MESH_DEFORM, "plate.edit.mesh.blend" to Feature.MESH_BLEND,
        "plate.edit.mesh.hollow" to Feature.MESH_HOLLOW, "plate.edit.mesh.repair" to Feature.MESH_REPAIR,
        "plate.edit.mesh.check" to Feature.MESH_REPAIR,
        "plate.edit.builder" to Feature.SHAPE_BUILDER,
        "plate.arrange" to null, "plate.arrange.arrange" to null, "plate.arrange.auto_orient" to null,
        "plate.arrange.select_multiple" to null, "plate.arrange.snap" to Feature.SNAP, "plate.arrange.move_lock" to Feature.MOVE_LOCK,
        "plate.duplicate" to null, "plate.delete" to null, "plate.measure" to Feature.MEASURE,
        "plate.meshedit" to Feature.MESH_EDIT, "plate.meshedit.shrink" to Feature.MESH_EDIT, "plate.meshedit.grow" to Feature.MESH_EDIT,
        "plate.meshedit.none" to Feature.MESH_EDIT, "plate.meshedit.all" to Feature.MESH_EDIT,
        "reshape" to Feature.SCULPT, "reshape.brush" to Feature.SCULPT, "reshape.brush.grab" to Feature.SCULPT,
        "reshape.strength" to Feature.SCULPT, "reshape.invert" to Feature.SCULPT, "reshape.mirror" to Feature.SCULPT,
        "reshape.mirror.x" to Feature.SCULPT, "reshape.done" to Feature.SCULPT,
        "view" to null, "view.iso" to null, "view.top" to null, "view.front" to null, "view.left" to null, "view.right" to null,
        "view.fit" to null, "view.section" to Feature.VIEW_SECTION,
        "view.realistic" to Feature.VIEW_EXTRAS, "view.layer_lines" to Feature.VIEW_EXTRAS, "view.edge_outline" to Feature.VIEW_EXTRAS,
        "view.wireframe" to Feature.VIEW_EXTRAS, "view.light" to Feature.VIEW_EXTRAS, "view.bounding_box" to null,
        "view.dimensions" to Feature.VIEW_EXTRAS,
    )

    @Test fun everyMenuIdMapsToItsFeature() {
        for ((id, feature) in menuIds) assertEquals(id, feature, featureOfMenuId(id))
    }

    @Test fun aPrefixOnlyMatchesOnADotBoundary() {
        assertNull(featureOfMenuId("plate.edit.splitx"))
        assertNull(featureOfMenuId("plate.edit.splitx.objects"))
        assertNull(featureOfMenuId("selection.alignment"))
        assertNull(featureOfMenuId("reshaped"))
        assertNull(featureOfMenuId("plate.meshedits"))
        assertEquals(Feature.SPLIT, featureOfMenuId("plate.edit.split.anything"))
    }

    @Test fun anUnknownIdMapsToNothing() {
        assertNull(featureOfMenuId(""))
        assertNull(featureOfMenuId("nothing"))
        assertNull(featureOfMenuId("plate.add.unknown"))
        assertNull(featureOfMenuId("plate.edit.mesh.unknown"))
    }

    @Test fun showsMenuUsesTheLevelAndLetsUngatedIdsThrough() {
        assertTrue(at(FeatureLevel.SIMPLE).showsMenu("plate.add.import"))
        assertTrue(at(FeatureLevel.SIMPLE).showsMenu("somewhere.else"))
        assertFalse(at(FeatureLevel.SIMPLE).showsMenu("object.cut"))
        assertTrue(at(FeatureLevel.STANDARD).showsMenu("object.cut"))
        assertFalse(at(FeatureLevel.STANDARD).showsMenu("plate.edit.mesh.boolean"))
        assertTrue(at(FeatureLevel.STANDARD).showsMenu("plate.edit.mesh.repair"))
        assertTrue(at(FeatureLevel.EVERYTHING).showsMenu("plate.edit.mesh.boolean"))
    }

    @Test fun aMenuIdThatOpensAToolHasTheToolsFeature() {
        val opens = mapOf(
            "object.cut" to Tool.Cut(1f), "object.paint" to Tool.Paint("color", 2, 1f), "plate.edit.reshape" to Tool.Sculpt(),
            "plate.edit.push_pull" to Tool.MeshEdit(), "plate.measure" to Tool.Measure, "object.layer_height" to Tool.LayerHeight,
            "object.lay_on_face" to Tool.LayOnFace, "object.brim_ears" to Tool.BrimEars(),
        )
        for ((id, tool) in opens) assertEquals(id, tool.feature(), featureOfMenuId(id))
    }

    @Test fun toolAfterLevelChangeKeepsOnlyShownTools() {
        for (level in FeatureLevel.entries) assertEquals(Tool.None, toolAfterLevelChange(Tool.None, level))
        for (tool in allTools) {
            assertEquals("$tool at EVERYTHING", tool, toolAfterLevelChange(tool, FeatureLevel.EVERYTHING))
            val feature = tool.feature()
            for (level in FeatureLevel.entries) {
                val want = if (feature == null || level >= feature.level) tool else Tool.None
                assertEquals("$tool at $level", want, toolAfterLevelChange(tool, level))
            }
        }
        val seam = Tool.Paint("seam", 2, 1f)
        assertEquals(seam, toolAfterLevelChange(seam, FeatureLevel.STANDARD))
        assertEquals(Tool.None, toolAfterLevelChange(seam, FeatureLevel.SIMPLE))
        val fuzzy = Tool.Paint("fuzzy", 2, 1f)
        assertEquals(fuzzy, toolAfterLevelChange(fuzzy, FeatureLevel.STANDARD))
        assertEquals(Tool.None, toolAfterLevelChange(fuzzy, FeatureLevel.SIMPLE))
        val support = Tool.Paint("support", 2, 1f)
        assertEquals(support, toolAfterLevelChange(support, FeatureLevel.STANDARD))
        assertEquals(Tool.None, toolAfterLevelChange(support, FeatureLevel.SIMPLE))
        assertEquals(Tool.None, toolAfterLevelChange(Tool.Sculpt(), FeatureLevel.STANDARD))
        assertEquals(Tool.None, toolAfterLevelChange(Tool.MeshEdit(), FeatureLevel.STANDARD))
        assertEquals(Tool.None, toolAfterLevelChange(Tool.Cut(1f), FeatureLevel.SIMPLE))
        assertEquals(Tool.Cut(1f), toolAfterLevelChange(Tool.Cut(1f), FeatureLevel.STANDARD))
    }
}
