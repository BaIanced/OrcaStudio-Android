package app.orcaandroid.net

import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * HTTP Digest (RFC 7616 / 2617) client side, for PrusaLink's user/password login. Holds the last
 * challenge so later requests can answer it without another round trip. Credentials are never logged
 * or put into exception messages.
 */
internal class DigestAuth(private val user: String, private val pass: String) {
    private var realm = ""
    private var nonce = ""
    private var opaque: String? = null
    private var qop: String? = null
    private var algorithm = "MD5"
    private var nc = 0

    val hasChallenge get() = nonce.isNotEmpty()

    /** Learns a `WWW-Authenticate` value; false when it is not a Digest challenge. */
    @Synchronized
    fun learn(header: String?): Boolean {
        if (header == null || !header.trimStart().startsWith("Digest", ignoreCase = true)) return false
        val params = PARAM.findAll(header.substringAfter(' ')).associate { m ->
            m.groupValues[1].lowercase() to (m.groupValues[2].ifEmpty { m.groupValues[3] })
        }
        realm = params["realm"].orEmpty()
        nonce = params["nonce"].orEmpty()
        opaque = params["opaque"]
        algorithm = params["algorithm"]?.takeIf { it.isNotBlank() } ?: "MD5"
        qop = params["qop"]?.split(',')?.map { it.trim() }?.let { if ("auth" in it) "auth" else null }
        nc = 0
        return nonce.isNotEmpty()
    }

    /** The `Authorization` header value for [method] on [url]. */
    @Synchronized
    fun header(method: String, url: String): String {
        val u = URL(url)
        val uri = u.path.ifEmpty { "/" } + (u.query?.let { "?$it" } ?: "")
        val md = when (algorithm.uppercase().removeSuffix("-SESS")) {
            "SHA-256" -> "SHA-256"
            else -> "MD5"
        }
        val ha1 = hash(md, "$user:$realm:$pass")
        val ha2 = hash(md, "$method:$uri")
        val sb = StringBuilder("Digest username=\"${esc(user)}\", realm=\"${esc(realm)}\", nonce=\"$nonce\", uri=\"$uri\"")
        val response = if (qop != null) {
            nc++
            val ncs = "%08x".format(nc)
            val cnonce = ByteArray(8).also { RNG.nextBytes(it) }.joinToString("") { "%02x".format(it) }
            sb.append(", qop=auth, nc=$ncs, cnonce=\"$cnonce\"")
            hash(md, "$ha1:$nonce:$ncs:$cnonce:auth:$ha2")
        } else {
            hash(md, "$ha1:$nonce:$ha2")
        }
        sb.append(", response=\"$response\"")
        if (algorithm.isNotEmpty()) sb.append(", algorithm=$algorithm")
        opaque?.let { sb.append(", opaque=\"$it\"") }
        return sb.toString()
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun hash(alg: String, s: String) =
        MessageDigest.getInstance(alg).digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private val PARAM = Regex("""(\w+)=(?:"([^"]*)"|([^,\s]*))""")
        private val RNG = SecureRandom()

        /** "user:password" stored in the key field selects Digest; a plain key stays X-Api-Key. */
        fun fromCredential(credential: String): DigestAuth? {
            val i = credential.indexOf(':')
            return if (i > 0) DigestAuth(credential.substring(0, i), credential.substring(i + 1)) else null
        }
    }
}
