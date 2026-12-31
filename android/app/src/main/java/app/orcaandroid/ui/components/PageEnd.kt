package app.orcaandroid.ui.components

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.orcaandroid.R

/** Whether the process that draws a page ended: its view stays empty for good, so a new one has to take its place ([PageOrRetry]). */
internal class PageEnd {
    var ended by mutableStateOf(false)
        private set

    /** For [app.orcaandroid.net.AdBlock.Client.onGone]. */
    fun ended(view: WebView) {
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
        ended = true
    }

    fun again() {
        ended = false
    }
}

/** [page], or once its process ended ([end]) a message with Retry, which runs [onRetry] and starts [page] anew. */
@Composable
internal fun PageOrRetry(end: PageEnd, onRetry: () -> Unit = {}, page: @Composable () -> Unit) {
    if (!end.ended) return page()
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.web_page_ended))
        OutlinedButton(onClick = { onRetry(); end.again() }) { Text(stringResource(R.string.retry)) }
    }
}
