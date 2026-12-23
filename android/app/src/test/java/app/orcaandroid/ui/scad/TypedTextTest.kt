package app.orcaandroid.ui.scad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TypedTextTest {
    @Test fun aLateEchoDoesNotTakeBackWhatWasTypedSince() {
        val t = TypedText("")
        t.type("a"); t.type("ab"); t.follow("a")
        assertEquals("ab", t.text)
        t.type("abc"); t.follow("ab"); t.follow("abc")
        assertEquals("abc", t.text)
    }

    @Test fun theOldValueShownAgainBeforeTheEchoChangesNothing() {
        val t = TypedText("x")
        t.type("xy"); t.follow("x")
        assertEquals("xy", t.text)
    }

    @Test fun anOutsideChangeReplacesTheText() {
        val t = TypedText("x")
        // The store skipped "xy".
        t.type("xy"); t.type("xyz"); t.follow("xyz"); t.follow("x")
        assertEquals("x", t.text)
        t.follow("other")
        assertEquals("other", t.text)
    }

    @Test fun anEditThatWentBackLeavesNoEchoToWaitFor() {
        val t = TypedText("x")
        t.type("xy"); t.type("x"); t.follow("x"); t.follow("xy")
        assertEquals("xy", t.text)
        assertFalse(t.type("xy"))
    }
}
