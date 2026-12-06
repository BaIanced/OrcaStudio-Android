package app.orcaandroid.ui

import app.orcaandroid.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [levelSummary]: the picker's texts come from the registry, so they cannot drift from what a level shows. */
class LevelSummaryTest {
    private val allSummaries = Feature.entries.map { it.summary }.distinct()

    /** [ids] in the order of their first feature in the registry. */
    private fun registryOrder(ids: List<Int>) = ids.sortedBy { id -> Feature.entries.indexOfFirst { it.summary == id } }

    @Test fun addsAndHidesAreDisjointAndHaveNoDuplicates() {
        for (level in FeatureLevel.entries) {
            val s = levelSummary(level)
            assertEquals("$level adds", s.adds.distinct(), s.adds)
            assertEquals("$level hides", s.hides.distinct(), s.hides)
            assertEquals("$level shows", s.shows.distinct(), s.shows)
            assertTrue("$level", s.adds.intersect(s.hides.toSet()).isEmpty())
        }
    }

    @Test fun showsPlusHidesIsEverySummary() {
        for (level in FeatureLevel.entries) {
            val s = levelSummary(level)
            assertTrue("$level shows and hides do not overlap", s.shows.intersect(s.hides.toSet()).isEmpty())
            assertEquals("$level", allSummaries.toSet(), (s.shows + s.hides).toSet())
            assertEquals("$level", allSummaries.size, s.shows.size + s.hides.size)
        }
    }

    @Test fun addsAreWhatTheLevelShowsAndTheLowerLevelDoesNot() {
        val simple = levelSummary(FeatureLevel.SIMPLE)
        val standard = levelSummary(FeatureLevel.STANDARD)
        val everything = levelSummary(FeatureLevel.EVERYTHING)
        assertEquals(simple.shows, simple.adds)
        assertEquals(simple.shows + standard.adds, standard.shows)
        assertEquals(standard.shows + everything.adds, everything.shows)
    }

    @Test fun everythingHidesNothing() {
        assertTrue(levelSummary(FeatureLevel.EVERYTHING).hides.isEmpty())
        assertEquals(allSummaries, levelSummary(FeatureLevel.EVERYTHING).shows)
    }

    @Test fun standardAddsTheStandardTools() {
        val adds = levelSummary(FeatureLevel.STANDARD).adds
        for (id in listOf(R.string.fl_split, R.string.fl_assemble, R.string.fl_layer_height, R.string.fl_calibration, R.string.fl_cut,
            R.string.fl_paint_color, R.string.fl_paint_support, R.string.fl_shape_builder)) assertTrue("$id", id in adds)
    }

    @Test fun standardHidesTheEverythingTools() {
        val hides = levelSummary(FeatureLevel.STANDARD).hides
        for (id in listOf(R.string.fl_sculpt, R.string.fl_mesh_edit, R.string.fl_push_pull, R.string.fl_mesh_tools, R.string.fl_volumes,
            R.string.fl_scad_code)) assertTrue("$id", id in hides)
    }

    @Test fun simpleHidesTheStandardAndEverythingTools() {
        val hides = levelSummary(FeatureLevel.SIMPLE).hides
        assertTrue(R.string.fl_cut in hides)
        assertTrue(R.string.fl_sculpt in hides)
        assertTrue(R.string.fl_import !in hides)
    }

    @Test fun sharedSummariesAreListedOnce() {
        assertEquals(1, levelSummary(FeatureLevel.STANDARD).hides.count { it == R.string.fl_mesh_tools })
        assertEquals(1, levelSummary(FeatureLevel.STANDARD).adds.count { it == R.string.fl_snap_lock })
    }

    @Test fun listsFollowTheRegistryOrder() {
        for (level in FeatureLevel.entries) {
            val s = levelSummary(level)
            assertEquals(registryOrder(s.shows), s.shows)
            assertEquals(registryOrder(s.adds), s.adds)
            assertEquals(registryOrder(s.hides), s.hides)
        }
    }
}
