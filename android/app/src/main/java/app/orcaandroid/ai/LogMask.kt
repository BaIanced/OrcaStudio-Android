package app.orcaandroid.ai

/** Masks secret-looking values in log lines before log_tail hands them to an AI client. */
object LogMask {
    /** A secret-looking key and its separator (also inside a JSON string, where the quotes are escaped). */
    private const val KEY = """(?:token|ticket|code|password|passwd|secret|key|cookie|auth\w*)\\?["']?\s*[:=]\s*"""
    /** A Digest header: every part of it (user name, nonce, response) goes. */
    private val DIGEST = Regex("""(?i)(auth\w*\\?["']?\s*[:=]\s*\\?["']?Digest\s+)\S.*""")
    /** A quoted value goes up to its closing quote, spaces included. */
    private val QUOTED = Regex("""(?i)($KEY(\\?["']))(?:(?!\2)(?:\\.|.))+""")
    private val PLAIN = Regex("""(?i)($KEY(?:(?:Bearer|Basic)\s+)?)(?!\\?["']|Digest\s)[^\s"',;&}]+""")

    fun mask(line: String): String = listOf(DIGEST, QUOTED, PLAIN).fold(line) { l, r -> r.replace(l) { it.groupValues[1] + "***" } }
}
