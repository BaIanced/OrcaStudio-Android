package app.orcaandroid.net

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Answers an RTSP server's "WWW-Authenticate" challenge: Digest (RFC 2617 / 7616), or Basic on an encrypted connection. */
internal class RtspAuth private constructor(
    private val digest: Boolean,
    private val params: Map<String, String>,
    private val user: String,
    private val password: String,
) {
    private var count = 0

    /** The "Authorization" header value for one request. */
    fun header(method: String, uri: String, cnonce: String = newCnonce()): String {
        if (!digest) return "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())
        val realm = params["realm"].orEmpty()
        val nonce = params["nonce"].orEmpty()
        val ha1 = hash("$user:$realm:$password")
        val ha2 = hash("$method:$uri")
        val out = StringBuilder("Digest username=\"$user\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\"")
        if (params["qop"].orEmpty().split(',').any { it.trim().equals("auth", ignoreCase = true) }) {
            val nc = (++count).toString(16).padStart(8, '0')
            out.append(", response=\"${hash("$ha1:$nonce:$nc:$cnonce:auth:$ha2")}\", qop=auth, nc=$nc, cnonce=\"$cnonce\"")
        } else out.append(", response=\"${hash("$ha1:$nonce:$ha2")}\"")
        params["opaque"]?.let { out.append(", opaque=\"$it\"") }
        params["algorithm"]?.let { out.append(", algorithm=$it") }
        return out.toString()
    }

    private fun hash(s: String): String =
        hex(MessageDigest.getInstance(ALGORITHMS.getValue(params["algorithm"].orEmpty().uppercase())).digest(s.toByteArray()))

    companion object {
        private val ALGORITHMS = mapOf("" to "MD5", "MD5" to "MD5", "SHA-256" to "SHA-256")
        private val PARAM = Regex("([A-Za-z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|([^\\s,\"]+))")

        /** The best answerable one of [challenges] (header values), or null. Basic would show the password if not [encrypted]. */
        fun of(challenges: List<String>, user: String, password: String, encrypted: Boolean): RtspAuth? {
            for (c in challenges) {
                if (!c.trim().startsWith("Digest", ignoreCase = true)) continue
                val params = PARAM.findAll(c.trim().substring(6)).associate {
                    it.groupValues[1].lowercase() to (it.groups[2] ?: it.groups[3])!!.value
                }
                if (params["algorithm"].orEmpty().uppercase() in ALGORITHMS) return RtspAuth(true, params, user, password)
            }
            if (encrypted && challenges.any { it.trim().startsWith("Basic", ignoreCase = true) }) return RtspAuth(false, emptyMap(), user, password)
            return null
        }

        private fun newCnonce() = hex(ByteArray(8).also { SecureRandom().nextBytes(it) })

        private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}
