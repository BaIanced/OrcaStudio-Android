package app.orcaandroid.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import app.orcaandroid.BuildConfig
import app.orcaandroid.OrcaApp
import app.orcaandroid.R
import app.orcaandroid.core.OrcaException
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UpdateInfo(val tag: String, val versionName: String, val run: Int, val apkUrl: String, val apkName: String,
                      val sizeBytes: Long, val sumsUrl: String?, val notes: String, val htmlUrl: String, val prerelease: Boolean)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAtMs: Long) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    /** progress 0..1, -1 = unknown. */
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val apk: File) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo? = null) : UpdateState
}

/** Finds, downloads, verifies and installs newer releases of this app from GitHub. */
class UpdateManager private constructor(private val app: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val dir = File(app.cacheDir, "updates")
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** CI run of the installed build; 0 for a local build, which is never offered an update. */
    val currentRun: Int = UpdateLogic.runFromVersionName(BuildConfig.VERSION_NAME)

    /** The install in progress, so the result can be matched to it and a cancel can go back to "ready". */
    private class Pending(val sessionId: Int, val ready: UpdateState.ReadyToInstall) {
        /** Android asked for the user's confirmation. */
        @Volatile var prompted = false
    }
    @Volatile private var pending: Pending? = null

    fun check(includePrereleases: Boolean = true) {
        when (_state.value) {
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.ReadyToInstall, is UpdateState.Installing -> return
            else -> _state.value = UpdateState.Checking
        }
        scope.launch {
            _state.value = try {
                val newest = UpdateLogic.newestRelease(fetch(RELEASES_URL), includePrereleases)
                val now = System.currentTimeMillis()
                (app as OrcaApp).container.settings.updateLastCheckMs = now
                if (newest != null && UpdateLogic.isNewer(newest.run, currentRun)) UpdateState.Available(newest)
                else { dir.deleteRecursively(); UpdateState.UpToDate(now) }
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun download(info: UpdateInfo) {
        when (_state.value) {
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> return
            else -> _state.value = UpdateState.Downloading(info, -1f)
        }
        scope.launch {
            _state.value = try {
                UpdateState.ReadyToInstall(info, downloadVerified(info))
            } catch (e: Exception) {
                dir.deleteRecursively()
                UpdateState.Failed(e.message ?: e.javaClass.simpleName, info)
            }
        }
    }

    private fun downloadVerified(info: UpdateInfo): File {
        // The sums come first: without them there is no point in fetching 100 MB.
        val expected = UpdateLogic.expectedSum(info.sumsUrl?.let { fetch(it) }, info.apkName)
            ?: throw OrcaException(app.getString(R.string.update_no_checksum, info.run))
        val apk = File(dir, "update.apk")
        // Android may kill the app when "Allow installs" is switched on: a complete earlier download is reused.
        if (!apk.isFile || sha256(apk) != expected) {
            dir.deleteRecursively()
            dir.mkdirs()
            if (fetchTo(info, apk) != expected) throw OrcaException("checksum mismatch")
        }
        checkSigner(apk)
        return apk
    }

    /** Downloads the APK and returns its SHA-256. */
    private fun fetchTo(info: UpdateInfo, out: File): String = request(info.apkUrl) { c ->
        val total = if (info.sizeBytes > 0) info.sizeBytes else c.contentLengthLong
        val md = MessageDigest.getInstance("SHA-256")
        var done = 0L
        var shown = -1
        c.inputStream.use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    md.update(buf, 0, n)
                    done += n
                    if (total <= 0) continue
                    if (done > total) throw OrcaException("download is larger than expected")
                    val pct = (done * 100 / total).toInt()
                    if (pct != shown) { shown = pct; _state.value = UpdateState.Downloading(info, done.toFloat() / total) }
                }
            }
        }
        hex(md.digest())
    }

    private fun checkSigner(apk: File) {
        val pm = app.packageManager
        // GET_SIGNATURES too: older Android versions only read an archive's certificates when it is set.
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val new = pm.getPackageArchiveInfo(apk.path, flags) ?: throw OrcaException("not a valid APK")
        if (new.packageName != app.packageName) throw OrcaException("the APK is a different app")
        val signer = signers(new)
        if (signer.isEmpty() || signer != signers(pm.getPackageInfo(app.packageName, flags)))
            throw OrcaException("the APK is signed with a different key")
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> =
        (p.signingInfo?.apkContentsSigners ?: p.signatures).orEmpty()
            .mapTo(HashSet()) { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }

    fun canRequestInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))

    fun install() {
        val ready = _state.value as? UpdateState.ReadyToInstall ?: return
        _state.value = UpdateState.Installing(ready.info)
        // An unanswered earlier try is abandoned below; its result must not end this one.
        pending = null
        scope.launch {
            val installer = app.packageManager.packageInstaller
            try {
                // Sessions left over from an earlier try hold a full copy of the APK.
                installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                params.setSize(ready.apk.length())
                val id = installer.createSession(params)
                pending = Pending(id, ready)
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, ready.apk.length()).use { o ->
                        ready.apk.inputStream().use { it.copyTo(o, 1 shl 16) }
                        session.fsync(o)
                    }
                    // Mutable because the installer fills in the result extras; the explicit component keeps it ours.
                    val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    session.commit(PendingIntent.getBroadcast(app, id, Intent(app, UpdateReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender)
                }
            } catch (e: Exception) {
                pending?.let { runCatching { installer.abandonSession(it.sessionId) } }
                pending = null
                _state.value = UpdateState.Failed(e.message ?: e.javaClass.simpleName, ready.info)
            }
        }
    }

    /**
     * The app is in front again. Leaving the system prompt with Home (or Android not showing it because the app was in the
     * background) sends no result: offer Install again. [pending] stays, so a late result still counts.
     */
    fun onAppResumed() {
        val p = pending ?: return
        if (p.prompted && _state.value is UpdateState.Installing) _state.value = p.ready
    }

    /** Result of the install session, from [UpdateReceiver]. */
    internal fun onInstallResult(intent: Intent) {
        // After an update the result can reach the new version's process, which has no pending install: the file is done with there too.
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE) == PackageInstaller.STATUS_SUCCESS) dir.deleteRecursively()
        val p = pending ?: return
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != p.sessionId) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> try {
                p.prompted = true
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?: throw OrcaException("no install prompt")
                app.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                pending = null
                _state.value = UpdateState.Failed(e.message ?: e.javaClass.simpleName, p.ready.info)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                pending = null
                _state.value = UpdateState.Idle
            }
            // The user said no in the system prompt: the verified file is still good.
            PackageInstaller.STATUS_FAILURE_ABORTED -> { pending = null; if (_state.value is UpdateState.Installing) _state.value = p.ready }
            else -> {
                pending = null
                _state.value = UpdateState.Failed(
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "install error $status", p.ready.info)
            }
        }
    }

    fun dismiss() {
        val tag = when (val s = _state.value) {
            is UpdateState.Available -> s.info.tag
            is UpdateState.ReadyToInstall -> s.info.tag
            is UpdateState.Failed -> s.info?.tag
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> return
            else -> null
        }
        if (tag != null) prefs.edit().putString("skipped_tag", tag).apply()
        _state.value = UpdateState.Idle
    }

    fun skippedTag(): String? = prefs.getString("skipped_tag", null)

    private fun fetch(url: String): String = request(url) { c -> c.inputStream.bufferedReader().use { it.readText() } }

    /** GET over https from GitHub hosts only. Redirects are followed by hand so that every hop is checked. */
    private fun <T> request(url: String, body: (HttpURLConnection) -> T): T {
        var next = URL(url)
        repeat(6) {
            if (!UpdateLogic.allowedUrl(next)) throw OrcaException("blocked address: ${next.protocol}://${next.host}")
            val c = (next.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "OrcaStudio-Android-updater")
            }
            try {
                when (val code = c.responseCode) {
                    200 -> return body(c)
                    301, 302, 303, 307, 308 ->
                        next = URL(next, c.getHeaderField("Location") ?: throw OrcaException("HTTP $code without a target"))
                    else -> throw OrcaException("HTTP $code from ${next.host}")
                }
            } finally {
                c.disconnect()
            }
        }
        throw OrcaException("too many redirects")
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return hex(md.digest())
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    companion object {
        private const val RELEASES_URL = "https://api.github.com/repos/BaIanced/OrcaStudio-Android/releases?per_page=20"

        @Volatile private var instance: UpdateManager? = null

        fun get(context: Context): UpdateManager = instance ?: synchronized(this) {
            instance ?: UpdateManager(context.applicationContext).also { instance = it }
        }
    }
}

/** Receives the install session's status (not exported; only our own PendingIntent reaches it). */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = UpdateManager.get(context).onInstallResult(intent)
}
