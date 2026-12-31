package app.orcaandroid.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.orcaandroid.BuildConfig
import app.orcaandroid.OrcaApp
import app.orcaandroid.R
import app.orcaandroid.core.AppSettings
import app.orcaandroid.ui.prepare.SwitchRow
import app.orcaandroid.update.UpdateLogic
import app.orcaandroid.update.UpdateManager
import app.orcaandroid.update.UpdateState

private fun settingsOf(c: Context): AppSettings = (c.applicationContext as OrcaApp).container.settings

/** Set by the launch card: the More screen unfolds and scrolls to "Updates", then clears it. */
internal val updatesRequested = mutableStateOf(false)

/** "Updates" section of the More screen: version, state, per-state action, two toggles. */
@Composable
fun UpdateSection() {
    val ctx = LocalContext.current
    val settings = remember { settingsOf(ctx) }
    val mgr = remember { UpdateManager.get(ctx) }
    val st by mgr.state.collectAsState()
    var auto by remember { mutableStateOf(settings.updateAutoCheck) }
    var pre by remember { mutableStateOf(settings.updatePrereleases) }
    var mayInstall by remember { mutableStateOf(mgr.canRequestInstall()) }
    val allowInstalls = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { mayInstall = mgr.canRequestInstall() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.update_current, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(updateStateText(st), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            when (val s = st) {
                is UpdateState.Available -> TextButton(onClick = { mgr.download(s.info) }) { Text(stringResource(R.string.update_download)) }
                is UpdateState.ReadyToInstall -> if (mayInstall)
                    TextButton(onClick = { mgr.install() }) { Text(stringResource(R.string.update_install)) }
                else TextButton(onClick = { allowInstalls.launch(mgr.installPermissionIntent()) }) { Text(stringResource(R.string.update_allow_installs)) }
                is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> {}
                // The release is known: download it again without another check.
                is UpdateState.Failed -> s.info.let { info ->
                    if (info != null) TextButton(onClick = { mgr.download(info) }) { Text(stringResource(R.string.update_download)) }
                    else TextButton(onClick = { mgr.check(pre) }) { Text(stringResource(R.string.update_check_now)) }
                }
                else -> TextButton(onClick = { mgr.check(pre) }) { Text(stringResource(R.string.update_check_now)) }
            }
        }
        SwitchRow(stringResource(R.string.update_auto_check), auto, onChange = { auto = it; settings.updateAutoCheck = it })
        SwitchRow(stringResource(R.string.update_prereleases), pre, onChange = { pre = it; settings.updatePrereleases = it })
    }
}

@Composable
private fun updateStateText(st: UpdateState): String = when (st) {
    UpdateState.Idle -> ""
    UpdateState.Checking -> stringResource(R.string.update_checking)
    is UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
    is UpdateState.Available -> stringResource(R.string.update_available, st.info.run)
    is UpdateState.Downloading -> stringResource(R.string.update_downloading, (st.progress.coerceAtLeast(0f) * 100).toInt())
    is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready, st.info.run)
    is UpdateState.Installing -> stringResource(R.string.update_installing)
    is UpdateState.Failed -> stringResource(if (st.info == null) R.string.update_check_failed else R.string.update_failed, st.message)
}

/**
 * Launch hook (composed once from MainActivity): auto-check when enabled and the last check is over 24 h old;
 * shows a small dismissible card while an update is available and its tag is not the skipped one.
 */
@Composable
fun UpdateLaunchCard(showMore: () -> Unit) {
    val ctx = LocalContext.current
    val settings = remember { settingsOf(ctx) }
    val mgr = remember { UpdateManager.get(ctx) }
    val st by mgr.state.collectAsState()
    LaunchedEffect(Unit) {
        // The manager stamps updateLastCheckMs when a check succeeds, so a failed one is tried again on the next launch.
        if (settings.updateAutoCheck && UpdateLogic.checkDue(System.currentTimeMillis(), settings.updateLastCheckMs))
            mgr.check(settings.updatePrereleases)
    }
    val a = st as? UpdateState.Available ?: return
    if (a.info.tag == mgr.skippedTag()) return
    val openSection = { updatesRequested.value = true; showMore() }
    Card(onClick = openSection, modifier = Modifier.padding(12.dp)) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.update_available, a.info.run), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { mgr.download(a.info); openSection() }) { Text(stringResource(R.string.update_download)) }
            TextButton(onClick = { mgr.dismiss() }) { Text(stringResource(R.string.update_dismiss)) }
        }
    }
}
