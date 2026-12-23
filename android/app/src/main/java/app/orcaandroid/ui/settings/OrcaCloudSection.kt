package app.orcaandroid.ui.settings

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import app.orcaandroid.plugins.webUri
import android.os.Message
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.orcaandroid.R
import app.orcaandroid.net.OrcaCloud
import app.orcaandroid.net.OrcaCloudLoopback
import app.orcaandroid.plugins.Plugins
import app.orcaandroid.ui.models.PageKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Orca Cloud account (More screen): sign in / out, and the plugins the account subscribed to. [showPlugins] (the PYTHON_PLUGINS
 * level) hides the plugin list and its button; the sign-in rows stay.
 */
@Composable
internal fun OrcaCloudSection(showPlugins: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf<OrcaCloud.User?>(null) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var showLogin by remember { mutableStateOf(false) }
    var plugins by remember { mutableStateOf<List<OrcaCloud.Plugin>?>(null) }
    val installed by Plugins.plugins.collectAsState()
    val runtimeError by Plugins.status.collectAsState()
    var openPage by remember { mutableStateOf<Pair<String, String>?>(null) }
    var openConfig by remember { mutableStateOf<Pair<String, Plugins.Capability>?>(null) }

    LaunchedEffect(Unit) {
        user = onIo { OrcaCloud.user(context) }.getOrNull()
        busy = false
    }

    fun signIn(login: () -> OrcaCloud.User) {
        showLogin = false
        busy = true
        message = null
        scope.launch {
            onIo(login).fold({ user = it }, { message = "✗ ${it.message}" })
            busy = false
        }
    }

    Text(
        user?.let { u -> stringResource(R.string.orca_cloud_signed_in, u.nickname.ifEmpty { u.userName }) } ?: stringResource(R.string.orca_cloud_hint),
        style = MaterialTheme.typography.bodySmall,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (user == null) {
            OutlinedButton(onClick = { showLogin = true }, enabled = !busy) { Text(stringResource(R.string.orca_cloud_sign_in)) }
        } else {
            if (showPlugins) OutlinedButton(onClick = {
                busy = true
                message = null
                scope.launch {
                    onIo { OrcaCloud.subscribedPlugins(context) }.fold({ plugins = it }, { message = "✗ ${it.message}" })
                    // A rejected session signs out while loading.
                    user = onIo { OrcaCloud.user(context) }.getOrNull()
                    busy = false
                }
            }, enabled = !busy) { Text(stringResource(R.string.orca_cloud_plugins)) }
            TextButton(onClick = {
                busy = true
                scope.launch {
                    onIo { OrcaCloud.logout(context) }
                    user = null
                    busy = false
                }
            }, enabled = !busy) { Text(stringResource(R.string.bambu_account_sign_out)) }
        }
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    runtimeError?.let { Text("✗ $it", style = MaterialTheme.typography.bodySmall) }
    // Installed plugins and their pages (Pages capabilities).
    if (showPlugins) installed.forEach { p ->
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(p.name + if (p.version.isNotEmpty()) " ${p.version}" else "", style = MaterialTheme.typography.bodyMedium)
            if (p.error.isNotEmpty()) Text("✗ ${p.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                p.capabilities.filter { it.type == "pages" && it.enabled }.forEach { c ->
                    OutlinedButton(onClick = { openPage = p.key to c.name }) { Text(c.name) }
                }
            }
            val others = p.capabilities.filter { it.type != "pages" }.joinToString(", ") { "${it.name} (${it.type})" }
            if (others.isNotEmpty()) Text(others, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Every capability is configurable (desktop Plugins dialog), with its own page or as JSON.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                p.capabilities.forEach { c ->
                    TextButton(onClick = { openConfig = p.key to c }) { Text(stringResource(R.string.plugin_settings, c.name)) }
                }
            }
        }
    }
    openPage?.let { (key, cap) -> PluginPageDialog(key, cap) { openPage = null } }
    openConfig?.let { (key, cap) -> PluginConfigDialog(key, cap) { openConfig = null } }

    if (showLogin) OrcaCloudLoginDialog(
        onClose = { error ->
            showLogin = false
            if (error != null) message = "✗ $error"
        },
        onLogin = ::signIn,
    )
    if (showPlugins) plugins?.let { list ->
        AlertDialog(
            onDismissRequest = { plugins = null },
            title = { Text(stringResource(R.string.orca_cloud_plugins)) },
            text = {
                if (list.isEmpty()) Text(stringResource(R.string.orca_cloud_no_plugins))
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list, key = { it.id }) { p ->
                        var status by remember(p.id) {
                            mutableStateOf(installed.firstOrNull { it.cloudUuid == p.id }?.let { i ->
                                context.getString(R.string.orca_cloud_plugin_installed, i.version)
                            })
                        }
                        var installing by remember(p.id) { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name + if (p.version.isNotEmpty()) " ${p.version}" else "", style = MaterialTheme.typography.bodyLarge)
                                val sub = listOf(p.author, p.types.joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · ")
                                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                            }
                            if (installing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else TextButton(onClick = {
                                installing = true
                                scope.launch {
                                    status = runCatching {
                                        val file = onIo { OrcaCloud.downloadPlugin(context, p) }.getOrThrow()
                                        try {
                                            val u = user ?: error("Sign in to Orca Cloud first")
                                            if (!Plugins.isStarted) Plugins.start(context, File(context.filesDir, "data"), u.id)
                                            Plugins.install(file, p.id, p.name, p.version)
                                        } finally {
                                            file.delete()
                                        }
                                    }.fold({ "✓ " + context.getString(R.string.orca_cloud_plugin_installed, p.version) }, { "✗ ${it.message}" })
                                    installing = false
                                }
                            }) { Text(stringResource(R.string.orca_cloud_plugin_install)) }
                            val key = installed.firstOrNull { it.cloudUuid == p.id }?.key
                            if (!installing && key != null) TextButton(onClick = {
                                installing = true
                                scope.launch {
                                    status = runCatching { Plugins.remove(key) }
                                        .fold({ context.getString(R.string.orca_cloud_plugin_removed) }, { "✗ ${it.message}" })
                                    installing = false
                                }
                            }) { Text(stringResource(R.string.orca_cloud_plugin_remove)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { plugins = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

/** Runs [block] on the IO dispatcher. Failures become a [Result]; cancellation is not a failure. */
private suspend fun <T> onIo(block: () -> T): Result<T> = try {
    Result.success(withContext(Dispatchers.IO) { block() })
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/**
 * Orca Cloud's sign-in page in a WebView, driven like the desktop's ZUserLogin
 * (src-orca src/slic3r/GUI/WebUserLoginDialog.cpp): the page finds the slicer through `window.wx`
 * and asks for `get_login_cmd`; the reply is the PKCE `login_config`. An e-mail sign-in ends with a
 * `user_login` message carrying the tokens; Google / GitHub etc. ask for `thirdparty_login`, which
 * opens the browser and comes back through the [OrcaCloudLoopback] redirect with a code.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun OrcaCloudLoginDialog(onClose: (error: String?) -> Unit, onLogin: (login: () -> OrcaCloud.User) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var web by remember { mutableStateOf<WebView?>(null) }
    var done by remember { mutableStateOf(false) }
    var waitingForBrowser by remember { mutableStateOf(false) }

    fun close(error: String?) {
        if (done) return
        done = true
        onClose(error)
    }

    // The sign-in itself runs in the caller's scope, which outlives this dialog.
    fun login(block: () -> OrcaCloud.User) {
        if (done) return
        done = true
        onLogin(block)
    }

    val loopback = remember {
        runCatching {
            OrcaCloudLoopback(context.packageName) { code, state ->
                scope.launch { login { OrcaCloud.loginWithCode(context, code, state) } }
            }
        }.onFailure { Log.w("OrcaCloud", "loopback: ${it.message}") }.getOrNull()
    }
    DisposableEffect(Unit) { onDispose { loopback?.close() } }

    fun reply(json: String) = web?.evaluateJavascript("window.postMessage($json, '*')", null)

    fun openExternal(url: String) = runCatching { webUri(url)?.let { context.startActivity(Intent(Intent.ACTION_VIEW, it)) } }

    /** The hidden window of a target=_blank link, until its address is known. */
    val popup = remember { AtomicReference<WebView?>(null) }

    // One per dialog: an iframe never learns it.
    val key = remember { java.util.UUID.randomUUID().toString() }
    val bridge = remember {
        OrcaPageBridge(key) { message, keyed ->
            // Called on a WebView thread; the page's address is read on the main thread.
            scope.launch {
                val j = orcaCommand(message, keyed, web?.url, waitingForBrowser) ?: run {
                    Log.w("OrcaCloud", "ignored a message on ${PageKey.originOf(web?.url)}")
                    return@launch
                }
                val data = j.optJSONObject("data") ?: JSONObject()
                when (j.optString("command")) {
                    "get_login_cmd" -> reply(OrcaCloud.loginConfig(loopback?.port ?: OrcaCloud.LOOPBACK_PORT))
                    "user_login" -> login { OrcaCloud.loginWithMessage(context, data) }
                    "thirdparty_login" -> data.optString("url").takeIf { it.isNotEmpty() }?.let {
                        if (loopback == null) close(context.getString(R.string.orca_cloud_no_loopback))
                        else { waitingForBrowser = true; openExternal(it) }
                    }
                    "new_webpage" -> data.optString("url").takeIf { it.isNotEmpty() }?.let { openExternal(it) }
                    "get_localhost_url" -> reply(JSONObject()
                        .put("command", "get_localhost_url")
                        .put("sequence_id", j.optString("sequence_id"))
                        .put("response", JSONObject()
                            .put("base_url", "http://localhost:${loopback?.port ?: OrcaCloud.LOOPBACK_PORT}")
                            .put("result", "success"))
                        .toString())
                    else -> Log.i("OrcaCloud", "ignored sign-in page command ${j.optString("command")}")
                }
            }
        }
    }

    Dialog(onDismissRequest = { close(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.orca_cloud_sign_in), Modifier.weight(1f).padding(8.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { close(null) }) { Text(stringResource(R.string.cancel)) }
                }
                if (waitingForBrowser) Text(stringResource(R.string.orca_cloud_browser_hint), Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall)
                Box(Modifier.weight(1f)) {
                    val dark = app.orcaandroid.ui.components.appIsDark()
                    AndroidView(
                        factory = { ctx ->
                            app.orcaandroid.ui.components.themedWebView(ctx, dark).apply {
                                // AndroidView's default WRAP_CONTENT makes WebView lay pages out with height 0 (CSS 100vh = 0).
                                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                // The page looks for window.wx (or webkit.messageHandlers.wx) when it loads.
                                addJavascriptInterface(bridge, "wx")
                                webViewClient = object : app.orcaandroid.net.AdBlock.Client() {
                                    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                        super.onPageStarted(view, url, favicon)
                                        view.evaluateJavascript(orcaKeyJs(key), null)
                                    }
                                    override fun onPageCommitVisible(view: WebView, url: String?) {
                                        super.onPageCommitVisible(view, url)
                                        view.evaluateJavascript(orcaKeyJs(key), null)
                                    }
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        super.onPageFinished(view, url)
                                        view.evaluateJavascript(orcaKeyJs(key), null)
                                    }
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                        val url = request.url.toString()
                                        val target = if (request.isForMainFrame) signInLink(url) else SignInLink.STAY
                                        if (target == SignInLink.BROWSER && request.hasGesture()) openExternal(url)
                                        return target != SignInLink.STAY
                                    }
                                }
                                // The policy links ask for a new window (target=_blank), which only this callback sees.
                                settings.setSupportMultipleWindows(true)
                                webChromeClient = object : WebChromeClient() {
                                    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                                        val transport = resultMsg.obj as? WebView.WebViewTransport
                                        if (!isUserGesture || transport == null) return false
                                        popup.getAndSet(null)?.destroy()
                                        // Never shown: it only learns the address the window would open.
                                        val window = WebView(view.context)
                                        window.webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                                if (popup.compareAndSet(window, null)) {
                                                    openExternal(request.url.toString())
                                                    // Not from inside its own callback; its own post() would wait until it is attached.
                                                    android.os.Handler(android.os.Looper.getMainLooper()).post { window.destroy() }
                                                }
                                                return true
                                            }
                                        }
                                        popup.set(window)
                                        transport.webView = window
                                        resultMsg.sendToTarget()
                                        return true
                                    }
                                }
                                web = this
                                loadUrl(OrcaCloud.loginUrl())
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { popup.getAndSet(null)?.destroy(); web?.destroy() } }
}

/** Where a link of the sign-in page goes. */
internal enum class SignInLink { STAY, BROWSER, BLOCKED }

/** The sign-in page's own site stays in the dialog, except its policy pages; other web pages belong in the browser, and no other scheme opens. */
internal fun signInLink(url: String): SignInLink {
    val origin = PageKey.originOf(url)
    return when {
        origin == OrcaCloud.CLOUD_URL -> {
            val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#').trimEnd('/')
            if (path in POLICY_PATHS) SignInLink.BROWSER else SignInLink.STAY
        }
        origin.startsWith("https://") || origin.startsWith("http://") -> SignInLink.BROWSER
        else -> SignInLink.BLOCKED
    }
}

private val POLICY_PATHS = setOf("terms-and-privacy", "terms", "privacy")

/** A sign-in command is a few tokens at most; anything longer is not one. */
private const val MAX_COMMAND_CHARS = 256 * 1024

/**
 * The command in [message] when it may be acted on, else null. [current] is the WebView's address: only Orca Cloud's
 * sign-in origin counts. [keyed] is whether the call carried the main frame's key; without it only the page's
 * question for the login config is answered (it can ask before the key script has run), and not while a browser
 * sign-in that depends on the last config is under way.
 */
internal fun orcaCommand(message: String, keyed: Boolean, current: String?, browserPending: Boolean): JSONObject? {
    if (message.length > MAX_COMMAND_CHARS || PageKey.originOf(current) != OrcaCloud.CLOUD_URL) return null
    val j = runCatching { JSONObject(message) }.getOrNull() ?: return null
    return j.takeIf { keyed || (!browserPending && it.optString("command") == "get_login_cmd") }
}

/**
 * The `wx` object of the sign-in page. WebView shows it to every frame, and it has to be there before the page's own
 * script runs (the page looks for it then), so it can't be a [app.orcaandroid.ui.models.PageChannel]. Instead
 * [orcaKeyJs], run in the main frame only, makes the page's `window.wx` call [send] with [key].
 */
internal class OrcaPageBridge(private val key: String, private val onMessage: (message: String, keyed: Boolean) -> Unit) {
    @JavascriptInterface
    fun postMessage(message: String?) {
        if (message != null) onMessage(message, false)
    }

    @JavascriptInterface
    fun send(key: String?, message: String?) {
        if (message != null && key == this.key) onMessage(message, true)
    }
}

/** Gives the main frame's `window.wx` the [key], on Orca Cloud's sign-in origin only. */
internal fun orcaKeyJs(key: String) = """(function(){
  'use strict';
  if (location.protocol + '//' + location.host !== ${JSONObject.quote(OrcaCloud.CLOUD_URL)}) return;
  var app = window.wx;
  if (!app || !app.send) return;
  var key = ${JSONObject.quote(key)};
  window.wx = { postMessage: function(m){ app.send(key, typeof m === 'string' ? m : JSON.stringify(m)); } };
})()"""
