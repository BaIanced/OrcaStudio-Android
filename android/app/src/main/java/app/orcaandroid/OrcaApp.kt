package app.orcaandroid

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import app.orcaandroid.core.AppSettings
import app.orcaandroid.core.Engine
import app.orcaandroid.core.Tuning
import app.orcaandroid.core.PrintHistory
import app.orcaandroid.core.ResourceStore
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.ui.ErrorText
import app.orcaandroid.ui.UploadState
import app.orcaandroid.ui.device.LiveHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Progress of a running slice, shared with the foreground service that keeps it alive. */
data class SliceProgress(val percent: Int, val text: String)

/** App-wide singletons (manual dependency injection). */
class AppContainer(app: Application) {
    val settings = AppSettings(app).also { Tuning.init(app) }
    val resources = ResourceStore(app)
    val engine = Engine(app.cacheDir)
    /** Non-null while slicing; observed by SliceService. */
    val sliceProgress = MutableStateFlow<SliceProgress?>(null)
    /** Cancels the running slice the way the UI does (sets the user-cancel flag); set by the slice controller, used by the notification action. */
    @Volatile var cancelSlice: (() -> Unit)? = null
    /** Latest job status of the monitored printer; written by PrintMonitorService. */
    val printerStatus = MutableStateFlow<PrinterStatus?>(null)
    /** For work that must finish even when the activity and its view model are gone. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        val started = System.currentTimeMillis()
        appScope.launch(Dispatchers.IO) { runCatching { PrintHistory(app).removeUnnamed(started) } }
    }

    /** The connection to the printer, shared by all windows, so that each can end the send of another. */
    internal val liveHost = LiveHost(PrintHost::create)
    /** The send to the printer; it goes on when its window is closed, and every window shows it. */
    val upload = MutableStateFlow<UploadState?>(null)
    /** Why the last send failed, until a window has shown it. */
    val sendProblem = MutableStateFlow<ErrorText?>(null)
    /** Set by [cancelSend]: also ends a send whose file is still being written or whose trays are still being read. */
    @Volatile var sendCancelled = false

    /** Ends the running send; comes too late once the printer has the job, which then ends as usual. */
    fun cancelSend() {
        sendCancelled = true
        appScope.launch { liveHost.cancelUpload() }
    }
}

class OrcaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // The OpenSCAD renderer's own process (ScadService) and the restart helper (RestartActivity) need none of the app's singletons.
        if (getProcessName().endsWith(":scad") || getProcessName().endsWith(":restart")) return
        CrashReport.install(this)
        container = AppContainer(this)
        app.orcaandroid.net.ObnCredentials.attach(this)
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CHANNEL_SLICING, getString(R.string.channel_slicing), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_PRINT, getString(R.string.channel_print), NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    companion object {
        const val CHANNEL_SLICING = "slicing"
        const val CHANNEL_PRINT = "print"
    }
}

val Application.container get() = (this as OrcaApp).container
