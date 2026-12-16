package app.orcaandroid.update

/** Pure helpers for the updater (no Android deps, JVM-testable). */
object UpdateLogic {
    private val TAG = Regex("""^android-v(.+)-r(\d+)$""")
    private val VER_RUN = Regex("""-r(\d+)$""")

    /** Run number from a release tag like "android-v0.1.2-r594", or null. */
    fun runFromTag(tag: String): Int? = TAG.find(tag)?.groupValues?.get(2)?.toIntOrNull()

    /** Run number from a versionName like "0.1.2-r594"; 0 when absent (local build). */
    fun runFromVersionName(name: String): Int = VER_RUN.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    data class Candidate(val tag: String, val draft: Boolean, val prerelease: Boolean)

    /** Newest candidate by run; drafts skipped, prereleases skipped unless allowed. */
    fun pickNewest(list: List<Candidate>, includePrereleases: Boolean): Candidate? =
        list.filter { !it.draft && (includePrereleases || !it.prerelease) && runFromTag(it.tag) != null }
            .maxByOrNull { runFromTag(it.tag)!! }

    /** Offer only if currentRun > 0 (local builds never update) and candidate run is higher. */
    fun isNewer(candidateRun: Int, currentRun: Int): Boolean = currentRun > 0 && candidateRun > currentRun

    /** Parses SHA256SUMS.txt lines "<hex>  ./<name>" into name -> lowercase hex. */
    fun parseSums(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (line in text.lineSequence()) {
            val m = Regex("""^([0-9a-fA-F]{64})\s+\*?(?:\./)?(.+?)\s*$""").find(line.trim()) ?: continue
            out[m.groupValues[2]] = m.groupValues[1].lowercase()
        }
        return out
    }
}
