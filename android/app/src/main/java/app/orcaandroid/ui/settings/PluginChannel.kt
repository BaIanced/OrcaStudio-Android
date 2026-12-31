package app.orcaandroid.ui.settings

import android.net.Uri
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebView
import app.orcaandroid.net.AdBlock
import app.orcaandroid.ui.models.PageKey
import org.json.JSONObject

/*
 * Messages from a plugin page to the app, from the main frame only. There is no JavaScript interface (WebView would
 * show it to every frame). The document starts with [pluginScript], which queues what the page sends until the app
 * hands it one end of a message channel; postWebMessage hands it to the main frame only. The same idea as
 * [app.orcaandroid.ui.models.PageChannel], for a document the app writes itself, which has no origin to aim at.
 */

/** The most characters one message from a plugin page may have. */
internal const val MAX_PLUGIN_MESSAGE_CHARS = 4 * 1024 * 1024

/** Kind and body of a port message; null when it is empty or over the size limit. */
internal fun pluginMessage(data: String?): Pair<Char, String>? =
    data?.takeIf { it.length in 1..MAX_PLUGIN_MESSAGE_CHARS + 1 }?.let { it[0] to it.substring(1) }

/** Only the document the app loaded gets a port and the plugin's data, not a web page that a link or script put in its place. */
internal fun pluginPortAllowed(url: String?): Boolean = PageKey.originOf(url).let { it == "about://" || it == "data://" }

/**
 * The script around [api], which sends with `send(kind, text)`. It takes a port only from a message carrying [key],
 * which an iframe doesn't know, and takes itself out of the document so the key isn't left in it.
 */
internal fun pluginScript(key: String, api: String): String = """(function(){
  'use strict';
  if (document.currentScript) document.currentScript.remove();
  var key = ${JSONObject.quote(key)}, port = null, queue = [];
  function send(kind, text){
    if (text.length > $MAX_PLUGIN_MESSAGE_CHARS) { console.warn('message to the app is too large'); return; }
    if (port) port.postMessage(kind + text); else queue.push(kind + text);
  }
  window.addEventListener('message', function(e){
    if (e.data !== key || !e.ports || !e.ports[0]) return;
    e.stopImmediatePropagation();
    if (port) { e.ports[0].close(); return; }
    port = e.ports[0];
    queue.splice(0).forEach(function(m){ port.postMessage(m); });
  }, true);
  window.__orcaNeedsPort = function(){ return !port; };
  $api
})();"""

private val LEAD = Regex("""\uFEFF|\s+|<!--.*?-->|<![^>]*>|<\?[^>]*>|<html(?:\s[^>]*)?>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

/** [html] with [script] ahead of everything that could run, after the doctype so the page's layout mode stays. */
internal fun pluginDocument(html: String, script: String): String {
    var at = 0
    while (true) at = (LEAD.matchAt(html, at) ?: break).range.last + 1
    return html.substring(0, at) + "<script>" + script + "</script>" + html.substring(at)
}

/** The app's end: the WebViewClient that hands the loaded document its port. [onMessage] runs on the main thread. */
internal class PluginChannel(private val key: String, private val onMessage: (kind: Char, body: String) -> Unit) : AdBlock.Client() {
    /** The document and the scripts it starts with have run. */
    var onLoaded: (WebView) -> Unit = {}

    override fun onPageCommitVisible(view: WebView, url: String?) {
        super.onPageCommitVisible(view, url)
        connect(view)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        connect(view)
        onLoaded(view)
    }

    private fun connect(web: WebView) {
        if (!pluginPortAllowed(web.url)) return
        web.evaluateJavascript("typeof window.__orcaNeedsPort === 'function' && window.__orcaNeedsPort()") { needsPort ->
            if (needsPort != "true" || !pluginPortAllowed(web.url)) return@evaluateJavascript
            val (ours, theirs) = web.createWebMessageChannel()
            ours.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort?, message: WebMessage?) {
                    val (kind, body) = pluginMessage(message?.data) ?: return
                    this@PluginChannel.onMessage(kind, body)
                }
            })
            web.postWebMessage(WebMessage(key, arrayOf(theirs)), Uri.EMPTY)
        }
    }
}
