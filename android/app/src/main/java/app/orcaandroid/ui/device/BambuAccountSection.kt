package app.orcaandroid.ui.device

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.WebView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import app.orcaandroid.net.BambuAccount
import app.orcaandroid.net.BambuLoopback
import app.orcaandroid.net.OrcaCloud
import app.orcaandroid.net.bambuReturnPage
import app.orcaandroid.plugins.webUri
import app.orcaandroid.ui.components.NewWindowLinks
import app.orcaandroid.ui.models.PageChannel
import app.orcaandroid.ui.models.PageKey
import app.orcaandroid.ui.models.PageMessage
import app.orcaandroid.ui.models.WX_NAMES_JS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Bambu account for the Bambu printer types: sign in once, then pick a printer of the account to
 * fill in its serial number and LAN access code (no need to read the code off the printer).
 */
@Composable
internal fun BambuAccountSection(onPrinter: (BambuAccount.Printer) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf<String?>(null) }
    var printers by remember { mutableStateOf<List<BambuAccount.Printer>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showLogin by remember { mutableStateOf(false) }

    fun loadPrinters() {
        busy = true
        message = null
        scope.launch {
            onIo { BambuAccount.printers(context) }.fold(
                { list ->
                    printers = list
                    if (list.isEmpty()) message = context.getString(R.string.bambu_account_no_printers)
                    else if (list.size == 1) onPrinter(list[0])
                },
                { message = "✗ ${it.message}" })
            busy = false
        }
    }

    // Runs here, not in the sign-in dialog: the dialog closes as soon as the page hands over.
    fun signIn(login: () -> String) {
        showLogin = false
        busy = true
        message = null
        scope.launch {
            onIo(login).fold({ user = it; loadPrinters() }, { message = "✗ ${it.message}"; busy = false })
        }
    }

    LaunchedEffect(Unit) {
        user = onIo { BambuAccount.userName(context) }.getOrNull()
    }

    Text(
        user?.let { stringResource(R.string.bambu_account_signed_in, it) } ?: stringResource(R.string.bambu_account_hint),
        style = MaterialTheme.typography.bodySmall,
    )
    // Own rows: side by side in the narrow connection dialog, "Sign out" was squeezed into a one-letter column.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (user == null) {
            OutlinedButton(onClick = { showLogin = true }, enabled = !busy) { Text(stringResource(R.string.bambu_account_sign_in)) }
        } else {
            OutlinedButton(onClick = ::loadPrinters, enabled = !busy) { Text(stringResource(R.string.bambu_account_use_printer)) }
        }
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    }
    if (user != null) TextButton(onClick = {
        scope.launch {
            onIo { BambuAccount.logout(context) }
            user = null
            printers = null
        }
    }, enabled = !busy) { Text(stringResource(R.string.bambu_account_sign_out)) }
    printers?.takeIf { it.size > 1 }?.forEach { p ->
        Text("${p.name} · ${p.model} · ${p.serial}" + if (p.online) "" else " (offline)", style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().clickable { onPrinter(p) }.padding(vertical = 6.dp))
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

    if (showLogin) BambuLoginDialog(
        onClose = { error ->
            showLogin = false
            if (error != null) message = "✗ $error"
        },
        onLogin = ::signIn,
    )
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
 * Bambu's sign-in page in a WebView. Like in Bambu Studio, the page reports the result through a
 * "wx" script message handler: {"command":"user_ticket_login","data":{"ticket":...}} (or a ready
 * "user_login" message). [SIGN_IN_JS] provides that handler under the names the desktop
 * WebViews use (window.wx, webkit.messageHandlers.wx, chrome.webview); it reaches the app from
 * the main frame only ([PageChannel]).
 *
 * The Google, Apple and Facebook buttons work as on the desktop (WebUserLoginDialog.cpp): the page asks for a local
 * address ("get_localhost_url") and then for a sign-in page to open in the system browser ("thirdparty_login"), which
 * ends on that address with the ticket ([BambuLoopback]).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BambuLoginDialog(onClose: (error: String?) -> Unit, onLogin: (login: () -> String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var web by remember { mutableStateOf<WebView?>(null) }
    var channel by remember { mutableStateOf<PageChannel?>(null) }
    var done by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    val end = remember { app.orcaandroid.ui.components.PageEnd() }
    val loopback = remember { arrayOfNulls<BambuLoopback>(1) }
    // The page's links that ask for a new window go to the browser, web addresses only.
    val newWindows = remember { NewWindowLinks { url -> webUri(url)?.let { openInBrowser(context, it.toString()) } } }

    fun close(error: String?) {
        if (done) return
        done = true
        onClose(error)
    }

    // The sign-in itself runs in the caller's scope, which outlives this dialog.
    fun login(block: () -> String) {
        if (done) return
        done = true
        onLogin(block)
    }

    /** The local address for the browser's way back: one server per sign-in, a new one after a timeout. */
    fun localhostUrl(): String? {
        val open = loopback[0]?.takeIf { it.isOpen }?.also { it.extend() } ?: runCatching {
            BambuLoopback(
                isBambu = ::isSignInUrl,
                page = { ok -> returnPage(context, ok) },
                onTicket = { ticket -> scope.launch { login { BambuAccount.loginWithTicket(context, ticket) } } },
                onTimeout = { scope.launch { hint = context.getString(R.string.bambu_account_browser_timeout) } },
            )
        }.onFailure { Log.w("BambuLogin", "loopback: ${it.message}") }.getOrNull()
        loopback[0] = open
        return open?.let { "http://localhost:${it.port}" }
    }

    fun onStep(step: SignInStep, view: WebView) {
        if (done) return
        when (step) {
            is SignInStep.Ticket -> login { BambuAccount.loginWithTicket(context, step.ticket) }
            is SignInStep.UserInfo -> login { BambuAccount.loginWithUserInfo(context, step.message) }
            is SignInStep.LocalhostUrl -> localhostUrl()
                ?.let { view.evaluateJavascript("window.postMessage(${localhostReply(step.sequenceId, it)}, window.location.origin)", null) }
                ?: run { hint = context.getString(R.string.bambu_account_no_loopback) }
            is SignInStep.Browser -> hint = context.getString(when {
                loopback[0]?.isOpen != true -> R.string.bambu_account_no_loopback
                openInBrowser(context, step.url) -> R.string.orca_cloud_browser_hint
                else -> R.string.bambu_account_no_browser
            })
        }
    }

    Dialog(onDismissRequest = { close(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.bambu_account_sign_in), Modifier.weight(1f).padding(8.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { close(null) }) { Text(stringResource(R.string.cancel)) }
                }
                hint?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall) }
                Box(Modifier.weight(1f)) { app.orcaandroid.ui.components.PageOrRetry(end) {
                    val dark = app.orcaandroid.ui.components.appIsDark()
                    AndroidView(
                        factory = { ctx ->
                            app.orcaandroid.ui.components.themedWebView(ctx, dark).apply {
                                // AndroidView's default WRAP_CONTENT makes WebView lay pages out with height 0 (CSS 100vh = 0).
                                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                val view = this
                                val pages = PageChannel(view, SIGN_IN_JS, MAX_SIGN_IN_CHARS, { it.mayPost(SIGN_IN_HOSTS) }) { from, message ->
                                    signInStep(from, view.url, message)?.let { onStep(it, view) }
                                        ?: Log.i("BambuLogin", "ignored a sign-in page message")
                                }
                                webViewClient = object : app.orcaandroid.net.AdBlock.Client() {
                                    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                        super.onPageStarted(view, url, favicon)
                                        pages.started(url)
                                    }
                                    override fun onPageCommitVisible(view: WebView, url: String?) {
                                        super.onPageCommitVisible(view, url)
                                        pages.loaded(url)
                                    }
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        super.onPageFinished(view, url)
                                        pages.loaded(url)
                                    }
                                }.apply {
                                    onGone = {
                                        pages.close()
                                        channel = null
                                        web = null
                                        end.ended(it)
                                    }
                                }
                                settings.setSupportMultipleWindows(true)
                                webChromeClient = newWindows
                                channel = pages
                                web = this
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } }
            }
        }
    }
    LaunchedEffect(web) {
        val w = web ?: return@LaunchedEffect
        // Off the main thread: the first call starts obn (CA export, agent start).
        onIo { BambuAccount.clientVersion(context) to BambuAccount.loginUrl(context) }.fold({ (version, url) ->
            // The sign-in page offers the slicer hand-over only to Bambu's slicers.
            w.settings.userAgentString = "${w.settings.userAgentString} BBL-Slicer/v$version (dark) BBL-Language/en"
            w.loadUrl(url)
        }, { close(it.message ?: it.toString()) })
    }
    DisposableEffect(Unit) { onDispose { loopback[0]?.close(); channel?.close(); newWindows.close(); web?.destroy() } }
}

/** Only Bambu's own sign-in sites (https) get a port and may complete a sign-in. */
private val SIGN_IN_HOSTS = listOf("bambulab.com", "bambulab.cn")

private fun isSignInUrl(url: String): Boolean = PageKey(url).mayPost(SIGN_IN_HOSTS)

/** A sign-in hand-over is a ticket or a user record; anything longer is not one. */
private const val MAX_SIGN_IN_CHARS = 256 * 1024

/** What a sign-in page's message asks for. */
internal sealed interface SignInStep {
    data class Ticket(val ticket: String) : SignInStep
    data class UserInfo(val message: String) : SignInStep
    /** The page wants the local address the browser sign-in ends on, as the answer to message [sequenceId]. */
    data class LocalhostUrl(val sequenceId: String) : SignInStep
    /** The page wants its sign-in address [url] opened in the system browser. */
    data class Browser(val url: String) : SignInStep
}

/**
 * The sign-in step in [message], sent by the document [from] while the WebView shows [current]; null unless both are
 * Bambu's and it is one of the two hand-overs or a step of the browser sign-in.
 */
internal fun signInStep(from: PageKey, current: String?, message: PageMessage): SignInStep? {
    if (message !is PageMessage.Post || !from.mayPost(SIGN_IN_HOSTS) || !PageKey(current).mayPost(SIGN_IN_HOSTS)) return null
    return when (message.json.optString("command")) {
        "user_ticket_login" -> message.json.optJSONObject("data")?.optString("ticket").orEmpty()
            .takeIf { it.isNotEmpty() }?.let(SignInStep::Ticket)
        "user_login" -> SignInStep.UserInfo(message.text)
        "get_localhost_url" -> SignInStep.LocalhostUrl(message.json.optString("sequence_id"))
        "thirdparty_login" -> message.json.optJSONObject("data")?.optString("url").orEmpty()
            .takeIf(::isSignInUrl)?.let(SignInStep::Browser)
        else -> null
    }
}

/** The answer to "get_localhost_url", in the shape of WebUserLoginDialog.cpp. */
internal fun localhostReply(sequenceId: String, baseUrl: String): JSONObject = JSONObject()
    .put("command", "get_localhost_url")
    .put("sequence_id", sequenceId)
    .put("response", JSONObject().put("base_url", baseUrl).put("result", "success"))

/** The browser's last page: an intent link to the manifest's return filter, pinned to this package. */
private fun returnPage(context: Context, ok: Boolean): String = bambuReturnPage(
    context.getString(if (ok) R.string.bambu_browser_done else R.string.bambu_browser_failed),
    context.getString(if (ok) R.string.bambu_browser_done_text else R.string.bambu_browser_failed_text),
    context.getString(R.string.bambu_browser_return),
    "intent://signed-in#Intent;scheme=${OrcaCloud.RETURN_SCHEME};package=${context.packageName};end",
)

/** Opens [url] in a browser; false if there is none. The selector keeps other apps that claim Bambu's links out. */
private fun openInBrowser(context: Context, url: String): Boolean {
    val open = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).apply {
        selector = Intent(Intent.ACTION_VIEW, Uri.fromParts("http", "", null)).addCategory(Intent.CATEGORY_BROWSABLE)
    }
    return try {
        context.startActivity(open)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("BambuLogin", "no browser for the sign-in")
        false
    }
}

private const val SIGN_IN_JS = """
  function send(m){
    var s = String(typeof m === 'string' ? m : JSON.stringify(m));
    if (s.length <= __MAX_CHARS__) emit({ k: 'post' }, s);
  }
""" + WX_NAMES_JS
