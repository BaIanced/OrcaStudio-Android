package app.orcaandroid.ui

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * "Save as" whose MIME type follows from the suggested file name. Android's document provider keeps the extension of a
 * second file with the same name ("x (1).gcode") only when the type is the one the device itself has for that extension,
 * or application/octet-stream for an extension it does not know (android.os.FileUtils.splitFileName). Any other type
 * gives "x.gcode (1)". Which extensions are known differs between Android versions, so the device is asked.
 */
class CreateNamedDocument : ActivityResultContracts.CreateDocument(UNKNOWN_TYPE) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).setType(documentType(input, MimeTypeMap.getSingleton()::getMimeTypeFromExtension))
}

private const val UNKNOWN_TYPE = "application/octet-stream"

/** The type to create [name] with; [typeOf] is the device's type for a lower-case extension, null when unknown. */
internal fun documentType(name: String, typeOf: (String) -> String?): String =
    typeOf(name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)) ?: UNKNOWN_TYPE

/**
 * Deletes the file [uri] that the system's file dialog just created, but only while it is still empty. In Downloads on ColorOS
 * the system then forgets the file but leaves it in the folder, and nothing else here may delete it: better not to need this.
 */
internal fun removeIfEmpty(resolver: android.content.ContentResolver, uri: android.net.Uri) {
    runCatching {
        if (resolver.openInputStream(uri)?.use { it.read() == -1 } == true)
            android.provider.DocumentsContract.deleteDocument(resolver, uri)
    }
}

/**
 * Runs [save], which writes [target]. The system's file dialog has already made that file, so when [save] fails or returns
 * out of its caller, the file goes again while it is empty.
 */
internal suspend inline fun saveInto(resolver: android.content.ContentResolver, target: android.net.Uri, save: () -> Unit) {
    var done = false
    try {
        save()
        done = true
    } finally {
        if (!done) withContext(NonCancellable + Dispatchers.IO) { removeIfEmpty(resolver, target) }
    }
}
