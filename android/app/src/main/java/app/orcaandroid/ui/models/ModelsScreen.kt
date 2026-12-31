package app.orcaandroid.ui.models

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.webkit.URLUtil
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.Refresh
import app.orcaandroid.ui.components.KeyboardOnOk
import app.orcaandroid.ui.components.PageFiles
import app.orcaandroid.ui.components.SplitAroundCutout
import app.orcaandroid.ui.components.rowKeys
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.orcaandroid.R
import app.orcaandroid.net.AdBlock
import app.orcaandroid.net.BambuAccount
import app.orcaandroid.net.FilamentProfiles
import app.orcaandroid.net.ModelDownloads
import app.orcaandroid.net.PrinterModel
import app.orcaandroid.ui.AppViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import app.orcaandroid.ui.prepare.Tip

/**
 * A model site in the Models tab. [hosts] may post page messages (MakerWorld's slicer commands).
 * [custom] sites are the user's own (added with the + tab, removed with a long-press).
 */
data class ModelSite(val label: String, val home: String, val hosts: List<String> = emptyList(), val custom: Boolean = false) {
    companion object {
        val MAKERWORLD = ModelSite("MakerWorld", "https://makerworld.com/en", listOf("makerworld.com", "makerworld.com.cn", "bambulab.com", "bambulab.cn"))
        val PRINTABLES = ModelSite("Printables", "https://www.printables.com/")
        val THINGIVERSE = ModelSite("Thingiverse", "https://www.thingiverse.com/")
        val FILAMENT_PROFILES = ModelSite("3D Filament Profiles", FilamentProfiles.HOME)
        val THANGS = ModelSite("Thangs", "https://thangs.com/")
        val CULTS3D = ModelSite("Cults3D", "https://cults3d.com/")
        val BUILT_IN = listOf(MAKERWORLD, PRINTABLES, THINGIVERSE, FILAMENT_PROFILES, THANGS, CULTS3D)

        /** The https (or http) address typed for a site of your own, or null when it isn't a web address. A bare "example.com" gets https://. */
        fun parseAddress(input: String): String? {
            val t = input.trim()
            if (t.isEmpty() || t.any(Char::isWhitespace)) return null
            val withScheme = if (t.contains("://")) t else "https://$t"
            val u = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
            val host = u.host?.takeIf { it.contains('.') } ?: return null
            if (u.scheme?.lowercase() !in setOf("http", "https") || host.isEmpty()) return null
            return u.toString()
        }
    }
}

/**
 * The Models tab's browser. It outlives the tab (kept by the caller), so switching tabs keeps the
 * page, its history and the sign-in.
 */
class ModelBrowser internal constructor(private val context: Context, private val vm: AppViewModel, private val dark: Boolean, private val files: PageFiles) {
    private val scope: CoroutineScope = MainScope()
    private val prefs = context.getSharedPreferences("orca", Context.MODE_PRIVATE)
    var site by mutableStateOf(ModelSite.MAKERWORLD)
        private set
    /** The user's own sites, shown after the built-in ones; kept in the preferences. */
    var customSites by mutableStateOf(loadCustomSites())
        private set
    val sites: List<ModelSite> get() = ModelSite.BUILT_IN + customSites
    var progress by mutableIntStateOf(100)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set
    private var started = false
    /** Counts the loads asked for, so a MakerWorld sign-in ticket that arrives late can't undo a newer choice. */
    private var loads = 0
    var adBlockOn by mutableStateOf(AdBlock.isEnabled(context))
        private set
    /** Listing pages with page numbers (Thingiverse, Printables) load the next page as you scroll. */
    var infiniteScroll by mutableStateOf(prefs.getBoolean(PREF_INFINITE_SCROLL, true))
        private set
    /** MakerWorld's printer chip for the current printer preset ("A1", "X1 Carbon", ...), or null when unknown. */
    private fun chipLabel(): String? {
        val model = vm.state.value.device.printer?.let(PrinterModel::ofPreset) ?: return null
        return if (model == "X1C") "X1 Carbon" else model
    }

    /** The element picker: waiting for a tap, and the outlined element (selector to label). */
    var picking by mutableStateOf(false)
        private set
    var picked by mutableStateOf<Pair<String, String>?>(null)
        private set
    /** Bumped when the blocked elements change, so their list re-reads them. */
    var rulesVersion by mutableIntStateOf(0)
        private set
    // The WebView's own (Android) user agent; read before any site changes it.
    private val mobileUserAgent by lazy { web.settings.userAgentString }

    /**
     * MakerWorld serves its phone site (with the Bambu Handy hand-over) to an Android user agent.
     * Its full desktop site (header, sidebar, "Open in Bambu Studio" as a bambustudio:// link the app
     * handles) is served to a desktop Chrome user agent; there is no slicer mode (user, 2026-10-14).
     */
    private fun makerWorldUserAgent(): String {
        val chrome = Regex("Chrome/[0-9.]+").find(mobileUserAgent)?.value ?: "Chrome/118.0.0.0"
        val desktop = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
        return desktop
    }


    /** Replaced when its page process ends ([pageProcessGone]). */
    var web: WebView by mutableStateOf(newWeb())
        private set

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun newWeb(): WebView = app.orcaandroid.ui.components.themedWebView(context.also {
        // `adb shell setprop log.tag.OrcaWeb DEBUG` (then restart) makes the pages inspectable (chrome://inspect).
        if (Log.isLoggable(WEB_DEBUG_TAG, Log.DEBUG)) WebView.setWebContentsDebuggingEnabled(true)
    }, dark).apply {
        // AndroidView's default WRAP_CONTENT makes WebView lay pages out with height 0 (CSS 100vh = 0).
        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        // Model pages open in window.open() / target=_blank; without multiple windows they load here.
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        // Pinch zoom, without the old on-screen +/- buttons; Ctrl+wheel zooms like a desktop browser.
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        setOnGenericMotionListener { v, e ->
            if (e.action != android.view.MotionEvent.ACTION_SCROLL || (e.metaState and android.view.KeyEvent.META_CTRL_ON) == 0) return@setOnGenericMotionListener false
            val wheel = e.getAxisValue(android.view.MotionEvent.AXIS_VSCROLL)
            if (wheel != 0f) (v as WebView).zoomBy(if (wheel > 0) 1.1f else 1 / 1.1f)
            true
        }
        // Swipe in from the left edge = back, from the right edge = forward (user, 2026-10-14). The system's own
        // back gesture takes the outermost few dp on gesture navigation, so the zone is wider than that. The
        // listener only watches (returns false): the page still sees the touches.
        val dp = context.resources.displayMetrics.density
        var edge = 0 // -1 = started at the left edge, 1 = right edge, 0 = neither / cancelled
        var downX = 0f
        var downY = 0f
        // A finger or mouse press that stays in place is a tap (a scroll isn't): it lets the page start one download.
        val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        var still = false
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> still = !autoTap
                android.view.MotionEvent.ACTION_MOVE -> if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > slop) still = false
                android.view.MotionEvent.ACTION_POINTER_DOWN, android.view.MotionEvent.ACTION_CANCEL -> still = false
                android.view.MotionEvent.ACTION_UP -> if (still) { gate.tapped(page.origin); fileTaps.tapped(page.origin) }
            }
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = e.x; downY = e.y
                    edge = when { e.x <= 40 * dp -> -1; e.x >= v.width - 40 * dp -> 1; else -> 0 }
                }
                android.view.MotionEvent.ACTION_POINTER_DOWN, android.view.MotionEvent.ACTION_CANCEL -> edge = 0
                android.view.MotionEvent.ACTION_UP -> {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    if (edge != 0 && Math.abs(dx) >= 80 * dp && Math.abs(dx) > 2 * Math.abs(dy)) {
                        if (edge < 0 && dx > 0) { v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); back() }
                        else if (edge > 0 && dx < 0) { v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); forward() }
                    }
                    edge = 0
                }
            }
            false
        }
        // Enter on a focused link or button (hardware keyboard, D-pad) counts as a tap too; Space presses buttons only.
        setOnKeyListener { _, code, e ->
            if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                val enter = code in setOf(android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
                if (enter) gate.tapped(page.origin)
                if (enter || code == android.view.KeyEvent.KEYCODE_SPACE) fileTaps.tapped(page.origin)
            }
            false
        }
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : AdBlock.Client() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (ModelDownloads.isSlicerLink(url)) {
                    ModelDownloads.parseSlicerLink(url)?.let { (file, name) -> download(file, name) }
                        ?: vm.toast(context.getString(R.string.models_bad_link))
                    return true
                }
                // Other apps' links (mailto:, intent:, market:) are not followed inside the tab.
                return request.url.scheme !in setOf("http", "https")
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                files.leave()
                pendingBlobs.clear()
                channel.started(url)
                picking = false
                picked = null
                updateNav()
            }
            override fun onPageCommitVisible(view: WebView, url: String?) {
                super.onPageCommitVisible(view, url)
                channel.loaded(url)
            }
            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                channel.loaded(url)
                view.evaluateJavascript(ZOOM_JS, null)
                if (adBlockOn) view.evaluateJavascript(AdBlock.PICKER_JS, null)
                if (infiniteScroll) view.evaluateJavascript(MORE_JS, null)
                chipLabel()?.let { view.evaluateJavascript(PRINTER_JS.replace("__LABEL__", it), null) }
                updateNav()
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                updateNav()
                val model = modelPopupPage(url)?.takeIf { site == ModelSite.MAKERWORLD } ?: return
                // Replacing the pop-up's history entry: with a new one, Back returned to it and opened the model again.
                view.evaluateJavascript("location.replace(${JSONObject.quote(model)})", null)
            }
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                super.onRenderProcessGone(view, detail)
                pageProcessGone(view)
                return true
            }
        }
        webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) { this@ModelBrowser.progress = newProgress }
            override fun onShowFileChooser(view: WebView, callback: android.webkit.ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
                files.ask(callback, params, tapped = fileTaps.request(page.origin) == DownloadGate.Answer.START || assisted())
        }
        // Plain file downloads (Printables, Thingiverse, MakerWorld's "Download STL/3MF").
        setDownloadListener { url, _, disposition, mime, _ ->
            val named = ModelDownloads.dispositionName(disposition)
            val guessed = URLUtil.guessFileName(url, disposition, mime)
            // Files the page builds itself (profile exports) are blob: or data: addresses.
            if (url.startsWith("blob:") || url.startsWith("data:")) pageFile(url, named, guessed)
            else download(url, named ?: guessed)
        }
    }

    private fun loadCustomSites(): List<ModelSite> = runCatching {
        val a = org.json.JSONArray(prefs.getString(PREF_CUSTOM_SITES, "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val home = ModelSite.parseAddress(o.getString("url")) ?: return@mapNotNull null
            ModelSite(o.getString("name"), home, custom = true)
        }
    }.getOrDefault(emptyList())

    /** Adds a site of your own from a name and an http(s) address, and opens it. False when the address isn't a web address or the name is empty. */
    fun addCustomSite(name: String, address: String): Boolean {
        val home = ModelSite.parseAddress(address) ?: return false
        val label = name.trim().take(40).ifEmpty { return false }
        val added = ModelSite(label, home, custom = true)
        if (added !in customSites) customSites = customSites + added
        saveCustomSites()
        open(added)
        return true
    }

    fun removeCustomSite(target: ModelSite) {
        if (!target.custom) return
        customSites = customSites - target
        saveCustomSites()
        if (site == target) open(ModelSite.MAKERWORLD)
    }

    private fun saveCustomSites() {
        val a = org.json.JSONArray()
        customSites.forEach { a.put(JSONObject().put("name", it.label).put("url", it.home)) }
        prefs.edit().putString(PREF_CUSTOM_SITES, a.toString()).apply()
    }

    private fun updateNav() {
        canGoBack = web.canGoBack()
        canGoForward = web.canGoForward()
    }

    fun start() {
        if (started) return
        started = true
        open(site)
    }

    /** When the page process last ended, to not open a page again and again that ends it. */
    private var goneAt = -GONE_AGAIN_MS

    /** [dead]'s page process ended and it can't be used any more. A new view takes its place, which opens the site when the tab shows. */
    private fun pageProcessGone(dead: WebView) {
        if (dead !== web) return
        loads++
        files.leave()
        channel.close()
        pendingBlobs.clear()
        pendingDownload = null
        picking = false
        picked = null
        progress = 100
        (dead.parent as? ViewGroup)?.removeView(dead)
        dead.destroy()
        web = newWeb()
        channel = newChannel()
        updateNav()
        val now = android.os.SystemClock.elapsedRealtime()
        started = now - goneAt < GONE_AGAIN_MS
        goneAt = now
    }

    /** Opens a site's home page; MakerWorld through the account's sign-in ticket when signed in. */
    fun open(target: ModelSite) {
        val load = ++loads
        site = target
        if (target != ModelSite.MAKERWORLD) {
            web.settings.userAgentString = mobileUserAgent
            web.loadUrl(target.home)
            return
        }
        scope.launch {
            val ticket = withContext(Dispatchers.IO) { runCatching { BambuAccount.webTicket(context) }.getOrNull() }
            if (load != loads) return@launch
            web.settings.userAgentString = makerWorldUserAgent()
            val host = "https://makerworld.com/"
            web.loadUrl(if (ticket != null) "${host}api/sign-in/ticket?to=${Uri.encode(target.home)}&ticket=$ticket" else target.home)
        }
    }

    /** Opens [url] of a site other than MakerWorld (which needs its sign-in ticket and user agent). */
    fun openUrl(url: String) {
        loads++
        started = true
        val host = Uri.parse(url).host.orEmpty()
        site = sites.firstOrNull { Uri.parse(it.home).host?.removePrefix("www.") == host.removePrefix("www.") } ?: site
        web.settings.userAgentString = mobileUserAgent
        web.loadUrl(url)
    }

    /** A MakerWorld page by path ("following", "contests"); slicer mode has no header to reach them. */
    fun openMakerWorld(path: String) = web.loadUrl("https://makerworld.com/en/$path")

    /**
     * A page of the signed-in MakerWorld user ("collections", "browsing-history", "" = profile).
     * The page looks the handle up itself (/api/v1/user-service/my/profile, "name"), with its cookies.
     */
    fun openMakerWorldUser(path: String) = web.evaluateJavascript(
        "fetch('/api/v1/user-service/my/profile').then(function(r){return r.json()}).then(function(j){" +
            "location.href='/en/@'+encodeURIComponent(j.name)+'${if (path.isEmpty()) "" else "/$path"}'})" +
            ".catch(function(){location.href='/en'})", null)

    fun searchMakerWorld(query: String) = openMakerWorld("search/models?keyword=" + Uri.encode(query.trim()))

    fun back() { if (web.canGoBack()) web.goBack() }
    fun forward() { if (web.canGoForward()) web.goForward() }
    fun reload() = web.reload()

    /** Ad blocking on / off for every app WebView; the page reloads without (or with) it. */
    fun toggleAdBlock() {
        adBlockOn = !adBlockOn
        AdBlock.setEnabled(context, adBlockOn)
        cancelPick()
        web.reload()
    }

    fun toggleInfiniteScroll() {
        infiniteScroll = !infiniteScroll
        prefs.edit().putBoolean(PREF_INFINITE_SCROLL, infiniteScroll).apply()
        web.reload()
    }

    /** The current page's site, the key of its blocked elements. */
    fun currentSite() = AdBlock.site(web.url)
    fun blockedHere() = AdBlock.blocked(context, currentSite())

    /** Picks the next tapped / clicked element (a right-click or long-press picks one directly). */
    fun startPicking() {
        picked = null
        picking = true
        web.evaluateJavascript(AdBlock.PICKER_JS + ";__orcaPick.start()", null)
    }
    fun pickWider() = web.evaluateJavascript("window.__orcaPick&&__orcaPick.up()", null)
    fun pickNarrower() = web.evaluateJavascript("window.__orcaPick&&__orcaPick.down()", null)
    fun cancelPick() {
        picking = false
        picked = null
        web.evaluateJavascript("window.__orcaPick&&__orcaPick.stop()", null)
    }

    /** Hides the outlined element (and the ones its selector matches) on this site from now on. */
    fun blockPicked() {
        val selector = picked?.first ?: return
        AdBlock.block(context, currentSite(), selector)
        cancelPick()
        rulesChanged()
    }

    /** Shows one blocked element again, or all of this site's when [selector] is null. */
    fun unblock(selector: String?) {
        AdBlock.unblock(context, currentSite(), selector)
        rulesChanged()
    }

    private fun rulesChanged() {
        rulesVersion++
        web.evaluateJavascript(AdBlock.applyJs(context, web.url), null)
    }

    /** The pages' messages, from the main frame only; any web page gets a port, [pageMessage] checks what it sends. */
    private fun newChannel() = PageChannel(web, BRIDGE_JS, MAX_MESSAGE_CHARS, { it.origin.startsWith("http") }, { it.mayPost(site.hosts) }, ::pageMessage)
    private var channel = newChannel()
    /** The document in the main frame; replaced whenever another one starts. */
    private val page: PageKey get() = channel.page
    private val gate = DownloadGate(android.os.SystemClock::elapsedRealtime)
    /** One file question per tap, counted apart from the downloads: a page may take a picture and hand back a model. */
    private val fileTaps = DownloadGate(android.os.SystemClock::elapsedRealtime)
    /** A screen reader or switch presses the page's buttons without a touch or key here; WebView asks for a tap itself. */
    private fun assisted() = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isEnabled == true
    /** The app's own tap on a human check is under way: it is not the user's. */
    private var autoTap = false

    /** A download the page started without a recent tap, waiting for the user's answer. */
    class PendingDownload(val site: String, val name: String, val drop: () -> Unit, val start: () -> Unit)
    var pendingDownload by mutableStateOf<PendingDownload?>(null)
        private set

    fun answerDownload(yes: Boolean) {
        val asked = pendingDownload ?: return
        pendingDownload = null
        if (yes) asked.start() else { gate.declined(); asked.drop() }
    }

    /** Runs [start] when the user just tapped the page; otherwise asks first ([DownloadGate]). [drop] runs instead when it won't start. */
    private fun gated(name: String, drop: () -> Unit = {}, start: () -> Unit) {
        if (pendingDownload != null) return drop()
        when (gate.request(page.origin)) {
            DownloadGate.Answer.START -> start()
            DownloadGate.Answer.ASK -> pendingDownload = PendingDownload(page.origin.substringAfter("://"), name.substringAfterLast('/').take(80), drop, start)
            DownloadGate.Answer.REFUSE -> { Log.w(TAG, "refused a download without a tap"); drop() }
        }
    }

    private fun download(url: String, name: String) {
        val label = name.ifBlank { url.substringAfterLast('/') }
        gated(label) {
            val ua = web.settings.userAgentString
            vm.files.openDownloaded(context.getString(R.string.models_downloading, label)) {
                ModelDownloads.download(context, url, name, ua)
            }
        }
    }

    /**
     * A blob: or data: download. Its address says nothing about the file (WebView's guess is the blob's ID), so
     * the page is asked for the download name of the link that was clicked.
     */
    private fun pageFile(url: String, disposition: String?, guessed: String) {
        web.evaluateJavascript(nameJs(url)) { result ->
            val linkName = runCatching { org.json.JSONTokener(result).nextValue() as? String }.getOrNull()
            val (save, shown) = pageFileName(linkName, disposition, guessed)
            val label = shown ?: context.getString(R.string.models_download_page_file)
            gated(label, drop = { if (url.startsWith("blob:")) web.evaluateJavascript(releaseJs(url), null) }) {
                if (url.startsWith("data:")) saveData(url, save, context.getString(R.string.models_downloading, label))
                else {
                    pendingBlobs[url] = save
                    channel.connect()
                    web.evaluateJavascript(blobJs(page, url), null)
                }
            }
        }
    }

    /** Page messages, as the desktop's MakerWorld / MakerLab WebViews receive them (window.wx etc.). */
    private fun pageMessage(from: PageKey, message: PageMessage) {
        if (!message.allowedOn(from, site.hosts)) return
        when (message) {
            is PageMessage.Post -> handle(message.json)
            PageMessage.TooLarge -> tooLarge()
            // A blob download's content as a data: URL and its link's download name; only for blobs the listener asked for.
            is PageMessage.Blob -> {
                val name = pendingBlobs.remove(message.url) ?: return
                saveData(message.data, message.name.ifBlank { name })
            }
            // Over the size limit, or gone.
            is PageMessage.BlobFailed -> {
                if (pendingBlobs.remove(message.url) == null) return
                if (message.big) tooLarge() else vm.toast(context.getString(R.string.models_page_file_gone))
            }
            // The element picker's reports ([AdBlock.PICKER_JS]); blocking still needs the user's tap on Block.
            is PageMessage.Picked -> {
                if (!adBlockOn) return
                picking = false
                picked = message.selector.take(1000) to message.label.take(80)
            }
        }
    }

    private val pendingBlobs = HashMap<String, String>()

    private fun tooLarge() = vm.toast(context.getString(R.string.models_page_file_too_large, (ModelDownloads.MAX_INLINE_BYTES shr 20).toInt()))

    /** Opens a base64 file the page handed over, unless it is over the limit; checked before anything is decoded. */
    private fun saveData(data: String, name: String,
        busy: String = context.getString(R.string.models_downloading, name.ifEmpty { context.getString(R.string.models_download_page_file) })) {
        if (ModelDownloads.base64Size(data) > ModelDownloads.MAX_INLINE_BYTES) return tooLarge()
        vm.files.openDownloaded(busy) { ModelDownloads.saveBase64(context, data, name) }
    }

    /** A page command; the caller checked that the page may send them ([PageKey.mayPost]). */
    private fun handle(j: JSONObject) {
        when (val cmd = j.optString("command")) {
            "makerworld_model_open" -> j.optJSONObject("model")?.optString("url")?.takeIf { it.isNotEmpty() }?.let { link ->
                val decoded = Uri.decode(link)
                val parsed = if (ModelDownloads.isSlicerLink(decoded)) ModelDownloads.parseSlicerLink(decoded)
                    else ModelDownloads.parseSlicerLink("bambustudio://open?file=$decoded")
                parsed?.let { (file, name) -> download(file, name) }
            }
            "homepage_makerlab_open_3mf_binary" -> j.optString("3mf").takeIf { it.isNotEmpty() }?.let { data ->
                val name = j.optString("3mf_name").ifEmpty { "makerlab.3mf" }.let { if (it.endsWith(".3mf", true)) it else "$it.3mf" }
                gated(name) { saveData(data, name, context.getString(R.string.loading_model)) }
            }
            "homepage_makerlab_stl_download" -> j.optString("file_data").takeIf { it.isNotEmpty() }?.let { data ->
                val name = j.optString("file_name").ifEmpty { "makerlab.stl" }
                val reply = JSONObject().put("command", cmd).put("sequence_id", j.opt("sequence_id")).put("file_name", name).put("result", "success")
                gated(name) {
                    saveData(data, if (name.contains('.')) name else "$name.stl", context.getString(R.string.loading_model))
                    web.evaluateJavascript("window.postMessage($reply)", null)
                }
            }
            "common_openurl" -> j.optString("url").takeIf { it.startsWith("https://") }?.let {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            "orca_printer_chip_missing" -> chipLabel()?.let { vm.toast(context.getString(R.string.models_printer_chip_missing, it)) }
            "homepage_login_or_register" -> vm.toast(context.getString(R.string.models_sign_in_hint))
            else -> Log.i(TAG, "ignored page command ${cmd.take(64)}")
        }
    }

    fun destroy() {
        loads++
        if (active?.get() === this) active = null
        files.leave()
        (web.parent as? ViewGroup)?.removeView(web)
        channel.close()
        web.destroy()
    }

    init { active = java.lang.ref.WeakReference(this) }

    /**
     * MCP `models_human_check`: when the page shows Cloudflare's "Verify you are human" box, taps it like a finger
     * (once it has had time to turn from a spinner into a box; again if the check stays) and waits for the page to
     * go on. The user's standing OK covers these taps (2026-10-16).
     */
    suspend fun humanCheck(): String = withContext(Dispatchers.Main) {
        check(web.isShown) { "The Models tab isn't on screen: open it in the app" }
        var taps = 0
        var seen = 0
        var lastTap = 0
        for (second in 0 until 25) {
            val s = probeCheck()
            val page = "\"${s?.optString("t").orEmpty()}\" (${Uri.parse(web.url.orEmpty()).let { it.host + it.path }})"
            if (s == null || !s.optBoolean("check")) {
                return@withContext if (taps > 0) "Passed after $taps tap(s), ${second}s: now on $page" else "No human check on $page"
            }
            val box = s.optJSONArray("box")
            if (box != null) seen++
            if (box != null && seen >= 2 && taps < 3 && (taps == 0 || second - lastTap >= 6)) {
                // The checkbox sits 21 CSS px in from the widget's left edge, half way down its 65 px.
                val k = web.width / s.optDouble("w", 1.0)
                tapAt(((box.optDouble(0) + 21) * k).toFloat(), ((box.optDouble(1) + 32) * k).toFloat())
                taps++
                lastTap = second
            }
            delay(1000)
        }
        if (taps > 0) "Tapped $taps time(s); still on the check after 25 s" else "The check's box did not show within 25 s"
    }

    private suspend fun probeCheck(): JSONObject? {
        val done = CompletableDeferred<String?>()
        web.evaluateJavascript(HUMAN_CHECK_JS) { done.complete(it) }
        val raw = withTimeoutOrNull(3_000) { done.await() } ?: return null
        return runCatching { JSONObject(org.json.JSONTokener(raw).nextValue() as String) }.getOrNull()
    }

    private suspend fun tapAt(x: Float, y: Float) {
        val t = android.os.SystemClock.uptimeMillis()
        fun send(action: Int) = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), action, x, y, 0).run {
            source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            web.dispatchTouchEvent(this)
            recycle()
        }
        autoTap = true
        send(android.view.MotionEvent.ACTION_DOWN)
        autoTap = false
        delay(90)
        send(android.view.MotionEvent.ACTION_UP)
    }

    companion object {
        /** The live browser, for the MCP tools (null until the Models tab first opens). */
        var active: java.lang.ref.WeakReference<ModelBrowser>? = null
    }
}

@Composable
fun ModelsScreen(browser: ModelBrowser) {
    LaunchedEffect(browser, browser.web) { browser.start() }
    // Android's back button goes back in the page history first.
    androidx.activity.compose.BackHandler(enabled = browser.canGoBack) { browser.back() }
    Column(Modifier.fillMaxSize()) {
        // Fullscreen portrait: the buttons and the site chips share the strip beside the camera hole.
        SplitAroundCutout(Modifier.padding(horizontal = 4.dp), left = {
            val small = Modifier.size(40.dp)
            Tip(stringResource(R.string.back)) { IconButton(onClick = browser::back, small, enabled = browser.canGoBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }
            Tip(stringResource(R.string.forward)) { IconButton(onClick = browser::forward, small, enabled = browser.canGoForward) { Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.forward)) } }
            Tip(stringResource(R.string.reload)) { IconButton(onClick = browser::reload, small) { Icon(Icons.Default.Refresh, stringResource(R.string.reload)) } }
            Tip(stringResource(R.string.home)) { IconButton(onClick = { browser.open(browser.site) }, small) { Icon(Icons.Default.Home, stringResource(R.string.home)) } }
        }, right = {
            // Beside the camera hole: just the menu.
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                AdBlockMenu(browser)
            }
        })
        SiteTabs(browser)
        if (browser.picking || browser.picked != null) PickerBar(browser)
        if (browser.progress < 100) LinearProgressIndicator(progress = { browser.progress / 100f }, modifier = Modifier.fillMaxWidth())
        Box(Modifier.weight(1f).fillMaxWidth()) {
            key(browser.web) {
                AndroidView(
                    factory = { browser.web.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    browser.pendingDownload?.let { asked ->
        AlertDialog(
            onDismissRequest = { browser.answerDownload(false) },
            title = { Text(stringResource(R.string.models_download_ask_title)) },
            text = { Text(stringResource(R.string.models_download_ask, asked.site, asked.name)) },
            confirmButton = { TextButton(onClick = { browser.answerDownload(true) }) { Text(stringResource(R.string.update_download)) } },
            dismissButton = { TextButton(onClick = { browser.answerDownload(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The sites as browser-style tabs: the label with a line under the active one (like the plate tabs). Long-press your own site to remove it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteTabs(browser: ModelBrowser) {
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ModelSite?>(null) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        browser.sites.forEach { site ->
            val active = browser.site == site
            // IntrinsicSize.Max: in the scrolling row the width is unbounded, and the line's fillMaxWidth came out 0 wide.
            Box(Modifier.combinedClickable(onLongClick = if (site.custom) ({ removing = site }) else null) { browser.open(site) }
                .padding(horizontal = 14.dp).height(44.dp).width(IntrinsicSize.Max)) {
                Text(site.label, style = MaterialTheme.typography.labelLarge, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    modifier = Modifier.align(Alignment.Center).padding(bottom = 4.dp))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent, RoundedCornerShape(1.dp)))
            }
        }
        Tip(stringResource(R.string.models_add_site)) {
            IconButton(onClick = { adding = true }, Modifier.size(40.dp)) { Icon(Icons.Default.Add, stringResource(R.string.models_add_site)) }
        }
    }
    if (adding) AddSiteDialog(browser) { adding = false }
    removing?.let { target ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.models_remove_site_title, target.label)) },
            text = { Text(target.home) },
            confirmButton = { TextButton(onClick = { browser.removeCustomSite(target); removing = null }) { Text(stringResource(R.string.remove)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** "Add your own site": a name and an https address. */
@Composable
private fun AddSiteDialog(browser: ModelBrowser, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    fun submit() { if (browser.addCustomSite(name, address)) onClose() else bad = true }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.models_add_site)) },
        text = {
            Column {
                KeyboardOnOk { tv, _ ->
                    OutlinedTextField(name, { name = it; bad = false }, label = { Text(stringResource(R.string.name)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = tv.rowKeys())
                }
                Spacer(Modifier.height(8.dp))
                KeyboardOnOk { tv, done ->
                    OutlinedTextField(address, { address = it; bad = false }, label = { Text(stringResource(R.string.models_site_address)) }, singleLine = true,
                        isError = bad, supportingText = if (bad) ({ Text(stringResource(R.string.models_site_address_bad)) }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { done(); submit() }), modifier = tv.rowKeys())
                }
            }
        },
        confirmButton = { TextButton(onClick = ::submit, enabled = name.isNotBlank() && address.isNotBlank()) { Text(stringResource(R.string.add)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The toolbar's three-dot menu: ad blocking on / off, the element picker and the site's blocked elements. */
@Composable
private fun AdBlockMenu(browser: ModelBrowser) {
    var menu by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(false) }
    Box {
        Tip(stringResource(R.string.more)) { IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) } }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.adblock_toggle)) }, leadingIcon = { Icon(Icons.Default.Shield, null) },
                trailingIcon = { Checkbox(checked = browser.adBlockOn, onCheckedChange = null) },
                onClick = { menu = false; browser.toggleAdBlock() })
            DropdownMenuItem(text = { Text(stringResource(R.string.models_infinite_scroll)) }, leadingIcon = { Icon(Icons.Default.KeyboardDoubleArrowDown, null) },
                trailingIcon = { Checkbox(checked = browser.infiniteScroll, onCheckedChange = null) },
                onClick = { menu = false; browser.toggleInfiniteScroll() })
            DropdownMenuItem(text = { Text(stringResource(R.string.adblock_pick)) }, leadingIcon = { Icon(Icons.Default.Block, null) },
                enabled = browser.adBlockOn, onClick = { menu = false; browser.startPicking() })
            val count = remember(menu, browser.rulesVersion) { browser.blockedHere().size }
            DropdownMenuItem(text = { Text(stringResource(R.string.adblock_blocked, count)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                enabled = count > 0, onClick = { menu = false; list = true })
        }
    }
    if (list) {
        val site = browser.currentSite()
        val blocked = remember(browser.rulesVersion, site) { browser.blockedHere() }
        AlertDialog(
            onDismissRequest = { list = false },
            title = { Text(stringResource(R.string.adblock_blocked_on, site)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (blocked.isEmpty()) Text(stringResource(R.string.adblock_none))
                    blocked.forEach { selector ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(selector, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            Tip(stringResource(R.string.adblock_unblock)) { IconButton(onClick = { browser.unblock(selector) }) { Icon(Icons.Default.Close, stringResource(R.string.adblock_unblock)) } }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { list = false }) { Text(stringResource(R.string.close)) } },
            dismissButton = { TextButton(onClick = { browser.unblock(null) }, enabled = blocked.isNotEmpty()) { Text(stringResource(R.string.adblock_undo_all)) } },
        )
    }
}

/** The picker's bar: what is outlined, widen / narrow the pick, Block or Cancel. */
@Composable
private fun PickerBar(browser: ModelBrowser) {
    val picked = browser.picked
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        // The label gives way so the buttons always fit on a phone.
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(picked?.second ?: stringResource(R.string.adblock_pick_hint), Modifier.weight(1f).padding(end = 4.dp),
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val pad = PaddingValues(horizontal = 8.dp)
            if (picked != null) {
                TextButton(onClick = browser::pickNarrower, contentPadding = pad) { Text(stringResource(R.string.adblock_smaller)) }
                TextButton(onClick = browser::pickWider, contentPadding = pad) { Text(stringResource(R.string.adblock_larger)) }
                TextButton(onClick = browser::blockPicked, contentPadding = pad) { Text(stringResource(R.string.adblock_block)) }
            }
            TextButton(onClick = browser::cancelPick, contentPadding = pad) { Text(stringResource(R.string.cancel)) }
        }
    }
}

private const val TAG = "Models"
private const val WEB_DEBUG_TAG = "OrcaWeb"
private const val PREF_INFINITE_SCROLL = "models_infinite_scroll"
private const val PREF_CUSTOM_SITES = "models_custom_sites"
private const val GONE_AGAIN_MS = 60_000L

/**
 * MakerWorld's viewport meta has `maximum-scale=1.0, user-scalable=no`, which blocks pinch and
 * Ctrl+wheel zoom (WebView.zoomBy). Drops those limits, like Chrome's "Force enable zoom";
 * re-applied when the page rewrites its head.
 */
private const val ZOOM_JS = """(function(){
  if (window.__orcaZoom) return; window.__orcaZoom = 1;
  function unlock(){ document.querySelectorAll('meta[name=viewport]').forEach(function(m){
    var c = m.content || '', u = c.replace(/,?\s*(maximum-scale|minimum-scale|user-scalable)\s*=\s*[^,]*/gi, '');
    if (u !== c) m.content = u; }); }
  new MutationObserver(unlock).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['content'] });
  unlock();
})();"""

/** The largest page message read: a base64 file at the size limit plus its JSON. */
private const val MAX_MESSAGE_CHARS = (ModelDownloads.MAX_INLINE_BYTES / 3 * 4 + 64 * 1024).toInt()

/**
 * Decides whether a download may start by itself. A tap allows one download of the page it was made on for
 * [WINDOW_MS]. Without one the user is asked rather than refused, because some sites prepare a file for longer
 * than any sensible limit. After a "no", downloads without a tap are dropped until the next tap, so a page can't
 * keep asking.
 */
internal class DownloadGate(private val now: () -> Long) {
    enum class Answer { START, ASK, REFUSE }

    private var tapAt: Long? = null
    private var tapOrigin = ""
    private var muted = false

    fun tapped(origin: String) { tapAt = now(); tapOrigin = origin; muted = false }

    fun declined() { muted = true }

    fun request(origin: String): Answer {
        val at = tapAt
        if (at != null && tapOrigin == origin && now() - at <= WINDOW_MS) {
            tapAt = null
            return Answer.START
        }
        return if (muted) Answer.REFUSE else Answer.ASK
    }

    companion object { const val WINDOW_MS = 10_000L }
}

/**
 * The names of a blob: or data: download: the one to save it under ("" = none known, the content decides) and the
 * one to show (null = none known). The clicked link's download name comes first, then Content-Disposition; of
 * WebView's guess only a type the app opens is worth keeping (it is made from the MIME type).
 */
internal fun pageFileName(linkName: String?, disposition: String?, guessed: String): Pair<String, String?> {
    val known = linkName?.ifBlank { null } ?: disposition?.ifBlank { null }
    if (known != null) return known to known
    val ext = ModelDownloads.extensionOf(guessed)
    return (if (ModelDownloads.isOpenable(guessed)) "model.$ext" else "") to null
}

/**
 * MakerWorld's home cards only add ?modelid=<id> to the address, for a model pop-up that never shows here: the model's own
 * page instead, as the desktop does (WebViewPanel::get_model_mall_detail_url: <host><lang>/models/<id>). Null for any other
 * address. Text only: Android's Uri throws when it is asked for a query of an address like about:blank or blob:.
 */
internal fun modelPopupPage(url: String?): String? {
    val page = PageKey(url)
    if (url == null || !page.mayPost(listOf("makerworld.com"))) return null
    val address = url.substringBefore('#')
    val id = address.substringAfter('?', "").split('&').firstOrNull { it.startsWith("modelid=") }?.substringAfter('=')
    if (id.isNullOrEmpty() || !id.all { it in '0'..'9' }) return null
    val lang = address.substringBefore('?').substringAfter("://").substringAfter('/', "").substringBefore('/')
    return "${page.origin}/${lang.takeIf { it.length in 2..5 } ?: "en"}/models/$id"
}

/** Where the page's script keeps [url]'s download name; a data: URL is too long to be the key itself. */
internal fun nameKey(url: String): String = if (url.startsWith("data:")) "data:${url.length}:${url.takeLast(64)}" else url

/** Reads the download name, and keeps a blob past its revoke until it is read or [releaseJs] drops it: the user may answer late. */
private fun nameJs(url: String) = (if (url.startsWith("blob:")) "window.__orcaHeld&&(window.__orcaHeld[${JSONObject.quote(url)}]=1);" else "") +
    "String(window.__orcaNames&&window.__orcaNames[${JSONObject.quote(nameKey(url))}]||'')"

private fun releaseJs(url: String) = "window.__orcaHeld&&delete window.__orcaHeld[${JSONObject.quote(url)}]"

/** The page script for [page] with the app's message handlers ([BRIDGE_JS]). */
internal fun bridgeJs(page: PageKey): String = pageScript(page, BRIDGE_JS, MAX_MESSAGE_CHARS)

/** Has the page's script read its blob [url] back as a data: URL ([PageMessage.Blob]). */
internal fun blobJs(page: PageKey, url: String): String =
    "(function(){if(location.protocol+'//'+location.host!==${JSONObject.quote(page.origin)})return;" +
        "window.__orcaReadBlob&&window.__orcaReadBlob(${JSONObject.quote(url)})})()"

// Keeps blob downloads readable and notes the file names their links carry.
private const val DOWNLOAD_NAMES_JS = """
  // The WebView has the save dialog's API but aborts every call, which pages read as the user cancelling
  // (MakerLab's exports). Without it they download through a link, which the app handles.
  delete window.showSaveFilePicker;
  // The same for opening: without these, pages use a file input, which the app answers.
  delete window.showOpenFilePicker; delete window.showDirectoryPicker;
  // Affiliate trackers (3D Filament Profiles) add "?..." to every link on its click, which breaks a blob: address.
  function clean(v){ return String(v).replace(/^(blob:[^?]*)\?.*$/, '$1'); }
  var proto = HTMLAnchorElement.prototype, href = Object.getOwnPropertyDescriptor(proto, 'href'), setAttr = proto.setAttribute;
  Object.defineProperty(proto, 'href', { configurable: true, enumerable: true, get: href.get, set: function(v){ href.set.call(this, clean(v)); } });
  proto.setAttribute = function(n, v){ return setAttr.call(this, n, /^href$/i.test(n) ? clean(v) : v); };
  // Pages revoke a download's blob: URL right after clicking it; keep the blob so the app can read it,
  // for as long as the app holds it (it may be asking the user first).
  window.__orcaBlobs = {}; window.__orcaHeld = {};
  var create = URL.createObjectURL, revoke = URL.revokeObjectURL;
  URL.createObjectURL = function(o){ var u = create.apply(URL, arguments); if (o instanceof Blob) window.__orcaBlobs[u] = o; return u; };
  URL.revokeObjectURL = function(u){ setTimeout(function drop(){
    if (window.__orcaHeld[u]) { setTimeout(drop, 60000); return; }
    delete window.__orcaBlobs[u]; revoke.call(URL, u);
  }, 60000); };
  // The download listener gets no <a download="name"> for blobs (Thingiverse's single files): note it on the click.
  window.__orcaNames = {};
  function named(a){
    if (!a || !a.download) return;
    var h = a.href, k = /^blob:/.test(h) ? h : /^data:/.test(h) ? 'data:' + h.length + ':' + h.slice(-64) : '';
    if (k) window.__orcaNames[k] = a.download;
  }
  var click = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function(){ named(this); return click.apply(this, arguments); };
  // FileSaver.js clicks a link that isn't in the page with dispatchEvent: neither click() nor the listener below sees it.
  var dispatch = EventTarget.prototype.dispatchEvent;
  HTMLAnchorElement.prototype.dispatchEvent = function(e){ if (e && e.type === 'click') named(this); return dispatch.apply(this, arguments); };
  document.addEventListener('click', function(e){ named(e.target.closest && e.target.closest('a[download]')); }, true);
"""

// Runs inside [pageScript], which has `emit` and fills in __MAX_CHARS__.
private const val BRIDGE_JS = """
  function send(m){
    var file = m && (m['3mf'] || m.file_data), s;
    if (!(typeof file === 'string' && file.length > __MAX_CHARS__)) {
      s = String(typeof m === 'string' ? m : JSON.stringify(m));
      if (s.length <= __MAX_CHARS__) { emit({ k: 'post' }, s); return; }
    }
    emit({ k: 'large' });
  }
  window.__orcaSend = send;
  window.orcaPicker = { picked: function(selector, label){
    if (selector != null) emit({ k: 'picked', selector: String(selector).slice(0, 1000), label: String(label || '').slice(0, 80) });
  } };
  // A blob over the size limit is not encoded.
  window.__orcaReadBlob = function(u){
    function fail(big){ emit({ k: 'fail', url: u, big: big }); }
    var k = window.__orcaBlobs && window.__orcaBlobs[u];
    if (window.__orcaHeld) delete window.__orcaHeld[u];
    (k ? Promise.resolve(k) : fetch(u).then(function(r){ return r.blob(); })).then(function(b){
      if (b.size > ${ModelDownloads.MAX_INLINE_BYTES}) return fail(true);
      var f = new FileReader();
      f.onerror = function(){ fail(false); };
      f.onload = function(){ emit({ k: 'blob', url: u, name: String(window.__orcaNames && window.__orcaNames[u] || '') }, f.result); };
      f.readAsDataURL(b);
    }).catch(function(){ fail(false); });
  };
""" + WX_NAMES_JS + DOWNLOAD_NAMES_JS

/**
 * Infinite scroll for listings with page numbers (Thingiverse; Printables' lists): near the end,
 * the next page loads in a hidden frame and a copy of its cards goes below the current ones (the
 * page's pager is hidden meanwhile), or a "Load more" button is pressed. Back from a model loads
 * the same pages again and returns to the same spot. MakerWorld already loads more by itself.
 */
/**
 * Finds Cloudflare's human check: its iframe or `.cf-turnstile` on a normal page, or on the full-page check ("Just a
 * moment...", Ray ID footer) the empty host element of its closed shadow root. Returns JSON: title `t`, CSS viewport
 * width `w`, `check` (a check is up), `box` [left, top, width, height] in CSS px or null while it isn't drawn yet.
 */
private const val HUMAN_CHECK_JS = """(function(){
  function vis(e){ var r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 ? r : null; }
  function all(s){ return [].slice.call(document.querySelectorAll(s)); }
  var f = all('iframe').filter(function(e){ return /challenges\.cloudflare\.com/.test(e.src) && vis(e); })[0]
    || all('.cf-turnstile').filter(vis)[0];
  var page = /^Just a moment/.test(document.title) || !!document.querySelector('.ray-id');
  if (!f && page) f = all('body div').filter(function(e){ var r = vis(e);
    return r && !e.children.length && !e.textContent.trim() && r.width >= 280 && r.height >= 50 && r.height <= 120; }).pop();
  var r = f && vis(f);
  return JSON.stringify({ t: document.title, w: innerWidth, check: page || !!f, box: r ? [r.left, r.top, r.width, r.height] : null });
})()"""

private const val PRINTER_JS = """(function(){
  // MakerWorld model pages show a "Print Files" chip row (All, A1 mini, ...) that resets to All on every
  // load: click the chip for the current printer once per model page.
  if (window.__orcaPrinter || !/makerworld/.test(location.host)) return; window.__orcaPrinter = 1;
  var done = '', warned = '', tpath = '', timer = 0;
  function pick(){
    if (done === location.pathname || !/\/models\/\d/.test(location.pathname)) return;
    // Not found within 8 s of landing on the page (site changed, or this model has no file for the printer): tell the user once.
    if (timer && tpath !== location.pathname) { clearTimeout(timer); timer = 0; }
    if (!timer && warned !== location.pathname) { var path = tpath = location.pathname;
      timer = setTimeout(function(){ timer = 0; if (done !== path && location.pathname === path) { warned = path;
        window.__orcaSend({ command: 'orca_printer_chip_missing' }); } }, 8000); }
    // The chip row is the nearest ancestor (up to 4 levels) whose text starts with "All".
    function inRow(e){ for (var p = e.parentElement, i = 0; p && i < 4; p = p.parentElement, i++) if (/^\s*All[A-Z0-9]/.test(p.textContent)) return true; return false; }
    var chip = [].find.call(document.querySelectorAll('div,span,button'), function(e){
      return e.children.length === 0 && e.textContent.trim() === '__LABEL__' && e.getBoundingClientRect().width > 0 && inRow(e);
    });
    if (chip) { done = location.pathname; chip.click(); }
  }
  new MutationObserver(pick).observe(document.body, { childList: true, subtree: true });
  pick();
})();"""

private const val MORE_JS = """(function(){
  // MakerWorld loads more on its own as you scroll.
  if (window.__orcaMore || /makerworld/.test(location.host)) return; window.__orcaMore = 1;
  var ITEM = /thing:\d|\/model\/\d|\/models\/\d/;
  var url = location.href, grid = null, box = null, pager = null, next = null, pages = [], busy = false, done = false;
  // Back from a model: load the same pages again and return to the same spot.
  var KEY = 'orcaMore:' + url, saved = null;
  try { var nav = performance.getEntriesByType('navigation')[0];
    if (nav && nav.type === 'back_forward') saved = JSON.parse(sessionStorage.getItem(KEY) || 'null'); } catch (e) {}
  function save(){ try { if (pages.length) sessionStorage.setItem(KEY, JSON.stringify({ pages: pages, y: (document.scrollingElement || document.documentElement).scrollTop })); } catch (e) {} }
  addEventListener('pagehide', save);
  document.addEventListener('click', function(e){ if (box && e.target.closest && e.target.closest('a[href]') && box.contains(e.target)) save(); }, true);
  function vis(e){ var r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0; }
  // The results grid: the element with the most children that hold model links.
  function findGrid(doc){
    var kids = new Map();
    [].forEach.call(doc.querySelectorAll('a[href]'), function(a){
      if (!ITEM.test(a.getAttribute('href')) || (box && box.contains(a))) return;
      for (var e = a; e.parentElement && e.parentElement !== doc.body; e = e.parentElement) {
        var s = kids.get(e.parentElement); if (!s) kids.set(e.parentElement, s = new Set()); s.add(e);
      }
    });
    var best = null, n = 5;
    kids.forEach(function(s, p){ if (s.size > n || (s.size === n && best && best.contains(p))) { best = p; n = s.size; } });
    return best;
  }
  function findNext(doc){
    var a = doc.querySelector('a[rel~=next][href], a[aria-label="Next page" i][href], a[aria-label="Next" i][href]');
    if (a) return a;
    return [].find.call(doc.querySelectorAll('[class*=agination] a[href], nav a[href]'), function(x){
      return /^\s*(next|›|»|>)\s*$/i.test(x.textContent) || /next/i.test(x.getAttribute('aria-label') || '');
    }) || null;
  }
  function findMore(){
    var gb = grid.getBoundingClientRect().bottom;
    return [].find.call(document.querySelectorAll('button, a[role=button], [role=button]'), function(b){
      return !b.disabled && vis(b) && b.getBoundingClientRect().top >= gb - 4 && /^\s*(load|show|view|see) more\b/i.test(b.innerText || '');
    }) || null;
  }
  function reset(){ if (box) box.remove(); if (pager) pager.style.display = '';
    url = location.href; KEY = 'orcaMore:' + url; saved = null; grid = box = pager = next = null; pages = []; busy = done = false; }
  function label(n){ var d = document.createElement('div'); d.textContent = 'Page ' + n;
    d.style.cssText = 'margin:16px 0 8px;padding:6px 0;text-align:center;opacity:.6;font:600 13px sans-serif;border-top:1px solid rgba(128,128,128,.35)';
    return d; }
  // Loads a page in a hidden frame, waits for its grid and adds a copy of it below ours.
  function load(href, n){
    return new Promise(function(ok){
      var f = document.createElement('iframe'), t0 = Date.now(), tg = 0;
      f.setAttribute('aria-hidden', 'true'); f.tabIndex = -1;
      f.style.cssText = 'position:fixed;left:-10000px;top:0;width:' + innerWidth + 'px;height:' + (innerHeight * 4) + 'px;border:0;visibility:hidden';
      f.src = href; document.body.appendChild(f);
      (function poll(){
        var g = null, d = null;
        try { d = f.contentDocument; g = d && findGrid(d); } catch (e) {}
        var ready = g && g.children.length >= Math.min(grid.children.length, 8);
        // The pager can render after the cards: give it a few seconds more.
        if (ready && !findNext(d)) { tg = tg || Date.now(); if (Date.now() - tg < 4000) return setTimeout(poll, 400); }
        if (!ready && Date.now() - t0 < 20000) return setTimeout(poll, 400);
        if (ready) {
          var c = document.importNode(g, true);
          [].forEach.call(c.querySelectorAll('img'), function(i){
            var s = i.getAttribute('data-src'); if (s && !i.getAttribute('src')) i.setAttribute('src', s);
            var ss = i.getAttribute('data-srcset'); if (ss && !i.getAttribute('srcset')) i.setAttribute('srcset', ss);
          });
          [].forEach.call(c.querySelectorAll('a[href]'), function(a){ a.href = a.href; });
          // Keep the view where it is: scroll anchoring would follow the footer below the new cards.
          var se = document.scrollingElement || document.documentElement, y = se.scrollTop;
          box.appendChild(label(n)); box.appendChild(c);
          se.scrollTop = y;
          var nx = findNext(d); next = nx ? nx.href : null;
        }
        f.remove(); ok(!!ready);
      })();
    });
  }
  function tick(){
    if (location.href !== url) reset();
    if (busy || done) return;
    var se = document.scrollingElement || document.documentElement;
    if (!saved && se.scrollTop + innerHeight < se.scrollHeight - innerHeight * 2) return;
    if (!grid || !grid.isConnected) { grid = findGrid(document); if (!grid) return; }
    if (!pages.length) {
      var m = !saved && findMore();
      if (m) { busy = true; m.click(); setTimeout(function(){ busy = false; }, 1500); return; }
      var a = findNext(document); if (!a) { done = true; return; }
      next = a.href;
      pager = a.closest('[class*=agination], nav') || a.parentElement;
    }
    if (saved && pages.length < saved.pages.length) next = saved.pages[pages.length];
    if (!next || pages.length >= 50) { done = true; if (pager) pager.style.display = ''; return; }
    if (!box) { box = document.createElement('div'); box.className = 'orca-more'; grid.parentNode.insertBefore(box, grid.nextSibling); }
    busy = true; var href = next; pages.push(href);
    if (pager) pager.style.display = 'none';
    load(href, pages.length + 1).then(function(ok){
      busy = false;
      if (!ok) { done = true; saved = null; if (pager) pager.style.display = ''; }
      else if (saved && pages.length >= saved.pages.length) { (document.scrollingElement || document.documentElement).scrollTop = saved.y; saved = null; }
      else tick();
    });
  }
  var queued = false;
  addEventListener('scroll', function(){ if (queued) return; queued = true; setTimeout(function(){ queued = false; tick(); }, 250); }, true);
  setInterval(tick, 1500);
})();"""
