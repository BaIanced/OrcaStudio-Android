package app.orcaandroid.ui.settings

/**
 * Whether [text] is exactly one JSON value, as strict as nlohmann::json::accept on the desktop. org.json is no use
 * here: it stops after the first value and reads unquoted words, so `hello world` or `{} x` pass.
 */
internal fun isJson(text: String): Boolean {
    var i = 0
    fun space() { while (i < text.length && text[i] in " \t\r\n") i++ }
    fun eat(c: Char): Boolean = (i < text.length && text[i] == c).also { if (it) i++ }
    fun digits(): Boolean {
        val start = i
        while (i < text.length && text[i] in '0'..'9') i++
        return i > start
    }
    fun string(): Boolean {
        if (!eat('"')) return false
        while (i < text.length) {
            val c = text[i++]
            if (c == '"') return true
            if (c < ' ') return false
            if (c == '\\') {
                val e = text.getOrNull(i++) ?: return false
                if (e == 'u') {
                    if (i + 4 > text.length || text.substring(i, i + 4).any { Character.digit(it, 16) < 0 }) return false
                    i += 4
                } else if (e !in "\"\\/bfnrt") return false
            }
        }
        return false
    }
    fun number(): Boolean {
        eat('-')
        if (!eat('0') && !digits()) return false
        if (eat('.') && !digits()) return false
        if (eat('e') || eat('E')) {
            if (!eat('+')) eat('-')
            if (!digits()) return false
        }
        return true
    }
    fun value(depth: Int): Boolean {
        space()
        val ok = when (text.getOrNull(i)) {
            '{', '[' -> {
                val obj = text[i++] == '{'
                val end = if (obj) '}' else ']'
                space()
                if (depth > 200) false
                else if (eat(end)) true
                else {
                    var closed = false
                    while (true) {
                        if (obj) {
                            space()
                            if (!string()) break
                            space()
                            if (!eat(':')) break
                        }
                        if (!value(depth + 1)) break
                        if (eat(',')) continue
                        closed = eat(end)
                        break
                    }
                    closed
                }
            }
            '"' -> string()
            else -> listOf("true", "false", "null").firstOrNull { text.startsWith(it, i) }?.let { i += it.length; true } ?: number()
        }
        space()
        return ok
    }
    return value(0) && i == text.length
}
