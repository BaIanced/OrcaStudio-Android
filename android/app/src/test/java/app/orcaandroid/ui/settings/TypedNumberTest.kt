package app.orcaandroid.ui.settings

import app.orcaandroid.core.OptionDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypedNumberTest {
    private fun def(type: String, min: Double? = null, max: Double? = null) = OptionDef(
        key = "k", label = "K", fullLabel = "K", category = "", tooltip = "", type = type, sidetext = "", mode = 0, min = min, max = max,
        enumValues = emptyList(), enumLabels = emptyList(), readonly = false, multiline = false, isCode = false,
    )

    // 0.95f as a double, which is how a libslic3r limit arrives.
    private val flow = def("floats", 0.0, 2.0)
    private val scale = def("float", 0.949999988, 5.0)

    @Test fun aDecimalCommaIsAPoint() {
        assertEquals("0.25", typedNumber(def("float"), "0.2", "0,25"))
        assertEquals("12.5%", typedNumber(def("float_or_percent"), "50%", "12,5%"))
        assertEquals("0.95", typedNumber(flow, "0.98", "0,95"))
        assertEquals("1.05", typedNumber(flow, "0.98", "1,05", entries = 2))
        assertEquals("0.95", typedNumber(flow, "0.98", "0,95", entries = 2))
        assertEquals("200.5", typedNumber(def("floats"), "200", "200,5", entries = 4))
    }

    @Test fun aListStaysAList() {
        assertEquals("200,150", typedNumber(def("floats"), "200", "200, 150"))
        assertEquals("200,150", typedNumber(def("floats"), "200", "200,150", entries = 2))
        assertEquals("190,200", typedNumber(def("ints"), "190", "190,200"))
        assertEquals("0.8,1.5", typedNumber(def("floats"), "0.8,1.2", "0.8,1.5"))
        assertEquals("nil,1.5", typedNumber(def("floats"), "nil,1.2", "nil,1.5"))
        assertNull(typedNumber(def("floats"), "0.8,1.2", "0.8,x"))
    }

    @Test fun pastALimitIsTheLimit() {
        assertEquals("0.95", typedNumber(scale, "1", "0.5"))
        assertEquals("5", typedNumber(scale, "1", "7"))
        assertEquals("100%", typedNumber(def("percent", 0.0, 100.0), "15%", "250"))
        assertEquals("2,1", typedNumber(flow, "1,1.1", "3,1"))
        // A value of the preset that is past a limit is not touched while it isn't edited.
        assertEquals("7", typedNumber(scale, "7", "7"))
    }

    @Test fun textThatIsNoNumberIsRefused() {
        for (t in listOf("", "abc", "1.2.3", "1 2", "NaN", "0x10", "1d", ".", "nil", "5%")) assertNull(t, typedNumber(def("float"), "1", t))
        assertNull(typedNumber(def("int"), "1", "1.5"))
    }

    @Test fun theSameNumberIsNoEdit() {
        assertEquals("0.2", typedNumber(def("float"), "0.2", "0.20"))
        assertEquals("15%", typedNumber(def("percent"), "15%", "15"))
        // 50 mm is not 50 %.
        assertEquals("50", typedNumber(def("float_or_percent"), "50%", "50"))
        assertEquals("20%", typedNumber(def("percent"), "15%", "20"))
        assertEquals("nil", typedNumber(def("percents"), "15%", "nil"))
    }

    /** A list without an entry stops the slice with "Assigning from an empty vector". */
    @Test fun aClearedListKeepsAnEntry() {
        for (type in listOf("floats", "ints", "percents", "floats_or_percents", "bools", "enums")) assertEquals(type, "1,0", clearedValue(def(type), "1,0"))
        assertEquals("\"\"", clearedValue(def("strings"), "Generic"))
        assertEquals("\"\"", clearedValue(def("strings"), "A;B"))
        assertEquals("", clearedValue(def("strings"), ""))
        assertEquals("", clearedValue(def("string"), "text"))
        assertEquals("", clearedValue(def("points"), "0x0,18x0,18x28"))
        assertEquals("0x0,180x0,180x180", clearedValue(def("points").copy(key = "printable_area"), "0x0,180x0,180x180"))
        assertEquals("5x5", clearedValue(def("point"), "5x5"))
    }
}
