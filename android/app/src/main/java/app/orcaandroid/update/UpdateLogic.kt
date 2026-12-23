package app.orcaandroid.update

import java.net.URL
import org.json.JSONArray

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

    private const val CHECK_EVERY_MS = 24L * 3600_000

    /** Whether the daily check is due; a last check in the future (the clock was ahead then) counts as due. */
    fun checkDue(nowMs: Long, lastMs: Long): Boolean = nowMs - lastMs > CHECK_EVERY_MS || lastMs > nowMs

    /** Parses SHA256SUMS.txt lines "<hex>  ./<name>" into name -> lowercase hex. */
    fun parseSums(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (line in text.lineSequence()) {
            val m = Regex("""^([0-9a-fA-F]{64})\s+\*?(?:\./)?(.+?)\s*$""").find(line.trim()) ?: continue
            out[m.groupValues[2]] = m.groupValues[1].lowercase()
        }
        return out
    }

    /** The published SHA-256 of [name]; null when the sums are missing, damaged or don't list it (then nothing is installed). */
    fun expectedSum(sums: String?, name: String): String? = sums?.let { parseSums(it)[name] }

    /** Newest usable release in a GitHub "list releases" reply. One without an APK (still uploading) is passed over. */
    fun newestRelease(json: String, includePrereleases: Boolean): UpdateInfo? {
        val found = LinkedHashMap<Candidate, UpdateInfo>()
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val tag = r.getString("tag_name")
            val run = runFromTag(tag) ?: continue
            val list = r.optJSONArray("assets") ?: continue
            val assets = (0 until list.length()).map { list.getJSONObject(it) }
            val apk = assets.firstOrNull { it.getString("name").endsWith(".apk") } ?: continue
            val pre = r.optBoolean("prerelease")
            found[Candidate(tag, r.optBoolean("draft"), pre)] = UpdateInfo(
                tag, tag.removePrefix("android-v"), run, apk.getString("browser_download_url"), apk.getString("name"), apk.optLong("size"),
                assets.firstOrNull { it.getString("name") == "SHA256SUMS.txt" }?.getString("browser_download_url"),
                if (r.isNull("body")) "" else r.getString("body"), r.optString("html_url"), pre)
        }
        return pickNewest(found.keys.toList(), includePrereleases)?.let { found[it] }
    }

    /** Only https on GitHub's own hosts; release assets redirect to *.githubusercontent.com. */
    fun allowedUrl(u: URL): Boolean = u.protocol == "https" && (u.port == -1 || u.port == 443) &&
        u.host.lowercase().let { it == "github.com" || it == "api.github.com" || it.endsWith(".githubusercontent.com") }
}
