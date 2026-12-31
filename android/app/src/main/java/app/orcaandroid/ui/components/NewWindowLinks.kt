package app.orcaandroid.ui.components

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.atomic.AtomicReference

/**
 * For a sign-in page's links that ask for a new window (target=_blank, window.open), which only this callback sees:
 * [open] gets the address and decides what may leave the app. Needs settings.setSupportMultipleWindows(true);
 * [close] goes with the dialog.
 */
internal class NewWindowLinks(private val open: (url: String) -> Unit) : WebChromeClient() {
    /** The hidden window of such a link, until its address is known. */
    private val popup = AtomicReference<WebView?>(null)

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val transport = resultMsg.obj as? WebView.WebViewTransport
        if (!isUserGesture || transport == null) return false
        close()
        // Never shown: it only learns the address the window would open.
        val window = WebView(view.context)
        window.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (popup.compareAndSet(window, null)) {
                    open(request.url.toString())
                    // Not from inside its own callback; its own post() would wait until it is attached.
                    Handler(Looper.getMainLooper()).post { window.destroy() }
                }
                return true
            }

            // Unanswered, it would end the whole app.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                popup.compareAndSet(window, null)
                window.destroy()
                return true
            }
        }
        popup.set(window)
        transport.webView = window
        resultMsg.sendToTarget()
        return true
    }

    fun close() {
        popup.getAndSet(null)?.destroy()
    }
}
