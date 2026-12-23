package app.orcaandroid.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTextTest {
    @Test fun acceptsOneValue() {
        listOf("{}", " [1, -2.5e+3, true, null] ", "{\"a\":{\"b\":[\"c d\\n\\u00e9\"]}}", "\"x\"", "0")
            .forEach { assertTrue(it, isJson(it)) }
    }

    @Test fun refusesTrailingTextAndLooseSyntax() {
        listOf("", "hello", "hello world", "{} x", "{}{}", "1 2", "[1,]", "{\"a\":1,}", "{a:1}", "'a'", "01", "1.", "\"a", "\"a\nb\"", "[", "trueish")
            .forEach { assertFalse(it, isJson(it)) }
    }
}
