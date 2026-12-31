package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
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
}
