package app.orcaandroid.scad

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Customizer values: what the draft and the project keep comes back in each parameter's own type. */
class ScadParamTest {
    /** As OpenSCAD's export_param writes them (src/core/customizer/ParameterObject.cc). */
    private val params = ScadParam.parse(JSONObject("""{"parameters": [
        {"name": "width", "type": "number", "initial": 60, "min": 10, "max": 200, "step": 1},
        {"name": "gap", "type": "number", "initial": 0.25, "step": 1},
        {"name": "at", "type": "number", "initial": [1, 2.5]},
        {"name": "hollow", "type": "boolean", "initial": true},
        {"name": "label", "type": "string", "initial": "Tag"},
        {"name": "sides", "type": "number", "initial": 96, "options": [{"name": "Round", "value": 96}, {"name": "Hexagon", "value": 6}]}
    ]}"""))

    @Test fun savedValuesComeBackInTheirType() {
        val values = mapOf("width" to 80.0, "gap" to 0.1, "at" to listOf(3.0, -4.25), "hollow" to false, "label" to "Lid", "sides" to 6.0)
        assertEquals(values, ScadParam.keep(ScadParam.decode(ScadParam.encode(values)), params))
    }

    @Test fun textThatLooksLikeANumberOrAVectorStaysText() {
        for (t in listOf("5", "[A] shelf", "[1, 2]", "true", ""))
            assertEquals(mapOf("label" to t), ScadParam.keep(ScadParam.decode(ScadParam.encode(mapOf("label" to t))), params))
    }

    @Test fun valuesOfAnotherTypeOrAGoneParameterAreDropped() {
        val old = mapOf("width" to "wide", "at" to listOf(1.0, 2.0, 3.0), "hollow" to 1.0, "gone" to 4.0)
        assertEquals(emptyMap<String, Any>(), ScadParam.keep(ScadParam.decode(ScadParam.encode(old)), params))
    }

    @Test fun readingAndWritingAgainGivesTheSameText() {
        val text = ScadParam.encode(mapOf("width" to 80.0, "at" to listOf(3.0, -4.25), "label" to "[x]"))
        assertEquals(text, ScadParam.encode(ScadParam.decode(text)))
    }
}
