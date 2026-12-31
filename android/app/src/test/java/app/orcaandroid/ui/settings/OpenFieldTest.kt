package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenFieldTest {
    @Test fun sliceTakesWhatIsTypedInTheOpenField() {
        val set = ArrayList<String>()
        val a = Any(); val b = Any()
        OpenField.commit()
        OpenField.opened(a) { set += "a" }
        OpenField.commit()
        // The next field gets the focus before the first one says that it lost it.
        OpenField.opened(b) { set += "b" }
        OpenField.closed(a)
        OpenField.commit()
        OpenField.closed(b)
        OpenField.commit()
        assertEquals(listOf("a", "b"), set)
    }

    @Test fun aQuestionAboutTheTypedValueHoldsTheSlice() {
        val a = Any()
        assertTrue(OpenField.commit())
        // Asked when the focus left, long before: answered by now.
        OpenField.asks()
        assertTrue(OpenField.commit())
        OpenField.opened(a) { OpenField.asks() }
        assertFalse(OpenField.commit())
        OpenField.closed(a)
        assertTrue(OpenField.commit())
    }
}
