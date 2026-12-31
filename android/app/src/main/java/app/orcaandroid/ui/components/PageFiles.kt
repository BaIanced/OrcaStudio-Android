package app.orcaandroid.ui.components

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.orcaandroid.R

/**
 * Answers the file questions of the web pages on one screen (input type=file) with the system's file picker. It needs no
 * storage permission: the app, and so the page, can read only what the user picks there.
 */
internal class PageFiles(private val context: Context, private val say: (String) -> Unit) {
    private val question = FileQuestion<Array<Uri>>()
    /** Opens the picker; throws where the device has none (some TVs). */
    var launch: (several: Boolean, types: Array<String>) -> Unit = { _, _ -> }

    /** For WebChromeClient.onShowFileChooser. Without [tapped] the page gets nothing. */
    fun ask(callback: ValueCallback<Array<Uri>>, params: FileChooserParams, tapped: Boolean = true): Boolean {
        val several = params.mode == FileChooserParams.MODE_OPEN_MULTIPLE
        when {
            !tapped -> { Log.w(TAG, "refused a file question without a tap"); callback.onReceiveValue(null) }
            // A folder, or a place to save: a file handed over instead would be written to.
            !several && params.mode != FileChooserParams.MODE_OPEN -> { say(context.getString(R.string.web_files_only)); callback.onReceiveValue(null) }
            else -> question.ask(callback::onReceiveValue) {
                val map = MimeTypeMap.getSingleton()
                runCatching { launch(several, pickerTypes(params.acceptTypes.orEmpty(), map::getMimeTypeFromExtension, map::hasMimeType)) }
                    .onFailure { Log.w(TAG, "no file picker: $it"); say(context.getString(R.string.web_no_file_picker)) }.isSuccess
            }
        }
        return true
    }

    /** The picker closed; empty when it was cancelled. */
    fun picked(uris: List<Uri>) {
        val files = uris.filter { fromPicker(it.scheme, it.authority, context.packageName) }
        if (!question.picked(files.toTypedArray().takeIf { it.isNotEmpty() })) say(context.getString(R.string.web_file_page_gone))
    }

    /** The page that may have asked goes away: another page starts, its process ended, or its view is about to be destroyed. */
    fun leave() = question.leave()
}

/** Has to live at least as long as the web views it serves; what is picked later goes to nobody. [say] shows a message. */
@Composable
internal fun rememberPageFiles(say: (String) -> Unit): PageFiles {
    val context = LocalContext.current
    val files = remember { PageFiles(context, say) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { files.picked(listOfNotNull(it)) }
    val several = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files.picked(it) }
    files.launch = { many, types -> if (many) several.launch(types) else one.launch(types) }
    return files
}

/**
 * One file question at a time. WebView wants exactly one answer to each: without one the page can't ask again, a second one
 * throws. The picker is another app's screen and can outlast the page that asked, so the two are kept apart.
 */
internal class FileQuestion<T : Any> {
    private var waiting: ((T?) -> Unit)? = null
    private var pickerOpen = false

    /** A page asks: [open] opens the picker and says whether it could. [answer] is called once, with null for "nothing". */
    fun ask(answer: (T?) -> Unit, open: () -> Boolean) {
        if (pickerOpen) return answer(null)
        pickerOpen = true
        waiting = answer
        if (!open()) picked(null)
    }

    /** The picker closed. False when [files] were picked for a page that is gone (also after the app itself was started again). */
    fun picked(files: T?): Boolean {
        pickerOpen = false
        return reply(files) || files == null
    }

    /** The page that asked is gone: it gets its answer now, not the files that are picked later. */
    fun leave() { reply(null) }

    private fun reply(files: T?): Boolean {
        val answer = waiting ?: return false
        waiting = null
        answer(files)
        return true
    }
}

/**
 * The MIME types the picker shows for a page's [accept] list (types and ".endings", also several in one text). Only pictures,
 * sound and video are filtered: the apps that offer files label other kinds differently (an STL is often "unknown data"), and
 * the picker would grey out the very file the page wants. [typeOf] is the device's type for an ending (null: unknown), [known]
 * says whether the device uses a type: a page's "image/jpg" would match no file.
 */
internal fun pickerTypes(accept: Array<out String>, typeOf: (ending: String) -> String?, known: (type: String) -> Boolean): Array<String> {
    val all = arrayOf("*/*")
    val wanted = accept.flatMap { it.split(',') }.map { it.substringBefore(';').trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
    val types = wanted.map { w ->
        val type = (if (w.startsWith('.')) typeOf(w.drop(1)) else w) ?: return all
        val kind = type.substringBefore('/')
        if (kind !in setOf("image", "audio", "video")) return all
        if (known(type)) type else "$kind/*"
    }
    return if (types.isEmpty()) all else types.distinct().toTypedArray()
}

/** Whether a picked address may go to the page: a file of another app. WebView would also read the app's own files for it. */
internal fun fromPicker(scheme: String?, authority: String?, ownPackage: String): Boolean {
    val owner = authority?.substringAfterLast('@') ?: return false
    return scheme == "content" && owner != ownPackage && !owner.startsWith("$ownPackage.")
}

private const val TAG = "PageFiles"
