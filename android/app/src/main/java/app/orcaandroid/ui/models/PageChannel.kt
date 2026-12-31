package app.orcaandroid.ui.models

import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebView
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/*
 * Messages from a web page to the app, from the main frame only. There is no JavaScript interface (WebView would
 * show it to every frame). Instead a script run with evaluateJavascript, which only reaches the main frame, waits
 * for one end of a message channel, and postWebMessage hands that end to the main frame of the expected origin.
 */

/**
 * One document of a WebView's main frame: its origin and a random key. The port comes with the key as its message,
 * so an iframe, which doesn't know it, can't hand the page a port of its own.
 */
internal class PageKey(url: String?) {
    val origin = originOf(url)
    val token: String = java.util.UUID.randomUUID().toString()

    /** Only https pages of the site's own hosts may send slicer commands. */
    fun mayPost(hosts: List<String>): Boolean {
        val host = origin.removePrefix("https://").takeIf { it != origin }?.substringBefore(':') ?: return false
        return hosts.any { host == it || host.endsWith(".$it") }
    }

    companion object {
        /** "scheme://host[:port]" of a page address, the same text as the page's `location.protocol + '//' + location.host`. */
        fun originOf(url: String?): String {
            val m = Regex("^([a-z][a-z0-9+.-]*):(?://([^/?#\\\\]*))?", RegexOption.IGNORE_CASE).find(url.orEmpty()) ?: return "about://"
            return (m.groupValues[1] + "://" + m.groupValues[2].substringAfterLast('@')).lowercase()
        }
    }
}

/** What a page's script sends over its port. */
internal sealed interface PageMessage {
    /** A slicer command (window.wx and the like): the text and its parsed JSON. */
    class Post(val text: String, val json: JSONObject) : PageMessage
    /** A message over the size limit was held back. */
    data object TooLarge : PageMessage
    class Blob(val url: String, val data: String, val name: String) : PageMessage
    class BlobFailed(val url: String, val big: Boolean) : PageMessage
    class Picked(val selector: String, val label: String) : PageMessage
}

/** Slicer commands only count on the site's own pages; the rest answers something the user or the app started. */
internal fun PageMessage.allowedOn(page: PageKey, hosts: List<String>): Boolean = when (this) {
    is PageMessage.Post, PageMessage.TooLarge -> page.mayPost(hosts)
    else -> true
}

/**
 * Puts a port's strings back together. Each message is a JSON head (kind "k", body length "n") followed, when n > 0,
 * by the body in one or more pieces. A body over [maxBody] is read past without being kept, and so are one there is no
 * memory for and, without [posts], the commands of a page that may not send any: any web page can fill a port.
 */
internal class PageFrames(private val maxBody: Int, private val posts: Boolean = true) {
    private var head: JSONObject? = null
    private var left = 0
    private var bytes: ByteArrayOutputStream? = null
    private var tooBig = false

    fun add(part: String): PageMessage? {
        val h = head
        if (h == null) {
            val next = runCatching { JSONObject(part) }.getOrNull() ?: return null
            val n = next.optInt("n", -1)
            if (n == 0) return message(next, "")
            if (n > 0) { head = next; left = n; tooBig = n > maxBody || (!posts && next.optString("k") == "post") }
            return null
        }
        val first = left == h.optInt("n")
        left -= part.length
        var body: String? = null
        if (!tooBig) {
            if (first && left <= 0) body = part
            else orTooBig {
                // Bytes, not a StringBuilder: its two bytes per character would double the peak for a large file.
                val out = bytes ?: ByteArrayOutputStream(h.optInt("n")).also { bytes = it }
                out.write(part.toByteArray(Charsets.UTF_8))
            }
        }
        if (left > 0) return null
        val all = body ?: orTooBig { bytes?.toString("UTF-8") }
        val overrun = left < 0
        head = null
        bytes = null
        return when {
            tooBig -> when (h.optString("k")) {
                "post" -> PageMessage.TooLarge
                "blob" -> PageMessage.BlobFailed(h.optString("url"), true)
                else -> null
            }
            overrun || all == null -> null
            else -> message(h, all)
        }
    }

    /** Runs on a thread where nothing else catches it: running out of memory here would end the app. */
    private fun <T> orTooBig(keep: () -> T): T? = try {
        keep()
    } catch (e: OutOfMemoryError) {
        tooBig = true
        bytes = null
        null
    }

    private fun message(h: JSONObject, body: String): PageMessage? = when (h.optString("k")) {
        "post" -> runCatching { JSONObject(body) }.getOrNull()?.let { PageMessage.Post(body, it) }
        "large" -> PageMessage.TooLarge
        "blob" -> PageMessage.Blob(h.optString("url"), body, h.optString("name"))
        "fail" -> PageMessage.BlobFailed(h.optString("url"), h.optBoolean("big"))
        "picked" -> h.optString("selector").takeIf { it.isNotEmpty() }?.let { PageMessage.Picked(it, h.optString("label")) }
        else -> null
    }
}

private const val CHUNK_CHARS = 1 shl 20

/**
 * The script for [page] around [api], which sends with `emit(head, body)`. It does nothing when another origin's
 * document is in the main frame by the time it runs, and returns true when it needs a port. Messages sent before the
 * port arrives are queued.
 */
internal fun pageScript(page: PageKey, api: String, maxChars: Int, chunk: Int = CHUNK_CHARS): String = PAGE_JS
    .replace("__API__", api)
    .replace("__ORIGIN__", JSONObject.quote(page.origin))
    .replace("__TOKEN__", JSONObject.quote(page.token))
    .replace("__MAX_CHARS__", maxChars.toString())
    .replace("__CHUNK__", chunk.toString())

/** The names the desktop WebViews give their message handler, all going to the page script's `send`. */
internal const val WX_NAMES_JS = """
  window.wx = window.wx || {}; window.wx.postMessage = send;
  window.webkit = window.webkit || {}; window.webkit.messageHandlers = window.webkit.messageHandlers || {};
  window.webkit.messageHandlers.wx = { postMessage: send };
  window.chrome = window.chrome || {}; window.chrome.webview = window.chrome.webview || {};
  window.chrome.webview.postMessage = send;"""

// Strict: a page function called from here can't read this source (and the key in it) through arguments.callee.caller.
private const val PAGE_JS = """(function(){
  'use strict';
  if (location.protocol + '//' + location.host !== __ORIGIN__) return false;
  var key = __TOKEN__;
  if (typeof window.__orcaBridge === 'function') return window.__orcaBridge(key);
  var port = null, queue = [];
  function write(q){
    port.postMessage(q[0]);
    var b = q[1], i = 0, n;
    while (i < b.length) {
      n = Math.min(i + __CHUNK__, b.length);
      if (n < b.length && n - i > 1 && /[\uD800-\uDBFF]/.test(b.charAt(n - 1))) n--;
      port.postMessage(b.slice(i, n));
      i = n;
    }
  }
  function emit(head, body){
    body = body || '';
    head.n = body.length;
    var q = [JSON.stringify(head), body];
    if (port) write(q); else if (queue.length < 32) queue.push(q);
  }
  window.addEventListener('message', function(e){
    if (e.data !== key || !e.ports || !e.ports[0]) return;
    e.stopImmediatePropagation();
    if (port) { e.ports[0].close(); return; }
    port = e.ports[0];
    queue.splice(0).forEach(write);
  }, true);
  window.__orcaBridge = function(k){ if (k !== key) { key = k; if (port) port.close(); port = null; } return !port; };
__API__
  return true;
})()"""

/**
 * The app's end of one WebView's page messages. [started] and [loaded] follow the WebViewClient; [deliver] runs on the
 * main thread and only for the page that is still shown, [allow] says which pages get a port at all and [posts] which
 * of them may send commands. Messages are read and parsed on a thread of their own. All functions are called on the
 * main thread; [close] before the WebView is destroyed.
 */
internal class PageChannel(
    private val web: WebView,
    private val api: String,
    private val maxChars: Int,
    private val allow: (PageKey) -> Boolean,
    private val posts: (PageKey) -> Boolean = { true },
    private val deliver: (PageKey, PageMessage) -> Unit,
) {
    var page = PageKey(null)
        private set
    private val thread = HandlerThread("orca-page").apply { start() }
    private val background = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val ports = ArrayList<WebMessagePort>()
    private var closed = false

    /** Another document starts: the old one's ports are closed. */
    fun started(url: String?) {
        disconnect()
        page = PageKey(url)
        connect()
    }

    /**
     * The document is there (committed or finished). After a redirect it may be of another origin than [started] saw;
     * only the WebView's own address counts for that, a finish reported for some other load leaves the page alone.
     */
    fun loaded(url: String?) {
        val origin = PageKey.originOf(url)
        if (origin != page.origin && origin == PageKey.originOf(web.url)) started(url) else connect()
    }

    /** Runs the page script and hands it a port if it has none. */
    fun connect() {
        val to = page
        if (closed || !allow(to)) return
        web.evaluateJavascript(pageScript(to, api, maxChars)) { needsPort ->
            if (needsPort == "true" && !closed && page === to) handPort(to)
        }
    }

    private fun handPort(to: PageKey) {
        val (ours, theirs) = web.createWebMessageChannel()
        val frames = PageFrames(maxChars, posts(to))
        ours.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
            override fun onMessage(port: WebMessagePort?, message: WebMessage?) {
                val read = frames.add(message?.data ?: return) ?: return
                main.post { if (!closed && page === to) deliver(to, read) }
            }
        }, background)
        ports.add(ours)
        web.postWebMessage(WebMessage(to.token, arrayOf(theirs)), Uri.parse(to.origin))
    }

    private fun disconnect() {
        ports.forEach { runCatching { it.close() } }
        ports.clear()
    }

    fun close() {
        if (closed) return
        closed = true
        disconnect()
        thread.quitSafely()
    }
}
