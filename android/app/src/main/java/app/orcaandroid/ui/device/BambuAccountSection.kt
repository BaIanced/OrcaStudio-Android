package app.orcaandroid.ui.device

import android.annotation.SuppressLint
import android.util.Log
import android.webkit.JavascriptInterface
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
import app.orcaandroid.ui.models.PageChannel
import app.orcaandroid.ui.models.PageKey
import app.orcaandroid.ui.models.PageMessage
import app.orcaandroid.ui.models.WX_NAMES_JS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BambuLoginDialog(onClose: (error: String?) -> Unit, onLogin: (login: () -> String) -> Unit) {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var channel by remember { mutableStateOf<PageChannel?>(null) }
    var done by remember { mutableStateOf(false) }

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

    Dialog(onDismissRequest = { close(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.bambu_account_sign_in), Modifier.weight(1f).padding(8.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { close(null) }) { Text(stringResource(R.string.cancel)) }
                }
                Box(Modifier.weight(1f)) {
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
                                    when (val step = signInStep(from, view.url, message)) {
                                        is SignInStep.Ticket -> login { BambuAccount.loginWithTicket(context, step.ticket) }
                                        is SignInStep.UserInfo -> login { BambuAccount.loginWithUserInfo(context, step.message) }
                                        null -> Log.i("BambuLogin", "ignored a sign-in page message")
                                    }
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
                                }
                                channel = pages
                                web = this
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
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
    DisposableEffect(Unit) { onDispose { channel?.close(); web?.destroy() } }
}

/** JavaScript interface object of the Orca Cloud sign-in; a named class so WebView's reflection sees a public method. */
internal class LoginJsBridge(private val onMessage: (String) -> Unit) {
    @JavascriptInterface
    fun postMessage(message: String) = onMessage(message)
}

/** Only Bambu's own sign-in sites (https) get a port and may complete a sign-in. */
private val SIGN_IN_HOSTS = listOf("bambulab.com", "bambulab.cn")

/** A sign-in hand-over is a ticket or a user record; anything longer is not one. */
private const val MAX_SIGN_IN_CHARS = 256 * 1024

/** What a sign-in page's message asks for. */
internal sealed interface SignInStep {
    data class Ticket(val ticket: String) : SignInStep
    data class UserInfo(val message: String) : SignInStep
}

/**
 * The sign-in step in [message], sent by the document [from] while the WebView shows [current]; null unless both are
 * Bambu's and it is one of the two hand-overs.
 */
internal fun signInStep(from: PageKey, current: String?, message: PageMessage): SignInStep? {
    if (message !is PageMessage.Post || !from.mayPost(SIGN_IN_HOSTS) || !PageKey(current).mayPost(SIGN_IN_HOSTS)) return null
    return when (message.json.optString("command")) {
        "user_ticket_login" -> message.json.optJSONObject("data")?.optString("ticket").orEmpty()
            .takeIf { it.isNotEmpty() }?.let(SignInStep::Ticket)
        "user_login" -> SignInStep.UserInfo(message.text)
        else -> null
    }
}

private const val SIGN_IN_JS = """
  function send(m){
    var s = String(typeof m === 'string' ? m : JSON.stringify(m));
    if (s.length <= __MAX_CHARS__) emit({ k: 'post' }, s);
  }
""" + WX_NAMES_JS
