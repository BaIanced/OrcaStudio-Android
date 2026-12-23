package app.orcaandroid.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Checks a tool call's arguments against the tool's own schema before the tool runs. JSONObject's opt* methods
 * turn a value of the wrong type into the default, so a tool would otherwise do something else without a word.
 */
internal object McpArgs {
    /**
     * What is wrong with [args], or null when they fit [schema]. A null for a plain value means "not given" and is
     * removed; it stays where the tool gives it a meaning (objects, and types that list "null"). Missing required
     * arguments are left to the tools, whose messages say more. A schema without properties accepts anything.
     */
    fun check(schema: JSONObject, args: JSONObject): String? {
        val props = schema.optJSONObject("properties")?.takeIf { it.length() > 0 } ?: return null
        for (key in args.keys().asSequence().toList()) {
            val prop = props.optJSONObject(key)
                ?: return "Unknown argument $key (this tool takes ${props.keys().asSequence().sorted().joinToString()})"
            val types = prop.optJSONArray("type")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: listOf(prop.optString("type"))
            if (args.isNull(key)) {
                if ("null" !in types && "object" !in types) args.remove(key)
                continue
            }
            val value = args.get(key)
            if (types.none { fits(it, value, prop) }) return "$key must be ${types.joinToString(" or ") { wanted(it, prop) }}"
        }
        return null
    }

    private fun fits(type: String, value: Any, prop: JSONObject): Boolean = when (type) {
        "number" -> number(value) != null
        "integer" -> number(value)?.let { it % 1.0 == 0.0 && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() } == true
        "boolean" -> value is Boolean || value is String && (value.equals("true", true) || value.equals("false", true))
        "string" -> value !is JSONObject && value !is JSONArray
        "object" -> value is JSONObject
        "array" -> value is JSONArray && value.length() >= prop.optInt("minItems", 0) && value.length() <= prop.optInt("maxItems", Int.MAX_VALUE) &&
            (prop.optJSONObject("items")?.let { item ->
                (0 until value.length()).all { !value.isNull(it) && fits(item.optString("type"), value.get(it), item) }
            } ?: true)
        "null" -> false
        else -> true
    }

    /** [value] as a number the app can hold in a float; numbers in quotes count, as the opt* methods read them too. */
    private fun number(value: Any): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }?.takeIf { it.toFloat().isFinite() }

    private fun wanted(type: String, prop: JSONObject): String = when (type) {
        "number" -> "a number"
        "integer" -> "a whole number"
        "boolean" -> "true or false"
        "string" -> "text"
        "object" -> "an object"
        "array" -> {
            val min = prop.optInt("minItems", 0)
            val items = when (prop.optJSONObject("items")?.optString("type")) {
                "number" -> "numbers"
                "integer" -> "whole numbers"
                "string" -> "texts"
                else -> "values"
            }
            if (min > 0 && min == prop.optInt("maxItems", -1)) "an array of $min $items" else "an array of $items"
        }
        else -> type
    }
}
