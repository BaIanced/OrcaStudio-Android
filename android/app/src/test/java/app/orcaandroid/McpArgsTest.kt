package app.orcaandroid

import app.orcaandroid.ai.McpArgs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpArgsTest {
    private val schema = JSONObject("""{"type":"object","properties":{
        "n":{"type":"number"},"i":{"type":"integer"},"b":{"type":"boolean"},"s":{"type":"string"},"o":{"type":"object"},
        "v":{"type":"array","items":{"type":"number"},"minItems":3,"maxItems":3},
        "ids":{"type":"array","items":{"type":"integer"}},"r":{"type":["object","null"]}}}""")

    private fun check(json: String) = McpArgs.check(schema, JSONObject(json))

    @Test fun acceptsWhatTheToolsRead() {
        assertNull(check("""{"n":1.5,"i":3,"b":true,"s":"x","o":{},"v":[1,2.5,-3],"ids":[1,2],"r":{"count":2}}"""))
        assertNull(check("""{"n":"1.5","i":3.0,"b":"false","s":5,"v":["1","2","3"],"ids":[]}"""))
        assertNull(check("{}"))
    }

    @Test fun refusesTheWrongType() {
        assertEquals("v must be an array of 3 numbers", check("""{"v":90}"""))
        assertEquals("v must be an array of 3 numbers", check("""{"v":[1,2]}"""))
        assertEquals("v must be an array of 3 numbers", check("""{"v":[1,2,null]}"""))
        assertEquals("ids must be an array of whole numbers", check("""{"ids":[1,"a"]}"""))
        assertEquals("b must be true or false", check("""{"b":"yes"}"""))
        assertEquals("b must be true or false", check("""{"b":1}"""))
        assertEquals("i must be a whole number", check("""{"i":"abc"}"""))
        assertEquals("i must be a whole number", check("""{"i":1.5}"""))
        assertEquals("i must be a whole number", check("""{"i":4294967297}"""))
        assertEquals("s must be text", check("""{"s":{}}"""))
        assertEquals("o must be an object", check("""{"o":"{}"}"""))
        assertEquals("r must be an object or null", check("""{"r":3}"""))
    }

    @Test fun refusesNumbersThatAreNotFinite() {
        assertEquals("n must be a number", check("""{"n":"1e999"}"""))
        assertEquals("n must be a number", check("""{"n":1e60}"""))
    }

    @Test fun refusesUnknownNames() {
        assertTrue(check("""{"rotation":[0,0,90]}""")!!.startsWith("Unknown argument rotation"))
        assertNull(McpArgs.check(JSONObject("""{"type":"object","properties":{}}"""), JSONObject("""{"any":1}""")))
    }

    @Test fun nullMeansNotGivenExceptWhereItHasAMeaning() {
        val args = JSONObject("""{"s":null,"v":null,"o":null,"r":null}""")
        assertNull(McpArgs.check(schema, args))
        assertFalse(args.has("s"))
        assertFalse(args.has("v"))
        assertTrue(args.has("o"))
        assertTrue(args.has("r"))
    }
}
