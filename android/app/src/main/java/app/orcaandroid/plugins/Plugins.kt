package app.orcaandroid.plugins

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Orca plugin runtime: OrcaSlicer plugins (Python) installed from Orca Cloud, run by the
 * embedded CPython in the native core. Python starts once, after Orca Cloud sign-in; plugins
 * then live until the app process ends.
 */
object Plugins {
    data class Capability(val name: String, val type: String, val enabled: Boolean, val configUi: Boolean)
    data class Plugin(
        val key: String, val name: String, val version: String, val cloudUuid: String,
        val loaded: Boolean, val error: String, val capabilities: List<Capability>,
    )
    data class PageMessage(val pluginKey: String, val capability: String, val json: String)

    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "orca-plugins") }.asCoroutineDispatcher()

    private val _plugins = MutableStateFlow<List<Plugin>>(emptyList())
    val plugins: StateFlow<List<Plugin>> = _plugins

    private val _status = MutableStateFlow<String?>(null)
    /** Why the runtime is not running (start error), or null. */
    val status: StateFlow<String?> = _status

    private val _pageMessages = MutableSharedFlow<PageMessage>(extraBufferCapacity = 256)
    val pageMessages: SharedFlow<PageMessage> = _pageMessages

    @Volatile private var started = false
    /** The Orca Cloud account whose plugins are loaded and into whose folder new ones go. */
    @Volatile private var account: String? = null
    private lateinit var appContext: Context

    private val listener = object : PluginNative.Listener {
        override fun onPageMessage(pluginKey: String, capability: String, json: String) {
            _pageMessages.tryEmit(PageMessage(pluginKey, capability, json))
        }

        override fun onOpenUrl(url: String) {
            runCatching {
                appContext.startActivity(Intent(Intent.ACTION_VIEW, webUri(url) ?: return).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Log.w(TAG, "cannot open $url", it) }
        }
    }

    val isStarted get() = started

    fun runsFor(cloudUserId: String) = started && account == cloudUserId

    /**
     * Starts Python (once) and loads the plugins installed for this Orca Cloud user; those of an account it ran for
     * before are unloaded. The first start downloads the Python runtime (~9 MB, see [preparePythonHome]).
     */
    suspend fun start(context: Context, dataDir: File, cloudUserId: String) = withContext(thread) {
        appContext = context.applicationContext
        val result = runCatching {
            preparePythonHome(context, dataDir)
            JSONObject(PluginNative.start(cloudUserId, Locale.getDefault().toString(), listener))
        }.getOrElse { JSONObject().put("error", it.message ?: it.toString()) }
        apply(result)
        account = cloudUserId
        started = !result.has("error")
    }

    /** Installs a downloaded package and loads it; needs [start] first. */
    suspend fun install(file: File, cloudUuid: String, name: String, version: String) = withContext(thread) {
        check(started) { _status.value ?: "The plugin runtime is not running" }
        val result = JSONObject(PluginNative.install(file.path, cloudUuid, name, version))
        apply(result)
        result.optString("error").takeIf { it.isNotEmpty() }?.let { throw IOException(it) }
        Unit
    }

    /** Unloads a plugin and deletes its package; its settings stay, as on the desktop. */
    suspend fun remove(pluginKey: String) = withContext(thread) {
        check(started) { _status.value ?: "The plugin runtime is not running" }
        val result = JSONObject(PluginNative.remove(pluginKey))
        apply(result)
        result.optString("error").takeIf { it.isNotEmpty() }?.let { throw IOException(it) }
        Unit
    }

    suspend fun openPage(pluginKey: String, capability: String): String = withContext(thread) {
        val result = JSONObject(PluginNative.pageOpen(pluginKey, capability))
        result.optString("error").takeIf { it.isNotEmpty() }?.let { throw IOException(it) }
        result.getString("html")
    }

    /** A window.orca.postMessage() from the page; runs the plugin's on_message off the caller's thread. */
    suspend fun pageMessage(pluginKey: String, capability: String, json: String) = withContext(thread) {
        val result = JSONObject(PluginNative.pageMessage(pluginKey, capability, json))
        result.optString("error").takeIf { it.isNotEmpty() }?.let { Log.w(TAG, "page message: $it") }
        Unit
    }

    /** A capability's stored settings and its own settings page (empty when it has none). */
    data class Config(val config: String, val customHtml: String, val error: String)

    suspend fun openConfig(pluginKey: String, capability: Capability): Config = withContext(thread) {
        val r = JSONObject(PluginNative.configOpen(pluginKey, capability.name, capability.type))
        if (!r.has("config")) throw IOException(r.optString("error"))
        Config(r.get("config").toString(), r.optString("custom_html"), r.optString("error"))
    }

    /** Saves [config] (JSON text), or restores the plugin's defaults when null; returns what was stored. */
    suspend fun saveConfig(pluginKey: String, capability: Capability, config: String?): String = withContext(thread) {
        val r = JSONObject(
            if (config == null) PluginNative.configRestore(pluginKey, capability.name, capability.type)
            else PluginNative.configSave(pluginKey, capability.name, capability.type, config),
        )
        if (!r.optBoolean("ok")) throw IOException(r.optString("error"))
        r.get("config").toString()
    }

    /** Does not wait: the caller is a dialog on its way out, whose own scope is cancelled with it. */
    fun closePage(pluginKey: String, capability: String) {
        CoroutineScope(thread).launch { runCatching { PluginNative.pageClose(pluginKey, capability) } }
    }

    /**
     * Runs the slicing-pipeline plugins the sliced config selects on an exported G-code file, in
     * place (desktop: PostProcessor run_post_process_plugins). Returns the plugins' messages.
     */
    suspend fun postProcess(plate: Int, gcode: File, host: String, outputName: String): List<String> = withContext(thread) {
        if (!started) return@withContext emptyList()
        val result = JSONObject(PluginNative.postProcess(plate, gcode.path, host, outputName))
        result.optString("error").takeIf { it.isNotEmpty() }?.let { throw IOException(it) }
        val messages = result.optJSONArray("messages") ?: JSONArray()
        (0 until messages.length()).mapNotNull { i ->
            val m = messages.getJSONObject(i)
            val r = m.optJSONObject("result")
            Log.i(TAG, "post-process ${m.optString("capability")}: ${r?.optString("status")} ${r?.optString("message").orEmpty()}")
            r?.optString("message")?.takeIf { it.isNotEmpty() }
        }
    }

    private fun apply(result: JSONObject) {
        _status.value = result.optString("error").takeIf { it.isNotEmpty() }
        val arr = result.optJSONArray("plugins") ?: return
        _plugins.value = (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            val caps = p.optJSONArray("capabilities") ?: JSONArray()
            Plugin(
                p.optString("key"), p.optString("name"), p.optString("version"), p.optString("cloud_uuid"),
                p.optBoolean("loaded"), p.optString("error"),
                (0 until caps.length()).map { j ->
                    val c = caps.getJSONObject(j)
                    Capability(c.optString("name"), c.optString("type"), c.optBoolean("enabled"), c.optBoolean("config_ui"))
                },
            )
        }
    }

    /**
     * Installs the Python runtime in <data dir>/python, where OrcaSlicer's PythonInterpreter looks
     * for its home: the standard library, its extension modules and the libraries they link
     * (OpenSSL, SQLite). Only libpython is in the APK; the rest is fetched once, at the first plugin
     * start, from the pinned Chaquopy release on Maven Central and checked against its SHA-256
     * (assets/python/runtime, written by android/scripts/stage_python.py), and again after an app
     * update brings a different runtime. Then loads the linked libraries from there, so the
     * extension modules find them by soname.
     */
    private fun preparePythonHome(context: Context, dataDir: File) {
        val manifest = context.assets.open("python/runtime").bufferedReader().use { it.readText() }
        val lines = manifest.lines().map { it.trim().split(' ') }.filter { it.size > 1 }
        val home = File(dataDir, "python")
        val stamp = File(home, ".runtime")
        if (!(stamp.exists() && stamp.readText() == manifest)) {
            val staging = File(dataDir, "python.part")
            staging.deleteRecursively()
            val root = staging.canonicalPath + File.separator
            for (fetch in lines.filter { it[0] == "fetch" }) {
                val (_, key, url, sha256) = fetch
                // "file <key> <entry> <dest>" and "dir <key> <prefix> <dest prefix>" pick what to keep.
                val files = lines.filter { it[0] == "file" && it[1] == key }.associate { it[2] to it[3] }
                val dirs = lines.filter { it[0] == "dir" && it[1] == key }.map { it[2] to it[3] }
                val zipFile = File(dataDir, "python-$key.zip")
                try {
                    download(url, sha256, zipFile)
                    ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (entry.isDirectory) continue
                            val dest = files[entry.name]
                                ?: dirs.firstOrNull { entry.name.startsWith(it.first) }?.let { it.second + entry.name.removePrefix(it.first) }
                                ?: continue
                            val out = File(staging, dest)
                            if (!out.canonicalPath.startsWith(root)) throw IOException("Bad entry ${entry.name}")
                            out.parentFile?.mkdirs()
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    }
                } finally {
                    zipFile.delete()
                }
            }
            File(staging, ".runtime").writeText(manifest)
            home.deleteRecursively()
            if (!staging.renameTo(home)) throw IOException("Cannot install the Python runtime in $home")
        }
        for (load in lines.filter { it[0] == "load" }) System.load(File(home, load[1]).path)
    }

    /** Downloads [url] to [out] and checks its SHA-256. */
    private fun download(url: String, sha256: String, out: File) {
        Log.i(TAG, "fetching the Python runtime: $url")
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        try {
            if (c.responseCode != 200) throw IOException("Python runtime download failed: HTTP ${c.responseCode}")
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            c.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                        output.write(buf, 0, n)
                    }
                }
            }
            val got = digest.digest().joinToString("") { "%02x".format(it) }
            if (got != sha256) throw IOException("Python runtime download is corrupt (SHA-256 $got)")
        } finally {
            c.disconnect()
        }
    }

    private const val TAG = "OrcaPlugins"
}

/** [url] as something to hand to other apps: http and https only, null for any other scheme. */
internal fun webUri(url: String): Uri? = Uri.parse(url).normalizeScheme().takeIf { it.scheme == "http" || it.scheme == "https" }
