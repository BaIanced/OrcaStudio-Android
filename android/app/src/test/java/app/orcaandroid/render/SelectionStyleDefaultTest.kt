package app.orcaandroid.render

import app.orcaandroid.ui.FeatureLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionStyleDefaultTest {
    @Test fun simpleStartsWithoutBoundingBox() {
        assertEquals(0, SelectionStyle.defaultFor(FeatureLevel.SIMPLE) and SelectionStyle.BOX)
        assertEquals(SelectionStyle.OUTLINE, SelectionStyle.defaultFor(FeatureLevel.SIMPLE))
    }

    @Test fun otherLevelsKeepTheBox() {
        assertEquals(SelectionStyle.DEFAULT, SelectionStyle.defaultFor(FeatureLevel.STANDARD))
        assertEquals(SelectionStyle.DEFAULT, SelectionStyle.defaultFor(FeatureLevel.EVERYTHING))
    }
}
